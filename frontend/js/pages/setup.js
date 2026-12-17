const ONBOARDING_PREF_OPTIONS = [
	{ key: "vietnamese_home", label: "Cơm nhà Việt" },
	{ key: "high_protein", label: "Giàu đạm" },
	{ key: "low_carb", label: "Ít tinh bột" },
	{ key: "vegetarian", label: "Ưu tiên rau / chay" },
	{ key: "quick_meal", label: "Nấu nhanh gọn" },
	{ key: "budget_friendly", label: "Tiết kiệm chi phí" }
];

const ONBOARDING_ALLERGY_OPTIONS = [
	{ key: "seafood", label: "Hải sản" },
	{ key: "shellfish", label: "Tôm / Cua / Sò" },
	{ key: "peanut", label: "Đậu phộng" },
	{ key: "dairy", label: "Sữa / Phô mai" },
	{ key: "egg", label: "Trứng" },
	{ key: "soy", label: "Đậu nành" },
	{ key: "wheat_gluten", label: "Lúa mì / Gluten" },
	{ key: "sesame", label: "Mè / Vừng" }
];

function ensureOnboardingDraft() {
	if (state.onboardingDraft) return state.onboardingDraft;
	const p = state.me?.profile || {};
	const s = state.me?.settings || {};
	state.onboardingDraft = {
		fullName: state.user?.fullName || "",
		ageGroup: p.ageGroup || "UNSPECIFIED",
		ageYears: p.ageYears ?? "",
		allergyDeclarationStatus: p.allergyDeclarationStatus || "UNDECLARED",
		allergies: Array.isArray(p.allergies) ? p.allergies.map((a) => ({ ...a })) : [],
		preferences: Array.isArray(p.preferences) ? p.preferences.map((x) => ({ ...x })) : [],
		dietaryNotes: s.dietaryNotes || ""
	};
	return state.onboardingDraft;
}

