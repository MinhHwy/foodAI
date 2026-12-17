function readSetupHealthForm(panel) {
	const heightEl = panel?.querySelector("#setup-height");
	const weightEl = panel?.querySelector("#setup-weight");
	const ageEl = panel?.querySelector("#setup-age");
	const sexEl = panel?.querySelector("#setup-sex");
	const activityEl = panel?.querySelector("#setup-activity");
	const notesEl = panel?.querySelector("#setup-notes");
	return {
		heightCm: heightEl ? heightEl.value : "",
		weightKg: weightEl ? weightEl.value : "",
		ageYears: ageEl ? ageEl.value : "",
		biologicalSex: sexEl ? sexEl.value : "MALE",
		activityLevel: activityEl ? activityEl.value : "LIGHT",
		dietaryNotes: notesEl ? notesEl.value : ""
	};
}

async function saveSetupHealth() {
	if (state.setupSubmitting) return false;
	if (!getToken()) { showToast("Đăng nhập để lưu hồ sơ sức khỏe vào FoodAI."); return true; }
	const panel = document.querySelector("#app .wizard-panel");
	if (!panel) return false;
	const draft = readSetupHealthForm(panel);
	state.setupDraft = { ...(state.setupDraft || {}), ...draft };
	const check = validateSetupHealthInput(draft);
	if (!check.valid) {
		state.setupValidationError = check.errors[0];
		showToast(check.errors[0]);
		render();
		return false;
	}
	state.setupValidationError = null;
	state.setupSubmitting = true;
	render();
	try {
		state.me = await profileApi.patchProfile(check.payload);
		state.setupGoalPreview = null;
		state.setupGoalPreviewError = null;
		showToast("Đã lưu hồ sơ sức khỏe vào FoodAI.");
		return true;
	} catch (error) {
		state.setupValidationError = error.message || "Không thể lưu hồ sơ sức khỏe.";
		showToast(state.setupValidationError);
		return false;
	} finally {
		state.setupSubmitting = false;
		render();
	}
}

function readSetupTargetWeight() {
	const el = document.querySelector("#app #setup-target-weight");
	if (!el) {
		const raw = state.setupDraft?.targetWeightKg;
		if (raw == null || String(raw).trim() === "") return { valid: true, value: null };
		const parsed = Number(raw);
		return Number.isFinite(parsed) && parsed >= 1 && parsed <= 600
			? { valid: true, value: parsed }
			: { valid: false, error: "Cân nặng mục tiêu phải nằm trong khoảng từ 1 đến 600 kg." };
	}
	const raw = el.value.trim();
	state.setupDraft = { ...(state.setupDraft || {}), targetWeightKg: raw };
	if (raw === "") return { valid: true, value: null };
	const parsed = Number(raw);
	if (!Number.isFinite(parsed) || parsed < 1 || parsed > 600) {
		return { valid: false, error: "Cân nặng mục tiêu phải nằm trong khoảng từ 1 đến 600 kg." };
	}
	return { valid: true, value: parsed };
}

async function loadSetupGoalPreview() {
	if (state.setupGoalPreviewLoading) return false;
	const tw = readSetupTargetWeight();
	if (!tw.valid) {
		showToast(tw.error);
		return false;
	}
	const goalType = resolveSetupGoalType();
	state.setupGoalPreview = null;
	state.setupGoalPreviewError = null;
	state.setupGoalPreviewLoading = true;
	if (state.view !== "setup-calories") {
		navigate("setup-calories", false);
	} else {
		render();
	}
	try {
		state.setupGoalPreview = await profileApi.previewGoals(goalType, tw.value);
		state.setupGoalPreviewError = null;
		return true;
	} catch (error) {
		state.setupGoalPreview = null;
		const rawMsg = String(error?.message || "");
		state.setupGoalPreviewError = rawMsg.includes("Health data access unavailable")
			? "Không thể truy cập dịch vụ tính toán sức khỏe. Vui lòng kiểm tra đăng nhập hoặc thử lại sau."
			: (rawMsg || "Không thể tính toán mục tiêu calo từ máy chủ.");
		showToast(state.setupGoalPreviewError);
		return false;
	} finally {
		state.setupGoalPreviewLoading = false;
		render();
	}
}

async function finishSetupGoal() {
	if (state.setupSubmitting) return;
	if (!state.setupGoalPreview || state.setupGoalPreview.dailyCaloriesKcal == null) {
		showToast("Chưa có kết quả tính toán BMR/TDEE hợp lệ để lưu mục tiêu.");
		return;
	}
	const goalType = state.setupGoalPreview.goalType || resolveSetupGoalType();
	const tw = readSetupTargetWeight();
	if (!tw.valid) {
		showToast(tw.error);
		return;
	}
	state.setupSubmitting = true;
	render();
	try {
		state.me = await profileApi.putGoals(goalType, tw.value);
		state.setupGoalPreview = null;
		state.setupGoalPreviewError = null;
		state.setupDraft = null;
		state.setupGoal = null;
		showToast("Đã lưu mục tiêu calo & dinh dưỡng FoodAI của bạn.");
		navigate("dashboard", false);
	} catch (error) {
		state.setupGoalPreviewError = error.message || "Không thể lưu mục tiêu calo.";
		showToast(state.setupGoalPreviewError);
	} finally {
		state.setupSubmitting = false;
		render();
	}
}

function setRecognitionImage(file) {
	stopRecognitionPolling();
	state.recognitionError = null;
	if (state.selectedImage?.startsWith("blob:")) URL.revokeObjectURL(state.selectedImage);
	state.selectedFile = file;
	state.selectedImage = URL.createObjectURL(file);
	state.recognitionSession = null;
	state.mealReview = null;
}

function isMobileDevice() {
	return /Android|iPhone|iPad|iPod/i.test(navigator.userAgent) || window.innerWidth <= 768;
}

function stopWebcamStream() {
	if (state.cameraStream) {
		state.cameraStream.getTracks().forEach((track) => track.stop());
		state.cameraStream = null;
	}
	state.cameraOn = false;
	state.webcamStarting = false;
}

function cameraErrorMessage(error) {
	if (error?.name === "NotAllowedError" || error?.name === "PermissionDeniedError") {
		return "Bạn chưa cấp quyền camera. Hãy cho phép truy cập camera trong trình duyệt rồi thử lại.";
	}
	if (error?.name === "NotFoundError" || error?.name === "DevicesNotFoundError") {
		return "Không tìm thấy webcam trên thiết bị này.";
	}
	if (error?.name === "NotReadableError" || error?.name === "TrackStartError") {
		return "Webcam đang được ứng dụng khác sử dụng. Hãy đóng ứng dụng đó rồi thử lại.";
	}
	if (!navigator.mediaDevices?.getUserMedia) {
		return "Trình duyệt không hỗ trợ webcam hoặc trang chưa được mở qua kết nối an toàn (HTTPS).";
	}
	return "Không thể mở camera. Hãy kiểm tra quyền truy cập và thử lại.";
}

async function openCamera() {
	if (state.webcamStarting || state.cameraStream) return;
	if (isMobileDevice()) {
		navigate("recognition-upload");
		cameraFileInput.value = "";
		cameraFileInput.click();
		return;
	}
	if (!navigator.mediaDevices?.getUserMedia) {
		showToast(cameraErrorMessage());
		return;
	}

	state.webcamStarting = true;
	navigate("recognition-camera");
	let stream;
	try {
		stream = await navigator.mediaDevices.getUserMedia({ video: true });
		if (state.view !== "recognition-camera") {
			stream.getTracks().forEach((track) => track.stop());
			return;
		}
		state.cameraStream = stream;
		state.cameraOn = true;
		state.webcamStarting = false;
		render();
		const video = document.querySelector("#webcam-video");
		if (!video) {
			stopWebcamStream();
			throw new Error("Không thể khởi tạo khung xem trước webcam.");
		}
		video.srcObject = stream;
		video.play().catch(() => showToast("Không thể phát hình ảnh từ webcam."));
	} catch (error) {
		if (stream) stream.getTracks().forEach((track) => track.stop());
		const cameraViewIsOpen = state.view === "recognition-camera";
		stopWebcamStream();
		if (cameraViewIsOpen) {
			navigate("recognition-upload");
			showToast(error.message === "Không thể khởi tạo khung xem trước webcam."
				? error.message
				: cameraErrorMessage(error));
		}
	}
}

