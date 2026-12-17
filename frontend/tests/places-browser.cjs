if (process.argv.includes('--fc01-offline')) {
    runFc01Offline().catch(error => { console.error(error.stack || error); process.exitCode = 1; });
    return;
}

async function runFc01Offline() {
    const {chromium}=require('playwright'), assert=require('node:assert/strict');
    const fs=require('node:fs'),path=require('node:path'),http=require('node:http');
    assert.ok(process.env.FOODAI_FC01_EVIDENCE,'Explicit offline evidence directory required');
    const root=path.resolve(__dirname,'..'),out=path.resolve(process.env.FOODAI_FC01_EVIDENCE);
    fs.mkdirSync(out,{recursive:true});const read=p=>JSON.parse(fs.readFileSync(path.join(root,p),'utf8')),copy=x=>JSON.parse(JSON.stringify(x));
    const gold=read('../backend/src/test/resources/fc01-contract-fixtures.json');
    function menu(){
        const r=read('tests/fixtures/rec04-pricing.json').within;r.pricingVersion='FC01_CHAIN_V1';r.region='DN_PILOT';
        Object.assign(r.pricing,{chain:{id:'qa-a',name:'QA ONLY A'},priceChannel:'RETAIL',priceScopeType:'CHAIN_REFERENCE',referenceOnly:true,menuContextHash:gold.menuContextHash,comparisonSupported:true,branchApplicability:'UNVERIFIED'});
        for(const m of r.meals)for(const d of m.dishes)for(const i of d.ingredients){const u=i.pricing.unitPrice;u.region=r.region;u.chainId='qa-a';u.priceScope={type:'CHAIN_REFERENCE',region:r.region,channel:'RETAIL',observationScope:'CHAIN_PUBLICATION',originBranchRef:null,evidenceUrl:'https://example.invalid/qa',evidenceSha256:'a'.repeat(64),basisOfUse:'SYNTHETIC_TEST_ONLY',branchApplicability:'UNVERIFIED',priceUniformity:'NOT_ASSERTED'};}
        return r;
    }
    function compare(ids){
        const r=menu(),common=copy(r.meals);for(const m of common)for(const d of m.dishes){delete m.pricing;delete d.pricing;delete d.estimates;for(const i of d.ingredients){delete i.pricing;i.priceSource=null;}}
        const chainResults=ids.slice().sort().map(id=>({chain:{id,name:'QA ONLY '+id},priceScopeType:'CHAIN_REFERENCE',menuCost:copy(r.pricing.menuCost),budgetAssessment:copy(r.pricing.budgetAssessment),shoppingScopes:copy(r.pricing.shoppingScopes),coverage:{totalLineCount:1,eligibleLineCount:1,missingLineCount:0},lines:r.meals.flatMap(m=>m.dishes.flatMap(d=>d.ingredients.map((i,n)=>{const p=copy(i.pricing);p.unitPrice.chainId=id;return {mealNumber:m.mealNumber,recipeId:d.recipeId,lineIndex:n,ingredientKey:i.key,state:i.state,quantity:i.quantity,unit:i.unit,pricing:p};})))}));
        return {pricingVersion:r.pricingVersion,evaluatedAt:r.pricing.evaluatedAt,menuContextHash:r.pricing.menuContextHash,people:r.people,region:r.region,priceChannel:'RETAIL',budgetVnd:r.budgetVnd,currency:'VND',quality:'ESTIMATED',referenceOnly:true,branchApplicability:'UNVERIFIED',menu:common,chainResults,comparison:{status:ids.length===1?'SINGLE_CHAIN':'OVERLAPPING_RANGES',cheapestChainId:null,completeChainIds:ids.slice().sort(),dominance:[]}};
    }
    function brokenBasis(pricing, mode) {
        if(mode==='rh1-missing')delete pricing.basis;
        else pricing.basis=mode==='rh1-null'?null:'LEGACY_UNSPECIFIED';
    }
    const server=http.createServer((req,res)=>{
        const file=path.resolve(root,'.'+new URL(req.url,'http://localhost').pathname.replace(/\/$/,'/index.html'));
        if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
        res.setHeader('Content-Type',({'.html':'text/html','.js':'application/javascript','.css':'text/css','.json':'application/json','.woff2':'font/woff2','.ttf':'font/ttf'})[path.extname(file)]||'application/octet-stream');fs.createReadStream(file).pipe(res);
    });
    await new Promise(r=>server.listen(0,'127.0.0.1',r));const origin=`http://127.0.0.1:${server.address().port}`,results=[];
    let browser,failed;
    async function scenario(id,exercise,width=1280){
        const counts={menus:0,registry:0,compare:0,catalog:0,places:0,external:0,unexpected:0,directions:0};const errors=[],requests=[];
        const config={registry:'normal',comparison:'normal',menu:'normal',stores:'normal'};let releaseHeld=null;
        const context=await browser.newContext({viewport:{width,height:900},geolocation:{latitude:16.05,longitude:108.2,accuracy:20},permissions:['geolocation'],serviceWorkers:'block'});
        await context.addInitScript(origin=>{window.FOODAI_API_BASE_URL=origin;localStorage.setItem('foodai-token','FC01-SYNTHETIC-QA-ONLY');window.__fc={gps:0,maps:0,tiles:0};const get=navigator.geolocation.getCurrentPosition.bind(navigator.geolocation);navigator.geolocation.getCurrentPosition=(...args)=>{window.__fc.gps++;return get(...args);};document.addEventListener('DOMContentLoaded',()=>{const map=L.map,tile=L.tileLayer;L.map=(...args)=>{window.__fc.maps++;return map(...args);};L.tileLayer=(...args)=>{window.__fc.tiles++;return tile(...args);};},{once:true});},origin);
        await context.route('**/*',async route=>{
            const req=route.request(),u=new URL(req.url());
            try{
                if(u.origin!==origin){
                    if(u.origin==='https://www.google.com'&&u.pathname==='/maps/dir/'){counts.directions++;assert.equal(u.searchParams.has('origin'),false);assert.equal(u.searchParams.has('key'),false);assert.ok(u.searchParams.get('destination'));await route.abort();return;}
                    counts.external++;errors.push('Blocked external '+u.origin+u.pathname);await route.abort();return;
                }
                if(u.pathname==='/api/v1/me'){await route.fulfill({json:{user:{id:1,fullName:'QA ONLY',email:'qa@example.invalid',role:'USER'}}});return;}
                if(u.pathname==='/api/v1/foods'&&req.method()==='GET'){await route.fulfill({json:{success:true,data:{items:[],page:0,totalPages:0,totalElements:0}}});return;}
                if(u.pathname.startsWith('/api/v1/recommendations/')){
                    assert.equal(req.headers().authorization,'Bearer FC01-SYNTHETIC-QA-ONLY');requests.push({path:u.pathname,method:req.method(),body:req.postDataJSON()});
                    if(u.pathname.endsWith('/chains')){
                        counts.registry++;assert.equal(req.method(),'GET');assert.equal(u.searchParams.get('region'),'DN_PILOT');
                        if(config.registry==='503'){await route.fulfill({status:503,json:{success:false,code:'RECOMMENDATIONS_NOT_CONFIGURED'}});return;}
                        await route.fulfill({json:{pricingVersion:'FC01_CHAIN_V1',region:'DN_PILOT',priceChannel:'RETAIL',evaluatedAt:menu().pricing.evaluatedAt,chains:config.registry==='empty'?[]:['qa-a','qa-b'].map(id=>({id,name:id==='qa-a'?'QA ONLY A':'QA ONLY B',eligiblePriceCount:1,hasEligiblePrices:true}))}});return;
                    }
                    if(u.pathname.endsWith('/compare-chains')){
                        counts.compare++;assert.equal(req.method(),'POST');const body=req.postDataJSON();assert.equal(body.menuContextHash,gold.menuContextHash);assert.deepEqual(body.meals,[{mealNumber:1,dishes:[{recipeId:1}]}]);
                        if(config.comparison==='409'){await route.fulfill({status:409,json:{success:false,code:'MENU_CONTEXT_CHANGED'}});return;}
                        if(config.comparison==='hold')await new Promise(resolve=>{releaseHeld=resolve;});
                        const r=compare(body.chainIds);
                        if(config.comparison.startsWith('rh1-'))brokenBasis(r.chainResults[0].lines[0].pricing,config.comparison);
                        if(config.comparison==='tamper')r.chainResults[0].lines[0].pricing.unitPrice.chainId='qa-other';
                        if(config.comparison==='basis'){const c=r.chainResults[1];c.menuCost.basis='EDIBLE_MASS_REFERENCE';c.lines[0].pricing.basis=c.lines[0].pricing.cost.basis='EDIBLE_MASS_REFERENCE';for(const s of c.shoppingScopes){s.cost.basis='EDIBLE_MASS_REFERENCE';for(const row of s.rows)row.basis=row.cost.basis='EDIBLE_MASS_REFERENCE';}r.comparison.status='BASIS_MISMATCH';}
                        if(config.comparison==='missing'){const c=r.chainResults[1],unknown={status:'UNKNOWN',basis:'UNKNOWN',lower:null,upper:null,knownLower:null,knownUpper:null,perPersonLower:null,perPersonUpper:null,missingIngredientCount:1};c.menuCost=copy(unknown);c.budgetAssessment.status='UNVERIFIED_COST';c.coverage.eligibleLineCount=0;c.coverage.missingLineCount=1;c.lines[0].pricing={basis:'UNKNOWN',quality:'ESTIMATED',eligibility:'MISSING',reasonCodes:['MISSING'],unitPrice:null,cost:copy(unknown)};for(const s of c.shoppingScopes){s.cost=copy(unknown);for(const row of s.rows){row.basis='UNKNOWN';row.cost=copy(unknown);row.sourceRefs=[];}}r.comparison={status:'INSUFFICIENT_DATA',cheapestChainId:null,completeChainIds:['qa-a'],dominance:[]};}
                        await route.fulfill({json:r});return;
                    }
                    if(u.pathname.endsWith('/menus')){counts.menus++;assert.equal(req.method(),'POST');const body=req.postDataJSON();assert.equal(body.budgetVnd,4000);assert.equal(body.region,'DN_PILOT');assert.equal(body.chainId,'qa-a');assert.equal(body.pricingMode,'CHAIN_REFERENCE_V1');const r=menu();if(config.menu.startsWith('rh1-'))brokenBasis(r.meals[0].dishes[0].ingredients[0].pricing,config.menu);if(config.menu==='tamper')r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.chainId='qa-b';if(config.menu==='empty'){r.status='NO_ELIGIBLE_RECIPES';r.budgetStatus='NOT_ASSESSED';r.dataStatus='UNKNOWN';r.meals=[];r.estimates={};r.costBasis='UNKNOWN';r.pricing.menuContextHash=null;r.pricing.menuCost={status:'UNKNOWN',basis:'UNKNOWN',lower:null,upper:null,knownLower:null,knownUpper:null,perPersonLower:null,perPersonUpper:null,missingIngredientCount:0};r.pricing.shoppingScopes=[];r.pricing.budgetAssessment.status='NOT_ASSESSED';}await route.fulfill({json:r});return;}
                }
                if(u.pathname==='/data/local-stores.v1.json'){counts.catalog++;const r=read('tests/fixtures/local-stores.json');r.chains[0].id='qa-b';r.stores[0].chainId='qa-b';if(config.stores==='empty')r.stores=[];await route.fulfill({json:r});return;}
                if(u.pathname==='/api/v1/places/nearby'){counts.places++;await route.abort();return;}
                if(u.pathname.startsWith('/api/')){counts.unexpected++;errors.push('Unexpected API '+u.pathname);await route.abort();return;}
                const file=path.resolve(root,'.'+u.pathname.replace(/\/$/,'/index.html'));
                if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!['.html','.js','.css','.woff2','.ttf','.png','.svg','.ico'].includes(path.extname(file))){counts.unexpected++;errors.push('Unexpected asset '+u.pathname);await route.abort();return;}
                await route.continue();
            }catch(error){if(!req.failure()?.errorText?.includes('ABORTED'))errors.push(error.message);await route.abort().catch(()=>{});}
        });
        const page=await context.newPage();page.setDefaultTimeout(7000);page.on('pageerror',e=>errors.push(e.message));await page.clock.install({time:new Date('2026-11-29T12:00:00Z')});
        const a={page,config,counts,requests,release(){assert.ok(releaseHeld);releaseHeld();releaseHeld=null;},
            async generate(){await page.locator('#rec-budgetVnd').fill('4000');await page.locator('#rec-region').fill('DN_PILOT');await page.locator('#rec-pricing-mode').selectOption('CHAIN_REFERENCE_V1');await page.locator('[data-action="chain-registry-load"]').click();await page.locator('#rec-chain').selectOption('qa-a');await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('.rec-results').waitFor();},
            async compare(){await page.locator('[data-compare-chain][value="qa-a"]').check();await page.locator('[data-compare-chain][value="qa-b"]').check();await page.locator('[data-action="chain-compare"]').click();await page.waitForFunction(()=>['success','error'].includes(window.FoodAIChainPricing.getSnapshot().status));}
        };
        try{
            await page.goto(origin+'/#recommendations');await page.locator('#recommendation-form').waitFor();assert.equal(counts.registry,0);assert.equal(await page.evaluate(()=>window.__fc.gps),0);
            await exercise(a);assert.deepEqual(errors,[]);assert.equal(counts.external,0);assert.equal(counts.unexpected,0);assert.equal(counts.places,0);
            const metrics=await page.evaluate(()=>({...window.__fc,storage:Object.keys(localStorage),session:Object.keys(sessionStorage)}));assert.equal(metrics.maps,0);assert.equal(metrics.tiles,0);assert.deepEqual(metrics.session,[]);assert.ok(metrics.storage.every(k=>k==='foodai-token'));
            await page.screenshot({path:path.join(out,id+'.png'),fullPage:true});results.push({id,status:'PASS',width,counts,metrics,requests});console.log(id+' PASS');
        }catch(error){results.push({id,status:'FAIL',width,error:error.stack,counts,errors,requests});await page.screenshot({path:path.join(out,id+'-FAIL.png'),fullPage:true}).catch(()=>{});throw error;}
        finally{if(releaseHeld)releaseHeld();await context.close();}
    }
    try{
        browser=await chromium.launch({headless:true});
        for(const width of [1280,390])await scenario('B01-B03-'+width,async a=>{
            const p=a.page;await a.generate();assert.match(await p.locator('.rec-results').innerText(),/Nguyên liệu|nguyên liệu/);await p.locator('.rec-dish summary').first().click();assert.match(await p.locator('.rec-dish').innerText(),/Bước mô phỏng QA/);
            await a.compare();assert.match(await p.locator('.rec-chain-comparison').innerText(),/Khoảng giá giao nhau/);assert.equal(a.counts.menus,1);
            await p.locator('[data-action="chain-find-stores"][data-chain-id="qa-b"]').click();await p.locator('[data-location-status="idle"]').waitFor();assert.equal(await p.evaluate(()=>window.FoodAINearby.getSnapshot().chainId),'qa-b');assert.equal(a.counts.catalog,0);assert.equal(await p.evaluate(()=>window.__fc.gps),0);
            await p.locator('[data-action="nearby-locate"]').click();await p.locator('[data-location-status="success"]').waitFor();await p.locator('#nearby-consent').check();await p.locator('[data-action="nearby-search"]').click();await p.locator('[data-places-status="success"]').waitFor();assert.equal(await p.locator('.nearby-place').count(),1);assert.match(await p.locator('.nearby-place').innerText(),/Đường chim bay/);assert.equal(await p.locator('.nearby-map-panel').isVisible(),false);
            await p.locator('[data-action="nearby-place"]').click();const link=p.locator('.nearby-place a.primary-button');const request=p.context().waitForEvent('request',r=>r.url().startsWith('https://www.google.com/maps/dir/'));await link.click();await request;assert.equal(a.counts.directions,1);assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
            await p.locator('#nearby-consent').uncheck();assert.equal(await p.locator('.nearby-place').count(),0);
        },width);
        await scenario('B02-409',async a=>{await a.generate();a.config.comparison='409';await a.compare();assert.match(await a.page.locator('.rec-chain-comparison').innerText(),/Thực đơn đã thay đổi/);assert.equal(await a.page.locator('[data-action="chain-find-stores"]').count(),0);assert.equal(a.counts.menus,1);});
        for(const mode of ['missing','basis','tamper'])await scenario('B02-'+mode,async a=>{await a.generate();a.config.comparison=mode;await a.compare();const s=await a.page.evaluate(()=>window.FoodAIChainPricing.getSnapshot());assert.equal(s.status,mode==='tamper'?'error':'success');if(mode!=='tamper'){assert.equal(s.comparison.comparison.cheapestChainId,null);assert.equal(s.comparison.comparison.status,mode==='missing'?'INSUFFICIENT_DATA':'BASIS_MISMATCH');}else assert.equal(s.comparison,null);assert.equal(a.counts.menus,1);});
        for(const mode of ['empty','503'])await scenario('B01-registry-'+mode,async a=>{a.config.registry=mode;await a.page.locator('[data-action="chain-registry-load"]').click();await a.page.waitForFunction(()=>['empty','error'].includes(window.FoodAIChainPricing.getSnapshot().registryStatus));assert.equal(await a.page.locator('#rec-chain option').count(),1);assert.equal(a.counts.menus,0);assert.equal(await a.page.locator('#recommendation-form button[type="submit"]').isEnabled(),true);});
        await scenario('B03-unmatched-B04-EatOut',async a=>{await a.generate();await a.page.locator('[data-action="shopping-find-stores"]').click();await a.page.locator('[data-action="nearby-locate"]').click();await a.page.locator('[data-location-status="success"]').waitFor();await a.page.locator('#nearby-consent').check();await a.page.locator('[data-action="nearby-search"]').click();await a.page.locator('[data-places-status="empty"]').waitFor();assert.equal(await a.page.locator('.nearby-place').count(),0);await a.page.locator('[data-action="nearby-mode"][data-mode="restaurant"]').click();const s=await a.page.evaluate(()=>window.FoodAINearby.getSnapshot());assert.equal(s.chainId,null);assert.equal(s.consent,false);assert.equal(a.counts.places,0);});
        await scenario('B01-empty-menu',async a=>{a.config.menu='empty';await a.generate();assert.match(await a.page.locator('.rec-results').innerText(),/Chưa có công thức đủ điều kiện/);assert.equal(await a.page.locator('.rec-dish').count(),0);assert.equal(await a.page.locator('[data-action="chain-compare"]').count(),0);});
        await scenario('B01-cross-chain-generation-rejected',async a=>{a.config.menu='tamper';const p=a.page;await p.locator('#rec-budgetVnd').fill('4000');await p.locator('#rec-region').fill('DN_PILOT');await p.locator('#rec-pricing-mode').selectOption('CHAIN_REFERENCE_V1');await p.locator('[data-action="chain-registry-load"]').click();await p.locator('#rec-chain').selectOption('qa-a');await p.locator('#recommendation-form button[type="submit"]').click();await p.waitForFunction(()=>!recommendationState.loading&&!!recommendationState.error);assert.equal(await p.locator('.rec-results').count(),0);assert.equal(await p.evaluate(()=>window.FoodAIMealShopping.getSnapshot().mealCount),0);});
        for(const lifecycle of ['pagehide','logout','token'])await scenario('B04-'+lifecycle,async a=>{await a.generate();await a.compare();if(lifecycle==='pagehide')await a.page.evaluate(()=>window.dispatchEvent(new PageTransitionEvent('pagehide')));if(lifecycle==='logout'){await a.page.evaluate(()=>navigate('settings'));await a.page.locator('[data-action="logout"]').click();}if(lifecycle==='token')await a.page.evaluate(()=>{localStorage.setItem('foodai-token','different-token');window.dispatchEvent(new StorageEvent('storage',{key:'foodai-token',newValue:'different-token'}));});const s=await a.page.evaluate(()=>({chain:window.FoodAIChainPricing.getSnapshot(),shopping:window.FoodAIMealShopping.getSnapshot()}));assert.equal(s.chain.comparison,null);assert.equal(s.chain.registry.length,0);assert.equal(s.shopping.mealCount,0);});
        await scenario('B02-late-compare-new-menu',async a=>{await a.generate();const p=a.page;a.config.comparison='hold';await p.locator('[data-compare-chain][value="qa-a"]').check();await p.locator('[data-compare-chain][value="qa-b"]').check();const sent=p.waitForRequest(r=>r.url().endsWith('/compare-chains'));await p.locator('[data-action="chain-compare"]').click();await sent;await p.locator('#recommendation-form button[type="submit"]').click();await p.waitForFunction(()=>!recommendationState.loading&&!!recommendationState.result);a.release();assert.equal(await p.evaluate(()=>window.FoodAIChainPricing.getSnapshot().comparison),null);assert.equal(a.counts.menus,2);});
        await scenario('B04-grocery-TTL',async a=>{await a.generate();await a.page.locator('[data-action="shopping-find-stores"]').click();await a.page.locator('[data-action="nearby-locate"]').click();await a.page.locator('[data-location-status="success"]').waitFor();await a.page.locator('#nearby-consent').check();await a.page.clock.runFor(300001);const s=await a.page.evaluate(()=>({location:window.FoodAILocation.getSnapshot(),nearby:window.FoodAINearby.getSnapshot()}));assert.equal(s.location.position,null);assert.equal(s.nearby.consent,false);assert.equal(s.nearby.places.length,0);assert.equal(a.counts.catalog,0);});
        for(const mode of ['rh1-missing','rh1-null','rh1-invalid']) {
            await scenario('RH1-generation-'+mode,async a=>{a.config.menu=mode;const p=a.page;await p.locator('#rec-budgetVnd').fill('4000');await p.locator('#rec-region').fill('DN_PILOT');await p.locator('#rec-pricing-mode').selectOption('CHAIN_REFERENCE_V1');await p.locator('[data-action="chain-registry-load"]').click();await p.locator('#rec-chain').selectOption('qa-a');await p.locator('#recommendation-form button[type="submit"]').click();await p.waitForFunction(()=>!recommendationState.loading&&!!recommendationState.error);assert.equal(await p.locator('.rec-results').count(),0);assert.equal(await p.evaluate(()=>window.FoodAIMealShopping.getSnapshot().mealCount),0);assert.equal(a.counts.menus,1);});
            await scenario('RH1-compare-'+mode,async a=>{await a.generate();a.config.comparison=mode;await a.compare();const state=await a.page.evaluate(()=>window.FoodAIChainPricing.getSnapshot());assert.equal(state.status,'error');assert.equal(state.comparison,null);assert.equal(await a.page.locator('[data-action="chain-find-stores"]').count(),0);assert.equal(a.counts.menus,1);});
        }
    }catch(error){failed=error;}
    finally{if(browser)await browser.close();await new Promise(r=>server.close(r));fs.writeFileSync(path.join(out,'browser-results.json'),JSON.stringify({status:failed?'FAIL':'PASS',results,database:false,realProviderDispatch:0,fixtureAcceptanceOnly:true,serverClosed:!server.listening},null,2));}
    if(failed)throw failed;
    console.log('FC01 OFFLINE '+results.length+' PASS / 0 FAIL');
}

if (process.argv.includes('--local-stores-validation')) {
    runLocalStoresValidation();
    return;
}

