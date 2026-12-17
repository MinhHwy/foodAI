const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

function createInteractiveHarness() {
	const cookHomeSrc = fs.readFileSync(path.resolve(__dirname, "../js/pages/cook-home.js"), "utf8");
	const eventsSrc = fs.readFileSync(path.resolve(__dirname, "../js/events.js"), "utf8");

	const listeners = {};
	const appEl = {
		addEventListener(type, fn) {
			listeners[type] = listeners[type] || [];
			listeners[type].push(fn);
		}
	};
	const noopEl = { addEventListener() {}, value: "", files: [] };

	const state = {
		authenticated: true,
		user: { id: 1, email: "test@foodai.local" },
		view: "cook-home",
		mobilePreview: false,
		selectedCookDish: null,
		cookHomeCatalog: {
			priceRegionDefault: "DN_PILOT",
			recipes: [
				{ recipeId: 24, title: "Cháo đậu xanh rau bina", servings: 2, ingredientCount: 5, stepCount: 3, pricedIngredientCount: 4, notKitchenTested: true },
				{ recipeId: 1, title: "Cải mèo luộc", servings: 2, ingredientCount: 2, stepCount: 3, pricedIngredientCount: 1, notKitchenTested: false }
			]
		},
		cookHomeCatalogLoading: false,
		cookHomeCatalogError: null
	};

	const domInputs = { peopleValue: "4", pantryInputs: [] };
	const navLog = [];
	const apiCalls = [];

	const ctx = {
		state,
		app: appEl,
		fileInput: noopEl,
		cameraFileInput: noopEl,
		cameraInput: noopEl,
		window: { addEventListener() {}, FoodAINearbyMap: { focus() {} }, FoodAILocation: {}, FoodAICookHome: { recompute() {} } },
		document: {
			addEventListener() {},
			activeElement: null,
			getElementById(id) {
				if (id === "cook-people-input") return { value: domInputs.peopleValue };
				return null;
			},
			querySelector() { return null; },
			querySelectorAll(sel) {
				if (sel === "[data-cook-pantry-key]") return domInputs.pantryInputs;
				return [];
			}
		},
		getToken: () => state._token || "tok-test",
		setToken: (t) => { state._token = t; },
		esc: (v) => String(v ?? ""),
		icon: () => "",
		fmtNumber: (v) => Number(v).toLocaleString("en-US", { maximumFractionDigits: 0 }),
		formatDecimalVi: (v) => String(v),
		pageHeading: (t, s, act) => `<h1>${t}</h1><p>${s}</p>${act || ""}`,
		button: (label, action) => `<button data-action="${action}">${label}</button>`,
		showToast: () => {},
		render: () => {},
		stopRecognitionPolling: () => {},
		navigate: (view) => { state.view = view; navLog.push(view); },
		apiFetch: () => Promise.resolve(state.cookHomeCatalog),
		nextMealApi: {
			cookHomeDish: async (payload) => {
				apiCalls.push(payload);
				const people = payload.people || 2;
				const hasPantry = Array.isArray(payload.pantry) && payload.pantry.length > 0;
				if (payload.recipeId === 24) {
					// Cháo đậu xanh rau bina exact owner fixture
					if (people === 2 && !hasPantry) {
						return {
							recipeId: 24, nameVi: "Cháo đậu xanh rau bina", servings: 2,
							ingredients: [
								{ ingredientKey: "mung", nameVi: "Đậu xanh", requiredQuantity: 70, unit: "G", inPantryQuantity: 0, toBuyQuantity: 70, estimatedCostVnd: { lower: 2800, upper: 5200, status: "ESTIMATED" } },
								{ ingredientKey: "spinach", nameVi: "Rau bina", requiredQuantity: 150, unit: "G", inPantryQuantity: 0, toBuyQuantity: 150, estimatedCostVnd: { lower: 4500, upper: 9750, status: "ESTIMATED" } },
								{ ingredientKey: "water", nameVi: "Nước lọc", requiredQuantity: 1300, unit: "G", inPantryQuantity: 0, toBuyQuantity: 1300, estimatedCostVnd: { lower: null, upper: null, status: "UNKNOWN" } }
							],
							shoppingSummary: { totalItemsToBuy: 5, estimatedTotalCostVnd: { lower: 9856, upper: 18810, status: "PARTIAL" }, missingPriceCount: 1 },
							steps: [{ stepNumber: 1, instruction: "Nấu cháo đậu xanh." }],
							notices: []
						};
					}
					if (people === 4 && hasPantry) {
						return {
							recipeId: 24, nameVi: "Cháo đậu xanh rau bina", servings: 4,
							ingredients: [
								{ ingredientKey: "mung", nameVi: "Đậu xanh", requiredQuantity: 140, unit: "G", inPantryQuantity: 140, toBuyQuantity: 0, estimatedCostVnd: { lower: 0, upper: 0, status: "ESTIMATED" } },
								{ ingredientKey: "spinach", nameVi: "Rau bina", requiredQuantity: 300, unit: "G", inPantryQuantity: 200, toBuyQuantity: 100, estimatedCostVnd: { lower: 3000, upper: 6500, status: "ESTIMATED" } },
								{ ingredientKey: "water", nameVi: "Nước lọc", requiredQuantity: 2600, unit: "G", inPantryQuantity: 0, toBuyQuantity: 2600, estimatedCostVnd: { lower: null, upper: null, status: "UNKNOWN" } }
							],
							shoppingSummary: { totalItemsToBuy: 3, estimatedTotalCostVnd: { lower: 6992, upper: 13420, status: "PARTIAL" }, missingPriceCount: 1 },
							steps: [{ stepNumber: 1, instruction: "Nấu cháo đậu xanh." }],
							notices: []
						};
					}
				}
				return {
					recipeId: payload.recipeId || 1, nameVi: "Cải mèo luộc", servings: people,
					ingredients: [{ ingredientKey: "greens", nameVi: "Cải mèo", requiredQuantity: 300, unit: "G", inPantryQuantity: 0, toBuyQuantity: 300, estimatedCostVnd: { lower: 6000, upper: 11400, status: "ESTIMATED" } }],
					shoppingSummary: { totalItemsToBuy: 1, estimatedTotalCostVnd: { lower: 6000, upper: 11400, status: "ESTIMATED" }, missingPriceCount: 0 },
					steps: [{ stepNumber: 1, instruction: "Luộc cải mèo." }],
					notices: []
				};
			}
		}
	};

	vm.createContext(ctx);
	vm.runInContext(cookHomeSrc, ctx);
	vm.runInContext(eventsSrc, ctx);
	ctx.initializeEvents();

	async function clickAction(action, dataset = {}) {
		const target = { dataset: { action, ...dataset }, closest: (sel) => (sel === "[data-action]" ? target : null) };
		const event = { target, preventDefault() {}, isTrusted: true };
		for (const fn of listeners.click || []) {
			await fn(event);
		}
		await new Promise((r) => setImmediate(r));
	}

	return { ctx, state, domInputs, navLog, apiCalls, clickAction };
}

