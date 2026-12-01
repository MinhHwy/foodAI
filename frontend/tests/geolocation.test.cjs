const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.join(__dirname, '../js/core/geolocation.js'), 'utf8');

function fixture(overrides = {}) {
    const context = vm.createContext({ window: {}, navigator: {}, isSecureContext: true, setTimeout, clearTimeout });
    vm.runInContext(source, context);
    const timers = new Map(); let tick = 100, timerId = 0, calls = 0, success, failure, options;
    const geo = { getCurrentPosition(ok, bad, config) { calls++; success = ok; failure = bad; options = config; } };
    const service = context.createLocationService({ geolocation: geo, secureContext: true,
        now: () => tick, setTimer(fn, ms) { const id = ++timerId; timers.set(id, { fn, ms }); return id; },
        cancelTimer(id) { timers.delete(id); }, ...overrides });
    return { service, context, timers, get calls() { return calls; }, get options() { return options; },
        succeed(coords = { latitude: 10.7769, longitude: 106.7009, accuracy: 24 }) { success({ coords }); },
        fail(code) { failure({ code, message: 'Do not expose raw provider details' }); },
        advance(ms) { tick += ms; } };
}
const request = f => f.service.requestCurrentPosition({ userInitiated: true });

test('idle initialization never requests permission; explicit user action is required', async () => {
    const f = fixture(); assert.equal(f.service.getSnapshot().status, 'idle'); assert.equal(f.calls, 0);
    assert.equal((await f.service.requestCurrentPosition()).error, 'USER_ACTION_REQUIRED'); assert.equal(f.calls, 0);
});

test('success exposes a bounded in-memory position and conservative native options', async () => {
    const f = fixture(); const pending = request(f); assert.equal(f.service.getSnapshot().status, 'requesting');
    f.succeed(); const result = await pending;
    assert.equal(result.status, 'success'); assert.equal(result.position.latitude, 10.7769);
    assert.equal(result.position.expiresAt - result.position.capturedAt, 300000);
    assert.equal(f.options.maximumAge, 0); assert.equal(f.options.enableHighAccuracy, false); assert.equal(f.options.timeout, 10000);
    assert.ok(Object.isFrozen(result.position)); f.service.clear(); assert.equal(f.timers.size, 0);
});

for (const [code, expected] of [[1, 'PERMISSION_DENIED'], [2, 'POSITION_UNAVAILABLE'], [3, 'TIMEOUT'], [99, 'POSITION_UNAVAILABLE']]) {
    test(`native failure ${code} becomes ${expected} without raw location/provider details`, async () => {
        const f = fixture(); const pending = request(f); f.fail(code); const result = await pending;
        assert.equal(result.status, 'error'); assert.equal(result.error, expected); assert.equal(result.position, null);
        assert.equal(f.timers.size, 0); assert.ok(!JSON.stringify(result).includes('provider details'));
    });
}

test('unsupported browser and insecure origin never call native geolocation', async () => {
    const unsupported = fixture({ geolocation: undefined });
    assert.equal((await request(unsupported)).error, 'UNSUPPORTED'); assert.equal(unsupported.calls, 0);
    const insecure = fixture({ secureContext: false });
    assert.equal((await request(insecure)).error, 'INSECURE_CONTEXT'); assert.equal(insecure.calls, 0);
});

test('synchronous security errors are reported without escaping the UI flow', async () => {
    const f = fixture({ geolocation: { getCurrentPosition() { const e = new Error('private detail'); e.name = 'SecurityError'; throw e; } } });
    assert.equal((await request(f)).error, 'PERMISSION_DENIED'); assert.equal(f.timers.size, 0);
});

test('autoLocateIfGranted acquires location only when permission is granted, never on prompt/denied', async () => {
    const promptF = fixture({ permissions: { query: async () => ({ state: 'prompt' }) } });
    await promptF.service.autoLocateIfGranted();
    assert.equal(promptF.calls, 0);

    const deniedF = fixture({ permissions: { query: async () => ({ state: 'denied' }) } });
    await deniedF.service.autoLocateIfGranted();
    assert.equal(deniedF.calls, 0);

    const grantedF = fixture({ permissions: { query: async () => ({ state: 'granted' }) } });
    const pending = grantedF.service.autoLocateIfGranted();
    await new Promise(r => setImmediate(r));
    assert.equal(grantedF.calls, 1);
    grantedF.succeed({ latitude: 16.0544, longitude: 108.2022, accuracy: 20 });
    const res = await pending;
    assert.equal(res.status, 'success');
    assert.equal(res.position.latitude, 16.0544);
});

test('invalid latitude, longitude and accuracy are never accepted as locations', async () => {
    for (const coords of [null, { latitude: 91, longitude: 0, accuracy: 1 },
        { latitude: 0, longitude: -181, accuracy: 1 }, { latitude: 0, longitude: 0, accuracy: -1 },
        { latitude: NaN, longitude: 0, accuracy: 1 }]) {
        const f = fixture(); const pending = request(f); f.succeed(coords);
        assert.equal((await pending).error, 'INVALID_POSITION'); assert.equal(f.timers.size, 0);
    }
});

test('duplicate activations reuse the current request instead of prompting repeatedly', async () => {
    const f = fixture(); const first = request(f), second = request(f);
    assert.equal(first, second); assert.equal(f.calls, 1); f.fail(3); await first;
});

test('watchdog bounds a stalled permission prompt and ignores late success', async () => {
    const f = fixture(); const pending = request(f);
    const watchdog = [...f.timers.values()][0]; assert.equal(watchdog.ms, 10500); watchdog.fn();
    assert.equal((await pending).error, 'TIMEOUT'); f.succeed(); assert.equal(f.service.getSnapshot().position, null);
});

test('clear cancels UI waiting and prevents stale callbacks leaking into a new request', async () => {
    const f = fixture(); const first = request(f); f.service.clear(); await first;
    f.succeed(); assert.equal(f.service.getSnapshot().status, 'idle');
    const next = request(f); f.succeed({ latitude: 0, longitude: 0, accuracy: 0 });
    assert.equal((await next).position.latitude, 0); f.service.clear(); assert.equal(f.timers.size, 0);
});

test('expired positions are erased even when background timers have been delayed', async () => {
    const f = fixture(); const pending = request(f); f.succeed(); await pending; f.advance(300001);
    const result = f.service.getSnapshot(); assert.equal(result.position, null); assert.equal(result.status, 'idle');
    assert.equal(result.error, 'EXPIRED'); assert.equal(f.timers.size, 0);
});

test('expiry timer clears data and subscriptions can be removed', async () => {
    const f = fixture(); const statuses = []; const unsubscribe = f.service.subscribe(value => statuses.push(value.status));
    const pending = request(f); f.succeed(); await pending;
    [...f.timers.values()][0].fn(); assert.equal(f.service.getSnapshot().position, null);
    assert.deepEqual(statuses, ['requesting', 'success', 'idle']); unsubscribe(); f.service.clear();
    assert.equal(statuses.length, 3);
});
