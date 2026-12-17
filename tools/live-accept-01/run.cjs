'use strict';
const fs = require('node:fs');
const path = require('node:path');
const { spawn, execFileSync } = require('node:child_process');
const { createRequire } = require('node:module');
const crypto = require('node:crypto');
const { Blocked, ResourceScope, deadline, finish, createRun, writeReport, Budget, fingerprint, record } = require('./evidence.cjs');
const { TASK, executionPolicy, authorize, readPrivate, validateManifest, verifyReceipt, requireThat, browserOutcome } = require('./preflight.cjs');
const { compareMenu, checkDrift } = require('./catalog-oracle.cjs');
const repo = path.resolve(__dirname,'../..'), workspace = path.dirname(repo), backend = path.join(repo,'backend');
const help = 'LIVE-ACCEPT-01: offline by default. Unit tests: node --test tools/live-accept-01/support.test.cjs\nLive (QA stage + separate authorization only): node tools/live-accept-01/run.cjs --live <private-authorization.json> <private-manifest.json>\n';
function selectHarness(harness,policy) {
    requireThat(typeof harness[policy.harness]==='function',policy.partial?'QA_PARTIAL_HARNESS_NOT_IMPLEMENTED':'QA_LIVE_HARNESS_NOT_IMPLEMENTED');
    return harness[policy.harness];
}
function providerBoundary(policy,budget) {
    const state={blockedProviderAttempts:0};
    const deny=()=>{state.blockedProviderAttempts++;throw new Error('ZERO_PROVIDER_ATTEMPT');};
    return {state,attempt:deny,reserveTile:()=>policy.partial?deny():budget.reserve('tiles'),
        places:packet=>{if(policy.partial)return deny();requireThat(packet.count===budget.phaseUsed.places+1,'COUNTER_SEQUENCE_MISMATCH');budget.reserve('places');},
        check:()=>{if(state.blockedProviderAttempts)throw new Error('ZERO_PROVIDER_ATTEMPT');}};
}
function partialEvidence(result) {
    // QA must supply explicit whole-case evidence; a component PASS is insufficient.
    const expected=['login','menu-contract','select-ingredients'];
    requireThat(result?.cases?.length===expected.length && expected.every(id=>result.cases.some(c=>c.id===id && c.status==='PASS')),'PARTIAL_COMPONENT_EVIDENCE_REQUIRED');
    const e=result.testcaseEvidence;
    requireThat(e && ['TC-LIVEACC-27','TC-LIVEACC-28','TC-LIVEACC-30'].every(id=>e[id]?.complete===true),'PARTIAL_WHOLE_CASE_EVIDENCE_REQUIRED');
    requireThat(e['TC-LIVEACC-30'].integrityScope==='CATALOG_PROJECTION_ONLY' && e['TC-LIVEACC-30'].bootstrapReadOnlyVerified===true,'PARTIAL_INTEGRITY_EVIDENCE_REQUIRED');
}
function workflow(env) {
    const interpreter = env.FOODAI_WORKFLOW_PYTHON || 'python';
    try { execFileSync(interpreter,['-B',path.join(workspace,'.agents/scripts/gate.py'),TASK,'test'],{cwd:workspace,stdio:'pipe',timeout:10000,windowsHide:true}); }
    catch (_) { throw new Blocked('WORKFLOW_TEST_GATE_REQUIRED'); }
}
function classpath() {
    const file = path.join(backend,'target/local-runtime-classpath.txt');
    requireThat(fs.existsSync(file),'OFFLINE_COMPILE_CLASSPATH_REQUIRED');
    return [path.join(backend,'target/local-live-accept'),path.join(backend,'target/classes'),fs.readFileSync(file,'utf8').trim()].join(path.delimiter);
}
function ownedJava(mode, input, env, event = () => {}) {
    requireThat(['verify','snapshot','launch'].includes(mode),'INVALID_JAVA_MODE');
    const cp=classpath();
    requireThat(fs.existsSync(path.join(backend,'target/local-live-accept/LiveAcceptanceLauncher.class')),'OFFLINE_JAVA_COMPILE_REQUIRED');
    const childEnv={...env};
    for(const key of ['JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS','SPRING_APPLICATION_JSON']) requireThat(!childEnv[key],'UNREVIEWED_JVM_OR_SPRING_OVERRIDE');
    const child=spawn('java',['-cp',cp,'LiveAcceptanceLauncher',mode],{cwd:backend,env:childEnv,stdio:['pipe','pipe','pipe'],windowsHide:true});
    let verified=null,snapshot=null,ready=null,pending='',outputBytes=0,stopped=false;
    const result=new Promise((resolve,reject)=>{
        child.on('error',()=>reject(new Blocked('JAVA_START_FAILED')));
        child.stdout.setEncoding('utf8');
        child.stdout.on('data',chunk=>{
            outputBytes+=chunk.length;
            if(outputBytes>4*1024*1024){child.kill();reject(new Blocked('JAVA_OUTPUT_LIMIT'));return;}
            pending+=chunk.toString('utf8');
            while(pending.includes('\n')) {
                const index=pending.indexOf('\n'),line=pending.slice(0,index).trim(); pending=pending.slice(index+1);
                if(!line.startsWith('LIVE_ACCEPT_IPC ')) continue; // Never persist raw Spring output.
                try {
                    const packet=JSON.parse(line.slice(16));
                    if(packet.type==='BLOCKED') throw new Blocked('JAVA_GUARD_BLOCKED');
                    if(packet.type==='VERIFIED'){verifyReceipt(input,packet.data);verified=packet.data;}
                    if(packet.type==='SNAPSHOT')snapshot=packet.data;
                    if(packet.type==='READY'){verifyReceipt(input,packet.data,{pid:child.pid,nonce:input.nonce});ready=packet.data;resolve({receipt:ready,snapshot:null});}
                    event(packet);
                } catch (_) { child.kill(); reject(new Blocked('JAVA_RECEIPT_INVALID_OR_BLOCKED')); }
            }
        });
        child.stderr.on('data',()=>{}); // Errors are reported by structured guard outcomes, never raw secret-bearing output.
        child.on('close',code=>{
            stopped=true;
            if(mode==='launch'){if(!ready)reject(new Blocked('JAVA_READY_MISSING'));}
            else if(code!==0)reject(code===2?new Blocked('JAVA_VERIFY_BLOCKED'):new Error('JAVA_CHILD_FAILED'));
            else if(!verified || (mode==='snapshot' && !snapshot))reject(new Blocked('JAVA_VERIFY_FAILED'));
            else resolve({receipt:verified,snapshot});
        });
        child.stdin.on('error',()=>reject(new Blocked('JAVA_PRIVATE_INPUT_FAILED')));
        child.stdin.end(JSON.stringify(input));
    });
    return { pid:child.pid, result,
        close:async()=>{if(stopped)return; child.kill(); await deadline(()=>new Promise(resolve=>child.once('close',resolve)),5000);},
        alive:()=>!stopped };
}
async function execute({ env=process.env, args=process.argv.slice(2), emit = value=>process.stdout.write(value+'\n') } = {}) {
    if(!args.length || args[0]==='--help'){emit(help);return 0;}
    requireThat(args.length===3 && args[0]==='--live','INVALID_ARGUMENTS');
    // Do not read any private input or spawn adapters unless the explicit gate is present.
    requireThat(env.FOODAI_LIVE_ACCEPT_OPT_IN===TASK,'EXPLICIT_OPT_IN_REQUIRED');
    const authorization=authorize(env,readPrivate(args[1]));
    const policy=executionPolicy(authorization);
    workflow(env);
    // QA owns integration logic. Its export is deliberately absent until stage test.
    const harness=require(path.join(repo,'frontend/tests/places-browser.cjs'));
    const accept=selectHarness(harness,policy);
    const manifest=validateManifest(readPrivate(args[2]));
    const nonce=crypto.randomBytes(24).toString('hex'); manifest.nonce=nonce;
    Object.assign(manifest,{authorized:true,authorizationScope:authorization.scope,authorizationExpiresAt:authorization.expiresAt,placesAllowance:policy.places});
    // Existing local configuration only; no config/secret creation or writes.
    for(const file of ['application.properties','credentials.local.properties']) requireThat(fs.existsSync(path.join(backend,'config',file)),'EXISTING_LOCAL_CONFIGURATION_REQUIRED');
    const locations=['credentials.local.properties','application.properties','geoapify.local.properties'].filter(f=>fs.existsSync(path.join(backend,'config',f))).map(f=>require('node:url').pathToFileURL(path.join(backend,'config',f)).href);
    const childEnv={...env,SPRING_CONFIG_ADDITIONAL_LOCATION:locations.join(',')};
    const base=path.join(workspace,'work',TASK,'evidence');fs.mkdirSync(base,{recursive:true});
    // Exclusive campaign path also prevents counter reset by rerunning the same authorization.
    const dir=createRun(base,authorization.campaignId);
    const budget=new Budget();
    if(!policy.partial)budget.begin('browser');
    const providers=providerBoundary(policy,budget);
    const owned=[],cleanups=[];let before=null,after=null;
    const resources=new ResourceScope((name,close)=>cleanups.push([name,close]));
    cleanups.push(['acceptance-shutdown',async()=>resources.stop()]);
    const probe=async mode=>{
        const process=ownedJava(mode,manifest,childEnv);owned.push(process);cleanups.push(['java-close',process.close]);
        return deadline(()=>process.result,30000);
    };
    cleanups.push(['integrity',async()=>{
        if(!before)return;
        after=(await probe('snapshot')).snapshot;
        const {now:beforeTime,...b}=before,{now:afterTime,...a}=after;
        checkDrift(b,a);
    }]);
    const startedAt=new Date().toISOString();
    const report=await finish({
        run:async report=>deadline(async()=>{
            before=(await probe('snapshot')).snapshot;
            const backendProcess=ownedJava('launch',manifest,childEnv,packet=>{
                if(packet.type==='PROVIDER_ATTEMPT') {
                    requireThat(packet.data.nonce===nonce,'COUNTER_NONCE_MISMATCH');
                    providers.places(packet.data);
                }
            });owned.push(backendProcess);cleanups.push(['backend-close',backendProcess.close]);
            const ready=await deadline(()=>backendProcess.result,120000);
            const frontendRequire=createRequire(path.join(repo,'frontend/package.json'));
            const browserResult=await deadline(()=>accept({
                backendOrigin:ready.receipt.origin,qaEmail:manifest.qaEmail,qaPassword:manifest.qaPassword,
                publicGps:{latitude:10.7725,longitude:106.6980,accuracy:25},
                chromium:{launch:options=>resources.create('browser',()=>frontendRequire('playwright').chromium.launch({...options,timeout:30000}))},registerCleanup:(name,close)=>cleanups.push([name,close]),
                reserveTile:()=>{resources.active();authorize(env,authorization);return providers.reserveTile();},
                providerAttempt:providers.attempt,
                verifyMenu:(body,request)=>{resources.active();return compareMenu(before,body,request);},
                snapshot:before,budget,runDirectory:dir,
                isBackendAlive:backendProcess.alive
            }),240000);
            browserOutcome(browserResult,report);
            providers.check();
            if(policy.partial)partialEvidence(browserResult);
            requireThat(budget.used.places<=2,'COUNTER_MISMATCH');
            if(!backendProcess.alive())throw new Error('BACKEND_CHILD_FAILED');
        },420000,'OVERALL_RUN_DEADLINE'),
        cleanups,
        write:report=>{
            // Also inspect the latch after every cleanup, including late callbacks.
            if(policy.partial && providers.state.blockedProviderAttempts)record(report,new Error('ZERO_PROVIDER_ATTEMPT'),'provider-boundary');
            const files=['tools/live-accept-01/run.cjs','tools/live-accept-01/preflight.cjs','tools/live-accept-01/catalog-oracle.cjs','tools/live-accept-01/evidence.cjs','backend/config/LiveAcceptanceLauncher.java','frontend/tests/places-browser.cjs'];
            const hashes=Object.fromEntries(files.map(file=>[file,crypto.createHash('sha256').update(fs.readFileSync(path.join(repo,file))).digest('hex')]));
            const metadata={task:TASK,campaignId:authorization.campaignId,startedAt,endedAt:new Date().toISOString(),mode:'LIVE_BROWSER_PUBLIC_GPS_SIMULATION',
                executionMode:policy.label,selectedScenarios:policy.scenarios,
                deferredScenarios:policy.partial?['TC-LIVEACC-29','TC-LIVEACC-31','TC-LIVEACC-32','TC-LIVEACC-33','TC-LIVEACC-34']:['TC-LIVEACC-32','TC-LIVEACC-33','TC-LIVEACC-34'],
                deferredOutcome:'NOT RUN',fullAcceptance:'NOT READY',release:'NOT READY',
                sourceHashes:hashes,counts:{...budget.used},blockedProviderAttempts:providers.state.blockedProviderAttempts,targetVerified:!!before,scopedSnapshotFingerprint:before?fingerprint({...before,now:undefined}):null,
                integrityScope:'CATALOG_PROJECTION_ONLY',nativeAcceptance:'NOT_RUN'};
            fs.writeFileSync(path.join(dir,'metadata.json'),JSON.stringify(metadata,null,2),{flag:'wx',mode:0o600});
            writeReport(dir,report);
        },emit
    });
    return report.exitCode;
}
module.exports={execute,ownedJava,workflow,classpath,selectHarness,providerBoundary,partialEvidence};
if(require.main===module)execute().then(code=>{process.exitCode=code;}).catch(error=>{
    process.stdout.write(JSON.stringify({status:error instanceof Blocked?'BLOCKED':'FAIL',code:error instanceof Blocked?error.code:'RUN_FAILED'})+'\n');
    process.exitCode=error instanceof Blocked?2:1;
});