function runLocalStoresValidation() {
    const fs = require('node:fs'), path = require('node:path'), vm = require('node:vm'), assert = require('node:assert/strict');
    const root = path.resolve(__dirname, '..');
    const input = () => JSON.parse(fs.readFileSync(path.join(root, 'tests/fixtures/local-stores.json'), 'utf8'));
    const c = vm.createContext({ URL, TextEncoder, TextDecoder, window: { location: { href: 'http://localhost/index.html' } } });
    vm.runInContext(fs.readFileSync(path.join(root, 'js/core/local-stores.js'), 'utf8'), c);
    const api = vm.runInContext('createLocalStores({now:()=>Date.parse("2026-11-29T12:00:00Z")})', c);
    const cases = [];
    function check(field, value, accepted, mutate) {
        const f = input(); mutate(f, value); let actual = true;
        try { api.validate(f); } catch { actual = false; }
        assert.equal(actual, accepted, field + '=' + value);
        cases.push({ field, value, expected: accepted ? 'ACCEPT' : 'REJECT', actual: actual ? 'ACCEPT' : 'REJECT', status: 'PASS' });
    }
    for (const [field, max, mutate] of [
        ['store.id', 80, (f, s) => { f.stores[0].id = s; }],
        ['store.name', 200, (f, s) => { f.stores[0].name = s; }],
        ['store.address', 500, (f, s) => { f.stores[0].address = s; }],
        ['chain.name', 200, (f, s) => { f.chains[0].name = s; }],
        ['source.name', 200, (f, s) => { f.sources[0].name = s; }],
        ['permission.basis', 2000, (f, s) => { f.sources[0].permission.basis = s; }],
        ['permission.attribution', 2000, (f, s) => { f.sources[0].permission.attribution = s; }],
        ['permission.durationBasis', 2000, (f, s) => { f.sources[0].permission.durationBasis = s; }]
    ]) for (const size of [0, 1, max, max + 1]) check(field + '.length', size, size >= 1 && size <= max, (f, n) => mutate(f, 'x'.repeat(n)));
    for (const [field, edge] of [['latitude', 90], ['longitude', 180]])
        for (const value of [-edge - 1e-9, -edge, edge, edge + 1e-9])
            check(field, value, Math.abs(value) <= edge, (f, v) => { f.stores[0][field] = v; });
    for (const [field, max] of [['stores', 1000], ['chains', 200], ['sources', 200]])
        for (const count of [0, 1, max, max + 1]) check(field + '.count', count, count <= max, (f, n) => {
            const first = f[field][0]; if (field !== 'stores') f.stores = [];
            f[field] = Array.from({ length: n }, (_, i) => ({ ...first, id: i ? `qa-bound-${i}` : first.id }));
        });
    for (const bytes of [1048575, 1048576, 1048577]) check('JSON.bytes', bytes, bytes <= 1048576, (f, n) => {
        f.padding = ''; f.padding = 'x'.repeat(n - Buffer.byteLength(JSON.stringify(f)));
    });
    for (const size of [0, 1, 18, 2048, 2049]) check('sourceUrl.length', size, size >= 18 && size <= 2048, (f, n) => {
        f.sources[0].sourceUrl = n < 18 ? 'x'.repeat(n) : 'https://a.invalid/' + 'x'.repeat(n - 18);
    });
    const out = process.env.FOODAI_LOCAL_STORES_EVIDENCE;
    assert.ok(out, 'Evidence directory required'); fs.mkdirSync(out, { recursive: true });
    fs.writeFileSync(path.join(out, 'validation-results.json'), JSON.stringify(cases, null, 2));
    console.log(`LOCAL-STORES VALIDATION: ${cases.length} PASS / 0 FAIL`);
}

// Opt-in local-only QA exits before legacy provider/Leaflet scenario setup.
if (process.argv.includes('--local-stores-offline')) {
    runLocalStoresOffline().catch(error => { console.error(error.stack || error); process.exitCode = 1; });
    return;
}

async function runLocalStoresOffline() {
    const { chromium } = require('playwright');
    const assert = require('node:assert/strict');
    const fs = require('node:fs');
    const path = require('node:path');
    const http = require('node:http');
    const root = path.resolve(__dirname, '..');
    const evidence = process.env.FOODAI_LOCAL_STORES_EVIDENCE;
    assert.ok(evidence, 'Explicit test evidence directory required');
    const output = path.resolve(evidence); fs.mkdirSync(output, { recursive: true });
    const fixedTime = new Date('2026-11-29T12:00:00Z');
    const fixture = () => JSON.parse(fs.readFileSync(path.join(root, 'tests/fixtures/local-stores.json'), 'utf8'));
    const results = [], contexts = [];
    let browser;
    const server = http.createServer((req, res) => {
        const file = path.resolve(root, '.' + new URL(req.url, 'http://localhost').pathname.replace(/\/$/, '/index.html'));
        if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); res.end(); return; }
        const types = { '.html': 'text/html', '.js': 'application/javascript', '.css': 'text/css', '.json': 'application/json', '.woff2': 'font/woff2', '.ttf': 'font/ttf' };
        res.setHeader('Content-Type', types[path.extname(file)] || 'application/octet-stream');
        fs.createReadStream(file).pipe(res);
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    const origin = `http://127.0.0.1:${server.address().port}`;
    async function scenario(id, exercise, { width = 1280, denied = false, restaurant = false } = {}) {
        const counts = { catalog: 0, me: 0, places: 0, external: 0, unexpected: 0, google: 0, tileFixtures: 0 };
        const errors = [], externalAttempts = [], unexpectedRequests = [];
        const context = await browser.newContext({ viewport: { width, height: 900 },
            geolocation: { latitude: 16.05, longitude: 108.2, accuracy: 20 },
            permissions: denied ? [] : ['geolocation'], serviceWorkers: 'block' });
        contexts.push(context);
        let catalog = fixture(), pending = null, hold = false, catalogArrived, restaurantPlaces = [], tileError = false;
        const catalogArrival = new Promise(resolve => { catalogArrived = resolve; });
        await context.addInitScript(origin => {
            window.FOODAI_API_BASE_URL = origin;
            localStorage.setItem('foodai-token', 'LOCAL-STORES-SYNTHETIC-QA-ONLY');
            window.__localQA = { gps: 0, maps: 0, tiles: 0, signals: [] };
            const get = navigator.geolocation.getCurrentPosition.bind(navigator.geolocation);
            navigator.geolocation.getCurrentPosition = (...args) => { window.__localQA.gps++; return get(...args); };
            const nativeFetch = window.fetch.bind(window);
            window.fetch = (url, options) => {
                if (String(url).includes('/data/local-stores.v1.json')) window.__localQA.signals.push(options.signal);
                return nativeFetch(url, options);
            };
            document.addEventListener('DOMContentLoaded', () => {
                const map = L.map, tile = L.tileLayer;
                L.map = (...args) => { window.__localQA.maps++; const instance=map(...args); window.__localMap=instance; return instance; };
                L.tileLayer = (...args) => { window.__localQA.tiles++; return tile(...args); };
            }, { once: true });
        }, origin);
        await context.route('**/*', async route => {
            const req = route.request(), url = new URL(req.url());
            try {
                if (url.origin !== origin) {
                    if (url.hostname === 'tile.openstreetmap.de') {
                        counts.tileFixtures++;
                        if (tileError) { await route.abort();return; }
                        await route.fulfill({contentType:'image/png',body:Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jN1kAAAAASUVORK5CYII=','base64')});return;
                    }
                    if (url.origin === 'https://www.google.com' && url.pathname === '/maps/dir/') {
                        counts.google++; assert.equal(url.searchParams.has('origin'), false);
                        assert.equal(url.searchParams.has('key'), false);
                        await route.abort(); return; // Explicit Directions click only; never dispatch externally.
                    }
                    counts.external++; externalAttempts.push(url.origin + url.pathname); await route.abort(); return;
                }
                if (url.pathname === '/api/v1/places/nearby') {
                    counts.places++;
                    assert.equal(req.postDataJSON().mode,'restaurant','Grocery GPS must never reach Backend');
                    assert.ok(restaurant,'Unexpected Places request');
                    await route.fulfill({json:{places:restaurantPlaces,provider:'Geoapify / OpenStreetMap',distanceType:'STRAIGHT_LINE',limit:20}});return;
                }
                if (url.pathname === '/api/v1/me' && req.method() === 'GET' && !url.search) {
                    counts.me++; await route.fulfill({ json: { user: { id: 1, fullName: 'QA local only', email: 'qa@example.invalid', role: 'USER' } } }); return;
                }
                if (url.pathname === '/data/local-stores.v1.json') {
                    counts.catalog++;
                    catalogArrived();
                    assert.equal(req.method(), 'GET'); assert.equal(url.search, '');
                    assert.equal(req.headers().authorization, undefined); assert.equal(req.headers().referer, undefined);
                    assert.ok(!req.postData());
                    if (hold) await new Promise(resolve => { pending = resolve; });
                    await route.fulfill({ json: catalog }); return;
                }
                if (url.pathname.startsWith('/api/')) { counts.unexpected++; unexpectedRequests.push(url.pathname); await route.abort(); return; }
                const file = path.resolve(root, '.' + url.pathname.replace(/\/$/, '/index.html'));
                if (!file.startsWith(root + path.sep) || !fs.existsSync(file) ||
                    !['.html', '.css', '.js', '.woff2', '.ttf', '.png', '.svg', '.ico'].includes(path.extname(file))) {
                    counts.unexpected++; unexpectedRequests.push(url.pathname); await route.abort(); return;
                }
                await route.continue();
            } catch (error) { errors.push(error.message); try { await route.abort(); } catch { /* route may be cancelled by tested abort */ } }
        });
        const page = await context.newPage(); page.setDefaultTimeout(7000);
        page.on('pageerror', error => errors.push(error.message));
        await page.clock.install({ time: fixedTime });
        const actions = {
            page, counts, setCatalog(value) { catalog = value; },
            setRestaurantPlaces(value) { restaurantPlaces=value; },
            failTiles() { tileError=true; },
            holdCatalog() { hold = true; }, waitCatalog: () => catalogArrival,
            releaseCatalog() { assert.ok(pending); hold = false; pending(); pending = null; },
            async locate() { await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor(); },
            async search(status = 'success') {
                await page.locator('#nearby-consent').check(); await page.locator('[data-action="nearby-search"]').click();
                await page.locator(`[data-places-status="${status}"]`).waitFor();
            }
        };
        try {
            await page.goto(origin + '/#nearby'); await page.locator('[data-location-status="idle"]').waitFor();
            assert.equal(counts.catalog, 0); assert.equal(await page.evaluate(() => window.__localQA.gps), 0);
            await exercise(actions);
            await page.evaluate(() => { window.FoodAINearbyMap.mount(); window.FoodAINearbyMap.focus('qa-store'); });
            const metrics = await page.evaluate(() => ({ gps: window.__localQA.gps, maps: window.__localQA.maps,
                tiles: window.__localQA.tiles, storage: { ...localStorage }, session: { ...sessionStorage } }));
            assert.equal(await page.locator('.leaflet-container:visible').count(), await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent && !!window.FoodAILocation.getSnapshot().position) ? 1 : 0);
            assert.equal(counts.external, 0, JSON.stringify(externalAttempts)); if (!restaurant) assert.equal(counts.places, 0); assert.equal(counts.unexpected, 0, JSON.stringify(unexpectedRequests));
            assert.deepEqual(Object.keys(metrics.storage).filter(k => k !== 'foodai-token'), []);
            assert.deepEqual(Object.keys(metrics.session), []); assert.deepEqual(errors, []);
            await page.screenshot({ path: path.join(output, id + '.png'), fullPage: true });
            results.push({ id, status: 'PASS', counts, metrics, width, externalAttempts });
            console.log(id + ' PASS ' + JSON.stringify(counts));
        } catch (error) {
            results.push({ id, status: 'FAIL', error: error.stack, counts, errors, externalAttempts, unexpectedRequests }); throw error;
        } finally { if (pending) pending(); await context.close(); contexts.splice(contexts.indexOf(context), 1); }
    }
    try {
        browser = await chromium.launch({ headless: true });
        await scenario('B01-desktop-search-selection-directions', async a => {
            await a.locate(); await a.search(); const p = a.page;
            assert.equal(await p.locator('.nearby-place').count(), 1);
            assert.equal(await p.locator('.nearby-map-panel').isVisible(), true);
            assert.match(await p.locator('.nearby-place').innerText(), /QA ONLY chain|QA ONLY store/);
            assert.match(await p.locator('.nearby-place').innerText(), /Đường chim bay/);
            await p.locator('[data-action="nearby-place"]').click();
            assert.equal(await p.locator('[data-action="nearby-place"]').getAttribute('aria-pressed'), 'true');
            assert.equal(a.counts.catalog, 1);
            const link = p.locator('.nearby-place a.primary-button'); const url = new URL(await link.getAttribute('href'));
            assert.equal(url.searchParams.get('destination'), '16.05,108.2');
            assert.equal(await link.getAttribute('rel'), 'noopener noreferrer');
            const request = p.context().waitForEvent('request', r => r.url().startsWith('https://www.google.com/maps/dir/'));
            await link.click(); await request;
            await p.waitForFunction(() => window.FoodAINearby.getSnapshot().selectedId === 'qa-store');
            assert.equal(a.counts.google, 1);
        });
        await scenario('B02-mobile-revoke-empty-invalid-permission', async a => {
            await a.locate(); await a.search(); const p = a.page;
            assert.ok(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
            await p.locator('#nearby-consent').uncheck(); assert.equal(await p.locator('.nearby-place').count(), 0);
            const bad = fixture(); bad.sources[0].permission.verified = false; a.setCatalog(bad); await a.search('error');
            assert.equal(await p.locator('.nearby-place').count(), 0);
            const empty = fixture(); empty.stores = []; a.setCatalog(empty); await a.search('empty');
            const before = a.counts.catalog;
            await p.locator('#nearby-radius').selectOption('5000');
            assert.equal(a.counts.catalog, before); assert.equal(await p.locator('[data-places-status]').getAttribute('data-places-status'), 'idle');
            await a.search('empty');
        }, { width: 390 });
        await scenario('B03-permission-expiry', async a => {
            const f = fixture(); f.sources[0].permission.validUntil = '2026-11-29T12:00:10Z'; a.setCatalog(f);
            await a.locate(); await a.search(); await a.page.clock.fastForward(11000);
            await a.page.locator('[data-places-status="error"]').waitFor();
            assert.equal(await a.page.locator('.nearby-place').count(), 0);
            await a.search('error'); assert.equal(a.counts.catalog, 2);
        });
        await scenario('B04-mode-change-aborts-late-catalog', async a => {
            await a.locate(); a.holdCatalog();
            await a.page.locator('#nearby-consent').check(); await a.page.locator('[data-action="nearby-search"]').click();
            await a.page.waitForFunction(() => window.__localQA.signals.length === 1);
            // Wait until the request reached the fixture before changing mode.
            await a.waitCatalog();
            await a.page.locator('[data-action="nearby-mode"][data-mode="restaurant"]').click();
            assert.equal(await a.page.evaluate(() => window.__localQA.signals[0].aborted), true);
            a.releaseCatalog();
            await a.page.locator('[data-action="nearby-mode"][data-mode="grocery"]').click();
            assert.equal(await a.page.locator('#nearby-consent').isChecked(), false);
            assert.equal(await a.page.locator('.nearby-place').count(), 0);
        });
        await scenario('B05-handoff-storage-pagehide', async a => {
            const p = a.page;
            // Synthetic menu enters the existing projection; actual navigation/cleanup handlers remain unmodified.
            await p.evaluate(() => {
                const menu = { status: 'UNVERIFIED_COST', dataStatus: 'UNKNOWN', notices: [], meals: [{ mealNumber: 1, dishes: [{
                    title: 'QA only meal', servings: 2, ingredients: [{ key: 'qa-rice', name: 'QA rice', quantity: 125, unit: 'G', state: 'RAW' }],
                    estimates: { metrics: { costVnd: { status: 'UNKNOWN', total: null } } }
                }] }] };
                if (!window.FoodAIMealShopping.replaceResult(menu)) throw Error('QA menu fixture rejected');
                window.FoodAIMealShopping.select(window.FoodAIMealShopping.getSnapshot().revision, 0);
                render();
            });
            assert.match(await p.locator('[data-meal-shopping-slot]').innerText(), /125 G/);
            assert.equal(await p.evaluate(() => window.__localQA.gps), 0);
            await a.locate(); await a.search();
            await p.evaluate(() => window.dispatchEvent(new StorageEvent('storage', { key: 'foodai-token', newValue: 'qa-replacement', storageArea: localStorage })));
            assert.equal(await p.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
            assert.equal(await p.evaluate(() => window.FoodAIMealShopping.getSnapshot().meal), null);
            assert.equal(await p.evaluate(() => window.FoodAINearby.getSnapshot().places.length), 0);
            await p.evaluate(() => window.dispatchEvent(new Event('pagehide')));
        });
        await scenario('NQ01-zero-one-many-radius-viewport', async a => {
            const p=a.page;
            await a.locate();assert.equal(a.counts.tileFixtures,0);assert.equal(await p.locator('.leaflet-container:visible').count(),0);
            const empty=fixture();empty.stores=[];a.setCatalog(empty);await a.search('empty');
            assert.equal(await p.locator('.leaflet-container:visible').count(),1);assert.equal(await p.locator('.leaflet-marker-icon').count(),0);
            const geometry=()=>p.evaluate(()=>{const circles=[];__localMap.eachLayer(l=>{if(l instanceof L.Circle)circles.push(l.getRadius());});return circles;});
            assert.deepEqual(await geometry(),[1500]);
            a.setCatalog(fixture());await a.search();assert.equal(await p.locator('.leaflet-marker-icon').count(),1);
            const many=fixture();many.stores.push({...many.stores[0],id:'qa-second',name:'QA second',latitude:16.051});a.setCatalog(many);await a.search();
            assert.equal(await p.locator('.nearby-place').count(),2);assert.equal(await p.locator('.leaflet-marker-icon').count(),2);
            for(const radius of [500,1000,1500,3000,5000]){await p.locator('#nearby-radius').selectOption(String(radius));assert.deepEqual(await geometry(),[radius]);}
            const maps=await p.evaluate(()=>__localQA.maps);await a.search();await p.locator('[data-action="nearby-place"]').first().click();
            const camera=await p.evaluate(()=>({lat:__localMap.getCenter().lat,lng:__localMap.getCenter().lng,zoom:__localMap.getZoom()}));
            await p.setViewportSize({width:390,height:844});
            await p.waitForFunction(()=>__localMap.getSize().x===document.getElementById('nearby-map').clientWidth);
            const after=await p.evaluate(()=>({lat:__localMap.getCenter().lat,lng:__localMap.getCenter().lng,zoom:__localMap.getZoom()}));
            assert.equal(after.zoom,camera.zoom);assert.ok(Math.abs(after.lat-camera.lat)<.000001&&Math.abs(after.lng-camera.lng)<.000001);
            assert.equal(await p.evaluate(()=>__localQA.maps),maps);assert.equal(a.counts.places,0);
        });
        await scenario('NQ02-three-mode-cycles-revoke-leave', async a => {
            const p=a.page;await a.locate();
            for(let i=0;i<3;i++){
                await a.search();assert.equal(await p.locator('.leaflet-container:visible').count(),1);
                await p.locator('[data-mode="restaurant"]').click();assert.equal(await p.locator('#nearby-consent').isChecked(),false);
                assert.equal(await p.locator('.leaflet-container:visible').count(),0);
                await p.locator('[data-mode="grocery"]').click();assert.equal(await p.locator('.nearby-place').count(),0);
            }
            await a.search();const before=a.counts.tileFixtures;await p.locator('#nearby-consent').uncheck();
            assert.equal(await p.locator('.leaflet-container:visible').count(),0);await p.evaluate(()=>window.FoodAINearbyMap.mount());assert.equal(a.counts.tileFixtures,before);
            await p.evaluate(()=>navigate('recognition-upload'));assert.equal(await p.evaluate(()=>FoodAILocation.getSnapshot().position),null);
        });
        await scenario('NQ04-tile-error-keeps-grocery-list', async a => {
            a.failTiles();await a.locate();await a.search();
            await a.page.locator('[data-tile-status="error"]').waitFor();
            assert.equal(await a.page.locator('.nearby-place').count(),1);
            assert.equal(await a.page.locator('.leaflet-container:visible').count(),1);
            assert.ok(await a.page.locator('.nearby-place a.primary-button').getAttribute('href'));
        });
        await scenario('NQ03-eatout-api-card-marker-url', async a => {
            const p=a.page;await a.locate();await p.locator('[data-mode="restaurant"]').click();
            const valid={id:'geoapify-qa',name:'  Phở & / #?  ',address:'12 Đà Nẵng',latitude:16.051,longitude:108.201,categories:['catering.restaurant'],distanceMeters:154};
            a.setRestaurantPlaces([{...valid,name:null},{...valid,name:' '},valid,{...valid,id:'numeric',name:12}]);await a.search();
            assert.equal(a.counts.places,1);assert.equal(await p.locator('.nearby-place').count(),1);assert.equal(await p.locator('.leaflet-marker-icon').count(),1);
            assert.equal(await p.locator('.nearby-place h3').innerText(),valid.name.trim());
            assert.match(await p.locator('.nearby-place').innerText(),/Chưa xác minh hoạt động/);
            await p.locator('[data-action="nearby-place"]').click();
            assert.match(await p.locator('.leaflet-popup').innerText(),/Geoapify \/ OpenStreetMap/);
            const urls=await p.locator('.nearby-place a').evaluateAll(nodes=>nodes.map(n=>n.href));
            const directions=new URL(urls.find(u=>u.includes('/maps/dir/'))),search=new URL(urls.find(u=>u.includes('/maps/search/')));
            assert.equal(directions.searchParams.get('destination'),'16.051,108.201');
            assert.equal(search.searchParams.get('query'),valid.name.trim()+' '+valid.address);
            assert.deepEqual([...search.searchParams.keys()].sort(),['api','query']);
            assert.deepEqual(await p.evaluate(()=>{let coords;__localMap.eachLayer(l=>{if(l instanceof L.Marker)coords=[l.getLatLng().lat,l.getLatLng().lng];});return coords;}),[valid.latitude,valid.longitude]);
            a.setRestaurantPlaces([{...valid,name:''}]);await a.search('empty');assert.equal(await p.locator('.leaflet-marker-icon').count(),0);
        },{restaurant:true});
    } finally {
        for (const context of contexts) await context.close();
        if (browser) await browser.close();
        await new Promise(resolve => server.close(resolve));
        fs.writeFileSync(path.join(output, 'results.json'), JSON.stringify({ mode: 'offline-synthetic', origin,
            noRealData: true, results }, null, 2));
    }
    assert.equal(results.length, 9); assert.ok(results.every(r => r.status === 'PASS'));
    console.log('NEARBY QUALITY OFFLINE: 9 PASS / 0 FAIL; native GPS, real stores and external navigation NOT EXECUTED.');
}

// Actual Leaflet + frontend. Auth/Places/tiles/GPS are clearly synthetic QA fixtures.
const { chromium } = require('playwright');
const assert = require('node:assert/strict'); const http = require('node:http');
const fs = require('node:fs'); const path = require('node:path');
const root = path.resolve(__dirname, '..');
const out = path.resolve(root, '../artifacts/places', new Date().toISOString().replace(/[:.]/g, '-'));
// Output directories are created only for execution, not --list.
const evidence = process.env.FOODAI_MAP_UX_EVIDENCE ? path.resolve(process.env.FOODAI_MAP_UX_EVIDENCE) : null;

const beforeOnly = process.env.FOODAI_MAP_UX_BEFORE === 'true';
const beforeSources = new Map();
if(beforeOnly) {
    const {execFileSync}=require('node:child_process');
    for(const file of ['js/pages/nearby.js','css/pages/nearby.css','js/core/nearby-map.js','js/core/nearby-places.js','js/router.js','js/events.js']) {
        beforeSources.set(path.resolve(root,file),execFileSync('git',['show','HEAD:frontend/'+file],{cwd:path.resolve(root,'..')}));
    }
}

const { parseOptions, runSuite, publishReport } = require('./helpers/places-scenarios.cjs');
const point = { latitude: 10, longitude: 106, accuracy: 30 };
const fixturePoi = { id: 'qa-fixture-1', name: 'QA ONLY grocery', address: 'QA fixture address', latitude: 10.001, longitude: 106.001, distanceMeters: 156, categories: ['commercial.supermarket'] };
let browser, origin;
// Synthetic US01 fixtures only. Never imported into the real recipe catalog.
function recipeFixture() {
    const dish=(key,quantity)=>({title:'QA trùng tên',servings:2,
        ingredients:[{key,name:'QA gạo <unsafe>',quantity,unit:'G',state:'RAW',ingredientSource:null,nutritionSource:null,priceSource:null}],
        steps:['QA instruction'],recipeSource:{source:'QA draft; not kitchen-tested',sourceUrl:'javascript:alert(1)',permissionVerified:true},
        estimates:{metrics:{kcal:{status:'UNKNOWN',total:null},costVnd:{status:'PARTIAL',total:null}}}});
    return {status:'UNVERIFIED_COST',dataStatus:'UNKNOWN',notices:['REFERENCE_PRICES_NOT_STORE_QUOTES'],
        estimates:{costVnd:{status:'COMPLETE',total:999999}},
        meals:[{mealNumber:1,dishes:[dish('qa-first',100),dish('qa-second',150)]},{mealNumber:1,dishes:[dish('qa-third',275)]}]};
}
const lifecycleEvidence = []; // Completed snapshots only; no live scenario state.
const server = http.createServer((req, res) => {
    const file = path.resolve(root, new URL(req.url, 'http://localhost').pathname.slice(1) || 'index.html');
    if (!file.startsWith(root + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); res.end(); return; }
    res.setHeader('Content-Type', ({ '.js': 'application/javascript', '.css': 'text/css', '.html': 'text/html', '.png': 'image/png' })[path.extname(file)] || 'application/octet-stream');
    if(beforeSources.has(file))res.end(beforeSources.get(file));else fs.createReadStream(file).pipe(res);
});
function instrumentMap() {
    const stats=window.__mapStats={created:0,removed:0,fit:0,invalidate:0};
    const original=L.map;
    L.map=function(...args) {
        const map=original.apply(this,args);window.__qaMap=map;stats.created++;
        for(const [method,key] of [['remove','removed'],['fitBounds','fit'],['invalidateSize','invalidate']]) {
            const fn=map[method];map[method]=function(...args){stats[key]++;return fn.apply(this,args);};
        }
        return map;
    };
}
async function locate(page) {
    await page.locator('[data-action="nearby-locate"]').click();
    await page.locator('[data-location-status="success"]').waitFor();
}
async function consent(page) {
    await page.locator('#nearby-consent').check();
    await page.locator('.leaflet-container').waitFor();
}
async function search(page) {
    await page.locator('[data-action="nearby-search"]').click();
    await page.locator('[data-places-status="success"]').waitFor();
}
async function createResources(ctx, scenarioId) {
    const f=ctx.state;
    const context=await browser.newContext({viewport:{width:1280,height:960},geolocation:point,permissions:['geolocation']});
    ctx.resources.context=context;
    ctx.onCleanup(async()=>{
        await context.close();
        lifecycleEvidence.push({ scenarioId, contextClosed: true, pendingResolvers: f.resolvers?.size || 0,
            pendingHandlers: f.handlers?.size || 0, cancelledRoutes: f.cancelledRoutes });
        if(f.errors.length)throw new Error('Scenario route/page errors: '+f.errors.join('; '));
    });
    f.handlers=new Set();f.resolvers=new Set();
    ctx.onCleanup(async()=>{
        f.stopping=true;
        for(const release of f.resolvers)release();
        await Promise.allSettled([...f.handlers]);
        if(f.clockInstalled)await ctx.resources.page.clock.resume();
    });
    await context.addInitScript(origin=>{window.FOODAI_API_BASE_URL=origin;localStorage.setItem('foodai-token','places-QA-only');},origin);
    await context.addInitScript(()=>{
        window.__qaGPSCalls=0;
        const locate=navigator.geolocation.getCurrentPosition.bind(navigator.geolocation);
        navigator.geolocation.getCurrentPosition=(...args)=>{window.__qaGPSCalls++;return locate(...args);};
    });
    const page=await context.newPage();ctx.resources.page=page;
    page.setDefaultTimeout(5000);page.on('pageerror',e=>f.errors.push(e.message));
    async function handle(route) {
        const req=route.request(),url=new URL(req.url());
        if(f.rec04 && url.origin!==origin)throw new Error('REC04_EXTERNAL_DISPATCH_BLOCKED: '+url.origin);
        if(url.hostname==='tile.openstreetmap.de') {
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),true);
            f.tileCount++;
            if(f.tileMode==='error'){await route.abort('failed');return;}
            await route.fulfill({contentType:'image/png',body:fs.readFileSync(path.join(root,'tests/fixtures/blank.png'))});return;
        }
        if(url.origin!==origin) {
            if(f.us02 && url.hostname!=='www.google.com')throw new Error('US02_UNEXPECTED_EXTERNAL: '+url.origin);
            if(url.hostname==='www.google.com')await route.fulfill({contentType:'text/html',body:'<p>QA intercepted Google Maps link; no external navigation</p>'});
            else await route.fulfill({contentType:url.pathname.endsWith('.js')?'application/javascript':'text/css',body:''});
            return;
        }
        if(url.pathname==='/api/v1/me') {await route.fulfill({json:{user:{id:1,fullName:'QA Places',email:'places-qa@example.invalid',role:'USER'}}});return;}
        if(url.pathname==='/api/v1/recommendations/menus') {
            assert.equal(req.method(),'POST');assert.equal(url.search,'');
            assert.equal(req.headers().authorization,'Bearer places-QA-only');
            f.recipeQueries.push(req.postDataJSON());
            if(f.recipeMode==='pending')await new Promise(resolve=>{
                const release=()=>{f.resolvers.delete(release);resolve();};f.resolvers.add(release);f.releaseRecipe=release;
            });
            if(f.stopping){await route.abort();return;}
            if(f.recipeMode==='network'){await route.abort('failed');return;}
            if(f.recipeHttpStatus){await route.fulfill({status:f.recipeHttpStatus,json:{message:'QA_INTERNAL_DO_NOT_DISPLAY'}});return;}
            await route.fulfill({json:f.recipeMode==='malformed'?{status:'UNVERIFIED_COST',meals:[{}]}:f.recipe});return;
        }
        if(url.pathname==='/api/v1/places/nearby') {
            if(f.rec04)throw new Error('REC04_PLACES_DISPATCH_BLOCKED');
            assert.equal(req.method(),'POST');assert.equal(url.search,'');
            const body=req.postDataJSON();assert.equal(body.consent,true);f.queries.push(body);
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),true);
            if(f.responseMode==='pending')await new Promise(resolve=>{
                const release=()=>{f.resolvers.delete(release);resolve();};f.resolvers.add(release);f.releaseResponse=release;
            });
            if(f.stopping){await route.abort();return;}
            if(f.responseMode==='network'){await route.abort('failed');return;}
            if(f.responseMode==='error')await route.fulfill({status:f.errorStatus,json:{success:false,code:'QA_ERROR',message:'QA: upstream not configured GEOAPIFY_API_KEY'}});
            else await route.fulfill({json:f.us02 && f.responseMode==='malformed'?{places:[{id:'invalid'}]}:{places:f.responseMode==='empty'?[]:f.activePlaces,provider:'Geoapify / OpenStreetMap',distanceType:'STRAIGHT_LINE',limit:20}});
            return;
        }
        if(url.pathname.startsWith('/api/')) {
            assert.equal(req.method(),'GET');await route.fulfill({json:{success:true,data:{items:[],page:0,totalPages:0,meals:[]}}});return;
        }
        await route.continue();
    }
    await context.route('**/*',route=>{
        const pending=handle(route).catch(async error=>{
            if(f.stopping||ctx.signal.aborted){f.cancelledRoutes++;return;}
            f.errors.push(error.message);
            try{await route.abort();}catch(secondary){f.errors.push('Route abort: '+secondary.message);}
        });
        f.handlers.add(pending);return pending.finally(()=>f.handlers.delete(pending));
    });
}
function scenario(id,name,level,exercise) {
    const poi=structuredClone(fixturePoi);
    return {id,name,defaults:{poi,activePlaces:[poi],queries:[],recipeQueries:[],recipe:recipeFixture(),recipeMode:'success',errors:[],tileCount:0,responseMode:'success',tileMode:'success',errorStatus:503,cancelledRoutes:0},
        setup:async ctx=>{
            const {page}=ctx.resources,f=ctx.state;
            await page.goto(origin+(level==='recipe'?'/#recommendations':'/#nearby'));
            if(level==='recipe'){await page.locator('#recommendation-form').waitFor();await submitRecipe(page);}
            else await page.locator('[data-location-status="idle"]').waitFor();
            if(['s10','s11','s12','s13'].includes(id))await page.evaluate(instrumentMap);
            if(!['idle','recipe'].includes(level))await locate(page);
            if(['ready','results','three'].includes(level))await consent(page);
            if(level==='three')f.activePlaces=Array.from({length:3},(_,i)=>({...f.poi,id:'selection-'+i,name:'QA selection '+i,longitude:106.001+i*0.001}));
            if(['results','three'].includes(level))await search(page);
            if(level==='three') {
                await page.locator('[data-action="nearby-place"]').nth(2).click();
                await page.evaluate(()=>{window.__qaCamera={center:window.__qaMap.getCenter(),zoom:window.__qaMap.getZoom()};window.__qaNode=document.getElementById('nearby-map');});
            }
        },steps:[{id:'exercise',name,run:exercise},{id:'postconditions',name:'scenario-local console/storage postconditions',run:async ctx=>{
            assert.deepEqual(ctx.state.errors,[]);
            const storage=await ctx.resources.page.evaluate(()=>JSON.stringify({...localStorage,...sessionStorage}));
            assert.doesNotMatch(storage,/GEOAPIFY_API_KEY|latitude|longitude/);
        }}]};
}
const scenarios=[];

