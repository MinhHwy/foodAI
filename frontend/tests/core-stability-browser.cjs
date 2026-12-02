// Offline UI acceptance: local files + synthetic API responses; no live server.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const root = path.resolve(__dirname, '..');
const n = { caloriesKcal: 321, proteinG: 11, carbsG: 45, fatG: 9 };
const summary = { status: 'COMPLETE', total: n, knownSubtotal: n, itemCount: 1, missingItemCount: 0 };
const meal = { id: 1, mealType: 'BREAKFAST', total: n, nutritionSummary: summary, items: [{ id: 11, foodId: 22, foodName: 'Synthetic dish', consumedGrams: 100, nutrition: n }] };
const me = { user: { id: 1, email: 'synthetic@example.invalid', fullName: 'Synthetic', role: 'ADMIN' }, profile: { ageGroup: 'ADULT', ageYears: 25, onboardingStatus: 'COMPLETED', allergies: [], preferences: [] }, settings: { timezoneName: 'Asia/Ho_Chi_Minh', energyUnit: 'KCAL', weightUnit: 'KG' }, goals: null };
(async () => {
    const browser = await chromium.launch({ headless: true }); const results = []; const apiCalls = [];
    try {
        const page = await browser.newPage({ viewport: { width: 390, height: 844 }, timezoneId: 'America/Los_Angeles' }); page.setDefaultTimeout(2500);
        await page.addInitScript(() => { window.FOODAI_API_BASE_URL = 'http://fixture.invalid'; localStorage.setItem('foodai-token', 'synthetic-token'); });
        await page.route('**/*', async route => {
            const u = new URL(route.request().url());
            if (u.hostname === 'fixture.invalid') {
                const method = route.request().method(); const body = route.request().postDataJSON();
                const headers = route.request().headers();
                apiCalls.push({ method, path: u.pathname, query: u.search, body, ifMatch: headers['if-match'], idempotencyKey: headers['idempotency-key'] });
                let value;
                if (u.pathname === '/api/v1/me') value = me;
                else if (u.pathname === '/api/v1/me/profile') { Object.assign(me.profile, body); value = me; }
                else if (u.pathname.startsWith('/api/v1/admin/ingredients')) value = { success: true, data: u.pathname.endsWith('/1') ? { id: 1, name: 'Old ingredient' } : { items: [{ id: 1, name: 'Old ingredient' }], page: 0, size: 20, totalElements: 1, totalPages: 1 } };
                else if (u.pathname === '/api/v1/diary/meals' && method === 'POST') value = { success: true, data: { ...meal, eatenAtUtc: new Date(body.eatenAt).toISOString() } };
                else if (u.pathname.includes('/diary/') && method === 'PUT') { n.caloriesKcal = 500; n.proteinG = 20; n.carbsG = 60; n.fatG = 12; value = { success: true, data: meal }; }
                else if (u.pathname.includes('/diary/')) value = { success: true, data: { meals: [meal], nutritionSummary: summary, total: n } };
                else if (u.pathname.endsWith('/next-meal')) value = { dishes: [], discoveryDishes: [], status: 'NO_ELIGIBLE_DISHES' };
                else if (u.pathname === '/api/v1/foods') value = { success: true, data: { content: [], totalPages: 0 } };
                else return route.fulfill({ status: 400, contentType: 'application/json', body: JSON.stringify({ message: 'Unconfigured fixture request' }) });
                return route.fulfill({ status: 200, headers: { ETag: 'fixture-version', 'Access-Control-Allow-Origin': 'http://foodai.invalid', 'Access-Control-Expose-Headers': 'ETag' }, contentType: 'application/json', body: JSON.stringify(value) });
            }
            if (u.hostname !== 'foodai.invalid') return route.abort();
            const file = path.resolve(root, '.' + (u.pathname === '/' ? '/index.html' : decodeURIComponent(u.pathname)));
            if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) return route.fulfill({ status: 404, body: '' });
            const type = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css', '.svg': 'image/svg+xml' }[path.extname(file)] || 'application/octet-stream';
            return route.fulfill({ contentType: type, body: fs.readFileSync(file) });
        });
        await page.goto('http://foodai.invalid/#diary', { waitUntil: 'networkidle' });
        const check = async (name, fn) => { try { await fn(); results.push({ name, pass: true }); } catch (e) { results.push({ name, pass: false, error: e.message }); } };
        await check('IPQ01 exact intake with no invented target', async () => {
            const html = await page.locator('.diary-macro-strip').innerText();
            for (const text of ['321 kcal', '11 g', '45 g', '9 g']) assert.ok(html.includes(text), text);
            assert.ok(!html.includes('/ 2000'));
        });
        await check('IPQ02 modal input and cancel preserve data', async () => {
            await page.evaluate(() => openDiaryActionModal('Synthetic edit', '<input id="fixture-grams" value="100"><button data-action="diary-modal-close">Hủy</button>'));
            const before = apiCalls.length; await page.locator('#fixture-grams').click();
            await page.locator('#fixture-grams').fill('150'); assert.equal(await page.locator('#fixture-grams').inputValue(), '150');
            await page.locator('.diary-action-overlay .dialog-body button').click(); assert.equal(await page.locator('.diary-action-overlay').count(), 0);
            assert.equal(apiCalls.length, before);
        });
        await page.evaluate(() => document.querySelector('.diary-action-overlay')?.remove());
        await check('IPQ03 recovery entry and direct hash unavailable', async () => {
            await page.evaluate(() => navigate('auth-login', false));
            assert.equal(await page.locator('button[data-action="auth-forgot"]:enabled').count(), 0);
            const before = apiCalls.length;
            await page.evaluate(() => navigate('auth-reset', false));
            assert.equal(await page.locator('[data-auth-form="auth-reset"]').count(), 0);
            assert.equal(apiCalls.length, before);
        });
        await check('IPQ04 skip captures unknown-age payload', async () => {
            await page.evaluate(() => { state.me.profile.ageGroup = 'UNSPECIFIED'; state.me.profile.ageYears = null; state.onboardingDraft = null; navigate('onboarding', false); });
            assert.equal(await page.locator('#ob-age-group').inputValue(), 'UNSPECIFIED');
            await page.locator('[data-action="ob-skip"]').first().click();
            await page.waitForFunction(() => state.view === 'dashboard');
            const request = apiCalls.findLast(x => x.path === '/api/v1/me/profile' && x.method === 'PATCH');
            assert.equal(request.body.ageGroup, 'UNSPECIFIED'); assert.equal(request.body.onboardingStatus, 'SKIPPED');
        });
        await check('IPQ09 settings do not offer unsupported units or write on render', async () => {
            const before = apiCalls.filter(x => x.method === 'PATCH').length;
            await page.evaluate(() => navigate('settings', false));
            assert.equal(await page.locator('[data-setting="energyUnit"] option[value="KJ"], [data-setting="weightUnit"] option[value="LB"]').count(), 0);
            assert.equal(apiCalls.filter(x => x.method === 'PATCH').length, before);
        });
        await check('IPQ02/IPQ01 actual edit submits grams then displays authoritative refreshed total', async () => {
            await page.evaluate(() => navigate('diary', false));
            await page.locator('.diary-food').waitFor();
            await page.locator('.diary-menu-trigger').click();
            await page.locator('[data-action="diary-edit-grams"]').click();
            await page.locator('#diary-grams-input').fill('150');
            await page.locator('#diary-edit-grams-form button[type="submit"]').click();
            await page.waitForFunction(() => state.diarySummary?.total?.caloriesKcal === 500);
            assert.ok((await page.locator('.diary-macro-strip').innerText()).includes('500 kcal'));
            const request = apiCalls.findLast(x => x.method === 'PUT');
            assert.equal(request.path, '/api/v1/diary/meals/1/items/11'); assert.equal(request.body.consumedGrams, 150);
        });
        await check('IPQ05 actual Admin edit serializes resource field and concurrency headers', async () => {
            await page.evaluate(() => { adminState.tab = 'ingredients'; navigate('admin-ingredients', false); });
            await page.locator('[data-action="admin-edit-row"]').waitFor();
            page.once('dialog', d => d.accept('New ingredient'));
            const saved = page.waitForResponse(r => r.request().method() === 'PATCH' && r.url().endsWith('/api/v1/admin/ingredients/1'));
            await page.locator('[data-action="admin-edit-row"]').click();
            await saved;
            const request = apiCalls.findLast(x => x.path === '/api/v1/admin/ingredients/1' && x.method === 'PATCH');
            assert.deepEqual(request.body, { name: 'New ingredient' }); assert.equal(request.ifMatch, 'fixture-version'); assert.match(request.idempotencyKey, /^[0-9a-f-]{36}$/);
        });
        const calendarPayloads = [];
        for (const [zone, day, offset] of [
            ['Asia/Ho_Chi_Minh', '2026-12-02', '+07:00'],
            ['America/New_York', '2026-03-07', '-05:00'], ['America/New_York', '2026-03-08', '-04:00'],
            ['America/New_York', '2026-10-31', '-04:00'], ['America/New_York', '2026-11-01', '-05:00'],
            ['Asia/Kathmandu', '2026-01-01', '+05:45'], ['Pacific/Kiritimati', '2026-12-31', '+14:00']
        ]) {
            await check(`CSR-R1 actual Recognition save POST ${zone} ${day}`, async () => {
                await page.evaluate(({ zone, day }) => {
                    state.me.settings.timezoneName = zone; state.diaryDate = day;
                    state.mealChoice = 'Bữa trưa';
                    state.recognitionSession = { sessionId: 'synthetic-calendar', status: 'COMPLETED', items: [{ id: 701, status: 'CONFIRMED', selectedFoodId: 22, predictedFoodName: 'Synthetic dish', estimatedGrams: 100, nutrition: { caloriesKcal: 321 } }] };
                    navigate('recognition-save', false);
                }, { zone, day });
                await page.locator('#save-diary-date').fill(day);
                const start = apiCalls.length;
                const saved = page.waitForResponse(r => r.request().method() === 'POST' && r.url().endsWith('/api/v1/diary/meals'));
                await page.locator('[data-action="save-meal"]').click(); await saved;
                await page.waitForFunction(() => state.view === 'diary' && !state.diaryLoading);
                const posts = apiCalls.slice(start).filter(x => x.method === 'POST' && x.path === '/api/v1/diary/meals');
                assert.equal(posts.length, 1);
                const payload = posts[0].body;
                assert.deepEqual(payload.items, [{ recognitionItemId: 701, consumedGrams: 100 }]);
                assert.equal(payload.mealType, 'LUNCH');
                const parts = new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(payload.eatenAt));
                const p = key => parts.find(x => x.type === key).value;
                // Same instant -> profile zone -> date, matching FoodDiaryService.java:67.
                const serverLocalMealDate = `${p('year')}-${p('month')}-${p('day')}`;
                calendarPayloads.push({ zone, selectedDate: day, eatenAt: payload.eatenAt, serverLocalMealDate });
                assert.equal(serverLocalMealDate, day); assert.equal(p('hour'), '12');
                assert.equal(payload.eatenAt, `${day}T12:00:00${offset}`);
                assert.equal(await page.evaluate(() => state.diaryDate), day);
                assert.ok(apiCalls.slice(start).some(x => x.path === '/api/v1/diary/daily' && x.query === `?date=${day}`));
            });
        }
        await check('CSR-R2 fetchMe invalid timezone renders unavailable, preserves auth and sends no daily request', async () => {
            me.settings.timezoneName = 'INVALID-ZONE';
            await page.evaluate(async () => { await fetchMe(); });
            const start = apiCalls.length;
            const stateAfter = await page.evaluate(async () => {
                navigate('diary', false);
                await loadDiaryForDate('2026-12-02');
                return { authenticated: state.authenticated, token: getToken(), date: state.diaryDate, loading: state.diaryLoading, view: state.view };
            });
            assert.equal(stateAfter.authenticated, true); assert.equal(stateAfter.token, 'synthetic-token');
            assert.equal(stateAfter.view, 'diary'); assert.equal(stateAfter.loading, false);
            assert.ok((await page.locator('#app').innerText()).includes('múi giờ không hợp lệ'));
            assert.equal(apiCalls.slice(start).filter(x => x.path === '/api/v1/diary/daily').length, 0);
            assert.equal(await page.locator('#diary-date-picker').count(), 0);
        });
        await check('CSR-R2 valid profile with null date never queries a guessed day', async () => {
            me.settings.timezoneName = 'Asia/Ho_Chi_Minh';
            await page.evaluate(async () => { await fetchMe(); state.diaryDate = null; });
            const start = apiCalls.length;
            await page.evaluate(async () => { navigate('diary', false); await loadDiaryForDate(); });
            assert.ok((await page.locator('#app').innerText()).includes('Ngày nhật ký chưa khả dụng'));
            assert.equal(apiCalls.slice(start).filter(x => x.path === '/api/v1/diary/daily').length, 0);
            assert.equal(await page.evaluate(() => state.authenticated), true);
        });
        await check('CSR-R2 valid fetchMe recovers dated Diary query after unavailable state', async () => {
            await page.evaluate(async () => { await fetchMe(); navigate('diary', false); });
            await page.waitForFunction(() => !state.diaryLoading && state.diarySummary?.total?.caloriesKcal === 500);
            assert.ok((await page.locator('.diary-macro-strip').innerText()).includes('500 kcal'));
            assert.equal(await page.evaluate(() => state.authenticated), true);
        });
        console.log(JSON.stringify({ mode: 'OFFLINE_ONLY', browserTimezone: 'America/Los_Angeles', calendarPayloads, results, syntheticApiCalls: apiCalls.map(x => ({ method: x.method, path: x.path, query: x.query, keys: Object.keys(x.body || {}) })), pass: results.filter(x => x.pass).length, fail: results.filter(x => !x.pass).length }, null, 2));
        process.exitCode = results.some(x => !x.pass) ? 1 : 0;
    } finally { await browser.close(); }
})().catch(e => { console.error(e.stack); process.exitCode = 1; });
