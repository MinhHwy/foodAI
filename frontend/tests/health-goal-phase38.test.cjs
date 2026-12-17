const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

function loadSetupContext(initialState = {}) {
	const setupSrc = fs.readFileSync(
		path.resolve(__dirname, "../js/pages/setup.js"),
		"utf8"
	);
	const state = {
		me: null,
		setupDraft: null,
		setupGoal: null,
		setupGoalPreview: null,
		setupGoalPreviewError: null,
		setupGoalPreviewLoading: false,
		setupValidationError: null,
		setupSubmitting: false,
		...initialState
	};
	const ctx = {
		state,
		GOAL_LABELS: { LOSE: "Giảm cân", MAINTAIN: "Duy trì cân nặng", GAIN: "Tăng cân & Cơ" },
		esc: (v) => String(v ?? ""),
		icon: () => "",
		fmtNumber: (v) => Number(v).toLocaleString("en-US", { maximumFractionDigits: 2 }),
		pageHeading: (t) => `<h1>${t}</h1>`,
		button: (label, action) => `<button data-action="${action}">${label}</button>`,
		metric: (label, value) => `<div class="metric">${label}:${value}</div>`,
		profileDisplay: () => ({
			isMinor: Boolean(state.me?.profile?.ageYears != null && state.me.profile.ageYears < 18),
			hasGoals: Boolean(state.me?.goals)
		})
	};
	vm.createContext(ctx);
	vm.runInContext(setupSrc, ctx);
	return ctx;
}

test("validateSetupHealthInput rejects empty, out-of-range, and invalid sex with Vietnamese messages", () => {
	const ctx = loadSetupContext();
	const empty = ctx.validateSetupHealthInput({ heightCm: "", weightKg: "", ageYears: "", biologicalSex: "UNSPECIFIED", activityLevel: "LIGHT" });
	assert.equal(empty.valid, false);
	assert.ok(empty.errors[0].includes("chiều cao"));

	const badHeight = ctx.validateSetupHealthInput({ heightCm: 10, weightKg: 60, ageYears: 25, biologicalSex: "MALE", activityLevel: "LIGHT" });
	assert.equal(badHeight.valid, false);
	assert.ok(badHeight.errors[0].includes("30 đến 300"));

	const badAge = ctx.validateSetupHealthInput({ heightCm: 170, weightKg: 65, ageYears: 25.5, biologicalSex: "MALE", activityLevel: "LIGHT" });
	assert.equal(badAge.valid, false);
	assert.ok(badAge.errors[0].includes("số nguyên"));

	const ok = ctx.validateSetupHealthInput({ heightCm: "170", weightKg: "65", ageYears: "25", biologicalSex: "MALE", activityLevel: "VERY_ACTIVE", dietaryNotes: "Ít cay" });
	assert.equal(ok.valid, true);
	assert.equal(ok.payload.activityLevel, "VERY_ACTIVE");
	assert.equal(ok.payload.dietaryNotes, "Ít cay");
});

test("resolveSetupGoalType defaults to MAINTAIN consistently with Step 2 highlight", () => {
	const ctx = loadSetupContext();
	assert.equal(ctx.resolveSetupGoalIndex(), 1);
	assert.equal(ctx.resolveSetupGoalType(), "MAINTAIN");

	ctx.state.me = { goals: { goalType: "GAIN" } };
	assert.equal(ctx.resolveSetupGoalIndex(), 2);
	assert.equal(ctx.resolveSetupGoalType(), "GAIN");
});

test("Step 3 disables Save button when preview is missing and enables it when preview is valid", () => {
	const ctx = loadSetupContext();
	const htmlMissing = ctx.setupView("setup-calories");
	assert.ok(htmlMissing.includes("Chưa tính được"));
	assert.ok(htmlMissing.includes('data-action="dashboard" disabled'));

	ctx.state.setupGoalPreview = {
		goalType: "LOSE",
		dailyCaloriesKcal: 1968.38,
		estimatedBmrKcal: 1592.5,
		estimatedTdeeKcal: 2468.38,
		proteinTargetG: 147.63,
		carbsTargetG: 221.44,
		fatTargetG: 54.68,
		proteinSharePct: 30,
		carbsSharePct: 45,
		fatSharePct: 25,
		safetyFloorApplied: false,
		explanation: "Tính theo Mifflin-St Jeor"
	};
	const htmlValid = ctx.setupView("setup-calories");
	assert.ok(htmlValid.includes("1,968.38"));
	assert.ok(htmlValid.includes("1,592.5"));
	assert.ok(htmlValid.includes("147.63 g"));
	assert.ok(!htmlValid.includes('data-action="dashboard" disabled'));
});

test("Step 2 disables adult goal progression for minor under 18", () => {
	const ctx = loadSetupContext({ me: { profile: { ageYears: 15 } } });
	const htmlMinor = ctx.setupView("setup-goal");
	assert.ok(htmlMinor.includes("dưới 18 tuổi"));
	assert.ok(htmlMinor.includes('data-action="setup-calories" disabled'));
});
