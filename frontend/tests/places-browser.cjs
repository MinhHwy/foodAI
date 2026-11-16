// Actual Leaflet + frontend. Auth/Places/tiles/GPS are clearly synthetic QA fixtures.
const { chromium } = require('playwright');
const assert = require('node:assert/strict'); const http = require('node:http');
const fs = require('node:fs'); const path = require('node:path');
const root = path.resolve(__dirname, '..');
const out = path.resolve(root, '../artifacts/places', new Date().toISOString().replace(/[:.]/g, '-'));
fs.mkdirSync(out, { recursive: true });
const cases = [], errors = [], queries = []; let browser, page, context, tileCount = 0, responseMode = 'success'; let tileMode = 'success';
const point = { latitude: 10, longitude: 106, accuracy: 30 };
const poi = { id: 'qa-fixture-1', name: 'QA ONLY grocery', address: 'QA fixture address', latitude: 10.001, longitude: 106.001, distanceMeters: 156, categories: ['commercial.supermarket'] };
const server = http.createServer((req, res) => {
    const file = path.resolve(root, new URL(req.url, 'http://localhost').pathname.slice(1) || 'index.html');
    if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); res.end(); return; }
    res.setHeader('Content-Type', ({ '.js': 'application/javascript', '.css': 'text/css', '.html': 'text/html', '.png': 'image/png' })[path.extname(file)] || 'application/octet-stream');
    fs.createReadStream(file).pipe(res);
});
async function step(name, fn) {
    try { await fn(); cases.push({ name, status: 'PASS' }); console.log('PASS ' + name); }
    catch (error) { cases.push({ name, status: 'FAIL', error: error.message }); console.log('FAIL ' + name + ': ' + error.message);
        if (page) await page.screenshot({ path: path.join(out, 'failure-' + cases.length + '.png'), fullPage: true }); }
}
(async () => {
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    const origin = `http://127.0.0.1:${server.address().port}`;
    try {
        browser = await chromium.launch({ headless: true });
        context = await browser.newContext({ viewport: { width: 1280, height: 960 }, geolocation: point, permissions: ['geolocation'] });
        await context.addInitScript(origin => { window.FOODAI_API_BASE_URL = origin; localStorage.setItem('foodai-token', 'places-QA-only'); }, origin);
        await context.route('**/*', async route => {
            const req = route.request(), url = new URL(req.url());
            if (url.hostname === 'tile.openstreetmap.de') {
                assert.equal(await page.evaluate(() => window.FoodAINearby.getSnapshot().consent), true);
                tileCount++;
                if (tileMode === 'error') { await route.abort('failed'); return; }
                await route.fulfill({ contentType: 'image/png', body: fs.readFileSync(path.join(root, 'tests/fixtures/blank.png')) }); return;
            }
            if (url.origin !== origin) {
                if (url.hostname === 'www.google.com') await route.fulfill({ contentType: 'text/html', body: '<p>QA intercepted Google Maps link; no external navigation</p>' });
                else await route.fulfill({ contentType: url.pathname.endsWith('.js') ? 'application/javascript' : 'text/css', body: '' });
                return;
            }
            if (url.pathname === '/api/v1/me') {
                await route.fulfill({ json: { user: { id: 1, fullName: 'QA Places', email: 'places-qa@example.invalid', role: 'USER' } } }); return;
            }
            if (url.pathname === '/api/v1/places/nearby') {
                assert.equal(req.method(), 'POST'); assert.equal(url.search, '');
                const body = req.postDataJSON(); assert.equal(body.consent, true); queries.push(body);
                assert.equal(await page.evaluate(() => window.FoodAINearby.getSnapshot().consent), true);
                await new Promise(resolve => setTimeout(resolve, 150));
                if (responseMode === 'error') await route.fulfill({ status: 503, json: { success: false, code: 'PLACES_NOT_CONFIGURED', message: 'QA: chưa cấu hình GEOAPIFY_API_KEY' } });
                else await route.fulfill({ json: { places: responseMode === 'empty' ? [] : [poi], provider: 'Geoapify / OpenStreetMap', distanceType: 'STRAIGHT_LINE', limit: 20 } });
                return;
            }
            if (url.pathname.startsWith('/api/')) {
                assert.equal(req.method(), 'GET'); await route.fulfill({ json: { success: true, data: { items: [], page: 0, totalPages: 0, meals: [] } } }); return;
            }
            await route.continue();
        });
        page = await context.newPage(); page.on('pageerror', e => errors.push(e.message));
        await step('no Places/tile request before location and explicit consent', async () => {
            await page.goto(origin + '/#nearby'); await page.locator('[data-location-status="idle"]').waitFor();
            assert.equal(await page.locator('#nearby-consent').isDisabled(), true);
            assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(), true);
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            assert.equal(queries.length, 0); assert.equal(tileCount, 0); assert.equal(await page.locator('.leaflet-container').count(), 0);
        });
        await step('consent mounts real Leaflet with attribution, search still explicit', async () => {
            await page.locator('#nearby-consent').check(); await page.locator('.leaflet-container').waitFor();
            assert.equal(queries.length, 0);
            assert.match(await page.locator('.leaflet-control-attribution').innerText(), /OpenStreetMap.*FOSSGIS/);
            assert.ok(await page.locator('a[href="https://www.geoapify.com/"]').count());
        });
        await step('category/radius search renders loading, result, distance and marker', async () => {
            await page.locator('#nearby-category').selectOption('supermarket'); await page.locator('#nearby-radius').selectOption('3000');
            assert.equal(queries.length, 0); await page.locator('[data-action="nearby-search"]').click();
            await page.locator('[data-places-status="loading"]').waitFor(); await page.locator('[data-places-status="success"]').waitFor();
            assert.equal(queries[0].category, 'supermarket'); assert.equal(queries[0].radiusMeters, 3000);
            assert.match(await page.locator('.nearby-place').innerText(), /QA ONLY grocery/);
            assert.match(await page.locator('.nearby-place').innerText(), /156 m/);
            assert.equal(await page.locator('.leaflet-marker-icon').count(), 1);
            await page.locator('[data-action="nearby-place"]').click(); await page.locator('.leaflet-popup-content').waitFor();
            assert.equal(await page.locator('.leaflet-popup-content').innerText(), poi.name);
            await page.screenshot({ path: path.join(out, '01-results-map-desktop.png'), fullPage: true });
        });
        await step('marker click selects list, directions open safe Google URL in a new tab', async () => {
            await page.locator('.leaflet-marker-icon').click(); assert.equal(await page.locator('.nearby-place.is-selected').count(), 1);
            const link = page.locator('.nearby-place a'); assert.equal(await link.getAttribute('target'), '_blank');
            assert.match(await link.getAttribute('rel'), /noopener/);
            const popupWait = context.waitForEvent('page'); await link.click(); const popup = await popupWait; await popup.waitForLoadState();
            const url = new URL(popup.url()); assert.equal(url.origin, 'https://www.google.com'); assert.equal(url.searchParams.get('api'), '1');
            assert.equal(url.searchParams.has('origin'), false); await popup.close();
        });
        await step('restaurant mode/filter needs another explicit search; empty is honest', async () => {
            const before = queries.length; await page.locator('[data-mode="restaurant"]').click();
            await page.locator('#nearby-category').selectOption('cafe'); assert.equal(queries.length, before);
            responseMode = 'empty'; await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="empty"]').waitFor();
            assert.equal(queries.at(-1).mode, 'restaurant'); assert.equal(queries.at(-1).category, 'cafe');
            assert.equal(await page.locator('.nearby-place').count(), 0); assert.equal(await page.locator('.leaflet-marker-icon').count(), 0);
        });
        await step('missing-key/upstream error is displayed without fabricated places', async () => {
            responseMode = 'error'; await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="error"]').waitFor();
            assert.match(await page.locator('[data-places-status="error"]').innerText(), /GEOAPIFY_API_KEY/);
            assert.equal(await page.locator('.nearby-place').count(), 0);
        });
        await step('provider text is escaped in list and Leaflet popup', async () => {
            const original = poi.name; poi.name = '<img src=x onerror="window.__poiInjected=true">'; responseMode = 'success';
            try {
                await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="success"]').waitFor();
                assert.equal(await page.locator('.nearby-place h3').innerText(), poi.name);
                assert.equal(await page.locator('.nearby-place h3 img').count(), 0);
                await page.locator('[data-action="nearby-place"]').click();
                assert.equal(await page.locator('.leaflet-popup-content').innerText(), poi.name);
                assert.equal(await page.evaluate(() => !!window.__poiInjected), false);
            } finally { poi.name = original; }
        });
        await step('tile failures are visible, retain POIs and recover on a new map load', async () => {
            await page.locator('[data-tile-status="ready"]').waitFor();
            const before = queries.length;
            tileMode = 'error';
            await page.evaluate(() => { window.FoodAINearbyMap.destroy(); window.FoodAINearbyMap.mount(); });
            await page.locator('[data-tile-status="error"]').waitFor();
            assert.equal(await page.locator('.nearby-place').count(), 1);
            assert.equal(queries.length, before);
            tileMode = 'success';
            await page.evaluate(() => { window.FoodAINearbyMap.destroy(); window.FoodAINearbyMap.mount(); });
            await page.locator('[data-tile-status="ready"]').waitFor();
            assert.equal(queries.length, before);
        });
        await step('mobile results remain usable; revoking consent removes map/results', async () => {
            responseMode = 'success'; await page.setViewportSize({ width: 390, height: 844 });
            await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="success"]').waitFor();
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
            await page.screenshot({ path: path.join(out, '02-results-map-mobile.png'), fullPage: true });
            await page.locator('#nearby-consent').uncheck(); assert.equal(await page.locator('.leaflet-container').count(), 0);
            assert.equal(await page.locator('.nearby-place').count(), 0); assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(), true);
            await page.evaluate(() => navigate('recognition-upload'));
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
        });
        await step('no uncaught page exceptions or key stored in browser', async () => {
            assert.deepEqual(errors, []);
            const storage = await page.evaluate(() => JSON.stringify({ ...localStorage }));
            assert.ok(!storage.includes('GEOAPIFY_API_KEY') && !storage.includes('latitude') && !storage.includes('longitude'));
        });
    } finally {
        if (browser) await browser.close(); await new Promise(resolve => server.close(resolve));
        fs.writeFileSync(path.join(out, 'results.json'), JSON.stringify({ cases, errors, queryCount: queries.length, tileCount,
            places: 'MOCK_HTTP_NOT_REAL_GEOAPIFY', tiles: 'LOCAL_IMAGE_FIXTURE_NOT_LIVE_OSM', database: false }, null, 2));
        console.log('ARTIFACTS ' + out); console.log(JSON.stringify({ PASS: cases.filter(c => c.status === 'PASS').length, FAIL: cases.filter(c => c.status === 'FAIL').length }));
        if (cases.some(c => c.status === 'FAIL')) process.exitCode = 1;
    }
})().catch(e => { console.error(e.message); process.exitCode = 1; });
