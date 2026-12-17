const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const path = require('node:path');

const root = path.join(__dirname, '..');
const source = name => process.env.FOODAI_CORE_BASELINE_SHA
    ? require('node:child_process').execFileSync('git', ['show', `${process.env.FOODAI_CORE_BASELINE_SHA}:frontend/js/${name}`], { cwd: path.join(root, '..'), encoding: 'utf8' })
    : fs.readFileSync(path.join(root, 'js', name), 'utf8');
const values = { caloriesKcal: 321, proteinG: 11, carbsG: 45, fatG: 9 };
const complete = { status: 'COMPLETE', total: values, knownSubtotal: values, itemCount: 1, missingItemCount: 0 };
function harness(extra = {}) {
    const state = { view: 'diary', authenticated: true, user: { id: 1 }, me: { profile: { ageYears: 25, ageGroup: 'ADULT' }, settings: { timezoneName: 'Asia/Ho_Chi_Minh' }, goals: null }, diaryMeals: [], diarySummary: complete, diaryDate: '2026-12-02', dashboardMeals: [], dashboardSummary: complete };
    let token = 'fixture-token';
    const c = { console, Intl, Date, URLSearchParams, AbortController, DOMException, setTimeout, clearTimeout,
        state, location: { hash: '#diary' }, window: { FoodAIConfig: { apiBaseUrl: 'http://fixture.invalid' } },
        localStorage: { getItem: () => token, setItem: (k, v) => { token = v; }, removeItem: () => { token = null; } },
        esc: String, icon: () => '', pageHeading: () => '', button: () => '', render: () => {}, showToast: () => {},
        mealNames: ['Breakfast', 'Lunch', 'Dinner', 'Snack'], emptyState: (a, b, d) => b + d,
        ...extra };
    vm.createContext(c);
    vm.runInContext(source('core/state.js').split('const state =')[0], c);
    vm.runInContext(source('core/api.js'), c);
    vm.runInContext(source('core/catalog.js'), c);
    for (const f of ['pages/diary.js', 'pages/dashboard.js', 'pages/profile.js', 'pages/setup.js', 'pages/admin.js']) vm.runInContext(source(f), c);
    return c;
}
test('IPQ01 COMPLETE nested summary renders all four exact intake values', () => {
    const c = harness();
    const html = vm.runInContext('diaryView()', c);
    for (const text of ['321 kcal', '11 g', '45 g', '9 g']) assert.ok(html.includes(text), text);
    assert.ok(!html.includes('diary-no-summary'));
    c.state.dashboardMeals = [{ items: [{ foodName: 'Synthetic', consumedGrams: 100 }] }];
    assert.ok(!vm.runInContext('dashboardView()', c).includes('dashboard-partial-diary'));
});
test('IPQ01 PARTIAL shows known subtotal and missing count without calling it total', () => {
    const c = harness(); c.state.diarySummary = { status: 'PARTIAL', total: null, knownSubtotal: { ...values, caloriesKcal: 120 }, missingItemCount: 1 };
    const html = vm.runInContext('diaryView()', c);
    assert.ok(html.includes('120 kcal'));
    assert.ok(html.includes('Phần đã biết'));
    assert.ok(html.includes('1 món chưa tính được'));
});
test('IPQ12 no goal, unknown age, minor and legacy goals never invent personal targets', () => {
    for (const profile of [{}, { ageYears: 16, ageGroup: 'TEEN' }, { ageGroup: 'UNSPECIFIED' }]) {
        const c = harness(); c.state.me.profile = profile;
        c.state.me.goals = { dailyCaloriesKcal: 2000, proteinTargetG: 130, carbsTargetG: 230, fatTargetG: 65 };
        const html = vm.runInContext('diaryView()', c);
        assert.ok(html.includes('321 kcal'));
        assert.ok(!html.includes('/ 2000'));
        assert.ok(!html.includes('/ 130'));
    }
});
test('IPQ12 adult valid goal shows actual values, invalid metrics do not become targets', () => {
    const c = harness(); c.state.me.goals = { dailyCaloriesKcal: 1900, proteinTargetG: 90, carbsTargetG: 200, fatTargetG: 60 };
    assert.ok(vm.runInContext('diaryView()', c).includes('321 / 1.900 kcal'));
    c.state.me.goals.dailyCaloriesKcal = -1;
    assert.ok(!vm.runInContext('diaryView()', c).includes('/ -1'));
});
test('IPQ04 onboarding keeps UNSPECIFIED on first open and resume', () => {
    const c = harness(); c.state.me.profile = { ageGroup: 'UNSPECIFIED', ageYears: null };
    assert.equal(vm.runInContext('ensureOnboardingDraft().ageGroup', c), 'UNSPECIFIED');
    c.state.onboardingDraft = null; c.state.me.profile.ageGroup = 'TEEN';
    assert.equal(vm.runInContext('ensureOnboardingDraft().ageGroup', c), 'TEEN');
});
test('IPQ09 unsupported units are not offered and render never rewrites settings', () => {
    const c = harness(); c.state.me.settings = { weightUnit: 'LB', energyUnit: 'KJ' };
    const html = vm.runInContext('profileView(true)', c);
    assert.ok(!html.includes('value="LB"')); assert.ok(!html.includes('value="KJ"'));
    assert.equal(c.state.me.settings.weightUnit, 'LB');
});
test('IPQ10 streak uses localMealDate and user timezone near UTC boundary', () => {
    class Clock extends Date { constructor(...args) { super(...(args.length ? args : ['2026-12-01T18:00:00Z'])); } }
    const c = harness({ Date: Clock });
    assert.equal(vm.runInContext('localDateInputValue()', c), '2026-12-02');
    assert.equal(vm.runInContext('computeStreakDays({ meals: [{localMealDate:"2026-12-01"},{localMealDate:"2026-12-02"}] })', c), 2);
});
test('IPQ05 actual editor sends name for ingredients and typed nutrition field', async () => {
    for (const resource of ['ingredients', 'nutrition']) {
        const calls = []; const c = harness(); c.state.user.role = 'ADMIN'; const notices = []; c.showToast = (...a) => notices.push(a);
        c.window.prompt = (message, current) => message.includes('trường') ? 'caloriesKcal' : resource === 'nutrition' ? '123' : 'New name';
        vm.runInContext('adminApi.get = async () => ({data:{name:"Old",caloriesKcal:100},etag:"etag"}); adminApi.patch = async (...a) => captured.push(a); loadAdminSection = async () => {};', Object.assign(c, { captured: calls }));
        await vm.runInContext(`adminState.tab="${resource}";handleAdminAction("admin-edit-row",{dataset:{rowId:"1"}})`, c);
        assert.equal(calls.length, 1, JSON.stringify(notices));
        assert.equal(Object.keys(calls[0][2])[0], resource === 'nutrition' ? 'caloriesKcal' : 'name');
        if (resource === 'nutrition') assert.equal(calls[0][2].caloriesKcal, 123);
    }
});
test('IPQ11 failed refresh clears old context while preserving diary success', async () => {
    const c = harness(); c.state.view = 'dashboard'; c.state.dashboardNextMeal = { dishes: [{ recipeId: 901 }] };
    vm.runInContext('diaryApi.getDaily = async () => ({meals:[],nutritionSummary:null}); nextMealApi.recommend = async () => { throw Error("fixture outage"); };', c);
    await vm.runInContext('loadDashboard()', c);
    assert.equal(c.state.dashboardNextMeal, null);
    assert.equal(c.state.dashboardError, null);
});
test('IPQ11 late request for prior profile must not populate current dashboard', async () => {
    const c = harness(); c.state.view = 'dashboard'; let resolve;
    c.fixturePending = () => new Promise(r => { resolve = r; });
    vm.runInContext('diaryApi.getDaily = async () => ({meals:[],nutritionSummary:null}); nextMealApi.recommend = fixturePending;', c);
    const loading = vm.runInContext('loadDashboard()', c);
    c.state.me.profile.allergies = [{ key: 'soy' }];
    resolve({ dishes: [{ recipeId: 902 }] }); await loading;
    assert.equal(c.state.dashboardNextMeal, null);
});

