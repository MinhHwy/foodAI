const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const FE_ROOT = path.join(__dirname, '..');

function loadComponents(extra = {}) {
	const ctx = {
		window: {},
		document: { createElement: () => ({ className: '', innerHTML: '', remove() {} }) },
		toastRegion: { append() {} },
		splitDishNameAndMeta: (s) => ({ displayName: String(s || ''), searchName: String(s || ''), metaTags: [] }),
		...extra
	};
	vm.createContext(ctx);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/components.js'), 'utf8'), ctx);
	return ctx;
}

test('AC-D3-01/02: formatUserFacingError hides raw backend codes and errorState maps them to Vietnamese', () => {
	const ctx = loadComponents();
	const msg = ctx.formatUserFacingError('RECOMMENDATIONS_NOT_CONFIGURED');
	assert.doesNotMatch(msg, /RECOMMENDATIONS_NOT_CONFIGURED/);
	assert.match(msg, /gợi ý món ăn/i);

	const html = ctx.errorState('Không tải được gợi ý', 'RECOMMENDATIONS_NOT_CONFIGURED', 'next-meal-refresh');
	assert.doesNotMatch(html, /RECOMMENDATIONS_NOT_CONFIGURED/);
	assert.match(html, /class="error-state"/);
	assert.equal(ctx.formatTechnicalLabel('ESTIMATED'), 'Ước tính tham khảo');
	assert.equal(ctx.formatTechnicalLabel('NAME_MATCH'), 'Khớp tên quán');
});

