// REC-02 uses only the backend catalog; form and results are memory-only.
const recommendationState = { input: {}, loading: false, result: null, error: '', controller: null, token: null };
const recommendationMessages = {
 RECOMMENDED: 'Đã tìm thấy thực đơn tham khảo.',
 UNVERIFIED_COST: 'Chưa xác minh chi phí. Chưa xác nhận thực đơn đáp ứng ngân sách.',
 NO_ELIGIBLE_RECIPES: 'Chưa có công thức đáp ứng điều kiện đã khai báo. Giữ các điều kiện dị ứng và thử lại sau.',
 INSUFFICIENT_COST_DATA: 'Chưa đủ dữ liệu giá để đề xuất theo ngân sách. Bạn có thể chọn xem thực đơn chưa xác minh giá.',
 INSUFFICIENT_DISTINCT_RECIPES: 'Chưa đủ món khác nhau cho số bữa và số món đã chọn.',
 NO_FEASIBLE_MENU: 'Chưa tìm thấy thực đơn phù hợp ngân sách. Hãy điều chỉnh yêu cầu.',
 SEARCH_LIMIT_REACHED: 'Đã đạt giới hạn tìm kiếm. Hãy thử giảm số bữa hoặc số món.'
};
const recommendationNoticeMessages = {
 REFERENCE_PRICES_NOT_STORE_QUOTES: 'Giá nguyên liệu chỉ để tham khảo, không phải báo giá cửa hàng.',
 INGREDIENT_NUTRITION_ESTIMATE_NO_COOKING_RETENTION: 'Dinh dưỡng ước tính từ nguyên liệu, chưa tính hao hụt khi nấu.',
 NO_ALLERGEN_SAFETY_GUARANTEE: 'Loại trừ nguyên liệu không bảo đảm an toàn dị ứng.',
 REGION_REQUIRED_FOR_PRICE: 'Cần mã khu vực phù hợp để đối chiếu dữ liệu giá.',
 BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM: 'Tìm kiếm có giới hạn; thực đơn này chưa chắc là phương án tốt nhất trong toàn bộ catalog.'
};
function isRecommendationView(view) {
 return view === 'recommendations' || view === 'recommend-detail';
}
function recommendationRequest(input) {
 const num = (key, min, max) => {
  const n = Number(input[key]);
  if (!String(input[key] ?? '').trim() || !Number.isFinite(n) || n < min || n > max || (key !== 'budgetVnd' && !Number.isInteger(n))) throw new Error('Kiểm tra ngân sách (1–100.000.000), số người (1–20), số bữa (1–7), số món (1–3).');
  return n;
 };
 const budgetVnd = num('budgetVnd', 1, 100000000);
 if (!/^\d+(?:\.\d{1,2})?$/.test(String(input.budgetVnd))) throw new Error('Ngân sách có tối đa 2 chữ số thập phân.');
 const split = v => [...new Set(String(v || '').split(/[,\n]/).map(x => x.trim()).filter(Boolean))];
 const ids = split(input.excludedFoodIds), keys = split(input.excludedIngredientKeys);
 if (ids.some(x => !/^\d+$/.test(x) || Number(x) < 1)) throw new Error('ID món phải là số nguyên dương.');
 if (ids.some(x => !Number.isSafeInteger(Number(x)))) throw new Error('Giao diện chỉ hỗ trợ ID món tối đa 9007199254740991 để tránh làm tròn sai ID.');
 const foodIds = [...new Set(ids.map(Number))];
 if (foodIds.length > 100 || keys.length > 100 || keys.some(x => x.length > 100)) throw new Error('Tối đa 100 ID món và 100 mã nguyên liệu, mỗi mã tối đa 100 ký tự.');
 const region = String(input.region || '').trim();
 if (region.length > 100) throw new Error('Khu vực tối đa 100 ký tự.');
 if (input.pricingMode != null && !['','LEGACY_SCALAR','PRICE_AWARE_V1','CHAIN_REFERENCE_V1'].includes(input.pricingMode)) throw new Error('Chế độ giá không hợp lệ.');
 const chainMode = input.pricingMode === 'CHAIN_REFERENCE_V1';
 if (chainMode && (region !== 'DN_PILOT' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/.test(input.chainId || '') || !['RETAIL','ONLINE'].includes(input.priceChannel))) throw new Error('Chọn chuỗi, kênh giá và khu vực DN_PILOT.');
 return { budgetVnd, people: num('people',1,20), mealCount: num('mealCount',1,7), dishesPerMeal: num('dishesPerMeal',1,3), region: region || null, excludedFoodIds: foodIds, excludedIngredientKeys: keys, allowUnverifiedCost: input.allowUnverifiedCost === true,
 ...(chainMode ? {pricingMode:'CHAIN_REFERENCE_V1',chainId:input.chainId,priceChannel:input.priceChannel} : input.pricingMode === 'PRICE_AWARE_V1' ? {pricingMode:'PRICE_AWARE_V1'} : {}) };
}
const recommendationPriceBases = ['PURCHASE_MASS_ESTIMATE','EDIBLE_MASS_REFERENCE','LEGACY_UNSPECIFIED','MIXED','UNKNOWN'];
function validRecommendationCost(c) {
 const amount = v => typeof v === 'number' && Number.isFinite(v) && v >= 0;
 if (!c || !['COMPLETE','PARTIAL','UNKNOWN','EMPTY'].includes(c.status) || !recommendationPriceBases.includes(c.basis) || !Number.isInteger(c.missingIngredientCount) || c.missingIngredientCount < 0) return false;
 const pair = (a,b) => amount(a) && amount(b) && a <= b;
 if (c.status === 'UNKNOWN') return ['lower','upper','knownLower','knownUpper','perPersonLower','perPersonUpper'].every(k => c[k] === null);
 if (!pair(c.knownLower,c.knownUpper)) return false;
 if (c.status === 'PARTIAL') return c.lower === null && c.upper === null && c.perPersonLower === null && c.perPersonUpper === null && c.missingIngredientCount > 0;
 if (!pair(c.lower,c.upper) || !pair(c.perPersonLower,c.perPersonUpper) || c.missingIngredientCount !== 0 || c.knownLower !== c.lower || c.knownUpper !== c.upper) return false;
 return c.status !== 'EMPTY' || c.lower === 0 && c.upper === 0;
}
function validRecommendationPricing(r) {
 const amount = v => typeof v === 'number' && Number.isFinite(v) && v >= 0;
 const instant = v => typeof v === 'string' && /(?:Z|[+-]\d{2}:\d{2})$/.test(v) && Number.isFinite(Date.parse(v));
 const source = s => s && typeof s === 'object' && !Array.isArray(s) && s.permissionVerified === true && ['source','externalId','sourceUrl','license'].every(k=>typeof s[k] === 'string' && s[k].trim());
 const p = r.pricing;
 if (!(r.pricingVersion === 'REC04_V1' || r.pricingVersion === 'FC01_CHAIN_V1' && window.FoodAIChainPricing?.generation(r)) || !recommendationPriceBases.includes(r.costBasis) || !p || p.currency !== 'VND' || p.quality !== 'ESTIMATED' || !instant(p.evaluatedAt) || !validRecommendationCost(p.menuCost) || p.menuCost.basis !== r.costBasis || !Array.isArray(p.shoppingScopes)) return false;
 const a=p.budgetAssessment;
 if (!a || !['WITHIN_REFERENCE_BUDGET','OVER_REFERENCE_BUDGET','UNCERTAIN_RANGE','UNVERIFIED_COST','NOT_ASSESSED'].includes(a.status) || !amount(a.budgetVnd) || a.budgetVnd !== r.budgetVnd || a.guaranteed !== false) return false;
 const menu=p.menuCost;
 if (r.meals.length) {
  const expected=menu.status !== 'COMPLETE' ? 'UNVERIFIED_COST' : menu.upper <= r.budgetVnd ? 'WITHIN_REFERENCE_BUDGET' : menu.lower > r.budgetVnd ? 'OVER_REFERENCE_BUDGET' : 'UNCERTAIN_RANGE';
  if (a.status !== expected || a.status === 'OVER_REFERENCE_BUDGET' || (r.status === 'RECOMMENDED') !== (a.status === 'WITHIN_REFERENCE_BUDGET')) return false;
 } else if (a.status !== 'NOT_ASSESSED' || p.shoppingScopes.length !== 0 || menu.status !== 'UNKNOWN') return false;
 const lines=new Map(), mealNumbers=new Set();
 for (const m of r.meals) {
  if (mealNumbers.has(m.mealNumber) || !validRecommendationCost(m.pricing)) return false;
  mealNumbers.add(m.mealNumber);
  for (const d of m.dishes) {
   if (typeof d.recipeKey !== 'string' || !validRecommendationCost(d.pricing)) return false;
   for (let n=0;n<d.ingredients.length;n++) {
    const i=d.ingredients[n], q=i.pricing;
    if (!q || !recommendationPriceBases.includes(q.basis) || q.basis === 'MIXED' || q.quality !== 'ESTIMATED' || !validRecommendationCost(q.cost) || q.cost.basis !== q.basis || !Array.isArray(q.reasonCodes) || !q.reasonCodes.every(x=>typeof x==='string') || !['ELIGIBLE','MISSING','STALE','EXPIRED','FUTURE','REGION_MISMATCH','UNKNOWN_BASIS','UNIT_MISMATCH','SOURCE_UNAPPROVED','CONDITIONAL_PRICE'].includes(q.eligibility)) return false;
    const u=q.unitPrice;
    if (q.eligibility === 'ELIGIBLE') {
     if (!u || !['POINT','RANGE'].includes(u.kind) || !amount(u.lower) || !amount(u.upper) || u.lower > u.upper || (u.kind==='POINT') !== (u.lower===u.upper) || !amount(u.basisQuantity) || u.basisQuantity<=0 || !['G','KG','ML','L','PIECE'].includes(u.unit) || u.currency!=='VND' || u.region!==r.region || !instant(u.observedAt) || (u.validUntil!==null && !instant(u.validUntil)) || u.referenceOnly!==true || !Array.isArray(u.sources) || !u.sources.length || !u.sources.every(source) || q.cost.status!=='COMPLETE') return false;
    } else if (u !== null || q.cost.status !== 'UNKNOWN') return false;
    lines.set(JSON.stringify([m.mealNumber,d.recipeKey,n]),i);
   }
  }
 }
 if (!r.meals.length) return true;
 if (p.shoppingScopes.length!==r.meals.length+1) return false;
 const scopes=new Set();
 for (const s of p.shoppingScopes) {
  if (!['ALL_MENU','MEAL'].includes(s.scope) || !validRecommendationCost(s.cost) || !Array.isArray(s.rows) || (s.scope==='ALL_MENU' ? s.mealNumber!==null : !mealNumbers.has(s.mealNumber))) return false;
  const scopeKey=JSON.stringify([s.scope,s.mealNumber]);if(scopes.has(scopeKey))return false;scopes.add(scopeKey);
  const seen=new Set();
  for(const row of s.rows){
   if(typeof row.ingredientKey!=='string' || !['RAW','COOKED','UNKNOWN'].includes(row.state) || !['G','KG','ML','L','PIECE'].includes(row.unit) || !amount(row.quantity) || row.quantity<=0 || !recommendationPriceBases.includes(row.basis) || !validRecommendationCost(row.cost) || !Array.isArray(row.sourceRefs) || !row.sourceRefs.every(source) || !Array.isArray(row.contributingLines) || !row.contributingLines.length)return false;
   for(const ref of row.contributingLines){
    const key=JSON.stringify([ref.mealNumber,ref.recipeKey,ref.lineIndex]),i=lines.get(key);
    if(!i || i.key!==row.ingredientKey || i.state!==row.state || i.pricing.basis!==row.basis || seen.has(key) || (s.scope==='MEAL' && ref.mealNumber!==s.mealNumber))return false;
    seen.add(key);
   }
  }
  const expected=[...lines.keys()].filter(k=>s.scope==='ALL_MENU'||JSON.parse(k)[0]===s.mealNumber);
  if(seen.size!==expected.length || expected.some(k=>!seen.has(k)))return false;
 }
 return scopes.has(JSON.stringify(['ALL_MENU',null]));
}
function recommendationPriceRange(c, label='Chi phí tham khảo') {
 if (!c) return '';
 const money=n=>esc(n.toLocaleString('vi-VN'));
 const known=c.status==='COMPLETE'||c.status==='EMPTY';
 const body=known?`${money(c.lower)} – ${money(c.upper)} đ`:c.status==='PARTIAL'?`Phần đã biết: ${money(c.knownLower)} – ${money(c.knownUpper)} đ; chưa phải tổng`:'Chưa có dữ liệu giá phù hợp';
 return `<div class="rec-pricing" data-price-status="${esc(c.status)}"><strong>${esc(label)}:</strong> ${body}<p>${esc(c.status)} · ESTIMATED · ${esc(c.basis)}${known?` · Mỗi người: ${money(c.perPersonLower)} – ${money(c.perPersonUpper)} đ`:''}</p></div>`;
}
function recommendationPricingSummary(p) {
 if (!p) return '';
 const labels={WITHIN_REFERENCE_BUDGET:'Trong ngân sách tham khảo',OVER_REFERENCE_BUDGET:'Ngoài ngân sách tham khảo',UNCERTAIN_RANGE:'Khoảng giá giao với ngân sách: chưa chắc chắn',UNVERIFIED_COST:'Chưa đủ dữ liệu để xác nhận ngân sách',NOT_ASSESSED:'Chưa đánh giá ngân sách'};
 return `${recommendationPriceRange(p.menuCost,'Tổng thực đơn')}<p class="notice">${esc(labels[p.budgetAssessment.status])}. Ước tính theo khối lượng mua hoặc basis đã ghi; chưa tính hao hụt sơ chế, mua nguyên gói và phí giao hàng. Không phải giá thanh toán hay bảo đảm mua đủ nguyên liệu.</p>`;
}
function recommendationUnitPrice(p) {
 const u=p?.unitPrice;
 if (!u) return '';
 return `<div class="rec-price-source"><p>Giá cơ sở tham khảo: ${esc(u.lower.toLocaleString('vi-VN'))} – ${esc(u.upper.toLocaleString('vi-VN'))} đ / ${esc(u.basisQuantity)} ${esc(u.unit)} · ${esc(p.basis)} · ESTIMATED</p><p>Khu vực: ${esc(u.region)} · Ghi nhận: ${esc(u.observedAt)} · Hết hạn: ${esc(u.validUntil || 'Không công bố')}</p>${u.sources.map(s=>`<p>${recommendationSource(s)}</p>`).join('')}</div>`;
}
function recommendationSource(s) {
 if (!s) return 'Chưa có nguồn được xác minh';
 let link = '';
 try { const u = new URL(s.sourceUrl); if (u.protocol === 'https:' && !u.username && !u.password) link = `<a href="${esc(u.href)}" target="_blank" rel="noopener noreferrer">Xem nguồn</a>`; } catch (_) { /* URNs stay plain text. */ }
 return `${esc(s.source || 'Chưa rõ nguồn')} · ${esc(s.externalId || 'Chưa có mã nguồn')} · ${esc(s.license || 'Chưa rõ quyền sử dụng')} · ${s.permissionVerified === true ? 'Quyền sử dụng đã xác minh' : 'Quyền sử dụng chưa xác minh'} ${link}${s.updatedAt ? ` · Cập nhật: ${esc(s.updatedAt)}` : ''}${s.retrievedAt ? ` · Truy xuất: ${esc(s.retrievedAt)}` : ''}`;
}
function recommendationMetrics(metrics, priceAware = false) {
 return `<ul class="rec-metrics">${[['kcal','Năng lượng','kcal'],['proteinG','Protein','g'],['fatG','Chất béo','g'],['carbsG','Carbs','g'],['costVnd','Chi phí tham khảo','đ']].filter(([key])=>!priceAware || key!=='costVnd').map(([key,label,unit]) => {
  const m = metrics?.[key], known = m?.status === 'COMPLETE' && typeof m.total === 'number' && Number.isFinite(m.total) && m.total >= 0;
  const partial = key !== 'costVnd' && m?.status === 'PARTIAL' && m.total == null && typeof m.knownSubtotal === 'number' && Number.isFinite(m.knownSubtotal) && m.knownSubtotal >= 0;
  return `<li><strong>${label}:</strong> ${known ? `${esc(m.total.toLocaleString('vi-VN'))} ${unit}` : partial ? `${esc(m.knownSubtotal.toLocaleString('vi-VN'))} ${unit} · Phần đã biết — chưa phải tổng` : key === 'costVnd' ? 'Chưa có dữ liệu giá' : 'Chưa có dữ liệu dinh dưỡng'}${m?.status === 'PARTIAL' ? ' (chưa đầy đủ)' : ''}</li>`;
 }).join('')}</ul>`;
}
function recommendationShoppingSummary(snapshot, controls = false) {
 if (!snapshot?.rows?.length) return '<p class="notice" data-shopping-unavailable>Chưa tổng hợp được danh sách mua sắm từ kết quả hiện tại.</p>';
 const s = snapshot, all = s.scope === 'all', info = s.menuInfo;
 const scopeLabel = all ? `Toàn bộ menu · ${s.scopedMealCount} bữa` : `Bữa đã chọn · vị trí ${s.selectedIndex + 1}`;
 return `<section class="rec-shopping" aria-label="Danh sách mua sắm" data-shopping-scope="${esc(s.scope)}">
 <h2>Danh sách nguyên liệu cần mua</h2><p><strong>${esc(scopeLabel)}</strong> · ${info?.people == null ? 'Chưa có số người trong response' : `${esc(info.people)} người theo kết quả`}</p>
 <p>Khu vực giá: ${esc(info?.region || 'Chưa có mã khu vực trong kết quả')}. Lượng dùng theo công thức đã trả về, không phải số gói cần mua; không tính lại theo ô nhập đang sửa.</p>
 ${controls ? `<div class="rec-meal-actions" role="group" aria-label="Phạm vi danh sách mua sắm">${[['all','Toàn bộ menu'],['meal','Bữa đã chọn']].map(([value,label]) => `<button type="button" class="secondary-button" data-action="shopping-scope" data-shopping-scope="${value}" data-shopping-revision="${s.revision}" aria-pressed="${s.scope === value}" ${value === 'meal' && s.selectedIndex == null ? 'disabled' : ''}>${label}</button>`).join('')}<button type="button" class="primary-button" data-action="shopping-find-stores" data-shopping-revision="${s.revision}">Tìm cửa hàng cho danh sách này</button></div>` : ''}
 <p class="notice">Chưa xác minh cửa hàng bán các nguyên liệu này, tồn kho hoặc giá mua. Giá tham khảo không phải giá thanh toán tại cửa hàng.</p>
 ${s.notices.map(n => `<p>${esc(recommendationNoticeMessages[n] || n)}</p>`).join('')}
 ${all ? `<h3>Tổng tham khảo cho toàn bộ menu</h3>${recommendationMetrics(info?.metrics,!!info?.pricing)}${info?.pricing ? recommendationPricingSummary(info.pricing) : info?.status === 'RECOMMENDED' && info.budgetStatus === 'WITHIN_ESTIMATED_BUDGET' && info.metrics?.costVnd?.status === 'COMPLETE' ? '<p>Trong ngân sách ước tính theo backend; không phải giá thanh toán.</p>' : '<p>Chưa xác nhận menu đáp ứng ngân sách.</p>'}` : '<p>Giá và dinh dưỡng từng món xem trong chi tiết; không chia tổng menu cho bữa đã chọn.</p>'}
 ${s.serverPricing ? `${recommendationPriceRange(s.serverPricing.cost,'Chi phí danh sách theo phạm vi đã chọn')}<ul class="rec-shopping-prices">${s.serverPricing.rows.map(row => `<li>${esc(s.rows.find(i => i.key === row.ingredientKey)?.name || row.ingredientKey)}: ${esc(row.quantity)} ${esc(row.unit)}${recommendationPriceRange(row.cost)}${row.sourceRefs.map(src=>`<p>${recommendationSource(src)}</p>`).join('')}</li>`).join('')}</ul>` : ''}
 <ul class="rec-shopping-rows">${s.rows.map(row => `<li><strong>${esc(row.name)}: ${esc(row.quantity)} ${esc(row.unit)}</strong> · ${esc(row.state)}
 ${row.conflict ? '<p class="notice">Cùng mã nguyên liệu nhưng tên hoặc nguồn khác nhau: giữ dòng riêng, chưa gộp.</p>' : ''}
 <details><summary>Xem định lượng và nguồn theo món</summary><ul>${row.contributors.map(c => `<li>Bữa ${esc(c.mealNumber)} (vị trí ${c.mealIndex + 1}) · ${esc(c.dishTitle)}: ${esc(c.quantity)} ${esc(c.unit)}
 <p>Nguồn công thức: ${recommendationSource(c.recipeSource)}</p><p>Nguồn nguyên liệu: ${recommendationSource(c.ingredientSource)}</p><p>Dinh dưỡng: ${recommendationSource(c.nutritionSource)}</p><p>Giá: ${recommendationSource(c.priceSource)}</p></li>`).join('')}</ul></details></li>`).join('')}</ul></section>`;
}
function shoppingActionAllowed(revision) {
 if (!isRecommendationView(state.view)) return false;
 const token = getToken();
 if (!state.authenticated || !token || recommendationState.token !== token) {
  resetRecommendations(); window.FoodAILocation?.clear(); return false;
 }
 const snapshot = window.FoodAIMealShopping?.getShoppingSnapshot?.();
 return !recommendationState.loading && validRecommendationResponse(recommendationState.result) &&
  snapshot?.revision === revision && snapshot.rows.length > 0;
}
function setRecommendationShoppingScope(revision, scope) {
 return shoppingActionAllowed(revision) && window.FoodAIMealShopping.setShoppingScope(revision, scope);
}
function openShoppingFoodStores(revision) {
 if (!shoppingActionAllowed(revision)) return false;
 if (!window.FoodAINearby.setFilters({mode:'grocery',category:'all',chainId:window.FoodAIMealShopping.getShoppingSnapshot().menuInfo?.pricing?.chain?.id ?? null})) return false;
 state.nearbyMode = 'grocery'; navigate('nearby'); return true;
}
function recommendationDishEatOutHtml(dish, region) {
 const eo = window.FoodAIEatOut;
 if (!eo) return '';
 if (!eo.getCachedCatalog() && typeof eo.loadEatOutPrices === 'function') {
  eo.loadEatOutPrices().then(() => { if (isRecommendationView(state.view)) render(); }).catch(() => {});
 }
 const cat = eo.getCachedCatalog();
 const title = String(dish?.title || '').trim();
 const entry = (dish?.foodId ? eo.getEatOutPrice(dish.foodId, cat) : null) || (cat?.items || []).find(i => i.nameVi.toLowerCase() === title.toLowerCase()) || null;
 const verifLabel = typeof formatTechnicalLabel === 'function' ? formatTechnicalLabel(entry?.verificationStatus, 'Ước tính') : 'Ước tính';
 const priceText = entry ? `${eo.formatEatOutPriceRange(entry)} · ${verifLabel} (Giá thực tế tại quán có thể thay đổi)` : 'Chưa có giá ăn ngoài tham khảo';
 const url = eo.buildGoogleMapsDishSearchUrl({ dishName: title, region: region || '' });
 return `<div class="rec-dish-eat-out"><p>Ăn ngoài tham khảo: ${esc(priceText)}</p><a class="secondary-button" href="${esc(url)}" target="_blank" rel="noopener noreferrer">Eat Out · Tìm trên Google Maps ↗</a></div>`;
}

