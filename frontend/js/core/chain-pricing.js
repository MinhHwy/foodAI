// FC01 opt-in state is memory-only. No GPS, source fetches, price arithmetic or provider calls.
function createChainPricing({ request = (path, options) => apiFetch(path, options), token = () => getToken() } = {}) {
    const version = 'FC01_CHAIN_V1', region = 'DN_PILOT';
    let registry = [], registryStatus = 'idle', status = 'idle', error = '', comparison = null;
    let channel = 'RETAIL', controller = null, revision = 0;
    const listeners = new Set(), copy = value => JSON.parse(JSON.stringify(value));
    const id = v => typeof v === 'string' && /^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/.test(v);
    const hash = v => typeof v === 'string' && /^[0-9a-f]{64}$/.test(v);
    const channels = v => ['RETAIL', 'ONLINE'].includes(v);
    const integer = v => Number.isSafeInteger(v) && v >= 0;
    const finite = v => typeof v === 'number' && Number.isFinite(v) && v >= 0;
    const instant = v => typeof v === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z$/.test(v) && Number.isFinite(Date.parse(v)) && new Date(Date.parse(v)).toISOString().slice(0,19) === v.slice(0,19);
    const safeUrl = v => { try { const u = new URL(v); return typeof v === 'string' && v.length <= 2048 && !/[\u0000-\u0020\u007f]/.test(v) && u.protocol === 'https:' && !u.username && !u.password; } catch { return false; } };
    const chain = c => c && id(c.id) && typeof c.name === 'string' && c.name.trim() && c.name.length <= 200;
    const snapshot = () => copy({ registry, registryStatus, channel, status, error, comparison });
    const notify = () => listeners.forEach(fn => fn(snapshot()));
    function abort() { revision++; controller?.abort(); controller = null; }
    function newMenu() { abort(); comparison = null; status = 'idle'; error = ''; }
    function clear() { newMenu(); registry = []; registryStatus = 'idle'; channel = 'RETAIL'; }
    const requireValue = value => { if (!value) throw new Error('Unsupported chain pricing response'); };
    function scope(s, expectedChannel) {
        return s && s.type === 'CHAIN_REFERENCE' && s.region === region && s.channel === expectedChannel &&
            ['CHAIN_PUBLICATION', 'REGIONAL_PUBLICATION', 'BRANCH_PUBLICATION', 'ONLINE_STOREFRONT'].includes(s.observationScope) &&
            (s.originBranchRef === null || typeof s.originBranchRef === 'string' && s.originBranchRef.trim() && s.originBranchRef.length <= 200) &&
            (s.observationScope !== 'BRANCH_PUBLICATION' || s.originBranchRef !== null) && safeUrl(s.evidenceUrl) && hash(s.evidenceSha256) &&
            typeof s.basisOfUse === 'string' && s.basisOfUse.trim() && s.basisOfUse.length <= 2000 && s.branchApplicability === 'UNVERIFIED' && s.priceUniformity === 'NOT_ASSERTED';
    }
    function source(s) { return s && s.permissionVerified === true && ['source', 'externalId', 'license'].every(k => typeof s[k] === 'string' && s[k].trim()) && !['UNKNOWN', 'UNVERIFIED'].includes(s.license) && safeUrl(s.sourceUrl); }
    function price(p, chainId, expectedChannel, evaluatedAt) {
        if (!p || p.quality !== 'ESTIMATED' || !Array.isArray(p.reasonCodes) || !p.reasonCodes.every(x => typeof x === 'string') || !validRecommendationCost(p.cost)) return false;
        if (p.eligibility !== 'ELIGIBLE') return ['MISSING','STALE','EXPIRED','FUTURE','REGION_MISMATCH','UNKNOWN_BASIS','UNIT_MISMATCH','SOURCE_UNAPPROVED','CONDITIONAL_PRICE'].includes(p.eligibility) && p.unitPrice === null && p.cost.status === 'UNKNOWN';
        const u = p.unitPrice;
        return u && p.cost.status === 'COMPLETE' && ['PURCHASE_MASS_ESTIMATE', 'EDIBLE_MASS_REFERENCE'].includes(p.basis) &&
            u.chainId === chainId && scope(u.priceScope, expectedChannel) && ['POINT', 'RANGE'].includes(u.kind) &&
            finite(u.lower) && finite(u.upper) && u.lower <= u.upper && (u.kind === 'POINT') === (u.lower === u.upper) &&
            finite(u.basisQuantity) && u.basisQuantity > 0 && ['G','KG','ML','L'].includes(u.unit) && u.currency === 'VND' && u.region === region &&
            u.referenceOnly === true && instant(u.observedAt) && Date.parse(u.observedAt) <= Date.parse(evaluatedAt) &&
            Date.parse(u.observedAt) >= Date.parse(evaluatedAt) - 7 * 86400000 &&
            (u.validUntil === null || instant(u.validUntil) && Date.parse(u.validUntil) > Date.parse(evaluatedAt)) &&
            Array.isArray(u.sources) && u.sources.length > 0 && u.sources.every(source);
    }
    function generation(r, expected = null) {
        const p = r?.pricing;
        if (r?.pricingVersion !== version || !p || !chain(p.chain) || !channels(p.priceChannel) || r.region !== region ||
            p.priceScopeType !== 'CHAIN_REFERENCE' || p.referenceOnly !== true || p.branchApplicability !== 'UNVERIFIED' ||
            p.comparisonSupported !== true || !instant(p.evaluatedAt) || !Array.isArray(r.meals) ||
            (r.meals.length ? !hash(p.menuContextHash) : p.menuContextHash !== null)) return false;
        if (expected && (p.chain.id !== expected.chainId || p.priceChannel !== expected.priceChannel || r.people !== expected.people || r.region !== expected.region)) return false;
        return r.meals.every(m => m.dishes.every(d => d.ingredients.every(i => price(i.pricing, p.chain.id, p.priceChannel, p.evaluatedAt))));
    }
    function context(menu) { return menu.meals.map(m => ({ mealNumber: m.mealNumber, dishes: m.dishes.map(d => ({ recipeId: d.recipeId, recipeKey: d.recipeKey, title: d.title, servings: d.servings, steps: d.steps, recipeSource: d.recipeSource,
        ingredients: d.ingredients.map(i => ({ key: i.key, name: i.name, state: i.state, quantity: i.quantity, unit: i.unit, ingredientSource: i.ingredientSource, nutritionSource: i.nutritionSource })) })) })); }
    function canonical(v) { return v && typeof v === 'object' ? Array.isArray(v) ? v.map(canonical) : Object.fromEntries(Object.keys(v).sort().map(k => [k, canonical(v[k])])) : v; }
    function validateComparison(r, menu, ids, expectedChannel) {
        requireValue(r?.pricingVersion === version && r.menuContextHash === menu.pricing.menuContextHash && r.people === menu.people && r.region === region && r.priceChannel === expectedChannel &&
            r.budgetVnd === menu.budgetVnd && r.currency === 'VND' && r.quality === 'ESTIMATED' && r.referenceOnly === true && r.branchApplicability === 'UNVERIFIED' && instant(r.evaluatedAt));
        requireValue(Array.isArray(r.menu) && JSON.stringify(canonical(context({ meals: r.menu }))) === JSON.stringify(canonical(context(menu))));
        const count = menu.meals.flatMap(m => m.dishes.flatMap(d => d.ingredients)).length;
        const keys = menu.meals.flatMap(m => m.dishes.flatMap(d => d.ingredients.map((i, n) => [m.mealNumber, d.recipeId, n, i.key, i.state, i.quantity, i.unit])));
        requireValue(Array.isArray(r.chainResults) && JSON.stringify(r.chainResults.map(c => c.chain?.id)) === JSON.stringify([...ids].sort()));
        for (const c of r.chainResults) {
            requireValue(chain(c.chain) && c.priceScopeType === 'CHAIN_REFERENCE' && validRecommendationCost(c.menuCost) && c.budgetAssessment?.guaranteed === false && c.budgetAssessment.budgetVnd === menu.budgetVnd &&
                Array.isArray(c.shoppingScopes) && c.shoppingScopes.length === menu.meals.length + 1 && Array.isArray(c.lines) && c.lines.length === count && c.coverage?.totalLineCount === count &&
                integer(c.coverage.eligibleLineCount) && integer(c.coverage.missingLineCount) && c.coverage.eligibleLineCount + c.coverage.missingLineCount === count);
            requireValue(JSON.stringify(c.lines.map(l => [l.mealNumber, l.recipeId, l.lineIndex, l.ingredientKey, l.state, l.quantity, l.unit])) === JSON.stringify(keys));
            requireValue(c.lines.every(l => price(l.pricing, c.chain.id, expectedChannel, r.evaluatedAt)) && c.lines.filter(l => l.pricing.eligibility === 'ELIGIBLE').length === c.coverage.eligibleLineCount);
            const assessment = c.menuCost.status !== 'COMPLETE' ? 'UNVERIFIED_COST' : c.menuCost.upper <= menu.budgetVnd ? 'WITHIN_REFERENCE_BUDGET' : c.menuCost.lower > menu.budgetVnd ? 'OVER_REFERENCE_BUDGET' : 'UNCERTAIN_RANGE';
            requireValue(c.budgetAssessment.status === assessment && (c.menuCost.status === 'COMPLETE') === (c.coverage.missingLineCount === 0));
            const scopeKeys = new Set(), refs = new Map();
            menu.meals.forEach(m => m.dishes.forEach(d => d.ingredients.forEach((i,n) => refs.set(JSON.stringify([m.mealNumber,d.recipeKey,n]), {i, line:c.lines.find(l=>l.mealNumber===m.mealNumber&&l.recipeId===d.recipeId&&l.lineIndex===n)}))));
            for (const s of c.shoppingScopes) {
                const key=JSON.stringify([s.scope,s.mealNumber]), seen=new Set();
                requireValue(['ALL_MENU','MEAL'].includes(s.scope) && !scopeKeys.has(key) && (s.scope==='ALL_MENU'?s.mealNumber===null:menu.meals.some(m=>m.mealNumber===s.mealNumber)) && validRecommendationCost(s.cost) && Array.isArray(s.rows));scopeKeys.add(key);
                for (const row of s.rows) {
                    requireValue(validRecommendationCost(row.cost) && finite(row.quantity) && row.quantity>0 && Array.isArray(row.sourceRefs) && row.sourceRefs.every(source) && Array.isArray(row.contributingLines) && row.contributingLines.length>0);
                    for (const ref of row.contributingLines) {
                        const refKey=JSON.stringify([ref.mealNumber,ref.recipeKey,ref.lineIndex]), value=refs.get(refKey);
                        requireValue(value && !seen.has(refKey) && (s.scope==='ALL_MENU'||ref.mealNumber===s.mealNumber) && value.i.key===row.ingredientKey && value.i.state===row.state && value.line.pricing.basis===row.basis && row.cost.basis===row.basis && row.unit===({KG:'G',L:'ML'}[value.i.unit]||value.i.unit));seen.add(refKey);
                        requireValue(JSON.stringify(canonical(row.sourceRefs))===JSON.stringify(canonical(value.line.pricing.unitPrice?.sources||[])));
                    }
                }
                const expected=[...refs.keys()].filter(k=>s.scope==='ALL_MENU'||JSON.parse(k)[0]===s.mealNumber);
                requireValue(seen.size===expected.length && expected.every(k=>seen.has(k)));
            }
            requireValue(scopeKeys.has(JSON.stringify(['ALL_MENU',null])));
        }
        const a = r.comparison, complete = r.chainResults.filter(c => c.menuCost.status === 'COMPLETE').map(c => c.chain.id);
        requireValue(a && ['DETERMINATE','OVERLAPPING_RANGES','INSUFFICIENT_DATA','BASIS_MISMATCH','SINGLE_CHAIN'].includes(a.status) &&
            JSON.stringify(a.completeChainIds) === JSON.stringify(complete) && Array.isArray(a.dominance));
        const sameBasis = r.chainResults.every(c => c.lines.every((l,n) => l.pricing.basis === r.chainResults[0].lines[n].pricing.basis));
        const edges = complete.length === ids.length && sameBasis ? r.chainResults.flatMap(c => r.chainResults.filter(b => b !== c && c.menuCost.upper < b.menuCost.lower).map(b => ({cheaperChainId:c.chain.id,otherChainId:b.chain.id}))) : [];
        const winnerId = r.chainResults.find(c => edges.filter(e => e.cheaperChainId === c.chain.id).length === ids.length - 1)?.chain.id;
        const expectedStatus = ids.length === 1 ? 'SINGLE_CHAIN' : complete.length !== ids.length ? 'INSUFFICIENT_DATA' : !sameBasis ? 'BASIS_MISMATCH' : winnerId ? 'DETERMINATE' : 'OVERLAPPING_RANGES';
        requireValue(a.status === expectedStatus && JSON.stringify(canonical(a.dominance)) === JSON.stringify(canonical(ids.length === 1 ? [] : edges)));
        if (a.status === 'DETERMINATE') {
            const winner = r.chainResults.find(c => c.chain.id === a.cheapestChainId);
            requireValue(winner && complete.length === ids.length && ids.length > 1 && r.chainResults.every(c => c === winner || winner.menuCost.upper < c.menuCost.lower));
        } else requireValue(a.cheapestChainId === null);
        if (a.status === 'INSUFFICIENT_DATA' || a.status === 'BASIS_MISMATCH') requireValue(a.dominance.length === 0);
        return true;
    }
    async function loadRegistry(nextChannel = 'RETAIL') {
        requireValue(channels(nextChannel)); newMenu(); channel = nextChannel; registry = []; registryStatus = 'loading';
        const ticket = revision, owner = token(); controller = new AbortController(); const active = controller; notify();
        try {
            const r = await request(`/api/v1/recommendations/chains?region=${region}&priceChannel=${channel}`, { signal: active.signal });
            if (ticket !== revision || owner !== token()) return false;
            requireValue(r?.pricingVersion === version && r.region === region && r.priceChannel === channel && instant(r.evaluatedAt) && Array.isArray(r.chains) && r.chains.length <= 100);
            const seen = new Set(); for (const c of r.chains) { requireValue(chain(c) && !seen.has(c.id) && integer(c.eligiblePriceCount) && c.hasEligiblePrices === (c.eligiblePriceCount > 0)); seen.add(c.id); }
            requireValue(JSON.stringify(r.chains.map(c => c.id)) === JSON.stringify(r.chains.map(c => c.id).sort()));
            registry = copy(r.chains); registryStatus = registry.length ? 'success' : 'empty'; return true;
        } catch (e) { if (ticket !== revision || active.signal.aborted) return false; registryStatus = 'error'; error = e.status === 503 ? 'Giá theo chuỗi chưa sẵn sàng; bạn vẫn có thể dùng chế độ giá cũ.' : 'Chưa tải được danh sách chuỗi hợp lệ.'; return false; }
        finally { if (ticket === revision) { controller = null; notify(); } }
    }
    async function compare(menu, ids) {
        requireValue(generation(menu) && menu.meals.length && Array.isArray(ids) && ids.length >= 1 && ids.length <= 5 && new Set(ids).size === ids.length && ids.every(c => registry.some(s => s.id === c)));
        abort(); const ticket = revision, owner = token(), original = copy(menu), selectedChannel = channel;
        controller = new AbortController(); const active = controller; status = 'loading'; comparison = null; error = ''; notify();
        const body = { pricingVersion: version, menuContextHash: original.pricing.menuContextHash, people: original.people, region, priceChannel: selectedChannel, budgetVnd: original.budgetVnd,
            chainIds: ids, meals: original.meals.map(m => ({ mealNumber: m.mealNumber, dishes: m.dishes.map(d => ({ recipeId: d.recipeId })) })) };
        try {
            const r = await request('/api/v1/recommendations/menus/compare-chains', { method: 'POST', body, signal: active.signal });
            if (ticket !== revision || owner !== token()) return false;
            validateComparison(r, original, ids, selectedChannel); comparison = copy(r); status = 'success'; return true;
        } catch (e) { if (ticket !== revision || active.signal.aborted) return false; status = 'error'; error = e.status === 409 ? 'Thực đơn đã thay đổi. Hãy tạo và chọn lại thực đơn.' : e.status === 503 ? 'Giá theo chuỗi chưa sẵn sàng.' : 'Phản hồi so sánh không hợp lệ hoặc chưa được hỗ trợ.'; return false; }
        finally { if (ticket === revision) { controller = null; notify(); } }
    }
    function forStores(menu, chainId) {
        requireValue(comparison && comparison.menuContextHash === menu.pricing?.menuContextHash); const c = comparison.chainResults.find(c => c.chain.id === chainId); requireValue(c);
        const result = copy(menu), unknownMetric = { status: 'UNKNOWN', total: null };
        for (const m of result.meals) for (const d of m.dishes) {
            d.pricing = null; if (d.estimates?.metrics) d.estimates.metrics.costVnd = unknownMetric;
            d.ingredients.forEach((i, n) => { const line = c.lines.find(l => l.mealNumber === m.mealNumber && l.recipeId === d.recipeId && l.lineIndex === n); i.pricing = copy(line.pricing); i.priceSource = line.pricing.unitPrice?.sources?.[0] ?? null; });
        }
        result.estimates = { ...result.estimates, costVnd: unknownMetric };
        result.pricing = { currency: 'VND', quality: 'ESTIMATED', evaluatedAt: comparison.evaluatedAt, menuCost: c.menuCost, budgetAssessment: c.budgetAssessment, shoppingScopes: c.shoppingScopes,
            chain: c.chain, priceChannel: comparison.priceChannel, priceScopeType: 'CHAIN_REFERENCE', referenceOnly: true, menuContextHash: comparison.menuContextHash, comparisonSupported: true, branchApplicability: 'UNVERIFIED' };
        result.status = c.budgetAssessment.status === 'WITHIN_REFERENCE_BUDGET' ? 'RECOMMENDED' : 'UNVERIFIED_COST';
        result.budgetStatus = result.status === 'RECOMMENDED' ? 'WITHIN_ESTIMATED_BUDGET' : 'UNVERIFIED_COST';
        return result; // Projection for shopping only, never advertised as a generated API response.
    }
    return Object.freeze({ getSnapshot: snapshot, loadRegistry, compare, generation, validateComparison, forStores, newMenu, clear,
        subscribe(fn) { listeners.add(fn); return () => listeners.delete(fn); } });
}
window.FoodAIChainPricing = createChainPricing();
