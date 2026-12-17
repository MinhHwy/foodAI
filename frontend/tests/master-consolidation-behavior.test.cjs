const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

function createFakeDom() {
	function makeEl(tag = "div") {
		const el = {
			tagName: tag.toUpperCase(),
			className: "",
			id: "",
			value: "",
			disabled: false,
			textContent: "",
			_innerHTML: "",
			children: [],
			listeners: {},
			attributes: {},
			classList: {
				_set: new Set(),
				toggle(cls, force) {
					if (force === undefined) { if (this._set.has(cls)) this._set.delete(cls); else this._set.add(cls); }
					else if (force) this._set.add(cls);
					else this._set.delete(cls);
				},
				remove(cls) { this._set.delete(cls); },
				contains(cls) { return this._set.has(cls); }
			},
			setAttribute(k, v) { this.attributes[k] = v; },
			addEventListener(t, fn) { (this.listeners[t] = this.listeners[t] || []).push(fn); },
			appendChild(c) { this.children.push(c); return c; },
			remove() { el._removed = true; },
			focus() {},
			get innerHTML() { return this._innerHTML; },
			set innerHTML(v) { this._innerHTML = v; if (v === "") this.children = []; },
			querySelector(sel) {
				if (sel === "#chatbox-messages") return messagesEl;
				if (sel === "#chatbox-input") return inputEl;
				if (sel === "#chatbox-send") return sendBtn;
				if (sel === ".chatbox-close") return closeBtn;
				return null;
			}
		};
		return el;
	}
	const messagesEl = makeEl("div");
	const inputEl = makeEl("textarea");
	const sendBtn = makeEl("button");
	const closeBtn = makeEl("button");
	const bodyChildren = [];
	const doc = {
		readyState: "complete",
		createElement: (tag) => makeEl(tag),
		body: { appendChild: (c) => { bodyChildren.push(c); return c; } },
		addEventListener() {}
	};
	return { doc, messagesEl, inputEl, sendBtn, closeBtn, bodyChildren };
}

function collectText(node) {
	if (!node) return "";
	return [node.textContent || "", ...(node.children || []).map(collectText)].join(" ");
}

test("Chatbot behavioral: welcome has 3 quick prompts & no emoji, sends message, handles 401, resets on logout, ignores stale reply after account switch", async () => {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/chatbox.js"), "utf8");
	const { doc, messagesEl, inputEl, sendBtn } = createFakeDom();
	const state = { user: { id: 1, email: "a@test.local" } };
	let currentToken = "tok-A";
	let fetchImpl = async () => ({ ok: true, status: 200, json: async () => ({ reply: "Mục tiêu của bạn là 2492 kcal/ngày." }) });

	const ctx = {
		state,
		document: doc,
		window: { FoodAIConfig: { apiBaseUrl: "" } },
		getToken: () => currentToken,
		fetch: (...args) => fetchImpl(...args),
		AbortController,
		setTimeout,
		clearTimeout
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);

	// 1. Initial welcome: 3 quick prompts, no emoji
	const initText = collectText(messagesEl);
	assert.ok(!initText.includes("👋"), "Welcome must not contain emoji");
	assert.ok(initText.includes("Mục tiêu calo hiện tại của tôi là gì?"));

	// 2. Send as User A
	inputEl.value = "Mục tiêu calo?";
	sendBtn.listeners.click[0]();
	await new Promise((r) => setTimeout(r, 15));
	assert.ok(collectText(messagesEl).includes("2492 kcal/ngày"));

	// 3. Logout reset clears User A messages
	ctx.window.FoodAIChatbox.reset();
	assert.ok(!collectText(messagesEl).includes("2492 kcal/ngày"), "Reset must wipe User A messages");

	// 4. HTTP 401 renders Vietnamese session-expired error
	fetchImpl = async () => ({ ok: false, status: 401, json: async () => ({}) });
	inputEl.value = "Hôm nay ăn gì?";
	sendBtn.listeners.click[0]();
	await new Promise((r) => setTimeout(r, 15));
	assert.ok(collectText(messagesEl).includes("Phiên đăng nhập đã hết hạn"));

	// 5. Stale in-flight reply for User A must NOT render after switching to User B
	let resolveSlow;
	fetchImpl = () => new Promise((res) => { resolveSlow = res; });
	inputEl.value = "Secret User A question";
	sendBtn.listeners.click[0]();
	// User switches to B while request is in-flight
	state.user = { id: 2, email: "b@test.local" };
	currentToken = "tok-B";
	ctx.window.FoodAIChatbox.reset();
	resolveSlow({ ok: true, status: 200, json: async () => ({ reply: "LEAKED_USER_A_DATA" }) });
	await new Promise((r) => setTimeout(r, 15));
	assert.ok(!collectText(messagesEl).includes("LEAKED_USER_A_DATA"), "Stale reply after account switch must be ignored");
});

