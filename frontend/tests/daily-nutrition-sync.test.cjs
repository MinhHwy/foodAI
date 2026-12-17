'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const FE_ROOT = path.join(__dirname, '..');

function createSyncFrontendHarness({ fixedNowIso = '2026-12-16T18:55:00Z' } = {}) {
	let nowMs = Date.parse(fixedNowIso);
	const RealDate = Date;
	function FakeDate(...args) {
		if (!(this instanceof FakeDate)) return new RealDate(nowMs).toString();
		if (args.length === 0) return new RealDate(nowMs);
		return new RealDate(...args);
	}
	FakeDate.now = () => nowMs;
	FakeDate.parse = RealDate.parse.bind(RealDate);
	FakeDate.UTC = RealDate.UTC.bind(RealDate);
	FakeDate.prototype = RealDate.prototype;

	const storage = new Map([['foodai-token', 'jwt-user-a']]);
	const apiLog = [];
	const listeners = {};
	const domById = new Map();

	const appEl = {
		innerHTML: '',
		insertAdjacentHTML(_pos, html) { this.innerHTML += html; },
		addEventListener(type, fn) {
			listeners[type] = listeners[type] || [];
			listeners[type].push(fn);
		},
		querySelector() { return null; }
	};
	const noopInput = { addEventListener() {}, value: '', files: [], disabled: false, click() {} };

	let responder = async () => ({ status: 200, payload: {} });

	const ctx = {
		Date: FakeDate,
		Intl,
		URL,
		FormData: class {},
		AbortController,
		DOMException,
		Math,
		Number,
		String,
		Boolean,
		Array,
		Object,
		Map,
		Set,
		JSON,
		Promise,
		RegExp,
		Error,
		setTimeout,
		clearTimeout,
		requestAnimationFrame: (fn) => { fn(); return 1; },
		history: { replaceState() {} },
		navigator: { userAgent: 'Mozilla/5.0 Chrome/131.0' },
		localStorage: {
			getItem: (k) => (storage.has(k) ? storage.get(k) : null),
			setItem: (k, v) => storage.set(k, String(v)),
			removeItem: (k) => storage.delete(k)
		},
		app: appEl,
		fileInput: noopInput,
		cameraFileInput: noopInput,
		toastRegion: { appendChild() {}, append() {} },
		fetch: async (url, opts = {}) => {
			const body = opts.body ? JSON.parse(opts.body) : null;
			apiLog.push({ url, method: opts.method || 'GET', cache: opts.cache, body });
			const out = await responder(url, opts, body);
			return {
				ok: (out.status || 200) >= 200 && (out.status || 200) < 300,
				status: out.status || 200,
				headers: { get: () => null },
				json: async () => out.payload,
				text: async () => JSON.stringify(out.payload)
			};
		}
	};

	ctx.document = {
		body: { classList: { toggle() {} }, appendChild() {} },
		activeElement: null,
		addEventListener() {},
		getElementById: (id) => domById.get(id) || null,
		querySelector: (sel) => {
			if (sel === '#app') return appEl;
			if (sel === '#food-file' || sel === '#camera-file') return noopInput;
			if (sel === '#toast-region') return ctx.toastRegion;
			return null;
		},
		querySelectorAll: () => [],
		createElement: (tag) => ({
			tagName: tag.toUpperCase(),
			style: {},
			className: '',
			children: [],
			classList: { toggle() {}, add() {}, remove() {}, contains: () => false },
			setAttribute() {},
			appendChild(c) { this.children.push(c); return c; },
			append(...n) { this.children.push(...n); },
			addEventListener() {},
			remove() {}
		})
	};

	ctx.window = {
		FoodAIConfig: { apiBaseUrl: '', requestTimeoutMs: 5000 },
		localStorage: ctx.localStorage,
		location: { origin: 'http://localhost:8088', hash: '#dashboard' },
		addEventListener() {},
		setTimeout: () => 1,
		clearTimeout() {},
		scrollTo() {},
		matchMedia: () => ({ matches: true }),
		FoodAILocation: { clear() {}, subscribe() {}, getSnapshot: () => ({ status: 'idle', position: null, error: null }) },
		FoodAINearby: { clear() {}, subscribe() {}, setFilters: () => true, getSnapshot: () => ({ mode: 'restaurant' }) },
		FoodAINearbyMap: { destroy() {}, mount() {}, focus() {} }
	};
	ctx.location = ctx.window.location;

	vm.createContext(ctx);
	const scriptsInOrder = [
		'js/data/foods.js',
		'js/core/state.js',
		'js/core/storage.js',
		'js/core/api.js',
		'js/core/catalog.js',
		'js/core/recognition-flow.js',
		'js/core/meal-review.js',
		'js/core/unified-location-widget.js',
		'js/core/eat-out.js',
		'js/pages/eat-out.js',
		'js/shared/media-config.js',
		'js/shared/formatters.js',
		'js/shared/components.js',
		'js/shared/workspace-shell.js',
		'js/shared/dialogs.js',
		'js/pages/auth.js',
		'js/pages/dashboard.js',
		'js/pages/recognition.js',
		'js/pages/diary.js',
		'js/pages/recommendations.js',
		'js/pages/cook-home.js',
		'js/pages/profile.js',
		'js/pages/setup.js',
		'js/pages/nearby.js',
		'js/router.js',
		'js/events.js'
	];
	for (const rel of scriptsInOrder) {
		vm.runInContext(fs.readFileSync(path.join(FE_ROOT, rel), 'utf8'), ctx, { filename: rel });
	}
	vm.runInContext('initializeEvents();', ctx);

	async function clickAction(action, dataset = {}) {
		const target = {
			dataset: { action, ...dataset },
			disabled: false,
			classList: { contains: () => false, toggle() {}, remove() {}, add() {} },
			parentElement: { querySelectorAll: () => [] },
			closest(sel) { return sel === '[data-action]' ? target : null; }
		};
		const ev = { target, preventDefault() {}, isTrusted: true };
		for (const fn of listeners.click || []) await fn(ev);
		await new Promise((r) => setImmediate(r));
	}

	async function changeDateInput(targetProps) {
		const target = {
			...targetProps,
			closest(sel) {
				if (sel === '#diary-date-picker' && targetProps.id === 'diary-date-picker') return target;
				return null;
			}
		};
		for (const fn of listeners.change || []) fn({ target });
		await new Promise((r) => setImmediate(r));
	}

	return {
		ctx,
		appEl,
		apiLog,
		domById,
		storage,
		setNowIso: (iso) => { nowMs = Date.parse(iso); },
		setResponder: (fn) => { responder = fn; },
		evalInCtx: (code) => vm.runInContext(code, ctx),
		clickAction,
		changeDateInput
	};
}

