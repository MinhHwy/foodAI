function authView(view) {
	if (!['auth-login', 'auth-register'].includes(view)) view = 'auth-login';
	const configs = {
		"auth-login": ["TÀI KHOẢN FOODAI", "Chào mừng trở lại", "Đăng nhập để tiếp tục hành trình ăn uống lành mạnh cùng FoodAI."],
		"auth-register": ["BƯỚC 1 · TẠO TÀI KHOẢN", "Tạo tài khoản mới", "Chỉ mất vài giây để bắt đầu theo dõi dinh dưỡng và gợi ý món Việt."],
	};
	const [step, title, description] = configs[view] || configs["auth-login"];
	let fields = "";
	if (view === "auth-login") {
		fields = `<div class="field"><label for="auth-email">Email</label><input id="auth-email" type="email" name="email" placeholder="minhanh@gmail.com" autocomplete="email" required></div>
		<div class="field"><label for="auth-password">Mật khẩu</label><input id="auth-password" type="password" name="password" placeholder="Nhập mật khẩu" autocomplete="current-password" required></div>
		<div class="auth-row"><label class="auth-check"><input type="checkbox" checked><span>Ghi nhớ đăng nhập</span></label></div>
		<p class="metric-note">Khôi phục mật khẩu hiện chưa được hỗ trợ.</p>
		<button class="primary-button auth-submit" type="submit">${icon("log-in", 16)}<span>Đăng nhập</span></button>`;
	} else if (view === "auth-register") {
		fields = `<div class="field"><label for="reg-name">Họ và tên</label><input id="reg-name" name="name" placeholder="Nguyễn Minh Anh" autocomplete="name" required></div>
		<div class="field"><label for="reg-email">Email</label><input id="reg-email" type="email" name="email" placeholder="minhanh@gmail.com" autocomplete="email" required></div>
		<div class="field"><label for="reg-pass">Mật khẩu</label><input id="reg-pass" type="password" name="password" placeholder="Ít nhất 8 ký tự" minlength="8" autocomplete="new-password" required></div>
		<div class="field"><label for="reg-confirm">Xác nhận mật khẩu</label><input id="reg-confirm" type="password" name="confirm" placeholder="Nhập lại mật khẩu" autocomplete="new-password" required></div>
		<label class="auth-check"><input type="checkbox" required><span>Tôi đồng ý với Điều khoản sử dụng và Chính sách bảo mật.</span></label>
		<button class="primary-button auth-submit" type="submit">${icon("user-plus", 16)}<span>Tạo tài khoản</span></button>`;
	}

	const mediaCfg = (typeof window !== "undefined" && window.AUTH_MEDIA_CONFIG) || {
		videoUrl: "",
		posterUrl: "images/4360301e-fdba-4722-84fa-df1e0c6747de.png",
		autoplay: true,
		muted: true,
		loop: true,
		playsinline: true
	};
	const reducedMotion = typeof window !== "undefined" && window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches;
	const videoHtml = (!reducedMotion && mediaCfg.videoUrl)
		? `<video class="auth-video" ${mediaCfg.autoplay ? "autoplay" : ""} ${mediaCfg.muted ? "muted" : ""} ${mediaCfg.loop ? "loop" : ""} ${mediaCfg.playsinline ? "playsinline" : ""} preload="metadata" poster="${esc(mediaCfg.posterUrl)}" aria-hidden="true" onerror="this.style.display='none'"><source src="${esc(mediaCfg.videoUrl)}" type="video/mp4"></video>`
		: "";

	return `<div class="auth-layout">
		<section class="auth-visual" aria-label="Giới thiệu FoodAI">
			<div class="auth-media-layer" aria-hidden="true">
				<img src="${esc(mediaCfg.posterUrl)}" alt="" class="auth-poster-img" loading="eager">
				${videoHtml}
			</div>
			<div class="auth-visual-scrim" aria-hidden="true"></div>
			<div class="auth-visual-inner">
				<div class="auth-brand">
					<span class="auth-brand-mark">${icon("leaf", 20)}</span>
					<div><strong>FoodAI</strong><small>Ẩm thực Việt &amp; Sức khỏe</small></div>
				</div>
				<div class="auth-story">
					<span class="eyebrow auth-eyebrow">${icon("sparkles", 13)} NHẬN DIỆN MÓN ĂN &amp; GỢI Ý BỮA ĂN</span>
					<h1>Hiểu rõ từng bữa ăn Việt, sống khỏe mỗi ngày.</h1>
					<p>Chụp ảnh món ăn để nhận diện nhanh, theo dõi nhật ký dinh dưỡng khoa học và khám phá gợi ý nấu tại nhà hoặc ăn ngoài phù hợp với bạn.</p>
					<div class="auth-highlights">
						<span>${icon("camera", 14)} Quét món AI</span>
						<span>${icon("utensils", 14)} Món Việt chuẩn vị</span>
						<span>${icon("heart-pulse", 14)} Cá nhân hóa an toàn</span>
					</div>
				</div>
			</div>
		</section>
		<section class="auth-form-wrap">
			<div class="auth-card card-enter">
				<span class="eyebrow">${step}</span>
				<h2>${title}</h2>
				<p class="auth-desc">${description}</p>
				<form data-auth-form="${view}" class="auth-form">${fields}</form>
				<div class="auth-footer">
					${view === "auth-login"
						? `Chưa có tài khoản? <button type="button" class="text-button" data-action="auth-register">Đăng ký ngay</button>`
						: `Đã có tài khoản? <button type="button" class="text-button" data-action="auth-login">Đăng nhập</button>`}
					<p class="metric-note" style="margin-top:10px">FoodAI bảo mật thông tin cá nhân và không bao giờ yêu cầu chia sẻ mật khẩu.</p>
				</div>
			</div>
		</section>
	</div>`;
}
