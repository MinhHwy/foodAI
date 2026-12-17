function render() {
	if (typeof dashboardContextKey === 'function' && state.dashboardContext && state.dashboardContext !== dashboardContextKey()) invalidateDashboardContext();
	if (state.view !== "cook-home" || !state.authenticated) window.FoodAICookHome?.clear();
	if (typeof recommendationState !== "undefined" && (!state.authenticated || recommendationState.token !== getToken())) {
		resetRecommendations();
		if (typeof invalidateNextMealRecommendations === "function") invalidateNextMealRecommendations();
		window.FoodAIDiscoveryPage?.invalidate?.();
		window.FoodAIEatOutWorkspace?.resetSession?.();
		window.FoodAIUnifiedLocation?.resetAll?.();
	}
	if (!["recommendations", "recommend-detail", "nearby"].includes(state.view)) window.FoodAIMealShopping?.clear();
	if (state.authenticated && state.view === "nearby" && typeof updateNearbyView === "function" && updateNearbyView()) return;
	window.FoodAINearbyMap?.destroy();
	window.FoodAIUnifiedLocation?.destroyMap?.();
	if (!state.authenticated && !state.view.startsWith("auth-")) state.view = "auth-login";
	if (!state.authenticated || !["nearby", "discovery", "eat-out"].includes(state.view)) window.FoodAILocation?.clear();

	const auth = state.view.startsWith("auth-");
	const isAdminWorkspace = (state.view === "admin" || state.view.startsWith("admin-")) && state.user?.role === "ADMIN";
	const standalone = auth || state.view === "onboarding";
	if (typeof document !== "undefined" && document.body?.classList) {
		document.body.classList.toggle("is-admin-workspace", isAdminWorkspace);
		if (isAdminWorkspace) document.querySelector?.(".chatbox-container")?.classList?.remove("open");
	}
	let content;
	if (auth) content = authView(state.view);
	else if (state.view === "onboarding") content = typeof onboardingView === "function" ? onboardingView() : dashboardView();
	else if (state.view === "dashboard") content = dashboardView();
	else if (state.view.startsWith("recognition")) content = recognitionView(state.view);
	else if (state.view === "diary" || state.view === "trends" || state.view === "diary-empty") content = diaryView(state.view === "trends");
	else if (state.view === "cook-home") content = cookHomeView();
	else if (state.view === "eat-out") content = typeof eatOutView === "function" ? eatOutView() : nearbyView();
	else if (state.view === "recommendations") content = recommendationsView(false);
	else if (state.view === "recommend-detail") content = recommendationsView(true);
	else if (state.view === "profile") content = profileView(false);
	else if (state.view === "settings") content = settingsView();
	else if (state.view.startsWith("setup-")) content = setupView(state.view);
	else if (state.view === "nearby") content = nearbyView();
	else if (state.view === "discovery") content = typeof discoveryView === "function" ? discoveryView() : dashboardView();
	else if (state.view === "admin" || state.view.startsWith("admin-")) content = typeof adminView === "function" ? adminView(state.view) : dashboardView();
	else content = dashboardView();

	app.innerHTML = standalone ? content : (isAdminWorkspace && typeof adminShell === "function" ? adminShell(content) : appShell(content));
	if (state.view === "recognition-save") app.insertAdjacentHTML("beforeend", saveDialog());
	if (window.lucide?.createIcons) window.lucide.createIcons();
	if (state.view === "nearby") window.FoodAINearbyMap?.mount();
	if (state.view === "discovery" || state.view === "eat-out") window.FoodAIUnifiedLocation?.syncMount?.();
}

function navigate(view, mobilePreview = state.mobilePreview) {
	if (['auth-forgot', 'auth-verify', 'auth-reset'].includes(view)) {
		showToast('Khôi phục mật khẩu hiện chưa được hỗ trợ.');
		view = 'auth-login';
	}
	if (view === "admin" || view.startsWith("admin-")) {
		if (state.user?.role !== "ADMIN") {
			if (typeof showToast === "function") showToast("Chỉ tài khoản Quản trị viên mới có quyền truy cập.", "error");
			view = state.authenticated ? "dashboard" : "auth-login";
		}
	}
	if (!["recommendations", "recommend-detail", "nearby"].includes(view)) window.FoodAIMealShopping?.clear();
	if (!["cook-home", "nearby"].includes(view) && typeof state !== "undefined") state.cookHomeShoppingHandoff = null;
	if (!["recommendations", "recommend-detail"].includes(view) && typeof recommendationState !== "undefined") {
		recommendationState.controller?.abort();
		recommendationState.controller = null;
		recommendationState.loading = false;
	}
	if (view !== "recognition-processing") stopRecognitionPolling();
	if (view !== "recognition-camera" && state.cameraStream) stopWebcamStream();
	if (!view || view === "login") view = "auth-login";
	if (!view.startsWith("auth-") && !state.authenticated) {
		view = "auth-login";
		mobilePreview = false;
	}
	const previousView = state.view;
	if (state.authenticated && view === "eat-out" && previousView !== "eat-out") {
		window.FoodAIEatOutWorkspace?.invalidate?.();
	}
	if (state.authenticated && view === "cook-home" && previousView !== "cook-home" && !state.selectedCookDish?.loading) {
		state.cookHomeCatalog = null;
		state.cookHomeCatalogDate = null;
		state.cookHomeDailyNutrition = null;
		if (state.selectedCookDish?.result) {
			state.selectedCookDish.result = { ...state.selectedCookDish.result, dailyNutrition: null };
		}
	}
	state.view = view;
	if (!["nearby", "discovery", "eat-out"].includes(view)) window.FoodAILocation?.clear();
	state.mobilePreview = mobilePreview;
	state.selectedImage = state.selectedImage || null;
	history.replaceState(null, "", `#${view}`);

	const reducedMotion = typeof window !== "undefined" && window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches;
	if (typeof document !== "undefined" && typeof document.startViewTransition === "function" && !reducedMotion) {
		try {
			const vt = document.startViewTransition(() => render());
			vt?.ready?.catch(() => {});
			vt?.finished?.catch(() => {});
		} catch (_) {
			render();
		}
	} else {
		render();
	}

	if (view === "diary" || view === "trends") loadDiaryForDate();
	if (view === "dashboard") loadDashboard();
	if ((view === "admin" || view.startsWith("admin-")) && state.user?.role === "ADMIN" && typeof loadAdminSection === "function") loadAdminSection();
	if (view === "nearby") window.FoodAILocation?.autoLocateIfGranted?.();
	if (view === "profile" && typeof refreshStreakDays === "function") refreshStreakDays().then(() => { if (state.view === "profile") render(); });
	if (view === "recommendations" && typeof loadNextMealRecommendations === "function") loadNextMealRecommendations();
	if (["recognition-search", "dashboard", "recommendations"].includes(view)) {
		loadCatalog(view === "recognition-search" ? state.search : "");
	}
	window.scrollTo({ top: 0, behavior: reducedMotion ? "auto" : "smooth" });
}

if (typeof window !== "undefined" && typeof window.addEventListener === "function" && !window.__foodaiHashBound) {
	window.__foodaiHashBound = true;
	window.addEventListener("hashchange", () => {
		const target = (window.location.hash || "").replace(/^#/, "");
		if (target && target !== state.view) navigate(target, state.mobilePreview);
	});
}
