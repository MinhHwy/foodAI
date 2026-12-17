package com.foodai.backend.admin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Real-time operational health projection for Admin workspace.
 * Never exposes credentials, API keys, JWT secrets, JDBC passwords or stack traces.
 */
@Service
public class AdminSystemHealthService {
    public record ComponentStatus(String key, String name, String status, String detail, Map<String, Object> metrics) {
        public ComponentStatus {
            metrics = metrics == null ? Map.of() : Map.copyOf(metrics);
        }
    }

    public record HealthReport(
            Instant checkedAt,
            String overallStatus,
            boolean writeCapabilityEnabled,
            String writeCapabilityNote,
            List<ComponentStatus> components) {
        public HealthReport {
            components = List.copyOf(components);
        }
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final String aiBaseUrl;
    private final String geminiApiKey;
    private final String geoapifyApiKey;
    private final String cloudinaryCloudName;
    private final String cloudinaryApiKey;
    private final String cloudinaryApiSecret;
    private final String allowedDatabases;
    private final boolean localStorageFallbackEnabled;

    @Autowired
    public AdminSystemHealthService(
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            @Value("${foodai.ai.base-url:http://localhost:8000/predict}") String aiBaseUrl,
            @Value("${gemini.api-key:}") String geminiApiKey,
            @Value("${geoapify.api-key:${GEOAPIFY_API_KEY:}}") String geoapifyApiKey,
            @Value("${cloudinary.cloud-name:}") String cloudinaryCloudName,
            @Value("${cloudinary.api-key:}") String cloudinaryApiKey,
            @Value("${cloudinary.api-secret:}") String cloudinaryApiSecret,
            @Value("${foodai.admin.allowed-databases:foodai_dev_20261215_123848}") String allowedDatabases,
            @Value("${foodai.storage.local-fallback-enabled:true}") boolean localStorageFallbackEnabled) {
        this(jdbc, mapper, Clock.systemUTC(), aiBaseUrl, geminiApiKey, geoapifyApiKey,
                cloudinaryCloudName, cloudinaryApiKey, cloudinaryApiSecret, allowedDatabases, localStorageFallbackEnabled);
    }

    AdminSystemHealthService(
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            Clock clock,
            String aiBaseUrl,
            String geminiApiKey,
            String geoapifyApiKey,
            String cloudinaryCloudName,
            String cloudinaryApiKey,
            String cloudinaryApiSecret,
            String allowedDatabases) {
        this(jdbc, mapper, clock, aiBaseUrl, geminiApiKey, geoapifyApiKey,
                cloudinaryCloudName, cloudinaryApiKey, cloudinaryApiSecret, allowedDatabases, false);
    }

    AdminSystemHealthService(
            JdbcTemplate jdbc,
            ObjectMapper mapper,
            Clock clock,
            String aiBaseUrl,
            String geminiApiKey,
            String geoapifyApiKey,
            String cloudinaryCloudName,
            String cloudinaryApiKey,
            String cloudinaryApiSecret,
            String allowedDatabases,
            boolean localStorageFallbackEnabled) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.clock = clock;
        this.aiBaseUrl = aiBaseUrl == null ? "" : aiBaseUrl.strip();
        this.geminiApiKey = geminiApiKey == null ? "" : geminiApiKey.strip();
        this.geoapifyApiKey = geoapifyApiKey == null ? "" : geoapifyApiKey.strip();
        this.cloudinaryCloudName = cloudinaryCloudName == null ? "" : cloudinaryCloudName.strip();
        this.cloudinaryApiKey = cloudinaryApiKey == null ? "" : cloudinaryApiKey.strip();
        this.cloudinaryApiSecret = cloudinaryApiSecret == null ? "" : cloudinaryApiSecret.strip();
        this.allowedDatabases = allowedDatabases == null ? "" : allowedDatabases.strip();
        this.localStorageFallbackEnabled = localStorageFallbackEnabled;
    }

