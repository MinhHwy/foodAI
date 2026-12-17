// FoodAI HITL meal review (owner-approved architecture, 2026-12-15).
// AI recognises the base food -> the user confirms base food, variant and portion -> the backend
// calculates nutrition (POST /api/v1/nutrition/preview) and persists the diary snapshot.
// Nothing about the variant catalog is hard-coded here: variants and portions come from
// GET /api/v1/foods/{foodId}/variants. Pure helpers are exported for node tests.
(function (root) {
	'use strict';

	const PORTION_ORDER = ['SMALL', 'MEDIUM', 'LARGE'];
	const PORTION_NAMES = { SMALL: 'Nhỏ', MEDIUM: 'Vừa', LARGE: 'Lớn' };
	const MIN_GRAMS = 0.01;
	const MAX_GRAMS = 5000;
	const MAX_QTY = 20;
	const VARIANT_FILTER_THRESHOLD = 8;
	let cardSeq = 0;

	function validateGramsValue(raw) {
		if (raw == null || String(raw).trim() === '') return 'Vui lòng nhập khối lượng.';
		const g = Number(String(raw).trim());
		if (!Number.isFinite(g)) return 'Khối lượng không hợp lệ.';
		if (g < MIN_GRAMS) return 'Khối lượng phải lớn hơn hoặc bằng 0,01 g.';
		if (g > MAX_GRAMS) return 'Khối lượng không được vượt quá 5.000 g.';
		return null;
	}

	function nextKey(prefix) { cardSeq += 1; return `${prefix}-${cardSeq}`; }

	function toNumber(value) {
		if (value == null || (typeof value === 'string' && value.trim() === '')) return null;
		const n = Number(value);
		return Number.isFinite(n) ? n : null;
	}

	function foldText(text) {
		return String(text || '').replace(/đ/g, 'd').replace(/Đ/g, 'D').normalize('NFD')
			.replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();
	}

	// ------------------------------------------------------------------ pure state helpers
	function blankSelection() {
		return { variantId: null, customVariantName: '', mode: 'portion', portionKey: null, quantity: 1, customGrams: '' };
	}

	function cardFromRecognitionItem(item) {
		const foodId = item.selectedFoodId || item.predictedFoodId || null;
		return Object.assign({
			key: `ai-${item.id}`, source: 'AI', recognitionItemId: item.id,
			predictedLabel: item.predictedLabel || null, predictedFoodName: item.predictedFoodName || null,
			predictedFoodId: item.predictedFoodId || null, confidence: toNumber(item.confidenceScore),
			bbox: [item.bboxX, item.bboxY, item.bboxWidth, item.bboxHeight].every(v => toNumber(v) != null)
				? { x: Number(item.bboxX), y: Number(item.bboxY), w: Number(item.bboxWidth), h: Number(item.bboxHeight) } : null,
			aiVariantHint: item.aiVariantHint || null, reviewedStatus: item.status || 'PREDICTED',
			foodId, removed: item.status === 'REJECTED', variantFilter: '', preview: null, error: null
		}, blankSelection(), item.selectedVariantId ? { variantId: item.selectedVariantId } : {},
		item.customVariantName ? { customVariantName: item.customVariantName } : {},
		item.portionKey ? { portionKey: item.portionKey } : {});
	}

	function createReviewFromSession(session) {
		const items = Array.isArray(session?.items) ? session.items : [];
		return {
			sessionId: session?.sessionId ?? null, imageUrl: session?.imageUrl ?? null,
			modelVersion: session?.modelVersion ?? null, isMocked: Boolean(session?.isMocked),
			cards: items.map(cardFromRecognitionItem), summary: null, saving: false, previewSeq: 0
		};
	}

	function createManualReview() {
		return { sessionId: null, imageUrl: null, modelVersion: null, isMocked: false, cards: [], summary: null, saving: false, previewSeq: 0 };
	}

	function createManualCard() {
		return Object.assign({
			key: nextKey('manual'), source: 'MANUAL', recognitionItemId: null, predictedLabel: null,
			predictedFoodName: null, predictedFoodId: null, confidence: null, bbox: null, aiVariantHint: null,
			reviewedStatus: null, foodId: null, removed: false, variantFilter: '', preview: null, error: null
		}, blankSelection());
	}

	function activeCards(review) {
		return (review?.cards || []).filter(c => !c.removed);
	}

	/** Changing the base food invalidates variant and portion (they belong to the old food). */
	function changeFood(card, foodId) {
		const id = toNumber(foodId);
		if (id === card.foodId) return card;
		Object.assign(card, blankSelection(), { foodId: id, variantFilter: '', preview: null, error: null });
		return card;
	}

	/** Changing the variant keeps the portion size if the new variant offers it, otherwise defaults to MEDIUM. */
	function changeVariant(card, variantId, catalog) {
		const id = toNumber(variantId);
		const variant = findVariant(catalog, id);
		card.variantId = variant ? variant.id : null;
		if (!variant || !variant.other) card.customVariantName = '';
		const options = portionOptions(catalog, card.variantId);
		if (card.mode === 'portion') {
			const keep = options.find(p => p.portionKey === card.portionKey);
			const medium = options.find(p => p.portionKey === 'MEDIUM');
			card.portionKey = keep ? keep.portionKey : medium ? 'MEDIUM' : options[0]?.portionKey || null;
			if (!card.portionKey) card.mode = 'grams';
		}
		card.preview = null;
		return card;
	}

	function findVariant(catalog, variantId) {
		if (!catalog || variantId == null) return null;
		return (catalog.variants || []).find(v => v.id === variantId) || null;
	}

	function portionOptions(catalog, variantId) {
		if (!catalog) return [];
		const variant = findVariant(catalog, variantId);
		const list = variant && Array.isArray(variant.portions) && variant.portions.length ? variant.portions : (catalog.foodPortions || []);
		return [...list].sort((a, b) => PORTION_ORDER.indexOf(a.portionKey) - PORTION_ORDER.indexOf(b.portionKey));
	}

	function filterVariants(catalog, filterText) {
		const list = catalog?.variants || [];
		const q = foldText(filterText);
		if (!q) return list;
		return list.filter(v => v.other || foldText(v.nameVi).includes(q) || (v.aliases || []).some(a => foldText(a).includes(q)));
	}

	/** Client-side checks mirror the backend; the backend remains authoritative. */
	function validateCard(card, catalog) {
		if (card.removed) return null;
		if (!card.foodId) return 'Vui lòng chọn món ăn cho thẻ này.';
		if (catalog && (catalog.variants || []).length && !card.variantId) return 'Vui lòng chọn biến thể (hoặc "Khác").';
		const variant = findVariant(catalog, card.variantId);
		if (variant?.other && String(card.customVariantName || '').trim().length > 120) return 'Tên tự nhập tối đa 120 ký tự.';
		if (card.mode === 'grams') {
			return validateGramsValue(card.customGrams);
		} else {
			if (!card.portionKey) return 'Vui lòng chọn khẩu phần hoặc nhập khối lượng.';
			const q = toNumber(card.quantity);
			if (q == null || q <= 0 || q > MAX_QTY) return 'Số khẩu phần không hợp lệ (từ 0,01 đến 20).';
			const chosenPortion = portionOptions(catalog, card.variantId).find(p => p.portionKey === card.portionKey);
			if (chosenPortion && Number(chosenPortion.grams) * q > MAX_GRAMS) {
				return 'Tổng khối lượng khẩu phần không được vượt quá 5.000 g.';
			}
		}
		return null;
	}

	function selectionFields(card, catalog) {
		const fields = {};
		if (card.variantId) fields.variantId = card.variantId;
		const variant = findVariant(catalog, card.variantId);
		const custom = String(card.customVariantName || '').trim();
		if (variant?.other && custom) fields.customVariantName = custom;
		if (card.mode === 'grams') {
			const g = toNumber(card.customGrams);
			if (g != null && g > 0) fields.consumedGrams = Math.round(g * 100) / 100;
		} else if (card.portionKey) {
			fields.portionKey = card.portionKey;
			const q = toNumber(card.quantity);
			if (q != null && q !== 1) fields.quantity = q;
		}
		return fields;
	}

	function previewRequest(review, catalogs) {
		return {
			items: activeCards(review).filter(c => c.foodId).map(c => Object.assign(
				{ clientKey: c.key, foodId: c.foodId }, selectionFields(c, catalogs[c.foodId])))
		};
	}

	function applyPreview(review, response) {
		const byKey = new Map((response?.items || []).map(r => [r.clientKey, r]));
		for (const card of review.cards) card.preview = byKey.get(card.key) || null;
		review.summary = response?.summary || null;
		return review;
	}

	/** Diary payload: AI cards reference the reviewed recognition item; manual cards carry their own selection. */
	function diaryItems(review, catalogs) {
		return activeCards(review).map(c => c.source === 'AI' && c.recognitionItemId
			? { recognitionItemId: c.recognitionItemId }
			: Object.assign({ foodId: c.foodId }, selectionFields(c, catalogs[c.foodId])));
	}

	function totalsText(summary, activeCount) {
		if (!activeCount) return 'Chưa có món nào trong bữa ăn.';
		if (!summary) return 'Đang tính dinh dưỡng…';
		const fmt = v => (v == null ? '—' : Number(v).toLocaleString('vi-VN'));
		if (summary.status === 'COMPLETE' && summary.total) {
			const t = summary.total;
			return `Tổng bữa ăn: ${fmt(t.caloriesKcal)} kcal · Đạm ${fmt(t.proteinG)} g · Tinh bột ${fmt(t.carbsG)} g · Béo ${fmt(t.fatG)} g${summary.containsUnverifiedData ? ' (có số liệu ước tính)' : ''}`;
		}
		if (summary.status === 'PARTIAL' && summary.knownSubtotal) {
			const t = summary.knownSubtotal;
			return `Tổng CHƯA ĐẦY ĐỦ (${summary.missingItemCount}/${summary.itemCount} món thiếu dữ liệu): đã biết ${fmt(t.caloriesKcal)} kcal · Đạm ${fmt(t.proteinG)} g · Tinh bột ${fmt(t.carbsG)} g · Béo ${fmt(t.fatG)} g`;
		}
		return 'Chưa tính được tổng dinh dưỡng: các món chưa có dữ liệu dinh dưỡng hoặc khối lượng.';
	}

	const REASON_TEXT = {
		QUANTITY_UNKNOWN: 'chưa có khối lượng',
		NUTRITION_PENDING: 'biến thể chưa có dữ liệu dinh dưỡng có nguồn',
		CUSTOM_VARIANT: 'món tự nhập không có dữ liệu dinh dưỡng',
		INVALID_SELECTION: 'lựa chọn không hợp lệ'
	};

	function unavailableText(preview) {
		if (!preview) return 'Chưa tính.';
		if (preview.calculationStatus === 'INVALID') return preview.error || 'Lựa chọn không hợp lệ.';
		const reasons = (preview.missingReasons || []).map(r => REASON_TEXT[r] || r);
		return `Chưa có dữ liệu dinh dưỡng${reasons.length ? ` (${reasons.join(', ')})` : ''}.`;
	}

	/** CSS background crop of the detection from center-normalized bbox. */
	function cropStyle(imageUrl, bbox) {
		if (!imageUrl || !bbox || !(bbox.w > 0) || !(bbox.h > 0)) return null;
		const w = Math.min(1, bbox.w), h = Math.min(1, bbox.h);
		const left = Math.max(0, Math.min(1 - w, bbox.x - w / 2)), top = Math.max(0, Math.min(1 - h, bbox.y - h / 2));
		const posX = w >= 1 ? 0 : (left / (1 - w)) * 100, posY = h >= 1 ? 0 : (top / (1 - h)) * 100;
		const safeUrl = String(imageUrl).replace(/["\\\n\r()]/g, encodeURIComponent);
		return `background-image:url("${safeUrl}");background-size:${(100 / w).toFixed(2)}% ${(100 / h).toFixed(2)}%;background-position:${posX.toFixed(2)}% ${posY.toFixed(2)}%`;
	}

	const pure = {
		createReviewFromSession, createManualReview, createManualCard, cardFromRecognitionItem, activeCards,
		changeFood, changeVariant, portionOptions, filterVariants, validateGramsValue, validateCard, selectionFields,
		previewRequest, applyPreview, diaryItems, totalsText, unavailableText, cropStyle, foldText
	};

	if (typeof module !== 'undefined' && module.exports) { module.exports = pure; return; }

	// ------------------------------------------------------------------ browser runtime
	const reviewApi = {
		foods: (page) => apiFetch(`/api/v1/foods?q=&page=${page}&size=100`).then(apiResponseData),
		variants: (foodId) => apiFetch(`/api/v1/foods/${encodeURIComponent(foodId)}/variants`).then(apiResponseData),
		preview: (body) => apiFetch('/api/v1/nutrition/preview', { method: 'POST', body }).then(apiResponseData)
	};
	const catalogs = {};       // foodId -> variant catalog
	const catalogErrors = {};  // foodId -> message
	const catalogLoading = new Set();
	let foodsState = { items: null, loading: false, error: null };
	let previewTimer = null;

	function review() { return state.mealReview; }

	function ensureFromSession(session) {
		if (!session) return null;
		if (!state.mealReview || state.mealReview.sessionId !== session.sessionId) {
			state.mealReview = createReviewFromSession(session);
			bootstrap();
		}
		return state.mealReview;
	}

	function startManual() {
		state.mealReview = createManualReview();
		state.mealReview.cards.push(createManualCard());
		bootstrap();
	}

	function bootstrap() {
		loadFoods();
		for (const c of state.mealReview.cards) if (c.foodId) loadCatalog(c.foodId);
		schedulePreview(0);
	}

	async function loadFoods() {
		if (foodsState.items || foodsState.loading) return;
		foodsState.loading = true;
		try {
			const all = [];
			for (let page = 0; page < 5; page += 1) {
				const result = await reviewApi.foods(page);
				all.push(...(result.items || []));
				if (page + 1 >= (result.totalPages || 0)) break;
			}
			foodsState.items = all.sort((a, b) => String(a.nameVi).localeCompare(String(b.nameVi), 'vi'));
			foodsState.error = null;
		} catch (error) {
			foodsState.error = error.message || 'Không tải được danh sách món.';
		} finally {
			foodsState.loading = false;
			rerender();
		}
	}

	async function loadCatalog(foodId) {
		if (!foodId || catalogs[foodId] || catalogLoading.has(foodId)) return;
		catalogLoading.add(foodId);
		delete catalogErrors[foodId];
		try {
			catalogs[foodId] = await reviewApi.variants(foodId);
			// Restore a portion default for cards that reference this food but have none yet.
			for (const c of (review()?.cards || [])) {
				if (c.foodId === foodId && c.variantId) changeVariant(c, c.variantId, catalogs[foodId]);
			}
		} catch (error) {
			catalogErrors[foodId] = error.message || 'Không tải được biến thể.';
		} finally {
			catalogLoading.delete(foodId);
			rerender();
			schedulePreview();
		}
	}

	function schedulePreview(delay = 300) {
		clearTimeout(previewTimer);
		previewTimer = setTimeout(runPreview, delay);
	}

	async function runPreview() {
		const r = review();
		if (!r) return;
		const body = previewRequest(r, catalogs);
		const seq = ++r.previewSeq;
		if (!body.items.length) { applyPreview(r, { items: [], summary: null }); updateNutritionDom(); return; }
		try {
			const response = await reviewApi.preview(body);
			if (review() !== r || seq !== r.previewSeq) return; // stale
			applyPreview(r, response);
		} catch (error) {
			if (review() !== r || seq !== r.previewSeq) return;
			for (const c of r.cards) c.preview = { calculationStatus: 'INVALID', error: error.message || 'Không tính được dinh dưỡng.' };
			r.summary = null;
		}
		updateNutritionDom();
	}

	function rerender() {
		if (state.view && state.view.startsWith('recognition') && typeof render === 'function') render();
	}

	function card(key) { return review()?.cards.find(c => c.key === key) || null; }

	// ------------------------------------------------------------------ rendering
	function nutritionBlock(c) {
		const p = c.preview;
		if (!c.foodId) return '<p class="metric-note">Chọn món để xem dinh dưỡng.</p>';
		if (!p) return '<p class="metric-note" aria-busy="true">Đang tính dinh dưỡng…</p>';
		if (p.calculationStatus !== 'CALCULATED' || !p.nutrition) {
			return `<p class="notice notice-warn review-unavailable">${esc(unavailableText(p))}</p>`;
		}
		const n = p.nutrition;
		const cell = (label, value, unit) => `<div class="review-macro"><small>${label}</small><strong>${Number(value).toLocaleString('vi-VN')}${unit}</strong></div>`;
		const quality = p.dataQuality === 'VERIFIED' ? 'Đã xác minh' : 'Ước tính';
		return `<div class="review-macros">${cell('Năng lượng', n.caloriesKcal, ' kcal')}${cell('Đạm', n.proteinG, ' g')}${cell('Tinh bột', n.carbsG, ' g')}${cell('Béo', n.fatG, ' g')}</div>
			<p class="metric-note review-source"><span class="tag">${esc(quality)}</span> ${esc(p.nutritionSource || '')}</p>`;
	}

	function weightNote(c) {
		const p = c.preview;
		if (c.mode === 'grams') return '<span class="tag">Khối lượng do bạn nhập</span>';
		const grams = p?.grams != null ? `≈ ${Number(p.grams).toLocaleString('vi-VN')} g` : '';
		return `<span class="tag" title="Khối lượng khẩu phần là ước tính phổ biến, không phải số đo">Khối lượng ước tính theo khẩu phần ${esc(grams)}</span>`;
	}

	function foodOptions(selectedId) {
		const items = foodsState.items || [];
		const known = items.some(f => f.id === selectedId);
		const extra = selectedId && !known ? `<option value="${selectedId}" selected>Món #${selectedId}</option>` : '';
		return `<option value="">— Chọn món —</option>${extra}${items.map(f => `<option value="${f.id}" ${f.id === selectedId ? 'selected' : ''}>${esc(f.nameVi)}</option>`).join('')}`;
	}

	function variantOptions(c, catalog) {
		const list = filterVariants(catalog, c.variantFilter);
		const selected = findVariant(catalog, c.variantId);
		const missingSelected = selected && !list.includes(selected) ? [selected] : [];
		const opt = v => `<option value="${v.id}" ${v.id === c.variantId ? 'selected' : ''}>${esc(v.nameVi)}${v.other ? ' (tự nhập)' : v.nutritionStatus === 'AVAILABLE' ? '' : ' · chưa có dữ liệu DD'}</option>`;
		return `<option value="">— Chọn biến thể —</option>${[...missingSelected, ...list].map(opt).join('')}`;
	}

	function variantField(c) {
		if (!c.foodId) return '';
		const catalog = catalogs[c.foodId];
		if (catalogErrors[c.foodId]) return `<p class="notice notice-warn">${esc(catalogErrors[c.foodId])} <button type="button" class="text-button" data-action="review-retry-catalog" data-food-id="${c.foodId}">Thử lại</button></p>`;
		if (!catalog) return '<p class="metric-note" aria-busy="true">Đang tải biến thể…</p>';
		const variants = catalog.variants || [];
		if (!variants.length) return '<p class="metric-note">Món này chưa có danh mục biến thể; dinh dưỡng tính theo món gốc nếu có.</p>';
		const filter = variants.length > VARIANT_FILTER_THRESHOLD
			? `<input type="search" class="review-variant-filter" id="review-vfilter-${esc(c.key)}" data-review-variant-filter="${esc(c.key)}" value="${esc(c.variantFilter || '')}" placeholder="Tìm biến thể (ví dụ: thịt, trứng)…" aria-label="Tìm biến thể">` : '';
		const selected = findVariant(catalog, c.variantId);
		const hint = c.aiVariantHint ? `<small class="metric-note">Gợi ý AI (cần bạn xác nhận): ${esc(c.aiVariantHint)}</small>` : '';
		const custom = selected?.other ? `<div class="field"><label for="review-custom-${esc(c.key)}">Tên món của bạn (tùy chọn)</label>
			<input id="review-custom-${esc(c.key)}" type="text" maxlength="120" data-review-custom-name="${esc(c.key)}" value="${esc(c.customVariantName || '')}" placeholder="Ví dụ: Bánh mì bì">
			<small class="metric-note">Món tự nhập không có dữ liệu dinh dưỡng có nguồn; FoodAI sẽ không gán số liệu của món khác.</small></div>` : '';
		return `<div class="field"><label for="review-variant-${esc(c.key)}">Biến thể món</label>${filter}
			<select id="review-variant-${esc(c.key)}" data-review-variant="${esc(c.key)}">${variantOptions(c, catalog)}</select>${hint}</div>${custom}`;
	}

	function portionField(c) {
		if (!c.foodId) return '';
		const catalog = catalogs[c.foodId];
		const options = portionOptions(catalog, c.variantId);
		const name = `review-portion-${c.key}`;
		const radios = options.map(p => `<label class="review-chip"><input type="radio" name="${esc(name)}" value="${p.portionKey}" data-review-portion="${esc(c.key)}" ${c.mode === 'portion' && c.portionKey === p.portionKey ? 'checked' : ''}> ${esc(PORTION_NAMES[p.portionKey] || p.portionKey)} <small>~${Number(p.grams).toLocaleString('vi-VN')} g</small></label>`).join('');
		const gramsRadio = `<label class="review-chip"><input type="radio" name="${esc(name)}" value="GRAMS" data-review-portion="${esc(c.key)}" ${c.mode === 'grams' ? 'checked' : ''}> Tự nhập gram</label>`;
		const qty = c.mode === 'portion' && options.length ? `<div class="field review-inline"><label for="review-qty-${esc(c.key)}">Số khẩu phần</label>
			<input id="review-qty-${esc(c.key)}" type="number" inputmode="decimal" min="0.25" max="20" step="0.25" data-review-qty="${esc(c.key)}" value="${esc(c.quantity ?? 1)}"></div>` : '';
		const grams = c.mode === 'grams' ? `<div class="field review-inline"><label for="review-grams-${esc(c.key)}">Khối lượng đã ăn (gram, tối đa 5.000 g)</label>
			<input id="review-grams-${esc(c.key)}" type="number" inputmode="decimal" min="0.01" max="5000" step="0.01" data-review-grams="${esc(c.key)}" value="${esc(c.customGrams ?? '')}" placeholder="Ví dụ: 150" aria-invalid="${c.error ? 'true' : 'false'}"></div>` : '';
		return `<fieldset class="review-portions"><legend>Khẩu phần</legend><div class="review-chips">${radios}${gramsRadio}</div>${qty}${grams}<div data-review-weight="${esc(c.key)}">${weightNote(c)}</div></fieldset>`;
	}

	function cardView(c, index) {
		const r = review();
		const crop = cropStyle(state.selectedImage || r.imageUrl, c.bbox);
		const thumb = crop ? `<div class="review-thumb" style="${esc(crop)}" role="img" aria-label="Vùng phát hiện món ăn"></div>` : '';
		const ai = c.source === 'AI'
			? `<p class="metric-note">AI nhận diện: <strong>${esc(c.predictedFoodName || c.predictedLabel || 'Không xác định')}</strong>${c.confidence != null ? ` · độ tin cậy ${(c.confidence * 100).toFixed(1)}% (không phải độ chính xác)` : ''}</p>${c.confidence != null && c.confidence < 0.6 ? '<p class="notice notice-warn">Độ tin cậy thấp – hãy kiểm tra và sửa món nếu cần.</p>' : ''}`
			: '<p class="metric-note">Món thêm thủ công</p>';
		if (c.removed) {
			return `<article class="recog-item-card review-card is-removed"><p>Đã bỏ: ${esc(c.predictedFoodName || c.predictedLabel || 'món')}</p><button type="button" class="text-button" data-action="review-restore" data-card="${esc(c.key)}">Hoàn tác</button></article>`;
		}
		const error = c.error ? `<p class="notice notice-warn" role="alert">${esc(c.error)}</p>` : '';
		return `<article class="recog-item-card review-card ${c.source === 'AI' ? 'is-ai' : 'is-manual'}" data-review-card="${esc(c.key)}">
			<div class="recog-item-header"><div class="recog-item-title"><h3>Món ${index + 1}</h3>${c.source === 'AI' ? '<span class="tag tag-ai">AI nhận diện</span>' : '<span class="tag tag-manual">Thêm thủ công</span>'}</div>
			<button type="button" class="secondary-button" data-action="review-remove" data-card="${esc(c.key)}" aria-label="Bỏ món ${index + 1}">${icon('trash-2', 14)}<span>Bỏ món</span></button></div>
			<div class="review-body">${thumb}<div class="review-fields">${ai}
			<div class="field"><label for="review-food-${esc(c.key)}">Món ăn (sửa nếu AI nhận sai)</label>
			<select id="review-food-${esc(c.key)}" data-review-food="${esc(c.key)}" ${foodsState.items ? '' : 'aria-busy="true"'}>${foodOptions(c.foodId)}</select>
			${foodsState.error ? `<small class="notice notice-warn">${esc(foodsState.error)}</small>` : ''}</div>
			${variantField(c)}${portionField(c)}
			<div class="recog-item-nutr" data-review-nutrition="${esc(c.key)}">${nutritionBlock(c)}</div>${error}</div></div></article>`;
	}

	function view() {
		const r = review();
		if (!r) return '<section class="surface surface-pad"><p class="metric-note">Chưa có kết quả nhận diện.</p></section>';
		const active = activeCards(r);
		const noAi = r.sessionId && !r.cards.some(c => c.source === 'AI')
			? '<p class="notice notice-warn">AI không phát hiện món nào trong ảnh. Bạn có thể thêm món thủ công.</p>' : '';
		const multiNote = r.cards.filter(c => c.source === 'AI').length > 1
			? '<p class="metric-note">Mỗi món có thẻ riêng: chọn biến thể và khẩu phần độc lập. Bỏ các phát hiện sai/trùng.</p>' : '';
		const photoUrl = state.selectedImage || r.imageUrl;
		const summaryBar = `<div class="review-summary-panel">
			<p class="result-total" data-review-total aria-live="polite">${esc(totalsText(r.summary, active.length))}</p>
			<div class="review-summary-actions">
				<button type="button" class="secondary-button" data-action="review-add-manual">${icon('plus', 14)} Thêm món bỏ sót</button>
				${active.length ? button('Xem lại và lưu vào Nhật ký', 'recognition-save', 'primary', 'check') : ''}
			</div>
		</div>`;
		const sidebar = photoUrl
			? `<aside class="review-sidebar"><div class="result-photo review-photo-full"><img src="${esc(photoUrl)}" alt="Ảnh bữa ăn đã tải lên"></div>${summaryBar}</aside>`
			: '';
		return `<section class="surface surface-pad card-enter meal-review">
			${r.isMocked ? '<p class="notice notice-warn" role="alert">Đang hiển thị kết quả mô phỏng, không phải AI thật.</p>' : ''}
			<p class="notice">AI chỉ nhận diện <strong>món gốc</strong>. Bạn xác nhận biến thể và khẩu phần; dinh dưỡng được máy chủ tính từ danh mục có nguồn. Khối lượng khẩu phần là ước tính.</p>
			${noAi}${multiNote}
			<div class="${photoUrl ? 'result-layout review-layout-sticky' : ''}">${sidebar}<div class="result-items">
			${r.cards.map(cardView).join('')}
			<div class="recog-result-footer">${!photoUrl ? summaryBar : `<div class="hero-actions"><button type="button" class="secondary-button" data-action="review-add-manual">${icon('plus', 14)} Thêm món bỏ sót</button>${active.length ? button('Xem lại và lưu vào Nhật ký', 'recognition-save', 'primary', 'check') : ''}</div>`}</div>
			</div></div></section>`;
	}

	function updateNutritionDom() {
		const r = review();
		if (!r || typeof document === 'undefined') return;
		for (const c of r.cards) {
			const el = document.querySelector(`[data-review-nutrition="${CSS.escape(c.key)}"]`);
			if (el) el.innerHTML = nutritionBlock(c);
			const w = document.querySelector(`[data-review-weight="${CSS.escape(c.key)}"]`);
			if (w) w.innerHTML = weightNote(c);
		}
		const totals = document.querySelectorAll('[data-review-total]');
		totals.forEach(total => { total.textContent = totalsText(r.summary, activeCards(r).length); });
	}

	function saveDialogRows() {
		const r = review();
		return activeCards(r).map(c => {
			const p = c.preview;
			const name = p?.displayName || (foodsState.items || []).find(f => f.id === c.foodId)?.nameVi || 'Món chưa chọn';
			const kcal = p?.nutrition ? `${Number(p.nutrition.caloriesKcal).toLocaleString('vi-VN')} kcal · ${Number(p.grams).toLocaleString('vi-VN')} g` : 'Chưa có dữ liệu dinh dưỡng';
			return `<div class="save-item-card"><div class="save-item-meta"><strong>${esc(name)}</strong><small class="metric-note">${esc(kcal)}</small></div></div>`;
		}).join('') + `<p class="metric-note">${esc(totalsText(r.summary, activeCards(r).length))}</p>`;
	}

	// ------------------------------------------------------------------ events
	function onFoodChange(key, value) {
		const c = card(key); if (!c) return;
		changeFood(c, value);
		if (c.foodId) loadCatalog(c.foodId);
		render(); schedulePreview();
	}
	function onVariantChange(key, value) {
		const c = card(key); if (!c) return;
		changeVariant(c, value, catalogs[c.foodId]);
		render(); schedulePreview(0);
	}
	function onPortionChange(key, value) {
		const c = card(key); if (!c) return;
		if (value === 'GRAMS') { c.mode = 'grams'; }
		else { c.mode = 'portion'; c.portionKey = value; }
		c.preview = null; render(); schedulePreview(0);
	}
	function onGramsInput(key, value) { const c = card(key); if (c) { c.customGrams = value; schedulePreview(); } }
	function onQtyInput(key, value) { const c = card(key); if (c) { c.quantity = value; schedulePreview(); } }
	function onCustomNameInput(key, value) { const c = card(key); if (c) { c.customVariantName = value; schedulePreview(); } }
	function onVariantFilter(key, value) {
		const c = card(key); if (!c) return;
		c.variantFilter = value;
		const select = document.querySelector(`[data-review-variant="${CSS.escape(key)}"]`);
		if (select) select.innerHTML = variantOptions(c, catalogs[c.foodId]);
	}
	function removeCard(key) {
		const r = review(); const c = card(key); if (!c) return;
		if (c.source === 'AI') c.removed = true; else r.cards = r.cards.filter(x => x !== c);
		render(); schedulePreview(0);
	}
	function restoreCard(key) { const c = card(key); if (c) { c.removed = false; render(); schedulePreview(0); } }
	function addManualCard() {
		if (!review()) startManual(); else review().cards.push(createManualCard());
		loadFoods(); render();
	}
	function retryCatalog(foodId) { const id = toNumber(foodId); delete catalogErrors[id]; loadCatalog(id); }

	/** Validates every card and focuses the first invalid one. Returns true when the meal can be saved. */
	function validateAll() {
		const r = review();
		let ok = true;
		for (const c of r.cards) {
			c.error = validateCard(c, catalogs[c.foodId]);
			if (c.error) ok = false;
		}
		if (!activeCards(r).length) throw new Error('Bữa ăn chưa có món nào.');
		return ok;
	}

	async function findSavedMeal(payload, recognitionIds) {
		if (!recognitionIds.length) return null;
		const date = new Date(payload.eatenAt);
		const from = new Date(date.getTime() - 86400000).toISOString().slice(0, 10);
		const to = new Date(date.getTime() + 86400000).toISOString().slice(0, 10);
		const history = await diaryApi.getHistory(from, to);
		const existing = (history?.meals || []).find(m => (m.items || []).some(i => recognitionIds.includes(i.recognitionItemId)));
		if (!existing) return null;
		const stored = existing.items.map(i => i.recognitionItemId).filter(Boolean);
		if (stored.length !== recognitionIds.length || !recognitionIds.every(id => stored.includes(id)) || existing.items.length !== payload.items.length) {
			throw new Error('Một số món đã được lưu trước đó với thông tin khác. Hãy kiểm tra nhật ký.');
		}
		return existing;
	}

	async function save(mealType, eatenAt) {
		const r = review();
		if (!r) throw new Error('Chưa có bữa ăn để lưu.');
		if (r.saving) return null;
		if (!validateAll()) { render(); throw new Error('Hãy hoàn tất các thẻ món được đánh dấu trước khi lưu.'); }
		r.saving = true;
		try {
			for (const c of r.cards.filter(x => x.source === 'AI' && x.recognitionItemId)) {
				if (c.removed && c.reviewedStatus === 'PREDICTED') {
					await confirmRecognitionItem(r.sessionId, c.recognitionItemId, { status: 'REJECTED' });
					c.reviewedStatus = 'REJECTED';
				} else if (!c.removed && c.reviewedStatus === 'PREDICTED') {
					await confirmRecognitionItem(r.sessionId, c.recognitionItemId,
						Object.assign({ status: 'CONFIRMED', foodId: c.foodId }, selectionFields(c, catalogs[c.foodId])));
					c.reviewedStatus = 'CONFIRMED';
				}
			}
			const payload = { mealType, eatenAt, items: diaryItems(r, catalogs) };
			const recognitionIds = payload.items.map(i => i.recognitionItemId).filter(Boolean);
			const existing = await findSavedMeal(payload, recognitionIds);
			if (existing) return existing;
			try { return await diaryApi.saveMeal(payload); }
			catch (error) {
				if (error.status && error.status !== 409 && error.status < 500) throw error;
				const saved = await findSavedMeal(payload, recognitionIds);
				if (saved) return saved;
				if (!recognitionIds.length) {
					// Manual-only meals have no server-side idempotency key: never auto-retry an unknown outcome.
					const unknown = new Error('Không xác định được bữa ăn đã lưu hay chưa. Hãy mở Nhật ký kiểm tra trước khi lưu lại để tránh trùng.');
					unknown.status = error.status;
					throw unknown;
				}
				throw error; // unknown outcome: never reported as success, never blindly re-posted
			}
		} finally {
			r.saving = false;
		}
	}

	root.FoodAIMealReview = Object.assign({}, pure, {
		ensureFromSession, startManual, view, saveDialogRows, save, schedulePreview, updateNutritionDom,
		onFoodChange, onVariantChange, onPortionChange, onGramsInput, onQtyInput, onCustomNameInput, onVariantFilter,
		removeCard, restoreCard, addManualCard, retryCatalog,
		reset() { state.mealReview = null; clearTimeout(previewTimer); }
	});
})(typeof window !== 'undefined' ? window : globalThis);
