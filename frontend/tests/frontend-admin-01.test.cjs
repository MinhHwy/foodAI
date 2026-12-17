const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const FE_ROOT = path.resolve(__dirname, '..');

function makeSandbox(extra = {}) {
	const sandbox = {
		window: {
			FoodAIConfig: { apiBaseUrl: 'http://localhost:8080/api/v1' },
			location: { href: 'http://127.0.0.1:5500/', hash: '' },
			matchMedia: () => ({ matches: false }),
			addEventListener: () => {},
			scrollTo: () => {},
			setTimeout: () => 0,
			clearTimeout: () => {},
			lucide: { createIcons: () => {} }
		},
		document: {
			getElementById: () => null,
			querySelector: () => null,
			querySelectorAll: () => [],
			addEventListener: () => {},
			createElement: () => ({ className: '', innerHTML: '', remove: () => {} })
		},
		history: { replaceState: () => {} },
		state: {
			view: 'dashboard',
			authenticated: true,
			mobilePreview: false,
			user: { fullName: 'QA User', email: 'qa@foodai.local', role: 'USER' },
			me: null,
			diaryDate: '2026-12-01',
			diaryMeals: [],
			streakDays: 0
		},
		app: { innerHTML: '' },
		toastRegion: { append: () => {} },
		localStorage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
		getToken: () => 'tok',
		localDateInputValue: () => '2026-12-01',
		fmtNumber: (v) => Number(v).toLocaleString('vi-VN'),
		GOAL_LABELS: { LOSE: 'Giảm cân', MAINTAIN: 'Duy trì', GAIN: 'Tăng cân' },
		loadDashboard: () => {},
		loadDiaryForDate: () => {},
		loadCatalog: () => {},
		stopRecognitionPolling: () => {},
		stopWebcamStream: () => {},
		refreshStreakDays: async () => {},
		showToast: () => {},
		dashboardView: () => '<div>dashboard</div>',
		authView: () => '<div>auth</div>',
		appShell: (c) => c,
		console,
		URL,
		TextDecoder,
		TextEncoder,
		...extra
	};
	sandbox.window.window = sandbox.window;
	vm.createContext(sandbox);
	return sandbox;
}

test('AC1: local-stores.v1.json covers WinMart, Bach Hoa Xanh, markets in Thanh Khe and Hai Chau', () => {
	const catalog = JSON.parse(fs.readFileSync(path.join(FE_ROOT, 'data/local-stores.v1.json'), 'utf8'));
	const s = makeSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/core/local-stores.js'), 'utf8'), s);
	const thanhKhe = s.window.FoodAILocalStores.search(catalog, { latitude: 16.067, longitude: 108.190, radiusMeters: 3000, category: 'all', mode: 'grocery' });
	const haiChau = s.window.FoodAILocalStores.search(catalog, { latitude: 16.067, longitude: 108.215, radiusMeters: 3000, category: 'all', mode: 'grocery' });
	assert.ok(thanhKhe.places.length >= 3, 'Thanh Khe must have >= 3 stores within 3km');
	assert.ok(haiChau.places.length >= 5, 'Hai Chau must have >= 5 stores within 3km');
	assert.ok(catalog.stores.some((st) => st.chainId === 'winmart'), 'Must include WinMart');
	assert.ok(catalog.stores.some((st) => st.chainId === 'bach-hoa-xanh'), 'Must include Bach Hoa Xanh');
});

test('AC2: Food Image Catalog removes mismatched baozi/custard/canned-soup photos', () => {
	const s = makeSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/media-config.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/components.js'), 'utf8'), s);
	assert.ok(!s.foodImageSrc('Ba chỉ kho dứa').includes('Bao'), 'Ba chi kho dua must not use Bao photo');
	assert.equal(s.foodImageSrc('Bí đỏ hấp'), 'images/food-placeholder.svg');
	assert.equal(s.foodImageSrc('Canh bắp cải cà rốt nấm bào ngư'), 'images/food-placeholder.svg');
});

test('AC3/AC4: Recommendation separates qualified dishes from discovery and Cook Home preserves null preparationMinutes', () => {
	const s = makeSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/components.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/pages/recommendations.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/pages/cook-home.js'), 'utf8'), s);
	vm.runInContext(`nextMealState.result = ${JSON.stringify({
		mealType: 'LUNCH',
		dishes: [{ recipeId: 1, nameVi: 'Cơm gà', cookHomeAvailable: true, nutritionPerServing: { caloriesKcal: 500 }, estimatedCookCostVnd: { lower: 35000, upper: 40000 }, budgetAssessment: { status: 'QUALIFIED' } }],
		discoveryDishes: [{ recipeId: 2, nameVi: 'Bí đỏ hấp', cookHomeAvailable: true, nutritionPerServing: null, budgetAssessment: { status: 'UNKNOWN' } }]
	})};`, s);
	const html = s.nextMealSectionHtml();
	assert.ok(html.includes('Đạt ngân sách'));
	assert.ok(html.includes('Khám phá thêm'));
	s.state.selectedCookDish = {
		recipeId: 2, dishName: 'Bí đỏ hấp', loading: false,
		result: { recipeId: 2, nameVi: 'Bí đỏ hấp', servings: 2, preparationMinutes: null, ingredients: [], steps: [] }
	};
	const cookHtml = s.cookHomeView();
	assert.ok(cookHtml.includes('Chưa ghi thời gian'), 'Missing preparationMinutes must never become 0');
});

test('AC6: Admin route blocks regular USER and renders KPI + SVG line & bar charts for ADMIN', () => {
	const s = makeSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/components.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/pages/admin.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/router.js'), 'utf8'), s);
	s.navigate('admin');
	assert.equal(s.state.view, 'dashboard', 'Regular USER must be redirected from #admin');

	s.state.user.role = 'ADMIN';
	s.loadAdminSection = () => {};
	s.window.FoodAIAdminState.summary = {
		counts: { users: 12, recognitions: 45, recognitionSuccess: 40, recognitionFailure: 5, foods: 50, recipes: 30, ingredients: 50 },
		nutritionCoverage: { eligible: 20, total: 50, missing: 30 },
		priceCoverage: { eligible: 50, total: 50, missing: 0, region: 'Da Nang' }
	};
	s.window.FoodAIAdminState.trends = { points: [{ date: '2026-11-30', usersCreated: 2, recognitions: 10, success: 8, failure: 2, pending: 0 }] };
	s.navigate('admin');
	assert.equal(s.state.view, 'admin');
	assert.ok(s.app.innerHTML.includes('admin-svg-chart'), 'Admin Dashboard must render SVG line and bar charts');
	assert.ok(s.app.innerHTML.includes('20 / 50'), 'Admin Dashboard must display real coverage KPI');
});
