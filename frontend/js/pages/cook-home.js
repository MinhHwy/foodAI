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

function formatCookCostBlock(costObj, fmtInt) {
	if (!costObj || costObj.status === 'UNKNOWN' || costObj.lower == null) {
		return { text: 'Chưa có dữ liệu', badge: 'UNKNOWN' };
	}
	const upper = costObj.upper != null && costObj.upper !== costObj.lower
		? ` – ${fmtInt(costObj.upper)}`
		: '';
	const badge = costObj.verificationStatus === 'VERIFIED'
		? 'Đã xác minh'
		: (costObj.status === 'PARTIAL' ? 'Thiếu một phần dữ liệu giá' : 'Chi phí ước tính');
	return { text: `${fmtInt(costObj.lower)}${upper} đ`, badge };
}

function cookHomeView() {
	const single = typeof state !== 'undefined' ? state.selectedCookDish : null;
	if (!single) {
		const header = pageHeading(
			'Nấu tại nhà',
			'Xem công thức, điều chỉnh số người ăn, nguyên liệu có sẵn và chi phí ước tính theo món đã chọn.',
			button('Chọn món từ Gợi ý', 'recommendations', 'secondary', 'arrow-left')
		);
		const body = typeof emptyState === 'function'
			? emptyState(
				'chef-hat',
				'Chưa chọn món để nấu',
				'Hãy chọn một món trong Gợi ý bữa ăn và bấm “Nấu tại nhà” để xem định lượng nguyên liệu, chi phí tiêu thụ và chi phí mua sắm.',
				button('Xem gợi ý bữa ăn', 'recommendations', 'primary', 'sparkles')
			)
			: '<p class="metric-note">Hãy chọn một món từ Gợi ý bữa ăn để bắt đầu.</p>';
		return `<div class="rec-page">${header}<section class="surface surface-pad card-enter">${body}</section></div>`;
	}

	const d = single.result;
	const rawTitle = single.dishName || d?.nameVi || 'Nấu tại nhà';
	const parsed = typeof splitDishNameAndMeta === 'function'
		? splitDishNameAndMeta(rawTitle)
		: { displayName: rawTitle, searchName: rawTitle, metaTags: [] };
	const header = pageHeading(
		parsed.displayName,
		'Hướng dẫn nấu tại nhà, nguyên liệu cần mua và các bước thực hiện.',
		button('Quay lại Gợi ý', 'recommendations', 'secondary', 'arrow-left')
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

	const consumptionCost = formatCookCostBlock(d.costData?.consumption, fmtInt);
	const purchaseCost = formatCookCostBlock(d.costData?.purchase, fmtInt);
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
	const ingredients = Array.isArray(d.ingredients) ? d.ingredients : [];
	const activeKeys = new Set(ingredients.map(resolveCookIngredientKey));
	const checkedCount = [...checkedSet].filter(k => activeKeys.has(k)).length;

	return `<div class="rec-page">${header}
		<article class="cook-recipe-shell card-enter">
			<section class="surface cook-recipe-hero">
				<div class="cook-recipe-photo">
					<img src="${esc(imgUrl)}" alt="${esc(parsed.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
				</div>
				<div class="cook-recipe-summary">
					<span class="eyebrow">${ic('chef-hat', 13)} CÔNG THỨC GIA ĐÌNH</span>
					<h2>${esc(parsed.displayName)}</h2>
					<div class="cook-meta-grid">
						<div class="cook-meta-pill"><span>Khẩu phần</span><strong>${esc(d.servings || peopleVal)} người</strong></div>
						<div class="cook-meta-pill"><span>Thời gian</span><strong>${totalMin ? `${esc(totalMin)} phút` : 'Chưa ghi thời gian'}</strong></div>
						<div class="cook-meta-pill" data-cook-cost="consumption"><span>Chi phí tiêu thụ (${esc(consumptionCost.badge)})</span><strong>${esc(consumptionCost.text)}</strong></div>
						<div class="cook-meta-pill" data-cook-cost="purchase"><span>Chi phí mua thực tế (${esc(purchaseCost.badge)})</span><strong>${esc(purchaseCost.text)}</strong></div>
					</div>
					<p class="cook-nutr-line">${ic('activity', 14)} <span>${esc(nutLine)}</span></p>
				</div>
			</section>

			<section class="surface surface-pad" id="cook-single-controls" aria-label="Điều chỉnh khẩu phần và nguyên liệu sẵn có">
				<div class="section-title">
					<h2>${ic('sliders-horizontal', 16)} Điều chỉnh khẩu phần &amp; nguyên liệu có sẵn</h2>
				</div>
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
							const ingName = typeof cleanIngredientNameVi === 'function' ? cleanIngredientNameVi(i.nameVi) : i.nameVi;
							const curQty = pantryMap[ingKey]?.quantity ?? '';
							return `<div class="field">
								<label for="cook-pantry-${esc(ingKey)}">${esc(ingName)} (${esc(i.unit)})</label>
								<input id="cook-pantry-${esc(ingKey)}" type="number" min="0" max="100000" step="0.01" data-cook-pantry-key="${esc(ingKey)}" data-cook-pantry-unit="${esc(i.unit)}" value="${esc(curQty)}" placeholder="0">
							</div>`;
						}).join('')}
					</div>
				</fieldset>` : ''}
				<div class="hero-actions" style="margin-top:12px">
					<button type="button" class="primary-button" data-action="cook-single-recalc" ${single.recalculating ? 'disabled' : ''}>${single.recalculating ? 'Đang tính lại…' : 'Tính lại công thức &amp; chi phí'}</button>
				</div>
				${single.recalcError ? `<p role="alert" class="cook-recalc-error" style="margin-top:8px">${esc(single.recalcError)}</p>` : ''}
			</section>

			<div class="cook-recipe-columns">
				<section class="surface surface-pad cook-ingredients-panel">
					<div class="section-title">
						<h2>${ic('shopping-basket', 16)} Nguyên liệu (${ingredients.length})</h2>
						<span class="tag" data-cook-checklist-progress>Đã chuẩn bị ${checkedCount}/${ingredients.length}</span>
					</div>
					<ul class="cook-checklist">
						${ingredients.map((i, idx) => {
							const itemKey = resolveCookIngredientKey(i);
							const isChecked = checkedSet.has(itemKey);
							const ingName = typeof cleanIngredientNameVi === 'function' ? cleanIngredientNameVi(i.nameVi) : i.nameVi;
							const reqQty = fmtDec(i.requiredQuantity);
							const buyQty = i.toBuyQuantity != null ? fmtDec(i.toBuyQuantity) : null;
							const showSeparateBuy = buyQty !== null && Number(i.toBuyQuantity) !== Number(i.requiredQuantity);
							const qtyLine = showSeparateBuy
								? `Cần dùng: ${reqQty} ${i.unit} · Cần mua: ${buyQty} ${i.unit}`
								: `Định lượng: ${reqQty} ${i.unit}`;
							return `<li>
							<label class="cook-check-row" for="cook-ing-${idx}">
								<input id="cook-ing-${idx}" type="checkbox" data-cook-check-item="${esc(itemKey)}" ${isChecked ? 'checked' : ''}>
								<span class="cook-check-body">
									<strong>${esc(ingName)}</strong>
									<small>${esc(qtyLine)}</small>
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
				${(d.notices || []).map(n => `<p class="metric-note" style="margin:6px 0 0">${esc(n)}</p>`).join('')}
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
