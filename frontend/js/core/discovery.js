// DISCOVERY-POI-INTEGRATION-01: Provider-agnostic Discovery Core (Phase B).
// Uses real Backend GET /api/v1/discovery/places by default; Mock POI is strictly isolated to explicit dev/test calls.
(function (root) {
    const GOOGLE_MAPS_BASE = 'https://www.google.com/maps/search/?api=1&query=';

    function normalizeVietnamese(str) {
        return String(str || '')
            .replace(/\([^)]*\)/g, ' ')
            .normalize('NFD')
            .replace(/[\u0300-\u036f]/g, '')
            .replace(/đ/g, 'd')
            .replace(/Đ/g, 'D')
            .toLowerCase()
            .replace(/\s+/g, ' ')
            .trim();
    }

    function haversineMeters(lat1, lon1, lat2, lon2) {
        const toRad = d => (d * Math.PI) / 180;
        const R = 6371000;
        const dLat = toRad(lat2 - lat1);
        const dLon = toRad(lon2 - lon1);
        const a = Math.sin(dLat / 2) ** 2
            + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
        return Math.round(R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
    }

    function isDevOrTestRuntime(envOverride = null) {
        if (typeof envOverride === 'boolean') return envOverride;
        if (root && root.__FOODAI_ENABLE_MOCK_POI__ === true) return true;
        if (root && root.__FOODAI_ENABLE_MOCK_POI__ === false) return false;
        const host = root?.location?.hostname || '';
        return host === '127.0.0.1' || host === 'localhost' || host === '';
    }

    function sanitizeHttpUrl(rawUrl) {
        if (typeof rawUrl !== 'string' || !rawUrl.trim()) return null;
        try {
            const parsed = new URL(rawUrl.trim());
            if (parsed.protocol === 'http:' || parsed.protocol === 'https:') {
                return parsed.toString();
            }
        } catch {
            return null;
        }
        return null;
    }

    function buildGoogleMapsPlaceSearchUrl({ query = '', area = '' } = {}) {
        const q = String(query || '').trim();
        const a = String(area || '').trim();
        let combined = 'quán ăn gần đây';
        if (q && a) combined = `${q} ${a}`;
        else if (q) combined = `${q} gần đây`;
        else if (a) combined = `quán ăn ${a}`;
        return GOOGLE_MAPS_BASE + encodeURIComponent(combined);
    }

    function normalizeAttribution(rawAttr) {
        if (!rawAttr || typeof rawAttr !== 'object') return null;
        const sources = Array.isArray(rawAttr.sources)
            ? rawAttr.sources
                .filter(s => s && typeof s === 'object')
                .map(s => Object.freeze({
                    sourceName: String(s.sourceName || 'Nguồn dữ liệu'),
                    recordId: s.recordId ? String(s.recordId) : null,
                    property: s.property ? String(s.property) : null,
                    license: s.license ? String(s.license) : null,
                    licenseUrl: sanitizeHttpUrl(s.licenseUrl),
                    updateTime: s.updateTime ? String(s.updateTime) : null
                }))
            : [];
        return Object.freeze({
            sourceName: String(rawAttr.sourceName || 'Overture Maps Foundation'),
            license: rawAttr.license ? String(rawAttr.license) : null,
            release: rawAttr.release ? String(rawAttr.release) : null,
            checkedAt: rawAttr.checkedAt ? String(rawAttr.checkedAt) : null,
            sources: Object.freeze(sources)
        });
    }

    function normalizeCanonicalPoi(raw) {
        if (!raw || typeof raw !== 'object') return null;
        const opt = raw.optionalFields && typeof raw.optionalFields === 'object' ? raw.optionalFields : {};
        const safeMapsUrl = sanitizeHttpUrl(raw.googleMapsUrl)
            || buildGoogleMapsPlaceSearchUrl({ query: raw.name, area: raw.areaLabel });
        const hasDistance = Number.isFinite(raw.distanceMeters);
        return Object.freeze({
            id: String(raw.id || ''),
            name: String(raw.name || 'Địa điểm chưa rõ tên'),
            canonicalCategory: String(raw.canonicalCategory || 'RESTAURANT'),
            rawCategories: Array.isArray(raw.rawCategories) ? raw.rawCategories : [],
            address: raw.address ? String(raw.address) : null,
            areaLabel: raw.areaLabel ? String(raw.areaLabel) : null,
            latitude: Number.isFinite(raw.latitude) ? raw.latitude : null,
            longitude: Number.isFinite(raw.longitude) ? raw.longitude : null,
            distanceMeters: hasDistance ? raw.distanceMeters : null,
            distanceType: hasDistance ? (raw.distanceType || 'STRAIGHT_LINE') : null,
            googleMapsUrl: safeMapsUrl,
            dataQualityTier: raw.isMock === true ? 'MOCK' : String(raw.dataQualityTier || 'SOURCE_BACKED'),
            sourceAttribution: normalizeAttribution(raw.sourceAttribution),
            optionalFields: Object.freeze({
                rating: null,
                reviewCount: null,
                priceLevel: null,
                openingHours: null,
                phone: opt.phone ? String(opt.phone) : null,
                imageUrl: null, // Never fabricate or reuse dish images as restaurant photos
                operationalStatus: opt.operationalStatus || 'UNKNOWN',
                menuEvidence: 'NONE'
            }),
            isMock: raw.isMock === true
        });
    }

    function normalizePlacesResponse(raw, query = {}) {
        const places = Array.isArray(raw?.places)
            ? raw.places.map(normalizeCanonicalPoi).filter(Boolean)
            : [];
        const pag = raw?.pagination && typeof raw.pagination === 'object' ? raw.pagination : {};
        const fallbackRaw = raw?.googleMapsFallback;
        const googleMapsFallback = fallbackRaw && typeof fallbackRaw === 'object'
            ? Object.freeze({
                url: sanitizeHttpUrl(fallbackRaw.url) || buildGoogleMapsPlaceSearchUrl({ query: query.q, area: query.area }),
                label: String(fallbackRaw.label || 'Tìm trên Google Maps')
            })
            : null;
        return {
            providerId: String(raw?.providerId || 'overture-dn'),
            isMock: raw?.isMock === true,
            snapshotVersion: raw?.snapshotVersion ? String(raw.snapshotVersion) : null,
            qualityPolicyVersion: raw?.qualityPolicyVersion ? String(raw.qualityPolicyVersion) : null,
            attributionRequired: raw?.attributionRequired !== false,
            disclaimer: raw?.disclaimer ? String(raw.disclaimer) : '',
            unavailableReason: raw?.unavailableReason ? String(raw.unavailableReason) : null,
            places,
            pagination: {
                cursor: pag.cursor || null,
                nextCursor: pag.nextCursor || null,
                limit: Number.isFinite(pag.limit) ? pag.limit : 20,
                totalApprox: Number.isFinite(pag.totalApprox) ? pag.totalApprox : places.length,
                hasMore: Boolean(pag.hasMore && pag.nextCursor)
            },
            googleMapsFallback
        };
    }

    function filterMockPlaces(fixture, query = {}) {
        const places = Array.isArray(fixture?.places) ? fixture.places.map(normalizeCanonicalPoi).filter(Boolean) : [];
        const qNorm = normalizeVietnamese(query.q);
        const areaNorm = normalizeVietnamese(query.area);
        const cat = String(query.category || 'ALL').toUpperCase();
        const hasCoords = query.consent === true && Number.isFinite(query.lat) && Number.isFinite(query.lon);
        const maxRadius = Number.isFinite(query.radiusMeters) ? query.radiusMeters : 5000;

        const filtered = [];
        for (const p of places) {
            if (cat !== 'ALL' && p.canonicalCategory !== cat) continue;
            if (qNorm) {
                const hay = normalizeVietnamese(`${p.name} ${p.rawCategories.join(' ')} ${p.address || ''}`);
                if (!hay.includes(qNorm)) continue;
            }
            if (areaNorm) {
                const areaHay = normalizeVietnamese(`${p.areaLabel || ''} ${p.address || ''}`);
                if (!areaHay.includes(areaNorm)) continue;
            }
            let distanceMeters = p.distanceMeters;
            if (hasCoords && Number.isFinite(p.latitude) && Number.isFinite(p.longitude)) {
                distanceMeters = haversineMeters(query.lat, query.lon, p.latitude, p.longitude);
                if (distanceMeters > maxRadius) continue;
            }
            filtered.push({ ...p, distanceMeters });
        }
        if (hasCoords) {
            filtered.sort((a, b) => (a.distanceMeters ?? 999999) - (b.distanceMeters ?? 999999));
        }
        return {
            providerId: fixture?.providerId || 'mock-danang-v1',
            isMock: true,
            snapshotVersion: null,
            qualityPolicyVersion: null,
            attributionRequired: true,
            disclaimer: fixture?.disclaimer || 'Dữ liệu mẫu phục vụ phát triển (Mock).',
            unavailableReason: null,
            places: filtered.slice(0, 20),
            pagination: { cursor: null, nextCursor: null, limit: 20, totalApprox: filtered.length, hasMore: false },
            googleMapsFallback: filtered.length === 0
                ? { url: buildGoogleMapsPlaceSearchUrl({ query: query.q, area: query.area }), label: 'Tìm trên Google Maps' }
                : null
        };
    }

    let cachedMockFixture = null;

    async function searchPlaces(
        query = {},
        {
            placesApi = (typeof discoveryApi !== 'undefined' && typeof discoveryApi.places === 'function' ? discoveryApi.places : null),
            fetcher = (...args) => fetch(...args),
            allowMock = null,
            useMock = false
        } = {}
    ) {
        if (useMock === true) {
            if (!isDevOrTestRuntime(allowMock)) {
                return {
                    providerId: 'unconfigured-phase-b',
                    isMock: false,
                    attributionRequired: false,
                    disclaimer: 'Nguồn dữ liệu mẫu bị vô hiệu hóa ở môi trường chạy thật. Bạn có thể tìm trực tiếp trên Google Maps.',
                    places: [],
                    unavailableReason: 'LIVE_PROVIDER_PENDING_PHASE_B',
                    pagination: { cursor: null, nextCursor: null, limit: 20, totalApprox: 0, hasMore: false },
                    googleMapsFallback: { url: buildGoogleMapsPlaceSearchUrl({ query: query.q, area: query.area }), label: 'Tìm trên Google Maps' }
                };
            }
            if (!cachedMockFixture) {
                const res = await fetcher('data/discovery-poi-mock.v1.json', { credentials: 'omit' });
                if (!res.ok) throw new Error('Không tải được dữ liệu mẫu địa điểm.');
                cachedMockFixture = await res.json();
            }
            return filterMockPlaces(cachedMockFixture, query);
        }

        if (typeof placesApi !== 'function') {
            return {
                providerId: 'unconfigured-phase-b',
                isMock: false,
                attributionRequired: false,
                disclaimer: 'Chưa kết nối được API địa điểm trực tiếp. Bạn có thể tìm trực tiếp trên Google Maps.',
                places: [],
                unavailableReason: 'PROVIDER_UNAVAILABLE',
                pagination: { cursor: null, nextCursor: null, limit: 20, totalApprox: 0, hasMore: false },
                googleMapsFallback: { url: buildGoogleMapsPlaceSearchUrl({ query: query.q, area: query.area }), label: 'Tìm trên Google Maps' }
            };
        }

        try {
            const raw = await placesApi({
                q: query.q || '',
                dishQuery: query.dishQuery || '',
                category: query.category || 'ALL',
                area: query.area || '',
                lat: query.lat,
                lon: query.lon,
                radiusMeters: query.radiusMeters,
                consent: query.consent === true,
                cursor: query.cursor || null,
                limit: query.limit || 20
            });
            return normalizePlacesResponse(raw, query);
        } catch (err) {
            const code = err?.code || err?.error || '';
            if (err?.status === 503 || code === 'PROVIDER_UNAVAILABLE') {
                return {
                    providerId: 'overture-dn',
                    isMock: false,
                    attributionRequired: false,
                    disclaimer: err?.message || 'Nguồn địa điểm Overture tạm thời chưa sẵn sàng. Bạn có thể tìm trực tiếp trên Google Maps.',
                    places: [],
                    unavailableReason: 'PROVIDER_UNAVAILABLE',
                    pagination: { cursor: null, nextCursor: null, limit: 20, totalApprox: 0, hasMore: false },
                    googleMapsFallback: { url: buildGoogleMapsPlaceSearchUrl({ query: query.q, area: query.area }), label: 'Tìm trên Google Maps' }
                };
            }
            throw err;
        }
    }

    const api = Object.freeze({
        normalizeVietnamese,
        isDevOrTestRuntime,
        sanitizeHttpUrl,
        buildGoogleMapsPlaceSearchUrl,
        normalizeCanonicalPoi,
        normalizePlacesResponse,
        filterMockPlaces,
        searchPlaces,
        resetMockCache: () => { cachedMockFixture = null; }
    });

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.FoodAIDiscovery = api;
    }
})(typeof window !== 'undefined' ? window : globalThis);
