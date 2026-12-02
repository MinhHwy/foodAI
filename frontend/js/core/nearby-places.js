// Consent and POI state are memory-only. No automatic provider searches or persistent cache.
function createNearbyPlaces({ location = window.FoodAILocation,
    request = async (body, signal) => {
        if (body.mode === 'grocery') {
            if (!window.FoodAILocalStores) throw new Error('Catalog cửa hàng chưa khả dụng.');
            const localResult = await window.FoodAILocalStores.request(body, signal);
            if (localResult?.places?.length || body.chainId != null || body.consent !== true || typeof apiFetch !== 'function') {
                return localResult;
            }
            try {
                const remoteResult = await apiFetch('/api/v1/places/nearby', { method: 'POST', body, signal, timeoutMs: 9000 });
                if (Array.isArray(remoteResult?.places) && remoteResult.places.length > 0) {
                    return remoteResult;
                }
            } catch (err) {
                if (signal?.aborted) throw err;
            }
            return localResult;
        }
        return apiFetch('/api/v1/places/nearby', { method: 'POST', body, signal, timeoutMs: 9000 });
    }, now = () => Date.now(), setTimer = (fn, ms) => setTimeout(fn, ms),
    cancelTimer = id => clearTimeout(id) } = {}) {
    let consent = false, mode = 'grocery', category = 'all', radiusMeters = 1500, chainId = null;
    let status = 'idle', places = [], error = null, selectedId = null, controller = null, generation = 0;
    let validUntil = null, expiryTimer = null, catalog = null;
    const listeners = new Set();
    const snapshot = () => {
        if (validUntil !== null && now() >= validUntil) expire();
        return Object.freeze({ consent, mode, category, radiusMeters, chainId, status, places, error, selectedId, catalog });
    };
    const notify = () => listeners.forEach(fn => fn(snapshot()));
    function invalidate(revoke = false) {
        if (expiryTimer !== null) cancelTimer(expiryTimer);
        expiryTimer = null; validUntil = null; catalog = null;
        generation++; controller?.abort(); controller = null;
        status = 'idle'; places = []; error = null; selectedId = null;
        if (revoke) consent = false;
    }
    function expire() {
        invalidate(); status = 'error'; error = 'Quyền sử dụng catalog đã hết hạn. Hãy thử lại sau khi dữ liệu được kiểm tra.';
    }
    function scheduleExpiry() {
        if (validUntil === null) return;
        expiryTimer = setTimer(() => {
            expiryTimer = null;
            if (now() >= validUntil) { expire(); notify(); }
            else scheduleExpiry();
        }, Math.min(2147483647, Math.max(0, validUntil - now())));
    }
    location.subscribe(() => { invalidate(true); notify(); });
    function setConsent(value) {
        invalidate(true);
        consent = value === true && location.getSnapshot().status === 'success' && !!location.getSnapshot().position;
        notify();
    }
    function setFilters(next) {
        const selectedMode = next.mode ?? mode;
        const valid = selectedMode === 'grocery' ? ['all', 'supermarket', 'food'] :
            selectedMode === 'restaurant' ? ['all', 'restaurant', 'cafe', 'fast_food'] : [];
        const selectedCategory = next.category ?? (selectedMode === mode ? category : 'all');
        const radius = Number(next.radiusMeters ?? radiusMeters);
        const selectedChain = selectedMode === 'restaurant' ? null : Object.hasOwn(next, 'chainId') ? next.chainId : chainId;
        if (selectedChain !== null && (typeof selectedChain !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$/.test(selectedChain))) return false;
        if (!valid.includes(selectedCategory) || ![500, 1000, 1500, 3000, 5000].includes(radius)) return false;
        const modeChanged = selectedMode !== mode;
        invalidate(modeChanged); mode = selectedMode; category = selectedCategory; radiusMeters = radius; chainId = selectedChain;
        if (modeChanged) window.FoodAINearbyMap?.destroy();
        notify(); return true;
    }
    async function search({ userInitiated = false } = {}) {
        const position = location.getSnapshot().position;
        if (!userInitiated || !consent || !position || status === 'loading') return false;
        invalidate();
        const token = ++generation;
        controller = new AbortController(); const active = controller;
        status = 'loading'; places = []; error = null; selectedId = null; notify();
        try {
            const result = await request({ latitude: position.latitude, longitude: position.longitude,
                mode, category, radiusMeters, consent: true, ...(mode === 'grocery' && chainId !== null ? {chainId} : {}) }, active.signal);
            if (token !== generation || !consent || !location.getSnapshot().position) return false;
            if (!Array.isArray(result?.places) || result.distanceType !== 'STRAIGHT_LINE' || result.places.length > 20)
                throw new Error('Phản hồi địa điểm chưa hợp lệ.');
            const unique = new Map();
            for (const p of result.places) {
                if (mode === 'restaurant' && p && (typeof p.name !== 'string' || !p.name.trim())) continue;
                if (!p || typeof p.id !== 'string' || !p.id.trim() || !Number.isFinite(p.latitude) || Math.abs(p.latitude) > 90 ||
                    !Number.isFinite(p.longitude) || Math.abs(p.longitude) > 180 || !Number.isFinite(p.distanceMeters) || p.distanceMeters < 0)
                    throw new Error('Phản hồi địa điểm chưa hợp lệ.');
                if ((p.name != null && typeof p.name !== 'string') || (p.address != null && typeof p.address !== 'string') ||
                    (p.categories != null && (!Array.isArray(p.categories) || p.categories.some(c => typeof c !== 'string'))))
                    throw new Error('Phản hồi địa điểm chưa hợp lệ.');
                if (!unique.has(p.id)) unique.set(p.id, Object.freeze({ ...p, ...(mode === 'restaurant' ? { name: p.name.trim() } : {}) }));
            }
            if (result.provider === 'LOCAL_CATALOG') {
                if (result.validUntil !== null && (!Number.isFinite(result.validUntil) || result.validUntil <= now()))
                    throw new Error('Quyền sử dụng catalog đã hết hạn.');
                validUntil = result.validUntil;
                catalog = Object.freeze({ version: result.catalogVersion, checkedAt: result.checkedAt });
                scheduleExpiry();
            }
            places = Object.freeze([...unique.values()]);
            status = places.length ? 'success' : 'empty'; return true;
        } catch (failure) {
            if (token !== generation || active.signal.aborted) return false;
            status = 'error'; error = failure.message || 'Chưa thể tìm địa điểm.'; return false;
        } finally {
            if (token === generation) { controller = null; notify(); }
        }
    }
    function select(id) {
        snapshot(); // Recheck permission before a direct selection call.
        if (!places.some(p => p.id === id)) return;
        selectedId = id;
        // Marker/list selection updates DOM directly; no tile remount or new search.
        if (typeof document !== 'undefined') {
            document.querySelectorAll('.nearby-place[data-place-id]').forEach(el => {
                const selected = el.dataset.placeId === id;
                el.classList.toggle('is-selected', selected);
                el.querySelector('[data-action="nearby-place"]')?.setAttribute('aria-pressed', String(selected));
            });
        }
    }
    return Object.freeze({ getSnapshot: snapshot, setConsent, setFilters, search, select,
        clear() { invalidate(true); chainId = null; notify(); },
        subscribe(fn) { listeners.add(fn); return () => listeners.delete(fn); } });
}
window.FoodAINearby = createNearbyPlaces();

function placeDirectionsUrl(place) {
    if (!Number.isFinite(place?.latitude) || Math.abs(place.latitude) > 90 ||
        !Number.isFinite(place?.longitude) || Math.abs(place.longitude) > 180) return null;
    // No origin parameter: do not disclose the user's position to Google.
    return 'https://www.google.com/maps/dir/?api=1&destination=' + encodeURIComponent(`${place.latitude},${place.longitude}`) + '&travelmode=walking';
}

function placeGoogleSearchUrl(place) {
    if (typeof place?.name !== 'string' || !place.name.trim()) return null;
    const address = typeof place.address === 'string' ? place.address.trim() : '';
    const query = [place.name.trim(), address].filter(Boolean).join(' ');
    const url = 'https://www.google.com/maps/search/?api=1&query=' + encodeURIComponent(query);
    return url.length <= 2048 ? url : null;
}