test("Catalog -> Recipe A -> Recalc 2->4 with pantry -> Consumption stays 19,712-37,620, Shopping drops to 6,992-13,420, Back returns to Catalog", async () => {
	const { ctx, state, domInputs, clickAction } = createInteractiveHarness();

	// 1. Open Cháo đậu xanh rau bina from catalog
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.view, "cook-home");
	assert.equal(state.selectedCookDish.recipeId, 24);
	assert.equal(state.selectedCookDish.backTarget, "cook-open");
	assert.equal(state.selectedCookDish.baseSnapshot.totalCostVnd.lower, 9856);

	// 2. Recalculate to 4 people + pantry (200g mung, 200g spinach)
	domInputs.peopleValue = "4";
	domInputs.pantryInputs = [
		{ dataset: { cookPantryKey: "mung", cookPantryUnit: "G" }, value: "200" },
		{ dataset: { cookPantryKey: "spinach", cookPantryUnit: "G" }, value: "200" }
	];
	await clickAction("cook-single-recalc");

	// backTarget MUST remain 'cook-open' after recalculation!
	assert.equal(state.selectedCookDish.backTarget, "cook-open");
	const html = ctx.cookHomeView();
	assert.ok(html.includes("Quay lại danh sách"), "Back button must stay Quay lại danh sách after recalc");
	assert.ok(html.includes('data-action="cook-open"'));
	// Consumption cost = 9856*2..18810*2 = 19,712..37,620; Shopping cost = 6,992..13,420
	assert.ok(html.includes("19,712 – 37,620 đ"), "Consumption cost must reflect 4-person ingredient value unaffected by pantry");
	assert.ok(html.includes("6,992 – 13,420 đ"), "Shopping cost must reflect remaining purchase cost after pantry");
	assert.ok(html.includes("1 nguyên liệu chưa có giá tham khảo"), "Missing price warning for water must be preserved");

	// 3. Click Quay lại danh sách -> returns directly to catalog (NOT recommendations!)
	await clickAction("cook-open");
	assert.equal(state.view, "cook-home");
	assert.equal(state.selectedCookDish, null);
	assert.ok(ctx.cookHomeView().includes("Công thức cơm nhà có sẵn (2 món)"));
});

test("Catalog -> Recipe A -> Back -> Recipe B resets state cleanly without stale snapshot", async () => {
	const { state, clickAction } = createInteractiveHarness();

	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.selectedCookDish.recipeId, 24);

	await clickAction("cook-open");
	assert.equal(state.selectedCookDish, null);

	await clickAction("cook-select-recipe", { recipeId: "1", dishName: "Cải mèo luộc", servings: "2" });
	assert.equal(state.selectedCookDish.recipeId, 1);
	assert.equal(state.selectedCookDish.baseSnapshot.totalCostVnd.lower, 6000);
	assert.equal(state.selectedCookDish.backTarget, "cook-open");
});