// REC-04 acceptance: actual frontend, strictly local synthetic API responses.
const rec04Scenarios=[];
function rec04Scenario(id,name,exercise) {
    const row=scenario('rec04-'+id,name,'idle',exercise);row.defaults.rec04=true;
    row.setup=async ctx=>{
        await ctx.resources.page.goto(origin+'/#recommendations');
        await ctx.resources.page.locator('#recommendation-form').waitFor();
    };
    return row;
}
function priceFixture(kind='uncertain',people=2,basis='PURCHASE_MASS_ESTIMATE') {
    const r=JSON.parse(fs.readFileSync(path.join(root,'tests/fixtures/rec04-pricing.json'),'utf8'))[kind];
    const scale=people/2;r.people=people;r.costBasis=basis;
    function walk(v){
        if(!v||typeof v!=='object')return;
        if(Object.hasOwn(v,'basis'))v.basis=basis;
        if(Object.hasOwn(v,'missingIngredientCount'))for(const k of ['lower','upper','knownLower','knownUpper'])if(typeof v[k]==='number')v[k]*=scale;
        if(Object.hasOwn(v,'quantity'))v.quantity*=scale;
        if(Object.hasOwn(v,'servings'))v.servings=people;
        for(const x of Object.values(v))walk(x);
    }
    walk(r);r.budgetVnd*=scale;r.pricing.budgetAssessment.budgetVnd=r.budgetVnd;return r;
}
async function submitPrice(ctx,r) {
    const {page}=ctx.resources;ctx.state.recipe=r;
    await page.locator('#rec-pricing-mode').selectOption('PRICE_AWARE_V1');
    await page.locator('#rec-people').fill(String(r.people));
    await page.locator('#rec-mealCount').fill('1');
    await page.locator('#rec-budgetVnd').fill(String(r.budgetVnd));
    await page.locator('#rec-region').fill(r.region);
    await page.locator('[name="allowUnverifiedCost"]').check();
    await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator('#rec-result-status').waitFor();
    assert.equal(ctx.state.recipeQueries.at(-1).pricingMode,'PRICE_AWARE_V1');
    assert.equal(ctx.state.recipeQueries.at(-1).region,r.region);
}
for(const width of [320,390,768,1280])rec04Scenarios.push(rec04Scenario('layout-'+width,'AC04/08/10 range, provenance and responsive '+width,async ctx=>{
    const {page}=ctx.resources;await page.setViewportSize({width,height:960});await submitPrice(ctx,priceFixture());
    await page.locator('.rec-dish > details').first().evaluate(e=>e.open=true);
    const text=await page.locator('.rec-results').innerText();
    assert.match(text,/2\.000.*4\.000/);assert.match(text,/chưa chắc chắn/);assert.match(text,/ESTIMATED/);
    assert.match(text,/QA_REGION/);assert.match(text,/2026-11-28/);assert.match(text,/SYNTHETIC_TEST_ONLY/);
    assert.match(text,/hao hụt/);assert.match(text,/nguyên gói/);
    assert.match(text,/Năng lượng: 200 kcal/);assert.match(text,/Bước mô phỏng QA/);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
    assert.equal(await page.locator('i[data-lucide]').count(),0);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);assert.equal(ctx.state.tileCount,0);
    await page.screenshot({path:path.join(evidence||out,'rec04-'+width+'.png'),fullPage:true});
}));
for(const people of [1,2,4,20])rec04Scenarios.push(rec04Scenario('people-'+people,'AC03/05 server quantities and shopping scope '+people,async ctx=>{
    const {page}=ctx.resources;const r=priceFixture('within',people);await submitPrice(ctx,r);
    assert.equal(ctx.state.recipeQueries.at(-1).people,people);
    const s=await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot());
    assert.equal(s.rows[0].quantity,String(100*people));assert.equal(s.serverPricing.cost.lower,1000*people);
    await page.locator('[data-action="meal-select"]').first().click();
    await page.locator('[data-action="shopping-scope"][data-shopping-scope="meal"]').click();
    assert.equal((await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot())).serverPricing.cost.upper,2000*people);
    await page.locator('#rec-people').fill('3');
    assert.equal((await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot())).rows[0].quantity,String(100*people));
}));
rec04Scenarios.push(rec04Scenario('edible','AC02 edible basis and within-reference disclosure',async ctx=>{
    const {page}=ctx.resources;await submitPrice(ctx,priceFixture('within',2,'EDIBLE_MASS_REFERENCE'));
    const text=await page.locator('.rec-results').innerText();assert.match(text,/EDIBLE_MASS_REFERENCE/);assert.match(text,/Trong ngân sách tham khảo/);assert.match(text,/Không phải giá thanh toán/);
}));
rec04Scenarios.push(rec04Scenario('navigation','AC11 Cook at Home and Eat Out preserve context without provider',async ctx=>{
    const {page}=ctx.resources;await submitPrice(ctx,priceFixture());await handoffMeal(page);
    assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/200 G/);
    assert.equal(await page.locator('#nearby-consent').isChecked(),false);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
    await page.reload();await page.goto(origin+'/#recommendations');await page.reload();await openEatOut(page);
    assert.equal(await page.locator('#nearby-consent').isChecked(),false);assert.equal(ctx.state.queries.length,0);
}));
rec04Scenarios.push(rec04Scenario('legacy','AC13 legacy request omits opt-in and accepts legacy response',async ctx=>{
    const {page}=ctx.resources;await submitRecipe(page);
    assert.equal(ctx.state.recipeQueries[0].pricingMode,undefined);
    assert.equal(await page.locator('[data-action="meal-select"]').count(),2);
}));
rec04Scenarios.push(rec04Scenario('unsupported','AC13 opt-in incompatible response fails without fallback',async ctx=>{
    const {page}=ctx.resources;await page.locator('#rec-pricing-mode').selectOption('PRICE_AWARE_V1');
    await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator('#rec-feedback[role="alert"]').waitFor();
    assert.equal(await page.locator('.rec-results').count(),0);assert.equal(ctx.state.recipeQueries.length,1);
}));
rec04Scenarios.push(rec04Scenario('session','AC12 cross-tab token replacement clears pricing and pending response',async ctx=>{
    const {page,context}=ctx.resources;await submitPrice(ctx,priceFixture());
    ctx.state.recipeMode='pending';await page.locator('#recommendation-form button[type="submit"]').click();
    await page.waitForFunction(()=>recommendationState.loading===true);
    await changeTokenInOtherTab(page,context,'replace');
    await page.waitForFunction(()=>recommendationState.result===null);
    ctx.state.releaseRecipe();await page.waitForFunction(()=>recommendationState.loading===false);
    assert.equal(await page.locator('.rec-results').count(),0);
    assert.equal((await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot())).rows.length,0);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
}));
for(const eligibility of ['MISSING','EXPIRED','STALE','REGION_MISMATCH','UNIT_MISMATCH'])rec04Scenarios.push(rec04Scenario('unknown-'+eligibility.toLowerCase().replaceAll('_','-'),'AC06/07/09 unknown cost: '+eligibility,async ctx=>{
    const r=priceFixture();
    function unknown(v){
        if(!v||typeof v!=='object')return;
        if(Object.hasOwn(v,'missingIngredientCount')&&Object.hasOwn(v,'lower')){v.status='UNKNOWN';v.missingIngredientCount=1;for(const k of ['lower','upper','knownLower','knownUpper','perPersonLower','perPersonUpper'])v[k]=null;}
        for(const x of Object.values(v))unknown(x);
    }
    unknown(r);r.pricing.budgetAssessment.status='UNVERIFIED_COST';
    const line=r.meals[0].dishes[0].ingredients[0];line.pricing.eligibility=eligibility;line.pricing.reasonCodes=[eligibility];line.pricing.unitPrice=null;line.priceSource=null;
    await submitPrice(ctx,r);const {page}=ctx.resources;
    await page.locator('.rec-dish > details').first().evaluate(e=>e.open=true);
    const text=await page.locator('.rec-results').innerText();assert.match(text,/Chưa đủ dữ liệu để xác nhận ngân sách/);assert.match(text,/Chưa có dữ liệu giá phù hợp/);assert.ok(text.includes(eligibility));
    assert.doesNotMatch(text,/Trong ngân sách tham khảo|0 – 0 đ/);
}));
rec04Scenarios.push(rec04Scenario('point','AC04 point price is not expanded into artificial interval',async ctx=>{
    const r=priceFixture('within');function point(v){if(!v||typeof v!=='object')return;if(v.kind==='RANGE'){v.kind='POINT';v.upper=v.lower;}if(Object.hasOwn(v,'missingIngredientCount')){v.upper=v.lower;v.knownUpper=v.knownLower;v.perPersonUpper=v.perPersonLower;}for(const x of Object.values(v))point(x);}point(r);
    await submitPrice(ctx,r);assert.match(await ctx.resources.page.locator('.rec-results').innerText(),/2\.000 – 2\.000 đ/);
}));
rec04Scenarios.push(rec04Scenario('partial','AC09 known subtotal never presented as complete menu cost',async ctx=>{
    const r=priceFixture();const dish=r.meals[0].dishes[0],missing=structuredClone(dish.ingredients[0]);missing.key='qa-missing';missing.name='Thiếu giá QA';missing.pricing.unitPrice=null;missing.pricing.eligibility='MISSING';missing.priceSource=null;
    const unknown={status:'UNKNOWN',basis:r.costBasis,lower:null,upper:null,knownLower:null,knownUpper:null,perPersonLower:null,perPersonUpper:null,missingIngredientCount:1};missing.pricing.cost=structuredClone(unknown);dish.ingredients.push(missing);
    const partial={...unknown,status:'PARTIAL',knownLower:2000,knownUpper:4000};dish.pricing=structuredClone(partial);r.meals[0].pricing=structuredClone(partial);r.pricing.menuCost=structuredClone(partial);r.pricing.budgetAssessment.status='UNVERIFIED_COST';
    for(const s of r.pricing.shoppingScopes){s.cost=structuredClone(partial);s.rows.push({...structuredClone(s.rows[0]),ingredientKey:missing.key,cost:structuredClone(unknown),sourceRefs:[],contributingLines:[{mealNumber:1,recipeKey:dish.recipeKey,lineIndex:1}]});}
    await submitPrice(ctx,r);const text=await ctx.resources.page.locator('.rec-results').innerText();assert.match(text,/Phần đã biết: 2\.000 – 4\.000 đ; chưa phải tổng/);assert.doesNotMatch(text,/Trong ngân sách tham khảo/);
}));
rec04Scenarios.push(rec04Scenario('error-retry','AC10/13 loading and explicit retry after 503',async ctx=>{
    const {page}=ctx.resources;ctx.state.recipe=priceFixture();ctx.state.recipeHttpStatus=503;
    await page.locator('#rec-pricing-mode').selectOption('PRICE_AWARE_V1');await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator('#rec-feedback[role="alert"]').waitFor();assert.equal(ctx.state.recipeQueries.length,1);assert.equal(await page.locator('.rec-results').count(),0);
    ctx.state.recipeHttpStatus=null;await submitPrice(ctx,priceFixture());assert.equal(ctx.state.recipeQueries.length,2);
}));

async function submitRecipe(page) {
    await page.locator('#rec-mealCount').fill('2');
    await page.locator('#rec-people').fill('2');
    await page.locator('[name="allowUnverifiedCost"]').check();
    await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator('[data-action="meal-select"]').first().waitFor();
}
async function handoffMeal(page,index=0) {
    await page.locator('[data-action="meal-select"]').nth(index).click();
    await page.locator('[data-action="meal-find-stores"]').click();
    await page.locator('[data-meal-shopping-slot]').waitFor();
}
async function changeTokenInOtherTab(page,context,action) {
    await page.evaluate(()=>{window.__qaStorageReceived=false;window.addEventListener('storage',e=>{
        if(e.key==='foodai-token'||e.key===null)window.__qaStorageReceived=true;
    },{once:true});});
    const other=await context.newPage();
    try {
        await other.goto(origin+'/tests/fixtures/blank.png');
        await other.evaluate(action=>{
            if(action==='remove')localStorage.removeItem('foodai-token');
            else if(action==='clear')localStorage.clear();
            else localStorage.setItem('foodai-token','QA-replacement-session-only');
        },action);
        await page.waitForFunction(()=>window.__qaStorageReceived===true);
    } finally { await other.close(); }
}

