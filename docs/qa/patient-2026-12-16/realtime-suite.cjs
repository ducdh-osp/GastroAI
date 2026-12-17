const fs = require('node:fs');
const assert = require('node:assert/strict');
const { chromium } = require(process.env.QA_PLAYWRIGHT || 'C:/Users/ACER/AppData/Local/npm-cache/_npx/e41f203b7505f1fb/node_modules/playwright');
const { a, b, vnToday } = JSON.parse(fs.readFileSync('be/target/patient-qa/accounts.json'));
const results = []; const wait = ms => new Promise(r => setTimeout(r, ms));
async function req(method, url, body, token = a.token) {
  const r = await fetch('http://localhost:8091/api/v1' + url, { method, headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' }, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await r.text(); let data; try { data = JSON.parse(text); } catch { data = text; } return { status: r.status, data };
}
async function check(id, fn) { try { const details = await fn(); results.push({ id, result: 'PASS', details }); } catch(e) { results.push({ id, result: 'FAIL', error: e.message, actual: e.actual }); } }
(async () => {
  const browser = await chromium.launch({ headless: true, executablePath: 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
  const page = await browser.newPage(); await page.goto('http://localhost:5181/login');
  try {
    await page.evaluate(() => {
      window.qaSockets = {};
      window.qaOpen = (key, token) => new Promise(resolve => {
        const record = { socket: new WebSocket('ws://localhost:8091/ws/patient/websocket?access_token=' + encodeURIComponent(token)), messages: [], closed: false };
        window.qaSockets[key] = record;
        const timer = setTimeout(() => resolve(false), 4000);
        record.socket.onopen = () => record.socket.send('CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\n\n\0');
        record.socket.onmessage = event => { record.messages.push(event.data); if (event.data.startsWith('CONNECTED')) { clearTimeout(timer); resolve(true); } };
        record.socket.onclose = () => { record.closed = true; clearTimeout(timer); resolve(false); };
        record.socket.onerror = () => { clearTimeout(timer); resolve(false); };
      });
    });
    const userId = JSON.parse(Buffer.from(a.token.split('.')[1], 'base64url')).sub;
    const bId = JSON.parse(Buffer.from(b.token.split('.')[1], 'base64url')).sub;
    const fresh = (await req('POST', '/auth/login', { email: a.email, password: a.password }, '')).data.token;
    await check('WS authenticated own channel connection', async () => {
      assert.equal(await page.evaluate(t => window.qaOpen('own', t), fresh), true);
      await page.evaluate(id => window.qaSockets.own.socket.send('SUBSCRIBE\nid:own\ndestination:/topic/notifications/patient/' + id + '\n\n\0'), userId);
      await wait(200); assert.equal(await page.evaluate(() => window.qaSockets.own.closed), false);
    });
    for (const [key, token] of [['missing', ''], ['tampered', a.token.slice(0, -6) + 'abcdef']]) await check('WS rejects ' + key + ' token', async () => assert.equal(await page.evaluate(({ key, token }) => window.qaOpen(key, token), { key, token }), false));
    for (const [key, destination] of [['foreign', '/topic/notifications/patient/' + bId], ['admin', '/topic/notifications/admin']]) await check('WS rejects ' + key + ' subscription', async () => {
      assert.equal(await page.evaluate(({ key, token }) => window.qaOpen(key, token), { key, token: a.token }), true);
      await page.evaluate(({ key, destination }) => window.qaSockets[key].socket.send('SUBSCRIBE\nid:test\ndestination:' + destination + '\n\n\0'), { key, destination });
      await wait(300); assert.ok(await page.evaluate(k => window.qaSockets[k].closed || window.qaSockets[k].messages.some(x => x.startsWith('ERROR')), key));
    });
    await check('WS prevents client publishing messages', async () => {
      assert.equal(await page.evaluate(t => window.qaOpen('sender', t), a.token), true);
      await page.evaluate(id => window.qaSockets.sender.socket.send('SEND\ndestination:/topic/notifications/patient/' + id + '\ncontent-type:application/json\n\n{}\0'), userId);
      await wait(300); assert.ok(await page.evaluate(() => window.qaSockets.sender.closed || window.qaSockets.sender.messages.some(x => x.startsWith('ERROR'))));
    });
    const settings = (await req('GET', '/patient/notifications/settings')).data;
    await req('PUT', '/patient/notifications/settings', { ...settings, medicationReminderEnabled: true });
    async function trigger() {
      const m = await req('POST', '/patient/medications', { medicineName: 'QA websocket ' + Date.now(), timesOfDay: ['00:01'], startDate: vnToday, endDate: vnToday, active: true });
      assert.equal(m.status, 200); assert.equal((await req('POST', '/patient/medications/check-due')).status, 200); await wait(500); return m.data.id;
    }
    await check('WS receives real medication notification', async () => {
      const id = await trigger(); const matches = await page.evaluate(id => window.qaSockets.own.messages.filter(x => x.startsWith('MESSAGE') && x.includes('"sourceId":' + id)), id);
      assert.ok(matches.length > 0); return { medicationId: id, received: matches.length };
    });
    await check('WS logout invalidates existing connection', async () => {
      assert.equal((await req('POST', '/auth/logout', undefined, fresh)).status, 204);
      assert.equal((await req('GET', '/patient/medical-profile', undefined, fresh)).status, 401);
      const id = await trigger(); const state = await page.evaluate(id => ({ closed: window.qaSockets.own.closed, messagesAfterLogout: window.qaSockets.own.messages.filter(x => x.startsWith('MESSAGE') && x.includes('"sourceId":' + id)).length }), id);
      assert.equal(state.messagesAfterLogout, 0, JSON.stringify(state)); assert.equal(state.closed, true, JSON.stringify(state));
    });
    await check('WS revoked token cannot reconnect', async () => assert.equal(await page.evaluate(t => window.qaOpen('revoked', t), fresh), false));
    await req('PUT', '/patient/notifications/settings', settings);
    const notes = (await req('GET', '/patient/notifications')).data.items;
    const alert = notes.find(x => x.sourceType === 'TRIAGE_ALERT');
    if (alert) {
      await check('TRIAGE foreign check-in denied', async () => assert.equal((await req('POST', '/patient/triage-alerts/' + alert.sourceId + '/check-in', { response: 'SAFE' }, b.token)).status, 404));
      await check('TRIAGE check-in invalid response', async () => assert.equal((await req('POST', '/patient/triage-alerts/' + alert.sourceId + '/check-in', { response: 'INVALID' })).status, 400));
      await check('TRIAGE patient safe closes alert and repeated check-in idempotent', async () => {
        assert.equal((await req('POST', '/patient/triage-alerts/' + alert.sourceId + '/check-in', { response: 'SAFE' })).status, 200);
        const again = await req('POST', '/patient/triage-alerts/' + alert.sourceId + '/check-in', { response: 'SAFE' }); assert.equal(again.status, 200); assert.equal(again.data.alreadyClosed, true);
      });
    } else results.push({ id: 'TRIAGE check-in integration', result: 'BLOCKED', error: 'No TRIAGE_ALERT notification in first page' });
    await check('AUTH repeated incorrect password locks account', async () => {
      const statuses = []; let last;
      for (let i = 0; i < 6; i++) { last = await req('POST', '/auth/login', { email: b.email, password: 'Wrong!123' }, ''); statuses.push(last.status); }
      assert.ok(statuses.includes(423)); assert.ok(last.data.lockedUntil); return { statuses };
    });
  } finally { await browser.close(); fs.writeFileSync('docs/qa/patient-2026-12-16/realtime-results.json', JSON.stringify({ date: new Date().toISOString(), results }, null, 2)); console.log(JSON.stringify(results)); }
})().catch(e => { console.error(e.message); process.exitCode = 1; });
