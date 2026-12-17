const ADMIN_TABS = [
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

const ADMIN_EDITABLE_TABS = new Set(["users", "foods", "variants", "portions"]);
const ADMIN_READONLY_TABS = new Set(["recipes", "prices", "recognition-feedback", "locations", "audit-logs", "system-health"]);

function createInitialAdminState() {
	return {
		tab: "dashboard",
		days: 30,
		loading: false,
		error: "",
		trendsError: "",
		summary: null,
		hitlOverview: null,
		trends: null,
		systemHealth: null,
		staticStoresCount: null,
		writeCapabilityEnabled: false,
		writeCapabilityNote: "",
		list: { items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 },
		q: "",
		statusFilter: "",
		modal: null,
		submitting: false,
		requestSeq: 0
	};
}

const adminState = createInitialAdminState();

function resetAdminState() {
	const fresh = createInitialAdminState();
	Object.keys(fresh).forEach((k) => { adminState[k] = fresh[k]; });
}

if (typeof window !== "undefined") {
	window.FoodAIAdminState = adminState;
	window.FoodAIAdminReset = resetAdminState;
}

function adminRegionLabel(region) {
	if (!region) return "Chưa chọn vùng";
	if (String(region).toUpperCase() === "DN_PILOT") return "Đà Nẵng (giá tham khảo)";
	return String(region);
}

function adminSanitizeText(text) {
	return String(text ?? "").replace(/\bDN_PILOT\b/g, "Đà Nẵng (giá tham khảo)");
}

const ADMIN_RESOURCE_LABELS = {
	users: "Người dùng",
	foods: "Món ăn cơ sở",
	variants: "Biến thể",
	portions: "Khẩu phần",
	recipes: "Công thức nấu tại nhà",
	prices: "Giá tham khảo",
	"recognition-feedback": "Phản hồi nhận diện AI",
	locations: "Địa điểm & Bản đồ",
	"audit-logs": "Nhật ký hệ thống (Audit Logs)",
	"system-health": "Trạng thái hệ thống"
};

function adminResourceLabel(res) {
	return ADMIN_RESOURCE_LABELS[String(res || "")] || String(res || "—");
}

const ADMIN_FIELD_LABELS = {
	id: "Mã bản ghi",
	key: "Mã định danh",
	email: "Email",
	fullName: "Họ và tên",
	role: "Vai trò",
	status: "Trạng thái",
	createdAt: "Thời điểm tạo",
	nameVi: "Tên tiếng Việt",
	nameEn: "Tên tiếng Anh",
	regionVi: "Vùng miền",
	catalogStatus: "Trạng thái hiển thị",
	nutritionStatus: "Trạng thái dinh dưỡng",
	caloriesKcal: "Calories / 100g (kcal)",
	proteinG: "Protein / 100g (g)",
	carbsG: "Carbs / 100g (g)",
	fatG: "Fat / 100g (g)",
	dataQuality: "Chất lượng dữ liệu",
	verificationStatus: "Mức độ kiểm chứng",
	nutritionSource: "Nguồn dinh dưỡng",
	standardServingLabel: "Nhãn khẩu phần chuẩn",
	standardServingGrams: "Khối lượng chuẩn (g)",
	variantCount: "Tổng số biến thể",
	availableVariantCount: "Biến thể có dinh dưỡng",
	portionCount: "Tổng số khẩu phần",
	modelClassLabel: "Nhãn lớp YOLOv8",
	foodId: "Mã món cơ sở",
	foodNameVi: "Món ăn cơ sở",
	variantId: "Mã biến thể",
	variantNameVi: "Biến thể",
	variantKey: "Khóa biến thể",
	isOther: "Tùy chọn Khác (HITL)",
	active: "Đang kích hoạt",
	portionKey: "Khóa khẩu phần",
	labelVi: "Nhãn khẩu phần",
	servingUnit: "Đơn vị phục vụ",
	grams: "Khối lượng (g)",
	weightBasis: "Cơ sở ước lượng",
	basisNote: "Ghi chú khẩu phần",
	title: "Tên công thức",
	category: "Nhóm món",
	servings: "Khẩu phần gốc (người)",
	ingredientCount: "Số nguyên liệu",
	pricedIngredientCount: "Nguyên liệu có giá",
	stepCount: "Số bước chế biến",
	sourceName: "Nguồn biên soạn",
	notKitchenTested: "Chưa kiểm nghiệm bếp thực tế",
	allergenSafetyVerified: "Đã xác minh dị ứng",
	readOnly: "Chế độ chỉ đọc",
	dataOrigin: "Nguồn nạp dữ liệu",
	priceType: "Loại giá",
	itemKey: "Khóa mục giá",
	region: "Khu vực",
	basisQuantity: "Định lượng cơ sở",
	unit: "Đơn vị",
	currency: "Tiền tệ",
	lower: "Giá thấp nhất",
	upper: "Giá cao nhất",
	approvalStatus: "Trạng thái duyệt",
	source: "Nguồn tham khảo",
	recognitionItemId: "Mã mục nhận diện",
	sessionId: "Mã phiên nhận diện",
	predictedLabel: "Nhãn AI dự đoán",
	previousFoodId: "Mã món trước chỉnh sửa",
	previousFoodNameVi: "Món trước chỉnh sửa",
	correctedFoodId: "Mã món sau chỉnh sửa",
	correctedFoodNameVi: "Món người dùng xác nhận",
	previousPortionMultiplier: "Hệ số khẩu phần cũ",
	correctedPortionMultiplier: "Hệ số khẩu phần mới",
	correctionNote: "Ghi chú chỉnh sửa",
	itemStatus: "Trạng thái mục",
	name: "Tên thành phần",
	providerType: "Loại nhà cung cấp",
	note: "Ghi chú vận hành",
	actorId: "Mã người thực hiện",
	action: "Mã hành động",
	resourceType: "Tài nguyên tác động",
	resourceId: "Mã tài nguyên",
	outcome: "Kết quả",
	requestId: "Mã truy vết yêu cầu"
};

function adminFieldLabel(key) {
	return ADMIN_FIELD_LABELS[String(key || "")] || String(key || "");
}

function adminHealthStatusLabel(val) {
	const map = {
		AVAILABLE: "Hoạt động tốt",
		DEGRADED: "Suy giảm",
		NOT_CONFIGURED: "Chưa cấu hình",
		LOCAL_STORAGE_FALLBACK: "Lưu trữ cục bộ (Fallback)",
		UNAVAILABLE: "Không khả dụng"
	};
	return map[String(val || "").toUpperCase()] || adminStatusLabel(val);
}

function adminProviderTypeLabel(val) {
	const map = {
		OSM_LIVE: "OpenStreetMap Live (Photon / Nominatim)",
		RESTAURANT_API: "API Địa điểm (Geoapify)",
		STATIC_JSON_CATALOG: "Catalog cửa hàng nội bộ",
		DATABASE_TABLE: "Cơ sở dữ liệu POI tĩnh",
		LEAFLET_TILES: "Bản đồ nền Leaflet OSM"
	};
	return map[String(val || "").toUpperCase()] || String(val || "");
}

function adminStatusTone(val) {
	const v = String(val || "").toUpperCase();
	if (["AVAILABLE", "ACTIVE", "PUBLISHED", "APPROVED", "SUCCESS", "CONFIRMED", "PRIMARY_SOURCE_VERIFIED", "VERIFIED", "LOCAL_STORAGE_FALLBACK"].includes(v)) return "is-ok";
	if (["PENDING", "DEGRADED", "DRAFT", "ESTIMATED", "SECONDARY_SOURCE_UNVERIFIED", "NOT_CONFIGURED", "PREDICTED"].includes(v)) return "is-warn";
	if (["UNAVAILABLE", "SUSPENDED", "DELETED", "FAILED", "DENIED", "REJECTED"].includes(v)) return "is-danger";
	return "is-muted";
}

function adminStatusLabel(val) {
	const map = {
		AVAILABLE: "Có dữ liệu",
		PENDING: "Chưa có dữ liệu",
		ACTIVE: "Đang hoạt động",
		SUSPENDED: "Tạm khóa",
		DELETED: "Đã xóa",
		PRIMARY_SOURCE_VERIFIED: "Đã xác minh nguồn gốc",
		SECONDARY_SOURCE_UNVERIFIED: "Ước tính nguồn tham khảo",
		UNVERIFIED: "Chưa xác minh",
		NOT_CONFIGURED: "Chưa cấu hình",
		UNAVAILABLE: "Không khả dụng",
		DEGRADED: "Suy giảm",
		SUCCESS: "Thành công",
		DENIED: "Bị từ chối",
		FAILED: "Thất bại"
	};
	return map[String(val || "").toUpperCase()] || String(val || "—");
}

function adminFormatVnd(val) {
	if (val == null || val === "") return "Chưa có dữ liệu";
	const n = Number(val);
	if (!Number.isFinite(n)) return "Chưa có dữ liệu";
	return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 }).format(Math.round(n))} đ`;
}

async function loadAdminSection() {
	if (state.user?.role !== "ADMIN") return;
	const seq = ++adminState.requestSeq;
	adminState.loading = true;
	adminState.error = "";
	adminState.trendsError = "";
	if (state.view === "admin" || state.view.startsWith("admin-")) render();
	try {
		if (adminState.tab === "dashboard") {
			const [summaryRes, overviewRes, trendsRes, healthRes, localCatalogRes] = await Promise.allSettled([
				adminApi.summary(),
				adminApi.hitlOverview(),
				adminApi.trends(adminState.days),
				adminApi.systemHealth(),
				window.FoodAILocalStores?.load?.()
			]);
			if (seq !== adminState.requestSeq) return;
			if (summaryRes.status !== "fulfilled" && overviewRes.status !== "fulfilled") {
				throw summaryRes.reason || overviewRes.reason;
			}
			adminState.summary = summaryRes.status === "fulfilled" ? summaryRes.value : null;
			adminState.hitlOverview = overviewRes.status === "fulfilled" ? overviewRes.value : null;
			adminState.trends = trendsRes.status === "fulfilled" ? trendsRes.value : null;
			adminState.trendsError = trendsRes.status === "rejected"
				? (trendsRes.reason?.message || "Không tải được dữ liệu xu hướng.")
				: "";
			if (healthRes.status === "fulfilled" && healthRes.value) {
				adminState.systemHealth = healthRes.value;
				adminState.writeCapabilityEnabled = Boolean(healthRes.value.writeCapabilityEnabled);
				adminState.writeCapabilityNote = healthRes.value.writeCapabilityNote || "";
			} else if (adminState.hitlOverview) {
				adminState.writeCapabilityEnabled = Boolean(adminState.hitlOverview.writeCapabilityEnabled);
			}
			const localCatalog = localCatalogRes.status === "fulfilled" ? localCatalogRes.value : null;
			adminState.staticStoresCount = Array.isArray(localCatalog?.stores) ? localCatalog.stores.length : null;
		} else if (adminState.tab === "system-health") {
			const health = await adminApi.systemHealth();
			if (seq !== adminState.requestSeq) return;
			adminState.systemHealth = health;
			adminState.writeCapabilityEnabled = Boolean(health?.writeCapabilityEnabled);
			adminState.writeCapabilityNote = health?.writeCapabilityNote || "";
		} else {
			const params = { q: adminState.q, page: adminState.list.page, size: adminState.list.size };
			if (adminState.statusFilter) params.status = adminState.statusFilter;
			const data = await adminApi.list(adminState.tab, params);
			if (seq !== adminState.requestSeq) return;
			adminState.list = {
				items: Array.isArray(data?.items) ? data.items : [],
				page: Number(data?.page ?? 0),
				size: Number(data?.size ?? 20),
				totalElements: Number(data?.totalElements ?? 0),
				totalPages: Number(data?.totalPages ?? 0)
			};
		}
	} catch (err) {
		if (seq !== adminState.requestSeq) return;
		adminState.error = err?.message || "Không tải được dữ liệu quản trị.";
	} finally {
		if (seq === adminState.requestSeq) {
			adminState.loading = false;
			if (state.view === "admin" || state.view.startsWith("admin-")) render();
		}
	}
}

function adminLineChartSvg(points) {
	if (!Array.isArray(points) || !points.length) return `<p class="metric-note">Chưa có dữ liệu chuỗi thời gian.</p>`;
	const w = 560, h = 190, padL = 36, padR = 16, padT = 16, padB = 28;
	const innerW = w - padL - padR, innerH = h - padT - padB;
	const maxVal = Math.max(1, ...points.flatMap((p) => [Number(p.recognitions || 0), Number(p.usersCreated || 0)]));
	const xAt = (i) => padL + (points.length === 1 ? innerW / 2 : (i / (points.length - 1)) * innerW);
	const yAt = (v) => padT + innerH - (Number(v || 0) / maxVal) * innerH;
	const poly = (key) => points.map((p, i) => `${xAt(i).toFixed(1)},${yAt(p[key]).toFixed(1)}`).join(" ");
	const grid = [0, 0.5, 1].map((r) => {
		const y = (padT + innerH * (1 - r)).toFixed(1);
		const label = Math.round(maxVal * r);
		return `<line x1="${padL}" y1="${y}" x2="${w - padR}" y2="${y}" stroke="#e5e7eb" stroke-dasharray="3 3"/><text x="${padL - 6}" y="${Number(y) + 4}" text-anchor="end" font-size="10" fill="#6b7280">${label}</text>`;
	}).join("");
	const firstDate = points[0]?.date || "";
	const lastDate = points[points.length - 1]?.date || "";
	return `<svg class="admin-svg-chart" viewBox="0 0 ${w} ${h}" role="img" aria-label="Biểu đồ đường xu hướng nhận diện và người dùng mới">
		${grid}
		<polyline fill="none" stroke="#059669" stroke-width="2.5" points="${poly("recognitions")}"/>
		<polyline fill="none" stroke="#0284c7" stroke-width="2" points="${poly("usersCreated")}"/>
		<text x="${padL}" y="${h - 6}" font-size="10" fill="#6b7280">${esc(firstDate)}</text>
		<text x="${w - padR}" y="${h - 6}" text-anchor="end" font-size="10" fill="#6b7280">${esc(lastDate)}</text>
	</svg>
	<div class="admin-chart-legend"><span><i style="background:#059669"></i>Lượt nhận diện</span><span><i style="background:#0284c7"></i>Người dùng mới</span></div>`;
}

function adminBarChartSvg(points) {
	if (!Array.isArray(points) || !points.length) return `<p class="metric-note">Chưa có dữ liệu cột.</p>`;
	const slice = points.slice(-14);
	const w = 560, h = 190, padL = 36, padR = 16, padT = 16, padB = 28;
	const innerW = w - padL - padR, innerH = h - padT - padB;
	const maxVal = Math.max(1, ...slice.map((p) => Number(p.success || 0) + Number(p.failure || 0) + Number(p.pending || 0)));
	const slotW = innerW / slice.length;
	const barW = Math.max(4, Math.min(20, slotW * 0.62));
	const bars = slice.map((p, i) => {
		const x = padL + i * slotW + (slotW - barW) / 2;
		const sH = (Number(p.success || 0) / maxVal) * innerH;
		const fH = (Number(p.failure || 0) / maxVal) * innerH;
		const pH = (Number(p.pending || 0) / maxVal) * innerH;
		const yS = padT + innerH - sH;
		const yF = yS - fH;
		const yP = yF - pH;
		return `<rect x="${x.toFixed(1)}" y="${yS.toFixed(1)}" width="${barW.toFixed(1)}" height="${sH.toFixed(1)}" fill="#059669" rx="2"/>
			<rect x="${x.toFixed(1)}" y="${yF.toFixed(1)}" width="${barW.toFixed(1)}" height="${fH.toFixed(1)}" fill="#dc2626"/>
			<rect x="${x.toFixed(1)}" y="${yP.toFixed(1)}" width="${barW.toFixed(1)}" height="${pH.toFixed(1)}" fill="#d97706"/>`;
	}).join("");
	return `<svg class="admin-svg-chart" viewBox="0 0 ${w} ${h}" role="img" aria-label="Biểu đồ cột trạng thái phiên nhận diện">
		<line x1="${padL}" y1="${padT + innerH}" x2="${w - padR}" y2="${padT + innerH}" stroke="#e5e7eb"/>
		${bars}
		<text x="${padL}" y="${h - 6}" font-size="10" fill="#6b7280">${esc(slice[0]?.date || "")}</text>
		<text x="${w - padR}" y="${h - 6}" text-anchor="end" font-size="10" fill="#6b7280">${esc(slice[slice.length - 1]?.date || "")}</text>
	</svg>
	<div class="admin-chart-legend"><span><i style="background:#059669"></i>Thành công</span><span><i style="background:#dc2626"></i>Thất bại</span><span><i style="background:#d97706"></i>Đang chờ</span></div>`;
}

function adminDashboardHtml() {
	const s = adminState.summary;
	const ov = adminState.hitlOverview;
	if (!s && !ov) return typeof emptyState === "function" ? emptyState("bar-chart-3", "Chưa có dữ liệu KPI", "Kiểm tra kết nối Admin API để tải số liệu thực tế.") : "<p>Chưa có dữ liệu KPI.</p>";
	const c = s?.counts || {};
	const nc = s?.nutritionCoverage || {};
	const pc = s?.priceCoverage || {};
	const fmt = (v) => (v != null && Number.isFinite(Number(v)) ? (typeof fmtNumber === "function" ? fmtNumber(v) : String(v)) : "—");
	const kpis = [
		["Người dùng", fmt(ov?.usersTotal ?? c.users), ov ? `${fmt(ov.usersActive)} hoạt động · ${fmt(ov.usersSuspended)} tạm khóa` : "Tài khoản đăng ký"],
		["Món ăn cơ sở (YOLO)", fmt(ov?.baseFoods ?? c.foods), ov ? `${fmt(ov.modelClassMappings)} lớp ánh xạ AI` : "Danh mục chuẩn"],
		["Biến thể HITL", fmt(ov?.variantsTotal ?? nc.total), ov ? `${fmt(ov.variantsAvailable)} có dinh dưỡng (${fmt(ov.variantsVerified)} xác minh · ${fmt(ov.variantsEstimated)} ước tính) · ${fmt(ov.variantsPending)} chờ` : `${fmt(nc.eligible)} / ${fmt(nc.total)} có dữ liệu`],
		["Khẩu phần chuẩn", fmt(ov?.portionsTotal), "SMALL / MEDIUM / LARGE"],
		["Công thức nấu tại nhà", fmt(ov?.cookHomeRecipes ?? c.recipes), "Runtime catalog (chỉ đọc)"],
		["Giá tham khảo", fmt(ov?.ingredientReferencePrices ?? c.ingredients), `${fmt(pc.eligible)} / ${fmt(pc.total)} dòng nguyên liệu · ${adminRegionLabel(pc.region)}`],
		["Phiên nhận diện & Phản hồi", fmt(ov?.recognitionSessionsTotal ?? c.recognitions), `${fmt(c.recognitionSuccess)} hoàn tất · ${fmt(ov?.recognitionFeedbackTotal ?? 0)} phản hồi sửa`],
		["Audit Logs & Cửa hàng", fmt(ov?.auditLogsTotal ?? 0), `${fmt(adminState.staticStoresCount)} cửa hàng local Đà Nẵng`]
	];
	const points = adminState.trends?.points || [];
	const trendsNoticeHtml = adminState.trendsError
		? `<p class="metric-note" role="alert">Không tải được dữ liệu xu hướng (${esc(adminState.trendsError)}).</p>`
		: "";
	const writeBanner = !adminState.writeCapabilityEnabled
		? `<div class="notice notice-warn"><strong>Chế độ Quản trị Chỉ đọc trên DB hiện tại:</strong> ${esc(adminState.writeCapabilityNote || "Chưa cài đặt đủ 3 bảng durable mutation (admin_request_receipts, admin_catalog_metadata, admin_catalog_metadata_history). Mọi thao tác xem và kiểm toán vẫn hoạt động bình thường.")}</div>`
		: `<div class="notice notice-info"><strong>Chế độ Ghi dữ liệu Quản trị đang hoạt động:</strong> Mọi thao tác cập nhật đều bảo vệ bằng Idempotency-Key, ETag (If-Match) và ghi nhật ký Audit Log.</div>`;

	return `${writeBanner}
	<div class="admin-kpi-grid">${kpis.map(([label, val, note]) => `<article class="surface admin-kpi-card"><span>${esc(label)}</span><strong>${esc(val)}</strong><small>${esc(note)}</small></article>`).join("")}</div>
	<div class="admin-charts-grid">
		<section class="surface surface-pad">
			<div class="section-title"><h2>Xu hướng tăng trưởng (${adminState.days} ngày)</h2>
				<div class="chip-group">${[7, 14, 30].map((d) => `<button type="button" class="chip ${adminState.days === d ? "is-selected" : ""}" data-action="admin-days" data-days="${d}">${d}N</button>`).join("")}</div>
			</div>
			${trendsNoticeHtml || adminLineChartSvg(points)}
		</section>
		<section class="surface surface-pad">
			<div class="section-title"><h2>Phân bổ phiên nhận diện (14 ngày gần nhất)</h2></div>
			${trendsNoticeHtml || adminBarChartSvg(points)}
		</section>
	</div>`;
}

function adminSystemHealthHtml() {
	const h = adminState.systemHealth;
	if (!h) return typeof emptyState === "function" ? emptyState("activity", "Chưa có dữ liệu kiểm tra sức khỏe", "Bấm Làm mới để kiểm tra trực tiếp các dịch vụ.") : "<p>Chưa có dữ liệu.</p>";
	const cards = (h.components || []).map((comp) => {
		const metricsEntries = Object.entries(comp.metrics || {});
		const metricsHtml = metricsEntries.length
			? `<dl class="admin-health-metrics">${metricsEntries.map(([k, v]) => `<div><dt>${esc(k)}</dt><dd>${esc(adminSanitizeText(v))}</dd></div>`).join("")}</dl>`
			: "";
		return `<article class="surface surface-pad admin-health-card">
			<div class="admin-health-head">
				<h3>${esc(comp.name)}</h3>
				<span class="admin-pill ${adminStatusTone(comp.status)}">${esc(adminHealthStatusLabel(comp.status))}</span>
			</div>
			<p class="metric-note">${esc(adminSanitizeText(comp.detail))}</p>
			${metricsHtml}
		</article>`;
	}).join("");
	return `<section class="surface surface-pad">
		<div class="section-title">
			<div>
				<h2>Trạng thái vận hành hệ thống</h2>
				<p>Kiểm tra trực tiếp không tiết lộ khóa bí mật · Cập nhật lúc ${esc(h.checkedAt || "—")}</p>
			</div>
			<span class="admin-pill ${adminStatusTone(h.overallStatus)}">Tổng thể: ${esc(adminHealthStatusLabel(h.overallStatus))}</span>
		</div>
		<div class="notice ${h.writeCapabilityEnabled ? "notice-info" : "notice-warn"}" style="margin-bottom:14px">${esc(adminSanitizeText(h.writeCapabilityNote || ""))}</div>
		<div class="admin-health-grid">${cards}</div>
	</section>`;
}

function adminFilterOptions(tab) {
	if (tab === "foods" || tab === "variants") return [
		{ value: "AVAILABLE", label: "Có dữ liệu dinh dưỡng (AVAILABLE)" },
		{ value: "PENDING", label: "Chưa có dữ liệu (PENDING)" }
	];
	if (tab === "users") return [
		{ value: "ACTIVE", label: "Đang hoạt động (ACTIVE)" },
		{ value: "SUSPENDED", label: "Tạm khóa (SUSPENDED)" },
		{ value: "DELETED", label: "Đã xóa (DELETED)" }
	];
	if (tab === "audit-logs") return [
		{ value: "SUCCESS", label: "Thành công (SUCCESS)" },
		{ value: "DENIED", label: "Bị từ chối (DENIED)" },
		{ value: "FAILED", label: "Thất bại (FAILED)" }
	];
	if (tab === "recognition-feedback") return [
		{ value: "CONFIRMED", label: "Đã xác nhận (CONFIRMED)" },
		{ value: "PREDICTED", label: "Dự đoán (PREDICTED)" },
		{ value: "REJECTED", label: "Đã loại bỏ (REJECTED)" }
	];
	return [];
}

function adminRowSummary(tab, r) {
	if (tab === "users") {
		return {
			id: r.id,
			title: r.fullName ? `${r.fullName} (${r.email})` : (r.email || "—"),
			sub: `Vai trò: ${r.role || "USER"} · Tạo lúc: ${r.createdAt || "—"}`,
			status: r.status || "—",
			extra: r.role || ""
		};
	}
	if (tab === "foods") {
		const meta = r.modelClassLabel ? `YOLO: ${r.modelClassLabel} · ${r.availableVariantCount ?? 0}/${r.variantCount ?? 0} biến thể · ${r.portionCount ?? 0} khẩu phần` : (r.nameEn || "");
		return {
			id: r.id,
			title: r.nameVi || "—",
			sub: meta,
			status: r.nutritionStatus || "—",
			extra: r.caloriesKcal != null ? `${r.caloriesKcal} kcal/100g` : ""
		};
	}
	if (tab === "variants") {
		const macros = r.nutritionStatus === "AVAILABLE" && r.caloriesKcal != null
			? `${r.caloriesKcal} kcal · P ${r.proteinG}g · C ${r.carbsG}g · F ${r.fatG}g`
			: (r.isOther ? "Tùy chọn Khác (giữ PENDING)" : "Chưa có dữ liệu dinh dưỡng");
		return {
			id: r.id,
			title: r.nameVi || "—",
			sub: `${r.foodNameVi || "Món cơ sở"} · ${r.variantKey || ""} · ${macros}`,
			status: r.nutritionStatus || "—",
			extra: r.dataQuality === "VERIFIED" ? "Đã xác minh" : (r.nutritionStatus === "AVAILABLE" ? "Ước tính" : "")
		};
	}
	if (tab === "portions") {
		return {
			id: r.id,
			title: `${r.labelVi || "—"} (${r.grams != null ? `${r.grams} g` : "—"})`,
			sub: `${r.foodNameVi || "—"}${r.variantNameVi ? ` · ${r.variantNameVi}` : " · Mặc định theo món"} · ${r.servingUnit || ""}`,
			status: r.active === false ? "SUSPENDED" : "AVAILABLE",
			extra: r.portionKey || ""
		};
	}
	if (tab === "recipes") {
		return {
			id: r.id,
			title: r.title || "—",
			sub: `${r.servings || 2} người · ${r.ingredientCount ?? 0} nguyên liệu (${r.pricedIngredientCount ?? 0} có giá) · ${r.stepCount ?? 0} bước`,
			status: r.status || "PUBLISHED",
			extra: r.notKitchenTested ? "Chưa test bếp" : ""
		};
	}
	if (tab === "prices") {
		const range = r.lower != null && r.upper != null ? `${adminFormatVnd(r.lower)} – ${adminFormatVnd(r.upper)}` : "Chưa có giá";
		return {
			id: r.id,
			title: r.nameVi || r.itemKey || "—",
			sub: `${r.priceType === "EAT_OUT_DISH" ? "Ăn ngoài" : "Nguyên liệu nấu tại nhà"} · ${r.basisQuantity ?? 1} ${r.unit || ""} · ${adminRegionLabel(r.region)}`,
			status: r.approvalStatus || "APPROVED",
			extra: range
		};
	}
	if (tab === "recognition-feedback") {
		return {
			id: r.id,
			title: `${r.predictedLabel || "—"} → ${r.correctedFoodNameVi || r.previousFoodNameVi || "Giữ nguyên"}`,
			sub: `Session #${r.sessionId ?? "—"} · ${r.correctionNote || "Không có ghi chú"} · ${r.createdAt || ""}`,
			status: r.itemStatus || "CONFIRMED",
			extra: ""
		};
	}
	if (tab === "locations") {
		return {
			id: r.id,
			title: r.name || "—",
			sub: `${adminProviderTypeLabel(r.providerType)} · ${adminRegionLabel(r.region)} · ${adminSanitizeText(r.note || "")}`,
			status: r.status || "—",
			extra: ""
		};
	}
	return {
		id: r.id ?? r.key ?? "",
		title: r.action || r.nameVi || r.title || "—",
		sub: `${r.resourceType || "SYSTEM"}${r.resourceId != null ? ` #${r.resourceId}` : ""} · Actor #${r.actorId ?? "—"} · ${r.createdAt || ""}`,
		status: r.outcome || r.status || "—",
		extra: ""
	};
}

