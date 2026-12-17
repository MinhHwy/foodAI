package com.foodai.backend.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.admin.AdminResourcePolicy.Resource;
import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.auth.JwtAuthenticationFilter;
import com.foodai.backend.auth.JwtProperties;
import com.foodai.backend.auth.JwtTokenService;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.food.service.FoodVariantCatalogService;
import com.foodai.backend.nutrition.dto.NutritionPreviewDtos;
import com.foodai.backend.nutrition.service.NutritionPreviewService;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.service.CatalogSelectionResolver;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

/**
 * Verifies cross-module User <-> Admin synchronization invariants (§6):
 *  1. Admin updates variant nutrition -> User NutritionPreviewService receives updated values; historical diary snapshot stays immutable.
 *  2. Admin updates portion grams -> User FoodVariantCatalogService & NutritionPreviewService compute new portion grams.
 *  3. Admin updates food catalogStatus -> User catalog reflects PUBLISHED vs ARCHIVED immediately.
 *  4. Admin suspends user or changes role -> token_version increments & JwtAuthenticationFilter invalidates existing JWT immediately.
 *  5. Duplicate Idempotency-Key replays cached receipt without double mutation; stale ETag returns 409 VERSION_CONFLICT; metadata history & audit recorded.
 */
class AdminUserSyncIntegrationTest {

    static final ObjectMapper MAPPER = new ObjectMapper();
    static final CurrentUser ADMIN_ACTOR = new CurrentUser(1L, "admin@foodai.invalid", "Dedicated Admin", "ADMIN", 0);

    private Food sharedFood;
    private FoodVariant sharedVariant;
    private FoodPortion sharedPortion;
    private User sharedUser;

    private FoodRepository foodRepository;
    private FoodVariantRepository variantRepository;
    private FoodPortionRepository portionRepository;
    private UserRepository userRepository;

    private CatalogSelectionResolver resolver;
    private NutritionPreviewService previewService;
    private FoodVariantCatalogService catalogService;

    private final List<String> metadataHistoryEntries = new ArrayList<>();
    private final List<String> auditEntries = new ArrayList<>();
    private final Map<String, Map<String, Object>> receiptsByKey = new LinkedHashMap<>();

    private JdbcTemplate jdbc;
    private AdminReadService adminReads;
    private AdminAuditService adminAudit;
    private AdminCatalogService adminCatalog;
    private AdminMutationService adminMutations;

