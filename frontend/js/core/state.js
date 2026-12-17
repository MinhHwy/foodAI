function localDateInputValue(date = new Date(), timezoneName) {
	const zone = timezoneName ?? state.me?.settings?.timezoneName ?? 'Asia/Ho_Chi_Minh';
	const parts = new Intl.DateTimeFormat('en-US', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(date);
	const part = key => parts.find(p => p.type === key).value;
	return `${part('year')}-${part('month')}-${part('day')}`;
}

function shiftCalendarDate(day, offset) {
	if (!/^\d{4}-\d{2}-\d{2}$/.test(day)) throw new Error('Ngày nhật ký không hợp lệ.');
	const [year, month, date] = day.split('-').map(Number);
	const stamp = Date.UTC(year, month - 1, date);
	if (new Date(stamp).toISOString().slice(0, 10) !== day) throw new Error('Ngày nhật ký không hợp lệ.');
	return new Date(Date.UTC(year, month - 1, date + offset)).toISOString().slice(0, 10);
}

const EXACT_VI_NUTRITION_FMT = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 });

function formatExactNutrition(value, unit = '') {
	if (value === null || value === undefined || value === '') return null;
	const n = Number(value);
	if (!Number.isFinite(n)) return null;
	const formatted = EXACT_VI_NUTRITION_FMT.format(Math.round(n * 100) / 100);
	return unit ? `${formatted} ${unit}` : formatted;
}

function formatViDateShort(isoDate) {
	if (typeof isoDate !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) return String(isoDate || '');
	const [y, m, d] = isoDate.split('-');
	return `${d}/${m}/${y}`;
}

function effectiveRecommendationDate() {
	if (typeof state !== 'undefined'
		&& state.recommendationDateMode === 'CUSTOM'
		&& typeof state.recommendationCustomDate === 'string'
		&& /^\d{4}-\d{2}-\d{2}$/.test(state.recommendationCustomDate)) {
		return state.recommendationCustomDate;
	}
	return localDateInputValue();
}

function setEffectiveRecommendationDate(nextDate) {
	const today = localDateInputValue();
	if (!nextDate || nextDate === today) {
		state.recommendationDateMode = 'TODAY';
		state.recommendationCustomDate = null;
		return today;
	}
	shiftCalendarDate(nextDate, 0);
	state.recommendationDateMode = 'CUSTOM';
	state.recommendationCustomDate = nextDate;
	return nextDate;
}

const state = {
	view: location.hash.slice(1) || "auth-login",
	mobilePreview: false,
	selectedImage: null,
	selectedFile: null,
	recognitionLoading: false,
	recognitionSession: null,
	cameraOn: false,
	cameraStream: null,
	webcamStarting: false,
	mealChoice: "Bữa trưa",
	diaryTab: "today",
	search: "",
	user: null,
	me: null,
	authenticated: false,
	setupGoal: null,
	diaryDate: localDateInputValue(new Date(), 'Asia/Ho_Chi_Minh'),
	diaryMeals: [],
	diaryTotal: null,
	diaryDailyNutrition: null,
	diaryLoading: false,
	diaryError: null,
	diaryRequestId: 0,
	dashboardDailyNutrition: null,
	recommendationDateMode: "TODAY",
	recommendationCustomDate: null,
	cookHomeCatalogDate: null,
	cookHomeDailyNutrition: null,
	saveDialogDefaultDate: null,
	discoveryTab: "places",
	discoveryDishQuery: "",
	discoveryPlaceQuery: "",
	discoveryPlaceCategory: "ALL",
	discoveryPlaceRadius: 2000,
	discoveryPlaceArea: ""
};

const mealNames = ["Bữa sáng", "Bữa trưa", "Bữa tối", "Bữa phụ / Ăn vặt"];
