// MAP-02: transient browser location only. No storage, fetch, tracking or provider SDK.
function createLocationService({
    geolocation = globalThis.navigator?.geolocation,
    permissions = globalThis.navigator?.permissions,
    secureContext = globalThis.isSecureContext === true,
    now = () => Date.now(),
    setTimer = (fn, ms) => setTimeout(fn, ms),
    cancelTimer = id => clearTimeout(id),
    timeoutMs = 10000,
    retentionMs = 5 * 60 * 1000
} = {}) {
    let status = 'idle', position = null, error = null;
    let pending = null, expiryTimer = null, generation = 0;
    const listeners = new Set();
    const snapshot = () => Object.freeze({ status, error,
        position: position && now() < position.expiresAt ? position : null });
    const notify = () => listeners.forEach(listener => listener(snapshot()));

    function clear(reason = null) {
        const changed = status !== 'idle' || position !== null || error !== reason;
        generation++;
        if (expiryTimer !== null) cancelTimer(expiryTimer);
        expiryTimer = null;
        const cancelled = pending;
        if (cancelled) cancelTimer(cancelled.timer);
        pending = null; position = null; status = 'idle'; error = reason;
        if (cancelled) cancelled.resolve(snapshot());
        if (changed) notify();
        return snapshot();
    }

    function getSnapshot() {
        if (position && now() >= position.expiresAt) clear('EXPIRED');
        return snapshot();
    }

    function requestCurrentPosition({ userInitiated = false } = {}) {
        // UI passes this only from a trusted button activation, never on route entry.
        if (!userInitiated) return Promise.resolve(Object.freeze({ status: 'error', error: 'USER_ACTION_REQUIRED', position: null }));
        if (pending) return pending.promise;
        clear();
        const unsupported = !secureContext ? 'INSECURE_CONTEXT' :
            typeof geolocation?.getCurrentPosition !== 'function' ? 'UNSUPPORTED' : null;
        if (unsupported) {
            status = 'error'; error = unsupported; notify();
            return Promise.resolve(snapshot());
        }
        const token = ++generation;
        let resolveRequest;
        const promise = new Promise(resolve => { resolveRequest = resolve; });
        pending = { token, promise, resolve: resolveRequest, timer: null };
        status = 'requesting'; error = null; notify();

        function finish(code, value = null) {
            if (!pending || token !== generation || token !== pending.token) return;
            const resolve = pending.resolve;
            cancelTimer(pending.timer); pending = null;
            position = value; status = code ? 'error' : 'success'; error = code;
            if (value) expiryTimer = setTimer(() => clear('EXPIRED'), retentionMs);
            notify(); resolve(snapshot());
        }
        // Native timeout may exclude permission-prompt time; also bound our UI wait.
        pending.timer = setTimer(() => finish('TIMEOUT'), timeoutMs + 500);
        try {
            geolocation.getCurrentPosition(result => {
                const c = result?.coords;
                if (!c || !Number.isFinite(c.latitude) || !Number.isFinite(c.longitude) ||
                    !Number.isFinite(c.accuracy) || Math.abs(c.latitude) > 90 ||
                    Math.abs(c.longitude) > 180 || c.accuracy < 0) {
                    finish('INVALID_POSITION'); return;
                }
                const capturedAt = now();
                finish(null, Object.freeze({ latitude: c.latitude, longitude: c.longitude,
                    accuracy: c.accuracy, capturedAt, expiresAt: capturedAt + retentionMs }));
            }, failure => {
                finish(({ 1: 'PERMISSION_DENIED', 2: 'POSITION_UNAVAILABLE', 3: 'TIMEOUT' })[failure?.code] || 'POSITION_UNAVAILABLE');
            }, { enableHighAccuracy: false, timeout: timeoutMs, maximumAge: 0 });
        } catch (failure) {
            finish(failure?.name === 'SecurityError' || failure?.name === 'NotAllowedError'
                ? 'PERMISSION_DENIED' : 'POSITION_UNAVAILABLE');
        }
        return promise;
    }

    async function autoLocateIfGranted() {
        if (getSnapshot().position || pending || typeof permissions?.query !== 'function') return getSnapshot();
        try {
            const perm = await permissions.query({ name: 'geolocation' });
            if (perm?.state === 'granted') {
                return await requestCurrentPosition({ userInitiated: true });
            }
        } catch (_) {
            // Permissions API unsupported or blocked; stay idle and let user click button or enter manual area.
        }
        return getSnapshot();
    }

    return Object.freeze({ getSnapshot, requestCurrentPosition, autoLocateIfGranted, clear,
        subscribe(listener) {
            if (typeof listener !== 'function') throw new TypeError('A listener function is required.');
            listeners.add(listener);
            return () => listeners.delete(listener);
        }
    });
}

window.FoodAILocation = createLocationService();
