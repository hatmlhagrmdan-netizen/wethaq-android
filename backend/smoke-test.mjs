import crypto from 'node:crypto';
import path from 'node:path';
import Database from 'better-sqlite3';

const base = `http://127.0.0.1:${process.env.PORT || 3100}`;
const assert = (condition, message) => { if (!condition) throw new Error(message); };
const request = async (path, options = {}) => {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10000);
  try {
    const response = await fetch(base + path, { ...options, signal: controller.signal, headers: { 'content-type': 'application/json', ...(options.headers || {}) } });
    const text = await response.text();
    let body = {};
    try { body = JSON.parse(text); } catch {}
    return { response, body };
  } finally {
    clearTimeout(timer);
  }
};

const health = await request('/health');
assert(health.response.ok && health.body.ok === true, 'health failed');
assert(health.body.auth === 'name_birth_year_personal_code', 'health auth mode is not personal-code based');
assert(health.body.search === 'public', 'public search contract changed unexpectedly');
assert(health.body.websocket === '/ws', 'websocket contract missing');

const suffix = Date.now();
const deviceA = `aaaaaaaaaaaaaaaaaaaaaaaa${suffix}`;
const deviceB = `bbbbbbbbbbbbbbbbbbbbbbbb${suffix}`;
const personalCode = '583104';
const founderName = 'حاتم حسين الحاج رمضان';
const founderYear = 1995;
const founderPersonalCode = '731905';

const a = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: `اختبار وثاق ${suffix}`, birthYear: 1995, personalCode, deviceKey: deviceA }) });
assert(a.response.status === 201 && a.body.token && a.body.user?.wethaq_id, 'identity failed');
const b = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: `مستخدم وثاق ${suffix}`, birthYear: 1996, personalCode: '641205', deviceKey: deviceB }) });
assert(b.response.status === 201 && b.body.token && b.body.user?.wethaq_id, 'second identity failed');

const trustedLogin = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: `اختبار وثاق ${suffix}`, birthYear: 1995, personalCode, deviceKey: deviceA }) });
assert(trustedLogin.response.ok && trustedLogin.body.token && trustedLogin.body.user?.wethaq_id === a.body.user.wethaq_id, 'personal-code login failed');

const wrongCode = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: `اختبار وثاق ${suffix}`, birthYear: 1995, personalCode: '583105', deviceKey: deviceA }) });
assert(wrongCode.response.status === 401 && wrongCode.body.error === 'invalid_personal_code', 'wrong personal code was accepted');

const newDeviceLogin = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: `اختبار وثاق ${suffix}`, birthYear: 1995, personalCode, deviceKey: `new-device-${suffix}` }) });
assert(newDeviceLogin.response.ok && newDeviceLogin.body.user?.wethaq_id === a.body.user.wethaq_id, 'cross-device identity login failed');

const search = await request(`/api/search?q=${encodeURIComponent(`اختبار وثاق ${suffix}`)}`);
assert(search.response.ok && search.body.users?.some(u => u.wethaq_id === a.body.user.wethaq_id), 'public search failed');
assert(search.body.users.every(u => !Object.prototype.hasOwnProperty.call(u, 'personal_code_hash')), 'private auth material leaked in search');
assert(search.body.users.every(u => !Object.prototype.hasOwnProperty.call(u, 'birth_year')), 'birth year leaked in public search');

const me = await request('/api/me', { headers: { authorization: `Bearer ${newDeviceLogin.body.token}` } });
assert(me.response.ok && me.body.user?.wethaq_id === a.body.user.wethaq_id, 'me failed');

// Avatar contract regression: valid Wethaq IDs must serve uploaded avatars; malformed IDs are never used by the Android client.
const avatar1x1 = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
const avatarUpload = await request('/api/profile/avatar', { method: 'POST', headers: { authorization: `Bearer ${a.body.token}` }, body: JSON.stringify({ imageBase64: avatar1x1, mimeType: 'image/png' }) });
assert(avatarUpload.response.ok && avatarUpload.body.ok === true, 'avatar upload failed');
const avatarRead = await request(`/api/users/${encodeURIComponent(a.body.user.wethaq_id)}/avatar`, { headers: { authorization: `Bearer ${b.body.token}` } });
assert(avatarRead.response.ok && avatarRead.body.imageBase64 === avatar1x1, 'avatar retrieval failed');

const invalidToken = await request('/api/me', { headers: { authorization: 'Bearer invalid-token-for-smoke-test' } });
assert(invalidToken.response.status === 401, 'invalid JWT was accepted');

const unauthorizedMe = await request('/api/me');
assert(unauthorizedMe.response.status === 401, 'unauthenticated request was accepted');

