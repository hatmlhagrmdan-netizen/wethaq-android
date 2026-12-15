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
assert(health.body.search === 'authenticated', 'authenticated search contract changed unexpectedly');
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

const anonymousSearch = await request(`/api/search?q=${encodeURIComponent(`اختبار وثاق ${suffix}`)}`);
assert(anonymousSearch.response.status === 401, 'anonymous search must be rejected');
const search = await request(`/api/search?q=${encodeURIComponent(`اختبار وثاق ${suffix}`)}`, { headers: { authorization: `Bearer ${newDeviceLogin.body.token}` } });
assert(search.response.ok && search.body.users?.some(u => u.wethaq_id === a.body.user.wethaq_id), 'public search failed');
assert(search.body.users.every(u => !Object.prototype.hasOwnProperty.call(u, 'personal_code_hash')), 'private auth material leaked in search');
assert(search.body.users.every(u => !Object.prototype.hasOwnProperty.call(u, 'birth_year')), 'birth year leaked in search');
assert(search.body.users.every(u => !Object.prototype.hasOwnProperty.call(u, 'avatar_data')), 'avatar bytes leaked in search');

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
assert(history.body.hasMore===false&&Number(history.body.nextBefore)===Number(sent.body.message.id),'message pagination metadata incorrect');
const beforeHistory=await request(`/api/messages/${encodeURIComponent(b.body.user.wethaq_id)}?before=${sent.body.message.id}`,{headers:{authorization:`Bearer ${a.body.token}`}});
assert(beforeHistory.response.ok&&!beforeHistory.body.messages?.some(m=>m.id===sent.body.message.id),'message before-cursor pagination included the cursor message');

const reverseHistory = await request(`/api/messages/${encodeURIComponent(a.body.user.wethaq_id)}`, { headers: { authorization: `Bearer ${b.body.token}` } });
assert(reverseHistory.response.ok && reverseHistory.body.messages?.some(m => m.id === sent.body.message.id), 'receiver message history failed');

// Call signaling path: exercise offer/answer delivery over WebSocket and REST fallback.
const WebSocket = (await import('ws')).default;
const wsB = new WebSocket(`ws://127.0.0.1:${process.env.PORT || 3100}/ws`, { headers: { authorization: `Bearer ${b.body.token}` } });
await new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('receiver WebSocket did not open')), 5000);
  wsB.once('open', () => { clearTimeout(timer); resolve(); });
  wsB.once('error', reject);
});

