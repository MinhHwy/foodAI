const assert = require('node:assert/strict');
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const FRONTEND_DIR = path.join(__dirname, '..');

function startStaticServer() {
    const mimeTypes = {
        '.html': 'text/html; charset=utf-8',
        '.js': 'application/javascript; charset=utf-8',
        '.css': 'text/css; charset=utf-8',
        '.json': 'application/json; charset=utf-8',
        '.svg': 'image/svg+xml',
        '.png': 'image/png'
    };
    const server = http.createServer((req, res) => {
        const cleanUrl = (req.url || '/').split('?')[0];
        const rel = cleanUrl === '/' ? 'index.html' : cleanUrl.replace(/^\/+/, '');
        const filePath = path.join(FRONTEND_DIR, rel);
        if (!filePath.startsWith(FRONTEND_DIR) || !fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
            res.writeHead(404);
            res.end('Not found');
            return;
        }
        const ext = path.extname(filePath);
        res.writeHead(200, { 'Content-Type': mimeTypes[ext] || 'application/octet-stream' });
        fs.createReadStream(filePath).pipe(res);
    });
    return new Promise(resolve => server.listen(0, '127.0.0.1', () => resolve(server)));
}

(async () => {
    const server = await startStaticServer();
    const port = server.address().port;
    const baseUrl = `http://127.0.0.1:${port}`;
    const browser = await chromium.launch({ headless: true });
    const errors = [];

    try {
        const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
        const page = await context.newPage();
        page.on('pageerror', err => errors.push(err.message));

        await page.route('**/api/v1/**', async route => {
            const url = route.request().url();
            if (url.includes('/api/v1/auth/login')) {
                return route.fulfill({
                    status: 200,
                    contentType: 'application/json',
                    body: JSON.stringify({ accessToken: 'test-token', user: { id: 1, fullName: 'QA User', role: 'USER', email: 'qa@foodai.test' } })
                });
            }
            if (url.includes('/api/v1/me')) {
                return route.fulfill({
                    status: 200,
                    contentType: 'application/json',
                    body: JSON.stringify({
                        user: { id: 1, fullName: 'QA User', email: 'qa@foodai.test', role: 'USER' },
                        profile: { onboardingStatus: 'COMPLETED', allergyDeclarationStatus: 'HAS_ALLERGIES', allergies: [{ allergenKey: 'seafood', allergenLabel: 'Hải sản' }] },
                        settings: { timezoneName: 'Asia/Ho_Chi_Minh' }
                    })
                });
            }
            if (url.includes('/api/v1/discovery/places')) {
                const u = new URL(url);
                const cursor = u.searchParams.get('cursor');
                const q = u.searchParams.get('q') || '';
                if (q === 'empty') {
                    return route.fulfill({
                        status: 200,
                        contentType: 'application/json',
                        body: JSON.stringify({
                            providerId: 'overture-dn',
                            isMock: false,
                            snapshotVersion: '2026-11-18.0',
                            qualityPolicyVersion: 'POI_QA_V1',
                            attributionRequired: true,
                            disclaimer: 'Dữ liệu địa điểm từ Overture Maps Foundation. Chưa xác minh tình trạng hoạt động, giờ mở cửa hoặc thực đơn.',
                            places: [],
                            pagination: { cursor: null, nextCursor: null, limit: 20, totalApprox: 0, hasMore: false },
                            googleMapsFallback: {
                                url: 'https://www.google.com/maps/search/?api=1&query=empty',
                                label: 'Tìm trên Google Maps'
                            }
                        })
                    });
                }
                if (cursor === 'page-2') {
                    return route.fulfill({
                        status: 200,
                        contentType: 'application/json',
                        body: JSON.stringify({
                            providerId: 'overture-dn',
                            isMock: false,
                            snapshotVersion: '2026-11-18.0',
                            qualityPolicyVersion: 'POI_QA_V1',
                            attributionRequired: true,
                            disclaimer: 'Dữ liệu địa điểm từ Overture Maps Foundation. Chưa xác minh tình trạng hoạt động, giờ mở cửa hoặc thực đơn.',
                            places: [{
                                id: 'overture:page2-1',
                                name: 'Quán Cơm <script>xss</script> Đà Nẵng',
                                canonicalCategory: 'FAST_FOOD',
                                rawCategories: ['fast_food'],
                                address: 'Hải Châu, Đà Nẵng',
                                areaLabel: 'Hải Châu',
                                latitude: 16.06,
                                longitude: 108.22,
                                distanceMeters: null,
                                googleMapsUrl: 'https://www.google.com/maps/search/?api=1&query=16.06%2C108.22',
                                dataQualityTier: 'SOURCE_BACKED',
                                sourceAttribution: {
                                    sourceName: 'Overture Maps Foundation',
                                    license: 'MULTIPLE_SOURCE_LICENSES',
                                    release: '2026-11-18.0',
                                    checkedAt: null,
                                    sources: [{ sourceName: 'Foursquare', recordId: 'fsq-2', license: 'Apache-2.0', licenseUrl: 'https://www.apache.org/licenses/LICENSE-2.0' }]
                                },
                                optionalFields: { rating: null, reviewCount: null, priceLevel: null, openingHours: null, phone: null, imageUrl: null, operationalStatus: 'UNKNOWN', menuEvidence: 'NONE' }
                            }],
                            pagination: { cursor: 'page-2', nextCursor: null, limit: 20, totalApprox: 2, hasMore: false },
                            googleMapsFallback: null
                        })
                    });
                }
                return route.fulfill({
                    status: 200,
                    contentType: 'application/json',
                    body: JSON.stringify({
                        providerId: 'overture-dn',
                        isMock: false,
                        snapshotVersion: '2026-11-18.0',
                        qualityPolicyVersion: 'POI_QA_V1',
                        attributionRequired: true,
                        disclaimer: 'Dữ liệu địa điểm từ Overture Maps Foundation. Chưa xác minh tình trạng hoạt động, giờ mở cửa hoặc thực đơn.',
                        places: [{
                            id: 'overture:c946fd52',
                            name: 'Hương Sen',
                            canonicalCategory: 'CAFE',
                            rawCategories: ['cafe', 'food_and_drink'],
                            address: 'Huyện Hòa Vang, VN',
                            areaLabel: 'Huyện Hòa Vang',
                            latitude: 15.9517534,
                            longitude: 108.13801618,
                            distanceMeters: null,
                            googleMapsUrl: 'https://www.google.com/maps/search/?api=1&query=15.9517534%2C108.13801618',
                            dataQualityTier: 'SOURCE_BACKED',
                            sourceAttribution: {
                                sourceName: 'Overture Maps Foundation',
                                license: 'MULTIPLE_SOURCE_LICENSES',
                                release: '2026-11-18.0',
                                checkedAt: null,
                                sources: [{ sourceName: 'meta', recordId: '868060146554550', license: 'CDLA-Permissive-2.0', licenseUrl: 'https://cdla.dev/permissive-2-0/' }]
                            },
                            optionalFields: { rating: null, reviewCount: null, priceLevel: null, openingHours: null, phone: null, imageUrl: null, operationalStatus: 'UNKNOWN', menuEvidence: 'NONE' }
                        }],
                        pagination: { cursor: null, nextCursor: 'page-2', limit: 20, totalApprox: 2, hasMore: true },
                        googleMapsFallback: null
                    })
                });
            }
            if (url.includes('/api/v1/discovery/feed')) {
                return route.fulfill({
                    status: 200,
                    contentType: 'application/json',
                    body: JSON.stringify({
                        items: [{
                            dishKey: 'recipe:1', foodId: 39, recipeId: 1, nameVi: 'Phở bò',
                            imageUrl: null, imageStatus: 'PLACEHOLDER_FALLBACK', mealTypes: ['BREAKFAST', 'LUNCH'],
                            cuisineCategory: 'NOODLE_SOUP', ingredientCoverageStatus: 'COMPLETE',
                            cookHomeAvailable: true, eatOutAvailable: true, effectiveRegion: 'DN_PILOT',
                            costData: { status: 'ESTIMATED', minVnd: 35000, maxVnd: 55000, currency: 'VND' },
                            dishSearchMeta: { canonicalDishName: 'Phở bò', searchAliases: ['phở bò'], discoveryIntent: 'EXACT_POPULAR_DISH', googleMapsSearchUrl: 'https://www.google.com/maps/search/?api=1&query=pho' }
                        }],
                        allergyContext: { hasActiveAllergies: true, excludedAllergens: ['Hải sản'], safetyNotice: 'Đã lọc dị ứng.' },
                        page: 0, size: 24, totalElements: 1, totalPages: 1
                    })
                });
            }
            if (url.includes('/api/v1/discovery/gacha')) {
                return route.fulfill({
                    status: 200,
                    contentType: 'application/json',
                    body: JSON.stringify({
                        status: 'PICKED', poolSize: 1, remainingUnseenCount: 0,
                        dish: {
                            dishKey: 'recipe:1', foodId: 39, recipeId: 1, nameVi: 'Phở bò',
                            imageUrl: null, imageStatus: 'PLACEHOLDER_FALLBACK', mealTypes: ['BREAKFAST', 'LUNCH'],
                            cuisineCategory: 'NOODLE_SOUP', ingredientCoverageStatus: 'COMPLETE',
                            cookHomeAvailable: true, eatOutAvailable: true, effectiveRegion: 'DN_PILOT',
                            costData: { status: 'ESTIMATED', minVnd: 35000, maxVnd: 55000, currency: 'VND' },
                            dishSearchMeta: { canonicalDishName: 'Phở bò', searchAliases: ['phở bò'], discoveryIntent: 'EXACT_POPULAR_DISH', googleMapsSearchUrl: 'https://www.google.com/maps/search/?api=1&query=pho' }
                        },
                        allergyContext: { hasActiveAllergies: true, excludedAllergens: ['Hải sản'], safetyNotice: 'Đã lọc theo dị ứng.' }
                    })
                });
            }
            return route.fulfill({ status: 200, contentType: 'application/json', body: '{}' });
        });

        await page.addInitScript(() => {
            window.localStorage.setItem('foodai-token', 'test-token');
        });
        await page.goto(baseUrl, { waitUntil: 'domcontentloaded' });
        await page.waitForSelector('[data-action="discovery"]', { timeout: 6000 });

        await page.click('[data-action="discovery"]');
        await page.waitForSelector('.discovery-gacha-card');
        await page.waitForSelector('.discovery-disclaimer-banner');
        await page.waitForSelector('.discovery-place-card[data-place-id="overture:c946fd52"]');
        const mockBannerCount = await page.locator('.discovery-mock-banner').count();
        assert.equal(mockBannerCount, 0, 'Mock banner must not appear when real API provider is active');
        const tierText = await page.textContent('.discovery-place-card .tag-source-backed');
        assert.ok(tierText.includes('chưa xác minh hoạt động'), 'SOURCE_BACKED must not claim independent verification');

        // Load more pagination
        await page.click('[data-action="discovery-places-more"]');
        await page.waitForSelector('.discovery-place-card[data-place-id="overture:page2-1"]');
        const placeCardsCount = await page.locator('.discovery-place-card').count();
        assert.equal(placeCardsCount, 2, 'Pagination must append page 2 POI cards');

        // Empty query -> Google Maps fallback
        await page.fill('#discovery-place-q', 'empty');
        await page.click('[data-action="discovery-places-search"]');
        await page.waitForSelector('.empty-state a[href*="google.com/maps"]');

        await page.click('[data-action="gacha-spin"]');
        await page.waitForSelector('.gacha-result-card h3');
        const gachaDish = await page.textContent('.gacha-result-card h3');
        assert.equal(gachaDish.trim(), 'Phở bò');

        // Handoff to Eat Out
        await page.click('.gacha-handoff-actions [data-action="handoff-eat-out"]');
        await page.waitForSelector('.eat-out-selected-card h2');
        const eatOutDish = await page.textContent('.eat-out-selected-card h2');
        assert.equal(eatOutDish.trim(), 'Phở bò');

        // Mobile 390x844 overflow check on #discovery
        await page.setViewportSize({ width: 390, height: 844 });
        await page.evaluate(() => navigate('discovery', false));
        await page.waitForSelector('.discovery-gacha-card');
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
        assert.equal(overflow, false, 'Mobile 390x844 must have zero horizontal overflow');
        assert.equal(errors.length, 0, `Unexpected page errors: ${errors.join('; ')}`);

        console.log('DISCOVERY BROWSER ACCEPTANCE: PASS (Desktop 1280x800 + Mobile 390x844)');
    } catch (err) {
        const diag = await browser.contexts()[0]?.pages()[0]?.evaluate(() => ({
            hash: location.hash,
            toast: document.getElementById('toast-region')?.innerText,
            text: document.body.innerText.slice(0, 200)
        })).catch(() => null);
        console.error('DIAG:', diag, 'ERRORS:', errors);
        throw err;
    } finally {
        await browser.close();
        server.close();
    }
})();
