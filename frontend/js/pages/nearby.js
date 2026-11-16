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

function nearbyView() {
    const location = window.FoodAILocation.getSnapshot();
    const nearby = window.FoodAINearby.getSnapshot();
    const mode = nearby.mode;
    const busy = location.status === 'requesting';
    const ready = location.status === 'success' && location.position;
    const title = busy ? 'Đang xác định vị trí…' : ready ? 'Đã xác định vị trí' :
        location.status === 'error' ? 'Chưa lấy được vị trí' : 'Chưa yêu cầu vị trí';
    const message = location.error ? LOCATION_MESSAGES[location.error] : ready
        ? `Độ chính xác ước tính: ±${Math.ceil(location.position.accuracy)} m. Vị trí do trình duyệt cung cấp, không bảo đảm là GPS.`
        : busy ? 'Vui lòng chọn quyền truy cập trong thông báo của trình duyệt nếu được hỏi.'
        : 'FoodAI chỉ yêu cầu quyền khi bạn bấm “Lấy vị trí của tôi”.';
    return `${pageHeading('Địa điểm gần tôi', 'Chuẩn bị tìm cửa hàng thực phẩm hoặc nơi ăn uống theo nhu cầu của bạn.')}
        <section class="surface surface-pad nearby-panel" aria-labelledby="nearby-mode-title">
            <h2 id="nearby-mode-title">Bạn muốn làm gì?</h2>
            <div class="nearby-modes" role="group" aria-label="Nhu cầu địa điểm">
                <button class="secondary-button" data-action="nearby-mode" data-mode="grocery" aria-pressed="${mode === 'grocery'}">${icon('shopping-basket', 18)} Tự nấu · Mua thực phẩm</button>
                <button class="secondary-button" data-action="nearby-mode" data-mode="restaurant" aria-pressed="${mode === 'restaurant'}">${icon('utensils', 18)} Ăn ngoài · Nhà hàng</button>
            </div>
            <div class="nearby-status" role="status" aria-live="polite" aria-atomic="true" data-location-status="${esc(location.status)}">
                <h3>${esc(title)}</h3><p>${esc(message)}</p>
            </div>
            <div class="nearby-actions">
                <button class="primary-button" data-action="nearby-locate" ${busy ? 'disabled' : ''}>${icon('locate-fixed', 18)} ${ready ? 'Lấy lại vị trí' : 'Lấy vị trí của tôi'}</button>
                <button class="secondary-button" data-action="nearby-clear" ${location.status === 'idle' && !location.error ? 'disabled' : ''}>${busy ? 'Hủy chờ' : 'Xóa vị trí tạm'}</button>
            </div>
            <p class="metric-note">Vị trí chỉ giữ trong bộ nhớ tối đa 5 phút và được xóa khi rời trang hoặc đăng xuất. Không lưu vào nhật ký, localStorage hay database.</p>
            <p class="metric-note">Trình duyệt hoặc hệ điều hành có thể sử dụng dịch vụ định vị theo thiết lập riêng của thiết bị.</p>
        </section>
        <section class="surface surface-pad nearby-placeholder" aria-label="Bản đồ và tìm địa điểm">
            <h2>Tìm ${mode === 'grocery' ? 'nơi mua thực phẩm' : 'nơi ăn uống'}</h2>
            <label class="nearby-consent"><input id="nearby-consent" type="checkbox" ${nearby.consent ? 'checked' : ''} ${!ready ? 'disabled' : ''}>
                Tôi đồng ý gửi vị trí tạm tới Geoapify qua FoodAI khi tìm và tải bản đồ OSM Deutschland/FOSSGIS (nhà cung cấp tile nhận vùng bản đồ/IP).</label>
            <div class="nearby-filters">
                <label>Loại địa điểm<select id="nearby-category">${nearbyCategories(mode).map(([value, label]) => `<option value="${value}" ${nearby.category === value ? 'selected' : ''}>${label}</option>`).join('')}</select></label>
                <label>Bán kính<select id="nearby-radius">${[500, 1000, 1500, 3000, 5000].map(value => `<option value="${value}" ${nearby.radiusMeters === value ? 'selected' : ''}>${value.toLocaleString('vi-VN')} m</option>`).join('')}</select></label>
                <button class="primary-button" data-action="nearby-search" ${!ready || !nearby.consent || nearby.status === 'loading' ? 'disabled' : ''}>${nearby.status === 'loading' ? 'Đang tìm…' : 'Tìm địa điểm'}</button>
            </div>
            <p>Khoảng cách là đường chim bay, không phải quãng đường đi bộ/lái xe. Dữ liệu không xác nhận cửa hàng có nguyên liệu hoặc quán có món cụ thể.</p>
            ${ready && nearby.consent ? '<div id="nearby-map" class="nearby-map" aria-label="Bản đồ địa điểm"></div><p id="nearby-tile-status" role="status"></p>' : '<p>Chưa tải bản đồ hoặc gửi tọa độ tới nhà cung cấp. Lấy vị trí và chọn đồng ý để tiếp tục.</p>'}
            <div role="status" aria-live="polite" data-places-status="${esc(nearby.status)}">${nearby.status === 'loading' ? 'Đang tìm địa điểm…' : nearby.status === 'empty' ? 'Không tìm thấy địa điểm trong vùng đã chọn. Bạn có thể đổi bộ lọc rồi tìm lại.' : nearby.status === 'error' ? esc(nearby.error) : nearby.status === 'success' ? `Tìm thấy ${nearby.places.length} địa điểm (tối đa 20 kết quả).` : 'Chưa tìm địa điểm.'}</div>
            <div class="nearby-results">${nearby.places.map(place => `<article class="nearby-place ${place.id === nearby.selectedId ? 'is-selected' : ''}" data-place-id="${esc(place.id)}">
                <h3>${esc(place.name || 'Địa điểm chưa có tên')}</h3><p>${esc(place.address || 'Chưa có địa chỉ')}</p>
                <p>Đường chim bay: ${Math.round(place.distanceMeters).toLocaleString('vi-VN')} m</p>
                <button class="secondary-button" data-action="nearby-place" data-place-id="${esc(place.id)}">Xem trên bản đồ</button>
                <a class="secondary-button" href="${esc(placeDirectionsUrl(place))}" target="_blank" rel="noopener noreferrer">Chỉ đường · Google Maps ↗</a>
            </article>`).join('')}</div>
            <p class="metric-note">Google Maps mở ở tab mới khi bạn bấm Chỉ đường; FoodAI không gửi vị trí xuất phát của bạn trong liên kết.</p>
            <p class="metric-note">Địa điểm: <a href="https://www.geoapify.com/" target="_blank" rel="noopener noreferrer">Powered by Geoapify</a> · © <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap contributors</a>. Dữ liệu cộng đồng có thể thiếu hoặc đã thay đổi.</p>
        </section>`;
}

function nearbyCategories(mode) {
    return mode === 'restaurant' ? [['all', 'Tất cả nơi ăn uống'], ['restaurant', 'Nhà hàng / quán ăn'], ['cafe', 'Cà phê'], ['fast_food', 'Ăn nhanh']] :
        [['all', 'Tất cả nơi mua thực phẩm'], ['market', 'Chợ'], ['supermarket', 'Siêu thị'], ['convenience', 'Cửa hàng tiện lợi'], ['food', 'Cửa hàng thực phẩm']];
}
