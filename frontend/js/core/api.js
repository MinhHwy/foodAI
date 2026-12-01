const API_BASE = window.FoodAIConfig.apiBaseUrl;
const TOKEN_KEY = "foodai-token";

const SEX_LABELS = { MALE: "Nam", FEMALE: "Nữ", UNSPECIFIED: "Chưa xác định" };
const ACTIVITY_LABELS = {
	SEDENTARY: "Ít vận động",
	LIGHT: "Vận động nhẹ (1-3 ngày / tuần)",
	MODERATE: "Vận động vừa (3-5 ngày / tuần)",
	ACTIVE: "Vận động nhiều (6-7 ngày / tuần)",
	VERY_ACTIVE: "Vận động rất nhiều (2 lần / ngày)"
};
const GOAL_LABELS = { LOSE: "Giảm cân", MAINTAIN: "Duy trì cân nặng", GAIN: "Tăng cân & Cơ" };

function getToken() {
	try { return localStorage.getItem(TOKEN_KEY); } catch (error) { return null; }
}

function setToken(token) {
	try { if (token) localStorage.setItem(TOKEN_KEY, token); else localStorage.removeItem(TOKEN_KEY); } catch (error) { /* blocked storage */ }
}

async function apiFetch(path, options = {}) {
	const method = options.method || "GET";
	const auth = options.auth !== false;
	const headers = {};
	if (options.body !== undefined) headers["Content-Type"] = "application/json";
	const token = auth ? getToken() : null;
	if (token) headers["Authorization"] = `Bearer ${token}`;
	const controller = new AbortController();
	const abort = () => controller.abort();
	if (options.signal?.aborted) abort();
	else options.signal?.addEventListener("abort", abort, { once: true });
	const timer = setTimeout(abort, options.timeoutMs ?? window.FoodAIConfig.requestTimeoutMs ?? 15000);
	let response;
	let payload = null;
	try {
		response = await fetch(`${API_BASE}${path}`, {
			method, headers, signal: controller.signal,
			body: options.formData !== undefined
				? options.formData
				: options.body === undefined ? undefined : JSON.stringify(options.body)
		});
		try { payload = await response.json(); } catch (error) { if (controller.signal.aborted) throw error; }
	} catch (error) {
		if (options.signal?.aborted) throw new DOMException('Cancelled', 'AbortError');
		if (controller.signal.aborted) throw new Error('Yêu cầu quá thời gian chờ. Hãy kiểm tra kết quả trước khi thử lại.');
		throw new Error("Không kết nối được máy chủ FoodAI. Hãy đảm bảo backend đang chạy trên " + API_BASE + ".");
	} finally {
		clearTimeout(timer);
		options.signal?.removeEventListener("abort", abort);
	}
	if (auth && getToken() !== token) {
		const stale = new Error('Phiên đăng nhập đã thay đổi. Hãy thực hiện lại thao tác.');
		stale.status = 401;
		throw stale;
	}
	if (auth && response.status === 401 && getToken() === token) {
		setToken(null);
		if (typeof stopRecognitionPolling === 'function') stopRecognitionPolling();
		if (typeof stopWebcamStream === 'function') stopWebcamStream();
		state.authenticated = false; state.user = null; state.me = null;
		state.recognitionSession = null;
		if (state.selectedImage?.startsWith('blob:')) URL.revokeObjectURL(state.selectedImage);
		state.selectedImage = null; state.selectedFile = null;
		if (typeof navigate === 'function') navigate('auth-login', false);
	}
	if (!response.ok) {
		const message = (payload && (payload.message || payload.detail || payload.title)) || `Lỗi ${response.status} từ máy chủ.`;
		const error = new Error(message);
		error.status = response.status;
		throw error;
	}
	if (payload?.success === false) throw new Error(payload.message || "Yêu cầu không thành công.");
	return payload;
}

function apiResponseData(response) {
	if (!response || typeof response !== "object" || !Object.hasOwn(response, "data")) {
		throw new Error("Phản hồi từ máy chủ không đúng định dạng.");
	}
	return response.data;
}

const authApi = {
	register: (data) => apiFetch("/api/v1/auth/register", { method: "POST", body: data, auth: false }),
	login: (data) => apiFetch("/api/v1/auth/login", { method: "POST", body: data, auth: false })
};

const foodImageApi = {
	async upload(file) {
		const formData = new FormData();
		formData.append("file", file);
		return apiResponseData(await apiFetch("/api/v1/images/upload", { method: "POST", formData }));
	}
};

const recognitionApi = {
	async createSession(data) {
		return apiResponseData(await apiFetch("/api/v1/recognitions/sessions", { method: "POST", body: data }));
	},
	async getSession(sessionId, options = {}) {
		return apiResponseData(await apiFetch(`/api/v1/recognitions/${encodeURIComponent(sessionId)}`, options));
	},
	async reviewItem(sessionId, itemId, data) {
		return apiResponseData(await apiFetch(
			`/api/v1/recognitions/${encodeURIComponent(sessionId)}/items/${encodeURIComponent(itemId)}/review`,
			{ method: "PATCH", body: data }
		));
	}
};

