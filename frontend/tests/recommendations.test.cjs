const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
function context(post = async () => ({status:'NO_ELIGIBLE_RECIPES',meals:[]})) {
 const c = vm.createContext({URL,AbortController,FormData: class {constructor(form) {return Object.entries(form.data)[Symbol.iterator]();}},document:{addEventListener(){}},window:{FoodAIApi:{postJson:post}},getToken:()=> 'jwt',state:{view:'recommendations'},render(){},pageHeading:()=>'',esc:v=>String(v ?? '').replaceAll('<','&lt;').replaceAll('"','&quot;')});
 vm.runInContext(fs.readFileSync('js/pages/recommendations.js','utf8'),c); return c;
}
const run = (c,s)=>vm.runInContext(s,c);
const valid = {budgetVnd:'100000',people:'2',mealCount:'1',dishesPerMeal:'1'};

function imageContext() {
 const c=context();
 for(const file of ['js/shared/media-config.js','js/shared/components.js']) run(c,fs.readFileSync(file,'utf8'));
 return c;
}
test('shared resolver preserves API images keys names identity and one-time error fallback',()=>{
 const c=imageContext();
 for(const imageId of ['https://example.invalid/food.jpg','images/existing.jpg','/images/existing.jpg']){
  c.d={nameVi:'Bánh xèo',imageId,foodId:22,recipeId:999,cookHomeAvailable:true};
  const html=run(c,'renderNextMealDishCard(d)');
  assert.ok(html.includes(`src="${imageId}"`));
  assert.match(html,/data-food-id="22" data-recipe-id="999"/);
 }
 for(const d of [{nameVi:'Bánh xèo [chưa thử bếp]',imageId:'opaque-id'}, {nameVi:'Món thử',canonicalKey:'banh_xeo'}, {nameVi:'Món chưa có ảnh đúng xyz'}]){
  c.d=d;
  const html=run(c,'renderNextMealDishCard(d)');
  assert.ok(html.includes(`src="${run(c,'esc(foodImageSrc(d))')}"`));
 }
 c.d={nameVi:'Bánh xèo'};
 const html=run(c,'renderNextMealDishCard(d)');
 const handler=html.match(/onerror="([^"]+)"/)[1];
 let writes=0; const classes=new Set();
 const img={dataset:{},classList:{add(x){classes.add(x);}},set src(v){writes++;assert.equal(v,'images/food-placeholder.svg');}};
 const onerror=new Function(handler);onerror.call(img);onerror.call(img);
 assert.equal(writes,1);assert.ok(classes.has('is-placeholder'));
 c.d={nameVi:'Món chưa có ảnh đúng xyz'};
 assert.match(run(c,'renderNextMealDishCard(d)'),/class="is-placeholder"/);
});
for(const name of ['Bánh bao nhân thịt','Ba chỉ kho dứa','Bánh xèo']) {
 for(const discovery of [false,true]) test(`shared images ${name} ${discovery?'Discovery':'Main'}`,()=>{
  const c=imageContext();c.d={nameVi:name,foodId:null,recipeId:999,imageId:null};
  const expected=run(c,'foodImageSrc(d)');assert.notEqual(expected,'images/food-placeholder.svg');
  const html=run(c,`renderNextMealDishCard(d,${discovery})`);
  assert.ok(html.includes(`src="${run(c,'esc(foodImageSrc(d))')}"`));
  assert.doesNotMatch(html,/class="is-placeholder"/);
 });
}
test('regression Discovery reuses main grid and missing images use a contained placeholder',()=>{
 const c=context();
 run(c,"nextMealState.result={dishes:[],discoveryDishes:[{foodId:32,recipeId:64,nameVi:'Cơm gà',cookHomeAvailable:true}],notices:[]}");
 assert.match(run(c,'nextMealSectionHtml()'),/next-meal-discovery[^]*class="next-meal-grid"/);
 c.d={nameVi:'Món',cookHomeAvailable:true};
 assert.match(run(c,'renderNextMealDishCard(d)'),/is-placeholder/);
});
test('regression each mode keeps its own budget warning without claiming an unknown total',()=>{
 const c=context();c.dish={costData:{consumption:{status:'UNKNOWN',lower:null,upper:null}},budgetAssessment:{status:'UNKNOWN'},eatOutBudgetAssessment:{status:'ESTIMATED_MAY_EXCEED'},estimatedEatOutPriceVnd:{min:40000,max:120000,currency:'VND'}};
 const html=run(c,'recommendationDishCosts(dish)');
 assert.match(html,/Chưa đủ dữ liệu xác nhận ngân sách/);assert.match(html,/Ước tính có thể vượt ngân sách/);
 assert.doesNotMatch(html,/Ước tính trong ngân sách/);
 const css=fs.readFileSync('css/pages/recommendations.css','utf8');
 assert.match(css,/\.next-meal-grid \.bento-dish-photo img\.is-placeholder\s*\{[^}]*object-fit:\s*contain/);
});
const rec04Fixtures = JSON.parse(fs.readFileSync('tests/fixtures/rec04-pricing.json','utf8'));