for(const status of ['RECOMMENDED','UNVERIFIED_COST','NO_ELIGIBLE_RECIPES','INSUFFICIENT_COST_DATA','INSUFFICIENT_DISTINCT_RECIPES','NO_FEASIBLE_MENU','SEARCH_LIMIT_REACHED']) {
    scenarios.push(scenario('rec02-status-'+status.toLowerCase().replaceAll('_','-'),'REC-02 AC3-7 business status '+status,'idle',async ctx=>{
        const {page}=ctx.resources,f=ctx.state;
        f.recipe.status=status;f.recipe.budgetStatus=status==='RECOMMENDED'?'WITHIN_ESTIMATED_BUDGET':'NOT_ASSESSED';
        if(!['RECOMMENDED','UNVERIFIED_COST'].includes(status))f.recipe.meals=[];
        await page.evaluate(()=>navigate('recommendations'));
        await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('#rec-result-status').waitFor();
        assert.equal(await page.locator('.rec-dish').count(),f.recipe.meals.reduce((n,m)=>n+m.dishes.length,0));
        const text=await page.locator('.rec-results').innerText();
        assert.equal(text.includes('Trong ngân sách ước tính theo backend'),status==='RECOMMENDED');
        assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
        if(f.recipe.meals.length){assert.match(text,/Chưa có dữ liệu dinh dưỡng/);await page.locator('.rec-dish summary').first().click();assert.match(await page.locator('.rec-results').innerText(),/100 G/);}
    }));
}
for(const error of ['400','401','503','network','malformed']) {
    scenarios.push(scenario('rec02-error-'+error,'REC-02 AC8 '+error+' error is recoverable without internal details','idle',async ctx=>{
        const {page}=ctx.resources,f=ctx.state;
        if(/^\d+$/.test(error))f.recipeHttpStatus=Number(error);else f.recipeMode=error;
        await page.evaluate(()=>navigate('recommendations'));
        await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('#rec-feedback[role="alert"]').waitFor();
        assert.doesNotMatch(await page.locator('#rec-feedback').innerText(),/QA_INTERNAL/);
        assert.equal(await page.locator('#recommendation-form fieldset').isDisabled(),false);
        f.recipeHttpStatus=null;f.recipeMode='success';await submitRecipe(page);
        assert.equal(f.recipeQueries.length,2);
    }));
}
scenarios.push(scenario('rec02-form','REC-02 AC1 AC9 budget/exclusions/body/responsive keyboard and provenance','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    for(const width of [1280,768,390,320]){
        await page.setViewportSize({width,height:960});assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
        await page.screenshot({path:path.join(evidence||out,`rec02-${width}.png`),fullPage:true});
    }
    const old=f.recipeQueries.length;await page.locator('#rec-budgetVnd').fill('0');await page.locator('#recommendation-form button').click();assert.equal(f.recipeQueries.length,old);
    await page.locator('#rec-budgetVnd').fill('100000.25');await page.locator('#rec-region').fill(' QA ');await page.locator('#rec-foods').fill('1,2,1');await page.locator('#rec-ingredients').fill('rice,rice');
    await submitRecipe(page);const body=f.recipeQueries.at(-1);
    assert.equal(body.budgetVnd,100000.25);assert.equal(body.region,'QA');assert.deepEqual(body.excludedFoodIds,[1,2]);assert.deepEqual(body.excludedIngredientKeys,['rice']);
    await page.locator('.rec-dish summary').first().focus();await page.keyboard.press('Enter');
    assert.equal(await page.locator('.rec-dish details').first().getAttribute('open'),'');
    assert.equal(await page.locator('.rec-results img,.rec-results a[href^="javascript:"]').count(),0);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
}));

for(const action of ['replace','remove','clear'])for(const pending of [false,true]) {
    scenarios.push(scenario('us01-h1-'+action+'-'+(pending?'pending':'results'),
        'US01-H1 AC13 AC14 real cross-tab '+action+' cleans '+(pending?'pending requests':'visible results')+' without forced render','recipe',async ctx=>{
        const {page,context}=ctx.resources,f=ctx.state;
        await handoffMeal(page);await locate(page);await consent(page);await search(page);
        await page.locator('[data-action="nearby-place"]').click();
        assert.equal(await page.locator('.nearby-place.is-selected').count(),1);
        if(pending){f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="loading"]').waitFor();}
        const gps=await page.evaluate(()=>window.__qaGPSCalls),queries=f.queries.length,tiles=f.tileCount;
        await changeTokenInOtherTab(page,context,action);
        assert.equal(await page.evaluate(()=>state.authenticated),false);
        assert.equal(await page.evaluate(()=>state.user),null);
        assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal),null);
        assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position),null);
        assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),false);
        assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),null);
        assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().places.length),0);
        assert.equal(await page.locator('#nearby-map,.nearby-place,[data-meal-shopping-slot]').count(),0);
        if(pending){f.responseMode='success';f.releaseResponse();}
        await page.waitForFunction(()=>window.FoodAINearby.getSnapshot().status==='idle');
        // Explicitly establish a fresh synthetic QA session, not a real login or auto-consent.
        await page.evaluate(()=>{localStorage.setItem('foodai-token','places-QA-only');state.authenticated=true;navigate('nearby');});
        assert.equal(await page.locator('#nearby-search').count(),0);
        assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(),true);
        assert.equal(await page.locator('#nearby-consent').isChecked(),false);
        assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/Chưa chọn bữa/);
        assert.equal(await page.evaluate(()=>window.__qaGPSCalls),gps);
        assert.equal(f.queries.length,queries);assert.equal(f.tileCount,tiles);
        await locate(page);await consent(page);await search(page);
        assert.equal(f.queries.length,queries+1);
        const u=new URL(await page.locator('.nearby-place a').first().getAttribute('href'));
        assert.deepEqual([...u.searchParams.keys()].sort(),['api','destination','travelmode']);
    }));
}

scenarios.push(scenario('us01-b1','US01 AC01-04 AC12 select exact duplicate-labelled meal and handoff without GPS/provider calls','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    await page.locator('[data-action="meal-select"]').nth(0).click();
    assert.equal(await page.locator('.rec-results details[open]').count()>0,true);
    await page.locator('#rec-people').fill('20'); // Not submitted; response quantities must win.
    await handoffMeal(page,1);
    const panel=await page.locator('[data-meal-shopping-slot]').innerText();
    assert.match(panel,/275 G/);assert.doesNotMatch(panel,/100 G|150 G|5500 G/);
    assert.equal(await page.locator('[data-meal-shopping-slot] article').count(),1);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);
    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().mode),'grocery');
    assert.equal(await page.locator('#nearby-consent').isChecked(),false);
}));
scenarios.push(scenario('us01-b2','US01 AC03 AC06 AC15 exact per-dish ingredients and honest provenance/unknown costs','recipe',async ctx=>{
    const {page}=ctx.resources;await handoffMeal(page);
    const panel=page.locator('[data-meal-shopping-slot]');const text=await panel.innerText();
    assert.equal(await panel.locator('article').count(),2);assert.match(text,/100 G/);assert.match(text,/150 G/);
    assert.doesNotMatch(text,/999[.,]?999|0 kcal|0 đ/);assert.match(text,/Chưa có dữ liệu dinh dưỡng/);assert.match(text,/Chưa có dữ liệu giá/);
    assert.match(text,/Chưa xác minh cửa hàng/);assert.equal(await panel.locator('img,script,a[href^="javascript:"]').count(),0);
    await panel.locator('summary').last().click();assert.match(await panel.innerText(),/draft; not kitchen-tested/);
}));
scenarios.push(scenario('us01-b3','US01 AC04-05 AC14 reload clears selection and malformed recommendation never creates ingredients','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await page.reload();
    await page.locator('[data-meal-shopping-slot]').waitFor();assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/Chưa chọn bữa/);
    f.recipeMode='malformed';await page.evaluate(()=>navigate('recommendations'));
    await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('#rec-feedback[role="alert"]').waitFor();
    assert.equal(await page.locator('[data-action="meal-select"]').count(),0);
    await page.evaluate(()=>navigate('nearby'));assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/Chưa chọn bữa/);
    await locate(page);await consent(page);await search(page);assert.equal(await page.locator('.nearby-place').count(),1);
}));
scenarios.push(scenario('us01-b4','US01 AC07 AC08 AC12 consent/category/radius explicit search with exact existing POST body','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await locate(page);
    assert.equal(f.tileCount,0);assert.equal(f.queries.length,0);await consent(page);
    await page.locator('#nearby-category').selectOption('market');await page.locator('#nearby-radius').selectOption('3000');
    assert.equal(f.queries.length,0);await search(page);assert.equal(f.queries.length,1);
    assert.deepEqual(Object.keys(f.queries[0]).sort(),['category','consent','latitude','longitude','mode','radiusMeters']);
    assert.equal(f.queries[0].mode,'grocery');assert.equal(f.queries[0].category,'market');assert.equal(f.queries[0].radiusMeters,3000);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),1);
}));
for(const [id,responseMode,status] of [['empty','empty',null],['503','error',503],['429','error',429],['network','network',null],['malformed','success',null]]) {
    scenarios.push(scenario('us01-b5-'+id,'US01 AC08-09 AC16 '+id+' preserves ingredients and explicit retry','recipe',async ctx=>{
        const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await locate(page);await consent(page);
        f.responseMode=responseMode;if(status)f.errorStatus=status;
        if(id==='malformed')f.activePlaces=[{...f.poi,latitude:null}];
        await page.locator('[data-action="nearby-search"]').click();
        await page.locator(`[data-places-status="${id==='empty'?'empty':'error'}"]`).waitFor();
        assert.equal(await page.locator('.nearby-place').count(),0);assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/100 G/);
        assert.equal(f.queries.length,1);f.responseMode='success';f.activePlaces=[f.poi];await search(page);assert.equal(f.queries.length,2);
    }));
}
scenarios.push(scenario('us01-b5-tile','US01 AC09 failed tiles retain ingredients and valid POI list','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await locate(page);f.tileMode='error';await consent(page);await search(page);
    await page.waitForFunction(()=>document.getElementById('nearby-tile-status').textContent.includes('Chưa tải được'));
    assert.equal(await page.locator('.nearby-place').count(),1);assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/100 G/);
}));
scenarios.push(scenario('us01-b6','US01 AC10-11 selection sync and destination-only directions reuse real Leaflet','recipe',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;await handoffMeal(page);await page.evaluate(instrumentMap);await locate(page);await consent(page);await search(page);
    const count=f.queries.length;await page.locator('[data-action="nearby-place"]').focus();await page.keyboard.press('Enter');
    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),f.poi.id);
    await page.locator('.leaflet-marker-icon').click();assert.equal(await page.locator('.nearby-place.is-selected').count(),1);
    const link=page.locator('.nearby-place a').first();const url=new URL(await link.getAttribute('href'));
    assert.deepEqual([...url.searchParams.keys()].sort(),['api','destination','travelmode']);assert.equal(url.hostname,'www.google.com');
    const popupPromise=context.waitForEvent('page');await link.click();const popup=await popupPromise;await popup.close();
    assert.equal(f.queries.length,count);assert.equal(await page.evaluate(()=>window.__mapStats.created),1);
}));
scenarios.push(scenario('us01-b7','US01 AC17-18 desktop/mobile ingredients and map instance/viewport/focus retained','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await page.evaluate(instrumentMap);await locate(page);await consent(page);await search(page);
    await page.locator('[data-action="nearby-place"]').click();
    await page.evaluate(()=>{window.__qaNode=document.getElementById('nearby-map');window.__qaCamera={center:__qaMap.getCenter(),zoom:__qaMap.getZoom()};});
    for(const width of [1280,390,1280]){
        await page.setViewportSize({width,height:900});
        await page.waitForFunction(()=>{const m=__qaMap,c=__qaCamera;return m.getCenter().distanceTo(c.center)<0.05&&m.getZoom()===c.zoom;});
        assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
        assert.equal(await page.evaluate(()=>window.__qaNode===document.getElementById('nearby-map')&&window.__mapStats.created===1),true);
        assert.equal(await page.locator('.nearby-place.is-selected').count(),1);
        assert.match(await page.locator('.leaflet-control-attribution').innerText(),/FOSSGIS/);
        await page.screenshot({path:path.join(evidence||out,`us01-${width}.png`),fullPage:true});
    }
    assert.equal(f.queries.length,1);
}));
for(const action of ['revoke','clear','expiry','logout','token','401','exit']) {
    scenarios.push(scenario('us01-b8-'+action,'US01 AC13-14 AC16 '+action+' cannot revive location/POIs or leak meal across sessions','recipe',async ctx=>{
        const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);
        if(action==='expiry'){await page.clock.install();f.clockInstalled=true;}
        await locate(page);await consent(page);
        f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="loading"]').waitFor();
        if(action==='revoke')await page.locator('#nearby-consent').uncheck();
        if(action==='clear')await page.locator('[data-action="nearby-clear"]').click();
        if(action==='expiry')await page.clock.fastForward(300001);
        if(action==='logout'){
            // Same QA seam as the existing geolocation suite: exercise the actual delegated logout handler.
            await page.evaluate(()=>{const b=document.createElement('button');b.dataset.action='logout';b.id='qa-us01-logout';b.textContent='QA logout';document.querySelector('.nearby-actions').append(b);});
            await page.locator('#qa-us01-logout').click();
        }
        if(action==='token')await changeTokenInOtherTab(page,ctx.resources.context,'replace');
        if(action==='exit')await page.evaluate(()=>navigate('diary'));
        f.responseMode=action==='401'?'error':'success';f.errorStatus=401;f.releaseResponse();
        if(action==='401')await page.locator('#login-form, [data-action="auth-register"]').first().waitFor();
        await page.waitForFunction(()=>window.FoodAINearby.getSnapshot().status==='idle');
        assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().places.length),0);
        assert.equal(await page.locator('#nearby-map .leaflet-pane').count(),0);
        assert.equal(await page.locator('#nearby-map').isVisible(),false);
        assert.equal(!!await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal),['revoke','clear','expiry'].includes(action));
        assert.equal(f.queries.length,1);
    }));
}
scenarios.push(scenario('us01-b9','US01 AC14 AC18 existing restaurant mode hides meal and grocery restores valid context without implicit search','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await locate(page);await consent(page);await search(page);
    await page.locator('[data-action="nearby-mode"][data-mode="restaurant"]').click();
    assert.equal(await page.locator('[data-meal-shopping-slot]').innerText(),'');assert.equal(f.queries.length,1);
    f.activePlaces=[{...f.poi,categories:['catering.restaurant']}];await search(page);assert.equal(f.queries.at(-1).mode,'restaurant');
    await page.locator('[data-action="nearby-mode"][data-mode="grocery"]').click();assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/100 G/);assert.equal(f.queries.length,2);
}));
scenarios.push(scenario('us01-b8-recipe-race','US01 AC04 AC14 new recommendation clears selection and late result after exit cannot revive it','recipe',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await handoffMeal(page);await page.evaluate(()=>navigate('recommendations'));
    f.recipeMode='pending';await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator('#recommendation-form[aria-busy="true"]').waitFor();
    assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal),null);
    await page.evaluate(()=>navigate('diary'));f.recipeMode='success';f.releaseRecipe();
    await page.evaluate(()=>navigate('nearby'));assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/Chưa chọn bữa/);
    assert.equal(f.queries.length,0);
}));

// BASELINE_GROUP s01
scenarios.push(scenario('s01','no Places/tile request before location and explicit consent','idle',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.goto(origin + '/#nearby'); await page.locator('[data-location-status="idle"]').waitFor();
            assert.equal(await page.locator('#nearby-consent').isDisabled(), true);
            assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(), true);
            await page.locator('[data-action="nearby-locate"]').click(); await page.locator('[data-location-status="success"]').waitFor();
            assert.equal(queries.length, 0); assert.equal(f.tileCount, 0); assert.equal(await page.locator('.leaflet-container').count(), 0);
}));

// BASELINE_GROUP s02
scenarios.push(scenario('s02','consent mounts real Leaflet with attribution, search still explicit','located',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.evaluate(() => {
                const stats=window.__mapStats={created:0,removed:0,fit:0,invalidate:0};
                const original=L.map;
                L.map=function(...args) {
                    const map=original.apply(this,args);window.__qaMap=map;stats.created++;
                    for(const [method,key] of [['remove','removed'],['fitBounds','fit'],['invalidateSize','invalidate']]) {
                        const fn=map[method];map[method]=function(...args){stats[key]++;return fn.apply(this,args);};
                    }
                    return map;
                };
            });
            await page.locator('#nearby-consent').check(); await page.locator('.leaflet-container').waitFor();
            assert.equal(queries.length, 0);
            assert.match(await page.locator('.leaflet-control-attribution').innerText(), /OpenStreetMap.*FOSSGIS/);
            assert.ok(await page.locator('a[href="https://www.geoapify.com/"]').count());
}));

// BASELINE_GROUP s03
scenarios.push(scenario('s03','category/radius search renders loading, result, distance and marker','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.locator('#nearby-category').selectOption('supermarket'); await page.locator('#nearby-radius').selectOption('3000');
            assert.equal(queries.length, 0); f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();
            await page.locator('[data-places-status="loading"]').waitFor(); f.responseMode='success';f.releaseResponse();await page.locator('[data-places-status="success"]').waitFor();
            assert.equal(queries[0].category, 'supermarket'); assert.equal(queries[0].radiusMeters, 3000);
            assert.match(await page.locator('.nearby-place').innerText(), /QA ONLY grocery/);
            assert.match(await page.locator('.nearby-place').innerText(), /156 m/);
            assert.equal(await page.locator('.leaflet-marker-icon').count(), 1);
            await page.locator('[data-action="nearby-place"]').click(); await page.locator('.leaflet-popup-content').waitFor();
            assert.equal(await page.locator('.leaflet-popup-content strong').innerText(), poi.name);
            assert.match(await page.locator('.leaflet-popup-content').innerText(), /Siêu thị.*QA fixture address/);
            await page.screenshot({ path: path.join(out, '01-results-map-desktop.png'), fullPage: true });
}));

// BASELINE_GROUP s04
scenarios.push(scenario('s04','marker click selects list, directions open safe Google URL in a new tab','results',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.locator('.leaflet-marker-icon').click(); assert.equal(await page.locator('.nearby-place.is-selected').count(), 1);
            const link = page.locator('.nearby-place a'); assert.equal(await link.getAttribute('target'), '_blank');
            assert.match(await link.getAttribute('rel'), /noopener/);
            const popupWait = context.waitForEvent('page'); await link.click(); const popup = await popupWait; await popup.waitForLoadState();
            const url = new URL(popup.url()); assert.equal(url.origin, 'https://www.google.com'); assert.equal(url.searchParams.get('api'), '1');
            assert.equal(url.searchParams.has('origin'), false); await popup.close();
}));

// BASELINE_GROUP s05
scenarios.push(scenario('s05','restaurant mode/filter needs another explicit search; empty is honest','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            const before = queries.length; await page.locator('[data-mode="restaurant"]').click();
            await page.locator('#nearby-category').selectOption('cafe'); assert.equal(queries.length, before);
            f.responseMode = 'empty'; await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="empty"]').waitFor();
            assert.equal(queries.at(-1).mode, 'restaurant'); assert.equal(queries.at(-1).category, 'cafe');
            assert.equal(await page.locator('.nearby-place').count(), 0); assert.equal(await page.locator('.leaflet-marker-icon').count(), 0);
}));

// BASELINE_GROUP s06
scenarios.push(scenario('s06','missing-key/upstream error is displayed without fabricated places','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            f.responseMode = 'error'; await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="error"]').waitFor();
            assert.match(await page.locator('[data-places-status="error"]').innerText(), /GEOAPIFY_API_KEY/);
            assert.equal(await page.locator('.nearby-place').count(), 0);
}));

// BASELINE_GROUP s07
scenarios.push(scenario('s07','provider text is escaped in list and Leaflet popup','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            const original = poi.name; poi.name = '<img src=x onerror="window.__poiInjected=true">'; f.responseMode = 'success';
            try {
                await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="success"]').waitFor();
                assert.equal(await page.locator('.nearby-place h3').innerText(), poi.name);
                assert.equal(await page.locator('.nearby-place h3 img').count(), 0);
                await page.locator('[data-action="nearby-place"]').click();
                assert.equal(await page.locator('.leaflet-popup-content strong').innerText(), poi.name);
                assert.equal(await page.evaluate(() => !!window.__poiInjected), false);
            } finally { poi.name = original; }
}));

// BASELINE_GROUP s08
scenarios.push(scenario('s08','tile failures are visible, retain POIs and recover on a new map load','results',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.locator('[data-tile-status="ready"]').waitFor();
            const before = queries.length;
            f.tileMode = 'error';
            await page.evaluate(() => { window.FoodAINearbyMap.destroy(); window.FoodAINearbyMap.mount(); });
            await page.locator('[data-tile-status="error"]').waitFor();
            assert.equal(await page.locator('.nearby-place').count(), 1);
            assert.equal(queries.length, before);
            f.tileMode = 'success';
            await page.evaluate(() => { window.FoodAINearbyMap.destroy(); window.FoodAINearbyMap.mount(); });
            await page.locator('[data-tile-status="ready"]').waitFor();
            assert.equal(queries.length, before);
}));

// BASELINE_GROUP s09
scenarios.push(scenario('s09','B1 AC1 AC2 desktop mobile tablet layout, touch targets and independent list scrolling','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            f.responseMode='success';f.activePlaces=Array.from({length:12},(_,i)=>({...poi,id:'layout-'+i,name:'QA layout '+i,longitude:106.001+i*0.0001}));
            await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="success"]').waitFor();
            for(const width of [1280,1440,768,390,320]) {
                await page.setViewportSize({width,height:960});
                const list=await page.locator('.nearby-list-panel').boundingBox(),map=await page.locator('#nearby-map').boundingBox();
                assert.ok(map.width>0&&map.height>=300,'map remains usable at '+width);
                if(width>=1100) {
                    assert.ok(list.x+list.width<=map.x,'desktop list is left of map');assert.ok(map.height>=480);
                    assert.equal(await page.locator('.nearby-results').evaluate(e=>{e.scrollTop=150;return e.scrollTop>0;}),true);
                } else assert.ok(list.y+list.height<=map.y,'mobile/tablet list precedes map');
                assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true,'no overflow at '+width);
                const link=page.locator('.nearby-place a').first();await link.scrollIntoViewIfNeeded();
                const target=await link.boundingBox();assert.ok(target.height>=44,'touch link >=44px');
                if(width<900) {
                    const nav=await page.locator('.mobile-nav').boundingBox();
                    assert.ok(!nav||target.y+target.height<=nav.y||target.y>=nav.y+nav.height,'directions not covered by navigation: '+JSON.stringify({width,target,nav}));
                }
                await page.screenshot({path:path.join(evidence||out,`after-${width}.png`),fullPage:true});
            }
}));

// BASELINE_GROUP s10
scenarios.push(scenario('s10','B2 AC4 AC5 card body button keyboard and marker select each other without new requests','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.setViewportSize({width:1280,height:960});
            f.activePlaces=Array.from({length:3},(_,i)=>({...poi,id:'selection-'+i,name:'QA selection '+i,longitude:106.001+i*0.001}));
            await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="success"]').waitFor();
            const before=queries.length;await page.locator('.nearby-place h3').first().click();
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),'selection-0');
            assert.equal(await page.locator('.nearby-marker-selected').count(),1);
            await page.locator('[data-action="nearby-place"]').nth(1).focus();await page.keyboard.press('Enter');
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),'selection-1');
            await page.evaluate(()=>window.__qaMap.closePopup());await page.locator('.leaflet-marker-icon').nth(2).click();
            assert.equal(await page.locator('.nearby-place.is-selected').getAttribute('data-place-id'),'selection-2');
            assert.equal(await page.locator('.leaflet-popup-content strong').innerText(),'QA selection 2');
            assert.equal(await page.locator('.nearby-place').count(),3);assert.equal(queries.length,before);
}));

