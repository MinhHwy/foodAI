let dashboardRequestId = 0;

async function loadDashboard() {
    const request = ++dashboardRequestId;
    state.dashboardLoading = true;
    state.dashboardError = null;
    state.dashboardSummary = null;
    try {
        const [history, nextMeal] = await Promise.allSettled([
            diaryApi.getDaily(localDateInputValue()),
            typeof nextMealApi !== "undefined" && typeof nextMealApi?.recommend === "function"
                ? nextMealApi.recommend({ limit: 3 })
                : Promise.resolve(null)
        ]);
        if (request !== dashboardRequestId || state.view !== "dashboard") return;
        if (history.status === "fulfilled") {
            state.dashboardSummary = history.value.nutritionSummary;
        } else {
            state.dashboardError = history.reason?.message || "Không tải được nhật ký hôm nay.";
        }
        if (nextMeal.status === "fulfilled" && nextMeal.value) {
            state.dashboardNextMeal = nextMeal.value;
        }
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

function dashboardMacroCard(label, consumed, target, unit) {
    const hasVal = consumed != null && Number.isFinite(Number(consumed));
    const hasTarget = target != null && Number(target) > 0;
    const pct = hasVal && hasTarget ? Math.min(100, Math.round((Number(consumed) / Number(target)) * 100)) : 0;
    const valueText = hasVal ? `${Math.round(Number(consumed))}${hasTarget ? ` / ${Math.round(Number(target))}` : ""} ${unit}` : "Chưa có dữ liệu";
    return `<div class="macro-bar-card">
        <div class="macro-bar-head"><span>${esc(label)}</span><strong>${esc(valueText)}</strong></div>
        <div class="metric-meter"><span style="width:${pct}%"></span></div>
    </div>`;
}

function dashboardView() {
    const summary = state.dashboardSummary;
    const goals = state.me?.goals || null;
    const nm = state.dashboardNextMeal;
    const mealLabels = { BREAKFAST: "Bữa sáng", LUNCH: "Bữa trưa", DINNER: "Bữa tối", SNACK: "Bữa phụ" };
    const nextDishes = (nm?.dishes || []).slice(0, 3).map(d => `
        <article class="dish-card">
            <div class="dish-card-head">
                <h3>${esc(d.nameVi)}</h3>
                <span class="dish-score">${Math.round(d.balanceScore)} điểm</span>
            </div>
            <p class="metric-note">${d.nutritionPerServing?.caloriesKcal != null ? `${Math.round(d.nutritionPerServing.caloriesKcal)} kcal` : "Chưa có dữ liệu dinh dưỡng"}</p>
            <div class="dish-card-actions">
                <button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${d.foodId ?? ""}" data-recipe-id="${d.recipeId ?? ""}" data-dish-name="${esc(d.nameVi)}">Nấu tại nhà</button>
                <button type="button" class="secondary-button" data-action="handoff-eat-out" data-food-id="${d.foodId ?? ""}" data-dish-name="${esc(d.nameVi)}">Ăn ngoài</button>
            </div>
        </article>`).join("");

    return `${pageHeading("Bảng điều khiển", `Xin chào ${state.user?.fullName || "bạn"}.`, button("Quét món ăn AI", "recognition-upload", "primary", "camera"))}
    <div class="bento-grid">
        <section class="surface surface-pad bento-span-7">
            <div class="section-title"><h2>Năng lượng & Dinh dưỡng hôm nay</h2>${button("Xem nhật ký", "diary", "secondary", "notebook-tabs")}</div>
            <p>${esc(state.dashboardLoading ? "Đang tải..." : state.dashboardError || summaryText(summary))}</p>
            <div class="bento-macro-grid">
                ${dashboardMacroCard("Calo", summary?.caloriesKcal, goals?.dailyCaloriesKcal, "kcal")}
                ${dashboardMacroCard("Chất đạm", summary?.proteinG, goals?.proteinTargetG, "g")}
                ${dashboardMacroCard("Tinh bột", summary?.carbsG, goals?.carbsTargetG, "g")}
                ${dashboardMacroCard("Chất béo", summary?.fatG, goals?.fatTargetG, "g")}
            </div>
        </section>
        <section class="surface surface-pad bento-span-5">
            <div class="section-title"><h2>Ghi nhận nhanh</h2></div>
            <p class="metric-note">Chụp hoặc tải ảnh bữa ăn để AI nhận diện, chỉnh khẩu phần và lưu vào nhật ký.</p>
            <div class="hero-actions" style="margin-top:12px">
                ${button("Tải ảnh lên", "recognition-upload", "primary", "image")}
                ${button("Thiết lập mục tiêu", goals ? "profile" : "setup-health", "secondary", "target")}
            </div>
        </section>
        <section class="surface surface-pad bento-span-12">
            <div class="section-title">
                <h2>Gợi ý ${esc(mealLabels[nm?.mealType] || "bữa ăn tiếp theo")}</h2>
                ${button("Xem tất cả gợi ý", "recommendations", "secondary", "sparkles")}
            </div>
            ${nextDishes ? `<div class="next-meal-grid">${nextDishes}</div>` : `<p class="metric-note">Mở mục Gợi ý thực đơn để xem các món phù hợp với mục tiêu và lượng calo còn lại hôm nay.</p>`}
        </section>
    </div>
    <section class="food-gallery"><h2>Danh mục món ăn</h2><p>${esc(state.catalogError || "Dinh dưỡng chưa có vẫn cho phép ghi nhận món ăn.")}</p>
    <div class="food-grid">${foods.map(food => foodCard(food)).join("")}</div></section>`;
}
