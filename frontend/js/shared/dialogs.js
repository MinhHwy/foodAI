function saveDialog() {
	const ic = typeof icon === "function" ? icon : () => "";
	const items = (state.recognitionSession?.items || []).filter((i) => i.status !== "REJECTED");
	const fallbackThumb = state.selectedImage || state.recognitionSession?.imageUrl || "";
	const rows = items.map((item) => {
		const name = item.selectedFoodName || item.predictedFoodName || item.predictedLabel || "Món ăn";
		const thumb = fallbackThumb || (typeof foodImageSrc === "function" ? foodImageSrc(name) : "images/food-placeholder.svg");
		const gramsVal = recognitionQuantity(item);
		const nutrLabel = item.nutrition?.caloriesKcal != null
			? nutritionText(item.nutrition.caloriesKcal, " kcal")
			: "Chưa có dữ liệu calo";
		return `<div class="save-item-card">
			<div class="save-item-top">
				<img src="${esc(thumb)}" alt="${esc(name)}" class="save-item-thumb">
				<div class="save-item-meta">
					<label class="save-item-check">
						<input type="checkbox" data-log-item="${item.id}" ${item.includeInDiary === false ? "" : "checked"}>
						<span>${esc(name)}</span>
					</label>
					<small class="metric-note">${nutrLabel}</small>
				</div>
			</div>
			<div class="field">
				<label for="save-grams-${item.id}">Khối lượng (gram, có thể để trống)</label>
				<input id="save-grams-${item.id}" type="number" inputmode="decimal" min="0.01" max="5000" step="0.01" data-item-grams="${item.id}" value="${gramsVal ?? ""}" placeholder="Ví dụ: 250">
			</div>
		</div>`;
	}).join("");

	return `<div class="modal-overlay" data-action="close-modal">
		<section class="modal-dialog recognition-save-dialog" role="dialog" aria-modal="true" aria-labelledby="save-dialog-title">
			<div class="dialog-header">
				<div>
					<h2 id="save-dialog-title">Lưu vào nhật ký bữa ăn</h2>
					<p>Kiểm tra món ăn, khối lượng và chọn bữa phù hợp.</p>
				</div>
				<button type="button" class="icon-button" data-action="close-modal" aria-label="Đóng hộp thoại">${ic("x", 16)}</button>
			</div>
			<div class="save-items-list">${state.mealReview && window.FoodAIMealReview ? window.FoodAIMealReview.saveDialogRows() : rows}</div>
			<div class="field" style="margin-top:12px">
				<label>Chọn bữa ăn</label>
				<div class="meal-picker" role="group" aria-label="Bốn lựa chọn bữa ăn">
					${mealNames.map((meal) => `<button type="button" class="${state.mealChoice === meal ? "is-selected" : ""}" data-action="meal-choice" data-meal="${esc(meal)}">${esc(meal)}</button>`).join("")}
				</div>
			</div>
			<div class="field">
				<label for="save-diary-date">Ngày ghi nhật ký</label>
				${(() => {
					const todayIso = typeof localDateInputValue === "function" ? localDateInputValue() : "";
					const defaultDate = state.saveDialogDefaultDate || todayIso || state.diaryDate || "";
					const fmtShort = (iso) => {
						if (typeof formatViDateShort === "function") return formatViDateShort(iso);
						const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || "").trim());
						return m ? `${m[3]}/${m[2]}/${m[1]}` : String(iso || "");
					};
					const isNonToday = Boolean(todayIso && defaultDate && defaultDate !== todayIso);
					return `<input id="save-diary-date" type="date" value="${esc(defaultDate)}">
					<div id="save-diary-date-notice" class="notice notice-warn save-date-notice" ${isNonToday ? "" : "hidden"}>
						<span data-save-date-notice-text>Bạn đang lưu bữa ăn vào ngày <strong>${esc(fmtShort(defaultDate))}</strong> (không phải hôm nay ${esc(fmtShort(todayIso))}).</span>
						<button type="button" class="secondary-button rec-date-btn" data-action="save-date-today">Đặt về hôm nay (${esc(fmtShort(todayIso))})</button>
					</div>`;
				})()}
			</div>
			<div class="dialog-actions">
				<button type="button" class="secondary-button" data-action="close-modal">Hủy</button>
				${button("Lưu bữa ăn", "save-meal", "primary", "check")}
			</div>
		</section>
	</div>`;
}
