const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const {createMealShoppingContext} = require('../js/core/meal-shopping-context.js');
const read = file => fs.readFileSync(require('node:path').join(__dirname, '../js', file), 'utf8');
// Synthetic recipe/price values are fixtures only, never sent to a database.
const ingredient = (unit='G') => ({key:'qa',name:'QA <ingredient>',quantity:125,unit,state:'RAW',ingredientSource:null,nutritionSource:null,priceSource:null});
const dish = title => ({title,servings:3,ingredients:['G','KG','ML','L','PIECE'].map(ingredient),steps:['QA instruction'],recipeSource:{source:'draft; not kitchen-tested',sourceUrl:'javascript:alert(1)',permissionVerified:true},estimates:{metrics:{kcal:{status:'UNKNOWN',total:null},costVnd:{status:'PARTIAL',total:null}}}});
const menu = () => ({status:'UNVERIFIED_COST',dataStatus:'UNKNOWN',notices:['REFERENCE_PRICES_NOT_STORE_QUOTES'],meals:[{mealNumber:1,dishes:[dish('Same title'),dish('Second dish')]},{mealNumber:1,dishes:[dish('Same title')]}]});
test('REC04 scoped server costs survive projection and clear with session context',()=>{
 const f=JSON.parse(fs.readFileSync(require('node:path').join(__dirname,'fixtures/rec04-pricing.json'),'utf8')).uncertain;
 const c=createMealShoppingContext();assert.equal(c.replaceResult(f),true);
 assert.equal(c.getShoppingSnapshot().serverPricing.scope,'ALL_MENU');
 assert.equal(c.getShoppingSnapshot().serverPricing.cost.upper,4000);
 const revision=c.getSnapshot().revision;assert.equal(c.select(revision,0),true);
 assert.equal(c.getShoppingSnapshot().serverPricing.scope,'MEAL');
 assert.equal(c.getSnapshot().meal.dishes[0].ingredients[0].pricing.basis,'PURCHASE_MASS_ESTIMATE');
 c.clear();assert.equal(c.getShoppingSnapshot().serverPricing,null);assert.equal(c.getSnapshot().mealCount,0);
 assert.equal(c.select(revision,0),false);
});

test('DATA05 optional valid subtotals survive menu and dish projection without manufacturing totals',()=>{
 const c=createMealShoppingContext(),m=menu();m.estimates={kcal:{status:'PARTIAL',total:null,knownSubtotal:0}};
 m.meals[0].dishes[0].estimates.metrics.kcal={status:'PARTIAL',total:null,knownSubtotal:12.5};
 assert.equal(c.replaceResult(m),true);assert.equal(c.getShoppingSnapshot().menuInfo.metrics.kcal.knownSubtotal,0);
 c.select(c.getSnapshot().revision,0);assert.equal(c.getSnapshot().meal.dishes[0].metrics.kcal.knownSubtotal,12.5);
 assert.equal(c.getSnapshot().meal.dishes[0].metrics.kcal.total,null);
});
test('DATA05 malformed or UNKNOWN-known subtotals reject and clear old context',()=>{
 for(const value of ['12',-1,Infinity,NaN]) {
  const c=createMealShoppingContext(),m=menu();assert.equal(c.replaceResult(menu()),true);
  m.meals[0].dishes[0].estimates.metrics.kcal={status:'PARTIAL',total:null,knownSubtotal:value};
  assert.equal(c.replaceResult(m),false);assert.equal(c.getSnapshot().mealCount,0);
 }
 const c=createMealShoppingContext(),m=menu();m.estimates={kcal:{status:'UNKNOWN',total:null,knownSubtotal:0}};
 assert.equal(c.replaceResult(m),false);
});

