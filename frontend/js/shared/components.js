const icon = (name, size = 17) => `<i data-lucide="${name}" style="width:${size}px;height:${size}px"></i>`;

function esc(value) {
	return String(value ?? "").replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);
}

function button(label, action, kind = "primary", iconName = "") {
	return `<button type="button" class="${kind}-button" data-action="${action}">${iconName ? icon(iconName, 15) : ""}<span>${label}</span></button>`;
}

function pageHeading(title, description, action = "") {
	return `<header class="page-heading"><div><h1>${title}</h1><p>${description}</p></div>${action}</header>`;
}

function metric(label, value, suffix, note, percent, color = "var(--color-primary)") {
	return `<section class="surface metric-card"><div class="metric-label">${label}</div><div class="metric-value" style="color:${color}">${value}<small>${suffix}</small></div><div class="metric-note">${note}</div><div class="metric-meter"><span style="width:${percent}%;background:${color}"></span></div></section>`;
}

const LEGACY_FOOD_IMAGE_BY_KEY = {
	pho_bo: "images/4360301e-fdba-4722-84fa-df1e0c6747de.png",
	pho_ga: "images/014fe67b-34dd-403d-99aa-fe77a91c404f.png",
	com_ca_hoi: "images/0fa47306-aff1-4c57-b429-216b9e8407b4.png"
};

const DEFAULT_FOOD_IMAGE = "images/food-placeholder.svg";

function foodImageSrc(nameOrFood) {
	const catalogByKey = (typeof FOOD_IMAGE_BY_KEY !== "undefined" && FOOD_IMAGE_BY_KEY)
		? FOOD_IMAGE_BY_KEY
		: ((typeof window !== "undefined" && window.FOOD_IMAGE_BY_KEY) || LEGACY_FOOD_IMAGE_BY_KEY);
	const nameIndex = (typeof FOOD_IMAGE_BY_NAME_INDEX !== "undefined" && FOOD_IMAGE_BY_NAME_INDEX)
		? FOOD_IMAGE_BY_NAME_INDEX
		: ((typeof window !== "undefined" && window.FOOD_IMAGE_BY_NAME_INDEX) || []);

	if (nameOrFood && typeof nameOrFood === "object") {
		const uploaded = nameOrFood.imageUrl || nameOrFood.photoUrl || nameOrFood.thumbnailUrl;
		if (uploaded) return uploaded;
		const rawKey = String(nameOrFood.catalogKey || nameOrFood.canonicalKey || nameOrFood.classLabel || "").trim().toLowerCase();
		const cleanKey = rawKey.replace(/^foodai-yolo20-v\d+\//, "");
		if (cleanKey && catalogByKey[cleanKey]) return catalogByKey[cleanKey];
		if (rawKey && catalogByKey[rawKey]) return catalogByKey[rawKey];
	}
	const rawLabel = typeof nameOrFood === "string"
		? nameOrFood
		: (nameOrFood?.nameVi || nameOrFood?.foodName || nameOrFood?.name || "");
	const cleanLabel = (typeof splitDishNameAndMeta === "function"
		? splitDishNameAndMeta(rawLabel).displayName
		: String(rawLabel || "").replace(/\[[^\]]+\]/g, "").trim()).toLowerCase();
	if (cleanLabel) {
		const exact = nameIndex.find((item) => item.name === cleanLabel);
		if (exact && catalogByKey[exact.key]) return catalogByKey[exact.key];
		const partial = nameIndex.find((item) => cleanLabel.includes(item.name) || item.name.includes(cleanLabel));
		if (partial && catalogByKey[partial.key]) return catalogByKey[partial.key];
		if (/^phở(\s|$)/i.test(cleanLabel) && catalogByKey.pho_bo) return catalogByKey.pho_bo;
		if (/cơm cá hồi/i.test(cleanLabel) && catalogByKey.com_ca_hoi) return catalogByKey.com_ca_hoi;
	}
	return DEFAULT_FOOD_IMAGE;
}

function foodCard(food) {
	const name = food.nameVi || food.name || "Món ăn";
	const imgSrc = foodImageSrc(food);
	const hasNutr = food.nutritionStatus === "AVAILABLE";
	return `<article class="food-card">
		<div class="food-card-photo"><img src="${esc(imgSrc)}" alt="${esc(name)}" loading="lazy"></div>
		<div class="food-card-body">
			<h3>${esc(name)}</h3>
			<p>${hasNutr ? "Đã có dữ liệu dinh dưỡng" : "Chưa có dữ liệu dinh dưỡng"}</p>
			<div class="food-card-footer"><span>${hasNutr ? "Sẵn sàng ghi nhật ký" : "Ghi nhận theo khẩu phần"}</span></div>
		</div>
	</article>`;
}

