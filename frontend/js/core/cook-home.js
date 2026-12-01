// Cook costs are always computed by the backend. This module only validates snapshots and URLs.
function createCookHome({ request = (body, signal) => apiFetch('/api/v1/recommendations/cook-home/menus', {method:'POST',body,signal}),
    token = () => getToken(), notify = () => refreshCookHomeView(), active = () => state.authenticated && state.view === 'cook-home',
    schedule = (fn,ms) => setTimeout(fn,ms), cancel = id => clearTimeout(id) } = {}) {
    const defaults = () => ({budgetVnd:'100000',people:'2',mealCount:'1',dishesPerMeal:'1',region:'',reserveRate:'0',budgetBasis:'CONSUMPTION',allowUnverifiedCost:false,
        excludedIngredientKeys:'',preferredIngredientKeys:'',pantry:'[]'});
    let input=defaults(), result=null, selection=null, pantryChoices=[], loading=false, error='', revision=0, controller=null, timer=null;
    function invalidate() { revision++;controller?.abort();controller=null;loading=false;result=null;error='';if(timer!==null)cancel(timer);timer=null; }
    function clear(){invalidate();input=defaults();selection=null;pantryChoices=[];}
    function body(search=false){
        const number=(key,min,max,integer=false)=>{const raw=String(input[key]).trim(),n=Number(raw);if(!raw||!Number.isFinite(n)||n<min||n>max||integer&&!Number.isInteger(n))throw new Error('Kiểm tra '+key);return n;};
        if(!/^\d+(?:\.\d{1,2})?$/.test(String(input.budgetVnd)))throw new Error('Ngân sách có tối đa 2 chữ số thập phân.');
        if(!/^\d+(?:\.\d{1,4})?$/.test(String(input.reserveRate)))throw new Error('Tỷ lệ dự phòng có tối đa 4 chữ số thập phân.');
        const region=String(input.region).trim();if(!region||region.length>100)throw new Error('Nhập khu vực phù hợp catalog.');
        const split=value=>[...new Set(String(value||'').split(/[,\n]/).map(s=>s.trim()).filter(Boolean))];
        const pantry=JSON.parse(input.pantry||'[]');if(!Array.isArray(pantry)||pantry.length>100)throw new Error('Pantry phải là danh sách tối đa 100 nguyên liệu.');
        const b={budgetVnd:number('budgetVnd',1,100000000),people:number('people',1,20,true),mealCount:number('mealCount',1,7,true),dishesPerMeal:number('dishesPerMeal',1,3,true),region,
            reserveRate:number('reserveRate',0,.30),budgetBasis:input.budgetBasis,allowUnverifiedCost:input.allowUnverifiedCost===true,
            excludedIngredientKeys:split(input.excludedIngredientKeys),preferredIngredientKeys:split(input.preferredIngredientKeys),pantry};
        if(!search&&selection&&selection.length===b.mealCount&&selection.every(m=>m.recipeIds.length===b.dishesPerMeal))b.selection=selection;
        return b;
    }
    function validResponse(r) {
        if(r?.contractVersion!=='COOK_HOME_V1'||!['SEARCH','RECALCULATE'].includes(r.operation)||!Array.isArray(r.meals)||!Array.isArray(r.shopping)||!r.totals||!r.request||!Array.isArray(r.notices))return false;
        const range=a=>a&&['COMPLETE','PARTIAL','UNKNOWN','EMPTY'].includes(a.status)&&['lower','reference','upper','knownLower','knownReference','knownUpper'].every(k=>a[k]===null||typeof a[k]==='number'&&Number.isFinite(a[k])&&a[k]>=0);
        const quantity=(n,positive=false)=>typeof n==='number'&&Number.isFinite(n)&&(positive?n>0:n>=0);
        const price=p=>p&&['VERIFIED','ESTIMATED','UNKNOWN'].includes(p.verificationStatus)&&['G','ML','PIECE'].includes(p.unit)&&quantity(p.basisQuantity,true)&&
            ['minimum','reference','maximum'].every(k=>p[k]===null||quantity(p[k]))&&Array.isArray(p.sources);
        return ['consumption','purchase'].every(k=>r.totals[k]&&['base','reserve','estimatedTotal'].every(p=>range(r.totals[k][p])))&&r.totals.budget&&
            r.meals.every(m=>Number.isInteger(m.mealNumber)&&Array.isArray(m.dishes)&&m.dishes.every(d=>Number.isSafeInteger(d.recipeId)&&d.recipeId>0&&typeof d.title==='string'&&
                Array.isArray(d.ingredients)&&d.ingredients.every(i=>typeof i.name==='string'&&quantity(i.requiredQuantity,true)&&price(i.price)&&range(i.consumptionCost))&&Array.isArray(d.steps)&&d.steps.every(s=>typeof s==='string')))&&
            r.shopping.every(row=>Number.isSafeInteger(row.ingredientId)&&row.ingredientId>0&&typeof row.rowId==='string'&&typeof row.name==='string'&&quantity(row.requiredQuantity,true)&&range(row.consumptionCost)&&range(row.purchaseCost));
    }
    async function recompute(search=false){
        invalidate();if(!active()||!token())return false;const generation=revision,session=token();controller=new AbortController();const current=controller;
        try {
            const payload=body(search);loading=true;notify();const response=await request(payload,current.signal);
            if(generation!==revision||session!==token()||!active())return false;
            if(!validResponse(response))throw new Error('Backend chưa hỗ trợ COOK_HOME_V1 hoặc response không hợp lệ.');
            const echo=response.request;
            for(const key of ['budgetVnd','people','mealCount','dishesPerMeal','region','reserveRate','budgetBasis','allowUnverifiedCost'])if(echo[key]!==payload[key])throw new Error('Kết quả không khớp yêu cầu hiện tại.');
            result=response;selection=response.meals.length?response.meals.map(m=>({mealNumber:m.mealNumber,recipeIds:m.dishes.map(d=>d.recipeId)})):null;
            pantryChoices=[...new Map(response.shopping.map(row=>[row.ingredientId,{ingredientId:row.ingredientId,name:row.name,unit:row.unit}])).values()];
            return true;
        }catch(failure){if(generation===revision&&!current.signal.aborted)error=failure.status===503?'Chưa có bảng giá Cook at Home đã duyệt hoặc tính năng chưa sẵn sàng.':failure.status===400?'Kiểm tra lại ngân sách, khẩu phần và nguyên liệu sẵn có.':failure.message||'Chưa tính được chi phí.';return false;}
        finally{if(generation===revision){loading=false;controller=null;notify();}}
    }
    function change(values,automatic=false){Object.assign(input,values);invalidate();notify();if(automatic&&selection&&active())timer=schedule(()=>{timer=null;void recompute(false);},500);}
    return Object.freeze({getSnapshot:()=>({input:{...input},result,pantryChoices:[...pantryChoices],loading,error,revision}),change,recompute,clear,validResponse});
}
function cookHomeShoppingUrl(group,region) {
    const queries={MEAT:'cửa hàng thịt hoặc chợ thực phẩm',VEGETABLES:'cửa hàng rau củ hoặc chợ',SEAFOOD:'cửa hàng hải sản',STAPLES:'siêu thị hoặc tạp hóa',GENERAL:'chợ dân sinh hoặc siêu thị'};
    const query=[queries[group]||queries.GENERAL,String(region||'').trim()].filter(Boolean).join(' ');
    const url='https://www.google.com/maps/search/?api=1&query='+encodeURIComponent(query);return url.length<=2048?url:null;
}
window.FoodAICookHome=createCookHome();