test('U1 revision/index select same-name meals independently, with strict bounds',()=>{
 const c=createMealShoppingContext();assert.equal(c.replaceResult(menu()),true);const r=c.getSnapshot().revision;
 for(const i of [-1,2,0.1,'0',null,NaN,Infinity])assert.equal(c.select(r,i),false);
 assert.equal(c.select(r,1),true);assert.equal(c.getSnapshot().meal.dishes.length,1);
 assert.equal(c.select(r,0),true);assert.equal(c.getSnapshot().meal.dishes.length,2);
 c.replaceResult(menu());assert.equal(c.select(r,0),false);assert.equal(c.getSnapshot().meal,null);
});
test('U2 snapshot preserves exact per-dish quantities, units, servings, nullable metrics and provenance',()=>{
 const c=createMealShoppingContext(), m=menu();c.replaceResult(m);c.select(c.getSnapshot().revision,0);
 const s=c.getSnapshot();assert.equal(s.meal.dishes.length,2);
 for(const d of s.meal.dishes){assert.equal(d.servings,3);assert.deepEqual(d.ingredients.map(i=>i.unit),['G','KG','ML','L','PIECE']);assert.ok(d.ingredients.every(i=>i.quantity===125));assert.equal(d.metrics.kcal.total,null);assert.equal(d.metrics.costVnd.status,'PARTIAL');}
 assert.equal(s.meal.dishes[0].recipeSource.source,'draft; not kitchen-tested');
 m.meals[0].dishes[0].ingredients[0].quantity=999;s.meal.dishes[0].ingredients[0].quantity=888;
 assert.equal(c.getSnapshot().meal.dishes[0].ingredients[0].quantity,125);
});
test('U4 invalid meals leave no stale/partial selection, no unknown payload fields retained',()=>{
 for(const change of [m=>m.meals=[],m=>m.meals[0].dishes=[],m=>m.meals[0].dishes[0].ingredients=[],m=>m.meals[0].dishes[0].ingredients[0].quantity=null,m=>m.meals[0].dishes[0].ingredients[0].unit='CUP',m=>m.meals[0].dishes[0].recipeSource.source=123,m=>m.meals[0].dishes[0].estimates.metrics.kcal={status:'COMPLETE',total:null}]){
  const c=createMealShoppingContext();c.replaceResult(menu());c.select(c.getSnapshot().revision,0);const m=menu();change(m);assert.equal(c.replaceResult(m),false);assert.equal(c.getSnapshot().meal,null);
 }
 const c=createMealShoppingContext(),m=menu();m.jwt='qa-forbidden';m.latitude=10;m.meals[0].dishes[0].longitude=106;
 c.replaceResult(m);c.select(c.getSnapshot().revision,0);assert.doesNotMatch(JSON.stringify(c.getSnapshot()),/qa-forbidden|latitude|longitude|jwt/);
});

