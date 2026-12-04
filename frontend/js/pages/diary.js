const diaryMealTypes = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];
const diaryMealIconNames = ["sunrise", "sun", "sunset", "coffee"];
const diaryNutritionKeys = [
	["caloriesKcal", "dailyCaloriesKcal", "kcal"],
	["proteinG", "proteinTargetG", "g"],
	["carbsG", "carbsTargetG", "g"],
	["fatG", "fatTargetG", "g"]
];

function diaryNutritionValue(nutrition, key) {
	return nullableNumber(nutrition?.[key]);
}

function diaryCalendarError(dateValue) {
	try { localDateInputValue(); }
	catch { return 'Thiết lập múi giờ không hợp lệ.'; }
	const date = typeof dateValue === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(dateValue)
		? new Date(`${dateValue}T12:00:00Z`) : null;
	if (!date || !Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== dateValue)
		return 'Ngày nhật ký chưa khả dụng. Hãy chọn ngày hợp lệ.';
	return null;
}

function formatDiaryDate(dateValue) {
	const calendarError = diaryCalendarError(dateValue);
	if (calendarError) return calendarError;
	const date = new Date(`${dateValue}T12:00:00Z`);
	const weekday = new Intl.DateTimeFormat("vi-VN", { weekday: "long", timeZone: 'UTC' })
		.format(date)
		.replace(/^./u, (character) => character.toLocaleUpperCase("vi-VN"));
	const formattedDate = new Intl.DateTimeFormat("vi-VN", {
		day: "2-digit",
		month: "2-digit",
		year: "numeric",
		timeZone: 'UTC'
	}).format(date);
	return `${dateValue === localDateInputValue() ? "Hôm nay, " : ""}${weekday} - ${formattedDate}`;
}

async function loadDiaryForDate(dateValue = state.diaryDate) {
	const requestId = ++state.diaryRequestId;
	state.diaryDate = dateValue;
	state.diaryMeals = [];
	state.diaryTotal = null;
	state.diarySummary = null;
	const calendarError = diaryCalendarError(dateValue);
	if (calendarError) {
		state.diaryError = calendarError;
		state.diaryLoading = false;
		if (state.view === 'diary' || state.view === 'trends') render();
		return;
	}
	state.diaryError = null;
	state.diaryLoading = true;
	if (state.view === "diary" || state.view === "trends") render();

	try {
		const history = await diaryApi.getDaily(dateValue);
		if (!Array.isArray(history?.meals)) {
			throw new Error("Phản hồi nhật ký từ máy chủ không đúng định dạng.");
		}
		if (requestId !== state.diaryRequestId || dateValue !== state.diaryDate || (state.view !== "diary" && state.view !== "trends")) return;
		state.diaryMeals = history.meals;
		state.diaryTotal = history.total || null;
		state.diarySummary = history.nutritionSummary;
	} catch (error) {
		if (requestId !== state.diaryRequestId || dateValue !== state.diaryDate || (state.view !== "diary" && state.view !== "trends")) return;
		state.diaryError = error.message || "Không thể tải nhật ký.";
		showToast(state.diaryError, "error");
	} finally {
		if (requestId === state.diaryRequestId && (state.view === "diary" || state.view === "trends")) {
			state.diaryLoading = false;
			render();
		}
	}
}