// Two-account live delivery check: a new message must reach the receiver's open WebSocket.
const realtimeText = `رسالة فورية لاختبار سرعة وثاق ${suffix}`;
const realtimeMessageEvent = new Promise((resolve, reject) => {
  const timer = setTimeout(() => reject(new Error('receiver did not receive message over WebSocket')), 5000);
  const listener = data => {
    try {
      const event = JSON.parse(String(data));
      if (event.event === 'message' && event.message?.body === realtimeText) {
        clearTimeout(timer);
        wsB.off('message', listener);
        resolve(event);
      }
    } catch {}
  };
  wsB.on('message', listener);
});
const messagePushStartedAt = performance.now();
const realtimeSent = await request('/api/messages', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, body: realtimeText })
});
assert(realtimeSent.response.status === 201 && realtimeSent.body.message?.body === realtimeText, 'realtime message send failed');
const realtimeReceived = await realtimeMessageEvent;
const realtimeMessageLatencyMs = Math.round(performance.now() - messagePushStartedAt);
assert(realtimeReceived.message?.sender_wethaq_id === a.body.user.wethaq_id, 'realtime message sender mismatch');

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
const signalingCallId = `smoke-signaling-${suffix}`;
const callSignalStartedAt = performance.now();
const callOffer = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, type: 'offer', payload: JSON.stringify({ sdp: 'v=0\\r\\nmock-offer', callId: signalingCallId }) })
});
assert(callOffer.response.status === 201 && callOffer.body.id, 'call offer signaling failed');
const pendingCallInbox = await request('/api/calls/inbox', {
  headers: { authorization: `Bearer ${b.body.token}` }
});
assert(pendingCallInbox.response.ok && pendingCallInbox.body.calls?.some(c => c.signal_id === callOffer.body.id), 'active incoming offer missing from call inbox');
const receivedOffer = await wsEvent;
const callSignalLatencyMs = Math.round(performance.now() - callSignalStartedAt);
assert(receivedOffer.from?.wethaq_id === a.body.user.wethaq_id, 'call offer sender mismatch');
assert(receivedOffer.payload?.includes('mock-offer'), 'call offer payload missing');
const callAnswer = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${b.body.token}` },
  body: JSON.stringify({ to: a.body.user.wethaq_id, type: 'answer', payload: JSON.stringify({ sdp: 'v=0\\r\\nmock-answer', callId: signalingCallId }) })
});
assert(callAnswer.response.status === 201 && callAnswer.body.id, 'call answer signaling failed');
const answeredCallInbox = await request('/api/calls/inbox', {
  headers: { authorization: `Bearer ${b.body.token}` }
});
assert(answeredCallInbox.response.ok && !answeredCallInbox.body.calls?.some(c => c.signal_id === callOffer.body.id), 'answered offer still appears in the call inbox');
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
const offlineCallOffer = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, type: 'offer', payload: JSON.stringify({ sdp: 'v=0\\r\\nmock-offline-offer', callId: `smoke-offline-${suffix}` }) })
});
assert(offlineCallOffer.response.status === 201 && offlineCallOffer.body.id, 'offline recipient offer was not stored');
const offlineCallInbox = await request('/api/calls/inbox', {
  headers: { authorization: `Bearer ${b.body.token}` }
});
assert(offlineCallInbox.response.ok && offlineCallInbox.body.calls?.some(c => c.signal_id === offlineCallOffer.body.id && c.payload.includes('mock-offline-offer')), 'call inbox did not recover an offer while recipient WebSocket was disconnected');
const offlineCallEnd = await request('/api/calls/signal', {
  method: 'POST',
  headers: { authorization: `Bearer ${a.body.token}` },
  body: JSON.stringify({ to: b.body.user.wethaq_id, type: 'end', payload: JSON.stringify({ callId: `smoke-offline-${suffix}` }) })
});
assert(offlineCallEnd.response.status === 201, 'offline call end signal failed');
const endedOfflineInbox = await request('/api/calls/inbox', {
  headers: { authorization: `Bearer ${b.body.token}` }
});
assert(endedOfflineInbox.response.ok && !endedOfflineInbox.body.calls?.some(c => c.signal_id === offlineCallOffer.body.id), 'ended offline offer remained in call inbox');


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


// Contact deletion removes only the current user's link, not the other user's saved contact.
// Opening an existing conversation must not silently recreate a contact that the user deleted.
const contactListBeforeDelete=await request('/api/contacts',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(contactListBeforeDelete.response.ok&&contactListBeforeDelete.body.contacts?.some(c=>c.wethaq_id===b.body.user.wethaq_id),'contact missing before delete regression');
const contactDelete=await request(`/api/contacts/${encodeURIComponent(b.body.user.wethaq_id)}`,{method:'DELETE',headers:{authorization:`Bearer ${a.body.token}`}});
assert(contactDelete.response.ok&&contactDelete.body.ok&&contactDelete.body.removed===true,'authenticated contact deletion failed');
const aContactsAfterDelete=await request('/api/contacts',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(aContactsAfterDelete.response.ok&&!aContactsAfterDelete.body.contacts?.some(c=>c.wethaq_id===b.body.user.wethaq_id),'deleted contact remained in the requester’s list');
const bContactsAfterDelete=await request('/api/contacts',{headers:{authorization:`Bearer ${b.body.token}`}});
assert(bContactsAfterDelete.response.ok&&bContactsAfterDelete.body.contacts?.some(c=>c.wethaq_id===a.body.user.wethaq_id),'one-sided contact deletion changed the other account’s contact list');
const historyAfterContactDelete=await request(`/api/messages/${encodeURIComponent(b.body.user.wethaq_id)}`,{headers:{authorization:`Bearer ${a.body.token}`}});
assert(historyAfterContactDelete.response.ok&&historyAfterContactDelete.body.messages?.some(m=>m.id===sent.body.message.id),'contact deletion removed server message history');
const aContactsAfterHistory=await request('/api/contacts',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(aContactsAfterHistory.response.ok&&!aContactsAfterHistory.body.contacts?.some(c=>c.wethaq_id===b.body.user.wethaq_id),'reading a conversation recreated a deleted contact');
const unauthenticatedContactDelete=await request(`/api/contacts/${encodeURIComponent(b.body.user.wethaq_id)}`,{method:'DELETE'});
assert(unauthenticatedContactDelete.response.status===401,'unauthenticated contact deletion was accepted');

// Normal users must never reach protected administrative capabilities.
// /api/admin/structure is intentionally public: it powers the public administration board.
for (const path of ['/api/admin/role', '/api/admin/audit-log', '/api/admin/login-history', '/api/admin/position-history']) {
  const denied = await request(path, { headers: { authorization: `Bearer ${a.body.token}` } });
  assert(denied.response.status === 401 || denied.response.status === 403, `normal user reached ${path}`);
}

// Founder bootstrap and admin-code separation.
const founder = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, personalCode: founderPersonalCode, deviceKey: `founder-device-${suffix}` }) });
assert(founder.response.status === 201 && founder.body.token && founder.body.user?.wethaq_id === 'Hatem_Hussin_Al_Haj_Ramadan1995', 'founder identity bootstrap failed');

const founderCode = await request('/api/admin/founder-code', { method: 'POST', headers: { authorization: `Bearer ${founder.body.token}` } });
assert(founderCode.response.ok && typeof founderCode.body.adminCode === 'string' && founderCode.body.adminCode.length >= 8, 'founder admin code issuance failed');

const founderAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, adminCode: founderCode.body.adminCode }) });
assert(founderAdminLogin.response.ok && founderAdminLogin.body.role === 'founder' && founderAdminLogin.body.token, 'founder admin login failed');

// Sham Cash integration is manually verified by the founder; CI checks order and entitlement state only.
const shamCashAdminToken=founderAdminLogin.body.token;

// Role reactivation must emit a fresh assignment action, not leave the user with only a removal notice.
const reactivationUser=await request('/api/identity',{method:'POST',body:JSON.stringify({name:`اختبار إعادة تفعيل المنصب ${suffix}`,birthYear:1997,personalCode:'752406',deviceKey:`reactivation-device-${suffix}`})});
assert(reactivationUser.response.status===201&&reactivationUser.body.token,'role reactivation test identity failed');
const firstRoleAssignment=await request('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:reactivationUser.body.user.wethaq_id,name:`اختبار إعادة تفعيل المنصب ${suffix}`,birthYear:1997,personalCode:'752406',role:'admin_member'})});
assert(firstRoleAssignment.response.status===201,'initial role assignment for reactivation test failed');
const roleRemoval=await request('/api/admin/remove-role',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:reactivationUser.body.user.wethaq_id})});
assert(roleRemoval.response.ok,'role removal for reactivation test failed');
const secondRoleAssignment=await request('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:reactivationUser.body.user.wethaq_id,name:`اختبار إعادة تفعيل المنصب ${suffix}`,birthYear:1997,personalCode:'752406',role:'admin_member'})});
assert(secondRoleAssignment.response.status===201,'role reactivation failed');
const reactivationActions=await request('/api/me/actions',{headers:{authorization:`Bearer ${reactivationUser.body.token}`}});
assert(reactivationActions.response.ok,'could not read role reactivation actions');
assert(reactivationActions.body.actions?.filter(x=>x.action_type==='role_assigned').length>=2,'role reactivation did not emit a new assignment action');
assert(reactivationActions.body.actions?.some(x=>x.action_type==='role_removed'),'role removal action missing in reactivation test');
const reactivationAdminLogin=await request('/api/admin/login',{method:'POST',body:JSON.stringify({name:`اختبار إعادة تفعيل المنصب ${suffix}`,birthYear:1997,adminCode:secondRoleAssignment.body.adminCode})});
assert(reactivationAdminLogin.response.ok&&reactivationAdminLogin.body.role==='admin_member','reactivated admin role could not log in');
const invalidDurationBan=await request('/api/admin/rbac/ban',{method:'POST',headers:{authorization:`Bearer ${reactivationAdminLogin.body.token}`},body:JSON.stringify({wethaqId:b.body.user.wethaq_id,minutes:'abc',reason:'اختبار رفض مدة غير صالحة'})});
assert(invalidDurationBan.response.status===400&&invalidDurationBan.body.error==='invalid_ban_duration','temporary-only admin bypassed the ban-duration validation');
const zeroStringDurationBan=await request('/api/admin/rbac/ban',{method:'POST',headers:{authorization:'Bearer '+reactivationAdminLogin.body.token},body:JSON.stringify({wethaqId:b.body.user.wethaq_id,minutes:'0',reason:'اختبار المدة الرقمية النصية'})});
assert(zeroStringDurationBan.response.status===403&&zeroStringDurationBan.body.error==='permanent_ban_denied','numeric-string permanent ban duration was not parsed and capability-checked correctly');

const planSetup=await request('/api/admin/shamcash/plans',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({plans:[{role:'premium',priceSyp:12500}]})});
assert(planSetup.response.ok,'founder could not set ShamCash plan amount');
const paidPlanDirectAssign=await request('/api/admin/assign',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:b.body.user.wethaq_id,name:`مستخدم وثاق ${suffix}`,birthYear:1996,personalCode:'641205',role:'premium'})});
assert(paidPlanDirectAssign.response.status===402&&paidPlanDirectAssign.body.error==='subscription_payment_required','direct admin assignment bypassed an enabled ShamCash subscription');
const availablePlans=await request('/api/payments/shamcash/plans',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(availablePlans.response.ok&&availablePlans.body.walletAddress&&availablePlans.body.plans?.some(p=>p.role==='premium'&&Number(p.priceSyp)===12500),'ShamCash plan or receiver unavailable');
const invoice=await request('/api/payments/shamcash/orders',{method:'POST',headers:{authorization:`Bearer ${a.body.token}`},body:JSON.stringify({role:'premium'})});
assert(invoice.response.status===201&&invoice.body.paymentNote?.startsWith('WTH')&&Number(invoice.body.amountSyp)===12500,'ShamCash invoice creation failed');
const transferId=String(200000000+(Date.now()%700000000));
const paymentSubmit=await request(`/api/payments/shamcash/orders/${invoice.body.id}/submit`,{method:'POST',headers:{authorization:`Bearer ${a.body.token}`},body:JSON.stringify({transactionId:transferId})});
assert(paymentSubmit.response.ok&&paymentSubmit.body.status==='submitted','ShamCash transaction submission failed');
const orderInbox=await request('/api/admin/shamcash/orders',{headers:{authorization:`Bearer ${shamCashAdminToken}`}});
assert(orderInbox.response.ok&&orderInbox.body.orders?.some(o=>o.id===invoice.body.id&&o.transactionId===transferId),'founder could not review ShamCash transfer');
const approvePayment=await request(`/api/admin/shamcash/orders/${invoice.body.id}/decision`,{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({decision:'approve'})});
assert(approvePayment.response.ok&&approvePayment.body.status==='paid','founder ShamCash approval failed');
const duplicateApproval=await request(`/api/admin/shamcash/orders/${invoice.body.id}/decision`,{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({decision:'approve'})});
assert(duplicateApproval.response.status===409,'a ShamCash invoice was approved more than once');
const paidOrder=await request(`/api/payments/shamcash/orders/${invoice.body.id}`,{headers:{authorization:`Bearer ${a.body.token}`}});
assert(paidOrder.response.ok&&paidOrder.body.status==='paid'&&paidOrder.body.claimCode,'approved payment did not issue an admin claim code');
const secondPaidRead=await request(`/api/payments/shamcash/orders/${invoice.body.id}`,{headers:{authorization:`Bearer ${a.body.token}`}});
assert(secondPaidRead.response.ok&&secondPaidRead.body.claimCode===paidOrder.body.claimCode,'claim code was lost before explicit acknowledgement');
const claimAck=await request(`/api/payments/shamcash/orders/${invoice.body.id}/claim`,{method:'POST',headers:{authorization:`Bearer ${a.body.token}`},body:'{}'});
assert(claimAck.response.ok&&claimAck.body.claimed,'claim code acknowledgement failed');
const afterClaim=await request(`/api/payments/shamcash/orders/${invoice.body.id}`,{headers:{authorization:`Bearer ${a.body.token}`}});
assert(afterClaim.response.ok&&!afterClaim.body.claimCodeAvailable,'claimed admin code remained retrievable');
const paidAdminLogin=await request('/api/admin/login',{method:'POST',body:JSON.stringify({name:`اختبار وثاق ${suffix}`,birthYear:1995,adminCode:paidOrder.body.claimCode})});
assert(paidAdminLogin.response.ok&&paidAdminLogin.body.role==='premium','ShamCash-approved premium role could not sign in');
const premiumDirectory=await request('/api/admin/users?q='+encodeURIComponent(`اختبار وثاق ${suffix}`),{headers:{authorization:`Bearer ${paidAdminLogin.body.token}`}});
assert(premiumDirectory.response.status===403,'premium role accessed the administrative user directory');
const secondInvoice=await request('/api/payments/shamcash/orders',{method:'POST',headers:{authorization:`Bearer ${b.body.token}`},body:JSON.stringify({role:'premium'})});
assert(secondInvoice.response.status===201,'second user ShamCash invoice creation failed');
const reusedTransfer=await request(`/api/payments/shamcash/orders/${secondInvoice.body.id}/submit`,{method:'POST',headers:{authorization:`Bearer ${b.body.token}`},body:JSON.stringify({transactionId:transferId})});
assert(reusedTransfer.response.status===409&&reusedTransfer.body.error==='transaction_id_already_used','duplicate ShamCash transaction ID was accepted');
const temporaryBan=await request('/api/admin/rbac/ban',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:b.body.user.wethaq_id,minutes:5,reason:'اختبار إزالة الحظر'})});
assert(temporaryBan.response.ok,'founder could not set a temporary ban for unban regression');
const updatedBan=await request('/api/admin/rbac/ban',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:b.body.user.wethaq_id,minutes:10,reason:'تحديث مدة الحظر للاختبار'})});
assert(updatedBan.response.ok,'founder could not update an existing ban');
const bannedActionAck=await request('/api/me/actions/delivered',{method:'POST',headers:{authorization:`Bearer ${b.body.token}`},body:JSON.stringify({ids:Array.from({length:100},(_,i)=>i+1)})});
assert(bannedActionAck.response.ok&&Number(bannedActionAck.body.count)>0,'banned account could not acknowledge its own action notification delivery');
const unban=await request('/api/admin/unban',{method:'POST',headers:{authorization:`Bearer ${shamCashAdminToken}`},body:JSON.stringify({wethaqId:b.body.user.wethaq_id})});
assert(unban.response.ok&&Number(unban.body.removed)===1,'founder unban route did not parse and remove the target ban');
const banActions=await request('/api/me/actions',{headers:{authorization:`Bearer ${b.body.token}`}});
assert(banActions.response.ok,'could not read ban notification history after unban');
const banActionTypes=(banActions.body.actions||[]).map(x=>x.action_type);
assert(banActionTypes.includes('user_banned'),'initial ban notification missing');
assert(banActionTypes.includes('user_ban_updated'),'updated ban notification missing');
assert(banActionTypes.filter(x=>x==='ban_removed').length===1,'replacing a ban emitted a false unban notification');

// Complaints must be stored only in the dedicated founder inbox, never as chat messages or contacts.
const complaintText=`شكوى اختبار مستقلة ${suffix}`;
const complaintSubmit=await request('/api/complaints',{method:'POST',headers:{authorization:`Bearer ${a.body.token}`},body:JSON.stringify({message:complaintText})});
assert(complaintSubmit.response.status===201&&complaintSubmit.body.complaint_id,'complaint submission failed');
const complaintId=complaintSubmit.body.complaint_id;
const complaintInbox=await request('/api/admin/complaints',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(complaintInbox.response.ok&&complaintInbox.body.complaints?.some(c=>c.id===complaintId&&c.message===complaintText&&c.status==='open'),'complaint was not saved in founder inbox');
const complainantContacts=await request('/api/contacts',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(complainantContacts.response.ok&&!complainantContacts.body.contacts?.some(c=>c.wethaq_id===founder.body.user.wethaq_id),'submitting a complaint added founder to complainant contacts');
const founderContacts=await request('/api/contacts',{headers:{authorization:`Bearer ${founder.body.token}`}});
assert(founderContacts.response.ok&&!founderContacts.body.contacts?.some(c=>c.wethaq_id===a.body.user.wethaq_id),'submitting a complaint added complainant to founder contacts');
const complaintChat=await request(`/api/messages/${encodeURIComponent(a.body.user.wethaq_id)}`,{headers:{authorization:`Bearer ${founder.body.token}`}});
assert(complaintChat.response.ok&&!complaintChat.body.messages?.some(m=>m.body===complaintText),'complaint was also copied into founder chat');
const normalComplaintInbox=await request('/api/admin/complaints',{headers:{authorization:`Bearer ${a.body.token}`}});
assert(normalComplaintInbox.response.status===403,'normal user accessed founder complaint inbox');
const complaintResolve=await request(`/api/admin/complaints/${complaintId}/status`,{method:'POST',headers:{authorization:`Bearer ${founderAdminLogin.body.token}`},body:JSON.stringify({status:'resolved'})});
assert(complaintResolve.response.ok&&complaintResolve.body.status==='resolved','founder could not mark complaint resolved');
const resolvedInbox=await request('/api/admin/complaints',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(resolvedInbox.response.ok&&resolvedInbox.body.complaints?.some(c=>c.id===complaintId&&c.status==='resolved'),'complaint status was not persisted');

// Founder-only login history exposes stable record IDs and records deletion as a new audit event.
const loginHistoryBeforeDelete=await request('/api/admin/login-history?limit=200',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(loginHistoryBeforeDelete.response.ok&&loginHistoryBeforeDelete.body.entries?.some(e=>Number(e.id)>0),'login history does not expose record IDs');
const founderLoginRecord=loginHistoryBeforeDelete.body.entries.find(e=>e.wethaq_id===founder.body.user.wethaq_id&&Number(e.id)>0);
assert(founderLoginRecord?.id,'founder admin login history record missing');
const loginHistoryDelete=await request(`/api/admin/login-history/${founderLoginRecord.id}`,{method:'DELETE',headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(loginHistoryDelete.response.ok&&loginHistoryDelete.body.deleted,'founder login history deletion failed');

const badAdminCode = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: founderName, birthYear: founderYear, adminCode: '00000000' }) });
assert(badAdminCode.response.status === 401 && badAdminCode.body.error === 'admin_invalid_code', 'wrong admin code was accepted');

const assigneeName = `عضو إدارة ${suffix}`;
const assignee = await request('/api/identity', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-${suffix}` }) });
assert(assignee.response.status === 201 && assignee.body.user?.wethaq_id, 'admin assignee identity failed');

