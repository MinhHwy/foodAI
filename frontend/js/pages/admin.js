const ADMIN_TABS = [
	{ id: "dashboard", label: "Tổng quan KPI", icon: "bar-chart-3" },
	{ id: "foods", label: "Món ăn", icon: "utensils" },
	{ id: "recipes", label: "Công thức", icon: "chef-hat" },
	{ id: "ingredients", label: "Nguyên liệu", icon: "carrot" },
	{ id: "nutrition", label: "Dinh dưỡng", icon: "activity" },
	{ id: "prices", label: "Giá tham khảo", icon: "coins" },
	{ id: "stores", label: "Cửa hàng (Read-Only)", icon: "store" },
	{ id: "images", label: "Hình ảnh (Read-Only)", icon: "image" },
	{ id: "users", label: "Người dùng", icon: "users" },
	{ id: "audit-logs", label: "Audit Logs", icon: "file-clock" }
];

const adminState = {
	tab: "dashboard",
	days: 30,
	loading: false,
	error: "",
	trendsError: "",
	summary: null,
	trends: null,
	staticStoresCount: null,
	list: { items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 },
	q: "",
	statusFilter: ""
};
if (typeof window !== "undefined") window.FoodAIAdminState = adminState;

async function loadAdminSection() {
	if (state.user?.role !== "ADMIN") return;
	adminState.loading = true;
	adminState.error = "";
	adminState.trendsError = "";
	if (state.view === "admin" || state.view.startsWith("admin-")) render();
	try {
		if (adminState.tab === "dashboard") {
			const [summaryRes, trendsRes, localCatalogRes] = await Promise.allSettled([
				adminApi.summary(),
				adminApi.trends(adminState.days),
				window.FoodAILocalStores?.load?.()
			]);
			if (summaryRes.status !== "fulfilled") throw summaryRes.reason;
			adminState.summary = summaryRes.value;
			adminState.trends = trendsRes.status === "fulfilled" ? trendsRes.value : null;
			adminState.trendsError = trendsRes.status === "rejected"
				? (trendsRes.reason?.message || "Không tải được dữ liệu xu hướng.")
				: "";
			const localCatalog = localCatalogRes.status === "fulfilled" ? localCatalogRes.value : null;
			adminState.staticStoresCount = Array.isArray(localCatalog?.stores) ? localCatalog.stores.length : null;
		} else if (adminState.tab === "stores") {
			const catalog = await window.FoodAILocalStores?.load?.();
			const all = Array.isArray(catalog?.stores) ? catalog.stores : [];
			const q = adminState.q.trim().toLowerCase();
			const filtered = q ? all.filter((s) => `${s.name} ${s.address} ${s.chainId}`.toLowerCase().includes(q)) : all;
			const start = adminState.list.page * adminState.list.size;
			adminState.list = {
				items: filtered.slice(start, start + adminState.list.size),
				page: adminState.list.page,
				size: adminState.list.size,
				totalElements: filtered.length,
				totalPages: Math.max(1, Math.ceil(filtered.length / adminState.list.size))
			};
		} else if (adminState.tab === "images") {
			const byKey = (typeof FOOD_IMAGE_BY_KEY !== "undefined" ? FOOD_IMAGE_BY_KEY : window.FOOD_IMAGE_BY_KEY) || {};
			const nameIdx = (typeof FOOD_IMAGE_BY_NAME_INDEX !== "undefined" ? FOOD_IMAGE_BY_NAME_INDEX : window.FOOD_IMAGE_BY_NAME_INDEX) || [];
			const all = nameIdx.map((entry) => ({
				key: entry.key,
				nameVi: entry.name,
				url: byKey[entry.key] || "images/food-placeholder.svg",
				sourceType: String(byKey[entry.key] || "").startsWith("images/") ? "Local Asset" : "Wikimedia Commons"
			}));
			const q = adminState.q.trim().toLowerCase();
			const filtered = q ? all.filter((i) => `${i.key} ${i.nameVi}`.toLowerCase().includes(q)) : all;
			const start = adminState.list.page * adminState.list.size;
			adminState.list = {
				items: filtered.slice(start, start + adminState.list.size),
				page: adminState.list.page,
				size: adminState.list.size,
				totalElements: filtered.length,
				totalPages: Math.max(1, Math.ceil(filtered.length / adminState.list.size))
			};
		} else {
			const params = { q: adminState.q, page: adminState.list.page, size: adminState.list.size };
			if (adminState.statusFilter) params.status = adminState.statusFilter;
			const data = await adminApi.list(adminState.tab, params);
			adminState.list = {
				items: Array.isArray(data?.items) ? data.items : [],
				page: Number(data?.page ?? 0),
				size: Number(data?.size ?? 20),
				totalElements: Number(data?.totalElements ?? 0),
				totalPages: Number(data?.totalPages ?? 0)
			};
		}
	} catch (err) {
		adminState.error = err?.message || "Không tải được dữ liệu quản trị.";
	} finally {
		adminState.loading = false;
		if (state.view === "admin" || state.view.startsWith("admin-")) render();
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
	if (!s) return typeof emptyState === "function" ? emptyState("bar-chart-3", "Chưa có dữ liệu KPI", "Kiểm tra kết nối Admin API để tải số liệu thực tế.") : "<p>Chưa có dữ liệu KPI.</p>";
	const c = s.counts || {};
	const nc = s.nutritionCoverage || {};
	const pc = s.priceCoverage || {};
	const fmt = (v) => (v != null && Number.isFinite(Number(v)) ? (typeof fmtNumber === "function" ? fmtNumber(v) : String(v)) : "—");
	const imgCount = Object.keys((typeof FOOD_IMAGE_BY_KEY !== "undefined" ? FOOD_IMAGE_BY_KEY : window.FOOD_IMAGE_BY_KEY) || {}).length;
	const kpis = [
		["Người dùng", fmt(c.users), "users"],
		["Lượt nhận diện", fmt(c.recognitions), `${fmt(c.recognitionSuccess)} thành công · ${fmt(c.recognitionFailure)} lỗi`],
		["Món ăn (Catalog)", fmt(c.foods), `${fmt(imgCount)} ảnh catalog`],
		["Công thức", fmt(c.recipes), "Đang quản trị"],
		["Phủ dinh dưỡng", `${fmt(nc.eligible)} / ${fmt(nc.total)}`, `Thiếu: ${fmt(nc.missing)}`],
		["Phủ giá nguyên liệu", `${fmt(pc.eligible)} / ${fmt(pc.total)}`, pc.region || "Chưa chọn vùng"],
		["Cửa hàng Local (OSM)", fmt(adminState.staticStoresCount), "Static catalog DN_PILOT"],
		["Cần bổ sung", fmt((nc.missing || 0) + (pc.missing || 0)), "Dinh dưỡng + Giá thiếu"]
	];
	const points = adminState.trends?.points || [];
	const trendsNoticeHtml = adminState.trendsError
		? `<p class="metric-note" role="alert">Không tải được dữ liệu xu hướng (${esc(adminState.trendsError)}).</p>`
		: "";
	return `<div class="admin-kpi-grid">${kpis.map(([label, val, note]) => `<article class="surface admin-kpi-card"><span>${esc(label)}</span><strong>${esc(val)}</strong><small>${esc(note)}</small></article>`).join("")}</div>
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

function adminTableHtml() {
	const tab = adminState.tab;
	const items = adminState.list.items || [];
	const readOnly = ["stores", "images", "audit-logs"].includes(tab);
	const canEdit = ["foods", "recipes", "ingredients", "nutrition", "prices", "users"].includes(tab);
	const filterOpts = tab === "foods" || tab === "nutrition" ? ["PENDING", "AVAILABLE"]
		: tab === "recipes" ? ["DRAFT", "PUBLISHED"]
		: tab === "prices" ? ["PENDING", "APPROVED", "REJECTED"]
		: tab === "users" ? ["ACTIVE", "SUSPENDED", "DELETED"] : [];

	const rowsHtml = !items.length
		? (typeof emptyState === "function" ? emptyState("database", "Không có bản ghi phù hợp", "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc trạng thái.") : "<p>Không có dữ liệu.</p>")
		: `<div class="admin-table-wrap"><table class="admin-table"><thead><tr><th>ID / Key</th><th>Tên / Mô tả</th><th>Trạng thái / Chi tiết</th><th>Thao tác</th></tr></thead><tbody>
			${items.map((r) => {
				const id = r.id ?? r.key ?? "";
				const title = r.nameVi || r.title || r.name || r.email || r.action || "—";
				const sub = r.key || r.address || r.url || r.resourceType || "";
				const statusVal = r.nutritionStatus || r.status || r.approvalStatus || r.type || r.outcome || r.sourceType || "—";
				const extra = r.role ? ` · ${r.role}` : (r.caloriesKcal != null ? ` · ${r.caloriesKcal} kcal` : "");
				return `<tr>
					<td><code>${esc(id)}</code></td>
					<td><strong>${esc(title)}</strong>${sub ? `<small class="admin-sub">${esc(sub)}</small>` : ""}</td>
					<td><span class="tag">${esc(statusVal)}${esc(extra)}</span></td>
					<td>${canEdit ? `<button type="button" class="secondary-button" data-action="admin-edit-row" data-row-id="${esc(id)}">Sửa</button>` : `<span class="metric-note">${readOnly ? "Chỉ đọc" : "—"}</span>`}</td>
				</tr>`;
			}).join("")}
		</tbody></table></div>`;

	const p = adminState.list.page, tp = adminState.list.totalPages;
	return `<section class="surface surface-pad">
		<div class="admin-toolbar">
			<input id="admin-search-input" type="search" value="${esc(adminState.q)}" placeholder="Tìm kiếm trong ${esc(tab)}...">
			${filterOpts.length ? `<select id="admin-status-filter"><option value="">Tất cả trạng thái</option>${filterOpts.map((o) => `<option value="${o}" ${adminState.statusFilter === o ? "selected" : ""}>${o}</option>`).join("")}</select>` : ""}
			<button type="button" class="primary-button" data-action="admin-search-submit">Tìm</button>
		</div>
		${readOnly ? `<p class="metric-note" style="margin-bottom:10px">Chế độ chỉ đọc (không cho phép sửa/xóa trực tiếp từ màn hình này).</p>` : ""}
		${rowsHtml}
		<div class="admin-pagination">
			<span>Tổng: ${esc(adminState.list.totalElements)} bản ghi · Trang ${p + 1}/${Math.max(1, tp)}</span>
			<div>
				<button type="button" class="secondary-button" data-action="admin-page-prev" ${p <= 0 ? "disabled" : ""}>Trang trước</button>
				<button type="button" class="secondary-button" data-action="admin-page-next" ${p + 1 >= tp ? "disabled" : ""}>Trang sau</button>
			</div>
		</div>
	</section>`;
}

function adminView() {
	if (state.user?.role !== "ADMIN") return typeof dashboardView === "function" ? dashboardView() : "";
	const ic = typeof icon === "function" ? icon : () => "";
	const tabsHtml = `<div class="admin-tabs" role="tablist">${ADMIN_TABS.map((t) => `<button type="button" class="chip ${adminState.tab === t.id ? "is-selected" : ""}" data-action="admin-tab" data-tab="${t.id}">${ic(t.icon, 14)}<span>${esc(t.label)}</span></button>`).join("")}</div>`;
	let body = "";
	if (adminState.loading) body = typeof skeletonCard === "function" ? `${skeletonCard(4)}${skeletonCard(4)}` : "<p>Đang tải...</p>";
	else if (adminState.error) body = typeof errorState === "function" ? errorState("Không tải được dữ liệu Quản trị", adminState.error, "admin") : `<p role="alert">${esc(adminState.error)}</p>`;
	else body = adminState.tab === "dashboard" ? adminDashboardHtml() : adminTableHtml();

	return `<div class="admin-page">${pageHeading("Quản trị hệ thống FoodAI", "Theo dõi KPI thật, xu hướng hệ thống và quản lý danh mục dữ liệu.", `<button type="button" class="secondary-button" data-action="admin-refresh">${ic("refresh-cw", 14)}<span>Làm mới</span></button>`)}${tabsHtml}${body}</div>`;
}

async function handleAdminAction(action, target) {
	if (state.user?.role !== "ADMIN") return false;
	if (action === "admin-refresh") { await loadAdminSection(); return true; }
	if (action === "admin-tab") {
		adminState.tab = target.dataset.tab || "dashboard";
		adminState.list.page = 0;
		adminState.q = "";
		adminState.statusFilter = "";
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
	if (action === "admin-edit-row") {
		if (!["foods", "recipes", "ingredients", "nutrition", "prices", "users"].includes(adminState.tab)) return true;
		const rowId = target.dataset.rowId;
		try {
			const { data: row, etag } = await adminApi.get(adminState.tab, rowId);
			let fieldName = { foods: 'nameVi', recipes: 'title', ingredients: 'name', prices: 'approvalStatus', users: 'status' }[adminState.tab];
			if (adminState.tab === 'nutrition') {
				fieldName = window.prompt('Chọn trường: caloriesKcal, proteinG, carbsG, fatG, status', 'caloriesKcal');
				if (fieldName === null) return true;
				if (!['caloriesKcal', 'proteinG', 'carbsG', 'fatG', 'status'].includes(fieldName)) throw new Error('Trường dinh dưỡng không hợp lệ.');
			}
			const curVal = row?.[fieldName] ?? "";
			const newVal = typeof window.prompt === "function" ? window.prompt(`Cập nhật ${fieldName} cho #${rowId}:`, String(curVal)) : null;
			if (newVal === null || newVal === String(curVal)) return true;
			let value = newVal.trim();
			if (!value) throw new Error('Giá trị không được để trống.');
			if (adminState.tab === 'nutrition' && fieldName !== 'status') {
				if (!/^\d{1,6}(\.\d{1,2})?$/.test(value)) throw new Error('Nhập số không âm, tối đa hai chữ số thập phân.');
				value = Number(value);
			}
			const statuses = adminState.tab === 'users' ? ['ACTIVE', 'SUSPENDED', 'DELETED']
				: adminState.tab === 'prices' ? ['PENDING', 'APPROVED', 'REJECTED'] : ['PENDING', 'AVAILABLE'];
			if (['status', 'approvalStatus'].includes(fieldName) && !statuses.includes(value)) throw new Error('Trạng thái không hợp lệ.');
			if (!etag) throw new Error('Thiếu phiên bản bản ghi; hãy tải lại trước khi sửa.');
			await adminApi.patch(adminState.tab, rowId, { [fieldName]: value }, etag);
			showToast("Đã cập nhật bản ghi.");
			await loadAdminSection();
		} catch (err) {
			showToast(err?.message || "Không thể cập nhật bản ghi.", "error");
		}
		return true;
	}
	return false;
}
