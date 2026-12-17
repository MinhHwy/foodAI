function discoveryComingSoonHtml() {
	const header = typeof pageHeading === "function"
		? pageHeading("Khám phá", "Tính năng khám phá món ăn mới sẽ ra mắt ở đợt DISCOVERY-01.", typeof button === "function" ? button("Về Gợi ý & Nấu ăn", "recommendations", "primary", "sparkles") : "")
		: "<h1>Khám phá</h1>";
	const body = typeof emptyState === "function"
		? emptyState("compass", "Sắp ra mắt ở DISCOVERY-01", "FoodAI đang hoàn thiện trải nghiệm Khám phá món ăn mới. Không hiển thị dữ liệu quán ăn hay gợi ý giả trong giai đoạn này.", typeof button === "function" ? button("Mở Gợi ý & Nấu ăn", "recommendations", "primary", "sparkles") : "")
		: "<p>Tính năng Khám phá sẽ ra mắt ở DISCOVERY-01.</p>";
	return `<div class="rec-page">${header}<section class="surface surface-pad card-enter">${body}</section></div>`;
}

function mobileNavigation() {
	return `<nav class="mobile-nav" aria-label="Điều hướng chính">
		<button type="button" data-action="dashboard" class="${state.view === "dashboard" ? "is-active" : ""}">${icon("house", 18)}<span>Trang chủ</span></button>
		<button type="button" data-action="diary" class="${state.view === "diary" || state.view === "trends" ? "is-active" : ""}">${icon("notebook-tabs", 18)}<span>Nhật ký</span></button>
		<button type="button" data-action="open-camera" class="scan-tab" aria-label="Quét món ăn">${icon("camera", 21)}</button>
		<button type="button" data-action="recommendations" class="${state.view.startsWith("recommend") || state.view === "cook-home" || state.view === "eat-out" || state.view === "nearby" ? "is-active" : ""}">${icon("sparkles", 18)}<span>Gợi ý</span></button>
		<button type="button" data-action="profile" class="${state.view === "profile" || state.view === "settings" ? "is-active" : ""}">${icon("user-round", 18)}<span>Cá nhân</span></button>
	</nav>`;
}

function streakBadgeHtml() {
	const days = typeof state.streakDays === "number" ? state.streakDays : null;
	if (days === null) {
		return `<span class="streak" title="Chuỗi ngày ghi nhật ký liên tiếp">${icon("flame", 13)} 0 ngày</span>`;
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
		: state.view.startsWith("recommend") || state.view === "cook-home" || state.view === "eat-out" || state.view === "nearby"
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
				<button type="button" class="nav-link ${activeNav === "recommendations" ? "is-active" : ""}" data-action="recommendations">${icon("sparkles")}<span>Gợi ý &amp; Nấu ăn</span></button>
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
				<div class="topbar-title">${titleMap[state.view] || "FoodAI"}</div>
				<div class="topbar-actions">
					${streakBadgeHtml()}
					<button type="button" class="icon-button" data-action="nearby" aria-label="Địa điểm gần tôi">${icon("map-pin", 17)}</button>
					<button type="button" class="icon-button" data-action="settings" aria-label="Cài đặt">${icon("settings-2", 17)}</button>
					<button type="button" class="primary-button" data-action="recognition-upload">${icon("camera", 15)}<span>Quét món ngay</span></button>
				</div>
			</header>
			<section class="content">${content}</section>
		</section>
		${mobileNavigation()}
	</div>`;
}

function adminShell(content) {
	const tabs = typeof ADMIN_TABS !== "undefined" && Array.isArray(ADMIN_TABS) ? ADMIN_TABS : [
		{ id: "dashboard", label: "Tổng quan", icon: "bar-chart-3" },
		{ id: "users", label: "Người dùng", icon: "users" },
		{ id: "foods", label: "Món ăn cơ sở", icon: "utensils" },
		{ id: "variants", label: "Biến thể (HITL)", icon: "layers" },
		{ id: "portions", label: "Khẩu phần", icon: "scale" },
		{ id: "recipes", label: "Công thức", icon: "chef-hat" },
		{ id: "prices", label: "Giá tham khảo", icon: "coins" },
		{ id: "recognition-feedback", label: "Phản hồi AI", icon: "message-square-warning" },
		{ id: "locations", label: "Địa điểm", icon: "map-pin" },
		{ id: "audit-logs", label: "Audit Logs", icon: "file-clock" },
		{ id: "system-health", label: "System Health", icon: "activity" }
	];
	const activeTabId = (typeof window !== "undefined" && window.FoodAIAdminState?.tab) || "dashboard";
	const activeTabObj = tabs.find((t) => t.id === activeTabId) || tabs[0];
	const writeEnabled = Boolean(typeof window !== "undefined" && window.FoodAIAdminState?.writeCapabilityEnabled);

	return `<div class="app-shell admin-workspace-shell ${state.mobilePreview ? "mobile-preview" : ""}">
		<aside class="sidebar admin-sidebar" aria-label="Không gian Quản trị Hệ thống">
			<button type="button" class="brand" data-action="admin-tab" data-tab="dashboard">
				<span class="brand-mark">${icon("shield-check", 19)}</span>
				<span class="brand-copy"><strong>FoodAI Admin</strong><span>QUẢN TRỊ HỆ THỐNG</span></span>
			</button>
			<nav class="side-nav admin-side-nav" aria-label="Điều hướng phân hệ quản trị">
				${tabs.map((t) => `<button type="button" class="nav-link ${activeTabId === t.id ? "is-active" : ""}" data-action="admin-tab" data-tab="${t.id}">${icon(t.icon)}<span>${esc(t.label)}</span></button>`).join("")}
			</nav>
			<div class="sidebar-profile admin-sidebar-profile" role="status" aria-label="Tài khoản Quản trị đang đăng nhập">
				<span class="avatar">${esc(initials(state.user?.fullName || "FoodAI Admin"))}</span>
				<span class="sidebar-profile-copy"><strong>${esc(state.user?.fullName || "FoodAI Admin")}</strong><small>Quản trị viên hệ thống (ADMIN)</small></span>
			</div>
		</aside>
		<section class="workspace admin-workspace">
			<header class="topbar admin-topbar">
				<div class="topbar-title">Không gian Quản trị · ${esc(activeTabObj?.label || "Tổng quan")}</div>
				<div class="topbar-actions admin-topbar-actions">
					<span class="admin-pill ${writeEnabled ? "is-ok" : "is-warn"}">${writeEnabled ? "Ghi dữ liệu: BẬT" : "Chỉ đọc (HITL DEV)"}</span>
					<button type="button" class="secondary-button" data-action="dashboard">${icon("arrow-left", 15)}<span>Giao diện User</span></button>
				</div>
			</header>
			<section class="content admin-content">${content}</section>
		</section>
	</div>`;
}
