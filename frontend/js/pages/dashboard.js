let dashboardRequestId = 0;
async function loadDashboard() {
    const request = ++dashboardRequestId;
    state.dashboardLoading = true;
    state.dashboardError = null;
    state.dashboardSummary = null;
    try {
        const history = await diaryApi.getDaily(localDateInputValue());
        if (request !== dashboardRequestId || state.view !== "dashboard") return;
        state.dashboardSummary = history.nutritionSummary;
    } catch (error) {
        if (request !== dashboardRequestId) return;
        state.dashboardError = error.message;
    } finally {
        if (request === dashboardRequestId) {
            state.dashboardLoading = false;
            if (state.view === "dashboard") render();
        }
    }
}
function dashboardView() {
    return `${pageHeading("Bảng điều khiển", `Xin chào ${state.user?.fullName || "bạn"}.`, button("Nhận diện món ăn", "recognition-upload", "primary", "camera"))}
        <section class="surface surface-pad"><h2>Nhật ký hôm nay</h2>
        <p>${esc(state.dashboardLoading ? "Đang tải..." : state.dashboardError || summaryText(state.dashboardSummary))}</p>
        ${button("Xem nhật ký", "diary", "secondary", "notebook-tabs")}</section>
        <section class="food-gallery"><h2>Danh mục món ăn</h2><p>${esc(state.catalogError || "Dinh dưỡng chưa có vẫn cho phép ghi nhận món ăn.")}</p>
        <div class="food-grid">${foods.map(food => foodCard(food)).join("")}</div></section>`;
}
