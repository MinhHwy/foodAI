const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const read = file => fs.readFileSync(path.join(__dirname, '../js', file), 'utf8');
// Synthetic fixtures only; no browser location, services, persistence or network.
const poi = (id = 'a') => ({id,name:'QA <unsafe>',address:null,categories:['commercial.supermarket'],latitude:10.001,longitude:106.001,distanceMeters:100});
function element() {
    const classes = new Set();
    return {hidden:false,dataset:{},children:[],textContent:'',scrollTop:0,isConnected:true,attrs:{},
        classList:{toggle(k,on){on?classes.add(k):classes.delete(k);},contains:k=>classes.has(k)},
        setAttribute(k,v){this.attrs[k]=v;},append(...nodes){this.children.push(...nodes);},
        querySelector(){return null;},scrollIntoView(){this.scrolled=true;}};
}
function fixture({observer = true} = {}) {
    const location = {status:'success',error:null,position:{latitude:10,longitude:106,accuracy:10,capturedAt:1}};
    // Legacy map cases explicitly exercise the unchanged restaurant branch.
    const nearby = {mode:'restaurant',category:'all',radiusMeters:1500,consent:true,status:'success',places:[poi()],selectedId:null};
    const nodes = {'nearby-map':element(),'nearby-tile-status':element()};
    const list = element(), slots = {};
    for (const key of ['controls','results','availability']) {
        slots[key]=element();slots[key].writes=0;
        Object.defineProperty(slots[key],'innerHTML',{set(v){this.html=v;this.writes++;},get(){return this.html||'';}});
        if(key==='results')slots[key].querySelector=()=>list;
    }
    let rootVisible=true;
    const root={querySelector:s=>slots[s.match(/="(.*?)"/)?.[1]]||null};
    const counts={maps:0,removed:0,tiles:0,fit:0,view:0,resize:0,markerCreated:0,markerRemoved:0,disconnected:0};
    const frames=new Map(), handlers={}, tileHandlers={}, rows=[];let frame=0, resizeCallback;
    const document={getElementById:id=>nodes[id],createElement:element,activeElement:null,
        querySelector:s=>s==='.nearby-page'&&rootVisible?root:null,querySelectorAll:()=>rows};
    const c=vm.createContext({URL,AbortController,document,window:{addEventListener(k,fn){handlers[k]=fn;},removeEventListener(k){delete handlers[k];}},
        requestAnimationFrame:fn=>{frames.set(++frame,fn);return frame;},cancelAnimationFrame:id=>frames.delete(id),
        pageHeading:(t,d)=>`<h1>${t}</h1><p>${d}</p>`,icon:()=>'',
        esc:v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))});
    if(observer)c.ResizeObserver=class {constructor(fn){resizeCallback=fn;}observe(){}disconnect(){counts.disconnected++;}};
    c.window.FoodAILocation={getSnapshot:()=>location,subscribe(){}};
    c.window.FoodAINearby={getSnapshot:()=>nearby,select(id){if(nearby.places.some(p=>p.id===id))nearby.selectedId=id;}};
    const maps=[],markers=[],circles=[];
    function layer(coords,isPoi){
        const m={coords,icon:element(),handlers:{},addTo(){return this;},bindTooltip(){return this;},
            bindPopup(content){this.content=content;return this;},setPopupContent(content){this.content=content;return this;},
            setLatLng(coords){this.coords=coords;return this;},getLatLng(){return this.coords;},getElement(){return this.icon;},
            on(k,fn){this.handlers[k]=fn;return this;},setZIndexOffset(v){this.z=v;},openPopup(){this.open=true;},
            remove(){counts.markerRemoved++;this.removed=true;}};
        if(isPoi){markers.push(m);counts.markerCreated++;}return m;
    }
    c.L=c.window.L={map(){counts.maps++;const m={zoom:15,setView(center,zoom){this.center=center;this.zoom=zoom;counts.view++;return this;},
        getZoom(){return this.zoom;},getSize(){return {x:800,y:600};},getCenter(){const p=this.center;return {lat:p.lat??p[0],lng:p.lng??p[1],equals(o){return this.lat===o.lat&&this.lng===o.lng;}};},fitBounds(){counts.fit++;return this;},invalidateSize(options){assert.equal(options.animate,false);counts.resize++;},stop(){},remove(){counts.removed++;}};maps.push(m);return m;},
        circle: (coords,options)=>{const c=layer(coords,false);c.radius=options.radius;c.setRadius=r=>{c.radius=r;return c;};c.getBounds=()=>({radius:c.radius,coords:c.coords});circles.push(c);return c;},circleMarker:coords=>layer(coords,false),marker:coords=>layer(coords,true),tileLayer(url){assert.match(url,/tile\.openstreetmap\.de/);counts.tiles++;return {on(k,fn){tileHandlers[k]=fn;return this;},addTo(){return this;}};}};
    vm.runInContext(read('core/nearby-places.js').slice(read('core/nearby-places.js').indexOf('function placeDirectionsUrl')),c);
    vm.runInContext(read('pages/nearby.js'),c);vm.runInContext(read('core/nearby-map.js'),c);
    const service=c.window.FoodAINearbyMap;
    return {c,location,nearby,nodes,slots,list,counts,maps,markers,circles,handlers,tileHandlers,rows,service,
        run:s=>vm.runInContext(s,c),hideRoot(){rootVisible=false;},resize(){observer?resizeCallback():handlers.resize();},
        flush(){const tasks=[...frames.values()];frames.clear();tasks.forEach(fn=>fn());},frames};
}