function buildAuthoritativeDaily({
	effectiveDate = '2026-12-17',
	todayDate = '2026-12-17',
	targetKcal = 1788,
	consumedKcal = 989.09,
	remainingKcal = 798.91,
	exceededKcal = null,
	completeness = 'COMPLETE',
	budgetState = 'ON_TRACK',
	unverified = true,
	proteinConsumed = 57.2,
	carbsConsumed = 130.23,
	fatConsumed = 25.1
} = {}) {
	const isToday = effectiveDate === todayDate;
	return {
		effectiveDate,
		localDate: effectiveDate,
		todayDate,
		isToday,
		timezone: 'Asia/Ho_Chi_Minh',
		profileConfigured: true,
		goalConfigured: true,
		goalType: 'LOSE',
		calorieBudgetState: budgetState,
		diaryCompleteness: completeness,
		recordedMealCount: completeness === 'EMPTY' ? 0 : 2,
		recordedItemCount: completeness === 'EMPTY' ? 0 : 2,
		calculatedItemCount: completeness === 'UNKNOWN' || completeness === 'EMPTY' ? 0 : 2,
		unknownNutritionItemCount: completeness === 'UNKNOWN' ? 1 : (completeness === 'PARTIAL' ? 1 : 0),
		containsUnverifiedData: unverified,
		targetDailyCaloriesKcal: targetKcal,
		consumedCaloriesKcal: consumedKcal,
		remainingCaloriesKcal: remainingKcal,
		netRemainingCaloriesKcal: remainingKcal != null && exceededKcal == null ? remainingKcal : (exceededKcal != null ? -exceededKcal : null),
		exceededCaloriesKcal: exceededKcal,
		targetMacrosG: { protein: 134.1, carbs: 201.15, fat: 49.67 },
		consumedMacrosG: { protein: proteinConsumed, carbs: carbsConsumed, fat: fatConsumed },
		remainingMacrosG: {
			protein: proteinConsumed != null ? Math.max(0, Math.round((134.1 - proteinConsumed) * 100) / 100) : null,
			carbs: carbsConsumed != null ? Math.max(0, Math.round((201.15 - carbsConsumed) * 100) / 100) : null,
			fat: fatConsumed != null ? Math.max(0, Math.round((49.67 - fatConsumed) * 100) / 100) : null
		},
		exceededMacrosG: { protein: null, carbs: null, fat: null },
		guidanceMessageVi: budgetState === 'TARGET_EXCEEDED'
			? `Bạn đã vượt ${exceededKcal} kcal so với mục tiêu ngày. Không nên bỏ bữa; hãy ưu tiên món nhẹ, khẩu phần nhỏ.`
			: (isToday
				? 'Ngân sách năng lượng hôm nay được đồng bộ trực tiếp từ Nhật ký bữa ăn.'
				: `Đang tính gợi ý theo nhật ký ngày ${effectiveDate.split('-').reverse().join('/')} (không phải hôm nay).`)
	};
}