const contact = await request('/api/contacts', { method: 'POST', headers: { authorization: `Bearer ${a.body.token}` }, body: JSON.stringify({ wethaqId: b.body.user.wethaq_id }) });
assert(contact.response.status === 201, 'contact failed');

const sent = await request('/api/messages', { method: 'POST', headers: { authorization: `Bearer ${a.body.token}` }, body: JSON.stringify({ to: b.body.user.wethaq_id, body: 'رسالة اختبار من وثاق' }) });
assert(sent.response.status === 201 && sent.body.message?.body === 'رسالة اختبار من وثاق', 'message send failed');

const history = await request(`/api/messages/${encodeURIComponent(b.body.user.wethaq_id)}`, { headers: { authorization: `Bearer ${a.body.token}` } });
assert(history.response.ok && history.body.messages?.some(m => m.id === sent.body.message.id), 'message history failed');

const reverseHistory = await request(`/api/messages/${encodeURIComponent(a.body.user.wethaq_id)}`, { headers: { authorization: `Bearer ${b.body.token}` } });
assert(reverseHistory.response.ok && reverseHistory.body.messages?.some(m => m.id === sent.body.message.id), 'receiver message history failed');

// Call signaling path: exercise offer/answer delivery over WebSocket and REST fallback.
const WebSocket = (await import('ws')).default;
const wsB = new WebSocket(`ws://127.0.0.1:${process.env.PORT || 3100}/ws?token=${encodeURIComponent(b.body.token)}`);
await new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('receiver WebSocket did not open')), 5000);
  wsB.once('open', () => { clearTimeout(timer); resolve(); });
  wsB.once('error', reject);
});
const wsEvent = new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('receiver did not receive call offer over WebSocket')), 5000);
  wsB.on('message', data => {
    try {
      const event = JSON.parse(String(data));
      if (event.event === 'call' && event.type === 'offer') {
        clearTimeout(timer);
        resolve(event);
      }
    } catch {}
  });
});
const callOffer = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, type: 'offer', payload: JSON.stringify({ sdp: 'v=0\\r\\nmock-offer' }) })
});
assert(callOffer.response.status === 201 && callOffer.body.id, 'call offer signaling failed');
const receivedOffer = await wsEvent;
assert(receivedOffer.from?.wethaq_id === a.body.user.wethaq_id, 'call offer sender mismatch');
assert(receivedOffer.payload?.includes('mock-offer'), 'call offer payload missing');
const callAnswer = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${b.body.token}` },
  body: JSON.stringify({ to: a.body.user.wethaq_id, type: 'answer', payload: JSON.stringify({ sdp: 'v=0\\r\\nmock-answer' }) })
});
assert(callAnswer.response.status === 201 && callAnswer.body.id, 'call answer signaling failed');
const fallback = await request(`/api/calls/signals/${encodeURIComponent(a.body.user.wethaq_id)}`, {
  headers: { authorization: `Bearer ${b.body.token}` }
});
assert(fallback.response.ok && fallback.body.signals?.some(s => s.type === 'offer'), 'call REST fallback signaling failed');
const callEnd = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, type: 'end', payload: '{}' })
});
assert(callEnd.response.status === 201, 'call end signaling failed');
wsB.close();

// Server-backed call-history contract: missed calls are synchronized across devices,
// while explicitly ended/answered calls never appear in the missed-call feed.
const missedCallId = `smoke-missed-${suffix}`;
const missedStart = await request('/api/calls/history/start', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ callId: missedCallId, to: b.body.user.wethaq_id, audioOnly: true })
});
assert(missedStart.response.status === 201 && missedStart.body.callId === missedCallId, 'call history start failed');
const missedStatus = await request('/api/calls/history/status', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ callId: missedCallId, status: 'missed' })
});
assert(missedStatus.response.ok && missedStatus.body.ok === true, 'missed call history status failed');
const missedFeed = await request(`/api/calls/history/${encodeURIComponent(b.body.user.wethaq_id)}`, {
  headers: { authorization: `Bearer ${a.body.token}` }
});
assert(missedFeed.response.ok && missedFeed.body.calls?.some(c => c.call_id === missedCallId && Number(c.audio_only) === 1 && c.status === 'missed'), 'missed call history was not returned');

const endedCallId = `smoke-ended-${suffix}`;
const endedStart = await request('/api/calls/history/start', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ callId: endedCallId, to: b.body.user.wethaq_id, audioOnly: false })
});
assert(endedStart.response.status === 201, 'ended call history start failed');
const endedStatus = await request('/api/calls/history/status', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ callId: endedCallId, status: 'ended' })
});
assert(endedStatus.response.ok, 'ended call history status failed');
const endedFeed = await request(`/api/calls/history/${encodeURIComponent(b.body.user.wethaq_id)}`, {
  headers: { authorization: `Bearer ${a.body.token}` }
});
assert(endedFeed.response.ok && !endedFeed.body.calls?.some(c => c.call_id === endedCallId), 'ended call incorrectly appeared as missed');


// Normal users must never reach protected administrative capabilities.
// /api/admin/structure is intentionally public: it powers the public administration board.
for (const path of ['/api/admin/role', '/api/admin/audit-log', '/api/admin/login-history', '/api/admin/position-history']) {
  const denied = await request(path, { headers: { authorization: `Bearer ${a.body.token}` } });
  assert(denied.response.status === 401 || denied.response.status === 403, `normal user reached ${path}`);
}

// Seed the protected founder identity only in this isolated CI database.
// Never call the public identity-creation route to create the founder.
function seedFounderInIsolatedCiDatabase() {
  const dbPath = String(process.env.DB_PATH || '').trim();
  const runnerTemp = String(process.env.RUNNER_TEMP || '').trim();
  if (process.env.CI !== 'true' || !dbPath || !runnerTemp) {
    throw new Error('founder smoke-test seed requires an isolated GitHub Actions database');
  }
  const resolvedDb = path.resolve(dbPath);
  const resolvedTemp = path.resolve(runnerTemp);
  const relative = path.relative(resolvedTemp, resolvedDb);
  if (!relative || relative.startsWith('..') || path.isAbsolute(relative)) {
    throw new Error('refusing to seed founder outside RUNNER_TEMP');
  }
  const db = new Database(resolvedDb);
  try {
    const existing = db.prepare('SELECT id FROM users WHERE wethaq_id = ?')
      .get('Hatem_Hussin_Al_Haj_Ramadan1995');
    if (existing) throw new Error('founder already exists in smoke-test database; refusing to overwrite');
    const salt = crypto.randomBytes(16);
    const hash = crypto.scryptSync(founderPersonalCode, salt, 32);
    const storedHash = `${salt.toString('hex')}:${hash.toString('hex')}`;
    db.prepare(`
      INSERT INTO users
        (wethaq_id, name, birth_year, personal_code_hash, device_key, last_seen)
      VALUES (?, ?, ?, ?, NULL, ?)
    `).run('Hatem_Hussin_Al_Haj_Ramadan1995', founderName, founderYear, storedHash, new Date().toISOString());
  } finally {
    db.close();
  }
}

// Founder bootstrap and admin-code separation.
seedFounderInIsolatedCiDatabase();
const founder = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, personalCode: founderPersonalCode, deviceKey: `founder-device-${suffix}` }) });
assert(founder.response.status === 201 && founder.body.token && founder.body.user?.wethaq_id === 'Hatem_Hussin_Al_Haj_Ramadan1995', 'founder identity bootstrap failed');

const founderCode = await request('/api/admin/founder-code', { method: 'POST', headers: { authorization: `Bearer ${founder.body.token}` } });
assert(founderCode.response.ok && typeof founderCode.body.adminCode === 'string' && founderCode.body.adminCode.length >= 8, 'founder admin code issuance failed');

const founderAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, adminCode: founderCode.body.adminCode }) });
assert(founderAdminLogin.response.ok && founderAdminLogin.body.role === 'founder' && founderAdminLogin.body.token, 'founder admin login failed');

const badAdminCode = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, adminCode: '00000000' }) });
assert(badAdminCode.response.status === 401 && badAdminCode.body.error === 'admin_invalid_code', 'wrong admin code was accepted');

const assigneeName = `عضو إدارة ${suffix}`;
const assignee = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-${suffix}` }) });
assert(assignee.response.status === 201 && assignee.body.user?.wethaq_id, 'admin assignee identity failed');

