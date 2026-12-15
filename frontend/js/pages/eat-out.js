// EAT-OUT-02: Dish-based Eat Out discovery panel (Google Maps Universal Search URL).
window.FoodAIEatOutPage = (() => {
    let region = '';
    let error = '';
    let loading = false;

    function setRegion(nextRegion) {
        region = typeof nextRegion === 'string' ? nextRegion : '';
        document.querySelectorAll('[data-eat-out-link]').forEach(link => {
            const dishName = link.dataset.dishName || '';
            link.href = window.FoodAIEatOut.buildGoogleMapsDishSearchUrl({ dishName, region });
        });
    }

    function ensureLoaded() {
        const api = window.FoodAIEatOut;
        if (!api || api.getCachedCatalog() || loading) return;
        loading = true;
        api.loadEatOutPrices()
            .then(() => { error = ''; })
            .catch(err => { error = err?.message || 'Chưa tải được giá tham khảo.'; })
            .finally(() => {
                loading = false;
                if (typeof updateNearbyView === 'function') updateNearbyView();
            });
    }

    function renderPanel() {
        const api = window.FoodAIEatOut;
        if (!api) return '';
        ensureLoaded();
        const catalog = api.getCachedCatalog();
        const items = catalog?.items || [];
        const safeEsc = typeof esc === 'function' ? esc : (v => String(v ?? ''));

        return `<section class="surface surface-pad eat-out-dish-panel" aria-labelledby="eat-out-dish-title">
            <div class="eat-out-header">
                <h2 id="eat-out-dish-title">Ăn ngoài theo món · Mở Google Maps</h2>
                <p>Chọn món bạn muốn ăn và bấm <strong>Eat Out</strong> để Google Maps tìm quán gần bạn (hoặc tại khu vực bạn nhập), hiển thị địa chỉ, đánh giá, giờ mở cửa và chỉ đường.</p>
                <p class="metric-note">Giá ăn ngoài là ước tính tham khảo (<code>ESTIMATED</code>); giá thực tế tại quán có thể thay đổi. FoodAI không tự gửi tọa độ GPS trong luồng này.</p>
            </div>
            <div class="field eat-out-region-field">
                <label for="eat-out-region">Khu vực tìm kiếm (tùy chọn)</label>
                <input id="eat-out-region" type="text" maxlength="100" placeholder="Ví dụ: Hải Châu, Đà Nẵng (để trống để tìm gần bạn)" value="${safeEsc(region)}">
            </div>
            ${error ? `<p role="alert">${safeEsc(error)}</p>` : !catalog ? '<p role="status">Đang tải danh mục món ăn ngoài…</p>' : `
            <div class="nearby-results eat-out-dish-grid">
                ${items.map(item => {
                    const url = api.buildGoogleMapsDishSearchUrl({ dishName: item.nameVi, region });
                    const priceText = api.formatEatOutPriceRange(item);
                    const badge = item.verificationStatus === 'VERIFIED' ? 'Đã xác minh' : 'Ước tính tham khảo';
                    return `<article class="nearby-place eat-out-dish-card" data-food-id="${item.foodId}">
                        <p class="nearby-category">${safeEsc(badge)} · ${safeEsc(item.verificationStatus)}</p>
                        <h3>${safeEsc(item.nameVi)}</h3>
                        <p><strong>${safeEsc(priceText)}</strong></p>
                        <p class="metric-note">Giá thực tế tại quán có thể thay đổi.</p>
                        <div class="nearby-card-actions">
                            <a class="primary-button" data-eat-out-link data-dish-name="${safeEsc(item.nameVi)}" href="${safeEsc(url)}" target="_blank" rel="noopener noreferrer">Eat Out · Tìm trên Google Maps ↗</a>
                        </div>
                    </article>`;
                }).join('')}
            </div>`}
        </section>`;
    }

    return Object.freeze({ renderPanel, setRegion, getRegion: () => region });
})();