function onboardingView() {
	const d = ensureOnboardingDraft();
	const isMinor = d.ageGroup === "CHILD" || d.ageGroup === "TEEN" || (d.ageYears !== "" && Number(d.ageYears) < 18);
	const prefKeys = new Set(d.preferences.map((x) => x.key));
	const allergyKeys = new Set(d.allergies.map((x) => x.key));

	return `<div class="onboarding-standalone">
		<header class="onboarding-topbar">
			<div class="onboarding-brand">
				<span class="brand-mark">${icon("leaf", 19)}</span>
				<span class="brand-copy"><strong>FoodAI</strong><span>ẨM THỰC &amp; SỨC KHỎE</span></span>
			</div>
			<button type="button" class="quiet-button" data-action="ob-skip">Bỏ qua lúc này</button>
		</header>
		<div class="onboarding-wrap card-enter">
		<section class="surface onboarding-card">
			<div class="onboarding-head">
				<span class="eyebrow">${icon("sparkles", 13)} THIẾT LẬP NHANH LẦN ĐẦU</span>
				<h1>Chào mừng bạn đến với FoodAI</h1>
				<p>Cá nhân hóa trải nghiệm ăn uống của bạn trong 30 giây. Bạn có thể bỏ qua và cập nhật lại bất kỳ lúc nào trong Hồ sơ.</p>
			</div>

			<div class="onboarding-section">
				<h2>${icon("user-round", 16)} Thông tin cơ bản</h2>
				<div class="form-grid">
					<div class="field">
						<label for="ob-name">Tên hiển thị</label>
						<input id="ob-name" type="text" placeholder="Ví dụ: Minh Anh" value="${esc(d.fullName)}">
					</div>
					<div class="field">
						<label for="ob-age-group">Nhóm tuổi</label>
						<select id="ob-age-group">
							<option value="ADULT" ${d.ageGroup === "ADULT" ? "selected" : ""}>Người trưởng thành (18–59 tuổi)</option>
							<option value="SENIOR" ${d.ageGroup === "SENIOR" ? "selected" : ""}>Người cao tuổi (60+ tuổi)</option>
							<option value="TEEN" ${d.ageGroup === "TEEN" ? "selected" : ""}>Thiếu niên (13–17 tuổi)</option>
							<option value="CHILD" ${d.ageGroup === "CHILD" ? "selected" : ""}>Trẻ em (&lt; 13 tuổi)</option>
							<option value="UNSPECIFIED" ${d.ageGroup === "UNSPECIFIED" ? "selected" : ""}>Không muốn tiết lộ</option>
						</select>
					</div>
				</div>
				${isMinor ? `<div class="notice notice-info" style="margin-top:10px">${icon("shield-check", 15)}<span>Với người dùng dưới 18 tuổi, FoodAI tự động tắt các mục tiêu giảm cân hoặc hạn chế calo dành cho người trưởng thành.</span></div>` : ""}
			</div>

			<div class="onboarding-section">
				<h2>${icon("heart", 16)} Sở thích ăn uống</h2>
				<p class="metric-note" style="margin:0 0 10px">Chọn những phong cách bữa ăn bạn yêu thích (tùy chọn).</p>
				<div class="chip-group">
					${ONBOARDING_PREF_OPTIONS.map((opt) => `<button type="button" class="chip ${prefKeys.has(opt.key) ? "is-selected" : ""}" data-action="ob-toggle-pref" data-key="${esc(opt.key)}" data-label="${esc(opt.label)}">${prefKeys.has(opt.key) ? icon("check", 14) : ""}<span>${esc(opt.label)}</span></button>`).join("")}
				</div>
			</div>

			<div class="onboarding-section">
				<h2>${icon("alert-triangle", 16)} Dị ứng thực phẩm</h2>
				<p class="metric-note" style="margin:0 0 10px">Phân biệt rõ trạng thái chưa khai báo và xác nhận không có dị ứng để FoodAI cảnh báo chính xác.</p>
				<div class="chip-group" style="margin-bottom:10px">
					<button type="button" class="chip ${d.allergyDeclarationStatus === "UNDECLARED" ? "is-selected" : ""}" data-action="ob-allergy-status" data-status="UNDECLARED">Chưa khai báo ngay</button>
					<button type="button" class="chip ${d.allergyDeclarationStatus === "NONE_DECLARED" ? "is-selected" : ""}" data-action="ob-allergy-status" data-status="NONE_DECLARED">Xác nhận không có dị ứng</button>
					<button type="button" class="chip ${d.allergyDeclarationStatus === "HAS_ALLERGIES" ? "is-selected" : ""}" data-action="ob-allergy-status" data-status="HAS_ALLERGIES">Có dị ứng thực phẩm</button>
				</div>
				${d.allergyDeclarationStatus === "HAS_ALLERGIES" || d.allergies.length > 0 ? `<div class="chip-group">
					${ONBOARDING_ALLERGY_OPTIONS.map((opt) => `<button type="button" class="chip is-danger ${allergyKeys.has(opt.key) ? "is-selected" : ""}" data-action="ob-toggle-allergy" data-key="${esc(opt.key)}" data-label="${esc(opt.label)}">${allergyKeys.has(opt.key) ? icon("check", 14) : ""}<span>${esc(opt.label)}</span></button>`).join("")}
				</div>` : ""}
			</div>

			<div class="onboarding-section">
				<div class="field">
					<label for="ob-notes">Ghi chú ăn uống khác (tùy chọn)</label>
					<textarea id="ob-notes" rows="2" placeholder="Ví dụ: Ít cay, không ăn nội tạng, ưu tiên món nước buổi sáng...">${esc(d.dietaryNotes)}</textarea>
				</div>
			</div>

			<div class="onboarding-actions">
				<button type="button" class="quiet-button" data-action="ob-skip">Bỏ qua lúc này</button>
				<button type="button" class="primary-button" data-action="ob-complete">${icon("check", 16)}<span>Hoàn thành &amp; Bắt đầu</span></button>
			</div>
		</section>
		</div>
	</div>`;
}

const SETUP_GOAL_ORDER = ["LOSE", "MAINTAIN", "GAIN"];

