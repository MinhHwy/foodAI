const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const ROOT = path.resolve(__dirname, '..');

function loadFrontendHarness(overrides = {}) {
	const listeners = new Map();
	const storage = new Map();
	const elementsById = new Map();
	const elementsBySelector = new Map();

	const makeElement = (initial = {}) => ({
		value: '',
		checked: false,
		textContent: '',
		dataset: {},
		classList: { toggle() {}, add() {}, remove() {} },
		closest() { return null; },
		focus() {},
		setSelectionRange() {},
		...initial
	});

	const appEl = {
		innerHTML: '',
		addEventListener(type, fn) { listeners.set(type, fn); },
		insertAdjacentHTML() {}
	};

	const documentObj = {
		activeElement: null,
		getElementById(id) { return elementsById.get(id) || null; },
		querySelector(sel) { return elementsBySelector.get(sel) || null; },
		querySelectorAll(sel) { return elementsBySelector.get(`ALL:${sel}`) || []; },
		addEventListener() {}
	};

	const context = {
		console,
		Math,
		Number,
		String,
		Boolean,
		Array,
		Object,
		JSON,
		Set,
		Map,
		Promise,
		Date,
		encodeURIComponent,
		setTimeout,
		clearTimeout,
		app: appEl,
		fileInput: makeElement({ addEventListener() {} }),
		cameraFileInput: makeElement({ addEventListener() {} }),
		document: documentObj,
		history: { replaceState() {} },
		localStorage: {
			getItem: k => (storage.has(k) ? storage.get(k) : null),
			setItem: (k, v) => storage.set(k, String(v)),
			removeItem: k => storage.delete(k)
		},
		window: {
			addEventListener() {},
			lucide: { createIcons() {} },
			FoodAINearby: { setFilters() {} },
			FoodAIEatOutPage: { getRegion: () => '' }
		},
		state: {
			authenticated: true,
			view: 'dashboard',
			mobilePreview: false,
			user: { id: 10, email: 'u10@foodai.test', role: 'USER', fullName: 'User 10' },
			me: { goals: { goalType: 'MAINTAIN' } },
			selectedCookDish: null,
			selectedEatOutDish: null,
			cookHomeShoppingHandoff: null,
			...(overrides.state || {})
		},
		nextMealState: {
			offset: 0,
			mealType: 'DINNER',
			maxBudgetVnd: 200000,
			region: 'DN_PILOT',
			result: {
				status: 'PROFILE_INCOMPLETE_FALLBACK',
				dishes: [{
					foodId: 5,
					recipeId: 101,
					nameVi: 'Phở bò',
					costData: {
						region: 'DN_PILOT',
						consumption: { lower: 25000, upper: 35000, status: 'COMPLETE', verificationStatus: 'ESTIMATED' },
						purchase: { lower: 45000, upper: 60000, status: 'COMPLETE', verificationStatus: 'ESTIMATED' }
					},
					budgetAssessment: { status: 'ESTIMATED_WITHIN_BUDGET', reasonCodes: [] }
				}],
				discoveryDishes: []
			}
		},
		recommendationState: { token: 'tok-1', input: {}, loading: false, error: null, result: null },
		GOAL_LABELS: { MAINTAIN: 'Giữ cân' },
		getToken: () => overrides.getToken ? overrides.getToken() : context.state.__token || 'tok-1',
		esc: v => String(v ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'),
		icon: name => `[icon:${name}]`,
		button: (label, action, variant = 'primary') => `<button type="button" class="${variant}" data-action="${action}">${label}</button>`,
		pageHeading: (title, sub, actionHtml = '') => `<header><h1>${title}</h1><p>${sub}</p>${actionHtml}</header>`,
		emptyState: (ic, title, desc, cta = '') => `<div class="empty-state"><h2>${title}</h2><p>${desc}</p>${cta}</div>`,
		errorState: (title, msg) => `<div class="error-state"><h2>${title}</h2><p>${msg}</p></div>`,
		skeletonCard: () => '<div class="skeleton"></div>',
		fmtNumber: n => Number(n).toLocaleString('en-US'),
		formatDecimalVi: n => String(n),
		splitDishNameAndMeta: raw => ({ displayName: String(raw || '').replace(/\[[^\]]+\]/g, '').trim(), searchName: String(raw || '').replace(/\[[^\]]+\]/g, '').trim(), metaTags: [] }),
		foodImageSrc: dish => (dish?.foodId === 5 ? 'images/foods/pho-bo.jpg' : 'images/food-placeholder.svg'),
		cleanIngredientNameVi: s => String(s || ''),
		cleanRecipeStepText: s => String(s || ''),
		initials: s => String(s || 'U').slice(0, 2).toUpperCase(),
		showToast() {},
		navigate(view) { context.state.view = view; context.render(); },
		render() {
			if (context.state.view === 'cook-home') appEl.innerHTML = context.cookHomeView();
			else if (context.state.view === 'eat-out') appEl.innerHTML = context.eatOutView();
			else if (context.state.view === 'recommendations') appEl.innerHTML = context.recommendationsView();
		},
		loadNextMealRecommendations() {},
		resetRecommendations() {},
		stopRecognitionPolling() {},
		nextMealApi: overrides.nextMealApi || { cookHomeDish: async () => ({}) },
		...(overrides.globals || {})
	};
	context.window.state = context.state;
	context.window.FoodAIEatOutPage = { getRegion: () => '' };
	vm.createContext(context);

	const files = [
		'js/core/eat-out.js',
		'js/pages/eat-out.js',
		'js/pages/cook-home.js',
		'js/pages/recommendations.js',
		'js/shared/workspace-shell.js',
		'js/events.js'
	];
	for (const rel of files) {
		const code = fs.readFileSync(path.join(ROOT, rel), 'utf8');
		vm.runInContext(code, context, { filename: rel });
	}
	context.initializeEvents();

	return { context, listeners, elementsById, elementsBySelector, makeElement, appEl };
}

