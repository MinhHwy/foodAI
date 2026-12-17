package com.foodai.backend.service;

import com.foodai.backend.dto.request.ConfirmRecognitionItemRequest;
import com.foodai.backend.dto.request.CreateDiaryMealRequest;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.*;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.nutrition.dto.NutritionPreviewDtos;
import com.foodai.backend.nutrition.service.NutritionPreviewService;
import com.foodai.backend.repository.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * HITL architecture (base food by AI, variant + portion by user, nutrition by backend).
 * Database-independent: no Spring context, JDBC, HTTP or real database. Numbers are fixtures.
 */
class HitlVariantNutritionTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static Food food(long id, String name) {
        Food f = new Food(); ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi(name); f.setCatalogStatus(Food.CatalogStatus.PUBLISHED); f.setStandardServingLabel("1 phần");
        return f;
    }

    private static FoodVariant variant(long id, Food food, String key, String name, String kcal, String p, String c, String fat) {
        FoodVariant v = new FoodVariant(); v.setId(id); v.setFood(food); v.setVariantKey(key); v.setNameVi(name);
        if (kcal != null) {
            v.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
            v.setCaloriesPer100gKcal(d(kcal)); v.setProteinPer100gG(d(p)); v.setCarbsPer100gG(d(c)); v.setFatPer100gG(d(fat));
            v.setDataQuality(Food.DataQuality.ESTIMATED); v.setEstimationMethod(FoodVariant.EstimationMethod.RECIPE_CALCULATION);
            v.setVerificationStatus(FoodVariant.VerificationStatus.SECONDARY_SOURCE_UNVERIFIED);
            v.setNutritionSource("Unit test fixture");
        }
        return v;
    }

    private static FoodPortion portion(Food food, FoodVariant variant, FoodPortion.PortionKey key, String grams) {
        FoodPortion p = new FoodPortion(); p.setFood(food); p.setVariant(variant); p.setPortionKey(key);
        p.setGrams(d(grams)); p.setLabelVi(key.name()); p.setServingUnit("ổ");
        p.setWeightBasis(FoodPortion.WeightBasis.ESTIMATED_SERVING); return p;
    }

    // Fixture catalog: base food 5 (bánh mì) with plain/meat/pending/other variants, base food 18 (phở).
    private final Food banhMi = food(5, "Bánh mì");
    private final Food pho = food(18, "Phở bò");
    private final FoodVariant plain = variant(51, banhMi, "khong_nhan", "Bánh mì không nhân", "249", "7.9", "52.6", "0.8");
    private final FoodVariant meat = variant(52, banhMi, "thit", "Bánh mì thịt", "222.10", "12.40", "29.80", "5.80");
    private final FoodVariant pending = variant(53, banhMi, "xiu_mai", "Bánh mì xíu mại", null, null, null, null);
    private final FoodVariant other = variant(59, banhMi, "khac", "Bánh mì khác", null, null, null, null);
    private final FoodVariant phoTai = variant(181, pho, "tai", "Phở bò tái", null, null, null, null);
    private final FoodVariantRepository variants = mock(FoodVariantRepository.class);
    private final FoodPortionRepository portions = mock(FoodPortionRepository.class);
    private final CatalogSelectionResolver resolver = new CatalogSelectionResolver(variants, portions);

    HitlVariantNutritionTest() {
        other.setOther(true);
        for (FoodVariant v : List.of(plain, meat, pending, other, phoTai)) when(variants.findById(v.getId())).thenReturn(Optional.of(v));
        when(portions.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(5L)).thenReturn(List.of(
                portion(banhMi, null, FoodPortion.PortionKey.SMALL, "108.75"),
                portion(banhMi, null, FoodPortion.PortionKey.MEDIUM, "145"),
                portion(banhMi, null, FoodPortion.PortionKey.LARGE, "181.25")));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(51L)).thenReturn(List.of(
                portion(banhMi, plain, FoodPortion.PortionKey.MEDIUM, "80")));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(52L)).thenReturn(List.of(
                portion(banhMi, meat, FoodPortion.PortionKey.MEDIUM, "145")));
    }

    // ------------------------------------------------------------- resolver / calculation
    @Test void scenarioH_variantOfAnotherBaseFoodIsRejected() {
        var ex = assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 181L, null, "MEDIUM", null, null));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, ex.getStatus());
    }

    @Test void inactiveOrUnknownVariantIsRejected() {
        meat.setActive(false);
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, null, null, d("100")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 999L, null, null, null, d("100")));
    }

    @Test void customNameOnlyWithOtherVariant() {
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, "Bánh mì bì", null, null, d("100")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, null, "Bánh mì bì", null, null, d("100")));
        var s = resolver.select(banhMi, 59L, "  Bánh mì   bì ", null, null, d("120"));
        assertEquals("Bánh mì bì", s.customVariantName());
        assertTrue(s.displayName().contains("Bánh mì bì"));
    }

    @Test void gramsAndPortionAreMutuallyExclusiveAndValidated() {
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, "MEDIUM", null, d("100")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, null, null, d("0")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, null, null, d("-10")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, null, null, d("5000.01")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, "HUGE", null, null));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, "MEDIUM", d("21"), null));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 52L, null, "MEDIUM", d("0"), null));
    }

    @Test void scenarioA_mediumPortionUsesVariantPortionAndHalfUpRounding() {
        var s = resolver.select(banhMi, 52L, null, "medium", null, null);
        assertEquals(d("145.00"), s.grams());
        assertEquals(CatalogSelectionResolver.WeightSource.PORTION_ESTIMATE, s.weightSource());
        DiaryResponse.Nutrition n = resolver.nutrition(s);
        // 222.10 x 145 / 100 = 322.045 -> 322.05 (HALF_UP)
        assertEquals(d("322.05"), n.caloriesKcal());
        assertEquals(d("17.98"), n.proteinG());   // 12.40 x 1.45 = 17.98
        assertEquals(d("43.21"), n.carbsG());     // 29.80 x 1.45 = 43.21
        assertEquals(d("8.41"), n.fatG());        // 5.80 x 1.45 = 8.41
        assertEquals(d("1.000"), s.portionMultiplier());
    }

    @Test void quantityMultipliesPortionGrams() {
        var s = resolver.select(banhMi, 52L, null, "MEDIUM", d("2"), null);
        assertEquals(d("290.00"), s.grams());
        assertEquals(d("2.000"), s.portionMultiplier());
    }

    @Test void scenarioB_C_plainAndMeatVariantsGiveDifferentNutritionForSameWeight() {
        var plainN = resolver.nutrition(resolver.select(banhMi, 51L, null, null, null, d("150")));
        var meatN = resolver.nutrition(resolver.select(banhMi, 52L, null, null, null, d("150")));
        assertEquals(d("373.50"), plainN.caloriesKcal());
        assertEquals(d("333.15"), meatN.caloriesKcal());
        assertNotEquals(plainN.proteinG(), meatN.proteinG());
        assertEquals(CatalogSelectionResolver.WeightSource.USER_ENTERED,
                resolver.select(banhMi, 51L, null, null, null, d("150")).weightSource());
    }

    @Test void variantSpecificPortionOverridesFoodPortion() {
        assertEquals(d("80.00"), resolver.select(banhMi, 51L, null, "MEDIUM", null, null).grams());
        // pending variant has no own portions -> food-level portions apply
        assertEquals(d("108.75"), resolver.select(banhMi, 53L, null, "SMALL", null, null).grams());
        // plain variant only defines MEDIUM; LARGE is not offered
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 51L, null, "LARGE", null, null));
    }

    @Test void scenarioE_pendingVariantNeverBorrowsBaseOrZero() {
        banhMi.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        banhMi.setCaloriesPer100gKcal(d("245")); banhMi.setProteinPer100gG(d("10"));
        banhMi.setCarbsPer100gG(d("32")); banhMi.setFatPer100gG(d("8"));
        var s = resolver.select(banhMi, 53L, null, "MEDIUM", null, null);
        assertNull(resolver.nutrition(s));
        assertEquals(List.of("NUTRITION_PENDING"), resolver.missingReasons(s));
        var custom = resolver.select(banhMi, 59L, "Bánh mì bì", null, null, d("100"));
        assertNull(resolver.nutrition(custom));
        assertTrue(resolver.missingReasons(custom).containsAll(List.of("CUSTOM_VARIANT", "NUTRITION_PENDING")));
        var noQuantity = resolver.select(banhMi, 52L, null, null, null, null);
        assertNull(resolver.nutrition(noQuantity));
        assertEquals(List.of("QUANTITY_UNKNOWN"), resolver.missingReasons(noQuantity));
    }

    @Test void snapshotIsFrozenWhenCatalogNutritionChangesLater() {
        var s = resolver.select(banhMi, 52L, null, null, null, d("100"));
        Map<String, Object> snapshot = resolver.snapshot(s);
        assertEquals(2, snapshot.get("version"));
        assertEquals(52L, snapshot.get("variantId"));
        assertEquals("USER_ENTERED", snapshot.get("weightSource"));
        meat.setCaloriesPer100gKcal(d("999"));
        assertEquals(d("222.10"), DiaryNutritionSnapshot.calculate(snapshot, d("100")).caloriesKcal());
    }

    // ------------------------------------------------------------- preview API service
    @Test void previewReportsPartialMealAndIsolatesInvalidItems() {
        FoodRepository foods = mock(FoodRepository.class);
        when(foods.findById(5L)).thenReturn(Optional.of(banhMi));
        var service = new NutritionPreviewService(foods, resolver);
        var response = service.preview(new NutritionPreviewDtos.Request(List.of(
                new NutritionPreviewDtos.Item("a", 5L, 52L, null, "MEDIUM", null, null),
                new NutritionPreviewDtos.Item("b", 5L, 53L, null, "MEDIUM", null, null),
                new NutritionPreviewDtos.Item("c", 5L, 181L, null, "MEDIUM", null, null))));
        assertEquals("CALCULATED", response.items().get(0).calculationStatus());
        assertTrue(response.items().get(0).unverified(), "ESTIMATED data must be flagged");
        assertEquals("UNAVAILABLE", response.items().get(1).calculationStatus());
        assertNull(response.items().get(1).nutrition());
        assertEquals("INVALID", response.items().get(2).calculationStatus());
        assertNotNull(response.items().get(2).error());
        assertEquals(DiaryResponse.Completeness.PARTIAL, response.summary().status());
        assertNull(response.summary().total(), "an incomplete meal never reports a total");
        assertEquals(d("322.05"), response.summary().knownSubtotal().caloriesKcal());
        assertEquals(2, response.summary().missingItemCount());
    }

    // ------------------------------------------------------------- diary persistence
    private record DiaryFixture(FoodDiaryService service, List<DiaryItem> saved, RecognitionItemRepository recognitions) {}

    private DiaryFixture diary(FoodRepository foods) {
        var meals = mock(DiaryMealRepository.class); var items = mock(DiaryItemRepository.class);
        var recognitions = mock(RecognitionItemRepository.class);
        List<DiaryItem> saved = new ArrayList<>();
        when(meals.save(any())).thenAnswer(inv -> { DiaryMeal m = inv.getArgument(0); ReflectionTestUtils.setField(m, "id", 9L); return m; });
        when(items.save(any())).thenAnswer(inv -> { DiaryItem i = inv.getArgument(0); saved.add(i); return i; });
        when(items.findByMealIdOrderByIdAsc(9L)).thenAnswer(inv -> saved);
        var service = new FoodDiaryService(meals, items, foods, recognitions, mock(UserSettingsRepository.class),
                new NutritionCalculator(), resolver);
        return new DiaryFixture(service, saved, recognitions);
    }

    private static CreateDiaryMealRequest meal(CreateDiaryMealRequest.Item... items) {
        return new CreateDiaryMealRequest(MealType.LUNCH, OffsetDateTime.parse("2026-12-15T12:00:00+07:00"), null, List.of(items));
    }

    @Test void manualVariantItemPersistsVariantSnapshotAndName() {
        FoodRepository foods = mock(FoodRepository.class); when(foods.findById(5L)).thenReturn(Optional.of(banhMi));
        var fx = diary(foods);
        var response = fx.service().create(new User(7L), meal(
                new CreateDiaryMealRequest.Item(5L, null, null, null, 52L, null, "MEDIUM", null)));
        DiaryItem item = fx.saved().get(0);
        assertSame(meat, item.getVariant());
        assertEquals("Bánh mì thịt", item.getFoodNameSnapshot());
        assertEquals(d("145.00"), item.getConsumedGrams());
        assertEquals(d("322.05"), item.getCaloriesKcal());
        assertEquals("PORTION_ESTIMATE", item.getNutritionSnapshot().get("weightSource"));
        var responseItem = response.items().get(0);
        assertEquals(52L, responseItem.variantId());
        assertEquals("MEDIUM", responseItem.portionKey());
        assertTrue(responseItem.unverified());
    }

    @Test void scenarioH_diaryRejectsVariantFromOtherFoodAndSavesNothing() {
        FoodRepository foods = mock(FoodRepository.class); when(foods.findById(5L)).thenReturn(Optional.of(banhMi));
        var fx = diary(foods);
        assertThrows(FoodApiException.class, () -> fx.service().create(new User(7L), meal(
                new CreateDiaryMealRequest.Item(5L, null, null, null, 181L, null, "MEDIUM", null))));
        assertTrue(fx.saved().isEmpty());
    }

    @Test void reviewedRecognitionSelectionIsReusedForDiaryAndCorrectedFoodIsKept() {
        // Scenario C/A: AI predicted phở, user corrected to bánh mì + variant + custom grams at review time.
        var sessions = mock(RecognitionSessionRepository.class); var recItems = mock(RecognitionItemRepository.class);
        FoodRepository foods = mock(FoodRepository.class); when(foods.findById(5L)).thenReturn(Optional.of(banhMi));
        RecognitionSession session = new RecognitionSession(); ReflectionTestUtils.setField(session, "id", 9L);
        session.setUser(new User(7L)); session.setStatus(RecognitionSession.Status.COMPLETED);
        RecognitionItem rec = new RecognitionItem(); ReflectionTestUtils.setField(rec, "id", 3L);
        rec.setSession(session); rec.setPredictedFood(pho); rec.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
        when(sessions.findByIdAndUserId(9L, 7L)).thenReturn(Optional.of(session));
        when(recItems.findLockedById(3L)).thenReturn(Optional.of(rec));
        when(recItems.findBySessionIdOrderByIdAsc(9L)).thenReturn(List.of(rec));
        var recognition = new RecognitionService(sessions, recItems, mock(RecognitionFeedbackRepository.class), foods, new NutritionCalculator());
        recognition.setCatalogSelectionResolver(resolver);
        var reviewed = recognition.confirm(9L, 3L, new ConfirmRecognitionItemRequest(RecognitionItem.ItemStatus.CONFIRMED,
                5L, null, d("180"), null, 51L, null, null, null), new User(7L));
        assertEquals(RecognitionItem.ItemStatus.CONFIRMED, rec.getItemStatus());
        assertSame(banhMi, rec.getSelectedFood());
        assertEquals(d("180.00"), rec.getEstimatedGrams());
        assertEquals(51L, reviewed.items().get(0).selectedVariantId());

        var fx = diary(foods);
        when(fx.recognitions().findLockedById(3L)).thenReturn(Optional.of(rec));
        fx.service().create(new User(7L), meal(new CreateDiaryMealRequest.Item(null, 3L, null, null)));
        DiaryItem item = fx.saved().get(0);
        assertSame(plain, item.getVariant());
        assertEquals(d("180.00"), item.getConsumedGrams());
        assertEquals(d("448.20"), item.getCaloriesKcal()); // 249 x 1.8
        assertEquals("USER_ENTERED", item.getNutritionSnapshot().get("weightSource"));
    }

    @Test void rejectedDetectionAcceptsNoSelection() {
        var sessions = mock(RecognitionSessionRepository.class); var recItems = mock(RecognitionItemRepository.class);
        RecognitionSession session = new RecognitionSession(); ReflectionTestUtils.setField(session, "id", 9L);
        session.setStatus(RecognitionSession.Status.COMPLETED);
        RecognitionItem rec = new RecognitionItem(); rec.setSession(session); rec.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
        when(sessions.findByIdAndUserId(9L, 7L)).thenReturn(Optional.of(session));
        when(recItems.findLockedById(3L)).thenReturn(Optional.of(rec));
        var recognition = new RecognitionService(sessions, recItems, mock(RecognitionFeedbackRepository.class),
                mock(FoodRepository.class), new NutritionCalculator());
        recognition.setCatalogSelectionResolver(resolver);
        assertThrows(FoodApiException.class, () -> recognition.confirm(9L, 3L, new ConfirmRecognitionItemRequest(
                RecognitionItem.ItemStatus.REJECTED, null, null, null, null, 52L, null, null, null), new User(7L)));
    }
}