function eatOutView() {
    const ic = typeof icon === 'function' ? icon : () => '';
    const selected = typeof state !== 'undefined' ? state.selectedEatOutDish : null;
    const backNav = selected?.backTarget || 'recommendations';
    const header = pageHeading('Ăn ngoài', 'Tìm quán phù hợp cho món ăn bạn đã chọn qua Google Maps hoặc khám phá địa điểm gần đây.', button('Chọn món khác', backNav, 'secondary', 'arrow-left'));

    if (!selected || !selected.dishName) {
        return `<div class="rec-page">${header}${typeof recModeTabs === 'function' ? recModeTabs('eat-out') : ''}<section class="surface surface-pad card-enter">${emptyState('utensils', 'Bạn chưa chọn món ăn ngoài', 'Hãy chọn một món từ Gợi ý bữa ăn hoặc Khám phá để tìm quán phù hợp.', button('Khám phá món ăn', backNav, 'primary', 'chef-hat'))}</section></div>`;
    }

    const parsed = typeof splitDishNameAndMeta === 'function'
        ? splitDishNameAndMeta(selected.dishName)
        : { displayName: selected.dishName, searchName: selected.dishName, metaTags: [] };
    const cleanSearchName = (selected.searchName && typeof splitDishNameAndMeta === 'function'
        ? splitDishNameAndMeta(selected.searchName).searchName
        : selected.searchName) || parsed.searchName;
    const eo = window.FoodAIEatOut;
    if (eo && !eo.getCachedCatalog() && typeof eo.loadEatOutPrices === 'function') {
        eo.loadEatOutPrices().then(() => { if (state.view === 'eat-out') render(); }).catch(() => {});
    }
    const cat = eo?.getCachedCatalog?.();
    const entry = (selected.foodId ? eo?.getEatOutPrice?.(selected.foodId, cat) : null)
        || (cat?.items || []).find((i) => i.nameVi.toLowerCase() === parsed.displayName.toLowerCase())
        || null;
    const priceText = entry ? eo.formatEatOutPriceRange(entry) : 'Chưa có dữ liệu giá ăn ngoài tham khảo';
    const queryMeta = eo?.normalizeDishSearchQuery
        ? eo.normalizeDishSearchQuery(cleanSearchName, cat)
        : { queryDish: cleanSearchName, matchType: 'exact' };
    const isExactMatch = Boolean(entry) || queryMeta.matchType === 'exact';
    const searchBadge = isExactMatch ? 'Tìm đúng món phổ biến' : 'Tìm quán có món tương tự';
    const mapsUrl = eo
        ? eo.buildGoogleMapsDishSearchUrl({ dishName: queryMeta.queryDish || cleanSearchName, region: window.FoodAIEatOutPage?.getRegion?.() || '' })
        : `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${queryMeta.queryDish || cleanSearchName} gần đây`)}`;
    const imgUrl = typeof foodImageSrc === 'function'
        ? foodImageSrc({ foodId: selected.foodId, nameVi: parsed.displayName })
        : 'images/food-placeholder.svg';

    return `<div class="rec-page">${header}${typeof recModeTabs === 'function' ? recModeTabs('eat-out') : ''}
        <article class="surface eat-out-selected-card cook-recipe-hero card-enter">
            <div class="eat-out-selected-photo cook-recipe-photo">
                <img src="${esc(imgUrl)}" alt="${esc(parsed.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
            </div>
            <div class="eat-out-selected-body cook-recipe-summary">
                <span class="eyebrow">${ic('map-pin', 13)} MÓN ĐÃ CHỌN ĐỂ ĂN NGOÀI</span>
                <h2>${esc(parsed.displayName)}</h2>
                <div class="chip-group" style="margin:6px 0 10px">
                    <span class="tag">${esc(searchBadge)}</span>
                    ${queryMeta.queryDish ? `<span class="tag">Từ khóa Maps: ${esc(queryMeta.queryDish)}</span>` : ''}
                </div>
                <p class="metric-note">Giá tham khảo: <strong>${esc(priceText)}</strong></p>
                <p class="metric-note">FoodAI chưa xác minh quán cụ thể có phục vụ món này tại thời điểm hiện tại. Hãy kiểm tra thực đơn, đánh giá và giờ mở cửa trực tiếp trên Google Maps.</p>
                <div class="hero-actions" style="margin-top:12px">
                    <a class="primary-button" href="${esc(mapsUrl)}" target="_blank" rel="noopener noreferrer">${ic('external-link', 15)}<span>Tìm trên Google Maps</span></a>
                </div>
            </div>
        </article>
    </div>`;
}