function renderDiaryItemRow(item, meal) {
	const thumb = typeof foodImageSrc === "function" ? foodImageSrc({ foodId: item.foodId, nameVi: item.foodName }) : "images/food-placeholder.svg";
	const gramsText = item.consumedGrams != null ? nutritionText(item.consumedGrams, " g") : "Chưa rõ khối lượng";
	const protText = item.nutrition?.proteinG != null ? ` · ${nutritionText(item.nutrition.proteinG, " g đạm")}` : "";
	const ic = typeof icon === "function" ? icon : () => "";
	const mealId = meal?.id ?? "";
	const mealType = meal?.mealType ?? "";
	const mealItemCount = Array.isArray(meal?.items) ? meal.items.length : 1;
	return `<div class="diary-food" data-meal-id="${esc(mealId)}" data-item-id="${esc(item.id)}">
		<div class="diary-food-main">
			<img src="${esc(thumb)}" alt="${esc(item.foodName)}" class="diary-food-thumb" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
			<div class="meal-info">
				<strong>${esc(item.foodName)}</strong>
				<small>${gramsText}${protText}</small>
				${item.unverified ? '<small class="text-warn">Dinh dưỡng chưa xác minh</small>' : ""}
			</div>
		</div>
		<div class="diary-food-right">
			<strong class="diary-item-kcal">${item.nutrition?.caloriesKcal != null ? nutritionText(item.nutrition.caloriesKcal, " kcal") : "—"}</strong>
			<details class="diary-item-menu">
				<summary class="icon-button diary-menu-trigger" aria-label="Thao tác cho ${esc(item.foodName)}">${ic("ellipsis-vertical", 15)}</summary>
				<div class="diary-menu-popover surface" role="menu">
					<button type="button" class="diary-menu-item" role="menuitem" data-action="diary-edit-grams" data-meal-id="${esc(mealId)}" data-item-id="${esc(item.id)}" data-food-name="${esc(item.foodName)}" data-grams="${esc(item.consumedGrams ?? "")}">${ic("scale", 14)}<span>Sửa khối lượng</span></button>
					<button type="button" class="diary-menu-item" role="menuitem" data-action="diary-swap-food" data-meal-id="${esc(mealId)}" data-item-id="${esc(item.id)}" data-food-name="${esc(item.foodName)}" data-grams="${esc(item.consumedGrams ?? "")}">${ic("repeat-2", 14)}<span>Đổi món ăn</span></button>
					<button type="button" class="diary-menu-item" role="menuitem" data-action="diary-move-meal" data-meal-id="${esc(mealId)}" data-meal-type="${esc(mealType)}" data-food-name="${esc(item.foodName)}">${ic("arrow-right-left", 14)}<span>Chuyển sang bữa khác</span></button>
					<button type="button" class="diary-menu-item is-danger" role="menuitem" data-action="diary-delete-meal" data-meal-id="${esc(mealId)}" data-item-id="${esc(item.id)}" data-item-count="${esc(mealItemCount)}" data-food-name="${esc(item.foodName)}">${ic("trash-2", 14)}<span>Xóa món</span></button>
				</div>
			</details>
		</div>
	</div>`;
}

