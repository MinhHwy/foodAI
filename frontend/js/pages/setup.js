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
		ageGroup: p.ageGroup && p.ageGroup !== "UNSPECIFIED" ? p.ageGroup : "ADULT",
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

function setupView(step) {
	const active = step === "setup-health" ? 1 : step === "setup-goal" ? 2 : 3;
	const title = active === 1 ? "Hồ sơ sức khỏe" : active === 2 ? "Mục tiêu cá nhân" : "Mục tiêu calo mỗi ngày";
	const description = active === 1
		? "Thông tin sinh trắc học giúp tính toán nhu cầu năng lượng chính xác."
		: active === 2
			? "Chọn mục tiêu để FoodAI đề xuất mức calo và lộ trình dinh dưỡng phù hợp."
			: "Lộ trình năng lượng tính theo công thức Mifflin-St Jeor dựa trên hồ sơ của bạn.";
	const progress = `<div class="surface wizard-progress">${["Hồ sơ sức khỏe", "Mục tiêu cá nhân", "Calo mỗi ngày"].map((label, index) => `<div class="wizard-step ${index + 1 <= active ? (index + 1 === active ? "is-active" : "is-done") : ""}"><b>${index + 1 < active ? icon("check", 13) : index + 1}</b><span><strong>BƯỚC ${index + 1}</strong>${label}</span></div>${index < 2 ? `<div class="wizard-line"></div>` : ""}`).join("")}</div>`;
	const display = profileDisplay();
	const p = state.me?.profile || {};
	let body;
	if (active === 1) {
		body = `<span class="eyebrow">${icon("sparkles", 12)} HỒ SƠ SINH TRẮC HỌC</span>
		<div class="section-title"><div><h2>${title}</h2><p>${description}</p></div></div>
		<div class="form-grid">
			<div class="field"><label>Chiều cao (cm)</label><input type="number" placeholder="Nhập chiều cao" value="${esc(p.heightCm ?? "")}"></div>
			<div class="field"><label>Cân nặng (kg)</label><input type="number" placeholder="Nhập cân nặng" value="${esc(p.currentWeightKg ?? "")}"></div>
			<div class="field"><label>Độ tuổi</label><input type="number" placeholder="Nhập tuổi" value="${esc(p.ageYears ?? "")}"></div>
			<div class="field"><label>Giới tính sinh học</label><select><option value="MALE" ${p.biologicalSex === "MALE" ? "selected" : ""}>Nam</option><option value="FEMALE" ${p.biologicalSex === "FEMALE" ? "selected" : ""}>Nữ</option></select></div>
			<div class="field field-full"><label>Mức độ vận động hàng tuần</label><select><option value="LIGHT" ${p.activityLevel === "LIGHT" ? "selected" : ""}>Vận động nhẹ · 1-3 ngày / tuần</option><option value="SEDENTARY" ${p.activityLevel === "SEDENTARY" ? "selected" : ""}>Ít vận động</option><option value="MODERATE" ${p.activityLevel === "MODERATE" ? "selected" : ""}>Vận động vừa</option><option value="ACTIVE" ${p.activityLevel === "ACTIVE" ? "selected" : ""}>Vận động nhiều</option></select></div>
			<div class="field field-full"><label>Ghi chú chế độ ăn (tùy chọn)</label><input placeholder="Ví dụ: Ít cay, ưu tiên món hấp" value="${esc(state.me?.settings?.dietaryNotes ?? "")}"></div>
		</div>`;
	} else if (active === 2) {
		const isMinor = display.isMinor;
		const choices = [
			{ idx: 0, title: "Giảm cân", tag: "Thâm hụt calo nhẹ", desc: "Tạo thâm hụt calo nhẹ, duy trì năng lượng ổn định.", disabled: isMinor },
			{ idx: 1, title: "Duy trì cân nặng", tag: "Cân bằng TDEE", desc: "Cân bằng năng lượng và chất lượng dinh dưỡng.", disabled: false },
			{ idx: 2, title: "Tăng cân & Cơ", tag: "Thặng dư calo", desc: "Tăng năng lượng kết hợp hàm lượng đạm hợp lý.", disabled: false }
		];
		const selectedIdx = isMinor && (state.setupGoal == null || state.setupGoal === 0) ? 1 : (state.setupGoal ?? 1);
		body = `<span class="eyebrow">${icon("target", 12)} BƯỚC 2 / 3</span>
		<div class="section-title"><div><h2>${title}</h2><p>${description}</p></div></div>
		${isMinor ? `<div class="notice notice-warn" style="margin-bottom:12px">${icon("shield-alert", 15)}<span>Tài khoản dưới 18 tuổi không áp dụng mục tiêu giảm cân/hạn chế calo người trưởng thành.</span></div>` : ""}
		<div class="choice-grid">${choices.map((c) => `<button type="button" class="choice-card ${selectedIdx === c.idx ? "is-selected" : ""}" data-action="select-choice" ${c.disabled ? "disabled" : ""}><span class="upload-icon" style="width:34px;height:34px;margin:0">${icon(["trending-down", "scale", "trending-up"][c.idx], 17)}</span><strong>${c.title}</strong><span class="tag">${c.tag}</span><p>${c.desc}</p></button>`).join("")}</div>`;
	} else {
		body = `<span class="eyebrow">${icon("sparkles", 12)} MIFFLIN-ST JEOR</span>
		<div class="recommend-hero">
			<section class="surface calorie-available">
				<div><span class="metric-label">MỨC CALO ĐỀ XUẤT</span><div><strong>${esc(display.daily || "Chưa thiết lập")}</strong>${display.daily ? ` <span class="metric-note">kcal / ngày</span>` : ""}</div><p class="metric-note">${esc(display.dayNote || "Lưu hồ sơ sức khỏe để tính chỉ số.")}</p></div>
				<span class="tag">${esc(display.goalLabel)}</span>
			</section>
			<div>${metric("BMR", esc(display.bmr), "", "Chuyển hóa cơ bản", display.hasGoals ? 75 : 0)}${metric("TDEE", esc(display.tdee), "", "Tiêu hao hằng ngày", display.hasGoals ? 80 : 0)}</div>
		</div>
		<section class="surface surface-pad"><div class="section-title"><h2>${icon("calculator", 15)} Tỷ lệ Macro mục tiêu</h2></div><div class="profile-stat-grid"><div class="profile-stat"><span>Protein</span><strong>${esc(display.protein)}</strong></div><div class="profile-stat"><span>Carbs</span><strong>${esc(display.carbs)}</strong></div><div class="profile-stat"><span>Chất béo</span><strong>${esc(display.fat)}</strong></div><div class="profile-stat"><span>Tỷ lệ</span><strong>30 / 45 / 25</strong></div></div></section>`;
	}
	return `${pageHeading(title, description)}${progress}<section class="surface wizard-panel">${body}<div class="wizard-actions">${active > 1 ? button("Quay lại", active === 2 ? "setup-health" : "setup-goal", "quiet", "arrow-left") : `<span></span>`}${button(active === 3 ? "Lưu & Hoàn tất" : "Lưu & Tiếp tục", active === 1 ? "setup-goal" : active === 2 ? "setup-calories" : "dashboard", "primary", active === 3 ? "check" : "arrow-right")}</div></section>`;
}
