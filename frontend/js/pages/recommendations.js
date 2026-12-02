// REC-02 uses only the backend catalog; form and results are memory-only.
const recommendationState = { input: {}, loading: false, result: null, error: '', controller: null, token: null };
const recommendationMessages = {
 RECOMMENDED: 'Đã tìm thấy thực đơn tham khảo.',
 UNVERIFIED_COST: 'Chưa xác minh chi phí. Chưa xác nhận thực đơn đáp ứng ngân sách.',
 NO_ELIGIBLE_RECIPES: 'Chưa có công thức đủ điều kiện. Thử điều chỉnh danh sách loại trừ hoặc quay lại sau.',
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
 const priceText = entry ? `${eo.formatEatOutPriceRange(entry)} · ${entry.verificationStatus} (Giá thực tế tại quán có thể thay đổi)` : 'UNKNOWN (chưa có giá ăn ngoài tham khảo)';
 const url = eo.buildGoogleMapsDishSearchUrl({ dishName: title, region: region || '' });
 return `<div class="rec-dish-eat-out"><p>Ăn ngoài tham khảo: ${esc(priceText)}</p><a class="secondary-button" href="${esc(url)}" target="_blank" rel="noopener noreferrer">Eat Out · Tìm trên Google Maps ↗</a></div>`;
}

