// LOCAL-STORES-01: static catalog only. Never sends the user's position.
function createLocalStores({ fetcher = (...args) => fetch(...args),
    baseUrl = window.location.href, now = () => Date.now() } = {}) {
    const maxBytes = 1024 * 1024;
    const requiredUses = ['STORE_ADDRESS', 'STORE_COORDINATES', 'REDISTRIBUTE', 'DISPLAY'];
    const fail = () => { throw new Error('Catalog cửa hàng chưa hợp lệ hoặc chưa đủ quyền sử dụng.'); };
    const requireValue = value => { if (!value) fail(); };
    const text = (value, max = 200) => {
        requireValue(typeof value === 'string' && value.trim().length > 0 && value.length <= max &&
            !/[\u0000-\u001f\u007f]/.test(value)); return value;
    };
    const id = value => { text(value, 80); requireValue(/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(value)); return value; };
    function https(value) {
        text(value, 2048);
        let url; try { url = new URL(value); } catch { fail(); }
        requireValue(url.protocol === 'https:' && !url.username && !url.password);
        return url.href;
    }
    function timestamp(value, time) {
        requireValue(typeof value === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3})?Z$/.test(value));
        const parsed = Date.parse(value);
        requireValue(Number.isFinite(parsed) && new Date(parsed).toISOString() ===
            (value.length === 20 ? value.replace('Z', '.000Z') : value));
        if (time !== undefined) requireValue(parsed <= time);
        return parsed;
    }
    function point(latitude, longitude) {
        requireValue(typeof latitude === 'number' && Number.isFinite(latitude) && Math.abs(latitude) <= 90 &&
            typeof longitude === 'number' && Number.isFinite(longitude) && Math.abs(longitude) <= 180);
    }
    function freeze(value) {
        if (value && typeof value === 'object') { Object.values(value).forEach(freeze); Object.freeze(value); }
        return value;
    }
    function unique(values, max) {
        requireValue(Array.isArray(values) && values.length <= max);
        const keys = new Set();
        for (const value of values) { requireValue(value && typeof value === 'object'); id(value.id);
            requireValue(!keys.has(value.id)); keys.add(value.id); }
    }
    function validate(input) {
        // JSON cloning rejects aliases and ensures a defensive result for injected callers.
        requireValue(input && typeof input === 'object');
        const serialized = JSON.stringify(input);
        requireValue(new TextEncoder().encode(serialized).byteLength <= maxBytes);
        // Check coordinates before cloning: JSON.stringify would turn NaN into null.
        const value = JSON.parse(serialized), time = now();
        requireValue(Number.isFinite(time) && value.schemaVersion === 1 && value.regionCode === 'DN_PILOT');
        text(value.catalogVersion); const checked = timestamp(value.checkedAt, time);
        unique(value.chains, 200); unique(value.sources, 200); unique(value.stores, 1000);
        for (const chain of value.chains) {
            text(chain.name); requireValue(['CHAIN', 'INDEPENDENT'].includes(chain.kind));
        }
        for (const source of value.sources) {
            text(source.name); https(source.sourceUrl);
            requireValue(timestamp(source.checkedAt, time) <= checked);
            const p = source.permission;
            requireValue(p && p.verified === true);
            text(p.basis, 2000); text(p.attribution, 2000); https(p.evidenceUrl);
            requireValue(Array.isArray(p.allowedUses) && requiredUses.every(use => p.allowedUses.includes(use)));
            if (p.validUntil === null) text(p.durationBasis, 2000);
            else requireValue(timestamp(p.validUntil) > time && timestamp(p.validUntil) > timestamp(source.checkedAt));
        }
        for (const store of value.stores) {
            id(store.chainId); requireValue(value.chains.some(chain => chain.id === store.chainId));
            text(store.name); text(store.address, 500); point(store.latitude, store.longitude);
            requireValue(store.regionCode === 'DN_PILOT' && ['SUPERMARKET', 'FOOD_STORE'].includes(store.type));
            const inspected = timestamp(store.checkedAt, time);
            requireValue(inspected <= checked && store.provenance);
            https(store.provenance.regionEvidenceUrl);
            for (const field of ['addressSourceId', 'coordinatesSourceId']) {
                id(store.provenance[field]);
                const source = value.sources.find(s => s.id === store.provenance[field]);
                requireValue(source && inspected <= timestamp(source.checkedAt));
            }
        }
        return freeze(value);
    }
    function distance(lat1, lon1, lat2, lon2) {
        point(lat1, lon1); point(lat2, lon2);
        const rad = angle => angle * Math.PI / 180;
        const a = Math.sin(rad(lat2 - lat1) / 2) ** 2 + Math.cos(rad(lat1)) * Math.cos(rad(lat2)) * Math.sin(rad(lon2 - lon1) / 2) ** 2;
        return 6371000 * 2 * Math.asin(Math.sqrt(Math.max(0, Math.min(1, a))));
    }
    function search(input, { latitude, longitude, radiusMeters, category = 'all', mode = 'grocery', chainId = null }) {
        point(latitude, longitude);
        if (chainId !== null) id(chainId);
        requireValue(mode === 'grocery' && [500, 1000, 1500, 3000, 5000].includes(radiusMeters) && ['all', 'supermarket', 'food'].includes(category));
        const catalog = validate(input); // Recheck permission expiry on every use.
        const places = catalog.stores.filter(s => (chainId === null || s.chainId === chainId) && (category === 'all' || s.type === (category === 'supermarket' ? 'SUPERMARKET' : 'FOOD_STORE')))
            .map(s => ({ ...s, chain: catalog.chains.find(c => c.id === s.chainId),
                sources: [...new Set([s.provenance.addressSourceId, s.provenance.coordinatesSourceId])].map(key => catalog.sources.find(source => source.id === key)),
                categories: [s.type === 'SUPERMARKET' ? 'commercial.supermarket' : 'commercial.food_and_drink'],
                distanceMeters: distance(latitude, longitude, s.latitude, s.longitude) }))
            .filter(s => s.distanceMeters <= radiusMeters)
            .sort((a, b) => a.distanceMeters - b.distanceMeters || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0)).slice(0, 20);
        const expiries = catalog.sources.map(s => s.permission.validUntil).filter(v => v !== null).map(v => timestamp(v));
        return freeze({ places, provider: 'LOCAL_CATALOG', distanceType: 'STRAIGHT_LINE', limit: 20,
            catalogVersion: catalog.catalogVersion, checkedAt: catalog.checkedAt,
            validUntil: expiries.length ? Math.min(...expiries) : null });
    }
    async function load(signal) {
        const url = new URL('data/local-stores.v1.json', baseUrl);
        requireValue(url.origin === new URL(baseUrl).origin);
        let response;
        try { response = await fetcher(url.href, { signal, redirect: 'error', credentials: 'omit', referrerPolicy: 'no-referrer' }); }
        catch (error) { if (signal?.aborted) throw error; throw new Error('Chưa tải được catalog cửa hàng. Hãy thử lại.'); }
        requireValue(!signal?.aborted && response.ok && !response.redirected && response.url === url.href);
        const reader = response.body?.getReader(); requireValue(reader);
        const chunks = []; let length = 0;
        try {
            while (true) {
                if (signal?.aborted) throw new Error('Đã hủy tải catalog.');
                const { value, done } = await reader.read(); if (done) break;
                length += value.byteLength;
                if (length > maxBytes) { await reader.cancel(); fail(); }
                chunks.push(value);
            }
        } finally { reader.releaseLock(); }
        requireValue(!signal?.aborted);
        const bytes = new Uint8Array(length); let offset = 0;
        for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
        let input; try { input = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(bytes)); }
        catch { fail(); }
        return validate(input);
    }
    return Object.freeze({ validate, distance, search, load,
        async request(body, signal) { return search(await load(signal), body); } });
}

window.FoodAILocalStores = createLocalStores();
