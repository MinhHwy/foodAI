const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs'); const path = require('node:path'); const vm = require('node:vm');
function fixture(handler = async () => ({ places: [], distanceType: 'STRAIGHT_LINE' })) {
    const listeners = new Set(); let position = { latitude: 10, longitude: 106, expiresAt: Date.now() + 10000 };
    const location = { getSnapshot: () => ({ status: position ? 'success' : 'idle', position }), subscribe: fn => listeners.add(fn) };
    const calls = [];
    const context = vm.createContext({ window: { FoodAILocation: location }, AbortController,
        apiFetch: async (url, opts) => { calls.push({ url, ...opts }); return handler(opts.body, opts.signal); } });
    vm.runInContext(fs.readFileSync(path.join(__dirname, '../js/core/nearby-places.js'), 'utf8'), context);
    // Legacy provider contract exercised through explicit dependency injection.
    const service = vm.runInContext("createNearbyPlaces({request:(body,signal)=>apiFetch('/api/v1/places/nearby',{method:'POST',body,signal})})",context);
    return { service, calls, context,
        clearLocation() { position = null; listeners.forEach(fn => fn()); } };
}
const place = { id: 'qa-only', name: 'QA ONLY', latitude: 10.001, longitude: 106.001, distanceMeters: 156 };
const search = f => f.service.search({ userInitiated: true });

test('NQ restaurant drops invalid names, trims Unicode and does not reserve invalid duplicate IDs', async () => {
    const f=fixture(async()=>({places:[{...place,name:null},{...place,name:'  Phở & Cà phê  '},
        {...place,id:'blank',name:' \t '},{...place,id:'numeric',name:17}],distanceType:'STRAIGHT_LINE'}));
    f.service.setFilters({mode:'restaurant'});f.service.setConsent(true);
    assert.equal(await search(f),true);assert.equal(f.service.getSnapshot().places.length,1);
    assert.equal(f.service.getSnapshot().places[0].name,'Phở & Cà phê');
});

test('NQ Google search encodes only name and address and never reuses provider IDs',()=>{
    const f=fixture();f.context.p={...place,name:'Phở & / #?',address:'12 Đường A, Đà Nẵng',id:'geoapify-id',place_id:'not-google'};
    const url=new URL(vm.runInContext('placeGoogleSearchUrl(p)',f.context));
    assert.equal(url.searchParams.get('query'),'Phở & / #? 12 Đường A, Đà Nẵng');
    assert.deepEqual([...url.searchParams.keys()].sort(),['api','query']);
    assert.equal(url.origin,'https://www.google.com');assert.equal(url.pathname,'/maps/search/');
    for (const name of [null,17,' \t ']) {f.context.p={name};assert.equal(vm.runInContext('placeGoogleSearchUrl(p)',f.context),null);}
    f.context.p={name:'QA',address:null};assert.equal(new URL(vm.runInContext('placeGoogleSearchUrl(p)',f.context)).searchParams.get('query'),'QA');
});
test('FC01 chain changes invalidate results and restaurant discards chain and consent',async()=>{
 const f=fixture();f.service.setConsent(true);f.service.setFilters({chainId:'qa-a'});assert.equal(f.calls.length,0);
 await search(f);assert.equal(f.calls[0].body.chainId,'qa-a');
 f.service.setFilters({chainId:'qa-b'});assert.equal(f.service.getSnapshot().status,'idle');
 assert.equal(f.service.setFilters({chainId:'bad chain'}),false);
 f.service.setFilters({mode:'restaurant'});assert.equal(f.service.getSnapshot().chainId,null);assert.equal(f.service.getSnapshot().consent,false);
 f.service.setConsent(true);await search(f);assert.equal(Object.hasOwn(f.calls[1].body,'chainId'),false);
 f.service.clear();assert.equal(f.service.getSnapshot().chainId,null);
});

