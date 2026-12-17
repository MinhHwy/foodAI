'use strict';
const { Blocked, fingerprint } = require('./evidence.cjs');
const { requireThat } = require('./preflight.cjs');
// Rational decimal arithmetic. No binary floating point for quantities or money.
function decimal(value) {
    requireThat(typeof value === 'string' || typeof value === 'number', 'INVALID_DECIMAL');
    const s = String(value); requireThat(/^-?\d{1,30}(\.\d{1,24})?$/.test(s), 'INVALID_DECIMAL');
    const [whole, fraction = ''] = s.replace(/^-/, '').split('.');
    return { n: BigInt(whole + fraction) * (s.startsWith('-') ? -1n : 1n), d: 10n ** BigInt(fraction.length) };
}
const add = (a,b) => ({ n:a.n*b.d+b.n*a.d, d:a.d*b.d });
const mul = (a,b) => ({ n:a.n*b.n, d:a.d*b.d });
function div(a,b) { requireThat(b.n !== 0n, 'ZERO_DIVISOR'); return { n:a.n*b.d, d:a.d*b.n }; }
function fixed(a, scale = 2, mode = 'HALF_UP') {
    requireThat(a.d > 0n && a.n >= 0n && Number.isInteger(scale) && scale >= 0 && scale <= 18 && ['HALF_UP','CEILING'].includes(mode), 'INVALID_ROUNDING');
    const base = 10n ** BigInt(scale), n = a.n*base;
    let q = n/a.d; const r = n%a.d;
    if ((mode === 'CEILING' && r > 0n) || (mode === 'HALF_UP' && r*2n >= a.d)) q++;
    const s = q.toString().padStart(scale+1,'0'); return scale ? s.slice(0,-scale)+'.'+s.slice(-scale) : s;
}
function equal(a,b) { if (a === null || b === null) return a === b; const x=decimal(a),y=decimal(b); return x.n*y.d === y.n*x.d; }
function positive(v) { return decimal(v).n > 0n; }
function source(row, prefix = '') {
    if (!row) return null;
    const get = key => row[prefix+key];
    return { source:get('source_name'), externalId:get('source_record_id'), sourceUrl:get('source_url'), license:get('license_code'),
        permissionVerified: get('permission_verified') === true || get('permission_verified') === 1,
        updatedAt:get('source_updated_at') ?? null, retrievedAt:get('retrieved_at') ?? null };
}
function validSource(s) {
    if(!s || !s.permissionVerified || !s.retrievedAt || !Number.isFinite(Date.parse(s.retrievedAt)))return false;
    if(![['source',80],['externalId',255],['license',255]].every(([k,n])=>typeof s[k]==='string'&&s[k].trim()&&s[k].length<=n) || ['UNKNOWN','UNVERIFIED'].includes(s.license.toUpperCase()))return false;
    try { const u=new URL(s.sourceUrl);return (u.protocol==='https:'&&u.hostname&&!u.username&&!u.password&&!u.search) || (u.protocol==='urn:'&&/^foodai:authored:[a-z0-9:.-]+$/.test(u.pathname)&&s.license==='USER_AUTHORIZED_ORIGINAL_DRAFT'&&s.source==='FoodAI AI-assisted draft; not kitchen-tested'); }catch(_){return false;}
}
function coverage(values, people, cost = false) {
    const known = values.filter(v => v !== null), missingCount = values.length-known.length;
    const raw = known.length ? known.map(decimal).reduce(add,decimal('0')) : null;
    const subtotal = raw ? fixed(raw,2,cost?'CEILING':'HALF_UP') : null;
    const status = values.length === 0 ? 'EMPTY' : !known.length ? 'UNKNOWN' : missingCount ? 'PARTIAL' : 'COMPLETE';
    const total = status === 'COMPLETE' ? subtotal : status === 'EMPTY' ? '0.00' : null;
    const portionBase = cost ? (subtotal===null?null:decimal(subtotal)) : raw;
    return { status, total, knownSubtotal: status==='EMPTY'?'0.00':subtotal,
        perServing:total===null?null:fixed(div(portionBase??decimal('0'),decimal(people))),
        knownPerServing:status==='EMPTY'?'0.00':portionBase===null?null:fixed(div(portionBase,decimal(people))), missingCount };
}
const dimension = u => ({G:0,KG:0,ML:1,L:1,PIECE:2})[u];
const canonical = (q,u) => mul(decimal(q),decimal(['KG','L'].includes(u)?'1000':'1'));
function estimate(line, people, servings, region, now) {
    requireThat(positive(line.quantity) && positive(people) && positive(servings) && dimension(line.unit) !== undefined, 'INVALID_RECIPE_LINE');
    const quantity = fixed(div(mul(decimal(line.quantity),decimal(people)),decimal(servings)),12,'CEILING');
    const mass = ['G','KG'].includes(line.unit) ? canonical(quantity,line.unit) : null;
    const nutrition = line.nutrition;
    const nutrientValues = {};
    for (const key of ['kcal','proteinG','fatG','carbsG']) {
        const v = nutrition?.[key];
        const matched = mass && nutrition?.state === line.state && ['RAW','COOKED'].includes(line.state) && nutrition?.permissionVerified === true;
        nutrientValues[key] = matched && v != null ? fixed(div(mul(decimal(v),mass),decimal('100')),12) : null;
    }
    const p=line.price; const observed=Date.parse(p?.observedAt); const instant=Date.parse(now);
    const validPrice = p && p.permissionVerified === true && p.referenceOnly === true && p.currency === 'VND' && region && p.region === region &&
        Number.isFinite(observed) && Number.isFinite(instant) && observed <= instant && observed >= instant-7*86400000 && dimension(p.unit) === dimension(line.unit) && positive(p.basisQuantity);
    const cost = validPrice ? fixed(div(mul(canonical(quantity,line.unit),decimal(p.amount)),canonical(p.basisQuantity,p.unit)),18,'CEILING') : null;
    return { quantity, values:{...nutrientValues,costVnd:cost}, priceUsed:!!validPrice };
}
function snapshotRecipes(snapshot) {
    requireThat(snapshot && Array.isArray(snapshot.recipes) && snapshot.recipes.length <= 31 && ['lines','steps','nutrition','prices'].every(k=>Array.isArray(snapshot[k])), 'INVALID_SNAPSHOT');
    const map=new Map();
    for (const r of snapshot.recipes.slice(0,30)) {
        const lines=snapshot.lines.filter(l=>String(l.recipe_id)===String(r.id));
        const steps=snapshot.steps.filter(s=>String(s.recipe_id)===String(r.id)).sort((a,b)=>Number(a.step_number)-Number(b.step_number));
        if (!positive(r.yield_servings) || !validSource(source(r)) || !lines.length || lines.length>100 || !steps.length || steps.length>100 || map.has(r.recipe_key) || new Set(lines.map(l=>l.ingredient_key)).size!==lines.length || lines.some(l=>!validSource(source(l,'i_')))) continue;
        map.set(r.recipe_key,{...r,lines,steps:steps.map(s=>s.instruction)});
    }
    return map;
}
function checkMetric(actual, expected) {
    requireThat(actual?.status===expected.status && actual.missingCount===expected.missingCount, 'METRIC_COVERAGE_MISMATCH');
    for (const key of ['total','knownSubtotal','perServing','knownPerServing']) requireThat(equal(actual[key],expected[key]),'METRIC_VALUE_MISMATCH');
}
function compareMenu(snapshot, response, request) {
    const catalog=snapshotRecipes(snapshot);
    requireThat(Array.isArray(response?.meals), 'INVALID_MENU_RESPONSE');
    if (!response.meals.length) {
        requireThat(['NO_ELIGIBLE_RECIPES','INSUFFICIENT_COST_DATA','INSUFFICIENT_DISTINCT_RECIPES','NO_FEASIBLE_MENU','SEARCH_LIMIT_REACHED'].includes(response.status), 'INVALID_EMPTY_BUSINESS_STATUS');
        if (response.status==='NO_ELIGIBLE_RECIPES') requireThat(catalog.size===0,'ELIGIBLE_CATALOG_NOT_EMPTY');
        return { positiveFlow:false, catalogFingerprint:fingerprint(snapshot) };
    }
    requireThat(response.meals.length===request.mealCount && response.people===request.people && equal(response.budgetVnd,request.budgetVnd), 'MENU_REQUEST_MISMATCH');
    const identities=new Set(), metrics=[];
    for (const [mealIndex,meal] of response.meals.entries()) {
        requireThat(meal.mealNumber===mealIndex+1,'MEAL_NUMBER_MISMATCH');
        requireThat(meal.dishes?.length===(request.dishesPerMeal??1),'DISH_COUNT_MISMATCH');
        for (const dish of meal.dishes) {
            const r=catalog.get(dish.recipeKey); requireThat(r && String(dish.recipeId)===String(r.id),'RECIPE_NOT_IN_SNAPSHOT');
            const identity = r.food_id==null?'recipe:'+r.recipe_key:'food:'+r.food_id;
            requireThat(!identities.has(identity),'DUPLICATE_RECIPE'); identities.add(identity);
            requireThat(dish.title===r.title && equal(dish.servings,request.people) && String(dish.foodId??'')===String(r.food_id??'') && JSON.stringify(dish.steps)===JSON.stringify(r.steps), 'RECIPE_CONTENT_MISMATCH');
            requireThat(JSON.stringify(dish.recipeSource)===JSON.stringify(source(r)), 'RECIPE_PROVENANCE_MISMATCH');
            requireThat(dish.ingredients?.length===r.lines.length,'INGREDIENT_COUNT_MISMATCH');
            const calculated=[];
            for (let i=0;i<r.lines.length;i++) {
                const row=r.lines[i], ingredient=dish.ingredients[i];
                let n=snapshot.nutrition.find(x=>String(x.id)===String(row.nutrition_id));
                let p=snapshot.prices.find(x=>String(x.id)===String(row.price_id));
                if(n && (!validSource(source(n)) || !n.energy_method || ['kcal','protein_g','fat_g','carbs_g'].some(k=>n[k]!=null&&decimal(n[k]).n<0n)))n=null;
                if(p && (!validSource(source(p)) || p.amount==null || decimal(p.amount).n<0n || !positive(p.basis_quantity)))p=null;
                const line={quantity:row.quantity,unit:row.unit_code,state:row.food_state,
                    nutrition:n?{state:n.food_state,permissionVerified:source(n).permissionVerified,kcal:n.kcal,proteinG:n.protein_g,fatG:n.fat_g,carbsG:n.carbs_g}:null,
                    price:p?{amount:p.amount,basisQuantity:p.basis_quantity,unit:p.unit_code,region:p.region_code,currency:p.currency_code,referenceOnly:p.reference_only===1||p.reference_only===true,permissionVerified:source(p).permissionVerified,observedAt:p.observed_at}:null};
                const e=estimate(line,request.people,r.yield_servings,request.region,snapshot.now); calculated.push(e);
                requireThat(ingredient.key===row.ingredient_key && ingredient.name===row.name_vi && ingredient.unit===row.unit_code && ingredient.state===row.food_state && equal(ingredient.quantity,e.quantity),'INGREDIENT_CONTENT_MISMATCH');
                for (const [key,expected] of [['ingredientSource',source(row,'i_')],['nutritionSource',source(n)],['priceSource',e.priceUsed?source(p):null]]) requireThat(JSON.stringify(ingredient[key])===JSON.stringify(expected),'INGREDIENT_PROVENANCE_MISMATCH');
            }
            const result={};
            for (const key of ['kcal','proteinG','fatG','carbsG','costVnd']) { result[key]=coverage(calculated.map(x=>x.values[key]),request.people,key==='costVnd'); checkMetric(dish.estimates?.metrics?.[key],result[key]); }
            metrics.push(result);
        }
    }
    for (const key of ['kcal','proteinG','fatG','carbsG','costVnd']) {
        const subtotal=metrics.some(x=>x[key].knownSubtotal!==null)?fixed(metrics.filter(x=>x[key].knownSubtotal!==null).map(x=>decimal(x[key].knownSubtotal)).reduce(add,decimal('0'))):null;
        const missing=metrics.reduce((sum,x)=>sum+x[key].missingCount,0); const status=missing===0?'COMPLETE':subtotal===null?'UNKNOWN':'PARTIAL';
        const actual=response.estimates?.[key]; requireThat(actual?.status===status && actual.missingIngredientCount===missing && equal(actual.knownSubtotal,subtotal) && equal(actual.total,missing?null:subtotal) && equal(actual.perPersonAllMeals,missing?null:fixed(div(decimal(subtotal),decimal(request.people)))),'TOTAL_MISMATCH');
    }
    const cost=response.estimates.costVnd;
    const overall=Object.values(response.estimates).every(v=>v.status==='COMPLETE')?'COMPLETE':Object.values(response.estimates).some(v=>v.knownSubtotal!==null)?'PARTIAL':'UNKNOWN';
    requireThat(response.dataStatus===overall && response.referenceOnly===true,'INVALID_DATA_STATUS');
    if(cost.status!=='COMPLETE') requireThat(response.status==='UNVERIFIED_COST' && response.budgetStatus==='UNVERIFIED_COST' && request.allowUnverifiedCost===true,'FALSE_BUDGET_GUARANTEE');
    else { requireThat(response.status==='RECOMMENDED' && response.budgetStatus==='WITHIN_ESTIMATED_BUDGET','INVALID_BUDGET_STATUS'); const a=decimal(cost.total),b=decimal(request.budgetVnd); requireThat(a.n*b.d<=b.n*a.d,'BUDGET_EXCEEDED'); }
    return {positiveFlow:true,catalogFingerprint:fingerprint(snapshot)};
}
function checkDrift(before,after) { if(fingerprint(before)!==fingerprint(after)) throw new Blocked('CATALOG_DRIFT'); return true; }
module.exports={decimal,add,mul,div,fixed,equal,source,validSource,coverage,estimate,snapshotRecipes,compareMenu,checkDrift};
