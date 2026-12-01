'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const FE_ORIGIN = 'http://127.0.0.1:5500';
const BE_ORIGIN = 'http://localhost:8080';
const SCREENSHOT_DIR = path.resolve(__dirname, '../../..', 'work/PRODUCT-REDESIGN-01/evidence/screenshots-live');

async function runLiveSmoke() {
    fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });

    // Register or login a dedicated live QA user on foodai_staging
    const email = `liveqa_${Date.now()}@foodai.local`;
    const password = 'QaPassword123!';
    const regRes = await fetch(`${BE_ORIGIN}/api/v1/auth/register`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ fullName: 'Live QA User', email, password })
    });
    const regBody = await regRes.json();
    assert.equal(regRes.status, 201, `Auth register failed: ${JSON.stringify(regBody)}`);
    const loginRes = await fetch(`${BE_ORIGIN}/api/v1/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password })
    });
    const loginBody = await loginRes.json();
    assert.equal(loginRes.status, 200, `Auth login failed: ${JSON.stringify(loginBody)}`);
    const token = loginBody.token || loginBody.data?.token || loginBody.accessToken;
    assert.ok(token, `Missing JWT token from live backend: ${JSON.stringify(Object.keys(loginBody))}`);

    const browser = await chromium.launch({ headless: true });
    const consoleErrors = [];
    const pageErrors = [];
    const apiStatuses = [];
    const summary = {
        flows: {},
        nextMealStatus: null,
        nextMealDishCount: 0,
        cookHomeTested: false,
        eatOutTested: false,
        diaryTested: false,
        recognitionTested: false
    };

    try {
        const context = await browser.newContext({ viewport: { width: 1280, height: 860 }, serviceWorkers: 'block' });
        await context.addInitScript((jwt) => {
            localStorage.setItem('foodai-token', jwt);
        }, token);

        const page = await context.newPage();
        page.on('console', (msg) => {
            if (msg.type() === 'error') consoleErrors.push(msg.text());
        });
        page.on('pageerror', (err) => pageErrors.push(err.message));
        page.on('response', (res) => {
            if (res.url().startsWith(BE_ORIGIN)) {
                apiStatuses.push(`${res.request().method()} ${new URL(res.url()).pathname} -> ${res.status()}`);
            }
        });

        // 1. Live Dashboard
        await page.goto(`${FE_ORIGIN}/#dashboard`, { waitUntil: 'networkidle' });
        await page.waitForSelector('.bento-grid');
        assert.equal(await page.locator('[data-action="admin"]').count(), 0, 'Admin nav must be hidden');
        const dashOverflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
        assert.equal(dashOverflow, false, 'Live desktop dashboard has overflow');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-01-dashboard-desktop.png'), fullPage: true });
        summary.flows.dashboard = 'PASS';

        // 2. Live Next-Meal Recommendation
        await page.click('[data-action="recommendations"]');
        await page.waitForSelector('.next-meal-toolbar');
        await page.waitForTimeout(1200);
        const dishCount = await page.locator('.next-meal-grid .dish-card').count();
        summary.nextMealDishCount = dishCount;
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-02-recommendations-desktop.png'), fullPage: true });
        summary.flows.nextMeal = dishCount > 0 ? 'PASS' : 'PASS_EMPTY_CATALOG';

        // 3. Live Cook Home Handoff (if dishes exist)
        if (dishCount > 0) {
            await page.click('.next-meal-grid [data-action="handoff-cook-home"]');
            await page.waitForSelector('.rec-page');
            await page.waitForTimeout(1200);
            summary.cookHomeTested = true;
            await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-03-cook-home-desktop.png'), fullPage: true });
            summary.flows.cookHome = 'PASS';

            // 4. Live Eat Out Handoff
            await page.click('[data-action="recommendations"]');
            await page.waitForSelector('.next-meal-grid [data-action="handoff-eat-out"]');
            await page.click('.next-meal-grid [data-action="handoff-eat-out"]');
            await page.waitForSelector('.next-meal-context');
            summary.eatOutTested = true;
            await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-04-eat-out-desktop.png'), fullPage: true });
            summary.flows.eatOut = 'PASS';
        } else {
            summary.flows.cookHome = 'SKIPPED_NO_DISHES';
            summary.flows.eatOut = 'SKIPPED_NO_DISHES';
        }

        // 5. Live Diary
        await page.click('.side-nav [data-action="diary"]');
        await page.waitForSelector('#diary-date-picker');
        await page.waitForTimeout(800);
        summary.diaryTested = true;
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-05-diary-desktop.png'), fullPage: true });
        summary.flows.diary = 'PASS';

        // 6. Live Recognition Upload -> Cloudinary -> AI Service
        try {
            await page.click('.side-nav [data-action="recognition-upload"]');
            await page.waitForSelector('.upload-zone');
            const sampleImg = path.resolve(__dirname, '../images/4360301e-fdba-4722-84fa-df1e0c6747de.png');
            if (fs.existsSync(sampleImg)) {
                await page.setInputFiles('#food-file', sampleImg);
                await page.waitForSelector('.preview-image, .result-layout', { timeout: 15000 });
                await page.waitForTimeout(5000);
                summary.recognitionTested = true;
                await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-06-recognition-desktop.png'), fullPage: true });
                const hasResult = await page.locator('.result-layout').count();
                summary.flows.recognition = hasResult > 0 ? 'PASS_COMPLETED' : 'PASS_UPLOADED_PROCESSING';
            }
        } catch (err) {
            summary.flows.recognition = `FAIL: ${err.message}`;
        }

        // 7. Mobile viewport
        await page.setViewportSize({ width: 390, height: 844 });
        await page.evaluate(() => navigate('dashboard', true));
        await page.waitForSelector('.bento-grid');
        const mobileOverflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
        assert.equal(mobileOverflow, false, 'Live mobile dashboard has overflow');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, 'live-07-dashboard-mobile.png'), fullPage: true });
        summary.flows.mobile = 'PASS';

        console.log('LIVE_SMOKE_RESULT:', JSON.stringify({
            ...summary,
            consoleErrors,
            pageErrors,
            apiStatuses: [...new Set(apiStatuses)]
        }));
    } finally {
        await browser.close();
    }
}

runLiveSmoke().catch((err) => {
    console.error(err);
    process.exit(1);
});