test('AC-D3-01: recommendations.js and dashboard.js do not render errorState and emptyState simultaneously', () => {
	const recSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/recommendations.js'), 'utf8');
	const dashSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/dashboard.js'), 'utf8');
	assert.match(recSrc, /nextMealState\.loading\s*\?\s*\(/);
	assert.match(recSrc, /:\s*nextMealState\.error\s*\?\s*\(/);
	assert.match(dashSrc, /state\.dashboardNextMealError\s*\?\s*\(/);
});

test('AC-D2-01/02: cook-home.js and eat-out.js have no curly quotes and cook-home formats cost without raw UNKNOWN/UNAVAILABLE', () => {
	const cookSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/cook-home.js'), 'utf8');
	const eatOutSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/eat-out.js'), 'utf8');
	assert.equal(/class=”|=“|=”/.test(cookSrc), false, 'cook-home.js must not contain curly quotes in HTML attributes');
	assert.equal(/class=”|=“|=”/.test(eatOutSrc), false, 'eat-out.js must not contain curly quotes in HTML attributes');

	const ctx = loadComponents({
		state: {},
		localStorage: { getItem: () => null, setItem() {} },
		render: () => {},
		getToken: () => null
	});
	vm.runInContext(cookSrc, ctx);
	const unknownBlock = ctx.formatCookCostBlock({ status: 'UNKNOWN', lower: null }, (v) => String(v));
	assert.equal(unknownBlock.badge, 'Chưa có dữ liệu');
	const unavailBlock = ctx.formatCookCostBlock({ status: 'UNAVAILABLE', lower: null }, (v) => String(v));
	assert.equal(unavailBlock.badge, 'Chưa hỗ trợ vùng giá');
});

test('AC-D1-01/02/03 & AC-D4-01: discovery.js unifies Eat Out/Find Places, moves attribution to footer, and preserves #gacha-stage', () => {
	const discSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/discovery.js'), 'utf8');
	assert.match(discSrc, /id="gacha-stage"/);
	assert.match(discSrc, /class="discovery-footer-attribution"/);
	assert.match(discSrc, /class="discovery-attribution-details"/);
	assert.doesNotMatch(discSrc, /<code>COMPLETE<\/code>/);
	assert.doesNotMatch(discSrc, /data-action="handoff-eat-out"/);
	assert.match(discSrc, /data-action="discovery-find-dish-places"/);
});

test('AC-D3-03: cross-feature invalidation hooks exist in api.js, diary.js, and router.js', () => {
	const apiSrc = fs.readFileSync(path.join(FE_ROOT, 'js/core/api.js'), 'utf8');
	const diarySrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/diary.js'), 'utf8');
	const routerSrc = fs.readFileSync(path.join(FE_ROOT, 'js/router.js'), 'utf8');
	assert.match(apiSrc, /invalidateNextMealRecommendations/);
	assert.match(apiSrc, /FoodAIDiscoveryPage\?\.invalidate/);
	assert.match(diarySrc, /invalidateNextMealRecommendations/);
	assert.match(routerSrc, /invalidateNextMealRecommendations/);
	assert.match(routerSrc, /FoodAIDiscoveryPage\?\.invalidate/);
});

test('R1-R3 Refinement: Cook Home dedupes title & expands pantry; Next Meal & Discovery compact filters', () => {
	const cookSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/cook-home.js'), 'utf8');
	const recSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/recommendations.js'), 'utf8');
	const discSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/discovery.js'), 'utf8');
	assert.match(cookSrc, /cook-recipe-hero--compact/);
	assert.match(cookSrc, /cook-pantry-expander/);
	assert.ok(cookSrc.indexOf('cook-recipe-columns') < cookSrc.indexOf('cook-single-controls'), 'ingredients/steps must appear before expandable pantry');
	assert.match(recSrc, /nm-advanced-filters/);
	assert.match(discSrc, /discovery-guard-compact/);
});

test('R6-01 & R6-05: discovery.js decodes HTML entities without double-escaping and keeps XSS protection', () => {
	const discSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/discovery.js'), 'utf8');
	assert.match(discSrc, /function decodeHtmlEntities/);
	const cookSrc = fs.readFileSync(path.join(FE_ROOT, 'js/pages/cook-home.js'), 'utf8');
	assert.match(cookSrc, /consumptionCost\.badge !== consumptionCost\.text/);
	const compCss = fs.readFileSync(path.join(FE_ROOT, 'css/components.css'), 'utf8');
	assert.match(compCss, /\.discovery-bento-hero\s*\{[^}]*align-items:\s*start/);
	const respCss = fs.readFileSync(path.join(FE_ROOT, 'css/responsive.css'), 'utf8');
	assert.match(respCss, /\.toast-region\s*\{\s*bottom:\s*84px/);
});

test('P8 BUG-D-01: FoodAIDiscovery.searchPlaces forwards dishQuery for dish search and preserves normal q search', async () => {
	const coreDiscovery = require('../js/core/discovery.js');
	const calls = [];
	const mockPlacesApi = async (params) => {
		calls.push(params);
		return { providerId: 'overture-dn', isMock: false, places: [], pagination: { hasMore: false } };
	};
	await coreDiscovery.searchPlaces({ q: '', dishQuery: 'Canh cải bẹ xanh nấu thịt' }, { placesApi: mockPlacesApi });
	await coreDiscovery.searchPlaces({ q: 'Phở' }, { placesApi: mockPlacesApi });
	assert.equal(calls.length, 2);
	assert.equal(calls[0].dishQuery, 'Canh cải bẹ xanh nấu thịt');
	assert.equal(calls[0].q, '');
	assert.equal(calls[1].q, 'Phở');
	assert.equal(calls[1].dishQuery, '');
});

function discoveryHarness(response = { places: [], pagination: {} }) {
    const calls = [];
    const ctx = {
        window: {
            FoodAIDiscovery: {
                searchPlaces: async params => { calls.push(params); return response; },
                buildGoogleMapsPlaceSearchUrl: () => 'https://www.google.com/maps?q=test'
            }
        },
        state: { view: 'discovery' }, render() {}, getToken: () => null,
        discoveryApi: { feed: async () => ({ items: [] }) },
        esc: value => String(value).replace(/&/g, '&amp;').replace(/</g, '&lt;')
            .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;'),
        emptyState: (icon, title, message, action) => title + message + action
    };
    vm.createContext(ctx);
    vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/pages/discovery.js'), 'utf8'), ctx);
    return { page: ctx.window.FoodAIDiscoveryPage, calls };
}

for (const backTarget of ['next-meal', 'gacha', 'discovery']) {
    test('BUG-E-03: rendered handoff input survives actual filter submit: ' + backTarget, async () => {
        const { page, calls } = discoveryHarness();
        const source = fs.readFileSync(path.join(FE_ROOT, 'js/events.js'), 'utf8');
        const start = source.indexOf("    if(action==='discovery-places-search'||action==='discovery-places-retry'){");
        const end = source.indexOf("    if(action==='discovery-places-more'){", start);
        assert.ok(start >= 0 && end > start);
        page.setPlaceFilters({ q: 'Quán cũ' });
        page.findPlacesForDish('cơm gia đình', { dishName: 'Cải mèo luộc', backTarget });
        await new Promise(resolve => setImmediate(resolve));
        for (const filters of [{ 'discovery-place-category': 'RESTAURANT' },
            { 'discovery-place-area': 'Hải Châu' }, { 'discovery-place-radius': '5000' }]) {
            const html = page.renderView();
            const values = {};
            for (const id of ['discovery-place-q', 'discovery-place-area']) {
                const input = html.match(new RegExp('id="' + id + '"[^>]*value="([^"]*)"'));
                assert.ok(input, id + ' must be rendered');
                values[id] = input[1];
            }
            for (const id of ['discovery-place-category', 'discovery-place-radius']) {
                const select = html.match(new RegExp('<select id="' + id + '"[^>]*>([\\s\\S]*?)</select>'));
                assert.ok(select, id + ' must be rendered');
                values[id] = select[1].match(/<option value="([^"]*)" selected/)[1];
            }
            Object.assign(values, filters);
            vm.runInNewContext('(function () {' + source.slice(start, end) + '})()', {
                action: 'discovery-places-search',
                document: { getElementById: id => ({ value: values[id] }) },
                window: { FoodAIDiscoveryPage: page }
            });
            await new Promise(resolve => setImmediate(resolve));
            assert.equal(calls.at(-1).dishQuery, 'cơm gia đình');
            assert.equal(calls.at(-1).q, '');
            assert.equal(calls.at(-1).category, values['discovery-place-category']);
            assert.equal(calls.at(-1).area, values['discovery-place-area']);
            assert.equal(calls.at(-1).radiusMeters, Number(values['discovery-place-radius']));
            assert.match(page.renderView(), /discovery-dish-context-banner/);
            assert.match(page.renderView(), /Cải mèo luộc/);
            assert.ok(page.renderView().includes('https://www.google.com/maps'));
        }
    });
    test('OBS-D-02: blank q preserves dish handoff while changing filters: ' + backTarget, async () => {
        const { page, calls } = discoveryHarness();
        page.findPlacesForDish('Phở bò', { dishName: 'Phở bò', backTarget, effectiveRegion: 'Đà Nẵng' });
        await page.loadPlaces();
        for (const filters of [{ category: 'RESTAURANT' }, { radiusMeters: 5000 }, { area: 'Hải Châu' }]) {
            page.setPlaceFilters({ q: '', ...filters }, true);
            await page.loadPlaces();
            assert.equal(calls.at(-1).dishQuery, 'Phở bò');
            assert.equal(calls.at(-1).q, '');
            for (const [key, value] of Object.entries(filters)) assert.equal(calls.at(-1)[key], value);
            assert.match(page.renderView(), /discovery-dish-context-banner/);
        }
    });
}

test('R5: new restaurant query and explicit clear remove dish query and banner', async () => {
    const { page, calls } = discoveryHarness();
    page.findPlacesForDish('Bún bò');
    page.setDishFilters({ q: 'Bún bò' });
    page.setPlaceFilters({ q: '  Quán An  ' }, true);
    await page.loadPlaces();
    assert.equal(calls.at(-1).dishQuery, '');
    assert.equal(calls.at(-1).q, 'Quán An');
    assert.doesNotMatch(page.renderView(), /discovery-dish-context-banner/);
    page.setTab('dishes');
    assert.match(page.renderView(), /id="discovery-dish-q"[^>]*value=""/);
    page.findPlacesForDish('Bún bò');
    page.setDishFilters({ q: 'Bún bò' });
    page.clearDishContext();
    await page.loadPlaces();
    assert.equal(calls.at(-1).dishQuery, '');
    assert.equal(calls.at(-1).q, '');
    assert.doesNotMatch(page.renderView(), /discovery-dish-context-banner/);
    page.setTab('dishes');
    assert.match(page.renderView(), /id="discovery-dish-q"[^>]*value=""/);
});

test('R6: decoded hostile names are escaped; category disclaimer, attribution and Maps survive', async () => {
    const { page } = discoveryHarness({
        places: [{ id: 1, name: '&lt;img src=x onerror=alert(1)&gt;',
            canonicalCategory: 'RESTAURANT', matchType: 'CATEGORY_MATCH',
            matchDisclaimer: 'Chưa xác minh thực đơn', googleMapsUrl: 'https://www.google.com/maps?q=test',
            sourceAttribution: { sources: [{ sourceName: 'OpenStreetMap', license: 'ODbL' }] } }], pagination: {},
        attribution: { text: 'Overture Maps Foundation', release: 'test' }
    });
    await page.loadPlaces();
    const html = page.renderView();
    assert.ok(html.includes('&lt;img src=x onerror=alert(1)&gt;'));
    assert.doesNotMatch(html, /<img src=x/);
    assert.match(html, /Chưa xác minh thực đơn/);
    assert.match(html, /<details class="discovery-attribution-details"/);
    assert.ok(html.includes('https://www.google.com/maps'));
});

test('R6: zero result outside coverage retains honest empty state and Maps handoff', async () => {
    const { page, calls } = discoveryHarness();
    page.setPlaceFilters({ q: '', area: 'Hà Nội' }, true);
    await page.loadPlaces();
    const html = page.renderView();
    assert.equal(calls.at(-1).area, 'Hà Nội');
    assert.match(html, /Không tìm thấy địa điểm phù hợp/);
    assert.match(html, /Đà Nẵng/);
    assert.ok(html.includes('https://www.google.com/maps'));
});

test('OBS-D-02: search and retry event actions submit empty q with changed filters', () => {
    const source = fs.readFileSync(path.join(FE_ROOT, 'js/events.js'), 'utf8');
    const start = source.indexOf("    if(action==='discovery-places-search'||action==='discovery-places-retry'){");
    const end = source.indexOf("    if(action==='discovery-places-more'){", start);
    assert.ok(start >= 0 && end > start);
    for (const action of ['discovery-places-search', 'discovery-places-retry']) {
        const calls = [];
        const values = { 'discovery-place-q': '', 'discovery-place-category': 'RESTAURANT',
            'discovery-place-radius': '5000', 'discovery-place-area': 'Hải Châu' };
        const context = {
            action, document: { getElementById: id => ({ value: values[id] }) },
            window: { FoodAIDiscoveryPage: { setPlaceFilters: (...args) => calls.push(args) } }
        };
        vm.runInNewContext('(function () {' + source.slice(start, end) + '})()', context);
        assert.equal(calls.length, 1);
        assert.deepEqual(JSON.parse(JSON.stringify(calls[0])), [
            { q: '', category: 'RESTAURANT', radiusMeters: 5000, area: 'Hải Châu' }, true
        ]);
    }
});