function adminTableHtml() {
	const tab = adminState.tab;
	const items = adminState.list.items || [];
	const isReadOnlyTab = ADMIN_READONLY_TABS.has(tab);
	const canEditTab = ADMIN_EDITABLE_TABS.has(tab);
	const filterOpts = adminFilterOptions(tab);

	const rowsHtml = !items.length
		? (typeof emptyState === "function" ? emptyState("database", "Không có bản ghi phù hợp", "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc trạng thái.") : "<p>Không có dữ liệu.</p>")
		: `<div class="admin-table-wrap"><table class="admin-table"><thead><tr><th>ID</th><th>Tên / Thông tin</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
			${items.map((r) => {
				const s = adminRowSummary(tab, r);
				const editBtn = canEditTab
					? `<button type="button" class="secondary-button admin-row-btn" data-action="admin-edit-row" data-row-id="${esc(s.id)}">${adminState.writeCapabilityEnabled ? "Sửa" : "Sửa (Chỉ đọc)"}</button>`
					: "";
				return `<tr>
					<td><code>#${esc(s.id)}</code></td>
					<td><strong>${esc(s.title)}</strong>${s.sub ? `<small class="admin-sub">${esc(s.sub)}</small>` : ""}</td>
					<td><span class="admin-pill ${adminStatusTone(s.status)}">${esc(adminStatusLabel(s.status))}</span>${s.extra ? `<small class="admin-sub">${esc(s.extra)}</small>` : ""}</td>
					<td><div class="admin-row-actions">
						<button type="button" class="quiet-button admin-row-btn" data-action="admin-view-row" data-row-id="${esc(s.id)}">Chi tiết</button>
						${editBtn}
					</div></td>
				</tr>`;
			}).join("")}
		</tbody></table></div>`;

	const p = adminState.list.page, tp = adminState.list.totalPages;
	const tabBanner = isReadOnlyTab
		? `<div class="notice notice-info" style="margin-bottom:12px">Chế độ chỉ đọc (Single Source of Truth từ Runtime Catalog / Operational Logs — không cho phép chỉnh sửa trực tiếp từ màn hình này).</div>`
		: (!adminState.writeCapabilityEnabled
			? `<div class="notice notice-warn" style="margin-bottom:12px">DB hiện tại chưa bật 3 bảng ghi quản trị an toàn. Bạn vẫn xem được đầy đủ chi tiết; nút Lưu thay đổi trong hộp thoại Sửa sẽ bị khóa để tránh lỗi mất tính toàn vẹn.</div>`
			: "");

	return `<section class="surface surface-pad">
		<div class="admin-toolbar">
			<input id="admin-search-input" type="search" value="${esc(adminState.q)}" placeholder="Tìm kiếm trong ${esc(tab)}...">
			${filterOpts.length ? `<select id="admin-status-filter"><option value="">Tất cả trạng thái</option>${filterOpts.map((o) => `<option value="${esc(o.value)}" ${adminState.statusFilter === o.value ? "selected" : ""}>${esc(o.label)}</option>`).join("")}</select>` : ""}
			<button type="button" class="primary-button" data-action="admin-search-submit">Tìm</button>
		</div>
		${tabBanner}
		${rowsHtml}
		<div class="admin-pagination">
			<span>Tổng: ${esc(adminState.list.totalElements)} bản ghi · Trang ${p + 1}/${Math.max(1, tp)}</span>
			<div class="admin-pagination-btns">
				<button type="button" class="secondary-button" data-action="admin-page-prev" ${p <= 0 ? "disabled" : ""}>Trang trước</button>
				<button type="button" class="secondary-button" data-action="admin-page-next" ${p + 1 >= tp ? "disabled" : ""}>Trang sau</button>
			</div>
		</div>
	</section>`;
}

