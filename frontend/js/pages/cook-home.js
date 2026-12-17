const cookChecklistMemory = new Map();

function resolveCookAccountScope() {
	if (typeof state !== 'undefined' && state?.user) {
		const id = state.user.id ?? state.user.userId ?? state.user.email;
		if (id != null && String(id).trim() !== '') return String(id).trim();
	}
	if (typeof getToken === 'function') {
		const tok = getToken();
		if (tok) return `tok:${String(tok).slice(0, 12)}`;
	}
	return 'anon';
}

function resolveCookDishKey(single, d) {
	const recipeId = d?.recipeId ?? single?.recipeId;
	if (recipeId != null && Number(recipeId) > 0) return `recipe:${Number(recipeId)}`;
	const foodId = d?.foodId ?? single?.foodId;
	if (foodId != null && Number(foodId) > 0) return `food:${Number(foodId)}`;
	return null;
}

function resolveCookChecklistStorageKey(accountScope, dishKey) {
	return `foodai_cook_checklist_v1:${accountScope || 'anon'}:${dishKey}`;
}

function resolveCookIngredientKey(item) {
	if (!item || typeof item !== 'object') return '';
	if (item.ingredientKey) return String(item.ingredientKey);
	if (item.ingredientId != null) return `id:${item.ingredientId}`;
	return String(item.nameVi || '');
}

function getCookChecklistSet(accountScope, dishKey) {
	if (!dishKey) return new Set();
	const storageKey = resolveCookChecklistStorageKey(accountScope, dishKey);
	try {
		if (typeof localStorage !== 'undefined' && localStorage) {
			const raw = localStorage.getItem(storageKey);
			if (raw) {
				const parsed = JSON.parse(raw);
				if (Array.isArray(parsed?.keys)) {
					const set = new Set(parsed.keys.map(String));
					cookChecklistMemory.set(storageKey, set);
					return set;
				}
			}
		}
	} catch {
		// Fall back to in-memory map when localStorage is unavailable.
	}
	return new Set(cookChecklistMemory.get(storageKey) || []);
}

function toggleCookChecklistItem(accountScope, dishKey, itemKey, checked) {
	if (!dishKey || !itemKey) return new Set();
	const storageKey = resolveCookChecklistStorageKey(accountScope, dishKey);
	const next = getCookChecklistSet(accountScope, dishKey);
	if (checked) next.add(String(itemKey));
	else next.delete(String(itemKey));
	cookChecklistMemory.set(storageKey, next);
	try {
		if (typeof localStorage !== 'undefined' && localStorage) {
			localStorage.setItem(storageKey, JSON.stringify({ keys: [...next] }));
		}
	} catch {
		// Keep in-memory state when localStorage is unavailable.
	}
	return next;
}

function clearCookChecklist(accountScope, dishKey) {
	if (!dishKey) return;
	const storageKey = resolveCookChecklistStorageKey(accountScope, dishKey);
	cookChecklistMemory.delete(storageKey);
	try {
		if (typeof localStorage !== 'undefined' && localStorage) {
			localStorage.removeItem(storageKey);
		}
	} catch {
		// Ignore when localStorage is unavailable.
	}
}

function cookHomeDishEatOutHtml(dish, region) {
	const eo = window.FoodAIEatOut;
	if (!eo) return '';
	if (!eo.getCachedCatalog() && typeof eo.loadEatOutPrices === 'function') {
		eo.loadEatOutPrices().then(() => refreshCookHomeView()).catch(() => {});
	}
	const cat = eo.getCachedCatalog();
	const title = String(dish?.title || dish?.nameVi || '').trim();
	const entry = (dish?.foodId ? eo.getEatOutPrice(dish.foodId, cat) : null)
		|| (cat?.items || []).find(i => i.nameVi.toLowerCase() === title.toLowerCase())
		|| null;
	const priceText = entry
		? `${eo.formatEatOutPriceRange(entry)} · ${entry.verificationStatus} (Giá thực tế tại quán có thể thay đổi)`
		: 'UNKNOWN (chưa có giá ăn ngoài tham khảo)';
	const url = eo.buildGoogleMapsDishSearchUrl({ dishName: title, region: region || '' });
	return `<div class="cook-dish-eat-out"><p>Ăn ngoài tham khảo: ${esc(priceText)}</p><a class="secondary-button" href="${esc(url)}" target="_blank" rel="noopener noreferrer">Eat Out · Tìm trên Google Maps ↗</a></div>`;
}

function resolveCookConsumptionCost(single, d) {
	if (d?.costData?.consumption) return d.costData.consumption;
	const base = single?.baseSnapshot;
	if (base?.totalCostVnd && base.totalCostVnd.lower != null && base.servings > 0) {
		const targetServings = Number(d?.servings || single?.people || base.servings) || base.servings;
		const factor = targetServings / base.servings;
		const lower = Math.round(Number(base.totalCostVnd.lower) * factor);
		const upper = base.totalCostVnd.upper != null ? Math.round(Number(base.totalCostVnd.upper) * factor) : lower;
		return {
			lower,
			upper,
			status: base.missingPriceCount > 0 ? 'PARTIAL' : (base.totalCostVnd.status || 'ESTIMATED')
		};
	}
	const hasPantry = Object.values(single?.pantryMap || {}).some((item) => Number(item?.quantity) > 0);
	if (!hasPantry && d?.shoppingSummary?.estimatedTotalCostVnd) {
		return d.shoppingSummary.estimatedTotalCostVnd;
	}
	return null;
}

