// Self-hosted Leaflet; transient location and POIs only, after provider consent.
window.FoodAINearbyMap = (() => {
    let map = null, container = null, userMarker = null, sourcePosition = null, radiusCircle = null, scopeKey = null;
    let resizeFrame = null, resizeObserver = null, fallbackResize = null;
    const markers = new Map();
    function resize() {
        if (!map || resizeFrame !== null) return;
        const active = map;
        resizeFrame = requestAnimationFrame(() => {
            resizeFrame = null;
            if (map !== active || !container) return;
            const size = active.getSize();
            if (size.x === container.clientWidth && size.y === container.clientHeight) return;
            if (container.clientWidth === 0 || container.clientHeight === 0) return;
            const center = active.getCenter(), zoom = active.getZoom();
            active.invalidateSize({ animate: false, pan: true });
            // Leaflet rounds pixel-center offsets; odd size deltas can still
            // move the geographic center by half a pixel. Restore only then,
            // using the same instance/layers, never refitting result bounds.
            if (!active.getCenter().equals(center)) active.setView(center, zoom, { animate: false, reset: true });
        });
    }
    function destroy() {
        resizeObserver?.disconnect(); resizeObserver = null;
        if (fallbackResize) window.removeEventListener('resize', fallbackResize);
        fallbackResize = null;
        if (resizeFrame !== null) cancelAnimationFrame(resizeFrame);
        resizeFrame = null;
        if (map) { map.stop(); map.remove(); }
        map = null; container = null; userMarker = null; sourcePosition = null; radiusCircle = null; scopeKey = null; markers.clear();
    }
    function popup(place) {
        const node = document.createElement('div');
        const title = document.createElement('strong'); title.textContent = place.name || 'Địa điểm chưa có tên';
        const details = document.createElement('p');
        details.textContent = `${nearbyPlaceCategory(place)} · ${place.address || 'Chưa có địa chỉ'}`;
        node.append(title, details);
        if (window.FoodAINearby.getSnapshot().mode === 'restaurant') {
            const source = document.createElement('p');
            source.textContent = 'Nguồn: Geoapify / OpenStreetMap · Chưa xác minh hoạt động';
            node.append(source);
        }
        return node;
    }
    function syncSelection() {
        const id = window.FoodAINearby.getSnapshot().selectedId;
        for (const [key, entry] of markers) {
            const selected = key === id;
            entry.marker.getElement()?.classList.toggle('nearby-marker-selected', selected);
            entry.marker.setZIndexOffset(selected ? 1000 : 0);
        }
    }
    function focus(id, revealCard = false) {
        const position = window.FoodAILocation.getSnapshot().position;
        if (!position || !window.FoodAINearby.getSnapshot().consent) { destroy(); return; }
        const entry = markers.get(id);
        if (!entry || !map) return;
        window.FoodAINearby.select(id); syncSelection();
        map.setView(entry.marker.getLatLng(), Math.max(map.getZoom(), 16), { animate: false });
        entry.marker.openPopup();
        if (revealCard) {
            const row = [...document.querySelectorAll('.nearby-place[data-place-id]')].find(el => el.dataset.placeId === id);
            row?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
        }
    }
    function create(node, position) {
        container = node;
        map = L.map(node, { scrollWheelZoom: false, zoomAnimation: false, fadeAnimation: false,
            markerZoomAnimation: false, inertia: false, trackResize: false }).setView([position.latitude, position.longitude], 15);
        const active = map;
        const configured = window.FoodAIMapConfig || {};
        let tileFailures = 0;
        function tileStatus(state, message) {
            if (map !== active) return;
            const note = document.getElementById('nearby-tile-status');
            if (note) { note.dataset.tileStatus = state; note.textContent = message; }
        }
        // Keep the existing FOSSGIS provider/attribution; no prefetch or tile proxy.
        L.tileLayer(configured.tileUrl || 'https://tile.openstreetmap.de/{z}/{x}/{y}.png', {
            maxZoom: 19, attribution: configured.attribution || '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors · Tiles: <a href="https://openstreetmap.de/germanstyle/">FOSSGIS</a> (<a href="https://creativecommons.org/licenses/by-sa/2.0/">CC BY-SA 2.0</a>)'
        }).on('loading', () => {
            tileFailures = 0; tileStatus('loading', 'Đang tải bản đồ…');
        }).on('tileerror', () => {
            tileFailures++; tileStatus('error', 'Chưa tải được một số ô bản đồ. Bạn vẫn có thể xem danh sách địa điểm.');
        }).on('load', () => {
            if (!tileFailures) tileStatus('ready', 'Đã tải bản đồ.');
        }).addTo(map);
        userMarker = L.circleMarker([position.latitude, position.longitude], { radius: 7, color: '#075f43', fillOpacity: .8 })
            .addTo(map).bindTooltip('Vị trí tạm của bạn');
        if (typeof ResizeObserver === 'function') {
            resizeObserver = new ResizeObserver(() => { if (map === active) resize(); }); resizeObserver.observe(node);
        } else {
            fallbackResize = () => { if (map === active) resize(); }; window.addEventListener('resize', fallbackResize);
        }
        resize();
    }
    function mount() {
        const position = window.FoodAILocation.getSnapshot().position;
        const nearby = window.FoodAINearby.getSnapshot();
        const node = document.getElementById('nearby-map');
        if (!node || node.hidden || !position || !nearby.consent || !window.L) { destroy(); return; }
        if (!map || container !== node) { destroy(); create(node, position); }
        const positionChanged = !sourcePosition || sourcePosition.latitude !== position.latitude ||
            sourcePosition.longitude !== position.longitude || sourcePosition.capturedAt !== position.capturedAt;
        if (positionChanged) {
            userMarker.setLatLng([position.latitude, position.longitude]); sourcePosition = position;
        }
        const nextScope = [nearby.mode, position.latitude, position.longitude, nearby.radiusMeters, nearby.category, nearby.chainId].join('|');
        if (nearby.mode === 'grocery') {
            if (!radiusCircle) radiusCircle = L.circle([position.latitude, position.longitude], {
                radius: nearby.radiusMeters, color: '#075f43', fillOpacity: .06, interactive: false
            }).addTo(map);
            radiusCircle.setLatLng([position.latitude, position.longitude]).setRadius(nearby.radiusMeters);
            if (scopeKey !== nextScope || positionChanged) map.fitBounds(radiusCircle.getBounds(), { padding: [24, 24], maxZoom: 16, animate: false });
        } else if (radiusCircle) { radiusCircle.remove(); radiusCircle = null; }
        scopeKey = nextScope;
        let geometryChanged = false;
        const ids = new Set(nearby.places.map(p => p.id));
        for (const [id, entry] of markers) {
            if (!ids.has(id)) { entry.marker.remove(); markers.delete(id); geometryChanged = true; }
        }
        for (const place of nearby.places) {
            let entry = markers.get(place.id);
            if (!entry) {
                const marker = L.marker([place.latitude, place.longitude], { title: place.name || 'Địa điểm', keyboard: true })
                    .addTo(map).bindPopup(popup(place), { autoPan: false });
                marker.on('click', () => focus(place.id, true));
                entry = { marker, place }; markers.set(place.id, entry); geometryChanged = true;
            } else {
                const previous = entry.place;
                if (previous.latitude !== place.latitude || previous.longitude !== place.longitude) {
                    entry.marker.setLatLng([place.latitude, place.longitude]); geometryChanged = true;
                }
                if (previous.name !== place.name || previous.address !== place.address || nearbyPlaceCategory(previous) !== nearbyPlaceCategory(place)) {
                    entry.marker.setPopupContent(popup(place));
                    const icon = entry.marker.getElement();
                    if (icon) { icon.title = place.name || 'Địa điểm'; icon.setAttribute('aria-label', place.name || 'Địa điểm'); }
                }
                entry.place = place;
            }
        }
        // Loading/filter changes remove POIs, but keep the user's viewport.
        if (nearby.mode !== 'grocery' && nearby.places.length && (geometryChanged || positionChanged)) {
            map.fitBounds([[position.latitude, position.longitude], ...nearby.places.map(p => [p.latitude, p.longitude])],
                { padding: [24, 24], maxZoom: 16, animate: false });
        } else if (nearby.mode !== 'grocery' && positionChanged) map.setView([position.latitude, position.longitude], 15, { animate: false });
        syncSelection();
    }
    return Object.freeze({ mount, destroy, focus });
})();
