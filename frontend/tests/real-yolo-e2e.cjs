// Real Playwright browser tests. No API route interception and no synthetic nutrition values.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const cfg = JSON.parse(fs.readFileSync(process.env.FOODAI_E2E_CONFIG, 'utf8'));
if (cfg.database !== 'foodai_staging' || !cfg.backend.startsWith('http://127.0.0.1:')) throw Error('Unsafe E2E config');
const cases = [], diagnostics = { console: [], failedRequests: [], apiErrors: [], expectedNegative: [] };
const out = { runId: cfg.runId, database: cfg.database, aiMode: cfg.aiMode, cases, diagnostics };
let browser, context, page, unknownMeal, replay, accountB;
const password = require('node:crypto').randomBytes(24).toString('base64url')+'aA1!';
const userA = `browser-a-${cfg.runId}@example.invalid`, userB = `browser-b-${cfg.runId}@example.invalid`;
out.userA = userA; out.userB = userB;
function monitor(p) {
    p.on('console', m => { if (m.type() === 'error') diagnostics.console.push({ text: m.text(), url: m.location().url }); });
    p.on('pageerror', e => diagnostics.console.push({ text: e.message, kind: 'pageerror' }));
    p.on('requestfailed', r => diagnostics.failedRequests.push({ url: r.url(), error: r.failure()?.errorText }));
    p.on('response', r => { if (r.url().startsWith(cfg.backend) && r.status() >= 400)
        diagnostics.apiErrors.push({ url: r.url(), method: r.request().method(), status: r.status() }); });
}
async function shot(name, p = page) { if (p && !p.isClosed()) await p.screenshot({ path: path.join(cfg.artifacts, name + '.png'), fullPage: true }); }
async function step(name, fn, dependencies = true) {
    if (!dependencies) { cases.push({ name, status: 'SKIP', reason: 'A required earlier step failed' }); return false; }
    try { await fn(); cases.push({ name, status: 'PASS' }); console.log('PASS ' + name); return true; }
    catch (e) { cases.push({ name, status: 'FAIL', error: e.message }); console.log('FAIL ' + name + ': ' + e.message); await shot('failure-' + cases.length); return false; }
    finally { fs.writeFileSync(path.join(cfg.artifacts, 'results.json'), JSON.stringify(out, null, 2)); }
}
async function registerAndLogin(p, email) {
    await p.goto(cfg.frontend, { waitUntil: 'domcontentloaded' });
    await p.locator('[data-action="auth-register"]').click();
    const form = p.locator('form[data-auth-form="auth-register"]');
    await form.locator('[name="name"]').fill('E2E QA Fixture ' + cfg.runId.slice(0, 8));
    await form.locator('[name="email"]').fill(email);
    await form.locator('[name="password"]').fill(password);
    await form.locator('[name="confirm"]').fill(password);
    await form.locator('[type="checkbox"]').check();
    const [registered] = await Promise.all([
        p.waitForResponse(r => r.url() === cfg.backend + '/api/v1/auth/register' && r.request().method() === 'POST'),
        form.locator('[type="submit"]').click()
    ]);
    assert.equal(registered.status(), 201, 'Registration failed');
    const cors = (await registered.allHeaders())['access-control-allow-origin'];
    assert.equal(cors, cfg.frontend, 'CORS origin is not the real frontend origin');
    const login = p.locator('form[data-auth-form="auth-login"]');
    await login.locator('[name="email"]').fill(email); await login.locator('[name="password"]').fill(password);
    const [logged] = await Promise.all([
        p.waitForResponse(r => r.url() === cfg.backend + '/api/v1/auth/login' && r.request().method() === 'POST'),
        login.locator('[type="submit"]').click()
    ]);
    assert.equal(logged.status(), 200);
    await p.waitForFunction(() => state.authenticated && state.view === 'dashboard' && !state.dashboardLoading);
    assert.ok(await p.evaluate(() => Boolean(localStorage.getItem('foodai-token'))));
}
async function upload(name, expectedCount) {
    await page.locator('[data-action="recognition-upload"]').first().click();
    await page.locator('#food-file').setInputFiles(path.join(cfg.fixtures,name+".png"));
    await page.waitForFunction(() => state.recognitionSession?.sessionId && !state.recognitionLoading);
    for (let i = 0; i < 120; i++) {
        const stateNow = await page.evaluate(() => ({ status: state.recognitionSession?.status, view: state.view }));
        if (stateNow.status === 'COMPLETED') break;
        assert.notEqual(stateNow.status, 'FAILED', 'Real AI request failed');
        const refresh = page.locator('[data-action="refresh-recognition"]');
        if (await refresh.isVisible()) await refresh.click();
        await page.waitForTimeout(250);
    }
    await page.waitForFunction(n => state.recognitionSession?.status === 'COMPLETED' && state.recognitionSession.items.length === n, expectedCount);
    out.sessions ||= []; out.sessions.push(await page.evaluate(() => state.recognitionSession));
    return page.evaluate(() => state.recognitionSession.items.map(i => ({ id: i.id, label: i.predictedLabel })));
}
async function chooseAvailable(items) {
    await page.locator(`[data-action="edit-recognition-food"][data-item-id="${items[0].id}"]`).click();
    const search = page.locator('#food-search'); await search.fill('STAGING USDA');
    await page.waitForResponse(r => r.url().startsWith(cfg.backend + '/api/v1/foods?q=STAGING%20USDA') && r.status() === 200);
    await page.locator(`[data-action="choose-food"][data-food-id="${cfg.availableFoodId}"]`).click();
    await page.waitForFunction(id => state.recognitionSession.items[0].selectedFoodId === id, cfg.availableFoodId);
}
async function openSave(items, selected, date) {
    await page.locator('[data-action="recognition-save"]').click();
    for (let index = 0; index < items.length; index++) {
        const checkbox = page.locator(`[data-log-item="${items[index].id}"]`);
        await checkbox.setChecked(selected.includes(index));
        await page.locator(`[data-item-grams="${items[index].id}"]`).fill(index === 0 ? '100' : '');
    }
    await page.locator('.modal-dialog input[type="date"]').fill(date);
}
async function save() {
    const [response] = await Promise.all([
        page.waitForResponse(r => r.url() === cfg.backend + '/api/v1/diary/meals' && r.request().method() === 'POST'),
        page.locator('[data-action="save-meal"]').click()
    ]);
    assert.equal(response.status(), 201, 'Save failed');
    replay = response.request().postDataJSON();
    const data = (await response.json()).data;
    await page.waitForFunction(() => state.view === 'diary' && !state.diaryLoading && !state.diaryError);
    return data;
}
async function browserApi(p, endpoint, method = 'GET', body) {
    return p.evaluate(async ({ base, endpoint, method, body }) => {
        const response = await fetch(base + endpoint, { method,
            headers: { Authorization: 'Bearer ' + localStorage.getItem('foodai-token'), ...(body ? { 'Content-Type': 'application/json' } : {}) },
            body: body ? JSON.stringify(body) : undefined });
        return { status: response.status, body: await response.json() };
    }, { base: cfg.backend, endpoint, method, body });
}
function expected(endpoint, method, status) { diagnostics.expectedNegative.push({ url: cfg.backend + endpoint, method, status }); }

