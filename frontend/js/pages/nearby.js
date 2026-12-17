const LOCATION_MESSAGES = Object.freeze({
    PERMISSION_DENIED: 'Bạn chưa cho phép truy cập vị trí hoặc trình duyệt đang chặn quyền này. Kiểm tra quyền vị trí trong cài đặt trang rồi bấm thử lại.',
    TIMEOUT: 'Chưa xác định được vị trí trong thời gian chờ. Kiểm tra dịch vụ định vị và thử lại.',
    POSITION_UNAVAILABLE: 'Thiết bị hiện không cung cấp được vị trí. Kiểm tra dịch vụ định vị hoặc kết nối rồi thử lại.',
    UNSUPPORTED: 'Trình duyệt này không hỗ trợ định vị. Hãy dùng trình duyệt có hỗ trợ Geolocation.',
    INSECURE_CONTEXT: 'Định vị cần HTTPS hoặc localhost. Địa chỉ HTTP trong mạng LAN thường không đủ an toàn.',
    INVALID_POSITION: 'Trình duyệt trả về vị trí không hợp lệ. Hãy thử lấy lại vị trí.',
    USER_ACTION_REQUIRED: 'Hãy bấm nút để yêu cầu lấy vị trí.',
    EXPIRED: 'Vị trí tạm đã hết hạn và được xóa. Bạn có thể lấy lại khi cần.'
});

const nearbySlotContent = new WeakMap();

function nearbyPlaceCategory(place) {
    const labels = [
        ['commercial.supermarket', 'Siêu thị'], ['commercial.marketplace', 'Chợ'],
        ['commercial.convenience', 'Cửa hàng tiện lợi'], ['commercial.food_and_drink', 'Cửa hàng thực phẩm'],
        ['catering.restaurant', 'Nhà hàng / quán ăn'], ['catering.cafe', 'Cà phê'], ['catering.fast_food', 'Ăn nhanh']
    ];
    const categories = Array.isArray(place.categories) ? place.categories : [];
    return labels.find(([key]) => categories.some(c => typeof c === 'string' && (c === key || c.startsWith(key + '.'))))?.[1] || 'Chưa rõ loại địa điểm';
}

function nearbyPlaceCard(place, selectedId) {
    const directions = placeDirectionsUrl(place);
    const selected = place.id === selectedId;
    const local = !!place.chain;
    const search = local ? null : placeGoogleSearchUrl(place);
    return `<article class="nearby-place ${selected ? 'is-selected' : ''}" data-place-id="${esc(place.id)}">
        <div class="nearby-place-head">
            <img src="${typeof foodImageSrc === 'function' ? foodImageSrc(place.name || '') : 'images/food-placeholder.svg'}" alt="${esc(place.name || 'Địa điểm')}" class="nearby-place-thumb" loading="lazy">
            <div>
                <p class="nearby-category">${esc(nearbyPlaceCategory(place))}</p>
                <h3>${esc(place.name || 'Địa điểm chưa có tên')}</h3>
                <p class="metric-note">${esc(place.address || 'Chưa có địa chỉ')}</p>
            </div>
        </div>
        ${local ? `<p>Chuỗi: ${esc(place.chain.name)}${place.chain.kind === 'INDEPENDENT' ? ' · Cửa hàng độc lập' : ''}</p><p>Kiểm tra: ${esc(place.checkedAt)}</p>
        <details><summary>Nguồn địa chỉ và tọa độ</summary>${place.sources.map(source => `<p><a href="${esc(source.sourceUrl)}" target="_blank" rel="noopener noreferrer">${esc(source.name)}</a> · ${esc(source.permission.attribution)} · Kiểm tra: ${esc(source.checkedAt)}</p>`).join('')}</details>` : ''}
        ${local ? '' : '<p>Nguồn: Geoapify / OpenStreetMap · Chưa xác minh hoạt động</p>'}
        <p class="nearby-distance">${Number.isFinite(place.distanceMeters) && place.distanceMeters >= 0 ? `Đường chim bay: ${Math.round(place.distanceMeters).toLocaleString('vi-VN')} m` : 'Chưa có dữ liệu khoảng cách'}</p>
        <div class="nearby-card-actions">
            <button class="secondary-button" data-action="nearby-place" data-place-id="${esc(place.id)}" aria-pressed="${selected}">${local ? 'Chọn cửa hàng' : 'Xem trên bản đồ'}</button>
            ${directions ? `<a class="primary-button" href="${esc(directions)}" target="_blank" rel="noopener noreferrer" aria-label="Chỉ đường bằng Google Maps: ${esc(place.name || 'Địa điểm')}">Chỉ đường ↗</a>` : '<span>Chưa có tọa độ hợp lệ để chỉ đường</span>'}
            ${search ? `<a class="secondary-button" href="${esc(search)}" target="_blank" rel="noopener noreferrer">Tìm trên Google Maps ↗</a>` : ''}
        </div>
    </article>`;
}