test('NQ Grocery zero/one/many share one radius layer; filters refit and selection does not',()=>{
    const f=fixture();f.nearby.mode='grocery';f.nearby.places=[];
    f.service.mount();assert.equal(f.counts.maps,1);assert.equal(f.counts.markerCreated,0);
    assert.equal(f.circles.length,1);assert.equal(f.circles[0].radius,1500);
    f.nearby.places=[poi()];f.service.mount();assert.equal(f.counts.markerCreated,1);
    f.nearby.places=[poi(),poi('b')];f.service.mount();assert.equal(f.counts.markerCreated,2);
    const fit=f.counts.fit;f.service.focus('b');f.service.mount();assert.equal(f.counts.fit,fit);
    for(const radius of [500,1000,1500,3000,5000]) {
        f.nearby.radiusMeters=radius;f.service.mount();assert.equal(f.circles[0].radius,radius);
    }
    assert.equal(f.circles.length,1);assert.equal(f.counts.maps,1);
    f.nearby.places=[];f.service.mount();assert.equal(f.counts.markerRemoved,2);
    f.nearby.consent=false;f.service.mount();assert.equal(f.counts.removed,1);
    const tiles=f.counts.tiles;f.service.mount();assert.equal(f.counts.tiles,tiles);
});

test('NQ restaurant card and popup disclose source and unverified operation',()=>{
    const f=fixture();f.c.p={...poi(),name:'Phở & #?',address:'12 Đà Nẵng'};
    const html=f.run('nearbyPlaceCard(p,null)');
    assert.match(html,/Geoapify \/ OpenStreetMap/);assert.match(html,/Chưa xác minh hoạt động/);
    assert.match(html,/Tìm trên Google Maps/);assert.doesNotMatch(html,/query_place_id|destination_place_id/);
    f.service.mount();assert.match(f.markers[0].content.children[2].textContent,/Chưa xác minh hoạt động/);
});

test('U2 cards preserve API metadata, category labels, UTF-8, escaping and safe links',()=>{
    const f=fixture();f.c.p=poi();
    const html=f.run('nearbyPlaceCard(p, p.id)');
    assert.match(html,/Siêu thị/);assert.match(html,/Chưa có địa chỉ/);assert.match(html,/Đường chim bay: 100 m/);
    assert.match(html,/QA &lt;unsafe&gt;/);assert.doesNotMatch(html,/<unsafe>/);
    assert.match(html,/aria-pressed="true"/);assert.match(html,/rel="noopener noreferrer"/);assert.match(html,/travelmode=walking/);
    f.c.p={...poi(),name:null,address:null,categories:['unknown'],latitude:null,distanceMeters:null};
    const missing=f.run('nearbyPlaceCard(p, null)');assert.match(missing,/Chưa rõ loại địa điểm/);
    assert.match(missing,/Địa điểm chưa có tên/);assert.match(missing,/Chưa có dữ liệu khoảng cách/);assert.doesNotMatch(missing,/<a |href="null"|0 m/);
    for(const [category,label] of [['catering.cafe','Cà phê'],['catering.fast_food','Ăn nhanh'],['commercial.marketplace','Chợ']]) {
        f.c.p={categories:[category]};assert.equal(f.run('nearbyPlaceCategory(p)'),label);
    }
});

