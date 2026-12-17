// Catalog identity and quantity are independent of nutrition availability.
function nullableNumber(value) {
    if (value == null || (typeof value === "string" && value.trim() === "")) return null;
    const number = Number(value);
    return Number.isFinite(number) ? number : null;
}

function nutritionText(value, unit = "") {
    const number = nullableNumber(value);
    return number == null ? "Chưa có dữ liệu" : `${number.toLocaleString("vi-VN")}${unit}`;
}

function summarizeNutrition(items) {
    const valid = items.filter(item => item.nutrition &&
        ["caloriesKcal", "proteinG", "carbsG", "fatG"].every(key => nullableNumber(item.nutrition[key]) != null));
    const knownSubtotal = valid.length || !items.length
        ? Object.fromEntries(["caloriesKcal", "proteinG", "carbsG", "fatG"].map(key =>
            [key, valid.reduce((sum, item) => sum + Math.round(Number(item.nutrition[key]) * 100), 0) / 100])) : null;
    const status = !items.length ? "EMPTY" : !valid.length ? "UNKNOWN"
        : valid.length === items.length ? "COMPLETE" : "PARTIAL";
    return { status, total: ["EMPTY", "COMPLETE"].includes(status) ? knownSubtotal : null,
        knownSubtotal, missingItemCount: items.length - valid.length,
        containsUnverifiedData: valid.some(item => item.nutrition.unverified === true) };
}

function summaryText(summary) {
    if (!summary || summary.status === "UNKNOWN") return "Chưa đủ dữ liệu để tính dinh dưỡng.";
    const value = summary.total || summary.knownSubtotal;
    return `${summary.status === "PARTIAL" ? "Phần đã biết: " : "Tổng: "}${nutritionText(value?.caloriesKcal, " kcal")}` +
        (summary.missingItemCount ? ` · ${summary.missingItemCount} món chưa tính được` : "") +
        (summary.containsUnverifiedData ? " · Có dữ liệu chưa xác minh" : "");
}

let catalogRequestId = 0;
let catalogSearchTimer;
async function loadCatalog(q = state.search || "", page = 0) {
    const requestId = ++catalogRequestId;
    state.catalogLoading = true;
    state.catalogError = null;
    try {
        const result = apiResponseData(await apiFetch(`/api/v1/foods?q=${encodeURIComponent(q)}&page=${page}&size=20`));
        if (requestId !== catalogRequestId) return;
        state.catalogItems = result.items;
        foods = result.items.map(food => ({ ...food, name: food.nameVi,
            calories: null, protein: null, carbs: null, fat: null, image: 0 }));
        state.catalogPage = result.page;
        state.catalogPages = result.totalPages;
    } catch (error) {
        if (requestId !== catalogRequestId) return;
        state.catalogItems = [];
        foods = [];
        state.catalogError = error.message;
    } finally {
        if (requestId === catalogRequestId) {
            state.catalogLoading = false;
            if (["recognition-search", "dashboard", "recommendations", "admin"].includes(state.view)) render();
        }
    }
}

function recognitionQuantity(item) {
    return nullableNumber(Object.hasOwn(item, "userGrams") ? item.userGrams : item.estimatedGrams);
}