const nutritionApi = {
	calculate: (foodId, weight) => apiFetch("/api/v1/nutrition/calculate", {
		method: "POST", body: { foodId, weight }
	})
};

const diaryApi = {
	async getHistory(from, to) {
		return apiResponseData(await apiFetch(`/api/v1/diary/history?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`));
	},
	async getDaily(date) {
		return apiResponseData(await apiFetch(`/api/v1/diary/daily?date=${encodeURIComponent(date)}`));
	},
	async saveMeal(mealData) {
		return apiResponseData(await apiFetch("/api/v1/diary/meals", {
			method: "POST", body: mealData
		}));
	}
};

const profileApi = {
	patchProfile: (data) => apiFetch("/api/v1/me/profile", { method: "PATCH", body: data }),
	patchSettings: (data) => apiFetch("/api/v1/me/settings", { method: "PATCH", body: data }),
	putGoals: (goalType) => apiFetch("/api/v1/me/goals", { method: "PUT", body: { goalType: goalType } })
};

const nextMealApi = {
	recommend: (body = {}, options = {}) => apiFetch("/api/v1/recommendations/next-meal", {
		method: "POST", body, signal: options.signal
	}),
	cookHomeDish: (body = {}, options = {}) => apiFetch("/api/v1/recommendations/cook-home/dish", {
		method: "POST", body, signal: options.signal
	})
};

async function fetchMe() {
	const me = await apiFetch("/api/v1/me");
	if (!me?.user?.id || !me.user.email) throw new Error("Thông tin xác thực không hợp lệ.");
	state.user = me.user || null;
	state.me = me;
	state.authenticated = true;
	return me;
}

function fmtNumber(value) {
	if (value == null || value === "") return "—";
	return Number(value).toLocaleString("en-US");
}

function initials(fullName) {
	const part = String(fullName || "User").trim().split(/\s+/).filter(Boolean);
	return (part.map((item) => item[0].toUpperCase()).join("") || "U").slice(0, 3);
}

function profileDisplay() {
	const profile = state.me?.profile;
	const goals = state.me?.goals;
	const goalType = state.me?.goals?.goalType || (state.setupGoal != null ? ["LOSE", "MAINTAIN", "GAIN"][state.setupGoal] : null) || "LOSE";
	const joined = state.user?.createdAt && !isNaN(new Date(state.user.createdAt)) ? new Date(state.user.createdAt) : null;
	if (!profile || !goals) {
		return {
			name: state.user?.fullName || "Tài khoản FoodAI",
			email: state.user?.email || "",
			joined: joined ? `${String(joined.getMonth() + 1).padStart(2, "0")}/${joined.getFullYear()}` : "—",
			heightCm: "170", weightKg: "65.0", ageYears: "21", sex: "Nam",
			activity: "Vận động nhẹ (1-3 ngày / tuần)", daily: "2,000", bmr: "1,650", tdee: "2,200",
			protein: "150g", carbs: "225g", fat: "55g", goalLabel: "Giảm cân",
			updated: "Hôm qua, 07:30"
		};
	}
	const dayNote = goalType === "LOSE" ? "-500 kcal/ngày" : goalType === "GAIN" ? "+300 kcal/ngày" : "duy trì theo TDEE";
	return {
		name: state.user?.fullName || "Tài khoản FoodAI",
		email: state.user?.email || "",
		joined: joined ? `${String(joined.getMonth() + 1).padStart(2, "0")}/${joined.getFullYear()}` : "—",
		heightCm: profile.heightCm != null ? profile.heightCm : "—",
		weightKg: profile.currentWeightKg != null ? Number(profile.currentWeightKg).toFixed(1) : "—",
		ageYears: profile.ageYears != null ? profile.ageYears : "—",
		sex: SEX_LABELS[profile.biologicalSex] || "Chưa xác định",
		activity: ACTIVITY_LABELS[profile.activityLevel] || "Chưa xác định",
		daily: fmtNumber(goals.dailyCaloriesKcal ?? 2000),
		bmr: fmtNumber(goals.estimatedBmrKcal ?? 0),
		tdee: fmtNumber(goals.estimatedTdeeKcal ?? 0),
		protein: `${fmtNumber(goals.proteinTargetG ?? 0)}g`,
		carbs: `${fmtNumber(goals.carbsTargetG ?? 0)}g`,
		fat: `${fmtNumber(goals.fatTargetG ?? 0)}g`,
		goalLabel: GOAL_LABELS[goalType] || "Giảm cân",
		updated: profile.updatedAt ? new Date(profile.updatedAt).toLocaleString("vi-VN", { hour: "2-digit", minute: "2-digit", day: "2-digit", month: "2-digit" }) : "Hôm qua, 07:30",
		dayNote
	};
}
