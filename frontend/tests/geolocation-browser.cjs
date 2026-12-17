// Real Chromium + real frontend on loopback. API/auth and GPS are QA fixtures; no DB/services.
const { chromium } = require('playwright');
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const artifacts = path.resolve(root, '../artifacts/maps', new Date().toISOString().replace(/[:.]/g, '-'));
fs.mkdirSync(artifacts, { recursive: true });
const cases = [], errors = [], networkFailures = [], apiWrites = [], requests = [];
const point = { latitude: 10.7769, longitude: 106.7009, accuracy: 24 };
let browser;
const server = http.createServer((req, res) => {
    const relative = decodeURIComponent(new URL(req.url, 'http://localhost').pathname);
    const file = path.resolve(root, relative === '/' ? 'index.html' : relative.slice(1));
    if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
        res.writeHead(404); res.end(); return;
    }
    const type = { '.js': 'application/javascript', '.css': 'text/css', '.html': 'text/html', '.png': 'image/png' }[path.extname(file)] || 'application/octet-stream';
    res.setHeader('Content-Type', type); fs.createReadStream(file).pipe(res);
});

async function withPage(mode, fn, viewport = { width: 1280, height: 900 }) {
    const origin = `http://127.0.0.1:${server.address().port}`;
    const context = await browser.newContext({ viewport, permissions: ['geolocation'], geolocation: point });
    try {
        await context.addInitScript(({ mode, origin, point }) => {
            window.FOODAI_API_BASE_URL = origin;
            localStorage.setItem('foodai-token', 'browser-location-QA-fixture');
            window.__geoCalls = 0;
            if (mode === 'unsupported') {
                Object.defineProperty(navigator, 'geolocation', { value: undefined }); return;
            }
            if (mode === 'insecure') Object.defineProperty(window, 'isSecureContext', { value: false });
            const native = navigator.geolocation.getCurrentPosition.bind(navigator.geolocation);
            Object.defineProperty(navigator, 'geolocation', { value: {
                getCurrentPosition(ok, bad, options) {
                    window.__geoCalls++;
                    if (mode === 'invalid') { ok({ coords: { ...point, latitude: 91 } }); return; }
                    if (mode === 'native' || mode === 'insecure') return native(ok, bad, options);
                    if (mode === 'pending') { window.__resolveLocation = () => ok({ coords: point }); return; }
                    queueMicrotask(() => bad({ code: { denied: 1, unavailable: 2, timeout: 3 }[mode] }));
                }
            } });
        }, { mode, origin, point });
        await context.route('**/*', async route => {
            const req = route.request(), url = new URL(req.url()); requests.push(req.url());
            assert.ok(!req.url().includes(String(point.latitude)) && !req.url().includes(String(point.longitude)), 'Coordinates leaked into URL');
            assert.ok(!(req.postData() || '').includes(String(point.latitude)), 'Coordinates leaked into body');
            if (url.origin !== origin) {
                // Existing fonts/icon CDN requests are fulfilled locally, not sent externally.
                await route.fulfill({ status: 200, contentType: url.pathname.endsWith('.js') ? 'application/javascript' : 'text/css', body: '' }); return;
            }
            if (url.pathname.startsWith('/api/')) {
                if (req.method() !== 'GET') apiWrites.push(req.method() + ' ' + url.pathname);
                let payload;
                if (url.pathname === '/api/v1/me') payload = { user: { id: 1, fullName: 'Browser QA', email: 'maps-qa@example.invalid', role: 'USER' } };
                else if (url.pathname === '/api/v1/foods') payload = { success: true, data: { items: [], page: 0, totalPages: 0 } };
                else payload = { success: true, data: { meals: [], total: null, nutritionSummary: { status: 'EMPTY', total: null, knownSubtotal: null } } };
                await route.fulfill({ json: payload }); return;
            }
            await route.continue();
        });
        const page = await context.newPage();
        page.on('pageerror', e => errors.push(e.message));
        page.on('requestfailed', req => networkFailures.push(req.failure()?.errorText));
        await page.goto(origin + '/#nearby');
        await page.locator('[data-location-status="idle"]').waitFor();
        assert.equal(await page.evaluate(() => window.__geoCalls), 0, 'Route entry requested location');
        await fn(page);
    } finally { await context.close(); }
}

async function step(name, fn) {
    try { await fn(); cases.push({ name, status: 'PASS' }); console.log('PASS ' + name); }
    catch (e) { cases.push({ name, status: 'FAIL', error: e.message }); console.log('FAIL ' + name + ': ' + e.message); }
}