test('Acceptance #1 & #2: Same-date 989.09 kcal consumed + 1788 kcal target renders exact 798,91 kcal remaining across all 5 modules', async () => {
	const h = createSyncFrontendHarness({ fixedNowIso: '2026-12-16T18:55:00Z' }); // 2026-12-17 01:55 +07:00
	const daily = buildAuthoritativeDaily();

	h.setResponder(async (url) => {
		if (url === '/api/v1/me') {
			return {
				payload: {
					user: { id: 1, fullName: 'Nguyễn Minh Quân', email: 'qa.user1@foodai.test', role: 'USER' },
					profile: { ageYears: 21, ageGroup: 'ADULT', biologicalSex: 'MALE', heightCm: 176, currentWeightKg: 66.4, activityLevel: 'LIGHT', onboardingStatus: 'COMPLETED' },
					goals: { goalType: 'LOSE', dailyCaloriesKcal: 1788, proteinTargetG: 134.1, carbsTargetG: 201.15, fatTargetG: 49.67, effectiveFrom: '2026-12-01' },
					settings: { timezoneName: 'Asia/Ho_Chi_Minh' }
				}
			};
		}
		if (url.startsWith('/api/v1/diary/daily?date=2026-12-17')) {
			return {
				payload: {
					data: {
						meals: [
							{
								id: 1, mealType: 'BREAKFAST', localMealDate: '2026-12-17',
								nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 565.5, proteinG: 38.22, carbsG: 72.15, fatG: 12.48 }, missingItemCount: 0 },
								items: [{ id: 11, foodName: 'Gỏi cuốn tôm', consumedGrams: 390, unverified: true, nutrition: { caloriesKcal: 565.5, proteinG: 38.22, carbsG: 72.15, fatG: 12.48 } }]
							},
							{
								id: 2, mealType: 'LUNCH', localMealDate: '2026-12-17',
								nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 423.59, proteinG: 18.98, carbsG: 58.08, fatG: 12.62 }, missingItemCount: 0 },
								items: [{ id: 12, foodName: 'Bánh mì thịt', consumedGrams: 165, unverified: true, nutrition: { caloriesKcal: 423.59, proteinG: 18.98, carbsG: 58.08, fatG: 12.62 } }]
							}
						],
						nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 989.09, proteinG: 57.2, carbsG: 130.23, fatG: 25.1 }, missingItemCount: 0 },
						dailyNutrition: daily
					}
				}
			};
		}
		if (url.startsWith('/api/v1/diary/history')) return { payload: { data: { meals: [] } } };
		if (url.startsWith('/api/v1/foods')) return { payload: { data: { items: [], page: 0, totalPages: 1 } } };
		if (url === '/api/v1/recommendations/next-meal') {
			return {
				payload: {
					mealType: 'DINNER',
					status: 'OK',
					context: {
						...daily,
						consumedTodayCaloriesKcal: daily.consumedCaloriesKcal,
						targetMealCaloriesKcal: 480
					},
					dishes: []
				}
			};
		}
		if (url.startsWith('/api/v1/recommendations/cook-home/catalog')) {
			return {
				payload: {
					priceRegionDefault: 'DN_PILOT',
					dailyNutrition: daily,
					recipes: [{ recipeId: 1, title: 'Cải mèo luộc', servings: 2, ingredientCount: 2, stepCount: 3, pricedIngredientCount: 1, notKitchenTested: false }]
				}
			};
		}
		if (url === '/api/v1/recommendations/eat-out') {
			return {
				payload: {
					contractVersion: 'EAT_OUT_HITL_V1',
					mealType: 'DINNER',
					mealTypeLabelVi: 'Bữa tối',
					status: 'OK',
					context: {
						...daily,
						consumedTodayCaloriesKcal: daily.consumedCaloriesKcal,
						targetMealCaloriesKcal: 480
					},
					recommendations: []
				}
			};
		}
		return { payload: {} };
	});

	await h.evalInCtx('fetchMe()');
	assert.equal(h.evalInCtx('localDateInputValue()'), '2026-12-17', 'Vietnam local date at 18:55Z must be 2026-12-17');
	assert.ok(h.apiLog.every((c) => c.cache === 'no-store'), 'All API fetches must enforce cache: no-store');

	// 1. Home Dashboard
	h.evalInCtx('navigate("dashboard")');
	await new Promise((r) => setTimeout(r, 15));
	const dashHtml = h.appEl.innerHTML;
	assert.match(dashHtml, /989,09 \/ 1\.788 kcal/);
	assert.match(dashHtml, /798,91 kcal/);
	assert.match(dashHtml, /57,2 \/ 134,1 g/);

	// 2. Food Diary
	h.evalInCtx('navigate("diary")');
	await new Promise((r) => setTimeout(r, 15));
	const diaryHtml = h.appEl.innerHTML;
	assert.match(diaryHtml, /989,09 \/ 1\.788 kcal/);
	assert.match(diaryHtml, /798,91 kcal/);
	assert.match(diaryHtml, /565,5 kcal/);
	assert.match(diaryHtml, /423,59 kcal/);

	// 3. Meal Recommendations
	h.evalInCtx('navigate("recommendations")');
	await new Promise((r) => setTimeout(r, 15));
	const recHtml = h.appEl.innerHTML;
	assert.match(recHtml, /Hôm nay \(17\/12\/2026\)/);
	assert.match(recHtml, /1\.788 kcal/);
	assert.match(recHtml, /Đã nạp hôm nay: 989,09 kcal/);
	assert.match(recHtml, /Còn lại: 798,91 kcal/);

	// 4. Home Cooking
	h.evalInCtx('navigate("cook-home")');
	await new Promise((r) => setTimeout(r, 15));
	const cookHtml = h.appEl.innerHTML;
	assert.match(cookHtml, /Hôm nay \(17\/12\/2026\)/);
	assert.match(cookHtml, /1\.788 kcal/);
	assert.match(cookHtml, /989,09 kcal/);
	assert.match(cookHtml, /798,91 kcal/);

	// 5. Personalized Eat-Out
	h.evalInCtx('navigate("eat-out")');
	await new Promise((r) => setTimeout(r, 15));
	const eoHtml = h.appEl.innerHTML;
	assert.match(eoHtml, /17\/12\/2026/);
	assert.match(eoHtml, /1\.788 kcal/);
	assert.match(eoHtml, /989,09 kcal/);
	assert.match(eoHtml, /798,91 kcal/);
});

