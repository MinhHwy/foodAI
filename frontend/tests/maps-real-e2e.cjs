// LIVE backend/provider/tile E2E. Only browser GPS is simulated. Never record tokens/passwords.
const { chromium } = require('playwright');
const fs = require('node:fs'), path = require('node:path'), assert = require('node:assert/strict');
const backend = process.env.FOODAI_LIVE_BACKEND, frontend = process.env.FOODAI_LIVE_FRONTEND;
if (!backend?.startsWith('http://127.0.0.1:') || frontend !== 'http://127.0.0.1:5500') throw Error('Explicit loopback services required');
const out = path.resolve(__dirname, '../../artifacts/maps-real', new Date().toISOString().replace(/[:.]/g, '-'));
fs.mkdirSync(out, { recursive: true });
// LIVE acceptance always uses default browser networking.
if (process.env.FOODAI_TILE_DIAGNOSTIC_IP) throw Error('DNS diagnostic overrides are forbidden in LIVE acceptance');
let tileRequests = 0, desktopDecodedTiles = 0, mobileDecodedTiles = 0;
const cases = [], pageErrors = [], consoleErrors = [], failedRequests = [], calls = [], tiles = [];
let browser, page, context; const results = {}; let loginStatus = null;
async function tc(id, name, fn) {
    try { await fn(); cases.push({ id, name, status: 'PASS' }); console.log('PASS ' + id); }
    catch (e) { cases.push({ id, name, status: 'FAIL', reason: e.message.replace(/Bearer\s+\S+/g, 'Bearer [REDACTED]') }); console.log('FAIL ' + id);
        if (page) await page.screenshot({ path: path.join(out, id + '-failure.png'), fullPage: true }); }
}
async function search(mode) {
    const waiting = page.waitForResponse(r => r.url() === backend + '/api/v1/places/nearby' && r.request().method() === 'POST');
    await page.locator('[data-action="nearby-search"]').click(); const response = await waiting;
    assert.equal(response.status(), 200); const body = await response.json();
    results[mode] = { data: body, cors: (await response.allHeaders())['access-control-allow-origin'] };
    await page.locator('[data-places-status="success"], [data-places-status="empty"]').waitFor();
}
(async () => {
    try {
        browser = await chromium.launch({ headless: true });
        context = await browser.newContext({ viewport: { width: 1280, height: 960 }, permissions: ['geolocation'],
            geolocation: { latitude: 10.7725, longitude: 106.6980, accuracy: 25 } });
        await context.addInitScript(base => { window.FOODAI_API_BASE_URL = base; }, backend);
        page = await context.newPage(); page.setDefaultTimeout(12000);
        page.on('pageerror', e => pageErrors.push(e.message));
        page.on('console', m => { if (m.type() === 'error') consoleErrors.push(m.text()); });
        page.on('requestfailed', r => failedRequests.push({ host: new URL(r.url()).hostname, path: new URL(r.url()).pathname, observedUtc: new Date().toISOString(), error: r.failure()?.errorText }));
        page.on('request', r => {
            const u = new URL(r.url());
            if (u.hostname === 'tile.openstreetmap.de') tileRequests++;
            assert.ok(!u.searchParams.has('apiKey') && !('x-api-key' in r.headers()), 'Provider key appeared in browser request');
            if (r.url() === backend + '/api/v1/places/nearby') calls.push({ method: r.method(), bearer: /^Bearer\s+\S+/.test(r.headers().authorization || ''), body: r.postDataJSON() });
        });
        page.on('response', r => { if (new URL(r.url()).hostname === 'tile.openstreetmap.de') tiles.push({ path: new URL(r.url()).pathname, observedUtc: new Date().toISOString(), status: r.status(), contentType: r.headers()['content-type'] }); });
        await page.goto(frontend); await page.locator('form[data-auth-form="auth-login"]').waitFor();
        const form = page.locator('form[data-auth-form="auth-login"]');
        await form.locator('[name="email"]').fill(process.env.FOODAI_LIVE_QA_EMAIL);
        await form.locator('[name="password"]').fill(process.env.FOODAI_LIVE_QA_PASSWORD);
        const login = page.waitForResponse(r => r.url() === backend + '/api/v1/auth/login');
        await form.locator('[type="submit"]').click(); loginStatus = (await login).status();
        if (loginStatus !== 200) throw Error('BLOCKED: actual QA login failed (HTTP ' + loginStatus + ')');
        await page.locator('.sidebar').waitFor();
        await tc('TC-01', 'sidebar navigation', async () => { await page.locator('.sidebar [data-action="nearby"]').click(); await page.locator('[data-location-status="idle"]').waitFor(); });
        await tc('TC-02', 'grocery mode', async () => { await page.locator('[data-mode="grocery"]').click(); assert.equal(calls.length, 0); });
        await tc('TC-03', 'explicit GPS activation', async () => { await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor(); assert.equal(calls.length, 0); assert.equal(await page.locator('.leaflet-container').count(), 0); });
        await tc('TC-04', 'provider consent', async () => { await page.locator('#nearby-consent').check(); await page.locator('.leaflet-container').waitFor(); assert.equal(calls.length, 0); });
        await tc('TC-05', 'real authenticated POST', async () => { await search('grocery'); assert.equal(calls[0].method, 'POST'); assert.ok(calls[0].bearer); assert.equal(calls[0].body.consent, true); });
        await tc('TC-06', 'real grocery POI response', async () => { assert.ok(results.grocery?.data.places.length > 0); assert.equal(results.grocery.data.provider, 'Geoapify / OpenStreetMap'); });
        await tc('TC-07', 'real tiles and Leaflet markers', async () => { await page.locator('[data-tile-status="ready"]').waitFor(); assert.ok(tiles.some(t => t.status === 200 && t.contentType?.startsWith('image/')), 'Live OSM tile not loaded'); await page.waitForFunction(() => [...document.querySelectorAll('img.leaflet-tile')].length > 0 && [...document.querySelectorAll('img.leaflet-tile')].every(img => img.complete && img.naturalWidth > 0)); desktopDecodedTiles = await page.locator('img.leaflet-tile').evaluateAll(images => images.filter(img => img.complete && img.naturalWidth > 0).length); assert.equal(await page.locator('.leaflet-marker-icon').count(), results.grocery.data.places.length); });
        await tc('TC-08', 'list matches API', async () => { const names = await page.locator('.nearby-place h3').allTextContents(); assert.deepEqual(names, results.grocery.data.places.map(p => p.name || 'Địa điểm chưa có tên')); await page.screenshot({ path: path.join(out, 'desktop-grocery.png'), fullPage: true }); });
        await tc('TC-09', 'real restaurant response', async () => { await page.locator('[data-mode="restaurant"]').click(); await page.locator('#nearby-category').selectOption('restaurant'); await page.locator('#nearby-radius').selectOption('1000'); await search('restaurant'); assert.ok(results.restaurant?.data.places.length > 0); });
        await tc('TC-10', 'filter/radius payload', async () => { assert.equal(calls[1].body.mode, 'restaurant'); assert.equal(calls[1].body.category, 'restaurant'); assert.equal(calls[1].body.radiusMeters, 1000); assert.equal(calls.length, 2); });
        await tc('TC-11', 'list focuses corresponding marker', async () => { await page.locator('[data-action="nearby-place"]').first().click(); await page.locator('.leaflet-popup-content').waitFor(); assert.equal(await page.locator('.leaflet-popup-content').innerText(), results.restaurant.data.places[0].name || 'Địa điểm chưa có tên'); });
        await tc('TC-12', 'marker selects corresponding list item', async () => { await page.locator('.leaflet-marker-icon').first().focus(); await page.keyboard.press('Enter'); assert.equal(await page.locator('.nearby-place.is-selected').first().getAttribute('data-place-id'), results.restaurant.data.places[0].id); });
        await tc('TC-13', 'real Google Maps destination link', async () => { const link = page.locator('.nearby-place a').first(); const url = new URL(await link.getAttribute('href')); assert.equal(url.searchParams.get('destination'), `${results.restaurant.data.places[0].latitude},${results.restaurant.data.places[0].longitude}`); assert.equal(url.searchParams.has('origin'), false); assert.equal(await link.getAttribute('target'), '_blank'); const opened = context.waitForEvent('page'); await link.click(); const popup = await opened; await popup.waitForURL('https://www.google.com/maps/**', { waitUntil: 'commit' }); await popup.close(); });
        await tc('TC-17', 'responsive desktop/mobile', async () => { await page.setViewportSize({ width: 390, height: 844 }); assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)); await page.waitForFunction(() => [...document.querySelectorAll('img.leaflet-tile')].length > 0 && [...document.querySelectorAll('img.leaflet-tile')].every(img => img.complete && img.naturalWidth > 0)); mobileDecodedTiles = await page.locator('img.leaflet-tile').evaluateAll(images => images.filter(img => img.complete && img.naturalWidth > 0).length); await page.screenshot({ path: path.join(out, 'mobile-restaurant.png'), fullPage: true }); });
        await tc('TC-18', 'provider attribution', async () => { assert.match(await page.locator('.leaflet-control-attribution').innerText(), /Leaflet.*OpenStreetMap.*FOSSGIS/); assert.ok(await page.locator('a[href="https://www.geoapify.com/"]').count()); });
        await tc('TC-14', 'withdraw consent clears map/results', async () => { await page.locator('#nearby-consent').uncheck(); assert.equal(await page.locator('.leaflet-container').count(), 0); assert.equal(await page.locator('.nearby-place').count(), 0); });
        await tc('TC-15', 'clear position prevents further requests', async () => { await page.locator('[data-action="nearby-clear"]').click(); assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(), true); assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null); assert.equal(calls.length, 2); });
        await tc('TC-16', 'console/network/CORS', async () => { assert.deepEqual(pageErrors, []); assert.deepEqual(consoleErrors, []); // Keep expected Leaflet lifecycle cancellations in the receipt; fail transport errors.
            assert.deepEqual(failedRequests.filter(r => !(r.host === 'tile.openstreetmap.de' && r.error === 'net::ERR_ABORTED')), []); assert.equal(results.grocery.cors, frontend); assert.equal(results.restaurant.cors, frontend); });
        await tc('SECURITY', 'storage and unauthorized request', async () => {
            const storage = await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage })); assert.ok(!storage.includes('10.7725') && !storage.includes('106.698'));
            const denied = await page.evaluate(async base => (await fetch(base + '/api/v1/places/nearby', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ consent: false }) })).status, backend);
            assert.equal(denied, 401);
        });
    } catch (e) { cases.push({ id: 'AUTH_OR_STARTUP', status: 'BLOCKED', reason: e.message }); console.log('BLOCKED auth/startup; details in sanitized results'); }
    finally {
        if (browser) await browser.close();
        const summary = { loginStatus, gps: 'PUBLIC_COORDINATE_BROWSER_MOCK_ONLY', backend: 'REAL', geoapify: 'REAL', tiles: 'REAL',
            networkMode: 'DEFAULT_NETWORK', tileProvider: 'OSM Deutschland / FOSSGIS',
            tileRequests, tileHttp200: tiles.filter(t => t.status === 200).length, tileHttpErrors: tiles.filter(t => t.status >= 400).length,
            tileTransportFailures: failedRequests.filter(r => r.host === 'tile.openstreetmap.de' && r.error !== 'net::ERR_ABORTED').length,
            tileCancellations: failedRequests.filter(r => r.host === 'tile.openstreetmap.de' && r.error === 'net::ERR_ABORTED').length, desktopDecodedTiles, mobileDecodedTiles,
            backendPlacesPosts: calls.length, liveGeoapifyQueries: Object.keys(results).length,
            unauthorizedNegativePosts: calls.filter(c => !c.bearer).length,
            counts: Object.fromEntries(Object.entries(results).map(([k,v]) => [k,v.data.places.length])), cases, pageErrors, consoleErrors, failedRequests, tileResponseDetails: tiles, tileResponses: tiles.length };
        fs.writeFileSync(path.join(out, 'results.json'), JSON.stringify(summary, null, 2));
        console.log('ARTIFACTS ' + out); console.log(JSON.stringify({ PASS: cases.filter(c => c.status === 'PASS').length, FAIL: cases.filter(c => c.status === 'FAIL').length, BLOCKED: cases.filter(c => c.status === 'BLOCKED').length, liveGeoapifyQueries: Object.keys(results).length }));
        if (cases.some(c => c.status !== 'PASS')) process.exitCode = 1;
    }
})().catch(() => { process.exitCode = 1; });
