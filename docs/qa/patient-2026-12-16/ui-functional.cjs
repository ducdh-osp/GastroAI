const fs = require('node:fs');
const assert = require('node:assert/strict');
const path = require('node:path');
const { chromium } = require(process.env.QA_PLAYWRIGHT || 'C:/Users/ACER/AppData/Local/npm-cache/_npx/e41f203b7505f1fb/node_modules/playwright');
const out = path.resolve('be/target/patient-qa');
const { a } = JSON.parse(fs.readFileSync(path.join(out, 'accounts.json')));
const base = 'http://localhost:5181';
const api = 'http://localhost:8091/api/v1';
const results = [];
const delay = ms => new Promise(r => setTimeout(r, ms));
async function request(method, url, body, token = a.token) {
  const r = await fetch(api + url, { method, headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' }, body: body === undefined ? undefined : JSON.stringify(body) });
  const raw = await r.text(); let data; try { data = JSON.parse(raw); } catch { data = raw; }
  return { status: r.status, data };
}
(async () => {
  const browser = await chromium.launch({ headless: true, executablePath: 'C:/Program Files/Google/Chrome/Application/chrome.exe' });
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } });
  const page = await context.newPage(); page.setDefaultTimeout(8000);
  const pageErrors = []; let activeCase = ''; page.on('pageerror', e => pageErrors.push({ case: activeCase, message: e.message, stack: e.stack }));
  async function test(id, fn) {
    activeCase = id;
    try { const details = await fn(); results.push({ id, result: 'PASS', details }); }
    catch (e) { results.push({ id, result: 'FAIL', error: e.message, actual: e.actual }); await page.screenshot({ path: path.join(out, id.replace(/[^a-z0-9]/gi, '-') + '.png'), fullPage: true }).catch(() => {}); }
  }
  try {
    await test('UI login form validation and real login', async () => {
      await page.goto(base + '/login'); await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
      await page.getByText('Nhập email', { exact: true }).waitFor();
      await page.getByLabel('Email', { exact: true }).fill(a.email); await page.getByLabel('Mật khẩu', { exact: true }).fill(a.password);
      await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click(); await page.waitForURL(base + '/');
    });
    await test('UI profile decimal round trip', async () => {
      await page.goto(base + '/medical-profile'); await page.getByLabel('Cân nặng (kg)').fill('67.5');
      const saved = page.waitForResponse(r => r.url().endsWith('/patient/medical-profile') && r.request().method() === 'PUT');
      await page.getByRole('button', { name: 'Cập nhật hồ sơ', exact: true }).click(); const r = await saved;
      assert.equal(r.status(), 200); await page.getByText('Đã lưu hồ sơ bệnh lý.', { exact: true }).waitFor();
      const beforeReload = await page.getByLabel('Cân nặng (kg)').inputValue();
      await page.reload(); await page.getByRole('button', { name: 'Cập nhật hồ sơ', exact: true }).waitFor();
      const afterReload = await page.getByLabel('Cân nặng (kg)').inputValue();
      assert.equal(afterReload, '67.5', `before reload=${beforeReload}; after reload=${afterReload}`);
    });
    await test('UI food required field create edit delete restore XSS', async () => {
      await page.goto(base + '/food-diary'); await page.getByRole('button', { name: 'Thêm bữa ăn' }).click();
      let modal = page.getByRole('dialog'); await modal.getByRole('button', { name: 'Thêm', exact: true }).click();
      await modal.getByText('Nhập món đã ăn', { exact: true }).waitFor();
      const name = 'QA UI food ' + Date.now(); await modal.getByLabel('Món ăn', { exact: true }).fill(name);
      await modal.getByLabel('Ghi chú', { exact: true }).fill('<img src=x onerror=alert(1)>');
      let response = page.waitForResponse(r => r.url().endsWith('/patient/food-diary') && r.request().method() === 'POST');
      await modal.getByRole('button', { name: 'Thêm', exact: true }).click(); assert.equal((await response).status(), 200);
      await page.getByRole('button', { name: 'Sửa ' + name, exact: true }).click(); modal = page.getByRole('dialog');
      await modal.getByLabel('Món ăn', { exact: true }).fill(name + ' updated');
      response = page.waitForResponse(r => r.url().includes('/patient/food-diary/') && r.request().method() === 'PUT');
      await modal.getByRole('button', { name: 'Lưu thay đổi' }).click(); assert.equal((await response).status(), 200);
      await page.getByRole('button', { name: 'Xoá ' + name + ' updated', exact: true }).click();
      response = page.waitForResponse(r => r.url().includes('/patient/food-diary/') && r.request().method() === 'DELETE');
      await page.getByRole('button', { name: 'Chuyển vào thùng rác', exact: true }).click(); assert.equal((await response).status(), 204);
      await page.getByRole('button', { name: 'Hoàn tác', exact: true }).click();
      await page.getByRole('button', { name: 'Sửa ' + name + ' updated', exact: true }).waitFor();
      assert.equal(await page.locator('img[src="x"]').count(), 0);
    });
    await test('UI Bristol validation and create', async () => {
      await page.goto(base + '/bristol'); await page.getByRole('button', { name: /Ghi nhận mới/ }).click();
      const modal = page.getByRole('dialog'); await modal.getByRole('button', { name: 'Ghi nhận', exact: true }).click();
      await modal.getByText('Chọn 1 mức', { exact: true }).waitFor();
      await modal.getByRole('radio').nth(3).check(); const note = 'QA UI Bristol ' + Date.now();
      await modal.getByLabel('Ghi chú', { exact: true }).fill(note);
      const response = page.waitForResponse(r => r.url().endsWith('/patient/bristol-logs') && r.request().method() === 'POST');
      await modal.getByRole('button', { name: 'Ghi nhận', exact: true }).click(); const r = await response;
      assert.equal(r.status(), 200); assert.equal((await r.json()).bristolType, 4); await page.getByText(note, { exact: true }).waitFor();
    });
    await test('UI medication validation create confirm pause', async () => {
      await page.goto(base + '/medications'); await page.getByRole('button', { name: /Thêm lịch nhắc/ }).click();
      const modal = page.getByRole('dialog'); await modal.getByRole('button', { name: 'Thêm', exact: true }).click();
      await modal.getByText('Nhập tên thuốc', { exact: true }).waitFor(); const name = 'QA UI medicine ' + Date.now();
      await modal.getByLabel('Tên thuốc', { exact: true }).fill(name); await modal.getByLabel('Tên thuốc', { exact: true }).press('Enter');
      await modal.getByLabel('Liều lượng', { exact: true }).fill('QA dose');
      let response = page.waitForResponse(r => r.url().endsWith('/patient/medications') && r.request().method() === 'POST');
      await modal.getByRole('button', { name: 'Thêm', exact: true }).click(); const created = await response;
      assert.equal(created.status(), 200); const med = await created.json();
      const row = page.getByRole('row').filter({ has: page.getByText(name, { exact: true }) });
      response = page.waitForResponse(r => r.url().endsWith('/medications/' + med.id + '/confirmations') && r.request().method() === 'POST');
      await row.getByRole('button', { name: /Uống 08:00$/ }).click(); assert.equal((await response).status(), 200);
      await row.getByRole('button', { name: /08:00 đã uống$/ }).waitFor(); assert.equal(await row.getByRole('button', { name: /08:00 đã uống$/ }).isDisabled(), true);
      response = page.waitForResponse(r => r.url().includes('/medications/' + med.id) && r.request().method() === 'PUT');
      await row.getByRole('switch', { name: 'Bật nhắc ' + name, exact: true }).click(); assert.equal((await response).status(), 200);
      await page.reload(); assert.equal(await page.getByRole('switch', { name: 'Bật nhắc ' + name, exact: true }).getAttribute('aria-checked'), 'false');
    });
    await test('UI triage five step mild assessment persisted', async () => {
      await page.goto(base + '/symptom-assessment'); const next = page.getByRole('button', { name: 'Tiếp tục', exact: true });
      await next.click(); await next.click(); await page.getByText(/Vui lòng chọn triệu chứng/).waitFor();
      await page.getByRole('button', { name: /Đầy bụng Chướng bụng/ }).click(); await next.click();
      await page.getByRole('button', { name: 'Dưới 24 giờ', exact: true }).click(); await page.getByRole('button', { name: 'Người trưởng thành', exact: true }).click(); await next.click();
      await page.getByRole('button', { name: 'Nhẹ Cảm giác triệu chứng ở mức nhẹ', exact: true }).click();
      await page.getByRole('button', { name: 'Không ảnh hưởng Sinh hoạt như thường ngày', exact: true }).click(); await next.click();
      await page.getByRole('button', { name: 'Không thay đổi', exact: true }).click();
      const response = page.waitForResponse(r => r.url().endsWith('/patient/triage/assessments') && r.request().method() === 'POST');
      await page.getByRole('button', { name: 'Xem kết quả', exact: true }).click(); const r = await response;
      const data = await r.json(); assert.equal(data.severityLevel, 'MILD'); assert.ok(data.id > 0);
      await page.getByText('Mức đánh giá:', { exact: false }).waitFor();
      const history = await request('GET', '/patient/triage/assessments'); assert.ok(history.data.some(x => x.id === data.id));
    });
    await test('UI triage immediate warning shortcut', async () => {
      await page.goto(base + '/symptom-assessment');
      await page.getByRole('checkbox', { name: 'Nôn ra máu hoặc chất nôn như bã cà phê', exact: true }).check();
      await page.getByRole('button', { name: 'Xem hướng dẫn cấp cứu ngay', exact: true }).click();
      await page.getByText('Cần cấp cứu ngay', { exact: true }).waitFor();
      assert.equal(await page.locator('a[href="tel:115"]').count(), 1);
      assert.ok((await page.locator('body').innerText()).includes('bản xem nhanh này chưa được lưu vào hồ sơ'));
    });
    await test('UI chat second question stops first and survives reload', async () => {
      await page.goto(base + '/chat'); const input = page.getByRole('textbox', { name: 'Nội dung câu hỏi', exact: true });
      const tag = Date.now(); const first = 'QA_SLOW UI ' + tag; const second = 'QA latest UI ' + tag;
      await input.fill(first); await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click(); await delay(450);
      assert.equal(await input.isEnabled(), true); await input.fill(second); await page.getByRole('button', { name: 'Gửi câu hỏi', exact: true }).click();
      await page.getByText('Đã dừng do gửi câu hỏi mới', { exact: false }).first().waitFor();
      await page.getByText('QA: ' + second + '. Phản hồi kiểm thử; không phải tư vấn y khoa.', { exact: true }).waitFor({ timeout: 20000 });
      await page.screenshot({ path: path.join(out, 'ui-chat-interrupt-real.png'), fullPage: true });
      const sessions = await request('GET', '/chat/sessions');
      const session = sessions.data.sessions.find(x => x.title?.includes(String(tag))); assert.ok(session, 'find created session');
      const messages = (await request('GET', '/chat/sessions/' + session.id)).data;
      assert.ok(messages.some(x => x.status === 'stopped')); assert.ok(messages.some(x => x.content.includes(second) && x.sender === 'assistant' && x.status === 'sent'));
      await page.reload(); await input.waitFor();
      await page.getByRole('complementary', { name: 'Lịch sử phiên trò chuyện' }).getByText(new RegExp(String(tag))).first().click();
      await page.getByText('Đã dừng do gửi câu hỏi mới', { exact: false }).first().waitFor();
      await page.getByText('QA: ' + second + '. Phản hồi kiểm thử; không phải tư vấn y khoa.', { exact: true }).waitFor();
      return { sessionId: session.id, statuses: messages.map(x => x.status) };
    });
    await test('UI GIF attachment accepted by picker should send', async () => {
      await page.goto(base + '/chat');
      await page.locator('input[type=file]').setInputFiles({ name: 'qa.gif', mimeType: 'image/gif', buffer: Buffer.from('R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7', 'base64') });
      await page.getByRole('button', { name: 'Xóa tệp qa.gif', exact: true }).waitFor();
      await page.getByRole('textbox', { name: 'Nội dung câu hỏi' }).fill('QA file GIF');
      const response = page.waitForResponse(r => r.url().includes('/chat/messages/stream-with-attachments'));
      await page.getByRole('button', { name: 'Gửi câu hỏi' }).click(); const r = await response;
      assert.equal(r.status(), 200, `UI accepted GIF but API status=${r.status()}`);
    });
    await test('UI revoked session prompts login', async () => {
      const login = await request('POST', '/auth/login', { email: a.email, password: a.password }, '');
      const token = login.data.token; assert.ok(token); assert.equal((await request('POST', '/auth/logout', undefined, token)).status, 204);
      const other = await browser.newContext();
      try {
        await other.addInitScript(auth => localStorage.setItem('gastroai.auth', JSON.stringify(auth)), { token, email: a.email, fullName: 'QA revoked' });
        const p = await other.newPage(); await p.goto(base + '/medical-profile'); await delay(1500);
        await p.screenshot({ path: path.join(out, 'ui-revoked-session.png'), fullPage: true });
        const body = await p.locator('body').innerText(); assert.ok(p.url().endsWith('/login') || /phiên.*hết hạn|đăng nhập lại/i.test(body), '401 leaves protected UI without login recovery guidance');
      } finally { await other.close(); }
    });
    await test('UI no uncaught JavaScript errors', async () => assert.deepEqual(pageErrors, []));
  } finally {
    await browser.close(); fs.writeFileSync('docs/qa/patient-2026-12-16/ui-functional-results.json', JSON.stringify({ date: new Date().toISOString(), results }, null, 2));
    console.log(JSON.stringify(results));
  }
})().catch(e => { console.error(e.message); process.exitCode = 1; });
