'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { chromium } = require('playwright');

const FRONTEND_DIR = path.resolve(__dirname, '..');
const SCREENSHOT_DIR = path.resolve(__dirname, '../../..', 'work/PRODUCT-REDESIGN-01/evidence/screenshots');

const MIME = {
    '.html': 'text/html; charset=utf-8',
    '.js': 'application/javascript; charset=utf-8',
    '.css': 'text/css; charset=utf-8',
    '.json': 'application/json; charset=utf-8',
    '.png': 'image/png',
    '.svg': 'image/svg+xml',
    '.ttf': 'font/ttf',
    '.woff2': 'font/woff2'
};

function startStaticServer() {
    const server = http.createServer((req, res) => {
        const cleanPath = decodeURIComponent(new URL(req.url, 'http://127.0.0.1').pathname);
        const rel = cleanPath === '/' ? 'index.html' : cleanPath.replace(/^\/+/, '');
        const filePath = path.resolve(FRONTEND_DIR, rel);
        if (!filePath.startsWith(FRONTEND_DIR) || !fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
            res.writeHead(404);
            res.end('Not found');
            return;
        }
        res.setHeader('Content-Type', MIME[path.extname(filePath).toLowerCase()] || 'application/octet-stream');
        fs.createReadStream(filePath).pipe(res);
    });
    return new Promise((resolve) => server.listen(0, '127.0.0.1', () => {
        resolve({ server, origin: `http://127.0.0.1:${server.address().port}` });
    }));
}

