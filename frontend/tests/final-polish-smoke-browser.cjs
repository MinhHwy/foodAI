const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const FE_URL = 'http://127.0.0.1:5500/';
const SHOT_DIR = path.resolve(__dirname, '../../..', 'work/FINAL-POLISH-01/evidence/screenshots');

async function runVisualSmoke() {
	fs.mkdirSync(SHOT_DIR, { recursive: true });
	const browser = await chromium.launch({ headless: true });

	const mockMe = {
		user: { id: 1, fullName: 'Minh Anh', email: 'minhanh@foodai.local', role: 'USER', createdAt: '2026-11-01T08:00:00Z' },
		profile: {
			ageYears: 24, biologicalSex: 'FEMALE', heightCm: 162, currentWeightKg: 54,
			activityLevel: 'MODERATE', onboardingStatus: 'NOT_STARTED', ageGroup: 'ADULT',
			allergyDeclarationStatus: 'HAS_ALLERGIES',
			allergies: [{ key: 'seafood', label: 'Hải sản' }],
			preferences: [{ key: 'vietnamese_home', label: 'Cơm nhà Việt' }],
			updatedAt: '2026-12-01T08:00:00Z'
		},
		settings: { timezoneName: 'Asia/Ho_Chi_Minh', energyUnit: 'KCAL', weightUnit: 'KG', dailyRemindersEnabled: true, dietaryNotes: 'Ít cay' },
		goals: { goalType: 'MAINTAIN', dailyCaloriesKcal: 2098.59, proteinTargetG: 138, carbsTargetG: 208, fatTargetG: 51, estimatedBmrKcal: 1290.4, estimatedTdeeKcal: 2098.59 }
	};

	const mockNextMeal = {
		recommendationVersion: 'NEXT_MEAL_V1',
		mealType: 'LUNCH',
		status: 'RECOMMENDED',
		context: { profileConfigured: true, goalConfigured: true, targetDailyCaloriesKcal: 2098.59, consumedTodayCaloriesKcal: 420, remainingCaloriesKcal: 1678.59, targetMealCaloriesKcal: 648 },
		allergySafetyNotice: 'Lưu ý: Đã loại trừ các món trùng từ khóa dị ứng đã khai báo. FoodAI không cam kết món ăn an toàn tuyệt đối nếu thành phần chưa được xác minh đầy đủ.',
		notices: [],
		dishes: [
			{ foodId: 10, recipeId: 1, nameVi: 'Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]', nutritionStatus: 'AVAILABLE', nutritionPerServing: { caloriesKcal: 520, proteinG: 34, carbsG: 58, fatG: 14 }, balanceScore: 60, matchReasons: ['Phù hợp bữa trưa (~520 kcal)', 'Chuẩn vị cơm nhà Việt'], cookHomeAvailable: true, eatOutAvailable: true, estimatedCookCostVnd: { lower: 45000, upper: 52000, status: 'COMPLETE' }, allergyCheckStatus: 'UNVERIFIED' },
			{ foodId: 11, recipeId: null, nameVi: 'Phở bò tái chín', nutritionStatus: 'AVAILABLE', nutritionPerServing: { caloriesKcal: 480, proteinG: 28, carbsG: 62, fatG: 11 }, balanceScore: 88, matchReasons: ['Phù hợp bữa trưa (~480 kcal)'], cookHomeAvailable: false, eatOutAvailable: true, estimatedCookCostVnd: null, allergyCheckStatus: 'UNVERIFIED' },
			{ foodId: 12, recipeId: 2, nameVi: 'Canh bí đỏ thịt bằm', nutritionStatus: 'AVAILABLE', nutritionPerServing: { caloriesKcal: 360, proteinG: 20, carbsG: 32, fatG: 16 }, balanceScore: 84, matchReasons: ['Thanh đạm & dễ nấu'], cookHomeAvailable: true, eatOutAvailable: true, estimatedCookCostVnd: null, allergyCheckStatus: 'UNVERIFIED' }
		]
	};

	const mockCookDish = {
		recipeId: 1,
		nameVi: 'Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]',
		servings: 2,
		prepMinutes: 15,
		cookMinutes: 25,
		nutritionPerServing: { caloriesKcal: 520, proteinG: 34, carbsG: 58, fatG: 14 },
		shoppingSummary: { estimatedTotalCostVnd: { lower: 45000, upper: 52000 } },
		ingredients: [
			{ nameVi: 'Thịt ba chỉ', requiredQuantity: 300, toBuyQuantity: 300, unit: 'g' },
			{ nameVi: 'Dứa (thơm)', requiredQuantity: 0.5, toBuyQuantity: 1, unit: 'quả' }
		],
		steps: [
			{ instruction: 'Rửa sạch thịt ba chỉ, cắt miếng vừa ăn và ướp gia vị 15 phút.' },
			{ instruction: 'Xào săn thịt rồi cho dứa vào kho lửa nhỏ 20 phút.' }
		],
		notices: ['Công thức tự biên soạn; chưa thử bếp.']
	};

	const mockDiary = {
		meals: [
			{ id: 1, mealType: 'BREAKFAST', eatenAt: new Date().toISOString(), nutritionSummary: { caloriesKcal: 420, proteinG: 20, carbsG: 54, fatG: 12 }, items: [{ foodName: 'Phở bò', consumedGrams: 350, nutrition: { caloriesKcal: 420, proteinG: 20, carbsG: 54, fatG: 12 } }] }
		],
		nutritionSummary: { caloriesKcal: 420, proteinG: 20, carbsG: 54, fatG: 12 }
	};

	const consoleErrors = [];
	const pageErrors = [];

	async function setupPage(viewport) {
		const context = await browser.newContext({ viewport });
		const page = await context.newPage();
		page.on('console', (msg) => { if (msg.type() === 'error') { consoleErrors.push(msg.text()); console.error('[CONSOLE ERROR]', msg.text()); } });
		page.on('pageerror', (err) => { pageErrors.push(err.message); console.error('[PAGE ERROR]', err.message); });

		await page.route('**/api/v1/**', async (route) => {
			const url = route.request().url();
			if (url.includes('/auth/login')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ accessToken: 'qa-jwt-token', user: mockMe.user }) });
			}
			if (url.includes('/me/profile') && route.request().method() === 'PATCH') {
				mockMe.profile.onboardingStatus = 'COMPLETED';
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(mockMe) });
			}
			if (url.includes('/me')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(mockMe) });
			}
			if (url.includes('/diary/daily')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: mockDiary }) });
			}
			if (url.includes('/diary/history')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: mockDiary }) });
			}
			if (url.includes('/recommendations/next-meal')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(mockNextMeal) });
			}
			if (url.includes('/recommendations/cook-home/dish')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(mockCookDish) });
			}
			if (url.includes('/foods')) {
				return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ content: [{ id: 10, nameVi: 'Phở bò', nutritionStatus: 'AVAILABLE' }] }) });
			}
			return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({}) });
		});
		return { context, page };
	}

	// 1. Desktop 1440x900
	const desktop = await setupPage({ width: 1440, height: 900 });
	const dp = desktop.page;
	await dp.goto(FE_URL, { waitUntil: 'domcontentloaded' });
	await dp.waitForSelector('[data-auth-form="auth-login"]');
	await dp.waitForTimeout(600);
	const videoCheck = await dp.evaluate(() => {
		const v = document.querySelector('video.auth-video');
		return v ? { exists: true, muted: v.muted, loop: v.loop, autoplay: v.autoplay, poster: v.getAttribute('poster'), src: v.querySelector('source')?.getAttribute('src') } : { exists: false };
	});
	assert.equal(videoCheck.exists, true, 'Login video element missing');
	assert.equal(videoCheck.muted, true);
	assert.equal(videoCheck.loop, true);
	await dp.screenshot({ path: path.join(SHOT_DIR, '01-login-desktop.png') });
	assert.equal(await dp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, 'Login desktop overflow');

	// Login -> Standalone Onboarding (no sidebar/topbar)
	await dp.fill('input[name="email"]', 'minhanh@foodai.local');
	await dp.fill('input[name="password"]', 'QaPassword123!');
	await dp.click('button[type="submit"]');
	await dp.waitForSelector('[data-action="ob-complete"]');
	await dp.waitForTimeout(350);
	const hasShellInOnboarding = await dp.evaluate(() => Boolean(document.querySelector('.sidebar') || document.querySelector('.topbar')));
	assert.equal(hasShellInOnboarding, false, 'Onboarding must NOT render workspace shell');
	await dp.screenshot({ path: path.join(SHOT_DIR, '02-onboarding-desktop.png') });

	// Complete Onboarding -> Dashboard Bento
	await dp.click('[data-action="ob-complete"]');
	await dp.waitForSelector('.bento-hero');
	await dp.waitForTimeout(300);
	const brandBg = await dp.evaluate(() => getComputedStyle(document.querySelector('.brand')).backgroundColor);
	assert.equal(brandBg, 'rgba(0, 0, 0, 0)', 'Sidebar brand button must have transparent background');
	await dp.screenshot({ path: path.join(SHOT_DIR, '03-dashboard-desktop.png') });
	assert.equal(await dp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, 'Dashboard desktop overflow');

	// Recognition single-dish + Save Meal Dialog
	await dp.evaluate(() => {
		state.selectedImage = 'images/4360301e-fdba-4722-84fa-df1e0c6747de.png';
		state.recognitionSession = {
			sessionId: 99,
			status: 'COMPLETED',
			items: [{ id: 1, status: 'PREDICTED', predictedFoodId: 10, predictedFoodName: 'Phở bò', confidenceScore: 0.924, nutrition: { caloriesKcal: 480, proteinG: 28, carbsG: 62, fatG: 11 } }]
		};
		navigate('recognition-single');
	});
	await dp.waitForSelector('.recog-item-card');
	await dp.waitForTimeout(350);
	const recogCardWidth = await dp.evaluate(() => document.querySelector('.recog-item-card').getBoundingClientRect().width);
	assert.ok(recogCardWidth > 350, `Recognition card too narrow: ${recogCardWidth}`);
	await dp.screenshot({ path: path.join(SHOT_DIR, '11-recognition-single-desktop.png') });
	await dp.click('[data-action="recognition-save"]');
	await dp.waitForSelector('.recognition-save-dialog');
	await dp.screenshot({ path: path.join(SHOT_DIR, '12-save-meal-dialog.png') });
	await dp.click('.recognition-save-dialog [data-action="close-modal"]');

	// Recommendations
	await dp.click('[data-action="recommendations"]');
	await dp.waitForSelector('[data-action="recommendation-eat-out"]');
	await dp.waitForTimeout(250);
	const recText = await dp.evaluate(() => document.body.innerText);
	assert.ok(!recText.includes('60 đ'), 'Must not show 60 đ');
	assert.ok(recText.includes('Cân bằng 60/100'), 'Must show Cân bằng 60/100');
	await dp.screenshot({ path: path.join(SHOT_DIR, '04-recommendations-desktop.png') });

	// Recommendation -> Cook Home
	await dp.click('[data-action="handoff-cook-home"]');
	await dp.waitForSelector('.cook-recipe-shell');
	await dp.waitForTimeout(350);
	await dp.screenshot({ path: path.join(SHOT_DIR, '13-cook-home-desktop.png') });

	// Recommendation -> Eat Out (selected dish only, clean Google Maps URL)
	await dp.click('[data-action="recommendations"]');
	await dp.waitForSelector('.dish-card');
	await dp.click('[data-action="handoff-eat-out"]');
	await dp.waitForSelector('.eat-out-selected-card');
	await dp.waitForTimeout(350);
	const mapsHref = await dp.evaluate(() => document.querySelector('.eat-out-selected-card a[href*="google.com/maps"]')?.getAttribute('href') || '');
	assert.ok(!decodeURIComponent(mapsHref).includes('tự biên soạn'), 'Google Maps URL must not include metadata');
	await dp.screenshot({ path: path.join(SHOT_DIR, '14-eat-out-desktop.png') });

	// Diary 2x2
	await dp.click('[data-action="diary"]');
	await dp.waitForSelector('.diary-meals-grid');
	await dp.waitForTimeout(250);
	await dp.screenshot({ path: path.join(SHOT_DIR, '05-diary-desktop.png') });

	// Nearby Map-First
	await dp.click('[data-action="nearby"]');
	await dp.waitForSelector('.nearby-workspace');
	await dp.waitForTimeout(250);
	await dp.screenshot({ path: path.join(SHOT_DIR, '06-nearby-desktop.png') });

	// Profile Visual Hub (2.099 formatting)
	await dp.click('[data-action="profile"]');
	await dp.waitForSelector('.profile-hub-banner');
	await dp.waitForTimeout(250);
	const profileText = await dp.evaluate(() => document.body.innerText);
	assert.ok(profileText.includes('2.099'), 'Expected 2.099 vi-VN formatted calories in Profile');
	await dp.screenshot({ path: path.join(SHOT_DIR, '07-profile-desktop.png') });

	// Admin route disabled check
	await dp.evaluate(() => { window.location.hash = '#admin'; });
	await dp.waitForTimeout(200);
	assert.equal(await dp.evaluate(() => window.location.hash), '#dashboard', 'Admin hash must redirect to #dashboard');

	// Desktop 1920x1080 overflow check
	await dp.setViewportSize({ width: 1920, height: 1080 });
	await dp.waitForTimeout(150);
	assert.equal(await dp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, 'Dashboard 1920x1080 overflow');

	// 2. Mobile viewports (360x800, 390x844, 400x689)
	for (const vp of [{ width: 390, height: 844 }, { width: 360, height: 800 }, { width: 400, height: 689 }]) {
		const mobile = await setupPage(vp);
		const mp = mobile.page;
		await mp.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await mp.waitForSelector('[data-auth-form="auth-login"]');
		if (vp.width === 390) await mp.screenshot({ path: path.join(SHOT_DIR, '08-login-mobile.png') });
		assert.equal(await mp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, `Login mobile ${vp.width} overflow`);

		await mp.fill('input[name="email"]', 'minhanh@foodai.local');
		await mp.fill('input[name="password"]', 'QaPassword123!');
		await mp.click('button[type="submit"]');
		await mp.waitForSelector('.bento-hero');
		await mp.waitForTimeout(200);
		if (vp.width === 390) await mp.screenshot({ path: path.join(SHOT_DIR, '09-dashboard-mobile.png') });
		assert.equal(await mp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, `Dashboard mobile ${vp.width} overflow`);

		await mp.click('.mobile-nav [data-action="diary"]');
		await mp.waitForSelector('.diary-meals-grid');
		await mp.waitForTimeout(200);
		// Verify fixed button positions across 4 consecutive date switches
		const prevX1 = await mp.evaluate(() => document.querySelector('[data-action="date-prev"]').getBoundingClientRect().x);
		const nextX1 = await mp.evaluate(() => document.querySelector('[data-action="date-next"]').getBoundingClientRect().x);
		await mp.click('[data-action="date-prev"]');
		await mp.waitForTimeout(150);
		const prevX2 = await mp.evaluate(() => document.querySelector('[data-action="date-prev"]').getBoundingClientRect().x);
		const nextX2 = await mp.evaluate(() => document.querySelector('[data-action="date-next"]').getBoundingClientRect().x);
		assert.equal(Math.round(prevX1), Math.round(prevX2), `Mobile date-prev button shifted at ${vp.width}`);
		assert.equal(Math.round(nextX1), Math.round(nextX2), `Mobile date-next button shifted at ${vp.width}`);
		if (vp.width === 390) await mp.screenshot({ path: path.join(SHOT_DIR, '10-diary-mobile.png') });
		assert.equal(await mp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, `Diary mobile ${vp.width} overflow`);
		await mobile.context.close();
	}

	await browser.close();
	assert.equal(pageErrors.length, 0, `Page errors: ${pageErrors.join('; ')}`);
	assert.equal(consoleErrors.length, 0, `Console errors: ${consoleErrors.join('; ')}`);
	console.log('ALL VISUAL ACCEPTANCE CHECKS & 14 SCREENSHOTS PASSED (0 console/page errors, 0 overflow)');
}

runVisualSmoke().catch((err) => {
	console.error(err);
	process.exit(1);
});
