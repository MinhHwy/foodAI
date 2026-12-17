// Real Playwright browser tests. No API route interception and no synthetic nutrition values.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const scorerFixture = process.argv.includes('--scorer-fixture');
const cfg = scorerFixture ? {} : JSON.parse(fs.readFileSync(process.env.FOODAI_E2E_CONFIG, 'utf8'));
if (!scorerFixture && (cfg.database !== 'foodai_staging' || !cfg.backend.startsWith('http://127.0.0.1:'))) throw Error('Unsafe E2E config');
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
    await login(p,email);
}
async function login(p,email) {
    const login = p.locator('form[data-auth-form="auth-login"]');
    await login.locator('[name="email"]').fill(email); await login.locator('[name="password"]').fill(password);
    const [logged] = await Promise.all([
        p.waitForResponse(r => r.url() === cfg.backend + '/api/v1/auth/login' && r.request().method() === 'POST'),
        login.locator('[type="submit"]').click()
    ]);
    assert.equal(logged.status(), 200);
    await p.waitForFunction(() => state.authenticated && ['dashboard','onboarding'].includes(state.view));
    if (await p.evaluate(()=>state.view==='onboarding')) await p.locator('[data-action=ob-skip]').first().click();
    await p.waitForFunction(() => state.authenticated && state.view === 'dashboard' && !state.dashboardLoading);
    assert.ok(await p.evaluate(() => Boolean(localStorage.getItem('foodai-token'))));
}
async function browserApi(endpoint, method='GET', body) {
    return page.evaluate(async ({base,endpoint,method,body})=>{
        const r=await fetch(base+endpoint,{method,headers:{Authorization:'Bearer '+localStorage.getItem('foodai-token'),...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined});
        return {status:r.status,body:await r.json()};
    },{base:cfg.backend,endpoint,method,body});
}

async function scan(file, version) {
    await page.goto(cfg.frontend);
    await page.waitForFunction(() => state.authenticated && !state.dashboardLoading);
    await page.locator('[data-action=recognition-upload]').first().click();
    const start = Date.now();
    const [upload] = await Promise.all([
        page.waitForResponse(r => r.url() === cfg.backend+'/api/v1/images/upload' && r.request().method() === 'POST'),
        page.locator('#food-file').setInputFiles(file)
    ]);
    assert.equal(upload.status(), 200);
    const url = new URL((await upload.json()).data.secureUrl);
    assert.equal(url.origin, 'https://res.cloudinary.com');
    const uploaded = Date.now();
    await page.waitForFunction(() => ['FAILED','COMPLETED','REJECTED'].includes(state.recognitionSession?.status)
        || state.recognitionError, null, {timeout:110000});
    const session = await page.evaluate(() => state.recognitionSession);
    assert.equal(session?.status, 'COMPLETED');
    assert.equal(session.modelVersion, version);
    assert.equal(session.isMocked, false);
    assert.equal(new Set(session.items.map(i => i.id)).size, session.items.length);
    for (const item of session.items) {
        assert.equal(item.status,'PREDICTED');
        for (const [c, size] of [[item.bboxX,item.bboxWidth],[item.bboxY,item.bboxHeight]]) {
            assert.ok(Number.isFinite(c) && size > 0 && c-size/2 >= -1e-6 && c+size/2 <= 1.000001);
        }
    }
    console.log('session',session.sessionId,version,'upload ms',uploaded-start,'scan ms',Date.now()-uploaded,
        session.items.map(i => i.predictedLabel));
    return session;
}

async function checkBoxes(items) {
    for (const width of [390,1440]) {
        await page.setViewportSize({width,height:950});
        await page.locator('.recog-box').first().waitFor();
        assert.equal(await page.locator('.recog-box').count(),items.length);
        for (const i of items) {
            const errors = await page.locator('[data-box-item="'+i.id+'"]').evaluate(async (box,item) => {
                const img = box.parentElement.querySelector('img');
                await img.decode();
                const a = img.getBoundingClientRect(), b = box.getBoundingClientRect();
                return [b.x+b.width/2-a.x-a.width*item.bboxX, b.y+b.height/2-a.y-a.height*item.bboxY,
                    b.width-a.width*item.bboxWidth, b.height-a.height*item.bboxHeight];
            },i);
            assert.ok(errors.every(n => Math.abs(n)<2), 'box offsets '+errors);
        }
        await shot('boxes-'+width);
    }
}

async function saveScan(mode, s, date) {
    const base = cfg.backend+'/api/v1';
    let posts = 0, patches = 0;
    function count(r) {
        if (r.method()==='POST' && r.url()===base+'/diary/meals') posts++;
        if (r.method()==='PATCH' && r.url().endsWith('/review')) patches++;
    }
    page.on('request',count);
    const items = s.items;
    if (mode==='mixed') await checkBoxes(items);
    const [a,b] = items;
    if (mode==='mixed') assert.ok(items.every(i=>i.estimatedGrams==null));
    const expected = new Map(items.map((i,n)=>[i.id,[0.01,183.5,93.75,125][n]]));
    if (mode==='same-class') expected.set(a.id,215.75);
    if (mode==='combo') {
        expected.delete(items.at(-1).id);
        expected.set(items[2].id,null);
    }
    for (const i of items) {
        assert.ok(i.predictedFoodId);
        await page.locator('#recog-grams-'+i.id).fill(String(expected.get(i.id) ?? ''));
    }
    const open = page.locator('[data-action=recognition-save]');
    await open.click();
    const modal = page.locator('.recognition-save-dialog');
    const second = modal.locator('#save-grams-'+b.id);
    await second.fill('325.5');
    await page.keyboard.press('Escape');
    await modal.waitFor({state:'hidden'});
    await open.click();
    assert.equal(Number(await second.inputValue()),325.5);
    if (mode==='combo') await modal.locator('[data-log-item="'+items.at(-1).id+'"]').uncheck();
    await modal.locator('[data-action=meal-choice]').first().click();
    await modal.locator('input[type=date]').fill(date);
    const save = modal.locator('[data-action=save-meal]');
    for (const invalid of ['0','0.001','145.678','10000000']) {
        await second.fill(invalid);
        await save.click();
        await page.waitForFunction(()=>!document.querySelector('[data-action=save-meal]')?.disabled);
        assert.equal(patches,0);
        assert.equal(posts,0);
    }
    await second.fill(String(expected.get(b.id)));
    const daily = '/api/v1/diary/daily?date='+date;
    const before = await browserApi(daily);
    assert.equal(before.status,200);
    assert.ok(!before.body.data.meals.flatMap(m=>m.items).some(i=>expected.has(i.recognitionItemId)));
    const [response] = await Promise.all([
        page.waitForResponse(r=>r.url()===base+'/diary/meals' && r.request().method()==='POST'),
        save.evaluate(el=>{ el.click(); el.click(); })
    ]);
    assert.equal(response.status(),201);
    const meal = (await response.json()).data;
    assert.equal(meal.items.length,expected.size);
    assert.equal(posts,1);
    assert.equal(patches,expected.size);
    const after = await browserApi('/api/v1/recognitions/'+s.sessionId);
    assert.equal(after.status,200);
    for (const i of items) {
        const reviewed = after.body.data.items.find(r=>r.id===i.id);
        for (const key of ['bboxX','bboxY','bboxWidth','bboxHeight']) assert.equal(reviewed[key],i[key]);
        assert.equal(reviewed.status,expected.has(i.id)?'CONFIRMED':'PREDICTED');
        if (!expected.has(i.id)) continue;
        const row = meal.items.find(r=>r.recognitionItemId===i.id);
        assert.equal(row.foodId,i.predictedFoodId);
        assert.equal(row.foodName,i.predictedFoodName);
        assert.equal(row.consumedGrams,expected.get(i.id));
    }
    await page.waitForFunction(()=>state.view==='diary' && !state.diaryLoading && !state.diaryError);
    await page.reload();
    await page.waitForFunction(()=>state.authenticated && state.view==='diary' && !state.diaryLoading);
    await page.locator('#diary-date-picker').fill(date);
    await page.waitForFunction(id=>!state.diaryLoading && state.diaryMeals.some(m=>m.id===id),meal.id);
    for (const row of meal.items) {
        const card = page.locator('.diary-food[data-meal-id="'+meal.id+'"][data-item-id="'+row.id+'"]');
        const edit = card.locator('[data-action=diary-edit-grams]');
        assert.equal(await edit.getAttribute('data-grams'),String(row.consumedGrams??''));
        assert.equal(await edit.getAttribute('data-food-name'),row.foodName);
    }
    if (mode==='mixed') {
        const row = meal.items.find(r=>r.recognitionItemId===a.id);
        for (const grams of [111.11,0.01]) {
            const edit = await browserApi('/api/v1/diary/meals/'+meal.id+'/items/'+row.id,'PUT',{consumedGrams:grams});
            assert.equal(edit.status,200);
            const check = (await browserApi(daily)).body.data.meals.find(m=>m.id===meal.id);
            assert.equal(check.items.find(i=>i.id===row.id).consumedGrams,grams);
        }
    }
    if (mode==='combo') {
        const row = meal.items.find(r=>r.recognitionItemId===b.id);
        const swap = page.locator('.diary-food[data-meal-id="'+meal.id+'"][data-item-id="'+row.id+'"]');
        const expand = swap.locator('xpath=ancestor::details[not(@open)]/summary').first();
        if (await expand.count()) await expand.click();
        await swap.locator('summary.diary-menu-trigger').click();
        await swap.locator('[data-action=diary-swap-food]').click();
        await page.locator('#diary-swap-search').fill(a.predictedFoodName);
        const [edit] = await Promise.all([
            page.waitForResponse(r=>r.request().method()==='PUT' && r.url()===base+'/diary/meals/'+meal.id+'/items/'+row.id),
            page.locator('#diary-swap-results [data-swap-food-id="'+a.predictedFoodId+'"]').click()
        ]);
        assert.equal(edit.status(),200);
        const payload = edit.request().postDataJSON();
        assert.equal(payload.consumedGrams,row.consumedGrams);
        assert.equal(payload.foodId,a.predictedFoodId);
        row.foodId = a.predictedFoodId;
        row.foodName = a.predictedFoodName;
    }
    page.off('request',count);
    console.log('meal',meal.id,JSON.stringify(meal.items.map(r=>[r.id,r.recognitionItemId,r.foodId,r.foodName,r.consumedGrams])));
    return {date,meal,sessionId:s.sessionId};
}

function demo20Samples(fixtures) {
    assert.ok(typeof fixtures.fixtures==='string' && fixtures.fixtures.trim(),'Missing E2E fixture directory');
    const samples = [
        ['pho','pho.png',['pho_bo']],
        ['mixed','mixed.png',['banh_xeo','pho_bo'],'2026-12-15'],
        ['same-class','same-class.png',['pho_bo','pho_bo'],'2026-12-16'],
        ['blank','blank.png',[]],
        ['combo',fixtures.combo,['goi_cuon','banh_bao','chao_long','banh_xeo'],'2026-12-16'],
        ['tray',fixtures.tray,['ca','canh','rau','thit_kho_trung']],
        ['drawing',fixtures.drawing,['cuon','taco','sandwich','mi_nuoc']]
    ];
    return samples.map(([name,file,labels,date])=>{
        assert.ok(typeof file==='string' && file.trim(),'Missing E2E fixture '+name);
        const image = path.resolve(fixtures.fixtures,file);
        assert.ok(fs.statSync(image,{throwIfNoEntry:false})?.isFile(),'Missing E2E fixture file '+name);
        return [name,image,labels,date];
    });
}

async function demo20() {
    const samples = cfg.acceptance ? [] : demo20Samples(cfg);
    assert.equal(process.env.FOODAI_REAL_SERVICES_E2E,'true');
    assert.equal(cfg.frontend,'http://127.0.0.1:5500');
    assert.match(cfg.backend,/^http:\/\/127\.0\.0\.1:808[01]$/);
    assert.ok(process.env.FOODAI_PHASE1_STAGING_OWNER && process.env.FOODAI_STAGING_SERVER_UUID && process.env.FOODAI_STAGING_HOSTNAME);
    assert.equal(process.env.DB_URL,'jdbc:mysql://127.0.0.1:3306/foodai_staging?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Ho_Chi_Minh');
    browser = await chromium.launch({headless:true,channel:cfg.channel});
    context = await browser.newContext({locale:'vi-VN',timezoneId:'Asia/Bangkok',reducedMotion:'reduce'});
    page = await context.newPage();
    monitor(page);
    await registerAndLogin(page,userA);
    console.log('QA user ID',await page.evaluate(()=>state.user.id || state.user.userId));
    if (cfg.acceptance) {
        await step('I1 demo20RealImages',()=>demo20RealImages(cfg.acceptance));
        return;
    }
    await step('P1 legacy v1 result without coordinates',async()=>{
        await page.evaluate(()=>{
            state.selectedImage = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
            state.recognitionSession = {sessionId:42,status:'COMPLETED',modelVersion:'foodai-yolov8-v1',
                items:[{id:42,status:'PREDICTED',predictedLabel:'pho_bo',predictedFoodName:'Phở bò',
                    predictedFoodId:42,confidenceScore:0.91,bboxX:null,bboxY:null,bboxWidth:null,bboxHeight:null}]};
            navigate('recognition-single');
        });
        await page.getByText('Phở bò',{exact:true}).first().waitFor();
        const grams = page.locator('#recog-grams-42');
        await grams.fill('100');
        assert.equal(await grams.inputValue(),'100');
        assert.equal(await page.locator('.recog-box').count(),0);
    });
    const saved = [];
    for (const [name,file,labels,date] of samples) {
        await step('I4 scannerThroughLauncher '+name,async()=>{
            const s = await scan(file,'foodai-scanner-v3.1');
            assert.deepEqual(s.items.map(i=>i.predictedLabel).sort(),[...labels].sort());
            if (date) saved.push(await saveScan(name,s,date));
        });
    }
    await step('I5 re-login and compare diary rows',async()=>{
        await context.close();
        context = await browser.newContext();
        page = await context.newPage();
        await page.goto(cfg.frontend);
        await login(page,userA);
        for (const {date,meal} of saved) {
            for (const endpoint of ['/diary/daily?date='+date,'/diary/history?from='+date+'&to='+date]) {
                const result = await browserApi('/api/v1'+endpoint);
                assert.equal(result.status,200);
                const rows = result.body.data.meals.find(m=>m.id===meal.id).items;
                assert.equal(rows.length,meal.items.length);
                for (const i of meal.items) {
                    const row = rows.find(r=>r.id===i.id);
                    for (const key of ['recognitionItemId','foodId','foodName','consumedGrams']) assert.equal(row[key],i[key]);
                }
            }
        }
        assert.deepEqual(diagnostics.console.filter(e=>e.kind==='pageerror'),[]);
    },saved.length>0);
}

// Acceptance JSON lives outside Git. One record per independent setup:
// {setup,file,kind:"single"|"variant"|"hidden"|"tray"|"tools",reference?,items:[{label,box:[cx,cy,w,h],grams?}]}.
function group(label) {
    return ['banh_mi_thit','banh_mi_khong'].includes(label) ? 'banh_mi' : label;
}

function eligibleIou([x,y,w,h], {bboxX:u,bboxY:v,bboxWidth:a,bboxHeight:b}) {
    const dx = Math.max(0, Math.min(x+w/2,u+a/2)-Math.max(x-w/2,u-a/2));
    const dy = Math.max(0, Math.min(y+h/2,v+b/2)-Math.max(y-h/2,v-b/2));
    if (!(dx > 0 && dy > 0)) return null;
    // IoU >= 0.5 is equivalent to 3 * intersection >= the sum of both areas.
    // Absolute errors in the normalized edges scale with the overlap lengths in area units.
    const areaSum = w*h+a*b;
    const edgeError = 8*Number.EPSILON;
    const rounding = 3*edgeError*(dx+dy+edgeError) + edgeError*areaSum;
    const intersection = dx*dy;
    return 3*intersection + rounding >= areaSum ? intersection/(areaSum-intersection) : null;
}

// Each mask represents the matched truth parts. A manifest has at most five parts per image.
function match(parts, predictions, broad, checkLabel = true) {
    const ordered = [...predictions].sort((a,b)=>{
        for (const field of ['bboxX','bboxY','bboxWidth','bboxHeight']) {
            if (a[field] !== b[field]) return a[field] - b[field];
        }
        return (a.predictedLabel ?? '').localeCompare(b.predictedLabel ?? '') || (a.id ?? 0) - (b.id ?? 0);
    });
    let states = new Map([[0,{iou:0,pairs:[]}]]);
    for (const prediction of ordered) {
        const eligible = parts.map(part=>{
            const expected = broad ? group(part.label) : part.label;
            const actual = broad ? group(prediction.predictedLabel) : prediction.predictedLabel;
            return checkLabel && expected!==actual ? null : eligibleIou(part.box,prediction);
        });
        const next = new Map(states);
        for (const [mask,state] of states) {
            eligible.forEach((iou,index)=>{
                const partBit = 1 << index;
                if (iou===null || (mask & partBit)) return;
                const newMask = mask | partBit;
                const total = state.iou + iou;
                if (next.has(newMask) && total<=next.get(newMask).iou) return;
                next.set(newMask,{iou:total,pairs:[...state.pairs,[index,prediction]]});
            });
        }
        states = next;
    }
    let best = states.get(0);
    for (const state of states.values()) {
        if (state.pairs.length>best.pairs.length || (state.pairs.length===best.pairs.length && state.iou>best.iou)) best = state;
    }
    return new Map(best.pairs);
}

function validateManifest(manifest) {
    const samples = JSON.parse(fs.readFileSync(manifest,'utf8'));
    assert.ok(Array.isArray(samples), 'Acceptance manifest must be an array');
    const labels = 'banh_bao banh_can banh_cuon banh_khot banh_mi banh_xeo bun_bo bun_cha ca_chien chao_long com_ga com_tam ga_nuong ga_ran goi_cuon mi_quang nem_nuong pho_bo thit_kho_trung xoi_man'.split(' ');
    const variants = ['banh_mi_thit','banh_mi_khong'];
    const references = ['plate','chopstick','spoon'];
    const root = path.dirname(manifest);
    const hashes = new Set(), setups = new Set();
    for (const s of samples) {
        assert.ok(typeof s.setup==='string' && s.setup.trim() && !setups.has(s.setup), 'Missing or duplicate setup');
        setups.add(s.setup);
        assert.ok(['single','variant','hidden','tray','tools'].includes(s.kind));
        const file = fs.realpathSync(path.resolve(root,s.file));
        assert.ok(file.startsWith(fs.realpathSync(root)+path.sep) && /\.(jpg|jpeg|webp|png)$/i.test(file), 'Image outside manifest directory or unsupported extension');
        const hash = require('node:crypto').createHash('sha256').update(fs.readFileSync(file)).digest('hex');
        assert.ok(!hashes.has(hash), 'Duplicate image content');
        hashes.add(hash);
        assert.ok(s.kind==='tray' ? s.items.length>=3 && s.items.length<=5 : s.items.length===(s.kind==='tools'?0:1));
        for (const p of s.items) {
            assert.ok(labels.includes(group(p.label)), 'Unknown label');
            if (s.kind==='hidden') assert.equal(p.label,'banh_mi');
            if (s.kind==='variant') assert.ok(variants.includes(p.label));
            assert.equal(p.box.length,4);
            assert.ok(p.box.every(Number.isFinite) && p.box[2]>0 && p.box[3]>0, 'Invalid bounding box');
            for (const n of [0,1]) assert.ok(p.box[n]-p.box[n+2]/2>=0 && p.box[n]+p.box[n+2]/2<=1, 'Bounding box outside image');
            if (p.grams!=null) assert.ok(Number.isFinite(p.grams) && p.grams>0 && references.includes(s.reference));
        }
    }
    const trays = samples.filter(s=>s.kind==='tray');
    assert.equal(trays.length,10);
    assert.ok(trays.some(s=>new Set(s.items.map(p=>p.label)).size<s.items.length));
    assert.ok(trays.some(s=>variants.every(v=>s.items.some(p=>p.label===v))));
    assert.ok(trays.some(s=>s.items.some(p=>p.grams!=null)));
    for (const k of ['hidden','tools']) assert.ok(samples.some(s=>s.kind===k));
    for (const label of labels) {
        assert.equal(samples.filter(s=>s.kind==='single' && group(s.items[0].label)===label).length,5,'Single quota '+label);
        assert.ok(samples.filter(s=>s.items.some(p=>p.grams!=null && group(p.label)===label)).length>=3,'Weight quota '+label);
    }
    for (const label of variants) assert.equal(samples.filter(s=>s.kind==='variant' && s.items[0].label===label).length,5,'Variant quota '+label);
    for (const ref of references) assert.ok(samples.some(s=>s.reference===ref && s.items.some(p=>p.grams!=null)),'Reference quota '+ref);
    return {samples,labels,variants,root};
}

function scoreSample(s, items) {
    const pairs = match(s.items,items,s.kind==='single');
    // AC1 accepts a bread group match for a single image. AC4 requires the original label.
    const exactPairs = s.kind==='single' ? match(s.items,items,false) : pairs;
    const remaining = s.items.map((part,index)=>({part,index})).filter(({index})=>!exactPairs.has(index));
    const used = new Set(exactPairs.values());
    const others = items.filter(p=>!used.has(p));
    const wrong = match(remaining.map(r=>r.part),others,false,false);
    const wrongByPart = new Map([...wrong].map(([index,p])=>[remaining[index].index,p]));
    const weights = s.items.flatMap((p,index)=>{
        if (p.grams==null) return [];
        const estimate = (exactPairs.get(index) ?? wrongByPart.get(index))?.estimatedGrams ?? null;
        const error = estimate==null ? null : Math.abs(estimate-p.grams);
        // The subtraction can round at either edge of the 25% interval.
        const rounding = estimate==null ? 0 : 4*Number.EPSILON*Math.max(Math.abs(estimate),p.grams);
        const status = wrongByPart.has(index) ? 'wrong label' : !exactPairs.has(index) ? 'missing' :
            estimate==null ? 'null' : error>0.25*p.grams + rounding ? 'weight outside tolerance' : 'pass';
        return [{index,label:p.label,expected:p.grams,estimate,error,status}];
    });
    return {pairs, wrongLabels:[...wrongByPart].map(([index,p])=>({index,expected:s.items[index].label,actual:p.predictedLabel})),
        missing:remaining.length-wrong.size, extra:others.length-wrong.size, weights};
}

async function demo20RealImages(manifest, recognize = scan) {
    const {samples,labels,variants,root} = validateManifest(manifest);
    const scores = {}, weight = {};
    for (const s of samples) {
        const {items} = await recognize(path.resolve(root,s.file),'foodai-yolov8-v2');
        const {pairs,wrongLabels,missing,extra,weights} = scoreSample(s,items);
        const key = s.kind==='single' ? group(s.items[0].label) : s.kind==='variant' ? s.items[0].label : s.kind;
        const correct = pairs.size===s.items.length && pairs.size===items.length &&
            (s.kind!=='hidden' || items[0].predictedFoodId==null);
        (scores[key] ??= []).push(correct);
        const weightFailures = weights.filter(w=>w.status!=='pass');
        console.log('I1',s.setup,JSON.stringify({wrongLabels,missing,extra,weightFailures}));
        for (const w of weights) {
            for (const name of ['total',group(w.label),s.reference]) {
                const row = weight[name] ??= {parts:0,estimated:0,correct:0};
                row.parts++;
                if (w.estimate!=null) row.estimated++;
                if (w.status==='pass') row.correct++;
            }
        }
    }
    console.log('I1 by group',scores,'weighedPortions',weight);
    for (const key of [...labels,...variants]) {
        assert.equal(scores[key]?.length,5,key);
        assert.ok(scores[key].filter(Boolean).length>=4,key);
    }
    assert.ok(scores.tray.filter(Boolean).length>=8 && scores.hidden.every(Boolean) && scores.tools.every(Boolean));
    assert.ok(weight.total.correct>=0.8*weight.total.parts);
    console.log('PASS I1 demo20RealImages weighedPortions');
}

async function checkScorerFixture() {
    const root = fs.mkdtempSync(path.join(require('node:os').tmpdir(),'foodai-scorer-'));
    const manifest = path.join(root,'acceptance.json');
    const labels = 'banh_bao banh_can banh_cuon banh_khot banh_mi banh_xeo bun_bo bun_cha ca_chien chao_long com_ga com_tam ga_nuong ga_ran goi_cuon mi_quang nem_nuong pho_bo thit_kho_trung xoi_man'.split(' ');
    const references = ['plate','chopstick','spoon'];
    const variants = ['banh_mi_thit','banh_mi_khong'];
    const samples = [];
    function add(kind, names) {
        const setup = String(samples.length);
        const file = setup+'.png';
        fs.writeFileSync(path.join(root,file),setup);
        samples.push({setup,file,kind,reference:references[samples.length%3],
            items:names.map((label,i)=>({label,box:[0.125+i*0.25,0.5,0.125,0.25],grams:100}))});
    }
    const row = (predictedLabel,bboxX,estimatedGrams)=>({predictedLabel,bboxX,bboxY:0.5,bboxWidth:0.125,bboxHeight:0.25,estimatedGrams});
    try {
        const photos = {fixtures:root,combo:'combo.png',tray:'tray.png',drawing:'drawing.png'};
        const names = ['pho.png','mixed.png','same-class.png','blank.png',photos.combo,photos.tray,photos.drawing];
        try {
            for (const name of names) fs.writeFileSync(path.join(root,name),name);
            assert.equal(demo20Samples(photos).length,7);
            for (const name of ['combo','tray','drawing']) {
                assert.throws(()=>demo20Samples({...photos,[name]:undefined}),new RegExp('Missing E2E fixture '+name));
                assert.throws(()=>demo20Samples({...photos,[name]:'missing.png'}),new RegExp('Missing E2E fixture file '+name));
            }
            console.log('PASS demo20 preflight requires complete fixture files before browser registration');
        } finally {
            for (const name of names) if (fs.existsSync(path.join(root,name))) fs.unlinkSync(path.join(root,name));
        }
        for (const label of labels) for (let n=0;n<5;n++) add('single',[label]);
        for (const label of variants) for (let n=0;n<5;n++) add('variant',[label]);
        add('hidden',['banh_mi']);
        add('tools',[]);
        for (let n=0;n<10;n++) add('tray',[...variants,'pho_bo','pho_bo']);
        fs.writeFileSync(manifest,JSON.stringify(samples.filter(s=>['tray','tools','hidden'].includes(s.kind))));
        let requests = 0;
        const recognize = async file=>{
            requests++;
            return {items:samples[Number(path.basename(file,'.png'))].items.map(p=>row(p.label,p.box[0],p.grams))};
        };
        await assert.rejects(demo20RealImages(manifest,recognize),/Single quota/);
        assert.equal(requests,0);
        console.log('PASS P1 incomplete manifest makes zero scan requests');
        for (const [invalid,message] of [
            [{...samples[1],setup:samples[0].setup},/duplicate setup/],
            [{...samples[1],file:samples[0].file},/Duplicate image/],
            [{...samples[1],items:[{...samples[1].items[0],label:'invalid'}]},/Unknown label/],
            [{...samples[1],items:[{...samples[1].items[0],box:[0,0.5,0.125,0.125]}]},/outside image/],
            [{...samples[1],file:__filename},/outside manifest directory/]
        ]) {
            fs.writeFileSync(manifest,JSON.stringify([samples[0],invalid,...samples.slice(2)]));
            await assert.rejects(demo20RealImages(manifest,recognize),message);
        }
        const noReference = samples.map(s=>s.reference==='spoon' ? {...s,reference:'plate'} : s);
        fs.writeFileSync(manifest,JSON.stringify(noReference));
        await assert.rejects(demo20RealImages(manifest,recognize),/Reference quota spoon/);
        assert.equal(requests,0);
        fs.writeFileSync(manifest,JSON.stringify(samples));
        await demo20RealImages(manifest,recognize);
        assert.equal(requests,samples.length);
        const edge = {kind:'tray',items:[{label:'pho_bo',box:[0.375,0.5,0.25,0.25],grams:100}]};
        const equalIou = scoreSample(edge,[row('pho_bo',0.375,125)]);
        assert.equal(equalIou.pairs.size,1);
        assert.equal(equalIou.weights[0].status,'pass');
        const lowIou = scoreSample(edge,[row('pho_bo',0.47,125)]);
        assert.deepEqual([lowIou.missing,lowIou.extra],[1,1]);
        const s = {kind:'tray',items:[0.125,0.375,0.625,0.875].map(x=>({label:'pho_bo',box:[x,0.5,0.125,0.25],grams:100}))};
        const failures = scoreSample(s,[row('pho_bo',0.125,125.01),row('pho_bo',0.375,null),row('banh_xeo',0.625,100),row('pho_bo',0.5,75)]);
        assert.equal(failures.pairs.size,2);
        assert.deepEqual(failures.wrongLabels,[{index:2,expected:'pho_bo',actual:'banh_xeo'}]);
        assert.deepEqual([failures.missing,failures.extra],[1,1]);
        assert.deepEqual(failures.weights.map(w=>w.status),['weight outside tolerance','null','wrong label','missing']);
        for (const [truth,prediction] of [variants,[...variants].reverse()]) {
            const bread = {kind:'single',items:[{label:truth,box:[0.375,0.5,0.125,0.25],grams:100}]};
            const attempt = scoreSample(bread,[row(prediction,0.375,100)]);
            assert.equal(attempt.pairs.size,1,'AC1 group must match');
            assert.equal(attempt.weights[0].status,'wrong label','AC4 requires the exact label');
            assert.deepEqual(attempt.wrongLabels,[{index:0,expected:truth,actual:prediction}]);
        }
        const decimal = {kind:'tray',items:[{label:'pho_bo',box:[0.18,0.5,0.3,0.3],grams:100.16}]};
        const prediction = (x,grams)=>({...row('pho_bo',x,grams),bboxWidth:0.3,bboxHeight:0.3});
        for (const [x,expected] of [[0.28,1],[0.279999999999,1],[0.280000000001,0]]) {
            assert.equal(scoreSample(decimal,[prediction(x,100.16)]).pairs.size,expected,'IoU at x='+x);
        }
        const small = {kind:'tray',items:[{label:'pho_bo',box:[0.493,0.5,0.015,0.015]}]};
        for (const [x,expected] of [[0.498,1],[0.497999999999,1],[0.498000000001,0]]) {
            const smallPrediction = {...row('pho_bo',x,null),bboxWidth:0.015,bboxHeight:0.015};
            assert.equal(scoreSample(small,[smallPrediction]).pairs.size,expected,'Small frame IoU at x='+x);
        }
        for (const [grams,expected] of [[125.20,'pass'],[75.12,'pass'],[125.199999999999,'pass'],[75.120000000001,'pass'],
            [125.200000000001,'weight outside tolerance'],[75.119999999999,'weight outside tolerance']]) {
            assert.equal(scoreSample(decimal,[prediction(0.18,grams)]).weights[0].status,expected,'grams='+grams);
        }
        console.log('PASS P1 exact bread label for AC4 and floating-point boundary regressions');
        const overlapping = {kind:'tray',items:[0.45,0.55].map((x,i)=>({label:'pho_bo',box:[x,0.5,0.4,0.4],grams:100*(i+1)}))};
        const trayPrediction = (x,grams,id)=>({...row('pho_bo',x,grams),bboxWidth:0.4,bboxHeight:0.4,id});
        const correct = [trayPrediction(0.45,100,1),trayPrediction(0.55,200,2)];
        for (const order of [correct,[...correct].reverse()]) {
            assert.deepEqual(scoreSample(overlapping,order).weights.map(w=>w.status),['pass','pass'],
                'Overlapping same-class portions must match their best IoU in either order');
        }
        const limited = [trayPrediction(0.35,100,3),trayPrediction(0.45,200,4)];
        for (const order of [limited,[...limited].reverse()]) {
            const pairs = scoreSample(overlapping,order).pairs;
            assert.equal(pairs.size,2,'A higher-IoU single match must not block the second match');
            assert.deepEqual([pairs.get(0).id,pairs.get(1).id],[3,4]);
        }
        const swappedGrams = [trayPrediction(0.45,200,1),trayPrediction(0.55,100,2)];
        for (const order of [swappedGrams,[...swappedGrams].reverse()]) {
            const result = scoreSample(overlapping,order);
            assert.deepEqual([result.pairs.get(0).id,result.pairs.get(1).id],[1,2]);
            assert.deepEqual(result.weights.map(w=>w.status),['weight outside tolerance','weight outside tolerance']);
        }
        const tied = [trayPrediction(0.5,200,8),trayPrediction(0.5,100,7)];
        for (const order of [tied,[...tied].reverse()]) {
            const pairs = scoreSample(overlapping,order).pairs;
            assert.deepEqual([pairs.get(0).id,pairs.get(1).id],[7,8],'Equal-IoU tie uses stable IDs');
        }
        console.log('PASS H4 maximum-cardinality maximum-IoU matching does not depend on prediction order or grams');
        console.log('PASS P1 score matching, IoU, repeated labels and weight boundaries');
    } finally {
        for (const {file} of samples) fs.unlinkSync(path.join(root,file));
        if (fs.existsSync(manifest)) fs.unlinkSync(manifest);
        fs.rmdirSync(root);
    }
}

if (scorerFixture) checkScorerFixture().catch(error=>{console.error(error);process.exitCode=1;});
else (async()=>{
 let meal,payload,session,diaryPosts=0;
 try {
  if (cfg.demo20) { await demo20(); return; }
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
 }catch(e){console.error('runner',e.message);cases.push({name:'runner',status:'FAIL',error:e.message});}
 finally{
  out.counts={PASS:cases.filter(c=>c.status==='PASS').length,FAIL:cases.filter(c=>c.status==='FAIL').length,SKIP:cases.filter(c=>c.status==='SKIP').length};
  out.totalDiaryPosts=diaryPosts;fs.writeFileSync(path.join(cfg.artifacts,'results.json'),JSON.stringify(out,null,2));await browser?.close();process.exitCode=out.counts.FAIL?1:0;
 }
})();