function adminDetailModalHtml(modal) {
	const ic = typeof icon === "function" ? icon : () => "";
	const row = modal.row || {};
	const entries = Object.entries(row).filter(([k]) => !["ingredients", "steps", "sourceMetadata", "version"].includes(k));
	const kvHtml = `<dl class="admin-detail-grid">${entries.map(([k, v]) => {
		const rawVal = v === null || v === undefined ? "Chưa có dữ liệu"
			: typeof v === "boolean" ? (v ? "Có" : "Không")
			: typeof v === "object" ? JSON.stringify(v)
			: String(v);
		const display = k === "region" ? adminRegionLabel(v) : adminSanitizeText(rawVal);
		return `<div><dt>${esc(adminFieldLabel(k))}</dt><dd>${esc(display)}</dd></div>`;
	}).join("")}</dl>`;

	let extraHtml = "";
	if (Array.isArray(row.ingredients) && row.ingredients.length) {
		extraHtml += `<div class="admin-detail-section"><h3>Nguyên liệu (${row.ingredients.length})</h3><ul>${row.ingredients.map((i) =>
			`<li><strong>${esc(i.nameVi || i.ingredientKey)}</strong>: ${esc(i.quantity)} ${esc(i.unit)} ${i.hasReferencePrice ? "· Có giá tham khảo" : "· Chưa có giá"}</li>`
		).join("")}</ul></div>`;
	}
	if (Array.isArray(row.steps) && row.steps.length) {
		extraHtml += `<div class="admin-detail-section"><h3>Các bước thực hiện (${row.steps.length})</h3><ol>${row.steps.map((s) =>
			`<li>${esc(s.instruction)}</li>`
		).join("")}</ol></div>`;
	}

	return `<div class="modal-overlay" data-action="admin-modal-overlay">
		<section class="modal-dialog admin-modal-dialog" role="dialog" aria-modal="true" aria-labelledby="admin-modal-title">
			<div class="dialog-header">
				<div>
					<h2 id="admin-modal-title">Chi tiết bản ghi #${esc(row.id ?? "")}</h2>
					<p>Phân hệ: ${esc(adminResourceLabel(modal.resource))}</p>
				</div>
				<button type="button" class="icon-button" data-action="admin-close-modal" aria-label="Đóng hộp thoại">${ic("x", 16)}</button>
			</div>
			${kvHtml}
			${extraHtml}
			<div class="dialog-actions" style="grid-template-columns:1fr">
				<button type="button" class="secondary-button" data-action="admin-close-modal">Đóng</button>
			</div>
		</section>
	</div>`;
}