test('FE-CARD-PRICE AC1 AC2 AC4 shows serving costs, rounds VND and preserves purchase data',()=>{
 const c=context();c.dish={costData:{people:1,consumption:{lower:24499,upper:35500},purchase:{lower:987654,upper:999999}},estimatedEatOutPriceVnd:{min:44500,max:65499,currency:'VND'},budgetAssessment:{status:'OVER_BUDGET'}};
 const before=JSON.stringify(c.dish), html=run(c,'recommendationDishCosts(dish)');
 assert.match(html,/<strong>Nấu ăn:<\/strong><span>24\.000 – 36\.000 đ/);
 assert.match(html,/<strong>Ăn ngoài:<\/strong><span>45\.000 – 65\.000 đ/);
 assert.match(html,/<small>Chưa trừ nguyên liệu có sẵn tại nhà\.<\/small>/);
 assert.match(html,/<small>Giá thực tế tại quán có thể thay đổi\.<\/small>/);
 assert.doesNotMatch(html,/consumption|purchase|Tự nấu|người|987|999/);
 assert.equal(JSON.stringify(c.dish),before);
 for(const value of [24499,24500,24501,0]){
  c.dish={estimatedCookCostVnd:{lower:value,upper:value}};
  const rounded=(Math.round(value/1000)*1000).toLocaleString('vi-VN');
  assert.ok(run(c,'recommendationDishCosts(dish)').includes(`${rounded} – ${rounded} đ`));
 }
});

test('FE-CARD-PRICE AC3 rejects missing invalid prices without purchase fallback, PARTIAL shows estimate label',()=>{
 const c=context();
 for(const cost of [null,{}, {lower:1,upper:2,status:'UNKNOWN'},{lower:-1,upper:2},{lower:2,upper:1},{lower:NaN,upper:2},{lower:1,upper:Infinity},{lower:'1000',upper:2000}]){
  c.dish={costData:{consumption:cost,purchase:{lower:9000,upper:10000}},estimatedCookCostVnd:{lower:2000,upper:3000},estimatedEatOutPriceVnd:{min:20000,max:30000,currency:'VND'}};
  const html=run(c,'recommendationDishCosts(dish)');
  assert.equal((html.match(/Chưa có giá tham khảo/g)||[]).length,1);
  assert.match(html,/20\.000 – 30\.000 đ/);assert.doesNotMatch(html,/9\.000|10\.000|2\.000 – 3\.000/);
 }
 // PARTIAL now shows price with "(ước tính)" label instead of "Chưa có giá tham khảo"
 c.dish={costData:{consumption:{lower:15000,upper:25000,status:'PARTIAL'},purchase:{lower:9000,upper:10000}},estimatedEatOutPriceVnd:{min:20000,max:30000,currency:'VND'}};
 const partialHtml=run(c,'recommendationDishCosts(dish)');
 assert.match(partialHtml,/15\.000 – 25\.000 đ \(ước tính\)/);
 assert.doesNotMatch(partialHtml,/Chưa có giá tham khảo.*Nấu ăn/);
 // COMPLETE shows price without "(ước tính)"
 c.dish={costData:{consumption:{lower:15000,upper:25000,status:'COMPLETE'}},estimatedEatOutPriceVnd:{min:20000,max:30000,currency:'VND'}};
 const completeHtml=run(c,'recommendationDishCosts(dish)');
 assert.match(completeHtml,/15\.000 – 25\.000 đ/);
 assert.doesNotMatch(completeHtml,/ước tính/);
 for(const price of [null,{}, {min:1,max:2,currency:'USD'},{min:0,max:2,currency:'VND'},{min:-1,max:2,currency:'VND'},{min:2,max:1,currency:'VND'},{min:NaN,max:2,currency:'VND'},{min:1,max:Infinity,currency:'VND'}]){
  c.dish={estimatedCookCostVnd:{lower:0,upper:0},estimatedEatOutPriceVnd:price};
  const html=run(c,'recommendationDishCosts(dish)');
  assert.equal((html.match(/Chưa có giá tham khảo/g)||[]).length,1);assert.match(html,/0 – 0 đ/);
 }
 assert.equal((run(c,'recommendationDishCosts({})').match(/Chưa có giá tham khảo/g)||[]).length,2);
});

test('FE-CARD-PRICE AC6 main and discovery cards keep nutrition reasons allergy and handoff attributes',()=>{
 const c=context();c.dish={nameVi:'Món thử',foodId:22,recipeId:33,cookHomeAvailable:true,eatOutAvailable:true,nutritionPerServing:{caloriesKcal:321,proteinG:11,carbsG:45,fatG:9},matchReasons:['Lý do thử'],allergyCheckStatus:'UNKNOWN_ALLERGEN_DATA'};
 for(const discovery of [false,true]){
  const html=run(c,`renderNextMealDishCard(dish,${discovery})`);
  assert.match(html,/321 kcal/);assert.match(html,/Lý do thử/);assert.match(html,/Chưa đủ thông tin dị ứng/);
  assert.match(html,/data-action="handoff-cook-home" data-food-id="22" data-recipe-id="33"/);
  assert.match(html,/data-action="handoff-eat-out" data-food-id="22"/);
  assert.match(html,/>Nấu tại nhà<\/button>/);assert.match(html,/>Tìm quán ăn<\/button>/);
 }
 c.dish.cookHomeAvailable=false;c.dish.eatOutAvailable=false;
 const html=run(c,'renderNextMealDishCard(dish)');
 assert.doesNotMatch(html,/data-action="handoff-cook-home"/);assert.match(html,/disabled data-action="handoff-eat-out"/);
});
test('REC04 range response and scoped estimates remain distinct from scalar completeness',()=>{
 const c=context();c.result=rec04Fixtures.uncertain;
 assert.equal(run(c,'validRecommendationResponse(result)'),true);
 const html=run(c,'recommendationResults(result)');
 assert.match(html,/2\.000 – 4\.000 đ/);assert.match(html,/chưa chắc chắn/);assert.match(html,/hao hụt sơ chế/);assert.doesNotMatch(html,/Trong ngân sách ước tính/);
 assert.match(html,/Giá cơ sở tham khảo/);assert.doesNotMatch(html,/Chưa có dữ liệu giá/);
 c.result=rec04Fixtures.within;assert.equal(run(c,'validRecommendationResponse(result)'),true);
 assert.match(run(c,'recommendationResults(result)'),/Trong ngân sách tham khảo/);
});
test('REC04 rejects misleading budgets, bad ranges, incomplete source and duplicate line partition',()=>{
 for(const mutate of [r=>r.pricing.menuCost.lower=9000,r=>r.pricing.budgetAssessment.guaranteed=true,
  r=>r.pricingVersion='UNKNOWN',r=>r.meals[0].dishes[0].ingredients[0].pricing.unitPrice.sources[0].permissionVerified=false,
  r=>r.pricing.shoppingScopes[0].rows[0].contributingLines.push({...r.pricing.shoppingScopes[0].rows[0].contributingLines[0]}),
  r=>r.pricing.shoppingScopes[1].rows[0].contributingLines[0].lineIndex=5,r=>r.meals[0].pricing.upper=null,
  r=>r.pricing.shoppingScopes[0].rows[0].basis='EDIBLE_MASS_REFERENCE']){
  const c=context();c.result=JSON.parse(JSON.stringify(rec04Fixtures.uncertain));mutate(c.result);
  assert.equal(run(c,'validRecommendationResponse(result)'),false);
 }
});
test('REC04 is explicit request opt-in and missing version never silently falls back',async()=>{
 const c=context(async()=>menu());c.input={...valid,pricingMode:'PRICE_AWARE_V1'};
 assert.equal(run(c,'recommendationRequest(input).pricingMode'),'PRICE_AWARE_V1');
 c.form=form();c.form.data.pricingMode='PRICE_AWARE_V1';await run(c,'submitRecommendation(form)');
 assert.equal(run(c,'recommendationState.result'),null);assert.ok(run(c,'recommendationState.error'));
 c.input={...valid};assert.equal(run(c,'recommendationRequest(input).pricingMode'),undefined);
});

