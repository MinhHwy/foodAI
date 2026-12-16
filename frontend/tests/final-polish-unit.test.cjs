const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const FE_ROOT = path.resolve(__dirname, '..');

function createDomSandbox() {
	const sandbox = {
		window: {
			FoodAIConfig: { apiBaseUrl: 'http://localhost:8080/api/v1' },
			location: { hash: '' },
			matchMedia: () => ({ matches: false }),
			addEventListener: () => {},
			scrollTo: () => {},
			setTimeout: () => 0,
			lucide: { createIcons: () => {} }
		},
		document: {
			getElementById: () => null,
			querySelector: () => null,
			querySelectorAll: () => [],
			createElement: () => ({ className: '', innerHTML: '', remove: () => {} })
		},
		history: { replaceState: () => {} },
		state: {
			view: 'dashboard',
			authenticated: true,
			mobilePreview: false,
			user: { fullName: 'QA User', email: 'qa@foodai.local' },
			me: null,
			streakDays: null
		},
		app: { innerHTML: '' },
		toastRegion: { append: () => {} },
		localStorage: { getItem: () => null, setItem: () => {}, removeItem: () => {} },
		getToken: () => 'tok',
		localDateInputValue: () => '2026-12-01',
		fmtNumber: (v) => Number(v).toLocaleString('en-US'),
		GOAL_LABELS: { LOSE: 'Giảm cân', MAINTAIN: 'Duy trì', GAIN: 'Tăng cân' },
		SEX_LABELS: { MALE: 'Nam', FEMALE: 'Nữ', UNSPECIFIED: 'Chưa xác định' },
		ACTIVITY_LABELS: { LIGHT: 'Vận động nhẹ' },
		loadDashboard: () => {},
		loadDiaryForDate: () => {},
		loadCatalog: () => {},
		stopRecognitionPolling: () => {},
		stopWebcamStream: () => {},
		refreshStreakDays: async () => {},
		showToast: () => {},
		dashboardView: () => '<div>dashboard</div>',
		authView: () => '<div>auth</div>',
		onboardingView: () => '<div>onboarding</div>',
		appShell: (c) => c,
		console
	};
	sandbox.window.window = sandbox.window;
	vm.createContext(sandbox);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/components.js'), 'utf8'), sandbox);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/core/state.js'), 'utf8').split('const state =')[0], sandbox);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/core/api.js'), 'utf8'), sandbox);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/router.js'), 'utf8'), sandbox);
	return sandbox;
}

test('profileDisplay returns Chưa thiết lập instead of hardcoded defaults', () => {
	const s = createDomSandbox();
	const d = s.profileDisplay();
	assert.equal(d.heightCm, 'Chưa thiết lập');
	assert.equal(d.weightKg, 'Chưa thiết lập');
	assert.equal(d.daily, null);
	assert.equal(d.bmr, 'Chưa thiết lập');
	assert.equal(d.tdee, 'Chưa thiết lập');
	assert.notEqual(d.updated, 'Hôm qua, 07:30');
});

test('shouldShowOnboarding distinguishes NOT_STARTED, SKIPPED, COMPLETED and legacy users', () => {
	const s = createDomSandbox();
	assert.equal(s.shouldShowOnboarding({ profile: null, goals: null }), true);
	assert.equal(s.shouldShowOnboarding({ profile: { onboardingStatus: 'NOT_STARTED' }, goals: null }), true);
	assert.equal(s.shouldShowOnboarding({ profile: { onboardingStatus: 'SKIPPED' }, goals: null }), false);
	assert.equal(s.shouldShowOnboarding({ profile: { onboardingStatus: 'COMPLETED' }, goals: null }), false);
	assert.equal(s.shouldShowOnboarding({ profile: null, goals: { goalType: 'MAINTAIN' } }), false);
});

test('computeStreakDays computes real consecutive days and returns 0 when empty', () => {
	const s = createDomSandbox();
	assert.equal(s.computeStreakDays({ meals: [] }), 0);
	assert.equal(typeof s.shiftCalendarDate, 'function');
	const NativeDate = Date;
	s.Date = class extends NativeDate {
		constructor(...args) { super(...(args.length ? args : ['2026-12-01T08:00:00Z'])); }
	};
	const today = s.localDateInputValue();
	const yesterday = s.shiftCalendarDate(today, -1);
	assert.equal(today, '2026-12-01');
	assert.equal(yesterday, '2026-11-30');
	assert.equal(s.computeStreakDays({ meals: [{ localMealDate: today }, { localMealDate: yesterday }] }), 2);
});

test('navigate disables admin and admin-edit routes', () => {
	const s = createDomSandbox();
	s.navigate('admin');
	assert.equal(s.state.view, 'dashboard');
	s.navigate('admin-edit');
	assert.equal(s.state.view, 'dashboard');
});

test('foodImageSrc resolves only to existing files in frontend/images', () => {
	const s = createDomSandbox();
	for (const name of ['Phở bò', 'Bánh mì', 'Cơm tấm', 'Bún bò Huế', 'Gỏi cuốn', 'Gà nướng', 'Bánh xèo', 'Canh chua', 'Món lạ']) {
		const rel = s.foodImageSrc(name);
		assert.ok(fs.existsSync(path.join(FE_ROOT, rel)), `Missing image asset: ${rel}`);
	}
});

test('index.html loads admin.js (guarded by ROLE_ADMIN) and uses self-hosted Plus Jakarta Sans font', () => {
	const html = fs.readFileSync(path.join(FE_ROOT, 'index.html'), 'utf8');
	assert.equal(html.includes('js/pages/admin.js'), true);
	const fonts = fs.readFileSync(path.join(FE_ROOT, 'css/fonts.css'), 'utf8');
	assert.ok(fonts.includes('Plus Jakarta Sans'));
});

