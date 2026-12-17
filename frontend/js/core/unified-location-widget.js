// Unified In-App Location Search & Interactive Leaflet Map Workspace (Phase A & Phase B5).
// Reuses memory-only FoodAILocation (max 5-minute TTL, explicit consent) + manual area geocoding.
// Searching, filtering, selecting cards, and clicking markers all stay inside FoodAI;
// only explicit "Chỉ đường" opens Google Maps (without disclosing user origin coordinates).
window.FoodAIUnifiedLocation = (() => {
    const scopes = new Map();
    let mapInstance = null;
    let mapContainer = null;
    let activeScopeId = null;
    let centerMarker = null;
    let radiusLayer = null;
    let resizeObs = null;
    let lastFitSignature = '';
    const poiMarkers = new Map();

    function safeEsc(val) {
        return typeof esc === 'function'
            ? esc(val)
            : String(val ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    }

    function safeIcon(name, size = 15) {
        return typeof icon === 'function' ? icon(name, size) : '';
    }

    function createScopeState(scopeId) {
        return {
            scopeId,
            query: '',
            category: scopeId === 'grocery' ? 'GROCERY_MARKET' : 'ALL',
            mode: scopeId === 'grocery' ? 'grocery' : 'restaurant',
            area: '',
            radiusMeters: 2000,
            consent: false,
            centerPreference: 'AUTO', // 'AUTO' | 'BROWSER' | 'AREA'
            mobilePane: 'both', // 'both' | 'list' | 'map'
            dishContext: null, // { foodId, dishNameVi, variantNameVi, portionLabelVi, kcalText, priceText, searchKeyword }
            loading: false,
            error: '',
            response: null,
            selectedPlaceId: null,
            generation: 0,
            controller: null
        };
    }

    function getScope(scopeId = 'discovery') {
        if (!scopes.has(scopeId)) {
            scopes.set(scopeId, createScopeState(scopeId));
        }
        return scopes.get(scopeId);
    }

    function resetScope(scopeId = 'discovery') {
        if (activeScopeId === scopeId) destroyMap();
        scopes.delete(scopeId);
    }

    function resetAll() {
        for (const s of scopes.values()) {
            s.controller?.abort?.();
        }
        scopes.clear();
        destroyMap();
    }

    if (typeof window !== 'undefined' && window.FoodAILocation?.subscribe) {
        window.FoodAILocation.subscribe(snap => {
            if (!snap?.position) {
                for (const s of scopes.values()) {
                    s.consent = false;
                    if (s.response?.searchCenter?.source === 'BROWSER_LOCATION') {
                        s.response = null;
                        s.selectedPlaceId = null;
                    }
                }
            }
        });
    }

    function destroyMap() {
        resizeObs?.disconnect?.();
        resizeObs = null;
        if (mapInstance) {
            try { mapInstance.stop(); mapInstance.remove(); } catch (_) {}
        }
        mapInstance = null;
        mapContainer = null;
        centerMarker = null;
        radiusLayer = null;
        lastFitSignature = '';
        poiMarkers.clear();
    }

    function destroyIfDetached() {
        if (mapContainer && !mapContainer.isConnected) {
            destroyMap();
        }
    }

    function setDishContext(scopeId, ctx, autoSearchIfReady = true) {
        const s = getScope(scopeId);
        s.dishContext = ctx ? { ...ctx } : null;
        if (ctx) {
            s.query = '';
            s.mode = 'restaurant';
            s.category = ctx.categoryHint || 'ALL';
            s.error = '';
        }
        const loc = window.FoodAILocation?.getSnapshot?.();
        const hasBrowser = s.consent && loc?.status === 'success' && Boolean(loc.position);
        const hasArea = Boolean(s.area && s.area.trim());
        if (autoSearchIfReady && (hasBrowser || hasArea)) {
            void executeSearch(scopeId);
        } else {
            s.response = null;
            s.selectedPlaceId = null;
        }
    }

    function clearDishContext(scopeId) {
        const s = getScope(scopeId);
        s.dishContext = null;
        s.response = null;
        s.selectedPlaceId = null;
        s.error = '';
    }

    function updateDraftFromDom(scopeId) {
        if (typeof document === 'undefined') return;
        const s = getScope(scopeId);
        const qEl = document.getElementById(`uloc-q-${scopeId}`);
        const catEl = document.getElementById(`uloc-cat-${scopeId}`);
        const radEl = document.getElementById(`uloc-rad-${scopeId}`);
        const areaEl = document.getElementById(`uloc-area-${scopeId}`);
        const consentEl = document.getElementById(`uloc-consent-${scopeId}`);
        if (qEl) s.query = qEl.value.trim();
        if (catEl) {
            s.category = catEl.value;
            s.mode = ['GROCERY_MARKET', 'SUPERMARKET', 'MARKET', 'CONVENIENCE'].includes(s.category) ? 'grocery' : 'restaurant';
        }
        if (radEl && Number.isFinite(Number(radEl.value))) s.radiusMeters = Number(radEl.value);
        if (areaEl) s.area = areaEl.value.trim();
        if (consentEl) {
            const loc = window.FoodAILocation?.getSnapshot?.();
            s.consent = Boolean(consentEl.checked && loc?.status === 'success' && loc.position);
        }
    }

    async function requestBrowserLocation(scopeId, userInitiated = true) {
        updateDraftFromDom(scopeId);
        const s = getScope(scopeId);
        await window.FoodAILocation?.requestCurrentPosition?.({ userInitiated });
        const snap = window.FoodAILocation?.getSnapshot?.();
        if (snap?.status === 'success' && snap.position) {
            s.consent = true;
            if (!s.area) s.centerPreference = 'BROWSER';
            s.error = '';
        }
        if (typeof render === 'function') render();
    }

    function clearBrowserLocation(scopeId) {
        const s = getScope(scopeId);
        s.consent = false;
        window.FoodAILocation?.clear?.();
        if (s.response?.searchCenter?.source === 'BROWSER_LOCATION') {
            s.response = null;
            s.selectedPlaceId = null;
        }
        if (typeof render === 'function') render();
    }

    async function executeSearch(scopeId) {
        updateDraftFromDom(scopeId);
        const s = getScope(scopeId);
        const loc = window.FoodAILocation?.getSnapshot?.();
        const hasGps = loc?.status === 'success' && Boolean(loc.position);
        const useBrowserCoords = hasGps && s.consent;
        const hasManualArea = Boolean(s.area && s.area.trim());

        if (!useBrowserCoords && !hasManualArea) {
            s.error = hasGps && !s.consent
                ? 'Vui lòng tích chọn ô đồng ý sử dụng vị trí tạm thời, hoặc nhập khu vực cần tìm (ví dụ: Hải Châu, Đà Nẵng).'
                : 'Vui lòng bấm "Lấy vị trí của tôi" hoặc nhập khu vực cần tìm (ví dụ: Hải Châu, Đà Nẵng). FoodAI không tự ý tìm ở thành phố mặc định.';
            if (typeof render === 'function') render();
            return false;
        }

        s.controller?.abort?.();
        const controller = typeof AbortController === 'function' ? new AbortController() : null;
        s.controller = controller;
        const gen = ++s.generation;
        s.loading = true;
        s.error = '';
        if (typeof render === 'function') render();

        try {
            const dishKw = s.dishContext && !s.query
                ? (s.dishContext.searchKeyword || s.dishContext.dishNameVi || '')
                : '';
            const payload = {
                query: s.query || null,
                dishQuery: dishKw || null,
                foodId: dishKw ? (s.dishContext?.foodId || null) : null,
                variantNameVi: dishKw ? (s.dishContext?.variantNameVi || null) : null,
                portionLabelVi: dishKw ? (s.dishContext?.portionLabelVi || null) : null,
                mode: s.mode,
                category: s.category,
                area: hasManualArea ? s.area : null,
                latitude: useBrowserCoords ? loc.position.latitude : null,
                longitude: useBrowserCoords ? loc.position.longitude : null,
                consent: useBrowserCoords,
                centerPreference: s.centerPreference,
                radiusMeters: s.radiusMeters,
                limit: 20
            };

            const res = await locationsApi.search(payload, controller ? { signal: controller.signal } : {});
            if (gen !== s.generation) return false;
            s.response = res;
            s.selectedPlaceId = res?.places?.[0]?.id || null;
            return true;
        } catch (err) {
            if (gen !== s.generation || err?.name === 'AbortError' || err?.kind === 'abort') return false;
            s.error = err?.message || 'Không thể tải danh sách địa điểm lúc này. Vui lòng thử lại.';
            return false;
        } finally {
            if (gen === s.generation) {
                s.loading = false;
                s.controller = null;
                if (typeof render === 'function') render();
            }
        }
    }

    function selectPlace(scopeId, placeId, revealCard = false) {
        const s = getScope(scopeId);
        const places = s.response?.places || [];
        if (!places.some(p => p.id === placeId)) return;
        s.selectedPlaceId = placeId;

        if (typeof document !== 'undefined') {
            document.querySelectorAll(`[data-uloc-card="${scopeId}"]`).forEach(card => {
                const active = card.dataset.placeId === placeId;
                card.classList.toggle('is-selected', active);
                card.querySelector('[data-action="uloc-focus-place"]')?.setAttribute('aria-pressed', String(active));
                if (active && revealCard) {
                    card.scrollIntoView?.({ block: 'nearest', behavior: 'smooth' });
                }
            });
        }

        const entry = poiMarkers.get(placeId);
        if (entry && mapInstance) {
            for (const [id, m] of poiMarkers.entries()) {
                const active = id === placeId;
                m.marker.getElement?.()?.classList?.toggle('nearby-marker-selected', active);
                m.marker.setZIndexOffset?.(active ? 1000 : 0);
            }
            mapInstance.setView(entry.marker.getLatLng(), Math.max(mapInstance.getZoom(), 15), { animate: false });
            entry.marker.openPopup?.();
        }
    }

    function buildPopupDom(place) {
        const wrap = document.createElement('div');
        const title = document.createElement('strong');
        title.textContent = place.name || 'Địa điểm';
        const sub = document.createElement('p');
        sub.style.margin = '4px 0';
        sub.textContent = `${place.categoryLabelVi || 'Địa điểm'} · ${place.address || place.areaLabel || 'Chưa rõ địa chỉ chi tiết'}`;
        const meta = document.createElement('p');
        meta.style.margin = '2px 0 0';
        meta.style.fontSize = '12px';
        const distTxt = Number.isFinite(place.distanceMeters)
            ? `Đường chim bay: ~${Math.round(place.distanceMeters).toLocaleString('vi-VN')} m`
            : '';
        meta.textContent = [distTxt, place.providerName || 'OpenStreetMap (ODbL)'].filter(Boolean).join(' · ');
        wrap.append(title, sub, meta);
        return wrap;
    }

    function syncMount() {
        if (typeof document === 'undefined' || typeof window === 'undefined' || !window.L) return;
        const node = document.querySelector('[data-uloc-map]');
        if (!node || node.hidden || node.offsetParent === null && node.clientHeight === 0) {
            destroyMap();
            return;
        }
        const scopeId = node.dataset.ulocMap;
        const s = getScope(scopeId);
        const center = s.response?.searchCenter;
        if (!center || !Number.isFinite(center.latitude) || !Number.isFinite(center.longitude)) {
            destroyMap();
            return;
        }

        if (!mapInstance || mapContainer !== node || activeScopeId !== scopeId) {
            destroyMap();
            mapContainer = node;
            activeScopeId = scopeId;
            mapInstance = window.L.map(node, {
                scrollWheelZoom: false,
                zoomAnimation: false,
                fadeAnimation: false,
                markerZoomAnimation: false,
                inertia: false
            }).setView([center.latitude, center.longitude], 14);

            const cfg = window.FoodAIMapConfig || {};
            window.L.tileLayer(cfg.tileUrl || 'https://tile.openstreetmap.de/{z}/{x}/{y}.png', {
                maxZoom: 19,
                attribution: cfg.attribution || '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors (ODbL)'
            }).addTo(mapInstance);

            if (typeof ResizeObserver === 'function') {
                const activeMap = mapInstance;
                resizeObs = new ResizeObserver(() => {
                    if (mapInstance === activeMap && node.clientWidth > 0 && node.clientHeight > 0) {
                        activeMap.invalidateSize({ animate: false });
                    }
                });
                resizeObs.observe(node);
            }
        }

        if (!centerMarker) {
            centerMarker = window.L.circleMarker([center.latitude, center.longitude], {
                radius: 8,
                color: '#047857',
                fillColor: '#10b981',
                fillOpacity: 0.85
            }).addTo(mapInstance);
        } else {
            centerMarker.setLatLng([center.latitude, center.longitude]);
        }
        centerMarker.bindTooltip(center.label || 'Tâm tìm kiếm');

        if (!radiusLayer) {
            radiusLayer = window.L.circle([center.latitude, center.longitude], {
                radius: center.radiusMeters || s.radiusMeters,
                color: '#059669',
                weight: 1.5,
                fillOpacity: 0.06,
                interactive: false
            }).addTo(mapInstance);
        } else {
            radiusLayer.setLatLng([center.latitude, center.longitude]).setRadius(center.radiusMeters || s.radiusMeters);
        }

        const places = s.response?.places || [];
        const nextIds = new Set(places.map(p => p.id));
        for (const [id, entry] of poiMarkers.entries()) {
            if (!nextIds.has(id)) {
                entry.marker.remove();
                poiMarkers.delete(id);
            }
        }

        for (const place of places) {
            if (!Number.isFinite(place.latitude) || !Number.isFinite(place.longitude)) continue;
            let entry = poiMarkers.get(place.id);
            if (!entry) {
                const marker = window.L.marker([place.latitude, place.longitude], {
                    title: place.name || 'Địa điểm',
                    keyboard: true
                }).addTo(mapInstance).bindPopup(buildPopupDom(place), { autoPan: false });
                marker.on('click', () => selectPlace(scopeId, place.id, true));
                entry = { marker, place };
                poiMarkers.set(place.id, entry);
            } else {
                entry.marker.setLatLng([place.latitude, place.longitude]);
                entry.marker.setPopupContent(buildPopupDom(place));
                entry.place = place;
            }
            const isSel = place.id === s.selectedPlaceId;
            entry.marker.getElement?.()?.classList?.toggle('nearby-marker-selected', isSel);
            entry.marker.setZIndexOffset?.(isSel ? 1000 : 0);
        }

        const fitSig = `${scopeId}|${center.latitude.toFixed(5)},${center.longitude.toFixed(5)}|${center.radiusMeters}|${places.map(p => p.id).join(',')}`;
        if (fitSig !== lastFitSignature) {
            lastFitSignature = fitSig;
            if (places.length > 0) {
                const pts = [[center.latitude, center.longitude], ...places.map(p => [p.latitude, p.longitude])];
                mapInstance.fitBounds(pts, { padding: [26, 26], maxZoom: 16, animate: false });
            } else if (radiusLayer?.getBounds) {
                mapInstance.fitBounds(radiusLayer.getBounds(), { padding: [24, 24], maxZoom: 15, animate: false });
            }
        }
    }

    function renderWorkspace(scopeId = 'discovery', options = {}) {
        const s = getScope(scopeId);
        const loc = window.FoodAILocation?.getSnapshot?.() || { status: 'idle', position: null, error: null };
        const busyLoc = loc.status === 'requesting';
        const hasGps = loc.status === 'success' && Boolean(loc.position);
        const res = s.response;
        const places = res?.places || [];
        const center = res?.searchCenter || null;

        const dishBanner = s.dishContext ? `<div class="surface surface-pad uloc-dish-banner" role="region" aria-label="Món ăn đang tìm quán">
            <div class="uloc-dish-banner-head">
                <div>
                    <span class="eyebrow">${safeIcon('utensils', 13)} ĐANG TÌM QUÁN PHÙ HỢP CHO MÓN</span>
                    <h3>${safeEsc(s.dishContext.variantNameVi || s.dishContext.dishNameVi)}${s.dishContext.portionLabelVi ? ` · <small>${safeEsc(s.dishContext.portionLabelVi)}</small>` : ''}</h3>
                    <p class="metric-note">
                        ${s.dishContext.kcalText ? `<strong>${safeEsc(s.dishContext.kcalText)}</strong> · ` : ''}
                        ${s.dishContext.priceText ? `Giá tham khảo: <strong>${safeEsc(s.dishContext.priceText)}</strong> · ` : ''}
                        Từ khóa tìm quán: <code>${safeEsc(s.dishContext.searchKeyword || s.dishContext.dishNameVi)}</code>
                    </p>
                    <p class="metric-note">Lưu ý trung thực: Kết quả dưới đây khớp theo tên quán hoặc nhóm ẩm thực từ OpenStreetMap — chưa xác minh thực đơn cố định hay hàm lượng dinh dưỡng thực tế tại nhà hàng.</p>
                </div>
                ${options.hideClearDish ? '' : `<button type="button" class="secondary-button" data-action="uloc-clear-dish" data-scope="${safeEsc(scopeId)}">Bỏ lọc theo món</button>`}
            </div>
        </div>` : '';

        const bothCentersAvailable = hasGps && s.consent && Boolean(s.area && s.area.trim());
        const centerPickerHtml = bothCentersAvailable ? `<div class="uloc-center-switch" role="group" aria-label="Chọn tâm tìm kiếm">
            <span class="metric-note">Đang có cả vị trí trình duyệt và khu vực nhập tay — chọn tâm tìm kiếm:</span>
            <button type="button" class="chip ${s.centerPreference !== 'BROWSER' ? 'is-selected' : ''}" data-action="uloc-center-pref" data-scope="${safeEsc(scopeId)}" data-pref="AREA">Theo khu vực "${safeEsc(s.area)}"</button>
            <button type="button" class="chip ${s.centerPreference === 'BROWSER' ? 'is-selected' : ''}" data-action="uloc-center-pref" data-scope="${safeEsc(scopeId)}" data-pref="BROWSER">Theo vị trí tạm của tôi</button>
        </div>` : '';

        let locStatusLine = '';
        if (loc.status === 'error' && loc.error) {
            const msg = (typeof LOCATION_MESSAGES !== 'undefined' && LOCATION_MESSAGES[loc.error])
                || 'Trình duyệt chưa cấp quyền vị trí.';
            locStatusLine = `<p class="metric-note" role="status">${safeEsc(msg)} Bạn vẫn tìm được địa điểm trực tiếp ngay trong FoodAI bằng ô <strong>Khu vực</strong> bên trên.</p>`;
        } else if (hasGps) {
            locStatusLine = `<p class="metric-note" role="status">Vị trí tạm từ trình duyệt: độ chính xác ước tính ±${Math.ceil(loc.position.accuracy || 50)} m (chỉ lưu trên RAM tối đa 5 phút, không lưu vào cơ sở dữ liệu).</p>`;
        } else {
            locStatusLine = `<p class="metric-note">Quyền riêng tư: FoodAI chỉ đọc vị trí tạm khi bạn chủ động bấm <strong>Lấy vị trí của tôi</strong>, hoặc bạn có thể nhập <strong>Khu vực</strong> bất kỳ mà không cần bật định vị.</p>`;
        }

        const activeCenterBadge = center ? `<div class="uloc-active-center">
            <span class="tag">${safeIcon('map-pin', 13)} Tâm tìm kiếm: ${safeEsc(center.label)} · Bán kính ≤ ${Number(center.radiusMeters || s.radiusMeters).toLocaleString('vi-VN')} m</span>
            <span class="metric-note">Nguồn: ${safeEsc(res.providerLabel || 'OpenStreetMap')}</span>
        </div>` : '';

        const quickKeywords = ['cà phê', 'phở bò', 'bánh mì', 'cơm gà', 'nhà hàng', 'chợ', 'siêu thị'];

        let listContentHtml = '';
        if (s.loading) {
            listContentHtml = `<div class="uloc-cards-stack" aria-busy="true" role="status">
                ${[1, 2, 3].map(() => `<article class="surface surface-pad discovery-skeleton"><div class="skel-line w60"></div><div class="skel-line w90"></div><div class="skel-line w40"></div></article>`).join('')}
            </div>`;
        } else if (s.error) {
            const fbUrl = res?.externalMapsFallbackUrl || `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent((s.query || s.dishContext?.searchKeyword || 'quán ăn') + (s.area ? ' ' + s.area : ' gần đây'))}`;
            listContentHtml = `<div class="surface surface-pad uloc-state-box" role="alert">
                <h3>Chưa thể hoàn tất tìm kiếm</h3>
                <p class="metric-note">${safeEsc(s.error)}</p>
                <div class="discovery-actions-row" style="margin-top:10px">
                    <button type="button" class="primary-button" data-action="uloc-search" data-scope="${safeEsc(scopeId)}">${safeIcon('refresh-cw', 14)}<span>Thử tìm lại</span></button>
                    <a class="secondary-button" href="${safeEsc(fbUrl)}" target="_blank" rel="noopener noreferrer">Dự phòng: Mở Google Maps ↗</a>
                </div>
            </div>`;
        } else if (!res) {
            listContentHtml = `<div class="surface surface-pad uloc-state-box">
                <h3>Tìm địa điểm trực tiếp trên bản đồ FoodAI</h3>
                <p class="metric-note">Nhập tên món/địa điểm (ví dụ: <em>cà phê, phở bò, bánh mì, siêu thị</em>) cùng <strong>Khu vực</strong> (ví dụ: <em>Hải Châu, Đà Nẵng</em>) hoặc bật <strong>Vị trí của tôi</strong> rồi bấm <strong>Tìm địa điểm</strong>.</p>
            </div>`;
        } else if (!places.length) {
            listContentHtml = `<div class="surface surface-pad uloc-state-box">
                <h3>Không tìm thấy địa điểm khớp trong bán kính ${Number(s.radiusMeters).toLocaleString('vi-VN')} m</h3>
                <p class="metric-note">Hãy thử tăng bán kính lên 3.000–5.000 m, chọn "Tất cả danh mục" hoặc đổi từ khóa khác.</p>
                ${res.externalMapsFallbackUrl ? `<div class="discovery-actions-row" style="margin-top:10px">
                    <a class="secondary-button" href="${safeEsc(res.externalMapsFallbackUrl)}" target="_blank" rel="noopener noreferrer">Tra cứu thêm trên Google Maps ↗</a>
                </div>` : ''}
            </div>`;
        } else {
            listContentHtml = `<div class="uloc-results-meta">
                <strong>Tìm thấy ${places.length} địa điểm phù hợp</strong>
                <span class="metric-note">Khoảng cách đường chim bay từ tâm tìm kiếm</span>
            </div>
            <div class="uloc-cards-stack">
                ${places.map(p => {
                    const isSel = p.id === s.selectedPlaceId;
                    const distLabel = Number.isFinite(p.distanceMeters)
                        ? `Đường chim bay: ~${Math.round(p.distanceMeters).toLocaleString('vi-VN')} m`
                        : 'Chưa có khoảng cách';
                    return `<article class="surface surface-pad nearby-place uloc-place-card ${isSel ? 'is-selected' : ''}" data-uloc-card="${safeEsc(scopeId)}" data-place-id="${safeEsc(p.id)}">
                        <div class="discovery-place-top">
                            <span class="tag">${safeEsc(p.categoryLabelVi || 'Địa điểm')}</span>
                            ${p.matchLabelVi ? `<span class="tag discovery-match-tag">${safeEsc(p.matchLabelVi)}</span>` : ''}
                        </div>
                        <h3>${safeEsc(p.name)}</h3>
                        <p class="metric-note">${safeEsc(p.address || p.areaLabel || 'Chưa có địa chỉ đường phố chi tiết trên OpenStreetMap')}</p>
                        <p class="nearby-distance">${safeEsc(distLabel)}</p>
                        ${p.openingHours ? `<p class="metric-note">Giờ mở cửa (OSM): ${safeEsc(p.openingHours)}</p>` : ''}
                        ${p.phone ? `<p class="metric-note">Liên hệ: ${safeEsc(p.phone)}</p>` : ''}
                        ${p.matchDisclaimer ? `<p class="metric-note discovery-match-disclaimer">${safeEsc(p.matchDisclaimer)}</p>` : ''}
                        <p class="metric-note uloc-source-line">Nguồn: ${safeEsc(p.providerName || 'OpenStreetMap')} · ${safeEsc(p.attributionText || '© OpenStreetMap contributors')}</p>
                        <div class="nearby-card-actions">
                            <button type="button" class="secondary-button" data-action="uloc-focus-place" data-scope="${safeEsc(scopeId)}" data-place-id="${safeEsc(p.id)}" aria-pressed="${isSel}">${safeIcon('map-pin', 14)}<span>Xem trên bản đồ</span></button>
                            ${p.directionsUrl ? `<a class="primary-button" href="${safeEsc(p.directionsUrl)}" target="_blank" rel="noopener noreferrer" aria-label="Chỉ đường tới ${safeEsc(p.name)}">${safeIcon('navigation', 14)}<span>Chỉ đường ↗</span></a>` : ''}
                        </div>
                    </article>`;
                }).join('')}
            </div>`;
        }

        const showMap = Boolean(center) && s.mobilePane !== 'list';
        const showList = s.mobilePane !== 'map';

        return `<section class="uloc-workspace" data-uloc-scope="${safeEsc(scopeId)}" aria-label="Tìm kiếm địa điểm và bản đồ tương tác">
            ${dishBanner}
            <div class="surface surface-pad uloc-controls-card">
                <div class="uloc-controls-grid">
                    <label class="discovery-field">
                        <span>Tên quán / món ăn / từ khóa</span>
                        <input id="uloc-q-${safeEsc(scopeId)}" type="search" maxlength="100" placeholder="Ví dụ: cà phê, phở bò, bánh mì, chợ..." value="${safeEsc(s.query)}">
                    </label>
                    <label class="discovery-field">
                        <span>Danh mục</span>
                        <select id="uloc-cat-${safeEsc(scopeId)}">
                            <option value="ALL" ${s.category === 'ALL' ? 'selected' : ''}>Tất cả ăn uống &amp; cà phê</option>
                            <option value="RESTAURANT" ${s.category === 'RESTAURANT' ? 'selected' : ''}>Nhà hàng / Quán ăn</option>
                            <option value="CAFE" ${s.category === 'CAFE' ? 'selected' : ''}>Cà phê &amp; Đồ uống</option>
                            <option value="NOODLE_SHOP" ${s.category === 'NOODLE_SHOP' ? 'selected' : ''}>Phở / Bún / Mì</option>
                            <option value="RICE_SHOP" ${s.category === 'RICE_SHOP' ? 'selected' : ''}>Quán cơm</option>
                            <option value="STREET_FOOD" ${s.category === 'STREET_FOOD' ? 'selected' : ''}>Bánh mì &amp; Ăn nhanh</option>
                            <option value="GROCERY_MARKET" ${s.category === 'GROCERY_MARKET' ? 'selected' : ''}>Chợ &amp; Siêu thị thực phẩm</option>
                            <option value="SUPERMARKET" ${s.category === 'SUPERMARKET' ? 'selected' : ''}>Siêu thị</option>
                            <option value="MARKET" ${s.category === 'MARKET' ? 'selected' : ''}>Chợ truyền thống</option>
                        </select>
                    </label>
                    <label class="discovery-field">
                        <span>Bán kính</span>
                        <select id="uloc-rad-${safeEsc(scopeId)}">
                            ${[500, 1000, 2000, 3000, 5000].map(r => `<option value="${r}" ${s.radiusMeters === r ? 'selected' : ''}>≤ ${r.toLocaleString('vi-VN')} m</option>`).join('')}
                        </select>
                    </label>
                </div>

                <div class="uloc-location-bar">
                    <label class="discovery-field uloc-area-field">
                        <span>Khu vực tìm kiếm (không cần bật GPS)</span>
                        <input id="uloc-area-${safeEsc(scopeId)}" type="text" maxlength="100" placeholder="Ví dụ: Hải Châu, Đà Nẵng hoặc Quận 1, TP.HCM" value="${safeEsc(s.area)}">
                    </label>
                    <div class="uloc-action-buttons">
                        <button type="button" class="secondary-button" data-action="uloc-locate" data-scope="${safeEsc(scopeId)}" ${busyLoc ? 'disabled' : ''}>
                            ${safeIcon('locate-fixed', 15)}<span>${busyLoc ? 'Đang định vị…' : hasGps ? 'Cập nhật vị trí' : 'Lấy vị trí của tôi'}</span>
                        </button>
                        ${hasGps ? `<button type="button" class="quiet-button" data-action="uloc-clear-loc" data-scope="${safeEsc(scopeId)}">Xóa vị trí tạm</button>` : ''}
                        <button type="button" class="primary-button" data-action="uloc-search" data-scope="${safeEsc(scopeId)}" ${s.loading ? 'disabled' : ''}>
                            ${safeIcon('search', 15)}<span>${s.loading ? 'Đang tìm…' : 'Tìm địa điểm'}</span>
                        </button>
                    </div>
                </div>

                <div class="uloc-quick-chips" role="group" aria-label="Từ khóa gợi ý nhanh">
                    <span class="metric-note">Tìm nhanh:</span>
                    ${quickKeywords.map(kw => `<button type="button" class="chip ${s.query.toLowerCase() === kw ? 'is-selected' : ''}" data-action="uloc-quick-kw" data-scope="${safeEsc(scopeId)}" data-kw="${safeEsc(kw)}">${safeEsc(kw)}</button>`).join('')}
                </div>

                <label class="nearby-consent uloc-consent-row">
                    <input id="uloc-consent-${safeEsc(scopeId)}" type="checkbox" data-uloc-consent="${safeEsc(scopeId)}" ${s.consent && hasGps ? 'checked' : ''} ${!hasGps ? 'disabled' : ''}>
                    <span>Đồng ý dùng vị trí tạm thời từ trình duyệt để tìm địa điểm quanh tôi và hiển thị bản đồ OpenStreetMap (tự xóa sau tối đa 5 phút).</span>
                </label>
                ${locStatusLine}
                ${centerPickerHtml}
            </div>

            ${activeCenterBadge}

            ${center ? `<div class="uloc-mobile-toggle" role="tablist" aria-label="Chế độ xem trên màn hình nhỏ">
                <button type="button" class="chip ${s.mobilePane === 'both' ? 'is-selected' : ''}" data-action="uloc-pane" data-scope="${safeEsc(scopeId)}" data-pane="both">Danh sách &amp; Bản đồ</button>
                <button type="button" class="chip ${s.mobilePane === 'list' ? 'is-selected' : ''}" data-action="uloc-pane" data-scope="${safeEsc(scopeId)}" data-pane="list">Danh sách (${places.length})</button>
                <button type="button" class="chip ${s.mobilePane === 'map' ? 'is-selected' : ''}" data-action="uloc-pane" data-scope="${safeEsc(scopeId)}" data-pane="map">Bản đồ</button>
            </div>` : ''}

            <div class="uloc-split-layout ${center ? 'has-map' : 'no-map'}">
                <div class="uloc-list-column" ${showList ? '' : 'hidden'}>
                    ${listContentHtml}
                </div>
                <div class="uloc-map-column surface" ${center ? '' : 'hidden'} ${showMap ? '' : 'style="display:none"'}>
                    <div id="foodai-unified-map-${safeEsc(scopeId)}" class="unified-location-map" data-uloc-map="${safeEsc(scopeId)}" aria-label="Bản đồ tương tác địa điểm FoodAI"></div>
                    <footer class="uloc-map-footer">
                        <small>${safeEsc(res?.disclaimer || 'Khoảng cách là đường chim bay.')} · Dữ liệu bản đồ © <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap contributors (ODbL)</a>. Chỉ nút <strong>Chỉ đường</strong> mới mở Google Maps ở tab mới.</small>
                    </footer>
                </div>
            </div>
        </section>`;
    }

    async function handleAction(action, target, event) {
        const scopeId = target?.dataset?.scope || 'discovery';
        const s = getScope(scopeId);
        if (action === 'uloc-locate') {
            await requestBrowserLocation(scopeId, Boolean(event?.isTrusted ?? true));
            return true;
        }
        if (action === 'uloc-clear-loc') {
            clearBrowserLocation(scopeId);
            return true;
        }
        if (action === 'uloc-search') {
            await executeSearch(scopeId);
            return true;
        }
        if (action === 'uloc-quick-kw') {
            updateDraftFromDom(scopeId);
            s.query = target.dataset.kw || '';
            s.dishContext = null;
            if (['chợ', 'siêu thị'].includes(s.query.toLowerCase())) {
                s.category = s.query.toLowerCase() === 'chợ' ? 'MARKET' : 'SUPERMARKET';
                s.mode = 'grocery';
            } else if (s.query.toLowerCase() === 'cà phê') {
                s.category = 'CAFE';
                s.mode = 'restaurant';
            } else {
                s.category = 'ALL';
                s.mode = 'restaurant';
            }
            const loc = window.FoodAILocation?.getSnapshot?.();
            if ((s.consent && loc?.status === 'success' && loc.position) || (s.area && s.area.trim())) {
                await executeSearch(scopeId);
            } else if (typeof render === 'function') {
                render();
            }
            return true;
        }
        if (action === 'uloc-focus-place') {
            selectPlace(scopeId, target.dataset.placeId, false);
            return true;
        }
        if (action === 'uloc-clear-dish') {
            clearDishContext(scopeId);
            if (typeof render === 'function') render();
            return true;
        }
        if (action === 'uloc-center-pref') {
            s.centerPreference = target.dataset.pref === 'BROWSER' ? 'BROWSER' : 'AREA';
            await executeSearch(scopeId);
            return true;
        }
        if (action === 'uloc-pane') {
            s.mobilePane = ['both', 'list', 'map'].includes(target.dataset.pane) ? target.dataset.pane : 'both';
            if (typeof render === 'function') render();
            return true;
        }
        return false;
    }

    return Object.freeze({
        getScope,
        resetScope,
        resetAll,
        destroyMap,
        destroyIfDetached,
        syncMount,
        setDishContext,
        clearDishContext,
        executeSearch,
        selectPlace,
        renderWorkspace,
        handleAction
    });
})();