function fixture(post) {
 const handlers={}, winHandlers={}, locationListeners=[];
 const calls={gps:0,places:0,consent:0,map:0,clear:0,focus:0};let token='qa-token';
 const loc={status:'idle',position:null,error:null};
 const app={innerHTML:'',addEventListener:(n,f)=>handlers[n]=f,querySelector:()=>null,querySelectorAll:()=>[]};
 const file={addEventListener(){}};
 const document={addEventListener(){},querySelector:()=>null,querySelectorAll:()=>[],getElementById:()=>null};
 const c=vm.createContext({URL,AbortController,document,app,fileInput:file,cameraFileInput:file,
  FormData:class{constructor(form){return Object.entries(form.data)[Symbol.iterator]();}},
  window:{addEventListener:(n,f)=>(winHandlers[n]??=[]).push(f),scrollTo(){},
   FoodAIApi:{postJson:post??(async()=>menu())},FoodAINearbyMap:{mount(){calls.map++;},destroy(){},focus(){}},
   FoodAILocation:{getSnapshot:()=>loc,subscribe:f=>locationListeners.push(f),clear(){calls.clear++;Object.assign(loc,{status:'idle',position:null});locationListeners.forEach(f=>f());},requestCurrentPosition(){calls.gps++;}}},
  getToken:()=>token,setToken:v=>token=v,state:{authenticated:true,view:'recommendations'},history:{replaceState(){}},
  apiFetch:async()=>{calls.places++;return {distanceType:'STRAIGHT_LINE',places:[]};},
  icon:()=>'',pageHeading:(t,d)=>`<h1>${t}</h1><p>${d}</p>`,appShell:x=>x,
  esc:v=>String(v??'').replace(/[&<>"']/g,x=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[x])),
  stopRecognitionPolling(){},stopWebcamStream(){},loadCatalog(){},loadDashboard(){},loadDiaryForDate(){},
  authView:()=>'<p>Login</p>',diaryView:()=>'<p>Diary</p>',showToast(){},dashboardView:()=>'<p>Dashboard</p>'
 });
 for(const file of ['core/meal-shopping-context.js','core/nearby-places.js','pages/recommendations.js','pages/nearby.js','router.js','events.js'])vm.runInContext(read(file),c);
 const run=s=>vm.runInContext(s,c);
 run('initializeEvents(); recommendationState.token = getToken()');
 return {c,calls,loc,handlers,winHandlers,run,app,locationListeners,setToken:t=>token=t,
  async load(){c.form={data:{budgetVnd:'100000',people:'3',mealCount:'2',dishesPerMeal:'1'},elements:{allowUnverifiedCost:{checked:true}}};await run('submitRecommendation(form)');},
  click(action,index=0,revision=run('window.FoodAIMealShopping.getSnapshot().revision')){
   const target={dataset:{action,mealIndex:String(index),mealRevision:String(revision)},closest:()=>target};
   return handlers.click({target,isTrusted:true});
  }};
}
test('U3 response selection is independent of unsent form and replaced before invalid submit',async()=>{
 const f=fixture();await f.load();
 f.c.state.selectedCookDish={
  recipeId:101,foodId:5,dishName:'Phở bò',people:3,
  result:{recipeId:101,foodId:5,nameVi:'Phở bò',servings:3,ingredients:[{ingredientKey:'beef',ingredientId:1,nameVi:'Thịt bò',requiredQuantity:200,toBuyQuantity:125,unit:'G'}],steps:[]}
 };
 f.run("recommendationState.input.people='20'");
 await f.handlers.click({target:{closest:()=>({dataset:{action:'cook-home-find-stores'}})},isTrusted:true});
 assert.equal(f.c.state.view,'nearby');
 assert.equal(f.c.state.cookHomeShoppingHandoff.ingredients[0].toBuyQuantity,125);
 assert.doesNotMatch(f.app.innerHTML,/2500 G|0 kcal|0 đ/);
 const r=f.run('window.FoodAIMealShopping.getSnapshot().revision');f.c.form.data.people='0';await f.run('submitRecommendation(form)');
 assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);
 assert.equal(f.run(`selectRecommendationMeal(${r},0)`),false);
});
test('U5 actual click handoff sets grocery without GPS, provider requests or consent',async()=>{
 const f=fixture();await f.load();f.run("window.FoodAINearby.setFilters({mode:'restaurant'})");
 await f.click('meal-select',1);await f.click('meal-find-stores',1);
 assert.equal(f.c.state.view,'nearby');assert.equal(f.run('window.FoodAINearby.getSnapshot().mode'),'grocery');
 assert.equal(f.run('window.FoodAINearby.getSnapshot().consent'),false);assert.equal(f.calls.gps,0);assert.equal(f.calls.places,0);
 assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal.dishes.length'),1);
 const html=f.run('nearbyMealShoppingPanel()');assert.match(html,/draft; not kitchen-tested/);assert.match(html,/Chưa xác minh cửa hàng/);assert.match(html,/QA &lt;ingredient&gt;/);assert.doesNotMatch(html,/href="javascript:/);
});
test('U4 standalone/reload and restaurant do not show stale meal as restaurant menu',async()=>{
 const f=fixture();assert.match(f.run('nearbyMealShoppingPanel()'),/Chưa chọn bữa/);
 await f.load();await f.click('meal-find-stores',0);f.run("window.FoodAINearby.setFilters({mode:'restaurant'})");assert.equal(f.run('nearbyMealShoppingPanel()'),'');
 f.run("window.FoodAINearby.setFilters({mode:'grocery'})");assert.match(f.run('nearbyMealShoppingPanel()'),/125 G/);
 assert.match(fixture().run('nearbyMealShoppingPanel()'),/Chưa chọn bữa/);
});
test('U6 destination-only bounds and hostile source escaping reuse existing helper',()=>{
 const f=fixture();
 for(const latitude of [null,undefined,NaN,Infinity,'10',91,-91]){f.c.poi={latitude,longitude:106};assert.equal(f.run('placeDirectionsUrl(poi)'),null);}
 f.c.poi={latitude:10.77,longitude:106.69,jwt:'forbidden',ingredients:['secret']};
 const u=new URL(f.run('placeDirectionsUrl(poi)'));assert.equal(u.hostname,'www.google.com');assert.deepEqual([...u.searchParams.keys()],['api','destination','travelmode']);
 assert.doesNotMatch(f.run("recommendationSource({source:'<img>',sourceUrl:'javascript:alert(1)'})"),/<img>|href=/);
});
test('U7 token replacement/action, logout and exit clear context; recipe survives location clear only',async()=>{
 for(const action of ['token','logout','exit','clear','revoke','expiry']){
  const f=fixture();await f.load();await f.click('meal-find-stores',0);
  if(action==='token'){f.setToken('qa-new-token');f.run('render()');}
  if(action==='logout')await f.click('logout');
  if(action==='exit')f.run("navigate('diary')");
  if(action==='clear'||action==='expiry')f.c.window.FoodAILocation.clear();
  if(action==='revoke')f.run('window.FoodAINearby.setConsent(false)');
  assert.equal(!!f.run('window.FoodAIMealShopping.getSnapshot().meal'),['clear','revoke','expiry'].includes(action));
  assert.equal(f.calls.places,0);assert.equal(f.calls.gps,0);
 }
 const f=fixture();await f.load();await f.click('meal-select');f.setToken('replacement');await f.click('meal-find-stores');assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);
});
test('U3 returning to recommendations permits a fresh explicit selection without reviving old selection',async()=>{
 const f=fixture();await f.load();
 f.c.state.selectedCookDish={
  recipeId:101,foodId:5,dishName:'Phở bò',people:1,
  result:{recipeId:101,foodId:5,nameVi:'Phở bò',servings:1,ingredients:[{ingredientKey:'beef',nameVi:'Thịt bò',requiredQuantity:150,toBuyQuantity:100,unit:'G'}],steps:[]}
 };
 await f.handlers.click({target:{closest:()=>({dataset:{action:'cook-home-find-stores'}})},isTrusted:true});
 assert.equal(f.c.state.cookHomeShoppingHandoff.recipeId,101);
 const old=f.run('window.FoodAIMealShopping.getSnapshot().revision');
 f.run("navigate('diary'); navigate('recommendations')");
 assert.equal(f.c.state.cookHomeShoppingHandoff,null);
 assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);
 assert.equal(f.run(`selectRecommendationMeal(${old},0)`),false);
 f.c.state.selectedCookDish={
  recipeId:202,foodId:6,dishName:'Bún chả',people:2,
  result:{recipeId:202,foodId:6,nameVi:'Bún chả',servings:2,ingredients:[{ingredientKey:'pork',nameVi:'Thịt heo',requiredQuantity:250,toBuyQuantity:250,unit:'G'}],steps:[]}
 };
 await f.handlers.click({target:{closest:()=>({dataset:{action:'cook-home-find-stores'}})},isTrusted:true});
 assert.equal(f.c.state.cookHomeShoppingHandoff.recipeId,202);
});
test('U3/U7 late result after reset/token change cannot repopulate context',async()=>{
 for(const changedToken of [false,true]){
  let resolve;const f=fixture(()=>new Promise(r=>resolve=r));const pending=f.load();
  if(changedToken){f.setToken('qa-changed');f.run('render()');}else f.run('resetRecommendations()');
  resolve(menu());await pending;assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);assert.equal(f.run('recommendationState.result'),null);
 }
});
test('U7 recommendation 401 clears meal/location and preserves honest error',async()=>{
 const f=fixture(async()=>{throw {status:401};});await f.load();assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);assert.ok(f.calls.clear>0);assert.match(f.run('recommendationState.error'),/hết hạn/);
});
test('U8 partial panel updates do not replace map DOM; no extra subscriptions on render',async()=>{
 const f=fixture();await f.load();await f.click('meal-find-stores');
 const slots={};for(const key of ['controls','results','availability','attribution'])slots[key]={scrollTop:0,querySelector:()=>null,innerHTML:''};
 const map={hidden:true},tile={textContent:''},meal={innerHTML:''};let mounts=0;
 const subscriptions=f.locationListeners.length;
 f.c.document.querySelector=s=>s==='.nearby-page'?{querySelector:s=>slots[s.match(/="(.*?)"/)?.[1]]||null}:s==='[data-meal-shopping-slot]'?meal:null;
 f.c.document.getElementById=id=>id==='nearby-map'?map:tile;
 f.c.window.FoodAINearbyMap.mount=()=>mounts++;
 for(let i=0;i<3;i++)assert.equal(f.run('updateNearbyView()'),true);
 assert.match(meal.innerHTML,/125 G/);assert.equal(f.c.document.getElementById('nearby-map'),map);assert.equal(mounts,3);assert.equal(f.calls.places,0);assert.equal(f.locationListeners.length,subscriptions);
});
test('U7 pagehide clears meal with existing location lifecycle handler',async()=>{
 const f=fixture();await f.load();await f.click('meal-find-stores');
 // Load the actual bootstrap; initializeApp is suppressed to avoid auth/network setup.
 const script=read('script.js').replace('initializeApp();','');
 f.c.document.querySelector=s=>s==='#app'?f.app:s==='#food-file'||s==='#camera-file'?{addEventListener(){}}:null;
 vm.runInContext(script,f.c);f.winHandlers.pagehide.forEach(fn=>fn());
 assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);assert.ok(f.calls.clear>0);
});

