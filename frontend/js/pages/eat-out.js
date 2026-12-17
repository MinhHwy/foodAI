// Personalized Nutrition-Driven Eat Out Recommendations & Dish-to-Place Workspace (Phase B).
// Reuses backend-authoritative POST /api/v1/recommendations/eat-out (active HITL catalog,
// user health goals, today's consumed calories/macros, allergies, preferences, reference budgets)
// and seamlessly transitions into FoodAIUnifiedLocation for real in-app place search & map.

// Preserve legacy FoodAIEatOutPage helper contract for backward-compatible callers/tests.
window.FoodAIEatOutPage = (() => {
    let region = '';
    const safeEsc = (v) => (typeof esc === 'function' ? esc(v) : String(v ?? ''));
    return Object.freeze({
        setRegion(next) { region = typeof next === 'string' ? next : ''; },
        getRegion: () => region,
        renderPanel() {
            const eo = typeof window !== 'undefined' ? window.FoodAIEatOut : null;
            const cat = eo?.getCachedCatalog?.();
            const items = Array.isArray(cat?.items) ? cat.items : [];
            if (!items.length) return '';
            return `<section class="eat-out-legacy-panel">
                <p class="metric-note">Giá thực tế tại quán có thể thay đổi theo khu vực và thời điểm.</p>
                <div class="next-meal-grid">${items.map((item) => {
                    const priceText = typeof eo.formatEatOutPriceRange === 'function' ? eo.formatEatOutPriceRange(item) : '';
                    const url = typeof eo.buildGoogleMapsDishSearchUrl === 'function'
                        ? eo.buildGoogleMapsDishSearchUrl({ dishName: item.nameVi, region })
                        : 'https://www.google.com/maps';
                    return `<article class="dish-card"><h3>${safeEsc(item.nameVi)}</h3><p>${safeEsc(priceText)} · ${safeEsc(item.verificationStatus || 'ESTIMATED')}</p><a href="${safeEsc(url)}" target="_blank" rel="noopener noreferrer">Tìm trên Google Maps ↗</a></article>`;
                }).join('')}</div>
            </section>`;
        }
    });
})();

