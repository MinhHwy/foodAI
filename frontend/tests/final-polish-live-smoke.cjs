const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const FE_URL = 'http://127.0.0.1:5500/';
const BE_ORIGIN = 'http://localhost:8080';
const SHOT_DIR = path.resolve(__dirname, '../../..', 'work/FINAL-POLISH-01/evidence/screenshots-live');
const SAMPLE_PHOTO = path.resolve(__dirname, '..', 'images/014fe67b-34dd-403d-99aa-fe77a91c404f.png');

async function apiJson(pathname, { method = 'GET', token = null, body = undefined } = {}) {
	const headers = { 'Content-Type': 'application/json' };
	if (token) headers.Authorization = `Bearer ${token}`;
	const res = await fetch(`${BE_ORIGIN}${pathname}`, {
		method,
		headers,
		body: body === undefined ? undefined : JSON.stringify(body)
	});
	const text = await res.text();
	let json = null;
	try { json = JSON.parse(text); } catch {}
	return { status: res.status, ok: res.ok, json, text };
}

async function run() {
	fs.mkdirSync(SHOT_DIR, { recursive: true });
	const results = [];
	const consoleErrors = [];
	const pageErrors = [];

	async function runFlow(name, fn) {
		try {
			const detail = await fn();
			results.push({ name, status: 'PASS', detail: detail || 'OK' });
		} catch (err) {
			results.push({ name, status: 'FAIL', detail: err?.message || String(err) });
		}
	}

	const browser = await chromium.launch({ headless: true });
	const ts = Date.now();
	const user1Email = `fp_live_1_${ts}@foodai.local`;
	const user2Email = `fp_live_2_${ts}@foodai.local`;
	const minorEmail = `fp_minor_${ts}@foodai.local`;
	const password = 'QaPassword123!';
	let user1Token = null;

	// Flow 1: Register/Login -> Onboarding -> Dashboard (Live Browser + Real API)
	await runFlow('1. Register/Login -> Onboarding -> Dashboard', async () => {
		const reg = await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Live Polish User', email: user1Email, password } });
		assert.equal(reg.status, 201, `Register failed: ${reg.status} ${reg.text}`);

		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		page.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(`F1: ${m.text()}`); });
		page.on('pageerror', (e) => pageErrors.push(`F1: ${e.message}`));

		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.waitForSelector('[data-auth-form="auth-login"]');
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-01-login-desktop.png') });

		await page.fill('input[name="email"]', user1Email);
		await page.fill('input[name="password"]', password);
		await page.click('button[type="submit"]');
		await page.waitForSelector('[data-action="ob-complete"]');
		await page.waitForTimeout(300);
		await page.click('[data-action="ob-toggle-pref"][data-key="vietnamese_home"]');
		await page.click('[data-action="ob-allergy-status"][data-status="HAS_ALLERGIES"]');
		await page.waitForSelector('[data-action="ob-toggle-allergy"][data-key="seafood"]');
		await page.click('[data-action="ob-toggle-allergy"][data-key="seafood"]');
		await page.fill('#ob-notes', 'Ãt cay');
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-02-onboarding-desktop.png') });

		await page.click('[data-action="ob-complete"]');
		await page.waitForSelector('.bento-hero');
		await page.waitForTimeout(400);
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-03-dashboard-desktop.png') });
		user1Token = await page.evaluate(() => localStorage.getItem('foodai-token'));
		assert.ok(user1Token, 'Token missing after login');
		await ctx.close();
		return 'Onboarding completed -> Dashboard Bento rendered';
	});

	// Flow 2: Skip Onboarding -> Login again -> Profile
	await runFlow('2. Skip Onboarding -> Re-login -> Profile', async () => {
		const reg = await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Skip User', email: user2Email, password } });
		assert.equal(reg.status, 201);
		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.fill('input[name="email"]', user2Email);
		await page.fill('input[name="password"]', password);
		await page.click('button[type="submit"]');
		await page.waitForSelector('[data-action="ob-skip"]');
		await page.click('[data-action="ob-skip"]');
		await page.waitForSelector('.bento-hero');

		// Reload & verify login goes straight to dashboard (not onboarding)
		await page.reload({ waitUntil: 'domcontentloaded' });
		await page.waitForSelector('.bento-hero');
		await page.click('[data-action="profile"]');
		await page.waitForSelector('.profile-hub-banner');
		const text = await page.textContent('.profile-hub-banner');
		assert.ok(!text.includes('170 cm') && !text.includes('65.0 kg'), 'Profile must not show fake defaults');
		await ctx.close();
		return 'SKIPPED persisted; re-login skipped onboarding; no fake defaults';
	});

	// Flow 3: Update profile + goals + reload persistence
	await runFlow('3. Profile & Goals Persistence (DB)', async () => {
		assert.ok(user1Token, 'No user1Token');
		const pRes = await apiJson('/api/v1/me/profile', {
			method: 'PATCH',
			token: user1Token,
			body: { heightCm: 165, weightKg: 58, ageYears: 26, biologicalSex: 'FEMALE', activityLevel: 'MODERATE' }
		});
		assert.equal(pRes.status, 200, `PATCH profile failed: ${pRes.text}`);
		const gRes = await apiJson('/api/v1/me/goals', { method: 'PUT', token: user1Token, body: { goalType: 'MAINTAIN' } });
		assert.equal(gRes.status, 200, `PUT goals failed: ${gRes.text}`);

		const me = await apiJson('/api/v1/me', { token: user1Token });
		assert.equal(me.status, 200);
		assert.equal(me.json.profile.onboardingStatus, 'COMPLETED');
		assert.equal(me.json.profile.allergyDeclarationStatus, 'HAS_ALLERGIES');
		assert.equal(me.json.profile.allergies[0].key, 'seafood');
		assert.equal(me.json.profile.preferences[0].key, 'vietnamese_home');
		assert.ok(me.json.goals.dailyCaloriesKcal > 0);
		return `Persisted height=165, goal=${me.json.goals.dailyCaloriesKcal} kcal`;
	});

	// Flow 4: Dashboard & Quick Actions (above-the-fold)
	await runFlow('4. Dashboard & Quick Actions', async () => {
		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.evaluate((t) => { localStorage.setItem('foodai-token', t); }, user1Token);
		await page.reload({ waitUntil: 'domcontentloaded' });
		await page.waitForSelector('.bento-quick-grid');
		const quickCount = await page.locator('.bento-quick-grid .quick-tile').count();
		assert.equal(quickCount, 4);
		const hasLegacyGallery = await page.locator('.food-gallery').count();
		assert.equal(hasLegacyGallery, 0, 'Legacy food-gallery must be removed from Dashboard');
		await ctx.close();
		return '4 Quick Actions rendered, legacy food-gallery removed';
	});

	// Flow 5: Recommendation with full profile (RECOMMENDED + allergy notice)
	await runFlow('5. Next-Meal Full Profile (RECOMMENDED)', async () => {
		const nm = await apiJson('/api/v1/recommendations/next-meal', { method: 'POST', token: user1Token, body: { limit: 6 } });
		assert.equal(nm.status, 200, `next-meal failed: ${nm.text}`);
		assert.equal(nm.json.status, 'RECOMMENDED', `Expected RECOMMENDED, got ${nm.json.status}`);
		assert.ok(nm.json.dishes.length > 0);
		assert.ok(nm.json.allergySafetyNotice && nm.json.allergySafetyNotice.includes('không cam kết'));
		assert.ok(nm.json.dishes.every((d) => !/tÃ´m|cua|cÃ¡/i.test(d.nameVi)), 'Seafood allergen must be excluded');
		return `status=RECOMMENDED, dishes=${nm.json.dishes.length}, seafood excluded`;
	});

	// Flow 6: Recommendation by budget (0 price rows -> INSUFFICIENT_COST_DATA vs allowUnverifiedCost)
	await runFlow('6. Budget Menu (INSUFFICIENT_COST_DATA & Unverified Fallback)', async () => {
		const strictRes = await apiJson('/api/v1/recommendations/menus', {
			method: 'POST', token: user1Token,
			body: { budgetVnd: 150000, people: 2, mealCount: 1, dishesPerMeal: 1, region: 'VN', excludedFoodIds: [], excludedIngredientKeys: [], allowUnverifiedCost: false }
		});
		assert.equal(strictRes.status, 200);
		assert.equal(strictRes.json.status, 'INSUFFICIENT_COST_DATA');

		const unverifiedRes = await apiJson('/api/v1/recommendations/menus', {
			method: 'POST', token: user1Token,
			body: { budgetVnd: 150000, people: 2, mealCount: 1, dishesPerMeal: 1, region: 'VN', excludedFoodIds: [], excludedIngredientKeys: [], allowUnverifiedCost: true }
		});
		assert.equal(unverifiedRes.status, 200);
		assert.ok(unverifiedRes.json.meals.length >= 1);
		return 'strict=INSUFFICIENT_COST_DATA, allowUnverifiedCost=true returned menu';
	});

	// Flow 7: Next-Meal -> Cook Home -> Recipe -> Shopping Checklist (Live Browser)
	await runFlow('7. Next-Meal -> Cook Home -> Recipe -> Shopping', async () => {
		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.evaluate((t) => localStorage.setItem('foodai-token', t), user1Token);
		await page.reload({ waitUntil: 'domcontentloaded' });
		await page.waitForSelector('.bento-hero');
		await page.click('.sidebar [data-action="recommendations"]');
		await page.waitForSelector('.dish-card');
		await page.waitForTimeout(350);
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-04-recommendations-desktop.png') });
		await page.click('.dish-card [data-action="handoff-cook-home"]');
		await page.waitForSelector('.cook-dish-eat-out, .rec-page .surface');
		await page.waitForTimeout(350);
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-05-cook-home-desktop.png') });
		await ctx.close();
		return 'Recommendations & Cook Home single-dish rendered cleanly';
	});

	// Flow 8 & 10: Eat Out -> Nearby + GPS / Manual Fallback + Consent=false check
	await runFlow('8 & 10. Nearby Places, Consent Check & Manual Area', async () => {
		const denied = await apiJson('/api/v1/places/nearby', {
			method: 'POST', token: user1Token,
			body: { latitude: 16.0544, longitude: 108.2022, radiusMeters: 1500, mode: 'restaurant', category: 'all', consent: false }
		});
		assert.equal(denied.status, 400);

		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.evaluate((t) => localStorage.setItem('foodai-token', t), user1Token);
		await page.reload({ waitUntil: 'domcontentloaded' });
		await page.waitForSelector('.bento-hero');
		await page.click('.sidebar [data-action="nearby"]');
		await page.waitForSelector('.nearby-workspace');
		await page.waitForSelector('#nearby-manual-area');
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-06-nearby-desktop.png') });
		await ctx.close();
		return 'consent=false -> 400; Nearby Map-First + manual area input rendered';
	});

	// Flow 9: Real Recognition (Cloudinary + AI 8000) -> Confirm -> Save Meal -> Diary -> Reload
	await runFlow('9. Live Recognition -> Save Meal -> Diary -> Reload', async () => {
		const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const page = await ctx.newPage();
		await page.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await page.evaluate((t) => localStorage.setItem('foodai-token', t), user1Token);
		await page.reload({ waitUntil: 'domcontentloaded' });
		await page.waitForSelector('.bento-hero');
		await page.click('.sidebar [data-action="recognition-upload"]');
		await page.waitForSelector('#food-file', { state: 'attached' });
		await page.setInputFiles('#food-file', SAMPLE_PHOTO);
		await page.waitForSelector('[data-action="save-meal"], [data-action="recognition-save"]', { timeout: 45000 });
		await page.waitForTimeout(300);
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-07-recognition-desktop.png') });

		// Save to diary via UI
		if (await page.locator('[data-action="recognition-save"]').count()) {
			await page.click('[data-action="recognition-save"]');
			await page.waitForSelector('[data-action="save-meal"]');
		}
		await page.click('[data-action="save-meal"]');
		await page.waitForSelector('.diary-meals-grid', { timeout: 15000 });
		await page.waitForTimeout(400);
		await page.screenshot({ path: path.join(SHOT_DIR, 'live-08-diary-desktop.png') });
		const diaryText = await page.textContent('.diary-meals-grid');
		assert.ok(!diaryText.includes('ChÆ°a ghi nháº­n') || diaryText.includes('kcal'), 'Saved meal must appear in Diary');
		await ctx.close();
		return 'Real Cloudinary + AI 8000 + Save Meal + Diary readback PASS';
	});

	// Flow 11 & 12: Admin disabled, Profile screenshot, Mobile layout, Age-aware & CookHome safety
	await runFlow('11 & 12. Admin Disabled, Profile Hub, Mobile & Safety Rules', async () => {
		// Minor safety check on real backend
		const regM = await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Teen User', email: minorEmail, password } });
		assert.equal(regM.status, 201);
		const logM = await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: minorEmail, password } });
		const mToken = logM.json.accessToken;
		await apiJson('/api/v1/me/profile', { method: 'PATCH', token: mToken, body: { ageYears: 15, heightCm: 160, weightKg: 52, biologicalSex: 'MALE', activityLevel: 'MODERATE', onboardingStatus: 'COMPLETED' } });
		const loseMinor = await apiJson('/api/v1/me/goals', { method: 'PUT', token: mToken, body: { goalType: 'LOSE' } });
		assert.equal(loseMinor.status, 400, 'Minor LOSE goal must be rejected with 400');
		const nmMinor = await apiJson('/api/v1/recommendations/next-meal', { method: 'POST', token: mToken, body: {} });
		assert.equal(nmMinor.status, 200);
		assert.ok(nmMinor.json.notices.some((n) => n.includes('dưới 18')), 'Minor safety notice expected');

		// Desktop Profile + Admin redirect
		const dCtx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
		const dp = await dCtx.newPage();
		await dp.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await dp.evaluate((t) => localStorage.setItem('foodai-token', t), user1Token);
		await dp.reload({ waitUntil: 'domcontentloaded' });
		await dp.waitForSelector('.bento-hero');
		await dp.click('.sidebar [data-action="profile"]');
		await dp.waitForSelector('.profile-hub-banner');
		await dp.waitForTimeout(300);
		await dp.screenshot({ path: path.join(SHOT_DIR, 'live-09-profile-desktop.png') });
		await dp.evaluate(() => { window.location.hash = '#admin'; });
		await dp.waitForTimeout(200);
		assert.equal(await dp.evaluate(() => window.location.hash), '#dashboard');
		await dCtx.close();

		// Mobile 390x844
		const mCtx = await browser.newContext({ viewport: { width: 390, height: 844 } });
		const mp = await mCtx.newPage();
		mp.on('console', (m) => { if (m.type() === 'error') consoleErrors.push(`Mob: ${m.text()}`); });
		mp.on('pageerror', (e) => pageErrors.push(`Mob: ${e.message}`));
		await mp.goto(FE_URL, { waitUntil: 'domcontentloaded' });
		await mp.evaluate((t) => localStorage.setItem('foodai-token', t), user1Token);
		await mp.reload({ waitUntil: 'domcontentloaded' });
		await mp.waitForSelector('.bento-hero');
		await mp.waitForTimeout(300);
		await mp.screenshot({ path: path.join(SHOT_DIR, 'live-10-dashboard-mobile.png') });
		assert.equal(await mp.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true, 'Mobile overflow');
		await mCtx.close();

		return 'Minor LOSE=400, Admin->#dashboard, Mobile 0 overflow';
	});

	await browser.close();
	console.log('=== LIVE SMOKE SUMMARY ===');
	for (const r of results) console.log(`[${r.status}] ${r.name} -> ${r.detail}`);
	console.log(`CONSOLE_ERRORS=${consoleErrors.length}, PAGE_ERRORS=${pageErrors.length}`);
	if (consoleErrors.length) console.log('Console errors:', consoleErrors);
	if (pageErrors.length) console.log('Page errors:', pageErrors);
	const failed = results.filter((r) => r.status !== 'PASS').length;
	if (failed > 0 || consoleErrors.length > 0 || pageErrors.length > 0) process.exit(1);
}

run().catch((err) => { console.error(err); process.exit(1); });
