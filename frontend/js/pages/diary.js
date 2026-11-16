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
    return `${pageHeading(trends ? "Lịch sử dinh dưỡng" : "Nhật ký món ăn", "Bạn có thể ghi món khi chưa biết dinh dưỡng hoặc khối lượng.", button("Thêm món", "recognition-upload", "primary", "plus"))}<section class="surface surface-pad"><button data-action="date-prev">Ngày trước</button><input id="diary-date-picker" type="date" value="${esc(state.diaryDate)}"><button data-action="date-next">Ngày sau</button><p>${state.diaryLoading ? "Đang tải..." : esc(state.diaryError || summaryText(summary))}</p></section>${state.diaryLoading || state.diaryError ? '' : groups}`;
}
