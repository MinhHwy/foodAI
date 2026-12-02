const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const source=fs.readFileSync(path.join(__dirname,'../js/core/cook-home.js'),'utf8');
const range={status:'COMPLETE',lower:100,reference:120,upper:140,knownLower:100,knownReference:120,knownUpper:140,missingIngredientCount:0,verificationStatus:'ESTIMATED',reasonCodes:[]};
function response(request){return {contractVersion:'COOK_HOME_V1',operation:'SEARCH',status:'UNVERIFIED_COST',request,catalogVersion:'QA_ONLY',evaluatedAt:'2026-11-30T12:00:00Z',meals:[],shopping:[],totals:{consumption:{base:range,reserve:range,estimatedTotal:range},purchase:{base:range,reserve:range,estimatedTotal:range},budget:{status:'WITHIN_ESTIMATE'}},notices:[]};}
function fixture(handler){let token='QA_ONLY',active=true;const calls=[];const c=vm.createContext({window:{},AbortController,setTimeout,clearTimeout});vm.runInContext(source,c);
 c.request=async(body,signal)=>{calls.push({body,signal});return handler(body,signal);};c.notify=()=>{};c.token=()=>token;c.active=()=>active;
 const service=vm.runInContext('createCookHome({request,notify,token,active})',c);service.change({region:'QA_ONLY'});
 return {service,c,calls,setToken:t=>token=t,setActive:v=>active=v};}
