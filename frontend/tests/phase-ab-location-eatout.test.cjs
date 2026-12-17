const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const FE_ROOT = path.join(__dirname, "..");

function createPhaseAbHarness() {
	const apiCalls = { locations: [], eatOut: [], gps: 0, gpsCleared: 0 };
	let renderCount = 0;
	let currentToken = "test-jwt-token";
	const locationSnap = { status: "idle", position: null, error: null };
	const markersCreated = [];
	const domCards = new Map();

	const fakeMapEl = {
		isConnected: true,
		hidden: false,
		offsetParent: {},
		clientWidth: 600,
		clientHeight: 500,
		dataset: { ulocMap: "discovery" }
	};

	const fakeLeaflet = {
		map() {
			return {
				zoom: 14,
				setView(center, zoom) { this.center = center; this.zoom = zoom; return this; },
				getZoom() { return this.zoom; },
				fitBounds(bounds) { this.fitted = bounds; return this; },
				invalidateSize() {},
				remove() { this.removed = true; }
			};
		},
		tileLayer() {
			return { addTo() { return this; } };
		},
		circle(coords, opts) {
			return { coords, opts, setLatLng() { return this; }, setRadius() { return this; }, addTo() { return this; }, remove() {} };
		},
		circleMarker(coords, opts) {
			return { coords, opts, setLatLng() { return this; }, bindTooltip() { return this; }, addTo() { return this; }, remove() {} };
		},
		marker(coords) {
			const classes = new Set();
			const handlers = {};
			const m = {
				coords,
				handlers,
				popupOpen: false,
				zIndex: 0,
				iconEl: {
					classList: {
						toggle(cls, on) { if (on) classes.add(cls); else classes.delete(cls); },
						contains(cls) { return classes.has(cls); }
					}
				},
				getLatLng() { return coords; },
				setLatLng(c) { this.coords = c; return this; },
				setPopupContent(node) { this.popupNode = node; return this; },
				bindPopup(node) { this.popupNode = node; return this; },
				on(evt, fn) { handlers[evt] = fn; return this; },
				addTo() { return this; },
				getElement() { return this.iconEl; },
				setZIndexOffset(z) { this.zIndex = z; },
				openPopup() { this.popupOpen = true; },
				remove() { this.removed = true; }
			};
			markersCreated.push(m);
			return m;
		},
		latLngBounds(pts) {
			return { pts, isValid: () => Array.isArray(pts) && pts.length > 0 };
		}
	};

	const inputValues = {};
	const document = {
		getElementById(id) {
			if (id && id.startsWith("uloc-map-")) return fakeMapEl;
			if (Object.hasOwn(inputValues, id)) return { value: inputValues[id], checked: Boolean(inputValues[id]) };
			return null;
		},
		createElement(tag) {
			return {
				tag,
				style: {},
				className: "",
				textContent: "",
				attrs: {},
				children: [],
				setAttribute(k, v) { this.attrs[k] = v; },
				append(...nodes) { this.children.push(...nodes); }
			};
		},
		querySelector(sel) {
			if (sel === "[data-uloc-map]") return fakeMapEl;
			if (sel.includes("[data-place-id=")) {
				const id = sel.match(/\[data-place-id="([^"]+)"\]/)?.[1];
				return domCards.get(id) || null;
			}
			return null;
		},
		querySelectorAll(sel) {
			if (sel.includes("[data-uloc-card")) return [...domCards.values()];
			return [];
		}
	};

	const state = {
		authenticated: true,
		view: "discovery",
		user: { id: 101, email: "user@foodai.test", role: "USER" },
		me: { profile: {}, goals: {} },
		selectedEatOutDish: null
	};

	let locationSearchResponder = async (payload) => ({
		providerId: "OPENSTREETMAP_LIVE",
		providerLabel: "OpenStreetMap Live (Photon + Nominatim)",
		attributionHtmlText: "© OpenStreetMap contributors (ODbL)",
		disclaimer: "Khoảng cách là đường chim bay; chưa xác minh thực đơn.",
		searchCenter: {
			source: payload.area ? "MANUAL_AREA" : "BROWSER_LOCATION",
			label: payload.area || "Vị trí tạm từ trình duyệt",
			latitude: 16.0589,
			longitude: 108.2194,
			radiusMeters: payload.radiusMeters || 2000,
			hasAlsoBrowserLocation: Boolean(payload.consent),
			hasAlsoManualArea: Boolean(payload.area)
		},
		dishContext: payload.dishQuery ? {
			foodId: payload.foodId || 18,
			dishNameVi: payload.dishQuery,
			variantNameVi: payload.variantNameVi || null,
			portionLabelVi: payload.portionLabelVi || null,
			searchKeyword: payload.dishQuery,
			menuDisclaimer: "Kết quả theo từ khóa món / danh mục, chưa xác minh thực đơn."
		} : null,
		places: [
			{
				id: "osm:N:101",
				name: "Phở Bò Gia Truyền Hải Châu",
				canonicalCategory: "NOODLE_SHOP",
				categoryLabelVi: "Quán bún / phở / mì",
				address: "42 Nguyễn Văn Linh, Hải Châu, Đà Nẵng",
				latitude: 16.0601,
				longitude: 108.2202,
				distanceMeters: 165,
				distanceType: "STRAIGHT_LINE",
				matchType: "NAME_MATCH",
				matchLabelVi: "Khớp tên địa điểm",
				matchDisclaimer: "Tên quán khớp từ khóa tìm kiếm; chưa xác minh thực đơn hiện tại.",
				directionsUrl: "https://www.google.com/maps/dir/?api=1&destination=16.0601,108.2202&travelmode=walking"
			},
			{
				id: "osm:N:102",
				name: "Quán Ăn Sông Hàn",
				canonicalCategory: "RESTAURANT",
				categoryLabelVi: "Nhà hàng / Quán ăn",
				address: "18 Bạch Đằng, Hải Châu, Đà Nẵng",
				latitude: 16.0635,
				longitude: 108.2241,
				distanceMeters: 640,
				distanceType: "STRAIGHT_LINE",
				matchType: "CATEGORY_MATCH",
				matchLabelVi: "Quán ăn cùng danh mục",
				matchDisclaimer: "Địa điểm thuộc nhóm quán ăn phù hợp, chưa xác nhận có phục vụ món này.",
				directionsUrl: "https://www.google.com/maps/dir/?api=1&destination=16.0635,108.2241&travelmode=walking"
			}
		],
		limit: 20,
		externalMapsFallbackUrl: "https://www.google.com/maps/search/?api=1&query=ph%E1%BB%9F+b%C3%B2"
	});

	let eatOutResponder = async (body) => ({
		contractVersion: "EAT_OUT_PERSONALIZED_V1",
		mealType: body.mealType || "LUNCH",
		mealTypeLabelVi: "Bữa trưa",
		status: "OK",
		context: {
			localDate: "2026-12-16",
			timezone: "Asia/Ho_Chi_Minh",
			profileConfigured: true,
			goalConfigured: true,
			goalType: "LOSE",
			calorieBudgetState: "ON_TRACK",
			guidanceMessageVi: "Bạn còn khoảng 820 kcal cho phần còn lại trong ngày.",
			targetDailyCaloriesKcal: 1800,
			consumedTodayCaloriesKcal: 980,
			remainingCaloriesKcal: 820,
			exceededCaloriesKcal: null,
			targetMealCaloriesKcal: 615,
			targetMacrosG: { protein: 135, carbs: 180, fat: 55 },
			consumedMacrosG: { protein: 65, carbs: 110, fat: 31 },
			remainingMacrosG: { protein: 70, carbs: 70, fat: 24 },
			diaryCompleteness: "COMPLETE",
			recordedItemCount: 3,
			unknownNutritionItemCount: 0,
			declaredAllergies: ["Tôm / Hải sản có vỏ"],
			dietaryPreferences: ["Giàu đạm"]
		},
		recommendations: [
			{
				foodId: 18,
				baseFoodNameVi: "Phở bò",
				variantId: 141,
				variantKey: "pho_tai_nam",
				variantNameVi: "Phở bò tái nạm",
				portionId: 390,
				portionKey: "MEDIUM",
				portionLabelVi: "Tô vừa (~480 g)",
				portionGrams: 480,
				caloriesKcal: 542,
				proteinG: 34.5,
				carbsG: 62.1,
				fatG: 15.2,
				dataQuality: "VERIFIED",
				dataQualityLabelVi: "Đã xác minh (Viện Dinh dưỡng / USDA)",
				nutritionSource: "Viện Dinh dưỡng Quốc gia",
				referencePriceVnd: { min: 35000, max: 55000, currency: "VND" },
				budgetStatus: "WITHIN_BUDGET",
				fitScore: 91.5,
				primaryReasonVi: "Khớp sát mục tiêu ~615 kcal cho bữa trưa và giàu đạm (34,5 g).",
				reasons: [
					"Khớp sát mục tiêu ~615 kcal cho bữa trưa và giàu đạm (34,5 g).",
					"Đã loại trừ các món có nguy cơ dị ứng Tôm / Hải sản có vỏ."
				],
				allergyNoticeVi: "Đã đối chiếu từ khóa dị ứng khai báo; vui lòng xác nhận trực tiếp tại quán.",
				placeSearchKeyword: "phở bò",
				placeCategoryHint: "NOODLE_SHOP"
			}
		],
		totalEligibleCount: 1,
		allergyDisclaimerVi: "FoodAI lọc theo từ khóa thành phần danh mục; vui lòng kiểm tra tại quán.",
		nutritionDisclaimerVi: "Giá trị dinh dưỡng tính từ catalog HITL; khẩu phần thực tế tại quán có thể khác."
	});

	const ctx = {
		URL,
		AbortController,
		DOMException,
		Intl,
		setTimeout,
		clearTimeout,
		requestAnimationFrame: (fn) => { fn(); return 1; },
		document,
		state,
		L: fakeLeaflet,
		getToken: () => currentToken,
		esc: (v) => String(v ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;"),
		icon: (name) => `<i data-ic="${name}"></i>`,
		pageHeading: (t, s) => `<header><h1>${t}</h1><p>${s}</p></header>`,
		render: () => { renderCount += 1; },
		navigate: (v) => { state.view = v; renderCount += 1; },
		locationsApi: {
			search: async (body) => {
				apiCalls.locations.push(body);
				return locationSearchResponder(body);
			}
		},
		eatOutRecommendApi: {
			recommend: async (body) => {
				apiCalls.eatOut.push(body);
				return eatOutResponder(body);
			}
		}
	};
	ctx.window = {
		L: fakeLeaflet,
		FoodAILocation: {
			getSnapshot: () => locationSnap,
			async requestCurrentPosition() {
				apiCalls.gps += 1;
				locationSnap.status = "success";
				locationSnap.position = { latitude: 16.059, longitude: 108.22, accuracy: 18 };
			},
			clear() {
				apiCalls.gpsCleared += 1;
				locationSnap.status = "idle";
				locationSnap.position = null;
			}
		}
	};

	vm.createContext(ctx);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, "js/core/unified-location-widget.js"), "utf8"), ctx);
	vm.runInContext(fs.readFileSync(path.join(FE_ROOT, "js/pages/eat-out.js"), "utf8"), ctx);

	return {
		ctx,
		state,
		apiCalls,
		markersCreated,
		domCards,
		inputValues,
		locationSnap,
		setToken: (t) => { currentToken = t; },
		setLocationResponder: (fn) => { locationSearchResponder = fn; },
		setEatOutResponder: (fn) => { eatOutResponder = fn; },
		getRenderCount: () => renderCount,
		uloc: ctx.window.FoodAIUnifiedLocation,
		eatOut: ctx.window.FoodAIEatOutWorkspace
	};
}