test('DATA07 all25 authored recipes render through existing steps without implying price or kitchen verification',()=>{
 const doc=JSON.parse(fs.readFileSync('../Database/data/data07/authored-recipes.pending.json','utf8'));
 assert.equal(doc.recipes.length,25);assert.equal(doc.approved,false);
 for(const recipe of doc.recipes){
  const c=context();c.result={status:'UNVERIFIED_COST',budgetStatus:'UNVERIFIED_COST',dataStatus:'PARTIAL',estimates:{},meals:[{mealNumber:1,dishes:[{
   title:recipe.title,servings:2,ingredients:recipe.lines.map(l=>({key:l.ingredientKey,name:l.ingredientKey,quantity:Number(l.quantity),unit:l.unit,state:l.state})),
   steps:[`Thời gian dự kiến: ${recipe.timeEstimate.prepMinutes} phút sơ chế`,...recipe.steps],recipeSource:{source:doc.sourceName,sourceUrl:doc.sourceUrl,license:doc.license,permissionVerified:true},estimates:{metrics:{kcal:{status:'PARTIAL',total:null,knownSubtotal:null},costVnd:{status:'UNKNOWN',total:null}}}
  }]}]};
  assert.equal(run(c,'validRecommendationResponse(result)'),true);
  const html=run(c,'recommendationResults(result)');assert.match(html,/Thời gian dự kiến/);assert.match(html,/chưa thử bếp/);assert.match(html,/Chưa có dữ liệu dinh dưỡng/);assert.doesNotMatch(html,/Trong ngân sách|0 kcal|0 đ/);
 }
});

test('DATA05 coverage and license verification never imply verified recipe nutrition',()=>{
 const c=context();
 for(const dataStatus of ['COMPLETE','PARTIAL','UNKNOWN']) {
  c.input={status:'UNVERIFIED_COST',dataStatus,meals:[]};
  const html=run(c,'recommendationResults(input)');
  assert.match(html,/độ đầy đủ dữ liệu, không phải xác minh dinh dưỡng món ăn/);
  assert.match(html,/Dữ liệu tham chiếu có thể khác sản phẩm thực tế/);
  assert.doesNotMatch(html,/Trong ngân sách/);
 }
 const source=run(c,"recommendationSource({source:'USDA test-only',externalId:'test-id',permissionVerified:true})");
 assert.match(source,/Quyền sử dụng đã xác minh/);assert.doesNotMatch(source,/Dinh dưỡng đã xác minh|VERIFIED_NUTRITION/);
});