function nearbyParts() {
    const location = window.FoodAILocation.getSnapshot();
    const nearby = window.FoodAINearby.getSnapshot();
    const local = nearby.mode === 'grocery';
    const busy = location.status === 'requesting';
    const ready = location.status === 'success' && !!location.position;
    const title = busy ? 'Đang xác định vị trí…' : ready ? 'Đã xác định vị trí' : location.status === 'error' ? 'Chưa lấy được vị trí' : 'Chưa yêu cầu vị trí';
    const message = location.error ? LOCATION_MESSAGES[location.error] : ready
        ? `Độ chính xác ước tính: ±${Math.ceil(location.position.accuracy)} m. Vị trí do trình duyệt cung cấp, không bảo đảm là GPS.`
        : busy ? 'Vui lòng chọn quyền truy cập trong thông báo của trình duyệt nếu được hỏi.' : 'FoodAI chỉ yêu cầu quyền khi bạn bấm “Lấy vị trí của tôi”.';
    const status = nearby.status === 'loading' ? 'Đang tìm địa điểm…' : nearby.status === 'empty'
        ? 'Không tìm thấy địa điểm trong vùng đã chọn. Bạn có thể đổi bộ lọc rồi tìm lại.' : nearby.status === 'error'
        ? nearby.error : nearby.status === 'success' ? `Tìm thấy ${nearby.places.length} địa điểm (tối đa 20 kết quả).` : 'Chưa tìm địa điểm.';
    return {
        local,
        enabled: ready && nearby.consent,
        controls: `<div class="nearby-control-heading"><h2>Tìm nơi phù hợp với bạn</h2>
            ${local && nearby.chainId ? `<p class="nearby-chain-context">Đang lọc chuỗi: ${esc(nearby.chainId)}. Không có cửa hàng phù hợp sẽ trả kết quả rỗng; chưa xác minh giá hoặc tồn kho tại chi nhánh.</p>` : ''}
            <div class="nearby-modes" role="group" aria-label="Nhu cầu địa điểm">
                <button class="secondary-button" data-action="nearby-mode" data-mode="grocery" aria-pressed="${nearby.mode === 'grocery'}">${icon('shopping-basket', 18)} Tự nấu · Mua thực phẩm</button>
                <button class="secondary-button" data-action="nearby-mode" data-mode="restaurant" aria-pressed="${nearby.mode === 'restaurant'}">${icon('utensils', 18)} Ăn ngoài · Nhà hàng</button>
            </div></div>
            <div class="nearby-location-row"><div class="nearby-status" role="status" aria-live="polite" aria-atomic="true" data-location-status="${esc(location.status)}"><h3>${esc(title)}</h3><p>${esc(message || '')}</p></div>
            <div class="nearby-actions"><button class="primary-button" data-action="nearby-locate" ${busy ? 'disabled' : ''}>${icon('locate-fixed', 18)} ${ready ? 'Lấy lại vị trí' : 'Lấy vị trí của tôi'}</button>
            <button class="secondary-button" data-action="nearby-clear" ${location.status === 'idle' && !location.error ? 'disabled' : ''}>${busy ? 'Hủy chờ' : 'Xóa vị trí tạm'}</button></div></div>
            <div class="nearby-filters"><label for="nearby-category">Loại địa điểm<select id="nearby-category">${nearbyCategories(nearby.mode).map(([value, label]) => `<option value="${value}" ${nearby.category === value ? 'selected' : ''}>${label}</option>`).join('')}</select></label>
            <label for="nearby-radius">Bán kính<select id="nearby-radius">${[500, 1000, 1500, 3000, 5000].map(value => `<option value="${value}" ${nearby.radiusMeters === value ? 'selected' : ''}>${value.toLocaleString('vi-VN')} m</option>`).join('')}</select></label>
            <button class="primary-button" data-action="nearby-search" ${!ready || !nearby.consent || nearby.status === 'loading' ? 'disabled' : ''}>${nearby.status === 'loading' ? 'Đang tìm…' : 'Tìm địa điểm'}</button></div>
            <label class="nearby-consent"><input id="nearby-consent" type="checkbox" ${nearby.consent ? 'checked' : ''} ${!ready ? 'disabled' : ''}> ${local ? 'Cho phép dùng vị trí tạm ngay trên trình duyệt để lọc cửa hàng & tải bản đồ OpenStreetMap (không gửi tọa độ mua thực phẩm tới máy chủ ngoài).' : 'Cho phép gửi vị trí tạm tới dịch vụ bản đồ Geoapify để tìm quán ăn gần đây & tải bản đồ OpenStreetMap.'}</label>
            <p class="metric-note">Vị trí chỉ được giữ tạm trong tối đa 5 phút và không lưu vào tài khoản. ${ready ? 'Hoặc nhập khu vực khác để tìm trực tiếp trong FoodAI / mở trên Google Maps:' : 'Chưa bật vị trí? Bạn có thể nhập khu vực để tìm trực tiếp trong FoodAI hoặc mở Google Maps:'}</p>
            <div class="nearby-manual-row"><input id="nearby-manual-area" type="text" placeholder="Ví dụ: Hải Châu, Đà Nẵng hoặc Quận 1, TP.HCM"><button type="button" class="primary-button" data-action="nearby-open-area-search">Tìm trực tiếp trong FoodAI</button><a class="secondary-button" id="nearby-manual-link" href="https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(local ? 'siêu thị thực phẩm gần đây' : 'quán ăn gần đây')}" target="_blank" rel="noopener noreferrer">Mở trên Google Maps ↗</a></div>`,
        results: `<h2>Kết quả gần bạn</h2><p role="status" aria-live="polite" data-places-status="${esc(nearby.status)}">${esc(status || '')}</p>
            ${local ? `<p>Danh sách cửa hàng thực phẩm tại Đà Nẵng có thể chưa bao phủ mọi điểm bán; bạn có thể mở thêm trên Google Maps khi cần. Tối đa 20 kết quả theo bán kính đã chọn.</p>${nearby.catalog ? `<p>Phiên bản danh sách: ${esc(nearby.catalog.version)} · Cập nhật: ${esc(nearby.catalog.checkedAt)}</p>` : ''}` : ''}
            ${(nearby.status === 'empty' || nearby.status === 'error') ? `<p><a class="secondary-button" href="https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(local ? 'WinMart Bách Hóa Xanh siêu thị gần đây' : 'quán ăn gần đây')}" target="_blank" rel="noopener noreferrer">Tìm trên Google Maps ↗</a></p>` : ''}
            <div class="nearby-results">${nearby.places.map(p => nearbyPlaceCard(p, nearby.selectedId)).join('')}</div>`,
        availability: ready && nearby.consent ? '' : '<p class="nearby-map-empty">Lấy vị trí và chọn đồng ý để xem bản đồ. Chưa tải bản đồ hoặc gửi tọa độ tới nhà cung cấp.</p>',
        eatOutDish: local ? '' : (
            (typeof state !== 'undefined' && state.selectedEatOutDish?.dishName
                ? (() => {
                    const parsed = typeof splitDishNameAndMeta === 'function'
                        ? splitDishNameAndMeta(state.selectedEatOutDish.dishName)
                        : { displayName: state.selectedEatOutDish.dishName, searchName: state.selectedEatOutDish.dishName };
                    const mapsUrl = window.FoodAIEatOut?.buildGoogleMapsDishSearchUrl?.({ dishName: parsed.searchName })
                        || `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(parsed.searchName + ' gần đây')}`;
                    return `<section class="surface surface-pad next-meal-context" aria-label="Món ăn đang tìm">
                    <div><strong>Đang tìm quán cho món: ${esc(parsed.displayName)}</strong><p class="metric-note">Tìm trên Google Maps hoặc lấy vị trí bên dưới để xem quán ăn gần bạn.</p></div>
                    <div class="dish-card-actions" style="border:0;padding:0;margin:0">
                        <a class="primary-button" href="${esc(mapsUrl)}" target="_blank" rel="noopener noreferrer">Tìm trên Google Maps ↗</a>
                        <button type="button" class="secondary-button" data-action="eat-out">Xem thẻ món</button>
                    </div>
                   </section>`;
                })() : '')
        ),
        attribution: local ? 'Nguồn: catalog local có kiểm tra quyền sử dụng; attribution từng nguồn nằm trên thẻ cửa hàng. Chuỗi không chứng minh giá, tồn kho hoặc khuyến mại tại chi nhánh.' : 'Địa điểm: <a href="https://www.geoapify.com/" target="_blank" rel="noopener noreferrer">Powered by Geoapify</a> · © <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap contributors</a>. Dữ liệu cộng đồng có thể thiếu hoặc đã thay đổi.'
    };
}