    public HealthReport inspect() {
        Instant now = clock.instant();
        List<ComponentStatus> components = new ArrayList<>();

        components.add(new ComponentStatus(
                "backend",
                "Spring Boot Backend",
                "AVAILABLE",
                "API lõi HITL đang hoạt động (Java " + System.getProperty("java.version", "unknown") + ").",
                Map.of("architecture", "HUMAN_IN_THE_LOOP_V1")));

        boolean writeEnabled = false;
        String writeNote = "Chưa bật ghi dữ liệu quản trị (chưa có đủ 3 bảng admin_request_receipts/admin_catalog_metadata/admin_catalog_metadata_history).";
        boolean dbOk = false;
        boolean overturePresent = false;
        try {
            String dbName = jdbc.queryForObject("SELECT DATABASE()", String.class);
            Integer tableCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class);
            Integer hitlCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('foods','food_variants','food_portions','model_food_classes')",
                    Integer.class);
            Integer adminTables = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('admin_request_receipts','admin_catalog_metadata','admin_catalog_metadata_history')",
                    Integer.class);
            Integer overtureCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='overture_pois'",
                    Integer.class);
            overturePresent = overtureCount != null && overtureCount > 0;
            boolean dbAllowed = isAllowedWritableDatabase(dbName);
            writeEnabled = dbAllowed && adminTables != null && adminTables == 3;
            if (writeEnabled) {
                writeNote = "Đủ 3 bảng durable mutation (Idempotency-Key + ETag + Metadata History) trên DB được phép.";
            } else if (!dbAllowed) {
                writeNote = "Cơ sở dữ liệu hiện tại ở chế độ bảo vệ chỉ đọc đối với ghi quản trị.";
            }
            dbOk = dbName != null && !dbName.isBlank();
            Map<String, Object> dbMetrics = new LinkedHashMap<>();
            dbMetrics.put("tableCount", tableCount == null ? 0 : tableCount);
            dbMetrics.put("hitlTablesReady", hitlCount != null && hitlCount == 4);
            dbMetrics.put("adminMutationTablesCount", adminTables == null ? 0 : adminTables);
            dbMetrics.put("writeCapability", writeEnabled ? "ENABLED" : "READ_ONLY");
            components.add(new ComponentStatus(
                    "database",
                    "MySQL Database",
                    dbOk ? "AVAILABLE" : "DEGRADED",
                    dbOk ? "Kết nối MySQL ổn định (" + (tableCount == null ? 0 : tableCount) + " bảng)." : "Không xác định được schema hiện tại.",
                    dbMetrics));
        } catch (RuntimeException unavailable) {
            components.add(new ComponentStatus(
                    "database",
                    "MySQL Database",
                    "UNAVAILABLE",
                    "Không thể truy vấn trạng thái cơ sở dữ liệu.",
                    Map.of("writeCapability", "READ_ONLY")));
        }

        ComponentStatus aiComponent = probeAiService();
        components.add(aiComponent);

        boolean cloudinaryReady = !cloudinaryCloudName.isBlank() && !cloudinaryApiKey.isBlank() && !cloudinaryApiSecret.isBlank();
        String storageStatus = cloudinaryReady ? "AVAILABLE" : (localStorageFallbackEnabled ? "LOCAL_STORAGE_FALLBACK" : "NOT_CONFIGURED");
        String storageDetail = cloudinaryReady
                ? "Đã cấu hình Cloudinary cho luồng tải ảnh nhận diện."
                : (localStorageFallbackEnabled
                        ? "Chưa cấu hình Cloudinary; đang bật chế độ lưu trữ ảnh cục bộ an toàn (local persistent fallback) cho nhận diện AI."
                        : "Chưa cấu hình đầy đủ biến môi trường Cloudinary.");
        components.add(new ComponentStatus(
                "cloudinary",
                "Image Storage (Cloudinary / Local Fallback)",
                storageStatus,
                storageDetail,
                Map.of("configured", cloudinaryReady, "localFallbackEnabled", localStorageFallbackEnabled)));

        boolean geminiReady = !geminiApiKey.isBlank();
        components.add(new ComponentStatus(
                "chatbot",
                "FoodAI Assistant (Gemini / Deterministic)",
                geminiReady ? "AVAILABLE" : "NOT_CONFIGURED",
                geminiReady ? "Đã cấu hình Gemini API cho trợ lý hội thoại." : "Chưa cấu hình GEMINI_API_KEY; đang chạy trợ lý nội bộ tất định (deterministic).",
                Map.of("mode", geminiReady ? "GEMINI_ENABLED" : "DETERMINISTIC_FALLBACK")));

        boolean geoapifyReady = !geoapifyApiKey.isBlank();
        components.add(new ComponentStatus(
                "geoapify",
                "Location Search (Geoapify / OpenStreetMap Live)",
                "AVAILABLE",
                geoapifyReady
                        ? "Đang bật Geoapify API kết hợp OpenStreetMap Live và bản đồ Leaflet."
                        : "Đang chạy OpenStreetMap Live (Photon + Nominatim) + Local Catalog Đà Nẵng (giá tham khảo) + bản đồ Leaflet trực tiếp trong ứng dụng.",
                Map.of("mode", geoapifyReady ? "GEOAPIFY_AND_OSM_LIVE" : "OPENSTREETMAP_LIVE_AND_LOCAL_CATALOG")));

        components.add(new ComponentStatus(
                "overture",
                "Overture Discovery POIs",
                overturePresent ? "AVAILABLE" : "UNAVAILABLE",
                overturePresent ? "Bảng overture_pois sẵn sàng cho Discovery Places." : "Bảng overture_pois chưa cài đặt trên DB hiện tại; tab Món gợi ý & Food Gacha vẫn hoạt động bình thường.",
                Map.of("tablePresent", overturePresent)));

        String overall = !dbOk ? "UNAVAILABLE"
                : !"AVAILABLE".equals(aiComponent.status()) ? "DEGRADED"
                : "AVAILABLE";
        return new HealthReport(now, overall, writeEnabled, writeNote, components);
    }

    ComponentStatus probeAiService() {
        String healthUrl = deriveHealthUrl(aiBaseUrl);
        if (healthUrl == null) {
            return new ComponentStatus("ai_service", "FastAPI YOLOv8 AI Service", "NOT_CONFIGURED",
                    "Chưa cấu hình URL dịch vụ AI.", Map.of());
        }
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1200)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(healthUrl))
                    .timeout(Duration.ofMillis(1500))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                Map<String, Object> metrics = new LinkedHashMap<>();
                try {
                    JsonNode json = mapper.readTree(response.body());
                    if (json.hasNonNull("model_version")) metrics.put("modelVersion", json.get("model_version").asText());
                    if (json.hasNonNull("model_task")) metrics.put("task", json.get("model_task").asText());
                    else if (json.hasNonNull("task")) metrics.put("task", json.get("task").asText());
                    if (json.hasNonNull("class_count")) metrics.put("numClasses", json.get("class_count").asInt());
                    else if (json.hasNonNull("num_classes")) metrics.put("numClasses", json.get("num_classes").asInt());
                } catch (RuntimeException ignored) {
                    // Keep minimal status if body is non-JSON.
                }
                return new ComponentStatus("ai_service", "FastAPI YOLOv8 AI Service", "AVAILABLE",
                        "Dịch vụ AI phản hồi HTTP 200 (chỉ nhận diện món cơ sở theo kiến trúc HITL).", metrics);
            }
            return new ComponentStatus("ai_service", "FastAPI YOLOv8 AI Service", "DEGRADED",
                    "Dịch vụ AI phản hồi HTTP " + response.statusCode() + ".", Map.of("httpStatus", response.statusCode()));
        } catch (Exception unavailable) {
            return new ComponentStatus("ai_service", "FastAPI YOLOv8 AI Service", "UNAVAILABLE",
                    "Không kết nối được dịch vụ AI tại endpoint kiểm tra sức khỏe.", Map.of());
        }
    }

    static String deriveHealthUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) return null;
        String trimmed = baseUrl.strip();
        if (trimmed.endsWith("/predict")) return trimmed.substring(0, trimmed.length() - "/predict".length()) + "/health";
        if (trimmed.endsWith("/")) return trimmed + "health";
        return trimmed + "/health";
    }

    boolean isAllowedWritableDatabase(String dbName) {
        if (dbName == null || dbName.isBlank()) return false;
        String normalized = dbName.strip();
        if ("foodai".equalsIgnoreCase(normalized) || "foodai_staging".equalsIgnoreCase(normalized)) return false;
        for (String item : allowedDatabases.split(",")) {
            String candidate = item.strip();
            if (!candidate.isBlank()
                    && !"foodai".equalsIgnoreCase(candidate)
                    && !"foodai_staging".equalsIgnoreCase(candidate)
                    && candidate.equalsIgnoreCase(normalized)) {
                return true;
            }
        }
        return false;
    }
}