function recommendationResults(r) {
 if (!r) return '';
 return `<section class="rec-results" aria-label="Kết quả thực đơn"><p class="notice" id="rec-result-status" tabindex="-1">${esc(recommendationMessages[r.status])}</p>
 ${recommendationReasons(r.matchReasons)}
 ${r.status === 'RECOMMENDED' && r.budgetStatus === 'WITHIN_ESTIMATED_BUDGET' ? '<p>Trong ngân sách ước tính theo backend; không phải giá thanh toán.</p>' : ''}
 <p>Trạng thái dữ liệu: ${esc(({COMPLETE:'Đầy đủ',PARTIAL:'Chưa đầy đủ',UNKNOWN:'Chưa có dữ liệu'})[r.dataStatus] || 'Chưa có dữ liệu')}. Đây là độ đầy đủ dữ liệu, không phải xác minh dinh dưỡng món ăn. Giá tham khảo theo lượng nguyên liệu dùng, chưa gồm mua tròn gói hay giao hàng. Dinh dưỡng ước tính từ nguyên liệu, không phải phép đo món đã nấu. Dữ liệu tham chiếu có thể khác sản phẩm thực tế; xem nguồn từng nguyên liệu.</p>
 ${r.searchTruncated && !(r.notices || []).includes('BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM') ? `<p class="notice">${esc(recommendationNoticeMessages.BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM)}</p>` : ''}
 ${(r.notices || []).map(n => `<p class="notice">${esc(recommendationNoticeMessages[n] || n)}</p>`).join('')}
 ${r.meals.length ? `<section class="surface surface-pad"><h2>Tổng cho tất cả người và bữa</h2>${recommendationMetrics(r.estimates,!!r.pricing)}</section>` : ''}
 ${r.meals.length ? recommendationShoppingSummary(window.FoodAIMealShopping?.getShoppingSnapshot?.(), true) : ''}
 ${recommendationPricingSummary(r.pricing)}
 ${r.meals.map((meal, index) => `<section><h2>Bữa ${esc(meal.mealNumber)}</h2>${recommendationPriceRange(meal.pricing,'Chi phí bữa ăn')}${recommendationMealAction(index)}<div class="rec-grid">${meal.dishes.map(d => `<article class="surface surface-pad rec-dish"><h3>${esc(d.title)}</h3>${recommendationReasons(d.matchReasons)}<p>${esc(d.servings)} khẩu phần</p>${recommendationMetrics(d.estimates?.metrics,!!d.pricing)}${recommendationPriceRange(d.pricing,'Chi phí món ăn')}
 <details><summary>Nguyên liệu và cách nấu</summary><ul>${d.ingredients.map(i => `<li>${esc(i.name)}: ${esc(i.quantity)} ${esc(i.unit)} · ${esc(i.state)}${recommendationPriceRange(i.pricing?.cost,'Chi phí nguyên liệu')}${i.pricing ? `<p>Giá: ${esc(i.pricing.eligibility)} · ${esc(i.pricing.basis)}</p>${recommendationUnitPrice(i.pricing)}` : ''}<details><summary>Nguồn nguyên liệu: ${esc(i.key)}</summary><p>${recommendationSource(i.ingredientSource)}</p><p>Dinh dưỡng: ${recommendationSource(i.nutritionSource)}</p><p>Giá: ${recommendationSource(i.priceSource)}</p></details></li>`).join('')}</ul><ol>${d.steps.map(x => `<li>${esc(x)}</li>`).join('')}</ol></details>
 <details><summary>Nguồn công thức và xác minh</summary><p>${recommendationSource(d.recipeSource)}</p><p>Xác minh quyền sử dụng không đồng nghĩa đã thử bếp hay xác minh dinh dưỡng. Nhãn “draft; not kitchen-tested” chỉ bản thảo chưa thử bếp.</p></details>${recommendationDishEatOutHtml(d, recommendationState.input?.region || '')}</article>`).join('')}</div></section>`).join('')}</section>`;
}
function resetRecommendations() {
 const changedSession = recommendationState.token !== getToken();
 window.FoodAIMealShopping?.clear();
 window.FoodAIChainPricing?.clear();
 recommendationState.controller?.abort();
 Object.assign(recommendationState, {input:{},result:null,error:'',loading:false,controller:null,token:getToken()});
 if (changedSession && state.view === 'nearby') window.FoodAILocation?.clear();
}
function recommendationMealAction(index) {
 const snapshot = window.FoodAIMealShopping?.getSnapshot();
 if (!snapshot || !recommendationState.result || recommendationState.loading) return '';
 const selected = snapshot.selectedIndex === index;
 return `<div class="rec-meal-actions"><button class="secondary-button" data-action="meal-select" data-meal-index="${index}" data-meal-revision="${snapshot.revision}" aria-pressed="${selected}">${selected ? 'Đã chọn bữa này' : 'Chọn bữa · Xem nguyên liệu'}</button>${selected ? `<button class="primary-button" data-action="meal-find-stores" data-meal-index="${index}" data-meal-revision="${snapshot.revision}">Tìm cửa hàng thực phẩm gần đây</button>` : ''}</div>`;
}
function selectRecommendationMeal(revision, index) {
 if (!state.authenticated || recommendationState.token !== getToken()) {
  resetRecommendations(); window.FoodAILocation?.clear(); return false;
 }
 if (recommendationState.loading ||
     !validRecommendationResponse(recommendationState.result)) return false;
 return window.FoodAIMealShopping?.select(revision, index) === true;
}
function openMealFoodStores(revision, index) {
 if (!selectRecommendationMeal(revision, index)) return false;
 state.nearbyMode = 'grocery';
 window.FoodAINearby.setFilters({mode: 'grocery',chainId:window.FoodAIMealShopping.getShoppingSnapshot().menuInfo?.pricing?.chain?.id ?? null});
 navigate('nearby');
 return true;
}
function openRecommendationEatOut() {
 if (!isRecommendationView(state.view)) return false;
 const token = getToken();
 if (!state.authenticated || !token || recommendationState.token !== token) {
  resetRecommendations(); window.FoodAILocation?.clear(); return false;
 }
 // Choosing a mode never grants consent or searches. The existing router aborts pending REC work.
 if (typeof window !== 'undefined' && window.FoodAIEatOutWorkspace) {
  navigate('eat-out');
  return true;
 }
 if (!window.FoodAINearby.setFilters({mode: 'restaurant', category: 'all'})) return false;
 state.nearbyMode = 'restaurant';
 navigate('nearby');
 return true;
}
function validRecommendationResponse(r) {
 const object = v => v !== null && typeof v === 'object' && !Array.isArray(v);
 const amount = v => typeof v === 'number' && Number.isFinite(v) && v >= 0;
 const source = s => s == null || (object(s) && ['source','externalId','sourceUrl','license','updatedAt','retrievedAt'].every(k => s[k] == null || typeof s[k] === 'string') && (s.permissionVerified == null || typeof s.permissionVerified === 'boolean'));
 const metrics = values => values == null || (object(values) && ['kcal','proteinG','fatG','carbsG','costVnd'].every(k => {
  const m = values[k];
  return m == null || (object(m) && ['EMPTY','COMPLETE','PARTIAL','UNKNOWN'].includes(m.status) &&
   (m.total == null ? m.status !== 'COMPLETE' : m.status === 'COMPLETE' && amount(m.total)) &&
   (m.knownSubtotal == null || (['PARTIAL','COMPLETE','EMPTY'].includes(m.status) && amount(m.knownSubtotal))));
 }));
 if (!object(r) || !Object.hasOwn(recommendationMessages,r.status) || !Array.isArray(r.meals) ||
     (r.notices != null && (!Array.isArray(r.notices) || !r.notices.every(n => typeof n === 'string'))) ||
     (r.searchTruncated != null && typeof r.searchTruncated !== 'boolean') || !metrics(r.estimates)) return false;
 const hasMenu = r.status === 'RECOMMENDED' || r.status === 'UNVERIFIED_COST';
 if (hasMenu !== (r.meals.length > 0) || (r.status === 'RECOMMENDED' && r.budgetStatus !== 'WITHIN_ESTIMATED_BUDGET')) return false;
 const valid = r.meals.every(m => object(m) && Number.isInteger(m.mealNumber) && m.mealNumber > 0 &&
  Array.isArray(m.dishes) && m.dishes.length > 0 && m.dishes.every(d =>
   object(d) && typeof d.title === 'string' && d.title.trim() && amount(d.servings) && d.servings > 0 &&
   Array.isArray(d.ingredients) && d.ingredients.length > 0 && d.ingredients.every(i => object(i) &&
    typeof i.name === 'string' && typeof i.key === 'string' && amount(i.quantity) && i.quantity > 0 &&
    ['G','KG','ML','L','PIECE'].includes(i.unit) && ['RAW','COOKED','UNKNOWN'].includes(i.state) &&
    source(i.ingredientSource) && source(i.nutritionSource) && source(i.priceSource)) &&
   Array.isArray(d.steps) && d.steps.length > 0 && d.steps.every(x => typeof x === 'string' && x.trim()) &&
   source(d.recipeSource) && (d.estimates == null || (object(d.estimates) && metrics(d.estimates.metrics)))));
 return valid && (r.pricingVersion == null && r.pricing == null || validRecommendationPricing(r));
}
function recommendationChainControls(v) {
 const s = window.FoodAIChainPricing?.getSnapshot(); if (!s) return '';
 return `<div class="rec-chain-controls"><label for="rec-channel">Kênh giá</label><select id="rec-channel" name="priceChannel">${['RETAIL','ONLINE'].map(c=>`<option ${v.priceChannel===c?'selected':''}>${c}</option>`).join('')}</select>
 <button type="button" class="secondary-button" data-action="chain-registry-load" ${s.registryStatus==='loading'?'disabled':''}>Tải danh sách chuỗi</button>
 <label for="rec-chain">Chuỗi tạo thực đơn</label><select id="rec-chain" name="chainId"><option value="">Chọn chuỗi</option>${s.channel===v.priceChannel?s.registry.map(c=>`<option value="${esc(c.id)}" ${v.chainId===c.id?'selected':''}>${esc(c.name)} · ${c.eligiblePriceCount} giá đủ điều kiện</option>`).join(''):''}</select>
 <p role="status">${esc(s.error || (s.registryStatus==='empty'?'Chưa có chuỗi được duyệt.':s.registryStatus==='loading'?'Đang tải chuỗi…':''))}</p><small>Giá theo chuỗi cần khu vực DN_PILOT. Không xác nhận giá đồng nhất, tồn kho hoặc giá tại chi nhánh.</small></div>`;
}
function recommendationChainComparison(menu) {
 const s = window.FoodAIChainPricing?.getSnapshot();
 if (!s || menu?.pricingVersion !== 'FC01_CHAIN_V1' || !menu.meals.length) return '';
 const labels = {DETERMINATE:'Một chuỗi có toàn bộ khoảng giá thấp hơn',OVERLAPPING_RANGES:'Khoảng giá giao nhau: chưa xác định chuỗi rẻ nhất',INSUFFICIENT_DATA:'Thiếu dữ liệu: không xếp hạng',BASIS_MISMATCH:'Khác cơ sở tính: không so sánh tổng',SINGLE_CHAIN:'Chỉ một chuỗi: chưa có đối chiếu'};
 return `<section class="surface surface-pad rec-chain-comparison"><h2>So sánh cùng thực đơn</h2><p>Thực đơn gốc: ${esc(menu.pricing.chain.name)} · ${esc(menu.pricing.priceChannel)}. Giữ nguyên món, định lượng và cách nấu.</p>
 <div role="group" aria-label="Chọn tối đa 5 chuỗi">${s.registry.map(c=>`<label><input type="checkbox" data-compare-chain value="${esc(c.id)}"> ${esc(c.name)}</label>`).join('')}</div>
 <button type="button" class="secondary-button" data-action="chain-compare" ${s.status==='loading'?'disabled':''}>So sánh chuỗi đã chọn</button><p role="status">${esc(s.error || (s.status==='loading'?'Đang đối chiếu…':''))}</p>
 ${s.comparison?`<h3>${esc(labels[s.comparison.comparison.status])}</h3><div class="rec-chain-grid">${s.comparison.chainResults.map(c=>`<article><h3>${esc(c.chain.name)}${s.comparison.comparison.cheapestChainId===c.chain.id?' · Khoảng tổng thấp nhất':''}</h3>${recommendationPriceRange(c.menuCost)}<p>${c.coverage.eligibleLineCount}/${c.coverage.totalLineCount} dòng có giá đủ điều kiện. Giá tham khảo, không bảo đảm tại chi nhánh.</p><button type="button" class="secondary-button" data-action="chain-find-stores" data-chain-id="${esc(c.chain.id)}">Chọn chuỗi · Tìm cửa hàng</button></article>`).join('')}</div>`:''}</section>`;
}
async function recommendationChainAction(action, target) {
 if (!isRecommendationView(state.view) || !state.authenticated || !getToken() || recommendationState.token !== getToken() || recommendationState.loading) return false;
 try {
  if (action === 'chain-registry-load') return await window.FoodAIChainPricing.loadRegistry(recommendationState.input.priceChannel || 'RETAIL');
  if (!validRecommendationResponse(recommendationState.result)) return false;
  if (action === 'chain-compare') return await window.FoodAIChainPricing.compare(recommendationState.result,[...document.querySelectorAll('[data-compare-chain]:checked')].map(c=>c.value));
  if (action === 'chain-find-stores') {
   const result = window.FoodAIChainPricing.forStores(recommendationState.result,target.dataset.chainId);
   if (!window.FoodAIMealShopping.replaceResult(result) || !window.FoodAINearby.setFilters({mode:'grocery',category:'all',chainId:result.pricing.chain.id})) return false;
   state.nearbyMode='grocery'; navigate('nearby'); return true;
  }
 } catch (_) { return false; }
 return false;
}
const nextMealState = { mealType: '', maxBudgetVnd: '', region: '', offset: 0, loading: false, result: null, loadedDate: null, error: '', requestId: 0, controller: null };

