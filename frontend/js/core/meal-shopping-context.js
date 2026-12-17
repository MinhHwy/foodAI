// Recipe context only: no tokens, coordinates, POIs, storage or network.
function createMealShoppingContext() {
    let revision = 0, meals = [], selectedIndex = null, notices = [], dataStatus = 'UNKNOWN';
    let shoppingScope = 'all', menuInfo = null;
    const copy = value => JSON.parse(JSON.stringify(value));
    const source = value => {
        if (value == null) return null;
        if (typeof value !== 'object' || Array.isArray(value)) throw new Error('Invalid source');
        const result = {};
        for (const key of ['source', 'externalId', 'sourceUrl', 'license', 'updatedAt', 'retrievedAt']) {
            if (value[key] != null && typeof value[key] !== 'string') throw new Error('Invalid source');
            result[key] = value[key] ?? null;
        }
        result.permissionVerified = value.permissionVerified === true;
        return result;
    };
    function dish(value) {
        if (!value || typeof value.title !== 'string' || !value.title.trim() ||
            !Number.isFinite(value.servings) || value.servings <= 0 || !Array.isArray(value.ingredients) || !value.ingredients.length)
            throw new Error('Invalid dish');
        const metrics = {};
        for (const key of ['kcal', 'proteinG', 'fatG', 'carbsG', 'costVnd']) {
            const m = value.estimates?.metrics?.[key];
            if (m == null) continue;
            if (!['EMPTY', 'COMPLETE', 'PARTIAL', 'UNKNOWN'].includes(m.status) ||
                (m.total == null ? m.status === 'COMPLETE' : m.status !== 'COMPLETE' || !Number.isFinite(m.total) || m.total < 0))
                throw new Error('Invalid metric');
            metrics[key] = {status: m.status, total: m.total ?? null};
            if (m.knownSubtotal != null) {
                if (!['PARTIAL','COMPLETE','EMPTY'].includes(m.status) || typeof m.knownSubtotal !== 'number' || !Number.isFinite(m.knownSubtotal) || m.knownSubtotal < 0) throw new Error('Invalid subtotal');
                metrics[key].knownSubtotal = m.knownSubtotal;
            }
        }
        return { title: value.title, recipeKey: value.recipeKey ?? null, pricing: value.pricing == null ? null : copy(value.pricing), servings: value.servings, recipeSource: source(value.recipeSource), metrics,
            ingredients: value.ingredients.map(i => {
                if (!i || typeof i.key !== 'string' || !i.key.trim() || typeof i.name !== 'string' || !i.name.trim() || !Number.isFinite(i.quantity) || i.quantity <= 0 ||
                    !['G', 'KG', 'ML', 'L', 'PIECE'].includes(i.unit) || !['RAW', 'COOKED', 'UNKNOWN'].includes(i.state))
                    throw new Error('Invalid ingredient');
                return { key: i.key, name: i.name, quantity: i.quantity, unit: i.unit, state: i.state,
                    ingredientSource: source(i.ingredientSource), nutritionSource: source(i.nutritionSource), priceSource: source(i.priceSource), pricing:i.pricing == null ? null : copy(i.pricing) };
            }) };
    }
    function clear() { revision++; meals = []; selectedIndex = null; notices = []; dataStatus = 'UNKNOWN'; shoppingScope = 'all'; menuInfo = null; }
    // Exact decimal arithmetic on the finite Numbers received, not on unavailable original JSON digits.
    function decimal(value, factor) {
        const [mantissa, exponent = '0'] = String(value).toLowerCase().split('e');
        const [whole, fraction = ''] = mantissa.split('.');
        let n = BigInt(whole + fraction) * BigInt(factor), scale = fraction.length - Number(exponent);
        if (scale < 0) { n *= 10n ** BigInt(-scale); scale = 0; }
        return { n, scale };
    }
    function plus(a, b) {
        const scale = Math.max(a.scale, b.scale);
        return { n: a.n * 10n ** BigInt(scale - a.scale) + b.n * 10n ** BigInt(scale - b.scale), scale };
    }
    function decimalText(value) {
        const digits = value.n.toString().padStart(value.scale + 1, '0');
        if (!value.scale) return digits;
        const fraction = digits.slice(-value.scale).replace(/0+$/, '');
        return digits.slice(0, -value.scale) + (fraction ? '.' + fraction : '');
    }
    function shoppingSnapshot() {
        const groups = new Map(), variants = new Map();
        meals.forEach((meal, mealIndex) => {
            if (shoppingScope === 'meal' && mealIndex !== selectedIndex) return;
            meal.dishes.forEach((d, dishIndex) => d.ingredients.forEach((i, ingredientIndex) => {
                const unit = ['G','KG'].includes(i.unit) ? 'G' : ['ML','L'].includes(i.unit) ? 'ML' : 'PIECE';
                const base = JSON.stringify([i.key, i.state, unit]);
                const signature = JSON.stringify([i.name, i.ingredientSource, i.nutritionSource, i.priceSource, i.pricing?.basis, i.pricing?.unitPrice]);
                if (!variants.has(base)) variants.set(base, new Set());
                variants.get(base).add(signature);
                const key = JSON.stringify([base, signature]);
                if (!groups.has(key)) groups.set(key, {base, key:i.key, name:i.name, state:i.state, unit, sum:{n:0n,scale:0}, contributors:[]});
                const row = groups.get(key);
                row.sum = plus(row.sum, decimal(i.quantity, ['KG','L'].includes(i.unit) ? 1000 : 1));
                row.contributors.push({mealIndex, mealNumber:meal.mealNumber, dishIndex, ingredientIndex,
                    dishTitle:d.title, quantity:i.quantity, unit:i.unit, recipeSource:d.recipeSource,
                    ingredientSource:i.ingredientSource, nutritionSource:i.nutritionSource, priceSource:i.priceSource});
            }));
        });
        const rows = [...groups.values()].map(row => ({key:row.key,name:row.name,state:row.state,unit:row.unit,
            quantity:decimalText(row.sum), conflict:variants.get(row.base).size > 1, contributors:row.contributors}));
        return copy({revision, scope:shoppingScope, selectedIndex, mealCount:meals.length,
            scopedMealCount:shoppingScope === 'all' ? meals.length : selectedIndex == null ? 0 : 1,
            rows, menuInfo, notices, dataStatus, serverPricing:menuInfo?.pricing?.shoppingScopes?.find(s=>shoppingScope === 'all' ? s.scope === 'ALL_MENU' : s.scope === 'MEAL' && s.mealNumber === meals[selectedIndex]?.mealNumber) ?? null});
    }
    return Object.freeze({
        clear,
        replaceResult(result) {
            clear();
            try {
                if (result?.pricingVersion != null && (!['REC04_V1','FC01_CHAIN_V1'].includes(result.pricingVersion) || result.pricing?.quality !== 'ESTIMATED' || !Array.isArray(result.pricing.shoppingScopes))) throw new Error('Unsupported pricing context');
                if (result?.pricingVersion === 'FC01_CHAIN_V1' && (!/^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/.test(result.pricing.chain?.id || '') || !/^[0-9a-f]{64}$/.test(result.pricing.menuContextHash || '') || result.pricing.referenceOnly !== true || result.pricing.branchApplicability !== 'UNVERIFIED')) throw new Error('Invalid chain context');
                if (!['RECOMMENDED', 'UNVERIFIED_COST'].includes(result?.status) || !Array.isArray(result.meals) || !result.meals.length) return false;
                const next = result.meals.map(meal => {
                    if (!Number.isInteger(meal?.mealNumber) || meal.mealNumber <= 0 || !Array.isArray(meal.dishes) || !meal.dishes.length)
                        throw new Error('Invalid meal');
                    return { mealNumber: meal.mealNumber, pricing: meal.pricing == null ? null : copy(meal.pricing), dishes: meal.dishes.map(dish) };
                });
                meals = next;
                const metrics = {};
                for (const key of ['kcal','proteinG','fatG','carbsG','costVnd']) {
                    const m = result.estimates?.[key];
                    if (m == null) continue;
                    if (!['EMPTY','COMPLETE','PARTIAL','UNKNOWN'].includes(m.status) ||
                        (m.total == null ? m.status === 'COMPLETE' : m.status !== 'COMPLETE' || !Number.isFinite(m.total) || m.total < 0))
                        throw new Error('Invalid menu metric');
                    metrics[key] = {status:m.status,total:m.total ?? null};
                    if (m.knownSubtotal != null) {
                        if (!['PARTIAL','COMPLETE','EMPTY'].includes(m.status) || typeof m.knownSubtotal !== 'number' || !Number.isFinite(m.knownSubtotal) || m.knownSubtotal < 0) throw new Error('Invalid subtotal');
                        metrics[key].knownSubtotal = m.knownSubtotal;
                    }
                }
                menuInfo = {people:Number.isInteger(result.people) && result.people >= 1 && result.people <= 20 ? result.people : null,
                    mealCount:Number.isInteger(result.mealCount) && result.mealCount >= 1 && result.mealCount <= 7 ? result.mealCount : null,
                    region:typeof result.region === 'string' ? result.region : null, pricing:['REC04_V1','FC01_CHAIN_V1'].includes(result.pricingVersion) && result.pricing ? copy(result.pricing) : null,
                    status:result.status,budgetStatus:typeof result.budgetStatus === 'string' ? result.budgetStatus : null,metrics};
                notices = Array.isArray(result.notices) ? result.notices.filter(n => typeof n === 'string') : [];
                dataStatus = ['COMPLETE', 'PARTIAL', 'UNKNOWN'].includes(result.dataStatus) ? result.dataStatus : 'UNKNOWN';
                return true;
            } catch (_) {
                // Invalid data leaves an empty context, never a partial/stale selection.
                clear(); return false;
            }
        },
        select(expectedRevision, index) {
            if (expectedRevision !== revision || !Number.isInteger(index) || index < 0 || index >= meals.length) return false;
            selectedIndex = index; shoppingScope = 'meal'; return true;
        },
        setShoppingScope(expectedRevision, scope) {
            if (expectedRevision !== revision || !meals.length || !['all','meal'].includes(scope) ||
                (scope === 'meal' && selectedIndex == null)) return false;
            shoppingScope = scope; return true;
        },
        getShoppingSnapshot: shoppingSnapshot,
        getSnapshot() {
            return copy({ revision, mealCount: meals.length, selectedIndex, meal: selectedIndex == null ? null : meals[selectedIndex], notices, dataStatus });
        }
    });
}
if (typeof module !== 'undefined' && module.exports) module.exports = { createMealShoppingContext };
if (typeof window !== 'undefined') window.FoodAIMealShopping = createMealShoppingContext();