// BASELINE_GROUP s11
scenarios.push(scenario('s11','B3 AC6 renders and resize retain map viewport and unique markers, new results fit once','three',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            const before=await page.evaluate(()=>{
                window.__qaMap.setZoom(14,{animate:false});window.__qaMap.panBy([30,10],{animate:false});
                window.__qaCamera={center:window.__qaMap.getCenter(),zoom:window.__qaMap.getZoom()};
                window.__qaNode=document.getElementById('nearby-map');return {...window.__mapStats};
            });
            await page.evaluate(()=>{render();render();window.FoodAINearbyMap.mount();});
            assert.equal(await page.evaluate(()=>document.getElementById('nearby-map')===window.__qaNode),true);
            assert.equal(await page.evaluate(()=>window.__qaMap.getCenter().equals(window.__qaCamera.center)&&window.__qaMap.getZoom()===window.__qaCamera.zoom),true,'unchanged render keeps center/zoom');
            const after=await page.evaluate(()=>({...window.__mapStats}));assert.equal(after.created,before.created);assert.equal(after.removed,before.removed);assert.equal(after.fit,before.fit);
            await page.setViewportSize({width:1440,height:900});
            await page.waitForFunction(n=>window.__mapStats.invalidate>n,after.invalidate);
            const retained=await page.evaluate(()=>({centerUnchanged:window.__qaMap.getCenter().equals(window.__qaCamera.center),zoomUnchanged:window.__qaMap.getZoom()===window.__qaCamera.zoom,stats:{...window.__mapStats}}));
            console.log('RESIZE_DIAGNOSTIC '+JSON.stringify(retained));
            assert.equal(retained.centerUnchanged&&retained.zoomUnchanged,true,'container resize keeps center/zoom');
            assert.equal(await page.locator('.leaflet-marker-icon').count(),3);
}));

// BASELINE_GROUP s12
scenarios.push(scenario('s12','BUGFIX AC6 desktop-mobile-desktop retains center zoom selected card marker and instance','three',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            const baseline=await page.evaluate(()=>({selected:window.FoodAINearby.getSnapshot().selectedId,stats:{...window.__mapStats}}));
            for(const width of [390,1280]) {
                const invalidations=await page.evaluate(()=>window.__mapStats.invalidate);
                await page.setViewportSize({width,height:961});
                await page.waitForFunction(n=>window.__mapStats.invalidate>n,invalidations);
                const check=await page.evaluate(()=>({center:window.__qaMap.getCenter().equals(window.__qaCamera.center),zoom:window.__qaMap.getZoom()===window.__qaCamera.zoom,node:document.getElementById('nearby-map')===window.__qaNode,selected:window.FoodAINearby.getSnapshot().selectedId,stats:{...window.__mapStats}}));
                assert.equal(check.center,true,'center retained at '+width);assert.equal(check.zoom,true);assert.equal(check.node,true);
                assert.equal(check.selected,baseline.selected);assert.equal(check.stats.created,baseline.stats.created);assert.equal(check.stats.removed,baseline.stats.removed);assert.equal(check.stats.fit,baseline.stats.fit);
                assert.equal(await page.locator('.nearby-place.is-selected').getAttribute('data-place-id'),baseline.selected);
                assert.equal(await page.locator('.nearby-marker-selected').count(),1);assert.equal(await page.locator('.leaflet-marker-icon').count(),3);
            }
}));

// BASELINE_GROUP s13
scenarios.push(scenario('s13','B3b AC6 replacing results removes old markers and fits the new set once','three',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            f.activePlaces=[{...poi,id:'replacement',name:'QA replacement'}];const fit=await page.evaluate(()=>window.__mapStats.fit);
            await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="success"]').waitFor();
            assert.equal(await page.locator('.leaflet-marker-icon').count(),1);assert.equal(await page.locator('.nearby-place').count(),1);
            assert.equal(await page.evaluate(()=>window.__mapStats.fit),fit+1);
}));

// BASELINE_GROUP s14
scenarios.push(scenario('s14','B4 AC7 AC8 directions tab has only validated destination and walking, invalid input has no link','results',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            const link=page.locator('.nearby-place a').first();assert.match(await link.getAttribute('rel'),/noreferrer/);
            const before=await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId);
            const popupWait=context.waitForEvent('page');await link.click();const popup=await popupWait;await popup.waitForLoadState();
            const u=new URL(popup.url());assert.equal(u.origin,'https://www.google.com');assert.equal(u.pathname,'/maps/dir/');
            assert.equal(u.searchParams.get('destination'),`${poi.latitude},${poi.longitude}`);assert.equal(u.searchParams.get('travelmode'),'walking');
            assert.deepEqual([...u.searchParams.keys()].sort(),['api','destination','travelmode']);await popup.close();
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),before);
            assert.equal(await page.evaluate(()=>{
                const div=document.createElement('div');div.innerHTML=nearbyPlaceCard({id:'invalid',name:'QA invalid',latitude:null,longitude:0,categories:[]},null);return div.querySelector('a')===null;
            }),true);
}));

// BASELINE_GROUP s15
scenarios.push(scenario('s15','B4b AC7 coordinate boundaries reject invalid values without coercion','idle',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            assert.equal(await page.evaluate(()=>{
                for(const latitude of [-90,0,90])for(const longitude of [-180,0,180]) {
                    const url=new URL(placeDirectionsUrl({latitude,longitude}));
                    if(url.searchParams.get('destination')!==`${latitude},${longitude}`||url.searchParams.get('travelmode')!=='walking')return false;
                }
                return [{latitude:-90.001,longitude:0},{latitude:90.001,longitude:0},{latitude:0,longitude:-180.001},{latitude:0,longitude:180.001},
                    {latitude:'0',longitude:0},{latitude:null,longitude:0},{latitude:NaN,longitude:0},{latitude:0,longitude:Infinity}].every(p=>placeDirectionsUrl(p)===null);
            }),true);
}));

// BASELINE_GROUP s16
scenarios.push(scenario('s16','B6 AC11 API errors empty malformed payload and retry never invent places','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            for(const status of [400,429,503]) {
                f.responseMode='error';f.errorStatus=status;await page.locator('[data-action="nearby-search"]').click();
                await page.locator('[data-places-status="error"]').waitFor();assert.equal(await page.locator('.nearby-place').count(),0);
                assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(),false);
            }
            f.responseMode='network';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="error"]').waitFor();
            f.responseMode='success';f.activePlaces=[{...poi,latitude:91}];await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="error"]').waitFor();
            assert.equal(await page.locator('.nearby-place').count(),0);
            f.activePlaces=[poi];await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="success"]').waitFor();
}));

// BASELINE_GROUP s17
scenarios.push(scenario('s17','B5 AC10 revoked consent discards an in-flight response, no persistence','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="loading"]').waitFor();
            await page.locator('#nearby-consent').uncheck();f.responseMode='success';f.releaseResponse();
            await page.waitForFunction(()=>window.FoodAINearby.getSnapshot().status==='idle');
            assert.equal(await page.locator('.nearby-place').count(),0);
            assert.equal(await page.locator('#nearby-map').isVisible(),false);
            assert.equal(await page.locator('#nearby-map .leaflet-pane').count(),0);
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),null);
            const stored=await page.evaluate(()=>JSON.stringify({...localStorage}));assert.doesNotMatch(stored,/latitude|longitude|selection-|QA replacement/);
            await page.locator('#nearby-consent').check();
}));

// BASELINE_GROUP s18
scenarios.push(scenario('s18','mobile results remain usable; revoking consent removes map/results','ready',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            f.responseMode = 'success'; await page.setViewportSize({ width: 390, height: 844 });
            await page.locator('[data-action="nearby-search"]').click(); await page.locator('[data-places-status="success"]').waitFor();
            assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
            await page.screenshot({ path: path.join(out, '02-results-map-mobile.png'), fullPage: true });
            await page.locator('#nearby-consent').uncheck(); assert.equal(await page.locator('#nearby-map').isVisible(), false);
            assert.equal(await page.locator('#nearby-map .leaflet-pane').count(), 0);
            assert.equal(await page.locator('.nearby-place').count(), 0); assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(), true);
            await page.evaluate(() => navigate('recognition-upload'));
            assert.equal(await page.evaluate(() => window.FoodAILocation.getSnapshot().position), null);
}));

// BASELINE_GROUP s19
scenarios.push(scenario('s19','B5 AC10 location expiry tears down map results consent and selection','idle',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.clock.install();f.clockInstalled=true;
            await page.evaluate(()=>navigate('nearby'));await page.locator('[data-action="nearby-locate"]').click();await page.locator('[data-location-status="success"]').waitFor();
            await page.locator('#nearby-consent').check();f.responseMode='success';
            await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="success"]').waitFor();
            await page.clock.fastForward(300001);
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().error),'EXPIRED');
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),false);
            assert.equal(await page.locator('.nearby-place').count(),0);assert.equal(await page.locator('#nearby-map').isVisible(),false);
            await page.clock.resume();
}));

// BASELINE_GROUP s20
scenarios.push(scenario('s20','B6 AC11 HTTP 401 clears authentication location results and map','idle',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.locator('[data-action="nearby-locate"]').click();await page.locator('[data-location-status="success"]').waitFor();await page.locator('#nearby-consent').check();
            f.responseMode='error';f.errorStatus=401;await page.locator('[data-action="nearby-search"]').click();
            await page.waitForFunction(()=>state.view==='auth-login'&&!state.authenticated);
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position===null),true);
            assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().places.length),0);
            assert.equal(await page.locator('#nearby-map').count(),0);
}));

// BASELINE_GROUP s21
scenarios.push(scenario('s21','B6 AC12 existing dashboard diary recognition recommendations routes render after Nearby','results',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            await page.evaluate(()=>{localStorage.setItem('foodai-token','places-QA-only');state.authenticated=true;});
            for(const view of ['dashboard','diary','recognition-upload','recommendations']) {
                await page.evaluate(v=>navigate(v),view);
                assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position===null),true);
                assert.ok((await page.locator('#app').innerText()).length>0);
            }
            await page.locator('#recommendation-form').waitFor();
}));

// BASELINE_GROUP s22
scenarios.push(scenario('s22','no uncaught page exceptions or key stored in browser','results',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;const {poi,queries,errors}=f;

            assert.deepEqual(errors, []);
            const storage = await page.evaluate(() => JSON.stringify({ ...localStorage }));
            assert.ok(!storage.includes('GEOAPIFY_API_KEY') && !storage.includes('latitude') && !storage.includes('longitude'));
}));

// MAP-07-US02: isolated offline scenarios reuse the existing server, fixtures and cleanup.
// No live opt-in, database, provider dispatch or external navigation is allowed here.
const us02Scenarios=[];
function us02Scenario(id,name,exercise) {
    const row=scenario('us02-'+id,name,'idle',exercise);
    row.defaults.us02=true;
    row.defaults.activePlaces=[{...fixturePoi,name:'QA ONLY restaurant',categories:['catering.restaurant']}];
    row.setup=async ctx=>{
        await ctx.resources.page.goto(origin+'/#recommendations');
        await ctx.resources.page.locator('#recommendation-form').waitFor();
        await ctx.resources.page.evaluate(instrumentMap);
    };
    return row;
}
async function openEatOut(page) {
    await page.locator('[data-action="recommendation-eat-out"]').click();
    await page.locator('[data-action="nearby-mode"][data-mode="restaurant"][aria-pressed="true"]').waitFor();
    assert.equal(await page.locator('[data-meal-shopping-slot]').isHidden(),true);
}
for(const kind of ['absent','empty','error','pending'])us02Scenarios.push(us02Scenario('entry-'+kind,'E01 E03 E04 entry without eligible menu: '+kind,async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    if(kind==='empty'){f.recipe.status='NO_ELIGIBLE_RECIPES';f.recipe.meals=[];}
    if(kind==='error')f.recipeHttpStatus=503;
    if(kind==='pending')f.recipeMode='pending';
    if(kind!=='absent'){
        await page.locator('#recommendation-form button[type="submit"]').click();
        if(kind==='pending')await page.waitForFunction(()=>recommendationState.loading===true);
        else await page.locator(kind==='error'?'#rec-feedback[role="alert"]':'#rec-result-status').waitFor();
    }
    const recipes=f.recipeQueries.length;
    await openEatOut(page);
    if(kind==='pending'){
        await page.waitForFunction(()=>recommendationState.controller===null);
        assert.ok(f.releaseRecipe);f.recipeMode='success';f.releaseRecipe();
        await page.waitForFunction(()=>recommendationState.loading===false);
        assert.equal(await page.evaluate(()=>recommendationState.result),null);
    }
    assert.equal(f.recipeQueries.length,recipes);assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
    assert.equal(await page.locator('#nearby-consent').isChecked(),false);
    assert.equal(await page.locator('.leaflet-container').count(),0);
}));

us02Scenarios.push(us02Scenario('filters','E02 E04 restaurant categories/radii require explicit consent and search',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await openEatOut(page);
    assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(),true);
    await locate(page);assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);await consent(page);
    const categories=['all','restaurant','cafe','fast_food','all'],radii=[500,1000,1500,3000,5000];
    for(let i=0;i<radii.length;i++){
        await page.locator('#nearby-category').selectOption(categories[i]);await page.locator('#nearby-radius').selectOption(String(radii[i]));
        assert.equal(f.queries.length,i);await search(page);
        assert.deepEqual(f.queries.at(-1),{latitude:point.latitude,longitude:point.longitude,mode:'restaurant',category:categories[i],radiusMeters:radii[i],consent:true});
    }
    assert.equal(await page.locator('#nearby-category option[value="market"]').count(),0);
    assert.equal(await page.evaluate(()=>window.__qaGPSCalls),1);
}));

us02Scenarios.push(us02Scenario('mode-race','E03 E05 selected recipe survives modes; late grocery cannot revive',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);await handoffMeal(page);
    const before=await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot());
    await locate(page);await consent(page);await search(page);
    const node=await page.locator('#nearby-map').elementHandle();
    f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();
    await page.waitForFunction(()=>window.FoodAINearby.getSnapshot().status==='loading');
    await page.locator('[data-mode="restaurant"]').click();
    assert.equal(await page.locator('[data-meal-shopping-slot]').isHidden(),true);
    assert.equal(await page.locator('.nearby-place').count(),0);
    f.responseMode='success';f.releaseResponse();
    await page.waitForFunction(()=>window.FoodAINearby.getSnapshot().status==='idle');
    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().places.length),0);
    assert.equal(await node.evaluate(n=>n===document.getElementById('nearby-map')),true);
    await page.locator('[data-mode="grocery"]').click();
    assert.equal(await page.locator('[data-meal-shopping-slot]').isVisible(),true);
    assert.deepEqual(await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot()),before);
    assert.match(await page.locator('[data-meal-shopping-slot]').innerText(),/100 G/);
    assert.equal(f.queries.length,2);
}));

for(const action of ['replace','remove','logout','revoke','clear','expiry','exit'])us02Scenarios.push(us02Scenario('cleanup-'+action,'E07 restaurant cleanup '+action,async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;
    if(action==='expiry'){await page.clock.install();f.clockInstalled=true;}
    await openEatOut(page);await locate(page);await consent(page);await search(page);
    await page.locator('[data-action="nearby-place"]').click();
    const pending=['replace','remove'].includes(action);
    if(pending){f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="loading"]').waitFor();}
    const calls=f.queries.length;
    if(['replace','remove'].includes(action))await changeTokenInOtherTab(page,context,action);
    if(action==='logout'){
        // Existing QA seam: invoke the real delegated logout handler without navigating away first.
        await page.evaluate(()=>{const b=document.createElement('button');b.dataset.action='logout';b.id='qa-us02-logout';b.textContent='QA logout';document.querySelector('.nearby-actions').append(b);});
        await page.locator('#qa-us02-logout').click();
    }
    if(action==='revoke')await page.locator('#nearby-consent').uncheck();
    if(action==='clear')await page.locator('[data-action="nearby-clear"]').click();
    if(action==='expiry')await page.clock.fastForward(300001);
    if(action==='exit')await page.evaluate(()=>navigate('recommendations'));
    if(pending){f.responseMode='success';f.releaseResponse();}
    await page.waitForFunction(()=>!window.FoodAINearby.getSnapshot().consent && window.FoodAINearby.getSnapshot().places.length===0);
    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().selectedId),null);
    // Leaflet retains the container CSS class after remove(); assert disposed layers/ownership instead.
    assert.equal(await page.locator('#nearby-map .leaflet-pane').count(),0);
    assert.equal(await page.locator('#nearby-map').isVisible(),false);
    assert.equal(await page.evaluate(()=>window.__mapStats.created===window.__mapStats.removed),true);
    if(action!=='revoke')assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position),null);
    assert.equal(f.queries.length,calls);
    if(['replace','remove','logout'].includes(action)){
        assert.equal(await page.evaluate(()=>state.authenticated),false);
        assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal),null);
        await page.evaluate(()=>{localStorage.setItem('foodai-token','places-QA-only');state.authenticated=true;navigate('nearby');});
        assert.equal(await page.locator('#nearby-consent').isChecked(),false);
        assert.equal(await page.locator('[data-action="nearby-search"]').isDisabled(),true);
    }
}));

for(const fault of ['empty','401','429','503','network','malformed','timeout'])us02Scenarios.push(us02Scenario('error-'+fault,'E08 honest restaurant failure and explicit retry '+fault,async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await openEatOut(page);await locate(page);await consent(page);
    if(fault==='timeout'){await page.clock.install();f.clockInstalled=true;f.responseMode='pending';}
    else if(/^\d+$/.test(fault)){f.responseMode='error';f.errorStatus=Number(fault);}
    else f.responseMode=fault;
    await page.locator('[data-action="nearby-search"]').click();
    if(fault==='timeout'){
        await page.locator('[data-places-status="loading"]').waitFor();await page.clock.fastForward(9001);
    }
    if(fault==='401'){
        await page.locator('#login-form, [data-action="auth-register"]').first().waitFor();
        assert.equal(await page.evaluate(()=>state.authenticated),false);
        assert.equal(await page.evaluate(()=>getToken()),null);
        assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),false);
        assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position),null);
        assert.equal(f.queries.length,1);
        return; // No unauthenticated retry: this branch verifies the required login transition.
    }
    await page.locator('[data-places-status="'+(fault==='empty'?'empty':'error')+'"]').waitFor();
    assert.equal(await page.locator('.nearby-place,.leaflet-marker-icon').count(),0);
    assert.equal(f.queries.length,1);
    if(fault==='timeout'){f.responseMode='success';f.releaseResponse();await page.clock.resume();f.clockInstalled=false;}
    f.responseMode='success';await search(page);assert.equal(f.queries.length,2);
}));

for(const width of [320,390,768,1280])us02Scenarios.push(us02Scenario('viewport-'+width,'E05 E06 E09 list/map/directions responsive '+width,async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;
    await page.setViewportSize({width,height:960});await page.evaluate(()=>document.fonts.ready);
    const button=page.locator('[data-action="recommendation-eat-out"]');
    await button.scrollIntoViewIfNeeded();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.ok(await button.evaluate(el=>{const r=el.getBoundingClientRect(),hit=document.elementFromPoint(r.x+r.width/2,r.y+r.height/2);return !!hit&&(hit===el||el.contains(hit));}),'EAT_OUT_OCCLUDED');
    await page.screenshot({path:path.join(evidence||out,`us02-recommendations-${width}.png`),fullPage:true});
    await button.focus();await page.keyboard.press('Enter');
    await page.locator('[data-mode="restaurant"][aria-pressed="true"]').waitFor();
    await locate(page);await consent(page);
    f.activePlaces=[{...f.activePlaces[0],name:'QA <img src=x onerror="window.__us02Injected=true">'},
        {...f.activePlaces[0],id:'qa-restaurant-2',name:'QA quán ăn thứ hai',longitude:106.002}];
    await search(page);
    assert.equal(await page.locator('.nearby-place img').count(),0);
    assert.equal(await page.evaluate(()=>window.__us02Injected===true),false);
    await page.locator('[data-action="nearby-place"]').nth(1).click();
    assert.equal(await page.locator('.nearby-place.is-selected').getAttribute('data-place-id'),'qa-restaurant-2');
    await page.locator('.leaflet-marker-icon').first().click();
    assert.equal(await page.locator('.nearby-place.is-selected').getAttribute('data-place-id'),fixturePoi.id);
    assert.match(await page.locator('.leaflet-control-attribution').innerText(),/OpenStreetMap|FOSSGIS/);
    const directions=page.locator('.nearby-place').first().getByRole('link',{name:/Chỉ đường/});
    await directions.scrollIntoViewIfNeeded();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.ok(await directions.evaluate(el=>{const r=el.getBoundingClientRect(),hit=document.elementFromPoint(r.x+r.width/2,r.y+r.height/2);return !!hit&&(hit===el||el.contains(hit));}),'DIRECTIONS_OCCLUDED');
    const rect=await directions.boundingBox(),nav=await page.locator('.mobile-nav').boundingBox();
    if(width<900)assert.ok(!nav||rect.y+rect.height<=nav.y||rect.y>=nav.y+nav.height,'DIRECTIONS_OVERLAPS_NAV');
    const popupPromise=context.waitForEvent('page');await directions.click();const popup=await popupPromise;
    await popup.waitForLoadState('domcontentloaded');const url=new URL(popup.url());
    assert.equal(url.origin,'https://www.google.com');assert.deepEqual([...url.searchParams.keys()].sort(),['api','destination','travelmode']);
    assert.equal(url.searchParams.get('destination'),`${fixturePoi.latitude},${fixturePoi.longitude}`);await popup.close();
    await page.screenshot({path:path.join(evidence||out,`us02-${width}.png`),fullPage:true});
    assert.equal(f.queries.length,1);
}));

