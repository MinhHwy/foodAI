function cookHomeDishEatOutHtml(dish, region){
    const eo=window.FoodAIEatOut;
    if(!eo)return '';
    if(!eo.getCachedCatalog()&&typeof eo.loadEatOutPrices==='function'){
        eo.loadEatOutPrices().then(()=>refreshCookHomeView()).catch(()=>{});
    }
    const cat=eo.getCachedCatalog();
    const title=String(dish?.title||'').trim();
    const entry=(dish?.foodId?eo.getEatOutPrice(dish.foodId,cat):null)||(cat?.items||[]).find(i=>i.nameVi.toLowerCase()===title.toLowerCase())||null;
    const priceText=entry?`${eo.formatEatOutPriceRange(entry)} · ${entry.verificationStatus} (Giá thực tế tại quán có thể thay đổi)`:'UNKNOWN (chưa có giá ăn ngoài tham khảo)';
    const url=eo.buildGoogleMapsDishSearchUrl({dishName:title,region:region||''});
    return `<div class="cook-dish-eat-out"><p>Ăn ngoài tham khảo: ${esc(priceText)}</p><a class="secondary-button" href="${esc(url)}" target="_blank" rel="noopener noreferrer">Eat Out · Tìm trên Google Maps ↗</a></div>`;
}