test('DATA05 partial nutrient subtotal is labelled, real zero stays known and cost rules do not change',()=>{
 const c=context();c.metrics={kcal:{status:'PARTIAL',total:null,knownSubtotal:25.5},proteinG:{status:'PARTIAL',total:null,knownSubtotal:0},fatG:{status:'UNKNOWN',total:null},costVnd:{status:'PARTIAL',total:null,knownSubtotal:1000}};
 const html=run(c,'recommendationMetrics(metrics)');
 assert.match(html,/25,5 kcal · Phần đã biết — chưa phải tổng/);assert.match(html,/0 g · Phần đã biết — chưa phải tổng/);
 assert.match(html,/Chưa có dữ liệu dinh dưỡng/);assert.match(html,/Chưa có dữ liệu giá/);assert.doesNotMatch(html,/1\.000 đ/);
 for(const v of ['12',-1,NaN,Infinity,'<img src=x>']){c.metrics={kcal:{status:'PARTIAL',total:null,knownSubtotal:v}};assert.doesNotMatch(run(c,'recommendationMetrics(metrics)'),/Phần đã biết|<img/);}
});
test('request boundaries, exclusions, decimals and strict default',()=>{
 const c=context(); c.input=valid;
 assert.equal(run(c,'recommendationRequest(input).allowUnverifiedCost'),false);
 for(const change of [{budgetVnd:'0'},{budgetVnd:'100000001'},{budgetVnd:'1.001'},{people:'21'},{people:'1.5'},{mealCount:'8'},{dishesPerMeal:'4'},{excludedFoodIds:'-1'},{excludedFoodIds:'9007199254740993'},{excludedIngredientKeys:'x'.repeat(101)},{region:'x'.repeat(101)},{excludedIngredientKeys:Array.from({length:101},(_,i)=>'k'+i).join(',')}]) {c.input={...valid,...change};assert.throws(()=>run(c,'recommendationRequest(input)'));}
 c.input={...valid,budgetVnd:'1.01',excludedFoodIds:'1,2,1',excludedIngredientKeys:'a\nb',region:' HN '};
 assert.equal(run(c,'JSON.stringify(recommendationRequest(input).excludedFoodIds)'),'[1,2]');
 assert.equal(run(c,'recommendationRequest(input).region'),'HN');
});
test('unknown/partial values never become zero or complete totals',()=>{
 const c=context();
 const html=run(c,"recommendationMetrics({kcal:{status:'UNKNOWN',total:null},costVnd:{status:'PARTIAL',total:null,knownSubtotal:1}})");
 assert.match(html,/Chưa có dữ liệu dinh dưỡng/);assert.match(html,/Chưa có dữ liệu giá/);assert.doesNotMatch(html,/0 kcal|0 đ/);
 assert.match(run(c,"recommendationMetrics({kcal:{status:'COMPLETE',total:0}})"),/0 kcal/);
});
test('business statuses, budget claim and escaped recipe data',()=>{
 const c=context();
 assert.match(run(c,"recommendationResults({status:'INSUFFICIENT_COST_DATA',meals:[]})"),/Chưa đủ dữ liệu giá/);
 assert.doesNotMatch(run(c,"recommendationResults({status:'UNVERIFIED_COST',meals:[]})"),/Trong ngân sách/);
 assert.doesNotMatch(run(c,"recommendationSource({source:'<script>',sourceUrl:'javascript:alert(1)'})"),/<script>|href=/);
 assert.match(run(c,"recommendationResults({status:'NO_ELIGIBLE_RECIPES',meals:[]})"),/Chưa có công thức/);
});
test('JWT success, loading and double submit protection',async()=>{
 let resolve, calls=0;
 const c=context((path,body,options)=>{calls++;assert.equal(path,'/api/v1/recommendations/menus');assert.equal(options.headers.Authorization,'Bearer jwt');return new Promise(r=>resolve=r);});
 c.form={data:valid,elements:{allowUnverifiedCost:{checked:false}}};
 const pending=run(c,'submitRecommendation(form)');assert.equal(run(c,'recommendationState.loading'),true);
 await run(c,'submitRecommendation(form)');assert.equal(calls,1);
 resolve({status:'NO_ELIGIBLE_RECIPES',meals:[]});await pending;
 assert.equal(run(c,'recommendationState.loading'),false);assert.equal(run(c,'recommendationState.result.status'),'NO_ELIGIBLE_RECIPES');
});
for(const [status,pattern] of [[401,/đăng nhập/],[400,/không hợp lệ/],[503,/chưa sẵn sàng/],[0,/kết nối/]]) test('HTTP/network error '+status,async()=>{
 const c=context(async()=>{throw {status};});c.form={data:valid,elements:{allowUnverifiedCost:{checked:false}}};
 await run(c,'submitRecommendation(form)');assert.match(run(c,'recommendationState.error'),pattern);assert.equal(run(c,'recommendationState.loading'),false);
});
test('reset aborts pending request and rejects stale results',async()=>{
 let resolve,signal;const c=context((p,b,o)=>{signal=o.signal;return new Promise(r=>resolve=r);});c.form={data:valid,elements:{allowUnverifiedCost:{checked:false}}};
 const pending=run(c,'submitRecommendation(form)');run(c,'resetRecommendations()');assert.equal(signal.aborted,true);resolve({status:'RECOMMENDED',meals:[]});await pending;assert.equal(run(c,'recommendationState.result'),null);
});
test('complete metrics and populated menu preserve serving, quantity, steps and source',()=>{
 const c=context();c.result={status:'RECOMMENDED',budgetStatus:'WITHIN_ESTIMATED_BUDGET',dataStatus:'COMPLETE',estimates:{costVnd:{status:'COMPLETE',total:123}},meals:[{mealNumber:1,dishes:[{title:'Test-only recipe <unsafe>',servings:2,ingredients:[{key:'test-key',name:'Test-only ingredient',quantity:150,unit:'G',state:'RAW'}],steps:['Test-only instruction'],recipeSource:{source:'Test-only source',externalId:'test-id',license:'Test-only license',permissionVerified:true,sourceUrl:'https://example.org/source'},estimates:{metrics:{kcal:{status:'COMPLETE',total:42}}}}]}]};
 assert.equal(run(c,'validRecommendationResponse(result)'),true);
 const html=run(c,'recommendationResults(result)');
 for(const re of [/2 khẩu phần/,/150 G/,/42 kcal/,/123 đ/,/Test-only instruction/,/Test-only source/,/Trong ngân sách ước tính/]) assert.match(html,re);
 assert.doesNotMatch(html,/<unsafe>/);
});
test('malformed nested response becomes a recoverable error',async()=>{
 const c=context(async()=>({status:'RECOMMENDED',meals:[{}]}));c.form={data:valid,elements:{allowUnverifiedCost:{checked:false}}};
 await run(c,'submitRecommendation(form)');assert.equal(run(c,'recommendationState.result'),null);assert.match(run(c,'recommendationState.error'),/Không tải/);
});
test('token change ignores pending response',async()=>{
 let resolve;const c=context(()=>new Promise(r=>resolve=r));c.form={data:valid,elements:{allowUnverifiedCost:{checked:false}}};
 const pending=run(c,'submitRecommendation(form)');c.getToken=()=> 'new-jwt';resolve({status:'RECOMMENDED',meals:[]});await pending;
 assert.equal(run(c,'recommendationState.result'),null);
});