async function captureWebcamImage() {
	const video = document.querySelector("#webcam-video");
	if (!video || !state.cameraStream || !video.videoWidth || !video.videoHeight) {
		showToast("Camera chưa sẵn sàng. Hãy đợi hình ảnh xuất hiện rồi thử lại.");
		return;
	}

	const canvas = document.createElement("canvas");
	canvas.width = video.videoWidth;
	canvas.height = video.videoHeight;
	const context = canvas.getContext("2d");
	if (!context) {
		showToast("Không thể tạo ảnh từ webcam. Hãy thử lại.");
		return;
	}
	let image;
	try {
		context.drawImage(video, 0, 0, canvas.width, canvas.height);
		image = await new Promise((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.9));
	} catch {
		showToast("Không thể chụp ảnh từ webcam. Hãy thử lại.");
		return;
	}
	if (!image) {
		showToast("Không thể chụp ảnh từ webcam. Hãy thử lại.");
		return;
	}

	const file = new File([image], `foodai-camera-${Date.now()}.jpg`, { type: "image/jpeg" });
	stopWebcamStream();
	if (!isValidRecognitionImage(file)) {
		navigate("recognition-upload");
		return;
	}
	await uploadAndCreateRecognitionSession(file);
}

function isValidRecognitionImage(file) {
	if (!file || !["image/jpeg", "image/jpg", "image/png", "image/webp"].includes(file.type?.toLowerCase()) ||
		!(/\.(jpe?g|png|webp)$/i.test(file.name || ''))) {
		showToast("Hãy chọn ảnh JPEG, PNG hoặc WEBP.");
		return false;
	}
	if (file.size <= 0 || file.size > 10 * 1024 * 1024) {
		showToast("Ảnh phải có dung lượng tối đa 10MB.");
		return false;
	}
	return true;
}

async function loadRecognitionNutrition(session) {
	const items = Array.isArray(session?.items) ? session.items : [];
	await Promise.all(items.map(async (item) => {
		item.nutritionError = null;
		const foodId = item.selectedFoodId || item.predictedFoodId;
		const grams = recognitionQuantity(item);
		if (!foodId || !Number.isFinite(grams) || grams <= 0) {
			item.nutrition = null;
			return;
		}
		try {
			item.nutrition = await nutritionApi.calculate(foodId, grams);
            item.nutritionError = null;
		} catch (error) {
            item.nutritionError = error.message;
			item.nutrition = null;
		}
	}));
}

function localOffsetDateTime(dateValue) {
	shiftCalendarDate(dateValue, 0); // Validate the selected calendar day, never normalize it.
	const zone = state.me?.settings?.timezoneName ?? 'Asia/Ho_Chi_Minh';
	const formatter = new Intl.DateTimeFormat('en-US', {
		timeZone: zone, calendar: 'iso8601', numberingSystem: 'latn',
		year: 'numeric', month: '2-digit', day: '2-digit',
		hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23'
	});
	// Preserve the existing selected-day noon convention, in the profile's zone.
	// Resolve the offset at that instant rather than reusing today's/browser offset.
	const wallNoon = Date.parse(`${dateValue}T12:00:00Z`);
	let instant = wallNoon;
	for (let attempt = 0; attempt < 4; attempt += 1) {
		const parts = formatter.formatToParts(new Date(instant));
		const part = key => Number(parts.find(p => p.type === key).value);
		const renderedWall = Date.UTC(part('year'), part('month') - 1, part('day'), part('hour'), part('minute'), part('second'));
		const correction = wallNoon - renderedWall;
		if (correction === 0) {
			const offsetMinutes = (wallNoon - instant) / 60000;
			if (!Number.isInteger(offsetMinutes) || Math.abs(offsetMinutes) > 18 * 60) break;
			const sign = offsetMinutes >= 0 ? '+' : '-';
			const offset = Math.abs(offsetMinutes);
			const pad = value => String(value).padStart(2, '0');
			return `${dateValue}T12:00:00${sign}${pad(Math.floor(offset / 60))}:${pad(offset % 60)}`;
		}
		instant += correction;
	}
	throw new Error('Ngày đã chọn không khả dụng trong múi giờ hồ sơ.');
}

function selectedMealType() {
	return {
		"Bữa sáng": "BREAKFAST",
		"Bữa trưa": "LUNCH",
		"Bữa tối": "DINNER",
		"Bữa phụ / Ăn vặt": "SNACK"
	}[state.mealChoice];
}

async function uploadAndCreateRecognitionSession(file) {
	if (!file || state.recognitionLoading) return;
	setRecognitionImage(file);
	state.recognitionLoading = true;
	fileInput.disabled = true;
	navigate("recognition-processing");

	try {
		const upload = await foodImageApi.upload(file);
		if (!upload?.secureUrl) throw new Error("Máy chủ không trả về URL ảnh đã tải lên.");

		const session = await recognitionApi.createSession({
			imageUrl: upload.secureUrl,
			cloudinaryPublicId: upload.publicId || null,
			mimeType: file.type || null,
			fileSizeBytes: file.size
		});
		if (!session?.sessionId || !session.status) throw new Error("Máy chủ trả về phiên nhận diện không hợp lệ.");
		state.recognitionSession = session;
		if (session.status === "COMPLETED") await loadRecognitionNutrition(session);
		state.recognitionLoading = false;
		if (state.recognitionSession?.status === "COMPLETED" && state.recognitionSession.items?.length) {
			navigate(state.recognitionSession.items.length > 1 ? "recognition-multi" : "recognition-single");
		} else {
			navigate("recognition-processing");
			const statusMessage = state.recognitionSession.status === "FAILED"
				? "Phiên nhận diện thất bại."
				: state.recognitionSession.status === "REJECTED"
					? "Ảnh bị từ chối xử lý."
					: state.recognitionSession.status === "COMPLETED"
						? "AI đã hoàn tất nhưng chưa trả về món ăn."
						: "Đang chờ kết quả AI.";
			showToast(`Phiên nhận diện #${state.recognitionSession.sessionId}: ${statusMessage}`);
		}
		if (!['COMPLETED', 'FAILED', 'REJECTED'].includes(session.status)) void beginRecognitionPolling(session.sessionId);
	} catch (error) {
		state.recognitionLoading = false;
		navigate("recognition-selected");
		showToast(error.message || "Không thể tải ảnh hoặc tạo phiên nhận diện.");
	} finally {
		fileInput.disabled = false;
	}
}

let cookDishRequestSeq = 0;

function resolveCookRecipeConfigKey(recipeId, foodId) {
	const accountScope = typeof resolveCookAccountScope === 'function'
		? resolveCookAccountScope()
		: String(state.user?.id ?? state.user?.userId ?? state.user?.email ?? 'anon');
	const dishKey = recipeId != null && Number(recipeId) > 0
		? `recipe:${Number(recipeId)}`
		: (foodId != null && Number(foodId) > 0 ? `food:${Number(foodId)}` : null);
	return dishKey ? `${accountScope}:${dishKey}` : null;
}

function getSavedCookRecipeConfig(recipeId, foodId) {
	const key = resolveCookRecipeConfigKey(recipeId, foodId);
	if (!key || !state.cookRecipeConfigs || typeof state.cookRecipeConfigs !== 'object') return null;
	return state.cookRecipeConfigs[key] || null;
}

function saveCookRecipeConfig(recipeId, foodId, config) {
	const key = resolveCookRecipeConfigKey(recipeId, foodId);
	if (!key) return;
	if (!state.cookRecipeConfigs || typeof state.cookRecipeConfigs !== 'object') {
		state.cookRecipeConfigs = {};
	}
	const clonedPantry = {};
	for (const [k, v] of Object.entries(config?.pantryMap || {})) {
		if (k && Number.isFinite(Number(v?.quantity)) && Number(v.quantity) > 0 && v?.unit) {
			clonedPantry[k] = { quantity: Number(v.quantity), unit: String(v.unit) };
		}
	}
	state.cookRecipeConfigs[key] = {
		people: Math.min(20, Math.max(1, Number(config?.people) || 2)),
		defaultServings: Math.min(20, Math.max(1, Number(config?.defaultServings) || 2)),
		pantryMap: clonedPantry,
		baseSnapshot: config?.baseSnapshot ? {
			servings: Number(config.baseSnapshot.servings || 1) || 1,
			totalCostVnd: config.baseSnapshot.totalCostVnd ? { ...config.baseSnapshot.totalCostVnd } : null,
			missingPriceCount: Number(config.baseSnapshot.missingPriceCount || 0)
		} : null
	};
}

function clearCookRecipeConfig(recipeId, foodId) {
	const key = resolveCookRecipeConfigKey(recipeId, foodId);
	if (key && state.cookRecipeConfigs && typeof state.cookRecipeConfigs === 'object') {
		delete state.cookRecipeConfigs[key];
	}
	if (typeof clearCookChecklist === 'function' && typeof resolveCookAccountScope === 'function') {
		const dishKey = recipeId != null && Number(recipeId) > 0
			? `recipe:${Number(recipeId)}`
			: (foodId != null && Number(foodId) > 0 ? `food:${Number(foodId)}` : null);
		if (dishKey) clearCookChecklist(resolveCookAccountScope(), dishKey);
	}
}

function clearAllCookRecipeConfigs() {
	cookDishRequestSeq += 1;
	state.selectedCookDish = null;
	state.cookRecipeConfigs = {};
}