async function runSmoke() {
    fs.mkdirSync(SCREENSHOT_DIR, { recursive: true });
    const { server, origin } = await startStaticServer();
    const browser = await chromium.launch({ headless: true });

    const consoleErrors = [];
    const pageErrors = [];
    const apiCalls = [];

    try {
        const context = await browser.newContext({ viewport: { width: 1280, height: 860 }, serviceWorkers: 'block' });
        await context.addInitScript((baseOrigin) => {
            window.FOODAI_API_BASE_URL = baseOrigin;
            localStorage.setItem('foodai-token', 'qa-smoke-jwt-token');
        }, origin);

        const page = await context.newPage();
        page.on('console', (msg) => {
            if (msg.type() === 'error') consoleErrors.push(msg.text());
        });
        page.on('pageerror', (err) => pageErrors.push(err.message));

        await page.route('**/*', async (route) => {
            const url = new URL(route.request().url());
            if (url.origin !== origin) {
                return route.abort();
            }
            if (!url.pathname.startsWith('/api/')) {
                return route.continue();
            }
            apiCalls.push(`${route.request().method()} ${url.pathname}`);
            const json = (data, status = 200) => route.fulfill({
                status,
                contentType: 'application/json; charset=utf-8',
                body: JSON.stringify(data)
            });

            if (url.pathname === '/api/v1/me') {
                return json({
                    user: { id: 1, fullName: 'Duy Anh QA', email: 'qa@foodai.local', createdAt: '2026-11-01T00:00:00Z' },
                    profile: { heightCm: 172, currentWeightKg: 66.5, ageYears: 24, biologicalSex: 'MALE', activityLevel: 'MODERATE' },
                    goals: { goalType: 'MAINTAIN', dailyCaloriesKcal: 2100, proteinTargetG: 130, carbsTargetG: 240, fatTargetG: 65, estimatedBmrKcal: 1650, estimatedTdeeKcal: 2100 }
                });
            }
            if (url.pathname === '/api/v1/diary/daily') {
                return json({
                    success: true,
                    data: {
                        date: '2026-12-01',
                        meals: [{
                            id: 10, mealType: 'BREAKFAST',
                            nutritionSummary: { caloriesKcal: 450, proteinG: 24, carbsG: 55, fatG: 14 },
                            items: [{ id: 101, foodName: 'Phở bò', consumedGrams: 350, nutrition: { caloriesKcal: 450, proteinG: 24, carbsG: 55, fatG: 14 } }]
                        }],
                        nutritionSummary: { caloriesKcal: 450, proteinG: 24, carbsG: 55, fatG: 14 }
                    }
                });
            }
            if (url.pathname === '/api/v1/foods') {
                return json({ success: true, data: { items: [{ id: 12, nameVi: 'Cơm gà', nutritionStatus: 'AVAILABLE' }], totalPages: 1 } });
            }
            if (url.pathname === '/api/v1/recommendations/next-meal') {
                return json({
                    recommendationVersion: 'NEXT_MEAL_V1',
                    mealType: 'LUNCH',
                    status: 'RECOMMENDED',
                    context: {
                        profileConfigured: true, goalConfigured: true,
                        targetDailyCaloriesKcal: 2100, consumedTodayCaloriesKcal: 450,
                        remainingCaloriesKcal: 1650, targetMealCaloriesKcal: 735,
                        remainingMacrosG: { protein: 106, carbs: 185, fat: 51 }
                    },
                    dishes: [
                        {
                            foodId: 12, recipeId: 8, nameVi: 'Cơm gà', imageId: null, nutritionStatus: 'AVAILABLE',
                            nutritionPerServing: { caloriesKcal: 580, proteinG: 34, carbsG: 68, fatG: 16 },
                            balanceScore: 91.5,
                            matchReasons: ['Phù hợp bữa trưa (~580 kcal)', 'Giàu đạm & cân đối dinh dưỡng'],
                            cookHomeAvailable: true, eatOutAvailable: true,
                            estimatedCookCostVnd: { lower: 32000, upper: 37000, status: 'COMPLETE' },
                            estimatedEatOutPriceVnd: null
                        },
                        {
                            foodId: 15, recipeId: 12, nameVi: 'Canh cà chua đậu phụ', imageId: null, nutritionStatus: 'PENDING',
                            nutritionPerServing: { caloriesKcal: null, proteinG: null, carbsG: null, fatG: null },
                            balanceScore: 68.0,
                            matchReasons: ['Gợi ý cho bữa trưa (chưa đủ dữ liệu dinh dưỡng)'],
                            cookHomeAvailable: true, eatOutAvailable: true,
                            estimatedCookCostVnd: null, estimatedEatOutPriceVnd: null
                        }
                    ],
                    notices: []
                });
            }
            if (url.pathname === '/api/v1/recommendations/cook-home/dish') {
                return json({
                    handoffVersion: 'COOK_HOME_DISH_V1',
                    foodId: 12, recipeId: 8, nameVi: 'Cơm gà', servings: 1,
                    nutritionPerServing: { caloriesKcal: 580, proteinG: 34, carbsG: 68, fatG: 16 },
                    ingredients: [
                        { ingredientKey: 'chicken_thigh', nameVi: 'Đùi gà', requiredQuantity: 200, unit: 'g', inPantryQuantity: 0, toBuyQuantity: 200 },
                        { ingredientKey: 'rice', nameVi: 'Gạo tẻ', requiredQuantity: 120, unit: 'g', inPantryQuantity: 0, toBuyQuantity: 120 }
                    ],
                    shoppingSummary: { totalItemsToBuy: 2, estimatedTotalCostVnd: { lower: 32000, upper: 37000, status: 'COMPLETE' }, missingPriceCount: 0 },
                    steps: [{ stepNumber: 1, instruction: 'Luộc gà với gừng trong 20 phút.' }, { stepNumber: 2, instruction: 'Nấu cơm bằng nước luộc gà.' }],
                    notices: ['Giá nguyên liệu là ước tính tham khảo, không phải báo giá cửa hàng.']
                });
            }
            if (url.pathname === '/api/v1/nutrition/calculate') {
                return json({ caloriesKcal: 620, proteinG: 36, carbsG: 72, fatG: 17 });
            }
            if (url.pathname === '/api/v1/diary/meals') {
                return json({ success: true, data: { id: 99 } }, 201);
            }
            return json({ success: true, data: {} });
        });

        // 1. Dashboard (Desktop)
        await page.goto(`${origin}/#dashboard`, { waitUntil: 'networkidle' });
        await page.waitForSelector('.bento-grid');
        assert.equal(await page.locator('[data-action="admin"]').count(), 0, 'Admin nav item must be hidden');
        const dashOverflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
        assert.equal(dashOverflow, false, 'Desktop dashboard has horizontal overflow');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '01-dashboard-desktop.png'), fullPage: true });

        // 2. Next-Meal Recommendations
        await page.click('[data-action="recommendations"]');
        await page.waitForSelector('.next-meal-grid .dish-card');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '02-recommendations-desktop.png'), fullPage: true });

        // 3. Single-Dish Cook Home Handoff + Active Nav check
        await page.click('.next-meal-grid [data-action="handoff-cook-home"]');
        await page.waitForSelector('text=Luộc gà với gừng');
        const recActive = await page.locator('.side-nav [data-action="recommendations"]').evaluate((el) => el.classList.contains('is-active'));
        assert.equal(recActive, true, 'cook-home must highlight recommendations nav, not dashboard');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '03-cook-home-desktop.png'), fullPage: true });

        // 4. Back to Recommendations -> Eat Out Handoff
        await page.click('[data-action="recommendations"]');
        await page.waitForSelector('.next-meal-grid [data-action="handoff-eat-out"]');
        await page.click('.next-meal-grid [data-action="handoff-eat-out"]');
        await page.waitForSelector('.nearby-page');
        const eatOutBanner = await page.locator('.next-meal-context').textContent();
        assert.ok(eatOutBanner.includes('Cơm gà'), 'Eat Out should carry selected dish name');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '04-eat-out-nearby-desktop.png'), fullPage: true });

        // 5. Diary & Trends
        await page.click('.side-nav [data-action="diary"]');
        await page.waitForSelector('#diary-date-picker');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '05-diary-desktop.png'), fullPage: true });

        // 6. Recognition Result + inline gram calculation
        await page.evaluate(() => {
            state.selectedImage = 'images/4360301e-fdba-4722-84fa-df1e0c6747de.png';
            state.recognitionSession = {
                sessionId: 50,
                status: 'COMPLETED',
                items: [{
                    id: 501,
                    predictedFoodId: 12,
                    predictedFoodName: 'Cơm gà',
                    status: 'PREDICTED',
                    confidenceScore: 0.94,
                    estimatedGrams: 300,
                    nutrition: { caloriesKcal: 580, proteinG: 34, carbsG: 68, fatG: 16 }
                }]
            };
            navigate('recognition-single', false);
        });
        await page.waitForSelector('.result-layout .result-photo img');
        const brokenImgs = await page.evaluate(() => [...document.images].filter((img) => !img.complete || img.naturalWidth === 0).map((i) => i.src));
        assert.deepEqual(brokenImgs, [], `Broken images found: ${brokenImgs.join(', ')}`);
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '06-recognition-result-desktop.png'), fullPage: true });

        // 7. Mobile viewport check (390x844)
        await page.setViewportSize({ width: 390, height: 844 });
        await page.evaluate(() => navigate('dashboard', true));
        await page.waitForSelector('.bento-grid');
        const mobileOverflow = await page.evaluate(() => document.documentElement.scrollWidth > document.documentElement.clientWidth);
        assert.equal(mobileOverflow, false, 'Mobile dashboard has horizontal overflow');
        await page.screenshot({ path: path.join(SCREENSHOT_DIR, '07-dashboard-mobile.png'), fullPage: true });

        assert.deepEqual(consoleErrors, [], `Browser console errors: ${consoleErrors.join(' | ')}`);
        assert.deepEqual(pageErrors, [], `Uncaught page errors: ${pageErrors.join(' | ')}`);
        assert.ok(apiCalls.includes('POST /api/v1/recommendations/next-meal'), 'Missing next-meal API call');
        assert.ok(apiCalls.includes('POST /api/v1/recommendations/cook-home/dish'), 'Missing cook-home/dish API call');

        console.log('SMOKE_TEST_PASS:', JSON.stringify({
            screenshots: 7,
            apiCalls: [...new Set(apiCalls)],
            consoleErrors: consoleErrors.length,
            pageErrors: pageErrors.length,
            desktopOverflow: dashOverflow,
            mobileOverflow
        }));
    } finally {
        await browser.close();
        server.close();
    }
}

runSmoke().catch((err) => {
    console.error(err);
    process.exit(1);
});
