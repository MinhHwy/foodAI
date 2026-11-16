const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs'); const path = require('node:path'); const vm = require('node:vm');
function fixture(handler = async () => ({ places: [], distanceType: 'STRAIGHT_LINE' })) {
    const listeners = new Set(); let position = { latitude: 10, longitude: 106, expiresAt: Date.now() + 10000 };
    const location = { getSnapshot: () => ({ status: position ? 'success' : 'idle', position }), subscribe: fn => listeners.add(fn) };
    const calls = [];
    const context = vm.createContext({ window: { FoodAILocation: location }, AbortController,
        apiFetch: async (url, opts) => { calls.push({ url, ...opts }); return handler(opts.body, opts.signal); } });
    vm.runInContext(fs.readFileSync(path.join(__dirname, '../js/core/nearby-places.js'), 'utf8'), context);
    return { service: context.window.FoodAINearby, calls, context,
        clearLocation() { position = null; listeners.forEach(fn => fn()); } };
}
const place = { id: 'qa-only', name: 'QA ONLY', latitude: 10.001, longitude: 106.001, distanceMeters: 156 };
const search = f => f.service.search({ userInitiated: true });

test('no location, consent or user activation means no Places request', async () => {
    const f = fixture(); await search(f); assert.equal(f.calls.length, 0);
    f.service.setConsent(true); await f.service.search(); assert.equal(f.calls.length, 0);
    f.clearLocation(); f.service.setConsent(true); await search(f); assert.equal(f.calls.length, 0);
});
test('consented search uses POST JSON through fixed internal endpoint without key or coordinate URL', async () => {
    const f = fixture(async () => ({ places: [place], distanceType: 'STRAIGHT_LINE' }));
    f.service.setConsent(true); assert.equal(await search(f), true);
    assert.equal(f.calls.length, 1); assert.equal(f.calls[0].url, '/api/v1/places/nearby'); assert.equal(f.calls[0].method, 'POST');
    assert.equal(f.calls[0].body.consent, true); assert.equal(f.calls[0].body.latitude, 10); assert.equal(f.calls[0].body.radiusMeters, 1500);
    assert.ok(!JSON.stringify(f.calls[0]).includes('apiKey')); assert.equal(f.service.getSnapshot().status, 'success');
});
test('mode/category/radius only change filters; search remains explicit', async () => {
    const f = fixture(); f.service.setConsent(true);
    assert.equal(f.service.setFilters({ mode: 'restaurant', category: 'cafe', radiusMeters: 3000 }), true);
    assert.equal(f.calls.length, 0); await search(f); assert.equal(f.calls[0].body.mode, 'restaurant'); assert.equal(f.calls[0].body.category, 'cafe');
    assert.equal(f.service.setFilters({ mode: 'grocery' }), true); assert.equal(f.service.getSnapshot().category, 'all');
    assert.equal(f.service.setFilters({ category: 'cafe' }), false); assert.equal(f.service.setFilters({ radiusMeters: 99999 }), false);
});
test('empty/error results remain empty and do not invent POIs', async () => {
    const f = fixture(); f.service.setConsent(true); await search(f);
    assert.equal(f.service.getSnapshot().status, 'empty'); assert.equal(f.service.getSnapshot().places.length, 0);
    const broken = fixture(async () => { throw Error('Chưa cấu hình GEOAPIFY_API_KEY'); });
    broken.service.setConsent(true); await search(broken);
    assert.equal(broken.service.getSnapshot().status, 'error'); assert.match(broken.service.getSnapshot().error, /GEOAPIFY/);
    assert.equal(broken.service.getSnapshot().places.length, 0);
});
test('revoking consent aborts in-flight request and ignores a late response', async () => {
    let finish; const f = fixture(() => new Promise(resolve => { finish = resolve; }));
    f.service.setConsent(true); const pending = search(f); f.service.setConsent(false);
    assert.equal(f.calls[0].signal.aborted, true); finish({ places: [place], distanceType: 'STRAIGHT_LINE' }); await pending;
    assert.equal(f.service.getSnapshot().consent, false); assert.equal(f.service.getSnapshot().places.length, 0);
});
test('location expiry/clear resets results and consent', async () => {
    const f = fixture(async () => ({ places: [place], distanceType: 'STRAIGHT_LINE' }));
    f.service.setConsent(true); await search(f); f.clearLocation();
    assert.equal(f.service.getSnapshot().consent, false); assert.equal(f.service.getSnapshot().places.length, 0);
});
test('malformed response coordinates and excessive result sets fail closed', async () => {
    for (const places of [[{ ...place, latitude: NaN }], Array(21).fill(place)]) {
        const f = fixture(async () => ({ places, distanceType: 'STRAIGHT_LINE' }));
        f.service.setConsent(true); assert.equal(await search(f), false); assert.equal(f.service.getSnapshot().status, 'error');
        assert.equal(f.service.getSnapshot().places.length, 0);
    }
});
test('Google Maps directions contain only POI destination, never user origin or key', () => {
    const f = fixture(); f.context.poi = place;
    const url = new URL(vm.runInContext('placeDirectionsUrl(poi)', f.context));
    assert.equal(url.origin, 'https://www.google.com'); assert.equal(url.searchParams.get('api'), '1');
    assert.equal(url.searchParams.get('destination'), '10.001,106.001'); assert.equal(url.searchParams.has('origin'), false);
});