function adminEditModalHtml(modal) {
	const ic = typeof icon === "function" ? icon : () => "";
	const r = modal.row || {};
	const res = modal.resource;
	const disabledAttr = !adminState.writeCapabilityEnabled || adminState.submitting ? "disabled" : "";
	let fieldsHtml = "";

	if (res === "users") {
		fieldsHtml = `
			<div class="field"><label for="admin-f-role">Vai trò (Role)</label>
				<select id="admin-f-role" name="role">
					<option value="USER" ${r.role === "USER" ? "selected" : ""}>USER (Người dùng)</option>
					<option value="ADMIN" ${r.role === "ADMIN" ? "selected" : ""}>ADMIN (Quản trị viên)</option>
				</select>
			</div>
			<div class="field"><label for="admin-f-status">Trạng thái tài khoản</label>
				<select id="admin-f-status" name="status">
					<option value="ACTIVE" ${r.status === "ACTIVE" ? "selected" : ""}>ACTIVE (Đang hoạt động)</option>
					<option value="SUSPENDED" ${r.status === "SUSPENDED" ? "selected" : ""}>SUSPENDED (Tạm khóa)</option>
				</select>
			</div>
			<p class="metric-note">Hệ thống tự động chặn hạ quyền hoặc khóa Quản trị viên hoạt động cuối cùng (ADMIN_SAFETY_CONFLICT).</p>`;
	} else if (res === "foods") {
		const hasYoloClass = Boolean(r.modelClassLabel);
		const catStatus = r.catalogStatus || "PUBLISHED";
		fieldsHtml = `
			<div class="field"><label for="admin-f-nameVi">Tên tiếng Việt</label><input id="admin-f-nameVi" name="nameVi" type="text" maxlength="200" required value="${esc(r.nameVi || "")}"></div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-nameEn">Tên tiếng Anh</label><input id="admin-f-nameEn" name="nameEn" type="text" maxlength="200" value="${esc(r.nameEn || "")}"></div>
				<div class="field"><label for="admin-f-regionVi">Vùng miền</label><input id="admin-f-regionVi" name="regionVi" type="text" maxlength="120" value="${esc(r.regionVi || "")}"></div>
			</div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-catalogStatus">Trạng thái hiển thị Catalog</label>
					<select id="admin-f-catalogStatus" name="catalogStatus" ${hasYoloClass ? "disabled" : ""}>
						<option value="PUBLISHED" ${catStatus === "PUBLISHED" ? "selected" : ""}>PUBLISHED (Hiển thị)</option>
						<option value="DRAFT" ${catStatus === "DRAFT" ? "selected" : ""}>DRAFT (Bản nháp)</option>
						<option value="ARCHIVED" ${catStatus === "ARCHIVED" ? "selected" : ""}>ARCHIVED (Lưu trữ)</option>
					</select>
					${hasYoloClass ? `<small class="metric-note">Món cơ sở gắn lớp AI (${esc(r.modelClassLabel)}) luôn giữ PUBLISHED.</small>` : ""}
				</div>
				<div class="field"><label for="admin-f-nutritionStatus">Trạng thái dinh dưỡng gốc</label>
					<select id="admin-f-nutritionStatus" name="nutritionStatus">
						<option value="PENDING" ${r.nutritionStatus === "PENDING" ? "selected" : ""}>PENDING (Chưa có dữ liệu)</option>
						<option value="AVAILABLE" ${r.nutritionStatus === "AVAILABLE" ? "selected" : ""}>AVAILABLE (Có dữ liệu)</option>
					</select>
				</div>
			</div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-cal">Calories / 100g (kcal)</label><input id="admin-f-cal" name="caloriesKcal" type="number" min="0" step="0.01" value="${esc(r.caloriesKcal ?? "")}"></div>
				<div class="field"><label for="admin-f-pro">Protein / 100g (g)</label><input id="admin-f-pro" name="proteinG" type="number" min="0" step="0.01" value="${esc(r.proteinG ?? "")}"></div>
				<div class="field"><label for="admin-f-carb">Carbs / 100g (g)</label><input id="admin-f-carb" name="carbsG" type="number" min="0" step="0.01" value="${esc(r.carbsG ?? "")}"></div>
				<div class="field"><label for="admin-f-fat">Fat / 100g (g)</label><input id="admin-f-fat" name="fatG" type="number" min="0" step="0.01" value="${esc(r.fatG ?? "")}"></div>
			</div>
			<div class="field"><label for="admin-f-source">Nguồn dữ liệu dinh dưỡng (bắt buộc khi AVAILABLE)</label><input id="admin-f-source" name="nutritionSource" type="text" maxlength="500" value="${esc(r.nutritionSource || "")}"></div>`;
	} else if (res === "variants") {
		const isOther = Boolean(r.isOther);
		const isActive = r.active !== false;
		fieldsHtml = `
			<div class="field"><label for="admin-f-nameVi">Tên biến thể</label><input id="admin-f-nameVi" name="nameVi" type="text" maxlength="200" required value="${esc(r.nameVi || "")}"></div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-nutritionStatus">Trạng thái dinh dưỡng</label>
					<select id="admin-f-nutritionStatus" name="nutritionStatus" ${isOther ? "disabled" : ""}>
						<option value="PENDING" ${r.nutritionStatus === "PENDING" ? "selected" : ""}>PENDING (Chưa có dữ liệu)</option>
						<option value="AVAILABLE" ${r.nutritionStatus === "AVAILABLE" ? "selected" : ""}>AVAILABLE (Có dữ liệu)</option>
					</select>
					${isOther ? `<small class="metric-note">Tùy chọn "Khác" luôn giữ trạng thái PENDING theo quy tắc HITL.</small>` : ""}
				</div>
				<div class="field"><label for="admin-f-active">Trạng thái kích hoạt</label>
					<select id="admin-f-active" name="active">
						<option value="true" ${isActive ? "selected" : ""}>Đang hiển thị (Active)</option>
						<option value="false" ${!isActive ? "selected" : ""}>Tạm ẩn (Inactive)</option>
					</select>
				</div>
			</div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-cal">Calories / 100g (kcal)</label><input id="admin-f-cal" name="caloriesKcal" type="number" min="0" step="0.01" value="${esc(r.caloriesKcal ?? "")}"></div>
				<div class="field"><label for="admin-f-pro">Protein / 100g (g)</label><input id="admin-f-pro" name="proteinG" type="number" min="0" step="0.01" value="${esc(r.proteinG ?? "")}"></div>
				<div class="field"><label for="admin-f-carb">Carbs / 100g (g)</label><input id="admin-f-carb" name="carbsG" type="number" min="0" step="0.01" value="${esc(r.carbsG ?? "")}"></div>
				<div class="field"><label for="admin-f-fat">Fat / 100g (g)</label><input id="admin-f-fat" name="fatG" type="number" min="0" step="0.01" value="${esc(r.fatG ?? "")}"></div>
			</div>
			<div class="field"><label for="admin-f-source">Nguồn dữ liệu dinh dưỡng (bắt buộc khi AVAILABLE)</label><input id="admin-f-source" name="nutritionSource" type="text" maxlength="1000" value="${esc(r.nutritionSource || "")}"></div>`;
	} else if (res === "portions") {
		const isActive = r.active !== false;
		fieldsHtml = `
			<div class="field"><label for="admin-f-labelVi">Tên khẩu phần</label><input id="admin-f-labelVi" name="labelVi" type="text" maxlength="80" required value="${esc(r.labelVi || "")}"></div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-servingUnit">Đơn vị phục vụ</label><input id="admin-f-servingUnit" name="servingUnit" type="text" maxlength="40" required value="${esc(r.servingUnit || "")}"></div>
				<div class="field"><label for="admin-f-grams">Khối lượng (0.01 – 5000 g)</label><input id="admin-f-grams" name="grams" type="number" min="0.01" max="5000" step="0.01" required value="${esc(r.grams ?? "")}"></div>
			</div>
			<div class="admin-form-grid">
				<div class="field"><label for="admin-f-weightBasis">Cơ sở ước tính</label>
					<select id="admin-f-weightBasis" name="weightBasis">
						<option value="ESTIMATED_SERVING" ${r.weightBasis === "ESTIMATED_SERVING" ? "selected" : ""}>ESTIMATED_SERVING</option>
						<option value="MEASURED_REFERENCE" ${r.weightBasis === "MEASURED_REFERENCE" ? "selected" : ""}>MEASURED_REFERENCE</option>
						<option value="MANUFACTURER_LABEL" ${r.weightBasis === "MANUFACTURER_LABEL" ? "selected" : ""}>MANUFACTURER_LABEL</option>
					</select>
				</div>
				<div class="field"><label for="admin-f-active">Trạng thái kích hoạt</label>
					<select id="admin-f-active" name="active">
						<option value="true" ${isActive ? "selected" : ""}>Đang hiển thị (Active)</option>
						<option value="false" ${!isActive ? "selected" : ""}>Tạm ẩn (Inactive)</option>
					</select>
				</div>
			</div>
			<div class="field"><label for="admin-f-basisNote">Ghi chú cơ sở</label><input id="admin-f-basisNote" name="basisNote" type="text" maxlength="500" value="${esc(r.basisNote || "")}"></div>`;
	}

	const writeWarn = !adminState.writeCapabilityEnabled
		? `<div class="notice notice-warn" style="margin-bottom:12px">Chế độ chỉ đọc: DB hiện tại chưa có 3 bảng durable mutation nên không thể lưu thay đổi.</div>`
		: "";
	const errBox = modal.error ? `<div class="notice" role="alert" style="margin-bottom:12px">${esc(modal.error)}</div>` : "";
	const confirmSection = modal.confirmingPayload
		? `<div class="notice notice-warn" role="region" aria-label="Xác nhận ghi dữ liệu" style="display:grid;gap:8px;margin-top:8px">
			<strong>Xác nhận áp dụng thay đổi quản trị?</strong>
			<small>Thao tác này sẽ cập nhật trực tiếp nguồn dữ liệu chung User–Admin và ghi vào Audit Log + Metadata History.</small>
			<code style="font-size:12px;word-break:break-word">${esc(JSON.stringify(modal.confirmingPayload))}</code>
			<div class="dialog-actions" style="margin-top:4px">
				<button type="button" class="secondary-button" data-action="admin-cancel-confirm" ${adminState.submitting ? "disabled" : ""}>Quay lại sửa</button>
				<button type="button" class="primary-button" data-action="admin-confirm-save" ${disabledAttr}>${adminState.submitting ? "Đang ghi..." : "Xác nhận & Ghi dữ liệu"}</button>
			</div>
		</div>`
		: `<div class="dialog-actions">
			<button type="button" class="secondary-button" data-action="admin-close-modal">Hủy</button>
			<button type="button" class="primary-button" data-action="admin-save-modal" ${disabledAttr}>Tiếp tục xác nhận</button>
		</div>`;

	return `<div class="modal-overlay" data-action="admin-modal-overlay">
		<section class="modal-dialog admin-modal-dialog" role="dialog" aria-modal="true" aria-labelledby="admin-edit-title">
			<div class="dialog-header">
				<div>
					<h2 id="admin-edit-title">Cập nhật ${esc(adminResourceLabel(res))} #${esc(r.id ?? "")}</h2>
					<p>Bảo vệ bằng ETag (If-Match), Idempotency-Key &amp; Xác nhận hai bước</p>
				</div>
				<button type="button" class="icon-button" data-action="admin-close-modal" aria-label="Đóng hộp thoại">${ic("x", 16)}</button>
			</div>
			${writeWarn}
			${errBox}
			<form id="admin-edit-form" class="admin-edit-form" data-resource="${esc(res)}" data-row-id="${esc(r.id ?? "")}">
				${fieldsHtml}
				${confirmSection}
			</form>
		</section>
	</div>`;
}