function fmtNextMealExact(v) {
 if (typeof formatExactNutrition === 'function') return formatExactNutrition(v);
 if (v == null || v === '') return '—';
 const n = Number(v);
 if (!Number.isFinite(n)) return '—';
 const rounded = Math.round((n + Number.EPSILON) * 100) / 100;
 return new Intl.NumberFormat('vi-VN', { minimumFractionDigits: 0, maximumFractionDigits: 2 }).format(rounded);
}

function fmtNextMealDateShort(iso) {
 if (typeof formatViDateShort === 'function') return formatViDateShort(iso);
 const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || '').trim());
 return m ? `${m[3]}/${m[2]}/${m[1]}` : String(iso || '');
}

function invalidateNextMealRecommendations() {
 nextMealState.controller?.abort?.();
 nextMealState.controller = null;
 nextMealState.loading = false;
 nextMealState.result = null;
 nextMealState.loadedDate = null;
 nextMealState.error = '';
 nextMealState.offset = 0;
 if (typeof window !== 'undefined' && window.FoodAIEatOutWorkspace?.invalidate) {
  window.FoodAIEatOutWorkspace.invalidate();
 }
}

async function loadNextMealRecommendations(overrides = {}) {
 if (typeof nextMealApi === 'undefined' || typeof nextMealApi?.recommend !== 'function') return;
 if (!getToken()) return;
 nextMealState.controller?.abort?.();
 const controller = typeof AbortController === 'function' ? new AbortController() : null;
 nextMealState.controller = controller;
 const reqId = ++nextMealState.requestId;
 nextMealState.loading = true;
 nextMealState.error = '';
 nextMealState.result = null;
 nextMealState.offset = 0;
 if (state.view === 'recommendations') render();
 try {
  const effDate = overrides.date || (typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : null);
  const body = {
   ...(effDate ? { date: effDate } : {}),
   ...(nextMealState.mealType ? { mealType: nextMealState.mealType } : {}),
   ...(nextMealState.maxBudgetVnd ? { maxBudgetVnd: Number(nextMealState.maxBudgetVnd) } : {}),
   ...(nextMealState.region ? { region: nextMealState.region } : {}),
   limit: 9,
   ...overrides
  };
  const res = await nextMealApi.recommend(body, controller ? { signal: controller.signal } : {});
  if (reqId !== nextMealState.requestId) return;
  nextMealState.result = res;
  nextMealState.loadedDate = res?.context?.effectiveDate || effDate || null;
 } catch (e) {
  if (reqId !== nextMealState.requestId || e?.name === 'AbortError') return;
  nextMealState.error = e?.message || 'Chưa tải được gợi ý bữa ăn tiếp theo.';
 } finally {
  if (reqId === nextMealState.requestId) {
   nextMealState.controller = null;
   nextMealState.loading = false;
   if (state.view === 'recommendations') render();
  }
 }
}