function skeletonCard(lines = 3) {
	return `<div class="surface surface-pad skeleton-card" aria-hidden="true">
		<div class="skeleton skeleton-title"></div>
		${Array.from({ length: lines }, () => `<div class="skeleton skeleton-line"></div>`).join("")}
	</div>`;
}

function emptyState(iconName, title, message, actionHtml = "") {
	return `<div class="empty-state">
		<div class="empty-state-icon">${icon(iconName, 24)}</div>
		<h3>${esc(title)}</h3>
		<p>${esc(message)}</p>
		${actionHtml ? `<div class="empty-state-actions">${actionHtml}</div>` : ""}
	</div>`;
}

function errorState(title, message, retryAction = "") {
	return `<div class="error-state" role="alert">
		<div class="empty-state-icon is-error">${icon("triangle-alert", 22)}</div>
		<h3>${esc(title)}</h3>
		<p>${esc(formatUserFacingError(message))}</p>
		${retryAction ? `<div class="empty-state-actions">${button("Thử lại", retryAction, "secondary", "refresh-cw")}</div>` : ""}
	</div>`;
}

const USER_FACING_ERROR_MAP = Object.freeze({
	RECOMMENDATIONS_NOT_CONFIGURED: "Chức năng gợi ý món ăn hiện chưa sẵn sàng trên hệ thống. Vui lòng thử lại sau.",
	RECOMMENDATIONS_UNAVAILABLE: "Chưa thể tải gợi ý món ăn lúc này. Vui lòng thử lại sau.",
	PROVIDER_UNAVAILABLE: "Nguồn địa điểm trực tiếp tạm thời gián đoạn. Bạn có thể tìm trực tiếp trên Google Maps.",
	DISH_RECIPE_NOT_FOUND: "Không tìm thấy công thức nấu cho món ăn này.",
	INVALID_RECOMMENDATION_REQUEST: "Thông tin lọc chưa hợp lệ. Vui lòng kiểm tra lại và thử lại.",
	ALLERGY_EXCLUDED: "Món này không phù hợp với danh sách dị ứng bạn đã khai báo."
});

const TECHNICAL_LABEL_MAP = Object.freeze({
	COMPLETE: "Đủ dữ liệu",
	PARTIAL: "Thiếu một phần dữ liệu",
	ESTIMATED: "Ước tính tham khảo",
	VERIFIED: "Đã xác minh",
	UNKNOWN: "Chưa có dữ liệu",
	UNAVAILABLE: "Chưa hỗ trợ vùng giá này",
	ELIGIBLE: "Phù hợp",
	MISSING: "Chưa có dữ liệu",
	PURCHASE_MASS_ESTIMATE: "Ước tính theo khối lượng mua",
	EDIBLE_MASS_REFERENCE: "Tham chiếu phần ăn được",
	COUNT_ESTIMATE: "Ước tính theo đơn vị",
	NAME_MATCH: "Khớp tên quán",
	FAMILY_MATCH: "Cùng dòng món ăn",
	CATEGORY_MATCH: "Cùng danh mục quán"
});

function formatUserFacingError(raw) {
	const msg = String(raw || "").trim();
	if (!msg) return "Đã có lỗi xảy ra. Vui lòng thử lại sau.";
	if (USER_FACING_ERROR_MAP[msg]) return USER_FACING_ERROR_MAP[msg];
	if (/^[A-Z0-9_]{4,}$/.test(msg)) return "Không thể tải dữ liệu lúc này. Vui lòng thử lại sau.";
	return msg;
}

function formatTechnicalLabel(code, fallback = "") {
	const key = String(code || "").trim().toUpperCase();
	return TECHNICAL_LABEL_MAP[key] || fallback || key || "Chưa có dữ liệu";
}

function showToast(message, kind = "success") {
	const toast = document.createElement("div");
	toast.className = `toast toast-${kind}`;
	toast.innerHTML = `${icon(kind === "error" ? "circle-alert" : "circle-check", 15)}<span>${esc(message)}</span>`;
	toastRegion.append(toast);
	if (window.lucide?.createIcons) window.lucide.createIcons();
	window.setTimeout(() => toast.remove(), 3200);
}