test('no location, consent or user activation means no Places request', async () => {
    const f = fixture(); await search(f); assert.equal(f.calls.length, 0);
    f.service.setConsent(true); await f.service.search(); assert.equal(f.calls.length, 0);
    f.clearLocation(); f.service.setConsent(true); await search(f); assert.equal(f.calls.length, 0);
});
test('consented search uses POST JSON through fixed internal endpoint without key or coordinate URL', async () => {
    const f = fixture(async () => ({ places: [place], distanceType: 'STRAIGHT_LINE' }));
    f.service.setConsent(true); assert.equal(await search(f), true);
    assert.equal(f.calls.length, 1); assert.equal(f.calls[0].url, '/api/v1/places/nearby'); assert.equal(f.calls[0].method, 'POST');
    assert.equal(f.calls[0].body.consent, true); assert.equal(f.calls[0].body.latitude, 10); assert.equal(f.calls[0].body.radiusMeters, 1500);
    assert.ok(!JSON.stringify(f.calls[0]).includes('apiKey')); assert.equal(f.service.getSnapshot().status, 'success');
});
test('mode/category/radius only change filters; search remains explicit', async () => {
    const f = fixture(); f.service.setConsent(true);
    assert.equal(f.service.setFilters({ mode: 'restaurant', category: 'cafe', radiusMeters: 3000 }), true);
    assert.equal(f.calls.length, 0); f.service.setConsent(true); await search(f); assert.equal(f.calls[0].body.mode, 'restaurant'); assert.equal(f.calls[0].body.category, 'cafe');
    assert.equal(f.service.setFilters({ mode: 'grocery' }), true); assert.equal(f.service.getSnapshot().category, 'all');
    assert.equal(f.service.setFilters({ category: 'cafe' }), false); assert.equal(f.service.setFilters({ radiusMeters: 99999 }), false);
});
test('empty/error results remain empty and do not invent POIs', async () => {
    const f = fixture(); f.service.setConsent(true); await search(f);
    assert.equal(f.service.getSnapshot().status, 'empty'); assert.equal(f.service.getSnapshot().places.length, 0);
    const broken = fixture(async () => { throw Error('Chưa cấu hình GEOAPIFY_API_KEY'); });
    broken.service.setConsent(true); await search(broken);
    assert.equal(broken.service.getSnapshot().status, 'error'); assert.match(broken.service.getSnapshot().error, /GEOAPIFY/);
    assert.equal(broken.service.getSnapshot().places.length, 0);
});
test('revoking consent aborts in-flight request and ignores a late response', async () => {
    let finish; const f = fixture(() => new Promise(resolve => { finish = resolve; }));
    f.service.setConsent(true); const pending = search(f); f.service.setConsent(false);
    assert.equal(f.calls[0].signal.aborted, true); finish({ places: [place], distanceType: 'STRAIGHT_LINE' }); await pending;
    assert.equal(f.service.getSnapshot().consent, false); assert.equal(f.service.getSnapshot().places.length, 0);
});
test('location expiry/clear resets results and consent', async () => {
    const f = fixture(async () => ({ places: [place], distanceType: 'STRAIGHT_LINE' }));
    f.service.setConsent(true); await search(f); f.clearLocation();
    assert.equal(f.service.getSnapshot().consent, false); assert.equal(f.service.getSnapshot().places.length, 0);
});
test('malformed response coordinates and excessive result sets fail closed', async () => {
    for (const places of [[{ ...place, latitude: NaN }], Array(21).fill(place)]) {
        const f = fixture(async () => ({ places, distanceType: 'STRAIGHT_LINE' }));
        f.service.setConsent(true); assert.equal(await search(f), false); assert.equal(f.service.getSnapshot().status, 'error');
        assert.equal(f.service.getSnapshot().places.length, 0);
    }
});
test('Google Maps directions contain only POI destination, never user origin or key', () => {
    const f = fixture(); f.context.poi = place;
    const url = new URL(vm.runInContext('placeDirectionsUrl(poi)', f.context));
    assert.equal(url.origin, 'https://www.google.com'); assert.equal(url.searchParams.get('api'), '1');
    assert.equal(url.searchParams.get('destination'), '10.001,106.001'); assert.equal(url.searchParams.has('origin'), false);
    assert.equal(url.searchParams.get('travelmode'), 'walking');
});

test('directions validate all coordinate boundaries without coercion or extra query data', () => {
    const f = fixture();
    for (const [latitude,longitude] of [[0,0],[-90,-180],[90,180]]) {
        f.context.poi={latitude,longitude,origin:'private',jwt:'private',apiKey:'private'};
        const url=new URL(vm.runInContext('placeDirectionsUrl(poi)',f.context));
        assert.equal(url.pathname,'/maps/dir/');assert.equal(url.searchParams.get('destination'),`${latitude},${longitude}`);
        assert.deepEqual([...url.searchParams.keys()].sort(),['api','destination','travelmode']);
    }
    for (const poi of [null,{}, {latitude:null,longitude:0},{latitude:'0',longitude:0},{latitude:NaN,longitude:0},{latitude:0,longitude:Infinity},{latitude:90.1,longitude:0},{latitude:0,longitude:-180.1}]) {
        f.context.poi=poi;assert.equal(vm.runInContext('placeDirectionsUrl(poi)',f.context),null);
    }
});

test('duplicate IDs collapse to one POI and selection does not search, clear results or notify', async () => {
    const f=fixture(async()=>({places:[place,{...place,name:'duplicate'}, {...place,id:'second'}],distanceType:'STRAIGHT_LINE'}));
    let notifications=0;f.service.subscribe(()=>notifications++);
    f.service.setConsent(true);await search(f);const before=notifications,results=f.service.getSnapshot().places;
    assert.equal(results.length,2);assert.equal(results[0].name,place.name);
    f.service.select('second');assert.equal(f.service.getSnapshot().selectedId,'second');
    f.service.select('missing');assert.equal(f.service.getSnapshot().selectedId,'second');
    assert.equal(f.service.getSnapshot().places,results);assert.equal(f.calls.length,1);assert.equal(notifications,before);
    f.service.clear();assert.equal(f.service.getSnapshot().selectedId,null);assert.equal(f.service.getSnapshot().consent,false);
});

test('malformed optional metadata and null POIs fail closed, missing metadata remains honest', async () => {
    for (const p of [null,{...place,id:''},{...place,name:{}},{...place,address:1},{...place,categories:'bad'},{...place,categories:[{}]}]) {
        const f=fixture(async()=>({places:[p],distanceType:'STRAIGHT_LINE'}));f.service.setConsent(true);
        assert.equal(await search(f),false);assert.equal(f.service.getSnapshot().places.length,0);
    }
    const f=fixture(async()=>({places:[{...place,name:null,address:null,categories:[]}],distanceType:'STRAIGHT_LINE'}));
    f.service.setConsent(true);assert.equal(await search(f),true);assert.equal(f.service.getSnapshot().places[0].name,null);
});