// All numeric recipe/price examples below are test-only; never sent to a live catalog.
function menu() {
 return {status:'UNVERIFIED_COST',budgetStatus:'UNVERIFIED_COST',dataStatus:'UNKNOWN',searchTruncated:false,notices:[],estimates:{},meals:[{mealNumber:1,dishes:[{
  title:'Test-only draft; not kitchen-tested',servings:2,ingredients:[{key:'test-only',name:'Test-only ingredient',quantity:100,unit:'G',state:'RAW',ingredientSource:null,nutritionSource:null,priceSource:null}],
  steps:['Test-only instruction'],recipeSource:null,estimates:{metrics:{kcal:{status:'UNKNOWN',total:null},costVnd:{status:'UNKNOWN',total:null}}}
 }]}]};
}
const form = () => ({data:{...valid},elements:{allowUnverifiedCost:{checked:false}}});

test('all input minima/maxima, canonical sets and optional blanks match the request',()=>{
 const c=context();
 for(const input of [
  {budgetVnd:'1',people:'1',mealCount:'1',dishesPerMeal:'1'},
  {budgetVnd:'100000000.00',people:'20',mealCount:'7',dishesPerMeal:'3',region:'x'.repeat(100),excludedFoodIds:Array.from({length:100},(_,i)=>i+1).join(','),excludedIngredientKeys:Array.from({length:100},(_,i)=>'k'+i).join(',')}
 ]) {c.input=input;assert.doesNotThrow(()=>run(c,'recommendationRequest(input)'));}
 for(const change of [{budgetVnd:''},{budgetVnd:'NaN'},{budgetVnd:'1e3'},{budgetVnd:'1,000'},{people:'0'},{people:''},{mealCount:'0'},{mealCount:'1.5'},{dishesPerMeal:'0'},{dishesPerMeal:'1.5'},{excludedFoodIds:'0'},{excludedFoodIds:'1.5'},{excludedFoodIds:'food-name'},{excludedFoodIds:Array.from({length:101},(_,i)=>i+1).join(',')}]) {
  c.input={...valid,...change};assert.throws(()=>run(c,'recommendationRequest(input)'),JSON.stringify(change));
 }
 c.input={...valid,excludedFoodIds:'01,1,2',excludedIngredientKeys:' ,\n key , key, ',region:'   '};
 const body=JSON.parse(run(c,'JSON.stringify(recommendationRequest(input))'));
 assert.deepEqual(body.excludedFoodIds,[1,2]);assert.deepEqual(body.excludedIngredientKeys,['key']);assert.equal(body.region,null);
 assert.deepEqual(Object.keys(body).sort(),['budgetVnd','people','mealCount','dishesPerMeal','region','excludedFoodIds','excludedIngredientKeys','allowUnverifiedCost'].sort());
 c.input={...valid,excludedFoodIds:'9007199254740992'};assert.throws(()=>run(c,'recommendationRequest(input)'),/9007199254740991/);
});

test('invalid input and missing JWT do not make requests',async()=>{
 let calls=0;const c=context(async()=>{calls++;});c.form=form();c.form.data.people='0';
 await run(c,'submitRecommendation(form)');assert.equal(calls,0);assert.ok(run(c,'recommendationState.error'));
 c.form=form();c.getToken=()=>null;
 await run(c,'submitRecommendation(form)');assert.equal(calls,0);assert.match(run(c,'recommendationState.error'),/đăng nhập/);
});

test('all business statuses remain readable, with budget claims only for the verified pair',()=>{
 const c=context();
 for(const status of ['RECOMMENDED','UNVERIFIED_COST','NO_ELIGIBLE_RECIPES','INSUFFICIENT_COST_DATA','INSUFFICIENT_DISTINCT_RECIPES','NO_FEASIBLE_MENU','SEARCH_LIMIT_REACHED']) {
  for(const budgetStatus of ['WITHIN_ESTIMATED_BUDGET','UNVERIFIED_COST','NOT_ASSESSED']) {
   c.result={status,budgetStatus,meals:[]};const html=run(c,'recommendationResults(result)');
   assert.doesNotMatch(html,/undefined|lỗi hệ thống/);
   assert.equal(html.includes('Trong ngân sách ước tính'),status==='RECOMMENDED'&&budgetStatus==='WITHIN_ESTIMATED_BUDGET');
  }
 }
 c.result={...menu(),searchTruncated:true,notices:['BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM','REGION_REQUIRED_FOR_PRICE','<unsafe>']};
 const html=run(c,'recommendationResults(result)');assert.match(html,/Tìm kiếm có giới hạn/);assert.match(html,/Cần mã khu vực/);assert.doesNotMatch(html,/<unsafe>/);
 c.result.notices=[];assert.match(run(c,'recommendationResults(result)'),/Tìm kiếm có giới hạn/);
});

test('metric coverage is independent for each nutrient and price, and invalid numeric types are never zero',()=>{
 const c=context();c.metrics={kcal:{status:'UNKNOWN',total:null},proteinG:{status:'COMPLETE',total:2},fatG:{status:'PARTIAL',total:null,knownSubtotal:9},carbsG:{status:'COMPLETE',total:0},costVnd:{status:'UNKNOWN',total:null}};
 const html=run(c,'recommendationMetrics(metrics)');assert.match(html,/2 g/);assert.match(html,/0 g/);assert.match(html,/Chưa có dữ liệu giá/);assert.match(html,/9 g · Phần đã biết — chưa phải tổng/);assert.doesNotMatch(html,/0 kcal|0 đ/);
 for(const total of ['',false,NaN,Infinity,-1]) {c.metrics={kcal:{status:'COMPLETE',total}};assert.match(run(c,'recommendationMetrics(metrics)'),/Chưa có dữ liệu dinh dưỡng/);}
});