function adminView() {
	if (state.user?.role !== "ADMIN") return typeof dashboardView === "function" ? dashboardView() : "";
	const ic = typeof icon === "function" ? icon : () => "";
	const headerActions = `<div class="admin-header-actions">
		<span class="admin-pill ${adminState.writeCapabilityEnabled ? "is-ok" : "is-warn"}">${adminState.writeCapabilityEnabled ? "Ghi dữ liệu: BẬT" : "Chỉ đọc (HITL DEV)"}</span>
		<button type="button" class="secondary-button" data-action="dashboard">${ic("arrow-left", 14)}<span>Giao diện User</span></button>
		<button type="button" class="secondary-button" data-action="admin-refresh">${ic("refresh-cw", 14)}<span>Làm mới</span></button>
		<button type="button" class="quiet-button" data-action="logout">${ic("log-out", 14)}<span>Đăng xuất</span></button>
	</div>`;
	const tabsHtml = `<div class="admin-tabs" role="tablist">${ADMIN_TABS.map((t) => `<button type="button" role="tab" aria-selected="${adminState.tab === t.id ? "true" : "false"}" class="chip ${adminState.tab === t.id ? "is-selected" : ""}" data-action="admin-tab" data-tab="${t.id}">${ic(t.icon, 14)}<span>${esc(t.label)}</span></button>`).join("")}</div>`;
	let body = "";
	if (adminState.loading) body = typeof skeletonCard === "function" ? `${skeletonCard(4)}${skeletonCard(4)}` : "<p>Đang tải dữ liệu quản trị...</p>";
	else if (adminState.error) body = typeof errorState === "function" ? errorState("Không tải được dữ liệu Quản trị", adminState.error, "admin-refresh") : `<p role="alert">${esc(adminState.error)}</p>`;
	else if (adminState.tab === "dashboard") body = adminDashboardHtml();
	else if (adminState.tab === "system-health") body = adminSystemHealthHtml();
	else body = adminTableHtml();

	const modalHtml = adminState.modal
		? (adminState.modal.mode === "edit" ? adminEditModalHtml(adminState.modal) : adminDetailModalHtml(adminState.modal))
		: "";

	return `<div class="admin-page">
		<div class="admin-role-strip">
			<span class="admin-role-badge">${ic("shield-check", 14)} QUẢN TRỊ HỆ THỐNG FOODAI · HITL</span>
			<small>Đồng bộ trực tiếp với cùng nguồn dữ liệu DB và Runtime Catalog của giao diện người dùng.</small>
		</div>
		${pageHeading("Bảng điều khiển Quản trị", "Giám sát KPI thực, quản trị danh mục HITL (món cơ sở, biến thể, khẩu phần), phản hồi AI và trạng thái hệ thống.", headerActions)}
		${tabsHtml}
		${body}
		${modalHtml}
	</div>`;
}

