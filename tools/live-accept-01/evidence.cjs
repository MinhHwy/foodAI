'use strict';
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');

class Blocked extends Error { constructor(code) { super(code); this.code = code; this.name = 'Blocked'; } }
const caseIds = new Set(['setup','login','menu-contract','select-ingredients','handoff','consent','grocery','filter','map-directions','privacy']);
const caseCodes = new Set(['ASSERTION_FAILED','OPERATION_FAILED','LIVE_PROVIDER_UNAVAILABLE','LIVE_POI_EMPTY','LIVE_ELIGIBLE_MENU_UNAVAILABLE']);
function sanitizeCases(cases) {
    if (!Array.isArray(cases) || !cases.length || cases.length > 10) throw new Error('INVALID_BROWSER_CASES');
    const seen = new Set();
    return cases.map(c => {
        if (!c || !caseIds.has(c.id) || seen.has(c.id) || !['PASS','FAIL','BLOCKED'].includes(c.status) || (c.blockedBy !== undefined && !caseIds.has(c.blockedBy))) throw new Error('INVALID_BROWSER_CASE');
        seen.add(c.id);
        return { id:c.id, status:c.status, ...(c.code===undefined?{}:{code:caseCodes.has(c.code)?c.code:'OPERATION_FAILED'}), ...(c.blockedBy===undefined?{}:{blockedBy:c.blockedBy}) };
    });
}
class BrowserFailure extends Error {
    constructor(blocked, cases) { super('Browser acceptance failed'); this.blocked=blocked; this.cases=sanitizeCases(cases); }
}
// Never serialize arbitrary exceptions, request data or private configuration.
function safeError(error) {
    if (error instanceof BrowserFailure) {
        const root=error.cases.find(c=>c.status==='FAIL') || error.cases.find(c=>c.status==='BLOCKED'&&!c.blockedBy);
        return root ? {code:root.code||'OPERATION_FAILED',caseId:root.id} : {code:'OPERATION_FAILED'};
    }
    return { code: error instanceof Blocked && /^[A-Z0-9_]{1,80}$/.test(error.code) ? error.code : error?.code==='ERR_ASSERTION'?'ASSERTION_FAILED':'OPERATION_FAILED' };
}
function redact(value, secrets = []) {
    let text = String(value);
    for (const secret of secrets.filter(x => typeof x === 'string' && x.length).sort((a,b) => b.length-a.length)) text = text.split(secret).join('[REDACTED]');
    return text.replace(/Bearer\s+\S+/gi, 'Bearer [REDACTED]')
        .replace(/\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\b/g, '[JWT]')
        .replace(/[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/gi, '[ACCOUNT]');
}
const fingerprint = value => crypto.createHash('sha256').update(JSON.stringify(value)).digest('hex');
function deadline(action, ms, code = 'DEADLINE') {
    if (!Number.isInteger(ms) || ms < 1 || ms > 420000) throw new Blocked('INVALID_DEADLINE');
    let timer;
    return Promise.race([Promise.resolve().then(action), new Promise((_, reject) => { timer = setTimeout(() => reject(new Blocked(code)), ms); })]).finally(() => clearTimeout(timer));
}
function outcome() { return { status: 'PASS', root: null, secondary: [], reportWritten: false }; }
function record(report, error, phase) {
    const item = { phase: /^[a-z-]{1,40}$/.test(phase) ? phase : 'unknown-phase', ...safeError(error) };
    if (!report.root) report.root = item; else report.secondary.push(item);
    if(error instanceof BrowserFailure) report.cases=sanitizeCases(error.cases);
    if (!(error instanceof Blocked || error instanceof BrowserFailure && error.blocked) || report.status === 'FAIL') report.status = 'FAIL';
    else if (report.status === 'PASS') report.status = 'BLOCKED';
    return report;
}
const exitCode = report => report.status === 'PASS' ? 0 : report.status === 'FAIL' ? 1 : 2;
async function finish({ run, cleanups = [], write, emit = value => process.stdout.write(value + '\n'), ms = 5000 }) {
    const report = outcome();
    try { await run(report); } catch (error) { record(report, error, 'run'); }
    for (const [phase, close] of cleanups) {
        try { await deadline(close, ms); }
        catch (error) {
            record(report, error, phase);
            // Shared catalog drift is an unmet integrity precondition, not a resource
            // cleanup failure. Preserve an earlier FAIL and never downgrade close errors.
            const catalogDrift = phase === 'integrity' && error instanceof Blocked && error.code === 'CATALOG_DRIFT';
            if (!catalogDrift) report.status = 'FAIL';
        }
    }
    try { await deadline(() => write(report), ms); report.reportWritten = true; }
    catch (_) { record(report, new Error(), 'report-write'); }
    report.exitCode = exitCode(report);
    try { emit(JSON.stringify({status:report.status,root:report.root,secondary:report.secondary,...(report.cases?{cases:sanitizeCases(report.cases)}:{}),reportWritten:report.reportWritten,exitCode:report.exitCode})); } catch (_) { record(report, new Error(), 'report-stdout'); report.exitCode = exitCode(report); }
    return report;
}
function createRun(root, runId) {
    if (!/^[A-Za-z0-9][A-Za-z0-9_-]{0,79}$/.test(runId)) throw new Blocked('INVALID_RUN_ID');
    const realRoot = fs.realpathSync(root);
    for(let cursor=path.resolve(root);;cursor=path.dirname(cursor)) {
        if(fs.lstatSync(cursor).isSymbolicLink()) throw new Blocked('EVIDENCE_SYMLINK');
        if(cursor===path.dirname(cursor)) break;
    }
    const target = path.join(realRoot, runId);
    fs.mkdirSync(target); // exclusive: EEXIST must never become overwrite.
    return target;
}
function writeReport(dir, report) {
    // Allowlist evidence fields; no arbitrary strings, account, target config or provider payloads.
    const publicReport = { status: report.status, root: report.root, secondary: report.secondary,
        ...(report.cases?{cases:sanitizeCases(report.cases)}:{}),reportWritten: true, exitCode: exitCode(report) };
    fs.writeFileSync(path.join(dir, 'result.json'), JSON.stringify(publicReport, null, 2), { flag: 'wx', mode: 0o600 });
}
class Budget {
    constructor({ places = 0, tiles = 0 } = {}) {
        if (![places, tiles].every(Number.isSafeInteger) || places < 0 || places > 4 || tiles < 0 || tiles > 160) throw new Blocked('INVALID_BUDGET');
        this.used = { places, tiles }; this.limits = { places: 4, tiles: 160 }; this.phase = null;
    }
    begin(phase) {
        const caps = { browser: [2,48], desktop: [1,48], phone: [1,64] };
        if (!caps[phase] || this.phase) throw new Blocked('CAMPAIGN_RESUME_NOT_ALLOWED');
        this.phase = phase; this.phaseUsed = { places: 0, tiles: 0 }; this.caps = { places: caps[phase][0], tiles: caps[phase][1] };
    }
    reserve(kind) {
        if (!this.phase || !Object.hasOwn(this.limits, kind)) throw new Blocked('BUDGET_NOT_READY');
        if (this.used[kind] >= this.limits[kind] || this.phaseUsed[kind] >= this.caps[kind]) throw new Blocked('REQUEST_BUDGET_EXHAUSTED');
        this.used[kind]++; this.phaseUsed[kind]++;
        return { ...this.used };
    }
}
// Register ownership before factory resolution. Shutdown invalidates pending work;
// a late resource is closed before it can be returned to the adapter.
class ResourceScope {
    constructor(registerCleanup) { this.register=registerCleanup; this.stopped=false; this.closers=[]; }
    stop() {
        this.stopped=true;
        // Start every close immediately, before slower integrity probes. Registered
        // cleanup handlers still await/rethrow each rejection for secondary evidence.
        for(const close of this.closers) close().catch(()=>{});
    }
    active() { if(this.stopped) throw new Blocked('ACCEPTANCE_STOPPED'); }
    async create(kind, factory) {
        this.active();
        let resource,closing;
        const ready=Promise.resolve().then(()=>{this.active();return factory();}).then(value=>{resource=value;return value;});
        const close=()=>closing || (closing=ready.then(value=>value.close()));
        this.closers.push(close);
        this.register('owned-'+kind+'-close',close);
        await ready;
        if(this.stopped) { await close(); throw new Blocked('ACCEPTANCE_STOPPED'); }
        return new Proxy(resource,{get:(target,key)=>{
                if(key==='close')return close;
                const value=Reflect.get(target,key,target);
                if(typeof value!=='function')return value;
                if(key==='newContext'||key==='newPage')return (...args)=>this.create(key==='newContext'?'context':'page',()=>value.apply(target,args));
                return (...args)=>{this.active();return value.apply(target,args);};
        }});
    }
}
module.exports = { Blocked, BrowserFailure, sanitizeCases, ResourceScope, safeError, redact, fingerprint, deadline, outcome, record, exitCode, finish, createRun, writeReport, Budget };