test('IPQ01 UNKNOWN, EMPTY and legitimate zero remain distinct', () => {
    const c = harness(); c.state.diarySummary = { status: 'UNKNOWN', total: null, knownSubtotal: null };
    assert.ok(vm.runInContext('diaryView()', c).includes('diary-no-summary'));
    c.state.diarySummary = { status: 'EMPTY', total: { caloriesKcal: 0, proteinG: 0, carbsG: 0, fatG: 0 } };
    assert.ok(vm.runInContext('diaryView()', c).includes('0 kcal'));
    assert.ok(!vm.runInContext('diaryView()', c).includes('/ 2000'));
});
test('IPQ01 group partial totals retain missing-data label', () => {
    const c = harness(); c.state.diaryMeals = [
        { id: 1, mealType: 'BREAKFAST', items: [], nutritionSummary: complete },
        { id: 2, mealType: 'BREAKFAST', items: [], nutritionSummary: { status: 'UNKNOWN', total: null } }
    ];
    assert.ok(vm.runInContext('diaryView()', c).includes('Phần đã biết: 321 kcal'));
});
test('IPQ12 expired, future and non-finite goals never appear as current targets', () => {
    for (const change of [{ effectiveTo: '2000-01-01' }, { effectiveFrom: '2099-01-01' }, { dailyCaloriesKcal: Infinity }]) {
        const c = harness(); c.state.me.goals = { dailyCaloriesKcal: 1900, proteinTargetG: 90, carbsTargetG: 200, fatTargetG: 60, ...change };
        assert.ok(!vm.runInContext('diaryView()', c).includes('/ 1.900'));
    }
});
test('IPQ04 explicit age and existing allergy/preference declarations survive draft', () => {
    const c = harness(); c.state.me.profile = { ageGroup: 'TEEN', ageYears: 16, allergies: [{ key: 'soy', label: 'Soy' }], preferences: [{ key: 'vegetarian', label: 'Vegetarian' }] };
    const draft = vm.runInContext('ensureOnboardingDraft()', c);
    assert.equal(draft.ageGroup, 'TEEN'); assert.equal(draft.allergies[0].key, 'soy'); assert.equal(draft.preferences[0].key, 'vegetarian');
});
test('IPQ05 invalid numeric, unknown field and canceled edit never PATCH', async () => {
    for (const answers of [['caloriesKcal', '-1'], ['caloriesKcal', 'NaN'], ['role'], ['caloriesKcal', null]]) {
        const c = harness(); c.state.user.role = 'ADMIN'; const calls = []; let i = 0;
        c.window.prompt = () => answers[i++]; c.captured = calls;
        vm.runInContext('adminApi.get=async()=>({data:{caloriesKcal:10},etag:"etag"});adminApi.patch=async(...a)=>captured.push(a);', c);
        await vm.runInContext('adminState.tab="nutrition";handleAdminAction("admin-edit-row",{dataset:{rowId:"1"}})', c);
        assert.equal(calls.length, 0);
    }
});
test('IPQ05 every editable resource uses its own field and carries its ETag', async () => {
    for (const [resource, field, value] of [['foods','nameVi','New name'],['recipes','title','New recipe'],['ingredients','name','New ingredient'],['prices','approvalStatus','APPROVED'],['users','status','SUSPENDED']]) {
        const c = harness(); c.state.user.role = 'ADMIN'; const calls = []; c.captured = calls; c.window.prompt = () => value;
        vm.runInContext('adminApi.get=async()=>({data:{},etag:"version-7"});adminApi.patch=async(...a)=>captured.push(a);loadAdminSection=async()=>{};', c);
        await vm.runInContext(`adminState.tab="${resource}";handleAdminAction("admin-edit-row",{dataset:{rowId:"3"}})`, c);
        assert.equal(calls.length, 1); assert.equal(Object.keys(calls[0][2]).join(), field); assert.equal(calls[0][2][field], value); assert.equal(calls[0][3], 'version-7');
    }
});
test('IPQ05 read-only resources and USER role never reach mutation adapter', async () => {
    for (const resource of ['stores','images','audit-logs']) {
        const c = harness(); c.state.user.role = 'ADMIN'; c.calls = [];
        vm.runInContext('adminApi.get=async()=>{calls.push("get");return {data:{},etag:"1"};};adminApi.patch=async()=>calls.push("patch");', c);
        await vm.runInContext(`adminState.tab="${resource}";handleAdminAction("admin-edit-row",{dataset:{rowId:"1"}})`, c);
        assert.equal(c.calls.length, 0);
    }
    const c = harness(); c.state.user.role = 'USER'; c.calls = [];
    vm.runInContext('adminApi.get=async()=>calls.push("get")', c);
    await vm.runInContext('handleAdminAction("admin-edit-row",{dataset:{rowId:"1"}})', c);
    assert.equal(c.calls.length, 0);
});
test('IPQ05 adapter preserves If-Match, idempotency and HTTP errors without success', async () => {
    for (const status of [400,401,403,409,412]) {
        const c = harness(); const sent = [];
        c.fetch = async (url, options) => { sent.push(options); return { ok: false, status, text: async () => JSON.stringify({ message: 'Fixture denial' }), headers: { get: () => null } }; };
        await assert.rejects(vm.runInContext('adminApi.patch("ingredients",1,{name:"New"},"version-7")', c), e => e.status === status && e.message === 'Fixture denial');
        assert.equal(sent[0].headers['If-Match'], 'version-7');
        assert.match(sent[0].headers['Idempotency-Key'], /^[0-9a-f-]{36}$/);
        assert.deepEqual(JSON.parse(sent[0].body), { name: 'New' });
    }
});
test('IPQ10 calendar arithmetic handles month, year, leap day and DST dates', () => {
    const c = harness();
    for (const [day, step, expected] of [['2026-01-01',-1,'2025-12-31'],['2024-03-01',-1,'2024-02-29'],['2026-03-08',1,'2026-03-09'],['2026-11-01',1,'2026-11-02']]) {
        assert.equal(vm.runInContext(`shiftCalendarDate("${day}",${step})`, c), expected);
    }
    assert.throws(() => vm.runInContext('shiftCalendarDate("2026-02-30",1)', c));
});
test('IPQ10 explicit user timezone takes precedence over browser and invalid zone fails clearly', () => {
    class Clock extends Date { constructor(...args) { super(...(args.length ? args : ['2026-12-02T01:00:00Z'])); } }
    const c = harness({ Date: Clock }); c.state.me.settings.timezoneName = 'America/Los_Angeles';
    assert.equal(vm.runInContext('localDateInputValue()', c), '2026-12-01');
    c.state.me.settings = {}; assert.equal(vm.runInContext('localDateInputValue()', c), '2026-12-02');
    c.state.me.settings.timezoneName = 'INVALID-ZONE'; assert.throws(() => vm.runInContext('localDateInputValue()', c));
});
test('IPQ10 duplicate and future local days do not inflate streak', () => {
    class Clock extends Date { constructor(...args) { super(...(args.length ? args : ['2026-12-01T18:00:00Z'])); } }
    const c = harness({ Date: Clock });
    assert.equal(vm.runInContext('computeStreakDays({meals:[{localMealDate:"2026-12-02"},{localMealDate:"2026-12-02"},{localMealDate:"2026-12-03"}]})', c), 1);
    assert.equal(vm.runInContext('computeStreakDays({meals:[{localMealDate:"2026-12-01"},{localMealDate:"2026-11-30"}]})', c), 2);
});
test('IPQ11 successful profile update invalidates cache, failed update preserves unchanged context', async () => {
    const c = harness(); c.state.dashboardNextMeal = { dishes: [{ recipeId: 901 }] };
    vm.runInContext('apiFetch=async()=>({user:state.user,profile:state.me.profile});', c);
    await vm.runInContext('profileApi.patchProfile({allergies:[]})', c);
    assert.equal(c.state.dashboardNextMeal, null);
    c.state.dashboardNextMeal = { dishes: [{ recipeId: 903 }] };
    vm.runInContext('apiFetch=async()=>{throw Error("save rejected")}', c);
    await assert.rejects(vm.runInContext('profileApi.patchProfile({allergies:[]})', c));
    assert.equal(c.state.dashboardNextMeal.dishes[0].recipeId, 903);
});
test('IPQ11 full apiFetch token guard rejects old token response without logging out new token', async () => {
    const c = harness(); let resolve;
    c.fetch = () => new Promise(r => { resolve = r; });
    const request = vm.runInContext('apiFetch("/api/v1/me")', c);
    vm.runInContext('setToken("new-fixture-token")', c);
    resolve({ ok: true, status: 200, json: async () => ({ user: { id: 99 } }) });
    await assert.rejects(request, /Phiên đăng nhập đã thay đổi/);
    assert.equal(vm.runInContext('getToken()', c), 'new-fixture-token');
});
test('IPQ11 out-of-order dashboard requests accept only newest response', async () => {
    const c = harness(); c.state.view = 'dashboard'; const queue = [];
    c.pendingNext = () => new Promise(r => queue.push(r));
    vm.runInContext('diaryApi.getDaily=async()=>({meals:[],nutritionSummary:null});nextMealApi.recommend=pendingNext;', c);
    const first = vm.runInContext('loadDashboard()', c); const second = vm.runInContext('loadDashboard()', c);
    queue[1]({ dishes: [{ recipeId: 2 }] }); await second;
    queue[0]({ dishes: [{ recipeId: 1 }] }); await first;
    assert.equal(c.state.dashboardNextMeal.dishes[0].recipeId, 2);
});

