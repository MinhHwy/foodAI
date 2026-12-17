const app = document.querySelector("#app");
const fileInput = document.querySelector("#food-file");
const cameraFileInput = document.querySelector("#camera-file");
const toastRegion = document.querySelector("#toast-region");

initializeEvents();

// A storage event belongs to another tab. Never keep the previous tab's
// authenticated UI or reuse its location consent under a replacement token.
window.addEventListener('storage', event => {
	if (event.storageArea && event.storageArea !== window.localStorage) return;
	if (event.key !== null && event.key !== 'foodai-token') return;
	state.authenticated = false;
	state.user = null;
	state.me = null;
	if (typeof invalidateAllNutritionContexts === 'function') invalidateAllNutritionContexts({ resetRecommendationDate: true });
	resetRecommendations();
	window.FoodAILocation.clear();
	window.FoodAINearby.clear();
	window.FoodAINearbyMap?.destroy();
	// Preserve the token stored by the other tab; require explicit authentication
	// in this tab before using it, with fresh location and provider consent.
	navigate('auth-login', false);
});

window.FoodAILocation.subscribe(() => {
	if (state.authenticated && state.view === 'nearby') render();
});
window.addEventListener('pagehide', () => { window.FoodAIChainPricing?.clear(); window.FoodAIMealShopping?.clear(); window.FoodAILocation.clear(); });
window.FoodAIChainPricing?.subscribe(() => {
	if (state.authenticated && isRecommendationView(state.view)) render();
});
window.FoodAINearby.subscribe(() => {
	if (state.authenticated && state.view === 'nearby') render();
});

async function initializeApp() {
	const initialView = state.view;
	const token = getToken();
	if (!token) {
		state.authenticated = false;
		state.user = null;
		state.me = null;
		navigate("auth-login", false);
		return;
	}

	state.view = "auth-login";
	render();
	try {
		await fetchMe();
		const needsOnboarding = typeof shouldShowOnboarding === "function" && shouldShowOnboarding(state.me);
		if (needsOnboarding) {
			navigate("onboarding", false);
		} else {
			navigate(initialView.startsWith("auth-") || initialView === "onboarding" ? "dashboard" : initialView, false);
		}
	} catch (error) {
		state.authenticated = false;
		state.user = null;
		state.me = null;
		if (error.status === 401 || error.status === 403) setToken(null);
		navigate("auth-login", false);
	}
}

initializeApp();