const SETUP_ACTIVITY_OPTIONS = [
	{ value: "SEDENTARY", label: "Ít vận động · Làm việc văn phòng, ít tập thể dục (×1,2)" },
	{ value: "LIGHT", label: "Vận động nhẹ · Tập nhẹ 1–3 ngày / tuần (×1,375)" },
	{ value: "MODERATE", label: "Vận động vừa · Tập vừa 3–5 ngày / tuần (×1,55)" },
	{ value: "ACTIVE", label: "Vận động nhiều · Tập nặng 6–7 ngày / tuần (×1,725)" },
	{ value: "VERY_ACTIVE", label: "Vận động rất nhiều · Lao động thể lực nặng / vận động viên (×1,9)" }
];

function validateSetupHealthInput(draft) {
	const errors = [];
	const heightRaw = String(draft?.heightCm ?? "").trim();
	const weightRaw = String(draft?.weightKg ?? "").trim();
	const ageRaw = String(draft?.ageYears ?? "").trim();
	const sex = String(draft?.biologicalSex ?? "").trim().toUpperCase();
	const activity = String(draft?.activityLevel ?? "").trim().toUpperCase();

	const heightCm = heightRaw === "" ? NaN : Number(heightRaw);
	const weightKg = weightRaw === "" ? NaN : Number(weightRaw);
	const ageYears = ageRaw === "" ? NaN : Number(ageRaw);

	if (heightRaw === "" || !Number.isFinite(heightCm)) {
		errors.push("Vui lòng nhập chiều cao hợp lệ (cm).");
	} else if (heightCm < 30 || heightCm > 300) {
		errors.push("Chiều cao phải nằm trong khoảng từ 30 đến 300 cm.");
	}

	if (weightRaw === "" || !Number.isFinite(weightKg)) {
		errors.push("Vui lòng nhập cân nặng hợp lệ (kg).");
	} else if (weightKg < 1 || weightKg > 600) {
		errors.push("Cân nặng phải nằm trong khoảng từ 1 đến 600 kg.");
	}

	if (ageRaw === "" || !Number.isFinite(ageYears) || !Number.isInteger(ageYears)) {
		errors.push("Vui lòng nhập độ tuổi là số nguyên hợp lệ.");
	} else if (ageYears < 1 || ageYears > 120) {
		errors.push("Độ tuổi phải nằm trong khoảng từ 1 đến 120 tuổi.");
	}

	if (sex !== "MALE" && sex !== "FEMALE") {
		errors.push("Vui lòng chọn giới tính sinh học (Nam hoặc Nữ) để tính BMR theo Mifflin-St Jeor.");
	}

	const validActivities = SETUP_ACTIVITY_OPTIONS.map((o) => o.value);
	if (!validActivities.includes(activity)) {
		errors.push("Vui lòng chọn mức độ vận động hợp lệ.");
	}

	return {
		valid: errors.length === 0,
		errors,
		payload: errors.length === 0 ? {
			heightCm,
			weightKg,
			ageYears,
			biologicalSex: sex,
			activityLevel: activity,
			dietaryNotes: String(draft?.dietaryNotes ?? "").trim() || null
		} : null
	};
}

function resolveSetupGoalIndex() {
	if (typeof state.setupGoal === "number" && state.setupGoal >= 0 && state.setupGoal < SETUP_GOAL_ORDER.length) {
		return state.setupGoal;
	}
	const savedGoal = state.me?.goals?.goalType;
	const savedIdx = savedGoal ? SETUP_GOAL_ORDER.indexOf(savedGoal) : -1;
	if (savedIdx >= 0) return savedIdx;
	return 1; // MAINTAIN by default, matching highlighted card
}

function resolveSetupGoalType() {
	return SETUP_GOAL_ORDER[resolveSetupGoalIndex()] || "MAINTAIN";
}