function diaryView(trends = false) {
	const calendarError = diaryCalendarError(state.diaryDate);
	if (calendarError) {
		return `${pageHeading(trends ? 'Thống kê & Xu hướng' : 'Nhật ký ăn uống', 'Chưa thể xác định ngày nhật ký.')}
		<section class="surface surface-pad diary-calendar-unavailable"><p role="alert">${esc(calendarError)}</p></section>`;
	}
	const summary = state.diarySummary;
	const ic = typeof icon === "function" ? icon : () => "";
	const groups = mealNames.map((name, index) => {
		const meals = state.diaryMeals.filter((meal) => meal.mealType === diaryMealTypes[index]);
		const allRows = meals.flatMap((m) => (m.items || []).map((item) => ({ item, meal: m })));
		const visibleRows = allRows.slice(0, 2);
		const extraRows = allRows.slice(2);
		const amounts = meals.map(m => ({ summary: m.nutritionSummary, value: nutritionSummaryDisplay(m.nutritionSummary)?.caloriesKcal }));
		const hasCalories = amounts.some(a => a.value != null);
		const partial = amounts.some(a => a.summary?.status !== 'COMPLETE');
		const totalKcal = amounts.reduce((acc, a) => acc + (a.value ?? 0), 0);
		const hasMeals = meals.length > 0;
		const mealSub = !hasMeals
			? "Chưa ghi nhận"
			: hasCalories
				? `${partial ? 'Phần đã biết: ' : ''}${Math.round(totalKcal)} kcal · ${allRows.length} món`
				: `Chưa rõ kcal · ${allRows.length} món`;

		return `<section class="surface diary-meal-card card-enter">
			<div class="diary-meal-head">
				<div class="diary-meal-title">
					<span class="diary-meal-icon">${typeof icon === "function" ? icon(diaryMealIconNames[index], 16) : ""}</span>
					<div>
						<h2>${esc(name)}</h2>
						<small>${mealSub}</small>
					</div>
				</div>
				<button type="button" class="quiet-button diary-add-btn" data-action="diary-add-meal" data-meal-name="${esc(name)}">${typeof icon === "function" ? icon("plus", 14) : ""}<span>Thêm món</span></button>
			</div>
			<div class="diary-meal-body">
				${hasMeals
					? `${visibleRows.map(({ item, meal }) => renderDiaryItemRow(item, meal)).join("")}
					   ${extraRows.length ? `<details class="diary-expand"><summary>Xem thêm ${extraRows.length} món</summary><div class="diary-expand-list">${extraRows.map(({ item, meal }) => renderDiaryItemRow(item, meal)).join("")}</div></details>` : ""}`
					: `<p class="diary-empty-note">Chưa có món nào cho ${esc(name.toLowerCase())}.</p>`}
			</div>
		</section>`;
	}).join("");

	const nutrition = nutritionSummaryDisplay(summary);
	const goals = summary?.status === 'COMPLETE' ? displayNutritionGoals() : null;
	const hasAnySummary = nutrition && diaryNutritionKeys.some(([k]) => diaryNutritionValue(nutrition, k) != null);
	const fmt = (v) => (typeof fmtNumber === "function" ? fmtNumber(v) : String(Math.round(Number(v))));
	const macroBars = hasAnySummary ? `<p class="metric-note">${esc(summaryText(summary))}</p><div class="diary-macro-strip">${diaryNutritionKeys.map(([k, targetKey, unit]) => {
		const val = diaryNutritionValue(nutrition, k);
		const goalVal = goals?.[targetKey] ?? null;
		const pct = val != null && goalVal > 0 ? Math.min(100, Math.round((val / goalVal) * 100)) : 0;
		const label = k === "caloriesKcal" ? "Năng lượng" : k === "proteinG" ? "Chất đạm" : k === "carbsG" ? "Tinh bột" : "Chất béo";
		return `<div class="macro-bar-card"><div class="macro-bar-head"><span>${label}</span><strong>${val != null ? `${fmt(val)}${goalVal != null ? ` / ${fmt(goalVal)}` : ''} ${unit}` : "—"}</strong></div>${val != null && goalVal != null ? `<div class="metric-meter"><span style="width:${pct}%"></span></div>` : ""}</div>`;
	}).join("")}</div>` : `<p class="metric-note diary-no-summary">Chưa có dữ liệu dinh dưỡng tổng hợp cho ngày này.</p>`;

	let contentBody;
	if (state.diaryLoading) {
		contentBody = typeof skeletonCard === "function"
			? `<div class="diary-meals-grid">${skeletonCard(3)}${skeletonCard(3)}${skeletonCard(3)}${skeletonCard(3)}</div>`
			: `<p>Đang tải...</p>`;
	} else if (state.diaryError) {
		contentBody = typeof errorState === "function"
			? errorState("Không tải được nhật ký", state.diaryError, "diary")
			: `<p role="alert">${esc(state.diaryError)}</p>`;
	} else {
		contentBody = `<div class="diary-meals-grid">${groups}</div>`;
	}

	return `${pageHeading(trends ? "Thống kê & Xu hướng" : "Nhật ký ăn uống", "Theo dõi 4 bữa mỗi ngày với thao tác nhanh gọn.", `<button type="button" class="primary-button diary-page-scan-btn" data-action="recognition-upload">${ic("camera", 15)}<span>Quét món AI</span></button>`)}
	<section class="surface surface-pad diary-toolbar card-enter">
		<div class="diary-date-nav">
			<button type="button" class="secondary-button diary-nav-btn" data-action="date-prev" aria-label="Ngày trước">${ic("chevron-left", 16)}<span class="diary-nav-label">Ngày trước</span></button>
			<label class="diary-date-control">
				${ic("calendar", 15)}
				<span class="diary-date-text">${esc(formatDiaryDate(state.diaryDate))}</span>
				<input id="diary-date-picker" type="date" value="${esc(state.diaryDate)}" aria-label="Chọn ngày">
			</label>
			<button type="button" class="secondary-button diary-nav-btn" data-action="date-next" aria-label="Ngày sau"><span class="diary-nav-label">Ngày sau</span>${ic("chevron-right", 16)}</button>
		</div>
		${macroBars}
	</section>
	${contentBody}`;
}

function closeDiaryModal() {
	document.querySelector(".diary-action-overlay")?.remove();
}

function invalidateDiaryAndDashboard() {
	if (typeof invalidateDashboardContext === 'function') invalidateDashboardContext();
	if (typeof invalidateNextMealRecommendations === 'function') invalidateNextMealRecommendations();
	if (typeof window !== 'undefined' && window.FoodAIDiscoveryPage?.invalidate) window.FoodAIDiscoveryPage.invalidate();
	state.dashboardSummary = null;
	state.dashboardMeals = null;
	if (typeof refreshStreakDays === "function") refreshStreakDays().catch(() => {});
}