test("Catalog -> Recipe -> Recommendations -> Cook Home tab opens Catalog (not stale recipe)", async () => {
	const { state, clickAction } = createInteractiveHarness();

	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.selectedCookDish.recipeId, 24);

	// Navigate away to recommendations
	await clickAction("recommendations");
	assert.equal(state.view, "recommendations");

	// Click "Nấu tại nhà" tab (data-action="cook-home") -> MUST clear selectedCookDish and open catalog!
	await clickAction("cook-home");
	assert.equal(state.view, "cook-home");
	assert.equal(state.selectedCookDish, null);
});

test("Handoff from Recommendations preserves backTarget='recommendations' and Quay lai Gợi ý from catalog works", async () => {
	const { ctx, state, clickAction } = createInteractiveHarness();
	state.view = "recommendations";

	await clickAction("handoff-cook-home", { recipeId: "1", dishName: "Cải mèo luộc" });
	assert.equal(state.view, "cook-home");
	assert.equal(state.selectedCookDish.backTarget, "recommendations");
	assert.ok(ctx.cookHomeView().includes('data-action="recommendations"'));

	// Catalog back to recommendations
	await clickAction("cook-home");
	assert.equal(state.selectedCookDish, null);
	assert.ok(ctx.cookHomeView().includes("Quay lại Gợi ý"));
	await clickAction("recommendations");
	assert.equal(state.view, "recommendations");
});

test("Per-recipe persistence: Back -> Reopen preserves 4 people, pantry, exact costs (no double multiply); other recipe isolated; Reset restores default 2; Logout isolates User B", async () => {
	const { ctx, state, domInputs, clickAction } = createInteractiveHarness();

	// 1-4. Open Cháo (2) -> adjust to 4 + pantry 200g mung, 200g spinach
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	domInputs.peopleValue = "4";
	domInputs.pantryInputs = [
		{ dataset: { cookPantryKey: "mung", cookPantryUnit: "G" }, value: "200" },
		{ dataset: { cookPantryKey: "spinach", cookPantryUnit: "G" }, value: "200" }
	];
	await clickAction("cook-single-recalc");

	// 5. Back to catalog -> Reopen Cháo -> MUST keep 4 people, pantry, 19,712-37,620 consumption, 6,992-13,420 shopping
	await clickAction("cook-open");
	assert.equal(state.selectedCookDish, null);
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.selectedCookDish.people, 4);
	assert.equal(state.selectedCookDish.pantryMap.mung.quantity, 200);
	assert.equal(state.selectedCookDish.pantryMap.spinach.quantity, 200);
	const htmlReopen = ctx.cookHomeView();
	assert.ok(htmlReopen.includes("19,712 – 37,620 đ"), "Reopened consumption must stay 19,712-37,620 (never double multiplied)");
	assert.ok(htmlReopen.includes("6,992 – 13,420 đ"), "Reopened shopping must stay 6,992-13,420");
	assert.ok(htmlReopen.includes("Đang tính cho: 4 người"));
	assert.ok(htmlReopen.includes("Đặt lại mặc định"));

	// 6. Open another recipe (Cải mèo luộc) -> MUST NOT inherit Cháo's 4 people or pantry
	await clickAction("cook-open");
	await clickAction("cook-select-recipe", { recipeId: "1", dishName: "Cải mèo luộc", servings: "2" });
	assert.equal(state.selectedCookDish.people, 2);
	assert.equal(Object.keys(state.selectedCookDish.pantryMap).length, 0);

	// 7. Return to Cháo -> Cháo config is STILL intact!
	await clickAction("cook-open");
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.selectedCookDish.people, 4);
	assert.equal(state.selectedCookDish.pantryMap.mung.quantity, 200);

	// 8. Recommendations -> Cook Home tab -> opens catalog (does NOT auto-reopen Cháo)
	await clickAction("recommendations");
	await clickAction("cook-home");
	assert.equal(state.view, "cook-home");
	assert.equal(state.selectedCookDish, null);

	// 9. Reopen Cháo -> click "Đặt lại mặc định" -> resets to 2 people & empty pantry
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	await clickAction("cook-single-reset");
	assert.equal(state.selectedCookDish.people, 2);
	assert.equal(Object.keys(state.selectedCookDish.pantryMap).length, 0);
	assert.ok(ctx.cookHomeView().includes("9,856 – 18,810 đ"));

	// 10. Save config as User A -> Logout -> Login as User B -> User B sees clean default 2 people
	domInputs.peopleValue = "4";
	await clickAction("cook-single-recalc");
	assert.equal(state.selectedCookDish.people, 4);
	await clickAction("logout");
	assert.equal(state.selectedCookDish, null);
	assert.equal(Object.keys(state.cookRecipeConfigs).length, 0);

	// Switch to User B
	state.authenticated = true;
	state._token = "tok-user-b";
	state.user = { id: 2, email: "userb@foodai.local" };
	await clickAction("cook-select-recipe", { recipeId: "24", dishName: "Cháo đậu xanh rau bina", servings: "2" });
	assert.equal(state.selectedCookDish.people, 2);
	assert.equal(Object.keys(state.selectedCookDish.pantryMap).length, 0);
});