test('AC1 (IPQ-06): late cookHomeDish response and error do not overwrite newer selection or post-logout state', async () => {
	let resolveSlow, rejectSlowErr, resolveFast;
	let callCount = 0;
	const h = loadFrontendHarness({
		nextMealApi: {
			cookHomeDish: ({ recipeId }) => new Promise((res, rej) => {
				callCount += 1;
				if (recipeId === 101 && callCount === 1) resolveSlow = res;
				else if (recipeId === 202) resolveFast = res;
				else rejectSlowErr = rej;
			})
		}
	});
	const click = h.listeners.get('click');

	// Select dish A (slow), then rapidly select dish B (fast)
	await click({ target: { closest: () => ({ dataset: { action: 'handoff-cook-home', recipeId: '101', foodId: '5', dishName: 'Phở bò' } }) } });
	await click({ target: { closest: () => ({ dataset: { action: 'handoff-cook-home', recipeId: '202', foodId: '6', dishName: 'Bún chả' } }) } });

	resolveFast({ recipeId: 202, foodId: 6, nameVi: 'Bún chả', servings: 1, ingredients: [], steps: [], costData: {} });
	await new Promise(r => setTimeout(r, 0));
	assert.equal(h.context.state.selectedCookDish.result.recipeId, 202);

	// Now slow request A resolves late: must be ignored
	resolveSlow({ recipeId: 101, foodId: 5, nameVi: 'Phở bò', servings: 1, ingredients: [], steps: [], costData: {} });
	await new Promise(r => setTimeout(r, 0));
	assert.equal(h.context.state.selectedCookDish.result.recipeId, 202);
	assert.equal(h.context.state.selectedCookDish.dishName, 'Bún chả');

	// Now start request C and log out before it rejects: error must be ignored
	await click({ target: { closest: () => ({ dataset: { action: 'handoff-cook-home', recipeId: '303', foodId: '7', dishName: 'Cơm tấm' } }) } });
	h.context.state.authenticated = false;
	h.context.state.selectedCookDish = null;
	rejectSlowErr(new Error('Network timeout'));
	await new Promise(r => setTimeout(r, 0));
	assert.equal(h.context.state.selectedCookDish, null);
});