function nearbyView() {
    const p = nearbyParts();
    return `<div class="nearby-page">${pageHeading('Địa điểm gần tôi', p.local ? 'Tìm siêu thị và cửa hàng thực phẩm trong catalog local Đà Nẵng, rồi mở chỉ đường khi bạn cần.' : 'Tìm nơi ăn uống, xem bản đồ và mở chỉ đường khi bạn cần.')}
        <section class="surface surface-pad nearby-meal-panel" data-meal-shopping-slot aria-label="Nguyên liệu bữa đã chọn" ${window.FoodAINearby.getSnapshot().mode === 'grocery' ? '' : 'hidden'}>${nearbyMealShoppingPanel()}</section>
        <div data-nearby-slot="eatOutDish">${p.eatOutDish}</div>
        <section class="surface surface-pad nearby-panel" data-nearby-slot="controls">${p.controls}</section>
        <div class="nearby-workspace"><section class="nearby-list-panel" data-nearby-slot="results" aria-label="Danh sách địa điểm">${p.results}</section>
        <section class="nearby-map-panel" aria-label="Bản đồ địa điểm"><div data-nearby-slot="availability">${p.availability}</div>
            <div id="nearby-map" class="nearby-map" aria-label="Bản đồ địa điểm" ${p.enabled ? '' : 'hidden'}></div><p id="nearby-tile-status" role="status"></p></section></div>
        <footer class="nearby-footnotes"><p>Khoảng cách là đường chim bay, không phải quãng đường đi bộ/lái xe. Dữ liệu không xác nhận cửa hàng có nguyên liệu hoặc quán có món cụ thể.</p>
        <p>Google Maps mở ở tab mới khi bạn bấm Chỉ đường hoặc Tìm trên Google Maps; FoodAI không gửi vị trí xuất phát của bạn. Kết quả tìm kiếm không xác nhận địa điểm đang hoạt động. Bạn có thể chọn phương thức di chuyển trong Google Maps.</p>
        <p data-nearby-slot="attribution">${p.attribution}</p></footer></div>`;
}

