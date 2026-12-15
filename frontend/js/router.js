const ENTER_WINDOW_MS = 700;
const TAB_ORDER = ["dashboard", "diary", "recommendations", "discovery", "profile"];
let navAt = 0;
let navSwap = false;
// Views that share the recommendation mode switch: moving between them only swaps the content below it.
function inRecFlow(view) {
	if (view === "recommendations" || view === "cook-home" || view === "eat-out") return true;
	return view === "nearby" && typeof state !== "undefined" && state.nearbyMode === "restaurant";
}
let lastThumbX = null;
// The tab row is rebuilt on every render, so slide one thumb from where the previous selection sat.
function syncRecTabsThumb(swapped) {
	if (typeof app.querySelector !== "function") return;
	const tabs = app.querySelector(".rec-mode-tabs");
	const thumb = tabs?.querySelector(".rec-tabs-thumb");
	const chip = tabs?.querySelector(".chip.is-selected");
	if (!thumb || !chip || getComputedStyle(thumb).display === "none") { lastThumbX = null; return; }
	const x = chip.offsetLeft;
	thumb.style.width = `${chip.offsetWidth}px`;
	thumb.style.transform = `translateX(${x}px)`;
	tabs.classList.add("has-thumb");
	if (swapped && lastThumbX !== null && lastThumbX !== x && typeof thumb.animate === "function") {
		thumb.animate([{ transform: `translateX(${lastThumbX}px)` }, { transform: `translateX(${x}px)` }], { duration: 320, easing: "cubic-bezier(0.32, 0.72, 0, 1)" });
	}
	lastThumbX = x;
}
function tabOf(view) {
	if (TAB_ORDER.includes(view)) return view;
	if (view === "trends" || view === "diary-empty" || view === "calorie-status") return "diary";
	if (view.startsWith("recommend") || view === "cook-home" || view === "eat-out") return "recommendations";
	if (view === "settings" || view === "onboarding" || view.startsWith("setup-")) return "profile";
	return null;
}
// Direction the page slides: sideways between tabs, deeper = forward, back to a tab = back.
function navDirection(from, to) {
	const a = TAB_ORDER.indexOf(from), b = TAB_ORDER.indexOf(to);
	if (a >= 0 && b >= 0) return b > a ? "forward" : b < a ? "back" : "none";
	if (tabOf(to) === null) return "forward";
	if (tabOf(from) === null) return "back";
	return from === to ? "none" : "forward";
}
let lastNavX = null;
// The nav is rebuilt on every render, so slide one persistent indicator from its previous x.
function syncNavIndicator() {
	const nav = typeof document.querySelector === "function" ? document.querySelector(".mobile-nav") : null;
	const bar = nav?.querySelector(".mobile-nav-indicator");
	const active = nav?.querySelector("button.is-active:not(.scan-tab)");
	if (!bar) return false;
	if (!active) { bar.style.opacity = "0"; lastNavX = null; return false; }
	const x = active.offsetLeft + (active.offsetWidth - bar.offsetWidth) / 2;
	bar.style.transform = `translateX(${x}px)`;
	bar.style.opacity = "1";
	const reduced = window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches;
	if (lastNavX !== null && lastNavX !== x && !reduced && typeof bar.animate === "function") {
		const mid = (lastNavX + x) / 2;
		bar.animate([
			{ transform: `translateX(${lastNavX}px) scaleX(1)` },
			{ transform: `translateX(${mid}px) scaleX(2.6)`, offset: .45 },
			{ transform: `translateX(${x}px) scaleX(1)` }
		], { duration: 380, easing: "cubic-bezier(0.32, 0.72, 0, 1)" });
	} else if (lastNavX === null && !reduced && typeof bar.animate === "function") {
		bar.animate([{ opacity: 0, transform: `translateX(${x}px) scaleX(.3)` }, { opacity: 1, transform: `translateX(${x}px) scaleX(1)` }], { duration: 200, easing: "cubic-bezier(0.22, 1, 0.36, 1)" });
	}
	const changed = lastNavX !== x;
	lastNavX = x;
	return changed;
}
// Small hop on the newly selected tab icon; runs after lucide has swapped <i> for <svg>.
let navBounceAt = -Infinity;
const NAV_BOUNCE_MS = 380;
// Re-renders can land mid-bounce, so resume from the elapsed time instead of restarting.
function bounceActiveNavIcon() {
	const elapsed = Date.now() - navBounceAt;
	if (elapsed >= NAV_BOUNCE_MS) return;
	const icon = document.querySelector(".mobile-nav button.is-active:not(.scan-tab) svg");
	if (!icon || typeof icon.animate !== "function" || window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches) return;
	const hop = icon.animate([
		{ transform: "translateY(0) scale(1)" },
		{ transform: "translateY(-4px) scale(1.18)", offset: .4 },
		{ transform: "translateY(0) scale(1)" }
	], { duration: NAV_BOUNCE_MS, easing: "cubic-bezier(0.34, 1.56, 0.64, 1)" });
	hop.currentTime = elapsed;
}
function render() {
	if (typeof dashboardContextKey === 'function' && state.dashboardContext && state.dashboardContext !== dashboardContextKey()) invalidateDashboardContext();
	if (state.view !== "cook-home" || !state.authenticated) window.FoodAICookHome?.clear();
	if (typeof recommendationState !== "undefined" && (!state.authenticated || recommendationState.token !== getToken())) {
		resetRecommendations();
		if (typeof invalidateNextMealRecommendations === "function") invalidateNextMealRecommendations();
		window.FoodAIDiscoveryPage?.invalidate?.();
	}
	if (!["recommendations", "recommend-detail", "nearby"].includes(state.view)) window.FoodAIMealShopping?.clear();
	if (state.authenticated && state.view === "nearby" && typeof updateNearbyView === "function" && updateNearbyView()) return;
	window.FoodAINearbyMap?.destroy();
	if (!state.authenticated && !state.view.startsWith("auth-")) state.view = "auth-login";
	if (!state.authenticated || !["nearby", "discovery"].includes(state.view)) window.FoodAILocation?.clear();

	const auth = state.view.startsWith("auth-");
	const standalone = auth || state.view === "onboarding";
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

	// Reuse the same indicator element across re-renders so an in-flight slide is not cut off.
	const keptBar = typeof app.querySelector === "function" ? app.querySelector(".mobile-nav-indicator") : null;
	keptBar?.remove();
	const keptThumb = typeof app.querySelector === "function" ? app.querySelector(".rec-tabs-thumb") : null;
	keptThumb?.remove();
	app.innerHTML = standalone ? content : appShell(content);
	if (keptBar && !standalone) app.querySelector(".mobile-nav-indicator")?.replaceWith(keptBar);
	// Same idea for the mode-switch thumb: re-renders must not cancel its slide.
	if (keptThumb && !standalone) app.querySelector(".rec-tabs-thumb")?.replaceWith(keptThumb);
	if (state.view === "recognition-save") app.insertAdjacentHTML("beforeend", saveDialog());
	// Mobile topbar already names the page; hide an h1 that repeats it.
	if (!standalone && typeof app.querySelector === "function") {
		const topbarTitle = app.querySelector(".topbar-title")?.textContent.trim();
		app.querySelectorAll(".page-heading h1").forEach((h) => { if (h.textContent.trim() === topbarTitle) h.classList.add("is-duplicate-title"); });
	}
	// Stagger the page in after a navigation; later re-renders resume mid-animation instead of replaying.
	const sinceNav = Date.now() - navAt;
	if (!standalone && sinceNav < ENTER_WINDOW_MS && typeof app.querySelector === "function") {
		const workspace = app.querySelector(".workspace");
		workspace?.classList.add(navSwap ? "is-swapping" : "is-entering");
		workspace?.style.setProperty("--enter-elapsed", `${sinceNav}ms`);
	}
	if (!standalone) syncRecTabsThumb(navSwap && sinceNav < ENTER_WINDOW_MS);
	const navChanged = !standalone && syncNavIndicator();
	if (window.lucide?.createIcons) window.lucide.createIcons();
	if (navChanged) navBounceAt = Date.now();
	bounceActiveNavIcon();
	if (state.view === "nearby") window.FoodAINearbyMap?.mount();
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
	navSwap = inRecFlow(state.view) && inRecFlow(view) && state.view !== view;
	if (typeof document !== "undefined" && document.documentElement?.dataset) document.documentElement.dataset.navDir = navSwap ? "swap" : navDirection(state.view, view);
	navAt = Date.now();
	state.view = view;
	if (!["nearby", "discovery"].includes(view)) window.FoodAILocation?.clear();
	state.mobilePreview = mobilePreview;
	state.selectedImage = state.selectedImage || null;
	history.replaceState(null, "", `#${view}`);

	const reducedMotion = typeof window !== "undefined" && window.matchMedia?.("(prefers-reduced-motion: reduce)")?.matches;
	if (typeof document !== "undefined" && typeof document.startViewTransition === "function" && !reducedMotion) {
		document.startViewTransition(() => render());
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
	if (!navSwap) window.scrollTo({ top: 0, behavior: reducedMotion ? "auto" : "smooth" });
}

if (typeof window !== "undefined" && typeof window.addEventListener === "function" && !window.__foodaiHashBound) {
	window.__foodaiHashBound = true;
	window.addEventListener("hashchange", () => {
		const target = (window.location.hash || "").replace(/^#/, "");
		if (target && target !== state.view) navigate(target, state.mobilePreview);
	});
}
