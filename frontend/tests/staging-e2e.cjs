// Real Playwright browser tests. No API route interception and no synthetic nutrition values.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const cfg = JSON.parse(fs.readFileSync(process.env.FOODAI_E2E_CONFIG, 'utf8'));
if (cfg.database !== 'foodai_staging' || !cfg.backend.startsWith('http://127.0.0.1:')) throw Error('Unsafe E2E config');
const cases = [], diagnostics = { console: [], failedRequests: [], apiErrors: [], expectedNegative: [] };
const out = { runId: cfg.runId, database: cfg.database, aiMode: cfg.aiMode, cases, diagnostics };
let browser, context, page, unknownMeal, replay, accountB;
const password = require('node:crypto').randomBytes(24).toString('base64url')+'aA1!';
const userA = `browser-a-${cfg.runId}@example.invalid`, userB = `browser-b-${cfg.runId}@example.invalid`;
out.userA = userA; out.userB = userB;
function monitor(p) {
    p.on('console', m => { if (m.type() === 'error') diagnostics.console.push({ text: m.text(), url: m.location().url }); });
    p.on('pageerror', e => diagnostics.console.push({ text: e.message, kind: 'pageerror' }));
    p.on('requestfailed', r => diagnostics.failedRequests.push({ url: r.url(), error: r.failure()?.errorText }));
    p.on('response', r => { if (r.url().startsWith(cfg.backend) && r.status() >= 400)
        diagnostics.apiErrors.push({ url: r.url(), method: r.request().method(), status: r.status() }); });
}
async function shot(name, p = page) { if (p && !p.isClosed()) await p.screenshot({ path: path.join(cfg.artifacts, name + '.png'), fullPage: true }); }
async function step(name, fn, dependencies = true) {
    if (!dependencies) { cases.push({ name, status: 'SKIP', reason: 'A required earlier step failed' }); return false; }
    try { await fn(); cases.push({ name, status: 'PASS' }); console.log('PASS ' + name); return true; }
    catch (e) { cases.push({ name, status: 'FAIL', error: e.message }); console.log('FAIL ' + name + ': ' + e.message); await shot('failure-' + cases.length); return false; }
    finally { fs.writeFileSync(path.join(cfg.artifacts, 'results.json'), JSON.stringify(out, null, 2)); }
}
async function registerAndLogin(p, email) {
    await p.goto(cfg.frontend, { waitUntil: 'domcontentloaded' });
    await p.locator('[data-action="auth-register"]').click();
    const form = p.locator('form[data-auth-form="auth-register"]');
    await form.locator('[name="name"]').fill('E2E QA Fixture ' + cfg.runId.slice(0, 8));
    await form.locator('[name="email"]').fill(email);
    await form.locator('[name="password"]').fill(password);
    await form.locator('[name="confirm"]').fill(password);
    await form.locator('[type="checkbox"]').check();
    const [registered] = await Promise.all([
        p.waitForResponse(r => r.url() === cfg.backend + '/api/v1/auth/register' && r.request().method() === 'POST'),
        form.locator('[type="submit"]').click()
    ]);
    assert.equal(registered.status(), 201, 'Registration failed');
    const cors = (await registered.allHeaders())['access-control-allow-origin'];
    assert.equal(cors, cfg.frontend, 'CORS origin is not the real frontend origin');
    const login = p.locator('form[data-auth-form="auth-login"]');
    await login.locator('[name="email"]').fill(email); await login.locator('[name="password"]').fill(password);
    const [logged] = await Promise.all([
        p.waitForResponse(r => r.url() === cfg.backend + '/api/v1/auth/login' && r.request().method() === 'POST'),
        login.locator('[type="submit"]').click()
    ]);
    assert.equal(logged.status(), 200);
    await p.waitForFunction(() => state.authenticated && state.view === 'dashboard' && !state.dashboardLoading);
    assert.ok(await p.evaluate(() => Boolean(localStorage.getItem('foodai-token'))));
}
async function upload() {
    await page.locator('[data-action="recognition-upload"]').first().click();
    await page.locator('#food-file').setInputFiles(cfg.fixture);
    await page.waitForFunction(() => state.recognitionSession?.sessionId && !state.recognitionLoading);
    for (let i = 0; i < 25; i++) {
        const stateNow = await page.evaluate(() => ({ status: state.recognitionSession?.status, view: state.view }));
        if (stateNow.status === 'COMPLETED') break;
        assert.notEqual(stateNow.status, 'FAILED', 'AI stub request failed');
        const refresh = page.locator('[data-action="refresh-recognition"]');
        if (await refresh.isVisible()) await refresh.click();
        await page.waitForTimeout(100);
    }
    await page.waitForFunction(() => state.recognitionSession?.status === 'COMPLETED' && state.recognitionSession.items.length === 3);
    return page.evaluate(() => state.recognitionSession.items.map(i => ({ id: i.id, label: i.predictedLabel })));
}
async function chooseAvailable(items) {
    await page.locator(`[data-action="edit-recognition-food"][data-item-id="${items[0].id}"]`).click();
    const search = page.locator('#food-search'); await search.fill('STAGING USDA');
    await page.waitForResponse(r => r.url().startsWith(cfg.backend + '/api/v1/foods?q=STAGING%20USDA') && r.status() === 200);
    await page.locator(`[data-action="choose-food"][data-food-id="${cfg.availableFoodId}"]`).click();
    await page.waitForFunction(id => state.recognitionSession.items[0].selectedFoodId === id, cfg.availableFoodId);
}
async function openSave(items, selected, date) {
    await page.locator('[data-action="recognition-save"]').click();
    for (let index = 0; index < items.length; index++) {
        const checkbox = page.locator(`[data-log-item="${items[index].id}"]`);
        await checkbox.setChecked(selected.includes(index));
        await page.locator(`[data-item-grams="${items[index].id}"]`).fill(index === 0 ? '100' : '');
    }
    await page.locator('.modal-dialog input[type="date"]').fill(date);
}
async function save() {
    const [response] = await Promise.all([
        page.waitForResponse(r => r.url() === cfg.backend + '/api/v1/diary/meals' && r.request().method() === 'POST'),
        page.locator('[data-action="save-meal"]').click()
    ]);
    assert.equal(response.status(), 201, 'Save failed');
    replay = response.request().postDataJSON();
    const data = (await response.json()).data;
    await page.waitForFunction(() => state.view === 'diary' && !state.diaryLoading && !state.diaryError);
    return data;
}
async function browserApi(p, endpoint, method = 'GET', body) {
    return p.evaluate(async ({ base, endpoint, method, body }) => {
        const response = await fetch(base + endpoint, { method,
            headers: { Authorization: 'Bearer ' + localStorage.getItem('foodai-token'), ...(body ? { 'Content-Type': 'application/json' } : {}) },
            body: body ? JSON.stringify(body) : undefined });
        return { status: response.status, body: await response.json() };
    }, { base: cfg.backend, endpoint, method, body });
}
function expected(endpoint, method, status) { diagnostics.expectedNegative.push({ url: cfg.backend + endpoint, method, status }); }

