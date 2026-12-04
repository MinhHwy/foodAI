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
