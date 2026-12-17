/**
 * Shared formatters & dish metadata helpers for FoodAI Frontend.
 * Never mutates backend values; preserves null/undefined without converting to 0.
 */
const VI_INT_FORMATTER = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 });
const VI_DEC_FORMATTER = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 });
const VI_GRAM_FORMATTER = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });

function toFiniteNumberOrNull(value) {
	if (value === null || value === undefined || value === "") return null;
	const n = Number(value);
	return Number.isFinite(n) ? n : null;
}

function formatIntegerVi(value, unit = "") {
	const n = toFiniteNumberOrNull(value);
	if (n === null) return null;
	const formatted = VI_INT_FORMATTER.format(Math.round(n));
	return unit ? `${formatted} ${unit}` : formatted;
}

function formatDecimalVi(value, unit = "", maxDecimals = 1) {
	const n = toFiniteNumberOrNull(value);
	if (n === null) return null;
	const fmt = maxDecimals >= 2 ? VI_GRAM_FORMATTER : VI_DEC_FORMATTER;
	const formatted = fmt.format(n);
	return unit ? `${formatted} ${unit}` : formatted;
}

function formatVnd(value) {
	const n = toFiniteNumberOrNull(value);
	if (n === null) return null;
	return `${VI_INT_FORMATTER.format(Math.round(n))} đ`;
}

function formatVndRange(lower, upper) {
	const lo = toFiniteNumberOrNull(lower);
	const hi = toFiniteNumberOrNull(upper);
	if (lo === null && hi === null) return null;
	if (lo !== null && hi !== null && lo !== hi) {
		return `${VI_INT_FORMATTER.format(Math.round(lo))} – ${VI_INT_FORMATTER.format(Math.round(hi))} đ`;
	}
	return formatVnd(lo ?? hi);
}

function formatConfidencePct(score) {
	const n = toFiniteNumberOrNull(score);
	if (n === null) return null;
	const pct = n <= 1 ? n * 100 : n;
	return `${VI_DEC_FORMATTER.format(pct)}%`;
}

/**
 * Tách tên món sạch (`displayName`, `searchName`) khỏi metadata kỹ thuật trong ngoặc vuông `[...]`.
 * Ví dụ: "Ba chỉ kho dứa [tự biên soạn; chưa thử bếp]"
 * -> displayName: "Ba chỉ kho dứa"
 * -> searchName: "Ba chỉ kho dứa"
 * -> metaTags: ["tự biên soạn", "chưa thử bếp"]
 */
function splitDishNameAndMeta(rawName) {
	const text = typeof rawName === "string" ? rawName.trim().replace(/\s+/g, " ") : "";
	if (!text) return { displayName: "Món ăn", searchName: "Món ăn", metaTags: [] };
	const metaTags = [];
	let cleaned = text.replace(/\[([^\]]+)\]/g, (_, inner) => {
		inner.split(/[;|]/).map((s) => s.trim()).filter(Boolean).forEach((t) => metaTags.push(t));
		return " ";
	});
	cleaned = cleaned.replace(/\s*[—–-]\s*pilot\b.*$/i, (m) => {
		metaTags.push(m.replace(/^[—–\s-]+/, "").trim());
		return "";
	});
	cleaned = cleaned.replace(/\s+/g, " ").trim();
	const finalName = cleaned || text;
	return {
		displayName: finalName,
		searchName: finalName,
		metaTags
	};
}

/**
 * Loại bỏ phần tên tiếng Anh từ nutrition database (ví dụ: "đậu đỏ azuki — Beans, adzuki, raw")
 * để giao diện tiếng Việt chỉ hiển thị tên nguyên liệu tiếng Việt tự nhiên.
 */
function cleanIngredientNameVi(rawName) {
	const text = typeof rawName === "string" ? rawName.trim().replace(/\s+/g, " ") : "";
	if (!text) return "Nguyên liệu";
	const stripped = text.split(/\s+[—–]\s+/)[0].trim();
	const base = stripped || text;
	return base.replace(/^./u, (ch) => ch.toLocaleUpperCase("vi-VN"));
}

/**
 * Làm sạch ghi chú kỹ thuật còn sót trong các bước nấu để bước đánh số ngắn gọn, dễ hiểu.
 */
function cleanRecipeStepText(rawStep) {
	const text = typeof rawStep === "string" ? rawStep.trim() : "";
	if (!text) return "";
	return text
		.replace(/,\s*không tự gán reference[^;,.]*/gi, "")
		.replace(/;\s*không tính gram[^;.]*/gi, "")
		.replace(/;\s*không thay[^;.]*/gi, "")
		.replace(/\s*đúng (?:edible (?:definition|portion)|reference)/gi, "")
		.replace(/\s*có kiểm soát vệ sinh/gi, " sạch")
		.replace(/\s{2,}/g, " ")
		.replace(/\s+([,.;])/g, "$1")
		.trim();
}

if (typeof window !== "undefined") {
	window.FoodAIFormatters = Object.freeze({
		toFiniteNumberOrNull,
		formatIntegerVi,
		formatDecimalVi,
		formatVnd,
		formatVndRange,
		formatConfidencePct,
		splitDishNameAndMeta,
		cleanIngredientNameVi,
		cleanRecipeStepText
	});
}