test('Cook request uses backend canonical snapshot; no legacy version fallback',async()=>{
 const f=fixture(body=>response(body));assert.equal(await f.service.recompute(true),true);assert.equal(f.calls.length,1);
 assert.equal(f.service.getSnapshot().result.totals.consumption.base.reference,120);
 const bad=fixture(body=>({...response(body),contractVersion:'REC04_V1'}));assert.equal(await bad.service.recompute(),false);assert.equal(bad.service.getSnapshot().result,null);
});
test('late response and session replacement cannot revive stale costs',async()=>{
 let finish;const f=fixture(()=>new Promise(r=>finish=r));const pending=f.service.recompute();f.service.change({people:'3'});finish(response(f.calls[0].body));await pending;assert.equal(f.service.getSnapshot().result,null);assert.equal(f.calls[0].signal.aborted,true);
 let done;const g=fixture(()=>new Promise(r=>done=r));const waiting=g.service.recompute();g.setToken('OTHER_QA');done(response(g.calls[0].body));await waiting;assert.equal(g.service.getSnapshot().result,null);
});
test('invalid reserve and echoed request mismatch are rejected',async()=>{
 const f=fixture(body=>response({...body,people:4}));assert.equal(await f.service.recompute(),false);
 f.service.change({reserveRate:'10'});assert.equal(await f.service.recompute(),false);assert.equal(f.calls.length,1);
});
test('shopping URLs preserve Unicode query and never send GPS, credentials or provider ID',()=>{
 const f=fixture(body=>response(body));for(const group of ['MEAT','VEGETABLES','SEAFOOD','STAPLES','GENERAL']){
  f.c.group=group;f.c.region='Đà Nẵng & / #?';const url=new URL(vm.runInContext('cookHomeShoppingUrl(group,region)',f.c));
  assert.equal(url.hostname,'www.google.com');assert.deepEqual([...url.searchParams.keys()].sort(),['api','query']);assert.ok(url.searchParams.get('query').endsWith(f.c.region));
 }
});
test('canonical backend golden snapshot drives Cook UI without recalculating costs',async()=>{
 const golden=JSON.parse(fs.readFileSync(path.join(__dirname,'../../backend/src/test/resources/cook-home-contract-fixtures.json'),'utf8'));
 const f=fixture(()=>structuredClone(golden));f.service.change({budgetVnd:'1000',allowUnverifiedCost:true});
 assert.equal(await f.service.recompute(true),true);assert.equal(f.service.getSnapshot().result.totals.consumption.base.reference,72);
 f.c.window.FoodAICookHome=f.service;
 f.c.esc=v=>String(v??'').replace(/[&<>"']/g,ch=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]));
 f.c.pageHeading=(title,text)=>`<h1>${title}</h1><p>${text}</p>`;
 f.c.button=(label,action)=>`<button type="button" data-action="${action}">${label}</button>`;
 f.c.emptyState=(ic,title,desc,cta='')=>`<div><h2>${title}</h2><p>${desc}</p>${cta}</div>`;
 f.c.fmtNumber=n=>String(Math.round(Number(n)));
 f.c.formatDecimalVi=n=>String(n);
 f.c.state={view:'cook-home',selectedCookDish:null,user:{id:1}};
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/pages/cook-home.js'),'utf8'),f.c);
 const emptyHtml=vm.runInContext('cookHomeView()',f.c);
 assert.match(emptyHtml,/Chưa chọn món để nấu/);assert.doesNotMatch(emptyHtml,/id="cook-home-form"/);
 f.c.state.selectedCookDish={
  recipeId:1,foodId:1,dishName:'QA recipe',people:2,pantryMap:{salt:{quantity:5,unit:'G'}},
  result:{
   recipeId:1,foodId:1,nameVi:'QA recipe',servings:2,
   ingredients:[{ingredientKey:'salt',ingredientId:42,nameVi:'Muối',requiredQuantity:10,toBuyQuantity:5,unit:'G'}],
   steps:[{instruction:'Nấu chín'}],
   costData:{
    consumption:{lower:72,upper:72,status:'COMPLETE',verificationStatus:'ESTIMATED'},
    purchase:{lower:100,upper:120,status:'COMPLETE',verificationStatus:'ESTIMATED'}
   }
  }
 };
 const html=vm.runInContext('cookHomeView()',f.c);
 assert.match(html,/72 đ/);assert.match(html,/100 – 120 đ/);assert.match(html,/Chi phí ước tính/);assert.match(html,/QA recipe/);assert.match(html,/data-cook-pantry-key="salt"/);
 assert.doesNotMatch(html,/Pantry JSON|origin=|apiKey=/);
});
test('Cook UI integrates Eat Out directly on recommended dishes with region, ESTIMATED/UNKNOWN and Google Maps URL',async()=>{
 const golden=JSON.parse(fs.readFileSync(path.join(__dirname,'../../backend/src/test/resources/cook-home-contract-fixtures.json'),'utf8'));
 golden.request.region='Đà Nẵng';
 const f=fixture(()=>structuredClone(golden));f.service.change({budgetVnd:'1000',region:'Đà Nẵng',allowUnverifiedCost:true});
 assert.equal(await f.service.recompute(true),true);
 const eatOutCore=require('../js/core/eat-out.js');
 const eatOutRaw=JSON.parse(fs.readFileSync(path.join(__dirname,'../data/eat-out-prices.v1.json'),'utf8'));
 const validEo=eatOutCore.validateEatOutPriceCatalog(eatOutRaw);
 f.c.window.FoodAICookHome=f.service;
 f.c.window.FoodAIEatOut={...eatOutCore,getCachedCatalog:()=>validEo,loadEatOutPrices:async()=>validEo};
 f.c.esc=v=>String(v??'').replace(/[&<>"']/g,ch=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[ch]));
 f.c.pageHeading=(title,text)=>`<h1>${title}</h1><p>${text}</p>`;
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/pages/cook-home.js'),'utf8'),f.c);
 const htmlKnown=vm.runInContext("cookHomeDishEatOutHtml({title:'Phở bò',foodId:39},'Đà Nẵng')",f.c);
 const htmlUnknown=vm.runInContext("cookHomeDishEatOutHtml({title:'QA recipe',foodId:999},'Đà Nẵng')",f.c);
 assert.match(htmlKnown,/35\.000–70\.000 VND \/ 1 tô · ESTIMATED/);
 assert.match(htmlUnknown,/UNKNOWN \(chưa có giá ăn ngoài tham khảo\)/);
 assert.match(htmlKnown,/https:\/\/www\.google\.com\/maps\/search\/\?api=1&amp;query=qu%C3%A1n%20Ph%E1%BB%9F%20b%C3%B2%20%C4%90%C3%A0%20N%E1%BA%B5ng/);
 assert.doesNotMatch(htmlKnown+htmlUnknown,/\/api\/v1\/places\/nearby/);
});