function cookHomeView(){
    const single = typeof state !== 'undefined' ? state.selectedCookDish : null;
    if (single) {
        const d = single.result;
        const header = pageHeading(single.dishName || d?.nameVi || 'Nấu tại nhà', 'Công thức, nguyên liệu cần mua và ước tính chi phí.', button('Quay lại Gợi ý', 'recommendations', 'secondary', 'arrow-left'));
        if (single.loading) return `<div class="rec-page">${header}<section class="surface surface-pad"><p>Đang tải công thức và đối chiếu nguyên liệu...</p></section></div>`;
        if (single.error) return `<div class="rec-page">${header}<section class="surface surface-pad"><p role="alert">${esc(single.error)}</p></section></div>`;
        if (d) {
            const nut = d.nutritionPerServing;
            const nutLine = nut?.caloriesKcal != null
                ? `${Math.round(nut.caloriesKcal)} kcal · Đạm ${Math.round(nut.proteinG || 0)}g · Tinh bột ${Math.round(nut.carbsG || 0)}g · Béo ${Math.round(nut.fatG || 0)}g`
                : 'Chưa có dữ liệu dinh dưỡng';
            const costLine = d.shoppingSummary?.estimatedTotalCostVnd?.lower != null
                ? `${Number(d.shoppingSummary.estimatedTotalCostVnd.lower).toLocaleString('vi-VN')} – ${Number(d.shoppingSummary.estimatedTotalCostVnd.upper).toLocaleString('vi-VN')} đ`
                : 'Chưa đủ dữ liệu giá';
            return `<div class="rec-page">${header}
                <section class="surface surface-pad">
                    <h2>${esc(d.nameVi)} · ${esc(d.servings)} khẩu phần</h2>
                    <p class="metric-note">${esc(nutLine)} · Chi phí ước tính: <strong>${esc(costLine)}</strong></p>
                    <h3>Nguyên liệu (${d.ingredients.length})</h3>
                    <ul>${d.ingredients.map(i => `<li><strong>${esc(i.nameVi)}</strong>: cần ${esc(i.requiredQuantity)} ${esc(i.unit)} · Cần mua: ${esc(i.toBuyQuantity)} ${esc(i.unit)}</li>`).join('')}</ul>
                    <h3>Các bước thực hiện</h3>
                    <ol>${d.steps.map(st => `<li>${esc(st.instruction)}</li>`).join('')}</ol>
                    ${(d.notices || []).map(n => `<p class="metric-note">${esc(n)}</p>`).join('')}
                </section>
            </div>`;
        }
    }
    const s=window.FoodAICookHome.getSnapshot(),v=s.input;
    const money=n=>typeof n==='number'&&Number.isFinite(n)?n.toLocaleString('vi-VN'):'Chưa biết';
    const input=(name,label,type='number',extra='')=>`<label>${label}<input name="${name}" type="${type}" value="${esc(v[name])}" ${extra}></label>`;
    const amount=a=>a?.status==='COMPLETE'||a?.status==='EMPTY'?`${money(a.lower)} / ${money(a.reference)} / ${money(a.upper)} đ`:
        a?.status==='PARTIAL'?`Chưa đủ tổng · phần đã biết: ${money(a.knownLower)} – ${money(a.knownUpper)} đ`:'Chưa có dữ liệu';
    const range=a=>`<span>${esc(amount(a))} · ${esc(a?.status||'UNKNOWN')} · ${esc(a?.verificationStatus||'UNKNOWN')}</span>`;
    let result='';
    if(s.result){const r=s.result,b=r.totals.budget;
        result=`<section class="surface surface-pad" aria-label="Kết quả Cook at Home"><h2>${esc(r.status)}</h2>
        <p>Khu vực: ${esc(r.request.region)} · ${esc(r.catalogVersion)} · ${esc(r.evaluatedAt)}</p>
        ${['consumption','purchase'].map(k=>`<h3>${k==='consumption'?'Chi phí sử dụng':'Chi phí mua tròn gói'}</h3><p>Cơ sở: ${range(r.totals[k].base)}</p><p>Dự phòng: ${range(r.totals[k].reserve)}</p><p>Dự kiến: ${range(r.totals[k].estimatedTotal)}</p>`).join('')}
        <p>Đánh giá ngân sách (${esc(b.basis)}): ${esc(b.status)} · Không bảo đảm giá thanh toán.</p>
        ${b.remaining?`<p>Còn lại (thấp / tham khảo / cao): ${money(b.remaining.lower)} / ${money(b.remaining.reference)} / ${money(b.remaining.upper)} đ</p>`:''}
        ${b.overrun?`<p>Vượt ngân sách: ${money(b.overrun.lower)} / ${money(b.overrun.reference)} / ${money(b.overrun.upper)} đ</p>`:''}
        ${r.meals.map(m=>`<h3>Bữa ${esc(m.mealNumber)}</h3>${m.dishes.map(d=>`<article><h4>${esc(d.title)} · ${esc(d.servings)} người</h4><ul>${d.ingredients.map(i=>`<li>${esc(i.name)}: ${esc(i.requiredQuantity)} ${esc(i.unit)} · Giá/${esc(i.price.basisQuantity)} ${esc(i.price.unit)}: ${esc(i.price.minimum??'UNKNOWN')} / ${esc(i.price.reference??'UNKNOWN')} / ${esc(i.price.maximum??'UNKNOWN')} đ · ${esc(i.price.verificationStatus)} · ${range(i.consumptionCost)}<details><summary>Nguồn / cơ sở ước tính</summary><p>${esc(i.price.method)} / ${esc(i.price.confidence)} / ${esc(i.price.updatedAt??'UNKNOWN')} / ${esc(i.price.validUntil??'UNKNOWN')}</p>${i.price.sources.map(src=>`<p>${esc(src.sourceName)} / ${esc(src.estimationBasis??src.sourceUrl??'UNKNOWN')}</p>`).join('')}</details></li>`).join('')}</ul><ol>${d.steps.map(step=>`<li>${esc(step)}</li>`).join('')}</ol><p>Chi phí món: ${range(d.consumptionCost)}</p>${cookHomeDishEatOutHtml(d,r.request.region)}</article>`).join('')}`).join('')}
        <h3>Danh sách mua sắm</h3><p>Không xác nhận cửa hàng có hàng, tồn kho hoặc giá cụ thể. Giá thấp / tham khảo / cao là ước tính.</p>
        <div class="rec-shopping">${r.shopping.map(row=>{const url=cookHomeShoppingUrl(row.shoppingGroup,r.request.region);return `<article><strong>${esc(row.name)}</strong><p>Cần dùng: ${esc(row.requiredQuantity)} ${esc(row.unit)} · Pantry dùng: ${esc(row.pantryUsedQuantity)} · Cần mua: ${esc(row.toBuyQuantity)}</p><p>Số gói: ${esc(row.pack?.count??'UNKNOWN')} · Mua: ${esc(row.purchaseQuantity??'UNKNOWN')} · Dư: ${esc(row.leftoverQuantity??'UNKNOWN')}</p><p>Tiền mua: ${range(row.purchaseCost)}</p>${url?`<a href="${esc(url)}" target="_blank" rel="noopener noreferrer">Tìm nơi mua ↗</a>`:''}</article>`;}).join('')}</div>
        ${r.notices.map(n=>`<p role="note">${esc(n.message)}</p>`).join('')}</section>`;
    }
    return `<div class="rec-page">${pageHeading('Cook at Home','Giá nguyên liệu tham khảo theo số người; backend tính toán chính thức.')}
    <section class="surface surface-pad"><form id="cook-home-form"><div class="rec-controls">
    ${input('budgetVnd','Ngân sách VND','number','min="1" max="100000000" step=".01" required')}
    ${input('people','Số người','number','min="1" max="20" step="1" required')}
    ${input('mealCount','Số bữa','number','min="1" max="7" step="1" required')}
    ${input('dishesPerMeal','Số món mỗi bữa','number','min="1" max="3" step="1" required')}
    ${input('region','Mã khu vực catalog','text','maxlength="100" required')}
    ${input('reserveRate','Tỷ lệ dự phòng (0.1 = 10%)','number','min="0" max=".30" step=".0001"')}
    <label>Cơ sở ngân sách<select name="budgetBasis">${['CONSUMPTION','PURCHASE'].map(k=>`<option value="${k}" ${v.budgetBasis===k?'selected':''}>${k==='CONSUMPTION'?'Lượng sử dụng':'Mua tròn gói'}</option>`).join('')}</select></label>
    ${input('excludedIngredientKeys','Nguyên liệu loại trừ (keys, dấu phẩy)','text')}${input('preferredIngredientKeys','Nguyên liệu ưu tiên (keys)','text')}
    <fieldset><legend>Nguyên liệu đã có tại nhà</legend>${s.pantryChoices.length?s.pantryChoices.map(i=>{const existing=JSON.parse(v.pantry).find(p=>p.ingredientId===i.ingredientId);return `<label>${esc(i.name)} (${esc(i.unit)})<input type="number" min="0" max="10000000" step=".000001" name="cook-pantry-${esc(i.ingredientId)}" data-cook-pantry="${esc(i.ingredientId)}" data-unit="${esc(i.unit)}" value="${esc(existing?.quantity??0)}"></label>`;}).join(''):'Sau khi chọn được món, nhập lượng nguyên liệu sẵn có tại đây.'}</fieldset>
    <label><input type="checkbox" name="allowUnverifiedCost" ${v.allowUnverifiedCost?'checked':''}> Cho phép xem ước tính hoặc chi phí chưa đủ dữ liệu; không coi là giá đã xác minh.</label>
    </div><button type="submit" class="primary-button" ${s.loading?'disabled':''}>${s.loading?'Đang tính…':'Đề xuất món ăn'}</button>
    <button type="button" data-action="cook-recalculate" class="secondary-button" ${s.loading?'disabled':''}>Tính lại món đã chọn</button>
    <p>Loại trừ nguyên liệu không bảo đảm an toàn dị ứng. Hãy kiểm tra nguyên liệu và cách chế biến trước khi nấu.</p>
    <p role="alert">${esc(s.error)}</p><p>Thay input sẽ bỏ kết quả cũ; số tiền không được tính tại frontend.</p></form></section>${result}</div>`;
}

function refreshCookHomeView(){
    if(state.view!=='cook-home')return;
    const focused=document.activeElement,name=focused?.name,start=focused?.selectionStart,end=focused?.selectionEnd;
    render();
    if(name){const replacement=[...document.querySelectorAll('input[name],select[name],textarea[name]')].find(n=>n.name===name);replacement?.focus({preventScroll:true});if(replacement&&typeof start==='number'&&replacement.type==='text')replacement.setSelectionRange(start,end);}
}
