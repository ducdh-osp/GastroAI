// Run against a fresh QA schema after rebasing onto origin/dev and renumbering V71 -> V73.
const fs = require('node:fs');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const { chromium } = require(process.env.QA_PLAYWRIGHT || 'C:/Users/ACER/AppData/Local/npm-cache/_npx/e41f203b7505f1fb/node_modules/playwright');
const base = 'http://localhost:8091/api/v1';
const results = []; let token; let browser;
const wait = ms => new Promise(r => setTimeout(r, ms));
async function request(method, path, body, expected) {
  const response = await fetch(base + path, { method, headers: { ...(token ? { Authorization: 'Bearer ' + token } : {}), 'Content-Type': 'application/json' }, body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(20000) });
  assert.equal(response.status, expected, method + ' ' + path);
  const raw = await response.text(); try { return JSON.parse(raw); } catch { return raw; }
}
async function test(id, fn) { try { const details = await fn(); results.push({ id, result: 'PASS', details }); return details; } catch(e) { results.push({ id, result: 'FAIL', error: e.message }); throw e; } }
(async () => {
  const email = 'qa.sync.' + Date.now() + '@example.test'; const password = 'QaSync!2026';
  await test('SYNC register', () => request('POST', '/auth/register', { email, password, fullName: 'QA Sync' }, 201));
  await test('SYNC verify captured email', async () => {
    let verification;
    for (let i = 0; i < 30 && !verification; i++) {
      const mails = await (await fetch('http://127.0.0.1:8092/__mails')).json(); const mail = mails.filter(x => x.to.includes(email) && x.raw.includes('verify-email')).at(-1);
      if (mail) { const raw = mail.raw.replace(/=\r?\n/g, '').replace(/=([0-9a-f]{2})/ig, (_, h) => String.fromCharCode(parseInt(h, 16))); verification = decodeURIComponent(raw.match(/[?&]token=([^"\s<>]+)/)[1]); }
      else await wait(300);
    }
    assert.ok(verification); await request('POST', '/auth/verify-email', { token: verification }, 200);
  });
  await test('SYNC login', async () => { token = (await request('POST', '/auth/login', { email, password }, 200)).token; assert.ok(token); });
  for (const path of ['/patient/medical-profile', '/patient/notifications', '/articles', '/faqs']) await test('SYNC GET ' + path, async () => { await request('GET', path, undefined, 200); });
  let session;
  await test('SYNC idempotent session bootstrap', async () => {
    const body = { clientConversationId: crypto.randomUUID(), content: 'QA sync bootstrap' };
    session = (await request('POST', '/chat/sessions', body, 200)).sessionId;
    assert.equal((await request('POST', '/chat/sessions', body, 200)).sessionId, session);
  });
  await test('SYNC SSE response and history', async () => {
    const response = await request('POST', '/chat/messages/stream', { sessionId: session, content: 'QA sync stream', clientRequestId: crypto.randomUUID() }, 200);
    assert.ok(response.includes('event:done'));
    const history = await request('GET', '/chat/sessions/' + session, undefined, 200); assert.equal(history.length, 2); assert.equal(history[1].status, 'sent');
  });
  browser = await chromium.launch({ headless: true, executablePath: 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } });
  await context.addInitScript(auth => localStorage.setItem('gastroai.auth', JSON.stringify(auth)), { token, email, fullName: 'QA Sync' });
  const page = await context.newPage(); const errors = []; page.on('pageerror', e => errors.push(e.message));
  await test('SYNC UI interruption persisted after reload', async () => {
    await page.goto('http://localhost:5181/chat'); const input = page.getByRole('textbox', { name: 'Nội dung câu hỏi', exact: true });
    const stamp = Date.now(); const first = 'QA_SLOW sync ' + stamp; const second = 'QA latest sync ' + stamp;
    await input.fill(first); await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click(); await wait(450);
    assert.equal(await input.isEnabled(), true); await input.fill(second); await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click();
    await page.getByText('Đã dừng do gửi câu hỏi mới', { exact: false }).first().waitFor();
    const answer = 'QA: ' + second + '. Phản hồi kiểm thử; không phải tư vấn y khoa.';
    await page.getByText(answer, { exact: true }).waitFor({ timeout: 20000 });
    const sessions = await request('GET', '/chat/sessions', undefined, 200); const saved = sessions.sessions.find(x => x.title.includes(String(stamp))); assert.ok(saved);
    const messages = await request('GET', '/chat/sessions/' + saved.id, undefined, 200); assert.deepEqual(messages.map(x => x.status), ['sent', 'stopped', 'sent', 'sent']);
    await page.reload(); await page.getByRole('complementary', { name: 'Lịch sử phiên trò chuyện' }).getByText(new RegExp(String(stamp))).first().click();
    await page.getByText(answer, { exact: true }).waitFor(); await page.getByText('Đã dừng do gửi câu hỏi mới', { exact: false }).first().waitFor();
    await page.screenshot({ path: 'be/target/patient-qa-sync/chat-interrupt-post-sync.png', fullPage: true });
  });
  await test('SYNC UI no uncaught errors', async () => assert.deepEqual(errors, []));
  await test('SYNC logout revokes API token', async () => { await request('POST', '/auth/logout', undefined, 204); await request('GET', '/patient/medical-profile', undefined, 401); });
})().catch(e => { console.error(e.message); process.exitCode = 1; }).finally(async () => {
  if (browser) await browser.close();
  fs.writeFileSync('docs/qa/patient-2026-12-16/post-sync-smoke-results.json', JSON.stringify({ date: new Date().toISOString(), results }, null, 2));
  console.log(JSON.stringify(results));
});
