'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const os=require('node:os');
const path=require('node:path');
const E=require('./evidence.cjs'),P=require('./preflight.cjs'),C=require('./catalog-oracle.cjs');
const R=require('./run.cjs');

// Synthetic SHOW GRANTS corpus only. Shared verbatim with Java offline-check via
// FOODAI_OFFLINE_GRANT_CASES; never actual principals or database connections.
const grantAccount='`readonly`@`localhost`';
const grantSql=schema=>`GRANT SELECT ON ${schema}.* TO ${grantAccount}`;
const literalOff=grantSql('`foodai\\_staging`'),literalOn=grantSql('`foodai_staging`');
const grantCases=[
    {id:'off-literal',mode:false,grants:[literalOff],ok:true},
    {id:'off-wildcard',mode:false,grants:[literalOn],ok:false},
    {id:'on-literal',mode:true,grants:[literalOn],ok:true},
    {id:'on-unresolved-escape',mode:true,grants:[literalOff],ok:false},
    {id:'off-usage-select',mode:false,grants:[`GRANT USAGE ON *.* TO ${grantAccount}`,literalOff],ok:true},
    ...[undefined,null,'0','OFF',0,1,{}].map((mode,i)=>({id:`unknown-mode-${i}`,mode,grants:[literalOff],ok:false})),
    ...['`foodai`','`foodai%`','`Foodai\\_staging`','`foodai\\\\_staging`','`foodai_staging','foodai_staging`','`foodai\\_staging`.table','*'].map((s,i)=>({id:`schema-${i}`,mode:false,grants:[grantSql(s)],ok:false})),
    ...[
        `GRANT SELECT, INSERT ON \`foodai\\_staging\`.* TO ${grantAccount}`,
        `GRANT ALL PRIVILEGES ON \`foodai\\_staging\`.* TO ${grantAccount}`,
        `GRANT EXECUTE ON PROCEDURE x TO ${grantAccount}`,
        `${literalOff} WITH GRANT OPTION`,`${literalOff}; SELECT 1`,`${literalOff}\n`,
        'GRANT SELECT ON `foodai\\_staging`.* TO x',
        'GRANT SELECT ON `foodai\\_staging`.* TO ``@`localhost`',
        'GRANT SELECT ON `foodai\\_staging`.* TO `readonly`@`localhost',
        `GRANT \`role_read\` TO ${grantAccount}`,`REVOKE SELECT ON *.* FROM ${grantAccount}`,
        `GRANT USAGE ON *.* TO ${grantAccount} WITH GRANT OPTION`,
        `${literalOff} AS ${grantAccount}`,null,42
    ].map((sql,i)=>({id:`malformed-or-privilege-${i}`,mode:false,grants:[sql],ok:false})),
    {id:'select-required',mode:false,grants:[`GRANT USAGE ON *.* TO ${grantAccount}`],ok:false},
    {id:'empty-list',mode:false,grants:[],ok:false},
    {id:'role-deny',mode:false,roles:'role_read',grants:[literalOff],ok:false},
    {id:'mandatory-role-deny',mode:false,mandatoryRoles:'role_read',grants:[literalOff],ok:false}
];
if(process.env.FOODAI_GRANT_CORPUS_PATH)fs.writeFileSync(process.env.FOODAI_GRANT_CORPUS_PATH,JSON.stringify(grantCases));
for(const c of grantCases)test(`GP policy ${c.id}`,()=>{
    const invoke=()=>P.validatePrivileges(c.grants,c.roles??'NONE',c.mandatoryRoles??'',c.mode);
    if(c.ok)assert.equal(invoke(),true);
    else assert.throws(invoke,{code:typeof c.mode!=='boolean'?'PARTIAL_REVOKES_UNVERIFIED':
        c.roles||c.mandatoryRoles?'AMBIGUOUS_DB_ROLES':
        c.id==='select-required'?'STAGING_SELECT_REQUIRED':c.id==='empty-list'?'AMBIGUOUS_DB_ROLES':
        c.grants.some(g=>typeof g!=='string')?'INVALID_GRANT_EVIDENCE':'WRITE_OR_UNRESOLVED_DB_PRIVILEGE'});
});
test('GP receipt requires verified boolean mode',()=>{
    for(const partialRevokes of [undefined,null,'false',0])assert.throws(()=>P.verifyReceipt(manifest(),{...receipt(),partialRevokes}),{code:'PARTIAL_REVOKES_UNVERIFIED'});
});