(async () => {
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    try {
        browser = await chromium.launch({ headless: true });
        await step('route and mode selection require no permission request or Places call', () => withPage('native', async page => {
            await page.locator('[data-mode="restaurant"]').click();
            assert.equal(await page.locator('[data-mode="restaurant"]').getAttribute('aria-pressed'), 'true');
            assert.equal(await page.evaluate(() => window.__geoCalls), 0);
            await page.screenshot({ path: path.join(artifacts, '01-idle-desktop.png'), fullPage: true });
        }));
        await step('trusted click gets native Chromium fixture location; reload erases it', () => withPage('native', async page => {
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            assert.equal(await page.evaluate(() => window.__geoCalls), 1);
            const stored = await page.evaluate(() => JSON.stringify({ ...localStorage }));
            assert.ok(!stored.includes(String(point.latitude)) && !stored.includes(String(point.longitude)));
            assert.ok(!(await page.locator('body').innerText()).includes(String(point.longitude)));
            await page.screenshot({ path: path.join(artifacts, '02-success-desktop.png'), fullPage: true });
            await page.reload(); await page.locator('[data-location-status="idle"]').waitFor();
            assert.equal(await page.evaluate(() => window.__geoCalls), 0);
        }));
        for (const [mode, code] of [['denied', 'PERMISSION_DENIED'], ['timeout', 'TIMEOUT'], ['unavailable', 'POSITION_UNAVAILABLE'], ['unsupported', 'UNSUPPORTED'], ['insecure', 'INSECURE_CONTEXT'], ['invalid', 'INVALID_POSITION']]) {
            await step('browser UI handles ' + mode, () => withPage(mode, async page => {
                await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="error"]').waitFor();
                assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().error), code);
                if (mode === 'denied') await page.screenshot({ path: path.join(artifacts, '03-permission-denied.png'), fullPage: true });
            }));
        }
        await step('cancel pending request suppresses late callback', () => withPage('pending', async page => {
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="requesting"]').waitFor();
            assert.equal(await page.locator('[data-action="nearby-locate"]').isDisabled(), true);
            await page.locator('[data-action="nearby-clear"]').click(); await page.evaluate(() => window.__resolveLocation());
            await page.locator('[data-location-status="idle"]').waitFor();
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
        }));
        await step('watchdog reports TIMEOUT at 10500ms and rejects late success', () => withPage('pending', async page => {
            await page.clock.install();
            await page.locator('[data-action="nearby-locate"]').click();await page.locator('[data-location-status="requesting"]').waitFor();
            await page.clock.fastForward(10499);
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().status),'requesting');
            await page.clock.fastForward(1);await page.locator('[data-location-status="error"]').waitFor();
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().error),'TIMEOUT');
            await page.evaluate(()=>window.__resolveLocation());
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position===null),true);
            assert.equal(await page.locator('[data-action="nearby-locate"]').isDisabled(),false);
        }));
        await step('leave route, auth expiry and logout erase the location; MVP routes still render', () => withPage('native', async page => {
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            await page.evaluate(() => navigate('recognition-upload'));
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
            assert.equal(await page.locator('#food-file').count(), 1);
            await page.evaluate(() => navigate('diary')); await page.locator('#diary-date-picker').waitFor();
            await page.evaluate(() => navigate('nearby')); await page.locator('[data-action="nearby-locate"]').click();
            await page.locator('[data-location-status="success"]').waitFor();
            await page.evaluate(() => { state.authenticated = false; navigate('auth-login'); });
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
            // Re-enter a fixture session to exercise the real logout event handler.
            await page.evaluate(() => { state.authenticated = true; navigate('nearby'); });
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            await page.evaluate(() => { const b = document.createElement('button'); b.dataset.action = 'logout'; b.id = 'qa-logout'; b.textContent = 'QA logout'; document.querySelector('.nearby-actions').append(b); });
            await page.locator('#qa-logout').click();
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
        }));
        await step('mobile entry point and layout work at 390px without horizontal overflow', () => withPage('native', async page => {
            await page.evaluate(() => navigate('recognition-upload'));
            await page.getByRole('button', { name: 'Địa điểm gần tôi', exact: true }).last().click();
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
            await page.screenshot({ path: path.join(artifacts, '04-success-mobile.png'), fullPage: true });
        }, { width: 390, height: 844 }));
        await step('no page/network errors, Places traffic, or API writes', async () => {
            assert.deepEqual(errors, []); assert.deepEqual(networkFailures, []); assert.deepEqual(apiWrites, []);
            assert.ok(!requests.some(url => /tile\.openstreetmap|nominatim|geoapify|places\.googleapis|maps\.googleapis/.test(url)));
        });
    } finally {
        if (browser) await browser.close(); await new Promise(resolve => server.close(resolve));
        fs.writeFileSync(path.join(artifacts, 'results.json'), JSON.stringify({ cases, errors, networkFailures,
            apiWrites, backend: 'MOCK_HTTP_RESPONSES', geolocation: 'CHROMIUM_SYNTHETIC_POSITION_AND_ERROR_STUBS', databaseAccess: false }, null, 2));
        console.log('ARTIFACTS ' + artifacts);
        console.log(JSON.stringify({ PASS: cases.filter(c => c.status === 'PASS').length, FAIL: cases.filter(c => c.status === 'FAIL').length }));
        if (cases.some(c => c.status === 'FAIL')) process.exitCode = 1;
    }
})().catch(e => { console.error(e.message); process.exitCode = 1; });
