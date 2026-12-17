package com.foodai.backend.recommendation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PersonalizedEatOutServiceTest {

    private static final Long USER_ID = 42L;
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-16T05:00:00Z"), ZoneOffset.UTC);

    private FoodVariantRepository variantRepo;
    private FoodPortionRepository portionRepo;
    private UserProfileRepository profileRepo;
    private UserGoalRepository goalRepo;
    private DiaryMealRepository mealRepo;
    private DiaryItemRepository itemRepo;
    private UserAllergyRepository allergyRepo;
    private UserDietaryPreferenceRepository prefRepo;
    private UserSettingsRepository settingsRepo;
    private HitlCatalogNextMealService service;

    private Food phoBo;
    private Food banhMi;
    private Food goiCuon;
    private FoodVariant phoTai;
    private FoodVariant banhMiThit;
    private FoodVariant banhMiChay;
    private FoodVariant goiCuonTom;

    @BeforeEach
    void setUp() {
        variantRepo = mock(FoodVariantRepository.class);
        portionRepo = mock(FoodPortionRepository.class);
        profileRepo = mock(UserProfileRepository.class);
        goalRepo = mock(UserGoalRepository.class);
        mealRepo = mock(DiaryMealRepository.class);
        itemRepo = mock(DiaryItemRepository.class);
        allergyRepo = mock(UserAllergyRepository.class);
        prefRepo = mock(UserDietaryPreferenceRepository.class);
        settingsRepo = mock(UserSettingsRepository.class);

        phoBo = buildFood(18L, "Phở bò");
        banhMi = buildFood(5L, "Bánh mì");
        goiCuon = buildFood(15L, "Gỏi cuốn");

        phoTai = buildVariant(101L, phoBo, "pho_tai", "Phở bò tái", "115.00", "9.20", "14.00", "2.40", Food.DataQuality.VERIFIED);
        banhMiThit = buildVariant(102L, banhMi, "thit_nguoi", "Bánh mì thịt nguội", "285.00", "12.50", "38.00", "9.10", Food.DataQuality.ESTIMATED);
        banhMiChay = buildVariant(103L, banhMi, "chay_dau_hu", "Bánh mì chay đậu hũ", "220.00", "9.50", "36.00", "4.20", Food.DataQuality.ESTIMATED);
        goiCuonTom = buildVariant(104L, goiCuon, "tom_thit", "Gỏi cuốn tôm thịt", "145.00", "9.80", "18.50", "3.20", Food.DataQuality.VERIFIED);

        List<FoodVariant> allVariants = new ArrayList<>(List.of(phoTai, banhMiThit, banhMiChay, goiCuonTom));
        when(variantRepo.findAllAvailablePublished()).thenReturn(allVariants);

        when(portionRepo.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(anyLong())).thenReturn(List.of());
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(18L))
                .thenReturn(threePortions(10L, phoBo, null, "360.00", "480.00", "600.00", "tô"));
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(5L))
                .thenReturn(threePortions(20L, banhMi, null, "120.00", "165.00", "210.00", "ổ"));
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(15L))
                .thenReturn(threePortions(30L, goiCuon, null, "130.00", "195.00", "260.00", "phần"));

        UserProfile adult = new UserProfile();
        adult.setAgeYears(24);
        adult.setAgeGroup(UserProfile.AgeGroup.ADULT);
        adult.setHeightCm(new BigDecimal("170.0"));
        adult.setCurrentWeightKg(new BigDecimal("65.0"));
        when(profileRepo.findById(USER_ID)).thenReturn(Optional.of(adult));
        when(settingsRepo.findById(USER_ID)).thenReturn(Optional.empty());
        when(allergyRepo.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of());
        when(prefRepo.findByUserIdOrderByIdAsc(USER_ID)).thenReturn(List.of());
        when(mealRepo.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(eq(USER_ID), any(), any())).thenReturn(List.of());
        when(itemRepo.findByMealIdInOrderByIdAsc(any())).thenReturn(List.of());

        service = new HitlCatalogNextMealService(
                variantRepo, portionRepo, profileRepo, goalRepo, mealRepo, itemRepo, allergyRepo, prefRepo, settingsRepo, FIXED_CLOCK);
    }

    @Test
    void noGoalConfiguredReturnsHonestNoGoalContextWithBalancedSuggestions() {
        when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(USER_ID)).thenReturn(Optional.empty());

        var res = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, null, null, 0, 6));

        assertEquals("EAT_OUT_HITL_V1", res.contractVersion());
        assertFalse(res.context().goalConfigured());
        assertEquals("NO_GOAL", res.context().calorieBudgetState());
        assertFalse(res.recommendations().isEmpty());
    }

    @Test
    void configuredGoalTracksDiaryUpdatesAndTargetExceededUsesSupportiveLightPortions() {
        UserGoal goal = buildGoal(UserGoal.GoalType.LOSE, "1800.00", "135.00", "180.00", "55.00");
        when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(USER_ID)).thenReturn(Optional.of(goal));

        // 1. Zero meals logged today -> EMPTY, remaining = 1800 kcal
        var morning = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, null, null, 0, 6));
        assertEquals("ON_TRACK", morning.context().calorieBudgetState());
        assertEquals(0, new BigDecimal("1800.00").compareTo(morning.context().remainingCaloriesKcal()));
        assertEquals("EMPTY", morning.context().diaryCompleteness());

        // 2. Partial daily consumption (1100 kcal logged) -> remaining = 700 kcal
        mockDiaryItems(diaryItem("1100.00", "70.00", "120.00", "32.00"));
        var midday = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, null, null, 0, 6));
        assertEquals("ON_TRACK", midday.context().calorieBudgetState());
        assertEquals(0, new BigDecimal("700.00").compareTo(midday.context().remainingCaloriesKcal()));
        assertEquals("COMPLETE", midday.context().diaryCompleteness());

        // 3. Near target (1600 kcal logged -> 200 kcal remaining < 320 kcal) -> NEAR_TARGET
        mockDiaryItems(diaryItem("1600.00", "110.00", "165.00", "45.00"));
        var nearTarget = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.DINNER, null, null, 0, 6));
        assertEquals("NEAR_TARGET", nearTarget.context().calorieBudgetState());

        // 4. Exceeded daily target (2050 kcal logged > 1800 kcal target) -> TARGET_EXCEEDED, supportive lighter balanced suggestions
        mockDiaryItems(diaryItem("2050.00", "130.00", "230.00", "65.00"));
        var exceeded = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.DINNER, null, null, 0, 6));
        assertEquals("TARGET_EXCEEDED", exceeded.context().calorieBudgetState());
        assertEquals(0, new BigDecimal("250.00").compareTo(exceeded.context().exceededCaloriesKcal()));
        assertFalse(exceeded.recommendations().isEmpty(), "Never tell user to skip meals; suggest lighter balanced portions");
        assertEquals("SMALL", exceeded.recommendations().get(0).portionKey());
    }

    @Test
    void incompleteDiaryEntriesRemainPartialOrUnknownNeverConvertedToZero() {
        UserGoal goal = buildGoal(UserGoal.GoalType.MAINTAIN, "2000.00", "140.00", "220.00", "62.00");
        when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(USER_ID)).thenReturn(Optional.of(goal));

        // 1 known item (500 kcal) + 1 custom PENDING item (null kcal) -> PARTIAL
        mockDiaryItems(
                diaryItem("500.00", "30.00", "60.00", "14.00"),
                diaryItem(null, null, null, null));

        var partial = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.DINNER, null, null, 0, 6));
        assertEquals("PARTIAL", partial.context().diaryCompleteness());
        assertEquals(1, partial.context().unknownNutritionItemCount());
        assertEquals(0, new BigDecimal("500.00").compareTo(partial.context().consumedTodayCaloriesKcal()));

        // Only unknown item -> UNKNOWN, consumedTodayCaloriesKcal is null (never 0!)
        mockDiaryItems(diaryItem(null, null, null, null));
        var unknown = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.DINNER, null, null, 0, 6));
        assertEquals("UNKNOWN", unknown.context().diaryCompleteness());
        assertNull(unknown.context().consumedTodayCaloriesKcal(), "Unknown diary totals must stay null, never 0");
    }

    @Test
    void enforcesAllergyExclusionsVegetarianPreferenceBudgetAndAdminCatalogUpdates() {
        UserGoal goal = buildGoal(UserGoal.GoalType.MAINTAIN, "2000.00", "140.00", "220.00", "62.00");
        when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(USER_ID)).thenReturn(Optional.of(goal));

        User u = new User();
        when(allergyRepo.findByUserIdOrderByIdAsc(USER_ID))
                .thenReturn(List.of(new UserAllergy(u, "shellfish", "Tôm / Hải sản có vỏ")));

        var noShellfish = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, null, null, 0, 6));
        assertTrue(noShellfish.recommendations().stream().noneMatch(r -> r.variantKey().equals("tom_thit")),
                "Shellfish allergy must exclude Gỏi cuốn tôm thịt");

        // Vegetarian dietary restriction -> keeps only vegetarian options (Bánh mì chay đậu hũ)
        when(prefRepo.findByUserIdOrderByIdAsc(USER_ID))
                .thenReturn(List.of(new UserDietaryPreference(u, "vegetarian", "Ăn chay")));
        var vegOnly = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, new BigDecimal("35000"), null, 0, 6));
        assertFalse(vegOnly.recommendations().isEmpty());
        assertTrue(vegOnly.recommendations().stream().allMatch(r -> r.variantKey().equals("chay_dau_hu")));
        assertEquals("WITHIN_BUDGET", vegOnly.recommendations().get(0).budgetStatus());

        // Simulate Admin updating Bánh mì chay đậu hũ caloriesPer100g from 220 -> 240 kcal/100g
        banhMiChay.setCaloriesPer100gKcal(new BigDecimal("240.00"));
        var afterAdminEdit = service.recommendEatOut(USER_ID, new EatOutRecommendationContract.Request(
                NextMealContract.MealType.LUNCH, new BigDecimal("35000"), null, 0, 6));
        assertNotEquals(vegOnly.recommendations().get(0).caloriesKcal(),
                afterAdminEdit.recommendations().get(0).caloriesKcal(),
                "Admin catalog updates must immediately reflect in Personalized Eat Out");
    }

    private void mockDiaryItems(DiaryItem... items) {
        DiaryMeal meal = new DiaryMeal();
        ReflectionTestUtils.setField(meal, "id", 900L);
        when(mealRepo.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(eq(USER_ID), any(), any()))
                .thenReturn(List.of(meal));
        when(itemRepo.findByMealIdInOrderByIdAsc(any())).thenReturn(List.of(items));
    }

    private static DiaryItem diaryItem(String kcal, String p, String c, String f) {
        DiaryItem item = new DiaryItem();
        if (kcal != null) item.setCaloriesKcal(new BigDecimal(kcal));
        if (p != null) item.setProteinG(new BigDecimal(p));
        if (c != null) item.setCarbsG(new BigDecimal(c));
        if (f != null) item.setFatG(new BigDecimal(f));
        return item;
    }

    private static UserGoal buildGoal(UserGoal.GoalType type, String kcal, String p, String c, String f) {
        UserGoal g = new UserGoal();
        g.setGoalType(type);
        g.setDailyCaloriesKcal(new BigDecimal(kcal));
        g.setProteinTargetG(new BigDecimal(p));
        g.setCarbsTargetG(new BigDecimal(c));
        g.setFatTargetG(new BigDecimal(f));
        g.setEffectiveFrom(LocalDate.of(2026, 12, 1));
        return g;
    }

    private static Food buildFood(Long id, String nameVi) {
        Food f = new Food();
        ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi(nameVi);
        f.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        return f;
    }

    private static FoodVariant buildVariant(
            Long id, Food food, String key, String nameVi,
            String kcal, String p, String c, String f, Food.DataQuality quality) {
        FoodVariant v = new FoodVariant();
        ReflectionTestUtils.setField(v, "id", id);
        v.setFood(food);
        v.setVariantKey(key);
        v.setNameVi(nameVi);
        v.setActive(true);
        v.setOther(false);
        v.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        v.setCaloriesPer100gKcal(new BigDecimal(kcal));
        v.setProteinPer100gG(new BigDecimal(p));
        v.setCarbsPer100gG(new BigDecimal(c));
        v.setFatPer100gG(new BigDecimal(f));
        v.setDataQuality(quality);
        v.setEstimationMethod(FoodVariant.EstimationMethod.DIRECT_REFERENCE);
        v.setNutritionSource("NIN / USDA Reference");
        return v;
    }

    private static List<FoodPortion> threePortions(
            long baseId, Food food, FoodVariant variant, String sG, String mG, String lG, String unit) {
        return List.of(
                portion(baseId + 1, food, variant, FoodPortion.PortionKey.SMALL, "Nhỏ (~" + sG + " g)", unit, sG),
                portion(baseId + 2, food, variant, FoodPortion.PortionKey.MEDIUM, "Vừa (~" + mG + " g)", unit, mG),
                portion(baseId + 3, food, variant, FoodPortion.PortionKey.LARGE, "Lớn (~" + lG + " g)", unit, lG));
    }

    private static FoodPortion portion(
            long id, Food food, FoodVariant variant, FoodPortion.PortionKey key, String label, String unit, String grams) {
        FoodPortion p = new FoodPortion();
        p.setId(id);
        p.setFood(food);
        p.setVariant(variant);
        p.setPortionKey(key);
        p.setLabelVi(label);
        p.setServingUnit(unit);
        p.setGrams(new BigDecimal(grams));
        p.setWeightBasis(FoodPortion.WeightBasis.ESTIMATED_SERVING);
        p.setActive(true);
        return p;
    }
}
