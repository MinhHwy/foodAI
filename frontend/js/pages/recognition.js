const scannerFoodNames = {
    banh_bao:'Bánh bao', banh_can:'Bánh căn', banh_cuon:'Bánh cuốn', banh_khot:'Bánh khọt', banh_mi:'Bánh mì',
    banh_xeo:'Bánh xèo', bun_bo:'Bún bò', bun_cha:'Bún chả', ca_chien:'Cá chiên', chao_long:'Cháo lòng',
    com_ga:'Cơm gà', com_tam:'Cơm tấm', ga_nuong:'Gà nướng', ga_ran:'Gà rán', goi_cuon:'Gỏi cuốn',
    mi_quang:'Mì Quảng', nem_nuong:'Nem nướng', pho_bo:'Phở bò', thit_kho_trung:'Thịt kho trứng', xoi_man:'Xôi mặn',
    banh_mi_thit:'Bánh mì thịt', banh_mi_khong:'Bánh mì không', banh_canh:'Bánh canh', banh_chung:'Bánh chưng',
    banh_trang:'Bánh tráng', banh_trang_tron:'Bánh tráng trộn', bo_kho:'Bò kho', bo_la_lot:'Bò lá lốt', bong_cai:'Bông cải',
    bun:'Bún', bun_bo_hue:'Bún bò Huế', bun_dau:'Bún đậu', bun_mam:'Bún mắm', bun_rieu:'Bún riêu', ca:'Cá', ca_chua:'Cà chua',
    ca_phao:'Cà pháo', ca_rot:'Cà rốt', canh:'Canh', cha:'Chả', cha_gio:'Chả giò', chanh:'Chanh', com:'Cơm', cu_kieu:'Củ kiệu',
    cua:'Cua', dau_hu:'Đậu hũ', dua_chua:'Dưa chua', dua_leo:'Dưa leo', hamburger:'Hamburger', heo_quay:'Heo quay', hu_tieu:'Hủ tiếu',
    kho_qua_thit:'Khổ qua thịt', khoai_tay_chien:'Khoai tây chiên', lau:'Lẩu', long_heo:'Lòng heo', mi:'Mì', muc:'Mực', nam:'Nấm',
    oc:'Ốc', ot_chuong:'Ớt chuông', pho:'Phở', pho_mai:'Phô mai', rau:'Rau', salad:'Salad', thit_bo:'Thịt bò', thit_ga:'Thịt gà',
    thit_heo:'Thịt heo', thit_kho:'Thịt kho', thit_nuong:'Thịt nướng', tom:'Tôm', trung:'Trứng', xoi:'Xôi', cuon:'Bánh cuộn',
    wrap:'Bánh cuộn tortilla', burrito:'Burrito', taco:'Taco', sandwich:'Bánh mì kẹp', mi_nuoc:'Mì nước', ramen:'Mì ramen',
    to_nuoc:'Tô món nước', sushi:'Sushi', pizza:'Pizza', omelette:'Trứng cuộn', hotdog:'Hot dog', dumpling:'Há cảo',
    pasta:'Mì Ý', donut:'Bánh donut', cake:'Bánh kem', kem:'Kem', drink:'Đồ uống', apple:'Táo', banana:'Chuối', fruit:'Trái cây',
    dessert:'Bánh ngọt', chua_ro_mon:'Chưa rõ món'
};

function scannerItemName(item) {
    const label = item.predictedLabel;
    return item.selectedFoodName || item.predictedFoodName ||
        (Object.hasOwn(scannerFoodNames, label) ? scannerFoodNames[label] : label);
}