function validateAndBuildAdminPatchPayload(resource, form, originalRow) {
	if (resource === "users") {
		const role = form.querySelector("#admin-f-role")?.value;
		const status = form.querySelector("#admin-f-status")?.value;
		if (!["USER", "ADMIN"].includes(role)) throw new Error("Vai trò người dùng không hợp lệ.");
		if (!["ACTIVE", "SUSPENDED"].includes(status)) throw new Error("Trạng thái tài khoản không hợp lệ.");
		return { role, status };
	}
	if (resource === "foods") {
		const nameVi = (form.querySelector("#admin-f-nameVi")?.value || "").trim();
		const nameEn = (form.querySelector("#admin-f-nameEn")?.value || "").trim();
		const regionVi = (form.querySelector("#admin-f-regionVi")?.value || "").trim();
		if (!nameVi) throw new Error("Tên tiếng Việt không được để trống.");
		const catalogStatus = originalRow?.modelClassLabel
			? "PUBLISHED"
			: (form.querySelector("#admin-f-catalogStatus")?.value || originalRow?.catalogStatus || "PUBLISHED");
		const nutritionStatus = form.querySelector("#admin-f-nutritionStatus")?.value || originalRow?.nutritionStatus || "PENDING";
		const out = { nameVi, nameEn: nameEn || null, regionVi: regionVi || null, catalogStatus, nutritionStatus };
		if (nutritionStatus === "PENDING") {
			out.caloriesKcal = null; out.proteinG = null; out.carbsG = null; out.fatG = null;
			return out;
		}
		const parseNonNeg = (id, label) => {
			const raw = (form.querySelector(id)?.value || "").trim();
			if (raw === "") throw new Error(`Vui lòng nhập ${label} khi trạng thái là AVAILABLE.`);
			const num = Number(raw);
			if (!Number.isFinite(num) || num < 0) throw new Error(`${label} phải là số không âm.`);
			return Math.round(num * 100) / 100;
		};
		const source = (form.querySelector("#admin-f-source")?.value || "").trim();
		if (!source) throw new Error("Bắt buộc nhập nguồn dữ liệu dinh dưỡng khi chọn AVAILABLE.");
		out.caloriesKcal = parseNonNeg("#admin-f-cal", "Calories");
		out.proteinG = parseNonNeg("#admin-f-pro", "Protein");
		out.carbsG = parseNonNeg("#admin-f-carb", "Carbs");
		out.fatG = parseNonNeg("#admin-f-fat", "Fat");
		out.nutritionSource = source;
		return out;
	}
	if (resource === "variants") {
		const nameVi = (form.querySelector("#admin-f-nameVi")?.value || "").trim();
		if (!nameVi) throw new Error("Tên biến thể không được để trống.");
		const activeEl = form.querySelector("#admin-f-active");
		const active = activeEl ? activeEl.value !== "false" : (originalRow?.active !== false);
		const nutritionStatus = originalRow?.isOther ? "PENDING" : (form.querySelector("#admin-f-nutritionStatus")?.value || "PENDING");
		if (nutritionStatus === "PENDING") {
			return { nameVi, active, nutritionStatus: "PENDING", caloriesKcal: null, proteinG: null, carbsG: null, fatG: null };
		}
		const parseNonNeg = (id, label) => {
			const raw = (form.querySelector(id)?.value || "").trim();
			if (raw === "") throw new Error(`Vui lòng nhập ${label} khi trạng thái là AVAILABLE.`);
			const num = Number(raw);
			if (!Number.isFinite(num) || num < 0) throw new Error(`${label} phải là số không âm.`);
			return Math.round(num * 100) / 100;
		};
		const source = (form.querySelector("#admin-f-source")?.value || "").trim();
		if (!source) throw new Error("Bắt buộc nhập nguồn dữ liệu dinh dưỡng khi chọn AVAILABLE.");
		return {
			nameVi,
			active,
			nutritionStatus: "AVAILABLE",
			caloriesKcal: parseNonNeg("#admin-f-cal", "Calories"),
			proteinG: parseNonNeg("#admin-f-pro", "Protein"),
			carbsG: parseNonNeg("#admin-f-carb", "Carbs"),
			fatG: parseNonNeg("#admin-f-fat", "Fat"),
			nutritionSource: source
		};
	}
	if (resource === "portions") {
		const labelVi = (form.querySelector("#admin-f-labelVi")?.value || "").trim();
		const servingUnit = (form.querySelector("#admin-f-servingUnit")?.value || "").trim();
		const gramsRaw = (form.querySelector("#admin-f-grams")?.value || "").trim();
		const weightBasis = form.querySelector("#admin-f-weightBasis")?.value || "ESTIMATED_SERVING";
		const basisNote = (form.querySelector("#admin-f-basisNote")?.value || "").trim();
		const activeEl = form.querySelector("#admin-f-active");
		const active = activeEl ? activeEl.value !== "false" : (originalRow?.active !== false);
		if (!labelVi) throw new Error("Tên khẩu phần không được để trống.");
		if (!servingUnit) throw new Error("Đơn vị phục vụ không được để trống.");
		const grams = Number(gramsRaw);
		if (!Number.isFinite(grams) || grams < 0.01 || grams > 5000) {
			throw new Error("Khối lượng khẩu phần phải nằm trong khoảng 0.01 đến 5000 gram.");
		}
		return { labelVi, servingUnit, grams: Math.round(grams * 100) / 100, weightBasis, basisNote: basisNote || null, active };
	}
	throw new Error("Tài nguyên này không hỗ trợ chỉnh sửa.");
}

