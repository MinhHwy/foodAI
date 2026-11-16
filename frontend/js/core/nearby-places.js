// Consent and POI state are memory-only. No automatic provider searches or persistent cache.
function createNearbyPlaces({ location = window.FoodAILocation,
    request = (body, signal) => apiFetch('/api/v1/places/nearby', { method: 'POST', body, signal, timeoutMs: 9000 }) } = {}) {
    let consent = false, mode = 'grocery', category = 'all', radiusMeters = 1500;
    let status = 'idle', places = [], error = null, selectedId = null, controller = null, generation = 0;
    const listeners = new Set();
    const snapshot = () => Object.freeze({ consent, mode, category, radiusMeters, status, places, error, selectedId });
    const notify = () => listeners.forEach(fn => fn(snapshot()));
    function invalidate(revoke = false) {
        generation++; controller?.abort(); controller = null;
        status = 'idle'; places = []; error = null; selectedId = null;
        if (revoke) consent = false;
    }
    location.subscribe(() => { invalidate(true); notify(); });
    function setConsent(value) {
        invalidate(true);
        consent = value === true && location.getSnapshot().status === 'success' && !!location.getSnapshot().position;
        notify();
    }
    function setFilters(next) {
        const selectedMode = next.mode ?? mode;
        const valid = selectedMode === 'grocery' ? ['all', 'market', 'supermarket', 'convenience', 'food'] :
            selectedMode === 'restaurant' ? ['all', 'restaurant', 'cafe', 'fast_food'] : [];
        const selectedCategory = next.category ?? (selectedMode === mode ? category : 'all');
        const radius = Number(next.radiusMeters ?? radiusMeters);
        if (!valid.includes(selectedCategory) || ![500, 1000, 1500, 3000, 5000].includes(radius)) return false;
        invalidate(); mode = selectedMode; category = selectedCategory; radiusMeters = radius; notify(); return true;
    }
    async function search({ userInitiated = false } = {}) {
        const position = location.getSnapshot().position;
        if (!userInitiated || !consent || !position || status === 'loading') return false;
        const token = ++generation;
        controller = new AbortController(); const active = controller;
        status = 'loading'; places = []; error = null; selectedId = null; notify();
        try {
            const result = await request({ latitude: position.latitude, longitude: position.longitude,
                mode, category, radiusMeters, consent: true }, active.signal);
            if (token !== generation || !consent || !location.getSnapshot().position) return false;
            if (!Array.isArray(result?.places) || result.distanceType !== 'STRAIGHT_LINE' || result.places.length > 20)
                throw new Error('Phản hồi địa điểm chưa hợp lệ.');
            places = Object.freeze(result.places.map(p => {
                if (typeof p.id !== 'string' || !Number.isFinite(p.latitude) || Math.abs(p.latitude) > 90 ||
                    !Number.isFinite(p.longitude) || Math.abs(p.longitude) > 180 || !Number.isFinite(p.distanceMeters) || p.distanceMeters < 0)
                    throw new Error('Phản hồi địa điểm chưa hợp lệ.');
                return Object.freeze({ ...p });
            }));
            status = places.length ? 'success' : 'empty'; return true;
        } catch (failure) {
            if (token !== generation || active.signal.aborted) return false;
            status = 'error'; error = failure.message || 'Chưa thể tìm địa điểm.'; return false;
        } finally {
            if (token === generation) { controller = null; notify(); }
        }
    }
    function select(id) {
        if (!places.some(p => p.id === id)) return;
        selectedId = id;
        // Marker/list selection updates DOM directly; no tile remount or new search.
        if (typeof document !== 'undefined') {
            document.querySelectorAll('[data-place-id]').forEach(el => el.classList.toggle('is-selected', el.dataset.placeId === id));
        }
    }
    return Object.freeze({ getSnapshot: snapshot, setConsent, setFilters, search, select,
        clear() { invalidate(true); notify(); },
        subscribe(fn) { listeners.add(fn); return () => listeners.delete(fn); } });
}
window.FoodAINearby = createNearbyPlaces();

function placeDirectionsUrl(place) {
    if (!Number.isFinite(place?.latitude) || Math.abs(place.latitude) > 90 ||
        !Number.isFinite(place?.longitude) || Math.abs(place.longitude) > 180) return null;
    // No origin parameter: do not disclose the user's position to Google.
    return 'https://www.google.com/maps/dir/?api=1&destination=' + encodeURIComponent(`${place.latitude},${place.longitude}`);
}
