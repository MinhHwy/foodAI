package com.foodai.backend.places;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Legitimate OpenStreetMap location search & manual-area geocoding client
 * powered by Komoot Photon (OSM POI/keyword search) and OpenStreetMap Nominatim (area geocoding).
 *
 * Enforces provider Terms of Service:
 * - Explicit identifying User-Agent header.
 * - >= 1.1s global pacing between Nominatim geocoding calls.
 * - Bounded in-memory short-TTL caches (no coordinate persistence or coordinate logging).
 * - Strict 6s HTTP timeout and 512 KB response size limit.
 */
@Component
public class OsmLocationClient {

    public record GeocodedArea(String query, String displayName, double latitude, double longitude) {
        @Override
        public String toString() {
            return "GeocodedArea[redacted]";
        }
    }

    public record RawPoi(
            String id,
            String name,
            String address,
            String areaLabel,
            double latitude,
            double longitude,
            String osmKey,
            String osmValue,
            List<String> categories,
            String openingHours,
            String phone) {
        @Override
        public String toString() {
            return "RawPoi[redacted]";
        }
    }

    private record CacheEntry<T>(T value, Instant expiresAt) {}

    private static final Set<String> ALLOWED_OSM_KEYS = Set.of("amenity", "shop", "tourism", "leisure");
    private static final Set<String> DINING_AMENITIES = Set.of(
            "restaurant", "cafe", "fast_food", "food_court", "ice_cream", "bakery", "bar", "pub", "biergarten");
    private static final Set<String> GROCERY_VALUES = Set.of(
            "marketplace", "supermarket", "convenience", "greengrocer", "bakery",
            "butcher", "seafood", "deli", "health_food", "food", "mall", "department_store", "general");

    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final String photonUrl;
    private final String nominatimUrl;
    private final String userAgent;
    private final boolean enabled;

    private final Object nominatimLock = new Object();
    private long lastNominatimCallEpochMs = 0L;

    private final Map<String, CacheEntry<GeocodedArea>> geocodeCache = createLruMap(256);
    private final Map<String, CacheEntry<List<RawPoi>>> poiCache = createLruMap(128);

