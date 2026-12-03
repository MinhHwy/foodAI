const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const discovery = require('../js/core/discovery.js');
const gacha = require('../js/core/gacha.js');
const eatOut = require('../js/core/eat-out.js');

const mockFixturePath = path.join(__dirname, '..', 'data', 'discovery-poi-mock.v1.json');
const searchMetaPath = path.join(__dirname, '..', 'data', 'dish-search-meta.v1.json');

test('mock POI fixture is strictly marked isMock=true and omits fake ratings/hours/images', () => {
    const raw = JSON.parse(fs.readFileSync(mockFixturePath, 'utf8'));
    assert.equal(raw.isMock, true);
    assert.ok(Array.isArray(raw.places) && raw.places.length >= 3);
    for (const p of raw.places) {
        assert.equal(p.isMock, true);
        assert.equal(p.sourceAttribution?.license, 'INTERNAL_DEV_ONLY');
        assert.equal(p.optionalFields?.rating, null);
        assert.equal(p.optionalFields?.openingHours, null);
        assert.equal(p.optionalFields?.imageUrl, null);
        assert.equal(p.optionalFields?.menuEvidence, 'NONE');
    }
});

test('production runtime disables MockPoiProvider and returns honest fallback', async () => {
    discovery.resetMockCache();
    const res = await discovery.searchPlaces(
        { q: 'phở', area: 'Hải Châu' },
        { allowMock: false, useMock: true }
    );
    assert.equal(res.isMock, false);
    assert.equal(res.places.length, 0);
    assert.equal(res.unavailableReason, 'LIVE_PROVIDER_PENDING_PHASE_B');
    assert.match(res.googleMapsFallback?.url || '', /^https:\/\/www\.google\.com\/maps\/search\/\?api=1&query=/);
});

test('normalizeCanonicalPoi preserves SOURCE_BACKED attribution sources, sanitizes URLs, and never fabricates optional fields', () => {
    const poi = discovery.normalizeCanonicalPoi({
        id: 'overture:123',
        name: 'Quán Phở <b>Bà Năm</b>',
        canonicalCategory: 'FAST_FOOD',
        dataQualityTier: 'SOURCE_BACKED',
        distanceMeters: 420,
        googleMapsUrl: 'javascript:alert(1)',
        sourceAttribution: {
            sourceName: 'Overture Maps Foundation',
            license: 'MULTIPLE_SOURCE_LICENSES',
            release: '2026-11-18.0',
            checkedAt: null,
            sources: [
                { sourceName: 'meta', recordId: '8680', license: 'CDLA-Permissive-2.0', licenseUrl: 'https://cdla.dev/permissive-2-0/' },
                { sourceName: 'Foursquare', recordId: 'fsq-1', license: 'Apache-2.0', licenseUrl: 'https://www.apache.org/licenses/LICENSE-2.0' }
            ]
        },
        optionalFields: { imageUrl: 'images/pho.png', rating: 4.9, openingHours: '08:00-22:00', menuEvidence: 'INFERRED' }
    });
    assert.equal(poi.dataQualityTier, 'SOURCE_BACKED');
    assert.equal(poi.sourceAttribution.sources.length, 2);
    assert.equal(poi.optionalFields.imageUrl, null);
    assert.equal(poi.optionalFields.rating, null);
    assert.equal(poi.optionalFields.openingHours, null);
    assert.equal(poi.optionalFields.menuEvidence, 'NONE');
    assert.match(poi.googleMapsUrl, /^https:\/\/www\.google\.com\/maps\/search\/\?api=1&query=/);
});

test('normalizeVietnamese folds diacritics and đ/Đ consistently with Backend Contract v2', () => {
    assert.equal(discovery.normalizeVietnamese('Quán Phở Bà Năm (Hải Châu)'), 'quan pho ba nam');
    assert.equal(discovery.normalizeVietnamese('Đà Nẵng'), 'da nang');
});

