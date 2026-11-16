const icon = (name, size = 17) => `<i data-lucide="${name}" style="width:${size}px;height:${size}px"></i>`;

function esc(value) {
	return String(value).replace(/[&<>"']/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);
}

function button(label, action, kind = "primary", iconName = "") {
	return `<button type="button" class="${kind}-button" data-action="${action}">${iconName ? icon(iconName, 15) : ""}<span>${label}</span></button>`;
}

function pageHeading(title, description, action = "") {
	return `<header class="page-heading"><div><h1>${title}</h1><p>${description}</p></div>${action}</header>`;
}

function metric(label, value, suffix, note, percent, color = "#078b59") {
	return `<section class="surface metric-card"><div class="metric-label">${label}</div><div class="metric-value" style="color:${color}">${value}<small>${suffix}</small></div><div class="metric-note">${note}</div><div class="metric-meter"><span style="width:${percent}%;background:${color}"></span></div></section>`;
}

function foodCard(food) {
    return `<article class="food-card"><div class="food-card-body"><h3>${esc(food.nameVi || food.name)}</h3><p>${food.nutritionStatus === "AVAILABLE" ? "Có dữ liệu dinh dưỡng" : "Chưa có dữ liệu dinh dưỡng"}</p><small>Dinh dưỡng khẩu phần chỉ tính khi biết khối lượng.</small></div></article>`;
}

function showToast(message) {
	const toast = document.createElement("div");
	toast.className = "toast";
	toast.innerHTML = `${icon("circle-check", 15)}<span>${esc(message)}</span>`;
	toastRegion.append(toast);
	if (window.lucide?.createIcons) window.lucide.createIcons();
	window.setTimeout(() => toast.remove(), 3000);
}