function recommendationReasons(reasons) {
 const values = Array.isArray(reasons) ? reasons.filter(r => typeof r === 'string' && r.trim()) : [];
 return values.length ? `<div class="rec-match-reasons"><strong>Vì sao được đề xuất</strong><ul>${values.map(r => `<li>${esc(r)}</li>`).join('')}</ul></div>` : '';
}
function recommendationBudgetLabel(status) {
 return ({QUALIFIED:'Đạt ngân sách theo dữ liệu đã xác minh', ESTIMATED_WITHIN_BUDGET:'Dự kiến trong ngân sách', ESTIMATED_MAY_EXCEED:'Có thể vượt ngân sách', OVER_BUDGET:'Vượt ngân sách', UNKNOWN:'Chưa đủ dữ liệu để đánh giá ngân sách', NOT_REQUESTED:'Chưa đặt giới hạn ngân sách'})[status] || 'Chưa có đánh giá ngân sách';
}
function recommendationAllergyLabel(status) {
 return ({CLEAR_STRUCTURED:'Đã đối chiếu dữ liệu dị ứng có cấu trúc; vẫn cần kiểm tra nguyên liệu và nguy cơ lẫn dị nguyên khi chế biến.', UNKNOWN_ALLERGEN_DATA:'Chưa đủ thông tin dị ứng; không thể xác nhận món phù hợp với dị ứng của bạn.', UNDECLARED:'Chưa khai báo thông tin dị ứng.'})[status] || 'Chưa xác minh thông tin dị ứng.';
}
function recommendationDishCosts(d) {
 const money = v => esc((Math.round(v / 1000) * 1000).toLocaleString('vi-VN'));
 const range = v => v && Number.isFinite(v.lower) && Number.isFinite(v.upper) && v.lower >= 0 && v.upper >= v.lower && v.status !== 'UNKNOWN' ? `${money(v.lower)} – ${money(v.upper)} đ${v.status === 'PARTIAL' ? ' (ước tính)' : ''}` : 'Chưa có giá tham khảo';
 const budgetNote = assessment => {
  if (!assessment || assessment.status === 'NOT_REQUESTED') return '';
  const label = ({QUALIFIED:'Đủ dữ liệu xác nhận ngân sách',ESTIMATED_WITHIN_BUDGET:'Ước tính trong ngân sách',ESTIMATED_MAY_EXCEED:'Ước tính có thể vượt ngân sách',OVER_BUDGET:'Vượt ngân sách',UNKNOWN:'Chưa đủ dữ liệu xác nhận ngân sách'})[assessment.status];
  return label ? `<small class="rec-mode-budget">${esc(label)}</small>` : '';
 };
 const price = d.estimatedEatOutPriceVnd;
 const eatOutKnown = price && price.currency === 'VND' && Number.isFinite(price.min) && Number.isFinite(price.max) && price.min > 0 && price.max >= price.min;
 return `<div class="rec-dish-costs">
 <div><p><strong>Nấu ăn:</strong><span>${range(d.costData ? d.costData.consumption : d.estimatedCookCostVnd)}</span></p><small>Chưa trừ nguyên liệu có sẵn tại nhà.</small>${budgetNote(d.budgetAssessment)}</div>
 <div><p><strong>Ăn ngoài:</strong><span>${eatOutKnown ? `${money(price.min)} – ${money(price.max)} đ` : 'Chưa có giá tham khảo'}</span></p><small>Giá thực tế tại quán có thể thay đổi.</small>${budgetNote(d.eatOutBudgetAssessment)}</div>
 </div>`;
}

