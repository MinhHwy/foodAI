function discoveryComingSoonHtml() {
	const header = typeof pageHeading === "function"
		? pageHeading("Khám phá", "Tính năng khám phá món ăn mới sẽ ra mắt ở đợt DISCOVERY-01.", typeof button === "function" ? button("Về Gợi ý & Nấu ăn", "recommendations", "primary", "chef-hat") : "")
		: "<h1>Khám phá</h1>";
	const body = typeof emptyState === "function"
		? emptyState("compass", "Sắp ra mắt ở DISCOVERY-01", "FoodAI đang hoàn thiện trải nghiệm Khám phá món ăn mới. Không hiển thị dữ liệu quán ăn hay gợi ý giả trong giai đoạn này.", typeof button === "function" ? button("Mở Gợi ý & Nấu ăn", "recommendations", "primary", "chef-hat") : "")
		: "<p>Tính năng Khám phá sẽ ra mắt ở DISCOVERY-01.</p>";
	return `<div class="rec-page">${header}<section class="surface surface-pad card-enter">${body}</section></div>`;
}

function mobileNavigation() {
	return `<nav class="mobile-nav" aria-label="Điều hướng chính">
		<span class="mobile-nav-indicator" aria-hidden="true"></span>
		<button type="button" data-action="dashboard" class="${state.view === "dashboard" ? "is-active" : ""}">${icon("house", 18)}<span>Trang chủ</span></button>
		<button type="button" data-action="diary" class="${state.view === "diary" || state.view === "trends" ? "is-active" : ""}">${icon("notebook-tabs", 18)}<span>Nhật ký</span></button>
		<button type="button" data-action="open-camera" class="scan-tab" aria-label="Quét món ăn">${icon("camera", 21)}</button>
		<button type="button" data-action="recommendations" class="${state.view.startsWith("recommend") || state.view === "cook-home" ? "is-active" : ""}">${icon("chef-hat", 18)}<span>Gợi ý</span></button>
		<button type="button" data-action="discovery" class="${state.view === "discovery" ? "is-active" : ""}">${icon("compass", 18)}<span>Khám phá</span></button>
	</nav>`;
}

function streakBadgeHtml() {
	const days = typeof state.streakDays === "number" ? state.streakDays : null;
	if (days === null) {
		return `<span class="streak" title="Chuỗi ngày ghi nhật ký liên tiếp">${icon("flame", 13)} -- ngày</span>`;
	}
	return `<span class="streak" title="Chuỗi ngày ghi nhật ký liên tiếp từ dữ liệu thật">${icon("flame", 13)} ${days} ngày</span>`;
}

