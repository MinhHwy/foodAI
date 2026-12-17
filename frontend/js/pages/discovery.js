// DISCOVERY-POI-INTEGRATION-01: Discovery & Food Gacha Page (Phase B Track B).
// Reuses FoodAILocation, real FoodAI catalog + Overture places APIs, and isolates Mock POI strictly from live runtime.
window.FoodAIDiscoveryPage = (() => {
    const pageState = {
        token: null,
        tab: 'places', // 'places' (real integrated map & POI search) | 'dishes' (catalog & Food Gacha)
        placesLoading: false,
        placesLoadingMore: false,
        placesError: '',
        placesResult: null,
        placesLoadedOnce: false,
        selectedDishContext: null,
        placeQuery: '',
        placeCategory: 'ALL',
        placeRadiusMeters: 2000,
        placeArea: '',
        dishesLoading: false,
        dishesError: '',
        dishesResult: null,
        dishesLoadedOnce: false,
        dishQuery: '',
        dishMealType: 'ALL',
        dishMode: 'ALL',
        dishBudgetVnd: '',
        preferredTags: []
    };

    function invalidate() {
        pageState.token = typeof getToken === 'function' ? getToken() : null;
        pageState.placesResult = null;
        pageState.placesLoadedOnce = false;
        pageState.placesError = '';
        pageState.selectedDishContext = null;
        pageState.dishesResult = null;
        pageState.dishesLoadedOnce = false;
        pageState.dishesError = '';
        pageState.preferredTags = [];
        gacha?.reset?.();
        if (typeof window !== 'undefined' && window.FoodAIUnifiedLocation?.resetScope) {
            window.FoodAIUnifiedLocation.resetScope('discovery');
        }
    }

    const gacha = window.FoodAIGacha?.createGachaController({
        spinApi: body => discoveryApi.gacha(body),
        onUpdate: () => {
            if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') {
                render();
            }
        }
    });

    function decodeHtmlEntities(str) {
        return String(str ?? '')
            .replace(/&#x([0-9a-fA-F]+);/g, (_, hex) => {
                const cp = parseInt(hex, 16);
                return Number.isFinite(cp) && cp > 0 && cp <= 0x10FFFF ? String.fromCodePoint(cp) : _;
            })
            .replace(/&#(\d+);/g, (_, dec) => {
                const cp = parseInt(dec, 10);
                return Number.isFinite(cp) && cp > 0 && cp <= 0x10FFFF ? String.fromCodePoint(cp) : _;
            })
            .replace(/&(amp|apos|quot|lt|gt);/g, (_, name) => ({
                amp: '&',
                apos: "'",
                quot: '"',
                lt: '<',
                gt: '>'
            })[name] || _);
    }

    function safeEsc(val) {
        const decoded = decodeHtmlEntities(val);
        return typeof esc === 'function' ? esc(decoded) : decoded;
    }

    function safeIcon(name, size = 16) {
        return typeof icon === 'function' ? icon(name, size) : '';
    }

    function formatCostRange(costData) {
        if (!costData || costData.status === 'UNKNOWN' || costData.minVnd == null || costData.maxVnd == null) {
            return 'Chưa có dữ liệu giá';
        }
        const fmt = n => Math.round(Number(n)).toLocaleString('vi-VN');
        const label = costData.status === 'ESTIMATED' ? 'Ước tính' : costData.status === 'PARTIAL' ? 'Ước tính một phần' : 'Tham khảo';
        return `${label}: ${fmt(costData.minVnd)}–${fmt(costData.maxVnd)} đ`;
    }

    function categoryLabel(cat) {
        const map = {
            RESTAURANT: 'Nhà hàng / Quán ăn',
            CAFE: 'Cà phê & Đồ uống',
            FAST_FOOD: 'Thức ăn nhanh',
            FOOD_COURT: 'Khu ẩm thực',
            NOODLE_SHOP: 'Quán bún / phở / mì',
            RICE_SHOP: 'Quán cơm',
            STREET_FOOD: 'Bánh & Ăn nhẹ',
            GROCERY_MARKET: 'Chợ / Siêu thị'
        };
        return map[cat] || 'Địa điểm ăn uống';
    }

    function categoryIcon(cat) {
        if (cat === 'CAFE') return 'coffee';
        if (cat === 'NOODLE_SHOP') return 'soup';
        if (cat === 'GROCERY_MARKET') return 'shopping-basket';
        return 'utensils';
    }

    async function loadPlaces({ resetError = true, cursor = null, append = false } = {}) {
        if (resetError) pageState.placesError = '';
        if (append) pageState.placesLoadingMore = true;
        else pageState.placesLoading = true;
        if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') render();

        try {
            const loc = window.FoodAILocation?.getSnapshot?.();
            const hasGps = loc?.status === 'success' && Boolean(loc.position);
            const dishQ = pageState.selectedDishContext?.queryDish || '';
            const res = await window.FoodAIDiscovery.searchPlaces({
                q: dishQ ? '' : pageState.placeQuery,
                dishQuery: dishQ,
                category: pageState.placeCategory,
                area: pageState.placeArea,
                lat: hasGps ? loc.position.latitude : null,
                lon: hasGps ? loc.position.longitude : null,
                radiusMeters: pageState.placeRadiusMeters,
                consent: hasGps,
                cursor,
                limit: 20
            });
            if (append && pageState.placesResult && Array.isArray(pageState.placesResult.places)) {
                pageState.placesResult = {
                    ...res,
                    places: [...pageState.placesResult.places, ...(res.places || [])]
                };
            } else {
                pageState.placesResult = res;
            }
            pageState.placesLoadedOnce = true;
        } catch (err) {
            const code = err?.code || err?.error || '';
            if (code === 'STALE_CURSOR' || String(err?.message || '').includes('STALE_CURSOR')) {
                pageState.placesError = 'Danh sách địa điểm vừa được cập nhật. Vui lòng bấm Thử lại để tải từ trang đầu.';
                if (pageState.placesResult?.pagination) {
                    pageState.placesResult = {
                        ...pageState.placesResult,
                        pagination: { ...pageState.placesResult.pagination, nextCursor: null, hasMore: false }
                    };
                }
            } else {
                pageState.placesError = err?.message || 'Không tải được danh sách địa điểm.';
            }
        } finally {
            pageState.placesLoading = false;
            pageState.placesLoadingMore = false;
            if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') render();
        }
    }

    function loadMorePlaces() {
        const nextCursor = pageState.placesResult?.pagination?.nextCursor;
        if (!nextCursor || pageState.placesLoading || pageState.placesLoadingMore) return;
        void loadPlaces({ resetError: true, cursor: nextCursor, append: true });
    }

    async function loadDishes({ resetError = true } = {}) {
        if (resetError) pageState.dishesError = '';
        pageState.dishesLoading = true;
        if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') render();

        try {
            const res = await discoveryApi.feed({
                q: pageState.dishQuery,
                mealType: pageState.dishMealType,
                mode: pageState.dishMode,
                maxBudgetVnd: pageState.dishBudgetVnd ? Number(pageState.dishBudgetVnd) : null,
                page: 0,
                size: 24
            });
            pageState.dishesResult = res;
            pageState.dishesLoadedOnce = true;
        } catch (err) {
            pageState.dishesError = err?.message || 'Không tải được danh mục món ăn.';
        } finally {
            pageState.dishesLoading = false;
            if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') render();
        }
    }

    function ensureInitialLoad() {
        const hasUnifiedWidget = typeof window !== 'undefined' && typeof window.FoodAIUnifiedLocation?.renderWorkspace === 'function';
        if (!hasUnifiedWidget && !pageState.placesLoadedOnce && !pageState.placesLoading) {
            void loadPlaces({ resetError: false });
        }
        const curToken = typeof getToken === 'function' ? getToken() : null;
        if (pageState.token !== curToken) {
            invalidate();
        }
        if (!pageState.dishesLoadedOnce && !pageState.dishesLoading) {
            void loadDishes({ resetError: false });
        }
    }

    function spinGacha() {
        if (!gacha) return;
        const snap = gacha.getSnapshot();
        if (snap.status === 'SPINNING') return;
        void gacha.spin({
            mealType: pageState.dishMealType,
            mode: pageState.dishMode,
            maxBudgetVnd: pageState.dishBudgetVnd ? Number(pageState.dishBudgetVnd) : null,
            preferredTags: pageState.preferredTags
        });
    }

    function togglePreferredTag(tag) {
        const idx = pageState.preferredTags.indexOf(tag);
        if (idx >= 0) pageState.preferredTags.splice(idx, 1);
        else pageState.preferredTags.push(tag);
        if (typeof render === 'function') render();
    }

    function setTab(tab) {
        pageState.tab = tab === 'dishes' ? 'dishes' : 'places';
        if (typeof render === 'function') render();
    }

    function setPlaceFilters(next = {}, triggerLoad = false) {
        if (typeof next.q === 'string') {
            pageState.placeQuery = next.q.trim();
            if (triggerLoad && pageState.placeQuery) {
                pageState.selectedDishContext = null;
                pageState.dishQuery = '';
            }
        }
        if (typeof next.category === 'string') pageState.placeCategory = next.category;
        if (Number.isFinite(next.radiusMeters)) pageState.placeRadiusMeters = next.radiusMeters;
        if (typeof next.area === 'string') pageState.placeArea = next.area;
        if (triggerLoad) void loadPlaces();
    }

    function setDishFilters(next = {}, triggerLoad = false) {
        if (typeof next.q === 'string') pageState.dishQuery = next.q;
        if (typeof next.mealType === 'string') pageState.dishMealType = next.mealType;
        if (typeof next.mode === 'string') pageState.dishMode = next.mode;
        if (typeof next.budgetVnd === 'string') pageState.dishBudgetVnd = next.budgetVnd;
        if (triggerLoad) void loadDishes();
    }

    function findPlacesForDish(queryDish, context = {}) {
        const q = String(queryDish || context.dishName || '').trim();
        pageState.tab = 'places';
        pageState.placeQuery = '';
        pageState.selectedDishContext = q ? {
            foodId: context.foodId || null,
            dishName: context.dishName || q,
            queryDish: q,
            backTarget: context.backTarget || 'discovery',
            effectiveRegion: context.effectiveRegion || ''
        } : null;
        if (typeof window !== 'undefined' && typeof window.FoodAIUnifiedLocation?.setDishContext === 'function') {
            window.FoodAIUnifiedLocation.setDishContext('discovery', q ? {
                foodId: context.foodId || null,
                dishNameVi: context.dishName || q,
                searchKeyword: q
            } : null);
        } else {
            void loadPlaces();
        }
        if (typeof render === 'function') render();
    }

    function renderAllergyGuard() {
        const profile = typeof state !== 'undefined' ? state.me?.profile : null;
        const allergies = Array.isArray(profile?.allergies) ? profile.allergies : [];
        const hasAllergies = profile?.allergyDeclarationStatus === 'HAS_ALLERGIES' || allergies.length > 0;
        const chips = ['Món nước', 'Cơm', 'Ăn nhẹ'];

        const allergyLabelsText = allergies.map(a => a.label || a.allergenLabel || a.key || a.allergenKey).filter(Boolean).join(', ');

        return `<details class="surface surface-pad discovery-guard-card discovery-guard-compact" aria-label="Bộ lọc an toàn dị ứng và sở thích">
            <summary class="discovery-guard-summary">
                <span>${safeIcon('shield-alert', 14)} ${hasAllergies ? `Đang lọc dị ứng (${safeEsc(allergyLabelsText || 'Đã khai báo')})` : 'Bộ lọc dị ứng &amp; khẩu vị'}</span>
                <span class="metric-note">${pageState.preferredTags.length ? `${pageState.preferredTags.length} sở thích đang bật` : 'Tùy chỉnh'}</span>
            </summary>
            <div class="discovery-guard-body">
                ${hasAllergies
                    ? `<p class="discovery-allergy-lock"><strong>Đang loại trừ theo hồ sơ:</strong> ${safeEsc(allergyLabelsText || 'Đã khai báo dị ứng')}</p>
                       <p class="metric-note">Food Gacha chỉ chọn món có đủ dữ liệu thành phần. FoodAI không tuyên bố an toàn tuyệt đối.</p>`
                    : `<p class="metric-note">Chưa khai báo dị ứng thực phẩm. <button type="button" class="text-button" data-action="profile">Cập nhật ở Hồ sơ</button></p>`}
                <div class="discovery-pref-wrap">
                    <span class="metric-note">Ưu tiên khẩu vị phiên này:</span>
                    <div class="chip-list" role="group" aria-label="Sở thích khẩu vị">
                        ${chips.map(tag => {
                            const active = pageState.preferredTags.includes(tag);
                            return `<button type="button" class="chip-button ${active ? 'is-active' : ''}" data-action="gacha-pref-tag" data-tag="${safeEsc(tag)}" aria-pressed="${active}">${safeEsc(tag)}</button>`;
                        }).join('')}
                    </div>
                </div>
            </div>
        </details>`;
    }

    function renderGachaSpotlight() {
        const snap = gacha ? gacha.getSnapshot() : { status: 'IDLE' };
        const spinning = snap.status === 'SPINNING';
        const dish = snap.currentDish;
        const imgUrl = dish?.imageUrl || (dish && typeof foodImageSrc === 'function' ? foodImageSrc({ foodId: dish.foodId, nameVi: dish.nameVi }) : 'images/food-placeholder.svg');

        let bodyHtml = '';
        if (spinning) {
            bodyHtml = `<div class="gacha-reel" aria-busy="true" role="status">
                <div class="gacha-reel-track">
                    <div class="gacha-reel-item">${safeIcon('sparkles', 20)}<span>Đang chọn món hợp khẩu vị…</span></div>
                    <div class="gacha-reel-item">${safeIcon('utensils', 20)}<span>Kiểm tra điều kiện dị ứng…</span></div>
                    <div class="gacha-reel-item">${safeIcon('soup', 20)}<span>Sắp có gợi ý cho bạn!</span></div>
                </div>
            </div>`;
        } else if (snap.status === 'RESULT' && dish) {
            const safeSearch = dish.dishSearchMeta?.searchAliases?.[0] || dish.nameVi;
            bodyHtml = `<div class="gacha-result-card">
                <div class="gacha-result-media">
                    <img src="${safeEsc(imgUrl)}" alt="${safeEsc(dish.nameVi)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
                </div>
                <div class="gacha-result-body">
                    <div class="chip-list">
                        <span class="tag">${safeEsc(formatCostRange(dish.costData))}</span>
                        <span class="tag">${dish.ingredientCoverageStatus === 'COMPLETE' ? 'Đủ dữ liệu thành phần' : 'Dữ liệu thành phần cơ bản'}</span>
                    </div>
                    <h3>${safeEsc(dish.nameVi)}</h3>
                    ${snap.allergyContext?.safetyNotice ? `<p class="metric-note">${safeEsc(snap.allergyContext.safetyNotice)}</p>` : ''}
                    <div class="gacha-handoff-actions">
                        ${dish.cookHomeAvailable ? `<button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${dish.foodId || ''}" data-recipe-id="${dish.recipeId || ''}" data-dish-name="${safeEsc(dish.nameVi)}">${safeIcon('chef-hat', 15)}<span>Nấu tại nhà</span></button>` : ''}
                        <button type="button" class="secondary-button" data-action="discovery-find-dish-places" data-query-dish="${safeEsc(safeSearch)}" data-food-id="${dish.foodId || ''}" data-dish-name="${safeEsc(dish.nameVi)}">${safeIcon('map-pin', 15)}<span>Tìm quán ăn</span></button>
                    </div>
                </div>
            </div>`;
        } else if (snap.status === 'EMPTY') {
            bodyHtml = `<div class="gacha-empty" role="status">
                ${safeIcon('search-x', 24)}
                <p><strong>Chưa tìm thấy món phù hợp bộ lọc hiện tại</strong></p>
                <p class="metric-note">${safeEsc(snap.allergyContext?.safetyNotice || 'Thử nới ngân sách hoặc chọn "Tất cả" bữa ăn; FoodAI không nới lỏng điều kiện dị ứng.')}</p>
                <button type="button" class="secondary-button" data-action="discovery-reset-dish-filters">Đặt lại bộ lọc món</button>
            </div>`;
        } else if (snap.status === 'ERROR') {
            bodyHtml = `<div class="gacha-empty" role="alert">
                <p><strong>${safeEsc(snap.error)}</strong></p>
                <button type="button" class="secondary-button" data-action="gacha-spin">Thử lại</button>
            </div>`;
        } else {
            bodyHtml = `<div class="gacha-idle">
                <p>Bấm quay để chọn nhanh 1 món ngẫu nhiên phù hợp khẩu vị và hồ sơ của bạn.</p>
            </div>`;
        }

        return `<section class="surface surface-pad discovery-gacha-card" aria-labelledby="gacha-title">
            <div class="discovery-gacha-head">
                <div>
                    <span class="eyebrow">${safeIcon('dices', 14)} FOOD GACHA</span>
                    <h2 id="gacha-title">Hôm nay ăn gì?</h2>
                </div>
                <button type="button" class="primary-button gacha-spin-btn" data-action="gacha-spin" ${spinning ? 'disabled' : ''}>
                    ${safeIcon('sparkles', 16)}<span>${spinning ? 'Đang quay…' : snap.status === 'RESULT' ? 'Quay lại món khác' : 'Quay món ngẫu nhiên'}</span>
                </button>
            </div>
            <div id="gacha-stage" class="gacha-stage" data-gacha-status="${safeEsc(snap.status)}">
                ${bodyHtml}
            </div>
        </section>`;
    }

    function matchTypeBadge(matchType) {
        if (!matchType) return '';
        const labels = {
            NAME_MATCH: 'Khớp tên quán',
            FAMILY_MATCH: 'Cùng dòng món',
            CATEGORY_MATCH: 'Cùng danh mục'
        };
        const text = labels[matchType] || '';
        if (!text) return '';
        return `<span class="tag discovery-match-tag">${safeEsc(text)}</span>`;
    }

    function renderPlacesAttributionFooter(places, res) {
        const sourcesMap = new Map();
        let release = res?.snapshotVersion || '';
        for (const p of places) {
            const attr = p?.sourceAttribution;
            if (!release && attr?.release) release = attr.release;
            for (const s of (attr?.sources || [])) {
                if (s?.sourceName && !sourcesMap.has(s.sourceName)) {
                    sourcesMap.set(s.sourceName, s);
                }
            }
        }
        const chips = Array.from(sourcesMap.values()).map(s => {
            const label = s.license ? `${s.sourceName} (${s.license})` : s.sourceName;
            if (s.licenseUrl) {
                return `<a class="discovery-attribution-chip" href="${safeEsc(s.licenseUrl)}" target="_blank" rel="noopener noreferrer">${safeEsc(label)}</a>`;
            }
            return `<span class="discovery-attribution-chip">${safeEsc(label)}</span>`;
        }).join('');
        return `<footer class="discovery-footer-attribution" aria-label="Nguồn dữ liệu địa điểm">
            <p class="metric-note">Dữ liệu địa điểm từ Overture Maps Foundation${release ? ` (${safeEsc(release)})` : ''} · Vui lòng kiểm tra giờ mở cửa và thực đơn thực tế trên Google Maps.</p>
            ${chips ? `<details class="discovery-attribution-details">
                <summary>Xem chi tiết nguồn &amp; giấy phép dữ liệu</summary>
                <div class="discovery-attribution-sources">${chips}</div>
            </details>` : ''}
        </footer>`;
    }

    function renderSelectedDishPlacesBanner() {
        const ctx = pageState.selectedDishContext;
        if (!ctx) return '';
        const eo = typeof window !== 'undefined' ? window.FoodAIEatOut : null;
        if (eo && !eo.getCachedCatalog?.() && typeof eo.loadEatOutPrices === 'function') {
            eo.loadEatOutPrices().then(() => { if (typeof state !== 'undefined' && state.view === 'discovery' && typeof render === 'function') render(); }).catch(() => {});
        }
        const cat = eo?.getCachedCatalog?.();
        const entry = (ctx.foodId ? eo?.getEatOutPrice?.(ctx.foodId, cat) : null) || eo?.getEatOutPriceByName?.(ctx.dishName, cat);
        const priceNote = entry ? `Giá ăn ngoài tham khảo: ${eo.formatEatOutPriceRange(entry)} (ước tính)` : 'Chưa có bảng giá ăn ngoài tham khảo cho món này';
        const mapsUrl = eo?.buildGoogleMapsDishSearchUrl?.({ dishName: ctx.queryDish || ctx.dishName, region: ctx.effectiveRegion || '' })
            || window.FoodAIDiscovery?.buildGoogleMapsPlaceSearchUrl({ query: ctx.queryDish || ctx.dishName, area: pageState.placeArea })
            || 'https://www.google.com/maps';
        return `<div class="surface surface-pad discovery-dish-context-banner" role="region" aria-label="Ngữ cảnh tìm quán theo món">
            <div class="discovery-dish-context-main">
                <div>
                    <span class="eyebrow">${safeIcon('utensils', 13)} ĐANG TÌM QUÁN CHO MÓN</span>
                    <h3>${safeEsc(ctx.dishName)}</h3>
                    <p class="metric-note">${safeEsc(priceNote)}</p>
                </div>
                <div class="discovery-actions-row">
                    <a class="primary-button" href="${safeEsc(mapsUrl)}" target="_blank" rel="noopener noreferrer">${safeIcon('external-link', 15)}<span>Mở Google Maps</span></a>
                    <button type="button" class="secondary-button" data-action="discovery-clear-dish-context">Xem tất cả quán</button>
                </div>
            </div>
        </div>`;
    }

    function renderPlacesTab() {
        if (typeof window !== 'undefined' && typeof window.FoodAIUnifiedLocation?.renderWorkspace === 'function') {
            return `<section class="discovery-tab-panel" aria-label="Khám phá địa điểm ăn uống">
                ${window.FoodAIUnifiedLocation.renderWorkspace('discovery')}
            </section>`;
        }
        const loc = window.FoodAILocation?.getSnapshot?.() || { status: 'idle', position: null, error: null };
        const busyLoc = loc.status === 'requesting';
        const hasGps = loc.status === 'success' && Boolean(loc.position);
        const res = pageState.placesResult;
        const places = res?.places || [];
        const pagination = res?.pagination || { hasMore: false, nextCursor: null, totalApprox: places.length };
        const fallbackMapsUrl = res?.googleMapsFallback?.url
            || window.FoodAIDiscovery?.buildGoogleMapsPlaceSearchUrl({
                query: pageState.placeQuery,
                area: pageState.placeArea
            })
            || 'https://www.google.com/maps/search/?api=1&query=qu%C3%A1n+%C4%83n+g%E1%BA%A7n+%C4%91%C3%A2y';
        const fallbackMapsLabel = res?.googleMapsFallback?.label || 'Tìm trên Google Maps';

        let locationBanner = '';
        if (loc.status === 'error' && loc.error) {
            const msg = typeof LOCATION_MESSAGES !== 'undefined' && LOCATION_MESSAGES[loc.error]
                ? LOCATION_MESSAGES[loc.error]
                : 'Chưa lấy được vị trí hiện tại.';
            locationBanner = `<p class="metric-note" role="status">${safeEsc(msg)} Bạn có thể nhập khu vực thủ công hoặc tìm trực tiếp trên Google Maps.</p>`;
        } else if (hasGps) {
            locationBanner = `<p class="metric-note" role="status">Đã nhận vị trí tạm (±${Math.ceil(loc.position.accuracy)} m, tự xóa sau tối đa 5 phút) · Lọc trong bán kính ≤ ${pageState.placeRadiusMeters.toLocaleString('vi-VN')} m.</p>`;
        } else {
            locationBanner = `<p class="metric-note">Phạm vi dữ liệu thí điểm: Đà Nẵng · Chưa bật vị trí nên chưa lọc theo bán kính — bấm "Dùng vị trí của tôi", nhập khu vực hoặc mở trang Địa điểm gần tôi.</p>`;
        }

        let resultsHtml = '';
        if (pageState.placesLoading) {
            resultsHtml = `<div class="discovery-grid" aria-busy="true" role="status">
                ${[1, 2, 3, 4].map(() => `<article class="surface surface-pad discovery-skeleton"><div class="skel-line w60"></div><div class="skel-line w90"></div><div class="skel-line w40"></div></article>`).join('')}
            </div>`;
        } else if (pageState.placesError) {
            resultsHtml = `<div class="surface surface-pad" role="alert">
                <p><strong>${safeEsc(pageState.placesError)}</strong></p>
                <p class="metric-note" style="margin:6px 0 12px">Dữ liệu địa điểm tĩnh Overture chưa được nạp trong môi trường phát triển hiện tại. Bạn có thể chuyển sang trang Địa điểm gần tôi (bản đồ &amp; tìm cửa hàng thực phẩm) hoặc mở Google Maps.</p>
                <div class="discovery-actions-row">
                    <button type="button" class="primary-button" data-action="nearby">${safeIcon('map-pin', 15)}<span>Mở Địa điểm gần tôi</span></button>
                    <a class="secondary-button" href="${safeEsc(fallbackMapsUrl)}" target="_blank" rel="noopener noreferrer">${safeEsc(fallbackMapsLabel)} ↗</a>
                    <button type="button" class="quiet-button" data-action="discovery-places-retry">Thử lại</button>
                </div>
            </div>`;
        } else if (res?.unavailableReason === 'PROVIDER_UNAVAILABLE' || res?.unavailableReason === 'LIVE_PROVIDER_PENDING_PHASE_B') {
            resultsHtml = `<div class="surface surface-pad">
                ${typeof emptyState === 'function'
                    ? emptyState('map-pin', 'Nguồn địa điểm trực tiếp chưa sẵn sàng', res.disclaimer || 'Bạn có thể tìm quán ăn trực tiếp trên Google Maps theo tên món hoặc khu vực.', `<a class="primary-button" href="${safeEsc(fallbackMapsUrl)}" target="_blank" rel="noopener noreferrer">${safeEsc(fallbackMapsLabel)} ↗</a>`)
                    : `<p>${safeEsc(res.disclaimer)}</p>`}
            </div>`;
        } else if (!places.length) {
            resultsHtml = `<div class="surface surface-pad">
                ${typeof emptyState === 'function'
                    ? emptyState('compass', 'Không tìm thấy địa điểm phù hợp', 'Thử xóa bớt bộ lọc, đổi khu vực hoặc tìm trực tiếp trên Google Maps.', `<div class="discovery-actions-row"><button type="button" class="secondary-button" data-action="discovery-places-reset">Đặt lại bộ lọc</button><a class="primary-button" href="${safeEsc(fallbackMapsUrl)}" target="_blank" rel="noopener noreferrer">${safeEsc(fallbackMapsLabel)} ↗</a></div>`)
                    : '<p>Không tìm thấy địa điểm.</p>'}
            </div>`;
        } else {
            resultsHtml = `<div class="discovery-grid">
                ${places.map(p => `<article class="surface surface-pad discovery-place-card" data-place-id="${safeEsc(p.id)}">
                    <div class="discovery-place-top">
                        <span class="tag">${safeIcon(categoryIcon(p.canonicalCategory), 13)} ${safeEsc(categoryLabel(p.canonicalCategory))}</span>
                        ${p.isMock ? '<span class="tag tag-mock">Dữ liệu mẫu</span>' : matchTypeBadge(p.matchType)}
                    </div>
                    <h3>${safeEsc(p.name)}</h3>
                    <p class="metric-note">${safeEsc(p.address || p.areaLabel || 'Đà Nẵng · Chưa có địa chỉ chi tiết')}</p>
                    ${Number.isFinite(p.distanceMeters) ? `<p class="discovery-distance">Cách ~${Math.round(p.distanceMeters).toLocaleString('vi-VN')} m (đường chim bay)</p>` : ''}
                    ${p.matchDisclaimer ? `<p class="metric-note discovery-match-disclaimer">${safeEsc(p.matchDisclaimer)}</p>` : ''}
                    <div class="discovery-card-cta">
                        <a class="primary-button" href="${safeEsc(p.googleMapsUrl)}" target="_blank" rel="noopener noreferrer">${safeIcon('external-link', 15)}<span>Mở Google Maps</span></a>
                    </div>
                </article>`).join('')}
            </div>
            <div class="discovery-pagination-bar">
                <span class="metric-note">Hiển thị ${places.length}${Number.isFinite(pagination.totalApprox) && pagination.totalApprox > 0 ? ` / ~${pagination.totalApprox.toLocaleString('vi-VN')}` : ''} địa điểm</span>
                ${pagination.hasMore && pagination.nextCursor ? `<button type="button" class="secondary-button" data-action="discovery-places-more" ${pageState.placesLoadingMore ? 'disabled' : ''}>${pageState.placesLoadingMore ? 'Đang tải thêm…' : 'Xem thêm địa điểm'}</button>` : ''}
            </div>
            ${renderPlacesAttributionFooter(places, res)}`;
        }

        const disclaimerHtml = res?.isMock
            ? `<div class="discovery-mock-banner" role="note">${safeIcon('info', 16)} <span>${safeEsc(res.disclaimer)}</span></div>`
            : (res?.disclaimer ? `<div class="discovery-disclaimer-banner" role="note">${safeIcon('info', 16)} <span>${safeEsc(res.disclaimer)}</span></div>` : '');

        return `<section class="discovery-tab-panel" aria-label="Khám phá địa điểm ăn uống">
            ${renderSelectedDishPlacesBanner()}
            ${disclaimerHtml}
            <div class="surface surface-pad discovery-filter-bar">
                <div class="discovery-filter-row">
                    <label class="discovery-field"><span>Tìm tên quán / nhóm món</span><input id="discovery-place-q" type="search" maxlength="100" placeholder="Ví dụ: phở, cơm, cà phê..." value="${safeEsc(pageState.placeQuery)}"></label>
                    <label class="discovery-field"><span>Danh mục</span><select id="discovery-place-category">
                        <option value="ALL" ${pageState.placeCategory === 'ALL' ? 'selected' : ''}>Tất cả danh mục</option>
                        <option value="RESTAURANT" ${pageState.placeCategory === 'RESTAURANT' ? 'selected' : ''}>Nhà hàng / Quán ăn</option>
                        <option value="CAFE" ${pageState.placeCategory === 'CAFE' ? 'selected' : ''}>Cà phê &amp; Đồ uống</option>
                        <option value="FAST_FOOD" ${pageState.placeCategory === 'FAST_FOOD' ? 'selected' : ''}>Thức ăn nhanh</option>
                        <option value="FOOD_COURT" ${pageState.placeCategory === 'FOOD_COURT' ? 'selected' : ''}>Khu ẩm thực</option>
                        <option value="NOODLE_SHOP" ${pageState.placeCategory === 'NOODLE_SHOP' ? 'selected' : ''}>Quán bún / phở / mì</option>
                        <option value="RICE_SHOP" ${pageState.placeCategory === 'RICE_SHOP' ? 'selected' : ''}>Quán cơm</option>
                        <option value="STREET_FOOD" ${pageState.placeCategory === 'STREET_FOOD' ? 'selected' : ''}>Bánh &amp; Ăn nhẹ</option>
                    </select></label>
                    <label class="discovery-field"><span>Bán kính (khi bật GPS)</span><select id="discovery-place-radius">
                        ${[500, 1000, 2000, 3000, 5000].map(r => `<option value="${r}" ${pageState.placeRadiusMeters === r ? 'selected' : ''}>≤ ${r.toLocaleString('vi-VN')} m</option>`).join('')}
                    </select></label>
                </div>
                <div class="discovery-filter-row discovery-location-bar">
                    <label class="discovery-field"><span>Khu vực (tùy chọn)</span><input id="discovery-place-area" type="text" maxlength="100" placeholder="Ví dụ: Hải Châu, Đà Nẵng" value="${safeEsc(pageState.placeArea)}"></label>
                    <div class="discovery-actions-row">
                        <button type="button" class="secondary-button" data-action="discovery-locate" ${busyLoc ? 'disabled' : ''}>${safeIcon('locate-fixed', 15)}<span>${busyLoc ? 'Đang lấy vị trí…' : hasGps ? 'Cập nhật vị trí' : 'Dùng vị trí của tôi'}</span></button>
                        <button type="button" class="primary-button" data-action="discovery-places-search">${safeIcon('search', 15)}<span>Tìm địa điểm</span></button>
                    </div>
                </div>
                ${locationBanner}
            </div>
            ${resultsHtml}
        </section>`;
    }

    function renderDishesTab() {
        const res = pageState.dishesResult;
        const items = res?.items || [];

        let listHtml = '';
        if (pageState.dishesLoading) {
            listHtml = `<div class="discovery-grid" aria-busy="true" role="status">
                ${[1, 2, 3, 4].map(() => `<article class="surface surface-pad discovery-skeleton"><div class="skel-line w60"></div><div class="skel-line w90"></div></article>`).join('')}
            </div>`;
        } else if (pageState.dishesError) {
            listHtml = `<div class="surface surface-pad" role="alert"><p><strong>${safeEsc(pageState.dishesError)}</strong></p><button type="button" class="secondary-button" data-action="discovery-dishes-retry">Thử lại</button></div>`;
        } else if (!items.length) {
            listHtml = `<div class="surface surface-pad">${typeof emptyState === 'function' ? emptyState('utensils', 'Không có món ăn phù hợp bộ lọc', 'Hãy thử đặt lại bộ lọc bữa ăn hoặc ngân sách.', '<button type="button" class="secondary-button" data-action="discovery-reset-dish-filters">Đặt lại bộ lọc</button>') : '<p>Không có món phù hợp.</p>'}</div>`;
        } else {
            listHtml = `<div class="discovery-grid">
                ${items.map(d => {
                    const img = d.imageUrl || (typeof foodImageSrc === 'function' ? foodImageSrc({ foodId: d.foodId, nameVi: d.nameVi }) : 'images/food-placeholder.svg');
                    return `<article class="surface discovery-dish-card">
                        <div class="discovery-dish-media"><img src="${safeEsc(img)}" alt="${safeEsc(d.nameVi)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}"></div>
                        <div class="discovery-dish-body">
                            <div class="chip-list"><span class="tag">${safeEsc(formatCostRange(d.costData))}</span></div>
                            <h3>${safeEsc(d.nameVi)}</h3>
                            <div class="discovery-card-cta">
                                ${d.cookHomeAvailable ? `<button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${d.foodId || ''}" data-recipe-id="${d.recipeId || ''}" data-dish-name="${safeEsc(d.nameVi)}">Nấu tại nhà</button>` : ''}
                                <button type="button" class="secondary-button" data-action="discovery-find-dish-places" data-query-dish="${safeEsc(d.dishSearchMeta?.searchAliases?.[0] || d.nameVi)}" data-food-id="${d.foodId || ''}" data-dish-name="${safeEsc(d.nameVi)}">Tìm quán ăn</button>
                            </div>
                        </div>
                    </article>`;
                }).join('')}
            </div>`;
        }

        return `<section class="discovery-tab-panel" aria-label="Khám phá món ăn">
            <div class="surface surface-pad discovery-filter-bar">
                <div class="discovery-filter-row">
                    <label class="discovery-field"><span>Tìm tên món</span><input id="discovery-dish-q" type="search" maxlength="100" placeholder="Ví dụ: phở, cơm gà, canh..." value="${safeEsc(pageState.dishQuery)}"></label>
                    <label class="discovery-field"><span>Bữa ăn</span><select id="discovery-dish-meal">
                        <option value="ALL" ${pageState.dishMealType === 'ALL' ? 'selected' : ''}>Tất cả bữa</option>
                        <option value="BREAKFAST" ${pageState.dishMealType === 'BREAKFAST' ? 'selected' : ''}>Bữa sáng</option>
                        <option value="LUNCH" ${pageState.dishMealType === 'LUNCH' ? 'selected' : ''}>Bữa trưa</option>
                        <option value="DINNER" ${pageState.dishMealType === 'DINNER' ? 'selected' : ''}>Bữa tối</option>
                        <option value="SNACK" ${pageState.dishMealType === 'SNACK' ? 'selected' : ''}>Ăn nhẹ</option>
                    </select></label>
                    <label class="discovery-field"><span>Chế độ</span><select id="discovery-dish-mode">
                        <option value="ALL" ${pageState.dishMode === 'ALL' ? 'selected' : ''}>Tất cả</option>
                        <option value="COOK_HOME" ${pageState.dishMode === 'COOK_HOME' ? 'selected' : ''}>Nấu tại nhà</option>
                        <option value="EAT_OUT" ${pageState.dishMode === 'EAT_OUT' ? 'selected' : ''}>Ăn ngoài</option>
                    </select></label>
                    <label class="discovery-field"><span>Ngân sách tối đa</span><select id="discovery-dish-budget">
                        <option value="" ${!pageState.dishBudgetVnd ? 'selected' : ''}>Không giới hạn</option>
                        <option value="30000" ${pageState.dishBudgetVnd === '30000' ? 'selected' : ''}>≤ 30.000 đ</option>
                        <option value="50000" ${pageState.dishBudgetVnd === '50000' ? 'selected' : ''}>≤ 50.000 đ</option>
                        <option value="100000" ${pageState.dishBudgetVnd === '100000' ? 'selected' : ''}>≤ 100.000 đ</option>
                    </select></label>
                    <button type="button" class="primary-button" data-action="discovery-dishes-search">${safeIcon('search', 15)}<span>Lọc món</span></button>
                </div>
            </div>
            ${listHtml}
        </section>`;
    }

    function renderView() {
        ensureInitialLoad();
        const header = typeof pageHeading === 'function'
            ? pageHeading('Khám phá', 'Khám phá địa điểm ăn uống quanh bạn hoặc thử Food Gacha để chọn nhanh món hợp khẩu vị.')
            : '<h1>Khám phá</h1>';

        return `<div class="rec-page discovery-page">
            ${header}
            <div class="discovery-bento-hero">
                ${renderGachaSpotlight()}
                ${renderAllergyGuard()}
            </div>
            <div class="discovery-tabs" role="tablist" aria-label="Chế độ khám phá">
                <button type="button" role="tab" aria-selected="${pageState.tab === 'dishes'}" class="discovery-tab-btn ${pageState.tab === 'dishes' ? 'is-active' : ''}" data-action="discovery-tab" data-tab="dishes">${safeIcon('utensils', 16)}<span>Khám phá món ăn</span></button>
                <button type="button" role="tab" aria-selected="${pageState.tab === 'places'}" class="discovery-tab-btn ${pageState.tab === 'places' ? 'is-active' : ''}" data-action="discovery-tab" data-tab="places">${safeIcon('map-pin', 16)}<span>Địa điểm ăn uống</span></button>
            </div>
            ${pageState.tab === 'places' ? renderPlacesTab() : renderDishesTab()}
        </div>`;
    }

    return Object.freeze({
        renderView,
        loadPlaces,
        loadMorePlaces,
        loadDishes,
        spinGacha,
        togglePreferredTag,
        setTab,
        setPlaceFilters,
        setDishFilters,
        findPlacesForDish,
        invalidate,
        clearDishContext: () => {
            pageState.selectedDishContext = null;
            pageState.dishQuery = '';
            pageState.placeQuery = '';
            if (typeof window !== 'undefined' && typeof window.FoodAIUnifiedLocation?.setDishContext === 'function') {
                window.FoodAIUnifiedLocation.setDishContext('discovery', null);
            } else {
                void loadPlaces();
            }
            if (typeof render === 'function') render();
        },
        resetDishFilters: () => {
            pageState.dishQuery = '';
            pageState.dishMealType = 'ALL';
            pageState.dishMode = 'ALL';
            pageState.dishBudgetVnd = '';
            void loadDishes();
        },
        resetPlaceFilters: () => {
            pageState.placeQuery = '';
            pageState.placeCategory = 'ALL';
            pageState.placeRadiusMeters = 2000;
            pageState.placeArea = '';
            void loadPlaces();
        }
    });
})();

function discoveryView() {
    return window.FoodAIDiscoveryPage.renderView();
}