test('provenance links stay safe and draft warnings/permission distinction are preserved',()=>{
 const c=context();
 for(const url of ['urn:foodai:authored:test:v1','javascript:alert(1)','https://user:password@example.org','http://example.org']) {
  c.source={source:'Test-only source <unsafe>',sourceUrl:url,permissionVerified:false};
  const html=run(c,'recommendationSource(source)');assert.doesNotMatch(html,/href=|<unsafe>/);assert.match(html,/Quyền sử dụng chưa xác minh/);
 }
 c.source={source:'Test-only source',sourceUrl:'https://example.org/source',permissionVerified:true,retrievedAt:'2026-11-16'};
 assert.match(run(c,'recommendationSource(source)'),/rel="noopener noreferrer"/);
 assert.match(run(c,'recommendationSource(source)'),/Truy xuất: 2026-11-16/);
 c.result=menu();const html=run(c,'recommendationResults(result)');assert.match(html,/not kitchen-tested/);assert.match(html,/không đồng nghĩa đã thử bếp/);
});

test('malformed fields used by render are rejected and retry recovers without exposing errors',async()=>{
 const mutations=[
  r=>{r.notices='bad';},r=>{r.notices=[{}];},r=>{r.estimates=[];},r=>{r.estimates={kcal:{status:'COMPLETE',total:null}};},
  r=>{r.estimates={kcal:{status:'UNKNOWN',total:0}};},r=>{r.estimates={kcal:{status:'COMPLETE',total:''}};},
  r=>{r.meals[0].dishes[0].estimates='bad';},r=>{r.meals[0].dishes[0].estimates.metrics=[];},
  r=>{r.meals[0].dishes[0].recipeSource=[];},r=>{r.meals[0].dishes[0].ingredients[0].quantity=false;},
  r=>{r.meals[0].dishes[0].ingredients[0].unit='BAD';},r=>{r.meals[0].dishes[0].steps=[{}];},
  r=>{r.meals[0].dishes[0].servings=0;},r=>{r.searchTruncated='false';},r=>{r.status='NO_ELIGIBLE_RECIPES';}
 ];
 for(const mutate of mutations) {
  const result=menu();mutate(result);let response=result;const c=context(async()=>response);c.form=form();
  await run(c,'submitRecommendation(form)');assert.equal(run(c,'recommendationState.result'),null);assert.equal(run(c,'recommendationState.loading'),false);
  assert.match(run(c,'recommendationState.error'),/Không tải/);
  response=menu();await run(c,'submitRecommendation(form)');assert.equal(run(c,'recommendationState.result.status'),'UNVERIFIED_COST');
 }
 const c=context(async()=>{throw {kind:'timeout',message:'private backend internal detail'};});c.form=form();
 await run(c,'submitRecommendation(form)');assert.match(run(c,'recommendationState.error'),/kết nối/);assert.doesNotMatch(run(c,'recommendationState.error'),/private/);
});

function routerContext(post) {
 const c=context(post);c.calls={map:0,location:0,poll:0,camera:0,catalog:0};
 c.state={view:'recommendations',authenticated:true,cameraStream:{},mobilePreview:false};
 Object.assign(c,{
  app:{innerHTML:'',insertAdjacentHTML(){}},history:{replaceState(){}},
  appShell:x=>x,authView:()=>'',dashboardView:()=>'',recognitionView:()=>'',diaryView:()=>'',nearbyView:()=>'',
  stopRecognitionPolling:()=>c.calls.poll++,stopWebcamStream:()=>c.calls.camera++,
  loadCatalog:()=>c.calls.catalog++,loadDashboard(){},loadDiaryForDate(){}
 });
 c.window.FoodAINearbyMap={destroy:()=>c.calls.map++,mount(){}};
 c.window.FoodAILocation={clear:()=>c.calls.location++};c.window.scrollTo=()=>{};
 vm.runInContext(fs.readFileSync('js/router.js','utf8'),c);return c;
}

test('both recommendation routes finish loading, retain pending request across aliases and abort on exit',async()=>{
 for(const route of ['recommendations','recommend-detail']) {
  let resolve,signal;const c=routerContext((p,b,o)=>{signal=o.signal;return new Promise(r=>resolve=r);});c.form=form();
  run(c,`navigate('${route}')`);const pending=run(c,'submitRecommendation(form)');
  assert.equal(run(c,'recommendationState.loading'),true);assert.match(c.app.innerHTML,/next-meal-toolbar/);assert.doesNotMatch(c.app.innerHTML,/id="recommendation-form"/);
  run(c,`navigate('${route==='recommendations'?'recommend-detail':'recommendations'}')`);assert.equal(signal.aborted,false);
  resolve(menu());await pending;assert.equal(run(c,'recommendationState.loading'),false);assert.equal(run(c,'recommendationState.result.meals[0].dishes[0].ingredients[0].name'),'Test-only ingredient');
  const second=run(c,'submitRecommendation(form)');run(c,"navigate('diary')");assert.equal(signal.aborted,true);
  resolve(menu());await second;assert.equal(run(c,'recommendationState.result'),null);
  assert.ok(c.calls.map>0);assert.ok(c.calls.location>0);assert.ok(c.calls.poll>0);assert.ok(c.calls.camera>0);
 }
});

