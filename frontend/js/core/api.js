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
	if (getToken() !== token) {
		if (typeof invalidateAllNutritionContexts === 'function') invalidateAllNutritionContexts({ resetRecommendationDate: true });
		else if (typeof invalidateDashboardContext === 'function') invalidateDashboardContext();
	}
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
			method, headers, signal: controller.signal, cache: "no-store",
			body: options.formData !== undefined
				? options.formData
				: options.body === undefined ? undefined : JSON.stringify(options.body)
		});
		try { payload = await response.json(); } catch (error) { if (controller.signal.aborted) throw error; }
	} catch (error) {
		if (options.signal?.aborted) throw new DOMException('Cancelled', 'AbortError');
		if (controller.signal.aborted) throw new Error('Yêu cầu quá thời gian chờ. Hãy kiểm tra kết quả trước khi thử lại.');
		throw new Error("Không kết nối được máy chủ FoodAI. Hãy đảm bảo backend đang chạy trên " + (API_BASE || (typeof window !== "undefined" && window.location?.origin) || "máy chủ hiện tại") + ".");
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
		if (path.split("?")[0] === "/api/v1/discovery/places" && typeof payload?.error === "string") {
			error.code = payload.error;
		}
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
		const data = apiResponseData(await apiFetch("/api/v1/images/upload", { method: "POST", formData }));
		if (data && typeof data.secureUrl === "string" && data.secureUrl.startsWith("/") && API_BASE) {
			return { ...data, secureUrl: `${API_BASE}${data.secureUrl}` };
		}
		return data;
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
	async getDailySummary(date) {
		const qs = date ? `?date=${encodeURIComponent(date)}` : "";
		return apiResponseData(await apiFetch(`/api/v1/diary/daily-summary${qs}`));
	},
	async saveMeal(mealData) {
		return apiResponseData(await apiFetch("/api/v1/diary/meals", {
			method: "POST", body: mealData
		}));
	},
	async updateMeal(mealId, data) {
		return apiResponseData(await apiFetch(`/api/v1/diary/meals/${encodeURIComponent(mealId)}`, {
			method: "PATCH", body: data
		}));
	},
	async updateItem(mealId, itemId, data) {
		return apiResponseData(await apiFetch(`/api/v1/diary/meals/${encodeURIComponent(mealId)}/items/${encodeURIComponent(itemId)}`, {
			method: "PUT", body: data
		}));
	},
	async deleteMeal(mealId) {
		return apiResponseData(await apiFetch(`/api/v1/diary/meals/${encodeURIComponent(mealId)}`, {
			method: "DELETE"
		}));
	},
	async deleteItem(mealId, itemId) {
		return apiResponseData(await apiFetch(`/api/v1/diary/meals/${encodeURIComponent(mealId)}/items/${encodeURIComponent(itemId)}`, {
			method: "DELETE"
		}));
	}
};

const profileApi = {
	patchProfile: (data) => updateProfileContext("/api/v1/me/profile", { method: "PATCH", body: data }),
	patchSettings: (data) => updateProfileContext("/api/v1/me/settings", { method: "PATCH", body: data }),
	previewGoals: (goalType, targetWeightKg = null) => {
		const body = targetWeightKg != null ? { goalType, targetWeightKg } : { goalType };
		return apiFetch("/api/v1/me/goals/preview", { method: "POST", body });
	},
	putGoals: (goalType, targetWeightKg = null) => {
		const body = targetWeightKg != null ? { goalType, targetWeightKg } : { goalType };
		return updateProfileContext("/api/v1/me/goals", { method: "PUT", body });
	}
};

function invalidateCookHomeContext() {
	if (typeof state !== 'undefined' && state) {
		state.cookHomeCatalog = null;
		state.cookHomeCatalogDate = null;
		state.cookHomeCatalogError = null;
		state.cookHomeCatalogLoading = false;
		state.cookHomeDailyNutrition = null;
		if (state.selectedCookDish?.result) {
			state.selectedCookDish.result = { ...state.selectedCookDish.result, dailyNutrition: null };
		}
	}
	if (typeof window !== 'undefined' && window.FoodAICookHome?.clear) {
		window.FoodAICookHome.clear();
	}
}