function setupView(step) {
	const active = step === "setup-health" ? 1 : step === "setup-goal" ? 2 : 3;
	const title = active === 1 ? "Hồ sơ sức khỏe" : active === 2 ? "Mục tiêu cá nhân" : "Mục tiêu calo mỗi ngày";
	const description = active === 1
		? "Thông tin sinh trắc học giúp tính toán nhu cầu năng lượng chính xác."
		: active === 2
			? "Chọn mục tiêu để FoodAI tính toán mức calo và lộ trình dinh dưỡng phù hợp."
			: "Xem trước mức năng lượng tính theo công thức Mifflin-St Jeor từ máy chủ trước khi lưu.";
	const progress = `<div class="surface wizard-progress">${["Hồ sơ sức khỏe", "Mục tiêu cá nhân", "Calo mỗi ngày"].map((label, index) => `<div class="wizard-step ${index + 1 <= active ? (index + 1 === active ? "is-active" : "is-done") : ""}"><b>${index + 1 < active ? icon("check", 13) : index + 1}</b><span><strong>BƯỚC ${index + 1}</strong>${label}</span></div>${index < 2 ? `<div class="wizard-line"></div>` : ""}`).join("")}</div>`;
	const display = profileDisplay();
	const p = state.me?.profile || {};
	const draft = state.setupDraft || {};
	const heightVal = draft.heightCm ?? p.heightCm ?? "";
	const weightVal = draft.weightKg ?? p.currentWeightKg ?? "";
	const ageVal = draft.ageYears ?? p.ageYears ?? "";
	const sexVal = draft.biologicalSex ?? (p.biologicalSex && p.biologicalSex !== "UNSPECIFIED" ? p.biologicalSex : "MALE");
	const activityVal = draft.activityLevel ?? p.activityLevel ?? "LIGHT";
	const notesVal = draft.dietaryNotes ?? state.me?.settings?.dietaryNotes ?? "";
	const targetWeightVal = draft.targetWeightKg ?? state.me?.goals?.targetWeightKg ?? "";
	const busy = Boolean(state.setupSubmitting || state.setupGoalPreviewLoading);

	let body;
	let primaryDisabled = busy;
	let primaryLabel = active === 3 ? (state.setupSubmitting ? "Đang lưu..." : "Lưu & Hoàn tất") : (busy ? "Đang xử lý..." : "Lưu & Tiếp tục");

	if (active === 1) {
		const validationBanner = state.setupValidationError
			? `<div class="notice notice-warn" role="alert" style="margin-bottom:12px">${icon("alert-triangle", 15)}<span>${esc(state.setupValidationError)}</span></div>`
			: "";
		body = `<span class="eyebrow">${icon("sparkles", 12)} HỒ SƠ SINH TRẮC HỌC</span>
		<div class="section-title"><div><h2>${title}</h2><p>${description}</p></div></div>
		${validationBanner}
		<div class="form-grid">
			<div class="field"><label for="setup-height">Chiều cao (cm) *</label><input id="setup-height" name="heightCm" type="number" step="0.1" min="30" max="300" placeholder="Ví dụ: 170" value="${esc(heightVal)}"></div>
			<div class="field"><label for="setup-weight">Cân nặng hiện tại (kg) *</label><input id="setup-weight" name="weightKg" type="number" step="0.1" min="1" max="600" placeholder="Ví dụ: 65" value="${esc(weightVal)}"></div>
			<div class="field"><label for="setup-age">Độ tuổi *</label><input id="setup-age" name="ageYears" type="number" step="1" min="1" max="120" placeholder="Ví dụ: 22" value="${esc(ageVal)}"></div>
			<div class="field"><label for="setup-sex">Giới tính sinh học *</label><select id="setup-sex" name="biologicalSex"><option value="MALE" ${sexVal === "MALE" ? "selected" : ""}>Nam</option><option value="FEMALE" ${sexVal === "FEMALE" ? "selected" : ""}>Nữ</option></select></div>
			<div class="field field-full"><label for="setup-activity">Mức độ vận động hàng tuần *</label><select id="setup-activity" name="activityLevel">${SETUP_ACTIVITY_OPTIONS.map((opt) => `<option value="${opt.value}" ${activityVal === opt.value ? "selected" : ""}>${esc(opt.label)}</option>`).join("")}</select></div>
			<div class="field field-full"><label for="setup-notes">Ghi chú chế độ ăn (tùy chọn)</label><input id="setup-notes" name="dietaryNotes" placeholder="Ví dụ: Ít cay, ưu tiên món hấp" value="${esc(notesVal)}"></div>
		</div>`;
	} else if (active === 2) {
		const isMinor = display.isMinor;
		const choices = [
			{ idx: 0, code: "LOSE", title: "Giảm cân", tag: "Thâm hụt 500 kcal/ngày", desc: "Thâm hụt nhẹ 500 kcal/ngày so với TDEE (ngưỡng an toàn tối thiểu 1.200 kcal/ngày).", disabled: isMinor },
			{ idx: 1, code: "MAINTAIN", title: "Duy trì cân nặng", tag: "Cân bằng TDEE", desc: "Giữ năng lượng bằng TDEE để ổn định cân nặng và chất lượng dinh dưỡng.", disabled: isMinor },
			{ idx: 2, code: "GAIN", title: "Tăng cân & Cơ", tag: "Thặng dư +300 kcal/ngày", desc: "Tăng nhẹ +300 kcal/ngày kết hợp tỷ lệ đạm hợp lý.", disabled: isMinor }
		];
		const selectedIdx = resolveSetupGoalIndex();
		if (isMinor) primaryDisabled = true;
		body = `<span class="eyebrow">${icon("target", 12)} BƯỚC 2 / 3</span>
		<div class="section-title"><div><h2>${title}</h2><p>${description}</p></div></div>
		${isMinor ? `<div class="notice notice-warn" role="alert" style="margin-bottom:12px">${icon("shield-alert", 15)}<span>Tài khoản dưới 18 tuổi không áp dụng công thức Mifflin-St Jeor của người trưởng thành để tạo mục tiêu calo/macro. Bạn vẫn có thể sử dụng quét món ăn và nhật ký dinh dưỡng bình thường.</span></div>` : ""}
		<div class="choice-grid">${choices.map((c) => `<button type="button" class="choice-card ${!isMinor && selectedIdx === c.idx ? "is-selected" : ""}" data-action="select-choice" data-goal-index="${c.idx}" data-goal-type="${c.code}" ${c.disabled ? "disabled" : ""}><span class="upload-icon" style="width:34px;height:34px;margin:0">${icon(["trending-down", "scale", "trending-up"][c.idx], 17)}</span><strong>${c.title}</strong><span class="tag">${c.tag}</span><p>${c.desc}</p></button>`).join("")}</div>
		${!isMinor ? `<div class="form-grid" style="margin-top:14px"><div class="field field-full"><label for="setup-target-weight">Cân nặng mục tiêu (kg, tùy chọn)</label><input id="setup-target-weight" name="targetWeightKg" type="number" step="0.1" min="1" max="600" placeholder="Ví dụ: 60 (có thể để trống)" value="${esc(targetWeightVal)}"></div></div>` : ""}`;
	} else {
		const preview = state.setupGoalPreview || null;
		const previewErr = state.setupGoalPreviewError || null;
		const loading = Boolean(state.setupGoalPreviewLoading);
		const hasValidPreview = Boolean(preview && preview.dailyCaloriesKcal != null && preview.estimatedBmrKcal != null && preview.estimatedTdeeKcal != null);
		if (!hasValidPreview || loading || display.isMinor) {
			primaryDisabled = true;
		}
		const goalCode = preview?.goalType || resolveSetupGoalType();
		const goalLabel = GOAL_LABELS[goalCode] || goalCode;
		const dayNote = preview?.safetyFloorApplied
			? "Áp dụng ngưỡng an toàn tối thiểu 1.200 kcal/ngày"
			: goalCode === "LOSE"
				? "-500 kcal/ngày so với TDEE"
				: goalCode === "GAIN"
					? "+300 kcal/ngày so với TDEE"
					: "Duy trì theo TDEE";
		const statusBanner = loading
			? `<div class="notice" style="margin-bottom:12px">${icon("loader-2", 15)}<span>Đang tính toán BMR, TDEE và mục tiêu dinh dưỡng từ máy chủ FoodAI...</span></div>`
			: previewErr
				? `<div class="notice notice-warn" role="alert" style="margin-bottom:12px">${icon("alert-triangle", 15)}<span>${esc(previewErr)}</span></div>`
				: !hasValidPreview
					? `<div class="notice notice-warn" role="alert" style="margin-bottom:12px">${icon("alert-triangle", 15)}<span>Chưa có kết quả tính toán BMR/TDEE hợp lệ. Vui lòng kiểm tra lại hồ sơ sức khỏe ở Bước 1 trước khi lưu.</span></div>`
					: preview.safetyFloorApplied
						? `<div class="notice notice-warn" style="margin-bottom:12px">${icon("shield-alert", 15)}<span>Mức thâm hụt 500 kcal sẽ thấp hơn 1.200 kcal/ngày, nên hệ thống tự động áp dụng ngưỡng an toàn tối thiểu 1.200 kcal/ngày.</span></div>`
						: "";
		const fmtGoalVal = (v) => (typeof formatExactNutrition === "function" ? formatExactNutrition(v) : fmtNumber(v));
		const macroExplain = preview?.explanation || "Tỷ lệ macro tham khảo: 30% Đạm (4 kcal/g), 45% Tinh bột (4 kcal/g), 25% Chất béo (9 kcal/g).";
		body = `<span class="eyebrow">${icon("sparkles", 12)} MIFFLIN-ST JEOR · XEM TRƯỚC TRƯỚC KHI LƯU</span>
		${statusBanner}
		<div class="recommend-hero">
			<section class="surface calorie-available">
				<div><span class="metric-label">MỨC CALO ĐỀ XUẤT</span><div><strong>${hasValidPreview ? esc(fmtGoalVal(preview.dailyCaloriesKcal)) : "Chưa tính được"}</strong>${hasValidPreview ? ` <span class="metric-note">kcal / ngày</span>` : ""}</div><p class="metric-note">${hasValidPreview ? esc(dayNote) : "Cần dữ liệu sinh trắc học hợp lệ (từ 18 tuổi trở lên)."}</p></div>
				<span class="tag">${esc(goalLabel)}</span>
			</section>
			<div>${metric("BMR", hasValidPreview ? `${esc(fmtGoalVal(preview.estimatedBmrKcal))} kcal` : "Chưa tính được", "", "Chuyển hóa cơ bản", hasValidPreview ? 75 : 0)}${metric("TDEE", hasValidPreview ? `${esc(fmtGoalVal(preview.estimatedTdeeKcal))} kcal` : "Chưa tính được", "", "Tiêu hao hằng ngày", hasValidPreview ? 80 : 0)}</div>
		</div>
		<section class="surface surface-pad">
			<div class="section-title"><h2>${icon("calculator", 15)} Tỷ lệ Macro mục tiêu</h2><span class="tag">${preview ? `${preview.proteinSharePct} / ${preview.carbsSharePct} / ${preview.fatSharePct}` : "30 / 45 / 25"}</span></div>
			<div class="profile-stat-grid">
				<div class="profile-stat"><span>Protein (Đạm · 30%)</span><strong>${hasValidPreview ? `${esc(fmtGoalVal(preview.proteinTargetG))} g` : "—"}</strong></div>
				<div class="profile-stat"><span>Carbs (Tinh bột · 45%)</span><strong>${hasValidPreview ? `${esc(fmtGoalVal(preview.carbsTargetG))} g` : "—"}</strong></div>
				<div class="profile-stat"><span>Chất béo (Fat · 25%)</span><strong>${hasValidPreview ? `${esc(fmtGoalVal(preview.fatTargetG))} g` : "—"}</strong></div>
				<div class="profile-stat"><span>Phương pháp</span><strong>Mifflin-St Jeor</strong></div>
			</div>
			<p class="metric-note" style="margin:10px 0 0">${esc(macroExplain)}</p>
			${!hasValidPreview && !loading ? `<div style="margin-top:10px"><button type="button" class="secondary-button" data-action="retry-goal-preview">${icon("refresh-cw", 14)}<span>Thử tính lại</span></button></div>` : ""}
		</section>`;
	}

	const primaryAction = active === 1 ? "setup-goal" : active === 2 ? "setup-calories" : "dashboard";
	const primaryBtn = `<button type="button" class="primary-button" data-action="${primaryAction}" ${primaryDisabled ? "disabled" : ""}>${icon(active === 3 ? "check" : "arrow-right", 16)}<span>${esc(primaryLabel)}</span></button>`;
	return `${pageHeading(title, description)}${progress}<section class="surface wizard-panel">${body}<div class="wizard-actions">${active > 1 ? button("Quay lại", active === 2 ? "setup-health" : "setup-goal", "quiet", "arrow-left") : `<span></span>`}${primaryBtn}</div></section>`;
}
