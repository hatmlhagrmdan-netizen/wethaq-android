import crypto from 'node:crypto';
import path from 'node:path';
import Database from 'better-sqlite3';

const base = `http://127.0.0.1:${process.env.PORT || 3100}`;
const assert = (ok, msg) => { if (!ok) throw new Error(msg); };
async function req(path, options = {}) { const r = await fetch(base + path, { ...options, headers: { 'content-type':'application/json', ...(options.headers || {}) } }); const text = await r.text(); let body={}; try { body=JSON.parse(text); } catch {} return {r,body}; }
const s = String(Date.now()).slice(-8);
const founderName = 'حاتم حسين الحاج رمضان';
const founderCode = String(100000 + (Date.now() % 899999));
const memberName = `عضو إدارة ${s}`;
const memberCode = String(100000 + ((Date.now()+12345) % 899999));

function seedFounderInIsolatedCiDatabase(personalCode) {
  const dbPath = String(process.env.DB_PATH || '').trim();
  const runnerTemp = String(process.env.RUNNER_TEMP || '').trim();
  if (process.env.CI !== 'true' || !dbPath || !runnerTemp) {
    throw new Error('isolated CI founder database is required');
  }
  const resolvedRoot = path.resolve(runnerTemp);
  const resolvedDb = path.resolve(dbPath);
  const relative = path.relative(resolvedRoot, resolvedDb);
  if (!relative || relative === '..' || relative.startsWith(`..${path.sep}`) || path.isAbsolute(relative)) {
    throw new Error('refusing to seed a database outside RUNNER_TEMP');
  }
  const db = new Database(resolvedDb);
  try {
    const founderId = 'Hatem_Hussin_Al_Haj_Ramadan1995';
    if (db.prepare('SELECT id FROM users WHERE wethaq_id=?').get(founderId)) {
      throw new Error('founder already exists in isolated hardening database');
    }
    const salt = crypto.randomBytes(16);
    const hash = crypto.scryptSync(String(personalCode), salt, 32);
    db.prepare(`
      INSERT INTO users(wethaq_id,name,birth_year,personal_code_hash,device_key,last_seen)
      VALUES(?,?,?,?,NULL,?)
    `).run(founderId, founderName, 1995, `${salt.toString('hex')}:${hash.toString('hex')}`, new Date().toISOString());
  } finally {
    db.close();
  }
}

seedFounderInIsolatedCiDatabase(founderCode);
const founder = await req('/api/identity',{method:'POST',body:JSON.stringify({name:founderName,birthYear:1995,personalCode:founderCode,deviceKey:`f-${s}`})});
assert(founder.r.status===201 && founder.body.token,'founder identity failed');
const issued = await req('/api/admin/founder-code',{method:'POST',headers:{authorization:`Bearer ${founder.body.token}`}});
assert(issued.r.ok && issued.body.adminCode,'founder code failed');
const login = await req('/api/admin/login',{method:'POST',body:JSON.stringify({name:founderName,birthYear:1995,adminCode:issued.body.adminCode})});
assert(login.r.ok && login.body.role==='founder','founder admin login failed');
const member = await req('/api/identity',{method:'POST',body:JSON.stringify({name:memberName,birthYear:1998,personalCode:memberCode,deviceKey:`m-${s}`})});
assert(member.r.status===201,'member identity failed');
const bad = await req('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,name:memberName,birthYear:1998,personalCode:String(Number(memberCode)+1),role:'admin_member'})});
assert(bad.r.status===403 && bad.body.error==='assignment_personal_code_invalid','invalid assignment code bypassed');
const badName = await req('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,name:memberName+' خطأ',birthYear:1998,personalCode:memberCode,role:'admin_member'})});
assert(badName.r.status===403 && badName.body.error==='assignment_identity_mismatch','assignment name mismatch bypassed');
const badBirth = await req('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,name:memberName,birthYear:1997,personalCode:memberCode,role:'admin_member'})});
assert(badBirth.r.status===403 && badBirth.body.error==='assignment_identity_mismatch','assignment birth year mismatch bypassed');
const assigned = await req('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,name:memberName,birthYear:1998,personalCode:memberCode,role:'admin_member'})});
assert(assigned.r.status===201 && assigned.body.adminCode,'verified assignment failed');
assert((await req('/api/admin/structure')).r.status===200,'admin structure public endpoint changed');
const structure = await req('/api/admin/structure',{headers:{authorization:`Bearer ${login.body.token}`}});
assert(structure.r.ok && Array.isArray(structure.body.roles),'founder structure failed');
const memberLogin = await req('/api/admin/login',{method:'POST',body:JSON.stringify({name:memberName,birthYear:1998,adminCode:assigned.body.adminCode})});
assert(memberLogin.r.ok && memberLogin.body.role==='admin_member','member admin login failed');
const directory = await req('/api/admin/users?q='+encodeURIComponent(memberName),{headers:{authorization:`Bearer ${memberLogin.body.token}`}});
assert(directory.r.ok && directory.body.users?.some(u=>u.wethaq_id===member.body.user.wethaq_id),'assigned admin directory lookup failed');
assert(directory.body.users?.some(u=>u.wethaq_id===member.body.user.wethaq_id && Number(u.birth_year)===1998),'assigned admin directory birth year missing');
const oldBanDenied = await req('/api/admin/ban',{method:'POST',headers:{authorization:`Bearer ${memberLogin.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,minutes:1})});
assert(oldBanDenied.r.status===403 && oldBanDenied.body.error==='admin_only','legacy admin ban endpoint widened');
assert((await req('/api/admin/structure',{headers:{authorization:`Bearer ${memberLogin.body.token}`}})).r.status===200,'public structure stopped working for admin member');
assert((await req('/api/admin/audit-log',{headers:{authorization:`Bearer ${memberLogin.body.token}`}})).r.status===403,'member can view founder audit log');
const personal = await req('/api/login',{method:'POST',body:JSON.stringify({name:memberName,birthYear:1998,personalCode:memberCode,deviceKey:`m2-${s}`})});
assert(personal.r.ok && personal.body.token,'personal login broke after assignment');
const removed = await req('/api/admin/remove-role',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id})});
assert(removed.r.ok,'role removal failed');
const reassigned = await req('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${login.body.token}`},body:JSON.stringify({wethaqId:member.body.user.wethaq_id,name:memberName,birthYear:1998,personalCode:memberCode,role:'admin_member'})});
assert(reassigned.r.status===201 && reassigned.body.adminCode,'reassignment after removal failed');
const reassignedLogin = await req('/api/admin/login',{method:'POST',body:JSON.stringify({name:memberName,birthYear:1998,adminCode:reassigned.body.adminCode})});
assert(reassignedLogin.r.ok && reassignedLogin.body.role==='admin_member','reassigned admin login failed');
console.log('WETHAQ_HARDENING_SMOKE_OK');
