const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');
const fixture = () => JSON.parse(read('tests/fixtures/local-stores.json'));
const date = Date.parse('2026-11-29T00:00:00Z');
const query = { latitude: 16.05, longitude: 108.2, radiusMeters: 1500, category: 'all', mode: 'grocery' };
test('FC01 exact chain filter stays local; unknown canonical chain is empty and malformed rejects', () => {
 const {api}=setup(), raw=fixture(), chainId=raw.stores[0].chainId;
 assert.ok(api.search(raw,{...query,chainId}).places.every(p=>p.chainId===chainId));
 assert.equal(api.search(raw,{...query,chainId:'qa-unmatched-chain'}).places.length,0);
 assert.throws(()=>api.search(raw,{...query,chainId:'bad chain'}));
});
function setup(options = {}) {
    const c = vm.createContext({ URL, TextEncoder, TextDecoder, AbortController, Uint8Array,
        window: { location: { href: 'http://localhost/index.html' } }, ...options });
    vm.runInContext(read('js/core/local-stores.js'), c);
    c.now = options.now || (() => date);
    c.fetcher = options.fetcher;
    const api = vm.runInContext('createLocalStores({now,fetcher,baseUrl:window.location.href})', c);
    return { c, api };
}
function response(value, options = {}) {
    const bytes = new TextEncoder().encode(typeof value === 'string' ? value : JSON.stringify(value));
    let sent = false;
    return { ok: true, redirected: false, url: 'http://localhost/data/local-stores.v1.json',
        body: { getReader: () => ({ async read() { if (sent) return { done: true }; sent = true; return { done: false, value: bytes }; }, async cancel() {}, releaseLock() {} }) }, ...options };
}
test('U01 valid catalog is defensive/immutable and shipped catalog passes schema, attribution, unique IDs and search', () => {
    const { api } = setup(); const raw = fixture(), valid = api.validate(raw);
    raw.stores[0].name = 'changed'; assert.equal(valid.stores[0].name, 'QA ONLY store');
    assert.ok(Object.isFrozen(valid.stores[0].provenance));
    const shippedRaw = JSON.parse(read('data/local-stores.v1.json'));
    const shippedApi = setup({ now: () => Date.now() }).api;
    const shipped = shippedApi.validate(shippedRaw);
    assert.ok(Object.isFrozen(shipped));
    assert.ok(shipped.stores.length > 0);
    assert.ok(shipped.sources.every(s => s.permission.verified === true && s.permission.attribution.trim().length > 0));
    assert.equal(new Set(shipped.stores.map(s => s.id)).size, shipped.stores.length);
    const searchRes = shippedApi.search(shippedRaw, { latitude: 16.0544, longitude: 108.2222, radiusMeters: 5000, category: 'all', mode: 'grocery' });
    assert.equal(searchRes.provider, 'LOCAL_CATALOG');
    assert.ok(searchRes.places.length > 0);
    assert.ok(searchRes.places.every(p => p.distanceMeters <= 5000));
});
test('U01b empty catalog fixture validates and returns zero search places without fabricating stores', () => {
    const { api } = setup();
    const emptyCatalog = { schemaVersion: 1, catalogVersion: '1.0.0-empty', checkedAt: '2026-11-29T00:00:00.000Z', regionCode: 'DN_PILOT', chains: [], sources: [], stores: [] };
    const validEmpty = api.validate(emptyCatalog);
    assert.equal(validEmpty.stores.length, 0); assert.equal(validEmpty.sources.length, 0); assert.equal(validEmpty.chains.length, 0);
    const res = api.search(emptyCatalog, query);
    assert.equal(res.provider, 'LOCAL_CATALOG');
    assert.equal(res.places.length, 0);
});
const invalidCases = {
    'schema version': f => { f.schemaVersion = 2; },
    'catalog version': f => { f.catalogVersion = ''; },
    'envelope region': f => { f.regionCode = 'OTHER'; },
    'duplicate store ID': f => f.stores.push({ ...f.stores[0] }),
    'duplicate chain ID': f => f.chains.push({ ...f.chains[0] }),
    'duplicate source ID': f => f.sources.push({ ...f.sources[0] }),
    'missing chain': f => { f.stores[0].chainId = 'missing'; },
    'missing source': f => { f.stores[0].provenance.addressSourceId = 'missing'; },
    'store name': f => { f.stores[0].name = ' '; },
    'address': f => { f.stores[0].address = ''; },
    'restaurant': f => { f.stores[0].type = 'RESTAURANT'; },
    'store region': f => { f.stores[0].regionCode = 'OTHER'; },
    'permission missing': f => { delete f.sources[0].permission; },
    'permission false': f => { f.sources[0].permission.verified = false; },
    'permission basis': f => { f.sources[0].permission.basis = ''; },
    'permission subset': f => { f.sources[0].permission.allowedUses = ['DISPLAY']; },
    'permission evidence': f => { f.sources[0].permission.evidenceUrl = 'javascript:alert(1)'; },
    'attribution missing': f => { delete f.sources[0].permission.attribution; },
    'no expiry evidence': f => { delete f.sources[0].permission.durationBasis; },
    'expiry missing': f => { delete f.sources[0].permission.validUntil; },
    'expiry exactly now': f => { f.sources[0].permission.validUntil = '2026-11-29T00:00:00Z'; },
    'expiry past': f => { f.sources[0].permission.validUntil = '2026-11-28T00:00:00Z'; },
    'source unsafe URL': f => { f.sources[0].sourceUrl = 'http://example.invalid/'; },
    'source URL credentials': f => { f.sources[0].sourceUrl = 'https://user:secret@example.invalid/'; },
    'control in URL': f => { f.sources[0].sourceUrl = 'https://example.invalid/\n'; },
    'no region evidence': f => { delete f.stores[0].provenance.regionEvidenceUrl; },
    'future checkedAt': f => { f.checkedAt = '2027-01-01T00:00:00Z'; },
    'invalid calendar': f => { f.checkedAt = '2026-02-30T00:00:00Z'; },
    'nonUTC timestamp': f => { f.checkedAt = '2026-01-01T07:00:00+07:00'; },
    'catalog before source': f => { f.checkedAt = '2025-01-01T00:00:00Z'; },
    'store after source': f => { f.stores[0].checkedAt = f.checkedAt = '2026-02-01T00:00:00Z'; },
    'latitude string': f => { f.stores[0].latitude = '16'; },
    'latitude null': f => { f.stores[0].latitude = null; },
    'latitude NaN': f => { f.stores[0].latitude = NaN; },
    'longitude infinity': f => { f.stores[0].longitude = Infinity; },
    'latitude range': f => { f.stores[0].latitude = 91; },
    'longitude range': f => { f.stores[0].longitude = -181; },
    'ID length': f => { f.stores[0].id = 'a'.repeat(81); },
    'name length': f => { f.stores[0].name = 'a'.repeat(201); },
    'address length': f => { f.stores[0].address = 'a'.repeat(501); },
    'store cap': f => { f.stores = Array.from({ length: 1001 }, (_, i) => ({ ...f.stores[0], id: `qa-${i}` })); },
    'chain cap': f => { f.chains = Array.from({ length: 201 }, (_, i) => ({ ...f.chains[0], id: `qa-${i}` })); },
    'source cap': f => { f.sources = Array.from({ length: 201 }, (_, i) => ({ ...f.sources[0], id: `qa-${i}` })); }
};
for (const [label, mutate] of Object.entries(invalidCases)) test(`U02-U04 reject entire catalog: ${label}`, () => {
    const f = fixture(); mutate(f); assert.throws(() => setup().api.validate(f));
});
test('U04 equal coordinates remain separate IDs; independent chain and coordinate limits validate structurally', () => {
    const { api } = setup(); const f = fixture(); f.chains[0].kind = 'INDEPENDENT';
    f.stores.push({ ...f.stores[0], id: 'qa-second' }); assert.equal(api.validate(f).stores.length, 2);
    for (const [latitude, longitude] of [[90, 180], [-90, -180], [0, 0]]) {
        Object.assign(f.stores[0], { latitude, longitude }); assert.doesNotThrow(() => api.validate(f));
    }
});
test('U05 analytic Haversine, zero and antipodes, invalid origin and radius/category rejection', () => {
    const { api } = setup(); assert.equal(api.distance(0, 0, 0, 0), 0);
    assert.ok(Math.abs(api.distance(0, 0, 1, 0) - 6371000 * Math.PI / 180) <= 1e-6);
    assert.ok(Math.abs(api.distance(0, 0, 0, 180) - 6371000 * Math.PI) <= 1e-6);
    for (const patch of [{ latitude: '16' }, { longitude: Infinity }, { radiusMeters: 100 }, { category: 'market' }, { mode: 'restaurant' }])
        assert.throws(() => api.search(fixture(), { ...query, ...patch }));
});
test('U05 raw radius boundary, stable ties/permutations, cap20, type filter', () => {
    const { api } = setup(); const f = fixture(); const s = { ...f.stores[0], latitude: 0, longitude: 0 };
    f.stores = Array.from({ length: 25 }, (_, i) => ({ ...s, id: `qa-${String(i).padStart(2, '0')}` })).reverse();
    const q = { ...query, latitude: 0, longitude: 0, radiusMeters: 500 };
    const result = api.search(f, q); assert.equal(result.places.length, 20); assert.equal(result.places[0].id, 'qa-00');
    f.stores.reverse(); assert.equal(JSON.stringify(api.search(f, q)), JSON.stringify(result));
    assert.equal(api.search(f, { ...q, category: 'food' }).places.length, 0);
    f.stores = [0.999999999, 1, 1.000000001].map((n, i) => ({ ...s, id: `qa-bound-${i}`, latitude: (500 / 6371000) * 180 / Math.PI * n }));
    const found = api.search(f, q); assert.ok(found.places.some(p => p.id === 'qa-bound-0')); assert.ok(!found.places.some(p => p.id === 'qa-bound-2'));
    for (const p of found.places) assert.ok(p.distanceMeters <= 500);
});
test('U03 permissions expire on revalidation; no stale search result replay', () => {
    let time = date; const { api } = setup({ now: () => time }); const f = fixture();
    f.sources[0].permission.validUntil = '2026-11-29T00:00:01Z'; assert.equal(api.search(f, query).places.length, 1);
    time += 1000; assert.throws(() => api.search(f, query));
});
test('U01 loader URL/options never contain GPS; bounded body and permission validation', async () => {
    const calls = []; const { api } = setup({ fetcher: async (...args) => { calls.push(args); return response(fixture()); } });
    const result = await api.request(query); assert.equal(result.provider, 'LOCAL_CATALOG'); assert.equal(result.places.length, 1);
    assert.equal(calls.length, 1); assert.equal(calls[0][0], 'http://localhost/data/local-stores.v1.json');
    assert.equal(calls[0][1].redirect, 'error'); assert.equal(calls[0][1].credentials, 'omit');
    assert.ok(!JSON.stringify(calls).includes(String(query.latitude)));
});
for (const label of ['http', 'redirect', 'wrong-url', 'malformed', 'too-large', 'network', 'abort']) test(`U01 loader fails closed: ${label}`, async () => {
    const abort = new AbortController(); if (label === 'abort') abort.abort();
    const { api } = setup({ fetcher: async () => {
        if (label === 'network') throw Error('offline');
        return response(label === 'malformed' ? '{' : label === 'too-large' ? ' '.repeat(1024 * 1024 + 1) : fixture(),
            label === 'http' ? { ok: false } : label === 'redirect' ? { redirected: true } : label === 'wrong-url' ? { url: 'https://example.invalid/redirect' } : {});
    } });
    await assert.rejects(api.request(query, abort.signal));
});
test('U08 real default controller dispatches grocery locally and restaurant only through existing API', async () => {
    const { c, api } = setup(); let local = 0, provider = 0; const listeners = [];
    c.window.FoodAILocalStores = { request: async body => { local++; return api.search(fixture(), body); } };
    c.window.FoodAILocation = { getSnapshot: () => ({ status: 'success', position: query }), subscribe: fn => listeners.push(fn) };
    c.apiFetch = async (url, opts) => { provider++; assert.equal(url, '/api/v1/places/nearby'); assert.equal(opts.body.mode, 'restaurant'); return { places: [], distanceType: 'STRAIGHT_LINE' }; };
    vm.runInContext(read('js/core/nearby-places.js'), c); const service = c.window.FoodAINearby;
    assert.equal(local + provider, 0); service.setConsent(true); await service.search({ userInitiated: true });
    assert.equal(local, 1); assert.equal(provider, 0); service.select('qa-store'); assert.equal(service.getSnapshot().selectedId, 'qa-store');
    service.setFilters({ mode: 'restaurant' }); assert.equal(service.getSnapshot().consent, false);
    service.setConsent(true); await service.search({ userInitiated: true }); assert.equal(provider, 1);
    service.setFilters({ mode: 'grocery' }); delete c.window.FoodAILocalStores; service.setConsent(true);
    assert.equal(await service.search({ userInitiated: true }), false); assert.equal(provider, 1);
    listeners.forEach(fn => fn()); assert.equal(service.getSnapshot().consent, false);
});
test('U07 permission-expiry timer clears displayed results and prevents direct selection', async () => {
    let time = date, timer; const { c, api } = setup({ now: () => time }); const f = fixture();
    f.sources[0].permission.validUntil = '2026-11-29T00:00:01Z';
    c.window.FoodAILocation = { getSnapshot: () => ({ status: 'success', position: query }), subscribe() {} };
    c.clock = () => time; c.schedule = fn => { timer = fn; return 1; }; c.cancel = () => {};
    c.request = async body => api.search(f, body);
    vm.runInContext(read('js/core/nearby-places.js'), c);
    const service = vm.runInContext('createNearbyPlaces({request,now:clock,setTimer:schedule,cancelTimer:cancel})', c);
    service.setConsent(true); await service.search({ userInitiated: true }); assert.equal(service.getSnapshot().places.length, 1);
    time += 1000; timer(); service.select('qa-store'); assert.equal(service.getSnapshot().selectedId, null);
    assert.equal(service.getSnapshot().places.length, 0); assert.equal(service.getSnapshot().status, 'error');
});