async function handleAdminAction(action, target, event) {
	if (state.user?.role !== "ADMIN") return false;
	if (action === "admin-refresh") { await loadAdminSection(); return true; }
	if (action === "admin-tab") {
		adminState.tab = target.dataset.tab || "dashboard";
		adminState.list.page = 0;
		adminState.q = "";
		adminState.statusFilter = "";
		adminState.modal = null;
		await loadAdminSection();
		return true;
	}
	if (action === "admin-days") {
		adminState.days = Number(target.dataset.days || 30);
		await loadAdminSection();
		return true;
	}
	if (action === "admin-search-submit") {
		adminState.q = document.getElementById("admin-search-input")?.value?.trim() || "";
		adminState.statusFilter = document.getElementById("admin-status-filter")?.value || "";
		adminState.list.page = 0;
		await loadAdminSection();
		return true;
	}
	if (action === "admin-page-prev" && adminState.list.page > 0) {
		adminState.list.page--;
		await loadAdminSection();
		return true;
	}
	if (action === "admin-page-next" && adminState.list.page + 1 < adminState.list.totalPages) {
		adminState.list.page++;
		await loadAdminSection();
		return true;
	}
	if (action === "admin-close-modal" || (action === "admin-modal-overlay" && event && event.target === target)) {
		adminState.modal = null;
		render();
		return true;
	}
	if (action === "admin-view-row") {
		const rowId = target.dataset.rowId;
		try {
			const { data: row } = await adminApi.get(adminState.tab, rowId);
			adminState.modal = { mode: "detail", resource: adminState.tab, row, etag: null, error: "" };
			render();
		} catch (err) {
			showToast(err?.message || "Không thể tải chi tiết bản ghi.", "error");
		}
		return true;
	}
	if (action === "admin-edit-row") {
		if (!ADMIN_EDITABLE_TABS.has(adminState.tab)) return true;
		const rowId = target.dataset.rowId;
		try {
			const { data: row, etag } = await adminApi.get(adminState.tab, rowId);
			adminState.modal = { mode: "edit", resource: adminState.tab, row, etag, error: "", confirmingPayload: null };
			render();
		} catch (err) {
			showToast(err?.message || "Không thể mở hộp thoại chỉnh sửa.", "error");
		}
		return true;
	}
	if (action === "admin-cancel-confirm") {
		if (adminState.modal) {
			adminState.modal.confirmingPayload = null;
			adminState.modal.error = "";
			render();
		}
		return true;
	}
	if (action === "admin-save-modal") {
		if (!adminState.modal || adminState.modal.mode !== "edit" || adminState.submitting) return true;
		if (!adminState.writeCapabilityEnabled) {
			adminState.modal.error = "DB hiện tại đang ở chế độ chỉ đọc (chưa có đủ 3 bảng durable mutation).";
			render();
			return true;
		}
		const form = document.getElementById("admin-edit-form");
		if (!form) return true;
		try {
			const payload = validateAndBuildAdminPatchPayload(adminState.modal.resource, form, adminState.modal.row);
			if (!adminState.modal.etag) throw new Error("Thiếu ETag phiên bản; vui lòng đóng và tải lại bản ghi.");
			adminState.modal.confirmingPayload = payload;
			adminState.modal.error = "";
			render();
		} catch (err) {
			if (adminState.modal) adminState.modal.error = err?.message || "Dữ liệu nhập chưa hợp lệ.";
			showToast(err?.message || "Dữ liệu nhập chưa hợp lệ.", "error");
			render();
		}
		return true;
	}
	if (action === "admin-confirm-save") {
		if (!adminState.modal || adminState.modal.mode !== "edit" || !adminState.modal.confirmingPayload || adminState.submitting) return true;
		if (!adminState.writeCapabilityEnabled) {
			adminState.modal.error = "DB hiện tại đang ở chế độ chỉ đọc (chưa có đủ 3 bảng durable mutation).";
			render();
			return true;
		}
		try {
			adminState.submitting = true;
			adminState.modal.error = "";
			render();
			await adminApi.patch(adminState.modal.resource, adminState.modal.row.id, adminState.modal.confirmingPayload, adminState.modal.etag);
			if (typeof invalidateNextMealRecommendations === "function") invalidateNextMealRecommendations();
			if (typeof invalidateDashboardContext === "function") invalidateDashboardContext();
			window.FoodAIEatOutWorkspace?.invalidate?.();
			window.FoodAIDiscoveryPage?.invalidate?.();
			state.catalogItems = [];
			adminState.modal = null;
			showToast("Đã lưu thay đổi quản trị thành công.");
			await loadAdminSection();
		} catch (err) {
			if (adminState.modal) adminState.modal.error = err?.message || "Không thể lưu thay đổi.";
			showToast(err?.message || "Không thể lưu thay đổi.", "error");
		} finally {
			adminState.submitting = false;
			render();
		}
		return true;
	}
	return false;
}