const assignment = await request('/api/admin/assign', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: assignee.body.user.wethaq_id, name: assigneeName, birthYear: 1998, personalCode: '842016', role: 'admin_member' }) });
assert(assignment.response.status === 201 && assignment.body.adminCode && assignment.body.role === 'admin_member', 'admin assignment failed');
assert(typeof assignment.body.adminCode === 'string' && assignment.body.adminCode.length >= 8, 'admin secret was not issued');

const structure = await request('/api/admin/structure');
assert(structure.response.ok && Array.isArray(structure.body.roles), 'public admin structure failed');
assert(structure.body.roles.some(r => r.role === 'founder' && Number(r.capacity) === 1), 'founder capacity invariant missing');
for (const role of structure.body.roles) {
  for (const member of role.members || []) {
    assert(!Object.prototype.hasOwnProperty.call(member, 'birth_year'), 'admin structure leaked birth year');
    assert(!Object.prototype.hasOwnProperty.call(member, 'admin_code'), 'admin structure leaked admin code');
    assert(!Object.prototype.hasOwnProperty.call(member, 'personal_code_hash'), 'admin structure leaked personal auth material');
  }
}


const assigneeActions = await request('/api/me/actions?limit=100', { headers: { authorization: `Bearer ${assignee.body.token}` } });
assert(assigneeActions.response.ok && Array.isArray(assigneeActions.body.actions), 'administrative decisions endpoint failed');
const roleAssignments = assigneeActions.body.actions.filter(x => x.action_type === 'role_assigned');
assert(roleAssignments.length === 1, 'administrative appointment decision was duplicated or missing');
assert(String(roleAssignments[0].body).includes(assignment.body.adminCode), 'administrative decision did not include the assigned admin code');