function invalidateAllNutritionContexts({ resetRecommendationDate = false } = {}) {
	if (resetRecommendationDate && typeof state !== 'undefined' && state) {
		state.recommendationDateMode = 'TODAY';
		state.recommendationCustomDate = null;
		state.saveDialogDefaultDate = null;
	}
	if (typeof state !== 'undefined' && state) {
		state.dashboardSummary = null;
		state.dashboardMeals = null;
		state.dashboardDailyNutrition = null;
		state.diaryDailyNutrition = null;
	}
	if (typeof invalidateDashboardContext === 'function') invalidateDashboardContext();
	if (typeof invalidateNextMealRecommendations === 'function') invalidateNextMealRecommendations();
	invalidateCookHomeContext();
	if (typeof window !== 'undefined' && window.FoodAIDiscoveryPage?.invalidate) window.FoodAIDiscoveryPage.invalidate();
	if (typeof window !== 'undefined' && window.FoodAIEatOutWorkspace?.invalidate) window.FoodAIEatOutWorkspace.invalidate();
}

async function updateProfileContext(path, options) {
	const me = await apiFetch(path, options);
	invalidateAllNutritionContexts();
	return me;
}

const nextMealApi = {
	recommend: (body = {}, options = {}) => apiFetch("/api/v1/recommendations/next-meal", {
		method: "POST", body: { contractVersion: "DATA_ALGORITHM_V1", includeDiscovery: true, ...body }, signal: options.signal
	}),
	cookHomeDish: (body = {}, options = {}) => apiFetch("/api/v1/recommendations/cook-home/dish", {
		method: "POST", body: { contractVersion: "DATA_ALGORITHM_V1", ...body }, signal: options.signal
	})
};

const eatOutRecommendApi = {
	recommend: (body = {}, options = {}) => apiFetch("/api/v1/recommendations/eat-out", {
		method: "POST", body, signal: options.signal
	})
};

const locationsApi = {
	search: (body = {}, options = {}) => apiFetch("/api/v1/locations/search", {
		method: "POST", body, signal: options.signal, timeoutMs: options.timeoutMs ?? 12000
	}),
	providers: (options = {}) => apiFetch("/api/v1/locations/providers", {
		signal: options.signal
	})
};

const discoveryApi = {
	feed: (params = {}, options = {}) => {
		const qs = new URLSearchParams();
		if (params.q) qs.set("q", params.q);
		if (params.mealType && params.mealType !== "ALL") qs.set("mealType", params.mealType);
		if (params.mode && params.mode !== "ALL") qs.set("mode", params.mode);
		if (params.category && params.category !== "ALL") qs.set("category", params.category);
		if (params.maxBudgetVnd) qs.set("maxBudgetVnd", String(params.maxBudgetVnd));
		if (params.region) qs.set("region", params.region);
		if (Number.isInteger(params.page)) qs.set("page", String(params.page));
		if (Number.isInteger(params.size)) qs.set("size", String(params.size));
		const query = qs.toString();
		return apiFetch(`/api/v1/discovery/feed${query ? `?${query}` : ""}`, { signal: options.signal });
	},
	gacha: (body = {}, options = {}) => apiFetch("/api/v1/discovery/gacha", {
		method: "POST",
		body,
		signal: options.signal
	}),
	places: (params = {}, options = {}) => {
		const qs = new URLSearchParams();
		if (params.q) qs.set("q", String(params.q).trim());
		if (params.dishQuery) qs.set("dishQuery", String(params.dishQuery).trim());
		if (params.category && params.category !== "ALL") qs.set("category", params.category);
		if (params.area) qs.set("area", String(params.area).trim());
		if (params.consent === true && Number.isFinite(params.lat) && Number.isFinite(params.lon)) {
			qs.set("lat", String(params.lat));
			qs.set("lon", String(params.lon));
			qs.set("consent", "true");
			if (Number.isFinite(params.radiusMeters)) qs.set("radiusMeters", String(params.radiusMeters));
		}
		if (params.cursor) qs.set("cursor", String(params.cursor));
		const limit = Number.isFinite(params.limit) ? Math.min(20, Math.max(1, Math.trunc(params.limit))) : 20;
		qs.set("limit", String(limit));
		const query = qs.toString();
		return apiFetch(`/api/v1/discovery/places${query ? `?${query}` : ""}`, { signal: options.signal });
	}
};