function renderNextMealDishCard(d, isDiscovery = false) {
 const fmtInt = (v) => (typeof fmtNumber === 'function' ? fmtNumber(v) : String(Math.round(Number(v))));
 const parsed = typeof splitDishNameAndMeta === 'function'
  ? splitDishNameAndMeta(d.nameVi)
  : { displayName: d.nameVi || 'Món ăn', searchName: d.nameVi || 'Món ăn', metaTags: [] };
 const n = d.nutritionData?.perServing || d.nutritionPerServing;
 const nutParts = n
  ? [
     n.caloriesKcal != null ? `${fmtInt(n.caloriesKcal)} kcal` : 'Chưa có dữ liệu năng lượng',
     n.proteinG != null ? `Đạm ${fmtInt(n.proteinG)}g` : null,
     n.carbsG != null ? `Tinh bột ${fmtInt(n.carbsG)}g` : null,
     n.fatG != null ? `Béo ${fmtInt(n.fatG)}g` : null
    ].filter(Boolean).join(' · ')
  : 'Chưa có dữ liệu dinh dưỡng';
 const apiPhoto = typeof d.imageId === 'string' && /^(?:https?:\/\/|\/?images\/)/i.test(d.imageId) ? d.imageId : null;
 const photo = typeof foodImageSrc === 'function'
  ? foodImageSrc({ ...d, ...(apiPhoto ? { imageUrl: apiPhoto } : {}) })
  : (apiPhoto || 'images/food-placeholder.svg');
 return `<article class="dish-card card-enter">
  <div class="bento-dish-photo">
   <img class="${photo === 'images/food-placeholder.svg' ? 'is-placeholder' : ''}" src="${esc(photo)}" alt="${esc(parsed.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.classList.add('is-placeholder');this.src='images/food-placeholder.svg';}">
  </div>
  <div class="dish-card-inner">
   <h3>${esc(parsed.displayName)}</h3>
   ${isDiscovery ? '<span class="tag">Khám phá · chưa đủ dữ liệu</span>' : ''}
   ${parsed.metaTags.length ? `<div class="dish-meta-tags">${parsed.metaTags.map(t => `<span class="tag">${esc(t)}</span>`).join('')}</div>` : ''}
   <p class="metric-note">${esc(nutParts)}</p>
   ${recommendationDishCosts(d)}
   ${recommendationReasons(d.matchReasons)}
   <p class="metric-note rec-allergy-note">${esc(recommendationAllergyLabel(d.allergyCheckStatus))}</p>
   <div class="dish-card-actions">
    ${d.cookHomeAvailable
     ? `<button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${d.foodId ?? ''}" data-recipe-id="${d.recipeId ?? ''}" data-dish-name="${esc(parsed.displayName)}">Nấu tại nhà</button>`
     : `<span class="tag" title="Chưa có công thức nấu tại nhà cho món này">Chưa có công thức</span>`}
    <button type="button" class="secondary-button" ${d.eatOutAvailable === false ? 'disabled' : ''} data-action="handoff-eat-out" data-food-id="${d.foodId ?? ''}" data-dish-name="${esc(parsed.searchName)}">Tìm quán ăn</button>
   </div>
  </div>
 </article>`;
}

function formatNextMealNotice(raw) {
 const text = String(raw || '').trim();
 const map = {
  HITL_CATALOG_LIMITED_MODE: 'Gợi ý sử dụng danh mục 148 biến thể có dữ liệu dinh dưỡng HITL (chế độ công thức nấu chi tiết chưa bật).',
  EAT_OUT_PRICE_ESTIMATED_ONLY: 'Giá ăn ngoài chỉ là mức ước tính tham khảo tại khu vực Đà Nẵng (ESTIMATED), không phải báo giá cố định tại quán.',
  BUDGET_UNVERIFIED: 'Một số món chưa có dữ liệu giá bán để đối chiếu ngân sách.',
  DIARY_PARTIAL: 'Nhật ký ngày đang tính có món chưa rõ dinh dưỡng nên lượng calo còn lại chỉ mang tính tham khảo.',
  ALLERGIES_DECLARED_SELF_VERIFY: 'Bạn đã khai báo dị ứng — vui lòng tự kiểm tra thành phần món trước khi dùng.',
  UNVERIFIED_CATALOG_DATA: 'Chưa có dữ liệu dị ứng theo từng nguyên liệu — vui lòng tự kiểm tra thành phần.'
 };
 if (map[text]) return map[text];
 const idx = text.indexOf(':');
 if (idx > 0) {
  const code = text.slice(0, idx).trim();
  const rest = text.slice(idx + 1).trim();
  if (/^[A-Z0-9_]{4,}$/.test(code)) return rest || map[code] || text;
 }
 return text;
}

function nextMealSectionHtml() {
 const nm = nextMealState.result;
 const ctx = nm?.context;
 const ic = typeof icon === 'function' ? icon : () => '';
 const mealLabels = { BREAKFAST: 'Bữa sáng', LUNCH: 'Bữa trưa', DINNER: 'Bữa tối', SNACK: 'Bữa phụ' };
 const profile = typeof state !== 'undefined' ? state.me?.profile : null;
 const isMinor = profile?.ageGroup === 'CHILD' || profile?.ageGroup === 'TEEN' || (typeof profile?.ageYears === 'number' && profile.ageYears > 0 && profile.ageYears < 18);
 const showNumericContext = Boolean(ctx && (!isMinor || ctx.goalConfigured));

 const effDate = ctx?.effectiveDate || nextMealState.loadedDate || (typeof effectiveRecommendationDate === 'function' ? effectiveRecommendationDate() : '');
 const todayIso = ctx?.todayDate || (typeof localDateInputValue === 'function' ? localDateInputValue() : effDate);
 const isToday = ctx?.isToday != null ? Boolean(ctx.isToday) : (!effDate || !todayIso || effDate === todayIso);
 const effDateLabel = effDate ? fmtNextMealDateShort(effDate) : 'Hôm nay';
 const todayDateLabel = todayIso ? fmtNextMealDateShort(todayIso) : 'hôm nay';
 const diaryDateVal = typeof state !== 'undefined' && typeof state?.diaryDate === 'string' ? state.diaryDate : '';
 const hasDiaryDateMismatch = Boolean(diaryDateVal && effDate && diaryDateVal !== effDate);

 const effectiveDateBarHtml = effDate ? `<div class="rec-effective-date-bar" data-rec-date-context="${esc(effDate)}" data-rec-is-today="${isToday}">
  <div class="rec-effective-date-main">
   <span class="tag">${ic('calendar', 13)} <span>Ngày áp dụng gợi ý: <strong>${isToday ? `Hôm nay (${esc(effDateLabel)})` : `${esc(effDateLabel)} (ngày đã chọn)`}</strong></span></span>
   <label class="rec-date-picker-pill" for="nm-effective-date">
    <span>Đổi ngày tính gợi ý:</span>
    <input id="nm-effective-date" type="date" data-rec-effective-date value="${esc(effDate)}">
   </label>
   ${!isToday ? `<button type="button" class="secondary-button rec-date-btn" data-action="rec-date-today">${ic('rotate-ccw', 13)}<span>Đặt về hôm nay (${esc(todayDateLabel)})</span></button>` : ''}
  </div>
  ${hasDiaryDateMismatch ? `<div class="rec-crossdate-notice">
   <span>${ic('info', 14)} Nhật ký bữa ăn đang chọn ngày <strong>${esc(fmtNextMealDateShort(diaryDateVal))}</strong>, trong khi gợi ý đang tính theo ngày <strong>${esc(effDateLabel)}</strong>. Bữa ăn của ngày khác không được gộp vào lượng nạp hôm nay.</span>
   <button type="button" class="secondary-button rec-date-btn" data-action="rec-use-diary-date" data-target-date="${esc(diaryDateVal)}">Xem gợi ý theo ngày ${esc(fmtNextMealDateShort(diaryDateVal))}</button>
  </div>` : ''}
 </div>` : '';

 let contextBanner = '';
 if (showNumericContext) {
  const isExceeded = ctx.calorieBudgetState === 'TARGET_EXCEEDED' || (ctx.exceededCaloriesKcal != null && Number(ctx.exceededCaloriesKcal) > 0);
  const consumedLabelPrefix = isToday ? 'Đã nạp hôm nay' : `Đã nạp ngày ${effDateLabel}`;
  const consumedKcalText = ctx.consumedTodayCaloriesKcal != null
   ? `${consumedLabelPrefix}: ${fmtNextMealExact(ctx.consumedTodayCaloriesKcal)} kcal${ctx.diaryCompleteness === 'PARTIAL' ? ' (phần đã biết)' : ''}`
   : ctx.diaryCompleteness === 'UNKNOWN'
    ? `${consumedLabelPrefix}: Chưa rõ dinh dưỡng (PENDING)`
    : `${consumedLabelPrefix}: Chưa có dữ liệu`;
  const targetDailyText = ctx.goalConfigured && ctx.targetDailyCaloriesKcal != null
   ? `Mục tiêu ngày: ${fmtNextMealExact(ctx.targetDailyCaloriesKcal)} kcal`
   : 'Mục tiêu ngày: Chưa thiết lập';
  const remainingKcalText = !ctx.goalConfigured
   ? ''
   : isExceeded
    ? ` · Đã vượt mục tiêu: ${fmtNextMealExact(ctx.exceededCaloriesKcal)} kcal (Còn lại: 0 kcal)`
    : ctx.remainingCaloriesKcal != null
     ? ` · Còn lại: ${fmtNextMealExact(ctx.remainingCaloriesKcal)} kcal`
     : ctx.diaryCompleteness === 'UNKNOWN'
      ? ' · Còn lại: Chưa rõ (có món thiếu dinh dưỡng)'
      : '';

  const hasMacroContext = Boolean(ctx.consumedMacrosG || ctx.targetMacrosG || ctx.remainingMacrosG);
  const fmtMacroChip = (label, key) => {
   const cVal = ctx.consumedMacrosG?.[key];
   const tVal = ctx.targetMacrosG?.[key];
   const rVal = ctx.remainingMacrosG?.[key];
   const cTxt = cVal != null ? `${fmtNextMealExact(cVal)}g` : (ctx.diaryCompleteness === 'UNKNOWN' ? 'Chưa rõ' : '—');
   const tTxt = ctx.goalConfigured && tVal != null ? ` / ${fmtNextMealExact(tVal)}g` : '';
   let rTxt = '';
   if (ctx.goalConfigured) {
    if (cVal != null && tVal != null && Number(cVal) > Number(tVal)) {
     rTxt = ` (vượt ${fmtNextMealExact(Number(cVal) - Number(tVal))}g)`;
    } else if (rVal != null) {
     rTxt = ` (còn ${fmtNextMealExact(rVal)}g)`;
    }
   }
   return `<span><strong>${esc(label)}:</strong> ${esc(`${cTxt}${tTxt}${rTxt}`)}</span>`;
  };
  const macrosRowHtml = hasMacroContext
   ? `<div class="nm-macro-sync-row">${fmtMacroChip('Đạm', 'protein')}${fmtMacroChip('Tinh bột', 'carbs')}${fmtMacroChip('Béo', 'fat')}${ctx.containsUnverifiedData ? '<span class="tag">Có dữ liệu ước tính (ESTIMATED)</span>' : ''}</div>`
   : '';
  const guidanceHtml = ctx.guidanceMessageVi
   ? `<p class="metric-note nm-guidance-note">${esc(ctx.guidanceMessageVi)}</p>`
   : '';

  contextBanner = `<div class="next-meal-context ${isExceeded ? 'is-exceeded' : ''}">
   <div class="nm-context-main">
    <div><strong>${esc(mealLabels[nm?.mealType] || 'Bữa tiếp theo')}</strong> · ${ctx.goalConfigured ? 'Mục tiêu bữa' : 'Mức tham khảo chung'}: <strong>${ctx.targetMealCaloriesKcal != null ? `${esc(fmtNextMealExact(ctx.targetMealCaloriesKcal))} kcal` : 'Chưa thiết lập'}</strong>${ctx.goalConfigured ? '' : ' <small>(chưa đặt mục tiêu cá nhân)</small>'} · <span class="metric-note">${esc(targetDailyText)}</span></div>
    <span class="metric-note nm-kcal-summary"><strong>${esc(consumedKcalText)}${esc(remainingKcalText)}</strong></span>
   </div>
   ${macrosRowHtml}
   ${guidanceHtml}
  </div>`;
 } else if (ctx) {
  contextBanner = '<div class="next-meal-context"><strong>Gợi ý bữa ăn cân bằng</strong><p>Ưu tiên sự đa dạng và nhu cầu ăn uống; không đặt mục tiêu kiểm soát cân nặng hay giới hạn năng lượng.</p></div>';
 }

 const allDishes = nm?.dishes || [];
 const discoveryDishes = nm?.discoveryDishes || [];
 const effectiveRegion = nm?.effectiveRegion || allDishes[0]?.costData?.region || discoveryDishes[0]?.costData?.region || '';
 const start = allDishes.length > 3 ? (nextMealState.offset % allDishes.length) : 0;
 const rotated = allDishes.length > 3
  ? [...allDishes.slice(start), ...allDishes.slice(0, start)].slice(0, 6)
  : allDishes;

 const dishesHtml = rotated.map(d => renderNextMealDishCard(d, false)).join('');
 const discoveryHtml = discoveryDishes.length
  ? `<div class="next-meal-discovery" style="margin-top:16px"><h3>Khám phá thêm (chưa đủ dữ liệu để xác nhận ngân sách/dinh dưỡng)</h3><div class="next-meal-grid">${discoveryDishes.slice(0, 6).map(d => renderNextMealDishCard(d, true)).join('')}</div></div>`
  : '';
 const discReasons = new Set(discoveryDishes.flatMap(d => d?.budgetAssessment?.reasonCodes || []));
 const hasEatOutQuote = discoveryDishes.some(d => Number.isFinite(d?.estimatedEatOutPriceVnd?.min));
 const missingPriceOnly = !hasEatOutQuote && (discReasons.has('MISSING_OR_INELIGIBLE_PRICE') || discReasons.has('INCOMPLETE_COST')) && !discReasons.has('KNOWN_LOWER_EXCEEDS_BUDGET');
 const emptyTitle = missingPriceOnly ? 'Chưa đủ dữ liệu giá cho vùng hiện tại' : 'Chưa có món phù hợp';
 const emptyHint = missingPriceOnly
  ? 'Chưa có dữ liệu giá tham khảo cho vùng hoặc cấu hình hiện tại; bạn có thể xem nhóm Khám phá thêm bên dưới.'
  : 'Chưa có món đáp ứng điều kiện đã khai báo. Hãy thử lại sau; tiếp tục giữ các điều kiện dị ứng khi chọn bữa ăn.';

 const presets = [50000, 100000, 200000];
 return `<section class="surface surface-pad card-enter rec-core-recommendations">
  <div class="nm-compact-header">
   <div class="rec-mode-tabs" role="tablist" aria-label="Chế độ gợi ý">
    <button type="button" class="chip is-selected" data-action="recommendations">${ic('sparkles', 14)}<span>Gợi ý món</span></button>
    <button type="button" class="chip" data-action="cook-home">${ic('chef-hat', 14)}<span>Nấu tại nhà</span></button>
    <button type="button" class="chip" data-action="recommendation-eat-out">${ic('map-pin', 14)}<span>Ăn ngoài</span></button>
   </div>
   <div class="chip-group nm-budget-chips">
    <span class="metric-note">Đổi ngân sách:</span>
    ${presets.map(p => `<button type="button" class="chip ${Number(nextMealState.maxBudgetVnd) === p ? 'is-selected' : ''}" data-action="nm-budget-preset" data-budget="${p}">≤ ${(p / 1000)}k</button>`).join('')}
    <button type="button" class="chip ${!nextMealState.maxBudgetVnd ? 'is-selected' : ''}" data-action="nm-budget-preset" data-budget="">Tất cả</button>
    ${allDishes.length > 3 ? `<button type="button" class="secondary-button nm-swap-btn" data-action="next-meal-swap">${ic('shuffle', 14)}<span>Đổi món</span></button>` : ''}
   </div>
  </div>
  ${effectiveDateBarHtml}
  <details class="nm-advanced-filters">
   <summary>${ic('sliders-horizontal', 14)} Tùy chọn bữa ăn &amp; ngân sách tùy chỉnh</summary>
   <div class="next-meal-toolbar">
    <div class="field"><label for="nm-meal-type">Bữa ăn</label><select id="nm-meal-type"><option value="" ${!nextMealState.mealType ? 'selected' : ''}>Tự động theo giờ</option><option value="BREAKFAST" ${nextMealState.mealType === 'BREAKFAST' ? 'selected' : ''}>Bữa sáng</option><option value="LUNCH" ${nextMealState.mealType === 'LUNCH' ? 'selected' : ''}>Bữa trưa</option><option value="DINNER" ${nextMealState.mealType === 'DINNER' ? 'selected' : ''}>Bữa tối</option><option value="SNACK" ${nextMealState.mealType === 'SNACK' ? 'selected' : ''}>Bữa phụ</option></select></div>
    <div class="field"><label for="nm-budget">Ngân sách tối đa (VND)</label><input id="nm-budget" type="number" min="1" max="100000000" placeholder="Ví dụ: 100000" value="${esc(nextMealState.maxBudgetVnd)}"></div>
    <button type="button" class="primary-button" data-action="next-meal-refresh">${ic('refresh-cw', 14)}<span>${nextMealState.loading ? 'Đang gợi ý...' : 'Cập nhật gợi ý'}</span></button>
   </div>
   <p class="metric-note">Lưu ý ăn ngoài: Chưa xác minh thực đơn, giá bán hoặc dinh dưỡng tại quán.${effectiveRegion ? ` Vùng giá ước tính: ${esc(effectiveRegion)}.` : ''}</p>
  </details>
  ${contextBanner}
  ${[nm?.regionNotice, nm?.catalogExpiryNotice,
   nm?.activityAssumed === true ? 'Mức vận động đang được giả định là ít vận động; kết quả chưa phản ánh mức vận động đã xác minh.' : null,
   ctx?.diaryCompleteness === 'PARTIAL' || ctx?.diaryCompleteness === 'UNKNOWN' ? (isToday ? 'Nhật ký hôm nay có món thiếu dữ liệu dinh dưỡng (PENDING); tổng đã nạp và phần còn lại chưa bao gồm các món chưa rõ calo.' : `Nhật ký ngày ${effDateLabel} có món thiếu dữ liệu dinh dưỡng (PENDING); tổng đã nạp và phần còn lại chưa bao gồm các món chưa rõ calo.`) : null,
   ctx?.diaryCompleteness === 'EMPTY' ? (isToday ? 'Chưa có bữa ăn được ghi trong nhật ký hôm nay.' : `Chưa có bữa ăn được ghi trong nhật ký ngày ${effDateLabel}.`) : null,
   ...(Array.isArray(nm?.assumedDefaults) ? nm.assumedDefaults : [])
  ].filter(n => typeof n === 'string' && n.trim()).map(n => `<p class="notice notice-warn">${esc(n)}</p>`).join('')}

  ${nm?.status === 'PROFILE_INCOMPLETE_FALLBACK' ? `<div class="notice notice-warn nm-compact-notice">${ic('info', 14)}<span>Đang gợi ý thông thường theo ngân sách — hoàn thiện hồ sơ để cá nhân hóa dinh dưỡng &amp; bảo vệ độ tuổi.</span></div>` : ''}
  ${nm?.allergySafetyNotice ? `<div class="notice notice-warn nm-compact-notice">${ic('shield-alert', 14)}<span>${esc(nm.allergySafetyNotice)}</span></div>` : ''}
  ${nextMealState.loading
   ? (typeof skeletonCard === 'function' ? `<div class="next-meal-grid">${skeletonCard(3)}${skeletonCard(3)}${skeletonCard(3)}</div>` : '<p>Đang tải...</p>')
   : nextMealState.error
    ? (typeof errorState === 'function' ? errorState('Không tải được gợi ý', nextMealState.error, 'next-meal-refresh') : `<p role="alert">${esc(typeof formatUserFacingError === 'function' ? formatUserFacingError(nextMealState.error) : nextMealState.error)}</p>`)
    : `${(nm?.notices || []).filter(n => n !== nm?.allergySafetyNotice).map(n => `<p class="metric-note">${esc(formatNextMealNotice(n))}</p>`).join('')}${dishesHtml
     ? `<div class="next-meal-grid">${dishesHtml}</div>`
     : (typeof emptyState === 'function' ? emptyState('utensils', emptyTitle, emptyHint, button('Thử lại', 'next-meal-refresh', 'secondary', 'refresh-cw')) : `<p class="metric-note">${esc(emptyTitle)}. ${esc(emptyHint)}</p>`)}${discoveryHtml}`}
 </section>`;
}

function recommendationsView() {
 if (recommendationState.token !== getToken()) resetRecommendations();
 return `${pageHeading('Gợi ý bữa ăn & Nấu ăn','Cá nhân hóa theo hồ sơ, sở thích, dị ứng và ngân sách của bạn.')}
 ${nextMealSectionHtml()}`;
}
function focusRecommendationFeedback() {
 document.getElementById?.(recommendationState.error ? 'rec-feedback' : 'rec-result-status')?.focus();
}
async function submitRecommendation(form) {
 const s = recommendationState;
 if (s.loading) return;
 const data = Object.fromEntries(new FormData(form)); data.allowUnverifiedCost = form.elements.allowUnverifiedCost.checked;
 window.FoodAIMealShopping?.clear();
 window.FoodAIChainPricing?.newMenu();
 s.input = data; s.error = ''; s.result = null;
 let body;
 try { body = recommendationRequest(data); } catch (e) { s.error = e.message; render(); focusRecommendationFeedback(); return; }
 const token = getToken();
 if (!token) { s.error = 'Hãy đăng nhập để đề xuất thực đơn.'; render(); focusRecommendationFeedback(); return; }
 const controller = new AbortController(); s.controller = controller; s.token = token; s.loading = true; render();
 try {
  const r = await window.FoodAIApi.postJson('/api/v1/recommendations/menus', body, {headers:{Authorization:`Bearer ${token}`},signal:controller.signal});
  if (s.controller !== controller || getToken() !== token) return;
  if (!validRecommendationResponse(r) || body.pricingMode === 'PRICE_AWARE_V1' && r.pricingVersion !== 'REC04_V1' || body.pricingMode === 'CHAIN_REFERENCE_V1' && !window.FoodAIChainPricing?.generation(r,body)) throw new Error('Unsupported pricing response');
  s.result = r;
  window.FoodAIMealShopping?.replaceResult(r);
 } catch (e) {
  if (s.controller !== controller || getToken() !== token || e.kind === 'abort') return;
  if (e.status === 401) { window.FoodAIMealShopping?.clear(); window.FoodAILocation?.clear(); }
  s.error = e.status === 401 ? 'Phiên đăng nhập không hợp lệ hoặc đã hết hạn. Hãy đăng nhập lại.' : e.status === 400 ? 'Yêu cầu không hợp lệ. Kiểm tra các giá trị và mã loại trừ.' : e.status === 503 ? 'Dịch vụ đề xuất hiện chưa sẵn sàng. Hãy thử lại sau.' : 'Không tải được thực đơn. Kiểm tra kết nối và thử lại.';
 } finally {
  if (s.controller === controller) {
   s.loading = false; s.controller = null;
   if (isRecommendationView(state.view)) {render(); focusRecommendationFeedback();}
  }
 }
}
document.addEventListener('submit', e => {if (e.target.id === 'recommendation-form') {e.preventDefault(); submitRecommendation(e.target);}});
document.addEventListener('input', e => {if (e.target.form?.id === 'recommendation-form') recommendationState.input[e.target.name] = e.target.type === 'checkbox' ? e.target.checked : e.target.value;});