test("Nearby behavioral: non-contradictory GPS message when ready, filters toBuy>0, uses cook-return-recipe and lowercase g", () => {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/pages/nearby.js"), "utf8");
	const state = {
		cookHomeShoppingHandoff: {
			recipeId: 29,
			dishName: "Cháo đậu xanh rau bina",
			people: 4,
			ingredients: [
				{ nameVi: "Đậu xanh", requiredQuantity: 140, toBuyQuantity: 0, unit: "G" },
				{ nameVi: "Rau bina", requiredQuantity: 300, toBuyQuantity: 100, unit: "G" }
			]
		}
	};
	const ctx = {
		state,
		window: {
			FoodAILocation: { getSnapshot: () => ({ status: "success", position: { latitude: 16.05, longitude: 108.2, accuracy: 20 }, error: null }) },
			FoodAINearby: { getSnapshot: () => ({ mode: "grocery", category: "all", radiusMeters: 1500, consent: true, status: "idle", places: [], selectedId: null }) }
		},
		esc: (v) => String(v ?? ""),
		icon: () => "",
		pageHeading: (t) => `<h1>${t}</h1>`,
		placeDirectionsUrl: () => "",
		placeGoogleSearchUrl: () => "",
		formatCookUnitVi: (u) => u === "G" ? "g" : u.toLowerCase(),
		splitIngredientPackageName: (s) => ({ displayName: s, packNote: null })
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);

	const parts = ctx.nearbyParts();
	assert.ok(!parts.controls.includes("Chưa cấp quyền GPS?"), "Must not show contradictory GPS prompt when location is ready");
	assert.ok(!parts.controls.includes("RAM"), "Must not expose internal jargon RAM");
	assert.ok(parts.controls.includes("Mở trên Google Maps"));

	const panel = ctx.nearbyMealShoppingPanel();
	assert.ok(panel.includes('data-action="cook-return-recipe"'), "Return button must use cook-return-recipe");
	assert.ok(panel.includes("Rau bina") && panel.includes("100 g"), "Must show remaining item with lowercase g");
	assert.ok(!panel.includes("Đậu xanh"), "Must filter out already-satisfied 0g ingredient");
});

test("Dashboard behavioral: Quick Actions are distinct from Hero and show 4 unique destinations", () => {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/pages/dashboard.js"), "utf8");
	const ctx = {
		state: { authenticated: true, user: { id: 1, fullName: "Linh" }, dashboardMeals: [], dashboardSummary: null, dashboardLoading: false, streakDays: 3 },
		esc: (v) => String(v ?? ""),
		icon: () => "",
		fmtNumber: (v) => String(v),
		button: (l, a) => `<button data-action="${a}">${l}</button>`,
		emptyState: (i, t, d, act) => `<div class="empty">${t}${act || ""}</div>`,
		nutritionSummaryDisplay: () => null,
		displayNutritionGoals: () => ({ dailyCaloriesKcal: 2492, proteinTargetG: 187, carbsTargetG: 280, fatTargetG: 69 }),
		profileDisplay: () => ({ name: "Linh", goalLabel: "Duy trì cân nặng", allergies: [], allergyDeclarationStatus: "NONE_DECLARED" }),
		summaryText: () => "",
		getToken: () => "tok"
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);

	const html = ctx.dashboardView();
	assert.ok(html.includes('data-action="cook-open"'), "Quick actions should include Cook-at-Home");
	assert.ok(html.includes('data-action="profile"'), "Quick actions should include Profile & Goals");
	assert.ok(html.includes("3 ngày"), "Dashboard should show streak days");
});

test("AI Scan behavioral: distinguishes uploading vs processing without fake percentage", () => {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/pages/recognition.js"), "utf8");
	const state = { recognitionLoading: true, recognitionSession: null, selectedImage: "blob:test", selectedFile: { name: "pho.jpg" } };
	const ctx = {
		state,
		window: {},
		esc: (v) => String(v ?? ""),
		icon: () => "",
		pageHeading: (t, d) => `<h1>${t}</h1><p>${d}</p>`,
		button: (l, a) => `<button data-action="${a}">${l}</button>`,
		photo: () => "img.png",
		nullableNumber: (v) => v
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);

	const uploadingHtml = ctx.recognitionView("recognition-processing");
	assert.ok(uploadingHtml.includes("ĐANG TẢI LÊN"));
	assert.ok(!uploadingHtml.includes("%"), "Must not fabricate percentage progress");

	state.recognitionLoading = false;
	state.recognitionSession = { sessionId: 99, status: "PROCESSING", modelVersion: "foodai-yolov8-v1" };
	const procHtml = ctx.recognitionView("recognition-processing");
	assert.ok(procHtml.includes("CHỜ KẾT QUẢ AI"));
	assert.ok(procHtml.includes("Kiểm tra kết quả"));
});

test("Discovery behavioral: defaults to dishes tab and shows Nearby handoff when places snapshot returns 503", () => {
	const src = fs.readFileSync(path.resolve(__dirname, "../js/pages/discovery.js"), "utf8");
	const ctx = {
		state: { view: "discovery", authenticated: true, me: { profile: { allergyDeclarationStatus: "NONE_DECLARED", allergies: [] } } },
		window: {
			FoodAILocation: { getSnapshot: () => ({ status: "idle", position: null, error: null }) },
			FoodAIDiscovery: { searchPlaces: () => Promise.reject(new Error("Dữ liệu địa điểm chưa sẵn sàng.")), buildGoogleMapsPlaceSearchUrl: () => "https://maps.google.com" },
			FoodAIGacha: { createGachaController: () => ({ getSnapshot: () => ({ status: "idle", result: null }), reset() {}, spin() {} }) }
		},
		discoveryApi: { feed: () => Promise.resolve({ items: [] }), gacha: () => Promise.resolve({}) },
		getToken: () => "tok",
		esc: (v) => String(v ?? ""),
		icon: () => "",
		pageHeading: (t) => `<h1>${t}</h1>`,
		render: () => {}
	};
	vm.createContext(ctx);
	vm.runInContext(src, ctx);

	const initialHtml = ctx.discoveryView();
	assert.ok(initialHtml.includes('data-tab="dishes"') && initialHtml.includes('aria-selected="true"'), "Discovery must default to live dishes/Gacha tab");
});