test('Acceptance #8 & Save Dialog Guard: Non-today diary date shows explicit cross-date banner, never claims today intake, and syncs on explicit date switch', async () => {
	const h = createSyncFrontendHarness({ fixedNowIso: '2026-12-16T18:55:00Z' }); // today = 2026-12-17
	const todayEmpty = buildAuthoritativeDaily({
		effectiveDate: '2026-12-17', todayDate: '2026-12-17',
		consumedKcal: 0, remainingKcal: 1788, completeness: 'EMPTY', unverified: false,
		proteinConsumed: 0, carbsConsumed: 0, fatConsumed: 0
	});
	const dec19Populated = buildAuthoritativeDaily({
		effectiveDate: '2026-12-19', todayDate: '2026-12-17',
		consumedKcal: 989.09, remainingKcal: 798.91, completeness: 'COMPLETE'
	});

	h.setResponder(async (url, _opts, body) => {
		if (url === '/api/v1/me') {
			return {
				payload: {
					user: { id: 1, fullName: 'Minh Quân', email: 'qa.user1@foodai.test', role: 'USER' },
					profile: { ageYears: 21, ageGroup: 'ADULT', onboardingStatus: 'COMPLETED' },
					goals: { goalType: 'LOSE', dailyCaloriesKcal: 1788, proteinTargetG: 134.1, carbsTargetG: 201.15, fatTargetG: 49.67 },
					settings: { timezoneName: 'Asia/Ho_Chi_Minh' }
				}
			};
		}
		if (url.includes('date=2026-12-19') || body?.date === '2026-12-19') {
			if (url.startsWith('/api/v1/diary/daily')) {
				return {
					payload: {
						data: {
							meals: [{ id: 1, mealType: 'LUNCH', localMealDate: '2026-12-19', nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 989.09 } }, items: [{ id: 11, foodName: 'Gỏi cuốn tôm', nutrition: { caloriesKcal: 989.09 } }] }],
							nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 989.09, proteinG: 57.2, carbsG: 130.23, fatG: 25.1 }, missingItemCount: 0 },
							dailyNutrition: dec19Populated
						}
					}
				};
			}
			return {
				payload: {
					mealType: 'LUNCH',
					mealTypeLabelVi: 'Bữa trưa',
					status: 'OK',
					context: { ...dec19Populated, consumedTodayCaloriesKcal: 989.09, targetMealCaloriesKcal: 530 },
					dailyNutrition: dec19Populated,
					dishes: [],
					recommendations: [],
					recipes: []
				}
			};
		}
		return {
			payload: {
				data: { meals: [], nutritionSummary: { status: 'EMPTY', total: { caloriesKcal: 0, proteinG: 0, carbsG: 0, fatG: 0 }, missingItemCount: 0 }, dailyNutrition: todayEmpty },
				mealType: 'LUNCH',
				status: 'OK',
				context: { ...todayEmpty, consumedTodayCaloriesKcal: 0, targetMealCaloriesKcal: 625 },
				dailyNutrition: todayEmpty,
				dishes: [],
				recommendations: [],
				recipes: []
			}
		};
	});

	await h.evalInCtx('fetchMe()');
	// Browse Diary to 2026-12-19
	h.evalInCtx('navigate("diary")');
	await h.evalInCtx('loadDiaryForDate("2026-12-19")');
	assert.match(h.appEl.innerHTML, /19\/12\/2026/);
	assert.match(h.appEl.innerHTML, /không phải hôm nay · 17\/12\/2026/);

	// Navigate to Meal Recommendations -> defaults to TODAY (17/12/2026) and warns that Diary is on 19/12/2026!
	h.evalInCtx('navigate("recommendations")');
	await new Promise((r) => setTimeout(r, 15));
	const recTodayHtml = h.appEl.innerHTML;
	assert.match(recTodayHtml, /Hôm nay \(17\/12\/2026\)/);
	assert.match(recTodayHtml, /Đã nạp hôm nay: 0 kcal · Còn lại: 1\.788 kcal/);
	assert.match(recTodayHtml, /Nhật ký bữa ăn đang chọn ngày <strong>19\/12\/2026<\/strong>/);

	// Click "Xem gợi ý theo ngày 19/12/2026" -> switches effective recommendation date to 2026-12-19 (NOT called "hôm nay"!)
	await h.clickAction('rec-use-diary-date', { targetDate: '2026-12-19' });
	await new Promise((r) => setTimeout(r, 15));
	const rec19Html = h.appEl.innerHTML;
	assert.match(rec19Html, /19\/12\/2026 \(ngày đã chọn\)/);
	assert.match(rec19Html, /Đã nạp ngày 19\/12\/2026: 989,09 kcal · Còn lại: 798,91 kcal/);
	assert.doesNotMatch(rec19Html, /Đã nạp hôm nay: 989,09 kcal/, 'Must never mislabel 19/12/2026 meals as today intake');

	// General AI Scan from sidebar resets saveDialogDefaultDate to TODAY (2026-12-17) instead of inheriting 2026-12-19!
	await h.clickAction('recognition-upload');
	const generalSaveHtml = h.evalInCtx('saveDialog()');
	assert.match(generalSaveHtml, /id="save-diary-date" type="date" value="2026-12-17"/);

	// Whereas clicking "Thêm món" directly from Diary on 2026-12-19 keeps 2026-12-19 AND displays non-today warning!
	await h.clickAction('diary-add-meal', { mealName: 'Bữa tối' });
	const diarySaveHtml = h.evalInCtx('saveDialog()');
	assert.match(diarySaveHtml, /id="save-diary-date" type="date" value="2026-12-19"/);
	assert.match(diarySaveHtml, /Bạn đang lưu bữa ăn vào ngày <strong>19\/12\/2026<\/strong>/);
});