test("Phase A: Manual area search works in-app without geolocation permission and never leaks origin to Google Maps", async () => {
	const h = createPhaseAbHarness();
	h.inputValues["uloc-q-discovery"] = "phở bò";
	h.inputValues["uloc-area-discovery"] = "Hải Châu, Đà Nẵng";
	h.inputValues["uloc-cat-discovery"] = "NOODLE_SHOP";
	h.inputValues["uloc-rad-discovery"] = "3000";

	await h.uloc.executeSearch("discovery");
	assert.equal(h.apiCalls.gps, 0, "Manual area search must never trigger browser geolocation");
	assert.equal(h.apiCalls.locations.length, 1);
	assert.equal(h.apiCalls.locations[0].query, "phở bò");
	assert.equal(h.apiCalls.locations[0].area, "Hải Châu, Đà Nẵng");
	assert.equal(h.apiCalls.locations[0].consent, false);
	assert.equal(h.apiCalls.locations[0].latitude, null);

	const html = h.uloc.renderWorkspace("discovery");
	assert.match(html, /Phở Bò Gia Truyền Hải Châu/);
	assert.match(html, /Khớp tên địa điểm/);
	assert.match(html, /Quán ăn cùng danh mục/);
	assert.match(html, /Chỉ đường ↗/);
	assert.doesNotMatch(html, /origin=16\./, "Directions link must never leak user origin coordinates");
});