// A reference portion is a user shortcut, never a weight inferred from a photo.
function recognitionPortion(item) {
    if (item.status !== "PREDICTED" || item.confidenceScore === 0 || item.estimatedGrams != null ||
        (item.selectedFoodId && item.selectedFoodId !== item.predictedFoodId)) return "";
    const label = item.predictedLabel;
    let sample;
    if (["thit_heo","thit_bo","thit_ga","thit_nuong","ga_nuong","thit_kho"].includes(label)) sample = ["Thịt chín cỡ bộ bài",75];
    else if (["ca","ca_chien"].includes(label)) sample = ["Một phần cá trắng bỏ xương",140];
    else if (["com","bun","mi"].includes(label)) sample = ["Nửa cốc đã nấu",97.5];
    else if (["rau","salad"].includes(label)) sample = ["Một phần rau",75];
    else sample = new Map([
        ["trung",["Một quả lớn",60]], ["canh",["Một cốc canh rau",252]],
        ["dau_hu",["Một phần đậu hũ",170]], ["banh_mi_khong",["Một ổ vừa",80]],
        ["banh_mi_thit",["Một ổ kèm thịt",155]], ["thit_kho_trung",["Một phần thịt và một trứng",135]]
    ]).get(label);
    if (!sample) return "";
    const [unit, grams] = sample;
    return `<button type="button" class="text-button recog-portion" data-portion-grams="${grams}" aria-controls="recog-grams-${item.id}">Tham khảo · ${unit} ≈ ${grams.toLocaleString("vi-VN")} g</button>`;
}

function prepareScannerItems(items) {
    for (const item of items) {
        if (!item.selectedFoodId && !item.predictedFoodId) {
            // The existing diary dialog uses the item's display name and includeInDiary flag.
            item.predictedFoodName ||= scannerItemName(item);
            item.includeInDiary = false;
            item.awaitingCatalog = true;
        } else if (item.awaitingCatalog) {
            item.includeInDiary = true;
            delete item.awaitingCatalog;
        }
    }
}

// Search once per distinct label in this session. Only a user's click binds a food ID.
const scannerCatalog = new WeakMap();
async function showScannerChoices(session, item) {
    const slot = document.querySelector(`#recog-item-${item.id} .recog-unmapped`);
    if (!slot || session !== state.recognitionSession || !item.awaitingCatalog) return;
    const name = scannerItemName(item);
    if (!name || item.predictedLabel === "chua_ro_mon") return;
    if (!scannerCatalog.has(session)) scannerCatalog.set(session, new Map());
    const requests = scannerCatalog.get(session);
    if (!requests.has(name)) {
        if (requests.size >= 6) return;
        requests.set(name, apiFetch(`/api/v1/foods?q=${encodeURIComponent(name)}&page=0&size=6`).then(apiResponseData));
    }
    let catalog;
    try {
        catalog = await requests.get(name);
    } catch {
        // Keep the original "Đổi món" action available if quick search is offline.
        requests.delete(name);
        return;
    }
    if (!slot.isConnected || session !== state.recognitionSession || !item.awaitingCatalog) return;
    const choices = (catalog?.items || []).filter(food => Number.isSafeInteger(food.id) && food.id > 0 &&
        typeof food.nameVi === "string" && food.nameVi.toLocaleLowerCase("vi").includes(name.toLocaleLowerCase("vi"))).slice(0,2);
    if (!choices.length) return;
    slot.textContent = "Chọn để lưu";
    for (const food of choices) {
        const choice = document.createElement("button");
        choice.type = "button";
        choice.className = "text-button recog-choice";
        choice.textContent = food.nameVi;
        choice.onclick = () => {
            if (session !== state.recognitionSession || item.status !== "PREDICTED" || !item.awaitingCatalog) return;
            item.selectedFoodId = food.id;
            item.selectedFoodName = food.nameVi;
            item.nutrition = null;
            item.nutritionError = null;
            if (state.view === "recognition-save") {
                navigate(session.items.length > 1 ? "recognition-multi" : "recognition-single");
            } else {
                render();
            }
            const grams = document.getElementById(`recog-grams-${item.id}`);
            if (grams?.value) grams.dispatchEvent(new Event("input", {bubbles:true}));
        };
        slot.append(choice);
    }
}