for(const change of ['replacement','removal','clear'])test('H1 storage '+change+' immediately clears session data and rejects late local result without forced render',async()=>{
 const f=fixture();await f.load();await f.click('meal-find-stores');
 f.loc.status='success';f.loc.position={latitude:10,longitude:106,accuracy:30};
 f.run('window.FoodAINearby.setConsent(true)');
 let release,localCalls=0,providerCalls=0;
 f.c.window.FoodAILocalStores={request:()=>{localCalls++;return new Promise(resolve=>release=resolve);}};
 f.c.apiFetch=()=>{providerCalls++;throw Error('Unexpected provider request in local test');};
 const pending=f.run('window.FoodAINearby.search({userInitiated:true})');
 assert.equal(localCalls,1);assert.equal(providerCalls,0);assert.equal(typeof release,'function');
 const storage={};f.c.window.localStorage=storage;
 f.c.document.querySelector=s=>s==='#app'?f.app:s==='#food-file'||s==='#camera-file'?{addEventListener(){}}:null;
 vm.runInContext(read('script.js').replace('initializeApp();',''),f.c);
 f.setToken(change==='replacement'?'qa-new-session':null);
 assert.ok(f.winHandlers.storage,'bootstrap must subscribe storage');
 f.winHandlers.storage.forEach(fn=>fn({key:change==='clear'?null:'foodai-token',storageArea:storage}));
 assert.equal(f.run('window.FoodAIMealShopping.getSnapshot().meal'),null);
 assert.equal(f.loc.position,null);assert.equal(f.run('window.FoodAINearby.getSnapshot().consent'),false);
 assert.equal(f.c.state.authenticated,false);assert.equal(f.c.state.view,'auth-login');
 release({distanceType:'STRAIGHT_LINE',places:[{id:'old',latitude:10,longitude:106,distanceMeters:0}]});await pending;
 assert.equal(f.run('window.FoodAINearby.getSnapshot().places.length'),0);
 assert.equal(f.calls.gps,0);assert.equal(providerCalls,0);
});