const assignment = await request('/api/admin/assign', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: assignee.body.user.wethaq_id, name: assigneeName, birthYear: 1998, personalCode: '842016', role: 'admin_member' }) });
assert(assignment.response.status === 201 && assignment.body.adminCode && assignment.body.role === 'admin_member', 'admin assignment failed');
assert(typeof assignment.body.adminCode === 'string' && assignment.body.adminCode.length >= 8, 'admin secret was not issued');

// Founder can remove one position-history entry and one audit entry after explicit UI confirmation.
const positionHistoryBeforeDelete=await request('/api/admin/position-history?limit=200',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(positionHistoryBeforeDelete.response.ok,'founder position history was not accessible');
const assignmentHistory=positionHistoryBeforeDelete.body.entries?.find(e=>e.wethaq_id===assignee.body.user.wethaq_id&&e.role==='admin_member');
assert(assignmentHistory?.id,'assignment history entry missing stable ID');
const positionDelete=await request(`/api/admin/position-history/${assignmentHistory.id}`,{method:'DELETE',headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(positionDelete.response.ok&&positionDelete.body.deleted,'founder position history deletion failed');
const positionHistoryAfterDelete=await request('/api/admin/position-history?limit=200',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(positionHistoryAfterDelete.response.ok&&!positionHistoryAfterDelete.body.entries?.some(e=>e.id===assignmentHistory.id),'deleted position history entry remained visible');
const auditBeforeDelete=await request('/api/admin/audit-log',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(auditBeforeDelete.response.ok&&auditBeforeDelete.body.logs?.length,'founder audit log missing');
const assignmentAudit=auditBeforeDelete.body.logs.find(e=>e.action==='assign'&&Number(e.target_user_id)===Number(assignee.body.user.id));
assert(assignmentAudit?.id,'assignment audit entry missing stable ID');
const auditDelete=await request(`/api/admin/audit-log/${assignmentAudit.id}`,{method:'DELETE',headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(auditDelete.response.ok&&auditDelete.body.deleted,'founder audit entry deletion failed');
const auditAfterDelete=await request('/api/admin/audit-log',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(auditAfterDelete.response.ok&&!auditAfterDelete.body.logs?.some(e=>e.id===assignmentAudit.id)&&auditAfterDelete.body.logs?.some(e=>e.action==='audit_log_deleted'),'audit deletion was not hidden or was not itself audited');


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

const assigneeAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, adminCode: assignment.body.adminCode }) });
assert(assigneeAdminLogin.response.ok && assigneeAdminLogin.body.role === 'admin_member' && assigneeAdminLogin.body.token, 'assigned admin login failed');

const assigneePersonalLogin = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-login-${suffix}` }) });
assert(assigneePersonalLogin.response.ok && assigneePersonalLogin.body.token && assigneePersonalLogin.body.user?.wethaq_id === assignee.body.user.wethaq_id, 'personal login broke after admin promotion');

const unauthorizedAdminRole = await request('/api/admin/role', { headers: { authorization: `Bearer ${a.body.token}` } });
assert(unauthorizedAdminRole.response.status === 403, 'normal user accessed admin role endpoint');

const memberStructure = await request('/api/admin/structure', { headers: { authorization: `Bearer ${assigneeAdminLogin.body.token}` } });
assert(memberStructure.response.ok && Array.isArray(memberStructure.body.roles), 'public structure stopped working for admin member');
const publicAdminMemberRole=memberStructure.body.roles.find(r=>r.role==='admin_member');
assert(publicAdminMemberRole&&Array.isArray(publicAdminMemberRole.permissions)&&publicAdminMemberRole.permissions.includes('الحظر المؤقت للمستخدمين'),'public structure omitted role permissions');
assert(Number.isSafeInteger(publicAdminMemberRole.priceSyp)&&typeof publicAdminMemberRole.subscriptionEnabled==='boolean','public structure omitted current subscription pricing metadata');
const memberAudit = await request('/api/admin/audit-log', { headers: { authorization: `Bearer ${assigneeAdminLogin.body.token}` } });
assert(memberAudit.response.status === 403, 'admin_member received protected audit access');
const memberComplaintInbox=await request('/api/admin/complaints',{headers:{authorization:`Bearer ${assigneeAdminLogin.body.token}`}});
assert(memberComplaintInbox.response.status===403,'admin_member accessed founder complaint inbox');
const loginHistoryForMember=await request('/api/admin/login-history?limit=200',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(loginHistoryForMember.response.ok&&Array.isArray(loginHistoryForMember.body.entries)&&loginHistoryForMember.body.entries.length>0,'founder login history unavailable for permission test');
const memberAdminLoginRecord=loginHistoryForMember.body.entries[0];
assert(memberAdminLoginRecord?.id,'login history record ID missing for permission test');
const forbiddenLogDelete=await request(`/api/admin/login-history/${memberAdminLoginRecord.id}`,{method:'DELETE',headers:{authorization:`Bearer ${assigneeAdminLogin.body.token}`}});
assert(forbiddenLogDelete.response.status===403,'admin_member deleted founder history record');
const forbiddenComplaintStatus=await request(`/api/admin/complaints/${complaintId}/status`,{method:'POST',headers:{authorization:`Bearer ${assigneeAdminLogin.body.token}`},body:JSON.stringify({status:'resolved'})});
assert(forbiddenComplaintStatus.response.status===403,'admin_member modified founder complaint');

for (const role of ['admin_member', 'premium', 'supervisor']) {
  const protectedAttempt = await request('/api/admin/assign', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: founder.body.user.wethaq_id, role }) });
  assert(protectedAttempt.response.status === 403 && protectedAttempt.body.error === 'founder_protected', `founder protection failed for assign:${role}`);
}

const removal = await request('/api/admin/remove-role', { method: 'POST', headers: { authorization: `Bearer ${founderAdminLogin.body.token}` }, body: JSON.stringify({ wethaqId: assignee.body.user.wethaq_id }) });
assert(removal.response.ok && removal.body.ok === true, 'admin role removal failed');

const removedAdminLogin = await request('/api/admin/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, adminCode: assignment.body.adminCode }) });
assert(removedAdminLogin.response.status === 401 || removedAdminLogin.response.status === 403, 'removed admin secret still authenticated');

const personalAfterRemoval = await request('/api/login', { method: 'POST', body: JSON.stringify({ name: assigneeName, birthYear: 1998, personalCode: '842016', deviceKey: `admin-device-after-removal-${suffix}` }) });
assert(personalAfterRemoval.response.ok && personalAfterRemoval.body.token, 'personal login failed after admin role removal');

const complaintDelete=await request(`/api/admin/complaints/${complaintId}`,{method:'DELETE',headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(complaintDelete.response.ok&&complaintDelete.body.deleted,'founder complaint deletion failed');
const complaintInboxAfterDelete=await request('/api/admin/complaints',{headers:{authorization:`Bearer ${founderAdminLogin.body.token}`}});
assert(complaintInboxAfterDelete.response.ok&&!complaintInboxAfterDelete.body.complaints?.some(c=>c.id===complaintId),'deleted complaint remained in founder inbox');

console.log('WETHAQ_REALTIME_MESSAGE_LATENCY_MS=' + realtimeMessageLatencyMs);
console.log('WETHAQ_CALL_SIGNAL_LATENCY_MS=' + callSignalLatencyMs);
console.log('WETHAQ_SMOKE_TEST_OK');