function newIdempotencyKey() {
	if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") return crypto.randomUUID();
	return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (c) => {
		const r = (Math.random() * 16) | 0;
		return (c === "x" ? r : (r & 0x3) | 0x8).toString(16);
	});
}

async function adminFetchWithMeta(path, { method = "GET", body, etag } = {}) {
	const token = getToken();
	const headers = { "Content-Type": "application/json" };
	if (token) headers.Authorization = `Bearer ${token}`;
	if (["POST", "PATCH", "DELETE"].includes(method)) headers["Idempotency-Key"] = newIdempotencyKey();
	if (["PATCH", "DELETE"].includes(method) && etag) headers["If-Match"] = etag;
	const apiOrigin = (typeof API_BASE !== "undefined" ? API_BASE : window.FoodAIConfig.apiBaseUrl).replace(/\/api\/v1\/?$/, "");
	const res = await fetch(`${apiOrigin}${path}`, {
		method, headers, body: body !== undefined ? JSON.stringify(body) : undefined
	});
	const text = await res.text();
	let payload = null;
	try { payload = text ? JSON.parse(text) : null; } catch { payload = null; }
	if (!res.ok) {
		const err = new Error(payload?.message || payload?.detail || `Lỗi ${res.status} từ máy chủ.`);
		err.status = res.status;
		err.code = payload?.code || null;
		throw err;
	}
	return { data: apiResponseData(payload), etag: res.headers.get("ETag") || null };
}

const adminApi = {
	summary: async () => (await adminFetchWithMeta("/api/v1/admin/dashboard/summary")).data,
	hitlOverview: async () => (await adminFetchWithMeta("/api/v1/admin/dashboard/hitl-overview")).data,
	trends: async (days = 30) => (await adminFetchWithMeta(`/api/v1/admin/dashboard/trends?days=${encodeURIComponent(days)}`)).data,
	systemHealth: async () => (await adminFetchWithMeta("/api/v1/admin/system-health")).data,
	list: async (resource, params = {}) => {
		const qs = new URLSearchParams();
		Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && String(v).trim() !== "") qs.set(k, String(v).trim()); });
		const qStr = qs.toString();
		return (await adminFetchWithMeta(`/api/v1/admin/${encodeURIComponent(resource)}${qStr ? `?${qStr}` : ""}`)).data;
	},
	get: (resource, id) => adminFetchWithMeta(`/api/v1/admin/${encodeURIComponent(resource)}/${encodeURIComponent(id)}`),
	create: (resource, body) => adminFetchWithMeta(`/api/v1/admin/${encodeURIComponent(resource)}`, { method: "POST", body }),
	patch: (resource, id, body, etag) => adminFetchWithMeta(`/api/v1/admin/${encodeURIComponent(resource)}/${encodeURIComponent(id)}`, { method: "PATCH", body, etag }),
	remove: (resource, id, etag) => adminFetchWithMeta(`/api/v1/admin/${encodeURIComponent(resource)}/${encodeURIComponent(id)}`, { method: "DELETE", etag })
};

