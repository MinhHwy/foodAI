package com.foodai.backend.service;

import com.foodai.backend.chat.FoodChatRequest;
import com.foodai.backend.chat.FoodChatResponse;
import com.foodai.backend.chat.FoodChatService;
import com.foodai.backend.entity.*;
import com.foodai.backend.recommendation.HitlCatalogNextMealService;
import com.foodai.backend.recommendation.NextMealContract;
import com.foodai.backend.repository.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for Overnight Phase B (HITL catalog next-meal fallback) & Phase C (FoodAI Assistant
 * deterministic authenticated diary/goal/catalog retrieval). Zero database access.
 */
class PhaseBCCompletionTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static Food food(long id, String key, String name) {
        Food f = new Food();
        ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi(name);
        f.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        f.setStandardServingGrams(d("200"));
        return f;
    }

    private static FoodVariant variant(long id, Food f, String name, String kcal, String p, String c, String fat, Food.DataQuality q) {
        FoodVariant v = new FoodVariant();
        v.setId(id);
        v.setFood(f);
        v.setVariantKey("v_" + id);
        v.setNameVi(name);
        v.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        v.setCaloriesPer100gKcal(d(kcal));
        v.setProteinPer100gG(d(p));
        v.setCarbsPer100gG(d(c));
        v.setFatPer100gG(d(fat));
        v.setDataQuality(q);
        return v;
    }

    private static FoodPortion medium(Food f, FoodVariant v, String grams) {
        FoodPortion p = new FoodPortion();
        p.setFood(f);
        p.setVariant(v);
        p.setPortionKey(FoodPortion.PortionKey.MEDIUM);
        p.setGrams(d(grams));
        p.setLabelVi("Vừa");
        p.setServingUnit("phần");
        return p;
    }

    @Test
    void phaseB_hitlCatalogNextMealUsesRealGoalAndDiaryAndNeverFabricatesPricesOrAllergenSafety() {
        var variants = mock(FoodVariantRepository.class);
        var portions = mock(FoodPortionRepository.class);
        var profiles = mock(UserProfileRepository.class);
        var goals = mock(UserGoalRepository.class);
        var meals = mock(DiaryMealRepository.class);
        var items = mock(DiaryItemRepository.class);
        var allergies = mock(UserAllergyRepository.class);
        var settings = mock(UserSettingsRepository.class);

        Food f1 = food(1, "goi_cuon", "Gỏi cuốn");
        Food f2 = food(2, "pho_bo", "Phở bò");
        FoodVariant v1 = variant(11, f1, "Gỏi cuốn tôm thịt", "120", "9", "18", "1.5", Food.DataQuality.ESTIMATED);
        FoodVariant v2 = variant(21, f2, "Phở bò tái", "95", "7.5", "11", "2.2", Food.DataQuality.VERIFIED);

        when(variants.findAllAvailablePublished()).thenReturn(List.of(v1, v2));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(11L)).thenReturn(List.of(medium(f1, v1, "180")));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(21L)).thenReturn(List.of(medium(f2, v2, "500")));
        when(profiles.findById(7L)).thenReturn(Optional.of(new UserProfile()));

        UserGoal goal = new UserGoal();
        goal.setGoalType(UserGoal.GoalType.LOSE);
        goal.setDailyCaloriesKcal(d("1800"));
        goal.setProteinTargetG(d("135"));
        goal.setCarbsTargetG(d("200"));
        goal.setFatTargetG(d("50"));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(7L)).thenReturn(Optional.of(goal));
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(eq(7L), any(), any())).thenReturn(List.of());
        when(allergies.findByUserIdOrderByIdAsc(7L)).thenReturn(List.of(new UserAllergy()));
        when(settings.findById(7L)).thenReturn(Optional.empty());

        var svc = new HitlCatalogNextMealService(variants, portions, profiles, goals, meals, items, allergies, settings);
        NextMealContract.Response res50k = svc.recommend(7L, new NextMealContract.Request(
                NextMealContract.MealType.LUNCH, null, 1, d("50000"), null, null, null, null, 6));
        NextMealContract.Response res = svc.recommend(7L, new NextMealContract.Request(
                NextMealContract.MealType.LUNCH, null, 1, d("200000"), null, null, null, null, 6));

        assertEquals("HITL_CATALOG_V1", res.recommendationVersion());
        assertEquals("RECOMMENDED_CATALOG_LIMITED", res.status());
        assertEquals(1, res50k.dishes().size(), "At 50k VND only Goi cuon (max 50k) fits; Pho bo (max 120k) is excluded");
        assertEquals(2, res.dishes().size(), "At 200k VND both Goi cuon and Pho bo fit");
        assertEquals(d("1800"), res.context().targetDailyCaloriesKcal());
        for (NextMealContract.Dish dish : res.dishes()) {
            assertNull(dish.estimatedCookCostVnd(), "Must never invent cook prices");
            assertNotNull(dish.estimatedEatOutPriceVnd(), "Should load sourced eat-out-prices.v1.json");
            assertFalse(dish.cookHomeAvailable(), "Must never claim unverified recipes exist");
            assertEquals("ALLERGIES_DECLARED_SELF_VERIFY", dish.allergyCheckStatus());
        }
        assertTrue(res.allergySafetyNotice().contains("tự kiểm tra"));
        assertTrue(res.notices().stream().anyMatch(n -> n.contains("EAT_OUT_PRICE_ESTIMATED_ONLY")));
        // Real eat-out-prices.v1.json is loaded for Goi cuon & Pho bo (DN_PILOT ESTIMATED)
        assertNotNull(res.dishes().get(0).estimatedEatOutPriceVnd());
        assertEquals("VND", res.dishes().get(0).estimatedEatOutPriceVnd().currency());
    }

    @Test
    void phase37_chatbotSupportsYesterdayDateCompareVariantsAndExplainNutritionStatus() {
        var meals = mock(DiaryMealRepository.class);
        var items = mock(DiaryItemRepository.class);
        var goals = mock(UserGoalRepository.class);
        var settings = mock(UserSettingsRepository.class);
        var variants = mock(FoodVariantRepository.class);
        var portions = mock(FoodPortionRepository.class);

        LocalDate todayVn = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        LocalDate yesterday = todayVn.minusDays(1);
        LocalDate dec10 = LocalDate.of(2026, 12, 10);

        DiaryMeal yMeal = new DiaryMeal();
        ReflectionTestUtils.setField(yMeal, "id", 20L);
        DiaryItem yItem = new DiaryItem();
        yItem.setFoodNameSnapshot("Phở bò tái");
        yItem.setCaloriesKcal(d("475.00"));
        yItem.setProteinG(d("37.5"));
        yItem.setCarbsG(d("55.0"));
        yItem.setFatG(d("11.0"));

        when(settings.findById(7L)).thenReturn(Optional.empty());
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(7L, yesterday, yesterday)).thenReturn(List.of(yMeal));
        when(items.findByMealIdInOrderByIdAsc(List.of(20L))).thenReturn(List.of(yItem));
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(7L, dec10, dec10)).thenReturn(List.of());
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(7L)).thenReturn(Optional.empty());

        Food banhMi = food(5, "banh_mi", "Bánh mì");
        FoodVariant plain = variant(51, banhMi, "Bánh mì không nhân", "249", "7.9", "52.6", "0.8", Food.DataQuality.VERIFIED);
        FoodVariant meat = variant(52, banhMi, "Bánh mì thịt", "222", "12.4", "29.8", "5.8", Food.DataQuality.ESTIMATED);
        when(variants.findAllAvailablePublished()).thenReturn(List.of(plain, meat));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(51L)).thenReturn(List.of(medium(banhMi, plain, "80")));
        when(portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(52L)).thenReturn(List.of(medium(banhMi, meat, "145")));

        FoodChatService chat = new FoodChatService("", "gemini-3.5-flash-lite", 5000, 15,
                meals, items, goals, settings, variants, portions);

        // 1. Yesterday query
        FoodChatResponse rY = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("hôm qua tôi đã ăn gì", List.of()));
        assertEquals("FOODAI_LOCAL_DATA", rY.source());
        assertTrue(rY.reply().contains("Phở bò tái"));
        assertTrue(rY.reply().contains("475.00 kcal"));

        // 2. Specific date query (10/12/2026) -> empty for user 7
        FoodChatResponse rDate = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("ngày 10/12/2026 tôi đã ăn gì", List.of()));
        assertTrue(rDate.reply().contains("2026-12-10"));
        assertTrue(rDate.reply().contains("chưa ghi nhận"));

        // 3. Variant comparison
        FoodChatResponse rCmp = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("so sánh bánh mì không nhân và bánh mì thịt", List.of()));
        assertEquals("FOODAI_LOCAL_DATA", rCmp.source());
        assertTrue(rCmp.reply().contains("Bánh mì không nhân"));
        assertTrue(rCmp.reply().contains("Bánh mì thịt"));

        // 4. Explain VERIFIED vs ESTIMATED vs PENDING
        FoodChatResponse rExp = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("VERIFIED và ESTIMATED khác nhau thế nào", List.of()));
        assertTrue(rExp.reply().contains("VERIFIED"));
        assertTrue(rExp.reply().contains("ESTIMATED"));
        assertTrue(rExp.reply().contains("PENDING"));
    }

    @Test
    void phaseC_chatbotReturnsAuthenticatedUserDiaryEmptyAndGoalAndWeightLossCatalogWithoutGeminiKey() {
        var meals = mock(DiaryMealRepository.class);
        var items = mock(DiaryItemRepository.class);
        var goals = mock(UserGoalRepository.class);
        var settings = mock(UserSettingsRepository.class);
        var variants = mock(FoodVariantRepository.class);
        var portions = mock(FoodPortionRepository.class);

        LocalDate todayVn = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));

        DiaryMeal meal = new DiaryMeal();
        ReflectionTestUtils.setField(meal, "id", 10L);
        DiaryItem known = new DiaryItem();
        known.setFoodNameSnapshot("Bánh mì trứng");
        known.setCaloriesKcal(d("376.40"));
        known.setProteinG(d("17.0"));
        known.setCarbsG(d("47.6"));
        known.setFatG(d("12.8"));
        DiaryItem unknown = new DiaryItem();
        unknown.setFoodNameSnapshot("Bánh mì bơ (tự nhập)");

        UserGoal goal = new UserGoal();
        goal.setGoalType(UserGoal.GoalType.LOSE);
        goal.setDailyCaloriesKcal(d("1800"));
        goal.setProteinTargetG(d("135"));
        goal.setCarbsTargetG(d("200"));
        goal.setFatTargetG(d("50"));

        when(settings.findById(7L)).thenReturn(Optional.empty());
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(7L, todayVn, todayVn)).thenReturn(List.of(meal));
        when(items.findByMealIdInOrderByIdAsc(List.of(10L))).thenReturn(List.of(known, unknown));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(7L)).thenReturn(Optional.of(goal));

        // User 8 has empty diary and no goal (cross-user isolation check)
        when(settings.findById(8L)).thenReturn(Optional.empty());
        when(meals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(8L, todayVn, todayVn)).thenReturn(List.of());
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(8L)).thenReturn(Optional.empty());

        Food f1 = food(1, "goi_cuon", "Gỏi cuốn");
        FoodVariant v1 = variant(11, f1, "Gỏi cuốn tôm thịt", "120", "9", "18", "1.5", Food.DataQuality.ESTIMATED);
        when(variants.findAllAvailablePublished()).thenReturn(List.of(v1));

        FoodChatService chat = new FoodChatService("", "gemini-3.5-flash-lite", 5000, 15,
                meals, items, goals, settings, variants, portions);

        // 1. Authenticated user 7 asks what they ate today -> returns real items + partial nutrition warning + remaining kcal
        FoodChatResponse r1 = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("hôm nay tôi đã ăn những gì", List.of()));
        assertEquals("FOODAI_LOCAL_DATA", r1.source());
        assertTrue(r1.reply().contains("Bánh mì trứng"));
        assertTrue(r1.reply().contains("376.40 kcal"));
        assertTrue(r1.reply().contains("chưa rõ dinh dưỡng"));
        assertTrue(r1.reply().contains("1800"));

        // 2. User 8 sees empty diary, never user 7's data
        FoodChatResponse r2 = chat.chatForUser(8L, "u8@test.local", new FoodChatRequest("hôm nay tôi đã ăn những gì", List.of()));
        assertEquals("FOODAI_LOCAL_DATA", r2.source());
        assertTrue(r2.reply().contains("chưa ghi nhận món ăn nào"));
        assertFalse(r2.reply().contains("Bánh mì trứng"));

        // 3. Weight-loss question without Gemini key -> honest HITL catalog fallback
        FoodChatResponse r3 = chat.chatForUser(7L, "u7@test.local", new FoodChatRequest("giảm cân thì nên ăn gì", List.of()));
        assertEquals("FOODAI_LOCAL_DATA", r3.source());
        assertTrue(r3.suggestedDishes().contains("Gỏi cuốn tôm thịt"));
        assertTrue(r3.reply().contains("không thay thế tư vấn y tế"));
    }
}