test('R-H1 browser root and dependent cases survive parent file and stdout fallback',async()=>{
    for(const blocked of [false,true]) {
        const cases=[{id:'grocery',status:blocked?'BLOCKED':'FAIL',code:blocked?'LIVE_POI_EMPTY':'ASSERTION_FAILED'},
            {id:'filter',status:'BLOCKED',blockedBy:'grocery'}];
        let disk,output;
        const result=await E.finish({run:async report=>P.browserOutcome({status:cases[0].status,exitCode:blocked?2:1,cases},report),
            cleanups:[['server-close',async()=>{throw Error('CANARY_SECRET');}]],
            write:async report=>{disk=structuredClone(report);throw Error('write');},emit:value=>{output=JSON.parse(value);}});
        assert.deepEqual(disk.cases,cases);assert.deepEqual(output.cases,cases);
        assert.equal(result.root.caseId,'grocery');assert.equal(result.root.code,cases[0].code);
        assert.equal(result.secondary.length,2);assert.equal(result.exitCode,1);
        assert.doesNotMatch(JSON.stringify(output),/CANARY_SECRET/);
    }
});
test('R-H1 positive cases persisted and malformed case payloads cannot escape',()=>{
    const report={};P.browserOutcome({status:'PASS',exitCode:0,cases:[{id:'login',status:'PASS',secret:'CANARY'}]},report);
    assert.deepEqual(report.cases,[{id:'login',status:'PASS'}]);
    assert.throws(()=>P.browserOutcome({status:'PASS',exitCode:0,cases:[{id:'CANARY',status:'PASS'}]},{}));
});
test('R-H2 late browser factory is owned before await and closes after shutdown',async()=>{
    const cleanups=[];let resolve,closes=0;
    const scope=new E.ResourceScope((name,close)=>cleanups.push([name,close]));
    const pending=scope.create('browser',()=>new Promise(r=>{resolve=r;}));
    await Promise.resolve();assert.equal(cleanups.length,1);scope.stop();
    const rejected=assert.rejects(pending,{code:'ACCEPTANCE_STOPPED'});
    resolve({close:async()=>{closes++;}});await rejected;
    await cleanups[0][1]();assert.equal(closes,1);
    await assert.rejects(scope.create('browser',async()=>{throw Error('must not start');}),{code:'ACCEPTANCE_STOPPED'});
});
test('R-H2 pending context after parent timeout cannot resume acceptance or leak close',async()=>{
    const cleanups=[];let resolveContext,contextCloses=0,browserCloses=0,continued=false;
    const scope=new E.ResourceScope((name,close)=>cleanups.push([name,close]));
    const browser=await scope.create('browser',async()=>({close:async()=>{browserCloses++;},newContext:()=>new Promise(r=>{resolveContext=r;})}));
    const context=browser.newContext();await Promise.resolve();
    const task=context.then(()=>{continued=true;});task.catch(()=>{});
    const report=await E.finish({run:()=>E.deadline(()=>task,10),cleanups:[['shutdown',async()=>scope.stop()],...cleanups],ms:10,write:async()=>{},emit:()=>{}});
    assert.notEqual(report.exitCode,0);assert.equal(browserCloses,1);
    resolveContext({close:async()=>{contextCloses++;}});await assert.rejects(task,{code:'ACCEPTANCE_STOPPED'});
    assert.equal(contextCloses,1);assert.equal(continued,false);
});
test('R-H1 actual result file retains root and cases without arbitrary fields',async()=>{
    const dir=fs.mkdtempSync(path.join(os.tmpdir(),'foodai-result-unit-'));
    try {
        let output;
        const result=await E.finish({run:async report=>P.browserOutcome({status:'BLOCKED',exitCode:2,cases:[{id:'grocery',status:'BLOCKED',code:'LIVE_POI_EMPTY',secret:'CANARY'}]},report),write:report=>E.writeReport(dir,report),emit:value=>{output=JSON.parse(value);}});
        const disk=JSON.parse(fs.readFileSync(path.join(dir,'result.json'),'utf8'));
        assert.equal(result.exitCode,2);assert.deepEqual(disk.root,output.root);assert.deepEqual(disk.cases,output.cases);
        assert.equal(disk.root.code,'LIVE_POI_EMPTY');assert.doesNotMatch(JSON.stringify(disk),/CANARY/);
    } finally {fs.unlinkSync(path.join(dir,'result.json'));fs.rmdirSync(dir);}
});
test('R-H2 close rejections remain secondary and do not prevent independent closes',async()=>{
    const cleanups=[];let closed=0;
    const scope=new E.ResourceScope((name,close)=>cleanups.push([name,close]));
    await scope.create('browser',async()=>({close:async()=>{throw Error('CANARY');}}));
    await scope.create('context',async()=>({close:async()=>{closed++;}}));
    const report=await E.finish({run:async()=>{throw new E.Blocked('DEADLINE');},cleanups:[['shutdown',async()=>scope.stop()],...cleanups],write:async()=>{},emit:()=>{}});
    assert.equal(closed,1);assert.equal(report.status,'FAIL');assert.equal(report.root.code,'DEADLINE');
    assert.equal(report.secondary[0].phase,'owned-browser-close');
});
test('R-H2 normal resource use and repeated cleanup close each resource once',async()=>{
    const cleanups=[];let closed=0;
    const scope=new E.ResourceScope((name,close)=>cleanups.push([name,close]));
    const browser=await scope.create('browser',async()=>({close:async()=>{closed++;},newContext:async()=>({close:async()=>{closed++;},newPage:async()=>({close:async()=>{closed++;},title(){return 'fixture';}})})}));
    const context=await browser.newContext(),page=await context.newPage();assert.equal(page.title(),'fixture');
    scope.stop();for(const [,close] of cleanups)await close();await page.close();await context.close();await browser.close();
    assert.equal(closed,3);assert.throws(()=>page.title(),{code:'ACCEPTANCE_STOPPED'});
});
const env={FOODAI_LIVE_ACCEPT_OPT_IN:P.TASK};
const authorization=()=>({task:P.TASK,approved:true,scope:'READ_ONLY_STAGING',campaignId:'unit-only',authorizedBy:'QA fixture',expiresAt:new Date(Date.now()+3600000).toISOString(),placesLimit:4,tileLimit:160,offlineVerified:true,providerPolicyVerified:true});
const partialAuthorization=()=>({...authorization(),executionScope:P.PARTIAL_SCOPE,scenarios:[...P.PARTIAL_CASES],automatedPlacesLimit:0,automatedTileLimit:0,automaticRetry:false,nativeAuthorized:false,providerPolicyVerified:false});
test('ZP explicit authorization and legacy full policy remain distinct',()=>{
    const env={FOODAI_LIVE_ACCEPT_OPT_IN:P.TASK};
    assert.equal(P.authorize(env,partialAuthorization()).providerPolicyVerified,false);
    assert.deepEqual(P.executionPolicy(partialAuthorization()),{partial:true,places:0,tiles:0,scenarios:[...P.PARTIAL_CASES],label:'PARTIAL — ZERO PROVIDER',harness:'partialAcceptance'});
    assert.equal(P.executionPolicy(authorization()).partial,false);
    assert.throws(()=>P.authorize(env,{...authorization(),providerPolicyVerified:false}),{code:'OFFLINE_OR_PROVIDER_READINESS_REQUIRED'});
});
for(const [i,patch] of [
    {executionScope:'UNKNOWN'}, {executionScope:null}, {executionScope:'AUTOMATED_TC27_TC31_ONLY'},
    {scenarios:['TC-LIVEACC-27','TC-LIVEACC-28','TC-LIVEACC-28']},{scenarios:['TC-LIVEACC-27','TC-LIVEACC-28']},
    {scenarios:[...P.PARTIAL_CASES,'TC-LIVEACC-29']},{automatedPlacesLimit:2},{automatedTileLimit:48},
    {automatedPlacesLimit:undefined},{automatedTileLimit:'0'},{automaticRetry:true},{nativeAuthorized:true},
    {approved:false},{offlineVerified:false},{scope:'PRODUCTION'},{placesLimit:0},{tileLimit:0},
    {expiresAt:'2000-01-01'},{expiresAt:new Date(Date.now()+25*3600000).toISOString()},{authorizedBy:''}
].entries())test(`ZP malformed/ambiguous authorization ${i}`,()=>{
    assert.throws(()=>P.authorize({FOODAI_LIVE_ACCEPT_OPT_IN:P.TASK},{...partialAuthorization(),...patch}),E.Blocked);
});
test('ZP missing opt-in and full contradictory scope rejected',()=>{
    assert.throws(()=>P.authorize({},partialAuthorization()),{code:'EXPLICIT_OPT_IN_REQUIRED'});
    for(const patch of [{automatedPlacesLimit:0},{automatedTileLimit:0},{automaticRetry:true},{scenarios:[...P.PARTIAL_CASES]}])
        assert.throws(()=>P.authorize({FOODAI_LIVE_ACCEPT_OPT_IN:P.TASK},{...authorization(),...patch}),E.Blocked);
});
test('ZP missing partial export fails closed and never uses full harness',()=>{
    let calls=0;const full=()=>{calls++;};
    assert.throws(()=>R.selectHarness({liveAcceptance:full},P.executionPolicy(partialAuthorization())),{code:'QA_PARTIAL_HARNESS_NOT_IMPLEMENTED'});
    assert.equal(calls,0);
    assert.equal(R.selectHarness({liveAcceptance:full},P.executionPolicy(authorization())),full);
});
test('ZP callbacks reject without consuming or transferring allowance',()=>{
    const budget=new E.Budget(),boundary=R.providerBoundary(P.executionPolicy(partialAuthorization()),budget);
    for(const invoke of [()=>boundary.reserveTile(),()=>boundary.places({count:1}),()=>boundary.attempt()])assert.throws(invoke,Error);
    assert.equal(boundary.state.blockedProviderAttempts,3);assert.deepEqual(budget.used,{places:0,tiles:0});
    assert.equal(budget.phase,null);assert.throws(()=>boundary.check(),Error);
});
test('ZP full counters still enforce original caps',()=>{
    const budget=new E.Budget();budget.begin('browser');const boundary=R.providerBoundary(P.executionPolicy(authorization()),budget);
    boundary.places({count:1});boundary.places({count:2});assert.throws(()=>boundary.places({count:3}),{code:'REQUEST_BUDGET_EXHAUSTED'});
    for(let i=0;i<48;i++)boundary.reserveTile();assert.throws(()=>boundary.reserveTile(),{code:'REQUEST_BUDGET_EXHAUSTED'});
    assert.deepEqual(budget.used,{places:2,tiles:48});
});
test('ZP component success cannot substitute whole-case completeness',()=>{
    const result={cases:['login','menu-contract','select-ingredients'].map(id=>({id,status:'PASS'}))};
    assert.throws(()=>R.partialEvidence(result),{code:'PARTIAL_WHOLE_CASE_EVIDENCE_REQUIRED'});
    result.testcaseEvidence=Object.fromEntries(P.PARTIAL_CASES.map(id=>[id,{complete:true}]));
    assert.throws(()=>R.partialEvidence(result),{code:'PARTIAL_INTEGRITY_EVIDENCE_REQUIRED'});
    Object.assign(result.testcaseEvidence['TC-LIVEACC-30'],{integrityScope:'CATALOG_PROJECTION_ONLY',bootstrapReadOnlyVerified:true});
    R.partialEvidence(result);
    result.cases.push({id:'grocery',status:'PASS'});assert.throws(()=>R.partialEvidence(result),{code:'PARTIAL_COMPONENT_EVIDENCE_REQUIRED'});
});
test('ZP swallowed or cleanup-time provider attempt cannot yield PASS',async()=>{
    const boundary=R.providerBoundary(P.executionPolicy(partialAuthorization()),new E.Budget());let output;
    const result=await E.finish({run:async()=>{},cleanups:[['late-attempt',async()=>{try{boundary.attempt();}catch(_){/* app swallowed rejection */}}]],
        write:report=>{if(boundary.state.blockedProviderAttempts)E.record(report,new Error(),'provider-boundary');},emit:s=>{output=JSON.parse(s);}});
    assert.equal(result.status,'FAIL');assert.equal(output.exitCode,1);assert.equal(result.root.phase,'provider-boundary');
});
test('ZP provider failure preserves root and cleanup secondary evidence',async()=>{
    const boundary=R.providerBoundary(P.executionPolicy(partialAuthorization()),new E.Budget());let persisted;
    const result=await E.finish({run:async()=>{throw new E.Blocked('CATALOG_DRIFT');},
        cleanups:[['late-attempt',async()=>{try{boundary.attempt();}catch(_){};}],['browser-close',async()=>{throw Error('private payload');}]],
        write:report=>{if(boundary.state.blockedProviderAttempts)E.record(report,new Error(),'provider-boundary');persisted=structuredClone(report);},emit:()=>{}});
    assert.equal(result.root.code,'CATALOG_DRIFT');assert.equal(result.status,'FAIL');assert.equal(result.exitCode,1);
    assert.deepEqual(persisted.secondary.map(s=>s.phase),['browser-close','provider-boundary']);
    assert.doesNotMatch(JSON.stringify(persisted),/private payload/);
});
const manifest=()=>({dbUrl:P.DB_URL,hostname:'fixture-host',serverUuid:'11111111-1111-1111-1111-111111111111',owner:'fixture-owner',qaEmail:'qa@example.invalid',qaPassword:'unit-only',qaOwned:true,dbUsername:'readonly',dbPassword:'unit-only',nonce:'a'.repeat(48),ddlAuto:'validate',sqlInit:'never'});
const grants=[`GRANT USAGE ON *.* TO ${grantAccount}`,literalOff];
const receipt=()=>({database:'foodai_staging',hostname:'fixture-host',serverUuid:manifest().serverUuid,owner:'fixture-owner',port:3306,qaActive:true,profileExists:true,settingsExist:true,qaOwned:true,grants,roles:'NONE',mandatoryRoles:'',partialRevokes:false,pid:123,nonce:manifest().nonce,actualDataSourceVerified:true,effectiveConfigurationVerified:true,providerCounterVerified:true,origin:'http://127.0.0.1:4567'});
test('U1 help/import is offline and explicit opt-in precedes private file access',async()=>{
    let output='';assert.equal(await R.execute({env:{},args:[],emit:s=>{output+=s;}}),0);assert.match(output,/offline by default/);
    await assert.rejects(R.execute({env:{},args:['--live','DOES_NOT_EXIST','DOES_NOT_EXIST']}),{code:'EXPLICIT_OPT_IN_REQUIRED'});
});
test('U1 authorization is distinct from opt-in and time bounded',()=>{
    assert.equal(P.authorize(env,authorization()).task,P.TASK);
    for(const patch of [{approved:false},{scope:'PRODUCTION'},{expiresAt:'2000-01-01'},{expiresAt:new Date(Date.now()+25*3600000).toISOString()},{placesLimit:5},{tileLimit:161},{offlineVerified:false},{providerPolicyVerified:false}])assert.throws(()=>P.authorize(env,{...authorization(),...patch}),E.Blocked);
    assert.throws(()=>P.authorize({},authorization()),E.Blocked);
});
test('U2 URL parser rejects credentials, suffix trick, extra path and nonloopback',()=>{
    assert.equal(P.origin('http://127.0.0.1:4567'),'http://127.0.0.1:4567');
    for(const u of ['http://127.0.0.1:8080@evil.example','http://localhost:8080','https://127.0.0.1:4567','http://127.0.0.1:4567/path','http://127.0.0.1:4567/?token=secret'])assert.throws(()=>P.origin(u),E.Blocked);
    assert.throws(()=>P.validateManifest({...manifest(),dbUrl:P.DB_URL.replace('foodai_staging','foodai')}),E.Blocked);
});
test('U2 independent identity mismatch refuses ready receipt',()=>{
    assert.equal(P.verifyReceipt(manifest(),receipt(),{pid:123,nonce:manifest().nonce}),true);
    for(const patch of [{database:'foodai'},{hostname:'other'},{serverUuid:'other'},{owner:'other'},{port:3307},{pid:999},{nonce:'other'},{actualDataSourceVerified:false},{effectiveConfigurationVerified:false},{providerCounterVerified:false}])assert.throws(()=>P.verifyReceipt(manifest(),{...receipt(),...patch},{pid:123,nonce:manifest().nonce}),E.Blocked);
});
test('U3 ordinary SELECT allowed; roles/write/global/EXECUTE/grant option refused',()=>{
    assert.equal(P.validatePrivileges(grants,'NONE','',false),true);
    for(const g of ['GRANT ALL PRIVILEGES ON `foodai_staging`.* TO x','GRANT SELECT, INSERT ON `foodai_staging`.* TO x','GRANT SELECT ON *.* TO x','GRANT EXECUTE ON PROCEDURE x TO y','GRANT SELECT ON `foodai_staging`.* TO x WITH GRANT OPTION','GRANT `role_read` TO x'])assert.throws(()=>P.validatePrivileges([g],'NONE','',false),{code:'WRITE_OR_UNRESOLVED_DB_PRIVILEGE'});
    assert.throws(()=>P.validatePrivileges(grants,'role','',false),{code:'AMBIGUOUS_DB_ROLES'});assert.throws(()=>P.validatePrivileges(grants,'NONE','mandatory_role',false),{code:'AMBIGUOUS_DB_ROLES'});
});
test('U3 existing designated QA rows and ownership are mandatory',()=>{
    for(const key of ['qaActive','profileExists','settingsExist','qaOwned'])assert.throws(()=>P.verifyReceipt(manifest(),{...receipt(),[key]:false}),E.Blocked);
    assert.throws(()=>P.validateManifest({...manifest(),qaOwned:false}),E.Blocked);
});
test('U4 missing or unsafe private input refuses without generating files',()=>{
    assert.throws(()=>P.readPrivate(path.join(os.tmpdir(),'missing-live-input-'+Date.now())));
    assert.throws(()=>P.validateManifest({...manifest(),nonce:'invalid'}),E.Blocked);
    assert.throws(()=>P.validateManifest({...manifest(),ddlAuto:'update'}),E.Blocked);
});
test('U5 decimal quantities round up at scale12, without float loss',()=>{
    assert.equal(C.fixed(C.div(C.decimal('1'),C.decimal('3')),12,'CEILING'),'0.333333333334');
    assert.equal(C.equal('9007199254740993.01','9007199254740993.010'),true);
    assert.equal(C.equal(null,0),false);assert.throws(()=>C.decimal('1e10'),E.Blocked);
    assert.throws(()=>C.div(C.decimal('1'),C.decimal('0')),E.Blocked);
});
const now='2026-11-25T00:00:00Z';
const line=(patch={})=>({quantity:'100',unit:'G',state:'RAW',nutrition:{state:'RAW',permissionVerified:true,kcal:'50',proteinG:'2',fatG:null,carbsG:'10'},price:{amount:'20000',basisQuantity:'1',unit:'KG',currency:'VND',region:'TEST',observedAt:now,permissionVerified:true,referenceOnly:true},...patch});
test('U5 G/KG quantity and nutrition per100g scale independently of servings',()=>{
    const e=C.estimate(line(),4,2,'TEST',now);assert.equal(e.quantity,'200.000000000000');assert.equal(C.equal(e.values.kcal,'100'),true);assert.equal(C.equal(e.values.costVnd,'4000'),true);
    const kg=C.estimate(line({quantity:'0.1',unit:'KG'}),4,2,'TEST',now);assert.equal(C.equal(kg.values.kcal,e.values.kcal),true);
});
test('U6 ML/L/PIECE are not invented mass conversions',()=>{
    for(const unit of ['ML','L','PIECE']) {const e=C.estimate(line({unit}),1,1,'TEST',now);assert.equal(e.values.kcal,null);assert.equal(e.values.costVnd,null);}
});
test('U6 raw/cooked/unknown state mismatch keeps nutrition unknown',()=>{
    for(const state of ['COOKED','UNKNOWN']) assert.equal(C.estimate(line({state}),1,1,'TEST',now).values.kcal,null);
    assert.equal(C.estimate(line({nutrition:null}),1,1,'TEST',now).values.kcal,null);
});
test('U6 price region/future/stale/reference/permission cases stay unknown',()=>{
    for(const patch of [{region:'OTHER'},{observedAt:'2026-11-26T00:00:00Z'},{observedAt:'2026-11-17T23:59:59Z'},{referenceOnly:false},{permissionVerified:false},{unit:'PIECE'}])assert.equal(C.estimate(line({price:{...line().price,...patch}}),1,1,'TEST',now).values.costVnd,null);
    assert.equal(C.estimate(line(),1,1,null,now).values.costVnd,null);
    assert.notEqual(C.estimate(line({price:{...line().price,observedAt:'2026-11-18T00:00:00Z'}}),1,1,'TEST',now).values.costVnd,null);
});
test('U6 unknown/partial/complete zero/empty coverage do not conflate null with zero',()=>{
    assert.deepEqual(C.coverage([null,null],2),{status:'UNKNOWN',total:null,knownSubtotal:null,perServing:null,knownPerServing:null,missingCount:2});
    assert.equal(C.coverage(['1',null],2).total,null);assert.equal(C.coverage(['1',null],2).knownSubtotal,'1.00');
    assert.equal(C.coverage(['0'],2).status,'COMPLETE');assert.equal(C.coverage(['0'],2).total,'0.00');assert.equal(C.coverage([],2).status,'EMPTY');
    assert.equal(C.fixed(C.decimal('1.001'),2,'CEILING'),'1.01');assert.equal(C.fixed(C.decimal('1.005'),2),'1.01');
    assert.equal(C.coverage(['0.005'],2).perServing,'0.00'); // Portion from raw nutrition, not rounded total.
    assert.equal(C.coverage(['0.005'],2,true).perServing,'0.01'); // Engine cost portion from rounded subtotal.
});
const provenance={source_name:'QA source',source_record_id:'QA record',source_url:'https://example.invalid/recipe',license_code:'QA_TEST_ONLY',permission_verified:1,source_updated_at:null,retrieved_at:now};
function snapshot(count){const s={now,recipes:[],lines:[],steps:[],nutrition:[],prices:[]};for(let i=0;i<count;i++){s.recipes.push({id:i+1,recipe_key:'dynamic-'+i,food_id:null,title:'QA only '+i,yield_servings:'2',...provenance});s.lines.push({recipe_id:i+1,ingredient_key:'rice-'+i,quantity:'100',unit_code:'G',food_state:'RAW',name_vi:'QA ingredient',...Object.fromEntries(Object.entries(provenance).map(([k,v])=>['i_'+k,v]))});s.steps.push({recipe_id:i+1,step_number:1,instruction:'QA only step'});}return s;}
test('U5 catalog accepts 0,1,5,7 counts and dynamic keys, no pilot assumption',()=>{for(const count of [0,1,5,7])assert.equal(C.snapshotRecipes(snapshot(count)).size,count);});
test('U5 unpublished source/invalid permission excludes candidate',()=>{const s=snapshot(1);s.recipes[0].permission_verified=0;assert.equal(C.snapshotRecipes(s).size,0);});
test('U7 snapshot drift blocks instead of changing expected values',()=>{assert.equal(C.checkDrift(snapshot(1),snapshot(1)),true);assert.throws(()=>C.checkDrift(snapshot(1),snapshot(2)),{code:'CATALOG_DRIFT'});});
test('U7 independent snapshot oracle validates response and rejects forged quantities/status',()=>{
    const s=snapshot(1),r=s.recipes[0],l=s.lines[0],metrics={};for(const key of ['kcal','proteinG','fatG','carbsG','costVnd'])metrics[key]=C.coverage([null],2);
    const response={status:'UNVERIFIED_COST',budgetStatus:'UNVERIFIED_COST',dataStatus:'UNKNOWN',referenceOnly:true,budgetVnd:100000,people:2,meals:[{mealNumber:1,dishes:[{recipeId:1,recipeKey:r.recipe_key,foodId:null,title:r.title,servings:2,steps:['QA only step'],recipeSource:C.source(r),ingredients:[{key:l.ingredient_key,name:l.name_vi,state:'RAW',unit:'G',quantity:100,ingredientSource:C.source(l,'i_'),nutritionSource:null,priceSource:null}],estimates:{metrics}}]}],estimates:Object.fromEntries(Object.keys(metrics).map(k=>[k,{status:'UNKNOWN',total:null,knownSubtotal:null,perPersonAllMeals:null,missingIngredientCount:1}]))};
    const request={people:2,budgetVnd:100000,mealCount:1,allowUnverifiedCost:true};assert.equal(C.compareMenu(s,response,request).positiveFlow,true);
    const forged=structuredClone(response);forged.meals[0].dishes[0].ingredients[0].quantity=101;assert.throws(()=>C.compareMenu(s,forged,request),E.Blocked);
    assert.throws(()=>C.compareMenu(s,response,{...request,allowUnverifiedCost:false}),{code:'FALSE_BUDGET_GUARANTEE'});
});
test('U8 reserve before requests, failures are not refunded, phase/campaign caps',()=>{
    const b=new E.Budget();b.begin('browser');b.reserve('places');b.reserve('places');assert.throws(()=>b.reserve('places'),{code:'REQUEST_BUDGET_EXHAUSTED'});
    for(let i=0;i<48;i++)b.reserve('tiles');assert.throws(()=>b.reserve('tiles'),E.Blocked);assert.throws(()=>b.begin('phone'),E.Blocked);
    const exhausted=new E.Budget({places:4,tiles:160});exhausted.begin('phone');assert.throws(()=>exhausted.reserve('places'),E.Blocked);assert.throws(()=>exhausted.reserve('tiles'),E.Blocked);
});
test('U8 directions allows destination only, refuses JWT/origin/userinfo',()=>{
    const valid='https://www.google.com/maps/dir/?api=1&destination=10.7725%2C106.698&travelmode=walking';assert.equal(P.directions(valid),true);
    for(const u of [valid+'&origin=10,106',valid+'&token=secret',valid.replace('www.google.com','user:secret@www.google.com'),valid.replace('10.7725%2C106.698','91%2C106')])assert.throws(()=>P.directions(u),E.Blocked);
});
test('U9 root failure remains primary and all cleanup functions attempted independently',async()=>{
    const calls=[],report=await E.finish({run:async()=>{throw new Error('ROOT private payload');},cleanups:[['browser-close',async()=>{calls.push('browser');throw Error('secondary');}],['server-close',async()=>{calls.push('server');}]],write:async()=>{},emit:()=>{}});
    assert.deepEqual(calls,['browser','server']);assert.equal(report.root.phase,'run');assert.equal(report.secondary[0].phase,'browser-close');assert.equal(report.exitCode,1);
});
test('U9 scenario PASS plus cleanup reject is FAIL, BLOCKED plus cleanup is FAIL',async()=>{
    for(const blocked of [false,true]){const r=await E.finish({run:async()=>{if(blocked)throw new E.Blocked('MISSING_FIXTURE');},cleanups:[['browser-close',async()=>{throw Error('close');}]],write:async()=>{},emit:()=>{}});assert.equal(r.status,'FAIL');assert.equal(r.exitCode,1);}
});
test('U9 pure BLOCKED is nonzero, not falsely PASS',async()=>{const r=await E.finish({run:async()=>{throw new E.Blocked('MISSING_FIXTURE');},write:async()=>{},emit:()=>{}});assert.equal(r.exitCode,2);});
test('LA-H1 catalog drift at integrity is BLOCKED with original code and independent cleanup',async()=>{
    const seen=[];let disk;
    const r=await E.finish({run:async()=>{},cleanups:[
        ['integrity',async()=>{C.checkDrift({catalog:'before'},{catalog:'after'});}],
        ['browser-close',async()=>{seen.push('browser');}],['server-close',async()=>{seen.push('server');}]],
        write:async report=>{seen.push('report');disk=structuredClone(report);},emit:()=>{}});
    assert.equal(r.status,'BLOCKED');assert.equal(r.exitCode,2);
    assert.deepEqual(r.root,{phase:'integrity',code:'CATALOG_DRIFT'});assert.deepEqual(r.secondary,[]);
    assert.deepEqual(seen,['browser','server','report']);assert.equal(disk.status,'BLOCKED');assert.deepEqual(disk.root,r.root);
});
test('LA-H1 integrity drift remains secondary when an earlier root failure exists',async()=>{
    const r=await E.finish({run:async()=>{throw Error('root');},cleanups:[['integrity',async()=>{C.checkDrift({a:1},{a:2});}]],write:async()=>{},emit:()=>{}});
    assert.equal(r.status,'FAIL');assert.equal(r.exitCode,1);assert.equal(r.root.phase,'run');
    assert.deepEqual(r.secondary,[{phase:'integrity',code:'CATALOG_DRIFT'}]);
});
test('LA-H1 only expected integrity drift qualifies; actual cleanup errors stay FAIL',async()=>{
    for(const [phase,error] of [['browser-close',new E.Blocked('CATALOG_DRIFT')],['server-close',new E.Blocked('CATALOG_DRIFT')],['integrity',new E.Blocked('JAVA_VERIFY_FAILED')],['integrity',Error('unexpected')]]) {
        const r=await E.finish({run:async()=>{},cleanups:[[phase,async()=>{throw error;}]],write:async()=>{},emit:()=>{}});
        assert.equal(r.status,'FAIL',phase);assert.equal(r.exitCode,1,phase);
    }
    for(const phase of ['browser-close','server-close']) {
        const r=await E.finish({run:async()=>{},cleanups:[['integrity',async()=>{throw new E.Blocked('CATALOG_DRIFT');}],[phase,async()=>{throw Error('close');}]],write:async()=>{},emit:()=>{}});
        assert.equal(r.status,'FAIL');assert.equal(r.exitCode,1);assert.equal(r.root.code,'CATALOG_DRIFT');assert.equal(r.secondary[0].phase,phase);
    }
});
test('U9 browser negative exit, false PASS, empty/missing receipt cannot become success',()=>{
    assert.equal(P.browserOutcome({status:'PASS',exitCode:0,cases:[{status:'PASS'}]}),true);
    for(const value of [undefined,{status:'PASS',exitCode:1,cases:[{status:'PASS'}]},{status:'PASS',exitCode:0,cases:[]},{status:'PASS',exitCode:0,cases:[{status:'FAIL'}]},{status:'FAIL',exitCode:1}])assert.throws(()=>P.browserOutcome(value),Error);
    assert.throws(()=>P.browserOutcome({status:'BLOCKED',exitCode:2}),{code:'BROWSER_ACCEPTANCE_BLOCKED'});
});
test('U10 report-write failure falls back to stdout and preserves root/secondary without payload',async()=>{
    let output='';const r=await E.finish({run:async()=>{throw Error('account=CANARY_SECRET');},cleanups:[['browser-close',async()=>{throw Error('Bearer CANARY_TOKEN');}]],write:async()=>{throw Error('file');},emit:s=>{output=s;}});
    assert.equal(r.exitCode,1);assert.equal(r.reportWritten,false);assert.equal(r.secondary.length,2);assert.doesNotMatch(output,/CANARY|Bearer/);assert.equal(JSON.parse(output).root.phase,'run');
});
test('U10 stdout failure also stays FAIL; arbitrary run data is not emitted',async()=>{
    let output='';const r=await E.finish({run:async r=>{r.secret='CANARY_SECRET';},write:async()=>{},emit:s=>{output=s;throw Error('stdout');}});assert.doesNotMatch(output,/CANARY/);assert.equal(r.exitCode,1);
});
test('U10 exclusive run paths refuse overwrite and traversal',()=>{
    const root=fs.mkdtempSync(path.join(os.tmpdir(),'foodai-qa-unit-'));const created=E.createRun(root,'unique');assert.ok(fs.existsSync(created));assert.throws(()=>E.createRun(root,'unique'));assert.throws(()=>E.createRun(root,'../escape'),E.Blocked);
    // Owned unit-test empty directories only; never dataset/staging or user files.
    fs.rmdirSync(created);fs.rmdirSync(root);
});
test('U10 redactor covers supplied private data, Bearer/JWT/email',()=>{
    const text=E.redact('CANARY_SECRET Bearer TOKEN qa@example.invalid coordinate', ['CANARY_SECRET','coordinate']);assert.doesNotMatch(text,/CANARY_SECRET|TOKEN|qa@|coordinate/);
});
test('U11 finite deadline does not hang on unresolved cleanup',async()=>{
    let closed=false;const r=await E.finish({run:async()=>{},ms:15,cleanups:[['browser-close',()=>new Promise(()=>{})],['server-close',async()=>{closed=true;}]],write:async()=>{},emit:()=>{}});assert.equal(closed,true);assert.equal(r.exitCode,1);
});