async function fetchMe() {
	const me = await apiFetch("/api/v1/me");
	if (!me?.user?.id || !me.user.email) throw new Error("Thông tin xác thực không hợp lệ.");
	const switchedAccount = state.user?.id != null && state.user.id !== me.user.id;
	invalidateAllNutritionContexts({ resetRecommendationDate: true });
	if (switchedAccount && typeof clearAllCookRecipeConfigs === 'function') clearAllCookRecipeConfigs();
	state.user = me.user || null;
	state.me = me;
	state.authenticated = true;
	try { state.diaryDate = localDateInputValue(); }
	catch { state.diaryDate = null; state.diaryError = 'Thiết lập múi giờ không hợp lệ.'; }
	return me;
}

// Presentation only: keep the server's completeness and never promote a subtotal.
function nutritionSummaryDisplay(summary) {
	return summary?.status === 'COMPLETE' || summary?.status === 'EMPTY'
		? summary.total : summary?.status === 'PARTIAL' ? summary.knownSubtotal : null;
}

function displayNutritionGoals() {
	const p = state.me?.profile;
	const g = state.me?.goals;
	if (!p || !g || ['CHILD', 'TEEN'].includes(p.ageGroup)) return null;
	if (p.ageYears != null ? !Number.isFinite(p.ageYears) || p.ageYears < 18
		: !['ADULT', 'SENIOR'].includes(p.ageGroup)) return null;
	if (!['dailyCaloriesKcal', 'proteinTargetG', 'carbsTargetG', 'fatTargetG'].every(k => typeof g[k] === 'number' && Number.isFinite(g[k]) && g[k] > 0)) return null;
	let today;
	try { today = localDateInputValue(); } catch { return null; }
	if ((g.effectiveFrom && g.effectiveFrom > today) || (g.effectiveTo && g.effectiveTo < today)) return null;
	return g;
}

function fmtNumber(value) {
	if (value == null || value === "") return "—";
	const n = Number(value);
	if (!Number.isFinite(n)) return "—";
	return new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 0 }).format(Math.round(n));
}

function initials(fullName) {
	const part = String(fullName || "User").trim().split(/\s+/).filter(Boolean);
	return (part.map((item) => item[0].toUpperCase()).join("") || "U").slice(0, 3);
}

function shouldShowOnboarding(me) {
	if (!me) return false;
	if (me.goals && !me.profile) return false;
	if (!me.profile && !me.goals) return true;
	const status = me.profile?.onboardingStatus;
	return !status || status === "NOT_STARTED";
}

function computeStreakDays(historyResponse) {
	const meals = historyResponse?.meals || [];
	if (!meals.length) return 0;
	const dates = new Set(
		meals
			.map((m) => m.localMealDate || '')
			.filter(day => /^\d{4}-\d{2}-\d{2}$/.test(day))
	);
	let streak = 0;
	let cursor = localDateInputValue();
	for (let i = 0; i < 60; i++) {
		const iso = cursor;
		if (dates.has(iso)) {
			streak += 1;
			cursor = shiftCalendarDate(cursor, -1);
		} else if (i === 0) {
			// Allow streak to continue if user hasn't logged today yet but logged yesterday
			cursor = shiftCalendarDate(cursor, -1);
		} else {
			break;
		}
	}
	return streak;
}

async function refreshStreakDays() {
	if (!state.authenticated || typeof diaryApi?.getHistory !== "function") return;
	const context = typeof dashboardContextKey === 'function' ? dashboardContextKey() : null;
	try {
		const to = localDateInputValue();
		const from = shiftCalendarDate(to, -30);
		const history = await diaryApi.getHistory(from, to);
		if (context !== null && context !== dashboardContextKey()) return;
		state.streakDays = computeStreakDays(history);
	} catch {
		state.streakDays = null;
	}
}

const AGE_GROUP_LABELS = {
	UNSPECIFIED: "Chưa chọn",
	CHILD: "Trẻ em (< 13 tuổi)",
	TEEN: "Thiếu niên (13–17 tuổi)",
	ADULT: "Người trưởng thành (18–59 tuổi)",
	SENIOR: "Người cao tuổi (60+ tuổi)"
};