test('AC2 (IPQ-07): Cook Home single-dish recalculates with people & pantry, separates consumption vs purchase cost, and handles error/null', async () => {
	const sentPayloads = [];
	let shouldFail = false;
	const h = loadFrontendHarness({
		nextMealApi: {
			cookHomeDish: async (body) => {
				sentPayloads.push(body);
				if (shouldFail) throw new Error('Backend 503');
				return {
					recipeId: 101,
					foodId: 5,
					nameVi: 'Phở bò',
					servings: body.people,
					ingredients: [
						{ ingredientKey: 'beef', nameVi: 'Thịt bò', requiredQuantity: 150 * body.people, toBuyQuantity: Math.max(0, 150 * body.people - (body.pantry?.[0]?.quantity || 0)), unit: 'G' }
					],
					steps: [{ instruction: 'Nấu nước dùng' }],
					costData: {
						consumption: { lower: 25000 * body.people, upper: 35000 * body.people, status: 'COMPLETE', verificationStatus: 'ESTIMATED' },
						purchase: { lower: 40000, upper: 55000, status: 'COMPLETE', verificationStatus: 'ESTIMATED' }
					}
				};
			}
		}
	});
	const click = h.listeners.get('click');
	await click({ target: { closest: () => ({ dataset: { action: 'handoff-cook-home', recipeId: '101', foodId: '5', dishName: 'Phở bò' } }) } });
	await new Promise(r => setTimeout(r, 0));

	h.elementsById.set('cook-people-input', h.makeElement({ value: '3' }));
	h.elementsBySelector.set('ALL:[data-cook-pantry-key]', [
		h.makeElement({ dataset: { cookPantryKey: 'beef', cookPantryUnit: 'G' }, value: '200' })
	]);
	await click({ target: { closest: () => ({ dataset: { action: 'cook-single-recalc' } }) } });
	await new Promise(r => setTimeout(r, 0));

	assert.equal(sentPayloads.length, 2);
	assert.equal(sentPayloads[1].people, 3);
	assert.equal(JSON.stringify(sentPayloads[1].pantry), JSON.stringify([{ ingredientKey: 'beef', quantity: 200, unit: 'G' }]));

	const html = h.context.cookHomeView();
	assert.match(html, /3 người/);
	assert.match(html, /Chi phí tiêu thụ/);
	assert.match(html, /Chi phí mua thực tế/);
	assert.match(html, /Cần dùng: 450 G · Cần mua: 250 G/);

	// Error keeps existing recipe and surfaces alert; null cost stays "Chưa có dữ liệu"
	shouldFail = true;
	await click({ target: { closest: () => ({ dataset: { action: 'cook-single-recalc' } }) } });
	await new Promise(r => setTimeout(r, 0));
	const errHtml = h.context.cookHomeView();
	assert.match(errHtml, /Backend 503/);
	assert.match(errHtml, /Thịt bò/);

	h.context.state.selectedCookDish.result.costData = { consumption: { status: 'UNKNOWN', lower: null }, purchase: null };
	const nullHtml = h.context.cookHomeView();
	assert.match(nullHtml, /Chưa có dữ liệu/);

	// Verify shopping handoff to nearby grocery preserves dish & post-pantry toBuyQuantity
	await click({ target: { closest: () => ({ dataset: { action: 'cook-home-find-stores' } }) } });
	assert.equal(h.context.state.view, 'nearby');
	assert.equal(h.context.state.cookHomeShoppingHandoff.recipeId, 101);
	assert.equal(h.context.state.cookHomeShoppingHandoff.ingredients[0].toBuyQuantity, 250);
});