test('logout or JWT replacement clears input and result and aborts pending work through the real router',async()=>{
 for(const logout of [false,true]) {
  let resolve,signal;const c=routerContext((p,b,o)=>{signal=o.signal;return new Promise(r=>resolve=r);});c.form=form();
  const pending=run(c,'submitRecommendation(form)');
  if(logout)c.state.authenticated=false;else c.getToken=()=> 'replacement-jwt';
  run(c,'render()');assert.equal(signal.aborted,true);resolve(menu());await pending;
  assert.equal(run(c,'recommendationState.result'),null);assert.equal(run(c,'Object.keys(recommendationState.input).length'),0);assert.equal(run(c,'recommendationState.loading'),false);
 }
});

test('US01 reset and new submit invalidate selected context before validation or IO',async()=>{
 const c=context();let cleared=0;
 c.window.FoodAIMealShopping={clear(){cleared++;}};
 run(c,'resetRecommendations()');assert.equal(cleared,1);
 c.form=form();c.form.data.people='0';await run(c,'submitRecommendation(form)');
 assert.equal(cleared,2);assert.equal(run(c,'recommendationState.result'),null);
});

// US02 uses the real router, meal context and Nearby service; all IO below is synthetic.
function eatOutContext(post) {
 const c=routerContext(post);c.io={places:0,gps:0};
 c.location={status:'idle',position:null};const listeners=new Set();
 c.window.FoodAILocation={getSnapshot:()=>c.location,subscribe(fn){listeners.add(fn);return()=>listeners.delete(fn);},
  clear(){c.calls.location++;c.location.status='idle';c.location.position=null;listeners.forEach(fn=>fn());},
  requestCurrentPosition(){c.io.gps++;throw new Error('Unexpected GPS');}};
 c.apiFetch=async()=>{c.io.places++;throw new Error('Unexpected Places');};
 for(const file of ['core/meal-shopping-context.js','core/nearby-places.js'])
  vm.runInContext(fs.readFileSync('js/'+file,'utf8'),c);
 run(c,'render()');return c;
}

test('US02 U1 Eat Out stays outside disabled REC form for absent, empty, error and loading states',()=>{
 const c=eatOutContext();
 for(const kind of ['absent','empty','error','loading']) {
  run(c,"Object.assign(recommendationState,{result:null,error:'',loading:false})");
  if(kind==='empty')run(c,"recommendationState.result={status:'NO_ELIGIBLE_RECIPES',meals:[]}");
  if(kind==='error')run(c,"recommendationState.error='Test-only network error'");
  if(kind==='loading')run(c,'recommendationState.loading=true');
  const html=run(c,'recommendationsView()');
  assert.match(html,/<button type="button"[^>]*data-action="recommendation-eat-out"/);
  assert.doesNotMatch(html,/<form id="recommendation-form"/);
  assert.doesNotMatch(html.match(/<button[^>]*data-action="recommendation-eat-out"[^>]*>/)[0],/disabled/);
  assert.match(html,/Chưa xác minh thực đơn, giá bán hoặc dinh dưỡng tại quán/);
 }
 assert.deepEqual(c.io,{places:0,gps:0});
});

test('US02 U1 delegated Eat Out click opens restaurant with no meal, consent or provider dispatch',async()=>{
 const c=eatOutContext();const handlers={};
 c.state.cameraStream=null; // Recommendations has no active camera stream in this fixture.
 c.app.addEventListener=(k,fn)=>{handlers[k]=fn;};
 c.fileInput=c.cameraFileInput={addEventListener(){}};
 c.window.addEventListener=()=>{};c.showToast=()=>assert.fail('Unexpected failure');
 vm.runInContext(fs.readFileSync('js/events.js','utf8'),c);run(c,'initializeEvents()');
 const target={dataset:{action:'recommendation-eat-out'}};
 await handlers.click({target:{closest:()=>target}});
 assert.equal(c.state.view,'nearby');assert.equal(c.state.nearbyMode,'restaurant');
 const snapshot=c.window.FoodAINearby.getSnapshot();
 assert.equal(snapshot.mode,'restaurant');assert.equal(snapshot.category,'all');assert.equal(snapshot.status,'idle');
 assert.equal(snapshot.consent,false);assert.equal(snapshot.places.length,0);
 assert.equal(c.window.FoodAIMealShopping.getSnapshot().meal,null);
 assert.deepEqual(c.io,{places:0,gps:0});
});

test('US02 U1 guards reject stale sessions, missing JWT and actions outside Recommendations',()=>{
 for(const kind of ['anonymous','removed','replacement','wrong-route']) {
  const c=eatOutContext();
  if(kind==='anonymous')c.state.authenticated=false;
  if(kind==='removed')c.getToken=()=>null;
  if(kind==='replacement')c.getToken=()=> 'test-only-replacement';
  if(kind==='wrong-route')c.state.view='diary';
  const view=c.state.view;
  assert.equal(run(c,'openRecommendationEatOut()'),false);
  assert.equal(c.state.view,view);assert.equal(c.window.FoodAINearby.getSnapshot().mode,'grocery');
  assert.deepEqual(c.io,{places:0,gps:0});
 }
});

test('US02 U3 Eat Out aborts pending REC through real navigation and ignores late response',async()=>{
 let resolve,signal,calls=0;
 const c=eatOutContext((p,b,o)=>{calls++;signal=o.signal;return new Promise(r=>resolve=r);});
 c.form=form();const pending=run(c,'submitRecommendation(form)');
 assert.equal(run(c,'recommendationState.loading'),true);
 assert.equal(run(c,'openRecommendationEatOut()'),true);assert.equal(signal.aborted,true);
 resolve(menu());await pending;
 assert.equal(calls,1);assert.equal(run(c,'recommendationState.result'),null);
 assert.equal(run(c,'recommendationState.loading'),false);assert.equal(c.state.view,'nearby');
 assert.deepEqual(c.io,{places:0,gps:0});
});