function profileDisplay() {
	const profile = state.me?.profile || null;
	const goals = displayNutritionGoals();
	const settings = state.me?.settings || null;
	const joined = state.user?.createdAt && !isNaN(new Date(state.user.createdAt)) ? new Date(state.user.createdAt) : null;
	const joinedStr = joined ? `${String(joined.getMonth() + 1).padStart(2, "0")}/${joined.getFullYear()}` : "Chưa rõ";
	const goalType = goals?.goalType || null;
	return {
		name: state.user?.fullName || "Tài khoản FoodAI",
		email: state.user?.email || "",
		joined: joinedStr,
		hasProfile: Boolean(profile && (profile.heightCm != null || profile.currentWeightKg != null || profile.ageYears != null)),
		hasGoals: Boolean(goals),
		heightCm: profile?.heightCm != null ? `${profile.heightCm} cm` : "Chưa thiết lập",
		weightKg: profile?.currentWeightKg != null ? `${Number(profile.currentWeightKg).toFixed(1)} kg` : "Chưa thiết lập",
		ageYears: profile?.ageYears != null ? `${profile.ageYears} tuổi` : "Chưa thiết lập",
		ageGroup: AGE_GROUP_LABELS[profile?.ageGroup] || "Chưa thiết lập",
		isMinor: (profile?.ageYears != null && profile.ageYears < 18) || profile?.ageGroup === "CHILD" || profile?.ageGroup === "TEEN",
		sex: profile?.biologicalSex ? (SEX_LABELS[profile.biologicalSex] || "Chưa xác định") : "Chưa thiết lập",
		activity: profile?.activityLevel ? (ACTIVITY_LABELS[profile.activityLevel] || "Chưa xác định") : "Chưa thiết lập",
		daily: goals?.dailyCaloriesKcal != null ? (typeof formatExactNutrition === "function" ? formatExactNutrition(goals.dailyCaloriesKcal) : fmtNumber(goals.dailyCaloriesKcal)) : null,
		bmr: goals?.estimatedBmrKcal != null ? `${typeof formatExactNutrition === "function" ? formatExactNutrition(goals.estimatedBmrKcal) : fmtNumber(goals.estimatedBmrKcal)} kcal` : "Chưa thiết lập",
		tdee: goals?.estimatedTdeeKcal != null ? `${typeof formatExactNutrition === "function" ? formatExactNutrition(goals.estimatedTdeeKcal) : fmtNumber(goals.estimatedTdeeKcal)} kcal` : "Chưa thiết lập",
		protein: goals?.proteinTargetG != null ? `${typeof formatExactNutrition === "function" ? formatExactNutrition(goals.proteinTargetG) : fmtNumber(goals.proteinTargetG)}g` : "—",
		carbs: goals?.carbsTargetG != null ? `${typeof formatExactNutrition === "function" ? formatExactNutrition(goals.carbsTargetG) : fmtNumber(goals.carbsTargetG)}g` : "—",
		fat: goals?.fatTargetG != null ? `${typeof formatExactNutrition === "function" ? formatExactNutrition(goals.fatTargetG) : fmtNumber(goals.fatTargetG)}g` : "—",
		goalLabel: goalType ? (GOAL_LABELS[goalType] || goalType) : "Chưa đặt mục tiêu",
		onboardingStatus: profile?.onboardingStatus || "NOT_STARTED",
		allergyDeclarationStatus: profile?.allergyDeclarationStatus || "UNDECLARED",
		allergies: Array.isArray(profile?.allergies) ? profile.allergies : [],
		preferences: Array.isArray(profile?.preferences) ? profile.preferences : [],
		dietaryNotes: settings?.dietaryNotes || "",
		updated: profile?.updatedAt ? new Date(profile.updatedAt).toLocaleString("vi-VN", { hour: "2-digit", minute: "2-digit", day: "2-digit", month: "2-digit" }) : "Chưa cập nhật",
		dayNote: goalType === "LOSE" ? "-500 kcal/ngày" : goalType === "GAIN" ? "+300 kcal/ngày" : goalType === "MAINTAIN" ? "Duy trì theo TDEE" : ""
	};
}
