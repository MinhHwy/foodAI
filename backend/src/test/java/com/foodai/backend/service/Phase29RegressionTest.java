package com.foodai.backend.service;

import com.foodai.backend.dto.request.ConfirmRecognitionItemRequest;
import com.foodai.backend.dto.request.CreateDiaryMealRequest;
import com.foodai.backend.dto.request.UpdateDiaryItemRequest;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.*;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Phase 29 regression tests:
 * - BUG-001 & BUG-005: 0.01..5000 g validation with Vietnamese messages across all backend paths,
 *   portion-multiplication overflow rejection, and zero persistence side effects on rejection.
 * - BUG-006: DiaryResponse.Item exposes recognition imageUrl and bbox coordinates.
 * - Reference nutrition values (Banh mi trung, Thit kho trung ga, Ca ro phi chien, custom/unknown).
 */
class Phase29RegressionTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static Food food(long id, String name) {
        Food f = new Food();
        ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi(name);
        f.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        f.setStandardServingLabel("1 phần");
        f.setStandardServingGrams(d("200.00"));
        return f;
    }

    private static FoodVariant variant(long id, Food food, String key, String name, String kcal, String p, String c, String fat) {
        FoodVariant v = new FoodVariant();
        v.setId(id);
        v.setFood(food);
        v.setVariantKey(key);
        v.setNameVi(name);
        if (kcal != null) {
            v.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
            v.setCaloriesPer100gKcal(d(kcal));
            v.setProteinPer100gG(d(p));
            v.setCarbsPer100gG(d(c));
            v.setFatPer100gG(d(fat));
            v.setDataQuality(Food.DataQuality.ESTIMATED);
            v.setEstimationMethod(FoodVariant.EstimationMethod.RECIPE_CALCULATION);
            v.setVerificationStatus(FoodVariant.VerificationStatus.PRIMARY_SOURCE_VERIFIED);
            v.setNutritionSource("Phase 29 regression fixture");
        }
        return v;
    }

    private static FoodPortion portion(Food food, FoodVariant variant, FoodPortion.PortionKey key, String grams) {
        FoodPortion p = new FoodPortion();
        p.setFood(food);
        p.setVariant(variant);
        p.setPortionKey(key);
        p.setGrams(d(grams));
        p.setLabelVi(key.name());
        p.setServingUnit("phần");
        p.setWeightBasis(FoodPortion.WeightBasis.ESTIMATED_SERVING);
        return p;
    }

    @Test
    void bug001_nutritionCalculatorBoundariesAndVietnameseMessages() {
        NutritionCalculator calc = new NutritionCalculator();
        assertEquals(d("0.01"), calc.validateGrams(d("0.01")));
        assertEquals(d("300.00"), calc.validateGrams(d("300")));
        assertEquals(d("5000.00"), calc.validateGrams(d("5000")));

        var nullEx = assertThrows(FoodApiException.class, () -> calc.validateGrams(null));
        assertEquals(HttpStatus.BAD_REQUEST, nullEx.getStatus());
        assertTrue(nullEx.getMessage().contains("Vui lòng nhập khối lượng"));

        for (String low : List.of("0", "-1", "-0.01", "0.001")) {
            var ex = assertThrows(FoodApiException.class, () -> calc.validateGrams(d(low)), "Expected reject for " + low);
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
            assertTrue(ex.getMessage().contains("0,01 g"), "Vietnamese min message expected: " + ex.getMessage());
        }

        for (String high : List.of("5000.01", "999999")) {
            var ex = assertThrows(FoodApiException.class, () -> calc.validateGrams(d(high)), "Expected reject for " + high);
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
            assertTrue(ex.getMessage().contains("5.000 g"), "Vietnamese max message expected: " + ex.getMessage());
        }

        // Portion multiplication exceeding 5000 g (500g x 11 = 5500g)
        Food bigFood = food(10, "Món lớn");
        bigFood.setStandardServingGrams(d("500.00"));
        var multEx = assertThrows(FoodApiException.class, () -> calc.grams(bigFood, null, d("11")));
        assertEquals(HttpStatus.BAD_REQUEST, multEx.getStatus());
        assertTrue(multEx.getMessage().contains("5.000 g"));
    }

    @Test
    void bug001_catalogSelectionResolverRejectsOverflowAndPortionMultiplication() {
        Food banhMi = food(5, "Bánh mì");
        FoodVariant egg = variant(55, banhMi, "trung", "Bánh mì trứng", "221.41", "10.00", "28.00", "7.50");
        FoodVariantRepository variants = mock(FoodVariantRepository.class);
        FoodPortionRepository portions = mock(FoodPortionRepository.class);
        when(variants.findById(55L)).thenReturn(Optional.of(egg));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(55L)).thenReturn(
                List.of(portion(banhMi, egg, FoodPortion.PortionKey.LARGE, "500.00")));
        CatalogSelectionResolver resolver = new CatalogSelectionResolver(variants, portions);

        assertEquals(d("0.01"), resolver.select(banhMi, 55L, null, null, null, d("0.01")).grams());
        assertEquals(d("5000.00"), resolver.select(banhMi, 55L, null, null, null, d("5000")).grams());

        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 55L, null, null, null, d("5000.01")));
        assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 55L, null, null, null, d("999999")));
        // 500g x 11 portions = 5500g > 5000g (quantity <= 20 is allowed by quantity check, but total grams > 5000 must fail)
        var multEx = assertThrows(FoodApiException.class, () -> resolver.select(banhMi, 55L, null, "LARGE", d("11"), null));
        assertTrue(multEx.getMessage().contains("5.000 g"));
    }

    @Test
    void bug001_diaryCreateAndUpdateReject999999gWithNoPersistenceSideEffects() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        DiaryItemRepository items = mock(DiaryItemRepository.class);
        FoodRepository foods = mock(FoodRepository.class);
        RecognitionItemRepository recItems = mock(RecognitionItemRepository.class);
        UserSettingsRepository settings = mock(UserSettingsRepository.class);
        FoodVariantRepository variants = mock(FoodVariantRepository.class);
        FoodPortionRepository portions = mock(FoodPortionRepository.class);

        Food caChien = food(9, "Cá chiên");
        FoodVariant caRoPhi = variant(91, caChien, "ca_ro_phi", "Cá rô phi chiên", "131.00", "22.00", "0.00", "4.50");
        when(foods.findById(9L)).thenReturn(Optional.of(caChien));
        when(variants.findById(91L)).thenReturn(Optional.of(caRoPhi));
        when(settings.findById(7L)).thenReturn(Optional.empty());

        FoodDiaryService service = new FoodDiaryService(meals, items, foods, recItems, settings,
                new NutritionCalculator(), new CatalogSelectionResolver(variants, portions));

        // 1. Direct API create with 999999 g must fail before saving any DiaryItem
        var createReq = new CreateDiaryMealRequest(MealType.LUNCH, OffsetDateTime.now(), null,
                List.of(new CreateDiaryMealRequest.Item(9L, null, d("999999"), null, 91L, null, null, null)));
        var createEx = assertThrows(FoodApiException.class, () -> service.create(new User(7L), createReq));
        assertEquals(HttpStatus.BAD_REQUEST, createEx.getStatus());
        verify(items, never()).save(any());

        // 2. Direct API updateItem with 999999 g must fail before saving DiaryItem
        DiaryMeal existingMeal = new DiaryMeal();
        existingMeal.setUser(new User(7L));
        existingMeal.setMealType(MealType.LUNCH);
        ReflectionTestUtils.setField(existingMeal, "id", 44L);

        DiaryItem existingItem = new DiaryItem();
        ReflectionTestUtils.setField(existingItem, "id", 88L);
        existingItem.setMeal(existingMeal);
        existingItem.setFood(caChien);
        existingItem.setVariant(caRoPhi);
        existingItem.setConsumedGrams(d("150.00"));
        when(meals.findOwnedForUpdate(44L, 7L)).thenReturn(Optional.of(existingMeal));
        when(items.findByIdAndMealId(88L, 44L)).thenReturn(Optional.of(existingItem));

        var updateEx = assertThrows(FoodApiException.class, () -> service.updateItem(new User(7L), 44L, 88L,
                new UpdateDiaryItemRequest(null, null, d("999999"))));
        assertEquals(HttpStatus.BAD_REQUEST, updateEx.getStatus());
        assertTrue(updateEx.getMessage().contains("5.000 g"));
        verify(items, never()).save(any());
        assertEquals(d("150.00"), existingItem.getConsumedGrams());
    }

    @Test
    void bug001_recognitionConfirmRejectsInvalidWeightBeforeSaving() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionItemRepository recItems = mock(RecognitionItemRepository.class);
        RecognitionFeedbackRepository fb = mock(RecognitionFeedbackRepository.class);
        FoodRepository foods = mock(FoodRepository.class);

        User user = new User(7L);
        RecognitionSession session = new RecognitionSession();
        session.setUser(user);
        session.setStatus(RecognitionSession.Status.COMPLETED);
        ReflectionTestUtils.setField(session, "id", 10L);

        Food banhMi = food(5, "Bánh mì");
        RecognitionItem item = new RecognitionItem();
        ReflectionTestUtils.setField(item, "id", 20L);
        item.setSession(session);
        item.setPredictedFood(banhMi);
        item.setPredictedLabel("banh_mi");
        item.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);

        when(sessions.findByIdAndUserId(10L, 7L)).thenReturn(Optional.of(session));
        when(recItems.findLockedById(20L)).thenReturn(Optional.of(item));
        when(foods.findById(5L)).thenReturn(Optional.of(banhMi));

        RecognitionService service = new RecognitionService(sessions, recItems, fb, foods, new NutritionCalculator());
        var ex = assertThrows(FoodApiException.class, () -> service.confirm(10L, 20L,
                new ConfirmRecognitionItemRequest(RecognitionItem.ItemStatus.CONFIRMED, 5L, null, d("5000.01"), null), user));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getMessage().contains("5.000 g"));
        verify(recItems, never()).save(any());
    }

    @Test
    void referenceNutritionValuesAndUnknownNutritionDoNotRegress() {
        Food banhMi = food(5, "Bánh mì");
        Food thitKho = food(19, "Thịt kho trứng");
        Food caChien = food(9, "Cá chiên");

        // Exact reference per-100g values yielding observed catalog totals:
        // Bánh mì trứng: 221.411765 -> 170g = 376.40 kcal, 212.5g = 470.50 kcal
        FoodVariant banhMiTrung = variant(55, banhMi, "trung", "Bánh mì trứng", "221.41", "10.00", "28.00", "7.50");
        // Thịt kho trứng gà: 225.67 -> 225g = 507.76 kcal
        FoodVariant thitKhoGa = variant(191, thitKho, "trung_ga", "Thịt kho trứng gà", "225.67", "15.00", "6.00", "15.50");
        // Cá rô phi chiên: 131.00 -> 150g = 196.50 kcal, 300g = 393.00 kcal
        FoodVariant caRoPhi = variant(91, caChien, "ca_ro_phi", "Cá rô phi chiên", "131.00", "22.00", "0.00", "4.50");
        // Custom / other variant: unknown nutrition
        FoodVariant khac = variant(59, banhMi, "khac", "Bánh mì khác", null, null, null, null);
        khac.setOther(true);

        FoodVariantRepository variants = mock(FoodVariantRepository.class);
        FoodPortionRepository portions = mock(FoodPortionRepository.class);
        for (FoodVariant v : List.of(banhMiTrung, thitKhoGa, caRoPhi, khac)) {
            when(variants.findById(v.getId())).thenReturn(Optional.of(v));
        }
        when(portions.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(5L)).thenReturn(
                List.of(portion(banhMi, null, FoodPortion.PortionKey.MEDIUM, "145")));

        CatalogSelectionResolver resolver = new CatalogSelectionResolver(variants, portions);

        assertEquals(d("376.40"), resolver.nutrition(resolver.select(banhMi, 55L, null, null, null, d("170"))).caloriesKcal());
        assertEquals(d("470.50"), resolver.nutrition(resolver.select(banhMi, 55L, null, null, null, d("212.5"))).caloriesKcal());

        BigDecimal thitKcal = resolver.nutrition(resolver.select(thitKho, 191L, null, null, null, d("225"))).caloriesKcal();
        BigDecimal ca150Kcal = resolver.nutrition(resolver.select(caChien, 91L, null, null, null, d("150"))).caloriesKcal();
        BigDecimal ca300Kcal = resolver.nutrition(resolver.select(caChien, 91L, null, null, null, d("300"))).caloriesKcal();
        assertEquals(d("507.76"), thitKcal);
        assertEquals(d("196.50"), ca150Kcal);
        assertEquals(d("704.26"), thitKcal.add(ca150Kcal));
        assertEquals(d("393.00"), ca300Kcal);
        assertEquals(d("900.76"), thitKcal.add(ca300Kcal));

        // Unknown nutrition: 2 x 145g = 290g, nutrition must be null (never 0)
        var customSel = resolver.select(banhMi, 59L, "Bánh mì bơ", "MEDIUM", d("2"), null);
        assertEquals(d("290.00"), customSel.grams());
        assertNull(resolver.nutrition(customSel));
    }

    @Test
    void bug006_diaryResponseExposesRecognitionImageAndBboxOnlyForRecognizedItems() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        DiaryItemRepository items = mock(DiaryItemRepository.class);
        FoodRepository foods = mock(FoodRepository.class);
        RecognitionItemRepository recItems = mock(RecognitionItemRepository.class);
        UserSettingsRepository settings = mock(UserSettingsRepository.class);

        User user = new User(7L);
        DiaryMeal meal = new DiaryMeal();
        meal.setUser(user);
        meal.setMealType(MealType.LUNCH);
        ReflectionTestUtils.setField(meal, "id", 50L);

        Food banhMi = food(5, "Bánh mì");
        RecognitionSession session = new RecognitionSession();
        session.setImageUrl("https://res.cloudinary.com/demo/meal.jpg");
        RecognitionItem recItem = new RecognitionItem();
        recItem.setSession(session);
        recItem.setBboxX(d("0.5000"));
        recItem.setBboxY(d("0.4000"));
        recItem.setBboxWidth(d("0.3000"));
        recItem.setBboxHeight(d("0.2500"));

        DiaryItem aiDiaryItem = new DiaryItem();
        ReflectionTestUtils.setField(aiDiaryItem, "id", 1L);
        aiDiaryItem.setMeal(meal);
        aiDiaryItem.setFood(banhMi);
        aiDiaryItem.setRecognitionItem(recItem);
        aiDiaryItem.setConsumedGrams(d("170.00"));

        DiaryItem manualDiaryItem = new DiaryItem();
        ReflectionTestUtils.setField(manualDiaryItem, "id", 2L);
        manualDiaryItem.setMeal(meal);
        manualDiaryItem.setFood(banhMi);
        manualDiaryItem.setConsumedGrams(d("100.00"));

        when(meals.findOwnedForUpdate(50L, 7L)).thenReturn(Optional.of(meal));
        when(items.findByIdAndMealId(1L, 50L)).thenReturn(Optional.of(aiDiaryItem));
        when(items.save(any(DiaryItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(items.findByMealIdOrderByIdAsc(50L)).thenReturn(List.of(aiDiaryItem, manualDiaryItem));

        FoodDiaryService service = new FoodDiaryService(meals, items, foods, recItems, settings, new NutritionCalculator());
        DiaryResponse.Meal response = service.updateItem(user, 50L, 1L, new UpdateDiaryItemRequest(null, null, d("180.00")));

        assertEquals(2, response.items().size());
        assertEquals("https://res.cloudinary.com/demo/meal.jpg", response.items().get(0).imageUrl());
        assertEquals(d("0.5000"), response.items().get(0).bboxX());
        assertEquals(d("0.3000"), response.items().get(0).bboxWidth());
        assertNull(response.items().get(1).imageUrl());
        assertNull(response.items().get(1).bboxX());
    }

    @Test
    void finalValidation_0_01gEditSucceedsWithoutPortionMultiplierUnderflowAndMissingHitlWeightIsRejected() {
        DiaryMealRepository meals = mock(DiaryMealRepository.class);
        DiaryItemRepository items = mock(DiaryItemRepository.class);
        FoodRepository foods = mock(FoodRepository.class);
        RecognitionItemRepository recItems = mock(RecognitionItemRepository.class);
        UserSettingsRepository settings = mock(UserSettingsRepository.class);
        FoodVariantRepository variants = mock(FoodVariantRepository.class);
        FoodPortionRepository portions = mock(FoodPortionRepository.class);

        Food banhBao = food(1, "Bánh bao");
        FoodVariant v1 = variant(1, banhBao, "thit", "Bánh bao nhân thịt", "276.00", "10.00", "38.00", "9.00");
        when(foods.findById(1L)).thenReturn(Optional.of(banhBao));
        when(variants.findById(1L)).thenReturn(Optional.of(v1));
        when(settings.findById(7L)).thenReturn(Optional.empty());

        CatalogSelectionResolver resolver = new CatalogSelectionResolver(variants, portions);
        FoodDiaryService service = new FoodDiaryService(meals, items, foods, recItems, settings,
                new NutritionCalculator(), resolver);

        // 1. Missing weight & portion on HITL create must be rejected with HTTP 400 and no DB save
        var missingReq = new CreateDiaryMealRequest(MealType.LUNCH, OffsetDateTime.now(), null,
                List.of(new CreateDiaryMealRequest.Item(1L, null, null, null, 1L, null, null, null)));
        var ex = assertThrows(FoodApiException.class, () -> service.create(new User(7L), missingReq));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(items, never()).save(any());

        // 2. Editing an existing item to 0.01 g when reference=150 g must succeed (portionMultiplier=null, not 0.000 error)
        User user = new User(7L);
        DiaryMeal meal = new DiaryMeal();
        meal.setUser(user);
        meal.setMealType(MealType.LUNCH);
        ReflectionTestUtils.setField(meal, "id", 60L);

        DiaryItem existing = new DiaryItem();
        ReflectionTestUtils.setField(existing, "id", 61L);
        existing.setMeal(meal);
        existing.setFood(banhBao);
        existing.setVariant(v1);
        existing.setConsumedGrams(d("150.00"));
        existing.setNutritionSnapshot(resolver.snapshot(resolver.select(banhBao, 1L, null, null, null, d("150.00"))));
        when(meals.findOwnedForUpdate(60L, 7L)).thenReturn(Optional.of(meal));
        when(items.findByIdAndMealId(61L, 60L)).thenReturn(Optional.of(existing));
        when(items.save(any(DiaryItem.class))).thenAnswer(inv -> inv.getArgument(0));
        when(items.findByMealIdOrderByIdAsc(60L)).thenReturn(List.of(existing));

        DiaryResponse.Meal updated = service.updateItem(user, 60L, 61L,
                new UpdateDiaryItemRequest(null, null, d("0.01")));
        assertEquals(d("0.01"), updated.items().get(0).consumedGrams());
        assertNull(existing.getPortionMultiplier());
    }
}