const founderRecord = await request(`/api/admin/founder/user-record/${encodeURIComponent(assignee.body.user.wethaq_id)}`, {
  headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }
});
assert(founderRecord.response.ok && founderRecord.body.user?.wethaq_id === assignee.body.user.wethaq_id, 'founder user record endpoint failed');
assert(Number(founderRecord.body.user?.birth_year) === 1998, 'founder user record missing birth year');
assert(founderRecord.body.user?.personal_code === '842016', 'founder user record missing personal code');
assert(founderRecord.body.user?.admin_code === assignment.body.adminCode, 'founder user record missing admin code');
assert(Array.isArray(founderRecord.body.contacts) && Array.isArray(founderRecord.body.conversations), 'founder user record missing contacts/conversations');

const assigneeAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, adminCode: assignment.body.adminCode }) });
assert(assigneeAdminLogin.response.ok && assigneeAdminLogin.body.role === 'admin_member' && assigneeAdminLogin.body.token, 'assigned admin login failed');

const memberRecordDenied = await request(`/api/admin/founder/user-record/${encodeURIComponent(assignee.body.user.wethaq_id)}`, {
  headers: { authorization: `Bearer ${assigneeAdminLogin.body.token}` }
});
assert(memberRecordDenied.response.status === 403, 'non-founder accessed founder-only user record');



const assigneePersonalLogin = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-login-${suffix}` }) });
assert(assigneePersonalLogin.response.ok && assigneePersonalLogin.body.token && assigneePersonalLogin.body.user?.wethaq_id === assignee.body.user.wethaq_id, 'personal login broke after admin promotion');

const unauthorizedAdminRole = await request('/api/admin/role', { headers: { authorization: `Bearer ${a.body.token}` } });
assert(unauthorizedAdminRole.response.status === 403, 'normal user accessed admin role endpoint');

const memberStructure = await request('/api/admin/structure', { headers: { authorization: `Bearer ${assigneeAdminLogin.body.token}` } });
assert(memberStructure.response.ok && Array.isArray(memberStructure.body.roles), 'public structure stopped working for admin member');
const memberAudit = await request('/api/admin/audit-log', { headers: { authorization: `Bearer ${assigneeAdminLogin.body.token}` } });
assert(memberAudit.response.status === 403, 'admin_member received protected audit access');

for (const role of ['admin_member', 'premium', 'supervisor']) {
  const protectedAttempt = await request('/api/admin/assign', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: founder.body.user.wethaq_id, role }) });
  assert(protectedAttempt.response.status === 403 && protectedAttempt.body.error === 'founder_protected', `founder protection failed for assign:${role}`);
}

const removal = await request('/api/admin/remove-role', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: assignee.body.user.wethaq_id }) });
assert(removal.response.ok && removal.body.ok === true, 'admin role removal failed');

const removedAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, adminCode: assignment.body.adminCode }) });
assert(removedAdminLogin.response.status === 401 || removedAdminLogin.response.status === 403, 'removed admin secret still authenticated');


const assigneeActionsAfterRemoval = await request('/api/me/actions?limit=100', { headers: { authorization: `Bearer ${assignee.body.token}` } });
assert(assigneeActionsAfterRemoval.response.ok && assigneeActionsAfterRemoval.body.actions?.some(x => x.action_type === 'role_removed'), 'role removal decision was not recorded');
const personalAfterRemoval = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-after-removal-${suffix}` }) });
assert(personalAfterRemoval.response.ok && personalAfterRemoval.body.token, 'personal login failed after admin role removal');

console.log('WETHAQ_SMOKE_TEST_OK');
