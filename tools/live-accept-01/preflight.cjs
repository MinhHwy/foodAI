'use strict';
const fs = require('node:fs');
const { Blocked, BrowserFailure, sanitizeCases } = require('./evidence.cjs');
const TASK = 'LIVE-ACCEPT-01';
const PARTIAL_SCOPE = 'PARTIAL_TC27_TC28_TC30_ZERO_PROVIDER';
const PARTIAL_CASES = Object.freeze(['TC-LIVEACC-27','TC-LIVEACC-28','TC-LIVEACC-30']);
function exactCases(actual, expected) {
    return Array.isArray(actual) && actual.length === expected.length && new Set(actual).size === expected.length && expected.every(id=>actual.includes(id));
}
function executionPolicy(a) {
    const partial=a.executionScope===PARTIAL_SCOPE;
    requireThat(partial || a.executionScope===undefined || a.executionScope==='AUTOMATED_TC27_TC31_ONLY','INVALID_EXECUTION_SCOPE');
    const scenarios=partial?PARTIAL_CASES:['TC-LIVEACC-27','TC-LIVEACC-28','TC-LIVEACC-29','TC-LIVEACC-30','TC-LIVEACC-31'];
    requireThat((!partial && a.scenarios===undefined) || exactCases(a.scenarios,scenarios),'INVALID_SCENARIO_SCOPE');
    for(const [key,value] of Object.entries({automatedPlacesLimit:partial?0:2,automatedTileLimit:partial?0:48,automaticRetry:false,nativeAuthorized:false}))
        requireThat((!partial && a[key]===undefined) || a[key]===value,'INVALID_EXECUTION_ALLOWANCE');
    return {partial,places:partial?0:2,tiles:partial?0:48,scenarios:[...scenarios],label:partial?'PARTIAL — ZERO PROVIDER':'FULL',harness:partial?'partialAcceptance':'liveAcceptance'};
}
const DB_URL = 'jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh';
function requireThat(value, code) { if (!value) throw new Blocked(code); }
function origin(value) {
    let url; try { url = new URL(value); } catch (_) { throw new Blocked('INVALID_ORIGIN'); }
    requireThat(url.protocol === 'http:' && url.hostname === '127.0.0.1' && url.port && !url.username && !url.password && url.pathname === '/' && !url.search && !url.hash, 'INVALID_ORIGIN');
    return url.origin;
}
function authorize(env, authorization, now = Date.now()) {
    requireThat(env.FOODAI_LIVE_ACCEPT_OPT_IN === TASK, 'EXPLICIT_OPT_IN_REQUIRED');
    requireThat(authorization?.task === TASK && authorization.approved === true && authorization.scope === 'READ_ONLY_STAGING', 'LIVE_AUTHORIZATION_REQUIRED');
    requireThat(/^[A-Za-z0-9_-]{1,80}$/.test(authorization.campaignId || '') && typeof authorization.authorizedBy === 'string' && authorization.authorizedBy.trim(), 'OWNER_AUTHORIZATION_REQUIRED');
    const expiry = Date.parse(authorization.expiresAt);
    requireThat(Number.isFinite(expiry) && expiry > now && expiry <= now + 24*3600000, 'AUTHORIZATION_EXPIRED_OR_UNBOUNDED');
    requireThat(authorization.placesLimit === 4 && authorization.tileLimit === 160, 'AUTHORIZATION_BUDGET_REQUIRED');
    const policy=executionPolicy(authorization);
    requireThat(authorization.offlineVerified === true && (policy.partial || authorization.providerPolicyVerified === true), 'OFFLINE_OR_PROVIDER_READINESS_REQUIRED');
    return authorization;
}
function validateManifest(m) {
    requireThat(m?.dbUrl === DB_URL, 'EXACT_STAGING_URL_REQUIRED');
    requireThat(typeof m.hostname === 'string' && m.hostname.length > 0 && /^[a-f0-9-]{36}$/i.test(m.serverUuid || '') && typeof m.owner === 'string' && m.owner.length > 0, 'INDEPENDENT_IDENTITY_REQUIRED');
    requireThat(typeof m.qaEmail === 'string' && m.qaEmail.includes('@') && m.qaOwned === true, 'DESIGNATED_QA_REQUIRED');
    requireThat(typeof m.qaPassword === 'string' && m.qaPassword.length > 0 && typeof m.dbUsername === 'string' && typeof m.dbPassword === 'string', 'PRIVATE_CREDENTIALS_REQUIRED');
    requireThat(typeof m.nonce === 'string' && /^[a-f0-9]{32,64}$/.test(m.nonce), 'RUN_NONCE_REQUIRED');
    requireThat(m.ddlAuto === 'validate' && m.sqlInit === 'never', 'UNSAFE_DDL_CONFIGURATION');
    return m;
}
function validatePrivileges(grants, roles, mandatoryRoles, partialRevokes) {
    requireThat(typeof partialRevokes === 'boolean', 'PARTIAL_REVOKES_UNVERIFIED');
    requireThat(Array.isArray(grants) && grants.length > 0 && roles === 'NONE' && (mandatoryRoles === '' || mandatoryRoles === 'NONE'), 'AMBIGUOUS_DB_ROLES');
    let select = false;
    for (const grant of grants) {
        requireThat(typeof grant === 'string', 'INVALID_GRANT_EVIDENCE');
        // Deliberately narrow SHOW GRANTS subset. Backticks do not escape SQL
        // wildcards when partial_revokes is OFF. Never lowercase schema names.
        const match = /^(GRANT USAGE ON \*\.\*|GRANT SELECT ON `([^`]+)`\.\*) TO `[A-Za-z0-9_.:%-]+`@`[A-Za-z0-9_.:%-]+`$/.exec(grant);
        requireThat(!/[\x00-\x1f\x7f]/.test(grant) && match, 'WRITE_OR_UNRESOLVED_DB_PRIVILEGE');
        if (match[1] === 'GRANT USAGE ON *.*') continue;
        requireThat(match[2] === (partialRevokes ? 'foodai_staging' : 'foodai\\_staging'), 'WRITE_OR_UNRESOLVED_DB_PRIVILEGE');
        select = true;
    }
    requireThat(select, 'STAGING_SELECT_REQUIRED');
    return true;
}
function verifyReceipt(m, r, { pid, nonce } = {}) {
    requireThat(r?.database === 'foodai_staging' && r.hostname === m.hostname && r.serverUuid === m.serverUuid && r.owner === m.owner && r.port === 3306, 'DATABASE_IDENTITY_MISMATCH');
    requireThat(r.qaActive === true && r.profileExists === true && r.settingsExist === true && r.qaOwned === true, 'QA_PRECONDITIONS_MISSING');
    validatePrivileges(r.grants, r.roles, r.mandatoryRoles, r.partialRevokes);
    if (pid !== undefined) {
        requireThat(r.pid === pid && r.nonce === nonce && r.actualDataSourceVerified === true && r.effectiveConfigurationVerified === true && r.providerCounterVerified === true, 'BACKEND_BINDING_MISMATCH');
        origin(r.origin);
    }
    return true;
}
function readPrivate(file) {
    requireThat(typeof file === 'string' && file.length > 0, 'PRIVATE_INPUT_REQUIRED');
    const info = fs.lstatSync(file); requireThat(info.isFile() && !info.isSymbolicLink() && info.size <= 65536, 'INVALID_PRIVATE_INPUT');
    return JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
}
function directions(value) {
    let u; try { u = new URL(value); } catch (_) { throw new Blocked('INVALID_DIRECTIONS'); }
    requireThat(u.origin === 'https://www.google.com' && u.pathname === '/maps/dir/' && !u.username && !u.password && !u.hash, 'INVALID_DIRECTIONS');
    requireThat([...u.searchParams.keys()].sort().join(',') === 'api,destination,travelmode' && u.searchParams.get('api') === '1' && u.searchParams.get('travelmode') === 'walking', 'INVALID_DIRECTIONS');
    const v = u.searchParams.get('destination').split(',');
    requireThat(v.length === 2 && v.every(x => x.trim() && Number.isFinite(Number(x))) && Math.abs(Number(v[0])) <= 90 && Math.abs(Number(v[1])) <= 180, 'INVALID_DIRECTIONS');
    return true;
}
function browserOutcome(result, report) {
    if(result?.status==='BLOCKED' && result.exitCode===2 && !result.cases?.length)throw new Blocked('BROWSER_ACCEPTANCE_BLOCKED');
    if(result && ['FAIL','BLOCKED'].includes(result.status) && result.exitCode===(result.status==='FAIL'?1:2) && result.cases?.length) {
        const cases=sanitizeCases(result.cases);
        if(!cases.some(c=>c.status===result.status) || (result.status==='BLOCKED' && cases.some(c=>c.status==='FAIL')))throw new Error('INVALID_BROWSER_OUTCOME');
        throw new BrowserFailure(result.status==='BLOCKED',cases);
    }
    if(result?.status!=='PASS' || result.exitCode!==0 || !Array.isArray(result.cases) || !result.cases.length || result.cases.some(c=>c.status!=='PASS'))throw new Error('BROWSER_ACCEPTANCE_FAILED');
    if(report)report.cases=sanitizeCases(result.cases);
    return true;
}
module.exports = { TASK, PARTIAL_SCOPE, PARTIAL_CASES, executionPolicy, DB_URL, requireThat, origin, authorize, validateManifest, validatePrivileges, verifyReceipt, readPrivate, directions, browserOutcome };