function openDiaryActionModal(title, bodyHtml) {
	closeDiaryModal();
	const ic = typeof icon === "function" ? icon : () => "";
	const html = `<div class="modal-overlay diary-action-overlay" data-action="diary-modal-close">
		<section class="modal-dialog" role="dialog" aria-modal="true" aria-labelledby="diary-modal-title">
			<div class="dialog-header">
				<h2 id="diary-modal-title">${esc(title)}</h2>
				<button type="button" class="icon-button" data-action="diary-modal-close" aria-label="Đóng">${ic("x", 16)}</button>
			</div>
			<div class="dialog-body">${bodyHtml}</div>
		</section>
	</div>`;
	document.body.insertAdjacentHTML("beforeend", html);
	const overlay = document.body.querySelector(".diary-action-overlay");
	overlay?.addEventListener("click", (e) => {
		const target = e.target;
		if (target === overlay || target?.closest?.('button[data-action="diary-modal-close"]')) {
			closeDiaryModal();
		}
	});
	if (window.lucide?.createIcons) window.lucide.createIcons();
}

async function handleDiaryItemAction(action, target) {
	document.querySelectorAll("details.diary-item-menu[open]").forEach((el) => { el.open = false; });
	const mealId = Number(target.dataset.mealId);
	const itemId = Number(target.dataset.itemId);
	const foodName = target.dataset.foodName || "Món ăn";

	if (action === "diary-modal-close") {
		if (target.classList.contains("diary-action-overlay") || target.closest("button")) closeDiaryModal();
		return true;
	}
	if (action === "diary-edit-grams") {
		const curGrams = target.dataset.grams || "";
		openDiaryActionModal(`Sửa khối lượng · ${foodName}`, `
			<form id="diary-edit-grams-form" data-meal-id="${mealId}" data-item-id="${itemId}">
				<div class="field">
					<label for="diary-grams-input">Khối lượng (gram)</label>
					<input id="diary-grams-input" type="number" inputmode="decimal" min="0.01" max="9999999.99" step="0.01" value="${esc(curGrams)}" required>
				</div>
				<div class="dialog-actions" style="margin-top:14px;display:flex;gap:8px;justify-content:flex-end">
					<button type="button" class="secondary-button" data-action="diary-modal-close">Hủy</button>
					<button type="submit" class="primary-button">Lưu khối lượng</button>
				</div>
			</form>`);
		const form = document.getElementById("diary-edit-grams-form");
		document.getElementById("diary-grams-input")?.focus();
		form?.addEventListener("submit", async (e) => {
			e.preventDefault();
			const grams = Number(document.getElementById("diary-grams-input")?.value);
			if (!Number.isFinite(grams) || grams <= 0 || grams > 9999999.99) {
				showToast("Vui lòng nhập khối lượng hợp lệ (> 0).", "error");
				return;
			}
			try {
				await diaryApi.updateItem(mealId, itemId, { consumedGrams: grams });
				invalidateDiaryAndDashboard();
				closeDiaryModal();
				showToast("Đã cập nhật khối lượng.");
				await loadDiaryForDate(state.diaryDate);
			} catch (err) {
				showToast(err.message || "Không thể cập nhật khối lượng.", "error");
			}
		});
		return true;
	}
	if (action === "diary-move-meal") {
		const curType = target.dataset.mealType || "LUNCH";
		const options = mealNames.map((label, idx) => `<option value="${diaryMealTypes[idx]}" ${diaryMealTypes[idx] === curType ? "selected" : ""}>${esc(label)}</option>`).join("");
		openDiaryActionModal(`Chuyển bữa · ${foodName}`, `
			<form id="diary-move-meal-form" data-meal-id="${mealId}">
				<div class="field">
					<label for="diary-move-select">Chọn bữa ăn mới</label>
					<select id="diary-move-select">${options}</select>
				</div>
				<div class="dialog-actions" style="margin-top:14px;display:flex;gap:8px;justify-content:flex-end">
					<button type="button" class="secondary-button" data-action="diary-modal-close">Hủy</button>
					<button type="submit" class="primary-button">Chuyển bữa</button>
				</div>
			</form>`);
		document.getElementById("diary-move-meal-form")?.addEventListener("submit", async (e) => {
			e.preventDefault();
			const nextType = document.getElementById("diary-move-select")?.value;
			if (!nextType) return;
			try {
				await diaryApi.updateMeal(mealId, { mealType: nextType });
				invalidateDiaryAndDashboard();
				closeDiaryModal();
				showToast("Đã chuyển sang bữa mới.");
				await loadDiaryForDate(state.diaryDate);
			} catch (err) {
				showToast(err.message || "Không thể chuyển bữa.", "error");
			}
		});
		return true;
	}
	if (action === "diary-swap-food") {
		const curGrams = target.dataset.grams ? Number(target.dataset.grams) : null;
		openDiaryActionModal(`Đổi món ăn · ${foodName}`, `
			<div class="field">
				<label for="diary-swap-search">Tìm món ăn trong danh mục</label>
				<input id="diary-swap-search" type="search" placeholder="Nhập tên món (ví dụ: Phở bò, Bánh mì...)">
			</div>
			<div id="diary-swap-results" style="margin-top:10px;max-height:260px;overflow:auto;display:grid;gap:6px"><p class="metric-note">Đang tải danh sách món...</p></div>`);
		const resultsEl = document.getElementById("diary-swap-results");
		const renderList = async (q = "") => {
			try {
				const data = await apiResponseData(await apiFetch(`/api/v1/foods?q=${encodeURIComponent(q)}&page=0&size=20`));
				const items = data?.items || data?.content || [];
				if (!items.length) {
					resultsEl.innerHTML = `<p class="metric-note">Không tìm thấy món phù hợp.</p>`;
					return;
				}
				resultsEl.innerHTML = items.map((f) => `<div class="meal-row" style="display:flex;align-items:center;justify-content:space-between;gap:8px;padding:6px 8px;border:1px solid var(--color-border);border-radius:8px">
					<div><strong>${esc(f.nameVi)}</strong><small style="display:block;color:var(--color-muted-foreground)">${f.nutritionStatus === "AVAILABLE" ? "Có dữ liệu dinh dưỡng" : "Chưa có dữ liệu dinh dưỡng"}</small></div>
					<button type="button" class="secondary-button" data-swap-food-id="${f.id}">Chọn</button>
				</div>`).join("");
			} catch (err) {
				resultsEl.innerHTML = `<p class="metric-note">${esc(err.message || "Không tải được danh mục món.")}</p>`;
			}
		};
		renderList("");
		let timer;
		document.getElementById("diary-swap-search")?.addEventListener("input", (e) => {
			clearTimeout(timer);
			timer = setTimeout(() => renderList(e.target.value.trim()), 250);
		});
		resultsEl?.addEventListener("click", async (e) => {
			const btn = e.target.closest("[data-swap-food-id]");
			if (!btn) return;
			const newFoodId = Number(btn.dataset.swapFoodId);
			try {
				const payload = { foodId: newFoodId };
				if (Number.isFinite(curGrams) && curGrams > 0) payload.consumedGrams = curGrams;
				await diaryApi.updateItem(mealId, itemId, payload);
				invalidateDiaryAndDashboard();
				closeDiaryModal();
				showToast("Đã đổi món ăn.");
				await loadDiaryForDate(state.diaryDate);
			} catch (err) {
				showToast(err.message || "Không thể đổi món ăn.", "error");
			}
		});
		return true;
	}
	if (action === "diary-delete-meal") {
		const itemCount = Number(target.dataset.itemCount || 1);
		const lastItemNote = itemCount <= 1
			? `<p class="notice notice-warn">Đây là món cuối cùng trong bữa. Xóa món này cũng sẽ xóa bữa ăn khỏi nhật ký.</p>`
			: `<p class="metric-note">Chỉ xóa món <strong>${esc(foodName)}</strong>; các món còn lại trong bữa vẫn được giữ nguyên.</p>`;
		openDiaryActionModal("Xác nhận xóa món", `
			<p>Bạn có chắc muốn xóa <strong>${esc(foodName)}</strong> khỏi nhật ký ngày ${esc(state.diaryDate)}?</p>
			${lastItemNote}
			<div class="dialog-actions" style="margin-top:14px;display:flex;gap:8px;justify-content:flex-end">
				<button type="button" class="secondary-button" data-action="diary-modal-close">Hủy</button>
				<button type="button" class="primary-button" id="diary-confirm-delete-btn" style="background:#b91c1c;border-color:#b91c1c">Xác nhận xóa</button>
			</div>`);
		document.getElementById("diary-confirm-delete-btn")?.addEventListener("click", async () => {
			try {
				if (typeof diaryApi?.deleteItem === "function" && Number.isFinite(itemId) && itemId > 0) {
					await diaryApi.deleteItem(mealId, itemId);
				} else {
					await diaryApi.deleteMeal(mealId);
				}
				invalidateDiaryAndDashboard();
				closeDiaryModal();
				showToast("Đã xóa món khỏi nhật ký.");
				await loadDiaryForDate(state.diaryDate);
			} catch (err) {
				showToast(err.message || "Không thể xóa món.", "error");
			}
		});
		return true;
	}
	return false;
}
