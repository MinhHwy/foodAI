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