test("Phase A: Two-way card and Leaflet marker synchronization updates active card, popup, and mobile pane", async () => {
	const h = createPhaseAbHarness();
	h.inputValues["uloc-area-discovery"] = "Quận 1, TP.HCM";
	await h.uloc.executeSearch("discovery");
	h.uloc.syncMount();

	assert.equal(h.markersCreated.length, 2);
	const card1 = { scrolled: false, classes: new Set(), classList: { toggle(c, on) { on ? card1.classes.add(c) : card1.classes.delete(c); } }, dataset: { ulocCard: "discovery", placeId: "osm:N:101" }, querySelector() { return null; }, scrollIntoView() { card1.scrolled = true; } };
	const card2 = { scrolled: false, classes: new Set(), classList: { toggle(c, on) { on ? card2.classes.add(c) : card2.classes.delete(c); } }, dataset: { ulocCard: "discovery", placeId: "osm:N:102" }, querySelector() { return null; }, scrollIntoView() { card2.scrolled = true; } };
	h.domCards.set("osm:N:101", card1);
	h.domCards.set("osm:N:102", card2);

	// Card action -> focuses marker 2
	await h.uloc.handleAction("uloc-focus-place", { dataset: { scope: "discovery", placeId: "osm:N:102" } }, {});
	assert.equal(h.markersCreated[1].popupOpen, true);
	assert.equal(h.markersCreated[1].iconEl.classList.contains("nearby-marker-selected"), true);

	// Marker 1 click -> highlights and scrolls card 1
	h.markersCreated[0].handlers.click();
	assert.equal(card1.scrolled, true);
	assert.equal(card1.classes.has("is-selected"), true);
	assert.equal(card2.classes.has("is-selected"), false);
});