function executeCookHomeDishFetch({ foodId, recipeId, dishName, people = 1, defaultServings = null, region = undefined, pantryMap = {}, preserveResult = false, backTarget = 'recommendations', baseSnapshot = null }) {
	cookDishRequestSeq += 1;
	const reqId = cookDishRequestSeq;
	const reqToken = typeof getToken === 'function' ? getToken() : null;
	const reqUserId = state.user?.id ?? state.user?.userId ?? state.user?.email ?? null;
	const existing = preserveResult && state.selectedCookDish?.result ? state.selectedCookDish.result : null;
	const savedConfig = getSavedCookRecipeConfig(recipeId, foodId);
	const resolvedDefaultServings = Math.min(20, Math.max(1, Number(defaultServings || savedConfig?.defaultServings || state.selectedCookDish?.defaultServings || people || 2) || 2));
	const existingBaseSnapshot = baseSnapshot
		|| (preserveResult && state.selectedCookDish?.baseSnapshot
			&& state.selectedCookDish.recipeId === recipeId
			&& state.selectedCookDish.foodId === foodId
			? state.selectedCookDish.baseSnapshot
			: (savedConfig?.baseSnapshot || null));
	const pantry = Object.entries(pantryMap || {})
		.map(([ingredientKey, item]) => ({
			ingredientKey,
			quantity: Number(item?.quantity),
			unit: item?.unit
		}))
		.filter(p => p.ingredientKey && Number.isFinite(p.quantity) && p.quantity > 0 && p.unit);

	state.selectedCookDish = {
		foodId,
		recipeId,
		dishName,
		people,
		defaultServings: resolvedDefaultServings,
		region,
		pantryMap: pantryMap || {},
		requestId: reqId,
		loading: !existing,
		recalculating: !!existing,
		result: existing,
		baseSnapshot: existingBaseSnapshot,
		error: null,
		recalcError: null,
		backTarget: backTarget || 'recommendations'
	};

	const isCurrentContext = () => {
		const curToken = typeof getToken === 'function' ? getToken() : null;
		const curUserId = state.user?.id ?? state.user?.userId ?? state.user?.email ?? null;
		return Boolean(
			state.authenticated
			&& curToken === reqToken
			&& curUserId === reqUserId
			&& state.selectedCookDish
			&& state.selectedCookDish.requestId === reqId
		);
	};

	if (typeof nextMealApi !== 'undefined' && typeof nextMealApi?.cookHomeDish === 'function' && (foodId || recipeId)) {
		const effDate = typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : null;
		return nextMealApi.cookHomeDish({
			foodId,
			recipeId,
			people,
			...(effDate ? { date: effDate } : {}),
			...(region ? { region } : {}),
			...(pantry.length ? { pantry } : {})
		}).then(res => {
			if (!isCurrentContext()) return null;
			state.selectedCookDish.loading = false;
			state.selectedCookDish.recalculating = false;
			state.selectedCookDish.result = res;
			if (res?.dailyNutrition) {
				state.cookHomeDailyNutrition = res.dailyNutrition;
			}
			if (!pantry.length && res?.shoppingSummary?.estimatedTotalCostVnd) {
				state.selectedCookDish.baseSnapshot = {
					servings: Number(res.servings || people || 1) || 1,
					totalCostVnd: { ...res.shoppingSummary.estimatedTotalCostVnd },
					missingPriceCount: Number(res.shoppingSummary.missingPriceCount || 0)
				};
			}
			saveCookRecipeConfig(recipeId, foodId, {
				people: state.selectedCookDish.people,
				defaultServings: state.selectedCookDish.defaultServings,
				pantryMap: state.selectedCookDish.pantryMap,
				baseSnapshot: state.selectedCookDish.baseSnapshot
			});
			state.selectedCookDish.error = null;
			state.selectedCookDish.recalcError = null;
			if (state.view === 'cook-home') render();
			return res;
		}).catch(err => {
			if (!isCurrentContext()) return null;
			state.selectedCookDish.loading = false;
			state.selectedCookDish.recalculating = false;
			const msg = err?.message || 'Chưa tải được công thức cho món này.';
			if (state.selectedCookDish.result) state.selectedCookDish.recalcError = msg;
			else state.selectedCookDish.error = msg;
			if (state.view === 'cook-home') render();
			return null;
		});
	}
	return Promise.resolve(null);
}

function applyRecommendationDateSelection(nextIso, mode = 'CUSTOM') {
	if (!/^\d{4}-\d{2}-\d{2}$/.test(String(nextIso || '').trim())) return;
	if (typeof setEffectiveRecommendationDate === 'function') {
		setEffectiveRecommendationDate(nextIso, mode);
	} else if (typeof state !== 'undefined' && state) {
		state.recommendationDateMode = mode === 'CUSTOM' ? 'CUSTOM' : 'TODAY';
		state.recommendationCustomDate = mode === 'CUSTOM' ? nextIso : null;
	}
	if (typeof invalidateNextMealRecommendations === 'function') invalidateNextMealRecommendations();
	if (typeof invalidateCookHomeContext === 'function') invalidateCookHomeContext();
	window.FoodAIEatOutWorkspace?.invalidate?.();
	if (state.view === 'recommendations' && typeof loadNextMealRecommendations === 'function') {
		void loadNextMealRecommendations();
	} else if (state.view === 'cook-home') {
		const single = state.selectedCookDish;
		if (single && (single.foodId || single.recipeId)) {
			void executeCookHomeDishFetch({
				foodId: single.foodId,
				recipeId: single.recipeId,
				dishName: single.dishName,
				people: single.people || 1,
				defaultServings: single.defaultServings,
				region: single.region,
				pantryMap: single.pantryMap || {},
				preserveResult: true,
				backTarget: single.backTarget
			});
		}
		if (typeof render === 'function') render();
	} else if (typeof render === 'function') {
		render();
	}
}

