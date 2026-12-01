const diaryMealTypes = ["BREAKFAST", "LUNCH", "DINNER", "SNACK"];
const diaryMealGoals = [500, 700, 550, 250];
const diaryMealIcons = ["☀", "☼", "☾", "✦"];
const diaryNutritionKeys = [
	["caloriesKcal", 2000, "kcal"],
	["proteinG", 130, "g"],
	["carbsG", 230, "g"],
	["fatG", 65, "g"]
];

function diaryNutritionValue(nutrition, key) {
	return nullableNumber(nutrition?.[key]);
}

function formatDiaryDate(dateValue) {
	const date = new Date(`${dateValue}T12:00:00`);
	const weekday = new Intl.DateTimeFormat("vi-VN", { weekday: "long" })
		.format(date)
		.replace(/^./u, (character) => character.toLocaleUpperCase("vi-VN"));
	const formattedDate = new Intl.DateTimeFormat("vi-VN", {
		day: "2-digit",
		month: "2-digit",
		year: "numeric"
	}).format(date);
	return `${dateValue === localDateInputValue() ? "Hôm nay, " : ""}${weekday} - ${formattedDate}`;
}

async function loadDiaryForDate(dateValue = state.diaryDate) {
	const requestId = ++state.diaryRequestId;
	state.diaryDate = dateValue;
	state.diaryMeals = [];
	state.diaryTotal = null;
	state.diarySummary = null;
	state.diaryError = null;
	state.diaryLoading = true;
	if (state.view === "diary") render();

	try {
		const history = await diaryApi.getDaily(dateValue);
		if (!Array.isArray(history?.meals)) {
			throw new Error("Phản hồi nhật ký từ máy chủ không đúng định dạng.");
		}
		if (requestId !== state.diaryRequestId || dateValue !== state.diaryDate || state.view !== "diary") return;
		state.diaryMeals = history.meals;
		state.diaryTotal = history.total || null;
        state.diarySummary = history.nutritionSummary;
	} catch (error) {
		if (requestId !== state.diaryRequestId || dateValue !== state.diaryDate || state.view !== "diary") return;
		state.diaryError = error.message || "Không thể tải nhật ký.";
		showToast(state.diaryError);
	} finally {
		if (requestId === state.diaryRequestId && state.view === "diary") {
			state.diaryLoading = false;
			render();
		}
	}
}

function diaryView(trends = false) {
    const summary = state.diarySummary;
    const groups = mealNames.map((name, index) => {
        const meals = state.diaryMeals.filter(meal => meal.mealType === diaryMealTypes[index]);
        return `<section class="surface surface-pad"><h2>${esc(name)}</h2>${meals.map(meal => `<p>${esc(summaryText(meal.nutritionSummary))}</p>${meal.items.map(item => `<div class="diary-food"><div class="meal-info"><strong>${esc(item.foodName)}</strong><small>${nutritionText(item.consumedGrams, " g")} - ${nutritionText(item.nutrition?.proteinG, " g đạm")}</small>${item.unverified ? '<small>Dinh dưỡng chưa được xác minh</small>' : ''}</div><strong>${nutritionText(item.nutrition?.caloriesKcal, " kcal")}</strong></div>`).join("")}`).join("") || '<p>Chưa ghi nhận món ăn.</p>'}</section>`;
    }).join("");
    const macroBars = trends && summary ? `<div class="bento-macro-grid">${diaryNutritionKeys.map(([k, fallback, unit]) => {
        const val = diaryNutritionValue(summary, k);
        const goalVal = state.me?.goals ? (k === "caloriesKcal" ? state.me.goals.dailyCaloriesKcal : k === "proteinG" ? state.me.goals.proteinTargetG : k === "carbsG" ? state.me.goals.carbsTargetG : state.me.goals.fatTargetG) : fallback;
        const pct = val != null && goalVal > 0 ? Math.min(100, Math.round((val / goalVal) * 100)) : 0;
        const label = k === "caloriesKcal" ? "Năng lượng" : k === "proteinG" ? "Chất đạm" : k === "carbsG" ? "Tinh bột" : "Chất béo";
        return `<div class="macro-bar-card"><div class="macro-bar-head"><span>${label}</span><strong>${val != null ? `${Math.round(val)} / ${Math.round(goalVal)} ${unit}` : "Chưa có dữ liệu"}</strong></div><div class="metric-meter"><span style="width:${pct}%"></span></div></div>`;
    }).join("")}</div>` : "";
    return `${pageHeading(trends ? "Thống kê & Xu hướng" : "Nhật ký món ăn", "Theo dõi bữa ăn và cân bằng dinh dưỡng mỗi ngày.", button("Thêm món", "recognition-upload", "primary", "plus"))}<section class="surface surface-pad diary-toolbar"><div class="diary-date-nav"><button class="secondary-button" data-action="date-prev">Ngày trước</button><label class="diary-date-control"><span>${esc(formatDiaryDate(state.diaryDate))}</span><input id="diary-date-picker" type="date" value="${esc(state.diaryDate)}" aria-label="Chọn ngày"></label><button class="secondary-button" data-action="date-next">Ngày sau</button></div><p class="diary-summary-line">${state.diaryLoading ? "Đang tải..." : esc(state.diaryError || summaryText(summary))}</p>${macroBars}</section>${state.diaryLoading || state.diaryError ? '' : groups}`;
}