    @Autowired
    public OsmLocationClient(
            ObjectMapper mapper,
            @Value("${foodai.location.osm.photon-url:https://photon.komoot.io/api/}") String photonUrl,
            @Value("${foodai.location.osm.nominatim-url:https://nominatim.openstreetmap.org/search}") String nominatimUrl,
            @Value("${foodai.location.osm.user-agent:FoodAI-Capstone/1.0 (DuyTanUniversity; Academic-HITL-Platform)}") String userAgent,
            @Value("${foodai.location.osm.enabled:true}") boolean enabled) {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(6))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build(),
                mapper,
                Clock.systemUTC(),
                photonUrl,
                nominatimUrl,
                userAgent,
                enabled);
    }

    public OsmLocationClient(
            HttpClient httpClient,
            ObjectMapper mapper,
            Clock clock,
            String photonUrl,
            String nominatimUrl,
            String userAgent,
            boolean enabled) {
        this.httpClient = httpClient;
        this.mapper = mapper;
        this.clock = clock;
        this.photonUrl = photonUrl == null || photonUrl.isBlank() ? "https://photon.komoot.io/api/" : photonUrl.strip();
        this.nominatimUrl = nominatimUrl == null || nominatimUrl.isBlank() ? "https://nominatim.openstreetmap.org/search" : nominatimUrl.strip();
        this.userAgent = userAgent == null || userAgent.isBlank()
                ? "FoodAI-Capstone/1.0 (DuyTanUniversity; Academic-HITL-Platform)"
                : userAgent.strip();
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public GeocodedArea geocodeArea(String rawArea) {
        if (!enabled) {
            throw new PlacesFailure(503, "PROVIDER_UNAVAILABLE", "Nguồn định vị khu vực OpenStreetMap hiện đang tắt.");
        }
        if (rawArea == null || rawArea.isBlank()) {
            throw new PlacesFailure(400, "INVALID_AREA", "Vui lòng nhập tên khu vực hợp lệ.");
        }
        String trimmed = rawArea.strip();
        if (trimmed.length() < 2 || trimmed.length() > 100) {
            throw new PlacesFailure(400, "INVALID_AREA", "Tên khu vực phải từ 2 đến 100 ký tự.");
        }
        String foldedKey = foldVietnamese(trimmed);
        if (foldedKey.isBlank() || !foldedKey.matches(".*[a-z0-9].*")) {
            throw new PlacesFailure(400, "INVALID_AREA", "Không nhận diện được tên khu vực đã nhập.");
        }

        Instant now = clock.instant();
        synchronized (geocodeCache) {
            CacheEntry<GeocodedArea> cached = geocodeCache.get(foldedKey);
            if (cached != null && cached.expiresAt().isAfter(now)) {
                return cached.value();
            }
        }

        // Respect Nominatim Usage Policy: max 1 request / second per application instance.
        synchronized (nominatimLock) {
            synchronized (geocodeCache) {
                CacheEntry<GeocodedArea> cached = geocodeCache.get(foldedKey);
                if (cached != null && cached.expiresAt().isAfter(clock.instant())) {
                    return cached.value();
                }
            }
            long nowMs = System.currentTimeMillis();
            long elapsed = nowMs - lastNominatimCallEpochMs;
            if (elapsed < 1100L && lastNominatimCallEpochMs > 0L) {
                try {
                    Thread.sleep(1100L - elapsed);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new PlacesFailure(502, "PROVIDER_ERROR", "Yêu cầu tra cứu khu vực bị gián đoạn.");
                }
            }
            lastNominatimCallEpochMs = System.currentTimeMillis();

            String url = nominatimUrl
                    + (nominatimUrl.contains("?") ? "&" : "?")
                    + "format=jsonv2&limit=1&addressdetails=1&countrycodes=vn&q="
                    + URLEncoder.encode(trimmed, StandardCharsets.UTF_8);
            byte[] payload = executeGet(url);
            try {
                JsonNode arr = mapper.readTree(payload);
                if (!arr.isArray() || arr.isEmpty()) {
                    throw new PlacesFailure(400, "INVALID_AREA",
                            "Không tìm thấy khu vực \"" + sanitizeEcho(trimmed) + "\". Hãy nhập rõ quận/huyện, thành phố (ví dụ: Hải Châu, Đà Nẵng).");
                }
                JsonNode first = arr.get(0);
                double lat = parseCoord(first.path("lat").asString(""), -90.0, 90.0);
                double lon = parseCoord(first.path("lon").asString(""), -180.0, 180.0);
                String display = text(first, "display_name", 240);
                GeocodedArea resolved = new GeocodedArea(trimmed, display != null ? display : trimmed, lat, lon);
                synchronized (geocodeCache) {
                    geocodeCache.put(foldedKey, new CacheEntry<>(resolved, clock.instant().plusSeconds(1800)));
                }
                return resolved;
            } catch (PlacesFailure pf) {
                throw pf;
            } catch (Exception ex) {
                throw new PlacesFailure(502, "INVALID_PROVIDER_RESPONSE", "Dịch vụ tra cứu khu vực trả dữ liệu không hợp lệ.");
            }
        }
    }

    public List<RawPoi> searchPois(
            double centerLat,
            double centerLon,
            int radiusMeters,
            String mode,
            String canonicalCategory,
            String keywordQuery) {
        if (!enabled) {
            throw new PlacesFailure(503, "PROVIDER_UNAVAILABLE", "Nguồn địa điểm OpenStreetMap hiện đang tắt.");
        }
        String normalizedMode = "grocery".equalsIgnoreCase(mode) ? "grocery" : "restaurant";
        String normalizedCategory = canonicalCategory == null ? "ALL" : canonicalCategory.strip().toUpperCase(Locale.ROOT);
        String effectiveQuery = buildPhotonQuery(normalizedMode, normalizedCategory, keywordQuery);
        List<String> osmTags = resolveOsmTagFilters(normalizedMode, normalizedCategory);

        // Rounded ~110m cache key in memory only; never logs or persists exact user coordinates.
        String gridKey = String.format(Locale.ROOT, "%.3f,%.3f|%d|%s|%s|%s",
                centerLat, centerLon, radiusMeters, normalizedMode, normalizedCategory, foldVietnamese(effectiveQuery));
        Instant now = clock.instant();
        synchronized (poiCache) {
            CacheEntry<List<RawPoi>> cached = poiCache.get(gridKey);
            if (cached != null && cached.expiresAt().isAfter(now)) {
                return cached.value();
            }
        }

        List<RawPoi> collected = new ArrayList<>();
        Map<String, RawPoi> unique = new LinkedHashMap<>();

        // Primary query with specific keyword/category terms
        List<RawPoi> primary = queryPhotonOnce(centerLat, centerLon, radiusMeters, effectiveQuery, osmTags, normalizedMode);
        for (RawPoi p : primary) {
            unique.putIfAbsent(p.id(), p);
        }

        // If user searched a specific dish (e.g. "phở bò tái" or "cơm gà xé") and exact name matches in OSM are sparse,
        // supplement with broader category venues nearby so the user sees both exact matches and nearby eateries (labeled CATEGORY_MATCH).
        if (unique.size() < 5 && keywordQuery != null && !keywordQuery.isBlank()) {
            String fallbackTerm = fallbackCategorySearchTerm(normalizedMode, normalizedCategory, keywordQuery);
            if (!foldVietnamese(fallbackTerm).equals(foldVietnamese(effectiveQuery))) {
                List<RawPoi> supplemental = queryPhotonOnce(centerLat, centerLon, radiusMeters, fallbackTerm, osmTags, normalizedMode);
                for (RawPoi p : supplemental) {
                    unique.putIfAbsent(p.id(), p);
                }
            }
        }

        collected.addAll(unique.values());
        List<RawPoi> immutable = List.copyOf(collected);
        synchronized (poiCache) {
            poiCache.put(gridKey, new CacheEntry<>(immutable, clock.instant().plusSeconds(120)));
        }
        return immutable;
    }

    private List<RawPoi> queryPhotonOnce(
            double centerLat,
            double centerLon,
            int radiusMeters,
            String queryText,
            List<String> osmTags,
            String mode) {
        double deltaLat = Math.min(0.15, Math.max(0.01, (radiusMeters * 1.35) / 111_320.0));
        double cosLat = Math.max(0.2, Math.cos(Math.toRadians(centerLat)));
        double deltaLon = Math.min(0.15, Math.max(0.01, (radiusMeters * 1.35) / (111_320.0 * cosLat)));
        String bbox = String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f",
                centerLon - deltaLon, centerLat - deltaLat, centerLon + deltaLon, centerLat + deltaLat);

        StringBuilder sb = new StringBuilder(photonUrl);
        sb.append(photonUrl.contains("?") ? "&" : "?");
        sb.append("q=").append(URLEncoder.encode(queryText, StandardCharsets.UTF_8));
        sb.append("&lat=").append(String.format(Locale.ROOT, "%.6f", centerLat));
        sb.append("&lon=").append(String.format(Locale.ROOT, "%.6f", centerLon));
        sb.append("&bbox=").append(URLEncoder.encode(bbox, StandardCharsets.UTF_8));
        sb.append("&limit=30");
        for (String tag : osmTags) {
            sb.append("&osm_tag=").append(URLEncoder.encode(tag, StandardCharsets.UTF_8));
        }

        byte[] rawBytes = executeGet(sb.toString());
        try {
            JsonNode root = mapper.readTree(rawBytes);
            if (!"FeatureCollection".equals(root.path("type").asString("")) || !root.path("features").isArray()) {
                throw new PlacesFailure(502, "INVALID_PROVIDER_RESPONSE", "Dịch vụ địa điểm trả dữ liệu không hợp lệ.");
            }
            List<RawPoi> results = new ArrayList<>();
            for (JsonNode feature : root.path("features")) {
                JsonNode geom = feature.path("geometry");
                JsonNode coords = geom.path("coordinates");
                if (!"Point".equals(geom.path("type").asString("")) || !coords.isArray() || coords.size() < 2
                        || !coords.get(0).isNumber() || !coords.get(1).isNumber()) {
                    continue;
                }
                double lon = coords.get(0).asDouble();
                double lat = coords.get(1).asDouble();
                if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
                    continue;
                }
                JsonNode props = feature.path("properties");
                String osmKey = text(props, "osm_key", 40);
                String osmValue = text(props, "osm_value", 60);
                if (osmKey == null || osmValue == null || !ALLOWED_OSM_KEYS.contains(osmKey)) {
                    continue;
                }
                if ("grocery".equals(mode) && !isGroceryOsmTag(osmKey, osmValue)) {
                    continue;
                }
                if ("restaurant".equals(mode) && !isDiningOsmTag(osmKey, osmValue)) {
                    continue;
                }
                String name = text(props, "name", 200);
                if (name == null || name.isBlank()) {
                    continue;
                }
                String osmType = text(props, "osm_type", 8);
                long osmId = props.path("osm_id").asLong(0L);
                String id = osmId > 0
                        ? "osm:" + (osmType == null ? "N" : osmType) + ":" + osmId
                        : "osm:pt:" + String.format(Locale.ROOT, "%.5f:%.5f", lat, lon);

                String address = buildFormattedAddress(props);
                String areaLabel = firstNonBlank(text(props, "district", 100), text(props, "city", 100), text(props, "state", 100));
                List<String> mappedCats = mapOsmToGeoCategories(osmKey, osmValue, name);
                String openingHours = text(props.path("extra"), "opening_hours", 180);
                if (openingHours == null) openingHours = text(props, "opening_hours", 180);
                String phone = text(props.path("extra"), "phone", 60);
                if (phone == null) phone = text(props, "phone", 60);

                results.add(new RawPoi(id, name, address, areaLabel, lat, lon, osmKey, osmValue, mappedCats, openingHours, phone));
            }
            return results;
        } catch (PlacesFailure pf) {
            throw pf;
        } catch (Exception ex) {
            throw new PlacesFailure(502, "INVALID_PROVIDER_RESPONSE", "Dịch vụ địa điểm trả dữ liệu không hợp lệ.");
        }
    }

    protected byte[] executeGet(String url) {
        PlacesFailure lastTransientFailure = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                return executeGetSingleAttempt(url);
            } catch (PlacesFailure pf) {
                boolean retryable = pf.status() == 504 || ("PROVIDER_ERROR".equals(pf.code()) && pf.status() == 502);
                if (!retryable || attempt == 2) {
                    throw pf;
                }
                lastTransientFailure = pf;
                try {
                    Thread.sleep(450L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw pf;
                }
            }
        }
        throw lastTransientFailure;
    }

    private byte[] executeGetSingleAttempt(String url) {
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(9))
                    .header("Accept", "application/json")
                    .header("Accept-Language", "vi,en;q=0.8")
                    .header("User-Agent", userAgent)
                    .GET()
                    .build();
            pending = httpClient.sendAsync(request, info -> new BoundedSubscriber());
            HttpResponse<byte[]> response = pending.get(9, TimeUnit.SECONDS);
            int code = response.statusCode();
            if (code == 429) {
                throw new PlacesFailure(429, "PROVIDER_QUOTA", "Nhà cung cấp bản đồ tạm giới hạn tần suất truy vấn. Vui lòng thử lại sau ít giây.");
            }
            if (code == 401 || code == 403) {
                throw new PlacesFailure(503, "PROVIDER_CONFIGURATION", "Nhà cung cấp bản đồ từ chối truy cập. Vui lòng thử lại sau.");
            }
            if (code != 200) {
                throw new PlacesFailure(502, "PROVIDER_ERROR", "Dịch vụ địa điểm tạm thời phản hồi lỗi.");
            }
            return response.body();
        } catch (TimeoutException timeout) {
            if (pending != null) pending.cancel(true);
            throw new PlacesFailure(504, "PROVIDER_TIMEOUT", "Tìm kiếm địa điểm quá thời gian chờ. Hãy thử lại.");
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof HttpTimeoutException) {
                throw new PlacesFailure(504, "PROVIDER_TIMEOUT", "Tìm kiếm địa điểm quá thời gian chờ. Hãy thử lại.");
            }
            throw new PlacesFailure(502, "PROVIDER_ERROR", "Không thể kết nối tới dịch vụ bản đồ trực tuyến.");
        } catch (InterruptedException interrupted) {
            if (pending != null) pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new PlacesFailure(502, "PROVIDER_ERROR", "Yêu cầu tìm kiếm địa điểm bị gián đoạn.");
        } catch (PlacesFailure safe) {
            throw safe;
        } catch (Exception ignored) {
            throw new PlacesFailure(502, "PROVIDER_ERROR", "Không thể kết nối tới dịch vụ bản đồ trực tuyến.");
        }
    }

    static String buildPhotonQuery(String mode, String category, String keyword) {
        if (keyword != null && !keyword.isBlank()) {
            return keyword.strip();
        }
        if ("grocery".equals(mode)) {
            return switch (category) {
                case "MARKET" -> "chợ";
                case "SUPERMARKET" -> "siêu thị";
                case "CONVENIENCE" -> "cửa hàng tiện lợi";
                default -> "siêu thị chợ";
            };
        }
        return switch (category) {
            case "CAFE" -> "cà phê";
            case "FAST_FOOD" -> "bánh mì thức ăn nhanh";
            case "NOODLE_SHOP" -> "phở bún mì";
            case "RICE_SHOP" -> "cơm";
            case "STREET_FOOD" -> "bánh";
            case "GROCERY_MARKET" -> "siêu thị chợ";
            default -> "nhà hàng quán ăn";
        };
    }

    static String fallbackCategorySearchTerm(String mode, String category, String keyword) {
        String folded = foldVietnamese(keyword);
        if ("grocery".equals(mode) || folded.contains("cho") || folded.contains("sieu thi")) {
            return "siêu thị";
        }
        if (folded.contains("ca phe") || folded.contains("coffee") || folded.contains("tra")) {
            return "cà phê";
        }
        if (folded.contains("banh mi") || folded.contains("xoi") || folded.contains("banh bao")) {
            return "bánh mì";
        }
        if (folded.contains("pho") || folded.contains("bun") || folded.contains("mi")) {
            return "quán ăn";
        }
        return buildPhotonQuery(mode, category, null);
    }

    static List<String> resolveOsmTagFilters(String mode, String category) {
        if ("grocery".equals(mode) || "GROCERY_MARKET".equals(category)) {
            return switch (category) {
                case "MARKET" -> List.of("amenity:marketplace");
                case "SUPERMARKET" -> List.of("shop:supermarket", "shop:mall");
                case "CONVENIENCE" -> List.of("shop:convenience");
                default -> List.of("shop:supermarket", "amenity:marketplace", "shop:convenience", "shop:greengrocer", "shop:bakery");
            };
        }
        return switch (category) {
            case "CAFE" -> List.of("amenity:cafe");
            case "FAST_FOOD" -> List.of("amenity:fast_food", "shop:bakery");
            case "FOOD_COURT" -> List.of("amenity:food_court", "amenity:restaurant");
            case "RESTAURANT" -> List.of("amenity:restaurant");
            default -> List.of("amenity:restaurant", "amenity:cafe", "amenity:fast_food", "amenity:food_court", "shop:bakery");
        };
    }

    private static boolean isDiningOsmTag(String key, String val) {
        return ("amenity".equals(key) && DINING_AMENITIES.contains(val))
                || ("shop".equals(key) && ("bakery".equals(val) || "coffee".equals(val) || "pastry".equals(val) || "tea".equals(val)));
    }

    private static boolean isGroceryOsmTag(String key, String val) {
        return ("amenity".equals(key) && "marketplace".equals(val))
                || ("shop".equals(key) && GROCERY_VALUES.contains(val));
    }

    static List<String> mapOsmToGeoCategories(String osmKey, String osmVal, String name) {
        List<String> cats = new ArrayList<>();
        if ("amenity".equals(osmKey)) {
            switch (osmVal) {
                case "cafe" -> cats.add("catering.cafe");
                case "fast_food" -> cats.add("catering.fast_food");
                case "food_court" -> cats.add("catering.food_court");
                case "marketplace" -> cats.add("commercial.marketplace");
                default -> cats.add("catering.restaurant");
            }
        } else if ("shop".equals(osmKey)) {
            switch (osmVal) {
                case "supermarket", "mall", "department_store" -> cats.add("commercial.supermarket");
                case "convenience" -> cats.add("commercial.convenience");
                case "bakery" -> {
                    cats.add("catering.fast_food");
                    cats.add("commercial.food_and_drink");
                }
                default -> cats.add("commercial.food_and_drink");
            }
        }
        String folded = foldVietnamese(name);
        if (folded.contains("ca phe") || folded.contains("coffee") || folded.contains("cafe")) {
            if (!cats.contains("catering.cafe")) cats.add("catering.cafe");
        }
        return cats;
    }

    private static String buildFormattedAddress(JsonNode props) {
        List<String> parts = new ArrayList<>();
        String house = text(props, "housenumber", 30);
        String street = text(props, "street", 120);
        if (house != null && street != null) parts.add(house + " " + street);
        else if (street != null) parts.add(street);
        for (String f : List.of("locality", "district", "city")) {
            String v = text(props, f, 100);
            if (v != null && parts.stream().noneMatch(p -> p.equalsIgnoreCase(v))) {
                parts.add(v);
            }
        }
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    private static double parseCoord(String raw, double min, double max) {
        double v = Double.parseDouble(raw);
        if (!Double.isFinite(v) || v < min || v > max) {
            throw new IllegalArgumentException("Out-of-bounds coordinate");
        }
        return v;
    }

    private static String sanitizeEcho(String raw) {
        return raw.replaceAll("[\\r\\n<>\"']", "").strip();
    }

    private static String firstNonBlank(String... items) {
        for (String s : items) {
            if (s != null && !s.isBlank()) return s;
        }
        return null;
    }

    private static String text(JsonNode node, String field, int max) {
        if (node == null || node.isMissingNode()) return null;
        JsonNode v = node.path(field);
        if (!v.isString()) return null;
        String s = v.asString("").strip();
        if (s.isEmpty()) return null;
        return s.substring(0, Math.min(max, s.length()));
    }

    public static String foldVietnamese(String raw) {
        if (raw == null) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT);
        return decomposed.replaceAll("[^a-z0-9]+", " ").strip();
    }

    private static <K, V> Map<K, V> createLruMap(int maxEntries) {
        return new LinkedHashMap<>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > maxEntries;
            }
        };
    }

    private static final class BoundedSubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;

        @Override
        public CompletionStage<byte[]> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            this.subscription = value;
            value.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> chunks) {
            for (ByteBuffer chunk : chunks) {
                if ((long) bytes.size() + chunk.remaining() > 512 * 1024) {
                    subscription.cancel();
                    result.completeExceptionally(new IllegalStateException("Response exceeded 512KB limit"));
                    return;
                }
                byte[] buf = new byte[chunk.remaining()];
                chunk.get(buf);
                bytes.writeBytes(buf);
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable throwable) {
            result.completeExceptionally(new IllegalStateException("Transport failure"));
        }

        @Override
        public void onComplete() {
            result.complete(bytes.toByteArray());
        }
    }
}