test("Phase A: Location privacy consent and clear temporary location remove browser coordinates immediately", async () => {
	const h = createPhaseAbHarness();
	await h.uloc.handleAction("uloc-locate", { dataset: { scope: "discovery" } }, { isTrusted: true });
	assert.equal(h.apiCalls.gps, 1);
	assert.equal(h.uloc.getScope("discovery").consent, true);

	await h.uloc.handleAction("uloc-clear-loc", { dataset: { scope: "discovery" } }, {});
	assert.equal(h.apiCalls.gpsCleared, 1);
	assert.equal(h.uloc.getScope("discovery").consent, false);
});

test("Phase B: Personalized Eat Out renders calorie/macro guidance without location permission and transitions Dish-to-Place", async () => {
	const h = createPhaseAbHarness();
	h.state.view = "eat-out";

	await h.eatOut.loadRecommendations();
	assert.equal(h.apiCalls.gps, 0, "Eat Out dish recommendation must never require geolocation");
	assert.equal(h.apiCalls.eatOut.length, 1);

	const html = h.eatOut.renderView();
	assert.match(html, /1\.800 kcal/);
	assert.match(html, /980 kcal/);
	assert.match(html, /820 kcal/);
	assert.match(html, /Phở bò tái nạm/);
	assert.match(html, /Tô vừa \(~480 g\)/);
	assert.match(html, /542 kcal/);
	assert.match(html, /35\.000–55\.000 đ/);
	assert.match(html, /Đã xác minh/);

	// Step 2: Click "Tìm quán phù hợp" -> sets dishContext on UnifiedLocation('eat-out') without opening external tab
	await h.eatOut.handleAction("eo-find-places", {
		dataset: {
			foodId: "18",
			variantId: "141",
			dishName: "Phở bò",
			variantName: "Phở bò tái nạm",
			portionKey: "MEDIUM",
			portionLabel: "Tô vừa (~480 g)",
			searchKw: "phở bò",
			catHint: "NOODLE_SHOP",
			kcalText: "542 kcal",
			priceText: "35.000–55.000 đ"
		}
	});

	const afterHtml = h.eatOut.renderView();
	assert.match(afterHtml, /BƯỚC 2 · TÌM QUÁN ĂN TRỰC TIẾP TRONG FOODAI/);
	assert.match(afterHtml, /Phở bò tái nạm/);
	assert.equal(h.uloc.getScope("eat-out").category, "NOODLE_SHOP");

	// Dynamic cache invalidation on diary/goal/Admin mutation
	h.eatOut.invalidate();
	assert.equal(h.apiCalls.eatOut.length, 1);
	h.eatOut.renderView(); // triggers reload when invalidated
	await new Promise((r) => setImmediate(r));
	assert.equal(h.apiCalls.eatOut.length, 2);
});