function recommendationResults(r) {
 if (!r) return '';
 return `<section class="rec-results" aria-label="Kết quả thực đơn"><p class="notice" id="rec-result-status" tabindex="-1">${esc(recommendationMessages[r.status])}</p>
 ${r.status === 'RECOMMENDED' && r.budgetStatus === 'WITHIN_ESTIMATED_BUDGET' ? '<p>Trong ngân sách ước tính theo backend; không phải giá thanh toán.</p>' : ''}
 <p>Trạng thái dữ liệu: ${esc(({COMPLETE:'Đầy đủ',PARTIAL:'Chưa đầy đủ',UNKNOWN:'Chưa có dữ liệu'})[r.dataStatus] || 'Chưa có dữ liệu')}. Đây là độ đầy đủ dữ liệu, không phải xác minh dinh dưỡng món ăn. Giá tham khảo theo lượng nguyên liệu dùng, chưa gồm mua tròn gói hay giao hàng. Dinh dưỡng ước tính từ nguyên liệu, không phải phép đo món đã nấu. Dữ liệu tham chiếu có thể khác sản phẩm thực tế; xem nguồn từng nguyên liệu.</p>
 ${r.searchTruncated && !(r.notices || []).includes('BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM') ? `<p class="notice">${esc(recommendationNoticeMessages.BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM)}</p>` : ''}
 ${(r.notices || []).map(n => `<p class="notice">${esc(recommendationNoticeMessages[n] || n)}</p>`).join('')}
 ${r.meals.length ? `<section class="surface surface-pad"><h2>Tổng cho tất cả người và bữa</h2>${recommendationMetrics(r.estimates,!!r.pricing)}</section>` : ''}
 ${r.meals.length ? recommendationShoppingSummary(window.FoodAIMealShopping?.getShoppingSnapshot?.(), true) : ''}
 ${recommendationPricingSummary(r.pricing)}
 ${r.meals.map((meal, index) => `<section><h2>Bữa ${esc(meal.mealNumber)}</h2>${recommendationPriceRange(meal.pricing,'Chi phí bữa ăn')}${recommendationMealAction(index)}<div class="rec-grid">${meal.dishes.map(d => `<article class="surface surface-pad rec-dish"><h3>${esc(d.title)}</h3><p>${esc(d.servings)} khẩu phần</p>${recommendationMetrics(d.estimates?.metrics,!!d.pricing)}${recommendationPriceRange(d.pricing,'Chi phí món ăn')}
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
const nextMealState = { mealType: '', maxBudgetVnd: '', region: '', offset: 0, loading: false, result: null, error: '', requestId: 0, controller: null };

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
  const body = {
   ...(nextMealState.mealType ? { mealType: nextMealState.mealType } : {}),
   ...(nextMealState.maxBudgetVnd ? { maxBudgetVnd: Number(nextMealState.maxBudgetVnd) } : {}),
   ...(nextMealState.region ? { region: nextMealState.region } : {}),
   limit: 9,
   ...overrides
  };
  const res = await nextMealApi.recommend(body, controller ? { signal: controller.signal } : {});
  if (reqId !== nextMealState.requestId) return;
  nextMealState.result = res;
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

function renderNextMealDishCard(d, isDiscovery = false) {
 const fmtInt = (v) => (typeof fmtNumber === 'function' ? fmtNumber(v) : String(Math.round(Number(v))));
 const parsed = typeof splitDishNameAndMeta === 'function'
  ? splitDishNameAndMeta(d.nameVi)
  : { displayName: d.nameVi || 'Món ăn', searchName: d.nameVi || 'Món ăn', metaTags: [] };
 const n = d.nutritionData?.perServing || d.nutritionPerServing;
 const nutParts = n && n.caloriesKcal != null
  ? [
     `${fmtInt(n.caloriesKcal)} kcal`,
     n.proteinG != null ? `Đạm ${fmtInt(n.proteinG)}g` : null,
     n.carbsG != null ? `Tinh bột ${fmtInt(n.carbsG)}g` : null,
     n.fatG != null ? `Béo ${fmtInt(n.fatG)}g` : null
    ].filter(Boolean).join(' · ')
  : 'Chưa có dữ liệu dinh dưỡng';
 const costObj = d.costData?.consumption || d.estimatedCookCostVnd;
 const purchaseObj = d.costData?.purchase;
 const budgetStatus = d.budgetAssessment?.status;
 const fmtCostRange = (obj) => obj?.lower != null
  ? `${fmtInt(obj.lower)}${obj.upper != null && obj.upper !== obj.lower ? ` – ${fmtInt(obj.upper)}` : ''} đ`
  : null;
 const consumptionRange = fmtCostRange(costObj);
 const purchaseRange = fmtCostRange(purchaseObj);
 const statusLabel = budgetStatus === 'QUALIFIED'
  ? 'Đạt ngân sách (Đã xác minh)'
  : budgetStatus === 'ESTIMATED_WITHIN_BUDGET'
   ? 'Chi phí ước tính'
   : budgetStatus === 'ESTIMATED_MAY_EXCEED'
    ? 'Chi phí ước tính · Có thể vượt ngân sách'
    : '';
 const costText = consumptionRange
  ? `Ước tính tự nấu (nguyên liệu): ${consumptionRange}${purchaseRange ? ` · Mua sắm: ${purchaseRange}` : ''}${statusLabel ? ` · ${statusLabel}` : ''}`
  : (isDiscovery || budgetStatus === 'UNKNOWN' ? 'Chưa đủ dữ liệu giá (khám phá)' : 'Chưa có dữ liệu giá nguyên liệu');
 const photo = typeof foodImageSrc === 'function' ? foodImageSrc(d) : 'images/food-placeholder.svg';
 const metaHtml = parsed.metaTags.length
  ? `<div class="dish-meta-tags">${parsed.metaTags.map(t => `<span class="tag">${esc(t)}</span>`).join('')}</div>`
  : '';
 const discoveryBadge = isDiscovery
  ? `<span class="tag">Khám phá · chưa đủ dữ liệu</span>`
  : budgetStatus === 'ESTIMATED_MAY_EXCEED'
   ? `<span class="tag">Chi phí ước tính</span><span class="tag">Có thể vượt ngân sách</span>`
   : budgetStatus === 'ESTIMATED_WITHIN_BUDGET'
    ? `<span class="tag">Chi phí ước tính</span>`
    : budgetStatus === 'QUALIFIED'
     ? `<span class="tag">Đạt ngân sách (Đã xác minh)</span>`
     : '';
 return `<article class="dish-card card-enter">
  <div class="bento-dish-photo">
   <img src="${esc(photo)}" alt="${esc(parsed.displayName)}" loading="lazy" onerror="if(!this.dataset.fb){this.dataset.fb='1';this.src='images/food-placeholder.svg';}">
  </div>
  <div class="dish-card-inner">
   <h3>${esc(parsed.displayName)}</h3>
   ${discoveryBadge || metaHtml ? `<div class="dish-meta-tags">${discoveryBadge}${parsed.metaTags.map(t => `<span class="tag">${esc(t)}</span>`).join('')}</div>` : ''}
   <p class="metric-note">${esc(nutParts)}</p>
   <p class="metric-note">${esc(costText)}</p>
   ${(d.matchReasons || []).length ? `<ul class="dish-reasons">${d.matchReasons.slice(0, 3).map(r => `<li>${esc(r)}</li>`).join('')}</ul>` : ''}
   <div class="dish-card-actions">
    ${d.cookHomeAvailable
     ? `<button type="button" class="primary-button" data-action="handoff-cook-home" data-food-id="${d.foodId ?? ''}" data-recipe-id="${d.recipeId ?? ''}" data-dish-name="${esc(parsed.displayName)}">Nấu tại nhà</button>`
     : `<span class="tag" title="Chưa có công thức nấu tại nhà cho món này">Chưa có công thức</span>`}
    <button type="button" class="secondary-button" data-action="handoff-eat-out" data-food-id="${d.foodId ?? ''}" data-dish-name="${esc(parsed.searchName)}">Ăn ngoài</button>
   </div>
  </div>
 </article>`;
}

function nextMealSectionHtml() {
 const nm = nextMealState.result;
 const ctx = nm?.context;
 const fmtInt = (v) => (typeof fmtNumber === 'function' ? fmtNumber(v) : String(Math.round(Number(v))));
 const mealLabels = { BREAKFAST: 'Bữa sáng', LUNCH: 'Bữa trưa', DINNER: 'Bữa tối', SNACK: 'Bữa phụ' };
 const contextBanner = ctx ? `<div class="next-meal-context">
  <div><strong>${esc(mealLabels[nm.mealType] || 'Bữa tiếp theo')}</strong> · Mục tiêu bữa: <strong>${ctx.targetMealCaloriesKcal != null ? `${esc(fmtInt(ctx.targetMealCaloriesKcal))} kcal` : 'Chưa thiết lập'}</strong></div>
  <span class="metric-note">${ctx.consumedTodayCaloriesKcal != null ? `Đã nạp hôm nay: ${esc(fmtInt(ctx.consumedTodayCaloriesKcal))} kcal` : 'Chưa có tổng calo hôm nay'}${ctx.remainingCaloriesKcal != null ? ` · Còn lại: ${esc(fmtInt(ctx.remainingCaloriesKcal))} kcal` : ''}</span>
 </div>` : '';

 const allDishes = nm?.dishes || [];
 const discoveryDishes = nm?.discoveryDishes || [];
 const effectiveRegion = allDishes[0]?.costData?.region || discoveryDishes[0]?.costData?.region || '';
 const start = allDishes.length > 3 ? (nextMealState.offset % allDishes.length) : 0;
 const rotated = allDishes.length > 3
  ? [...allDishes.slice(start), ...allDishes.slice(0, start)].slice(0, 6)
  : allDishes;

 const dishesHtml = rotated.map(d => renderNextMealDishCard(d, false)).join('');
 const discoveryHtml = discoveryDishes.length
  ? `<div class="next-meal-discovery" style="margin-top:16px"><h3>Khám phá thêm (chưa đủ dữ liệu để xác nhận ngân sách/dinh dưỡng)</h3><div class="dish-grid">${discoveryDishes.slice(0, 6).map(d => renderNextMealDishCard(d, true)).join('')}</div></div>`
  : '';
 const discReasons = new Set(discoveryDishes.flatMap(d => d?.budgetAssessment?.reasonCodes || []));
 const missingPriceOnly = (discReasons.has('MISSING_OR_INELIGIBLE_PRICE') || discReasons.has('INCOMPLETE_COST')) && !discReasons.has('KNOWN_LOWER_EXCEEDS_BUDGET');
 const emptyTitle = missingPriceOnly ? 'Chưa đủ dữ liệu giá cho vùng hiện tại' : 'Chưa có món phù hợp';
 const emptyHint = missingPriceOnly
  ? 'Chưa có dữ liệu giá tham khảo cho vùng hoặc cấu hình hiện tại; bạn có thể xem nhóm Khám phá thêm bên dưới.'
  : 'Thử tăng ngân sách hoặc bỏ bớt bộ lọc để xem thêm gợi ý.';

 const ic = typeof icon === 'function' ? icon : () => '';
 const presets = [50000, 100000, 200000];
 return `<section class="surface surface-pad card-enter">
  <div class="rec-mode-tabs" role="tablist" aria-label="Chế độ gợi ý">
   <button type="button" class="chip is-selected" data-action="recommendations">${ic('sparkles', 14)}<span>Gợi ý món</span></button>
   <button type="button" class="chip" data-action="cook-home">${ic('chef-hat', 14)}<span>Nấu tại nhà</span></button>
   <button type="button" class="chip" data-action="recommendation-eat-out">${ic('map-pin', 14)}<span>Ăn ngoài</span></button>
  </div>
  <div class="next-meal-toolbar">
   <div class="field"><label for="nm-meal-type">Bữa ăn</label><select id="nm-meal-type"><option value="" ${!nextMealState.mealType ? 'selected' : ''}>Tự động theo giờ</option><option value="BREAKFAST" ${nextMealState.mealType === 'BREAKFAST' ? 'selected' : ''}>Bữa sáng</option><option value="LUNCH" ${nextMealState.mealType === 'LUNCH' ? 'selected' : ''}>Bữa trưa</option><option value="DINNER" ${nextMealState.mealType === 'DINNER' ? 'selected' : ''}>Bữa tối</option><option value="SNACK" ${nextMealState.mealType === 'SNACK' ? 'selected' : ''}>Bữa phụ</option></select></div>
   <div class="field"><label for="nm-budget">Ngân sách tối đa (VND)</label><input id="nm-budget" type="number" min="1" max="100000000" placeholder="Ví dụ: 100000" value="${esc(nextMealState.maxBudgetVnd)}"></div>
   <button type="button" class="primary-button" data-action="next-meal-refresh">${ic('refresh-cw', 14)}<span>${nextMealState.loading ? 'Đang gợi ý...' : 'Cập nhật gợi ý'}</span></button>
   ${allDishes.length > 3 ? `<button type="button" class="secondary-button" data-action="next-meal-swap">${ic('shuffle', 14)}<span>Đổi gợi ý</span></button>` : ''}
  </div>
  <div class="chip-group" style="margin-bottom:10px">
   ${presets.map(p => `<button type="button" class="chip ${Number(nextMealState.maxBudgetVnd) === p ? 'is-selected' : ''}" data-action="nm-budget-preset" data-budget="${p}">≤ ${(p / 1000)}k đ</button>`).join('')}
   <button type="button" class="chip ${!nextMealState.maxBudgetVnd ? 'is-selected' : ''}" data-action="nm-budget-preset" data-budget="">Không giới hạn</button>
  </div>
  <p class="metric-note">Lưu ý ăn ngoài: Chưa xác minh thực đơn, giá bán hoặc dinh dưỡng tại quán.${effectiveRegion ? ` Vùng giá ước tính: ${esc(effectiveRegion)} (không phải giá bán thực tế tại vị trí GPS của bạn).` : ''}</p>
  ${contextBanner}
  ${nm?.status === 'PROFILE_INCOMPLETE_FALLBACK' ? `<div class="notice notice-warn" style="margin-top:8px">${ic('info', 15)}<span>Đang hiển thị gợi ý bữa ăn thông thường theo ngân sách; chưa áp dụng cá nhân hóa dinh dưỡng do hồ sơ/mục tiêu chưa đầy đủ hoặc cần bảo vệ độ tuổi.</span></div>` : ''}
  ${nm?.allergySafetyNotice ? `<div class="notice notice-warn" style="margin-top:8px">${ic('shield-alert', 15)}<span>${esc(nm.allergySafetyNotice)}</span></div>` : ''}
  ${nextMealState.error ? (typeof errorState === 'function' ? errorState('Không tải được gợi ý', nextMealState.error, 'next-meal-refresh') : `<p role="alert">${esc(nextMealState.error)}</p>`) : ''}
  ${(nm?.notices || []).filter(n => n !== nm?.allergySafetyNotice).map(n => `<p class="metric-note">${esc(n)}</p>`).join('')}
  ${nextMealState.loading
   ? (typeof skeletonCard === 'function' ? `<div class="next-meal-grid">${skeletonCard(3)}${skeletonCard(3)}${skeletonCard(3)}</div>` : '<p>Đang tải...</p>')
   : `${dishesHtml
    ? `<div class="next-meal-grid">${dishesHtml}</div>`
    : (typeof emptyState === 'function' ? emptyState('utensils', emptyTitle, emptyHint, button('Xem tất cả món', 'nm-budget-preset', 'secondary', 'refresh-cw')) : `<p class="metric-note">${esc(emptyTitle)}.</p>`)}${discoveryHtml}`}
 </section>`;
}

function recommendationsView() {
 if (recommendationState.token !== getToken()) resetRecommendations();
 if (recommendationState.result && window.FoodAIMealShopping?.getSnapshot().mealCount === 0)
  window.FoodAIMealShopping.replaceResult(recommendationState.result);
 const ic = typeof icon === 'function' ? icon : () => '';
 const s = recommendationState, v = {budgetVnd:'100000',people:'2',mealCount:'1',dishesPerMeal:'1',priceChannel:'RETAIL',...s.input};
 const field = (key,label,min,max,step='1') => `<div class="field"><label for="rec-${key}">${label}</label><input id="rec-${key}" name="${key}" type="number" min="${min}" max="${max}" step="${step}" value="${esc(v[key])}" required></div>`;
 const unverifiedFallbackBtn = (s.result?.status === 'INSUFFICIENT_COST_DATA' || s.result?.status === 'UNVERIFIED_COST')
  ? `<div class="notice notice-warn" style="margin-top:10px">${ic('info', 15)}<span>Bảng giá tham khảo hiện chưa đủ dữ liệu để xác nhận ngân sách.</span><button type="button" class="secondary-button" data-action="rec-allow-unverified">Khám phá thực đơn chưa xác minh giá</button></div>`
  : '';
 return `${pageHeading('Gợi ý bữa ăn & Thực đơn','Cá nhân hóa theo hồ sơ, sở thích, dị ứng và ngân sách của bạn.')}
 ${nextMealSectionHtml()}
 <details class="surface surface-pad" style="margin-top:16px"><summary style="cursor:pointer;font-weight:700">${ic('calendar-range', 15)} Lập thực đơn nhiều bữa theo ngân sách</summary>
 <form id="recommendation-form" aria-busy="${s.loading}" style="margin-top:12px"><fieldset ${s.loading ? 'disabled' : ''}>
 <div class="chip-group" style="margin-bottom:10px">${[100000, 200000, 350000, 500000].map(b => `<button type="button" class="chip" data-action="rec-budget-preset" data-budget="${b}">${(b/1000)}k đ</button>`).join('')}</div>
 <div class="rec-form-grid">
 ${field('budgetVnd','Ngân sách tổng (VND)',1,100000000,'0.01')}${field('people','Số người ăn',1,20)}${field('mealCount','Số bữa',1,7)}${field('dishesPerMeal','Số món mỗi bữa',1,3)}
 <div class="field"><label for="rec-region">Khu vực (tùy chọn)</label><input id="rec-region" name="region" maxlength="100" placeholder="Ví dụ: Toàn quốc" value="${esc(v.region || '')}"></div></div>
 <input type="hidden" name="excludedFoodIds" value="${esc(v.excludedFoodIds || '')}">
 <input type="hidden" name="excludedIngredientKeys" value="${esc(v.excludedIngredientKeys || '')}">
 <label class="rec-opt"><input type="checkbox" name="allowUnverifiedCost" ${v.allowUnverifiedCost ? 'checked' : ''}> Cho phép khám phá thực đơn khi giá nguyên liệu chưa xác minh</label>
 <button class="primary-button" type="submit">${s.loading ? 'Đang tìm thực đơn…' : 'Đề xuất thực đơn nhiều bữa'}</button></fieldset></form>
 <p id="rec-feedback" tabindex="-1" role="${s.error ? 'alert' : 'status'}" aria-live="polite">${esc(s.error || '')}</p>
 ${unverifiedFallbackBtn}
 ${recommendationChainComparison(s.result)}${recommendationResults(s.result)}</details>`;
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