function loadCalendarSerializer(c) {
    const events = source('events.js');
    vm.runInContext(events.slice(events.indexOf('function localOffsetDateTime('), events.indexOf('function selectedMealType(')), c);
}

function serverCalendar(stamp, zone) {
    const parts = new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(stamp));
    const p = type => parts.find(x => x.type === type).value;
    return { day: `${p('year')}-${p('month')}-${p('day')}`, hour: p('hour') };
}

test('CSR-R1 profile calendar preserves selected day and local noon across DST and calendar boundaries', () => {
    const c = harness(); loadCalendarSerializer(c);
    const cases = [
        ['Asia/Ho_Chi_Minh', '2026-12-02', '+07:00'],
        ['America/New_York', '2026-03-07', '-05:00'], ['America/New_York', '2026-03-08', '-04:00'],
        ['America/New_York', '2026-10-31', '-04:00'], ['America/New_York', '2026-11-01', '-05:00'],
        ['Pacific/Auckland', '2026-04-05', '+12:00'], ['Pacific/Auckland', '2026-09-27', '+13:00'],
        ['Asia/Kathmandu', '2026-01-01', '+05:45'], ['Pacific/Kiritimati', '2026-12-31', '+14:00'],
        ['America/Los_Angeles', '2024-02-29', '-08:00']
    ];
    for (const [zone, day, offset] of cases) {
        c.state.me.settings.timezoneName = zone;
        const stamp = vm.runInContext(`localOffsetDateTime('${day}')`, c);
        assert.equal(stamp, `${day}T12:00:00${offset}`, zone + ' ' + day);
        // FoodDiaryService: eatenAt.atZoneSameInstant(zone(user)).toLocalDate().
        assert.deepEqual(serverCalendar(stamp, zone), { day, hour: '12' });
    }
});

