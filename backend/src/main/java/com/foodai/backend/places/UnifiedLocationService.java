package com.foodai.backend.places;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.foodai.backend.entity.Food;
import com.foodai.backend.repository.FoodRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Authoritative Unified Location Search Engine shared by:
 * - Discovery (user-driven place & food keyword search)
 * - Nearby (nearby restaurants, cafes, markets & grocery stores)
 * - Personalized Eat Out (dish-to-place workflow)
 * - Cook at Home (ingredient & grocery shopping)
 * - Admin Location Monitoring
 *
 * Never fabricates businesses, ratings, hours, distances, or menu availability.
 * Never logs or persists user coordinates.
 */
@Service
public class UnifiedLocationService {

    public record SearchRequest(
            String query,
            String dishQuery,
            Long foodId,
            String variantNameVi,
            String portionLabelVi,
            String mode,
            String category,
            String area,
            Double latitude,
            Double longitude,
            Boolean consent,
            String centerPreference,
            Integer radiusMeters,
            Integer limit) {
        @Override
        public String toString() {
            return "UnifiedLocationSearchRequest[redacted]";
        }
    }

    public record SearchCenter(
            String source,
            String label,
            double latitude,
            double longitude,
            int radiusMeters,
            boolean hasAlsoBrowserLocation,
            boolean hasAlsoManualArea) {
        @Override
        public String toString() {
            return "SearchCenter[redacted]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record UnifiedPlace(
            String id,
            String name,
            String canonicalCategory,
            String categoryLabelVi,
            List<String> categories,
            String address,
            String areaLabel,
            double latitude,
            double longitude,
            long distanceMeters,
            String distanceType,
            String openingHours,
            String phone,
            String matchType,
            String matchLabelVi,
            String matchDisclaimer,
            String providerName,
            String attributionText,
            String attributionUrl,
            String directionsUrl,
            String externalSearchUrl) {
        @Override
        public String toString() {
            return "UnifiedPlace[redacted]";
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DishContext(
            Long foodId,
            String dishNameVi,
            String variantNameVi,
            String portionLabelVi,
            String searchKeyword,
            String menuDisclaimer) {}

    public record SearchResponse(
            String providerId,
            String providerLabel,
            String attributionHtmlText,
            String attributionLicense,
            String attributionUrl,
            String disclaimer,
            SearchCenter searchCenter,
            DishContext dishContext,
            List<UnifiedPlace> places,
            int limit,
            String externalMapsFallbackUrl) {
        @Override
        public String toString() {
            return "UnifiedLocationSearchResponse[count=" + (places == null ? 0 : places.size()) + "]";
        }
    }

    public record ProviderStatus(
            String activePrimaryProvider,
            boolean geoapifyConfigured,
            boolean osmLiveEnabled,
            boolean leafletMapReady,
            String attributionNotice) {}

    private static final Set<String> STOP_TOKENS = Set.of("quan", "nha", "hang", "tiem", "mon", "an", "ngon", "gan", "day");

    private final PlacesService geoapifyPlacesService;
    private final OsmLocationClient osmClient;
    private final FoodRepository foodRepository;
    private final PlacesBudget budget;
    private final String geoapifyKey;

    @Autowired
    public UnifiedLocationService(
            PlacesService geoapifyPlacesService,
            OsmLocationClient osmClient,
            @Autowired(required = false) FoodRepository foodRepository,
            @Value("${GEOAPIFY_API_KEY:${geoapify.api-key:}}") String geoapifyKey,
            @Value("${FOODAI_PLACES_DAILY_LIMIT:1000}") int dailyLimit) {
        this(geoapifyPlacesService, osmClient, foodRepository, geoapifyKey, new PlacesBudget(Clock.systemUTC(), dailyLimit));
    }

    public UnifiedLocationService(
            PlacesService geoapifyPlacesService,
            OsmLocationClient osmClient,
            FoodRepository foodRepository,
            String geoapifyKey,
            PlacesBudget budget) {
        this.geoapifyPlacesService = geoapifyPlacesService;
        this.osmClient = osmClient;
        this.foodRepository = foodRepository;
        this.geoapifyKey = geoapifyKey == null ? "" : geoapifyKey.strip();
        this.budget = budget;
    }

    public ProviderStatus providerStatus() {
        boolean geoReady = !geoapifyKey.isBlank();
        boolean osmReady = osmClient != null && osmClient.isEnabled();
        String primary = geoReady ? "GEOAPIFY_AND_OPENSTREETMAP"
                : osmReady ? "OPENSTREETMAP_LIVE"
                : "NONE";
        return new ProviderStatus(
                primary,
                geoReady,
                osmReady,
                true,
                "© OpenStreetMap contributors (ODbL)" + (geoReady ? " · Powered by Geoapify" : " · Photon / Nominatim OpenStreetMap"));
    }

    public SearchResponse search(Long userId, SearchRequest req) {
        if (req == null) {
            throw new PlacesFailure(400, "INVALID_SEARCH", "Yêu cầu tìm kiếm địa điểm không hợp lệ.");
        }
        int radius = req.radiusMeters() == null ? 2000 : req.radiusMeters();
        if (radius < 100 || radius > 5000) {
            throw new PlacesFailure(400, "INVALID_RADIUS", "Bán kính tìm kiếm phải nằm trong khoảng 100 m đến 5.000 m.");
        }
        int limit = req.limit() == null ? 20 : req.limit();
        if (limit < 1 || limit > 20) {
            throw new PlacesFailure(400, "INVALID_LIMIT", "Số lượng kết quả tối đa là 20 địa điểm.");
        }
        String query = cleanText(req.query(), 100, "INVALID_QUERY", "Từ khóa tìm kiếm tối đa 100 ký tự.");
        String dishQuery = cleanText(req.dishQuery(), 100, "INVALID_QUERY", "Tên món tìm kiếm tối đa 100 ký tự.");
        String area = cleanText(req.area(), 100, "INVALID_AREA", "Tên khu vực tối đa 100 ký tự.");

        boolean coordsProvided = req.latitude() != null || req.longitude() != null;
        if (coordsProvided) {
            if (req.latitude() == null || req.longitude() == null
                    || !Double.isFinite(req.latitude()) || !Double.isFinite(req.longitude())
                    || Math.abs(req.latitude()) > 90.0 || Math.abs(req.longitude()) > 180.0) {
                throw new PlacesFailure(400, "INVALID_COORDINATES", "Tọa độ vị trí không hợp lệ.");
            }
            if (!Boolean.TRUE.equals(req.consent())) {
                throw new PlacesFailure(400, "CONSENT_REQUIRED",
                        "Vui lòng xác nhận đồng ý sử dụng vị trí tạm thời trước khi tìm quanh vị trí của bạn.");
            }
        }

        boolean hasConsentedBrowser = coordsProvided && Boolean.TRUE.equals(req.consent());
        boolean hasManualArea = area != null && !area.isBlank();

        if (!hasConsentedBrowser && !hasManualArea) {
            throw new PlacesFailure(400, "LOCATION_OR_AREA_REQUIRED",
                    "Vui lòng lấy vị trí tạm của bạn (kèm đồng ý) hoặc nhập khu vực cần tìm (ví dụ: Hải Châu, Đà Nẵng). FoodAI không tự ý mặc định sang thành phố khác.");
        }

        budget.acquire(userId);

        String pref = req.centerPreference() == null ? "AUTO" : req.centerPreference().strip().toUpperCase(Locale.ROOT);
        boolean useManualCenter = hasManualArea && (!hasConsentedBrowser || !"BROWSER".equals(pref));

        double centerLat;
        double centerLon;
        String centerSource;
        String centerLabel;
        if (useManualCenter) {
            OsmLocationClient.GeocodedArea geocoded = osmClient.geocodeArea(area);
            centerLat = geocoded.latitude();
            centerLon = geocoded.longitude();
            centerSource = "MANUAL_AREA";
            centerLabel = "Khu vực đã nhập: " + area;
        } else {
            centerLat = req.latitude();
            centerLon = req.longitude();
            centerSource = "BROWSER_LOCATION";
            centerLabel = "Vị trí tạm từ trình duyệt";
        }

        SearchCenter searchCenter = new SearchCenter(
                centerSource, centerLabel, centerLat, centerLon, radius, hasConsentedBrowser, hasManualArea);

        String resolvedMode = normalizeMode(req.mode(), req.category(), query);
        String canonicalCat = normalizeCanonicalCategory(resolvedMode, req.category(), query, dishQuery);
        DishContext dishCtx = buildDishContext(req.foodId(), dishQuery, req.variantNameVi(), req.portionLabelVi());
        String effectiveKeyword = dishCtx != null ? dishCtx.searchKeyword() : query;

        List<CandidatePoi> candidates = new ArrayList<>();
        String providerId;
        String providerLabel;
        String attributionLicense = "ODbL 1.0";
        String attributionUrl = "https://www.openstreetmap.org/copyright";

        boolean hasSpecificKeyword = effectiveKeyword != null && !effectiveKeyword.isBlank();
        boolean useGeoapify = !geoapifyKey.isBlank() && !hasSpecificKeyword;

        if (useGeoapify) {
            String geoCat = toGeoapifyCategoryParam(resolvedMode, canonicalCat);
            PlacesController.Result geoRes = geoapifyPlacesService.search(
                    userId, new PlacesController.Search(centerLat, centerLon, radius, resolvedMode, geoCat, true, req.foodId(), dishQuery));
            providerId = "geoapify-osm";
            providerLabel = "Geoapify · OpenStreetMap";
            for (PlacesController.Place p : geoRes.places()) {
                candidates.add(new CandidatePoi(
                        p.id(), p.name(), p.address(), null, p.latitude(), p.longitude(),
                        p.categories(), null, null, "Geoapify / OpenStreetMap"));
            }
        } else {
            List<OsmLocationClient.RawPoi> osmPois = osmClient.searchPois(
                    centerLat, centerLon, radius, resolvedMode, canonicalCat, effectiveKeyword);
            providerId = "openstreetmap-live";
            providerLabel = "OpenStreetMap Trực tuyến (Photon / Nominatim)";
            for (OsmLocationClient.RawPoi p : osmPois) {
                candidates.add(new CandidatePoi(
                        p.id(), p.name(), p.address(), p.areaLabel(), p.latitude(), p.longitude(),
                        p.categories(), p.openingHours(), p.phone(), "OpenStreetMap (ODbL)"));
            }
        }

        List<ScoredPlace> scored = scoreAndFilter(candidates, centerLat, centerLon, radius, canonicalCat, effectiveKeyword, dishCtx != null);
        List<UnifiedPlace> finalPlaces = scored.stream().limit(limit).map(ScoredPlace::place).toList();

        String fallbackSearchTerm = hasSpecificKeyword ? effectiveKeyword : ("grocery".equals(resolvedMode) ? "siêu thị chợ" : "nhà hàng quán ăn");
        String fallbackQuery = hasManualArea ? (fallbackSearchTerm + " " + area) : (fallbackSearchTerm + " gần đây");
        String fallbackUrl = "https://www.google.com/maps/search/?api=1&query="
                + URLEncoder.encode(fallbackQuery, StandardCharsets.UTF_8);

        String disclaimer = dishCtx != null
                ? "Dữ liệu địa điểm từ OpenStreetMap. Khoảng cách là đường chim bay. FoodAI gợi ý quán tiềm năng theo từ khóa/nhóm ẩm thực — chưa xác minh thực đơn hay giá trị dinh dưỡng thực tế tại quán."
                : "Dữ liệu địa điểm từ OpenStreetMap (ODbL). Khoảng cách tính theo đường chim bay; giờ mở cửa và tình trạng hoạt động có thể thay đổi.";

        return new SearchResponse(
                providerId,
                providerLabel,
                "© OpenStreetMap contributors (ODbL)",
                attributionLicense,
                attributionUrl,
                disclaimer,
                searchCenter,
                dishCtx,
                finalPlaces,
                limit,
                fallbackUrl);
    }

    private List<ScoredPlace> scoreAndFilter(
            List<CandidatePoi> candidates,
            double centerLat,
            double centerLon,
            int radiusMeters,
            String canonicalCat,
            String keyword,
            boolean isDishSearch) {
        List<String> queryTokens = significantTokens(keyword);
        List<ScoredPlace> list = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        List<double[]> seenCoordsWithSameName = new ArrayList<>();
        Map<String, List<double[]>> nameProxMap = new LinkedHashMap<>();

        for (CandidatePoi c : candidates) {
            if (c.name == null || c.name.isBlank()) continue;
            if (!seenIds.add(c.id)) continue;

            double dist = PlacesService.distance(centerLat, centerLon, c.latitude, c.longitude);
            if (dist > radiusMeters + 5.0) continue;

            String itemCat = inferCanonicalCategory(c.categories, c.name);
            if (!"ALL".equals(canonicalCat) && !categoryMatchesFilter(canonicalCat, itemCat, c.categories, c.name)) {
                continue;
            }

            String foldedName = OsmLocationClient.foldVietnamese(c.name);
            List<double[]> existingCoords = nameProxMap.computeIfAbsent(foldedName, k -> new ArrayList<>());
            boolean nearDuplicate = existingCoords.stream()
                    .anyMatch(pt -> PlacesService.distance(pt[0], pt[1], c.latitude, c.longitude) < 35.0);
            if (nearDuplicate) continue;
            existingCoords.add(new double[]{c.latitude, c.longitude});

            int relevanceTier = 1;
            String matchType = null;
            String matchLabelVi = null;
            String matchDisclaimer = null;

            if (!queryTokens.isEmpty()) {
                String haystack = OsmLocationClient.foldVietnamese(c.name + " " + String.join(" ", c.categories));
                long matchedCount = queryTokens.stream().filter(haystack::contains).count();
                if (matchedCount == queryTokens.size()) {
                    relevanceTier = 0;
                    matchType = isDishSearch ? "NAME_MATCH" : "KEYWORD_MATCH";
                    matchLabelVi = isDishSearch ? "Khớp tên món / tên quán" : "Khớp từ khóa";
                    matchDisclaimer = isDishSearch
                            ? "Tên quán khớp trực tiếp với món đã chọn; vui lòng xác nhận thực đơn hiện tại khi đến quán."
                            : null;
                } else if (matchedCount > 0) {
                    relevanceTier = 1;
                    matchType = "KEYWORD_MATCH";
                    matchLabelVi = "Khớp từ khóa liên quan";
                    matchDisclaimer = isDishSearch
                            ? "Quán có từ khóa ẩm thực liên quan; chưa xác minh phục vụ đúng biến thể món đã chọn."
                            : null;
                } else if (isDishSearch) {
                    relevanceTier = 2;
                    matchType = "CATEGORY_MATCH";
                    matchLabelVi = "Quán cùng nhóm ẩm thực";
                    matchDisclaimer = "Quán thuộc danh mục ăn uống phù hợp quanh khu vực; chưa xác minh thực đơn cụ thể.";
                } else {
                    // For explicit user text search, drop completely unrelated items unless query itself is a category word
                    if (!isGenericCategoryQuery(keyword)) {
                        continue;
                    }
                }
            }

            long roundedDist = Math.round(dist);
            String directionsUrl = "https://www.google.com/maps/dir/?api=1&destination="
                    + URLEncoder.encode(c.latitude + "," + c.longitude, StandardCharsets.UTF_8)
                    + "&travelmode=driving";
            String extSearchQuery = c.address != null && !c.address.isBlank() ? (c.name + " " + c.address) : c.name;
            String extSearchUrl = "https://www.google.com/maps/search/?api=1&query="
                    + URLEncoder.encode(extSearchQuery, StandardCharsets.UTF_8);

            UnifiedPlace place = new UnifiedPlace(
                    c.id,
                    c.name,
                    itemCat,
                    categoryLabelVi(itemCat),
                    c.categories,
                    c.address,
                    c.areaLabel,
                    c.latitude,
                    c.longitude,
                    roundedDist,
                    "STRAIGHT_LINE",
                    c.openingHours,
                    c.phone,
                    matchType,
                    matchLabelVi,
                    matchDisclaimer,
                    c.providerName,
                    "© OpenStreetMap contributors (ODbL)",
                    "https://www.openstreetmap.org/copyright",
                    directionsUrl,
                    extSearchUrl);
            list.add(new ScoredPlace(place, relevanceTier, roundedDist));
        }

        list.sort(Comparator.comparingInt(ScoredPlace::tier).thenComparingLong(ScoredPlace::distanceMeters));
        return list;
    }

    private DishContext buildDishContext(Long foodId, String rawDishQuery, String variantNameVi, String portionLabelVi) {
        String baseName = null;
        if (foodId != null && foodId > 0 && foodRepository != null) {
            baseName = foodRepository.findById(foodId).map(Food::getNameVi).orElse(null);
        }
        String dishText = rawDishQuery != null && !rawDishQuery.isBlank() ? rawDishQuery.strip() : baseName;
        if (dishText == null || dishText.isBlank()) {
            return null;
        }
        // Prefer concise base food name (e.g. "Phở bò" instead of "Phở bò tái nạm gầu") for cleaner POI search
        String keyword = baseName != null && !baseName.isBlank() ? baseName.strip() : simplifyDishSearchKeyword(dishText);
        return new DishContext(
                foodId,
                dishText,
                variantNameVi != null && !variantNameVi.isBlank() ? variantNameVi.strip() : null,
                portionLabelVi != null && !portionLabelVi.isBlank() ? portionLabelVi.strip() : null,
                keyword,
                "Giá trị dinh dưỡng hiển thị được tính từ danh mục tham chiếu FoodAI, không phải số đo thực tế của khẩu phần tại nhà hàng.");
    }

    static String simplifyDishSearchKeyword(String raw) {
        String cleaned = raw.replaceAll("\\([^)]*\\)", " ").replaceAll("\\s+", " ").strip();
        String[] words = cleaned.split(" ");
        if (words.length <= 3) return cleaned;
        return words[0] + " " + words[1];
    }

    private static List<String> significantTokens(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        String folded = OsmLocationClient.foldVietnamese(keyword);
        if (folded.isBlank()) return List.of();
        List<String> all = List.of(folded.split("\\s+"));
        List<String> filtered = all.stream().filter(t -> t.length() >= 2 && !STOP_TOKENS.contains(t)).toList();
        return filtered.isEmpty() ? all : filtered;
    }

    private static boolean isGenericCategoryQuery(String keyword) {
        String f = OsmLocationClient.foldVietnamese(keyword);
        return Set.of("nha hang", "quan an", "ca phe", "cafe", "coffee", "cho", "sieu thi", "an nhanh", "fast food", "quan com")
                .contains(f);
    }

    private static String normalizeMode(String rawMode, String rawCategory, String query) {
        if ("grocery".equalsIgnoreCase(rawMode)) return "grocery";
        String cat = rawCategory == null ? "" : rawCategory.strip().toUpperCase(Locale.ROOT);
        if (Set.of("GROCERY_MARKET", "SUPERMARKET", "MARKET", "CONVENIENCE", "FOOD").contains(cat)) {
            return "grocery";
        }
        String fq = OsmLocationClient.foldVietnamese(query);
        if (("ALL".equals(cat) || cat.isEmpty()) && (fq.equals("cho") || fq.startsWith("cho ") || fq.contains("sieu thi") || fq.contains("bach hoa") || fq.contains("winmart") || fq.contains("coopmart"))) {
            return "grocery";
        }
        return "restaurant";
    }

    private static String normalizeCanonicalCategory(String mode, String rawCat, String query, String dishQuery) {
        String c = rawCat == null || rawCat.isBlank() ? "ALL" : rawCat.strip().toUpperCase(Locale.ROOT);
        if ("grocery".equals(mode)) {
            return switch (c) {
                case "SUPERMARKET" -> "SUPERMARKET";
                case "MARKET" -> "MARKET";
                case "CONVENIENCE" -> "CONVENIENCE";
                default -> "GROCERY_MARKET";
            };
        }
        return switch (c) {
            case "RESTAURANT" -> "RESTAURANT";
            case "CAFE" -> "CAFE";
            case "FAST_FOOD" -> "FAST_FOOD";
            case "FOOD_COURT" -> "FOOD_COURT";
            case "NOODLE_SHOP" -> "NOODLE_SHOP";
            case "RICE_SHOP" -> "RICE_SHOP";
            case "STREET_FOOD" -> "STREET_FOOD";
            case "GROCERY_MARKET" -> "GROCERY_MARKET";
            default -> "ALL";
        };
    }

    private static String toGeoapifyCategoryParam(String mode, String canonicalCat) {
        if ("grocery".equals(mode)) {
            return switch (canonicalCat) {
                case "SUPERMARKET" -> "supermarket";
                case "MARKET" -> "market";
                case "CONVENIENCE" -> "convenience";
                default -> "all";
            };
        }
        return switch (canonicalCat) {
            case "RESTAURANT" -> "restaurant";
            case "CAFE" -> "cafe";
            case "FAST_FOOD" -> "fast_food";
            default -> "all";
        };
    }

    private static String inferCanonicalCategory(List<String> rawCats, String name) {
        List<String> cats = rawCats == null ? List.of() : rawCats;
        String fn = OsmLocationClient.foldVietnamese(name);
        if (cats.stream().anyMatch(c -> c.startsWith("commercial.supermarket"))) return "SUPERMARKET";
        if (cats.stream().anyMatch(c -> c.startsWith("commercial.marketplace"))) return "MARKET";
        if (cats.stream().anyMatch(c -> c.startsWith("commercial.convenience"))) return "CONVENIENCE";
        if (cats.stream().anyMatch(c -> c.startsWith("commercial."))) return "GROCERY_MARKET";
        if (cats.stream().anyMatch(c -> c.startsWith("catering.cafe"))) return "CAFE";
        if (fn.contains("pho") || fn.contains("bun") || fn.contains("mi quang") || fn.contains("hu tieu")) return "NOODLE_SHOP";
        if (fn.contains("com ")) return "RICE_SHOP";
        if (fn.contains("banh mi") || fn.contains("banh xeo") || fn.contains("banh cuon") || fn.contains("xoi")) return "STREET_FOOD";
        if (cats.stream().anyMatch(c -> c.startsWith("catering.fast_food"))) return "FAST_FOOD";
        if (cats.stream().anyMatch(c -> c.startsWith("catering.food_court"))) return "FOOD_COURT";
        return "RESTAURANT";
    }

    private static boolean categoryMatchesFilter(String filterCat, String itemCat, List<String> rawCats, String name) {
        if ("ALL".equals(filterCat) || filterCat.equals(itemCat)) return true;
        if ("GROCERY_MARKET".equals(filterCat)) {
            return Set.of("GROCERY_MARKET", "SUPERMARKET", "MARKET", "CONVENIENCE").contains(itemCat);
        }
        if ("RESTAURANT".equals(filterCat)) {
            return Set.of("RESTAURANT", "NOODLE_SHOP", "RICE_SHOP", "FOOD_COURT").contains(itemCat);
        }
        if ("NOODLE_SHOP".equals(filterCat) || "RICE_SHOP".equals(filterCat) || "STREET_FOOD".equals(filterCat)) {
            return Set.of("RESTAURANT", "FAST_FOOD", "FOOD_COURT", filterCat).contains(itemCat);
        }
        return false;
    }

    public static String categoryLabelVi(String cat) {
        return switch (cat == null ? "" : cat) {
            case "CAFE" -> "Cà phê & Đồ uống";
            case "FAST_FOOD" -> "Ăn nhanh & Tiệm bánh";
            case "FOOD_COURT" -> "Khu ẩm thực";
            case "NOODLE_SHOP" -> "Quán phở / bún / mì";
            case "RICE_SHOP" -> "Quán cơm";
            case "STREET_FOOD" -> "Bánh mì & Món Việt";
            case "SUPERMARKET" -> "Siêu thị";
            case "MARKET" -> "Chợ";
            case "CONVENIENCE" -> "Cửa hàng tiện lợi";
            case "GROCERY_MARKET" -> "Chợ & Cửa hàng thực phẩm";
            default -> "Nhà hàng / Quán ăn";
        };
    }

    private static String cleanText(String raw, int max, String code, String msg) {
        if (raw == null) return null;
        String s = raw.strip();
        if (s.isEmpty()) return null;
        if (s.length() > max) throw new PlacesFailure(400, code, msg);
        return s;
    }

    private record CandidatePoi(
            String id,
            String name,
            String address,
            String areaLabel,
            double latitude,
            double longitude,
            List<String> categories,
            String openingHours,
            String phone,
            String providerName) {}

    private record ScoredPlace(UnifiedPlace place, int tier, long distanceMeters) {}
}
