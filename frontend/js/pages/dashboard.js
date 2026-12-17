let dashboardRequestId = 0;

function dashboardContextKey() {
	// In-memory correlation only, never persisted or logged as health/access data.
	let day;
	try { day = localDateInputValue(); } catch { day = 'INVALID_TIMEZONE'; }
	return JSON.stringify([getToken(), state.authenticated, state.user?.id, state.me?.profile, state.me?.goals, state.me?.settings, day]);
}

function invalidateDashboardContext() {
	dashboardRequestId++;
	state.dashboardNextMeal = null;
	state.dashboardNextMealError = null;
	state.dashboardContext = null;
	state.dashboardSummary = null;
	state.dashboardMeals = [];
	state.dashboardLoading = false;
}

async function loadDashboard() {
	invalidateDashboardContext();
	const context = dashboardContextKey();
	state.dashboardContext = context;
	const request = ++dashboardRequestId;
	state.dashboardLoading = true;
	state.dashboardError = null;
	state.dashboardSummary = null;
	state.dashboardMeals = [];
	if (state.view === 'dashboard') render();
	try {
		const [history, nextMeal] = await Promise.allSettled([
			diaryApi.getDaily(localDateInputValue()),
			typeof nextMealApi !== "undefined" && typeof nextMealApi?.recommend === "function"
				? nextMealApi.recommend({ limit: 3 })
				: Promise.resolve(null),
			typeof refreshStreakDays === "function" ? refreshStreakDays() : Promise.resolve()
		]);
		if (request !== dashboardRequestId || state.view !== "dashboard" || context !== dashboardContextKey()) return;
		if (history.status === "fulfilled") {
			state.dashboardSummary = history.value?.nutritionSummary || null;
			state.dashboardMeals = Array.isArray(history.value?.meals) ? history.value.meals : [];
		} else {
			state.dashboardError = history.reason?.message || "Không tải được nhật ký hôm nay.";
		}
		if (nextMeal.status === "fulfilled" && nextMeal.value) {
			state.dashboardNextMeal = nextMeal.value;
		} else if (nextMeal.status === 'rejected') {
			state.dashboardNextMealError = nextMeal.reason?.message || 'Chưa tải được gợi ý mới.';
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
	const hasTarget = target != null && Number.isFinite(Number(target)) && Number(target) > 0;
	const pct = hasVal && hasTarget ? Math.min(100, Math.round((Number(consumed) / Number(target)) * 100)) : 0;
	const fmt = (v) => (typeof fmtNumber === "function" ? fmtNumber(v) : String(Math.round(Number(v))));
	const valueText = hasVal
		? `${fmt(consumed)}${hasTarget ? ` / ${fmt(target)}` : ""} ${unit}`
		: "Chưa có dữ liệu";
	return `<div class="macro-bar-card">
		<div class="macro-bar-head"><span>${esc(label)}</span><strong>${esc(valueText)}</strong></div>
		${hasVal && hasTarget ? `<div class="metric-meter"><span style="width:${pct}%"></span></div>` : ""}
	</div>`;
}

function dashboardView() {
	if (state.dashboardContext && state.dashboardContext !== dashboardContextKey()) invalidateDashboardContext();
	const summary = state.dashboardSummary;
	const nutrition = nutritionSummaryDisplay(summary);
	const goals = summary?.status === 'PARTIAL' ? null : displayNutritionGoals();
	const display = typeof profileDisplay === "function"
		? profileDisplay()
		: { name: state.user?.fullName || "bạn", goalLabel: "Chưa đặt mục tiêu", allergies: [], allergyDeclarationStatus: "UNDECLARED" };
	const ic = typeof icon === "function" ? icon : () => "";
	const nm = state.dashboardNextMeal;
	const mealLabels = { BREAKFAST: "Bữa sáng", LUNCH: "Bữa trưa", DINNER: "Bữa tối", SNACK: "Bữa phụ" };
	const streakDays = typeof state.streakDays === "number" ? state.streakDays : 0;

	const heroSection = `<section class="bento-hero bento-span-7 card-enter">
		<img src="images/4360301e-fdba-4722-84fa-df1e0c6747de.png" alt="Món ăn Việt Nam tươi ngon" class="bento-hero-bg" loading="eager">
		<div class="bento-hero-scrim" aria-hidden="true"></div>
		<div class="bento-hero-content">
			<span class="hero-kicker">${ic("sparkles", 13)} HÔM NAY ĂN GÌ?</span>
			<h1>Xin chào ${esc(display.name)}</h1>
			<p>${goals?.dailyCaloriesKcal
				? `Mục tiêu hôm nay: <strong>${esc(fmtNumber(goals.dailyCaloriesKcal))} kcal</strong> · Chuỗi ghi nhật ký: <strong>${streakDays} ngày</strong>.`
				: "Chụp ảnh món ăn để AI nhận diện tức thì, hoặc khám phá gợi ý bữa ăn chuẩn vị Việt."}</p>
			<div class="hero-actions">
				<button type="button" class="primary-button" data-action="recognition-upload">${ic("camera", 15)}<span>Quét món AI</span></button>
				<button type="button" class="accent-button" data-action="recommendations">${ic("sparkles", 15)}<span>Gợi ý bữa ăn</span></button>
			</div>
		</div>
	</section>`;

	const quickActions = `<section class="surface surface-pad bento-span-5 bento-quick-panel card-enter">
		<div class="section-title"><h2>Thao tác nhanh</h2><span class="tag">${ic("zap", 12)} 1 chạm</span></div>
		<div class="bento-quick-grid">
			<button type="button" class="quick-tile is-emerald" data-action="recognition-upload">
				<span class="quick-tile-icon">${ic("scan-line", 20)}</span>
				<strong>Quét món AI</strong>
				<small>Chụp hoặc tải ảnh</small>
			</button>
			<button type="button" class="quick-tile is-slate" data-action="diary">
				<span class="quick-tile-icon">${ic("notebook-tabs", 20)}</span>
				<strong>Nhật ký</strong>
				<small>Theo dõi bữa ăn</small>
			</button>
			<button type="button" class="quick-tile is-amber" data-action="recommendations">
				<span class="quick-tile-icon">${ic("sparkles", 20)}</span>
				<strong>Gợi ý món</strong>
				<small>Nấu ăn &amp; Ăn ngoài</small>
			</button>
			<button type="button" class="quick-tile is-sky" data-action="nearby">
				<span class="quick-tile-icon">${ic("map-pin", 20)}</span>
				<strong>Quán ăn &amp; Mua sắm</strong>
				<small>Tìm địa điểm gần bạn</small>
			</button>
		</div>
	</section>`;

	const mealsToday = Array.isArray(state.dashboardMeals) ? state.dashboardMeals : [];
	const loggedItems = mealsToday.flatMap((m) => Array.isArray(m.items) ? m.items : []);
	const hasLoggedMeals = mealsToday.length > 0 || loggedItems.length > 0;
	const hasNutritionTotals = nutrition && [nutrition.caloriesKcal, nutrition.proteinG, nutrition.carbsG, nutrition.fatG].some(v => v != null);

	let nutritionBody;
	if (state.dashboardLoading) {
		nutritionBody = typeof skeletonCard === "function" ? `${skeletonCard(2)}` : `<p>Đang tải...</p>`;
	} else if (state.dashboardError) {
		nutritionBody = typeof errorState === "function"
			? errorState("Chưa tải được nhật ký hôm nay", state.dashboardError, "dashboard")
			: `<p role="alert">${esc(state.dashboardError)}</p>`;
	} else if (!hasLoggedMeals && !hasNutritionTotals) {
		nutritionBody = typeof emptyState === "function"
			? emptyState("utensils", "Hôm nay bạn chưa ghi nhận bữa ăn nào", "Quét ảnh món ăn hoặc thêm nhanh trong Nhật ký để theo dõi năng lượng và macro.", button("Ghi nhận bữa đầu tiên", "recognition-upload", "primary", "plus"))
			: `<p>${esc(summaryText(summary))}</p>`;
	} else if (hasLoggedMeals && !hasNutritionTotals) {
		const dishList = loggedItems.slice(0, 4).map((it) => `<li><strong>${esc(it.foodName || "Món ăn")}</strong>${it.consumedGrams != null ? ` · ${esc(nutritionText(it.consumedGrams, " g"))}` : " · Chưa nhập khối lượng"}</li>`).join("");
		nutritionBody = `<div class="dashboard-partial-diary">
			<p class="metric-note" style="margin:0 0 8px">Đã ghi nhận <strong>${loggedItems.length || mealsToday.length} món</strong> hôm nay, nhưng hiện chưa có đủ dữ liệu dinh dưỡng để tính tổng calo/macro.</p>
			${dishList ? `<ul class="dashboard-logged-list">${dishList}</ul>` : ""}
			<div class="hero-actions" style="margin-top:10px">${button("Xem & sửa trong Nhật ký", "diary", "secondary", "notebook-tabs")}</div>
		</div>`;
	} else {
		nutritionBody = `<p class="metric-note" style="margin:0 0 10px">${esc(summaryText(summary))}</p>
			<div class="bento-macro-grid">
				${dashboardMacroCard("Calo", nutrition?.caloriesKcal, goals?.dailyCaloriesKcal, "kcal")}
				${dashboardMacroCard("Chất đạm", nutrition?.proteinG, goals?.proteinTargetG, "g")}
				${dashboardMacroCard("Tinh bột", nutrition?.carbsG, goals?.carbsTargetG, "g")}
				${dashboardMacroCard("Chất béo", nutrition?.fatG, goals?.fatTargetG, "g")}
			</div>`;
	}

	const nextDishes = (nm?.dishes || []).slice(0, 3).map((d) => {
		const parsedName = typeof splitDishNameAndMeta === "function" ? splitDishNameAndMeta(d.nameVi) : { displayName: d.nameVi || "Món ăn", searchName: d.nameVi || "Món ăn", metaTags: [] };
		const imgUrl = typeof foodImageSrc === "function" ? foodImageSrc(d) : "images/food-placeholder.svg";
		const kcalText = d.nutritionPerServing?.caloriesKcal != null
			? `${typeof fmtNumber === "function" ? fmtNumber(d.nutritionPerServing.caloriesKcal) : Math.round(d.nutritionPerServing.caloriesKcal)} kcal / phần`
			: "Chưa có dữ liệu dinh dưỡng";
		return `<article class="bento-dish-card">
			<div class="bento-dish-photo">
				<img src="${esc(imgUrl)}" alt="${esc(parsedName.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
			</div>
			<div class="bento-dish-body">
				<h3>${esc(parsedName.displayName)}</h3>
				<p class="metric-note">${esc(kcalText)}</p>
				<div class="dish-card-actions">
					${d.cookHomeAvailable
						? `<button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${d.foodId ?? ""}" data-recipe-id="${d.recipeId ?? ""}" data-dish-name="${esc(parsedName.displayName)}">Nấu tại nhà</button>`
						: `<span class="tag" title="Món này chưa có công thức nấu tại nhà">Chưa có công thức</span>`}
					<button type="button" class="secondary-button" data-action="handoff-eat-out" data-food-id="${d.foodId ?? ""}" data-dish-name="${esc(parsedName.searchName)}">Tìm quán ăn</button>
				</div>
			</div>
		</article>`;
	}).join("");

	return `<div class="bento-grid">
		${heroSection}
		${quickActions}
		<section class="surface surface-pad bento-span-7 card-enter">
			<div class="section-title">
				<h2>${ic("activity", 16)} Năng lượng &amp; Dinh dưỡng hôm nay</h2>
				${button("Mở nhật ký", "diary", "secondary", "notebook-tabs")}
			</div>
			${nutritionBody}
		</section>
		<section class="surface surface-pad bento-span-5 bento-wellness-card card-enter">
			<div class="section-title">
				<h2>${ic("flame", 16)} Hồ sơ &amp; Chuỗi hoạt động</h2>
				${button("Hồ sơ", "profile", "quiet", "user-round")}
			</div>
			<div class="bento-streak-row">
				<div class="bento-streak-num"><strong>${streakDays}</strong><span>ngày liên tiếp</span></div>
				<div class="bento-streak-meta">
					<p><strong>Mục tiêu:</strong> ${esc(display.goalLabel)}</p>
					<p><strong>Dị ứng:</strong> ${display.allergies.length ? esc(display.allergies.map((a) => a.label).join(", ")) : (display.allergyDeclarationStatus === "NONE_DECLARED" ? "Không có dị ứng" : "Chưa khai báo")}</p>
				</div>
			</div>
			<div class="hero-actions" style="margin-top:12px">
				${button(goals ? "Điều chỉnh mục tiêu" : "Thiết lập mục tiêu", "setup-health", "secondary", "target")}
				${button("Sở thích & Dị ứng", "onboarding", "quiet", "sliders-horizontal")}
			</div>
		</section>
		<section class="surface surface-pad bento-span-12 card-enter">
			<div class="section-title">
				<div>
					<h2>${ic("sparkles", 16)} Gợi ý ${esc(mealLabels[nm?.mealType] || "bữa ăn tiếp theo")}</h2>
					<p>Chọn nhanh món nấu tại nhà hoặc tìm quán ăn ngoài gần bạn</p>
				</div>
				<div class="hero-actions">
					${button("Xem tất cả gợi ý", "recommendations", "secondary", "arrow-right")}
				</div>
			</div>
			${state.dashboardNextMealError
				? (typeof errorState === "function"
					? errorState("Không tải được gợi ý", state.dashboardNextMealError, "recommendations")
					: `<p role="alert">${esc(typeof formatUserFacingError === "function" ? formatUserFacingError(state.dashboardNextMealError) : state.dashboardNextMealError)}</p>`)
				: (nextDishes
					? `<div class="bento-dish-grid">${nextDishes}</div>`
					: (typeof emptyState === "function"
						? emptyState("sparkles", "Chưa có gợi ý bữa ăn", "Mở mục Gợi ý & Nấu ăn để chọn theo ngân sách, số người và sở thích của bạn.", button("Khám phá gợi ý", "recommendations", "primary", "sparkles"))
						: `<p class="metric-note">Mở mục Gợi ý thực đơn để xem các món phù hợp với mục tiêu và lượng calo còn lại hôm nay.</p>`))}
		</section>
	</div>`;
}
