const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs'), vm = require('node:vm'), crypto = require('node:crypto');
const copy = x => JSON.parse(JSON.stringify(x));
const gold = JSON.parse(fs.readFileSync('../backend/src/test/resources/fc01-contract-fixtures.json','utf8'));
function menu() {
 const r=copy(JSON.parse(fs.readFileSync('tests/fixtures/rec04-pricing.json','utf8')).within);
 r.pricingVersion='FC01_CHAIN_V1';r.region='DN_PILOT';
 Object.assign(r.pricing,{chain:{id:'qa-a',name:'QA ONLY A'},priceChannel:'RETAIL',priceScopeType:'CHAIN_REFERENCE',referenceOnly:true,menuContextHash:gold.menuContextHash,comparisonSupported:true,branchApplicability:'UNVERIFIED'});
 for(const m of r.meals)for(const d of m.dishes)for(const i of d.ingredients){const u=i.pricing.unitPrice;u.region=r.region;u.chainId='qa-a';u.priceScope={type:'CHAIN_REFERENCE',region:r.region,channel:'RETAIL',observationScope:'CHAIN_PUBLICATION',originBranchRef:null,evidenceUrl:'https://example.invalid/qa',evidenceSha256:'a'.repeat(64),basisOfUse:'SYNTHETIC_TEST_ONLY',branchApplicability:'UNVERIFIED',priceUniformity:'NOT_ASSERTED'};}
 return r;
}
function comparison(r=menu(),ids=['qa-a']) {
 const common=copy(r.meals);for(const m of common)for(const d of m.dishes){delete m.pricing;delete d.pricing;delete d.estimates;for(const i of d.ingredients){delete i.pricing;i.priceSource=null;}}
 const chainResults=ids.slice().sort().map(id=>({chain:{id,name:'QA ONLY '+id},priceScopeType:'CHAIN_REFERENCE',menuCost:copy(r.pricing.menuCost),budgetAssessment:copy(r.pricing.budgetAssessment),shoppingScopes:copy(r.pricing.shoppingScopes),coverage:{totalLineCount:1,eligibleLineCount:1,missingLineCount:0},lines:r.meals.flatMap(m=>m.dishes.flatMap(d=>d.ingredients.map((i,n)=>{const p=copy(i.pricing);p.unitPrice.chainId=id;return {mealNumber:m.mealNumber,recipeId:d.recipeId,lineIndex:n,ingredientKey:i.key,state:i.state,quantity:i.quantity,unit:i.unit,pricing:p};})))}));
 return {pricingVersion:r.pricingVersion,evaluatedAt:r.pricing.evaluatedAt,menuContextHash:r.pricing.menuContextHash,people:r.people,region:r.region,priceChannel:'RETAIL',budgetVnd:r.budgetVnd,currency:'VND',quality:'ESTIMATED',referenceOnly:true,branchApplicability:'UNVERIFIED',menu:common,chainResults,comparison:{status:ids.length===1?'SINGLE_CHAIN':'OVERLAPPING_RANGES',cheapestChainId:null,completeChainIds:ids.slice().sort(),dominance:[]}};
}
function setup(request=async()=>{}){
 let token='qa-token';const c=vm.createContext({URL,AbortController,window:{},getToken:()=>token,apiFetch:request,document:{addEventListener(){}},state:{view:'recommendations',authenticated:true},render(){},pageHeading:()=>'',esc:x=>String(x??'')});
 vm.runInContext(fs.readFileSync('js/core/chain-pricing.js','utf8'),c);
 vm.runInContext(fs.readFileSync('js/pages/recommendations.js','utf8'),c);
 return {c,api:c.window.FoodAIChainPricing,token:v=>token=v};
}
const registry=()=>({pricingVersion:'FC01_CHAIN_V1',region:'DN_PILOT',priceChannel:'RETAIL',evaluatedAt:menu().pricing.evaluatedAt,chains:['qa-a','qa-b'].map(id=>({id,name:'QA ONLY '+id,eligiblePriceCount:1,hasEligiblePrices:true}))});
test('shared UTF8 golden hash is independently pinned; fixture is never a shipped catalog',()=>{
 assert.equal(crypto.createHash('sha256').update(JSON.stringify(gold.canonicalMenuContext),'utf8').digest('hex'),gold.menuContextHash);
 assert.equal(JSON.parse(fs.readFileSync('../backend/src/main/resources/data/chain-registry.v1.json')).chains.length,0);
});
test('chain mode is explicit; strict chain generation validates and preserves legacy requests',()=>{
 const {c,api}=setup();assert.equal(api.generation(menu()),true);c.r=menu();assert.equal(vm.runInContext('validRecommendationResponse(r)',c),true);
 c.input={budgetVnd:'10000',people:'2',mealCount:'1',dishesPerMeal:'1',pricingMode:'CHAIN_REFERENCE_V1',chainId:'qa-a',priceChannel:'RETAIL',region:'DN_PILOT'};
 assert.equal(vm.runInContext('recommendationRequest(input).chainId',c),'qa-a');delete c.input.chainId;assert.throws(()=>vm.runInContext('recommendationRequest(input)',c));
 c.input.pricingMode='LEGACY_SCALAR';assert.equal(vm.runInContext('recommendationRequest(input).chainId',c),undefined);
});
test('chain responses reject missing permission, metadata, freshness and wrong chain/channel',()=>{
 const {api}=setup();for(const mutate of [r=>r.pricingVersion='bad',r=>r.pricing.menuContextHash=null,r=>r.pricing.branchApplicability='VERIFIED',r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.sources[0].permissionVerified=false,r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.chainId='qa-b',r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.priceScope.channel='ONLINE',r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.observedAt='2020-01-01T00:00:00Z',r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.validUntil=r.pricing.evaluatedAt]){const r=menu();mutate(r);assert.equal(api.generation(r),false);}
});
test('registry is opt-in, empty differs from unavailable; unsupported registry fails closed',async()=>{
 let calls=0;const f=setup(async()=>{calls++;return registry();});assert.equal(calls,0);assert.equal(await f.api.loadRegistry(),true);assert.equal(calls,1);
 for(const value of [ {...registry(),chains:[]}, {...registry(),chains:[registry().chains[0],registry().chains[0]]} ]){const x=setup(async()=>value);const ok=await x.api.loadRegistry();assert.equal(ok,value.chains.length===0);assert.equal(x.api.getSnapshot().registryStatus,value.chains.length===0?'empty':'error');}
 const unavailable=setup(async()=>{throw Object.assign(Error(),{status:503});});assert.equal(await unavailable.api.loadRegistry(),false);assert.equal(unavailable.api.getSnapshot().registryStatus,'error');
});
test('same-menu compare uses only references and preserves shopping projection without invented dish totals',async()=>{
 const calls=[];const f=setup(async(path,options)=>{calls.push({path,options});return path.includes('?')?registry():comparison();});
 await f.api.loadRegistry();assert.equal(await f.api.compare(menu(),['qa-a']),true);assert.equal(calls.length,2);
 const body=calls[1].options.body;assert.deepEqual(Object.keys(body.meals[0].dishes[0]),['recipeId']);assert.equal(body.menuContextHash,gold.menuContextHash);
 const projected=copy(f.api.forStores(menu(),'qa-a'));assert.equal(projected.pricing.chain.id,'qa-a');assert.deepEqual(projected.meals[0].dishes[0].steps,menu().meals[0].dishes[0].steps);assert.equal(projected.meals[0].dishes[0].pricing,null);assert.equal(projected.estimates.costVnd.total,null);
 const {createMealShoppingContext}=require('../js/core/meal-shopping-context.js');const shopping=createMealShoppingContext();assert.equal(shopping.replaceResult(projected),true);assert.equal(shopping.getShoppingSnapshot().menuInfo.pricing.chain.id,'qa-a');
});
test('compare rejects changed context, chain set, quantity, partial winner and fabricated dominance',()=>{
 const {api}=setup();assert.equal(api.validateComparison(comparison(),menu(),['qa-a'],'RETAIL'),true);
 for(const mutate of [r=>r.menuContextHash='b'.repeat(64),r=>r.chainResults[0].chain.id='qa-b',r=>r.menu[0].dishes[0].ingredients[0].quantity++,r=>r.chainResults[0].lines[0].quantity++,r=>r.chainResults[0].coverage.eligibleLineCount=0,r=>r.comparison.cheapestChainId='qa-a',r=>r.comparison.status='DETERMINATE',r=>r.comparison.dominance.push({cheaperChainId:'qa-a',otherChainId:'qa-b'})]){const r=comparison();mutate(r);assert.throws(()=>api.validateComparison(r,menu(),['qa-a'],'RETAIL'));}
 const r=comparison(menu(),['qa-a','qa-b']);assert.equal(api.validateComparison(r,menu(),['qa-b','qa-a'],'RETAIL'),true);r.comparison.status='DETERMINATE';r.comparison.cheapestChainId='qa-a';assert.throws(()=>api.validateComparison(r,menu(),['qa-a','qa-b'],'RETAIL'));
});
test('menu reset and token change discard late responses; no implicit regeneration or provider',async()=>{
 let resolve;const f=setup(()=>new Promise(r=>resolve=r));const pending=f.api.loadRegistry();f.api.clear();resolve(registry());assert.equal(await pending,false);assert.equal(f.api.getSnapshot().registry.length,0);
 const next=f.api.loadRegistry();f.token('other');resolve(registry());assert.equal(await next,false);assert.equal(f.api.getSnapshot().registry.length,0);
});
test('409 compare clears stale pricing and reports menu change',async()=>{
 const f=setup(async path=>{if(path.includes('?'))return registry();throw Object.assign(Error(),{status:409});});await f.api.loadRegistry();assert.equal(await f.api.compare(menu(),['qa-a']),false);assert.equal(f.api.getSnapshot().comparison,null);assert.match(f.api.getSnapshot().error,/Thực đơn đã thay đổi/);
});
test('actual chain handoff chooses comparison chain without regeneration, GPS or search',async()=>{
 const f=setup(async path=>path.includes('?')?registry():comparison(menu(),['qa-a','qa-b']));await f.api.loadRegistry();await f.api.compare(menu(),['qa-a','qa-b']);
 const {createMealShoppingContext}=require('../js/core/meal-shopping-context.js');f.c.window.FoodAIMealShopping=createMealShoppingContext();
 let filters,view;f.c.window.FoodAINearby={setFilters:x=>{filters=x;return true;}};f.c.navigate=x=>view=x;f.c.r=menu();f.c.target={dataset:{chainId:'qa-b'}};
 vm.runInContext('recommendationState.result=r; recommendationState.token=getToken()',f.c);
 assert.equal(await vm.runInContext("recommendationChainAction('chain-find-stores',target)",f.c),true);
 assert.equal(filters.chainId,'qa-b');assert.equal(filters.mode,'grocery');assert.equal(view,'nearby');
 assert.equal(f.c.window.FoodAIMealShopping.getShoppingSnapshot().menuInfo.pricing.chain.id,'qa-b');assert.equal(f.c.r.pricing.chain.id,'qa-a');
});
test('comparison rejects missing source permission and duplicate shopping references',()=>{
 const {api}=setup();for(const mutate of [r=>r.chainResults[0].shoppingScopes[0].rows[0].sourceRefs[0].permissionVerified=false,r=>r.chainResults[0].shoppingScopes[0].rows[0].contributingLines.push({...r.chainResults[0].shoppingScopes[0].rows[0].contributingLines[0]}),r=>r.chainResults[0].budgetAssessment.status='OVER_REFERENCE_BUDGET']){const r=comparison();mutate(r);assert.throws(()=>api.validateComparison(r,menu(),['qa-a'],'RETAIL'));}
});
