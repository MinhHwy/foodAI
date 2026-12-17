package com.foodai.backend.discovery;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiException;
import com.foodai.backend.discovery.poi.OverturePoi;
import com.foodai.backend.discovery.poi.PoiSearchService;
import com.foodai.backend.discovery.poi.PoiPlacesException;
import com.foodai.backend.common.error.ApiExceptionHandler.ProblemError;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for Discovery Food Feed and Food Gacha (Phase A).
 */
@RestController
@Validated
@RequestMapping("/api/v1/discovery")
public class DiscoveryController {

    private static final String GOOGLE_MAPS_SEARCH_BASE = "https://www.google.com/maps/search/?api=1&query=";
    private static final String DISCLAIMER = "Dữ liệu địa điểm từ Overture Maps Foundation. Chưa xác minh tình trạng hoạt động, giờ mở cửa hoặc thực đơn.";

    private final DiscoveryService discoveryService;
    private final PoiSearchService poiSearchService;
    private final ObjectMapper objectMapper;
    private final com.foodai.backend.places.UnifiedLocationService unifiedLocationService;

    public DiscoveryController(
            DiscoveryService discoveryService,
            PoiSearchService poiSearchService,
            ObjectMapper objectMapper) {
        this(discoveryService, poiSearchService, objectMapper, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DiscoveryController(
            DiscoveryService discoveryService,
            PoiSearchService poiSearchService,
            ObjectMapper objectMapper,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            com.foodai.backend.places.UnifiedLocationService unifiedLocationService) {
        this.discoveryService = discoveryService;
        this.poiSearchService = poiSearchService;
        this.objectMapper = objectMapper;
        this.unifiedLocationService = unifiedLocationService;
    }

    @GetMapping("/feed")
    public ResponseEntity<DiscoveryContract.FeedResponse> feed(
            @AuthenticationPrincipal CurrentUser user,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "ALL") DiscoveryContract.MealType mealType,
            @RequestParam(defaultValue = "ALL") DiscoveryContract.Mode mode,
            @RequestParam(required = false) @Size(max = 40) String category,
            @RequestParam(required = false) @Min(1) @Max(100000000) BigDecimal maxBudgetVnd,
            @RequestParam(required = false) @Size(max = 100) String region,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        if (user == null || user.userId() == null) {
            throw new ApiException.UnauthorizedException("Vui lòng đăng nhập để khám phá món ăn.");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(discoveryService.getFeed(user.userId(), q, mealType, mode, category, maxBudgetVnd, region, page, size));
    }

    @PostMapping("/gacha")
    public ResponseEntity<DiscoveryContract.GachaResponse> gacha(
            @AuthenticationPrincipal CurrentUser user,
            @Valid @RequestBody(required = false) DiscoveryContract.GachaRequest request) {
        if (user == null || user.userId() == null) {
            throw new ApiException.UnauthorizedException("Vui lòng đăng nhập để sử dụng Food Gacha.");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(discoveryService.spinGacha(user.userId(), request));
    }

    @GetMapping("/places")
    public ResponseEntity<DiscoveryContract.PlacesResponse> places(
            @AuthenticationPrincipal CurrentUser user,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "ALL") DiscoveryContract.PoiCategory category,
            @RequestParam(required = false) String area,
            @RequestParam(required = false) String dishQuery,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lon,
            @RequestParam(defaultValue = "2000") int radiusMeters,
            @RequestParam(defaultValue = "false") boolean consent,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {

        if (user == null || user.userId() == null) {
            throw new ApiException.UnauthorizedException("Vui lòng đăng nhập để tìm địa điểm.");
        }

        if ((q != null && q.length() > 100) || (area != null && area.length() > 100)
                || (dishQuery != null && dishQuery.length() > 100)
                || limit < 1 || limit > 20 || radiusMeters < 100 || radiusMeters > 5000) {
            throw PoiPlacesException.badRequest("INVALID_FILTER", "Bộ lọc không hợp lệ.");
        }
        if (lat != null || lon != null) {
            if (lat == null || lon == null) {
                throw PoiPlacesException.badRequest("INVALID_COORDINATES",
                        "Vui lòng cung cấp cả latitude và longitude.");
            }
            if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                throw PoiPlacesException.badRequest("INVALID_COORDINATES",
                        "Tọa độ không hợp lệ.");
            }
            if (!consent) {
                throw PoiPlacesException.badRequest("CONSENT_REQUIRED",
                        "Vui lòng cấp quyền truy cập vị trí để tìm kiếm theo khoảng cách.");
            }
        }

        OverturePoi.CanonicalCategory dbCategory = resolveCategory(category);

        try {
            PoiSearchService.SearchResult result = poiSearchService.search(
                    q, dbCategory, area, dishQuery, lat, lon, radiusMeters, consent, cursor, limit);

            List<DiscoveryContract.CanonicalPoi> places = new ArrayList<>();
            for (PoiSearchService.ScoredPoi sp : result.places()) {
                places.add(mapToCanonicalPoi(sp));
            }

            DiscoveryContract.GoogleMapsFallback fallback = null;
            if (places.isEmpty()) {
                String searchQuery = (q != null && !q.isBlank() ? q.trim() : "quán ăn")
                        + (area != null && !area.isBlank() ? " " + area.trim() : " gần đây");
                String url = GOOGLE_MAPS_SEARCH_BASE
                        + URLEncoder.encode(searchQuery, StandardCharsets.UTF_8).replace("+", "%20");
                fallback = new DiscoveryContract.GoogleMapsFallback(url, "Tìm trên Google Maps");
            }

            DiscoveryContract.PlacesPagination pagination = new DiscoveryContract.PlacesPagination(
                    cursor,
                    result.nextCursor(),
                    limit,
                    result.totalApprox(),
                    result.hasMore());

            DiscoveryContract.PlacesResponse response = new DiscoveryContract.PlacesResponse(
                    "overture-dn",
                    false,
                    result.snapshotVersion(),
                    PoiSearchService.POLICY_VERSION,
                    true,
                    DISCLAIMER,
                    places,
                    pagination,
                    fallback);

            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(response);

        } catch (ApiException e) {
            if (e.getStatus().value() == 503 && unifiedLocationService != null) {
                return fallbackToUnifiedLivePlaces(user.userId(), q, category, area, dishQuery, lat, lon, radiusMeters, consent, cursor, limit);
            }
            throw e;
        } catch (Exception e) {
            if (unifiedLocationService != null) {
                return fallbackToUnifiedLivePlaces(user.userId(), q, category, area, dishQuery, lat, lon, radiusMeters, consent, cursor, limit);
            }
            throw PoiPlacesException.unavailable();
        }
    }

    private ResponseEntity<DiscoveryContract.PlacesResponse> fallbackToUnifiedLivePlaces(
            Long userId,
            String q,
            DiscoveryContract.PoiCategory category,
            String area,
            String dishQuery,
            Double lat,
            Double lon,
            int radiusMeters,
            boolean consent,
            String cursor,
            int limit) {
        boolean hasGeo = consent && lat != null && lon != null;
        boolean hasArea = area != null && !area.isBlank();
        if (!hasGeo && !hasArea) {
            String searchQuery = (q != null && !q.isBlank() ? q.trim() : "quán ăn") + " gần đây";
            DiscoveryContract.GoogleMapsFallback fb = new DiscoveryContract.GoogleMapsFallback(
                    GOOGLE_MAPS_SEARCH_BASE + URLEncoder.encode(searchQuery, StandardCharsets.UTF_8).replace("+", "%20"),
                    "Tìm trên Google Maps");
            DiscoveryContract.PlacesResponse emptyPrompt = new DiscoveryContract.PlacesResponse(
                    "openstreetmap-live",
                    false,
                    "live",
                    PoiSearchService.POLICY_VERSION,
                    true,
                    "Hãy bấm \"Dùng vị trí của tôi\" hoặc nhập khu vực (ví dụ: Hải Châu, Đà Nẵng) để tìm địa điểm trực tiếp trên bản đồ FoodAI.",
                    List.of(),
                    new DiscoveryContract.PlacesPagination(cursor, null, limit, 0L, false),
                    fb);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(emptyPrompt);
        }
        try {
            var liveReq = new com.foodai.backend.places.UnifiedLocationService.SearchRequest(
                    q, dishQuery, null, null, null,
                    category == DiscoveryContract.PoiCategory.GROCERY_MARKET ? "grocery" : "restaurant",
                    category == null ? "ALL" : category.name(),
                    area, lat, lon, consent, "AUTO", radiusMeters, limit);
            var liveRes = unifiedLocationService.search(userId, liveReq);
            List<DiscoveryContract.CanonicalPoi> mapped = new ArrayList<>();
            for (var p : liveRes.places()) {
                DiscoveryContract.PoiAttribution attr = new DiscoveryContract.PoiAttribution(
                        p.providerName() != null ? p.providerName() : "OpenStreetMap",
                        "ODbL 1.0",
                        "live",
                        null,
                        List.of(new DiscoveryContract.PoiSource(
                                "OpenStreetMap Contributors", p.id(), "poi", "ODbL 1.0",
                                "https://www.openstreetmap.org/copyright", null)));
                DiscoveryContract.PoiOptionalFields opt = new DiscoveryContract.PoiOptionalFields(
                        null, null, null, p.openingHours(), p.phone(), null, "UNKNOWN", "NONE");
                mapped.add(new DiscoveryContract.CanonicalPoi(
                        p.id(), p.name(), p.canonicalCategory(), p.categories(),
                        p.address(), p.areaLabel(),
                        BigDecimal.valueOf(p.latitude()), BigDecimal.valueOf(p.longitude()),
                        (int) p.distanceMeters(), "STRAIGHT_LINE",
                        p.directionsUrl(), "SOURCE_BACKED", attr, opt,
                        p.matchType(), p.matchDisclaimer()));
            }
            DiscoveryContract.GoogleMapsFallback fb = mapped.isEmpty()
                    ? new DiscoveryContract.GoogleMapsFallback(liveRes.externalMapsFallbackUrl(), "Tìm trên Google Maps")
                    : null;
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                    new DiscoveryContract.PlacesResponse(
                            liveRes.providerId(), false, "live", PoiSearchService.POLICY_VERSION,
                            true, liveRes.disclaimer(), mapped,
                            new DiscoveryContract.PlacesPagination(cursor, null, limit, mapped.size(), false),
                            fb));
        } catch (com.foodai.backend.places.PlacesFailure pf) {
            if (pf.status() == 400) {
                throw PoiPlacesException.badRequest(pf.code(), pf.getMessage());
            }
            throw PoiPlacesException.unavailable();
        }
    }

    public record PlacesError(int status, String error, String message) {}

    @ExceptionHandler(PoiPlacesException.class)
    public ResponseEntity<PlacesError> placesError(PoiPlacesException ex) {
        return ResponseEntity.status(ex.getStatus()).cacheControl(CacheControl.noStore())
                .body(new PlacesError(ex.getStatus().value(), ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<?> parameterTypeError(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        if (!request.getRequestURI().equals(request.getContextPath() + "/api/v1/discovery/places")) {
            // Preserve the shared handler's existing Phase A status and envelope.
            return ProblemError.of(HttpStatus.BAD_REQUEST,
                    "Kiểu dữ liệu không hợp lệ cho trường '" + ex.getName() + "'.");
        }
        String code = "lat".equals(ex.getName()) || "lon".equals(ex.getName())
                ? "INVALID_COORDINATES" : "INVALID_FILTER";
        return placesError(PoiPlacesException.badRequest(code, "Tham số tìm kiếm không hợp lệ."));
    }

    private OverturePoi.CanonicalCategory resolveCategory(DiscoveryContract.PoiCategory category) {
        if (category == null || category == DiscoveryContract.PoiCategory.ALL) return null;
        try {
            return OverturePoi.CanonicalCategory.valueOf(category.name());
        } catch (IllegalArgumentException e) {
            throw PoiPlacesException.badRequest("INVALID_FILTER", "Bộ lọc không hợp lệ.");
        }
    }

    private DiscoveryContract.CanonicalPoi mapToCanonicalPoi(PoiSearchService.ScoredPoi sp) {
        OverturePoi poi = sp.poi();
        Integer distMeters = sp.distanceMeters() != null ? (int) Math.round(sp.distanceMeters()) : null;
        String distType = distMeters != null ? "STRAIGHT_LINE" : null;

        String gmapsUrl = GOOGLE_MAPS_SEARCH_BASE
                + poi.getLatitude().toPlainString() + "%2C" + poi.getLongitude().toPlainString();

        List<String> rawCats;
        try {
            rawCats = objectMapper.readValue(poi.getRawCategories(), new TypeReference<>() {});
        } catch (Exception e) {
            rawCats = List.of();
        }

        if (!com.foodai.backend.discovery.poi.PoiAttributionCodec.valid(poi.getSourceAttribution())) {
            throw new IllegalStateException("Stored POI attribution does not satisfy Contract v2");
        }
        DiscoveryContract.PoiAttribution attribution = objectMapper.readValue(
                poi.getSourceAttribution(), DiscoveryContract.PoiAttribution.class);

        DiscoveryContract.PoiOptionalFields optionalFields = new DiscoveryContract.PoiOptionalFields(
                null, null, null, null,
                poi.getPhone(),
                null,
                poi.getOperationalStatus() != null ? poi.getOperationalStatus().name() : "UNKNOWN",
                poi.getMenuEvidence() != null ? poi.getMenuEvidence().name() : "NONE");

        return new DiscoveryContract.CanonicalPoi(
                "overture:" + poi.getOvertureId(),
                poi.getName(),
                poi.getCanonicalCategory() != null ? poi.getCanonicalCategory().name() : null,
                rawCats,
                poi.getAddress(),
                poi.getAreaLabel(),
                poi.getLatitude(),
                poi.getLongitude(),
                distMeters,
                distType,
                gmapsUrl,
                "SOURCE_BACKED",
                attribution,
                optionalFields,
                sp.matchType(),
                sp.matchDisclaimer());
    }
}