test('U2 idle/loading/errors render honest messages and disabled actions',()=>{
    const f=fixture();f.location.status='idle';f.location.position=null;f.nearby.consent=false;f.nearby.places=[];
    assert.match(f.run('nearbyView()'),/Chưa yêu cầu vị trí/);assert.match(f.run('nearbyView()'),/id="nearby-map"[^>]*hidden/);
    for(const code of ['PERMISSION_DENIED','TIMEOUT','POSITION_UNAVAILABLE','INVALID_POSITION','UNSUPPORTED','INSECURE_CONTEXT']) {
        f.location.status='error';f.location.error=code;const html=f.run('nearbyView()');assert.match(html,/Chưa lấy được vị trí/);assert.doesNotMatch(html,/undefined/);
    }
    f.location.status='requesting';f.location.error=null;assert.match(f.run('nearbyView()'),/Đang xác định vị trí/);
    for(const status of ['loading','empty','error']){f.nearby.status=status;f.nearby.error='Test-only error';assert.doesNotMatch(f.run('nearbyView()'),/class="nearby-place /);}
});

test('U4 repeated mount keeps map, tiles, POIs and viewport; metadata-only edits never fit',()=>{
    const f=fixture();f.service.mount();f.flush();
    assert.equal(f.counts.maps,1);assert.equal(f.counts.tiles,1);assert.equal(f.counts.fit,1);assert.equal(f.counts.markerCreated,1);
    const beforeView=f.counts.view;
    f.nearby.places=[{...poi(),name:'Renamed'}];f.service.mount();f.service.mount();
    assert.equal(f.counts.maps,1);assert.equal(f.counts.fit,1);assert.equal(f.counts.view,beforeView);
    assert.equal(f.markers[0].content.children[0].textContent,'Renamed');
    assert.equal(f.markers[0].icon.title,'Renamed');
});

test('U4 focus and marker click synchronize selection, popup and highlighted icon without changing results',()=>{
    const f=fixture();f.nearby.places=[poi(),{...poi('b'),latitude:10.002}];f.service.mount();
    const results=f.nearby.places;f.service.focus('a');assert.equal(f.nearby.selectedId,'a');assert.equal(f.markers[0].open,true);
    assert.equal(f.markers[0].icon.classList.contains('nearby-marker-selected'),true);
    assert.equal(f.maps[0].getZoom(),16);
    const row=element();row.dataset.placeId='b';f.rows.push(row);f.markers[1].handlers.click();
    assert.equal(f.nearby.selectedId,'b');assert.equal(row.scrolled,true);assert.equal(f.markers[0].z,0);assert.equal(f.markers[1].z,1000);
    assert.equal(f.nearby.places,results);f.service.focus('missing');assert.equal(f.nearby.selectedId,'b');assert.equal(f.counts.fit,1);
});

test('U4 geometry reconciliation removes old IDs, updates coordinates, fits new results once and keeps loading viewport',()=>{
    const f=fixture();f.service.mount();f.nearby.places=[{...poi(),longitude:106.002},poi('b')];f.service.mount();
    assert.equal(f.counts.markerCreated,2);assert.equal(f.counts.fit,2);assert.equal(f.markers[0].coords[1],106.002);
    f.nearby.places=[];const view=f.counts.view;f.service.mount();assert.equal(f.counts.markerRemoved,2);assert.equal(f.counts.view,view);assert.equal(f.counts.fit,2);
    f.nearby.places=[poi('c')];f.service.mount();assert.equal(f.counts.fit,3);f.service.mount();assert.equal(f.counts.fit,3);
});

test('U4 ResizeObserver coalesces invalidation without fitting and disconnects on teardown',()=>{
    const f=fixture();f.service.mount();f.flush();const fit=f.counts.fit;
    f.resize();f.resize();assert.equal(f.frames.size,1);f.flush();assert.equal(f.counts.resize,2);assert.equal(f.counts.fit,fit);
    f.resize();const before=f.counts.resize;f.service.destroy();f.flush();assert.equal(f.counts.resize,before);assert.equal(f.counts.disconnected,1);
    f.service.destroy();assert.equal(f.counts.removed,1);
});

test('BUG-MAPUX01-11 real Leaflet resize compensates pixel offsets desktop-mobile-desktop without changing selection or map identity',()=>{
    // Exercise the installed Leaflet algorithm, not an assertion mirroring FoodAI options.
    const source=fs.readFileSync(path.join(__dirname,'../vendor/leaflet/leaflet.js'),'utf8');
    // Extract invalidateSize function using bracket matching because it contains nested objects/functions
    const startIdx = source.indexOf('invalidateSize:function');
    assert.ok(startIdx !== -1, 'Leaflet invalidateSize source available');
    const funcStart = startIdx + 'invalidateSize:'.length;
    let depth = 0, funcEnd = -1;
    for (let i = source.indexOf('{', funcStart); i < source.length; i++) {
        if (source[i] === '{') depth++;
        else if (source[i] === '}') {
            depth--;
            if (depth === 0) { funcEnd = i; break; }
        }
    }
    assert.ok(funcEnd !== -1, 'Leaflet invalidateSize body parsed');
    const funcStr = source.slice(funcStart, funcEnd + 1);
    const invalidate=vm.runInNewContext('('+funcStr+')',{
        l:Object.assign,
        a: (fn, obj, ...args) => fn.bind(obj, ...args)
    });
    class Point {
        constructor(x,y){this.x=x;this.y=y;}
        divideBy(n){return new Point(this.x/n,this.y/n);}
        round(){return new Point(Math.round(this.x),Math.round(this.y));}
        subtract(other){return new Point(this.x-other.x,this.y-other.y);}
    }
    for(const observer of [true,false]) {
        const f=fixture({observer});f.service.mount();f.flush();f.service.focus('a');
        const map=f.maps[0], pans=[];let size=new Point(800,600),next=size;
        Object.assign(map,{_loaded:true,_sizeChanged:false,
            getSize(){if(this._sizeChanged){size=next;this._sizeChanged=false;}return size;},
            _rawPanBy(offset){pans.push([offset.x,offset.y]);},fire(){return this;},
            invalidateSize(options){return invalidate.call(this,options);}});
        const counts={...f.counts},zoom=map.getZoom();
        for(const [width,height] of [[320,320],[800,600]]) {
            const previous=size;next=new Point(width,height);const before=pans.length;
            f.resize();f.resize();f.flush();
            assert.equal(pans.length,before+1,'size change must compensate pixel offset');
            assert.deepEqual(pans.at(-1),[Math.round(previous.x/2)-Math.round(width/2),Math.round(previous.y/2)-Math.round(height/2)]);
            // Native window resize may run after the observer: same size is a no-op.
            invalidate.call(map,{animate:false});assert.equal(pans.length,before+1);
            assert.equal(f.nearby.selectedId,'a');assert.equal(f.markers[0].z,1000);assert.equal(map.getZoom(),zoom);
            assert.equal(f.maps[0],map);assert.equal(f.counts.maps,counts.maps);assert.equal(f.counts.fit,counts.fit);assert.equal(f.counts.markerCreated,counts.markerCreated);
        }
        f.service.destroy();
    }
});

test('U4 resize fallback is removed, consent/location/missing Leaflet tear down safely',()=>{
    const f=fixture({observer:false});f.service.mount();assert.equal(typeof f.handlers.resize,'function');
    f.nearby.consent=false;f.service.mount();assert.equal(f.counts.removed,1);assert.equal(f.handlers.resize,undefined);
    f.nearby.consent=true;f.service.mount();f.location.position=null;f.service.focus('a');assert.equal(f.counts.removed,2);
    const g=fixture();delete g.c.window.L;g.service.mount();assert.equal(g.counts.maps,0);
});

test('BUG-MAPUX01-11 only a real size change restores residual center drift; unchanged or hidden container is a no-op',()=>{
    for(const observer of [true,false]) {
        const f=fixture({observer});f.service.mount();f.flush();f.service.focus('a');
        const map=f.maps[0],node=f.nodes['nearby-map'],center=map.getCenter(),zoom=map.getZoom();
        let size={x:800,y:600},invalidations=0,restores=0;
        node.clientWidth=800;node.clientHeight=600;
        map.getSize=()=>size;
        map.invalidateSize=()=>{invalidations++;size={x:node.clientWidth,y:node.clientHeight};map.center=[center.lat+0.00001,center.lng];};
        const setView=map.setView;
        map.setView=function(c,z,options){assert.equal(options.reset,true);assert.equal(options.animate,false);restores++;return setView.call(this,c,z);};
        const counts={...f.counts};
        f.resize();f.flush();assert.equal(invalidations,0);assert.equal(restores,0);
        node.clientWidth=320;node.clientHeight=321;f.resize();f.flush();
        assert.equal(invalidations,1);assert.equal(restores,1);assert.equal(map.getCenter().equals(center),true);assert.equal(map.getZoom(),zoom);
        f.resize();f.flush();assert.equal(restores,1);
        node.clientWidth=0;f.resize();f.flush();assert.equal(invalidations,1);
        assert.equal(f.nearby.selectedId,'a');assert.equal(f.markers[0].z,1000);assert.equal(f.counts.fit,counts.fit);assert.equal(f.counts.maps,counts.maps);assert.equal(f.counts.markerCreated,counts.markerCreated);
        f.service.destroy();
    }
});

test('U4 popup uses text nodes; tile error preserves POIs/directions and stale tile callbacks do not update new state',()=>{
    const f=fixture();f.service.mount();assert.equal(f.markers[0].content.children[0].textContent,'QA <unsafe>');
    f.tileHandlers.tileerror();assert.equal(f.nodes['nearby-tile-status'].dataset.tileStatus,'error');assert.equal(f.nearby.places.length,1);
    assert.match(f.run('nearbyView()'),/travelmode=walking/);const late=f.tileHandlers.load;
    f.service.destroy();f.nodes['nearby-tile-status'].textContent='cleared';late();assert.equal(f.nodes['nearby-tile-status'].textContent,'cleared');
});

test('U5 slot updates preserve the actual map node and list scroll, skip identical content and clear map on revoke',()=>{
    const f=fixture();f.list.scrollTop=52;const node=f.nodes['nearby-map'];
    assert.equal(f.run('updateNearbyView()'),true);const writes=f.slots.results.writes;
    f.run('updateNearbyView()');assert.equal(f.slots.results.writes,writes);assert.equal(f.nodes['nearby-map'],node);assert.equal(f.list.scrollTop,52);assert.equal(f.counts.maps,1);
    f.nearby.consent=false;f.nearby.places=[];f.run('updateNearbyView()');assert.equal(node.hidden,true);assert.equal(f.counts.removed,1);
    f.hideRoot();assert.equal(f.run('updateNearbyView()'),false);
});

test('US02 U3 restaurant hides the full meal panel on initial render and mode updates without remount',()=>{
    const f=fixture(),meal=element(); f.nearby.mode='grocery';
    const original=f.c.document.querySelector;
    f.c.document.querySelector=s=>s==='[data-meal-shopping-slot]'?meal:original(s);
    const node=f.nodes['nearby-map'];
    assert.doesNotMatch(f.run('nearbyView()').match(/<section[^>]*data-meal-shopping-slot[^>]*>/)[0],/hidden/);
    f.run('updateNearbyView()');assert.equal(meal.hidden,false);assert.match(meal.innerHTML,/Chưa chọn bữa ăn/);
    f.nearby.mode='restaurant';
    assert.match(f.run('nearbyView()').match(/<section[^>]*data-meal-shopping-slot[^>]*>/)[0],/hidden/);
    f.run('updateNearbyView()');assert.equal(meal.hidden,true);assert.equal(meal.innerHTML,'');
    assert.equal(f.nodes['nearby-map'],node);assert.equal(f.counts.maps,1);
    f.nearby.mode='grocery';f.run('updateNearbyView()');
    assert.equal(meal.hidden,false);assert.match(meal.innerHTML,/Chưa chọn bữa ăn/);
    assert.equal(f.counts.maps,1);assert.equal(f.counts.tiles,1);
});

test('US02 U2 restaurant controls expose existing categories and radii without inventing meal data',()=>{
    const f=fixture();f.nearby.mode='restaurant';f.nearby.category='fast_food';f.nearby.radiusMeters=3000;
    const html=f.run('nearbyView()');
    for(const category of ['all','restaurant','cafe','fast_food'])assert.match(html,new RegExp(`value="${category}"`));
    assert.match(html,/<option value="fast_food" selected>/);assert.match(html,/<option value="3000" selected>/);
    for(const radius of [500,1000,1500,3000,5000])assert.match(html,new RegExp(`value="${radius}"`));
    assert.doesNotMatch(html,/value="market"|value="supermarket"|Nguyên liệu cần mua/);
    assert.match(html,/không xác nhận cửa hàng có nguyên liệu hoặc quán có món cụ thể/);
});

test('NQ shopping scope updates retain DOM and selection without remounting map',()=>{
 const f=fixture(),slot=element(),original=f.c.document.querySelector;f.nearby.mode='grocery';
 f.c.document.addEventListener=()=>{}; // Shared renderer registers REC form handling; this case does not submit it.
 f.c.document.querySelector=s=>s==='[data-meal-shopping-slot]'?slot:original(s);
 vm.runInContext(read('pages/recommendations.js'),f.c);
 vm.runInContext(read('core/meal-shopping-context.js'),f.c);
 f.c.input={status:'UNVERIFIED_COST',dataStatus:'UNKNOWN',people:2,mealCount:2,meals:[100,200].map(quantity=>({mealNumber:1,dishes:[{title:'QA recipe',servings:2,ingredients:[{key:'qa-rice',name:'QA rice',state:'RAW',unit:'G',quantity}]}]}))};
 f.run('window.FoodAIMealShopping.replaceResult(input)');f.service.mount();f.c.window.FoodAINearby.select('a');
 const node=f.nodes['nearby-map'];f.run('updateNearbyView()');assert.match(slot.innerHTML,/Toàn bộ menu/);assert.match(slot.innerHTML,/300 G/);
 f.run('window.FoodAIMealShopping.select(window.FoodAIMealShopping.getSnapshot().revision,1);updateNearbyView()');
 assert.match(slot.innerHTML,/Bữa đã chọn/);assert.match(slot.innerHTML,/200 G/);
 assert.equal(f.nodes['nearby-map'],node);assert.equal(f.counts.maps,1);assert.equal(f.counts.tiles,1);assert.equal(f.nearby.selectedId,'a');
 f.nearby.mode='restaurant';f.run('updateNearbyView()');assert.equal(slot.hidden,true);assert.equal(slot.innerHTML,'');
 assert.equal(f.counts.maps,1);
});

test('U5 trusted event handlers select body/button but leave direction links to the browser',async()=>{
    const f=fixture();const listeners={};let selected=0,locationRequests=0;
    Object.assign(f.c,{app:{addEventListener(k,fn){listeners[k]=fn;}},fileInput:{addEventListener(){}},cameraFileInput:{addEventListener(){}},
        stopWebcamStream(){},stopRecognitionPolling(){},state:{authenticated:true,view:'nearby'}});
    f.c.window.FoodAINearbyMap={focus(id){assert.equal(id,'a');selected++;}};
    f.c.window.FoodAILocation.requestCurrentPosition=()=>locationRequests++;
    vm.runInContext(read('events.js'),f.c);f.run('initializeEvents()');
    const card={dataset:{placeId:'a'}};
    await listeners.click({target:{closest:s=>s==='.nearby-place[data-place-id]'?card:null}});assert.equal(selected,1);
    await listeners.click({target:{closest:s=>s==='[data-action]'?null:s.startsWith('a,')?{}:card}});assert.equal(selected,1);
    const button={dataset:{action:'nearby-place',placeId:'a'}};
    await listeners.click({target:{closest:()=>button}});assert.equal(selected,2);
    const locate={dataset:{action:'nearby-locate'}};await listeners.click({target:{closest:()=>locate},isTrusted:true});assert.equal(locationRequests,1);
});

test('U5 router updates Nearby without destroying; exit/logout retain normal cleanup and REC hook',()=>{
    const f=fixture();let reset=0,clear=0,destroy=0,updates=0;
    Object.assign(f.c,{state:{authenticated:true,view:'nearby'},recommendationState:{token:'old'},getToken:()=> 'new',
        resetRecommendations:()=>reset++,updateNearbyView:()=>{updates++;return true;},
        app:{innerHTML:''},appShell:x=>x,authView:()=>'',dashboardView:()=>'',});
    f.c.window.FoodAINearbyMap={destroy:()=>destroy++,mount(){}};f.c.window.FoodAILocation.clear=()=>clear++;
    vm.runInContext(read('router.js'),f.c);f.run('render()');assert.equal(updates,1);assert.equal(destroy,0);assert.equal(reset,1);
    f.c.state.view='dashboard';f.run('render()');assert.equal(destroy,1);assert.equal(clear,1);
    f.c.state.view='nearby';f.c.state.authenticated=false;f.run('render()');assert.equal(destroy,2);assert.equal(clear,2);assert.equal(f.c.state.view,'auth-login');
});

test('NQ Grocery map and focus require consent and retain one map instance',()=>{
    const f=fixture();f.nearby.mode='grocery';f.nearby.consent=false;
    f.service.mount();assert.equal(f.counts.maps,0);assert.equal(f.counts.tiles,0);
    f.nearby.consent=true;f.service.mount();f.service.focus('a');
    assert.equal(f.counts.maps,1);assert.equal(f.counts.tiles,1);assert.equal(f.nearby.selectedId,'a');
    f.service.mount();assert.equal(f.counts.maps,1);
    f.nearby.consent=false;f.service.mount();assert.equal(f.counts.removed,1);
});

test('NQ renderer shows tile consent, safe chain attribution and destination-only links',()=>{
    const f=fixture();f.nearby.mode='grocery';
    f.nearby.catalog={version:'QA-only',checkedAt:'2026-01-01T00:00:00Z'};
    f.nearby.places=[{...poi(),chain:{name:'QA <chain>',kind:'CHAIN'},checkedAt:'2026-01-01T00:00:00Z',
        sources:[{sourceUrl:'https://example.invalid/qa',name:'QA <source>',checkedAt:'2026-01-01T00:00:00Z',permission:{attribution:'QA <credit>'}}]}];
    const html=f.run('nearbyView()');
    assert.match(html,/vị trí tạm ngay trên trình duyệt/);assert.match(html,/OpenStreetMap/);assert.match(html,/không gửi tọa độ mua thực phẩm tới máy chủ ngoài/);
    assert.doesNotMatch(html,/nearby-map-panel[^>]*hidden/);assert.doesNotMatch(html,/nearby-workspace nearby-local/);
    assert.match(html,/QA &lt;chain&gt;/);assert.match(html,/QA &lt;source&gt;/);assert.match(html,/QA &lt;credit&gt;/);
    assert.match(html,/Chọn cửa hàng/);assert.match(html,/Đường chim bay/);assert.match(html,/2026-01-01T00:00:00Z/);
    assert.match(html,/không chứng minh giá, tồn kho/);assert.match(html,/noopener noreferrer/);
    assert.doesNotMatch(html,/[?&](?:origin|key|apiKey)=/);
    f.run('updateNearbyView()');assert.equal(f.counts.maps,1);assert.equal(f.counts.tiles,1);
});

test('NQ actual event handler focuses Grocery while preserving selection without acquiring GPS',async()=>{
    const f=fixture();f.nearby.mode='grocery';const listeners={};let mapFocus=0,gps=0;
    Object.assign(f.c,{app:{addEventListener(k,fn){listeners[k]=fn;}},fileInput:{addEventListener(){}},cameraFileInput:{addEventListener(){}},
        stopWebcamStream(){},stopRecognitionPolling(){},state:{authenticated:true,view:'nearby'}});
    f.c.window.FoodAINearbyMap={focus(id){mapFocus++;f.c.window.FoodAINearby.select(id);}};
    f.c.window.FoodAILocation.requestCurrentPosition=()=>gps++;
    vm.runInContext(read('events.js'),f.c);f.run('initializeEvents()');
    const button={dataset:{action:'nearby-place',placeId:'a'}};
    await listeners.click({target:{closest:()=>button},isTrusted:true});
    assert.equal(f.nearby.selectedId,'a');assert.equal(mapFocus,1);assert.equal(gps,0);
});