function formatCookCostBlock(costObj, fmtInt) {
	if (!costObj || costObj.status === 'UNKNOWN' || costObj.status === 'UNAVAILABLE' || costObj.lower == null) {
		return {
			text: 'Chưa có dữ liệu',
			badge: costObj?.status === 'UNAVAILABLE' ? 'Chưa hỗ trợ vùng giá' : 'Chưa có dữ liệu'
		};
	}
	const upper = costObj.upper != null && costObj.upper !== costObj.lower
		? ` – ${fmtInt(costObj.upper)}`
		: '';
	const badge = costObj.verificationStatus === 'VERIFIED'
		? 'Đã xác minh'
		: (costObj.status === 'PARTIAL' ? 'Thiếu một phần dữ liệu giá' : 'Chi phí ước tính');
	return { text: `${fmtInt(costObj.lower)}${upper} đ`, badge };
}

function fmtCookExactNutrition(v) {
	if (typeof formatExactNutrition === 'function') return formatExactNutrition(v);
	if (v == null || v === '') return null;
	const num = Number(v);
	if (!Number.isFinite(num)) return null;
	const rounded = Math.round((num + Number.EPSILON) * 100) / 100;
	return new Intl.NumberFormat('vi-VN', { minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(rounded);
}

function fmtCookShortDate(iso) {
	if (typeof formatViDateShort === 'function') return formatViDateShort(iso);
	const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || '').trim());
	return m ? `${m[3]}/${m[2]}/${m[1]}` : String(iso || '');
}

function ensureCookHomeCatalogLoaded() {
	if (typeof state === 'undefined' || !state.authenticated) return;
	const effDate = typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : null;
	if (state.cookHomeCatalogLoading) return;
	if (state.cookHomeCatalog && (!effDate || state.cookHomeCatalogDate === effDate)) return;
	state.cookHomeCatalogLoading = true;
	const reqDate = effDate;
	const url = reqDate
		? `/api/v1/recommendations/cook-home/catalog?date=${encodeURIComponent(reqDate)}`
		: '/api/v1/recommendations/cook-home/catalog';
	apiFetch(url)
		.then((res) => {
			state.cookHomeCatalog = res;
			state.cookHomeCatalogDate = res?.dailyNutrition?.effectiveDate || reqDate || null;
			if (res?.dailyNutrition) state.cookHomeDailyNutrition = res.dailyNutrition;
			state.cookHomeCatalogError = null;
		})
		.catch((err) => {
			state.cookHomeCatalogError = err?.message || 'Chưa tải được danh mục công thức gia đình.';
		})
		.finally(() => {
			state.cookHomeCatalogLoading = false;
			refreshCookHomeView();
		});
}

