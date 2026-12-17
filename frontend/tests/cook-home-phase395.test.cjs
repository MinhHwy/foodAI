const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

function loadCookHomeContext(initialState = {}) {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/pages/cook-home.js"), "utf8");
	const state = {
		authenticated: true,
		view: "cook-home",
		selectedCookDish: null,
		cookHomeCatalog: null,
		cookHomeCatalogLoading: false,
		cookHomeCatalogError: null,
		...initialState
	};
	const ctx = {
		state,
		window: {},
		esc: (v) => String(v ?? ""),
		icon: () => "",
		fmtNumber: (v) => Number(v).toLocaleString("en-US", { maximumFractionDigits: 0 }),
		formatDecimalVi: (v) => String(v),
		pageHeading: (t, s, act) => `<h1>${t}</h1><p>${s}</p>${act || ""}`,
		button: (label, action) => `<button data-action="${action}">${label}</button>`,
		apiFetch: () => Promise.resolve({ recipes: [] }),
		render: () => {}
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);
	return ctx;
}

test("events.js uses executeCookHomeDishFetch and never calls undefined loadCookDish", () => {
	const eventsSrc = fs.readFileSync(path.resolve(__dirname, "../js/events.js"), "utf8");
	assert.ok(!eventsSrc.includes("loadCookDish("), "events.js must not call undefined loadCookDish");
	assert.ok(eventsSrc.includes("if(action==='cook-select-recipe')"), "cook-select-recipe handler must exist");
	assert.ok(eventsSrc.includes("executeCookHomeDishFetch({ foodId: null, recipeId: rid"), "cook-select-recipe must invoke executeCookHomeDishFetch");
});

test("Cook-home catalog renders Xem cong thuc button, keyboard role, and no raw DN_PILOT", () => {
	const ctx = loadCookHomeContext({
		cookHomeCatalog: {
			priceRegionDefault: "DN_PILOT",
			recipes: [
				{ recipeId: 1, title: "Cải mèo luộc", servings: 2, ingredientCount: 2, stepCount: 3, pricedIngredientCount: 1, notKitchenTested: false },
				{ recipeId: 6, title: "Thăn heo rim gừng", servings: 2, ingredientCount: 8, stepCount: 3, pricedIngredientCount: 7, notKitchenTested: true }
			]
		}
	});
	const html = ctx.cookHomeView();
	assert.ok(html.includes("Xem công thức"));
	assert.ok(html.includes('data-action="cook-select-recipe"'));
	assert.ok(html.includes('data-recipe-id="6"'));
	assert.ok(html.includes('role="button"'));
	assert.ok(html.includes('tabindex="0"'));
	assert.ok(!html.includes("DN_PILOT"), "Must not expose raw DN_PILOT to users");
	assert.ok(html.includes("Đà Nẵng (giá tham khảo)"));
});

test("Recipe detail renders Quay lai danh sach, shopping summary, missing-price warning, and translated notices", () => {
	const ctx = loadCookHomeContext({
		selectedCookDish: {
			foodId: null,
			recipeId: 1,
			dishName: "Cải mèo luộc",
			people: 4,
			backTarget: "cook-open",
			loading: false,
			error: null,
			result: {
				recipeId: 1,
				nameVi: "Cải mèo luộc",
				servings: 4,
				ingredients: [
					{ ingredientKey: "k1", nameVi: "Rau cải mèo", requiredQuantity: 600, unit: "G", inPantryQuantity: 200, toBuyQuantity: 400, estimatedCostVnd: { lower: 8000, upper: 15200, status: "ESTIMATED" } },
					{ ingredientKey: "k2", nameVi: "Muối", requiredQuantity: 4, unit: "G", inPantryQuantity: 0, toBuyQuantity: 4, estimatedCostVnd: { lower: null, upper: null, status: "UNKNOWN" } }
				],
				shoppingSummary: {
					totalItemsToBuy: 2,
					estimatedTotalCostVnd: { lower: 8000, upper: 15200, status: "PARTIAL" },
					missingPriceCount: 1
				},
				steps: [{ stepNumber: 1, instruction: "Rửa sạch rau cải mèo." }],
				notices: ["Chi phí ước tính theo khu vực DN_PILOT (VND)."]
			}
		}
	});
	const html = ctx.cookHomeView();
	assert.ok(html.includes("Quay lại danh sách"));
	assert.ok(html.includes("Tóm tắt đi chợ"));
	assert.ok(html.includes("Cần mua 2 nguyên liệu"));
	assert.ok(html.includes("1 nguyên liệu chưa có giá tham khảo"));
	assert.ok(html.includes("Chưa có giá tham khảo"));
	assert.ok(html.includes("Đang tính cho: 4 người"));
	assert.ok(!html.includes("Mặc định: 4 người"));
	assert.ok(html.includes("Đã có sẵn: 200 g"));
	assert.ok(!html.includes("200 G"), "Must display lowercase unit g instead of uppercase G");
	assert.ok(!html.includes("DN_PILOT"));
	assert.ok(html.includes("Đà Nẵng (giá tham khảo)"));
});

test("splitIngredientPackageName separates retail package prefix, cleans raw water keys, and strips embedded prices", () => {
	const ctx = loadCookHomeContext();
	const parsed = ctx.splitIngredientPackageName("Khay 500g thịt thăn heo");
	assert.equal(parsed.displayName, "Thịt thăn heo");
	assert.equal(parsed.packNote, "Quy cách tham khảo: Khay 500g");
	const rawWater = ctx.splitIngredientPackageName("data05 ref water v1");
	assert.equal(rawWater.displayName, "Nước lọc");
	const pricedWater = ctx.splitIngredientPackageName("1 lít nước nấu ăn (0đ nước máy - 5.000đ nước đóng chai)");
	assert.ok(!pricedWater.displayName.includes("5.000đ"), "Must strip embedded price text from display name");
	assert.equal(ctx.formatCookUnitVi("G"), "g");
	assert.equal(ctx.formatCookUnitVi("ML"), "ml");
	assert.equal(ctx.formatCookUnitVi("L"), "lít");
});

test("Recipe detail handles loading and error states cleanly", () => {
	const ctxLoading = loadCookHomeContext({
		selectedCookDish: { recipeId: 1, dishName: "Cải mèo luộc", loading: true, error: null, result: null, backTarget: "cook-open" }
	});
	assert.ok(ctxLoading.cookHomeView().includes("Đang tải công thức"));

	const ctxErr = loadCookHomeContext({
		selectedCookDish: { recipeId: 1, dishName: "Cải mèo luộc", loading: false, error: "Không tải được công thức.", result: null, backTarget: "cook-open" }
	});
	assert.ok(ctxErr.cookHomeView().includes("Không tải được công thức."));
});
