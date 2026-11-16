// Self-hosted Leaflet. Tiles are loaded only after location + explicit provider consent.
window.FoodAINearbyMap = (() => {
    let map = null, resizeFrame = null;
    const markers = new Map();
    function destroy() {
        if (resizeFrame !== null) cancelAnimationFrame(resizeFrame);
        resizeFrame = null;
        if (map) { map.stop(); map.remove(); }
        map = null; markers.clear();
    }
    function mount() {
        const node = document.getElementById('nearby-map');
        const position = window.FoodAILocation.getSnapshot().position;
        const nearby = window.FoodAINearby.getSnapshot();
        if (!node || !position || !nearby.consent || !window.L) return;
        map = L.map(node, { scrollWheelZoom: false, zoomAnimation: false, fadeAnimation: false,
            markerZoomAnimation: false, inertia: false }).setView([position.latitude, position.longitude], 15);
        const configured = window.FoodAIMapConfig || {};
        // Provider URLs/attribution are deployment config, never request parameters.
        // FOSSGIS community service: non-commercial, moderate interactive use only.
        // Review its policy before a commercial deployment; never proxy/prefetch tiles.
        let tileFailures = 0;
        function tileStatus(state, message) {
            const note = document.getElementById('nearby-tile-status');
            if (note) { note.dataset.tileStatus = state; note.textContent = message; }
        }
        L.tileLayer(configured.tileUrl || 'https://tile.openstreetmap.de/{z}/{x}/{y}.png', {
            maxZoom: 19, attribution: configured.attribution || '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors · Tiles: <a href="https://openstreetmap.de/germanstyle/">FOSSGIS</a> (<a href="https://creativecommons.org/licenses/by-sa/2.0/">CC BY-SA 2.0</a>)'
        }).on('loading', () => {
            tileFailures = 0;
            tileStatus('loading', 'Đang tải bản đồ…');
        }).on('tileerror', () => {
            tileFailures++;
            tileStatus('error', 'Chưa tải được một số ô bản đồ. Bạn vẫn có thể xem danh sách địa điểm.');
        }).on('load', () => {
            if (!tileFailures) tileStatus('ready', 'Đã tải bản đồ.');
        }).addTo(map);
        L.circleMarker([position.latitude, position.longitude], { radius: 7, color: '#075f43', fillOpacity: .8 })
            .addTo(map).bindTooltip('Vị trí tạm của bạn');
        for (const place of nearby.places) {
            const title = document.createElement('strong'); title.textContent = place.name || 'Địa điểm chưa có tên';
            const marker = L.marker([place.latitude, place.longitude], {
                title: place.name || 'Địa điểm', keyboard: true
            }).addTo(map).bindPopup(title, { autoPan: false });
            marker.on('click', () => {
                window.FoodAINearby.select(place.id);
                const row = [...document.querySelectorAll('[data-place-id]')].find(el => el.dataset.placeId === place.id);
                row?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
            });
            markers.set(place.id, marker);
        }
        if (nearby.places.length) map.fitBounds([[position.latitude, position.longitude],
            ...nearby.places.map(place => [place.latitude, place.longitude])], { padding: [24, 24], maxZoom: 16, animate: false });
        const active = map;
        resizeFrame = requestAnimationFrame(() => { resizeFrame = null; if (map === active) active.invalidateSize({ animate: false }); });
    }
    return Object.freeze({ mount, destroy, focus(id) {
        const marker = markers.get(id); if (!marker || !map) return;
        window.FoodAINearby.select(id); map.panTo(marker.getLatLng(), { animate: false }); marker.openPopup();
    } });
})();