function cookHomeNutritionBannerHtml() {
	if (typeof state === 'undefined') return '';
	const dn = state.selectedCookDish?.result?.dailyNutrition
		|| state.cookHomeCatalog?.dailyNutrition
		|| state.cookHomeDailyNutrition
		|| null;
	if (!dn) return '';
	const ic = typeof icon === 'function' ? icon : () => '';
	const effDate = dn.effectiveDate || (typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : '');
	const todayIso = dn.todayDate || (typeof localDateInputValue === 'function' ? localDateInputValue() : effDate);
	const isToday = dn.isToday != null ? Boolean(dn.isToday) : (!effDate || !todayIso || effDate === todayIso);
	const effDateLabel = effDate ? fmtCookShortDate(effDate) : 'Hôm nay';
	const todayDateLabel = todayIso ? fmtCookShortDate(todayIso) : 'hôm nay';
	const diaryDateVal = typeof state.diaryDate === 'string' ? state.diaryDate : '';
	const hasDiaryDateMismatch = Boolean(diaryDateVal && effDate && diaryDateVal !== effDate);
	const isExceeded = dn.calorieBudgetState === 'TARGET_EXCEEDED' || (dn.exceededCaloriesKcal != null && Number(dn.exceededCaloriesKcal) > 0);

	const targetKcalVal = dn.targetDailyCaloriesKcal ?? dn.targetCaloriesKcal;
	const completenessCode = dn.diaryCompleteness ?? dn.completeness ?? 'EMPTY';
	const targetKcalTxt = dn.goalConfigured && targetKcalVal != null
		? `${fmtCookExactNutrition(targetKcalVal)} kcal`
		: 'Chưa thiết lập';
	const consumedKcalTxt = dn.consumedCaloriesKcal != null
		? `${fmtCookExactNutrition(dn.consumedCaloriesKcal)} kcal${completenessCode === 'PARTIAL' ? ' (phần đã biết)' : ''}`
		: (completenessCode === 'UNKNOWN' ? 'Chưa rõ dinh dưỡng (PENDING)' : 'Chưa có dữ liệu');
	const remainingKcalTxt = !dn.goalConfigured
		? 'Chưa đặt mục tiêu'
		: isExceeded
			? `Đã vượt ${fmtCookExactNutrition(dn.exceededCaloriesKcal)} kcal`
			: (dn.remainingCaloriesKcal != null ? `${fmtCookExactNutrition(dn.remainingCaloriesKcal)} kcal` : 'Chưa rõ');

	const fmtMacroItem = (label, cVal, tVal, rVal, exVal) => {
		const cTxt = cVal != null ? `${fmtCookExactNutrition(cVal)} g` : (completenessCode === 'UNKNOWN' ? 'Chưa rõ' : '—');
		const tTxt = dn.goalConfigured && tVal != null ? ` / ${fmtCookExactNutrition(tVal)} g` : '';
		let rTxt = '';
		if (dn.goalConfigured) {
			if (exVal != null && Number(exVal) > 0) rTxt = ` (vượt ${fmtCookExactNutrition(exVal)} g)`;
			else if (rVal != null) rTxt = ` (còn ${fmtCookExactNutrition(rVal)} g)`;
		}
		return `<span><strong>${esc(label)}:</strong> ${esc(`${cTxt}${tTxt}${rTxt}`)}</span>`;
	};

	const completenessLabel = {
		EMPTY: isToday ? 'Chưa ghi bữa nào hôm nay' : `Chưa ghi bữa nào ngày ${effDateLabel}`,
		COMPLETE: `Đầy đủ dữ liệu (${dn.recordedItemCount || 0} món)`,
		PARTIAL: `Thiếu dinh dưỡng ${dn.unknownNutritionItemCount || 0}/${dn.recordedItemCount || 0} món`,
		UNKNOWN: `Chưa rõ dinh dưỡng (${dn.unknownNutritionItemCount || 0} món PENDING)`
	}[completenessCode] || '';

	return `<section class="surface surface-pad cook-daily-nutrition-card card-enter" style="margin-top:14px" aria-label="Ngữ cảnh dinh dưỡng cho nấu tại nhà">
		<div class="rec-effective-date-bar" data-rec-date-context="${esc(effDate)}" data-rec-is-today="${isToday}">
			<div class="rec-effective-date-main">
				<span class="tag">${ic('calendar', 13)} <span>Ngày áp dụng gợi ý nấu ăn: <strong>${isToday ? `Hôm nay (${esc(effDateLabel)})` : `${esc(effDateLabel)} (ngày đã chọn)`}</strong></span></span>
				<label class="rec-date-picker-pill" for="cook-effective-date">
					<span>Đổi ngày:</span>
					<input id="cook-effective-date" type="date" data-rec-effective-date value="${esc(effDate)}">
				</label>
				${!isToday ? `<button type="button" class="secondary-button rec-date-btn" data-action="rec-date-today">${ic('rotate-ccw', 13)}<span>Đặt về hôm nay (${esc(todayDateLabel)})</span></button>` : ''}
			</div>
			${hasDiaryDateMismatch ? `<div class="rec-crossdate-notice">
				<span>${ic('info', 14)} Nhật ký đang chọn ngày <strong>${esc(fmtCookShortDate(diaryDateVal))}</strong>, khác với ngày đang tính cho Nấu tại nhà (<strong>${esc(effDateLabel)}</strong>).</span>
				<button type="button" class="secondary-button rec-date-btn" data-action="rec-use-diary-date" data-target-date="${esc(diaryDateVal)}">Xem theo ngày ${esc(fmtCookShortDate(diaryDateVal))}</button>
			</div>` : ''}
		</div>
		<div class="eo-kpi-grid" style="margin-top:10px">
			<div class="eo-kpi-box">
				<span>Mục tiêu ngày</span>
				<strong>${esc(targetKcalTxt)}</strong>
				<small>${dn.goalConfigured ? 'Theo mục tiêu sức khỏe cá nhân' : 'Chưa đặt mục tiêu cá nhân'}</small>
			</div>
			<div class="eo-kpi-box">
				<span>${esc(isToday ? 'Đã nạp hôm nay' : `Đã nạp ngày ${effDateLabel}`)}</span>
				<strong>${esc(consumedKcalTxt)}</strong>
				<small>${esc(completenessLabel)}${dn.containsUnverifiedData ? ' · Có dữ liệu ước tính' : ''}</small>
			</div>
			<div class="eo-kpi-box ${isExceeded ? 'is-warn' : 'is-highlight'}">
				<span>Ngân sách năng lượng còn lại</span>
				<strong>${esc(remainingKcalTxt)}</strong>
				<small>${isExceeded ? 'Ưu tiên món luộc/canh nhẹ, đủ dinh dưỡng' : 'Đồng bộ trực tiếp với Nhật ký bữa ăn'}</small>
			</div>
		</div>
		<div class="nm-macro-sync-row" style="margin-top:10px">
			${fmtMacroItem('Đạm', dn.consumedMacrosG?.protein ?? dn.consumedProteinG, dn.targetMacrosG?.protein ?? dn.targetProteinG, dn.remainingMacrosG?.protein ?? dn.remainingProteinG, dn.exceededMacrosG?.protein ?? dn.exceededProteinG)}
			${fmtMacroItem('Tinh bột', dn.consumedMacrosG?.carbs ?? dn.consumedCarbsG, dn.targetMacrosG?.carbs ?? dn.targetCarbsG, dn.remainingMacrosG?.carbs ?? dn.remainingCarbsG, dn.exceededMacrosG?.carbs ?? dn.exceededCarbsG)}
			${fmtMacroItem('Béo', dn.consumedMacrosG?.fat ?? dn.consumedFatG, dn.targetMacrosG?.fat ?? dn.targetFatG, dn.remainingMacrosG?.fat ?? dn.remainingFatG, dn.exceededMacrosG?.fat ?? dn.exceededFatG)}
		</div>
		${dn.guidanceMessageVi ? `<div class="notice ${isExceeded ? 'notice-warn' : 'notice-info'}" style="margin-top:10px">${esc(dn.guidanceMessageVi)}</div>` : ''}
	</section>`;
}

