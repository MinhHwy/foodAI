// EAT-OUT-02: Food First, Location Second via Google Maps Universal Search URL.
// No Google Maps API key, no Geoapify calls, no automatic GPS coordinates.
(function (root) {
    const GOOGLE_MAPS_SEARCH_BASE = 'https://www.google.com/maps/search/?api=1&query=';

    function normalizeText(value) {
        return typeof value === 'string'
            ? value.replace(/\[[^\]]+\]/g, ' ').trim().replace(/\s+/g, ' ')
            : '';
    }

    let cachedSearchMeta = null;

    function normalizeDishSearchQuery(dishName, catalog = null) {
        const raw = normalizeText(dishName);
        if (!raw) return { queryDish: '', matchType: 'exact' };
        const hasParenOrClause = /\([^)]*\)|,/.test(raw);
        let cleaned = raw
            .replace(/\([^)]*\)/g, ' ')
            .replace(/,.*$/, '')
            .replace(/\s+/g, ' ')
            .trim();
        if (!cleaned) return { queryDish: '', matchType: 'exact' };

        const lower = cleaned.toLowerCase();
        const metaEntry = (cachedSearchMeta?.entries || []).find(
            e => normalizeText(e.name).toLowerCase() === lower
        );
        if (metaEntry) {
            return { queryDish: metaEntry.queryDish, matchType: metaEntry.matchType || 'exact' };
        }

        const activeCatalog = catalog || cachedCatalog;
        const exactItem = (activeCatalog?.items || []).find(i => normalizeText(i.nameVi).toLowerCase() === lower);
        if (exactItem) {
            return { queryDish: exactItem.nameVi, matchType: 'exact' };
        }

        const familyMarkerRe = /\s+(?:nấu kiểu|kiểu miền|kiểu bắc|kiểu nam|kiểu huế|gia đình|công thức|tại nhà|ít đường|ít dầu|không đường|chay kiểu|với\s+|cùng\s+|kèm\s+)/i;
        const markerMatch = familyMarkerRe.exec(cleaned);
        if (markerMatch && markerMatch.index > 0) {
            const core = cleaned.slice(0, markerMatch.index).trim();
            if (core) {
                return { queryDish: core, matchType: 'similar' };
            }
        }

        const mealPrefixRe = /^(?:cơm sáng|bữa sáng|bữa trưa|bữa tối|món sáng|món trưa|món tối)\s+/i;
        if (mealPrefixRe.test(cleaned)) {
            const withoutPrefix = cleaned.replace(mealPrefixRe, '').trim();
            const prefixWords = withoutPrefix.split(' ').filter(Boolean);
            return {
                queryDish: prefixWords.length > 4 ? prefixWords.slice(0, 4).join(' ') : withoutPrefix,
                matchType: 'similar'
            };
        }

        const words = cleaned.split(' ').filter(Boolean);
        if (hasParenOrClause) {
            return { queryDish: words.length > 4 ? words.slice(0, 4).join(' ') : cleaned, matchType: 'similar' };
        }
        if (words.length > 4) {
            return { queryDish: words.slice(0, 4).join(' '), matchType: 'similar' };
        }
        return { queryDish: cleaned, matchType: 'exact' };
    }

    function buildGoogleMapsDishSearchUrl({ dishName = '', region = '' } = {}) {
        const { queryDish } = normalizeDishSearchQuery(dishName);
        const cleanDish = queryDish || normalizeText(dishName);
        const cleanRegion = normalizeText(region);
        let query;
        if (cleanDish && cleanRegion) {
            query = `quán ${cleanDish} ${cleanRegion}`;
        } else if (cleanDish) {
            query = `quán ${cleanDish} gần đây`;
        } else if (cleanRegion) {
            query = `quán ăn ${cleanRegion}`;
        } else {
            query = 'quán ăn gần đây';
        }
        return GOOGLE_MAPS_SEARCH_BASE + encodeURIComponent(query);
    }

    function validateEatOutPriceCatalog(catalog) {
        if (!catalog || typeof catalog !== 'object' || !Array.isArray(catalog.items)) {
            throw new Error('Catalog giá ăn ngoài không hợp lệ.');
        }
        const seenIds = new Set();
        const normalizedItems = catalog.items.map(item => {
            if (!item || !Number.isInteger(item.foodId) || item.foodId <= 0 || seenIds.has(item.foodId)) {
                throw new Error('foodId trong catalog giá ăn ngoài không hợp lệ hoặc bị trùng.');
            }
            seenIds.add(item.foodId);
            const nameVi = normalizeText(item.nameVi);
            if (!nameVi) throw new Error('Thiếu tên món tiếng Việt trong catalog giá ăn ngoài.');
            const min = Number(item.minPriceVnd);
            const max = Number(item.maxPriceVnd);
            const ref = Number(item.referencePriceVnd);
            if (!Number.isFinite(min) || !Number.isFinite(max) || !Number.isFinite(ref) || min < 0 || min > ref || ref > max) {
                throw new Error(`Khoảng giá không hợp lệ cho món ${nameVi}.`);
            }
            if (!['ESTIMATED', 'VERIFIED'].includes(item.verificationStatus)) {
                throw new Error(`Trạng thái xác minh không hợp lệ cho món ${nameVi}.`);
            }
            const basis = normalizeText(item.estimationBasis || item.source);
            if (!basis || !normalizeText(item.servingUnit) || !normalizeText(item.updatedAt)) {
                throw new Error(`Thiếu nguồn/đơn vị/ngày cập nhật cho món ${nameVi}.`);
            }
            return Object.freeze({
                foodId: item.foodId,
                nameVi,
                minPriceVnd: min,
                maxPriceVnd: max,
                referencePriceVnd: ref,
                currency: item.currency || 'VND',
                servingUnit: normalizeText(item.servingUnit),
                region: normalizeText(item.region) || 'VN',
                estimationBasis: basis,
                updatedAt: normalizeText(item.updatedAt),
                verificationStatus: item.verificationStatus
            });
        });
        return Object.freeze({
            schemaVersion: catalog.schemaVersion || 1,
            catalogVersion: normalizeText(catalog.catalogVersion) || '1.0.0',
            items: Object.freeze(normalizedItems)
        });
    }

    function getEatOutPrice(foodId, catalog) {
        if (!catalog || !Array.isArray(catalog.items)) return null;
        return catalog.items.find(item => item.foodId === foodId) || null;
    }

    function formatEatOutPriceRange(entry) {
        if (!entry) return 'Chưa có giá tham khảo';
        const fmt = n => Math.round(n).toLocaleString('vi-VN');
        return `${fmt(entry.minPriceVnd)}–${fmt(entry.maxPriceVnd)} ${entry.currency || 'VND'} / ${entry.servingUnit}`;
    }

    let cachedCatalog = null;
    let loadingPromise = null;

    async function loadEatOutPrices(fetcher = (...args) => fetch(...args)) {
        if (cachedCatalog) return cachedCatalog;
        if (loadingPromise) return loadingPromise;
        loadingPromise = (async () => {
            const response = await fetcher('data/eat-out-prices.v1.json', { credentials: 'omit' });
            if (!response.ok) throw new Error('Không tải được bảng giá ăn ngoài tham khảo.');
            const raw = await response.json();
            cachedCatalog = validateEatOutPriceCatalog(raw);
            return cachedCatalog;
        })();
        try {
            return await loadingPromise;
        } finally {
            loadingPromise = null;
        }
    }

    async function loadDishSearchMeta(fetcher = (...args) => fetch(...args)) {
        if (cachedSearchMeta) return cachedSearchMeta;
        try {
            const response = await fetcher('data/dish-search-meta.v1.json', { credentials: 'omit' });
            if (!response.ok) return null;
            cachedSearchMeta = await response.json();
            return cachedSearchMeta;
        } catch (_) {
            return null;
        }
    }

    const api = Object.freeze({
        normalizeDishSearchQuery,
        buildGoogleMapsDishSearchUrl,
        validateEatOutPriceCatalog,
        getEatOutPrice,
        formatEatOutPriceRange,
        loadEatOutPrices,
        loadDishSearchMeta,
        setDishSearchMeta: meta => { cachedSearchMeta = meta; },
        getCachedCatalog: () => cachedCatalog
    });

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.FoodAIEatOut = api;
    }
})(typeof window !== 'undefined' ? window : globalThis);