// REC-03 fixtures: numeric prices/quantities are synthetic test data, never catalog imports.
function rec03Fixture() {
    const r=recipeFixture();r.people=2;r.mealCount=2;r.region='QA-REGION';r.budgetStatus='UNVERIFIED_COST';
    r.estimates={costVnd:{status:'PARTIAL',total:null,knownSubtotal:999999}};
    for(const [mealIndex,meal] of r.meals.entries())for(const [dishIndex,d] of meal.dishes.entries()){
        const i=d.ingredients[0];
        Object.assign(i, dishIndex===1?{key:'qa-water',name:'QA water',quantity:150,unit:'ML'}:
            {key:'qa-rice',name:'QA rice',quantity:mealIndex===0?100:.275,unit:mealIndex===0?'G':'KG'});
    }
    return r;
}
const rec03Scenarios=[];
function rec03Scenario(id,name,exercise) {
    const row=us02Scenario(id,name,exercise);row.id='rec03-'+id;row.defaults.recipe=rec03Fixture();return row;
}
const shoppingPanel=page=>page.locator('.rec-shopping');
async function shoppingScope(page,scope){
    await page.locator(`[data-action="shopping-scope"][data-shopping-scope="${scope}"]`).click();
    await page.locator(`.rec-shopping[data-shopping-scope="${scope}"]`).waitFor();
}
rec03Scenarios.push(rec03Scenario('summary','R01 R02 R04 R07 exact all/meal aggregation and response context',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);
    assert.match(await shoppingPanel(page).innerText(),/375 G/);assert.match(await shoppingPanel(page).innerText(),/150 ML/);
    assert.equal(await shoppingPanel(page).locator('.rec-shopping-rows > li').count(),2);
    assert.match(await shoppingPanel(page).innerText(),/2 người theo kết quả/);assert.match(await shoppingPanel(page).innerText(),/QA-REGION/);
    await page.locator('#rec-people').fill('20');assert.match(await shoppingPanel(page).innerText(),/375 G/);
    await shoppingPanel(page).locator('summary').first().click();assert.match(await shoppingPanel(page).innerText(),/0.275 KG/);
    await page.locator('[data-action="meal-select"]').nth(1).click();
    assert.match(await shoppingPanel(page).innerText(),/vị trí 2/);assert.match(await shoppingPanel(page).innerText(),/275 G/);
    assert.doesNotMatch(await shoppingPanel(page).innerText(),/375 G|150 ML/);
    await shoppingScope(page,'all');assert.match(await shoppingPanel(page).innerText(),/375 G/);
    assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
    await page.locator('.rec-dish details').first().locator('summary').first().click();
    assert.match(await page.locator('.rec-dish').first().innerText(),/QA instruction/);
}));
for(const scope of ['all','meal'])rec03Scenarios.push(rec03Scenario('handoff-'+scope,'R05 R08 shopping '+scope+' handoff keeps exact context without implicit search',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);
    if(scope==='meal')await page.locator('[data-action="meal-select"]').nth(1).click();
    const snapshot=await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot());
    await page.locator('[data-action="shopping-find-stores"]').click();await page.locator('.nearby-page').waitFor();
    assert.deepEqual(await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot()),snapshot);
    assert.equal(await shoppingPanel(page).getAttribute('data-shopping-scope'),scope);
    assert.match(await shoppingPanel(page).innerText(),scope==='all'?/375 G/:/275 G/);
    assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
    assert.equal(await page.locator('#nearby-consent').isChecked(),false);
    await page.locator('[data-mode="restaurant"]').click();assert.equal(await page.locator('[data-meal-shopping-slot]').isHidden(),true);
    await page.locator('[data-mode="grocery"]').click();assert.equal(await shoppingPanel(page).getAttribute('data-shopping-scope'),scope);
}));
rec03Scenarios.push(rec03Scenario('conflicts','R03 R07 source/name conflicts and hostile labels remain separate and traceable',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    const i=f.recipe.meals[1].dishes[0].ingredients[0];i.name='QA <img src=x onerror="window.__shoppingXSS=true">';
    i.ingredientSource={source:'QA source',externalId:'conflict',updatedAt:'2026-11-01',sourceUrl:'javascript:alert(1)'};
    await submitRecipe(page);const p=shoppingPanel(page);
    assert.equal(await p.locator('.rec-shopping-rows > li').count(),3);
    assert.match(await p.innerText(),/chưa gộp/);assert.match(await p.innerText(),/100 G/);assert.match(await p.innerText(),/275 G/);
    await p.locator('summary').last().click();assert.match(await p.innerText(),/2026-11-01/);
    assert.equal(await p.locator('img,script,a[href^="javascript:"]').count(),0);
    assert.equal(await page.evaluate(()=>window.__shoppingXSS===true),false);
}));
rec03Scenarios.push(rec03Scenario('cost','R06 UNKNOWN/PARTIAL cost is honest; menu total never becomes a selected meal price',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);
    let text=await shoppingPanel(page).innerText();assert.match(text,/Chưa có dữ liệu giá/);assert.doesNotMatch(text,/999[.,]?999|0 kcal|0 đ|Trong ngân sách/);
    f.recipe.status='RECOMMENDED';f.recipe.budgetStatus='WITHIN_ESTIMATED_BUDGET';f.recipe.estimates.costVnd={status:'COMPLETE',total:12345};
    await submitRecipe(page);assert.match(await shoppingPanel(page).innerText(),/Trong ngân sách ước tính/);
    await page.locator('[data-action="meal-select"]').nth(1).click();text=await shoppingPanel(page).innerText();
    assert.doesNotMatch(text,/12[.,]?345|Trong ngân sách/);assert.match(text,/không chia tổng menu/);
}));
for(const fault of ['invalid','empty','error'])rec03Scenarios.push(rec03Scenario('unavailable-'+fault,'R03 R04 unavailable menu '+fault+' cannot create a fabricated/stale list',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);assert.equal(await shoppingPanel(page).count(),1);
    if(fault==='invalid')f.recipe.meals[0].dishes[0].ingredients[0].quantity=0;
    if(fault==='empty'){f.recipe.status='NO_ELIGIBLE_RECIPES';f.recipe.meals=[];}
    if(fault==='error')f.recipeHttpStatus=503;
    await page.locator('#recommendation-form button[type="submit"]').click();
    await page.locator(fault==='empty'?'#rec-result-status':'#rec-feedback[role="alert"]').waitFor();
    assert.equal(await shoppingPanel(page).count(),0);assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot().rows.length),0);
}));
rec03Scenarios.push(rec03Scenario('new-result','R04 R09 pending/new result/reload never reuses old summary quantities',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await submitRecipe(page);f.recipeMode='pending';
    f.recipe.meals[0].dishes[0].ingredients[0].quantity=200;
    await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('#recommendation-form[aria-busy="true"]').waitFor();
    assert.equal(await shoppingPanel(page).count(),0);f.recipeMode='success';f.releaseRecipe();
    await page.locator('[data-action="meal-select"]').first().waitFor();assert.match(await shoppingPanel(page).innerText(),/475 G/);
    await page.reload();await page.locator('#recommendation-form').waitFor();assert.equal(await shoppingPanel(page).count(),0);
    assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot().menuInfo),null);
}));
for(const action of ['replace','remove'])rec03Scenarios.push(rec03Scenario('session-'+action,'R09 real storage '+action+' clears summary and pending Places without forced render',async ctx=>{
    const {page,context}=ctx.resources,f=ctx.state;await submitRecipe(page);
    await page.locator('[data-action="shopping-find-stores"]').click();await locate(page);await consent(page);
    f.responseMode='pending';await page.locator('[data-action="nearby-search"]').click();await page.locator('[data-places-status="loading"]').waitFor();
    await changeTokenInOtherTab(page,context,action);f.responseMode='success';f.releaseResponse();
    await page.waitForFunction(()=>state.authenticated===false);
    const s=await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot());assert.equal(s.rows.length,0);assert.equal(s.menuInfo,null);
    assert.equal(await page.locator('.rec-shopping,.nearby-place').count(),0);
    assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position),null);
    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),false);assert.equal(f.queries.length,1);
}));
for(const width of [320,390,768,1280])rec03Scenarios.push(rec03Scenario('viewport-'+width,'R08 R10 shopping responsive and Directions hit-test '+width,async ctx=>{
    const {page,context}=ctx.resources;await page.setViewportSize({width,height:960});await submitRecipe(page);await page.evaluate(()=>document.fonts.ready);
    const toggle=page.locator('[data-action="shopping-scope"][data-shopping-scope="all"]');await toggle.focus();await page.keyboard.press('Enter');
    await shoppingPanel(page).locator('summary').first().click();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    await page.screenshot({path:path.join(evidence||out,`rec03-summary-${width}.png`),fullPage:true});
    await page.locator('[data-action="shopping-find-stores"]').click();await locate(page);await consent(page);await search(page);
    const link=page.locator('.nearby-place').first().getByRole('link',{name:/Chỉ đường/});await link.scrollIntoViewIfNeeded();
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    assert.ok(await link.evaluate(el=>{const r=el.getBoundingClientRect(),hit=document.elementFromPoint(r.x+r.width/2,r.y+r.height/2);return !!hit&&(hit===el||el.contains(hit));}),'REC03_DIRECTIONS_OCCLUDED');
    const box=await link.boundingBox(),nav=await page.locator('.mobile-nav').boundingBox();
    if(width<900)assert.ok(!nav||box.y+box.height<=nav.y||box.y>=nav.y+nav.height,'REC03_DIRECTIONS_OVERLAPS_NAV');
    const pending=context.waitForEvent('page');await link.click();const popup=await pending;await popup.waitForLoadState('domcontentloaded');
    const url=new URL(popup.url());assert.equal(url.origin,'https://www.google.com');assert.deepEqual([...url.searchParams.keys()].sort(),['api','destination','travelmode']);
    assert.equal(url.searchParams.get('destination'),`${fixturePoi.latitude},${fixturePoi.longitude}`);await popup.close();
    await page.screenshot({path:path.join(evidence||out,`rec03-nearby-${width}.png`),fullPage:true});
}));

// DATA-05 fixture values are synthetic, never approved USDA mappings or catalog imports.
const data05Scenarios=[];
function data05Scenario(id,name,exercise) {
    const row=rec03Scenario(id,name,exercise);row.id='data05-'+id;return row;
}
function data05Metrics() {
    return {kcal:{status:'COMPLETE',total:123.5,knownSubtotal:123.5},
        proteinG:{status:'PARTIAL',total:null,knownSubtotal:3.5},
        fatG:{status:'PARTIAL',total:null,knownSubtotal:0},
        carbsG:{status:'UNKNOWN',total:null,knownSubtotal:null},
        costVnd:{status:'PARTIAL',total:null,knownSubtotal:999999}};
}
for(const width of [320,390,768,1280])data05Scenarios.push(data05Scenario('viewport-'+width,'N05 N06 N07 nutrient coverage/provenance responsive '+width,async ctx=>{
    const {page}=ctx.resources,f=ctx.state;await page.setViewportSize({width,height:960});
    // N14: completeness, source-license permission and estimated nutrition are separate axes.
    f.recipe.dataStatus=width===390?'PARTIAL':width===768?'UNKNOWN':'COMPLETE';
    f.recipe.estimates=data05Metrics();
    for(const meal of f.recipe.meals)for(const dish of meal.dishes) {
        dish.estimates={metrics:data05Metrics()};
        dish.ingredients[0].nutritionSource={source:'QA_ONLY USDA_FDC:SR_LEGACY:2018-04 <unsafe>',externalId:'QA-123',
            sourceUrl:'https://example.invalid/qa-only',license:'TEST_ONLY',permissionVerified:true,
            updatedAt:'2026-01-01T00:00:00Z',retrievedAt:'2026-11-26T00:00:00Z'};
    }
    await submitRecipe(page);
    const resultText=await page.locator('.rec-results').innerText();
    assert.match(resultText,/độ đầy đủ dữ liệu, không phải xác minh dinh dưỡng món ăn/);
    assert.match(resultText,/Dinh dưỡng ước tính từ nguyên liệu, không phải phép đo món đã nấu/);
    assert.match(resultText,/Dữ liệu tham chiếu có thể khác sản phẩm thực tế/);
    assert.doesNotMatch(resultText,/Trong ngân sách|Dinh dưỡng đã xác minh/);
    const metrics=page.locator('.rec-dish').first().locator('.rec-metrics');
    assert.match(await metrics.innerText(),/123,5 kcal/);
    assert.match(await metrics.innerText(),/3,5 g · Phần đã biết — chưa phải tổng/);
    assert.match(await metrics.innerText(),/0 g · Phần đã biết — chưa phải tổng/);
    assert.match(await metrics.innerText(),/Chưa có dữ liệu dinh dưỡng/);
    assert.match(await metrics.innerText(),/Chưa có dữ liệu giá/);assert.doesNotMatch(await metrics.innerText(),/999\.999 đ/);
    const snapshot=await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot());
    assert.equal(snapshot.menuInfo.metrics.proteinG.total,null);assert.equal(snapshot.menuInfo.metrics.proteinG.knownSubtotal,3.5);
    await page.locator('[data-action="meal-select"]').first().click();
    const meal=await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal);
    assert.equal(meal.dishes[0].metrics.fatG.knownSubtotal,0);assert.equal(meal.dishes[0].metrics.fatG.total,null);
    // Existing meal-select opens its section disclosures; never blindly toggle them closed.
    const card=page.locator('.rec-dish').first(),outer=card.locator('details').first(),source=card.locator('details').nth(1);
    if(!await outer.evaluate(el=>el.open))await outer.locator('summary').first().click();
    if(!await source.evaluate(el=>el.open))await source.locator('summary').click();
    assert.equal(await outer.evaluate(el=>el.open),true);assert.equal(await source.evaluate(el=>el.open),true);
    assert.match(await card.innerText(),/QA_ONLY USDA_FDC:SR_LEGACY:2018-04 <unsafe>/);
    assert.match(await card.innerText(),/2026-11-26T00:00:00Z/);assert.equal(await card.locator('unsafe').count(),0);
    assert.match(await card.innerText(),/Quyền sử dụng đã xác minh/);
    await page.evaluate(()=>document.fonts.ready);
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
    await page.screenshot({path:path.join(evidence||out,`data05-nutrition-${width}.png`),fullPage:true});
    assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);assert.equal(await page.evaluate(()=>window.__qaGPSCalls),0);
}));
data05Scenarios.push(data05Scenario('unknown','N06 unknown stays unavailable; reload never manufactures zero or preserves stale meal',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    f.recipe.estimates={kcal:{status:'UNKNOWN',total:null,knownSubtotal:null}};
    await submitRecipe(page);assert.doesNotMatch(await page.locator('.rec-results').innerText(),/0 kcal/);
    await page.reload();await page.locator('#recommendation-form').waitFor();assert.equal(await page.locator('.rec-results').count(),0);
    assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().mealCount),0);
    assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);
}));
data05Scenarios.push(data05Scenario('invalid-subtotal','N06 N07 invalid numeric subtotal rejects entire response and leaves no stale shopping context',async ctx=>{
    const {page}=ctx.resources,f=ctx.state;
    f.recipe.estimates={proteinG:{status:'PARTIAL',total:null,knownSubtotal:'3.5'}};
    await page.locator('#recommendation-form button[type="submit"]').click();await page.locator('#rec-feedback[role="alert"]').waitFor();
    assert.equal(await page.locator('.rec-results').count(),0);
    assert.equal(await page.evaluate(()=>window.FoodAIMealShopping.getShoppingSnapshot().rows.length),0);
    assert.equal(f.queries.length,0);assert.equal(f.tileCount,0);
}));

const beforeScenario=scenario('before','before screenshots from tracked HEAD Nearby files, synthetic fixtures only','idle',async ctx=>{const {page}=ctx.resources;
                await page.goto(origin+'/#nearby');await page.locator('[data-location-status="idle"]').waitFor();
                await page.locator('[data-action="nearby-locate"]').click();await page.locator('[data-location-status="success"]').waitFor();
                await page.locator('#nearby-consent').check();await page.locator('[data-action="nearby-search"]').click();
                await page.locator('[data-places-status="success"]').waitFor();
                for(const width of [1280,390]){await page.setViewportSize({width,height:960});await page.screenshot({path:path.join(evidence||out,`before-${width}.png`),fullPage:true});}
});

// Extra lifecycle probe: leave a real intercepted browser request pending for cleanup.
const pendingScenario=scenario('pending-cleanup','pending route is settled before context close','ready',async ctx=>{
    assert.equal(ctx.state.resolvers.size,1);
});
const pendingSetup = pendingScenario.setup;
pendingScenario.setup = async ctx => {
    await pendingSetup(ctx);
    ctx.state.responseMode='pending';
    await ctx.resources.page.locator('[data-action="nearby-search"]').click();
    await ctx.resources.page.locator('[data-places-status="loading"]').waitFor();
};
scenarios.push(pendingScenario);