if (typeof document !== "undefined" && document.addEventListener) {
    document.addEventListener("click", event => {
        const swap = event.target.closest?.('[data-action="edit-recognition-food"]');
        if (swap && state.recognitionSession?.modelVersion === "foodai-scanner-v3.1") {
            const item = state.recognitionSession.items.find(row => row.id === Number(swap.dataset.itemId));
            if (item) state.search = item.awaitingCatalog && item.predictedLabel !== "chua_ro_mon"
                ? scannerItemName(item) : "";
        }
        const sample = event.target.closest?.("[data-portion-grams]");
        if (sample) {
            const field = document.getElementById(sample.getAttribute("aria-controls"));
            if (!field) return;
            field.value = sample.dataset.portionGrams;
            field.dispatchEvent(new Event("input", {bubbles:true}));
            field.focus();
        }
        const checkbox = event.target.closest?.("[data-log-item]");
        if (checkbox && checkbox.checked && state.recognitionSession?.items?.some(
            item => item.id === Number(checkbox.dataset.logItem) && item.awaitingCatalog)) {
            event.preventDefault();
            showToast("Hãy chọn Đổi món để ghép phần này với danh mục trước khi lưu.");
        }
    }, true);
}

function recognitionConfidence(item) {
    const score = nullableNumber(item.confidenceScore);
    if (state.recognitionSession?.modelVersion === "foodai-scanner-v3.1" && score === 0) return "";
    if (score == null) return '<div class="recog-item-conf"><span class="tag">Chưa có điểm tin cậy</span></div>';
    const ic = typeof icon === "function" ? icon : () => "";
    const pctText = typeof formatConfidencePct === "function" ? formatConfidencePct(score) : `${(score * 100).toFixed(1)}%`;
    return `<div class="recog-item-conf"><span class="tag" title="Độ tin cậy mô hình, không phải độ chính xác">${ic("gauge", 12)} Độ tin cậy AI: ${esc(pctText)} · không phải độ chính xác</span>${score < 0.60 ? '<p class="notice notice-warn" role="alert" style="margin-top:8px">Dự đoán có độ tin cậy thấp. Hãy kiểm tra tên món hoặc chọn lại trước khi lưu.</p>' : ""}</div>`;
}

function recognitionTips() {
	return `<aside class="surface tips-panel"><h2>Chụp một món hoặc cả mâm</h2><p>Chụp từ trên xuống, đủ sáng và giữ các món tách nhau. Để trọn đĩa, đũa hoặc muỗng mẫu trong ảnh.</p><p>Kiểm tra từng món và số gam trước khi lưu. Bạn có thể nhập khối lượng nếu chưa có ước tính.</p></aside>`;
}

function recognitionBox(item, index) {
    const {bboxX: x, bboxY: y, bboxWidth: w, bboxHeight: h} = item;
    if (![x, y, w, h].every(Number.isFinite) || w <= 0 || h <= 0 ||
        x < w / 2 || y < h / 2 || x + w / 2 > 1 || y + h / 2 > 1) return "";
    const style = `left:${(x - w / 2) * 100}%;top:${(y - h / 2) * 100}%;width:${w * 100}%;height:${h * 100}%`;
    return `<span class="recog-box" style="${style}" data-box-item="${item.id}" aria-hidden="true"><span>${index + 1}</span></span>`;
}