function formatCookRegionLabel(code) {
	const raw = String(code || '').trim().toUpperCase();
	if (!raw || raw === 'DN_PILOT') return 'Đà Nẵng (giá tham khảo)';
	return code;
}

function formatCookNotice(text) {
	const raw = String(text || '').trim();
	if (!raw) return '';
	if (raw === 'RECIPE_UNAVAILABLE_FOR_BASE_FOOD') {
		return 'Món ăn này chưa có công thức nấu tại nhà được xác minh.';
	}
	return raw
		.replace(/\bDN_PILOT\b/g, 'Đà Nẵng (giá tham khảo)')
		.replace(/\bSTRUCTURE_REVIEWED_NOT_KITCHEN_TESTED\b/g, 'Đã rà soát cấu trúc, chưa kiểm thử thực tế trên bếp')
		.replace(/\bESTIMATED_EXISTING_DATASET\b/g, 'Ước tính từ bộ dữ liệu nội bộ FoodAI');
}

function formatCookUnitVi(unit) {
	const u = String(unit || '').trim().toUpperCase();
	if (u === 'G') return 'g';
	if (u === 'KG') return 'kg';
	if (u === 'ML') return 'ml';
	if (u === 'L') return 'lít';
	if (u === 'PIECE') return 'cái';
	return String(unit || '').trim().toLowerCase();
}

function splitIngredientPackageName(rawName) {
	let cleaned = typeof cleanIngredientNameVi === 'function' ? cleanIngredientNameVi(rawName) : String(rawName || '').trim();
	if (/^data05[\s_-]*ref[\s_-]*water/i.test(cleaned)) {
		return { displayName: 'Nước lọc', packNote: null };
	}
	// Strip any raw price annotations embedded in source ingredient labels
	cleaned = cleaned.replace(/\s*\([^)]*(?:\d+\s*đ|nước máy|đóng chai)[^)]*\)\s*/gi, ' ').replace(/\s+/g, ' ').trim();
	const m = cleaned.match(/^((?:Khay|Bó|Gói|Hộp|Chai|Túi|Vỉ|Cân|Lọ|Lon|Quả|Củ|Miếng|\d+(?:[.,]\d+)?\s*(?:lít|kg|g|ml))\s*(?:\d+(?:[.,]\d+)?\s*(?:kg|g|ml|l|lít|quả|trứng|viên|gói|hộp)?)?)\s+(.+)$/i);
	if (!m) return { displayName: cleaned ? cleaned.charAt(0).toUpperCase() + cleaned.slice(1) : cleaned, packNote: null };
	const namePart = m[2].trim();
	const displayName = namePart ? namePart.charAt(0).toUpperCase() + namePart.slice(1) : cleaned;
	return { displayName, packNote: `Quy cách tham khảo: ${m[1].trim()}` };
}

function normalizeCookSearchVi(str) {
	return String(str || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'd').toLowerCase().trim();
}