function emptySuiteReport() {
    return {cases:[],errors:[],scenarios:[],counts:{PASS:0,FAIL:0,BLOCKED:0},queryCount:0,tileCount:0,
        places:'MOCK_HTTP_NOT_REAL_GEOAPIFY',tiles:'LOCAL_IMAGE_FIXTURE_NOT_LIVE_OSM',database:false,exitCode:0};
}
function suiteFailure(report,phase,error) {
    const text=String(error instanceof Error?error.message:error).slice(0,2000);
    const priorRoot=report.cases.find(row=>row.status==='FAIL');
    const id=priorRoot?.id||'suite/'+phase;
    const cases=[...report.cases];
    if(!priorRoot)cases.push({id,scenarioId:'suite',stepId:phase,name:'Suite '+phase,status:'FAIL',error:text});
    const errors=[...report.errors,{phase,message:text,rootId:id,secondary:!!priorRoot}];
    return {...report,cases,errors,exitCode:1};
}
async function suiteOperation(action,timeoutMs,label) {
    let timer;
    try {
        return await Promise.race([Promise.resolve().then(action),new Promise((_,reject)=>{
            timer=setTimeout(()=>reject(new Error(label+' timed out')),timeoutMs);
        })]);
    } finally {clearTimeout(timer);}
}
// QA integration seam: tests exercise this exact orchestration in raw child processes.
async function completeSuite({run,closeBrowser,closeServer,writeReport,emit=console.log,cleanupTimeoutMs=5000}) {
    if(!Number.isInteger(cleanupTimeoutMs)||cleanupTimeoutMs<1||cleanupTimeoutMs>60000)throw new Error('Invalid suite timeout');
    let report=emptySuiteReport();
    try {report=await run();}
    catch(error){report=suiteFailure(report,'run',error);}
    // Each cleanup is attempted even if the preceding cleanup rejects or times out.
    for(const [phase,action] of [['browser-close',closeBrowser],['server-close',closeServer]]) {
        try {await suiteOperation(action,cleanupTimeoutMs,phase);}
        catch(error){report=suiteFailure(report,phase,error);}
    }
    report={...report,counts:Object.fromEntries(['PASS','FAIL','BLOCKED'].map(status=>[status,report.cases.filter(row=>row.status===status).length]))};
    report=await publishReport(report,snapshot=>suiteOperation(()=>writeReport(snapshot),cleanupTimeoutMs,'report-write'));
    if(!report.reportWritten) {
        const writerError=report.errors.at(-1);
        report=suiteFailure({...report,errors:report.errors.slice(0,-1)},'report',writerError.message);
        report.counts=Object.fromEntries(['PASS','FAIL','BLOCKED'].map(status=>[status,report.cases.filter(row=>row.status===status).length]));
    }
    // The full final outcome is always emitted, including when no file can be written.
    emit('SUITE_REPORT '+JSON.stringify(report));
    for(const row of report.cases)emit(row.status+' '+row.scenarioId+'/'+row.stepId+' '+row.name+(row.error?': '+row.error:''));
    if(report.errors.length)emit('SECONDARY_ERRORS '+JSON.stringify(report.errors));
    emit(JSON.stringify(report.counts));
    return report;
}
async function main(us02Only=false,rec03Only=false,data05Only=false,rec04Only=false){
    if(us02Only||rec03Only||data05Only||rec04Only)assert.ok(!process.env.FOODAI_LIVE_ACCEPT_OPT_IN && !beforeOnly,'OFFLINE_ONLY');
    const selected=rec04Only?rec04Scenarios:data05Only?data05Scenarios:rec03Only?rec03Scenarios:us02Only?us02Scenarios:beforeOnly?[beforeScenario]:scenarios;
    const args=process.argv.slice(us02Only||rec03Only||data05Only||rec04Only?3:2);
    const options=parseOptions(args,selected.map(row=>row.id));
    if(options.list){console.log(JSON.stringify(selected.map(({id,name})=>({id,name}))));return;}
    const report=await completeSuite({run:async()=>{
        fs.mkdirSync(out,{recursive:true});if(evidence)fs.mkdirSync(evidence,{recursive:true});
        await new Promise((resolve,reject)=>{
            const failed=error=>reject(error);server.once('error',failed);
            server.listen(0,'127.0.0.1',()=>{server.off('error',failed);resolve();});
        });origin=`http://127.0.0.1:${server.address().port}`;
        browser=await chromium.launch({headless:true});
        const result=await runSuite(selected,{args,createResources,stepTimeoutMs:30000,cleanupTimeoutMs:5000,
            screenshot:async(ctx,row)=>{
                if(!ctx.resources.page||ctx.resources.page.isClosed())return null;
                const file=path.join(out,`failure-${row.scenarioId}-${row.stepId}.png`);
                await ctx.resources.page.screenshot({path:file,fullPage:true});return file;
            }});
        return {...result,lifecycle:structuredClone(lifecycleEvidence)};
    },closeBrowser:async()=>{if(browser)await browser.close();},closeServer:async()=>{
        if(server.listening)await new Promise((resolve,reject)=>{
            server.close(error=>error?reject(error):resolve());
            server.closeAllConnections?.(); // Owned QA server only; avoid waiting on browser sockets after close rejection.
        });
    },writeReport:async snapshot=>{
        fs.writeFileSync(path.join(out,'results.json'),JSON.stringify(snapshot,null,2));
        if(evidence)fs.copyFileSync(path.join(out,'results.json'),path.join(evidence,beforeOnly?'before-results.json':'places-results.json'));
    }});
    console.log('ARTIFACTS '+out);process.exitCode=report.exitCode;
}
// LIVE-ACCEPT-01 QA: raw-process faults use actual support orchestration and a real owned
// loopback server. Cleanup adapters are explicit doubles; no DB/provider/browser-live claim.
const acceptanceFaults = [
    {id:'root-browser',root:'FAIL',browser:true},
    {id:'blocked-browser',root:'BLOCKED',browser:true},
    {id:'pass-browser',browser:true},
    {id:'pass-server',server:true},
    {id:'root-both-report',root:'FAIL',browser:true,server:true,report:true},
    {id:'pass-browser-report',browser:true,report:true},
    {id:'browser-timeout',browserTimeout:true},
    {id:'pass-report',report:true},
    {id:'integrity-drift',drift:true,expectedExit:2}
];
async function acceptanceFaultChild(id) {
    const E=require('../../tools/live-accept-01/evidence.cjs');
    const C=require('../../tools/live-accept-01/catalog-oracle.cjs');
    const fault=acceptanceFaults.find(c=>c.id===id);assert.ok(fault,'Known QA fault required');
    const ownedServer=http.createServer((req,res)=>res.end('QA_OFFLINE_ONLY'));
    await new Promise((resolve,reject)=>{ownedServer.once('error',reject);ownedServer.listen(0,'127.0.0.1',resolve);});
    const lifecycle={browser:0,server:0,report:0};
    const report=await E.finish({
        run:async()=>{if(fault.root==='FAIL')throw Error('QA_CANARY_ROOT_PRIVATE');if(fault.root==='BLOCKED')throw new E.Blocked('QA_PRECONDITION');},
        cleanups:[['integrity',async()=>{if(fault.drift)C.checkDrift({value:'before'},{value:'after'});}],
            ['browser-close',async()=>{lifecycle.browser++;if(fault.browserTimeout)return new Promise(()=>{});if(fault.browser)throw Error('QA_CANARY_BROWSER_PRIVATE');}],
            ['server-close',async()=>{lifecycle.server++;await new Promise((resolve,reject)=>ownedServer.close(error=>error?reject(error):resolve()));if(fault.server)throw Error('QA_CANARY_SERVER_PRIVATE');}]],
        write:async()=>{lifecycle.report++;if(fault.report)throw Error('QA_CANARY_REPORT_PRIVATE');},ms:fault.browserTimeout?25:1000
    });
    console.log('ACCEPTANCE_LIFECYCLE '+JSON.stringify({...lifecycle,serverListening:ownedServer.listening}));
    process.exitCode=report.exitCode;
}
async function acceptanceOffline() {
    const {spawnSync}=require('node:child_process');
    const P=require('../../tools/live-accept-01/preflight.cjs');
    const E=require('../../tools/live-accept-01/evidence.cjs');
    const target=process.env.FOODAI_LIVE_ACCEPT_QA_EVIDENCE;
    assert.ok(target,'Explicit QA-only evidence directory required');fs.mkdirSync(target,{recursive:true});
    const results=[];
    function check(id,exercise){try{exercise();results.push({id,status:'PASS'});}catch(error){results.push({id,status:'FAIL',code:error.code||'ASSERTION_FAILED'});}}
    const childEnv={...process.env};delete childEnv.FOODAI_LIVE_ACCEPT_OPT_IN;delete childEnv.FOODAI_MAP_UX_BEFORE;
    check('I1-raw-no-optin',()=>{
        const run=require('node:child_process').spawnSync(process.execPath,[path.resolve(root,'../tools/live-accept-01/run.cjs'),'--live','DOES_NOT_EXIST','DOES_NOT_EXIST'],{encoding:'utf8',env:childEnv,timeout:5000});
        fs.writeFileSync(path.join(target,'no-optin.log'),(run.stdout||'')+(run.stderr||''));
        assert.equal(run.error,undefined);assert.equal(run.status,2);assert.equal(JSON.parse(run.stdout).code,'EXPLICIT_OPT_IN_REQUIRED');
    });
    for(const fault of acceptanceFaults)check('I7-'+fault.id,()=>{
        const run=spawnSync(process.execPath,[__filename,'--acceptance-fault='+fault.id],{env:childEnv,encoding:'utf8',timeout:10000});
        fs.writeFileSync(path.join(target,fault.id+'.log'),(run.stdout||'')+(run.stderr||''));
        assert.equal(run.error,undefined);assert.equal(run.status,fault.expectedExit??1,'Raw exit code must preserve expected FAIL/BLOCKED');
        const lines=run.stdout.trim().split(/\r?\n/),report=JSON.parse(lines.find(l=>l.startsWith('{'))),life=JSON.parse(lines.find(l=>l.startsWith('ACCEPTANCE_LIFECYCLE ')).slice(21));
        assert.deepEqual(life,{browser:1,server:1,report:1,serverListening:false});
        assert.doesNotMatch(run.stdout,/QA_CANARY/);
        if(fault.root)assert.equal(report.root.phase,'run');
        if(fault.root==='BLOCKED')assert.equal(report.root.code,'QA_PRECONDITION');
        if(fault.browser&&fault.root)assert.ok(report.secondary.some(e=>e.phase==='browser-close'));
        if(fault.report)assert.ok([report.root,...report.secondary].some(e=>e.phase==='report-write'));
        if(fault.drift){assert.equal(report.status,'BLOCKED');assert.equal(report.root.code,'CATALOG_DRIFT');}
    });
    check('I1-invalid-actual-backend-receipt',()=>assert.throws(()=>P.verifyReceipt({hostname:'qa',serverUuid:'expected',owner:'qa'}, {database:'foodai',port:3306}),E.Blocked));
    check('I3-me-missing-profile-settings-refused',()=>{
        const m={hostname:'qa',serverUuid:'expected',owner:'qa'};
        const r={database:'foodai_staging',hostname:'qa',serverUuid:'expected',owner:'qa',port:3306,qaActive:true,qaOwned:true,profileExists:false,settingsExist:false};
        assert.throws(()=>P.verifyReceipt(m,r),{code:'QA_PRECONDITIONS_MISSING'});
    });
    check('I1-write-privilege-refused',()=>assert.throws(()=>P.validatePrivileges(['GRANT SELECT, INSERT ON `foodai\\_staging`.* TO `readonly`@`localhost`'],'NONE','',false),{code:'WRITE_OR_UNRESOLVED_DB_PRIVILEGE'}));
    // Exercise the receipt -> runner outcome boundary in isolated raw processes.
    // No credentials/configuration, JDBC, browser network or provider dispatch.
    const qaGrant='GRANT SELECT ON `foodai\\_staging`.* TO `readonly`@`localhost`';
    const qaReceipt={database:'foodai_staging',hostname:'fixture-host',serverUuid:'fixture-uuid',owner:'fixture-owner',port:3306,
        qaActive:true,qaOwned:true,profileExists:true,settingsExist:true,partialRevokes:false,grants:[qaGrant],roles:'NONE',mandatoryRoles:''};
    const qaManifest={hostname:'fixture-host',serverUuid:'fixture-uuid',owner:'fixture-owner'};
    const grantFaults=[
        {id:'off-literal',patch:{},pass:true},
        {id:'on-literal',patch:{partialRevokes:true,grants:[qaGrant.replace('foodai\\_staging','foodai_staging')]},pass:true},
        {id:'off-wildcard',patch:{grants:[qaGrant.replace('foodai\\_staging','foodai_staging')]}},
        {id:'on-unresolved-escape',patch:{partialRevokes:true}},
        {id:'missing-mode',patch:{partialRevokes:undefined},code:'PARTIAL_REVOKES_UNVERIFIED'},
        {id:'string-mode',patch:{partialRevokes:'false'},code:'PARTIAL_REVOKES_UNVERIFIED'},
        {id:'malformed',patch:{grants:[qaGrant+' WITH GRANT OPTION;']}},
        {id:'global-select',patch:{grants:['GRANT SELECT ON *.* TO `readonly`@`localhost`']}},
        {id:'grant-option',patch:{grants:[qaGrant+' WITH GRANT OPTION']}},
        {id:'write',patch:{grants:[qaGrant.replace('SELECT','SELECT, INSERT')]}},
        {id:'foreign-schema',patch:{grants:[qaGrant.replace('foodai\\_staging','foodai')]}},
        {id:'role',patch:{roles:'role_read'},code:'AMBIGUOUS_DB_ROLES'},
        {id:'mandatory-role',patch:{mandatoryRoles:'role_read'},code:'AMBIGUOUS_DB_ROLES'}
    ];
    for(const fault of grantFaults)check('I1-grant-'+fault.id,()=>{
        const receipt={...qaReceipt,...fault.patch};
        const script=`const P=require(${JSON.stringify(path.resolve(root,'../tools/live-accept-01/preflight.cjs'))});
const E=require(${JSON.stringify(path.resolve(root,'../tools/live-accept-01/evidence.cjs'))});
let continued=false;E.finish({run:async()=>{P.verifyReceipt(${JSON.stringify(qaManifest)},${JSON.stringify(receipt)});continued=true;},
write:async()=>{},emit:line=>console.log(line)}).then(r=>{console.log('QA_BOUNDARY '+JSON.stringify({continued,network:false}));process.exitCode=r.exitCode;});`;
        const run=spawnSync(process.execPath,['-e',script],{env:childEnv,encoding:'utf8',timeout:5000});
        fs.writeFileSync(path.join(target,'grant-'+fault.id+'.log'),(run.stdout||'')+(run.stderr||''));
        assert.equal(run.error,undefined);assert.equal(run.status,fault.pass?0:2);
        const lines=run.stdout.trim().split(/\r?\n/),report=JSON.parse(lines.find(l=>l.startsWith('{')));
        const boundary=JSON.parse(lines.find(l=>l.startsWith('QA_BOUNDARY ')).slice('QA_BOUNDARY '.length));
        assert.deepEqual(boundary,{continued:Boolean(fault.pass),network:false});
        assert.equal(report.status,fault.pass?'PASS':'BLOCKED');
        if(!fault.pass)assert.equal(report.root.code,fault.code||'WRITE_OR_UNRESOLVED_DB_PRIVILEGE');
        assert.doesNotMatch(run.stderr,/unhandledRejection|UnhandledPromiseRejection/);
    });
    check('I5-budget-boundaries',()=>{
        for(const [kind,max] of [['places',4],['tiles',160]]) {
            assert.throws(()=>new E.Budget({[kind]:-1}),E.Blocked);
            assert.doesNotThrow(()=>new E.Budget({[kind]:0}));
            assert.doesNotThrow(()=>new E.Budget({[kind]:max}));
            assert.throws(()=>new E.Budget({[kind]:max+1}),E.Blocked);
        }
    });
    try {
        await assert.rejects(liveAcceptance({}),{code:'GUARDED_LIVE_RUNNER_REQUIRED'});
        results.push({id:'I1-live-adapter-entryguard',status:'PASS'});
    } catch (_) {results.push({id:'I1-live-adapter-entryguard',status:'FAIL',code:'ASSERTION_FAILED'});}
    const summary={mode:'OFFLINE_QA_NOT_LIVE',database:false,providers:false,results,pass:results.filter(r=>r.status==='PASS').length,fail:results.filter(r=>r.status==='FAIL').length};
    fs.writeFileSync(path.join(target,'offline-results.json'),JSON.stringify(summary,null,2));console.log(JSON.stringify(summary));process.exitCode=summary.fail?1:0;
}
// R-H1/R-H2 QA: deterministic doubles at actual parent support boundaries.
// No private configuration, browser network workaround, DB or live provider.
const reviewFaultIds=['rh1-fail','rh1-blocked','rh1-pass','rh1-fail-secondary-fallback','rh1-blocked-secondary-fallback','rh1-not-run-receipt',
    'rh2-early','rh2-late-browser','rh2-late-context','rh2-create-reject','rh2-never','rh2-close-reject','rh2-multiple','rh2-adapter-late'];