test('CSR-R1 invalid timezone, invalid day and skipped IANA calendar day never produce a guessed timestamp', () => {
    const c = harness(); loadCalendarSerializer(c);
    c.state.me.settings.timezoneName = 'INVALID-ZONE';
    assert.throws(() => vm.runInContext('localOffsetDateTime("2026-12-02")', c));
    c.state.me.settings.timezoneName = 'Asia/Ho_Chi_Minh';
    for (const day of ['2026-02-30', '', null]) assert.throws(() => vm.runInContext(`localOffsetDateTime(${JSON.stringify(day)})`, c));
    c.state.me.settings.timezoneName = 'Pacific/Apia';
    assert.throws(() => vm.runInContext('localOffsetDateTime("2011-12-30")', c));
});

test('CSR-R2 fetchMe invalid timezone keeps auth and renders unavailable without any daily query', async () => {
    const calls = []; const c = harness(); c.state.diaryRequestId = 0;
    const me = { user: { id: 1, email: 'synthetic@example.invalid' }, profile: {}, settings: { timezoneName: 'INVALID-ZONE' } };
    c.fetch = async url => { calls.push(url); return { ok: true, status: 200, json: async () => url.endsWith('/me') ? me : { data: { meals: [] } } }; };
    await vm.runInContext('fetchMe()', c);
    assert.equal(c.state.diaryDate, null); assert.equal(c.state.authenticated, true);
    assert.equal(vm.runInContext('getToken()', c), 'fixture-token');
    assert.doesNotThrow(() => vm.runInContext('formatDiaryDate(state.diaryDate)', c));
    assert.match(vm.runInContext('diaryView()', c), /múi giờ không hợp lệ/);
    await vm.runInContext('loadDiaryForDate()', c);
    // Even manually supplied dates must not bypass the invalid profile timezone.
    await vm.runInContext('loadDiaryForDate("2026-12-02")', c);
    assert.equal(calls.length, 1); assert.ok(calls[0].endsWith('/me'));
    assert.equal(c.state.diaryLoading, false); assert.equal(c.state.authenticated, true);
    assert.match(vm.runInContext('diaryView()', c), /múi giờ không hợp lệ/);
});