test('AC3 (IPQ-08): shopping checklist persists across rerenders and stays isolated by dish, account, and ingredient list', () => {
	const h = loadFrontendHarness();
	const change = h.listeners.get('change');
	h.context.state.view = 'cook-home';
	h.context.state.selectedCookDish = {
		recipeId: 101,
		foodId: 5,
		dishName: 'Phở bò',
		people: 1,
		result: {
			recipeId: 101,
			foodId: 5,
			nameVi: 'Phở bò',
			servings: 1,
			ingredients: [
				{ ingredientKey: 'beef', nameVi: 'Thịt bò', requiredQuantity: 150, unit: 'G' },
				{ ingredientKey: 'noodle', nameVi: 'Bánh phở', requiredQuantity: 200, unit: 'G' }
			],
			steps: []
		}
	};

	change({ target: { dataset: { cookCheckItem: 'beef' }, checked: true } });
	let html = h.context.cookHomeView();
	assert.match(html, /Đã chuẩn bị 1\/2/);
	assert.match(html, /data-cook-check-item="beef" checked/);

	// Switch to another dish -> 0/1
	h.context.state.selectedCookDish = {
		recipeId: 202,
		foodId: 6,
		dishName: 'Bún chả',
		people: 1,
		result: {
			recipeId: 202,
			foodId: 6,
			nameVi: 'Bún chả',
			servings: 1,
			ingredients: [{ ingredientKey: 'pork', nameVi: 'Thịt heo', requiredQuantity: 150, unit: 'G' }],
			steps: []
		}
	};
	assert.match(h.context.cookHomeView(), /Đã chuẩn bị 0\/1/);

	// Switch back to recipe 101 under different account -> 0/2
	h.context.state.user = { id: 99, email: 'u99@foodai.test', role: 'USER' };
	h.context.state.selectedCookDish = {
		recipeId: 101,
		foodId: 5,
		dishName: 'Phở bò',
		people: 1,
		result: {
			recipeId: 101,
			foodId: 5,
			nameVi: 'Phở bò',
			servings: 1,
			ingredients: [
				{ ingredientKey: 'beef', nameVi: 'Thịt bò', requiredQuantity: 150, unit: 'G' },
				{ ingredientKey: 'noodle', nameVi: 'Bánh phở', requiredQuantity: 200, unit: 'G' }
			],
			steps: []
		}
	};
	assert.match(h.context.cookHomeView(), /Đã chuẩn bị 0\/2/);

	// Switch back to user 10 -> restored 1/2
	h.context.state.user = { id: 10, email: 'u10@foodai.test', role: 'USER' };
	assert.match(h.context.cookHomeView(), /Đã chuẩn bị 1\/2/);
});

test('AC4: multi-meal planner UI removed while P0 Recommendation and Cook Home store handoff remain intact', () => {
	const h = loadFrontendHarness();
	vm.runInContext(`nextMealState.result = {
		status: 'PROFILE_INCOMPLETE_FALLBACK',
		dishes: [{
			foodId: 5,
			recipeId: 101,
			nameVi: 'Phở bò',
			costData: {
				region: 'DN_PILOT',
				consumption: { lower: 25000, upper: 35000, status: 'COMPLETE', verificationStatus: 'ESTIMATED' },
				purchase: { lower: 45000, upper: 60000, status: 'COMPLETE', verificationStatus: 'ESTIMATED' }
			},
			budgetAssessment: { status: 'ESTIMATED_WITHIN_BUDGET', reasonCodes: [] }
		}],
		discoveryDishes: []
	};`, h.context);
	const recHtml = h.context.recommendationsView();
	assert.doesNotMatch(recHtml, /Lập thực đơn nhiều bữa theo ngân sách/);
	assert.doesNotMatch(recHtml, /id="recommendation-form"/);
	assert.match(recHtml, /Vùng giá ước tính: DN_PILOT/);
	assert.match(recHtml, /Đang hiển thị gợi ý bữa ăn thông thường theo ngân sách/);

	const emptyCookHtml = h.context.cookHomeView();
	assert.doesNotMatch(emptyCookHtml, /id="cook-home-form"/);
	assert.match(emptyCookHtml, /Chưa chọn món để nấu/);
});