function shoppingMenu(lines) {
 const result=menu();result.people=3;result.mealCount=2;result.region='QA-REGION';
 result.meals=lines.map(ingredients=>({mealNumber:1,dishes:[{...dish('Same title'),ingredients}]}));
 return result;
}
const amount=(quantity,unit='G',extra={})=>({...ingredient(unit),quantity,...extra});
test('REC03 U1 all/meal scopes use revision/index, retain legacy snapshot and immutable input',()=>{
 const c=createMealShoppingContext(),input=shoppingMenu([[amount(100)],[amount(250)]]);
 assert.equal(c.replaceResult(input),true);const legacy=c.getSnapshot(),r=legacy.revision;
 assert.deepEqual(Object.keys(legacy),['revision','mealCount','selectedIndex','meal','notices','dataStatus']);
 assert.equal(c.getShoppingSnapshot().scope,'all');assert.equal(c.getShoppingSnapshot().rows[0].quantity,'350');
 assert.equal(c.setShoppingScope(r,'meal'),false);assert.equal(c.setShoppingScope(r,'invalid'),false);
 assert.equal(c.select(r,1),true);assert.equal(c.getShoppingSnapshot().rows[0].quantity,'250');
 const selected=c.getSnapshot();assert.equal(c.setShoppingScope(r,'all'),true);assert.deepEqual(c.getSnapshot(),selected);
 input.meals[0].dishes[0].ingredients[0].quantity=9999;
 const s=c.getShoppingSnapshot();s.rows[0].contributors[0].quantity=9999;
 assert.equal(c.getShoppingSnapshot().rows[0].quantity,'350');assert.equal(c.getShoppingSnapshot().rows[0].contributors[0].quantity,100);
 assert.equal(c.getShoppingSnapshot().menuInfo.people,3);
});
test('REC03 U2 decimal addition and exact compatible conversion produce JSON-safe strings',()=>{
 for(const [lines,expected,unit] of [
  [[amount(.1),amount(.2)],'0.3','G'],[[amount(.001,'KG'),amount(.2)],'1.2','G'],
  [[amount(.1,'L'),amount(.2,'ML')],'100.2','ML'],[[amount(1e-7),amount(2e-8)],'0.00000012','G'],
  [[amount(1e21),amount(1)],'1000000000000000000001','G'],[[amount(2,'PIECE'),amount(3,'PIECE')],'5','PIECE']]) {
  const c=createMealShoppingContext();assert.equal(c.replaceResult(shoppingMenu([lines])),true);
  const s=c.getShoppingSnapshot();assert.equal(s.rows.length,1);assert.equal(s.rows[0].quantity,expected);assert.equal(s.rows[0].unit,unit);
  assert.doesNotThrow(()=>JSON.stringify(s));
 }
});
test('REC03 U2 identity, raw/cooked/unknown and dimensions never merge by display name',()=>{
 const c=createMealShoppingContext();c.replaceResult(shoppingMenu([[
  amount(1),amount(1,'G',{state:'COOKED'}),amount(1,'G',{state:'UNKNOWN'}),
  amount(1,'ML'),amount(1,'PIECE'),amount(1,'G',{key:'other'})]]));
 assert.equal(c.getShoppingSnapshot().rows.length,6);
 assert.ok(c.getShoppingSnapshot().rows.every(r=>r.quantity==='1'&&!r.conflict));
});
test('REC03 U3 conflicting sources/names remain separate with every contributor and source date',()=>{
 const c=createMealShoppingContext(),ref={source:'QA',externalId:'reference-a',updatedAt:'2026-11-01',permissionVerified:true};
 c.replaceResult(shoppingMenu([[amount(1),amount(2),amount(3,'G',{ingredientSource:ref}),amount(4,'G',{name:'Other label'})]]));
 const s=c.getShoppingSnapshot();assert.deepEqual(s.rows.map(r=>r.quantity),['3','3','4']);assert.ok(s.rows.every(r=>r.conflict));
 assert.equal(s.rows[0].contributors.length,2);assert.equal(s.rows[1].contributors[0].ingredientSource.updatedAt,'2026-11-01');
 assert.equal(s.rows[0].contributors[0].priceSource,null);assert.equal(s.rows[0].contributors[0].mealIndex,0);
});
test('REC03 U3 invalid quantities/identity/unit or menu totals clear both projections, never skip lines',()=>{
 for(const bad of [amount(0),amount(-1),amount(NaN),amount(Infinity),amount(1,'CUP'),amount(1,'G',{key:''}),amount(1,'G',{name:' '})]){
  const c=createMealShoppingContext();c.replaceResult(shoppingMenu([[amount(1)]]));
  assert.equal(c.replaceResult(shoppingMenu([[amount(1),bad]])),false);assert.equal(c.getShoppingSnapshot().rows.length,0);assert.equal(c.getSnapshot().mealCount,0);
 }
 const c=createMealShoppingContext(),input=shoppingMenu([[amount(1)]]);input.estimates={costVnd:{status:'PARTIAL',total:1}};
 assert.equal(c.replaceResult(input),false);assert.equal(c.getShoppingSnapshot().menuInfo,null);
});
test('REC03 U3 clear/new result rejects stale scope actions and forgets all response metadata',()=>{
 const c=createMealShoppingContext();c.replaceResult(shoppingMenu([[amount(1)],[amount(2)]]));const r=c.getSnapshot().revision;
 c.select(r,1);c.replaceResult(shoppingMenu([[amount(4)]]));assert.equal(c.setShoppingScope(r,'meal'),false);
 assert.equal(c.getShoppingSnapshot().scope,'all');assert.equal(c.getShoppingSnapshot().rows[0].quantity,'4');
 c.clear();assert.equal(c.getShoppingSnapshot().rows.length,0);assert.equal(c.getShoppingSnapshot().menuInfo,null);assert.equal(c.getSnapshot().selectedIndex,null);
});