test('Acceptance #5 & #7: PENDING (UNKNOWN) nutrition never renders 0 kcal, and TARGET_EXCEEDED renders supportive non-skipping guidance', async () => {
	const h = createSyncFrontendHarness({ fixedNowIso: '2026-12-16T18:55:00Z' });
	let currentDaily = buildAuthoritativeDaily({
		consumedKcal: null,
		remainingKcal: null,
		completeness: 'UNKNOWN',
		budgetState: 'ON_TRACK',
		proteinConsumed: null,
		carbsConsumed: null,
		fatConsumed: null
	});

	h.setResponder(async (url) => {
		if (url === '/api/v1/me') {
			return {
				payload: {
					user: { id: 1, fullName: 'Minh Quân', email: 'qa.user1@foodai.test', role: 'USER' },
					profile: { ageYears: 21, ageGroup: 'ADULT', onboardingStatus: 'COMPLETED' },
					goals: { goalType: 'LOSE', dailyCaloriesKcal: 1788, proteinTargetG: 134.1, carbsTargetG: 201.15, fatTargetG: 49.67 },
					settings: { timezoneName: 'Asia/Ho_Chi_Minh' }
				}
			};
		}
		return {
			payload: {
				data: {
					meals: [{ id: 1, mealType: 'BREAKFAST', localMealDate: '2026-12-17', nutritionSummary: { status: 'UNKNOWN', total: null, missingItemCount: 1 }, items: [{ id: 1, foodName: 'Món tự nhập PENDING', nutrition: null }] }],
					nutritionSummary: { status: 'UNKNOWN', total: null, missingItemCount: 1 },
					dailyNutrition: currentDaily
				},
				mealType: 'LUNCH',
				mealTypeLabelVi: 'Bữa trưa',
				status: 'OK',
				context: { ...currentDaily, consumedTodayCaloriesKcal: currentDaily.consumedCaloriesKcal, targetMealCaloriesKcal: 500 },
				dailyNutrition: currentDaily,
				dishes: [],
				recommendations: [],
				recipes: [{ recipeId: 1, title: 'Cải mèo luộc', servings: 2, ingredientCount: 2, stepCount: 3, pricedIngredientCount: 1 }]
			}
		};
	});

	await h.evalInCtx('fetchMe()');
	for (const view of ['dashboard', 'diary', 'recommendations', 'cook-home', 'eat-out']) {
		h.evalInCtx(`navigate("${view}")`);
		await new Promise((r) => setTimeout(r, 15));
		assert.doesNotMatch(h.appEl.innerHTML, /(?:^|\s)0 kcal/, `View ${view} must never convert PENDING/UNKNOWN calories to 0 kcal`);
		assert.match(h.appEl.innerHTML, /Chưa rõ|PENDING/, `View ${view} must preserve incomplete/PENDING indicator`);
	}

	// Switch to TARGET_EXCEEDED (2150.45 kcal consumed vs 1788 kcal target -> exceeded 362.45 kcal)
	currentDaily = buildAuthoritativeDaily({
		consumedKcal: 2150.45,
		remainingKcal: 0,
		exceededKcal: 362.45,
		completeness: 'COMPLETE',
		budgetState: 'TARGET_EXCEEDED'
	});
	h.evalInCtx('invalidateAllNutritionContexts()');

	for (const view of ['recommendations', 'cook-home', 'eat-out']) {
		h.evalInCtx(`navigate("${view}")`);
		await new Promise((r) => setTimeout(r, 15));
		assert.match(h.appEl.innerHTML, /362,45 kcal/, `View ${view} must show exact 362,45 kcal exceeded`);
		assert.match(h.appEl.innerHTML, /Không nên bỏ bữa/i, `View ${view} must show supportive non-skipping guidance`);
	}
});