test('AC5: Eat Out hero shows clean query, exact vs similar distinction, Google Maps primary CTA, and no false restaurant claims', () => {
	const h = loadFrontendHarness();
	const eo = h.context.window.FoodAIEatOut;
	const similar = eo.normalizeDishSearchQuery('Canh chua cá lóc nấu kiểu miền Tây (ít đường) [ESTIMATED]');
	assert.equal(similar.matchType, 'similar');
	assert.equal(similar.queryDish, 'Canh chua cá lóc');

	const longExact = eo.normalizeDishSearchQuery('Cơm tấm sườn bì chả trứng', { items: [{ foodId: 12, nameVi: 'Cơm tấm sườn bì chả trứng' }] });
	assert.equal(longExact.matchType, 'exact');
	assert.equal(longExact.queryDish, 'Cơm tấm sườn bì chả trứng');

	const familyNoMarker = eo.normalizeDishSearchQuery('Cơm sáng trứng cút xào rau củ');
	assert.equal(familyNoMarker.matchType, 'similar');
	assert.equal(familyNoMarker.queryDish, 'trứng cút xào rau');

	const exact = eo.normalizeDishSearchQuery('Phở bò', { items: [{ foodId: 5, nameVi: 'Phở bò' }] });
	assert.equal(exact.matchType, 'exact');
	assert.equal(exact.queryDish, 'Phở bò');

	h.context.state.selectedEatOutDish = { foodId: 5, dishName: 'Canh chua cá lóc nấu kiểu miền Tây (ít đường)', searchName: 'Canh chua cá lóc nấu kiểu miền Tây (ít đường)' };
	const eatOutHtml = h.context.eatOutView();
	assert.match(eatOutHtml, /Tìm trên Google Maps/);
	assert.match(eatOutHtml, /Tìm quán có món tương tự/);
	assert.match(eatOutHtml, /chưa xác minh quán cụ thể có phục vụ món này/);
	assert.doesNotMatch(eatOutHtml, /Chỉ đường/);
	assert.doesNotMatch(eatOutHtml, /data-action="nearby"/);

	h.context.state.selectedEatOutDish = null;
	assert.match(h.context.eatOutView(), /Bạn chưa chọn món ăn ngoài/);
});

test('AC6 & AC7: Sidebar lists required items with RBAC, removes standalone nearby, and Khám phá shows honest coming soon', async () => {
	const h = loadFrontendHarness();
	const userShell = h.context.appShell('<div>content</div>');
	for (const label of ['Trang chủ', 'Quét món AI', 'Nhật ký ăn uống', 'Gợi ý &amp; Nấu ăn', 'Khám phá', 'Hồ sơ cá nhân']) {
		assert.match(userShell, new RegExp(label));
	}
	assert.doesNotMatch(userShell, /Quán ăn &amp; Mua sắm/);
	assert.doesNotMatch(userShell, /Quản trị hệ thống/);

	h.context.state.user.role = 'ADMIN';
	const adminShell = h.context.appShell('<div>content</div>');
	assert.match(adminShell, /Quản trị hệ thống/);

	const click = h.listeners.get('click');
	await click({ target: { closest: () => ({ dataset: { action: 'discovery' } }) } });
	assert.equal(h.context.state.view, 'discovery');
	assert.match(h.appEl.innerHTML, /Sắp ra mắt ở DISCOVERY-01/);
	assert.doesNotMatch(h.appEl.innerHTML, /data-action="discovery".*href="#"/);
});