test('REC03 U6 real handoff uses all scope; legacy meal click narrows it; Eat Out never grants consent',async()=>{
 const f=fixture();await f.load();
 const revision=f.run('window.FoodAIMealShopping.getSnapshot().revision');
 assert.equal(f.run(`openShoppingFoodStores(${revision})`),true);
 assert.match(f.app.innerHTML,/Toàn bộ menu/);assert.equal(f.run('window.FoodAIMealShopping.getShoppingSnapshot().scope'),'all');
 assert.equal(f.calls.gps,0);assert.equal(f.calls.places,0);
 f.run("navigate('recommendations')");await f.click('meal-find-stores',1);
 assert.equal(f.run('window.FoodAIMealShopping.getShoppingSnapshot().scope'),'meal');assert.match(f.app.innerHTML,/Bữa đã chọn/);
 assert.equal(f.run(`setRecommendationShoppingScope(${revision-1},'all')`),false);
 f.run("navigate('recommendations');openRecommendationEatOut()");
 assert.equal(f.run('window.FoodAINearby.getSnapshot().mode'),'restaurant');assert.doesNotMatch(f.app.innerHTML,/Danh sách nguyên liệu cần mua/);
 assert.equal(f.calls.gps,0);assert.equal(f.calls.places,0);
});

test('REC03 U6 delegated shopping controls reject stale/hostile scope and handoff the displayed list',async()=>{
 const f=fixture(async()=>shoppingMenu([[amount(100)],[amount(250)]]));await f.load();
 const revision=f.run('window.FoodAIMealShopping.getSnapshot().revision');
 assert.equal(f.run(`setRecommendationShoppingScope(${revision},'all')`),true);
 assert.equal(f.run(`setRecommendationShoppingScope(${revision-1},'meal')`),false);
 assert.equal(f.run(`setRecommendationShoppingScope(${revision},'bad"]')`),false);
 assert.equal(f.run('window.FoodAIMealShopping.getShoppingSnapshot().scope'),'all');
 f.c.state.selectedCookDish={
  recipeId:202,foodId:6,dishName:'Bún chả',people:2,
  result:{recipeId:202,foodId:6,nameVi:'Bún chả',servings:2,ingredients:[{ingredientKey:'pork',nameVi:'Thịt heo',requiredQuantity:350,toBuyQuantity:250,unit:'G'}],steps:[]}
 };
 await f.handlers.click({target:{closest:()=>({dataset:{action:'cook-home-find-stores'}})},isTrusted:true});
 assert.equal(f.c.state.view,'nearby');
 assert.equal(f.c.state.cookHomeShoppingHandoff.ingredients[0].toBuyQuantity,250);
 assert.equal(f.calls.gps,0);assert.equal(f.calls.places,0);assert.equal(f.run('window.FoodAINearby.getSnapshot().consent'),false);
 f.run("navigate('recommendations')");f.setToken('qa-replacement');f.run('render()');
 assert.equal(f.c.state.cookHomeShoppingHandoff,null);
 assert.equal(f.run('window.FoodAIMealShopping.getShoppingSnapshot().rows.length'),0);
});
