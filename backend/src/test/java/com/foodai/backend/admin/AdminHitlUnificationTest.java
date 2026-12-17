package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.admin.AdminResourcePolicy.Resource;
import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.recommendation.HitlCookHomeService;
import com.foodai.backend.repository.FoodRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.ObjectMapper;

class AdminHitlUnificationTest {

    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-16T05:00:00Z"), ZoneOffset.UTC);
    static final ObjectMapper MAPPER = new ObjectMapper();
    static final CurrentUser ADMIN = new CurrentUser(1L, "admin@example.invalid", "Admin", "ADMIN", 0);
    static final CurrentUser USER = new CurrentUser(2L, "user@example.invalid", "User", "USER", 0);

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerOf(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }

    @Test
    void hitlSummaryWorksWithoutLegacyData02TablesUsingRealRuntimeSources() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("table_name=?"), eq(Integer.class), eq("recipes"))).thenReturn(0);
        when(jdbc.queryForObject(contains("admin_request_receipts"), eq(Integer.class))).thenReturn(0);
        when(jdbc.queryForMap(contains("food_variants"))).thenReturn(Map.of(
                "users", 6L,
                "recognitions", 12L,
                "success", 10L,
                "failure", 1L,
                "pending", 1L,
                "foods", 20L,
                "variantsTotal", 178L,
                "variantsAvailable", 148L));

        HitlCookHomeService cookHome = new HitlCookHomeService(mock(FoodRepository.class), MAPPER);
        AdminDashboardService service = new AdminDashboardService(
                jdbc, CLOCK, "+07:00", null, null, "DN_PILOT", providerOf(cookHome));

        AdminDashboardService.Summary summary = service.summary();
        assertEquals(20L, summary.counts().foods());
        assertEquals(30L, summary.counts().recipes());
        assertEquals(76L, summary.counts().ingredients());
        assertEquals(148L, summary.nutritionCoverage().eligible());
        assertEquals(178L, summary.nutritionCoverage().total());
        assertEquals(30L, summary.nutritionCoverage().missing());
        assertEquals("HITL_FOOD_VARIANTS", summary.nutritionCoverage().scope());
        assertEquals("DN_PILOT", summary.priceCoverage().region());
        assertTrue(summary.notices().contains("HITL_CATALOG_ACTIVE"));
        assertTrue(summary.notices().contains("ADMIN_MUTATIONS_READ_ONLY_UNTIL_MIGRATION"));
    }

    @Test
    void hitlOverviewReturnsFullCatalogAndWriteCapabilityFlags() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("admin_request_receipts"), eq(Integer.class))).thenReturn(0);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("usersTotal", 6L);
        row.put("usersActive", 6L);
        row.put("usersSuspended", 0L);
        row.put("adminUsersActive", 0L);
        row.put("baseFoods", 20L);
        row.put("modelClassMappings", 20L);
        row.put("variantsTotal", 178L);
        row.put("variantsAvailable", 148L);
        row.put("variantsVerified", 11L);
        row.put("variantsEstimated", 137L);
        row.put("variantsPending", 30L);
        row.put("variantsOther", 20L);
        row.put("portionsTotal", 444L);
        row.put("recognitionSessionsTotal", 12L);
        row.put("recognitionFeedbackTotal", 3L);
        row.put("auditLogsTotal", 40L);
        when(jdbc.queryForMap(contains("data_quality='VERIFIED'"))).thenReturn(row);

        HitlCookHomeService cookHome = new HitlCookHomeService(mock(FoodRepository.class), MAPPER);
        AdminDashboardService service = new AdminDashboardService(
                jdbc, CLOCK, "+07:00", null, null, "DN_PILOT", providerOf(cookHome));

        AdminDashboardService.HitlOverview overview = service.hitlOverview();
        assertEquals(20L, overview.baseFoods());
        assertEquals(178L, overview.variantsTotal());
        assertEquals(148L, overview.variantsAvailable());
        assertEquals(11L, overview.variantsVerified());
        assertEquals(137L, overview.variantsEstimated());
        assertEquals(30L, overview.variantsPending());
        assertEquals(444L, overview.portionsTotal());
        assertEquals(30L, overview.cookHomeRecipes());
        assertEquals(76L, overview.ingredientReferencePrices());
        assertFalse(overview.writeCapabilityEnabled());
    }

    @Test
    void runtimeRecipesPricesAndLocationsServeSingleSourceOfTruthWhenData02Absent() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("table_name=?"), eq(Integer.class), anyString())).thenReturn(0);

        HitlCookHomeService cookHome = new HitlCookHomeService(mock(FoodRepository.class), MAPPER);
        AdminReadService reads = new AdminReadService(jdbc, MAPPER, "+07:00", providerOf(cookHome), "");

        AdminReadService.Page recipesPage = reads.list(Resource.recipes, Map.of("size", new String[]{"100"}));
        assertEquals(30L, recipesPage.totalElements());
        assertEquals(Boolean.TRUE, recipesPage.items().getFirst().get("readOnly"));

        AdminReadService.Page pricesPage = reads.list(Resource.prices, Map.of("size", new String[]{"100"}));
        assertTrue(pricesPage.totalElements() >= 96L, "Expected 76 cook-home + 20 eat-out reference prices");

        AdminReadService.Page locationsPage = reads.list(Resource.locations, Map.of());
        assertEquals(5L, locationsPage.totalElements());
        assertTrue(locationsPage.items().stream().anyMatch(m -> "Geoapify Places Live Provider".equals(m.get("name"))
                && "NOT_CONFIGURED".equals(m.get("status"))));
    }

    @Test
    void recognitionFeedbackProjectionNeverLeaksImageUrlOrUserEmail() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 5L);
        row.put("recognitionItemId", 99L);
        row.put("sessionId", 14L);
        row.put("predictedLabel", "banh_mi");
        row.put("previousFoodId", 1L);
        row.put("previousFoodNameVi", "Bánh mì");
        row.put("correctedFoodId", 2L);
        row.put("correctedFoodNameVi", "Phở bò");
        row.put("previousPortionMultiplier", new BigDecimal("1.000"));
        row.put("correctedPortionMultiplier", new BigDecimal("1.500"));
        row.put("correctionNote", "Đổi món chính xác");
        row.put("itemStatus", "CONFIRMED");
        row.put("createdAt", "2026-12-16 09:00:00");
        when(jdbc.queryForList(contains("FROM recognition_feedback"), eq(5L))).thenReturn(List.of(row));

        AdminReadService reads = new AdminReadService(jdbc, MAPPER, "+07:00");
        Map<String, Object> detail = reads.detail(Resource.recognition_feedback, 5L);
        assertEquals("banh_mi", detail.get("predictedLabel"));
        assertEquals("2026-12-16T02:00:00Z", detail.get("createdAt"));
        assertFalse(detail.containsKey("imageUrl"));
        assertFalse(detail.containsKey("email"));
        assertFalse(detail.containsKey("userId"));
    }

    @Test
    void variantAndPortionPatchEnforceHitlConstraints() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AdminReadService reads = new AdminReadService(jdbc, MAPPER, "+07:00");
        AdminCatalogService catalog = new AdminCatalogService(jdbc, reads);

        Map<String, Object> otherBefore = new LinkedHashMap<>();
        otherBefore.put("nameVi", "Khác");
        otherBefore.put("isOther", true);
        otherBefore.put("nutritionStatus", "PENDING");

        assertEquals(400, assertThrows(AdminFailure.class, () -> catalog.patch(
                Resource.variants, 10L,
                MAPPER.readTree("{\"nutritionStatus\":\"AVAILABLE\",\"caloriesKcal\":100,\"proteinG\":5,\"carbsG\":10,\"fatG\":2,\"nutritionSource\":\"USDA\"}"),
                otherBefore, 1L, Instant.now())).status());

        Map<String, Object> portionBefore = new LinkedHashMap<>();
        portionBefore.put("labelVi", "Phần vừa");
        portionBefore.put("servingUnit", "ổ");
        portionBefore.put("grams", new BigDecimal("150.00"));
        portionBefore.put("weightBasis", "ESTIMATED_SERVING");

        assertEquals(400, assertThrows(AdminFailure.class, () -> catalog.patch(
                Resource.portions, 20L,
                MAPPER.readTree("{\"grams\":5000.01}"),
                portionBefore, 1L, Instant.now())).status());

        catalog.patch(
                Resource.portions, 20L,
                MAPPER.readTree("{\"grams\":180.00}"),
                portionBefore, 1L, Instant.now());
        verify(jdbc).update(startsWith("UPDATE food_portions SET "), any(Object[].class));

        // HITL base food mapped to a YOLO class cannot be archived
        when(jdbc.queryForObject(contains("table_name=?"), eq(Integer.class), eq("nutrition_references"))).thenReturn(0);
        Map<String, Object> yoloFoodBefore = new LinkedHashMap<>();
        yoloFoodBefore.put("nameVi", "Bánh mì");
        yoloFoodBefore.put("nutritionStatus", "PENDING");
        yoloFoodBefore.put("catalogStatus", "PUBLISHED");
        yoloFoodBefore.put("modelClassLabel", "banh_mi");
        assertEquals(409, assertThrows(AdminFailure.class, () -> catalog.patch(
                Resource.foods, 1L,
                MAPPER.readTree("{\"catalogStatus\":\"ARCHIVED\"}"),
                yoloFoodBefore, 1L, Instant.now())).status());

        // Unmapped food on HITL DB can safely update name & catalogStatus without legacy nutrition_references table
        Map<String, Object> customFoodBefore = new LinkedHashMap<>();
        customFoodBefore.put("nameVi", "Món thử nghiệm");
        customFoodBefore.put("nutritionStatus", "PENDING");
        customFoodBefore.put("catalogStatus", "PUBLISHED");
        catalog.patch(
                Resource.foods, 99L,
                MAPPER.readTree("{\"catalogStatus\":\"ARCHIVED\"}"),
                customFoodBefore, 1L, Instant.now());
        verify(jdbc).update(startsWith("UPDATE foods SET "), any(Object[].class));
    }

    @Test
    void systemHealthNeverExposesSecretsAndProtectsFoodaiDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject("SELECT DATABASE()", String.class)).thenReturn("foodai_dev_20261215_123848");
        when(jdbc.queryForObject(contains("table_schema=DATABASE()"), eq(Integer.class))).thenReturn(24);
        when(jdbc.queryForObject(contains("model_food_classes"), eq(Integer.class))).thenReturn(4);
        when(jdbc.queryForObject(contains("admin_request_receipts"), eq(Integer.class))).thenReturn(0);
        when(jdbc.queryForObject(contains("overture_pois"), eq(Integer.class))).thenReturn(0);

        AdminSystemHealthService health = new AdminSystemHealthService(
                jdbc, MAPPER, CLOCK, "", "", "", "demo-cloud", "SECRET_KEY_123", "SECRET_VAL_456",
                "foodai_dev_20261215_123848,foodai_staging,foodai");

        assertFalse(health.isAllowedWritableDatabase("foodai"));
        assertFalse(health.isAllowedWritableDatabase("foodai_staging"), "foodai_staging must be hard-denied");
        assertTrue(health.isAllowedWritableDatabase("foodai_dev_20261215_123848"));

        assertEquals(List.of("foodai_dev_20261215_123848"),
                AdminMutationService.parseAllowedDatabases("foodai_dev_20261215_123848,foodai_staging,foodai"));
        assertTrue(AdminMutationService.parseAllowedDatabases("foodai,foodai_staging").isEmpty(),
                "Protected databases must never survive allowlist parsing");
        assertTrue(AdminMutationService.parseAllowedDatabases("").isEmpty(),
                "Blank allowlist must fail closed rather than defaulting to foodai_staging");

        AdminSystemHealthService.HealthReport report = health.inspect();
        assertFalse(report.writeCapabilityEnabled());
        String serialized = MAPPER.writeValueAsString(report);
        assertFalse(serialized.contains("SECRET_KEY_123"));
        assertFalse(serialized.contains("SECRET_VAL_456"));
        assertFalse(serialized.contains("DN_PILOT"), "System Health must never emit raw DN_PILOT code");

        AdminSystemHealthController controller = new AdminSystemHealthController(health, mock(AdminDashboardService.class));
        MockHttpServletRequest req = new MockHttpServletRequest();
        assertEquals(403, assertThrows(AdminFailure.class, () -> controller.systemHealth(USER, req)).status());
        assertEquals(401, assertThrows(AdminFailure.class, () -> controller.systemHealth(null, req)).status());
        assertEquals(200, controller.systemHealth(ADMIN, req).getStatusCode().value());
    }

    @Test
    void foodsListDetailAndCreateProjectCleanlyWithJackson3AndHitlCounts() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM foods"), eq(Long.class), any(Object[].class))).thenReturn(1L);
        Map<String, Object> foodRow = new LinkedHashMap<>();
        foodRow.put("id", 1L);
        foodRow.put("nameVi", "Bánh bao");
        foodRow.put("nameEn", null);
        foodRow.put("regionVi", null);
        foodRow.put("nutritionStatus", "PENDING");
        foodRow.put("caloriesKcal", null);
        foodRow.put("proteinG", null);
        foodRow.put("carbsG", null);
        foodRow.put("fatG", null);
        foodRow.put("catalogStatus", "PUBLISHED");
        foodRow.put("nutritionSource", null);
        foodRow.put("standardServingLabel", "Weigh in grams");
        foodRow.put("standardServingGrams", null);
        when(jdbc.queryForList(contains("FROM foods t WHERE"), any(Object[].class))).thenReturn(List.of(foodRow));
        when(jdbc.queryForObject(contains("table_name=?"), eq(Integer.class), eq("food_variants"))).thenReturn(1);
        when(jdbc.queryForObject(contains("table_name=?"), eq(Integer.class), eq("nutrition_references"))).thenReturn(0);
        when(jdbc.queryForObject(contains("admin_catalog_metadata"), eq(Integer.class))).thenReturn(1);
        when(jdbc.queryForList(contains("FROM admin_catalog_metadata"), any(Object[].class))).thenReturn(List.of());
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("vc", 9L);
        counts.put("avc", 8L);
        counts.put("pc", 24L);
        counts.put("mcl", "banh_bao");
        when(jdbc.queryForMap(contains("FROM model_food_classes"), any(Object[].class))).thenReturn(counts);

        AdminReadService reads = new AdminReadService(jdbc, MAPPER, "+07:00");
        AdminReadService.Page page = reads.list(Resource.foods, Map.of("page", new String[]{"0"}, "size", new String[]{"5"}));
        assertEquals(1L, page.totalElements());
        assertEquals("banh_bao", page.items().getFirst().get("modelClassLabel"));
        assertEquals("PUBLISHED", page.items().getFirst().get("catalogStatus"));
        assertEquals(List.of(), page.items().getFirst().get("sourceMetadata"));
        assertNotNull(page.items().getFirst().get("version"));
    }
}