test('US02 U3 Eat Out preserves selected recipe context without treating it as a restaurant menu',()=>{
 const c=eatOutContext();c.result=menu();
 run(c,'recommendationState.result=result;window.FoodAIMealShopping.replaceResult(result)');
 run(c,'window.FoodAIMealShopping.select(window.FoodAIMealShopping.getSnapshot().revision,0)');
 const before=JSON.stringify(c.window.FoodAIMealShopping.getSnapshot());
 assert.equal(run(c,'openRecommendationEatOut()'),true);
 assert.equal(JSON.stringify(c.window.FoodAIMealShopping.getSnapshot()),before);
 c.window.FoodAINearby.setFilters({mode:'grocery'});
 assert.equal(JSON.stringify(c.window.FoodAIMealShopping.getSnapshot()),before);
 assert.deepEqual(c.io,{places:0,gps:0});
});

test('US02 U3 switching to Eat Out invalidates pending grocery work and rejects late POIs',async()=>{
 const c=eatOutContext();let resolve,signal,localCalls=0;
 c.location.status='success';c.location.position={latitude:10,longitude:106};
 c.window.FoodAILocalStores={request:(body,pendingSignal)=>{
  assert.equal(body.mode,'grocery');localCalls++;signal=pendingSignal;
  return new Promise(r=>resolve=r);
 }};
 c.apiFetch=()=>{c.io.places++;throw Error('Unexpected provider request in local transition');};
 c.window.FoodAINearby.setConsent(true);
 const pending=c.window.FoodAINearby.search({userInitiated:true});
 assert.equal(localCalls,1);assert.equal(c.io.places,0);assert.equal(signal.aborted,false);
 assert.equal(run(c,'openRecommendationEatOut()'),true);
 assert.equal(signal.aborted,true);
 resolve({distanceType:'STRAIGHT_LINE',places:[{id:'test-only-old-grocery',latitude:10,longitude:106,distanceMeters:5}]});
 assert.equal(await pending,false);
 const snapshot=c.window.FoodAINearby.getSnapshot();
 assert.equal(snapshot.mode,'restaurant');assert.equal(snapshot.status,'idle');
 assert.equal(snapshot.places.length,0);assert.equal(snapshot.selectedId,null);
 assert.equal(snapshot.consent,false);assert.equal(localCalls,1);
 assert.equal(c.io.places,0);assert.equal(c.io.gps,0);
});

test('REC03 U4 summary uses response metadata, unsent inputs never rescale quantities',()=>{
 const c=eatOutContext();c.result={...menu(),people:2,mealCount:1,region:'QA-REGION'};
 run(c,'recommendationState.result=result;window.FoodAIMealShopping.replaceResult(result);recommendationState.input.people=20');
 let viewHtml=run(c,'recommendationsView()');assert.match(viewHtml,/next-meal-toolbar/);assert.doesNotMatch(viewHtml,/Lập thực đơn nhiều bữa theo ngân sách/);
 let html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot())');assert.match(html,/2 người theo kết quả/);assert.match(html,/100 G/);assert.doesNotMatch(html,/2000 G/);
 assert.match(html,/QA-REGION/);const r=c.window.FoodAIMealShopping.getSnapshot().revision;
 assert.equal(run(c,`setRecommendationShoppingScope(${r},'meal')`),false);
 assert.equal(run(c,`setRecommendationShoppingScope(${r-1},'all')`),false);
 run(c,'resetRecommendations()');html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot())');assert.doesNotMatch(html,/Danh sách nguyên liệu cần mua/);
});
test('REC03 U5 menu estimates never become ingredient prices or a selected meal total',()=>{
 const c=eatOutContext();c.result=menu();c.result.estimates={costVnd:{status:'PARTIAL',total:null,knownSubtotal:987654}};
 run(c,'recommendationState.result=result;window.FoodAIMealShopping.replaceResult(result)');
 let html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot(),true)');
 assert.match(html,/Chưa có dữ liệu giá/);assert.doesNotMatch(html,/987|0 kcal|0 đ|Trong ngân sách/);
 c.result.status='RECOMMENDED';c.result.budgetStatus='WITHIN_ESTIMATED_BUDGET';c.result.estimates.costVnd={status:'COMPLETE',total:12345};
 run(c,'window.FoodAIMealShopping.replaceResult(result)');
 html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot())');assert.match(html,/Trong ngân sách ước tính/);
 run(c,'window.FoodAIMealShopping.select(window.FoodAIMealShopping.getSnapshot().revision,0)');
 html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot())');assert.doesNotMatch(html,/12[.,]?345|Trong ngân sách/);assert.match(html,/không chia tổng menu/);
});
test('REC03 U5 missing metadata and hostile ingredient/source text remain honest escaped text',()=>{
 const c=eatOutContext();c.result=menu();c.result.meals[0].dishes[0].ingredients[0].name='<img onerror=alert(1)>';
 c.result.meals[0].dishes[0].ingredients[0].priceSource={source:'<script>',sourceUrl:'javascript:alert(1)',updatedAt:'2026-11-01'};
 run(c,'recommendationState.result=result;window.FoodAIMealShopping.replaceResult(result)');
 const html=run(c,'recommendationShoppingSummary(window.FoodAIMealShopping.getShoppingSnapshot())');
 assert.match(html,/Chưa có số người trong response/);assert.match(html,/2026-11-01/);assert.doesNotMatch(html,/<img|<script>|href="javascript:/);
});