test('searchPlaces uses live placesApi and handles 503 PROVIDER_UNAVAILABLE with Google Maps fallback', async () => {
    const liveRes = await discovery.searchPlaces(
        { q: 'phở', category: 'RESTAURANT', consent: true, lat: 16.05, lon: 108.2, limit: 20 },
        {
            placesApi: async params => {
                assert.equal(params.consent, true);
                assert.equal(params.category, 'RESTAURANT');
                return {
                    providerId: 'overture-dn',
                    isMock: false,
                    snapshotVersion: '2026-11-18.0',
                    qualityPolicyVersion: 'POI_QA_V1',
                    attributionRequired: true,
                    disclaimer: 'Dữ liệu địa điểm từ Overture Maps Foundation.',
                    places: [{ id: 'overture:1', name: 'Hương Sen', canonicalCategory: 'CAFE', dataQualityTier: 'SOURCE_BACKED' }],
                    pagination: { cursor: null, nextCursor: 'abc', limit: 20, totalApprox: 25, hasMore: true },
                    googleMapsFallback: null
                };
            }
        }
    );
    assert.equal(liveRes.isMock, false);
    assert.equal(liveRes.providerId, 'overture-dn');
    assert.equal(liveRes.pagination.hasMore, true);
    assert.equal(liveRes.pagination.nextCursor, 'abc');

    const unavailRes = await discovery.searchPlaces(
        { q: 'bún bò', area: 'Hải Châu' },
        {
            placesApi: async () => {
                const err = new Error('POI data chưa import.');
                err.status = 503;
                err.code = 'PROVIDER_UNAVAILABLE';
                throw err;
            }
        }
    );
    assert.equal(unavailRes.unavailableReason, 'PROVIDER_UNAVAILABLE');
    assert.equal(unavailRes.places.length, 0);
    assert.equal(unavailRes.googleMapsFallback.label, 'Tìm trên Google Maps');
});

test('gacha controller prevents double-click race and tracks excludeDishKeys', async () => {
    let calls = 0;
    const ctrl = gacha.createGachaController({
        isReducedMotion: () => true,
        spinApi: async payload => {
            calls += 1;
            await new Promise(r => setTimeout(r, 30));
            return {
                status: 'PICKED',
                poolSize: 2,
                remainingUnseenCount: 1,
                dish: { dishKey: `recipe:${calls}`, nameVi: 'Phở bò', cookHomeAvailable: true, eatOutAvailable: true }
            };
        }
    });

    const p1 = ctrl.spin({ mealType: 'LUNCH' });
    const p2 = ctrl.spin({ mealType: 'LUNCH' }); // blocked while SPINNING
    await Promise.all([p1, p2]);
    assert.equal(calls, 1);
    assert.equal(ctrl.getSnapshot().status, 'RESULT');
    assert.deepEqual(ctrl.getSnapshot().excludeDishKeys, ['recipe:1']);
});

test('gacha controller surfaces EMPTY state without relaxing allergy when backend returns NO_ELIGIBLE_DISHES', async () => {
    const ctrl = gacha.createGachaController({
        isReducedMotion: () => true,
        spinApi: async () => ({
            status: 'NO_ELIGIBLE_DISHES',
            poolSize: 0,
            remainingUnseenCount: 0,
            dish: null,
            allergyContext: { hasActiveAllergies: true, safetyNotice: 'Không nới lỏng dị ứng.' }
        })
    });
    const snap = await ctrl.spin({ mealType: 'BREAKFAST' });
    assert.equal(snap.status, 'EMPTY');
    assert.equal(snap.currentDish, null);
    assert.equal(snap.allergyContext.hasActiveAllergies, true);
});

test('eat-out normalizeDishSearchQuery uses dish-search-meta while preserving backward compatibility', () => {
    const meta = JSON.parse(fs.readFileSync(searchMetaPath, 'utf8'));
    eatOut.setDishSearchMeta(meta);
    const res1 = eatOut.normalizeDishSearchQuery('Canh rau dền nấu tôm');
    assert.equal(res1.matchType, 'similar');
    assert.equal(res1.queryDish, 'cơm gia đình');

    const res2 = eatOut.normalizeDishSearchQuery('Phở bò');
    assert.equal(res2.matchType, 'exact');
    assert.equal(res2.queryDish, 'Phở bò');
    eatOut.setDishSearchMeta(null);
});