window.FoodAIEatOutWorkspace = (() => {
    const ws = {
        token: null,
        mealType: '',
        maxBudgetVnd: '',
        offset: 0,
        loading: false,
        loadedOnce: false,
        error: '',
        result: null,
        selectedDishForPlaces: null,
        effectiveDate: null,
        requestId: 0,
        controller: null
    };

    function safeEsc(v) {
        return typeof esc === 'function' ? esc(v) : String(v ?? '');
    }

    function safeIcon(name, size = 15) {
        return typeof icon === 'function' ? icon(name, size) : '';
    }

    function fmtExactVal(v) {
        if (typeof formatExactNutrition === 'function') {
            if (v == null || v === '' || !Number.isFinite(Number(v))) return null;
            return formatExactNutrition(v);
        }
        if (v == null || v === '' || !Number.isFinite(Number(v))) return null;
        const rounded = Math.round((Number(v) + Number.EPSILON) * 100) / 100;
        return new Intl.NumberFormat('vi-VN', { minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(rounded);
    }

    function fmtShortDateVi(iso) {
        if (typeof formatViDateShort === 'function') return formatViDateShort(iso);
        const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || '').trim());
        return m ? `${m[3]}/${m[2]}/${m[1]}` : String(iso || '');
    }

    function fmtKcal(v, nullFallback = 'Chưa thiết lập') {
        const txt = fmtExactVal(v);
        return txt == null ? nullFallback : `${txt} kcal`;
    }

    function fmtGram(v, nullFallback = '—') {
        const txt = fmtExactVal(v);
        return txt == null ? nullFallback : `${txt} g`;
    }

    function fmtPriceRange(p) {
        if (!p || !Number.isFinite(Number(p.min)) || !Number.isFinite(Number(p.max))) {
            return 'Chưa có giá tham khảo';
        }
        return `${Math.round(Number(p.min)).toLocaleString('vi-VN')}–${Math.round(Number(p.max)).toLocaleString('vi-VN')} đ`;
    }

    function invalidate() {
        ws.controller?.abort?.();
        ws.controller = null;
        ws.loading = false;
        ws.loadedOnce = false;
        ws.result = null;
        ws.effectiveDate = null;
        ws.error = '';
        ws.offset = 0;
    }

    function resetSession() {
        invalidate();
        ws.token = null;
        ws.mealType = '';
        ws.maxBudgetVnd = '';
        ws.selectedDishForPlaces = null;
    }

    async function loadRecommendations({ keepOffset = false, dateOverride = null } = {}) {
        const curToken = typeof getToken === 'function' ? getToken() : null;
        if (!curToken) return;
        ws.token = curToken;
        if (!keepOffset) ws.offset = 0;

        ws.controller?.abort?.();
        const controller = typeof AbortController === 'function' ? new AbortController() : null;
        ws.controller = controller;
        const reqId = ++ws.requestId;
        ws.loading = true;
        ws.error = '';
        if (typeof state !== 'undefined' && state.view === 'eat-out' && typeof render === 'function') render();

        try {
            const effDate = dateOverride || (typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : null);
            const payload = {
                ...(effDate ? { date: effDate } : {}),
                ...(ws.mealType ? { mealType: ws.mealType } : {}),
                ...(ws.maxBudgetVnd && Number(ws.maxBudgetVnd) > 0 ? { maxBudgetVnd: Number(ws.maxBudgetVnd) } : {}),
                offset: ws.offset,
                limit: 6
            };
            const res = await eatOutRecommendApi.recommend(payload, controller ? { signal: controller.signal } : {});
            if (reqId !== ws.requestId) return;
            ws.result = res;
            ws.effectiveDate = res?.context?.effectiveDate || res?.context?.localDate || effDate || null;
            ws.loadedOnce = true;
        } catch (err) {
            if (reqId !== ws.requestId || err?.name === 'AbortError' || err?.kind === 'abort') return;
            ws.error = err?.message || 'Không tải được gợi ý món ăn ngoài lúc này.';
        } finally {
            if (reqId === ws.requestId) {
                ws.loading = false;
                ws.controller = null;
                if (typeof state !== 'undefined' && state.view === 'eat-out' && typeof render === 'function') render();
            }
        }
    }

    function ensureLoaded() {
        const curToken = typeof getToken === 'function' ? getToken() : null;
        if (ws.token !== curToken) {
            invalidate();
            ws.token = curToken;
        }
        const effDate = typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : null;
        if (ws.loadedOnce && effDate && ws.effectiveDate && ws.effectiveDate !== effDate) {
            invalidate();
        }
        if (typeof state !== 'undefined' && state.selectedEatOutDish && !ws.selectedDishForPlaces) {
            const d = state.selectedEatOutDish;
            selectDishForPlaceSearch({
                foodId: d.foodId || null,
                dishNameVi: d.dishName || d.searchName || 'Món đã chọn',
                variantNameVi: d.variantNameVi || d.dishName || '',
                portionLabelVi: d.portionLabelVi || '',
                kcalText: d.kcalText || '',
                priceText: d.priceText || '',
                searchKeyword: d.searchName || d.dishName || '',
                categoryHint: d.categoryHint || 'ALL'
            }, false);
            state.selectedEatOutDish = null;
        }
        if (!ws.loadedOnce && !ws.loading && curToken) {
            void loadRecommendations();
        }
    }

    function selectDishForPlaceSearch(dishInfo, scrollToFinder = true) {
        ws.selectedDishForPlaces = dishInfo;
        window.FoodAIUnifiedLocation?.setDishContext?.('eat-out', dishInfo, true);
        if (typeof render === 'function') render();
        if (scrollToFinder && typeof document !== 'undefined') {
            setTimeout(() => {
                document.getElementById('eat-out-place-finder')?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
            }, 60);
        }
    }

    function renderNutritionSummary(ctx, mealLabel) {
        if (!ctx) return '';
        const goalLabels = {
            LOSE: 'Giảm cân an toàn',
            WEIGHT_LOSS: 'Giảm cân an toàn',
            MAINTAIN: 'Duy trì cân nặng',
            MAINTENANCE: 'Duy trì cân nặng',
            GAIN: 'Tăng cân / Tăng cơ',
            WEIGHT_GAIN: 'Tăng cân / Tăng cơ'
        };
        const effDate = ctx.effectiveDate || ctx.localDate || ws.effectiveDate || '';
        const todayIso = ctx.todayDate || (typeof localDateInputValue === 'function' ? localDateInputValue() : effDate);
        const isToday = ctx.isToday != null ? Boolean(ctx.isToday) : (!effDate || !todayIso || effDate === todayIso);
        const effDateLabel = effDate ? fmtShortDateVi(effDate) : '';
        const todayDateLabel = todayIso ? fmtShortDateVi(todayIso) : 'hôm nay';
        const diaryDateVal = typeof state !== 'undefined' && typeof state?.diaryDate === 'string' ? state.diaryDate : '';
        const hasDiaryDateMismatch = Boolean(diaryDateVal && effDate && diaryDateVal !== effDate);

        const isExceeded = ctx.calorieBudgetState === 'TARGET_EXCEEDED' || (ctx.exceededCaloriesKcal != null && Number(ctx.exceededCaloriesKcal) > 0);
        const stateTone = isExceeded ? 'notice-warn' : 'notice-info';

        const remLabel = !ctx.goalConfigured
            ? 'Chưa đặt mục tiêu'
            : isExceeded
                ? `Đã vượt ${fmtKcal(ctx.exceededCaloriesKcal)}`
                : ctx.remainingCaloriesKcal != null
                    ? fmtKcal(ctx.remainingCaloriesKcal)
                    : (ctx.diaryCompleteness === 'UNKNOWN' ? 'Chưa rõ (có món PENDING)' : 'Chưa thiết lập');

        const consumedDisplay = ctx.consumedTodayCaloriesKcal != null
            ? `${fmtKcal(ctx.consumedTodayCaloriesKcal)}${ctx.diaryCompleteness === 'PARTIAL' ? ' (phần đã biết)' : ''}`
            : (ctx.diaryCompleteness === 'UNKNOWN' ? 'Chưa rõ dinh dưỡng (PENDING)' : 'Chưa có dữ liệu');

        const completenessMap = {
            EMPTY: isToday ? 'Chưa ghi bữa nào hôm nay' : `Chưa ghi bữa nào ngày ${effDateLabel}`,
            COMPLETE: `Đầy đủ dữ liệu (${ctx.recordedItemCount} món)`,
            PARTIAL: `Chưa đầy đủ (${ctx.unknownNutritionItemCount}/${ctx.recordedItemCount} món thiếu dinh dưỡng)`,
            UNKNOWN: `Chưa rõ dinh dưỡng (${ctx.unknownNutritionItemCount} món PENDING)`
        };

        const renderMacroPill = (remTitle, excTitle, key) => {
            const cVal = ctx.consumedMacrosG?.[key];
            const tVal = ctx.targetMacrosG?.[key];
            const rVal = ctx.remainingMacrosG?.[key];
            const exceededMacro = cVal != null && tVal != null && Number(cVal) > Number(tVal)
                ? Number(cVal) - Number(tVal)
                : null;
            const cFallback = ctx.diaryCompleteness === 'UNKNOWN' ? 'Chưa rõ' : '—';
            const rFallback = ctx.diaryCompleteness === 'UNKNOWN' ? 'Chưa rõ' : '—';
            return `<div class="eo-macro-pill">
                <span>${safeEsc(exceededMacro != null ? excTitle : remTitle)}</span>
                <strong>${safeEsc(exceededMacro != null ? `Đã vượt ${fmtGram(exceededMacro)}` : fmtGram(rVal, rFallback))}</strong>
                <small>Đã nạp ${safeEsc(fmtGram(cVal, cFallback))} / ${safeEsc(fmtGram(tVal))}</small>
            </div>`;
        };

        const macrosHtml = ctx.goalConfigured && (ctx.remainingMacrosG || ctx.targetMacrosG) ? `<div class="eo-macro-strip">
            ${renderMacroPill('Đạm (Protein) còn cần', 'Đạm (Protein) đã vượt', 'protein')}
            ${renderMacroPill('Tinh bột (Carbs) còn lại', 'Tinh bột (Carbs) đã vượt', 'carbs')}
            ${renderMacroPill('Chất béo (Fat) còn lại', 'Chất béo (Fat) đã vượt', 'fat')}
        </div>` : '';

        const profileBadges = [
            ctx.goalType ? `Mục tiêu: ${goalLabels[ctx.goalType] || ctx.goalType}` : null,
            ctx.containsUnverifiedData ? 'Có dữ liệu ước tính (ESTIMATED)' : null,
            ...(Array.isArray(ctx.declaredAllergies) && ctx.declaredAllergies.length ? [`Loại trừ dị ứng: ${ctx.declaredAllergies.join(', ')}`] : []),
            ...(Array.isArray(ctx.dietaryPreferences) && ctx.dietaryPreferences.length ? [`Khẩu vị: ${ctx.dietaryPreferences.join(', ')}`] : [])
        ].filter(Boolean);

        const dateBarHtml = typeof effectiveRecommendationDate === 'function' && effDate ? `<div class="rec-effective-date-bar" data-rec-date-context="${safeEsc(effDate)}" data-rec-is-today="${isToday}">
            <div class="rec-effective-date-main">
                <span class="tag">${safeIcon('calendar', 13)} <span>Ngày áp dụng gợi ý: <strong>${isToday ? `Hôm nay (${safeEsc(effDateLabel)})` : `${safeEsc(effDateLabel)} (ngày đã chọn)`}</strong></span></span>
                <label class="rec-date-picker-pill" for="eo-effective-date">
                    <span>Đổi ngày:</span>
                    <input id="eo-effective-date" type="date" data-rec-effective-date value="${safeEsc(effDate)}">
                </label>
                ${!isToday ? `<button type="button" class="secondary-button rec-date-btn" data-action="rec-date-today">${safeIcon('rotate-ccw', 13)}<span>Đặt về hôm nay (${safeEsc(todayDateLabel)})</span></button>` : ''}
            </div>
            ${hasDiaryDateMismatch ? `<div class="rec-crossdate-notice">
                <span>${safeIcon('info', 14)} Nhật ký đang chọn ngày <strong>${safeEsc(fmtShortDateVi(diaryDateVal))}</strong>, trong khi gợi ý Ăn ngoài đang tính theo ngày <strong>${safeEsc(effDateLabel)}</strong>.</span>
                <button type="button" class="secondary-button rec-date-btn" data-action="rec-use-diary-date" data-target-date="${safeEsc(diaryDateVal)}">Xem gợi ý theo ngày ${safeEsc(fmtShortDateVi(diaryDateVal))}</button>
            </div>` : ''}
        </div>` : '';

        const eyebrowText = isToday
            ? `NGỮ CẢNH DINH DƯỠNG HÔM NAY (${safeEsc(effDateLabel || ctx.localDate || '')})`
            : `NGỮ CẢNH DINH DƯỠNG NGÀY ĐÃ CHỌN (${safeEsc(effDateLabel || ctx.localDate || '')}) — KHÔNG PHẢI HÔM NAY`;

        return `<section class="surface surface-pad eo-summary-card" aria-label="Tổng hợp dinh dưỡng cho gợi ý ăn ngoài">
            ${dateBarHtml}
            <div class="eo-summary-head">
                <div>
                    <span class="eyebrow">${safeIcon('flame', 13)} ${eyebrowText}</span>
                    <h2>Gợi ý Ăn ngoài cho ${safeEsc(mealLabel || 'Bữa ăn tiếp theo')}</h2>
                </div>
                ${!ctx.goalConfigured
                    ? `<button type="button" class="primary-button" data-action="setup-health">${safeIcon('target', 14)}<span>Thiết lập mục tiêu cá nhân</span></button>`
                    : `<span class="tag">Mục tiêu bữa gợi ý: ~${safeEsc(fmtKcal(ctx.targetMealCaloriesKcal))}</span>`}
            </div>

            <div class="eo-kpi-grid">
                <div class="eo-kpi-box">
                    <span>Mục tiêu ngày</span>
                    <strong>${safeEsc(ctx.goalConfigured ? fmtKcal(ctx.targetDailyCaloriesKcal) : 'Chưa thiết lập')}</strong>
                    <small>${safeEsc(ctx.goalConfigured ? (goalLabels[ctx.goalType] || 'Theo hồ sơ cá nhân') : 'Đang dùng mốc tham khảo chung')}</small>
                </div>
                <div class="eo-kpi-box">
                    <span>${safeEsc(isToday ? 'Đã tiêu thụ hôm nay' : `Đã tiêu thụ ngày ${effDateLabel}`)}</span>
                    <strong>${safeEsc(consumedDisplay)}</strong>
                    <small>${safeEsc(completenessMap[ctx.diaryCompleteness] || '')}</small>
                </div>
                <div class="eo-kpi-box ${isExceeded ? 'is-warn' : 'is-highlight'}">
                    <span>Ngân sách năng lượng còn lại</span>
                    <strong>${safeEsc(remLabel)}</strong>
                    <small>${isExceeded ? 'Ưu tiên khẩu phần nhỏ, cân bằng' : (isToday ? 'Tính tự động từ nhật ký hôm nay' : `Tính từ nhật ký ngày ${safeEsc(effDateLabel)}`)}</small>
                </div>
            </div>

            ${macrosHtml}

            ${profileBadges.length ? `<div class="chip-group" style="margin-top:10px">${profileBadges.map(b => `<span class="tag">${safeEsc(b)}</span>`).join('')}</div>` : ''}

            <div class="notice ${stateTone}" style="margin-top:10px">${safeEsc(ctx.guidanceMessageVi || '')}</div>
        </section>`;
    }

    function renderDishCard(d) {
        const photo = typeof foodImageSrc === 'function'
            ? foodImageSrc({ foodId: d.foodId, nameVi: d.baseFoodNameVi || d.variantNameVi })
            : 'images/food-placeholder.svg';
        const priceText = fmtPriceRange(d.referencePriceVnd);
        const kcalText = `${fmtKcal(d.caloriesKcal)} (P ${fmtGram(d.proteinG)} · C ${fmtGram(d.carbsG)} · F ${fmtGram(d.fatG)})`;
        const isSelected = ws.selectedDishForPlaces && ws.selectedDishForPlaces.variantId === d.variantId && ws.selectedDishForPlaces.portionKey === d.portionKey;
        const qualityBadge = d.dataQuality === 'VERIFIED' ? 'Đã xác minh (VERIFIED)' : 'Ước tính (ESTIMATED)';

        return `<article class="dish-card eo-rec-card ${isSelected ? 'is-selected' : ''}" data-eo-variant-id="${d.variantId}">
            <div class="bento-dish-photo">
                <img src="${safeEsc(photo)}" alt="${safeEsc(d.variantNameVi)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
            </div>
            <div class="dish-card-inner">
                <div class="chip-group">
                    <span class="tag">${safeEsc(d.baseFoodNameVi)}</span>
                    <span class="tag">${safeEsc(qualityBadge)}</span>
                </div>
                <h3>${safeEsc(d.variantNameVi)}</h3>
                <p class="eo-portion-line">Khẩu phần gợi ý: <strong>${safeEsc(d.portionLabelVi)} (${safeEsc(fmtGram(d.portionGrams))})</strong></p>
                <div class="eo-macro-mini">
                    <strong>${safeEsc(fmtKcal(d.caloriesKcal))}</strong>
                    <span>Đạm ${safeEsc(fmtGram(d.proteinG))}</span>
                    <span>Tinh bột ${safeEsc(fmtGram(d.carbsG))}</span>
                    <span>Béo ${safeEsc(fmtGram(d.fatG))}</span>
                </div>
                <p class="metric-note">Giá ăn ngoài tham khảo: <strong>${safeEsc(priceText)}</strong></p>
                <div class="rec-match-reasons">
                    <strong>Vì sao phù hợp với bạn lúc này</strong>
                    <ul>${(d.reasons || []).slice(0, 3).map(r => `<li>${safeEsc(r)}</li>`).join('')}</ul>
                </div>
                <div class="dish-card-actions">
                    <button type="button" class="primary-button"
                        data-action="eo-find-places"
                        data-food-id="${d.foodId}"
                        data-variant-id="${d.variantId}"
                        data-dish-name="${safeEsc(d.baseFoodNameVi)}"
                        data-variant-name="${safeEsc(d.variantNameVi)}"
                        data-portion-key="${safeEsc(d.portionKey || '')}"
                        data-portion-label="${safeEsc(`${d.portionLabelVi} (${fmtGram(d.portionGrams)})`)}"
                        data-kcal-text="${safeEsc(kcalText)}"
                        data-price-text="${safeEsc(priceText)}"
                        data-search-kw="${safeEsc(d.placeSearchKeyword || d.baseFoodNameVi)}"
                        data-cat-hint="${safeEsc(d.placeCategoryHint || 'ALL')}">
                        ${safeIcon('map-pin', 15)}<span>${isSelected ? 'Đang tìm quán bên dưới' : 'Tìm quán phù hợp'}</span>
                    </button>
                </div>
            </div>
        </article>`;
    }

    function renderView() {
        ensureLoaded();
        const res = ws.result;
        const ctx = res?.context;
        const recs = res?.recommendations || [];
        const budgetPresets = [35000, 50000, 100000];

        const modeTabsHtml = `<div class="nm-compact-header" style="margin-bottom:14px">
            <div class="rec-mode-tabs" role="tablist" aria-label="Chế độ gợi ý">
                <button type="button" class="chip" data-action="recommendations">${safeIcon('sparkles', 14)}<span>Gợi ý món</span></button>
                <button type="button" class="chip" data-action="cook-home">${safeIcon('chef-hat', 14)}<span>Nấu tại nhà</span></button>
                <button type="button" class="chip is-selected" data-action="eat-out">${safeIcon('utensils', 14)}<span>Ăn ngoài</span></button>
            </div>
            <div class="chip-group nm-budget-chips">
                <span class="metric-note">Ngân sách ăn ngoài:</span>
                ${budgetPresets.map(b => `<button type="button" class="chip ${Number(ws.maxBudgetVnd) === b ? 'is-selected' : ''}" data-action="eo-budget-preset" data-budget="${b}">≤ ${b / 1000}k</button>`).join('')}
                <button type="button" class="chip ${!ws.maxBudgetVnd ? 'is-selected' : ''}" data-action="eo-budget-preset" data-budget="">Tất cả</button>
            </div>
        </div>`;

        const filterToolbarHtml = `<div class="surface surface-pad eo-filter-bar">
            <div class="eo-filter-controls">
                <label class="discovery-field">
                    <span>Bữa ăn cần gợi ý</span>
                    <select id="eo-meal-type">
                        <option value="" ${!ws.mealType ? 'selected' : ''}>Tự động theo giờ hiện tại</option>
                        <option value="BREAKFAST" ${ws.mealType === 'BREAKFAST' ? 'selected' : ''}>Bữa sáng</option>
                        <option value="LUNCH" ${ws.mealType === 'LUNCH' ? 'selected' : ''}>Bữa trưa</option>
                        <option value="DINNER" ${ws.mealType === 'DINNER' ? 'selected' : ''}>Bữa tối</option>
                        <option value="SNACK" ${ws.mealType === 'SNACK' ? 'selected' : ''}>Bữa phụ</option>
                    </select>
                </label>
                <label class="discovery-field">
                    <span>Ngân sách tối đa (VND)</span>
                    <input id="eo-budget-input" type="number" min="1000" max="100000000" step="1000" placeholder="Không giới hạn" value="${safeEsc(ws.maxBudgetVnd)}">
                </label>
                <div class="eo-filter-btns">
                    <button type="button" class="primary-button" data-action="eo-apply-filters" ${ws.loading ? 'disabled' : ''}>${safeIcon('sliders-horizontal', 14)}<span>Áp dụng</span></button>
                    ${(res?.totalEligibleCount || 0) > 3 ? `<button type="button" class="secondary-button" data-action="eo-rotate" ${ws.loading ? 'disabled' : ''}>${safeIcon('shuffle', 14)}<span>Đổi món khác</span></button>` : ''}
                </div>
            </div>
            <p class="metric-note" style="margin-top:8px">Danh sách gợi ý hoạt động độc lập, không yêu cầu quyền định vị. FoodAI chỉ hỏi vị trí hoặc khu vực khi bạn chọn một món để tìm quán.</p>
        </div>`;

        let dishesSection = '';
        if (ws.loading && !res) {
            dishesSection = `<div class="next-meal-grid" aria-busy="true">${typeof skeletonCard === 'function' ? `${skeletonCard(3)}${skeletonCard(3)}${skeletonCard(3)}` : '<p>Đang phân tích mục tiêu dinh dưỡng và danh mục món ăn…</p>'}</div>`;
        } else if (ws.error) {
            dishesSection = `<div class="surface surface-pad" role="alert"><p><strong>${safeEsc(ws.error)}</strong></p><button type="button" class="secondary-button" data-action="eo-apply-filters">Thử lại</button></div>`;
        } else if (!recs.length) {
            dishesSection = `<div class="surface surface-pad">${typeof emptyState === 'function'
                ? emptyState('utensils', 'Chưa có món ăn ngoài khớp bộ lọc hiện tại', 'Hãy thử nới rộng ngân sách hoặc chọn "Tất cả"; các điều kiện loại trừ dị ứng vẫn được giữ nguyên để bảo vệ bạn.', '<button type="button" class="secondary-button" data-action="eo-reset-filters">Đặt lại ngân sách</button>')
                : '<p>Chưa có món phù hợp.</p>'}</div>`;
        } else {
            dishesSection = `<section aria-label="Danh sách món ăn ngoài phù hợp dinh dưỡng">
                ${res?.allergyDisclaimerVi ? `<div class="notice notice-warn" style="margin-bottom:12px">${safeIcon('shield-alert', 14)} <span>${safeEsc(res.allergyDisclaimerVi)}</span></div>` : ''}
                <div class="next-meal-grid">${recs.map(renderDishCard).join('')}</div>
                ${res?.nutritionDisclaimerVi ? `<p class="metric-note" style="margin-top:10px">${safeEsc(res.nutritionDisclaimerVi)}</p>` : ''}
            </section>`;
        }

        const placeFinderHtml = ws.selectedDishForPlaces && window.FoodAIUnifiedLocation
            ? `<section id="eat-out-place-finder" class="eo-place-finder-section" aria-label="Tìm quán ăn phù hợp cho món đã chọn">
                <div class="section-title" style="margin-bottom:10px">
                    <div>
                        <span class="eyebrow">${safeIcon('compass', 13)} BƯỚC 2 · TÌM QUÁN ĂN TRỰC TIẾP TRONG FOODAI</span>
                        <h2>Địa điểm gợi ý cho "${safeEsc(ws.selectedDishForPlaces.variantNameVi || ws.selectedDishForPlaces.dishNameVi)}"</h2>
                    </div>
                    <button type="button" class="quiet-button" data-action="eo-close-places">Ẩn khung tìm quán</button>
                </div>
                ${window.FoodAIUnifiedLocation.renderWorkspace('eat-out', { hideClearDish: true })}
            </section>`
            : '';

        const heading = typeof pageHeading === 'function'
            ? pageHeading('Gợi ý Ăn ngoài Cá nhân hóa', 'Đề xuất biến thể món ăn và khẩu phần phù hợp mục tiêu calo, macro còn lại trong ngày, rồi tìm quán trực tiếp trên bản đồ.')
            : '<h1>Gợi ý Ăn ngoài Cá nhân hóa</h1>';

        return `<div class="rec-page eat-out-page">
            ${heading}
            <section class="surface surface-pad card-enter">
                ${modeTabsHtml}
                ${renderNutritionSummary(ctx, res?.mealTypeLabelVi)}
                ${filterToolbarHtml}
                <div style="margin-top:14px">${dishesSection}</div>
            </section>
            ${placeFinderHtml}
        </div>`;
    }

    async function handleAction(action, target) {
        if (action === 'eo-budget-preset') {
            ws.maxBudgetVnd = target.dataset.budget || '';
            await loadRecommendations({ keepOffset: false });
            return true;
        }
        if (action === 'eo-apply-filters') {
            if (typeof document !== 'undefined') {
                ws.mealType = document.getElementById('eo-meal-type')?.value || '';
                ws.maxBudgetVnd = document.getElementById('eo-budget-input')?.value?.trim() || '';
            }
            await loadRecommendations({ keepOffset: false });
            return true;
        }
        if (action === 'eo-reset-filters') {
            ws.maxBudgetVnd = '';
            ws.mealType = '';
            await loadRecommendations({ keepOffset: false });
            return true;
        }
        if (action === 'eo-rotate') {
            ws.offset = (ws.offset || 0) + 3;
            await loadRecommendations({ keepOffset: true });
            return true;
        }
        if (action === 'eo-find-places') {
            const d = target.dataset;
            selectDishForPlaceSearch({
                foodId: d.foodId ? Number(d.foodId) : null,
                variantId: d.variantId ? Number(d.variantId) : null,
                dishNameVi: d.dishName || '',
                variantNameVi: d.variantName || d.dishName || '',
                portionKey: d.portionKey || '',
                portionLabelVi: d.portionLabel || '',
                kcalText: d.kcalText || '',
                priceText: d.priceText || '',
                searchKeyword: d.searchKw || d.dishName || '',
                categoryHint: d.catHint || 'ALL'
            }, true);
            return true;
        }
        if (action === 'eo-close-places') {
            ws.selectedDishForPlaces = null;
            window.FoodAIUnifiedLocation?.clearDishContext?.('eat-out');
            if (typeof render === 'function') render();
            return true;
        }
        return false;
    }

    return Object.freeze({
        renderView,
        invalidate,
        resetSession,
        loadRecommendations,
        selectDishForPlaceSearch,
        handleAction,
        getState: () => ws
    });
})();

function eatOutView() {
    return window.FoodAIEatOutWorkspace.renderView();
}