(async () => {
    browser = await chromium.launch({ headless: true });
    context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, locale: 'vi-VN', timezoneId: 'Asia/Bangkok' });
    page = await context.newPage(); monitor(page);
    const auth = await step('01 register/login with real CORS and JWT', async () => { await registerAndLogin(page, userA); await shot('01-authenticated-dashboard'); });
    await step('02 JWT session survives reload', async () => {
        await page.reload({ waitUntil: 'domcontentloaded' });
        await page.waitForFunction(() => state.authenticated && state.view === 'dashboard' && !state.dashboardLoading);
        assert.equal((await browserApi(page, '/api/v1/me')).status, 200);
    }, auth);
    await step('03 EMPTY differs from missing nutrition', async () => {
        assert.equal(await page.evaluate(() => state.dashboardSummary.status), 'EMPTY');
        assert.equal(await page.evaluate(() => state.dashboardSummary.total.caloriesKcal), 0);
    }, auth);
    let items;
    const uploaded = await step('04 upload PNG through Spring endpoint and show 3 detections', async () => {
        items = await upload(); assert.equal(items.length, 3); assert.equal(new Set(items.map(i => i.id)).size, 3);
        await shot('02-multiple-detections');
    }, auth);
    const selected = await step('05 select/unselect detections and optional grams', async () => {
        await openSave(items, [0, 1], '2026-11-08');
        assert.equal(await page.locator(`[data-log-item="${items[2].id}"]`).isChecked(), false);
        assert.equal(await page.locator(`[data-item-grams="${items[1].id}"]`).inputValue(), ''); await shot('03-selected-portions');
    }, uploaded);
    const unknown = await step('06 save UNKNOWN multi-item meal without fake zero calories', async () => {
        unknownMeal = await save(); assert.equal(unknownMeal.items.length, 2);
        assert.equal(unknownMeal.nutritionSummary.status, 'UNKNOWN'); assert.equal(unknownMeal.total, null);
        assert.equal(unknownMeal.items[0].consumedGrams, 100); assert.equal(unknownMeal.items[1].consumedGrams, null);
        assert.equal(await page.locator('.diary-food').first().innerText().then(t => /\b0 kcal\b/.test(t)), false);
        out.unknownMealId = unknownMeal.id; await shot('04-unknown-diary');
    }, selected);
    await step('07 reload re-fetches persisted diary from backend', async () => {
        await page.reload({ waitUntil: 'domcontentloaded' });
        await page.waitForFunction(() => state.authenticated && state.view === 'diary' && !state.diaryLoading && state.diaryMeals.length > 0);
        assert.ok(await page.evaluate(id => state.diaryMeals.some(m => m.id === id && m.items.length === 2), unknownMeal.id));
    }, unknown);
    await step('08 replay/retry cannot duplicate recognition diary items', async () => {
        expected('/api/v1/diary/meals', 'POST', 409);
        const retried = await browserApi(page, '/api/v1/diary/meals', 'POST', replay); assert.equal(retried.status, 409);
        const original = await browserApi(page, '/api/v1/diary/meals/' + unknownMeal.id);
        assert.equal(original.body.data.items.length, 2);
    }, unknown);
    const complete = await step('09 catalog API search and COMPLETE meal with sourced fixture', async () => {
        items = await upload(); await chooseAvailable(items); await shot('05-catalog-selection');
        await openSave(items, [0], '2026-11-09'); const meal = await save();
        assert.equal(meal.nutritionSummary.status, 'COMPLETE'); assert.equal(meal.total.caloriesKcal, 155);
        out.completeMealId = meal.id; await shot('06-complete-diary');
    }, auth);
    await step('10 PARTIAL meal shows known subtotal and unknown item', async () => {
        items = await upload(); await chooseAvailable(items); await openSave(items, [0, 1], '2026-11-10');
        const meal = await save(); assert.equal(meal.nutritionSummary.status, 'PARTIAL'); assert.equal(meal.total, null);
        assert.equal(meal.nutritionSummary.knownSubtotal.caloriesKcal, 155); assert.equal(meal.nutritionSummary.missingItemCount, 1);
        assert.ok((await page.locator('#app').innerText()).includes('Phần đã biết'));
        out.partialMealId = meal.id; await shot('07-partial-diary');
    }, complete);
    await step('11 archived fixture hidden by search and rejected for new diary', async () => {
        items = await upload();
        await page.locator(`[data-action="edit-recognition-food"][data-item-id="${items[0].id}"]`).click();
        await page.locator('#food-search').fill(cfg.archivedFoodName);
        await page.waitForResponse(r => r.url().includes(encodeURIComponent(cfg.archivedFoodName)) && r.status() === 200);
        assert.equal(await page.locator(`[data-food-id="${cfg.archivedFoodId}"]`).count(), 0);
        expected('/api/v1/diary/meals', 'POST', 400);
        const bad = await browserApi(page, '/api/v1/diary/meals', 'POST', { mealType: 'LUNCH', eatenAt: '2026-11-08T12:00:00+07:00', items: [{ foodId: cfg.archivedFoodId }] });
        assert.equal(bad.status, 400);
    }, auth);
    await step('12 another authenticated user cannot read owner diary', async () => {
        const other = await browser.newContext({ locale: 'vi-VN', timezoneId: 'Asia/Bangkok' });
        accountB = await other.newPage(); monitor(accountB); await registerAndLogin(accountB, userB);
        expected('/api/v1/diary/meals/' + unknownMeal.id, 'GET', 404);
        assert.equal((await browserApi(accountB, '/api/v1/diary/meals/' + unknownMeal.id)).status, 404);
        await other.close();
    }, unknown);
    await step('13 responsive mobile diary has no horizontal overflow', async () => {
        await page.setViewportSize({ width: 390, height: 844 });
        // Exercise the actual SPA navigation; changing only location.hash does not reload this router.
        await page.locator('[data-action="diary"]:visible').first().click();
        await page.waitForFunction(() => state.view === 'diary' && !state.diaryLoading && state.diaryMeals.length > 0);
        const dimensions = await page.evaluate(() => ({ scroll: document.documentElement.scrollWidth, width: innerWidth }));
        assert.ok(dimensions.scroll <= dimensions.width + 1, JSON.stringify(dimensions)); await shot('08-mobile-diary');
    }, unknown);
    await step('14 no unexpected business API or JavaScript errors', async () => {
        const unexpected = diagnostics.apiErrors.filter(e => !diagnostics.expectedNegative.some(x => x.url === e.url && x.method === e.method && x.status === e.status));
        assert.deepEqual(unexpected, []);
        assert.deepEqual(diagnostics.console.filter(e => e.kind === 'pageerror'), []);
        assert.deepEqual(diagnostics.failedRequests.filter(r => r.url.startsWith(cfg.backend)), []);
    }, auth);
})().catch(e => { cases.push({ name: 'runner', status: 'FAIL', error: e.stack }); })
    .finally(async () => {
        if (browser) await browser.close();
        out.totals = { PASS: cases.filter(x => x.status === 'PASS').length, FAIL: cases.filter(x => x.status === 'FAIL').length, SKIP: cases.filter(x => x.status === 'SKIP').length };
        fs.writeFileSync(path.join(cfg.artifacts, 'results.json'), JSON.stringify(out, null, 2));
        console.log(JSON.stringify(out.totals)); process.exitCode = out.totals.FAIL ? 1 : 0;
    });
