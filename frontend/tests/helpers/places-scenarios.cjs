// QA-only core. Browser/HTTP adapters belong to places-browser.cjs (test stage).
'use strict';

const idPattern = /^[a-z0-9][a-z0-9-]*$/;
function message(error) {
    return String(error instanceof Error ? error.message : error).slice(0, 2000);
}
function requireId(id) {
    if (typeof id !== 'string' || !idPattern.test(id)) throw new Error('Invalid scenario or step ID');
}
function createFixture(defaults = {}) {
    return structuredClone(defaults);
}
function parseOptions(args, ids) {
    if (!Array.isArray(args) || !Array.isArray(ids)) throw new Error('Invalid runner arguments');
    ids.forEach(requireId);
    if (new Set(ids).size !== ids.length) throw new Error('Duplicate scenario ID');
    const options = { list: false, scenario: null, order: 'canonical', fault: null };
    const seen = new Set();
    for (const arg of args) {
        if (typeof arg !== 'string') throw new Error('Invalid runner argument');
        const equals = arg.indexOf('=');
        const flag = equals < 0 ? arg : arg.slice(0, equals);
        const value = equals < 0 ? null : arg.slice(equals + 1);
        if (seen.has(flag)) throw new Error('Duplicate runner option');
        seen.add(flag);
        if (flag === '--list' && value === null) options.list = true;
        else if (flag === '--scenario' && ids.includes(value)) options.scenario = value;
        else if (flag === '--order' && ['canonical', 'reverse'].includes(value)) options.order = value;
        else if (flag === '--fault' && value !== null) {
            const parts = value.split(':');
            if (parts.length !== 2 || !['setup', 'step'].includes(parts[0]) || !ids.includes(parts[1]))
                throw new Error('Invalid fault target');
            options.fault = { phase: parts[0], scenarioId: parts[1] };
        } else throw new Error('Unknown or invalid runner option');
    }
    if (options.list && args.length !== 1) throw new Error('List cannot be combined with execution options');
    if (options.fault && options.scenario && options.fault.scenarioId !== options.scenario)
        throw new Error('Fault target is not selected');
    return options;
}
function validateScenario(scenario) {
    requireId(scenario.id);
    if (!Array.isArray(scenario.steps) || !scenario.steps.length) throw new Error('Scenario requires steps');
    if (scenario.setup !== undefined && typeof scenario.setup !== 'function') throw new Error('Invalid setup');
    const ids = new Set();
    for (const step of scenario.steps) {
        requireId(step.id);
        if (step.id === 'setup' || ids.has(step.id) || typeof step.run !== 'function') throw new Error('Invalid step');
        ids.add(step.id);
    }
}
async function bounded(run, milliseconds, label) {
    let timer;
    try {
        return await Promise.race([
            Promise.resolve().then(run),
            new Promise((_, reject) => { timer = setTimeout(() => reject(new Error(label + ' timed out')), milliseconds); })
        ]);
    } finally { clearTimeout(timer); }
}
function timeout(value, fallback) {
    if (value === undefined) return fallback;
    if (!Number.isInteger(value) || value < 1 || value > 60000) throw new Error('Invalid runner timeout');
    return value;
}
function settings(adapters) {
    if (adapters.createResources !== undefined && typeof adapters.createResources !== 'function') throw new Error('Invalid resource factory');
    if (adapters.screenshot !== undefined && typeof adapters.screenshot !== 'function') throw new Error('Invalid screenshot adapter');
    return {
        ...adapters,
        stepTimeoutMs: timeout(adapters.stepTimeoutMs, 10000),
        cleanupTimeoutMs: timeout(adapters.cleanupTimeoutMs, 2000),
        screenshotTimeoutMs: timeout(adapters.screenshotTimeoutMs, 2000)
    };
}
async function execute(scenario, adapters, fault) {
    const cases = [], errors = [], disposers = [];
    const abort = new AbortController();
    const state = createFixture(scenario.defaults || {});
    let root = null, acceptingCleanup = true;
    const context = {
        state, resources: {}, signal: abort.signal,
        onCleanup(dispose) {
            if (!acceptingCleanup || typeof dispose !== 'function') throw new Error('Invalid cleanup registration');
            disposers.push(dispose);
        }
    };
    const addError = (phase, error) => errors.push({ scenarioId: scenario.id, phase, message: message(error), rootId: root });
    async function phase(id, name, run, inject) {
        const fullId = scenario.id + '/' + id;
        if (root) {
            cases.push({ scenarioId: scenario.id, stepId: id, id: fullId, name, status: 'BLOCKED', blockedBy: root });
            return;
        }
        try {
            await bounded(() => {
                if (inject) throw new Error('INJECTED_' + inject.toUpperCase() + '_FAILURE');
                return run(context);
            }, adapters.stepTimeoutMs, fullId);
            cases.push({ scenarioId: scenario.id, stepId: id, id: fullId, name, status: 'PASS' });
        } catch (error) {
            root = fullId;
            abort.abort();
            const record = { scenarioId: scenario.id, stepId: id, id: fullId, name, status: 'FAIL', error: message(error) };
            cases.push(record);
            if (adapters.screenshot) {
                try {
                    const evidence = await bounded(() => adapters.screenshot(context, { ...record }), adapters.screenshotTimeoutMs, 'Screenshot');
                    if (typeof evidence === 'string') record.screenshot = evidence;
                    else record.screenshotUnavailable = 'Adapter returned no screenshot';
                } catch (secondary) { addError('screenshot', secondary); }
            } else record.screenshotUnavailable = 'No screenshot adapter';
        }
    }
    try {
        await phase('setup', scenario.name || scenario.id, async ctx => {
            if (adapters.createResources) await adapters.createResources(ctx, scenario.id);
            if (fault?.phase === 'setup') throw new Error('INJECTED_SETUP_FAILURE');
            if (scenario.setup) await scenario.setup(ctx);
        });
        for (let index = 0; index < scenario.steps.length; index++) {
            const step = scenario.steps[index];
            await phase(step.id, step.name || step.id, step.run, fault?.phase === 'step' && index === 0 ? 'step' : null);
        }
    } finally {
        acceptingCleanup = false;
        abort.abort();
        // LIFO: register context close first, pending route/clock cleanup afterwards.
        for (let index = disposers.length - 1; index >= 0; index--) {
            try { await bounded(() => disposers[index](), adapters.cleanupTimeoutMs, 'Cleanup'); }
            catch (error) { addError('cleanup', error); }
        }
    }
    return {
        scenarioId: scenario.id, cases, errors,
        queryCount: Array.isArray(state.queries) ? state.queries.length : 0,
        tileCount: Number.isSafeInteger(state.tileCount) && state.tileCount >= 0 ? state.tileCount : 0
    };
}
async function runSuite(scenarios, adapters = {}) {
    if (!Array.isArray(scenarios)) throw new Error('Invalid scenarios');
    scenarios.forEach(validateScenario);
    const options = parseOptions(adapters.args || [], scenarios.map(scenario => scenario.id));
    const configured = settings(adapters);
    let selected = scenarios.filter(scenario => !options.scenario || scenario.id === options.scenario);
    if (options.order === 'reverse') selected = [...selected].reverse();
    const results = [];
    if (!options.list) {
        for (const scenario of selected) results.push(await execute(scenario, configured, options.fault?.scenarioId === scenario.id ? options.fault : null));
    }
    const cases = results.flatMap(result => result.cases);
    const errors = results.flatMap(result => result.errors);
    const counts = Object.fromEntries(['PASS', 'FAIL', 'BLOCKED'].map(status => [status, cases.filter(row => row.status === status).length]));
    return {
        cases, errors, scenarios: results, counts,
        listedScenarios: options.list ? selected.map(({ id, name }) => ({ id, name: name || id })) : [],
        queryCount: results.reduce((sum, result) => sum + result.queryCount, 0),
        tileCount: results.reduce((sum, result) => sum + result.tileCount, 0),
        places: 'MOCK_HTTP_NOT_REAL_GEOAPIFY', tiles: 'LOCAL_IMAGE_FIXTURE_NOT_LIVE_OSM', database: false,
        exitCode: counts.FAIL || counts.BLOCKED || errors.length ? 1 : 0
    };
}
async function publishReport(report, write) {
    if (typeof write !== 'function') throw new Error('Report writer required');
    try {
        await write(structuredClone(report));
        return { ...report, reportWritten: true };
    } catch (error) {
        return { ...report, errors: [...report.errors, { phase: 'report', message: message(error) }], exitCode: 1, reportWritten: false };
    }
}
module.exports = { createFixture, parseOptions, runSuite, publishReport };