function initializeEvents() {
app.addEventListener('submit',event=>{
    if(event.target.id==='cook-home-form'){event.preventDefault();void window.FoodAICookHome.recompute(true);}
});
app.addEventListener("keydown", (event) => {
	if (event.key === "Enter") {
		const ulocInput = event.target?.closest?.('input[id^="uloc-q-"], input[id^="uloc-area-"]');
		if (ulocInput && window.FoodAIUnifiedLocation) {
			event.preventDefault();
			const scopeId = ulocInput.id.replace(/^uloc-(?:q|area)-/, '');
			void window.FoodAIUnifiedLocation.executeSearch(scopeId || 'discovery');
			return;
		}
	}
	if (event.key !== "Enter" && event.key !== " ") return;
	const card = event.target?.closest?.('.cook-catalog-card[data-action="cook-select-recipe"]');
	if (!card || event.target.closest("button, a, input, select, textarea")) return;
	event.preventDefault();
	card.click();
});
app.addEventListener("click", async (event) => {
	const target = event.target.closest("[data-action]");
	if (!target && !event.target.closest('a, button, input, select, textarea, summary')) {
		const card = event.target.closest('.nearby-place[data-place-id]');
		if (card && state.authenticated && state.view === 'nearby') {
            window.FoodAINearbyMap.focus(card.dataset.placeId);
		}
	}
	if (!target) return;
	const action = target.dataset.action;
    if (action && action.startsWith("uloc-") && window.FoodAIUnifiedLocation) {
        if (await window.FoodAIUnifiedLocation.handleAction(action, target, event)) return;
    }
    if (action && action.startsWith("eo-") && window.FoodAIEatOutWorkspace) {
        if (await window.FoodAIEatOutWorkspace.handleAction(action, target)) return;
    }
    if (action === "nearby-open-area-search") {
        const manualArea = (document.getElementById("nearby-manual-area")?.value || "").trim();
        const isGrocery = window.FoodAINearby?.getSnapshot?.()?.mode === "grocery";
        if (window.FoodAIUnifiedLocation) {
            const sc = window.FoodAIUnifiedLocation.getScope("discovery");
            sc.area = manualArea;
            sc.category = isGrocery ? "GROCERY_MARKET" : "ALL";
            sc.preferCenter = manualArea ? "MANUAL" : sc.preferCenter;
        }
        window.FoodAIDiscoveryPage?.setTab("places");
        navigate("discovery", false);
        if (manualArea && window.FoodAIUnifiedLocation) {
            await window.FoodAIUnifiedLocation.executeSearch("discovery");
        }
        return;
    }
    if(action==='cook-open'||action==='cook-home'){cookDishRequestSeq+=1;state.selectedCookDish=null;navigate('cook-home',false);return;}
    if(action==='cook-return-recipe'){
        const rid = Number(target.dataset.recipeId || state.cookHomeShoppingHandoff?.recipeId);
        const dishName = target.dataset.dishName || state.cookHomeShoppingHandoff?.dishName || 'Công thức cơm nhà';
        if (Number.isInteger(rid) && rid > 0) {
            const saved = getSavedCookRecipeConfig(rid, null);
            const people = saved ? saved.people : (Number(state.cookHomeShoppingHandoff?.people) || 2);
            const defaultPeople = saved ? saved.defaultServings : 2;
            const pantryMap = saved ? { ...saved.pantryMap } : {};
            const baseSnapshot = saved ? saved.baseSnapshot : null;
            executeCookHomeDishFetch({ foodId: null, recipeId: rid, dishName, people, defaultServings: defaultPeople, region: '', pantryMap, baseSnapshot, backTarget: 'cook-open' });
            navigate('cook-home', false);
        } else {
            cookDishRequestSeq += 1;
            state.selectedCookDish = null;
            navigate('cook-home', false);
        }
        return;
    }
    if(action==='cook-select-recipe'){
        const rid = Number(target.dataset.recipeId);
        const dishName = target.dataset.dishName || 'Công thức cơm nhà';
        const defaultPeople = Math.min(20, Math.max(1, Number(target.dataset.servings) || 2));
        if (Number.isInteger(rid) && rid > 0) {
            const saved = getSavedCookRecipeConfig(rid, null);
            const people = saved ? saved.people : defaultPeople;
            const pantryMap = saved ? { ...saved.pantryMap } : {};
            const baseSnapshot = saved ? saved.baseSnapshot : null;
            executeCookHomeDishFetch({ foodId: null, recipeId: rid, dishName, people, defaultServings: defaultPeople, region: '', pantryMap, baseSnapshot, backTarget: 'cook-open' });
            navigate('cook-home', false);
        }
        return;
    }
    if(action==='discovery'){
        navigate('discovery', false);
        return;
    }
    if(action==='discovery-tab'){
        window.FoodAIDiscoveryPage?.setTab(target.dataset.tab);
        return;
    }
    if(action==='discovery-locate'){
        if(state.authenticated && state.view==='discovery'){
            await window.FoodAILocation?.requestCurrentPosition({ userInitiated: event.isTrusted });
            void window.FoodAIDiscoveryPage?.loadPlaces();
        }
        return;
    }
    if(action==='discovery-places-search'||action==='discovery-places-retry'){
        const placeQuery = (document.getElementById('discovery-place-q')?.value ?? '').trim();
        window.FoodAIDiscoveryPage?.setPlaceFilters({
            q: placeQuery,
            category: document.getElementById('discovery-place-category')?.value ?? 'ALL',
            radiusMeters: Number(document.getElementById('discovery-place-radius')?.value || 2000),
            area: document.getElementById('discovery-place-area')?.value ?? ''
        }, true);
        return;
    }
    if(action==='discovery-places-more'){
        window.FoodAIDiscoveryPage?.loadMorePlaces();
        return;
    }
    if(action==='discovery-places-reset'){
        window.FoodAIDiscoveryPage?.resetPlaceFilters();
        return;
    }
    if(action==='discovery-dishes-search'||action==='discovery-dishes-retry'){
        window.FoodAIDiscoveryPage?.setDishFilters({
            q: document.getElementById('discovery-dish-q')?.value ?? '',
            mealType: document.getElementById('discovery-dish-meal')?.value ?? 'ALL',
            mode: document.getElementById('discovery-dish-mode')?.value ?? 'ALL',
            budgetVnd: document.getElementById('discovery-dish-budget')?.value ?? ''
        }, true);
        return;
    }
    if(action==='discovery-reset-dish-filters'){
        window.FoodAIDiscoveryPage?.resetDishFilters();
        return;
    }
    if(action==='discovery-find-dish-places'){
        window.FoodAIDiscoveryPage?.findPlacesForDish(target.dataset.queryDish || '', {
            foodId: target.dataset.foodId ? Number(target.dataset.foodId) : null,
            dishName: target.dataset.dishName || target.dataset.queryDish || '',
            backTarget: state.view || 'discovery',
            effectiveRegion: typeof nextMealState !== 'undefined' ? (nextMealState.region || '') : ''
        });
        if (state.view !== 'discovery') navigate('discovery', false);
        return;
    }
    if(action==='discovery-clear-dish-context'){
        window.FoodAIDiscoveryPage?.clearDishContext();
        return;
    }
    if(action==='gacha-spin'){
        window.FoodAIDiscoveryPage?.spinGacha();
        return;
    }
    if(action==='gacha-pref-tag'){
        window.FoodAIDiscoveryPage?.togglePreferredTag(target.dataset.tag || '');
        return;
    }
    if(action==='next-meal-refresh'){
        nextMealState.mealType = document.getElementById('nm-meal-type')?.value || '';
        nextMealState.maxBudgetVnd = document.getElementById('nm-budget')?.value || '';
        loadNextMealRecommendations();
        return;
    }
    if(action==='handoff-cook-home'){
        const foodId = target.dataset.foodId ? Number(target.dataset.foodId) : null;
        const recipeId = target.dataset.recipeId ? Number(target.dataset.recipeId) : null;
        const dishName = target.dataset.dishName || 'Món gợi ý';
        const matchedDish = typeof nextMealState !== 'undefined'
            ? (nextMealState.result?.dishes || nextMealState.result?.discoveryDishes || []).find(d => (recipeId && d.recipeId === recipeId) || (foodId && d.foodId === foodId))
            : null;
        const effectiveRegion = matchedDish?.costData?.region || (typeof nextMealState !== 'undefined' && nextMealState.region ? nextMealState.region : undefined);
        const backTarget = state.view || 'recommendations';
        void executeCookHomeDishFetch({ foodId, recipeId, dishName, people: 1, region: effectiveRegion, pantryMap: {}, preserveResult: false, backTarget });
        navigate('cook-home', false);
        return;
    }
    if(action==='cook-single-recalc'){
        const single = state.selectedCookDish;
        if (!single) return;
        const peopleEl = typeof document !== 'undefined' ? document.getElementById('cook-people-input') : null;
        const parsedPeople = Math.min(20, Math.max(1, Number(peopleEl?.value || single.people || 1) || 1));
        const nextPantry = { ...(single.pantryMap || {}) };
        if (typeof document !== 'undefined') {
            document.querySelectorAll('[data-cook-pantry-key]').forEach(el => {
                const key = el.dataset.cookPantryKey;
                const unit = el.dataset.cookPantryUnit;
                const qty = Number(el.value);
                if (key && Number.isFinite(qty) && qty > 0) nextPantry[key] = { quantity: qty, unit };
                else if (key) delete nextPantry[key];
            });
        }
        void executeCookHomeDishFetch({
            foodId: single.foodId,
            recipeId: single.recipeId,
            dishName: single.dishName,
            people: parsedPeople,
            defaultServings: single.defaultServings,
            region: single.region,
            pantryMap: nextPantry,
            preserveResult: true,
            backTarget: single.backTarget
        });
        render();
        return;
    }
    if(action==='cook-single-reset'){
        const single = state.selectedCookDish;
        if (!single) return;
        const resetPeople = Math.min(20, Math.max(1, Number(single.defaultServings) || 2));
        clearCookRecipeConfig(single.recipeId, single.foodId);
        void executeCookHomeDishFetch({
            foodId: single.foodId,
            recipeId: single.recipeId,
            dishName: single.dishName,
            people: resetPeople,
            defaultServings: resetPeople,
            region: single.region,
            pantryMap: {},
            preserveResult: false,
            backTarget: single.backTarget
        });
        render();
        return;
    }
    if(action==='handoff-eat-out'){
        const foodId = target.dataset.foodId ? Number(target.dataset.foodId) : null;
        const rawDish = target.dataset.dishName || '';
        const parsed = typeof splitDishNameAndMeta === 'function'
            ? splitDishNameAndMeta(rawDish)
            : { displayName: rawDish, searchName: rawDish };
        const matchedDish = typeof nextMealState !== 'undefined'
            ? (nextMealState.result?.dishes || nextMealState.result?.discoveryDishes || []).find(d => foodId && d.foodId === foodId)
            : null;
        const effectiveRegion = matchedDish?.costData?.region || (typeof nextMealState !== 'undefined' ? (nextMealState.region || '') : '');
        const backTarget = state.view || 'recommendations';
        const nutr = matchedDish?.nutritionData?.perServing || matchedDish?.nutritionPerServing || null;
        const price = matchedDish?.estimatedEatOutPriceVnd || null;
        state.selectedEatOutDish = {
            foodId,
            dishName: parsed.displayName,
            searchName: parsed.searchName,
            caloriesKcal: nutr?.caloriesKcal ?? null,
            proteinG: nutr?.proteinG ?? null,
            carbsG: nutr?.carbsG ?? null,
            fatG: nutr?.fatG ?? null,
            minPriceVnd: price?.min ?? null,
            maxPriceVnd: price?.max ?? null,
            source: 'recommendation',
            backTarget,
            effectiveRegion
        };
        if (window.FoodAIEatOutWorkspace) {
            navigate('eat-out', false);
            return;
        }
        window.FoodAINearby?.setFilters?.({ mode: 'restaurant', category: 'all' });
        navigate('nearby', false);
        return;
    }
    if(action==='cook-home-find-stores'){
        const single = state.selectedCookDish;
        const d = single?.result;
        if (d && Array.isArray(d.ingredients)) {
            const parsed = typeof splitDishNameAndMeta === 'function'
                ? splitDishNameAndMeta(single.dishName || d.nameVi || 'Món ăn')
                : { displayName: single.dishName || d.nameVi || 'Món ăn' };
            state.cookHomeShoppingHandoff = {
                recipeId: d.recipeId || single.recipeId || null,
                dishName: parsed.displayName,
                people: Number(d.servings || single.people || 2) || 2,
                ingredients: d.ingredients.map((i) => ({
                    ingredientId: i.ingredientId ?? null,
                    nameVi: typeof cleanIngredientNameVi === 'function' ? cleanIngredientNameVi(i.nameVi) : i.nameVi,
                    requiredQuantity: i.requiredQuantity,
                    toBuyQuantity: i.toBuyQuantity ?? i.requiredQuantity,
                    unit: i.unit
                }))
            };
        }
        window.FoodAINearby?.setFilters?.({ mode: 'grocery', category: 'all' });
        navigate('nearby', false);
        return;
    }
    if(action==='cook-recalculate'){void window.FoodAICookHome.recompute(false);return;}
	if (['chain-registry-load','chain-compare','chain-find-stores'].includes(action)) {
		if (!await recommendationChainAction(action,target)) showToast('Chọn từ 1 đến 5 chuỗi hợp lệ hoặc thử tải lại dữ liệu.');
		if (isRecommendationView(state.view)) render();
		return;
	}
	if (action === 'shopping-scope' || action === 'shopping-find-stores') {
		if (!isRecommendationView(state.view)) return;
		const revision = Number(target.dataset.shoppingRevision), scope = target.dataset.shoppingScope;
		const accepted = action === 'shopping-scope' ? setRecommendationShoppingScope(revision, scope) : openShoppingFoodStores(revision);
		if (!accepted) { showToast('Danh sách mua sắm không còn hợp lệ. Hãy chọn lại từ kết quả hiện tại.'); return; }
		if (action === 'shopping-scope') {
			render();
			app.querySelector(`[data-action="shopping-scope"][data-shopping-scope="${scope}"]`)?.focus();
		}
		return;
	}
	if (action === 'recommendation-eat-out') {
		if (!isRecommendationView(state.view)) return;
		if (!openRecommendationEatOut()) showToast('Hãy đăng nhập lại để tìm địa điểm ăn uống.');
		return;
	}
	if (action === 'meal-select' || action === 'meal-find-stores') {
		if (!isRecommendationView(state.view)) return;
		const revision = Number(target.dataset.mealRevision), index = Number(target.dataset.mealIndex);
		const selected = action === 'meal-select' ? selectRecommendationMeal(revision, index) : openMealFoodStores(revision, index);
		if (!selected) { showToast('Bữa ăn không còn hợp lệ. Hãy chọn lại từ kết quả hiện tại.'); return; }
		if (action === 'meal-select') {
			render();
			app.querySelector(`[data-action="meal-find-stores"][data-meal-index="${index}"]`)?.focus();
			app.querySelector(`[data-action="meal-select"][data-meal-index="${index}"]`)?.closest('section')?.querySelectorAll('details').forEach(detail => { detail.open = true; });
		}
		return;
	}
	if (action === 'nearby-locate') {
		if (state.authenticated && state.view === 'nearby')
			await window.FoodAILocation.requestCurrentPosition({ userInitiated: event.isTrusted });
		return;
	}
	if (action === 'nearby-clear') { window.FoodAILocation.clear(); return; }
	if (action === 'nearby-search') {
		if (state.authenticated && state.view === 'nearby') await window.FoodAINearby.search({ userInitiated: event.isTrusted });
		return;
	}
	if (action === 'nearby-place') {
		window.FoodAINearbyMap.focus(target.dataset.placeId);
		return;
	}
	if (action === 'nearby-mode') {
		if (state.authenticated && state.view === 'nearby' && ['grocery', 'restaurant'].includes(target.dataset.mode)) {
			state.nearbyMode = target.dataset.mode;
			window.FoodAINearby.setFilters({ mode: target.dataset.mode });
		}
		return;
	}
	if (action.startsWith("auth-")) { navigate(action); return; }
	if (action === "logout") {
		stopRecognitionPolling();
		clearAllCookRecipeConfigs();
		window.FoodAIChatbox?.reset?.();
		window.FoodAIAdminReset?.();
		window.FoodAIEatOutWorkspace?.resetSession?.();
		window.FoodAIUnifiedLocation?.resetAll?.();
		if (typeof invalidateAllNutritionContexts === "function") invalidateAllNutritionContexts({ resetRecommendationDate: true });
		if (state.selectedImage?.startsWith('blob:')) URL.revokeObjectURL(state.selectedImage);
		state.recognitionSession = null; state.selectedFile = null; state.selectedImage = null; state.mealReview = null; state.saveDialogDefaultDate = null;
		setToken(null); state.authenticated = false; state.user = null; state.me = null; state.setupGoal = null;
		showToast("Đã đăng xuất khỏi FoodAI."); navigate("auth-login", false); return;
	}
	if (action === "recognition-upload") {
		state.saveDialogDefaultDate = null;
		navigate("recognition-upload");
		return;
	}
	if (action === "browse") { fileInput.click(); return; }
	if (action === "recognition-processing") {
		if (state.selectedFile) await uploadAndCreateRecognitionSession(state.selectedFile);
		else navigate(action);
		return;
	}
	if (action === "refresh-recognition" && state.recognitionSession?.sessionId) {
		void beginRecognitionPolling(state.recognitionSession.sessionId);
		return;
	}
	if (action === "retry-recognition") {
		if (state.selectedFile) await uploadAndCreateRecognitionSession(state.selectedFile);
		else showToast("Hãy chọn lại ảnh để thử nhận diện.");
		return;
	}
	if (action === "open-camera") { await openCamera(); return; }
	if (action === "webcam-close" || (action === "webcam-overlay-close" && event.target === target)) {
		stopWebcamStream();
		navigate("recognition-upload");
		return;
	}
	if (action === "webcam-capture") { await captureWebcamImage(); return; }
	if (action === "remove-image") {
		stopRecognitionPolling();
		if (state.selectedImage?.startsWith("blob:")) URL.revokeObjectURL(state.selectedImage);
		state.selectedImage = null; state.selectedFile = null; state.recognitionSession = null; state.mealReview = null;
		navigate("recognition-upload"); return;
	}
	if (window.FoodAIMealReview) {
		const review = window.FoodAIMealReview;
		if (action === "review-start-manual") {
			if (state.recognitionSession?.status === "COMPLETED") {
				review.ensureFromSession(state.recognitionSession);
				review.addManualCard();
				navigate("recognition-multi");
			} else {
				stopRecognitionPolling();
				review.startManual();
				navigate("recognition-manual");
			}
			return;
		}
		if (action === "review-add-manual") { review.addManualCard(); return; }
		if (action === "review-remove") { review.removeCard(target.dataset.card); return; }
		if (action === "review-restore") { review.restoreCard(target.dataset.card); return; }
		if (action === "review-retry-catalog") { review.retryCatalog(target.dataset.foodId); return; }
	}
	if (action === "meal-choice") {
        state.mealChoice = target.dataset.meal;
        target.parentElement.querySelectorAll("button").forEach(button => button.classList.toggle("is-selected", button === target));
        return;
    }
	if (action === "close-modal") {
		const isOverlay = target.classList.contains("modal-overlay");
		if (!isOverlay || event.target === target) {
			document.querySelector(".modal-overlay")?.remove();
		}
		return;
	}
	if (action === "save-meal") {
		const saveButton = target;
		if (saveButton.disabled) return;
		saveButton.disabled = true;
		if (state.mealReview && window.FoodAIMealReview) {
			try {
				const dateInput = document.querySelector(".modal-dialog input[type='date']");
				const date = dateInput?.value || localDateInputValue();
				const mealType = selectedMealType();
				if (!mealType) throw new Error("Hãy chọn loại bữa ăn hợp lệ.");
				const saved = await window.FoodAIMealReview.save(mealType, localOffsetDateTime(date));
				if (!saved) return; // a save is already in progress
				window.FoodAIMealReview.reset();
				if (state.selectedImage?.startsWith("blob:")) URL.revokeObjectURL(state.selectedImage);
				state.recognitionSession = null;
				state.selectedImage = null;
				state.selectedFile = null;
				state.saveDialogDefaultDate = null;
				if (typeof invalidateAllNutritionContexts === 'function') invalidateAllNutritionContexts();
				else {
					state.dashboardSummary = null;
					state.dashboardMeals = null;
					if (typeof invalidateDashboardContext === 'function') invalidateDashboardContext();
					if (typeof invalidateNextMealRecommendations === 'function') invalidateNextMealRecommendations();
					window.FoodAIEatOutWorkspace?.invalidate?.();
				}
				if (typeof refreshStreakDays === "function") refreshStreakDays().catch(() => {});
				document.querySelector(".modal-overlay")?.remove();
				state.diaryDate = date;
				navigate("diary", false);
				showToast("Đã lưu bữa ăn vào nhật ký.");
			} catch (error) {
				document.querySelector(".modal-overlay")?.remove();
				if (state.view === "recognition-save") navigate(state.mealReview?.sessionId ? "recognition-multi" : "recognition-manual");
				showToast(error.message || "Không thể lưu bữa ăn vào nhật ký.");
			} finally {
				saveButton.disabled = false;
			}
			return;
		}
		try {
			const session = state.recognitionSession;
			const items = Array.isArray(session?.items) ? session.items : [];
			if (session?.status !== "COMPLETED" || !items.length) {
				throw new Error("Chưa có kết quả nhận diện để lưu.");
			}
			const dateInput = document.querySelector(".modal-dialog input[type='date']");
			const date = dateInput?.value || localDateInputValue();
			const mealType = selectedMealType();
			if (!mealType) throw new Error("Hãy chọn loại bữa ăn hợp lệ.");
			const eatenAt = localOffsetDateTime(date);

            for (const item of items.filter(i => i.status !== "REJECTED" && i.includeInDiary !== false)) {
                const raw = Object.hasOwn(item, "userGrams") ? item.userGrams : item.estimatedGrams;
                if (raw != null && raw !== "") {
                    const num = nullableNumber(raw);
                    if (num == null) throw new Error("Khối lượng không hợp lệ.");
                    if (num < 0.01) throw new Error("Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
                    if (num > 5000) throw new Error("Khối lượng không được vượt quá 5.000 g.");
                }
            }
			const diaryItems = [];
			for (const item of items) {
				if (item.status === "REJECTED" || item.includeInDiary === false) continue;
				if (!item.id) throw new Error("Thiếu mã món nhận diện; không thể xác nhận món này.");
				const foodId = item.selectedFoodId || item.predictedFoodId;
				if (!foodId) throw new Error(`Chưa ánh xạ món "${item.predictedLabel || "không xác định"}" sang món ăn trong danh mục.`);
				const grams = recognitionQuantity(item);
				const review = item.status === "CONFIRMED"
					? null
					: await confirmRecognitionItem(session.sessionId, item.id, {
						status: "CONFIRMED",
						foodId,
						...(Number.isFinite(grams) && grams > 0 ? { consumedGrams: grams } : {})
					});
				if (review?.items) {
					const updated = review.items.find((result) => result.id === item.id);
					if (updated) Object.assign(item, updated);
				}
				const diaryItem = { recognitionItemId: item.id };
				if (Number.isFinite(grams) && grams > 0) diaryItem.consumedGrams = grams;
				diaryItems.push(diaryItem);
			}
			if (!diaryItems.length) throw new Error("Không có món nào được xác nhận để lưu.");

			await saveRecognitionMeal({
				mealType,
				eatenAt,
				items: diaryItems
			});
			if (state.selectedImage?.startsWith("blob:")) URL.revokeObjectURL(state.selectedImage);
			state.recognitionSession = null;
			state.selectedImage = null;
			state.selectedFile = null;
			state.saveDialogDefaultDate = null;
			if (typeof invalidateAllNutritionContexts === 'function') invalidateAllNutritionContexts();
			else {
				state.dashboardSummary = null;
				state.dashboardMeals = null;
				if (typeof invalidateDashboardContext === 'function') invalidateDashboardContext();
				if (typeof invalidateNextMealRecommendations === 'function') invalidateNextMealRecommendations();
				window.FoodAIEatOutWorkspace?.invalidate?.();
			}
			if (typeof refreshStreakDays === "function") refreshStreakDays().catch(() => {});
			document.querySelector(".modal-overlay")?.remove();
			state.diaryDate = date;
			navigate("diary", false);
			showToast("Đã lưu bữa ăn vào nhật ký.");
		} catch (error) {
			showToast(error.message || "Không thể lưu bữa ăn vào nhật ký.");
		} finally {
			saveButton.disabled = false;
		}
		return;
	}
	if (action === "save-meal-dismiss") { document.querySelector(".modal-overlay")?.remove(); return; }
	if (action === "select-choice") {
		if (target.disabled) return;
		const cards = [...target.parentElement.querySelectorAll(".choice-card")];
		cards.forEach((item) => item.classList.remove("is-selected"));
		target.classList.add("is-selected");
		const parsedIdx = Number(target.dataset.goalIndex);
		state.setupGoal = Number.isInteger(parsedIdx) ? parsedIdx : cards.indexOf(target);
		state.setupGoalPreview = null;
		state.setupGoalPreviewError = null;
		return;
	}
	if (action === "date-prev" || action === "date-next") {
		await loadDiaryForDate(shiftCalendarDate(state.diaryDate, action === "date-prev" ? -1 : 1));
		return;
	}
	if (action === "diary-date-picker") {
		const pickerInput = document.querySelector("#diary-date-picker");
		if (!pickerInput) return;
		try {
			if (typeof pickerInput.showPicker === "function") pickerInput.showPicker();
			else pickerInput.click();
		} catch (error) {
			pickerInput.click();
		}
		return;
	}
	if (action === "diary-retry") { await loadDiaryForDate(); return; }
	if (action === "portion") { showToast("Bạn có thể điều chỉnh khẩu phần trong hồ sơ món ăn."); return; }
    if (action === "edit-recognition-food") {
        state.editRecognitionItemId = Number(target.dataset.itemId);
        navigate("recognition-search"); return;
    }
    if (action === "catalog-prev" || action === "catalog-next") {
        await loadCatalog(state.search, (state.catalogPage || 0) + (action === "catalog-next" ? 1 : -1)); return;
    }
    if (action === "choose-food") {
        const food = state.catalogItems?.find(f => f.id === Number(target.dataset.foodId));
        const item = state.recognitionSession?.items?.find(i => i.id === state.editRecognitionItemId);
        if (food && item && item.status === "PREDICTED") {
            item.selectedFoodId = food.id; item.selectedFoodName = food.nameVi; item.nutrition = null;
            navigate("recognition-single");
        }
        return;
    }

	if (action === "next-meal-refresh") { loadNextMealRecommendations(); return; }
	if (action === "next-meal-swap") {
		if (typeof nextMealState !== "undefined") { nextMealState.offset = (nextMealState.offset || 0) + 3; render(); }
		return;
	}
	if (action === "nm-budget-preset") {
		if (typeof nextMealState !== "undefined") {
			nextMealState.maxBudgetVnd = target.dataset.budget || "";
			loadNextMealRecommendations();
		}
		return;
	}
	if (action === "rec-budget-preset") {
		const b = target.dataset.budget || "";
		const form = document.getElementById("recommendation-form");
		if (form && form.elements.budgetVnd && b) {
			form.elements.budgetVnd.value = b;
			if (typeof recommendationState !== "undefined") recommendationState.input.budgetVnd = b;
		}
		return;
	}
	if (action === "rec-allow-unverified") {
		const form = document.getElementById("recommendation-form");
		if (form && form.elements.allowUnverifiedCost) {
			form.elements.allowUnverifiedCost.checked = true;
			submitRecommendation(form);
		}
		return;
	}
	if (action === "diary-go-today") {
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : state.diaryDate;
		await loadDiaryForDate(today);
		return;
	}
	if (action === "diary-sync-recommendations") {
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
		const targetDate = target.dataset.targetDate || state.diaryDate || today;
		applyRecommendationDateSelection(targetDate, targetDate === today ? "TODAY" : "CUSTOM");
		navigate("recommendations", false);
		return;
	}
	if (action === "rec-date-today") {
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
		applyRecommendationDateSelection(today, "TODAY");
		if (typeof showToast === "function") showToast("Đã đặt ngày áp dụng gợi ý về hôm nay.");
		return;
	}
	if (action === "rec-use-diary-date") {
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
		const targetDate = target.dataset.targetDate || state.diaryDate || today;
		applyRecommendationDateSelection(targetDate, targetDate === today ? "TODAY" : "CUSTOM");
		const label = typeof formatViDateShort === "function" ? formatViDateShort(targetDate) : targetDate;
		if (typeof showToast === "function") showToast(`Đang hiển thị gợi ý theo nhật ký ngày ${label}.`);
		return;
	}
	if (action === "save-date-today") {
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
		state.saveDialogDefaultDate = today;
		const inp = typeof document !== "undefined" ? document.getElementById("save-diary-date") : null;
		if (inp && today) inp.value = today;
		const warn = typeof document !== "undefined" ? document.getElementById("save-diary-date-notice") : null;
		if (warn) warn.hidden = true;
		return;
	}
	if (action === "diary-add-meal") {
		state.mealChoice = target.dataset.mealName || "Bữa trưa";
		state.saveDialogDefaultDate = state.diaryDate || (typeof localDateInputValue === "function" ? localDateInputValue() : null);
		navigate("recognition-upload");
		return;
	}
	if (action.startsWith("diary-") && typeof handleDiaryItemAction === "function") {
		if (await handleDiaryItemAction(action, target)) return;
	}
	if (action.startsWith("admin-") && typeof handleAdminAction === "function") {
		if (await handleAdminAction(action, target, event)) return;
	}
	if (action === "ob-toggle-pref") {
		const d = ensureOnboardingDraft();
		const key = target.dataset.key;
		const label = target.dataset.label;
		const idx = d.preferences.findIndex((x) => x.key === key);
		if (idx >= 0) d.preferences.splice(idx, 1);
		else d.preferences.push({ key, label });
		render();
		return;
	}
	if (action === "ob-allergy-status") {
		const d = ensureOnboardingDraft();
		d.allergyDeclarationStatus = target.dataset.status || "UNDECLARED";
		if (d.allergyDeclarationStatus !== "HAS_ALLERGIES") d.allergies = [];
		render();
		return;
	}
	if (action === "ob-toggle-allergy") {
		const d = ensureOnboardingDraft();
		const key = target.dataset.key;
		const label = target.dataset.label;
		const idx = d.allergies.findIndex((x) => x.key === key);
		if (idx >= 0) d.allergies.splice(idx, 1);
		else d.allergies.push({ key, label });
		d.allergyDeclarationStatus = d.allergies.length ? "HAS_ALLERGIES" : "UNDECLARED";
		render();
		return;
	}
	if (action === "ob-skip" || action === "ob-complete") {
		const d = ensureOnboardingDraft();
		const isComplete = action === "ob-complete";
		const payload = {
			onboardingStatus: isComplete ? "COMPLETED" : "SKIPPED",
			ageGroup: d.ageGroup || "UNSPECIFIED",
			allergyDeclarationStatus: d.allergies.length ? "HAS_ALLERGIES" : (d.allergyDeclarationStatus || "UNDECLARED"),
			allergies: d.allergies,
			preferences: d.preferences,
			dietaryNotes: d.dietaryNotes ? d.dietaryNotes.trim() : null
		};
		if (d.fullName && d.fullName.trim()) payload.fullName = d.fullName.trim();
		try {
			const updated = await profileApi.patchProfile(payload);
			state.me = updated;
			if (updated?.user) state.user = updated.user;
			state.onboardingDraft = null;
			showToast(isComplete ? "Đã lưu thiết lập cá nhân!" : "Đã bỏ qua bước thiết lập nhanh.");
			navigate("dashboard", false);
		} catch (error) {
			showToast(error.message || "Không thể lưu thiết lập.", "error");
		}
		return;
	}
	if (action === "apply-recommendation") { state.mealChoice = "Bữa tối"; navigate("recognition-save"); return; }
	if (action === "connect") { showToast("Tính năng đồng bộ sẽ được kết nối với backend."); return; }
	if (action === "notifications") { showToast("Bạn đã cập nhật nhật ký hôm nay."); return; }
	if (action === "resend-code") { showToast("Khôi phục mật khẩu hiện chưa được hỗ trợ."); return; }
	if (action === "export") { showToast("Bản xuất dữ liệu mẫu đã sẵn sàng."); return; }
	if (action === "diary" || action === "trends") { navigate(action); return; }
	if (action === "setup-goal" && state.view === "setup-health") { const saved = await saveSetupHealth(); if (saved) navigate("setup-goal"); return; }
	if (action === "setup-health" && state.view === "setup-goal") { readSetupTargetWeight(); navigate("setup-health"); return; }
	if (action === "setup-calories" && state.view === "setup-goal") { await loadSetupGoalPreview(); return; }
	if (action === "retry-goal-preview") { await loadSetupGoalPreview(); return; }
	if (action === "dashboard" && state.view === "setup-calories" && getToken()) { await finishSetupGoal(); return; }
	navigate(action);
});

app.addEventListener("submit", async (event) => {
	const form = event.target.closest("[data-auth-form]");
	if (!form) return;
	event.preventDefault();
	const data = new FormData(form);
	const view = form.dataset.authForm;
	if (view === "auth-register") {
		if (data.get("password") !== data.get("confirm")) { showToast("Mật khẩu xác nhận chưa trùng khớp."); return; }
		try {
			await authApi.register({ fullName: data.get("name"), email: data.get("email"), password: data.get("password") });
			showToast("Đăng ký thành công! Hãy đăng nhập với email vừa tạo.");
			navigate("auth-login", false);
		} catch (error) { showToast(error.message); }
	} else if (["auth-forgot", "auth-verify", "auth-reset"].includes(view)) {
		showToast("Khôi phục mật khẩu hiện chưa được hỗ trợ."); navigate("auth-login");
	} else {
		if (!data.get("email") || !data.get("password")) { showToast("Hãy nhập email và mật khẩu."); return; }
		try {
			const response = await authApi.login({ email: data.get("email"), password: data.get("password") });
			setToken(response.accessToken);
			state.authenticated = false;
			state.user = null;
			state.me = null;
			await fetchMe();
			if (typeof refreshStreakDays === "function") refreshStreakDays();
			showToast(`Chào mừng ${response.user?.fullName || "bạn"} quay trở lại FoodAI!`);
			if (state.user?.role === "ADMIN") {
				navigate("admin", false);
			} else {
				navigate(typeof shouldShowOnboarding === "function" && shouldShowOnboarding(state.me) ? "onboarding" : "dashboard", false);
			}
		} catch (error) {
			setToken(null);
			state.authenticated = false;
			state.user = null;
			state.me = null;
			navigate("auth-login", false);
			showToast(error.message);
		}
	}
});

app.addEventListener("input", (event) => {
    const reviewApiUi = window.FoodAIMealReview;
    if (reviewApiUi && state.mealReview) {
        const d = event.target.dataset;
        if (d.reviewGrams) { reviewApiUi.onGramsInput(d.reviewGrams, event.target.value); return; }
        if (d.reviewQty) { reviewApiUi.onQtyInput(d.reviewQty, event.target.value); return; }
        if (d.reviewCustomName) { reviewApiUi.onCustomNameInput(d.reviewCustomName, event.target.value); return; }
        if (d.reviewVariantFilter) { reviewApiUi.onVariantFilter(d.reviewVariantFilter, event.target.value); return; }
    }
    if (event.target.id === 'cook-catalog-search') {
        state.cookCatalogQuery = event.target.value;
        refreshCookHomeView();
        return;
    }
    if (event.target.closest('#cook-single-controls') && state.selectedCookDish) {
        const input = event.target;
        if (input.dataset.cookPeople !== undefined) {
            const p = Math.min(20, Math.max(1, Number(input.value) || 1));
            state.selectedCookDish.people = p;
        } else if (input.dataset.cookPantryKey) {
            const key = input.dataset.cookPantryKey;
            const unit = input.dataset.cookPantryUnit;
            const qty = Number(input.value);
            if (!state.selectedCookDish.pantryMap) state.selectedCookDish.pantryMap = {};
            if (Number.isFinite(qty) && qty > 0) state.selectedCookDish.pantryMap[key] = { quantity: qty, unit };
            else delete state.selectedCookDish.pantryMap[key];
        }
        return;
    }
    if(event.target.closest('#cook-home-form')){
        const input=event.target;
        if(input.dataset.cookPantry){
            const values=JSON.parse(window.FoodAICookHome.getSnapshot().input.pantry).filter(p=>p.ingredientId!==Number(input.dataset.cookPantry));
            if(Number(input.value)>0)values.push({ingredientId:Number(input.dataset.cookPantry),quantity:Number(input.value),unit:input.dataset.unit});
            window.FoodAICookHome.change({pantry:JSON.stringify(values)},true);
        }else if(input.name)window.FoodAICookHome.change({[input.name]:input.type==='checkbox'?input.checked:input.value},true);
        return;
    }
    if (event.target.dataset.itemGrams) {
        const itemId = Number(event.target.dataset.itemGrams);
        const item = state.recognitionSession?.items?.find(i => i.id === itemId);
        if (item) {
            item.userGrams = event.target.value;
            const foodId = item.selectedFoodId || item.predictedFoodId;
            const rawVal = event.target.value.trim();
            const grams = rawVal === "" ? NaN : Number(rawVal);
            if (!window.__recogGramsTimers) window.__recogGramsTimers = new Map();
            const prevTimer = window.__recogGramsTimers.get(itemId);
            if (prevTimer) clearTimeout(prevTimer);

            const updateNutritionDom = () => {
                const nutEl = document.querySelector(`[data-recog-item-nutr="${itemId}"]`);
                if (nutEl) {
                    const n = item.nutrition;
                    const hasNutr = n && n.caloriesKcal != null;
                    nutEl.classList.toggle("has-data", !!hasNutr);
                    nutEl.textContent = hasNutr
                        ? `${nutritionText(n.caloriesKcal, " kcal")} · Đạm ${nutritionText(n.proteinG, "g")} · Tinh bột ${nutritionText(n.carbsG, "g")} · Béo ${nutritionText(n.fatG, "g")}`
                        : (item.nutritionError || "Chưa có dữ liệu dinh dưỡng xác minh cho món này.");
                }
                const totalEl = document.querySelector("[data-recog-total]");
                if (totalEl && state.recognitionSession?.items) {
                    totalEl.textContent = summaryText(summarizeNutrition(state.recognitionSession.items.filter(i => i.status !== "REJECTED")));
                }
            };

            if (foodId && Number.isFinite(grams) && grams > 0 && typeof nutritionApi?.calculate === "function") {
                const timer = setTimeout(() => {
                    nutritionApi.calculate(foodId, grams).then((nut) => {
                        if (Number(item.userGrams) === grams) {
                            item.nutrition = nut;
                            item.nutritionError = null;
                            updateNutritionDom();
                        }
                    }).catch((err) => {
                        if (Number(item.userGrams) === grams) {
                            item.nutrition = null;
                            item.nutritionError = err?.message || null;
                            updateNutritionDom();
                        }
                    });
                }, 400);
                window.__recogGramsTimers.set(itemId, timer);
            } else {
                item.nutrition = null;
                item.nutritionError = null;
                updateNutritionDom();
            }
        }
        return;
    }
    if (event.target.id === "food-search") {
        state.search = event.target.value;
        clearTimeout(catalogSearchTimer);
        catalogSearchTimer = setTimeout(() => loadCatalog(state.search), 250);
    }

	if (event.target.id === "ob-name") { ensureOnboardingDraft().fullName = event.target.value; return; }
	if (event.target.id === "ob-age-group") { ensureOnboardingDraft().ageGroup = event.target.value; render(); return; }
	if (event.target.id === "ob-notes") { ensureOnboardingDraft().dietaryNotes = event.target.value; return; }
	if (event.target.closest(".otp-inputs")) {
		const inputs = [...document.querySelectorAll(".otp-inputs input")];
		const index = inputs.indexOf(event.target);
		if (event.target.value && index < inputs.length - 1) inputs[index + 1].focus();
	}
	if (event.target.id === 'eat-out-region') {
		window.FoodAIEatOutPage?.setRegion(event.target.value);
		return;
	}
});

app.addEventListener("change", (event) => {
	if (window.FoodAIMealReview && state.mealReview) {
		const d = event.target.dataset;
		if (d.reviewFood) { window.FoodAIMealReview.onFoodChange(d.reviewFood, event.target.value); return; }
		if (d.reviewVariant) { window.FoodAIMealReview.onVariantChange(d.reviewVariant, event.target.value); return; }
		if (d.reviewPortion) { window.FoodAIMealReview.onPortionChange(d.reviewPortion, event.target.value); return; }
	}
	if (event.target.dataset.cookCheckItem !== undefined) {
		const single = state.selectedCookDish;
		const d = single?.result;
		if (typeof toggleCookChecklistItem === 'function' && typeof resolveCookAccountScope === 'function' && typeof resolveCookDishKey === 'function') {
			const dishKey = resolveCookDishKey(single, d);
			toggleCookChecklistItem(resolveCookAccountScope(), dishKey, event.target.dataset.cookCheckItem, Boolean(event.target.checked));
		}
		const checks = [...document.querySelectorAll("[data-cook-check-item]")];
		const doneCount = checks.filter((c) => c.checked).length;
		const badge = document.querySelector("[data-cook-checklist-progress]");
		if (badge) badge.textContent = `Đã chuẩn bị ${doneCount}/${checks.length}`;
		return;
	}
	if (event.target.dataset.ulocConsent && window.FoodAIUnifiedLocation) {
		const sc = window.FoodAIUnifiedLocation.getScope(event.target.dataset.ulocConsent);
		sc.consent = Boolean(event.target.checked);
		if (typeof render === "function") render();
		return;
	}
	if (event.target.id === 'nearby-consent') { window.FoodAINearby.setConsent(event.target.checked); return; }
	if (event.target.id === 'nearby-category') { window.FoodAINearby.setFilters({ category: event.target.value }); return; }
	if (event.target.id === 'nearby-radius') { window.FoodAINearby.setFilters({ radiusMeters: Number(event.target.value) }); return; }
    if (event.target.dataset.logItem) {
        const item = state.recognitionSession?.items?.find(i => i.id === Number(event.target.dataset.logItem));
        if (item) item.includeInDiary = event.target.checked;
    }
	if (event.target.dataset?.recEffectiveDate !== undefined) {
		const picked = String(event.target.value || "").trim();
		if (/^\d{4}-\d{2}-\d{2}$/.test(picked)) {
			const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
			applyRecommendationDateSelection(picked, picked === today ? "TODAY" : "CUSTOM");
		}
		return;
	}
	if (event.target.id === "save-diary-date") {
		const picked = String(event.target.value || "").trim();
		const today = typeof localDateInputValue === "function" ? localDateInputValue() : "";
		const warn = typeof document !== "undefined" ? document.getElementById("save-diary-date-notice") : null;
		if (warn && today && picked) {
			const isNonToday = picked !== today;
			warn.hidden = !isNonToday;
			const txt = warn.querySelector?.("[data-save-date-notice-text]");
			if (txt && isNonToday) {
				const fmt = (iso) => (typeof formatViDateShort === "function" ? formatViDateShort(iso) : iso);
				txt.textContent = `Bạn đang lưu bữa ăn vào ngày ${fmt(picked)} (không phải hôm nay ${fmt(today)}).`;
			}
		}
		return;
	}
	const diaryDate = event.target.closest("#diary-date-picker");
	if (diaryDate?.value) {
		loadDiaryForDate(diaryDate.value);
		return;
	}
	const select = event.target.closest("[data-setting]");
	if (!select) return;
	if (!getToken()) { showToast("Đăng nhập để đồng bộ cài đặt với FoodAI."); return; }
	if ((select.dataset.setting === "energyUnit" && select.value !== "KCAL") || (select.dataset.setting === "weightUnit" && select.value !== "KG")) {
		showToast("Hiện chỉ hỗ trợ hiển thị kcal và kg."); return;
	}
	const payload = {};
	if (select.dataset.setting === "energyUnit") payload.energyUnit = select.value;
	else if (select.dataset.setting === "weightUnit") payload.weightUnit = select.value;
	else if (select.dataset.setting === "dailyRemindersEnabled") payload.dailyRemindersEnabled = select.value === "on";
	if (!Object.keys(payload).length) return;
	profileApi.patchSettings(payload).then((me) => { state.me = me; showToast("Đã đồng bộ cài đặt FoodAI."); }).catch((error) => showToast(error.message));
});

fileInput.addEventListener("change", () => {
	const file = fileInput.files?.[0];
	if (!file) return;
	fileInput.value = "";
	if (!isValidRecognitionImage(file)) return;
	uploadAndCreateRecognitionSession(file);
});

cameraFileInput.addEventListener("change", () => {
	const file = cameraFileInput.files?.[0];
	cameraFileInput.value = "";
	if (!file) return;
	if (!isValidRecognitionImage(file)) {
		navigate("recognition-upload");
		return;
	}
	navigate("recognition-upload");
	uploadAndCreateRecognitionSession(file);
});

window.addEventListener("pagehide", stopWebcamStream);
window.addEventListener("pagehide", stopRecognitionPolling);
window.addEventListener('pagehide',()=>window.FoodAICookHome?.clear());
if (typeof document?.addEventListener === "function") {
	document.addEventListener("keydown", (event) => {
		if (event.key === "Escape") {
			if (window.FoodAIAdminState?.modal) {
				window.FoodAIAdminState.modal = null;
				if (typeof render === "function") render();
			} else {
				document.querySelector(".modal-overlay")?.remove();
			}
		}
	});
}

app.addEventListener("dragover", (event) => {
	const zone = event.target.closest("[data-dropzone]");
	if (zone) { event.preventDefault(); zone.classList.add("is-dragging"); }
});
app.addEventListener("dragleave", (event) => event.target.closest("[data-dropzone]")?.classList.remove("is-dragging"));
app.addEventListener("drop", (event) => {
	const zone = event.target.closest("[data-dropzone]");
	if (!zone) return;
	event.preventDefault(); zone.classList.remove("is-dragging");
	const file = event.dataTransfer.files?.[0];
	if (!isValidRecognitionImage(file)) return;
	uploadAndCreateRecognitionSession(file);
});
}
