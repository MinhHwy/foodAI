const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const repoRoot = path.resolve(__dirname, "..");
const adminJs = fs.readFileSync(path.join(repoRoot, "js", "pages", "admin.js"), "utf8");
const adminCss = fs.readFileSync(path.join(repoRoot, "css", "pages", "admin.css"), "utf8");
const eventsJs = fs.readFileSync(path.join(repoRoot, "js", "events.js"), "utf8");
const apiJs = fs.readFileSync(path.join(repoRoot, "js", "core", "api.js"), "utf8");

function buildAdminSandbox(initialRole = "ADMIN") {
	const toasts = [];
	const patchCalls = [];
	const getCalls = [];
	const listCalls = [];
	const renderCalls = { count: 0 };

	const sandbox = {
		window: {},
		console,
		Intl,
		Math,
		Number,
		String,
		Array,
		Object,
		Set,
		Map,
		Date,
		JSON,
		Promise,
		state: {
			view: "admin",
			authenticated: true,
			user: initialRole ? { id: 1, email: "admin@example.invalid", fullName: "Quản trị viên", role: initialRole } : null
		},
		esc: (v) => String(v ?? "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c])),
		icon: (name) => `<svg data-icon="${name}"></svg>`,
		pageHeading: (title, desc, actions) => `<header><h1>${title}</h1><p>${desc}</p>${actions || ""}</header>`,
		emptyState: (ic, title, desc) => `<div class="empty">${title}: ${desc}</div>`,
		errorState: (title, desc) => `<div class="error">${title}: ${desc}</div>`,
		skeletonCard: () => `<div class="skeleton"></div>`,
		fmtNumber: (v) => String(Math.round(Number(v))),
		dashboardView: () => `<div data-fallback="user-dashboard">User Dashboard</div>`,
		render: () => { renderCalls.count++; },
		showToast: (msg, tone) => { toasts.push({ msg, tone: tone || "info" }); },
		document: {
			getElementById: () => null
		},
		adminApi: {
			summary: async () => ({
				counts: { users: 6, recognitions: 12, recognitionSuccess: 10, recognitionFailure: 1, recognitionPending: 1, foods: 20, recipes: 30, ingredients: 76 },
				nutritionCoverage: { eligible: 148, total: 178, missing: 30, scope: "HITL_FOOD_VARIANTS" },
				priceCoverage: { eligible: 131, total: 157, missing: 26, region: "DN_PILOT" },
				notices: ["HITL_CATALOG_ACTIVE"]
			}),
			hitlOverview: async () => ({
				usersTotal: 6, usersActive: 6, usersSuspended: 0, adminUsersActive: 1,
				baseFoods: 20, modelClassMappings: 20,
				variantsTotal: 178, variantsAvailable: 148, variantsVerified: 11, variantsEstimated: 137, variantsPending: 30, variantsOther: 20,
				portionsTotal: 444, cookHomeRecipes: 30, ingredientReferencePrices: 76,
				recognitionSessionsTotal: 12, recognitionFeedbackTotal: 3, auditLogsTotal: 40,
				writeCapabilityEnabled: false
			}),
			trends: async () => ({ points: [{ date: "2026-12-15", usersCreated: 1, recognitions: 4, success: 3, failure: 1, pending: 0 }] }),
			systemHealth: async () => ({
				checkedAt: "2026-12-16T05:00:00Z",
				overallStatus: "AVAILABLE",
				writeCapabilityEnabled: false,
				writeCapabilityNote: "DB DEV chưa cài đặt 3 bảng durable mutation.",
				components: [
					{ key: "backend", name: "Spring Boot Backend", status: "AVAILABLE", detail: "OK", metrics: {} },
					{ key: "ai_service", name: "FastAPI YOLOv8 AI Service", status: "AVAILABLE", detail: "HTTP 200", metrics: { numClasses: 20 } }
				]
			}),
			list: async (resource, params) => {
				listCalls.push({ resource, params });
				if (resource === "variants") {
					return {
						items: [{ id: 10, foodNameVi: "Bánh mì", variantKey: "banh_mi_thit", nameVi: "Bánh mì thịt", nutritionStatus: "AVAILABLE", caloriesKcal: 265, proteinG: 12, carbsG: 30, fatG: 10, verificationStatus: "SECONDARY_SOURCE_UNVERIFIED", isOther: false }],
						page: 0, size: 20, totalElements: 178, totalPages: 9
					};
				}
				return { items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
			},
			get: async (resource, id) => {
				getCalls.push({ resource, id });
				return {
					data: { id: Number(id), nameVi: "Bánh mì thịt", nutritionStatus: "AVAILABLE", caloriesKcal: 265, proteinG: 12, carbsG: 30, fatG: 10, nutritionSource: "USDA", isOther: false },
					etag: `"${"a".repeat(64)}"`
				};
			},
			patch: async (resource, id, body, etag) => {
				patchCalls.push({ resource, id, body, etag });
				return { data: { id: Number(id), ...body }, etag: `"${"b".repeat(64)}"` };
			}
		}
	};
	sandbox.window = sandbox;
	vm.createContext(sandbox);
	vm.runInContext(adminJs, sandbox);
	return { sandbox, toasts, patchCalls, getCalls, listCalls, renderCalls };
}

test("admin.js contains zero window.prompt calls and exposes 11 unified HITL tabs", () => {
	assert.equal(/window\.prompt\s*\(/i.test(adminJs), false, "Admin UI must never use window.prompt");
	assert.equal(/\bprompt\s*\(/i.test(adminJs), false, "Admin UI must not call bare prompt()");
	const { sandbox } = buildAdminSandbox("ADMIN");
	const tabIds = Array.from(vm.runInContext("ADMIN_TABS.map(t => t.id)", sandbox));
	assert.deepEqual(tabIds, [
		"dashboard", "users", "foods", "variants", "portions",
		"recipes", "prices", "recognition-feedback", "locations", "audit-logs", "system-health"
	]);
});

test("ordinary USER is blocked from adminView and handleAdminAction", async () => {
	const { sandbox } = buildAdminSandbox("USER");
	const html = sandbox.adminView();
	assert.match(html, /User Dashboard/);
	const handled = await sandbox.handleAdminAction("admin-tab", { dataset: { tab: "users" } });
	assert.equal(handled, false);
});

test("Admin dashboard renders real HITL KPIs, workspace switcher, and honest read-only banner", async () => {
	const { sandbox } = buildAdminSandbox("ADMIN");
	await sandbox.loadAdminSection();
	const html = sandbox.adminView();
	assert.match(html, /QUẢN TRỊ HỆ THỐNG FOODAI/);
	assert.match(html, /Giao diện User/);
	assert.match(html, /178/);
	assert.match(html, /444/);
	assert.match(html, /Đà Nẵng \(giá tham khảo\)/);
	assert.doesNotMatch(html, /DN_PILOT/);
	assert.match(html, /Chế độ Quản trị Chỉ đọc/);
});

test("Admin modal opens detail and edit forms cleanly, blocks save in read-only mode, and saves with ETag when write enabled", async () => {
	const { sandbox, patchCalls } = buildAdminSandbox("ADMIN");
	await sandbox.handleAdminAction("admin-tab", { dataset: { tab: "variants" } });
	assert.equal(sandbox.FoodAIAdminState.tab, "variants");

	await sandbox.handleAdminAction("admin-view-row", { dataset: { rowId: "10" } });
	assert.equal(sandbox.FoodAIAdminState.modal?.mode, "detail");
	const detailHtml = sandbox.adminView();
	assert.match(detailHtml, /role="dialog"/);
	assert.match(detailHtml, /Chi tiết bản ghi #10/);

	await sandbox.handleAdminAction("admin-edit-row", { dataset: { rowId: "10" } });
	assert.equal(sandbox.FoodAIAdminState.modal?.mode, "edit");
	await sandbox.handleAdminAction("admin-save-modal", {});
	assert.equal(patchCalls.length, 0, "Must refuse PATCH while writeCapabilityEnabled is false");

	// Enable write capability and provide mock form values
	sandbox.FoodAIAdminState.writeCapabilityEnabled = true;
	const fields = {
		"#admin-f-nameVi": { value: "Bánh mì thịt nguội" },
		"#admin-f-nutritionStatus": { value: "AVAILABLE" },
		"#admin-f-cal": { value: "270" },
		"#admin-f-pro": { value: "13" },
		"#admin-f-carb": { value: "31" },
		"#admin-f-fat": { value: "10.5" },
		"#admin-f-source": { value: "NIN Vietnam" }
	};
	sandbox.document.getElementById = (id) => id === "admin-edit-form" ? { querySelector: (sel) => fields[sel] || null } : null;

	await sandbox.handleAdminAction("admin-save-modal", {});
	assert.equal(patchCalls.length, 0, "First click opens two-step Vietnamese confirmation before PATCH");
	assert.ok(sandbox.FoodAIAdminState.modal?.confirmingPayload, "Confirmation payload prepared");
	const confirmHtml = sandbox.adminView();
	assert.match(confirmHtml, /Xác nhận áp dụng thay đổi quản trị/);

	await sandbox.handleAdminAction("admin-confirm-save", {});
	assert.equal(patchCalls.length, 1);
	assert.equal(patchCalls[0].resource, "variants");
	assert.equal(patchCalls[0].id, 10);
	assert.equal(patchCalls[0].body.caloriesKcal, 270);
	assert.equal(patchCalls[0].etag, `"${"a".repeat(64)}"`);
});

test("logout clears Admin state completely so zero Admin data leaks across accounts", async () => {
	const { sandbox } = buildAdminSandbox("ADMIN");
	await sandbox.loadAdminSection();
	assert.ok(sandbox.FoodAIAdminState.summary !== null);
	sandbox.FoodAIAdminReset();
	assert.equal(sandbox.FoodAIAdminState.summary, null);
	assert.equal(sandbox.FoodAIAdminState.hitlOverview, null);
	assert.equal(sandbox.FoodAIAdminState.tab, "dashboard");
	assert.equal(sandbox.FoodAIAdminState.modal, null);

	// Verify events.js wires FoodAIAdminReset on logout and redirects ADMIN login cleanly
	assert.match(eventsJs, /window\.FoodAIAdminReset\?\.\(\)/);
	assert.match(eventsJs, /state\.user\?\.role === "ADMIN"/);
	assert.match(apiJs, /\/api\/v1\/admin\/system-health/);
	assert.match(apiJs, /\/api\/v1\/admin\/dashboard\/hitl-overview/);
	assert.match(adminCss, /\.admin-modal-dialog/);
});

test("variants row badge distinguishes dataQuality VERIFIED vs ESTIMATED and toast-region never blocks button clicks", () => {
	const { sandbox } = buildAdminSandbox("ADMIN");
	const verifiedSummary = sandbox.adminRowSummary("variants", {
		id: 1, nameVi: "Phở bò tái", foodNameVi: "Phở bò", variantKey: "pho_bo_tai",
		nutritionStatus: "AVAILABLE", dataQuality: "VERIFIED", verificationStatus: "PRIMARY_SOURCE_VERIFIED",
		caloriesKcal: 67, proteinG: 4.3, carbsG: 11.8, fatG: 0.3
	});
	const estimatedSummary = sandbox.adminRowSummary("variants", {
		id: 2, nameVi: "Bánh mì thịt", foodNameVi: "Bánh mì", variantKey: "banh_mi_thit",
		nutritionStatus: "AVAILABLE", dataQuality: "ESTIMATED", verificationStatus: "PRIMARY_SOURCE_VERIFIED",
		caloriesKcal: 260, proteinG: 12, carbsG: 32, fatG: 9
	});
	assert.equal(verifiedSummary.extra, "Đã xác minh");
	assert.equal(estimatedSummary.extra, "Ước tính");

	const compCss = fs.readFileSync(path.join(repoRoot, "css", "components.css"), "utf8");
	assert.match(compCss, /\.toast-region\s*\{[^}]*pointer-events:\s*none/);
});

test("System Health sanitizes DN_PILOT, displays operational Vietnamese badges, and router catches skipped ViewTransition AbortError", async () => {
	const { sandbox } = buildAdminSandbox("ADMIN");
	sandbox.FoodAIAdminState.tab = "system-health";
	sandbox.FoodAIAdminState.systemHealth = {
		checkedAt: "2026-12-16T14:00:00Z",
		overallStatus: "AVAILABLE",
		writeCapabilityEnabled: true,
		writeCapabilityNote: "Đủ 3 bảng durable mutation.",
		components: [
			{ key: "backend", name: "Spring Boot Backend", status: "AVAILABLE", detail: "API lõi đang chạy", metrics: {} },
			{ key: "geoapify", name: "Geoapify Nearby Places", status: "NOT_CONFIGURED", detail: "Đang dùng Local Catalog DN_PILOT + OSM fallback.", metrics: {} }
		]
	};
	const healthHtml = sandbox.adminView();
	assert.doesNotMatch(healthHtml, /DN_PILOT/);
	assert.match(healthHtml, /Đà Nẵng \(giá tham khảo\)/);
	assert.match(healthHtml, /Tổng thể: Hoạt động tốt/);
	assert.match(healthHtml, /Chưa cấu hình/);

	const routerJs = fs.readFileSync(path.join(repoRoot, "js", "router.js"), "utf8");
	assert.match(routerJs, /vt\?\.ready\?\.catch/);
	assert.match(routerJs, /vt\?\.finished\?\.catch/);
});

test("Dedicated Admin Workspace shell isolates Admin completely from User sidebar, scan CTA, location pin, streak, personal health goal, mobile nav, and chatbot", () => {
	const { sandbox } = buildAdminSandbox("ADMIN");
	sandbox.initials = (name) => String(name || "FA").slice(0, 2).toUpperCase();
	const shellJs = fs.readFileSync(path.join(repoRoot, "js", "shared", "workspace-shell.js"), "utf8");
	vm.runInContext(shellJs, sandbox);
	const html = sandbox.adminShell(sandbox.adminView());
	assert.match(html, /admin-workspace-shell/);
	assert.match(html, /Quản trị viên hệ thống \(ADMIN\)/);
	assert.doesNotMatch(html, /Quét món ngay/);
	assert.doesNotMatch(html, /data-action="recognition-upload"/);
	assert.doesNotMatch(html, /data-action="open-camera"/);
	assert.doesNotMatch(html, /data-action="nearby"/);
	assert.doesNotMatch(html, /data-action="diary"/);
	assert.doesNotMatch(html, /Chưa đặt mục tiêu/);
	assert.doesNotMatch(html, /class="mobile-nav"/);
	assert.doesNotMatch(html, /class="streak"/);

	const chatCss = fs.readFileSync(path.join(repoRoot, "css", "chatbox.css"), "utf8");
	assert.match(chatCss, /body\.is-admin-workspace\s+\.chatbox-toggle/);

	const adminCss = fs.readFileSync(path.join(repoRoot, "css", "pages", "admin.css"), "utf8");
	assert.match(adminCss, /@media\s*\(max-width:\s*760px\)[\s\S]*\.admin-workspace-shell\s+\.admin-sidebar\s*\{\s*display:\s*block/);
	assert.match(adminCss, /\.admin-workspace-shell\s+\.admin-topbar-actions\s+\.secondary-button\s*\{\s*display:\s*inline-flex/);
});