function cookHomeCatalogGridHtml() {
	ensureCookHomeCatalogLoaded();
	const ic = typeof icon === 'function' ? icon : () => '';
	if (state.cookHomeCatalogLoading) {
		return `<section class="surface surface-pad" style="margin-top:14px"><p class="metric-note">Đang tải danh mục công thức món cơm gia đình...</p></section>`;
	}
	const catalog = state.cookHomeCatalog;
	const recipes = Array.isArray(catalog?.recipes) ? catalog.recipes : [];
	if (!recipes.length) {
		return state.cookHomeCatalogError
			? `<section class="surface surface-pad" style="margin-top:14px"><p class="metric-note">${esc(state.cookHomeCatalogError)}</p></section>`
			: '';
	}
	const regionLabel = formatCookRegionLabel(catalog.priceRegionDefault);
	const rawQuery = typeof state !== 'undefined' ? String(state.cookCatalogQuery || '') : '';
	const normQuery = normalizeCookSearchVi(rawQuery);
	const filtered = normQuery
		? recipes.filter((r) => normalizeCookSearchVi(r.title).includes(normQuery))
		: recipes;
	return `<section class="surface surface-pad card-enter" style="margin-top:14px">
		<div class="section-title">
			<div>
				<h2>${ic('book-open', 16)} Công thức cơm nhà có sẵn (${recipes.length} món)</h2>
				<p>Tổng hợp từ bộ công thức nội bộ FoodAI kèm giá nguyên liệu ước tính tại ${esc(regionLabel)} (VND).</p>
			</div>
			<span class="tag">${filtered.length}/${recipes.length} công thức</span>
		</div>
		<div class="field" style="margin-top:10px;max-width:420px">
			<label for="cook-catalog-search" class="sr-only">Tìm công thức cơm nhà</label>
			<input id="cook-catalog-search" type="search" placeholder="Tìm nhanh công thức (ví dụ: cháo, canh, gà, cá)..." value="${esc(rawQuery)}">
		</div>
		${filtered.length ? `<div class="choice-grid" style="margin-top:12px">
			${filtered.map((r) => `<article class="choice-card cook-catalog-card" data-action="cook-select-recipe" data-recipe-id="${r.recipeId}" data-dish-name="${esc(r.title)}" data-servings="${r.servings}" tabindex="0" role="button" aria-label="Xem công thức ${esc(r.title)}">
				<strong>${esc(r.title)}</strong>
				<span class="tag">${r.servings} khẩu phần · ${r.ingredientCount} nguyên liệu · ${r.stepCount} bước</span>
				<p>Có giá ước tính: ${r.pricedIngredientCount}/${r.ingredientCount} nguyên liệu${r.notKitchenTested ? ' · Chưa kiểm thử bếp' : ''}</p>
				<div style="margin-top:10px">
					<button type="button" class="primary-button" data-action="cook-select-recipe" data-recipe-id="${r.recipeId}" data-dish-name="${esc(r.title)}" data-servings="${r.servings}">${ic('book-open', 14)}<span>Xem công thức</span></button>
				</div>
			</article>`).join('')}
		</div>` : `<p class="metric-note" style="margin-top:12px">Không tìm thấy công thức phù hợp với từ khóa “${esc(rawQuery)}”.</p>`}
	</section>`;
}