function recognitionView(view) {
	const titles = {
		"recognition-upload": ["Nhận diện Món ăn", "Tải lên hoặc chụp ảnh bữa ăn để FoodAI phân tích thành phần và dinh dưỡng tức thì."],
		"recognition-selected": ["Ảnh đã sẵn sàng", "Kiểm tra ảnh trước khi bắt đầu phân tích."],
		"recognition-camera": ["Camera chụp ảnh trực tiếp", "Căn chỉnh món ăn trong khung hình để nhận diện."],
		"recognition-processing": ["Đang phân tích bữa ăn", state.recognitionLoading
			? "Đang tải ảnh lên và khởi tạo phiên nhận diện."
			: state.recognitionSession?.status === "FAILED" ? "Phiên nhận diện thất bại. Hãy thử tải ảnh khác."
				: state.recognitionSession?.status === "REJECTED" ? "Ảnh bị từ chối xử lý."
					: state.recognitionSession?.status === "COMPLETED" ? "AI đã hoàn tất nhưng chưa trả về món ăn."
				: state.recognitionSession ? "Phiên nhận diện đã được tạo; đang chờ kết quả từ AI."
				: "AI đang xác định các món ăn và thành phần dinh dưỡng."],
		"recognition-single": ["Kết quả Quét AI", "Hoàn tất phân tích. Kiểm tra thông tin dinh dưỡng trước khi lưu."],
		"recognition-multi": ["Kết quả Quét AI", "FoodAI phát hiện các món riêng biệt trong ảnh."],
		"recognition-save": ["Lưu vào Nhật ký Dinh dưỡng", "Chọn bữa ăn để lưu món đã nhận diện."],
		"recognition-search": ["Thay đổi món đã nhận diện", "Tìm món trong cơ sở dữ liệu món ăn Việt Nam."]
	};
	const [title, description] = titles[view] || titles["recognition-upload"];
	let main;
	if (view === "recognition-upload") {
		main = `<section class="surface upload-zone" data-dropzone><div><div class="upload-icon">${icon("camera", 24)}</div><h2>Chọn ảnh món ăn hoặc mâm cơm</h2><p>JPEG, PNG, WEBP, dung lượng tối đa 10MB</p><div class="upload-actions">${button("Duyệt ảnh từ máy", "browse", "secondary", "image")}${button("Dùng Camera", "open-camera", "primary", "camera")}</div></div></section>`;
	} else if (view === "recognition-camera") {
		main = `<div class="modal-overlay webcam-overlay" data-action="webcam-overlay-close"><section class="modal-dialog webcam-dialog" role="dialog" aria-modal="true" aria-labelledby="webcam-title"><div class="dialog-header"><div><h2 id="webcam-title">Chụp ảnh món ăn</h2><p>Căn chỉnh món ăn trong khung hình.</p></div><button type="button" class="icon-button" data-action="webcam-close" aria-label="Đóng">${icon("x", 16)}</button></div><div class="webcam-viewfinder">${state.cameraOn ? `<video id="webcam-video" autoplay playsinline muted></video>` : `<div class="webcam-status">${icon(state.webcamStarting ? "loader-circle" : "camera", 24)}<span>${state.webcamStarting ? "Đang kết nối camera..." : "Camera chưa sẵn sàng."}</span></div>`}</div><div class="webcam-actions"><button type="button" class="secondary-button" data-action="webcam-close">Đóng</button><button type="button" class="primary-button" data-action="webcam-capture" ${state.cameraOn ? "" : "disabled"}>${icon("camera", 15)} Chụp ảnh</button></div></section></div>`;
	} else if (view === "recognition-processing") {
		const processingLabel = state.recognitionError || (state.recognitionLoading
			? "Đang tải ảnh và tạo phiên nhận diện..."
			: state.recognitionSession
				? `Phiên #${state.recognitionSession.sessionId} · ${state.recognitionSession.status}`
				: `Đang phân tích: ${state.selectedFile?.name || "ảnh món ăn"}`);
		const processingAction = state.recognitionLoading
			? `<button type="button" class="primary-button" disabled>Đang tải ảnh...</button>`
			: state.recognitionSession?.status === "FAILED"
				? button("Thử lại", "retry-recognition", "primary", "rotate-ccw")
			: state.recognitionSession && !["COMPLETED", "FAILED", "REJECTED"].includes(state.recognitionSession.status)
				? button("Kiểm tra kết quả", "refresh-recognition", "secondary", "refresh-cw") : "";
		const statusLabel = { FAILED: "THẤT BẠI", REJECTED: "BỊ TỪ CHỐI", COMPLETED: "HOÀN TẤT" };
		const isScanning = state.recognitionLoading || !["COMPLETED", "FAILED", "REJECTED"].includes(state.recognitionSession?.status);
		main = `<section class="surface card-enter"><div class="preview-image ${isScanning ? "scan-stage" : ""}"><img src="${state.selectedImage || photo(9)}" alt="Ảnh đang phân tích">${isScanning ? '<span class="scan-beam" aria-hidden="true"></span>' : ""}<span class="hero-kicker" style="position:absolute;left:14px;top:14px">${icon("scan-line", 12)} ${state.recognitionSession?.modelVersion ? esc(state.recognitionSession.modelVersion) : "FoodAI"}</span></div><div class="preview-meta"><small>● ${esc(processingLabel)}</small><span class="metric-note">${state.recognitionLoading ? "ĐANG TẢI LÊN" : statusLabel[state.recognitionSession?.status] || (state.recognitionSession ? "CHỜ KẾT QUẢ AI" : "AI DEEP SCAN")}</span></div>${processingAction ? `<div class="hero-actions">${processingAction}</div>` : ""}</section>`;
	} else if (view === "recognition-selected") {
		const fileSize = state.selectedFile ? `${(state.selectedFile.size / (1024 * 1024)).toFixed(1)} MB` : "";
		main = `<section class="surface"><div class="preview-image"><img src="${state.selectedImage || photo(9)}" alt="Ảnh món ăn đã chọn"></div><div class="preview-meta"><small>Ảnh đã sẵn sàng phân tích${fileSize ? ` · ${fileSize}` : ""}</small><div class="hero-actions"><button class="text-button" data-action="remove-image">Xóa</button>${button("Thay đổi ảnh", "browse", "secondary", "image")}${button("Thử tải và phân tích lại", "recognition-processing", "primary", "flask-conical")}</div></div></section>`;
    } else if (view === "recognition-search") {
        const list = (state.catalogItems || []).map(food => {
            const ready = food.nutritionStatus !== "PENDING";
            return `<div class="food-pick"><span class="food-pick-icon" aria-hidden="true">${icon("utensils", 18)}</span><div class="food-pick-info"><strong>${esc(food.nameVi)}</strong><span class="food-pick-status${ready ? " is-ready" : ""}">${ready ? "Có dữ liệu dinh dưỡng" : "Chưa có dữ liệu dinh dưỡng"}</span></div><button class="secondary-button food-pick-btn" data-action="choose-food" data-food-id="${food.id}" aria-label="Chọn ${esc(food.nameVi)}">Chọn</button></div>`;
        }).join("");
        const note = state.catalogError || (state.catalogLoading ? "Đang tải..." : "");
        const lastPage = (state.catalogPage || 0) + 1 >= (state.catalogPages || 0);
        main = `<section class="surface surface-pad food-pick-card"><label class="food-search"><span class="food-search-icon" aria-hidden="true">${icon("search", 18)}</span><input id="food-search" type="search" value="${esc(state.search)}" placeholder="Tìm món ăn" aria-label="Tìm món ăn"></label>${note ? `<p class="food-pick-note">${esc(note)}</p>` : ""}<div class="food-pick-list">${list}</div><div class="food-pick-pager"><button type="button" class="secondary-button" data-action="catalog-prev" ${!state.catalogPage ? "disabled" : ""}>${icon("chevron-left", 16)} Trang trước</button><button type="button" class="secondary-button" data-action="catalog-next" ${lastPage ? "disabled" : ""}>Trang sau ${icon("chevron-right", 16)}</button></div></section>`;
    } else {
        const session = state.recognitionSession;
        const items = session?.items || [];
        const statusLabels = { PREDICTED: "AI dự đoán", CONFIRMED: "Đã xác nhận", REPLACED: "Đã đổi món", REJECTED: "Đã bỏ qua" };
        const previewImg = state.selectedImage || session?.imageUrl;
        const boxes = previewImg ? items.map(recognitionBox).join("") : "";
        const scanner = session?.modelVersion === "foodai-scanner-v3.1";
        if (scanner) {
            prepareScannerItems(items);
            if (typeof requestAnimationFrame === "function") {
                requestAnimationFrame(() => {
                    for (const item of items) {
                        if (item.status === "PREDICTED" && item.awaitingCatalog) void showScannerChoices(session, item);
                    }
                });
            }
        }
        const rows = items.map((item, index) => {
            const n = item.nutrition;
            const hasNutr = n && n.caloriesKcal != null;
            const macroLine = hasNutr
                ? `${nutritionText(n.caloriesKcal, " kcal")} · Đạm ${nutritionText(n.proteinG, "g")} · Tinh bột ${nutritionText(n.carbsG, "g")} · Béo ${nutritionText(n.fatG, "g")}`
                : (item.nutritionError ? esc(item.nutritionError) : "Chưa có dữ liệu dinh dưỡng xác minh cho món này.");
            const dishName = scannerItemName(item);
            const drawing = scanner && item.confidenceScore === 0 && item.predictedLabel !== "chua_ro_mon";
            const status = drawing && item.status === "PREDICTED" ? "Tranh 2D" : statusLabels[item.status] || item.status;
            return `<article class="recog-item-card${scanner && items.length > 1 ? " recog-compact" : ""}" id="recog-item-${item.id}">
                <div class="recog-item-header">
                    <div class="recog-item-title">
                        <h3>${boxes ? (index + 1) + ". " : ""}${esc(dishName)}</h3>
                        <span class="tag">${esc(status)}</span>
                    </div>
                    <button type="button" class="secondary-button recog-swap-btn" data-action="edit-recognition-food" data-item-id="${item.id}" ${item.status !== "PREDICTED" ? "disabled" : ""}>${icon("repeat-2", 14)}<span>Đổi món</span></button>
                </div>
                ${recognitionConfidence(item)}
                ${item.awaitingCatalog ? '<p class="recog-unmapped">Chọn “Đổi món” để thêm phần này vào nhật ký.</p>'
                    : `${item.status === "PREDICTED" && !item.selectedFoodId && !item.predictedFoodId ? '<p class="notice notice-warn">Chọn “Đổi món” để tìm đúng món trong danh mục trước khi lưu.</p>' : ""}
                <div class="recog-item-nutr ${hasNutr ? "has-data" : ""}" data-recog-item-nutr="${item.id}">${macroLine}</div>`}
                ${drawing && item.awaitingCatalog ? "" : `<div class="field recog-grams-field">
                    <label for="recog-grams-${item.id}">Khối lượng ước tính (gram, tùy chọn)</label>
                    <input id="recog-grams-${item.id}" type="number" inputmode="decimal" min="0.01" max="9999999.99" step="0.01" data-item-grams="${item.id}" value="${recognitionQuantity(item) ?? ""}" placeholder="Chưa nhập (ví dụ: 250)">
                    ${scanner ? recognitionPortion(item) : ""}
                </div>`}
            </article>`;
        }).join("");
        const photoBlock = previewImg ? `<div class="result-photo"><img src="${esc(previewImg)}" alt="Ảnh món ăn đã tải lên">${boxes}</div>` : "";
        const canSave = session?.status === "COMPLETED" && items.some(i => i.status !== "REJECTED" && (!scanner || !i.awaitingCatalog));
        const footer = canSave ? `<div class="hero-actions">${button("Xác nhận và lưu vào Nhật ký", "recognition-save", "primary", "check")}</div>`
            : scanner && items.some(i => i.awaitingCatalog) ? '<p class="metric-note">Chọn ít nhất một món trong danh mục để lưu vào nhật ký.</p>' : "";
        main = `<section class="surface surface-pad card-enter">${session?.isMocked ? '<p class="notice notice-warn" role="alert">Đang hiển thị kết quả mô phỏng</p>' : ""}<div class="${previewImg ? "result-layout" : ""}">${photoBlock}<div class="result-items">${rows || '<p class="metric-note">Chưa có kết quả nhận diện. Hãy tải ảnh để bắt đầu.</p>'}<div class="recog-result-footer"><p class="result-total" data-recog-total>${summaryText(summarizeNutrition(items.filter(i => i.status !== "REJECTED")))}</p>${footer}</div></div></div></section>`;
    }
    const showTips = ["recognition-upload", "recognition-selected", "recognition-camera"].includes(view);
    return `${pageHeading(title, description)}${showTips ? `<div class="workspace-grid">${main}${recognitionTips()}</div>` : main}`;
}