function updateNearbyView() {
    const root = document.querySelector('.nearby-page');
    if (!root) return false;
    const mealSlot = document.querySelector('[data-meal-shopping-slot]');
    if (mealSlot) {
        mealSlot.hidden = window.FoodAINearby.getSnapshot().mode !== 'grocery';
        const html = nearbyMealShoppingPanel();
        if (nearbySlotContent.get(mealSlot) !== html) { mealSlot.innerHTML = html; nearbySlotContent.set(mealSlot, html); }
    }
    const p = nearbyParts();
    const focused = document.activeElement;
    const focusedId = focused?.id;
    const focusedAction = focused?.dataset?.action;
    const focusedMode = focused?.dataset?.mode;
    const focusedPlace = focused?.dataset?.placeId;
    for (const key of ['eatOutDish', 'controls', 'results', 'availability', 'attribution']) {
        const slot = root.querySelector(`[data-nearby-slot="${key}"]`);
        if (!slot) continue;
        if (nearbySlotContent.get(slot) === p[key]) continue;
        const scrollTop = slot.scrollTop;
        const list = slot.querySelector('.nearby-results');
        const listScroll = list?.scrollTop || 0;
        slot.innerHTML = p[key]; nearbySlotContent.set(slot, p[key]);
        slot.scrollTop = scrollTop;
        const nextList = slot.querySelector('.nearby-results');
        if (nextList) nextList.scrollTop = listScroll;
    }
    const node = document.getElementById('nearby-map');
    root.querySelector('.nearby-workspace')?.classList.toggle('nearby-local', false);
    const panel = root.querySelector('.nearby-map-panel');
    if (panel) panel.hidden = false;
    node.hidden = !p.enabled;
    if (!p.enabled) document.getElementById('nearby-tile-status').textContent = '';
    if (focusedId && !focused.isConnected) document.getElementById(focusedId)?.focus({ preventScroll: true });
    else if (focusedAction && !focused.isConnected) {
        const replacement = [...root.querySelectorAll('[data-action]')].find(el =>
            el.dataset.action === focusedAction && el.dataset.mode === focusedMode && el.dataset.placeId === focusedPlace);
        replacement?.focus({ preventScroll: true });
    }
    window.FoodAINearbyMap?.mount();
    if (window.lucide?.createIcons) window.lucide.createIcons();
    return true;
}

