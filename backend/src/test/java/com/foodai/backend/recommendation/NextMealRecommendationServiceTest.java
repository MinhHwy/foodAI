package com.foodai.backend.recommendation;

import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NextMealRecommendationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T05:00:00Z"); // 12:00 Asia/Bangkok -> LUNCH

    @Test void missingCostCannotEnterBudgetQualifiedResults() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(),any(),any())).thenReturn(new Catalog(List.of(dish(1L,10L,"TEST_ONLY","250")),false));
        var service = new NextMealRecommendationService(catalog,null,null,null,null,Clock.fixed(NOW,ZoneOffset.UTC));
        var request = new NextMealContract.Request(null,null,2,new BigDecimal("50000"),"TEST_REGION",null,null,null,6);
        assertTrue(service.recommend(7L,request).dishes().isEmpty(), "Unknown cost must not pass the supplied budget");
    }

    private static Provenance source() {
        return new Provenance("QA", "qa", "https://example.invalid/qa", "QA_ONLY", true, NOW, NOW);
    }

    private static Candidate dish(long id, Long foodId, String title, String kcalPer100g) {
        Ingredient ing = new Ingredient("ing-" + id, "Nguyen lieu " + id, FoodState.RAW, source());
        Nutrition nut = kcalPer100g == null ? null
                : new Nutrition(new BigDecimal(kcalPer100g), new BigDecimal("20"), new BigDecimal("5"), new BigDecimal("30"),
                        FoodState.RAW, "LEGACY", source());
        Recipe r = new Recipe("rec-" + id, foodId, title, new BigDecimal("1"),
                List.of(new RecipeLine("ing-" + id, new BigDecimal("200"), Unit.G)), List.of("Nau chin"), source());
        return new Candidate(id, true, r, Map.of("ing-" + id, new IngredientData(ing, nut, null)));
    }

    @Test
    void recommendsLunchUsingProfileGoalAndDiary() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(dish(1L, 10L, "Cơm gà", "280"), dish(2L, 11L, "Canh rau", null)), false));

        var profiles = mock(UserProfileRepository.class);
        var profile = new UserProfile();
        profile.setAgeYears(30);
        profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
        profile.setHeightCm(new BigDecimal("170"));
        profile.setCurrentWeightKg(new BigDecimal("65"));
        when(profiles.findById(1L)).thenReturn(Optional.of(profile));

        var goals = mock(UserGoalRepository.class);
        var goal = new UserGoal();
        goal.setDailyCaloriesKcal(new BigDecimal("2000"));
        goal.setProteinTargetG(new BigDecimal("120"));
        goal.setCarbsTargetG(new BigDecimal("220"));
        goal.setFatTargetG(new BigDecimal("60"));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(1L)).thenReturn(Optional.of(goal));

        var meal = mock(DiaryMeal.class);
        when(meal.getId()).thenReturn(99L);
        var item = new DiaryItem();
        item.setCaloriesKcal(new BigDecimal("500"));
        item.setProteinG(new BigDecimal("30"));
        item.setCarbsG(new BigDecimal("60"));
        item.setFatG(new BigDecimal("15"));

        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(meal));
        var diaryItems = mock(DiaryItemRepository.class);
        when(diaryItems.findByMealIdInOrderByIdAsc(List.of(99L))).thenReturn(List.of(item));

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.recommend(1L, null);

        assertEquals("NEXT_MEAL_V1", res.recommendationVersion());
        assertEquals(NextMealContract.MealType.LUNCH, res.mealType());
        assertEquals("RECOMMENDED", res.status());
        assertTrue(res.context().profileConfigured());
        assertTrue(res.context().goalConfigured());
        assertEquals(new BigDecimal("500.0"), res.context().consumedTodayCaloriesKcal());
        assertEquals(new BigDecimal("1500.0"), res.context().remainingCaloriesKcal());
        assertEquals(2, res.dishes().size());
        assertEquals("AVAILABLE", res.dishes().get(0).nutritionStatus());
        assertEquals("PENDING", res.dishes().get(1).nutritionStatus());
        assertNull(res.dishes().get(1).nutritionPerServing().caloriesKcal());
    }

    @Test
    void profileMissingUsesFallbackAndNeverEncouragesSkippingMeals() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(dish(1L, 10L, "Cơm gà", "250")), false));
        var profiles = mock(UserProfileRepository.class);
        when(profiles.findById(2L)).thenReturn(Optional.empty());
        var goals = mock(UserGoalRepository.class);
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(2L)).thenReturn(Optional.empty());
        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(any(), any(), any())).thenReturn(List.of());
        var diaryItems = mock(DiaryItemRepository.class);

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.recommend(2L, null);

        assertEquals("PROFILE_INCOMPLETE_FALLBACK", res.status());
        assertFalse(res.context().profileConfigured());
        assertNull(res.context().targetMealCaloriesKcal());
        assertFalse(res.notices().isEmpty());
    }

    @Test
    void filtersDeclaredAllergensAndEmitsSafetyNotice() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(dish(1L, 10L, "Canh chua tôm", "200"), dish(2L, 11L, "Thịt kho trứng", "260")), false));

        var user = new User();
        var profile = new UserProfile();
        profile.setHeightCm(new BigDecimal("168"));
        profile.setCurrentWeightKg(new BigDecimal("60"));
        profile.setAllergyDeclarationStatus(UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
        var profiles = mock(UserProfileRepository.class);
        when(profiles.findById(3L)).thenReturn(Optional.of(profile));

        var goals = mock(UserGoalRepository.class);
        var goal = new UserGoal();
        goal.setDailyCaloriesKcal(new BigDecimal("1900"));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(3L)).thenReturn(Optional.of(goal));

        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(any(), any(), any())).thenReturn(List.of());
        var diaryItems = mock(DiaryItemRepository.class);
        var allergyRepo = mock(UserAllergyRepository.class);
        when(allergyRepo.findByUserIdOrderByIdAsc(3L)).thenReturn(List.of(new UserAllergy(user, "seafood", "Hải sản")));
        var prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(3L)).thenReturn(List.of(new UserDietaryPreference(user, "vietnamese_home", "Cơm nhà Việt")));

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems,
                allergyRepo, prefRepo, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.recommend(3L, null);

        assertEquals(1, res.dishes().size());
        assertEquals("Thịt kho trứng", res.dishes().get(0).nameVi());
        assertEquals("UNVERIFIED", res.dishes().get(0).allergyCheckStatus());
        assertNotNull(res.allergySafetyNotice());
        assertTrue(res.allergySafetyNotice().contains("không cam kết"));
    }

    @Test
    void minorNeverReceivesCalorieDeficitTarget() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(dish(1L, 10L, "Cơm gà", "260")), false));

        var profile = new UserProfile();
        profile.setAgeYears(15);
        profile.setAgeGroup(UserProfile.AgeGroup.TEEN);
        profile.setHeightCm(new BigDecimal("162"));
        profile.setCurrentWeightKg(new BigDecimal("54"));
        var profiles = mock(UserProfileRepository.class);
        when(profiles.findById(4L)).thenReturn(Optional.of(profile));

        var goals = mock(UserGoalRepository.class);
        var goal = new UserGoal();
        goal.setGoalType(UserGoal.GoalType.LOSE);
        goal.setDailyCaloriesKcal(new BigDecimal("1200"));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(4L)).thenReturn(Optional.of(goal));

        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(any(), any(), any())).thenReturn(List.of());
        var diaryItems = mock(DiaryItemRepository.class);

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.recommend(4L, null);

        assertNull(res.context().targetDailyCaloriesKcal());
        assertNull(res.context().targetMealCaloriesKcal());
        assertTrue(res.notices().stream().anyMatch(n -> n.contains("dưới 18")));
    }
}
