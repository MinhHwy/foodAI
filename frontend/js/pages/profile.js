function allergyStatusLabel(status) {
	if (status === "NONE_DECLARED") return "Đã xác nhận không có dị ứng";
	if (status === "HAS_ALLERGIES") return "Có dị ứng thực phẩm";
	return "Chưa khai báo dị ứng";
}

function profileView(settings) {
	const display = profileDisplay();
	if (settings) {
		const energy = state.me?.settings?.energyUnit || "KCAL";
		const weightUnit = state.me?.settings?.weightUnit || "KG";
		const reminders = state.me?.settings?.dailyRemindersEnabled ?? true;
		return `${pageHeading("Cài đặt tài khoản", "Quản lý đơn vị đo lường và thông báo nhắc nhở hằng ngày.")}
		<div class="profile-columns">
			<section class="surface surface-pad">
				<div class="section-title"><h2>Tùy chọn cá nhân</h2></div><p class="metric-note">Hiện hiển thị theo kcal và kg. Tùy chọn đơn vị cũ được bảo toàn, không tự chuyển đổi dữ liệu.</p>
				<div class="form-grid">
					<div class="field"><label>Đơn vị năng lượng</label><select data-setting="energyUnit"><option value="KCAL" ${energy === "KCAL" ? "selected" : ""}>Kcal</option></select></div>
					<div class="field"><label>Đơn vị cân nặng</label><select data-setting="weightUnit"><option value="KG" ${weightUnit === "KG" ? "selected" : ""}>Kilogram (kg)</option></select></div>
					<div class="field field-full"><label>Thông báo dinh dưỡng</label><select data-setting="dailyRemindersEnabled"><option value="on" ${reminders ? "selected" : ""}>Bật nhắc nhở hằng ngày</option><option value="off" ${!reminders ? "selected" : ""}>Tắt nhắc nhở</option></select></div>
				</div>
			</section>
			<section class="surface surface-pad">
				<div class="section-title"><h2>${icon("sliders-horizontal", 16)} Thiết lập nhanh &amp; Sở thích</h2></div>
				<p class="metric-note" style="margin:0 0 12px">Cập nhật lại sở thích ăn uống, dị ứng hoặc thông tin onboarding bất kỳ lúc nào.</p>
				${button("Chỉnh sửa sở thích & dị ứng", "onboarding", "secondary", "sparkles")}
			</section>
		</div>`;
	}

	const streakText = typeof state.streakDays === "number" ? `${state.streakDays} ngày` : "Đang tải...";
	const prefHtml = display.preferences.length
		? `<div class="chip-group">${display.preferences.map((p) => `<span class="tag">${icon("heart", 12)} ${esc(p.label)}</span>`).join("")}</div>`
		: `<p class="metric-note">Chưa chọn sở thích ăn uống.</p>`;
	const allergyHtml = display.allergies.length
		? `<div class="chip-group">${display.allergies.map((a) => `<span class="tag tag-danger">${icon("alert-triangle", 12)} ${esc(a.label)}</span>`).join("")}</div>`
		: `<p class="metric-note">${esc(allergyStatusLabel(display.allergyDeclarationStatus))}</p>`;

	return `${pageHeading("Hồ sơ cá nhân", "Trung tâm thông tin sức khỏe, sở thích ăn uống và mục tiêu dinh dưỡng từ dữ liệu thật.", `<button type="button" class="secondary-button" data-action="settings">${icon("settings-2", 14)}<span>Cài đặt</span></button>`)}
	<section class="surface profile-hub-banner card-enter">
		<div class="profile-3d-hub" aria-label="Ảnh đại diện nhân vật trung tính">
			<img src="images/avatar-3d-neutral.svg" alt="Nhân vật đại diện trung tính FoodAI" class="profile-3d-img" loading="lazy">
			<span class="profile-avatar-badge">${esc(initials(display.name))}</span>
		</div>
		<div class="profile-main">
			<strong>${esc(display.name)}</strong>
			<div class="profile-badges">
				<span class="tag">${icon("target", 12)} ${esc(display.goalLabel)}</span>
				<span class="tag">${icon("flame", 12)} Chuỗi hoạt động: <b>${esc(streakText)}</b></span>
			</div>
			<p>${esc(display.email || "Chưa có email")} · Nhóm tuổi: ${esc(display.ageGroup)}</p>
			<small>Tham gia từ ${esc(display.joined)} · Cập nhật: ${esc(display.updated)}</small>
		</div>
		<div class="profile-hub-actions">
			${button("Cập nhật sở thích / dị ứng", "onboarding", "secondary", "sparkles")}
		</div>
	</section>

	<div class="profile-columns">
		<section class="surface surface-pad card-enter">
			<div class="section-title">
				<div><h2>${icon("accessibility", 16)} Chỉ số cá nhân</h2><p>Dữ liệu thật từ hồ sơ sức khỏe</p></div>
				<button type="button" class="text-button" data-action="setup-health">${icon("pencil", 13)} Chỉnh sửa</button>
			</div>
			<div class="profile-stat-grid">
				<div class="profile-stat"><span>Chiều cao</span><strong>${esc(display.heightCm)}</strong></div>
				<div class="profile-stat"><span>Cân nặng</span><strong>${esc(display.weightKg)}</strong></div>
				<div class="profile-stat"><span>Độ tuổi</span><strong>${esc(display.ageYears)}</strong></div>
				<div class="profile-stat"><span>Giới tính</span><strong>${esc(display.sex)}</strong></div>
			</div>
			<div class="profile-stat" style="margin-top:9px"><span>Mức độ vận động</span><strong>${esc(display.activity)}</strong></div>
		</section>

		<section class="surface surface-pad card-enter">
			<div class="section-title">
				<div><h2>${icon("target", 16)} Mục tiêu dinh dưỡng &amp; Calo</h2><p>Mifflin-St Jeor</p></div>
				<span class="tag">${display.hasGoals ? "Đang hoạt động" : "Chưa thiết lập"}</span>
			</div>
			<div class="nutrient-total">
				<div><small>CHIẾN LƯỢC ${esc(display.goalLabel.toUpperCase())}</small><br><strong>${esc(display.daily ? `${display.daily} kcal / ngày` : "Chưa thiết lập")}</strong></div>
			</div>
			<div class="profile-stat-grid">
				<div class="profile-stat"><span>BMR</span><strong>${esc(display.bmr)}</strong></div>
				<div class="profile-stat"><span>TDEE</span><strong>${esc(display.tdee)}</strong></div>
				<div class="profile-stat"><span>Protein (30%)</span><strong>${esc(display.protein)}</strong></div>
				<div class="profile-stat"><span>Carbs (45%)</span><strong>${esc(display.carbs)}</strong></div>
				<div class="profile-stat"><span>Chất béo (25%)</span><strong>${esc(display.fat)}</strong></div>
				<div class="profile-stat"><span>Điều chỉnh</span><strong>${esc(display.dayNote || "—")}</strong></div>
			</div>
			<div style="margin-top:12px">${button(display.hasGoals ? "Điều chỉnh mục tiêu" : "Thiết lập mục tiêu", "setup-health", "primary", "sliders-horizontal")}</div>
		</section>
	</div>

	<div class="profile-columns">
		<section class="surface surface-pad card-enter">
			<div class="section-title"><h2>${icon("heart", 16)} Sở thích ăn uống</h2><button type="button" class="text-button" data-action="onboarding">Chỉnh sửa</button></div>
			${prefHtml}
			${display.dietaryNotes ? `<p class="metric-note" style="margin-top:10px"><strong>Ghi chú:</strong> ${esc(display.dietaryNotes)}</p>` : ""}
		</section>
		<section class="surface surface-pad card-enter">
			<div class="section-title"><h2>${icon("alert-triangle", 16)} Dị ứng thực phẩm</h2><button type="button" class="text-button" data-action="onboarding">Cập nhật</button></div>
			${allergyHtml}
		</section>
	</div>`;
}

function settingsView() {
	return `${profileView(true)}<section class="surface surface-pad" style="margin-top:14px" aria-labelledby="session-title"><div class="section-title"><div><h2 id="session-title">Phiên đăng nhập</h2><p>Đăng xuất khỏi tài khoản FoodAI trên thiết bị này.</p></div>${button("Đăng xuất", "logout", "danger", "log-out")}</div></section>`;
}
