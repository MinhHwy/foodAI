// Real Playwright browser tests. No API route interception and no synthetic nutrition values.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const cfg = JSON.parse(fs.readFileSync(process.env.FOODAI_E2E_CONFIG, 'utf8'));
if (cfg.database !== 'foodai_staging' || !cfg.backend.startsWith('http://127.0.0.1:')) throw Error('Unsafe E2E config');
const cases = [], diagnostics = { console: [], failedRequests: [], apiErrors: [], expectedNegative: [] };
const out = { runId: cfg.runId, database: cfg.database, aiMode: cfg.aiMode, cases, diagnostics };
let browser, context, page;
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
async function browserApi(endpoint, method='GET', body) {
    return page.evaluate(async ({base,endpoint,method,body})=>{
        const r=await fetch(base+endpoint,{method,headers:{Authorization:'Bearer '+localStorage.getItem('foodai-token'),...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined});
        return {status:r.status,body:await r.json()};
    },{base:cfg.backend,endpoint,method,body});
}

(async()=>{
 let meal,payload,session,diaryPosts=0;
 try {
  assert.equal(cfg.aiMode,'REAL_YOLO_REAL_CLOUDINARY');
  browser=await chromium.launch({headless:true});context=await browser.newContext({viewport:{width:1440,height:1000},locale:'vi-VN',timezoneId:'Asia/Bangkok'});page=await context.newPage();monitor(page);
  page.on('request',r=>{if(r.url()===cfg.backend+'/api/v1/diary/meals'&&r.method()==='POST')diaryPosts++;});
  const auth=await step('01 fixture registration/login real JWT and CORS',async()=>{await registerAndLogin(page,userA);await shot('01-authenticated');});
  const uploaded=await step('02 real Cloudinary upload and automatic real YOLO inference',async()=>{
   await page.locator('[data-action="recognition-upload"]').first().click();
   const responsePromise=page.waitForResponse(r=>r.url()===cfg.backend+'/api/v1/images/upload'&&r.request().method()==='POST');
   await page.locator('#food-file').setInputFiles(path.join(cfg.fixtures,'pho.png'));
   const response=await responsePromise;assert.equal(response.status(),200);
   const upload=(await response.json()).data;const url=new URL(upload.secureUrl);assert.equal(url.protocol,'https:');assert.equal(url.hostname,'res.cloudinary.com');assert.ok(upload.publicId.startsWith('foodai/food_images/'));
   out.upload={status:response.status(),provider:'Cloudinary production SDK',httpsHost:url.hostname,resourceId:upload.publicId,format:upload.format,width:upload.width,height:upload.height,bytes:upload.bytes,secureUrlSha256:require('node:crypto').createHash('sha256').update(upload.secureUrl).digest('hex')};
   await page.waitForFunction(()=>state.recognitionSession?.status==='COMPLETED'||state.recognitionSession?.status==='FAILED'||state.recognitionError,null,{timeout:110000});
   session=await page.evaluate(()=>state.recognitionSession);assert.equal(session.status,'COMPLETED');assert.equal(session.isMocked,false);assert.equal(session.modelVersion,'foodai-yolov8-v1');assert.equal(session.items.length,1);assert.equal(session.items[0].predictedLabel,'pho_bo');assert.ok(session.items[0].predictedFoodId);
   out.recognition={sessionId:session.sessionId,modelVersion:session.modelVersion,status:session.status,isMocked:session.isMocked,items:session.items};
   await page.waitForFunction(()=>state.view==='recognition-single');await shot('02-real-pho-result');
  },auth);
  const unconfirmed=await step('03 no confirmation creates no diary meal',async()=>{
   const before=await browserApi('/api/v1/diary/history?from=2026-11-09&to=2026-11-11');assert.equal(before.status,200);assert.equal(before.body.data.meals.length,0);assert.equal(session.items[0].status,'PREDICTED');assert.equal(diaryPosts,0);
   out.noConfirmation={meals:0,diaryPosts:0,itemStatus:'PREDICTED'};
  },uploaded);
  const saved=await step('04 user confirms pho, saves one staging diary item',async()=>{
   await page.locator('[data-action="recognition-save"]').click();
   await page.locator(`[data-item-grams="${session.items[0].id}"]`).fill('100');
   await page.locator('.modal-dialog input[type="date"]').fill('2026-11-10');
   await shot('03-confirm-dialog');
   const responsePromise=page.waitForResponse(r=>r.url()===cfg.backend+'/api/v1/diary/meals'&&r.request().method()==='POST');
   await page.locator('[data-action="save-meal"]').click();const response=await responsePromise;assert.equal(response.status(),201);
   payload=response.request().postDataJSON();meal=(await response.json()).data;
   assert.equal(meal.items.length,1);assert.equal(meal.items[0].recognitionItemId,session.items[0].id);assert.equal(meal.items[0].foodId,session.items[0].predictedFoodId);assert.equal(meal.items[0].consumedGrams,100);
   out.meal=meal;
   await page.waitForFunction(()=>state.view==='diary'&&!state.diaryLoading&&!state.diaryError);await shot('04-saved-diary');
  },unconfirmed);
  const persisted=await step('05 reload GET daily retains the saved item',async()=>{
   await page.reload({waitUntil:'domcontentloaded'});await page.waitForFunction(()=>state.authenticated&&state.view==='diary'&&!state.diaryLoading);
   if(await page.locator('#diary-date-picker').inputValue()!=='2026-11-10'){await page.locator('#diary-date-picker').fill('2026-11-10');await page.locator('#diary-date-picker').dispatchEvent('change');await page.waitForFunction(()=>!state.diaryLoading);}
   const daily=await browserApi('/api/v1/diary/daily?date=2026-11-10');assert.equal(daily.status,200);assert.equal(daily.body.data.meals.length,1);assert.equal(daily.body.data.meals[0].id,meal.id);assert.equal(daily.body.data.meals[0].items[0].recognitionItemId,session.items[0].id);
   assert.ok(await page.evaluate(id=>state.diaryMeals.some(m=>m.id===id),meal.id));out.reloadDaily={httpStatus:200,mealId:meal.id,itemId:meal.items[0].id,meals:daily.body.data.meals.length};await shot('05-reloaded-persisted-diary');
  },saved);
  await step('06 retry reconciliation reads existing meal without duplicate POST',async()=>{
   assert.equal(diaryPosts,1);const recovered=await page.evaluate(async p=>saveRecognitionMeal(p),payload);assert.equal(recovered.id,meal.id);assert.equal(diaryPosts,1);
   const history=await browserApi('/api/v1/diary/history?from=2026-11-09&to=2026-11-11');assert.equal(history.body.data.meals.length,1);out.retry={totalDiaryPosts:diaryPosts,returnedExistingMealId:recovered.id};
  },persisted);
  await step('07 no core API error or page exception',async()=>{
   assert.deepEqual(diagnostics.apiErrors,[]);assert.deepEqual(diagnostics.console.filter(x=>x.kind==='pageerror'),[]);
  },auth);
 }catch(e){cases.push({name:'runner',status:'FAIL',error:e.message});}
 finally{
  out.counts={PASS:cases.filter(c=>c.status==='PASS').length,FAIL:cases.filter(c=>c.status==='FAIL').length,SKIP:cases.filter(c=>c.status==='SKIP').length};
  out.totalDiaryPosts=diaryPosts;fs.writeFileSync(path.join(cfg.artifacts,'results.json'),JSON.stringify(out,null,2));await browser?.close();process.exitCode=out.counts.FAIL?1:0;
 }
})();
