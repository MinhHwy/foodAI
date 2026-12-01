'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { createFixture, parseOptions, runSuite, publishReport } = require('./helpers/places-scenarios.cjs');
const one = (id = 'a', run = async () => {}) => ({ id, steps: [{ id: 'check', run }] });

test('U1 fixtures clone nested defaults without mutating seed', () => {
    const seed = { poi: { name: 'QA ONLY' }, queries: [], tileCount: 0 };
    const a = createFixture(seed), b = createFixture(seed);
    a.poi.name = 'changed'; a.queries.push({ category: 'food' });
    assert.equal(seed.poi.name, 'QA ONLY'); assert.equal(b.poi.name, 'QA ONLY'); assert.deepEqual(b.queries, []);
});
test('U2 context resources are fresh and closed once per scenario', async () => {
    const seen = [], closed = [];
    const report = await runSuite([one('a'), one('b')], { createResources(ctx, id) {
        ctx.resources.page = {}; seen.push(ctx.resources.page); ctx.onCleanup(() => closed.push(id));
    }});
    assert.notEqual(seen[0], seen[1]); assert.deepEqual(closed, ['a', 'b']); assert.equal(report.exitCode, 0);
});
test('U2 partial setup closes resources and next scenario starts clean', async () => {
    const closed = [], seen = [];
    const report = await runSuite([one('a'), one('b', ctx => seen.push(ctx.state.mode))], { createResources(ctx, id) {
        ctx.onCleanup(() => closed.push(id));
        if (id === 'a') { ctx.state.mode = 'poison'; throw new Error('SETUP_ROOT'); }
    }});
    assert.deepEqual(closed, ['a', 'b']); assert.deepEqual(seen, [undefined]);
    assert.equal(report.cases[0].error, 'SETUP_ROOT'); assert.equal(report.cases[1].status, 'BLOCKED');
});
test('U3 failed precondition never invokes dependent callback and links root', async () => {
    let dependent = 0;
    const scenario = { id: 'a', setup() { throw new Error('ROOT'); }, steps: [
        { id: 'first', run() { dependent++; } }, { id: 'second', run() { dependent++; } }
    ]};
    const report = await runSuite([scenario, one('b')]);
    assert.equal(dependent, 0); assert.equal(report.exitCode, 1);
    assert.deepEqual(report.cases.slice(1, 3).map(row => [row.status, row.blockedBy]), [['BLOCKED', 'a/setup'], ['BLOCKED', 'a/setup']]);
    assert.equal(report.cases.at(-1).status, 'PASS');
});
test('U3 step error blocks only remaining steps in its scenario', async () => {
    let calls = 0;
    const report = await runSuite([{ id: 'a', steps: [
        { id: 'first', run() { throw new Error('STEP_ROOT'); } },
        { id: 'second', run() { calls++; } }
    ]}, one('b', () => calls++)]);
    assert.equal(calls, 1); assert.equal(report.cases[2].blockedBy, 'a/first'); assert.equal(report.cases[1].error, 'STEP_ROOT');
});
test('U4 screenshot failure retains root and cleanup still runs', async () => {
    let closed = 0;
    const report = await runSuite([one('a', () => { throw new Error('ROOT'); })], {
        createResources(ctx) { ctx.onCleanup(() => closed++); },
        screenshot() { throw new Error('SCREENSHOT_FAILURE'); }
    });
    assert.equal(report.cases[1].error, 'ROOT'); assert.equal(closed, 1);
    assert.equal(report.errors[0].phase, 'screenshot'); assert.equal(report.errors[0].rootId, 'a/check');
    assert.equal(report.exitCode, 1);
});
test('U4 absent page produces honest screenshot-unavailable metadata', async () => {
    const report = await runSuite([one('a', () => { throw new Error('ROOT'); })]);
    assert.equal(report.cases[1].screenshotUnavailable, 'No screenshot adapter');
    assert.equal(report.cases[1].screenshot, undefined);
});
test('U4 successful screenshot uses stable IDs and does not expose live records', async () => {
    const report = await runSuite([one('a', () => { throw new Error('ROOT'); })], { screenshot(ctx, row) {
        assert.equal(row.id, 'a/check'); row.error = 'mutated copy'; return 'qa-a-check.png';
    }});
    assert.equal(report.cases[1].error, 'ROOT'); assert.equal(report.cases[1].screenshot, 'qa-a-check.png');
});
test('U5 all cleanup callbacks run LIFO despite secondary failures', async () => {
    const order = [];
    const report = await runSuite([one()], { createResources(ctx) {
        ctx.onCleanup(() => order.push('context-close'));
        ctx.onCleanup(() => { order.push('clock-restore'); throw new Error('CLOCK_FAILURE'); });
        ctx.onCleanup(() => order.push('pending-release'));
    }});
    assert.deepEqual(order, ['pending-release', 'clock-restore', 'context-close']);
    assert.equal(report.errors[0].phase, 'cleanup'); assert.equal(report.exitCode, 1);
});
test('U5 pending route is released on setup failure without unhandled rejection', async () => {
    let released = false;
    const report = await runSuite([{ ...one(), setup(ctx) {
        let release;
        const pending = new Promise(resolve => { release = resolve; });
        ctx.onCleanup(async () => { release(); await pending; released = true; });
        throw new Error('ROOT');
    }}]);
    assert.equal(released, true); assert.equal(report.exitCode, 1);
});
test('U5 step timeout aborts signal and bounded cleanup cannot hang next callback', async () => {
    let signal, closed = false;
    const report = await runSuite([one('a', ctx => { signal = ctx.signal; return new Promise(() => {}); })], {
        stepTimeoutMs: 5, cleanupTimeoutMs: 5,
        createResources(ctx) { ctx.onCleanup(() => { closed = true; }); ctx.onCleanup(() => new Promise(() => {})); }
    });
    assert.match(report.cases[1].error, /timed out/); assert.equal(signal.aborted, true); assert.equal(closed, true);
    assert.match(report.errors[0].message, /Cleanup timed out/); assert.equal(report.exitCode, 1);
});
test('U6 injected setup and step faults remain raw failures with exact blocked rows', async () => {
    for (const phase of ['setup', 'step']) {
        const report = await runSuite([one('a'), one('b')], { args: ['--fault=' + phase + ':a'] });
        assert.equal(report.exitCode, 1); assert.equal(report.counts.FAIL, 1);
        assert.equal(report.counts.BLOCKED, phase === 'setup' ? 1 : 0);
        assert.equal(report.cases.find(row => row.status === 'FAIL').error, 'INJECTED_' + phase.toUpperCase() + '_FAILURE');
        assert.equal(report.cases.at(-1).scenarioId, 'b'); assert.equal(report.cases.at(-1).status, 'PASS');
        assert.deepEqual(report.errors, []);
        assert.equal(report.counts.PASS, phase === 'setup' ? 2 : 3);
    }
});
test('U6 report writing failure is explicit nonzero and preserves root', async () => {
    const report = await runSuite([one('a', () => { throw new Error('ROOT'); })]);
    const outcome = await publishReport(report, () => { throw new Error('DISK_FAILURE'); });
    assert.equal(outcome.exitCode, 1); assert.equal(outcome.reportWritten, false);
    assert.equal(outcome.cases[1].error, 'ROOT'); assert.equal(outcome.errors.at(-1).phase, 'report');
});
test('U6 report writer receives detached snapshot, not mutable report', async () => {
    const report = await runSuite([one()]);
    const outcome = await publishReport(report, copy => { copy.cases[0].status = 'FAIL'; });
    assert.equal(outcome.reportWritten, true); assert.equal(report.cases[0].status, 'PASS');
});
test('U7 arguments accept supported choices and reject invalid combinations', () => {
    assert.equal(parseOptions(['--scenario=b', '--order=reverse'], ['a', 'b']).scenario, 'b');
    for (const args of [['--unknown'], ['--scenario=missing'], ['--scenario='], ['--order=random'], ['--list=true'],
        ['--list', '--order=reverse'], ['--fault=cleanup:a'], ['--fault=setup:missing'], ['--fault=setup:a:extra'],
        ['--scenario=b', '--fault=setup:a'], ['--order=reverse', '--order=canonical']])
        assert.throws(() => parseOptions(args, ['a', 'b']));
    assert.throws(() => parseOptions([], ['a', 'a']));
});
test('U7 list/invalid args launch no resources; scenario and reverse order are deterministic', async () => {
    const seen = [], scenarios = [one('a'), one('b')];
    const createResources = (ctx, id) => seen.push(id);
    const listed = await runSuite(scenarios, { args: ['--list'], createResources });
    assert.equal(listed.listedScenarios.length, 2); assert.deepEqual(seen, []);
    await assert.rejects(runSuite(scenarios, { args: ['--scenario=unknown'], createResources }));
    assert.deepEqual(seen, []);
    await runSuite(scenarios, { args: ['--order=reverse'], createResources });
    assert.deepEqual(seen, ['b', 'a']); seen.length = 0;
    await runSuite(scenarios, { args: ['--scenario=b'], createResources }); assert.deepEqual(seen, ['b']);
});
test('U8 standalone/canonical/reverse preserve per-scenario outcomes and fresh counters', async () => {
    const seed = { queries: [], tileCount: 0, poi: { name: 'QA' } };
    const scenarios = ['a', 'b'].map(id => ({ ...one(id, ctx => {
        assert.equal(ctx.state.poi.name, 'QA'); assert.equal(ctx.state.queries.length, 0);
        ctx.state.poi.name = id; ctx.state.queries.push(id); ctx.state.tileCount++;
    }), defaults: seed }));
    const canonical = await runSuite(scenarios), reverse = await runSuite(scenarios, { args: ['--order=reverse'] });
    const standalone = await runSuite(scenarios, { args: ['--scenario=b'] });
    assert.equal(canonical.exitCode, 0); assert.equal(reverse.exitCode, 0); assert.equal(standalone.exitCode, 0);
    assert.equal(canonical.queryCount, 2); assert.equal(canonical.tileCount, 2);
    assert.equal(standalone.queryCount, 1); assert.equal(standalone.tileCount, 1); assert.equal(seed.poi.name, 'QA');
    assert.deepEqual(canonical.scenarios.find(s => s.scenarioId === 'b'), standalone.scenarios[0]);
    assert.deepEqual(canonical.cases.filter(row => row.scenarioId === 'b'), reverse.cases.filter(row => row.scenarioId === 'b'));
    assert.equal(canonical.places, 'MOCK_HTTP_NOT_REAL_GEOAPIFY'); assert.equal(canonical.database, false);
});
test('invalid step definitions and timeout settings are rejected before resource creation', async () => {
    let calls = 0;
    for (const scenario of [{ id: 'a', steps: [] }, { id: 'a', steps: [{ id: 'setup', run() {} }] },
        { id: 'a', steps: [{ id: 'x', run() {} }, { id: 'x', run() {} }] }])
        await assert.rejects(runSuite([scenario], { createResources() { calls++; } }));
    await assert.rejects(runSuite([one()], { stepTimeoutMs: 0, createResources() { calls++; } }));
    assert.equal(calls, 0);
});
test('screenshot timeout preserves root and cleanup always closes resources', async () => {
    let closed = false;
    const report = await runSuite([one('a', () => { throw new Error('ROOT'); })], {
        screenshotTimeoutMs: 5,
        createResources(ctx) { ctx.onCleanup(() => { closed = true; }); },
        screenshot() { return new Promise(() => {}); }
    });
    assert.equal(closed, true); assert.equal(report.cases[1].error, 'ROOT');
    assert.match(report.errors[0].message, /Screenshot timed out/); assert.equal(report.exitCode, 1);
});
test('setup timeout and secondary cleanup failure do not contaminate following scenario', async () => {
    const closed = [];
    const a = { ...one('a'), setup() { return new Promise(() => {}); } };
    const report = await runSuite([a, one('b')], {
        stepTimeoutMs: 5,
        createResources(ctx, id) { ctx.onCleanup(() => { closed.push(id); if (id === 'a') throw new Error('SECONDARY'); }); }
    });
    assert.match(report.cases[0].error, /a\/setup timed out/);
    assert.equal(report.cases[1].status, 'BLOCKED'); assert.equal(report.cases.at(-1).status, 'PASS');
    assert.deepEqual(closed, ['a', 'b']); assert.equal(report.errors[0].rootId, 'a/setup');
});