function cookHomeView() {
	const single = typeof state !== 'undefined' ? state.selectedCookDish : null;
	const backNav = single?.backTarget || 'recommendations';
	if (!single) {
		const ic = typeof icon === 'function' ? icon : () => '';
		const header = pageHeading(
			'Nấu tại nhà',
			'Xem công thức, điều chỉnh số người ăn, nguyên liệu có sẵn và chi phí ước tính theo món đã chọn.',
			button('Quay lại Gợi ý', backNav, 'secondary', 'arrow-left')
		);
		const intro = `<section class="surface surface-pad card-enter">
			<div class="rec-mode-tabs" role="tablist" aria-label="Chế độ gợi ý">
				<button type="button" class="chip" data-action="recommendations">${ic('sparkles', 14)}<span>Gợi ý món</span></button>
				<button type="button" class="chip is-selected" data-action="cook-home">${ic('chef-hat', 14)}<span>Nấu tại nhà</span></button>
				<button type="button" class="chip" data-action="eat-out">${ic('utensils', 14)}<span>Ăn ngoài</span></button>
			</div>
			<h2 style="margin:0 0 6px;font-size:1.05rem">Chưa chọn món để nấu</h2>
			<p class="metric-note" style="margin:0">Bạn có thể bấm <strong>“Nấu tại nhà”</strong> từ màn hình Gợi ý bữa ăn, hoặc chọn trực tiếp một trong các công thức cơm nhà có sẵn bên dưới để điều chỉnh số người ăn, đánh dấu nguyên liệu sẵn có và xem danh sách đi chợ kèm chi phí ước tính.</p>
		</section>`;
		const catalogHtml = cookHomeCatalogGridHtml();
		return `<div class="rec-page">${header}${intro}${cookHomeNutritionBannerHtml()}${catalogHtml}</div>`;
	}

	const d = single.result;
	if (!d?.dailyNutrition && !state.cookHomeDailyNutrition && typeof effectiveRecommendationDate === 'function') {
		ensureCookHomeCatalogLoaded();
	}
	const rawTitle = single.dishName || d?.nameVi || 'Nấu tại nhà';
	const parsed = typeof splitDishNameAndMeta === 'function'
		? splitDishNameAndMeta(rawTitle)
		: { displayName: rawTitle, searchName: rawTitle, metaTags: [] };
	const backLabel = backNav === 'cook-open' ? 'Quay lại danh sách' : 'Quay lại';
	const header = pageHeading(
		'Nấu tại nhà',
		'Hướng dẫn chế biến, nguyên liệu cần chuẩn bị và chi phí ước tính.',
		button(backLabel, backNav, 'secondary', 'arrow-left')
	);
	if (single.loading) {
		return `<div class="rec-page">${header}<section class="surface surface-pad">${typeof skeletonCard === 'function' ? skeletonCard(4) : '<p>Đang tải công thức và đối chiếu nguyên liệu...</p>'}</section></div>`;
	}
	if (single.error) {
		return `<div class="rec-page">${header}<section class="surface surface-pad">${typeof errorState === 'function' ? errorState('Không tải được công thức', single.error, 'recommendations') : `<p role="alert">${esc(single.error)}</p>`}</section></div>`;
	}
	if (!d) {
		return `<div class="rec-page">${header}<section class="surface surface-pad"><p role="alert">Không có dữ liệu công thức cho món đã chọn.</p></section></div>`;
	}

	const ic = typeof icon === 'function' ? icon : () => '';
	const fmtInt = (v) => (typeof fmtNumber === 'function' ? fmtNumber(v) : String(Math.round(Number(v))));
	const fmtDec = (v) => (typeof formatDecimalVi === 'function' ? formatDecimalVi(v, '', 2) : String(v));
	const nut = d.nutritionData?.perServing || d.nutritionPerServing;
	const nutLine = nut?.caloriesKcal != null
		? [
			`${fmtInt(nut.caloriesKcal)} kcal`,
			nut.proteinG != null ? `Đạm ${fmtInt(nut.proteinG)}g` : null,
			nut.carbsG != null ? `Tinh bột ${fmtInt(nut.carbsG)}g` : null,
			nut.fatG != null ? `Béo ${fmtInt(nut.fatG)}g` : null
		].filter(Boolean).join(' · ')
		: 'Chưa có dữ liệu dinh dưỡng xác minh';

	const ingredients = Array.isArray(d.ingredients) ? d.ingredients : [];
	const stepsArr = Array.isArray(d.steps) ? d.steps : [];
	if (ingredients.length === 0 && stepsArr.length === 0) {
		const userNotices = (d.notices || []).filter((n) => n !== 'RECIPE_UNAVAILABLE_FOR_BASE_FOOD');
		return `<div class="rec-page">${header}
			<section class="surface surface-pad card-enter">
				<div class="section-title">
					<div>
						<h2>${ic('info', 16)} Chưa có công thức nấu tại nhà cho "${esc(parsed.displayName)}"</h2>
						<p>Danh mục 20 món nhận diện ảnh YOLO hiện tập trung vào món ăn đường phố/nhà hàng và chưa có công thức nấu tại nhà được xác minh.</p>
					</div>
					<span class="tag">Chưa hỗ trợ công thức</span>
				</div>
				${userNotices.map((n) => `<p class="metric-note" style="margin:8px 0 0">${esc(n)}</p>`).join('')}
				<div class="hero-actions" style="margin-top:14px">
					${button('Tìm quán gần đây', 'nearby', 'primary', 'map-pin')}
					${button('Quay lại Gợi ý bữa ăn', backNav, 'secondary', 'arrow-left')}
				</div>
			</section>
			${cookHomeCatalogGridHtml()}
		</div>`;
	}

	const consumptionCost = formatCookCostBlock(resolveCookConsumptionCost(single, d), fmtInt);
	const purchaseCost = formatCookCostBlock(d.costData?.purchase || d.shoppingSummary?.estimatedTotalCostVnd, fmtInt);
	const imgUrl = typeof foodImageSrc === 'function'
		? foodImageSrc({ ...d, nameVi: parsed.displayName })
		: 'images/food-placeholder.svg';
	const totalMin = d.preparationMinutes ?? d.totalMinutes ?? ((d.prepMinutes != null || d.cookMinutes != null) ? ((d.prepMinutes || 0) + (d.cookMinutes || 0) || null) : null);
	const sourceMeta = [...(parsed.metaTags || []), ...(d.notices || [])];

	const peopleVal = Math.min(20, Math.max(1, Number(single.people || d.servings || 1) || 1));
	const pantryMap = single.pantryMap && typeof single.pantryMap === 'object' ? single.pantryMap : {};
	const accountScope = resolveCookAccountScope();
	const dishKey = resolveCookDishKey(single, d);
	const checkedSet = getCookChecklistSet(accountScope, dishKey);
	const activeKeys = new Set(ingredients.map(resolveCookIngredientKey));
	const checkedCount = [...checkedSet].filter(k => activeKeys.has(k)).length;

	const hasRealPhoto = Boolean(imgUrl && imgUrl !== 'images/food-placeholder.svg');
	return `<div class="rec-page">${header}
		${cookHomeNutritionBannerHtml()}
		<article class="cook-recipe-shell card-enter">
			<section class="surface cook-recipe-hero ${hasRealPhoto ? '' : 'cook-recipe-hero--compact'}">
				${hasRealPhoto ? `<div class="cook-recipe-photo">
					<img src="${esc(imgUrl)}" alt="${esc(parsed.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
				</div>` : ''}
				<div class="cook-recipe-summary">
					<span class="eyebrow">${ic('chef-hat', 13)} CÔNG THỨC GIA ĐÌNH</span>
					<h2>${esc(parsed.displayName)}</h2>
					<div class="cook-summary-strip">
						<span>${ic('users', 14)} <strong>${esc(d.servings || peopleVal)}</strong> người</span>
						<span>${ic('clock', 14)} <strong>${totalMin ? `${esc(totalMin)} phút` : 'Chưa ghi thời gian'}</strong></span>
						<span data-cook-cost="consumption">${ic('wallet', 14)} Nguyên liệu tiêu thụ: <strong>${esc(consumptionCost.text)}</strong>${consumptionCost.badge && consumptionCost.badge !== consumptionCost.text ? ` (${esc(consumptionCost.badge)})` : ''}</span>
						<span data-cook-cost="purchase">${ic('shopping-bag', 14)} Cần mua thêm: <strong>${esc(purchaseCost.text)}</strong>${purchaseCost.badge && purchaseCost.badge !== purchaseCost.text ? ` (${esc(purchaseCost.badge)})` : ''}</span>
					</div>
					<p class="metric-note" style="margin:6px 0 0">Giá trị nguyên liệu tiêu thụ được tính theo tỷ lệ định lượng món ăn (không giảm khi trừ đồ có sẵn tại nhà) và có thể khác hóa đơn mua trọn gói/khay tại chợ hoặc siêu thị.</p>
					<p class="cook-nutr-line">${ic('activity', 14)} <span>${esc(nutLine)}</span></p>
				</div>
			</section>

			<details class="surface surface-pad cook-pantry-expander" id="cook-single-controls" open aria-label="Điều chỉnh khẩu phần và nguyên liệu sẵn có">
				<summary class="cook-pantry-summary">
					<span>${ic('sliders-horizontal', 15)} Điều chỉnh số người ăn &amp; nguyên liệu có sẵn tại nhà</span>
					<span class="metric-note">Đang tính cho: ${esc(peopleVal)} người</span>
				</summary>
				<div class="cook-pantry-body">
					<div class="rec-form-grid" style="margin-top:10px">
						<div class="field">
							<label for="cook-people-input">Số người ăn (1–20)</label>
							<input id="cook-people-input" name="people" type="number" min="1" max="20" step="1" data-cook-people value="${esc(peopleVal)}">
						</div>
					</div>
					${ingredients.length ? `<fieldset style="margin-top:10px"><legend>Nguyên liệu có sẵn tại nhà (trừ vào lượng cần mua)</legend>
						<div class="rec-form-grid" style="margin-top:8px">
							${ingredients.map((i) => {
								const ingKey = resolveCookIngredientKey(i);
								const ingLabel = splitIngredientPackageName(i.nameVi).displayName;
								const unitVi = formatCookUnitVi(i.unit);
								const curQty = pantryMap[ingKey]?.quantity ?? '';
								return `<div class="field">
									<label for="cook-pantry-${esc(ingKey)}">${esc(ingLabel)} (${esc(unitVi)})</label>
									<input id="cook-pantry-${esc(ingKey)}" type="number" min="0" max="100000" step="0.01" data-cook-pantry-key="${esc(ingKey)}" data-cook-pantry-unit="${esc(i.unit)}" value="${esc(curQty)}" placeholder="0">
								</div>`;
							}).join('')}
						</div>
					</fieldset>` : ''}
					<div class="hero-actions" style="margin-top:12px">
						<button type="button" class="primary-button" data-action="cook-single-recalc" ${single.recalculating ? 'disabled' : ''}>${single.recalculating ? 'Đang tính lại…' : 'Tính lại công thức &amp; chi phí'}</button>
						<button type="button" class="secondary-button" data-action="cook-single-reset" ${single.recalculating ? 'disabled' : ''}>${ic('rotate-ccw', 14)}<span>Đặt lại mặc định</span></button>
					</div>
					${single.recalcError ? `<p role="alert" class="cook-recalc-error" style="margin-top:8px">${esc(single.recalcError)}</p>` : ''}
				</div>
			</details>

			${d.shoppingSummary ? `<section class="surface surface-pad cook-shopping-summary" style="margin-top:12px">
				<div class="section-title">
					<h3>${ic('shopping-bag', 15)} Tóm tắt đi chợ</h3>
					<span class="tag">Cần mua ${d.shoppingSummary.totalItemsToBuy} nguyên liệu</span>
				</div>
				<p class="metric-note" style="margin:6px 0 0">Giá trị nguyên liệu tiêu thụ (ước tính theo định lượng): <strong>${esc(consumptionCost.text)}</strong> (${esc(consumptionCost.badge)}) · Chi phí cần mua thêm (sau trừ nguyên liệu sẵn có): <strong>${esc(purchaseCost.text)}</strong> (${esc(purchaseCost.badge)})${d.shoppingSummary.missingPriceCount > 0 ? ` · <strong>Cảnh báo:</strong> ${d.shoppingSummary.missingPriceCount} nguyên liệu chưa có giá tham khảo (giữ trạng thái chưa có dữ liệu, không tính là 0 đ).` : ''}</p>
			</section>` : ''}

			<div class="cook-recipe-columns">
				<section class="surface surface-pad cook-ingredients-panel">
					<div class="section-title">
						<h2>${ic('shopping-basket', 16)} Nguyên liệu (${ingredients.length})</h2>
						<span class="tag" data-cook-checklist-progress title="Đánh dấu chuẩn bị nấu (riêng biệt với nguyên liệu sẵn có trừ đi chợ)">Đã chuẩn bị ${checkedCount}/${ingredients.length}</span>
					</div>
					<p class="metric-note" style="margin:0 0 10px">Tích chọn để theo dõi bước sơ chế (không làm thay đổi số lượng nguyên liệu có sẵn tại nhà ở bảng trên).</p>
					<ul class="cook-checklist">
						${ingredients.map((i, idx) => {
							const itemKey = resolveCookIngredientKey(i);
							const isChecked = checkedSet.has(itemKey);
							const nameSplit = splitIngredientPackageName(i.nameVi);
							const unitVi = formatCookUnitVi(i.unit);
							const reqQty = fmtDec(i.requiredQuantity);
							const pantryQty = Number(i.inPantryQuantity || 0);
							const buyNum = i.toBuyQuantity != null ? Number(i.toBuyQuantity) : Number(i.requiredQuantity);
							const buyQty = fmtDec(buyNum);
							const qtyLine = pantryQty > 0
								? `Cần dùng: ${reqQty} ${unitVi} · Đã có sẵn: ${fmtDec(pantryQty)} ${unitVi} · Cần mua thêm: ${buyQty} ${unitVi}`
								: `Cần dùng: ${reqQty} ${unitVi} · Cần mua: ${buyQty} ${unitVi}`;
							const ingCostObj = i.estimatedCostVnd || i.consumptionCost || i.purchaseCost;
							const ingCostLine = buyNum <= 0
								? ' · Chi phí mua thêm: 0 đ (đã có đủ tại nhà)'
								: (ingCostObj?.lower != null
									? ` · Chi phí mua ước tính: ${fmtInt(ingCostObj.lower)}${ingCostObj.upper != null && ingCostObj.upper !== ingCostObj.lower ? `–${fmtInt(ingCostObj.upper)}` : ''} đ`
									: ' · Chưa có giá tham khảo');
							return `<li>
							<label class="cook-check-row" for="cook-ing-${idx}">
								<input id="cook-ing-${idx}" type="checkbox" data-cook-check-item="${esc(itemKey)}" ${isChecked ? 'checked' : ''}>
								<span class="cook-check-body">
									<strong>${esc(nameSplit.displayName)}</strong>
									<small>${esc(qtyLine + ingCostLine)}${nameSplit.packNote ? ` · ${esc(nameSplit.packNote)}` : ''}</small>
								</span>
							</label>
						</li>`;
						}).join('')}
					</ul>
					<div class="hero-actions" style="margin-top:14px">
						<button type="button" class="primary-button" data-action="cook-home-find-stores">${ic('map-pin', 15)}<span>Tìm nơi mua nguyên liệu</span></button>
					</div>
				</section>

				<section class="surface surface-pad cook-steps-panel">
					<div class="section-title">
						<h2>${ic('list-ordered', 16)} Các bước chế biến (${(d.steps || []).length})</h2>
					</div>
					<ol class="cook-steps-list">
						${(d.steps || []).map((st, idx) => {
							const stepText = typeof cleanRecipeStepText === 'function' ? cleanRecipeStepText(st.instruction) : st.instruction;
							return `<li class="cook-step-card">
							<span class="cook-step-num">${idx + 1}</span>
							<p>${esc(stepText)}</p>
						</li>`;
						}).join('')}
					</ol>
				</section>
			</div>

			${sourceMeta.length ? `<section class="surface surface-pad cook-source-panel">
				<h3>${ic('info', 15)} Nguồn công thức &amp; trạng thái xác minh</h3>
				<div class="chip-group" style="margin-top:8px">
					${parsed.metaTags.map(t => `<span class="tag">${esc(t)}</span>`).join('')}
				</div>
				${(d.notices || []).map(n => formatCookNotice(n)).filter(Boolean).map(n => `<p class="metric-note" style="margin:6px 0 0">${esc(n)}</p>`).join('')}
			</section>` : ''}
		</article>
	</div>`;
}

function refreshCookHomeView() {
	if (typeof state === 'undefined' || state.view !== 'cook-home') return;
	const focused = document.activeElement, name = focused?.id || focused?.name, start = focused?.selectionStart, end = focused?.selectionEnd;
	render();
	if (name) {
		const replacement = document.getElementById(name) || [...document.querySelectorAll('input[name],select[name],textarea[name]')].find(n => n.name === name);
		replacement?.focus({ preventScroll: true });
		if (replacement && typeof start === 'number' && replacement.type === 'text') replacement.setSelectionRange(start, end);
	}
}