test('CSR-R2 null and malformed dates with valid timezone are unavailable and never queried', async () => {
    for (const day of [null, '', '2026-02-30']) {
        const c = harness(); c.state.diaryDate = day; c.state.diaryRequestId = 0; c.calls = [];
        vm.runInContext('diaryApi.getDaily=async(day)=>{calls.push(day);return {meals:[]};}', c);
        assert.doesNotThrow(() => vm.runInContext('formatDiaryDate(state.diaryDate)', c));
        assert.match(vm.runInContext('diaryView()', c), /Ngày nhật ký chưa khả dụng/);
        await vm.runInContext('loadDiaryForDate()', c);
        assert.equal(c.calls.length, 0); assert.equal(c.state.diaryLoading, false);
        assert.equal(c.state.authenticated, true);
    }
});

test('CSR-R2 valid fetchMe after unavailable state restores a real dated query and summary', async () => {
    const c = harness(); c.state.diaryRequestId = 0; const calls = [];
    const me = { user: { id: 1, email: 'synthetic@example.invalid' }, profile: {}, settings: { timezoneName: 'INVALID-ZONE' } };
    c.fetch = async url => { calls.push(url); return { ok: true, status: 200, json: async () => url.endsWith('/me') ? me : { data: { meals: [], nutritionSummary: complete } } }; };
    await vm.runInContext('fetchMe()', c); await vm.runInContext('loadDiaryForDate()', c);
    me.settings.timezoneName = 'Asia/Ho_Chi_Minh'; await vm.runInContext('fetchMe()', c);
    await vm.runInContext('loadDiaryForDate()', c);
    const dailyCalls = calls.filter(x => x.includes('/diary/daily?'));
    assert.equal(dailyCalls.length, 1);
    assert.ok(dailyCalls[0].endsWith(`date=${c.state.diaryDate}`));
    assert.equal(c.state.diaryError, null); assert.equal(c.state.authenticated, true);
    assert.match(vm.runInContext('diaryView()', c), /321 kcal/);
});