test('ISS-01 & ISS-02 Regression: Exact 1787.50 - 989.09 = 798.41 kcal matches across Step 3 Goal Preview, Profile, Dashboard, Diary, Recommendations, and Chatbox contextDate', async () => {
	const h = createSyncFrontendHarness({ fixedNowIso: '2026-12-16T18:55:00Z' });
	const daily17875 = buildAuthoritativeDaily({
		effectiveDate: '2026-12-19',
		todayDate: '2026-12-17',
		targetKcal: 1787.5,
		consumedKcal: 989.09,
		remainingKcal: 798.41,
		completeness: 'COMPLETE'
	});
	daily17875.targetMacrosG = { protein: 134.06, carbs: 201.09, fat: 49.65 };

	h.setResponder(async (url) => {
		if (url === '/api/v1/me') {
			return {
				payload: {
					user: { id: 101, fullName: 'QA Exact User', email: 'qa.exact@foodai.test', role: 'USER' },
					profile: { ageYears: 21, ageGroup: 'ADULT', biologicalSex: 'MALE', heightCm: 177, currentWeightKg: 90, activityLevel: 'SEDENTARY', onboardingStatus: 'COMPLETED' },
					goals: {
						goalType: 'LOSE',
						dailyCaloriesKcal: 1787.5,
						estimatedBmrKcal: 1906.25,
						estimatedTdeeKcal: 2287.5,
						proteinTargetG: 134.06,
						carbsTargetG: 201.09,
						fatTargetG: 49.65,
						effectiveFrom: '2026-12-17'
					},
					settings: { timezoneName: 'Asia/Ho_Chi_Minh' }
				}
			};
		}
		if (url.startsWith('/api/v1/diary/daily')) {
			return {
				payload: {
					data: {
						meals: [],
						nutritionSummary: { status: 'COMPLETE', total: { caloriesKcal: 989.09, proteinG: 57.2, carbsG: 130.23, fatG: 25.1 }, missingItemCount: 0 },
						dailyNutrition: daily17875
					}
				}
			};
		}
		return {
			payload: {
				mealType: 'LUNCH',
				mealTypeLabelVi: 'Bữa trưa',
				status: 'OK',
				context: { ...daily17875, consumedTodayCaloriesKcal: 989.09, targetMealCaloriesKcal: 530 },
				dailyNutrition: daily17875,
				dishes: [],
				recommendations: [],
				recipes: []
			}
		};
	});

	await h.evalInCtx('fetchMe()');

	// Step 3 Goal Preview must display exact 1.787,5 kcal, 1.906,25 BMR, 2.287,5 TDEE, 134,06 / 201,09 / 49,65 g (never rounded 1.788)
	h.evalInCtx(`state.setupGoalPreview = {
		goalType: 'LOSE',
		dailyCaloriesKcal: 1787.5,
		estimatedBmrKcal: 1906.25,
		estimatedTdeeKcal: 2287.5,
		proteinTargetG: 134.06,
		carbsTargetG: 201.09,
		fatTargetG: 49.65,
		proteinSharePct: 30,
		carbsSharePct: 45,
		fatSharePct: 25
	};`);
	const setupHtml = h.evalInCtx('setupView("setup-calories")');
	assert.match(setupHtml, /1\.787,5/);
	assert.match(setupHtml, /1\.906,25 kcal/);
	assert.match(setupHtml, /2\.287,5 kcal/);
	assert.match(setupHtml, /134,06 g/);
	assert.match(setupHtml, /201,09 g/);
	assert.match(setupHtml, /49,65 g/);
	assert.doesNotMatch(setupHtml, /1\.788/);

	// Profile view matches identical figures
	const profileHtml = h.evalInCtx('profileView(false)');
	assert.match(profileHtml, /1\.787,5 kcal \/ ngày/);
	assert.match(profileHtml, /1\.906,25 kcal/);
	assert.match(profileHtml, /2\.287,5 kcal/);

	// Diary & Recommendations on 2026-12-19 show exact 798,41 kcal remaining
	h.evalInCtx('navigate("diary")');
	await h.evalInCtx('loadDiaryForDate("2026-12-19")');
	assert.match(h.appEl.innerHTML, /989,09 \/ 1\.787,5 kcal/);
	assert.match(h.appEl.innerHTML, /798,41 kcal/);

	await h.clickAction('rec-use-diary-date', { targetDate: '2026-12-19' });
	h.evalInCtx('navigate("recommendations")');
	await new Promise((r) => setTimeout(r, 15));
	assert.match(h.appEl.innerHTML, /1\.787,5 kcal/);
	assert.match(h.appEl.innerHTML, /798,41 kcal/);

	// Chatbox script contains active screen contextDate resolution
	const chatboxSrc = fs.readFileSync(path.join(FE_ROOT, 'js/chatbox.js'), 'utf8');
	assert.match(chatboxSrc, /resolveActiveContextDate/);
	assert.match(chatboxSrc, /payloadObj\.contextDate = contextDate/);
});