function nearbyMealShoppingPanel() {
    if (window.FoodAINearby.getSnapshot().mode !== 'grocery') return '';
    const cookHandoff = typeof state !== 'undefined' ? state.cookHomeShoppingHandoff : null;
    if (cookHandoff && Array.isArray(cookHandoff.ingredients) && cookHandoff.ingredients.length) {
        const fmtDec = (v) => (typeof formatDecimalVi === 'function' ? formatDecimalVi(v, '', 2) : String(v));
        const ic = typeof icon === 'function' ? icon : () => '';
        const toBuyItems = cookHandoff.ingredients.filter((ing) => Number(ing.toBuyQuantity ?? ing.requiredQuantity) > 0);
        return `<div class="nearby-cook-handoff">
            <div class="section-title" style="margin-bottom:8px">
                <div>
                    <span class="eyebrow">${ic('shopping-basket', 12)} NGUYÊN LIỆU CẦN MUA</span>
                    <h2 style="margin:4px 0 0">${esc(cookHandoff.dishName)}</h2>
                    ${cookHandoff.people ? `<small class="metric-note">Đang tính cho ${esc(cookHandoff.people)} người${toBuyItems.length ? ` · Còn cần mua ${toBuyItems.length} nguyên liệu` : ' · Đã có đủ nguyên liệu tại nhà'}</small>` : ''}
                </div>
                <button type="button" class="secondary-button" data-action="cook-return-recipe" data-recipe-id="${esc(cookHandoff.recipeId || '')}" data-dish-name="${esc(cookHandoff.dishName || '')}">${ic('arrow-left', 14)}<span>Quay lại công thức</span></button>
            </div>
            ${toBuyItems.length ? `<ul class="nearby-handoff-ingredients">
                ${toBuyItems.map((ing) => {
                    const qty = ing.toBuyQuantity != null ? ing.toBuyQuantity : ing.requiredQuantity;
                    const cleanName = typeof splitIngredientPackageName === 'function' ? splitIngredientPackageName(ing.nameVi).displayName : ing.nameVi;
                    const unitVi = typeof formatCookUnitVi === 'function' ? formatCookUnitVi(ing.unit) : String(ing.unit || '').toLowerCase();
                    return `<li><strong>${esc(cleanName)}</strong> · ${esc(fmtDec(qty))} ${esc(unitVi)}</li>`;
                }).join('')}
            </ul>` : '<p class="metric-note">Bạn đã có đủ tất cả nguyên liệu cần dùng cho món này tại nhà.</p>'}
            <p class="metric-note" style="margin-top:8px">Chưa xác minh cửa hàng bán các nguyên liệu này, tồn kho hoặc giá thực tế tại điểm bán.</p>
        </div>`;
    }
    const snapshot = window.FoodAIMealShopping?.getSnapshot();
    const shopping = window.FoodAIMealShopping?.getShoppingSnapshot?.();
    const summary = shopping?.rows.length ? recommendationShoppingSummary(shopping) : '';
    if (shopping?.scope === 'all' && shopping.rows.length) return summary;
    if (!snapshot?.meal) {
        const chooseBtn = typeof button === 'function'
            ? button('Chọn món ăn', 'recommendations', 'primary', 'sparkles')
            : '<button type="button" class="primary-button" data-action="recommendations">Chọn món ăn</button>';
        return `<div class="nearby-empty-grocery">
        <h2>Nguyên liệu cần mua</h2>
        <p>Chưa chọn bữa ăn hoặc món ăn. Hãy chọn một món từ Gợi ý để lấy danh sách nguyên liệu cần mua hoặc tìm cửa hàng thực phẩm gần đây.</p>
        <div class="hero-actions" style="margin-top:10px">${chooseBtn}</div>
    </div>`;
    }
    const meal = snapshot.meal;
    return `${summary}<h2>Nguyên liệu · Bữa ${esc(meal.mealNumber)}</h2>
        <p>Định lượng theo từng món và số khẩu phần trong kết quả đã chọn; không cộng gộp hoặc tính lại theo ô nhập đang sửa.</p>
        <p class="notice">Chưa xác minh cửa hàng bán các nguyên liệu này, tồn kho hoặc giá mua. Giá tham khảo không phải báo giá cửa hàng; không bảo đảm đủ ngân sách hay an toàn dị ứng.</p>
        <p>Trạng thái dữ liệu thực đơn: ${esc(({COMPLETE:'Đầy đủ',PARTIAL:'Chưa đầy đủ',UNKNOWN:'Chưa có dữ liệu'})[snapshot.dataStatus])}. Dinh dưỡng chỉ là ước tính từ nguyên liệu.</p>
        ${snapshot.notices.map(n => `<p>${esc(recommendationNoticeMessages[n] || n)}</p>`).join('')}
        <div class="nearby-meal-dishes">${meal.dishes.map(d => `<article><h3>${esc(d.title)}</h3><p>${esc(d.servings)} khẩu phần</p>
            ${recommendationMetrics(d.metrics)}
            <ul>${d.ingredients.map(i => `<li><strong>${esc(i.name)}</strong>: ${esc(i.quantity)} ${esc(i.unit)} · ${esc(i.state)}
                <details><summary>Nguồn nguyên liệu: ${esc(i.key)}</summary><p>${recommendationSource(i.ingredientSource)}</p><p>Dinh dưỡng: ${recommendationSource(i.nutritionSource)}</p><p>Giá: ${recommendationSource(i.priceSource)}</p></details></li>`).join('')}</ul>
            <details><summary>Nguồn công thức và giới hạn xác minh</summary><p>${recommendationSource(d.recipeSource)}</p><p>Quyền sử dụng đã xác minh không đồng nghĩa đã thử bếp hoặc xác minh dinh dưỡng. Giữ nguyên nhãn draft; not kitchen-tested của nguồn.</p></details>
        </article>`).join('')}</div>`;
}

function nearbyCategories(mode) {
    return mode === 'restaurant' ? [['all', 'Tất cả nơi ăn uống'], ['restaurant', 'Nhà hàng / quán ăn'], ['cafe', 'Cà phê'], ['fast_food', 'Ăn nhanh']] :
        [['all', 'Tất cả nơi mua thực phẩm'], ['supermarket', 'Siêu thị'], ['food', 'Cửa hàng thực phẩm']];
}