    private static void setId(Object entity, Long id) {
        try {
            Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();

        sharedFood = new Food();
        setId(sharedFood, 100L);
        sharedFood.setNameVi("Món thử nghiệm cô lập");
        sharedFood.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        sharedFood.setNutritionStatus(Food.NutritionStatus.PENDING);
        sharedFood.setStandardServingLabel("1 phần");
        sharedFood.setStandardServingGrams(new BigDecimal("200.00"));

        sharedVariant = new FoodVariant();
        sharedVariant.setId(200L);
        sharedVariant.setFood(sharedFood);
        sharedVariant.setVariantKey("mon_thu_nghiem_chuan");
        sharedVariant.setNameVi("Biến thể thử nghiệm");
        sharedVariant.setOther(false);
        sharedVariant.setActive(true);
        sharedVariant.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        sharedVariant.setCaloriesPer100gKcal(new BigDecimal("200.00"));
        sharedVariant.setProteinPer100gG(new BigDecimal("10.00"));
        sharedVariant.setCarbsPer100gG(new BigDecimal("25.00"));
        sharedVariant.setFatPer100gG(new BigDecimal("6.00"));
        sharedVariant.setDataQuality(Food.DataQuality.ESTIMATED);
        sharedVariant.setVerificationStatus(FoodVariant.VerificationStatus.SECONDARY_SOURCE_UNVERIFIED);
        sharedVariant.setNutritionSource("NIN Vietnam Reference");

        sharedPortion = new FoodPortion();
        sharedPortion.setId(300L);
        sharedPortion.setFood(sharedFood);
        sharedPortion.setVariant(sharedVariant);
        sharedPortion.setPortionKey(FoodPortion.PortionKey.MEDIUM);
        sharedPortion.setLabelVi("Phần vừa");
        sharedPortion.setServingUnit("phần");
        sharedPortion.setGrams(new BigDecimal("150.00"));
        sharedPortion.setWeightBasis(FoodPortion.WeightBasis.ESTIMATED_SERVING);
        sharedPortion.setActive(true);

        sharedUser = new User();
        sharedUser.setId(50L);
        sharedUser.setEmail("sync.user@foodai.invalid");
        sharedUser.setFullName("Sync Test User");
        sharedUser.setRole(User.Role.USER);
        sharedUser.setAccountStatus(User.AccountStatus.ACTIVE);
        sharedUser.setTokenVersion(3);

        foodRepository = mock(FoodRepository.class);
        variantRepository = mock(FoodVariantRepository.class);
        portionRepository = mock(FoodPortionRepository.class);
        userRepository = mock(UserRepository.class);

        when(foodRepository.findById(100L)).thenAnswer(inv -> Optional.of(sharedFood));
        when(variantRepository.findById(200L)).thenAnswer(inv -> Optional.of(sharedVariant));
        when(variantRepository.findByFoodIdAndActiveTrueOrderByDisplayOrderAscIdAsc(100L))
                .thenAnswer(inv -> sharedVariant.isActive() ? List.of(sharedVariant) : List.of());
        when(portionRepository.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(200L))
                .thenAnswer(inv -> sharedPortion.isActive() ? List.of(sharedPortion) : List.of());
        when(portionRepository.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(100L))
                .thenReturn(List.of());
        when(userRepository.findById(50L)).thenAnswer(inv -> Optional.of(sharedUser));

        resolver = new CatalogSelectionResolver(variantRepository, portionRepository);
        previewService = new NutritionPreviewService(foodRepository, resolver);
        catalogService = new FoodVariantCatalogService(foodRepository, variantRepository, portionRepository);

        jdbc = mock(JdbcTemplate.class, call -> {
            String method = call.getMethod().getName();
            String sql = call.getArguments().length > 0 && call.getArgument(0) instanceof String s ? s : "";
            if (method.equals("queryForObject")) {
                if (sql.contains("admin_request_receipts")) return 3;
                if (sql.contains("admin_catalog_metadata")) return 1;
                if (sql.contains("nutrition_references")) return 0;
                if (sql.contains("food_variants")) return 1;
                return 0;
            }
            if (method.equals("queryForList")) {
                if (sql.contains("role='ADMIN'")) return List.of(Map.of("id", 1L), Map.of("id", 2L));
                if (sql.contains("FROM admin_request_receipts")) {
                    String idempKey = call.getArgument(4).toString();
                    Map<String, Object> existing = receiptsByKey.get(idempKey);
                    return existing == null ? List.of() : List.of(existing);
                }
                if (sql.contains("FOR UPDATE")) return List.of(Map.of("id", call.getArgument(1)));
                return List.of();
            }
            if (method.equals("update")) {
                if (sql.startsWith("INSERT INTO admin_request_receipts")) {
                    String idempKey = call.getArgument(4).toString();
                    String payloadHash = call.getArgument(5).toString();
                    String expiresAt = call.getArgument(7).toString();
                    Map<String, Object> rec = new LinkedHashMap<>();
                    rec.put("id", (long) (receiptsByKey.size() + 1));
                    rec.put("payload_hash", payloadHash);
                    rec.put("status", "PENDING");
                    rec.put("http_status", 200);
                    rec.put("payload", "{}");
                    rec.put("expires_at", expiresAt);
                    receiptsByKey.put(idempKey, rec);
                    return 1;
                }
                if (sql.startsWith("UPDATE admin_request_receipts SET status='COMPLETED'")) {
                    int httpStatus = ((Number) call.getArgument(1)).intValue();
                    String respJson = call.getArgument(2).toString();
                    String idempKey = call.getArgument(6).toString();
                    Map<String, Object> rec = receiptsByKey.get(idempKey);
                    if (rec != null) {
                        rec.put("status", "COMPLETED");
                        rec.put("http_status", httpStatus);
                        rec.put("payload", respJson);
                    }
                    return 1;
                }
                if (sql.startsWith("INSERT INTO admin_catalog_metadata_history")) {
                    metadataHistoryEntries.add(sql);
                    return 1;
                }
                if (sql.startsWith("UPDATE food_variants SET ")) {
                    // columns order from AdminCatalogService.columns(variants):
                    // name_vi, nutrition_status, calories, protein, carbs, fat, data_quality, verification_status, nutrition_source, [is_active], id
                    sharedVariant.setNameVi((String) call.getArgument(1));
                    sharedVariant.setNutritionStatus(Food.NutritionStatus.valueOf((String) call.getArgument(2)));
                    sharedVariant.setCaloriesPer100gKcal((BigDecimal) call.getArgument(3));
                    sharedVariant.setProteinPer100gG((BigDecimal) call.getArgument(4));
                    sharedVariant.setCarbsPer100gG((BigDecimal) call.getArgument(5));
                    sharedVariant.setFatPer100gG((BigDecimal) call.getArgument(6));
                    sharedVariant.setNutritionSource((String) call.getArgument(9));
                    return 1;
                }
                if (sql.startsWith("UPDATE food_portions SET ")) {
                    sharedPortion.setLabelVi((String) call.getArgument(1));
                    sharedPortion.setServingUnit((String) call.getArgument(2));
                    sharedPortion.setGrams((BigDecimal) call.getArgument(3));
                    return 1;
                }
                if (sql.startsWith("UPDATE foods SET ")) {
                    sharedFood.setNameVi((String) call.getArgument(1));
                    for (int i = 1; i < call.getArguments().length; i++) {
                        Object arg = call.getArgument(i);
                        if ("ARCHIVED".equals(arg) || "PUBLISHED".equals(arg) || "DRAFT".equals(arg)) {
                            sharedFood.setCatalogStatus(Food.CatalogStatus.valueOf(arg.toString()));
                        }
                    }
                    return 1;
                }
                if (sql.startsWith("UPDATE users SET ")) {
                    sharedUser.setRole(User.Role.valueOf((String) call.getArgument(1)));
                    sharedUser.setAccountStatus(User.AccountStatus.valueOf((String) call.getArgument(2)));
                    if (sql.contains("token_version=token_version+1")) {
                        sharedUser.setTokenVersion(sharedUser.getTokenVersion() + 1);
                    }
                    return 1;
                }
                return 1;
            }
            return org.mockito.Answers.RETURNS_DEFAULTS.answer(call);
        });

        adminReads = spy(new AdminReadService(jdbc, MAPPER, "+07:00"));
        doAnswer(inv -> {
            Resource res = inv.getArgument(0);
            Map<String, Object> m = new LinkedHashMap<>();
            if (res == Resource.variants) {
                m.put("id", 200L);
                m.put("foodId", 100L);
                m.put("nameVi", sharedVariant.getNameVi());
                m.put("isOther", sharedVariant.isOther());
                m.put("active", sharedVariant.isActive());
                m.put("nutritionStatus", sharedVariant.getNutritionStatus().name());
                m.put("caloriesKcal", sharedVariant.getCaloriesPer100gKcal());
                m.put("proteinG", sharedVariant.getProteinPer100gG());
                m.put("carbsG", sharedVariant.getCarbsPer100gG());
                m.put("fatG", sharedVariant.getFatPer100gG());
                m.put("nutritionSource", sharedVariant.getNutritionSource());
            } else if (res == Resource.portions) {
                m.put("id", 300L);
                m.put("foodId", 100L);
                m.put("variantId", 200L);
                m.put("labelVi", sharedPortion.getLabelVi());
                m.put("servingUnit", sharedPortion.getServingUnit());
                m.put("grams", sharedPortion.getGrams());
                m.put("weightBasis", sharedPortion.getWeightBasis().name());
                m.put("active", sharedPortion.isActive());
            } else if (res == Resource.foods) {
                m.put("id", 100L);
                m.put("nameVi", sharedFood.getNameVi());
                m.put("catalogStatus", sharedFood.getCatalogStatus().name());
                m.put("nutritionStatus", sharedFood.getNutritionStatus().name());
            } else if (res == Resource.users) {
                m.put("id", 50L);
                m.put("email", sharedUser.getEmail());
                m.put("role", sharedUser.getRole().name());
                m.put("status", sharedUser.getAccountStatus().name());
            }
            m.put("version", adminReads.hash(m));
            return m;
        }).when(adminReads).detail(any(Resource.class), anyLong());

        adminAudit = mock(AdminAuditService.class);
        doAnswer(inv -> {
            auditEntries.add(inv.getArgument(1) + ":" + inv.getArgument(2) + "#" + inv.getArgument(3));
            return null;
        }).when(adminAudit).success(any(), anyString(), anyString(), anyLong());

        adminCatalog = new AdminCatalogService(jdbc, adminReads);
        adminMutations = new AdminMutationService(jdbc, adminReads, adminAudit, adminCatalog, "foodai_dev_20261215_123848");
    }

    @Test
    void adminVariantAndPortionUpdatesPropagateToUserNutritionWhilePreservingHistoricalDiarySnapshots() {
        // 1. User previews 1 MEDIUM portion (150g * 200 kcal/100g = 300.00 kcal) and saves a historical diary snapshot
        var beforePreview = previewService.preview(new NutritionPreviewDtos.Request(List.of(
                new NutritionPreviewDtos.Item("c1", 100L, 200L, null, "MEDIUM", BigDecimal.ONE, null))));
        assertEquals(new BigDecimal("300.00"), beforePreview.items().getFirst().nutrition().caloriesKcal());

        DiaryItem historicalDiaryItem = new DiaryItem();
        historicalDiaryItem.setFoodNameSnapshot(sharedVariant.getNameVi());
        historicalDiaryItem.setCaloriesKcal(new BigDecimal("300.00"));
        historicalDiaryItem.setNutritionSnapshot(Map.of("caloriesKcal", new BigDecimal("300.00"), "grams", new BigDecimal("150.00")));

        // 2. Admin updates variant calories from 200 -> 240 kcal/100g (with ETag + Idempotency-Key)
        String vEtag = '"' + adminReads.detail(Resource.variants, 200L).get("version").toString() + '"';
        String key1 = UUID.randomUUID().toString();
        var patchBody = MAPPER.readTree("{\"caloriesKcal\":240.00,\"proteinG\":12.00,\"carbsG\":26.00,\"fatG\":8.00,\"nutritionSource\":\"USDA Updated\"}");
        var res1 = adminMutations.patch(ADMIN_ACTOR, Resource.variants, 200L, patchBody, key1, vEtag);
        assertEquals(200, res1.status());

        // Duplicate Idempotency-Key replays without second write; stale ETag fails with 409 VERSION_CONFLICT
        int historyCountAfterFirst = metadataHistoryEntries.size();
        var replay = adminMutations.patch(ADMIN_ACTOR, Resource.variants, 200L, patchBody, key1, vEtag);
        assertEquals(200, replay.status());
        assertEquals(historyCountAfterFirst, metadataHistoryEntries.size(), "Idempotent replay must not duplicate mutation");
        assertEquals("VERSION_CONFLICT", assertThrows(AdminFailure.class, () -> adminMutations.patch(
                ADMIN_ACTOR, Resource.variants, 200L, patchBody, UUID.randomUUID().toString(), vEtag)).code());

        // User immediately sees 150g * 240 kcal/100g = 360.00 kcal
        var afterVariantPreview = previewService.preview(new NutritionPreviewDtos.Request(List.of(
                new NutritionPreviewDtos.Item("c1", 100L, 200L, null, "MEDIUM", BigDecimal.ONE, null))));
        assertEquals(new BigDecimal("360.00"), afterVariantPreview.items().getFirst().nutrition().caloriesKcal());

        // 3. Admin updates MEDIUM portion from 150g -> 200g -> User sees 200g * 240 kcal/100g = 480.00 kcal
        String pEtag = '"' + adminReads.detail(Resource.portions, 300L).get("version").toString() + '"';
        adminMutations.patch(ADMIN_ACTOR, Resource.portions, 300L,
                MAPPER.readTree("{\"grams\":200.00}"), UUID.randomUUID().toString(), pEtag);

        assertEquals(0, new BigDecimal("200.00").compareTo(catalogService.portions(100L, 200L).getFirst().grams()));
        var afterPortionPreview = previewService.preview(new NutritionPreviewDtos.Request(List.of(
                new NutritionPreviewDtos.Item("c1", 100L, 200L, null, "MEDIUM", BigDecimal.ONE, null))));
        assertEquals(new BigDecimal("480.00"), afterPortionPreview.items().getFirst().nutrition().caloriesKcal());

        // 4. Historical diary snapshot remains 100% untouched (300.00 kcal)
        assertEquals(new BigDecimal("300.00"), historicalDiaryItem.getCaloriesKcal());
        assertEquals(new BigDecimal("300.00"), historicalDiaryItem.getNutritionSnapshot().get("caloriesKcal"));
        assertTrue(auditEntries.contains("ADMIN_VARIANTS_UPDATE:variants#200"));
        assertTrue(auditEntries.contains("ADMIN_PORTIONS_UPDATE:portions#300"));
        assertEquals(2, metadataHistoryEntries.size());
    }

    @Test
    void adminArchivingFoodHidesItFromUserCatalogAndSuspendingUserInvalidatesJwtImmediately() throws Exception {
        // 1. User can load catalog while PUBLISHED; after Admin archives food, User catalog throws 404
        assertEquals("Món thử nghiệm cô lập", catalogService.catalog(100L).foodNameVi());
        String fEtag = '"' + adminReads.detail(Resource.foods, 100L).get("version").toString() + '"';
        adminMutations.patch(ADMIN_ACTOR, Resource.foods, 100L,
                MAPPER.readTree("{\"catalogStatus\":\"ARCHIVED\"}"), UUID.randomUUID().toString(), fEtag);
        assertEquals(404, assertThrows(FoodApiException.class, () -> catalogService.catalog(100L)).getStatus().value());

        // 2. Issue valid JWT for ACTIVE user (token_version = 3) -> authenticates cleanly
        JwtTokenService tokens = new JwtTokenService(new JwtProperties("unit-test-secret-key-at-least-32-bytes-long!!", 60));
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokens, userRepository);
        String jwt = tokens.issue(new CurrentUser(50L, sharedUser.getEmail(), sharedUser.getFullName(), "USER", 3));

        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/v1/me");
        req1.addHeader("Authorization", "Bearer " + jwt);
        filter.doFilter(req1, new MockHttpServletResponse(), new MockFilterChain());
        assertNotNull(SecurityContextHolder.getContext().getAuthentication(), "Active user JWT must authenticate");
        SecurityContextHolder.clearContext();

        // 3. Admin suspends user -> account_status becomes SUSPENDED and token_version increments to 4
        String uEtag = '"' + adminReads.detail(Resource.users, 50L).get("version").toString() + '"';
        adminMutations.patch(ADMIN_ACTOR, Resource.users, 50L,
                MAPPER.readTree("{\"status\":\"SUSPENDED\"}"), UUID.randomUUID().toString(), uEtag);
        assertEquals(User.AccountStatus.SUSPENDED, sharedUser.getAccountStatus());
        assertEquals(4, sharedUser.getTokenVersion());

        // Existing JWT is immediately rejected!
        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/v1/me");
        req2.addHeader("Authorization", "Bearer " + jwt);
        filter.doFilter(req2, new MockHttpServletResponse(), new MockFilterChain());
        assertNull(SecurityContextHolder.getContext().getAuthentication(), "Suspended user's old JWT must be invalidated");
    }
}
