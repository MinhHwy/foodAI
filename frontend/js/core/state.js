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
	diaryLoading: false,
	diaryError: null,
	diaryRequestId: 0,
	discoveryTab: "places",
	discoveryDishQuery: "",
	discoveryPlaceQuery: "",
	discoveryPlaceCategory: "ALL",
	discoveryPlaceRadius: 2000,
	discoveryPlaceArea: ""
};

const mealNames = ["Bữa sáng", "Bữa trưa", "Bữa tối", "Bữa phụ / Ăn vặt"];
