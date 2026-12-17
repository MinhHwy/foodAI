function recognitionConfidence(item) {
    const score = nullableNumber(item.confidenceScore);
    if (score == null) return '<div class="recog-item-conf"><span class="tag">Chưa có điểm tin cậy</span></div>';
    const ic = typeof icon === "function" ? icon : () => "";
    const pctText = typeof formatConfidencePct === "function" ? formatConfidencePct(score) : `${(score * 100).toFixed(1)}%`;
    return `<div class="recog-item-conf"><span class="tag" title="Độ tin cậy mô hình, không phải độ chính xác">${ic("sparkles", 12)} Độ tin cậy AI: ${esc(pctText)} · không phải độ chính xác</span>${score < 0.60 ? '<p class="notice notice-warn" role="alert" style="margin-top:8px">Dự đoán có độ tin cậy thấp. Hãy kiểm tra tên món hoặc chọn lại trước khi lưu.</p>' : ""}</div>`;
}

function recognitionTips() {
	return `<aside class="surface tips-panel"><h2>Mẹo chụp ảnh bữa ăn</h2><p>Chụp rõ món, đủ sáng. AI hỗ trợ nhận diện một hoặc nhiều món gốc trong ảnh (20 nhóm món Việt); bạn xác nhận biến thể và khẩu phần trước khi lưu.</p><p>Bạn có thể sửa món AI nhận sai, bỏ phát hiện sai hoặc thêm món bị bỏ sót thủ công.</p></aside>`;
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
		"recognition-single": ["Kết quả Quét AI", "AI đã nhận diện món gốc. Chọn biến thể và khẩu phần, hoặc thêm món bị bỏ sót trước khi lưu."],
		"recognition-multi": ["Kết quả Quét AI", "AI phát hiện nhiều món riêng biệt. Chọn biến thể và khẩu phần cho từng món, bỏ phát hiện sai hoặc thêm món bị bỏ sót."],
		"recognition-save": ["Lưu vào Nhật ký Dinh dưỡng", "Chọn bữa ăn để lưu món đã nhận diện."],
		"recognition-search": ["Thay đổi món đã nhận diện", "Tìm món trong cơ sở dữ liệu món ăn Việt Nam."],
		"recognition-manual": ["Nhập món thủ công", "Chọn món, biến thể và khẩu phần khi không dùng ảnh hoặc AI bỏ sót món."]
	};
	const [title, description] = titles[view] || titles["recognition-upload"];
	let main;
	if (view === "recognition-upload") {
		main = `<section class="surface upload-zone" data-dropzone><div><div class="upload-icon">${icon("camera", 24)}</div><h2>Chọn ảnh món ăn hoặc bữa ăn</h2><p>JPEG, PNG, WEBP, dung lượng tối đa 10MB</p><div class="upload-actions">${button("Duyệt ảnh từ máy", "browse", "secondary", "image")}${button("Dùng Camera", "open-camera", "primary", "camera")}</div><p class="metric-note">Không có ảnh? <button type="button" class="text-button" data-action="review-start-manual">Nhập món thủ công</button></p></div></section>`;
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
				? button("Thử lại", "retry-recognition", "primary", "rotate-ccw") + button("Nhập món thủ công", "review-start-manual", "secondary", "plus")
			: state.recognitionSession?.status === "COMPLETED" || state.recognitionSession?.status === "REJECTED"
				? button("Thêm món thủ công", "review-start-manual", "primary", "plus")
			: state.recognitionSession && !["COMPLETED", "FAILED", "REJECTED"].includes(state.recognitionSession.status)
				? button("Kiểm tra kết quả", "refresh-recognition", "secondary", "refresh-cw") : "";
		const statusLabel = { FAILED: "THẤT BẠI", REJECTED: "BỊ TỪ CHỐI", COMPLETED: "HOÀN TẤT" };
		const isScanning = state.recognitionLoading || !["COMPLETED", "FAILED", "REJECTED"].includes(state.recognitionSession?.status);
		main = `<section class="surface card-enter"><div class="preview-image ${isScanning ? "scan-stage" : ""}"><img src="${state.selectedImage || photo(9)}" alt="Ảnh đang phân tích">${isScanning ? '<span class="scan-beam" aria-hidden="true"></span>' : ""}<span class="hero-kicker" style="position:absolute;left:14px;top:14px">${icon("scan-line", 12)} ${state.recognitionSession?.modelVersion ? esc(state.recognitionSession.modelVersion) : "FoodAI"}</span></div><div class="preview-meta"><small>● ${esc(processingLabel)}</small><span class="metric-note">${state.recognitionLoading ? "ĐANG TẢI LÊN" : statusLabel[state.recognitionSession?.status] || (state.recognitionSession ? "CHỜ KẾT QUẢ AI" : "AI DEEP SCAN")}</span></div>${processingAction ? `<div class="hero-actions">${processingAction}</div>` : ""}</section>`;
	} else if (view === "recognition-selected") {
		const fileSize = state.selectedFile ? `${(state.selectedFile.size / (1024 * 1024)).toFixed(1)} MB` : "";
		main = `<section class="surface"><div class="preview-image"><img src="${state.selectedImage || photo(9)}" alt="Ảnh món ăn đã chọn"></div><div class="preview-meta"><small>Ảnh đã sẵn sàng phân tích${fileSize ? ` · ${fileSize}` : ""}</small><div class="hero-actions"><button class="text-button" data-action="remove-image">Xóa</button>${button("Thay đổi ảnh", "browse", "secondary", "image")}${button("Thử tải và phân tích lại", "recognition-processing", "primary", "flask-conical")}</div></div></section>`;
    } else if (view === "recognition-search") {
        const list = (state.catalogItems || []).map(food => `<div class="meal-row"><div class="meal-info"><strong>${esc(food.nameVi)}</strong><small>${food.nutritionStatus === "PENDING" ? "Chưa có dữ liệu dinh dưỡng" : "Có dữ liệu dinh dưỡng"}</small></div><button class="secondary-button" data-action="choose-food" data-food-id="${food.id}">Chọn</button></div>`).join("");
        main = `<section class="surface surface-pad"><input id="food-search" type="search" value="${esc(state.search)}" placeholder="Tìm món ăn"><p>${esc(state.catalogError || (state.catalogLoading ? "Đang tải..." : ""))}</p>${list}<button data-action="catalog-prev" ${!state.catalogPage ? "disabled" : ""}>Trang trước</button><button data-action="catalog-next" ${(state.catalogPage || 0) + 1 >= (state.catalogPages || 0) ? "disabled" : ""}>Trang sau</button></section>`;
    } else if (view !== "recognition-search" && window.FoodAIMealReview &&
            (state.mealReview || view === "recognition-manual" || state.recognitionSession?.status === "COMPLETED")) {
        // HITL review: independent editable card per detected/manual food (meal-review.js).
        if (state.recognitionSession?.status === "COMPLETED"
                && (!state.mealReview || (state.mealReview.sessionId != null && state.mealReview.sessionId !== state.recognitionSession.sessionId))
                && view !== "recognition-manual") window.FoodAIMealReview.ensureFromSession(state.recognitionSession);
        else if (!state.mealReview) window.FoodAIMealReview.startManual();
        main = window.FoodAIMealReview.view();
    } else {
        const session = state.recognitionSession;
        const items = session?.items || [];
        const statusLabels = { PREDICTED: "AI dự đoán", CONFIRMED: "Đã xác nhận", REPLACED: "Đã đổi món", REJECTED: "Đã bỏ qua" };
        const rows = items.map(item => {
            const n = item.nutrition;
            const hasNutr = n && n.caloriesKcal != null;
            const macroLine = hasNutr
                ? `${nutritionText(n.caloriesKcal, " kcal")} · Đạm ${nutritionText(n.proteinG, "g")} · Tinh bột ${nutritionText(n.carbsG, "g")} · Béo ${nutritionText(n.fatG, "g")}`
                : (item.nutritionError ? esc(item.nutritionError) : "Chưa có dữ liệu dinh dưỡng xác minh cho món này.");
            const dishName = item.selectedFoodName || item.predictedFoodName || item.predictedLabel;
            return `<article class="recog-item-card">
                <div class="recog-item-header">
                    <div class="recog-item-title">
                        <h3>${esc(dishName)}</h3>
                        <span class="tag">${esc(statusLabels[item.status] || item.status)}</span>
                    </div>
                    <button type="button" class="secondary-button recog-swap-btn" data-action="edit-recognition-food" data-item-id="${item.id}" ${item.status !== "PREDICTED" ? "disabled" : ""}>${icon("repeat-2", 14)}<span>Đổi món</span></button>
                </div>
                ${recognitionConfidence(item)}
                <div class="recog-item-nutr ${hasNutr ? "has-data" : ""}" data-recog-item-nutr="${item.id}">${macroLine}</div>
                <div class="field recog-grams-field">
                    <label for="recog-grams-${item.id}">Khối lượng ước tính (gram, tùy chọn)</label>
                    <input id="recog-grams-${item.id}" type="number" inputmode="decimal" min="0.01" max="5000" step="0.01" data-item-grams="${item.id}" value="${recognitionQuantity(item) ?? ""}" placeholder="Chưa nhập (ví dụ: 250)">
                </div>
            </article>`;
        }).join("");
        const previewImg = state.selectedImage || session?.imageUrl;
        const photoBlock = previewImg ? `<div class="result-photo"><img src="${esc(previewImg)}" alt="Ảnh món ăn đã tải lên"></div>` : "";
        main = `<section class="surface surface-pad card-enter">${session?.isMocked ? '<p class="notice notice-warn" role="alert">Đang hiển thị kết quả mô phỏng</p>' : ""}<div class="${previewImg ? "result-layout" : ""}">${photoBlock}<div class="result-items">${rows || '<p class="metric-note">Chưa có kết quả nhận diện. Hãy tải ảnh để bắt đầu.</p>'}<div class="recog-result-footer"><p class="result-total" data-recog-total>${summaryText(summarizeNutrition(items.filter(i => i.status !== "REJECTED")))}</p>${session?.status === "COMPLETED" && items.length ? `<div class="hero-actions">${button("Xác nhận và lưu vào Nhật ký", "recognition-save", "primary", "check")}</div>` : ""}</div></div></div></section>`;
    }
    const showTips = ["recognition-upload", "recognition-selected", "recognition-camera"].includes(view);
    return `${pageHeading(title, description)}${showTips ? `<div class="workspace-grid">${main}${recognitionTips()}</div>` : main}`;
}