function appShell(content) {
	const titleMap = {
		dashboard: "Tổng quan dinh dưỡng",
		"recognition-upload": "Nhận diện món ăn AI",
		"recognition-selected": "Nhận diện món ăn AI",
		"recognition-camera": "Nhận diện món ăn AI",
		"recognition-processing": "Đang phân tích món ăn",
		"recognition-single": "Kết quả nhận diện",
		"recognition-multi": "Kết quả nhận diện",
		"recognition-save": "Lưu vào nhật ký",
		"recognition-search": "Chọn món thay thế",
		diary: "Nhật ký ăn uống",
		trends: "Thống kê & Xu hướng",
		"diary-empty": "Nhật ký ăn uống",
		"calorie-status": "Trạng thái năng lượng",
		recommendations: "Gợi ý bữa ăn",
		"recommend-detail": "Chi tiết món gợi ý",
		"cook-home": "Nấu tại nhà",
		"eat-out": "Ăn ngoài",
		profile: "Hồ sơ cá nhân",
		settings: "Cài đặt tài khoản",
		onboarding: "Thiết lập nhanh",
		"setup-health": "Hồ sơ sức khỏe",
		"setup-goal": "Mục tiêu dinh dưỡng",
		"setup-calories": "Điều chỉnh calo & macro",
		nearby: "Địa điểm gần tôi",
		discovery: "Khám phá",
		admin: "Bảng điều khiển Quản trị"
	};
	const isAdmin = state.user?.role === "ADMIN";
	const activeNav = state.view.startsWith("admin")
		? "admin"
		: state.view.startsWith("recognition")
		? "recognition-upload"
		: state.view.startsWith("recommend") || state.view === "cook-home"
			? "recommendations"
			: state.view === "diary" || state.view === "trends"
				? "diary"
				: state.view === "discovery"
					? "discovery"
					: state.view.startsWith("setup") || state.view === "profile" || state.view === "settings" || state.view === "onboarding"
						? "profile"
						: "dashboard";

	const goalTag = state.me?.goals?.goalType ? (GOAL_LABELS[state.me.goals.goalType] || "Đang hoạt động") : "Chưa đặt mục tiêu";

	return `<div class="app-shell ${state.mobilePreview ? "mobile-preview" : ""}">
		<aside class="sidebar">
			<button type="button" class="brand" data-action="dashboard">
				<span class="brand-mark">${icon("leaf", 19)}</span>
				<span class="brand-copy"><strong>FoodAI</strong><span>ẨM THỰC &amp; SỨC KHỎE</span></span>
			</button>
			<nav class="side-nav" aria-label="Điều hướng chính">
				<button type="button" class="nav-link ${activeNav === "dashboard" ? "is-active" : ""}" data-action="dashboard">${icon("layout-dashboard")}<span>Trang chủ</span></button>
				<button type="button" class="nav-link ${activeNav === "recognition-upload" ? "is-active" : ""}" data-action="recognition-upload">${icon("scan-line")}<span>Quét món AI</span></button>
				<button type="button" class="nav-link ${activeNav === "diary" ? "is-active" : ""}" data-action="diary">${icon("notebook-tabs")}<span>Nhật ký ăn uống</span></button>
				<button type="button" class="nav-link ${activeNav === "recommendations" ? "is-active" : ""}" data-action="recommendations">${icon("chef-hat")}<span>Gợi ý &amp; Nấu ăn</span></button>
				<button type="button" class="nav-link ${activeNav === "discovery" ? "is-active" : ""}" data-action="discovery">${icon("compass")}<span>Khám phá</span></button>
				<button type="button" class="nav-link ${activeNav === "profile" ? "is-active" : ""}" data-action="profile">${icon("user-round")}<span>Hồ sơ cá nhân</span></button>
				${isAdmin ? `<button type="button" class="nav-link ${activeNav === "admin" ? "is-active" : ""}" data-action="admin">${icon("shield-check")}<span>Quản trị hệ thống</span></button>` : ""}
			</nav>
			<button type="button" class="sidebar-profile" data-action="profile">
				<span class="avatar">${esc(initials(state.user?.fullName))}</span>
				<span class="sidebar-profile-copy"><strong>${esc(state.user?.fullName || "Tài khoản FoodAI")}</strong><small>${esc(goalTag)}</small></span>
			</button>
		</aside>
		<section class="workspace">
			<header class="topbar">
				<div class="topbar-title"><span>${titleMap[state.view] || "FoodAI"}</span></div>
				<div class="topbar-actions">
					${streakBadgeHtml()}
					<button type="button" class="icon-button" data-action="nearby" aria-label="Địa điểm gần tôi">${icon("map-pin", 17)}</button>
					<button type="button" class="icon-button" data-action="settings" aria-label="Cài đặt">${icon("settings-2", 17)}</button>
					<button type="button" class="topbar-profile" data-action="profile" aria-label="Hồ sơ cá nhân"><span class="avatar">${esc(initials(state.user?.fullName))}</span></button>
					<button type="button" class="primary-button" data-action="recognition-upload">${icon("camera", 15)}<span>Quét món ngay</span></button>
				</div>
			</header>
			<section class="content">${content}</section>
		</section>
		${mobileNavigation()}
	</div>`;
}
