const {test}=require('node:test');const assert=require('node:assert/strict');
const fs=require('node:fs');const vm=require('node:vm');const path=require('node:path');
function browser() {
 const store=new Map([['foodai-token','test-token']]);const calls=[];
 const c=vm.createContext({AbortController,AbortSignal,DOMException,URL,setTimeout,clearTimeout,Date,
  window:{FoodAIConfig:{apiBaseUrl:'http://test.invalid',requestTimeoutMs:100}},
  localStorage:{getItem:k=>store.get(k)||null,setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},
  state:{authenticated:true,user:{id:7}},navigate:(view)=>calls.push(view),render:()=>{},
  esc:String,nullableNumber:x=>x==null?null:Number(x),fetch:async()=>{throw Error('not stubbed');}});
 for(const file of ['core/api.js','core/recognition-flow.js','pages/recognition.js'])
  vm.runInContext(fs.readFileSync(path.join(__dirname,'../js',file),'utf8'),c);
 return {c,store,calls,run:s=>vm.runInContext(s,c)};
}
test('preflight checks the entire meal before review and preserves optional and decimal grams',()=>{
 const {c,run}=browser();
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/core/catalog.js'),'utf8'),c);
 const first={id:1,predictedFoodId:30,userGrams:'137.25'};
 const second={id:2,selectedFoodId:40,userGrams:'0.01'};
 c.rows=[first,second,{id:3,userGrams:'-1',includeInDiary:false}];
 const prepare=()=>run('prepareRecognitionMeal(rows)');
 assert.equal(prepare()[0].grams,137.25);
 assert.equal(prepare()[1].grams,0.01);
 assert.equal(prepare().length,2);
 for(const raw of ['0','-2','0.001','145.678','10000000','abc']){
  second.userGrams=raw;
  assert.throws(prepare,/gam/);
 }
 second.userGrams='';
 assert.equal(prepare()[1].grams,null);
 second.status='CONFIRMED';
 second.estimatedGrams=137;
 assert.throws(prepare,/137/);
 second.userGrams='100';
 assert.equal(prepare()[1].grams,100);
 second.estimatedGrams=null;
 second.gramsBadInput=true;
 assert.throws(prepare,/gam/);
 second.gramsBadInput=false;
 delete second.selectedFoodId;
 assert.throws(prepare,/danh mục/);
});
test('tray keeps boxes, user quantities and unmapped labels tied to each item',()=>{
 const {c,run}=browser();
 Object.assign(c,{esc:s=>String(s).replaceAll('<','&lt;'),icon:()=>'',button:()=>'',
  summaryText:()=>'',summarizeNutrition:()=>null,pageHeading:()=>''});
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/core/catalog.js'),'utf8'),c);
 const items=[
  {id:42,status:'PREDICTED',predictedLabel:'banh_mi_khong',estimatedGrams:null,
   bboxX:.75,bboxY:.5,bboxWidth:.5,bboxHeight:1},
  {id:41,status:'PREDICTED',predictedLabel:'<img>',estimatedGrams:70,userGrams:90,
   bboxX:.25,bboxY:.5,bboxWidth:.5,bboxHeight:1}];
 c.state.recognitionSession={status:'COMPLETED',imageUrl:'tray.jpg',items};
 const render=()=>run('recognitionView("recognition-multi")');
 const html=render();
 assert.match(html,/left:50%;top:0%;width:50%;height:100%" data-box-item="42"/);
 assert.match(html,/1\. Bánh mì không/);
 assert.match(html,/2\. &lt;img>/);
 assert.match(html,/data-item-grams="41" value="90"/);
 assert.match(html,/data-item-grams="42" value=""/);
 assert.match(html,/Chọn “Đổi món”/);
 items[0].bboxX=null;
 items[1].bboxWidth=2;
 assert.doesNotMatch(render(),/data-box-item/);
 assert.match(render(),/recog-item-42/);
});
test('integrated scanner reuses old results, shortcuts and one save action',()=>{
 const {c,run}=browser();
 Object.assign(c,{esc:String,icon:()=>'',button:(title,action)=>`<button data-action="${action}">${title}</button>`,pageHeading:()=>''});
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/core/catalog.js'),'utf8'),c);
 const items=[
  {id:1,predictedLabel:'thit_kho_trung',predictedFoodId:42,status:'PREDICTED',confidenceScore:.82},
  {id:2,predictedLabel:'ca',status:'PREDICTED',confidenceScore:.74},
  {id:3,predictedLabel:'cuon',status:'PREDICTED',confidenceScore:0},
  {id:4,predictedLabel:'chua_ro_mon',status:'PREDICTED',confidenceScore:0}];
 c.state.recognitionSession={modelVersion:'foodai-scanner-v3.1',status:'COMPLETED',imageUrl:'plate.png',items};
 const result=run('recognitionView("recognition-multi")');
 assert.match(result,/Thịt kho trứng/);
 assert.match(result,/Bánh cuộn/);
 assert.match(result,/Chưa rõ món/);
 assert.doesNotMatch(result,/Độ tin cậy AI: 0\.0%/);
 assert.match(result,/data-portion-grams="140"/);
 assert.doesNotMatch(result,/data-item-grams="2" value="140"/);
 assert.equal((result.match(/data-action="recognition-save"/g)||[]).length,1);
 assert.doesNotMatch(result,/8003|Chọn chế độ|Đối chiếu từng lượt/);
 run('recognitionView("recognition-save")');
 assert.equal(items[1].includeInDiary,false);
 assert.notEqual(items[0].includeInDiary,false);
 items[1].selectedFoodId=17;
 items[1].selectedFoodName='Cá kho';
 run('recognitionView("recognition-multi")');
 assert.notEqual(items[1].includeInDiary,false);
 items[1].includeInDiary=false;
 run('recognitionView("recognition-save")');
 assert.equal(items[1].includeInDiary,false);
});
test('quick choices reuse a search for duplicate labels, require a click and ignore stale sessions',async()=>{
 const {c,run}=browser();
 const items=[1,2].map(id=>({id,predictedLabel:'ca',status:'PREDICTED',awaitingCatalog:true}));
 const session={modelVersion:'foodai-scanner-v3.1',items};
 c.state.recognitionSession=session;
 const buttons=[];
 let count=0;
 c.document={
  querySelector:()=>({isConnected:true,append:b=>buttons.push(b)}),
  createElement:()=>({}), getElementById:()=>null
 };
 c.apiFetch=async()=>{count++;return {data:{items:[
  {id:123,nameVi:'Cá kho'}, {id:456,nameVi:'Cà chua'}, {id:789,nameVi:'Cá chiên'}
 ]}}};
 await run('Promise.all(state.recognitionSession.items.map(item=>showScannerChoices(state.recognitionSession,item)))');
 assert.equal(count,1);
 assert.deepEqual(buttons.map(b=>b.textContent),['Cá kho','Cá chiên','Cá kho','Cá chiên']);
 assert.ok(items.every(item=>!item.selectedFoodId));
 buttons[3].onclick();
 assert.equal(items[1].selectedFoodId,789);
 c.state.recognitionSession=null;
 buttons[0].onclick();
 assert.equal(items[0].selectedFoodId,undefined);
});
test('poll completes sequentially and stops at terminal status',async()=>{
 const {c,run}=browser();let calls=0;c.request=async()=>({sessionId:1,status:++calls===3?'COMPLETED':'PROCESSING',items:[]});c.pause=async()=>{};
 assert.equal((await run('waitForRecognition(1,{request,pause})')).status,'COMPLETED');assert.equal(calls,3);
});
test('poll timeout bounded by attempts, deadline, failed and cancellation',async()=>{
 const {c,run}=browser();let calls=0;c.request=async()=>{calls++;return {sessionId:1,status:'PROCESSING',items:[]}};c.pause=async()=>{};
 await assert.rejects(run('waitForRecognition(1,{request,pause,maxAttempts:3})'),/quá lâu/);assert.equal(calls,3);
 c.clock=0;c.now=()=>c.clock;c.pause=async()=>{c.clock+=1000};calls=0;
 await assert.rejects(run('waitForRecognition(1,{request,pause,now,timeoutMs:2000})'));assert.equal(calls,2);
 c.request=async()=>({sessionId:1,status:'FAILED',items:[]});assert.equal((await run('waitForRecognition(1,{request})')).status,'FAILED');
 await assert.rejects(run('waitForRecognition(1,{signal:AbortSignal.abort()})'),e=>e.name==='AbortError');
});
test('protected 401 clears auth and does not report success',async()=>{
 const {c,store,calls,run}=browser();
 c.fetch=async()=>({ok:false,status:401,json:async()=>({detail:'Expired'})});
 for(const endpoint of ['/api/v1/images/upload','/api/v1/recognitions/1/items/2/review','/api/v1/diary/meals']) {
  store.set('foodai-token','test-token');c.state.authenticated=true;
  await assert.rejects(run(`apiFetch(${JSON.stringify(endpoint)},{method:'POST'})`),e=>e.status===401);
  assert.equal(c.state.authenticated,false);assert.equal(store.has('foodai-token'),false);
 }
 assert.equal(calls.filter(v=>v==='auth-login').length,3);
});
test('request timeout aborts the actual fetch',async()=>{
 const {c,run}=browser();c.fetch=(url,opts)=>new Promise((resolve,reject)=>opts.signal.addEventListener('abort',()=>reject(new DOMException('aborted','AbortError'))));
 await assert.rejects(run('apiFetch("/slow",{timeoutMs:5})'),/quá thời gian/);
});
const payload={mealType:'LUNCH',eatenAt:'2026-11-10T12:00:00+07:00',items:[{recognitionItemId:34}]};
const meal={id:56,mealType:'LUNCH',eatenAtUtc:'2026-11-10T05:00:00',items:[{recognitionItemId:34,consumedGrams:null}]};
test('lost POST response reconciles committed diary; retry never creates another POST',async()=>{
 const {c,run}=browser();let saved=false,posts=0;
 c.payload=payload;c.history=async()=>({meals:saved?[meal]:[]});c.save=async()=>{posts++;saved=true;throw Error('response lost')};
 run('diaryApi.getHistory=history; diaryApi.saveMeal=save');
 assert.equal((await run('saveRecognitionMeal(payload)')).id,56);
 assert.equal((await run('saveRecognitionMeal(payload)')).id,56);assert.equal(posts,1);
});
test('unknown save outcome, 401 and conflicting existing record are not success',async()=>{
 const {c,run}=browser();c.payload=payload;c.history=async()=>({meals:[]});c.save=async()=>{throw Error('network')};run('diaryApi.getHistory=history; diaryApi.saveMeal=save');
 await assert.rejects(run('saveRecognitionMeal(payload)'),/network/);
 c.save=async()=>{throw Object.assign(Error('expired'),{status:401})};run('diaryApi.saveMeal=save');await assert.rejects(run('saveRecognitionMeal(payload)'),e=>e.status===401);
 c.history=async()=>({meals:[{...meal,mealType:'DINNER'}]});run('diaryApi.getHistory=history');await assert.rejects(run('saveRecognitionMeal(payload)'),/thông tin khác/);
});
test('lost confirm response reconciles exact food/grams, mismatches fail',async()=>{
 const {c,run}=browser();c.review=async()=>{throw Object.assign(Error('already reviewed'),{status:409})};c.session=async()=>({items:[{id:34,status:'CONFIRMED',selectedFoodId:39,estimatedGrams:100}]});
 run('recognitionApi.reviewItem=review; recognitionApi.getSession=session');
 assert.equal((await run('confirmRecognitionItem(1,34,{foodId:39,consumedGrams:100})')).items[0].id,34);
 await assert.rejects(run('confirmRecognitionItem(1,34,{foodId:40})'),/already reviewed/);
 await assert.rejects(run('confirmRecognitionItem(1,34,{foodId:39})'),/already reviewed/);
});
test('a blank weight never reconciles with grams saved by another attempt',async()=>{
 const {c,run}=browser();
 c.payload=payload;
 c.history=async()=>({meals:[{...meal,items:[{recognitionItemId:34,consumedGrams:100}]}]});
 run('diaryApi.getHistory=history');
 await assert.rejects(run('findSavedRecognitionMeal(payload)'),/thông tin khác/);
});
test('clearing a predicted quantity must not silently restore the prediction on save',()=>{
 const {c,run}=browser();
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/core/catalog.js'),'utf8'),c);
 c.rows=[{id:34,status:'PREDICTED',predictedFoodId:39,estimatedGrams:155,userGrams:''}];
 assert.throws(()=>run('prepareRecognitionMeal(rows)'),/155/);
});
test('confidence warning is advisory and never presents model score as accuracy',()=>{
 const {run}=browser();assert.match(run('recognitionConfidence({confidenceScore:.3})'),/thấp/);
 assert.doesNotMatch(run('recognitionConfidence({confidenceScore:.9})'),/thấp/);
 assert.match(run('recognitionConfidence({confidenceScore:.9})'),/không phải độ chính xác/);
});
test('MIME and extension validation agrees with backend allowlist',()=>{
 const {c,run}=browser();c.showToast=()=>{};
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/events.js'),'utf8'),c);
 for(const [type,name,ok] of [['image/jpeg','photo.jpg',true],['image/jpg','photo.JPG',true],['image/png','photo.png',true],['image/webp','photo.webp',true],['image/heic','photo.heic',false],['image/gif','photo.gif',false],['image/png','file.exe',false]]) {
  c.file={type,name,size:100};assert.equal(run('isValidRecognitionImage(file)'),ok);
 }
 c.file={type:'image/png',name:'photo.png',size:0};assert.equal(run('isValidRecognitionImage(file)'),false);
});
test('real frontend API helpers reconcile a lost committed response over mock HTTP',async()=>{
 const {c,run}=browser();let saved=false,posts=0;c.payload=payload;
 c.fetch=async(url,opts)=>{
  assert.equal(opts.headers.Authorization,'Bearer test-token');
  if(opts.method==='POST') {assert.equal(JSON.parse(opts.body).items[0].recognitionItemId,34);posts++;saved=true;throw Error('connection lost after commit');}
  assert.match(url,/\/api\/v1\/diary\/history\?from=/);
  return {ok:true,status:200,json:async()=>({success:true,data:{meals:saved?[meal]:[]}})};
 };
 assert.equal((await run('saveRecognitionMeal(payload)')).id,56);assert.equal(posts,1);
 assert.equal((await run('saveRecognitionMeal(payload)')).id,56);assert.equal(posts,1);
});
test('upload event orchestration polls automatically and reaches single-food result',async()=>{
 const {c,run,calls}=browser();c.fileInput={disabled:false};c.showToast=()=>{};
 vm.runInContext(fs.readFileSync(path.join(__dirname,'../js/events.js'),'utf8'),c);
 c.file={type:'image/png',name:'food.png',size:100};
 run('setRecognitionImage = file => {state.selectedFile=file;state.recognitionSession=null}; loadRecognitionNutrition=async()=>{}; foodImageApi.upload=async()=>({secureUrl:"https://res.cloudinary.com/test.png"}); recognitionApi.createSession=async()=>({sessionId:12,status:"UPLOADED",items:[]}); recognitionApi.getSession=async()=>({sessionId:12,status:"COMPLETED",items:[{id:34,predictedFoodId:39}]})');
 await run('uploadAndCreateRecognitionSession(file)');await new Promise(resolve=>setImmediate(resolve));
 assert.equal(c.state.recognitionSession.status,'COMPLETED');assert.ok(calls.includes('recognition-single'));assert.equal(c.fileInput.disabled,false);
});
test('a cancelled poll never replaces the new session',async()=>{
 const {c,run}=browser();let finish;c.state.recognitionSession={sessionId:12,status:'UPLOADED'};
 c.pending=new Promise(resolve=>finish=resolve);c.loadRecognitionNutrition=async()=>{};run('recognitionApi.getSession=()=>pending');
 const work=run('beginRecognitionPolling(12)');run('stopRecognitionPolling()');c.state.recognitionSession={sessionId:99,status:'UPLOADED'};
 finish({sessionId:12,status:'COMPLETED',items:[]});await work;assert.equal(c.state.recognitionSession.sessionId,99);
});