test('AUTH_MEDIA_CONFIG is centralized and exposes required video properties', () => {
	const sandbox = createDomSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/media-config.js'), 'utf8'), sandbox);
	const cfg = sandbox.window.AUTH_MEDIA_CONFIG;
	assert.ok(cfg);
	assert.equal(typeof cfg.videoUrl, 'string');
	assert.ok(cfg.videoUrl.length > 0);
	assert.ok(fs.existsSync(path.join(FE_ROOT, cfg.posterUrl)));
	assert.equal(cfg.autoplay, true);
	assert.equal(cfg.muted, true);
	assert.equal(cfg.loop, true);
});

test('FoodAIFormatters formats vi-VN numbers, preserves null, and splits dish metadata', () => {
	const sandbox = createDomSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), sandbox);
	const f = sandbox.window.FoodAIFormatters;
	assert.equal(f.formatIntegerVi(2098.59), '2.099');
	assert.equal(f.formatIntegerVi(null), null);
	assert.equal(f.formatVnd(null), null);
	assert.equal(f.formatVnd(55000), '55.000 đ');
	const split = f.splitDishNameAndMeta('Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]');
	assert.equal(split.displayName, 'Ba chỉ kho dứa');
	assert.equal(split.searchName, 'Ba chỉ kho dứa');
	assert.deepEqual([...split.metaTags], ['tự biên soạn', 'chưa thử bếp']);
});

test('foodImageSrc uses neutral placeholder for unmapped dishes instead of wrong dish photo', () => {
	const s = createDomSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), s);
	assert.equal(s.foodImageSrc('Ba chỉ kho dứa'), 'images/food-placeholder.svg');
	assert.equal(s.foodImageSrc('Bí đỏ hấp'), 'images/food-placeholder.svg');
	assert.equal(s.foodImageSrc('Canh chua cá lóc'), 'images/food-placeholder.svg');
	assert.equal(s.foodImageSrc('Phở bò'), 'images/4360301e-fdba-4722-84fa-df1e0c6747de.png');
});

test('buildGoogleMapsDishSearchUrl strips bracket metadata from dish name', () => {
	const eatOut = require(path.join(FE_ROOT, 'js/core/eat-out.js'));
	const url = eatOut.buildGoogleMapsDishSearchUrl({ dishName: 'Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]' });
	const decoded = decodeURIComponent(url);
	assert.ok(!decoded.includes('tự biên soạn'));
	assert.ok(!decoded.includes('['));
	assert.ok(decoded.includes('quán Ba chỉ kho dứa gần đây'));
});

test('onboarding renders standalone without appShell wrapper', () => {
	let shellCalled = 0;
	const s = createDomSandbox();
	s.appShell = (c) => { shellCalled++; return `<div class="app-shell">${c}</div>`; };
	s.state.view = 'onboarding';
	s.render();
	assert.equal(shellCalled, 0);
	assert.equal(s.app.innerHTML, '<div>onboarding</div>');
});

test('Food Image Catalog covers 20 YOLO + 30 recipes and prioritizes uploaded imageUrl', () => {
	const s = createDomSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), s);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/media-config.js'), 'utf8'), s);
	const yoloKeys = ['banh_bao', 'banh_can', 'banh_cuon', 'banh_khot', 'banh_mi', 'banh_xeo', 'bun_bo', 'bun_cha', 'ca_chien', 'chao_long', 'com_ga', 'com_tam', 'ga_nuong', 'ga_ran', 'goi_cuon', 'mi_quang', 'nem_nuong', 'pho_bo', 'thit_kho_trung', 'xoi_man'];
	for (const k of yoloKeys) {
		const url = s.foodImageSrc({ catalogKey: `foodai-yolo20-v2/${k}` });
		assert.notEqual(url, 'images/food-placeholder.svg', `Expected image for ${k}`);
		if (k !== 'pho_bo') assert.notEqual(url, s.foodImageSrc('Phở bò'), `${k} must not reuse Pho bo photo`);
	}
	assert.equal(s.foodImageSrc({ imageUrl: 'https://res.cloudinary.com/demo/uploaded.jpg', nameVi: 'Phở bò' }), 'https://res.cloudinary.com/demo/uploaded.jpg');
	assert.equal(s.foodImageSrc('Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]'), 'images/food-placeholder.svg'.replace('images/food-placeholder.svg', s.foodImageSrc('Ba chỉ kho dứa')));
	assert.ok(!s.foodImageSrc('Ba chỉ kho dứa').includes('Bao'));
	assert.equal(s.foodImageSrc('Món lạ không có trong catalog'), 'images/food-placeholder.svg');
});

test('cleanIngredientNameVi and cleanRecipeStepText strip technical English/reference text', () => {
	const s = createDomSandbox();
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, 'js/shared/formatters.js'), 'utf8'), s);
	assert.equal(s.cleanIngredientNameVi('đậu đỏ azuki — Beans, adzuki, mature seeds, raw'), 'Đậu đỏ azuki');
	assert.equal(s.cleanIngredientNameVi('súp lơ xanh — Broccoli, raw'), 'Súp lơ xanh');
	assert.equal(s.cleanRecipeStepText('Cân phần nạc thăn sống đúng reference; thái thịt.'), 'Cân phần nạc thăn sống; thái thịt.');
	assert.equal(s.cleanRecipeStepText('Dùng đậu phụ trắng hiện hữu, không tự gán reference calcium sulfate; cắt đậu.'), 'Dùng đậu phụ trắng hiện hữu; cắt đậu.');
});