async function reviewFaultChild(id) {
    assert.ok(reviewFaultIds.includes(id));
    const E=require('../../tools/live-accept-01/evidence.cjs'),P=require('../../tools/live-accept-01/preflight.cjs');
    const target=process.env.FOODAI_LIVE_ACCEPT_QA_EVIDENCE;assert.ok(target);
    const cleanups=[],life={closed:[],continued:false,unhandled:0,lateStatus:null,serverClosed:0};
    process.on('unhandledRejection',()=>{life.unhandled++;});
    let release,operation,scope,enteredResolve;
    const entered=new Promise(resolve=>{enteredResolve=resolve;});
    const deferred=new Promise(resolve=>{release=resolve;});
    const fake=(name,reject=false)=>({close:async()=>{life.closed.push(name);if(reject)throw Error('QA_CANARY_SECRET');},
        newContext:async()=>{life.continued=true;throw Error('No downstream allowed');}});
    const writer=report=>{if(id.endsWith('fallback'))throw Error('QA_CANARY_WRITER');E.writeReport(target,report);};
    let run;
    if(id.startsWith('rh1')) {
        const blocked=id.includes('blocked'),pass=id==='rh1-pass';
        const cases=pass?[{id:'login',status:'PASS',private:'QA_CANARY_SECRET'}]:[
            {id:blocked?'grocery':'filter',status:blocked?'BLOCKED':'FAIL',code:blocked?'LIVE_POI_EMPTY':'ASSERTION_FAILED',token:'eyJcanary.private.secret'},
            {id:'privacy',status:'BLOCKED',blockedBy:blocked?'grocery':'filter',account:'private@example.invalid'}];
        run=async report=>P.browserOutcome({status:id==='rh1-not-run-receipt'?'NOT RUN':pass?'PASS':blocked?'BLOCKED':'FAIL',exitCode:pass?0:blocked?2:1,cases},report);
        if(id.endsWith('fallback'))cleanups.push(['browser-close',async()=>{throw Error('QA_CANARY_CLEANUP');}]);
    } else {
        scope=new E.ResourceScope((name,close)=>cleanups.push([name,close]));
        cleanups.push(['shutdown',async()=>scope.stop()]);
        run=async()=>{
            if(id==='rh2-adapter-late') {
                const reservation=http.createServer();await new Promise(resolve=>reservation.listen(0,'127.0.0.1',resolve));
                const port=reservation.address().port;await new Promise(resolve=>reservation.close(resolve));
                process.argv[1]=path.resolve(root,'../tools/live-accept-01/run.cjs');
                process.env.FOODAI_LIVE_ACCEPT_OPT_IN=P.TASK;process.env.FOODAI_LIVE_ACCEPT_FRONTEND_PORT=String(port);
                operation=liveAcceptance({backendOrigin:'http://127.0.0.1:1',publicGps:{latitude:10.7725,longitude:106.6980},
                    chromium:{launch:()=>scope.create('browser',()=>{enteredResolve();return deferred;})},
                    isBackendAlive:()=>true,reserveTile:()=>{throw Error('No provider allowed');},verifyMenu:()=>{throw Error('No backend allowed');},
                    registerCleanup:(name,close)=>cleanups.push([name,async()=>{await close();if(name==='live-server-close')life.serverClosed++;}])});
                await E.deadline(()=>entered,2000);await E.deadline(()=>operation,15);return;
            }
            if(id==='rh2-early'||id==='rh2-close-reject'||id==='rh2-multiple') {
                await scope.create('browser',async()=>fake('browser',id==='rh2-close-reject'));
                if(id==='rh2-multiple')await scope.create('context',async()=>fake('context'));
                if(id==='rh2-early')throw new E.Blocked('DEADLINE');
                return;
            }
            if(id==='rh2-create-reject') {await scope.create('browser',async()=>{throw Error('QA_CANARY_FACTORY');});return;}
            if(id==='rh2-late-context') {
                const browser=await scope.create('browser',async()=>({...fake('browser'),newContext:()=>{enteredResolve();return deferred;}}));
                operation=browser.newContext().then(()=>{life.continued=true;});
            } else operation=scope.create('browser',()=>{enteredResolve();return deferred;}).then(()=>{life.continued=true;});
            operation.catch(()=>{});await entered;await E.deadline(()=>operation,15);
        };
    }
    const report=await E.finish({run,cleanups,write:writer,ms:15});
    if(id==='rh2-adapter-late') {release(fake('browser'));const late=await operation;life.lateStatus=late.status;}
    else if(id==='rh2-late-browser'||id==='rh2-late-context') {
        release(fake(id==='rh2-late-context'?'context':'browser'));
        await assert.rejects(operation,{code:'ACCEPTANCE_STOPPED'});
    }
    await new Promise(resolve=>setImmediate(resolve));await new Promise(resolve=>setImmediate(resolve));
    assert.equal(life.unhandled,0);assert.equal(life.continued,false);
    console.log('REVIEW_LIFECYCLE '+JSON.stringify(life));process.exitCode=report.exitCode;
}
async function reviewOffline() {
    const {spawnSync}=require('node:child_process');
    const target=process.env.FOODAI_LIVE_ACCEPT_QA_EVIDENCE;assert.ok(target);fs.mkdirSync(target,{recursive:true});
    const results=[];
    for(const id of reviewFaultIds) {
        const dir=path.join(target,id);fs.mkdirSync(dir);
        const run=spawnSync(process.execPath,[__filename,'--acceptance-review-fault='+id],{encoding:'utf8',timeout:10000,env:{...process.env,FOODAI_LIVE_ACCEPT_QA_EVIDENCE:dir}});
        fs.writeFileSync(path.join(dir,'raw.log'),(run.stdout||'')+(run.stderr||''));
        try {
            assert.equal(run.error,undefined);assert.equal(run.signal,null);
            const expected=['rh1-pass','rh2-multiple'].includes(id)?0:['rh1-blocked','rh2-early'].includes(id)?2:1;
            assert.equal(run.status,expected,'Raw child exit mismatch');
            const lines=run.stdout.trim().split(/\r?\n/),report=JSON.parse(lines.find(l=>l.startsWith('{')));
            const life=JSON.parse(lines.find(l=>l.startsWith('REVIEW_LIFECYCLE ')).slice(17));
            assert.equal(report.exitCode,expected);assert.equal(life.unhandled,0);assert.equal(life.continued,false);
            assert.doesNotMatch(run.stdout+run.stderr,/QA_CANARY|eyJcanary|private@example/);
            if(id.startsWith('rh1')&&id!=='rh1-not-run-receipt') {
                if(id==='rh1-pass')assert.deepEqual(report.cases,[{id:'login',status:'PASS'}]);
                else {const blocked=id.includes('blocked');assert.equal(report.root.caseId,blocked?'grocery':'filter');assert.equal(report.root.code,blocked?'LIVE_POI_EMPTY':'ASSERTION_FAILED');assert.equal(report.cases[1].blockedBy,report.root.caseId);}
                if(id.endsWith('fallback')) {assert.equal(report.reportWritten,false);assert.ok(report.secondary.some(e=>e.phase==='report-write'));assert.ok(report.secondary.some(e=>e.phase==='browser-close'));}
                else {const disk=JSON.parse(fs.readFileSync(path.join(dir,'result.json'),'utf8'));assert.deepEqual(disk.cases,report.cases);assert.deepEqual(disk.root,report.root);}
            }
            if(id.startsWith('rh2')) {
                assert.equal(new Set(life.closed).size,life.closed.length,'Close must be single-flight');
                if(['rh2-early','rh2-late-browser','rh2-adapter-late'].includes(id))assert.deepEqual(life.closed,['browser']);
                if(['rh2-late-context','rh2-multiple'].includes(id))assert.deepEqual([...life.closed].sort(),['browser','context']);
                if(id==='rh2-never'||id==='rh2-create-reject')assert.deepEqual(life.closed,[]);
                if(id==='rh2-close-reject')assert.ok(report.root.phase.includes('close'));
                if(id==='rh2-adapter-late'){assert.equal(life.serverClosed,1);assert.equal(life.lateStatus,'BLOCKED');}
                if(['rh2-late-browser','rh2-late-context','rh2-never','rh2-adapter-late'].includes(id)) {assert.equal(report.root.code,'DEADLINE');assert.ok(report.secondary.some(e=>e.phase.includes('close')));}
            }
            results.push({id,status:'PASS',rawExit:run.status});
        } catch(error) {results.push({id,status:'FAIL',rawExit:run.status,code:'ASSERTION_FAILED'});}
    }
    const summary={mode:'OFFLINE_QA_DOUBLES_NOT_LIVE',database:false,providers:false,realBrowser:false,results,pass:results.filter(r=>r.status==='PASS').length,fail:results.filter(r=>r.status==='FAIL').length};
    fs.writeFileSync(path.join(target,'review-results.json'),JSON.stringify(summary,null,2));console.log(JSON.stringify(summary));process.exitCode=summary.fail?1:0;
}
// Live integration adapter. Invoked only by the guarded task runner after its
// private preflight/owned-backend handshake; no independent live CLI entry.
async function liveAcceptance(options) {
    const E=require('../../tools/live-accept-01/evidence.cjs');
    const P=require('../../tools/live-accept-01/preflight.cjs');
    const runner=path.resolve(root,'../tools/live-accept-01/run.cjs');
    P.requireThat(process.env.FOODAI_LIVE_ACCEPT_OPT_IN===P.TASK && process.argv[1] && fs.realpathSync(process.argv[1])===fs.realpathSync(runner),'GUARDED_LIVE_RUNNER_REQUIRED');
    P.requireThat(options && ['registerCleanup','reserveTile','verifyMenu','isBackendAlive'].every(k=>typeof options[k]==='function'),'VERIFIED_RUNNER_OPTIONS_REQUIRED');
    const base=P.origin(options.backendOrigin);
    P.requireThat(options.isBackendAlive(),'OWNED_BACKEND_NOT_RUNNING');
    P.requireThat(options.publicGps?.latitude===10.7725 && options.publicGps?.longitude===106.6980,'PUBLIC_GPS_FIXTURE_REQUIRED');
    const port=Number(process.env.FOODAI_LIVE_ACCEPT_FRONTEND_PORT||5500);
    P.requireThat(Number.isInteger(port)&&port>0&&port<65536,'INVALID_FRONTEND_PORT');
    const cases=[],steps=['login','menu-contract','select-ingredients','handoff','consent','grocery','filter','map-directions','privacy'];
    const state={step:null,errors:0,places:0,tiles:0,tileImages:0};
    let page,context,frontendOrigin,menu;
    async function step(id,fn){state.step=id;await fn();cases.push({id,status:'PASS'});}
    try {
        const owned=http.createServer((req,res)=>{
            const file=path.resolve(root,new URL(req.url,'http://localhost').pathname.slice(1)||'index.html');
            if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
            res.setHeader('Content-Type',({'.js':'application/javascript','.css':'text/css','.html':'text/html','.png':'image/png'})[path.extname(file)]||'application/octet-stream');
            fs.createReadStream(file).pipe(res);
        });
        options.registerCleanup('live-server-close',async()=>{if(owned.listening)await new Promise((resolve,reject)=>{owned.close(e=>e?reject(e):resolve());owned.closeAllConnections?.();});});
        await new Promise((resolve,reject)=>{owned.once('error',reject);owned.listen(port,'127.0.0.1',resolve);});
        frontendOrigin='http://127.0.0.1:'+owned.address().port;
        const actualBrowser=await options.chromium.launch({headless:true});
        options.registerCleanup('live-browser-close',()=>actualBrowser.close());
        context=await actualBrowser.newContext({viewport:{width:1280,height:960},permissions:['geolocation'],geolocation:options.publicGps});
        options.registerCleanup('live-context-close',()=>context.close());
        await context.addInitScript(value=>{window.FOODAI_API_BASE_URL=value;},base);
        page=await context.newPage();page.setDefaultTimeout(30000);
        page.on('pageerror',()=>state.errors++);
        page.on('console',m=>{if(m.type()==='error')state.errors++;});
        page.on('requestfailed',r=>{if(r.failure()?.errorText!=='net::ERR_ABORTED')state.errors++;});
        const allowedApi=new Set(['POST /api/v1/auth/login','GET /api/v1/me','GET /api/v1/foods','GET /api/v1/diary/daily','POST /api/v1/recommendations/menus','POST /api/v1/places/nearby']);
        await context.route('**/*',async route=>{
            try {
                const request=route.request(),u=new URL(request.url());
                P.requireThat(![...u.searchParams.keys()].some(k=>/^(apikey|api_key|access_token|token|password)$/i.test(k)) && !request.headers()['x-api-key'],'BROWSER_SECRET_EXPOSURE');
                if(u.origin===base) {
                    P.requireThat(allowedApi.has(request.method()+' '+u.pathname),'UNEXPECTED_BACKEND_OPERATION');
                    if(u.pathname==='/api/v1/places/nearby'){
                        const body=request.postDataJSON();
                        P.requireThat(body.consent===true && body.mode==='grocery' && state.places<2 && await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent===true),'UNEXPECTED_PLACES_ATTEMPT');
                        state.places++;
                    }
                } else if(u.hostname==='tile.openstreetmap.de') {
                    P.requireThat(u.protocol==='https:' && await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent===true),'TILE_BEFORE_CONSENT');
                    options.reserveTile();state.tiles++;
                } else P.requireThat(u.origin===frontendOrigin || ['https://fonts.googleapis.com','https://fonts.gstatic.com','https://unpkg.com','https://www.google.com'].includes(u.origin),'UNEXPECTED_EXTERNAL_ORIGIN');
                await route.continue(); // Observe/enforce only. Never fulfill mock auth/Places/tiles.
            } catch (_) {state.errors++;await route.abort();}
        });
        page.on('response',response=>{
            const u=new URL(response.url());
            if(u.hostname==='tile.openstreetmap.de'){
                if(response.status()===200 && response.headers()['content-type']?.startsWith('image/'))state.tileImages++;
                else state.errors++;
            }
        });
        async function generate() {
            const waiting=page.waitForResponse(r=>r.url()===base+'/api/v1/recommendations/menus'&&r.request().method()==='POST');
            await page.locator('#recommendation-form button[type=submit]').click();const response=await waiting;
            assert.equal(response.status(),200);const body=await response.json(),request=response.request().postDataJSON();
            const oracle=options.verifyMenu(body,request);
            return {body,oracle,request};
        }
        async function search() {
            const waiting=page.waitForResponse(r=>r.url()===base+'/api/v1/places/nearby'&&r.request().method()==='POST');
            await page.locator('[data-action=nearby-search]').click();const response=await waiting;
            if([429,503,504].includes(response.status()))throw new E.Blocked('LIVE_PROVIDER_UNAVAILABLE');
            assert.equal(response.status(),200);assert.equal((await response.allHeaders())['access-control-allow-origin'],frontendOrigin);
            const result=await response.json();assert.ok(Array.isArray(result.places));
            if(!result.places.length)throw new E.Blocked('LIVE_POI_EMPTY');
            await page.locator('[data-places-status=success]').waitFor();
            assert.deepEqual(await page.locator('.nearby-place h3').allTextContents(),result.places.map(p=>p.name||'Địa điểm chưa có tên'));
            return result;
        }
        await step('login',async()=>{
            await page.goto(frontendOrigin+'/#recommendations');const form=page.locator('form[data-auth-form=auth-login]');await form.waitFor();
            await form.locator('[name=email]').fill(options.qaEmail);await form.locator('[name=password]').fill(options.qaPassword);
            const waiting=page.waitForResponse(r=>r.url()===base+'/api/v1/auth/login');await form.locator('[type=submit]').click();
            assert.equal((await waiting).status(),200);await page.locator('.sidebar').waitFor();
            await page.evaluate(()=>navigate('recommendations',false));await page.locator('#recommendation-form').waitFor();
        });
        await step('menu-contract',async()=>{
            const strict=await generate();
            await page.locator('[name=allowUnverifiedCost]').check();
            const optin=await generate();menu=optin.body;
            if(!optin.oracle.positiveFlow)throw new E.Blocked('LIVE_ELIGIBLE_MENU_UNAVAILABLE');
            assert.ok(strict.body.status);assert.equal(state.places,0);assert.equal(state.tiles,0);
            const token=await page.evaluate(()=>getToken());
            const invalid=await fetch(base+'/api/v1/recommendations/menus',{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+token},body:JSON.stringify({...optin.request,budgetVnd:0}),redirect:'error',signal:AbortSignal.timeout(9000)});
            assert.equal(invalid.status,400);await invalid.arrayBuffer();
            const anonymous=await fetch(base+'/api/v1/recommendations/menus',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(optin.request),redirect:'error',signal:AbortSignal.timeout(9000)});
            assert.equal(anonymous.status,401);await anonymous.arrayBuffer();
        });
        await step('select-ingredients',async()=>{
            await page.locator('[data-action=meal-select]').first().click();
            const selected=await page.evaluate(()=>window.FoodAIMealShopping.getSnapshot().meal);
            assert.equal(selected.mealNumber,menu.meals[0].mealNumber);
            const project=d=>({title:d.title,servings:d.servings,ingredients:d.ingredients});
            assert.deepEqual(selected.dishes.map(project),menu.meals[0].dishes.map(project));
        });
        await step('handoff',async()=>{
            await page.locator('[data-action=meal-find-stores]').first().click();await page.locator('[data-meal-shopping-slot]').waitFor();
            for(const dish of menu.meals[0].dishes)for(const i of dish.ingredients){const text=await page.locator('[data-meal-shopping-slot]').innerText();assert.ok(text.includes(i.name));assert.ok(text.includes(String(i.quantity)+' '+i.unit));}
            assert.equal(state.places,0);assert.equal(state.tiles,0);
        });
        await step('consent',async()=>{
            await page.locator('[data-action=nearby-locate]').click();await page.locator('[data-location-status=success]').waitFor();
            assert.equal(state.places,0);assert.equal(state.tiles,0);await page.locator('#nearby-consent').check();
        });
        let places;
        await step('grocery',async()=>{await page.locator('#nearby-category').selectOption('all');await page.locator('#nearby-radius').selectOption('1500');places=await search();});
        await step('filter',async()=>{
            await page.locator('#nearby-category').selectOption('supermarket');await page.locator('#nearby-radius').selectOption('1000');places=await search();
            assert.equal(state.places,2);
        });
        await step('map-directions',async()=>{
            await page.locator('[data-tile-status=ready]').waitFor();
            await page.waitForFunction(()=>{const images=[...document.querySelectorAll('img.leaflet-tile')];return images.length>0&&images.every(i=>i.complete&&i.naturalWidth>0);});
            assert.ok(state.tileImages>0);assert.equal(await page.locator('.leaflet-marker-icon').count(),places.places.length);
            await page.locator('[data-action=nearby-place]').first().click();await page.locator('.leaflet-popup-content').waitFor();
            await page.locator('.leaflet-marker-icon').first().focus();await page.keyboard.press('Enter');
            assert.equal(await page.locator('.nearby-place.is-selected').first().getAttribute('data-place-id'),places.places[0].id);
            const link=page.locator('.nearby-place a').first(),href=await link.getAttribute('href');P.directions(href);
            assert.equal(new URL(href).searchParams.get('destination'),places.places[0].latitude+','+places.places[0].longitude);
            const waiting=context.waitForEvent('page');await link.click();const popup=await waiting;await popup.waitForURL('https://www.google.com/maps/**',{waitUntil:'commit'});await popup.close();
            assert.match(await page.locator('.leaflet-control-attribution').innerText(),/OpenStreetMap.*FOSSGIS/);
            assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
            await page.screenshot({path:path.join(options.runDirectory,'desktop-live.png'),fullPage:true,mask:[page.locator('.sidebar,header,input,textarea'),page.getByText(options.qaEmail,{exact:false})]});
        });
        await step('privacy',async()=>{
            await page.locator('#nearby-consent').uncheck();assert.equal(await page.locator('.leaflet-container').count(),0);assert.equal(await page.locator('.nearby-place').count(),0);
            await page.locator('[data-action=nearby-clear]').click();
            assert.equal(await page.evaluate(()=>window.FoodAILocation.getSnapshot().position),null);
            assert.equal(state.places,2);assert.equal(state.errors,0);assert.ok(options.isBackendAlive());
        });
        return {status:'PASS',exitCode:0,cases};
    } catch(error) {
        const blocked=error instanceof E.Blocked;
        const failed=state.step||'setup';cases.push({id:failed,status:blocked?'BLOCKED':'FAIL',code:E.safeError(error).code});
        const index=steps.indexOf(failed);for(const id of steps.slice(index+1))if(!cases.some(c=>c.id===id))cases.push({id,status:'BLOCKED',blockedBy:failed});
        return {status:blocked?'BLOCKED':'FAIL',exitCode:blocked?2:1,cases};
    }
}
// FRONTEND-ASSETS-01: actual local assets + explicitly synthetic API only.
// Separate from legacy fixtures (which mock CDN resources) and from live acceptance.
async function assetsOffline() {
    const target=process.env.FOODAI_ASSETS_EVIDENCE;
    assert.ok(target,'FOODAI_ASSETS_EVIDENCE_REQUIRED');
    assert.ok(!process.env.FOODAI_LIVE_ACCEPT_OPT_IN,'OFFLINE_ONLY');
    fs.mkdirSync(target,{recursive:true});
    const faultArg=process.argv.find(x=>x.startsWith('--assets-fault='));
    const fault=faultArg?.split('=')[1];
    const targeted=process.argv.includes('--assets-targeted');
    assert.ok(!targeted||!fault,'TARGETED_CAPTURE_CANNOT_BE_NEGATIVE');
    assert.ok(!fault||['missing-font','corrupt-font','missing-script','external-bootstrap'].includes(fault),'UNKNOWN_ASSET_FAULT');
    const results=[],requests=[],externalAttempts=[],resourceFailures=[];
    let appOrigin,activeBrowser;
    const token='assets-fixture-token';
    const appServer=http.createServer((req,res)=>{
        const url=new URL(req.url,'http://localhost');
        requests.push({method:req.method,path:url.pathname});
        if(url.pathname.startsWith('/api/')) {
            res.setHeader('Content-Type','application/json');
            if(url.pathname==='/api/v1/auth/login'&&req.method==='POST')return res.end(JSON.stringify({accessToken:token,user:{id:42,fullName:'QA ASSETS',email:'assets@example.invalid',role:'USER'}}));
            if(req.headers.authorization!=='Bearer '+token){res.writeHead(401);return res.end('{}');}
            if(url.pathname==='/api/v1/me')return res.end(JSON.stringify({user:{id:42,fullName:'QA ASSETS',email:'assets@example.invalid',role:'USER'}}));
            if(url.pathname==='/api/v1/recommendations/menus'&&req.method==='POST')return res.end(JSON.stringify(recipeFixture()));
            if(url.pathname==='/api/v1/places/nearby'&&req.method==='POST'&&targeted)return res.end(JSON.stringify({places:[fixturePoi],provider:'QA LOCAL DOUBLE',distanceType:'STRAIGHT_LINE',limit:20}));
            return res.end(JSON.stringify({success:true,data:{items:[],page:0,totalPages:0,meals:[]}}));
        }
        const file=path.resolve(root,url.pathname.slice(1)||'index.html');
        if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
        if((fault==='missing-font'&&file.endsWith('.ttf'))||(fault==='missing-script'&&file.endsWith('lucide-0.468.0.min.js'))){res.writeHead(404);res.end();return;}
        res.setHeader('Content-Type',({'.js':'application/javascript','.css':'text/css','.html':'text/html','.ttf':'font/ttf','.png':'image/png'})[path.extname(file)]||'application/octet-stream');
        res.setHeader('Cache-Control','no-store'); // Local QA server only, never tile/provider traffic.
        if(fault==='corrupt-font'&&file.endsWith('.ttf'))return res.end('QA corrupt font bytes');
        if(fault==='external-bootstrap'&&file.endsWith('index.html'))return res.end(fs.readFileSync(file,'utf8').replace('</head>','<script src="https://example.invalid/qa-external.js"></script></head>'));
        fs.createReadStream(file).pipe(res);
    });
    const closeServer=async()=>{if(appServer.listening)await new Promise((resolve,reject)=>{appServer.close(e=>e?reject(e):resolve());appServer.closeAllConnections?.();});};
    let rootError;
    try {
        await new Promise((resolve,reject)=>{appServer.once('error',reject);appServer.listen(0,'127.0.0.1',resolve);});
        appOrigin='http://127.0.0.1:'+appServer.address().port;
        for(const engine of (fault?['chromium']:['chromium','firefox','webkit'])) {
            activeBrowser=await require('playwright')[engine].launch({headless:true});
            try {
                for(const width of (fault?[390]:[320,390,768,1280])) {
                    const row={id:engine+'-'+width,engine,engineVersion:activeBrowser.version(),width,status:'FAIL',externalAttempts:0,captures:[]};
                    const context=await activeBrowser.newContext({viewport:{width,height:960},serviceWorkers:'block'});
                    let page,violations=0,nearbyFixture=false,expectedDirections=false;const errors=[];const fonts=new Set();
                    row.fixtureTiles=0;row.interceptedDirections=0;
                    async function capture(name){
                        await page.waitForFunction(()=>!document.querySelector('#toast-region .toast'));
                        await page.evaluate(()=>document.fonts.ready);
                        assert.equal(await page.locator('i[data-lucide]').count(),0);
                        const filename=row.id+'-'+name+'.png';
                        await page.screenshot({path:path.join(target,filename),fullPage:false});
                        row.captures.push({name,file:filename,state:await page.evaluate(()=>({view:state.view,scrollY:window.scrollY,dpr:devicePixelRatio,viewport:{width:innerWidth,height:innerHeight},fontStatus:document.fonts.status,
                            overlays:[...document.querySelectorAll('.topbar,.sidebar,.mobile-nav')].filter(e=>e.getClientRects().length).map(e=>({className:e.className,position:getComputedStyle(e).position,box:e.getBoundingClientRect().toJSON()}))}))});
                    }
                    try {
                        await context.addInitScript(value=>{window.FOODAI_API_BASE_URL=value;window.__assetGPS=0;
                            navigator.geolocation.getCurrentPosition=success=>{window.__assetGPS++;
                                if(!window.__allowAssetFixtureGPS)throw Error('GPS_UNEXPECTED_IN_ASSET_FLOW');
                                success({coords:{latitude:10,longitude:106,accuracy:30},timestamp:Date.now()});
                            };},appOrigin);
                        await context.route('**/*',async route=>{
                            const u=new URL(route.request().url());
                            if(nearbyFixture&&u.hostname==='tile.openstreetmap.de'){
                                assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),true);
                                row.fixtureTiles++;await route.fulfill({contentType:'image/png',body:fs.readFileSync(path.join(root,'tests/fixtures/blank.png'))});return;
                            }
                            if(expectedDirections&&u.origin==='https://www.google.com'&&u.pathname==='/maps/dir/'){
                                require('../../tools/live-accept-01/preflight.cjs').directions(u.href);
                                row.interceptedDirections++;await route.fulfill({contentType:'text/html',body:'<p>QA intercepted Directions: no real Google Maps request</p>'});return;
                            }
                            if(u.origin!==appOrigin||u.pathname==='/api/v1/places/nearby') {
                                if(nearbyFixture&&u.origin===appOrigin&&u.pathname==='/api/v1/places/nearby'){
                                    assert.equal(await page.evaluate(()=>window.FoodAINearby.getSnapshot().consent),true);
                                    await route.continue();return;
                                }
                                violations++;externalAttempts.push({caseId:row.id,kind:u.origin===appOrigin?'places':'external'});
                                await route.abort('blockedbyclient');return;
                            }
                            await route.continue(); // Never fulfill font/icon/script/stylesheet bytes.
                        });
                        context.on('page',p=>{if(page && p!==page&&!expectedDirections)violations++;});
                        page=await context.newPage();page.setDefaultTimeout(10000);
                        page.on('pageerror',e=>errors.push(e.message));
                        page.on('console',m=>{if(m.type()==='error')errors.push(m.text());});
                        page.on('requestfailed',r=>errors.push(r.failure()?.errorText||'REQUEST_FAILED'));
                        page.on('response',r=>{if(r.url().endsWith('.ttf')&&r.status()===200)fonts.add(new URL(r.url()).pathname);});
                        await page.goto(appOrigin+'/#recommendations');
                        const form=page.locator('form[data-auth-form=auth-login]');await form.waitFor();
                        if(targeted)await capture('login');
                        await form.locator('[name=email]').fill('assets@example.invalid');await form.locator('[name=password]').fill('QA ONLY fixture input');
                        await form.locator('[type=submit]').click();await page.waitForFunction(()=>state.authenticated===true && state.view==='dashboard');
                        if(targeted){await page.waitForFunction(()=>state.dashboardLoading===false);await capture('dashboard');}
                        await page.evaluate(()=>navigate('recommendations',false));
                        await submitRecipe(page);
                        await page.locator('[data-action=meal-select]').first().click();
                        assert.ok((await page.locator('.rec-results').innerText()).includes('QA trùng tên'));
                        const metrics=await page.evaluate(async()=>{
                            const text='Tiếng Việt: Ă Â Ê Ô Ơ Ư Đ Ắ Ằ Ẳ Ẵ Ặ ế ề ễ ệ ộ ớ ờ ỡ ợ ứ ừ ữ ự 12345';
                            const result=[];
                            for(const [family,weights] of [['Inter',[400,500,600,700]],['Plus Jakarta Sans',[400,500,600,700,800]]])for(const weight of weights){
                                const faces=await document.fonts.load(`${weight} 18px "${family}"`,text);
                                if(!faces.length||faces.some(f=>f.status!=='loaded'||f.family.replaceAll('"','')!==family))throw Error('LOCAL_FONT_NOT_LOADED');
                                const canvas=document.createElement('canvas'),c=canvas.getContext('2d');
                                c.font=`${weight} 18px "${family}", monospace`;const actual=c.measureText(text).width;
                                c.font=`${weight} 18px monospace`;if(actual===c.measureText(text).width)throw Error('FALLBACK_FONT_USED');
                                result.push({family,weight,width:actual,loadedFaces:faces.length});
                            }
                            await document.fonts.ready;return result;
                        });
                        assert.equal(metrics.length,9);assert.equal(fonts.size,2);
                        assert.equal(await page.locator('i[data-lucide]').count(),0);assert.ok(await page.locator('svg.lucide').count()>5);
                        if(targeted){
                            await page.evaluate(()=>window.scrollTo(0,0));await capture('recommendations');
                            for(const summary of await page.locator('.rec-results summary').all())if(!await summary.evaluate(e=>e.parentElement.open))await summary.click();
                            assert.ok(await page.locator('.rec-results details').evaluateAll(nodes=>nodes.every(e=>e.open)));
                            const recipeText=await page.locator('.rec-results').innerText();for(const q of ['100 G','150 G','275 G'])assert.ok(recipeText.includes(q));
                            const dishes=page.locator('.rec-dish');
                            for(let i=0;i<await dishes.count();i++){
                                await dishes.nth(i).evaluate(e=>window.scrollTo(0,Math.max(0,e.getBoundingClientRect().top+scrollY-100)));
                                await capture('ingredients-'+(i+1));
                            }
                            row.ingredientsDisclosuresOpen=true;
                        }
                        await page.evaluate(()=>render());assert.equal(await page.locator('i[data-lucide]').count(),0);
                        await page.reload();await page.locator('#recommendation-form').waitFor();await submitRecipe(page);
                        assert.equal(await page.locator('i[data-lucide]').count(),0);
                        assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
                        assert.equal(await page.evaluate(()=>window.__assetGPS),0);
                        assert.equal(await page.locator('.leaflet-container').count(),0);
                        assert.equal(violations,0,'EXTERNAL_BOOTSTRAP_ATTEMPT');assert.deepEqual(errors,[]);
                        await page.screenshot({path:path.join(target,row.id+'.png'),fullPage:true,mask:[page.locator('header,.sidebar,input,textarea')]});
                        row.metrics=metrics;row.fontHttpSuccess=fonts.size;
                        if(targeted){
                            // Explicitly separate Maps fixtures from the preceding zero-external bootstrap path.
                            row.bootstrapExternalAttempts=violations;assert.equal(violations,0);
                            nearbyFixture=true;
                            await page.locator('[data-action=meal-select]').first().click();
                            await page.locator('[data-action=meal-find-stores]').click();
                            await page.evaluate(()=>{window.__allowAssetFixtureGPS=true;});
                            await locate(page);await consent(page);await search(page);
                            await page.locator('[data-tile-status=ready]').waitFor();
                            await page.waitForFunction(()=>{const imgs=[...document.querySelectorAll('img.leaflet-tile')];return imgs.length>0&&imgs.every(i=>i.complete&&i.naturalWidth>0);});
                            assert.equal(await page.locator('.leaflet-marker-icon').count(),1);
                            await page.locator('#nearby-map').evaluate(e=>window.scrollTo(0,Math.max(0,e.getBoundingClientRect().top+scrollY-100)));
                            await capture('nearby-map-ready');row.mapReadyFixture=true;
                            const link=page.locator('.nearby-place a').first();await link.scrollIntoViewIfNeeded();
                            const box=await link.boundingBox();assert.ok(box.height>=44);
                            assert.ok(await link.evaluate(e=>{const r=e.getBoundingClientRect(),hit=document.elementFromPoint(r.x+r.width/2,r.y+r.height/2);return !!hit&&(hit===e||e.contains(hit));}),'DIRECTIONS_OCCLUDED');
                            const nav=await page.locator('.mobile-nav').boundingBox();
                            if(width<900)assert.ok(!nav||box.y+box.height<=nav.y||box.y>=nav.y+nav.height,'DIRECTIONS_OVERLAPS_NAV');
                            row.directionsBox=box;await capture('directions');
                            if(width===320){
                                expectedDirections=true;
                                const pending=context.waitForEvent('page');await link.click();const popup=await pending;
                                await popup.waitForLoadState('domcontentloaded');
                                require('../../tools/live-accept-01/preflight.cjs').directions(popup.url());
                                assert.equal(row.interceptedDirections,1);await popup.close();expectedDirections=false;
                                row.directions320ClickVerified=true;
                            }
                            assert.equal(violations,0,'UNEXPECTED_EXTERNAL_IN_TARGETED_FIXTURE');assert.deepEqual(errors,[]);
                            assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);
                        }
                        row.status='PASS';
                    } catch(e) {row.error=String(e.message).slice(0,1500);rootError=rootError||e;}
                    finally {
                        try {await suiteOperation(()=>context.close(),5000,'assets-context-close');}catch(e){row.status='FAIL';row.cleanupError=String(e.message);rootError=rootError||e;}
                        row.externalAttempts=violations;results.push(row);
                    }
                    if(row.status!=='PASS')throw rootError;
                }
            } finally {await suiteOperation(()=>activeBrowser.close(),5000,'assets-browser-close');activeBrowser=null;}
        }
    } catch(e) {rootError=rootError||e;}
    finally {
        for(const [name,close] of [['browser-close',async()=>{if(activeBrowser)await activeBrowser.close();}],['server-close',closeServer]])
            try {await suiteOperation(close,5000,name);}catch(e){resourceFailures.push({phase:name,message:String(e.message)});rootError=rootError||e;}
    }
    const report={mode:targeted?'OFFLINE_TARGETED_LOCAL_ASSETS_API_AND_MAPS_FIXTURES':'OFFLINE_REAL_LOCAL_ASSETS_SYNTHETIC_API',results,externalAttempts,resourceFailures,
        requests,staticServerClosed:!appServer.listening,status:rootError?'FAIL':'PASS',root:rootError?String(rootError.message).slice(0,1500):null,
        visualBaseline:'AWAITING_EXPLICIT_OWNER_ACCEPTANCE',historicalVisualEquivalence:'NOT VERIFIED',database:false,realProviders:false,exitCode:rootError?1:0};
    try {fs.writeFileSync(path.join(target,'assets-results.json'),JSON.stringify(report,null,2),{flag:'wx'});}
    catch(e){report.status='FAIL';report.exitCode=1;report.resourceFailures.push({phase:'report-write',message:String(e.message)});}
    console.log(JSON.stringify(report));process.exitCode=report.exitCode;
}
module.exports={completeSuite,liveAcceptance};
if(require.main===module) {
    const arg=process.argv[2]||'';
    const action=arg==='--rec04-offline'?()=>main(false,false,false,true):arg==='--data05-offline'?()=>main(false,false,true):arg==='--rec03-offline'?()=>main(false,true):arg==='--us02-offline'?()=>main(true):arg==='--assets-offline'?assetsOffline:arg.startsWith('--acceptance-review-fault=')?()=>reviewFaultChild(arg.split('=')[1]):arg==='--acceptance-review-offline'?reviewOffline:arg.startsWith('--acceptance-fault=')?()=>acceptanceFaultChild(arg.split('=')[1]):arg==='--acceptance-offline'?acceptanceOffline:main;
    action().catch(error=>{console.error(error.message);process.exitCode=1;});
}