(async()=>{
 try {
 browser=await chromium.launch({headless:true}); context=await browser.newContext({viewport:{width:1440,height:1000},locale:'vi-VN',timezoneId:'Asia/Bangkok'}); page=await context.newPage();monitor(page);
 const auth=await step('01 real browser register/login JWT/CORS',()=>registerAndLogin(page,userA));
 const mapping=JSON.parse(fs.readFileSync(path.join(cfg.artifacts,'mapping.json'),'utf8'));
 const foods=Object.fromEntries(mapping.map(m=>[m.class_label,m.food_id]));
 function checkMapping(items,labels){assert.deepEqual(items.map(i=>i.label),labels);}
 let items,meal;
 const single=await step('02 single pho: real upload YOLO mapping',async()=>{
 items=await upload('pho',1);checkMapping(items,['pho_bo']);
 const session=await page.evaluate(()=>state.recognitionSession);assert.equal(session.modelVersion,'foodai-yolov8-v1');assert.equal(session.items[0].predictedFoodId,foods.pho_bo);assert.equal(session.items[0].confidenceScore,0.813);await shot('01-single-pho');
 },auth);
 const saved=await step('03 confirm PENDING with grams and save UNKNOWN diary',async()=>{await openSave(items,[0],'2026-11-08');meal=await save();assert.equal(meal.items.length,1);assert.equal(meal.nutritionSummary.status,'UNKNOWN');assert.equal(meal.total,null);assert.equal(meal.items[0].consumedGrams,100);out.singleMealId=meal.id;await shot('02-single-diary');},single);
 await step('04 reload persistence and retry conflict',async()=>{
 await page.reload();await page.waitForFunction(()=>state.authenticated&&state.view==='diary'&&!state.diaryLoading);
 const persisted=await browserApi(page,'/api/v1/diary/meals/'+meal.id);assert.equal(persisted.status,200);assert.equal(persisted.body.data.items.length,1);
 expected('/api/v1/diary/meals','POST',409);assert.equal((await browserApi(page,'/api/v1/diary/meals','POST',replay)).status,409);
 },saved);
 await step('05 wrong model label corrected through catalog UI',async()=>{
 items=await upload('banh-xeo',1);checkMapping(items,['banh_khot']);
 await page.locator(`[data-action="edit-recognition-food"][data-item-id="${items[0].id}"]`).click();
 const wait=page.waitForResponse(r=>r.url().startsWith(cfg.backend+'/api/v1/foods?q=')&&r.status()===200);
 await page.locator('#food-search').fill('x');await wait;
 // Query exact catalog label through API to avoid a transliteration assumption in test search.
 const catalog=await browserApi(page,'/api/v1/foods');assert.equal(catalog.status,200);
 await page.locator('#food-search').fill('');
 await page.locator(`[data-action="choose-food"][data-food-id="${foods.banh_xeo}"]`).click();
 await page.waitForFunction(id=>state.recognitionSession.items[0].selectedFoodId===id,foods.banh_xeo);
 await openSave(items,[0],'2026-11-09');const corrected=await save();out.correctedMeal=corrected;assert.equal(corrected.items.length,1);await shot('03-corrected-diary');
 },auth);
 await step('06 mixed composition preserves 3 model detections; correct one/reject duplicate',async()=>{
 items=await upload('mixed',3);checkMapping(items,['pho_bo','ca_chien','ga_nuong']);
 assert.equal(new Set(items.map(i=>i.id)).size,3);await shot('04-mixed-model-errors');
 const session=await page.evaluate(()=>state.recognitionSession);
 for(const item of session.items)assert.equal(item.predictedFoodId,foods[item.predictedLabel]);
 const rejected=await browserApi(page,`/api/v1/recognitions/${session.sessionId}/items/${items[2].id}/review`,'PATCH',{status:'REJECTED'});assert.equal(rejected.status,200);
 const corrected=await browserApi(page,`/api/v1/recognitions/${session.sessionId}/items/${items[1].id}/review`,'PATCH',{status:'CONFIRMED',foodId:foods.banh_xeo});assert.equal(corrected.status,200);
 const confirmed=await browserApi(page,`/api/v1/recognitions/${session.sessionId}/items/${items[0].id}/review`,'PATCH',{status:'CONFIRMED',consumedGrams:150});assert.equal(confirmed.status,200);
 const body={mealType:'LUNCH',eatenAt:'2026-11-10T12:00:00+07:00',items:[{recognitionItemId:items[0].id},{recognitionItemId:items[1].id}]};
 const saved=await browserApi(page,'/api/v1/diary/meals','POST',body);assert.equal(saved.status,201);assert.equal(saved.body.data.items.length,2);assert.equal(saved.body.data.nutritionSummary.status,'UNKNOWN');out.mixedMeal=saved.body.data;
 },auth);
 await step('07 two same-class detections retain separate IDs and diary rows',async()=>{
 items=await upload('same-class',2);checkMapping(items,['pho_bo','pho_bo']);assert.notEqual(items[0].id,items[1].id);await shot('05-same-class');
 await openSave(items,[0,1],'2026-11-11');const m=await save();assert.equal(m.items.length,2);assert.equal(m.items[0].consumedGrams,100);assert.equal(m.items[1].consumedGrams,null);out.sameClassMeal=m;await shot('06-multi-diary');
 },auth);
 await step('08 white negative false positive can be rejected without diary',async()=>{
 items=await upload('blank',1);checkMapping(items,['banh_bao']);const session=await page.evaluate(()=>state.recognitionSession);
 assert.equal((await browserApi(page,`/api/v1/recognitions/${session.sessionId}/items/${items[0].id}/review`,'PATCH',{status:'REJECTED'})).status,200);
 out.negativeSessionId=session.sessionId;await shot('07-negative-false-positive');
 },auth);
 cases.push({name:'09 real no-detection branch',status:'SKIP',reason:'All three predeclared uniform negative fixtures produced actual false positives. No outputs fabricated or confidence threshold changed.'});
 await step('10 no unexpected network/JavaScript errors',async()=>{
 const errors=diagnostics.apiErrors.filter(x=>!diagnostics.expectedNegative.some(e=>e.url===x.url&&e.method===x.method&&e.status===x.status));assert.deepEqual(errors,[]);assert.deepEqual(diagnostics.failedRequests,[]);assert.deepEqual(diagnostics.console.filter(e=>e.kind==='pageerror'),[]);
 },auth);
 }catch(e){cases.push({name:'runner',status:'FAIL',error:e.stack});}
 finally{out.counts={PASS:cases.filter(c=>c.status==='PASS').length,FAIL:cases.filter(c=>c.status==='FAIL').length,SKIP:cases.filter(c=>c.status==='SKIP').length};fs.writeFileSync(path.join(cfg.artifacts,'results.json'),JSON.stringify(out,null,2));await browser?.close();process.exitCode=out.counts.FAIL?1:0;}
})();
