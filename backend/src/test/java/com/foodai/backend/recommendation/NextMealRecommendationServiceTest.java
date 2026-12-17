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
    @Test void contextIsBoundedNeutralAndPhraseBased() throws Exception {
        var method = NextMealRecommendationService.class.getDeclaredMethod("mealContextBoost", String.class, String.class,
                NextMealContract.MealType.class, List.class);
        method.setAccessible(true);
        var service = new NextMealRecommendationService(null, null, null, null, null, Clock.fixed(NOW, ZoneOffset.UTC));
        Object[][] cases = {
            {null, null, "BREAKFAST", 0.0}, {"Món lạ", null, "DINNER", 0.0},
            {"Ba chỉ kho dứa", null, "BREAKFAST", 0.0}, {"Bánh", null, "BREAKFAST", 0.0},
            {"BÁNH BAO   nhân thịt [chưa thử bếp]", null, "BREAKFAST", 6.0},
            {"Phở cháo xôi", null, "BREAKFAST", 6.0}, {" ", "banh_bao", "BREAKFAST", 6.0},
            {"Món lạ", "banh_bao", "BREAKFAST", 0.0}, {"Khoai luộc", null, "LUNCH", 0.0},
            {"Cơm rượu", null, "DINNER", 0.0}, {"Cơm gà", null, "LUNCH", 6.0},
            {"Bánh khọt", null, "SNACK", 6.0}, {"Bánh xèo", null, "DINNER", 6.0}
        };
        for (Object[] row : cases) {
            var reasons = new java.util.ArrayList<String>();
            assertEquals(row[3], method.invoke(service, row[0], row[1], NextMealContract.MealType.valueOf((String)row[2]), reasons), java.util.Arrays.toString(row));
            assertEquals((double)row[3] == 0 ? 0 : 1, reasons.size());
        }
    }

    @Test void missingNutritionDiscoveryRetainsContextWithoutRemovingOtherDishes() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(List.of(
                dish(1L, null, "Cháo gà", null), dish(2L, null, "Món lạ", null), dish(3L, null, "Ba chỉ kho dứa", null)), false));
        var service = new NextMealRecommendationService(catalog, null, null, null, null, Clock.fixed(NOW, ZoneOffset.UTC));
        var response = service.recommend(1L, new NextMealContract.Request(NextMealContract.MealType.BREAKFAST, null, 1,
                null, "DN_PILOT", List.of(), List.of(), List.of(), 9, "DATA_ALGORITHM_V1", null, true));
        assertEquals(3, response.discoveryDishes().size());
        var first = response.discoveryDishes().getFirst();
        assertEquals("Cháo gà", first.nameVi());
        assertEquals(6.0, first.rankingScore().doubleValue());
        assertNull(first.balanceScore());
        assertNull(first.nutritionPerServing().caloriesKcal());
        assertTrue(first.matchReasons().contains("Thường dùng cho bữa sáng"));
        assertTrue(first.matchReasons().contains("Chưa đủ dữ liệu dinh dưỡng"));
    }

    @Test void eatOutOnlyUsesSameSoftContextAndExclusions() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(List.of(), false));
        var food = mock(com.foodai.backend.entity.Food.class);
        when(food.getId()).thenReturn(39L); when(food.getNameVi()).thenReturn("Phở bò");
        when(food.getCatalogStatus()).thenReturn(com.foodai.backend.entity.Food.CatalogStatus.PUBLISHED);
        var foods = mock(com.foodai.backend.repository.FoodRepository.class); when(foods.findAll()).thenReturn(List.of(food));
        var service = new NextMealRecommendationService(catalog,null,null,null,null,null,null,null,foods,
                Clock.fixed(Instant.parse("2026-12-05T05:00:00Z"),ZoneOffset.UTC),null);
        var response = service.recommend(1L, new NextMealContract.Request(NextMealContract.MealType.BREAKFAST,null,1,null,"DN_PILOT",
                List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        var first = response.dishes().getFirst();
        assertEquals(39L, first.foodId()); assertNull(first.recipeId());
        assertTrue(first.matchReasons().contains("Thường dùng cho bữa sáng"));
        assertNull(first.balanceScore());
        var excluded = service.recommend(1L, new NextMealContract.Request(NextMealContract.MealType.BREAKFAST,null,1,null,"DN_PILOT",
                List.of(),List.of(39L),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        assertTrue(excluded.dishes().isEmpty()); assertTrue(excluded.discoveryDishes().isEmpty());
    }

    @Test void mealContextRanksBreakfastLunchDinnerWithEquivalentCandidates() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(List.of(
                dish(1L, null, "Ba chỉ kho dứa", "250"),
                dish(2L, null, "Bánh bao nhân thịt", "250"),
                dish(3L, null, "Món chưa phân loại", "250")), false));
        var service = new NextMealRecommendationService(catalog, null, null, null, null, Clock.fixed(NOW, ZoneOffset.UTC));
        var results = new java.util.ArrayList<NextMealContract.Response>();
        for (var meal : List.of(NextMealContract.MealType.BREAKFAST, NextMealContract.MealType.LUNCH, NextMealContract.MealType.DINNER)) {
            var result = service.recommend(1L, new NextMealContract.Request(meal, null, 1, null, "DN_PILOT", List.of(), List.of(), List.of(), 9));
            results.add(result);
            System.out.println("MEAL_CONTEXT_SNAPSHOT " + meal + " " + result.dishes().stream()
                    .map(d -> d.nameVi() + "=" + d.balanceScore() + ":" + d.matchReasons()).toList());
        }
        assertEquals("Bánh bao nhân thịt", results.get(0).dishes().getFirst().nameVi());
        for (int i = 0; i < results.size(); i++) {
            var rows = results.get(i).dishes();
            String preferred = i == 0 ? "Bánh bao nhân thịt" : "Ba chỉ kho dứa";
            double neutral = rows.stream().filter(d -> d.nameVi().equals("Món chưa phân loại")).findFirst().orElseThrow().balanceScore();
            assertEquals(neutral + 6, rows.stream().filter(d -> d.nameVi().equals(preferred)).findFirst().orElseThrow().balanceScore());
            assertEquals(3, rows.size(), "Soft context must not remove candidates");
        }
    }

    @Test void reasonsSeparateMealContextFromEnergy() throws Exception {
        var method = NextMealRecommendationService.class.getDeclaredMethod("scoreCandidate", NextMealContract.MealType.class,
                BigDecimal.class, NextMealContract.NutritionPerServing.class, NextMealContract.MacroSummary.class,
                long.class, BigDecimal.class, BigDecimal.class, List.class, boolean.class);
        method.setAccessible(true);
        var service = new NextMealRecommendationService(null, null, null, null, null, Clock.fixed(NOW, ZoneOffset.UTC));
        for (BigDecimal target : new BigDecimal[]{null, new BigDecimal("500")}) {
            var reasons = new java.util.ArrayList<String>();
            method.invoke(service, NextMealContract.MealType.BREAKFAST, target,
                    new NextMealContract.NutritionPerServing(new BigDecimal("713"), null, null, null), null, 0L, null, null, reasons, false);
            assertTrue(reasons.stream().noneMatch(r -> r.contains("Phù hợp bữa sáng") || r.contains("chưa đủ dữ liệu dinh dưỡng")), reasons.toString());
            assertTrue(reasons.stream().anyMatch(r -> r.contains("713")), reasons.toString());
        }
    }

    @Test void missingCookCostKeepsEatOutBudgetPathAndDefaultReferenceRegion() {
        var catalog=mock(RecommendationCatalog.class);
        when(catalog.load(any(),any(),any())).thenReturn(new Catalog(List.of(dish(1L,39L,"Phở bò","250")),false));
        var food=mock(com.foodai.backend.entity.Food.class);
        when(food.getId()).thenReturn(39L);when(food.getNameVi()).thenReturn("Phở bò");
        var foods=mock(com.foodai.backend.repository.FoodRepository.class);when(foods.findAll()).thenReturn(List.of(food));
        var service=new NextMealRecommendationService(catalog,null,null,null,null,null,null,null,foods,
                Clock.fixed(Instant.parse("2026-12-05T05:00:00Z"),ZoneOffset.UTC),null);
        for(String region:new String[]{null,"DN_PILOT"}) {
            var res=service.recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal("100000"),region,
                    List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
            assertEquals(1,res.dishes().size(),"Eat Out must survive missing Cook cost");
            var row=res.dishes().getFirst();assertTrue(row.cookHomeAvailable());assertNotNull(row.estimatedEatOutPriceVnd());
            assertEquals(DataAlgorithmAssessment.BudgetStatus.UNKNOWN,row.budgetAssessment().status());
            assertEquals(DataAlgorithmAssessment.BudgetStatus.ESTIMATED_MAY_EXCEED,row.eatOutBudgetAssessment().status());
            assertEquals("DN_PILOT",res.effectiveRegion());
            if(region==null)assertNotNull(res.regionNotice());
        }
    }
    private NextMealRecommendationService pricedService(boolean cookPrice, boolean eatPrice) {
        var catalog=mock(RecommendationCatalog.class);
        when(catalog.load(any(),any(),any())).thenReturn(new Catalog(List.of(dish(1L,39L,"Recipe","250")),false));
        var food=mock(com.foodai.backend.entity.Food.class);when(food.getId()).thenReturn(39L);
        when(food.getNameVi()).thenReturn(eatPrice?"Phở bò":"NO_QUOTE");
        var foods=mock(com.foodai.backend.repository.FoodRepository.class);when(foods.findAll()).thenReturn(List.of(food));
        var source=mock(DataAlgorithmPriceSource.class);
        when(source.eligibleReferenceRegions(any())).thenReturn(java.util.Set.of("DN_PILOT"));
        var quote=new CookHomePriceCatalog.Quote(1,"ing-1","RAW",CookHomeCostCalculator.Unit.G,new BigDecimal("1000"),
                new CookHomeCostCalculator.Range(new BigDecimal("10000"),new BigDecimal("15000"),new BigDecimal("20000")),
                "DN_PILOT","PURCHASE_MASS_ESTIMATE","AI_ASSISTED_ESTIMATE",CookHomeCostCalculator.Verification.ESTIMATED,
                "LOW",Instant.parse("2026-12-04T00:00:00Z"),Instant.parse("2026-12-31T23:59:59Z"),List.of(),new BigDecimal("1000"),"STAPLES");
        when(source.load(any(),any(),any(),anyBoolean())).thenReturn(new DataAlgorithmPriceSource.Snapshot("QA",cookPrice?Map.of("ing-1",quote):Map.of()));
        return new NextMealRecommendationService(catalog,null,null,null,null,null,null,null,foods,
                Clock.fixed(Instant.parse("2026-12-05T05:00:00Z"),ZoneOffset.UTC),source);
    }
    @Test void independentModesSurviveMissingCounterpartAtBudgetCaps() {
        for(boolean cook:new boolean[]{true,false})for(int cap:new int[]{50000,100000}) {
            var service=pricedService(cook,!cook);
            var res=service.recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal(cap),null,
                    List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
            assertEquals(1,res.dishes().size());assertTrue(res.discoveryDishes().isEmpty());
            var row=res.dishes().getFirst();
            assertEquals(cook?DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET:DataAlgorithmAssessment.BudgetStatus.UNKNOWN,row.budgetAssessment().status());
            assertEquals(!cook,row.estimatedEatOutPriceVnd()!=null);
        }
    }
    @Test void unsupportedExplicitRegionNeverUsesReferenceQuote() {
        var res=pricedService(true,true).recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal("50000"),"UNSUPPORTED",
                List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        assertEquals("UNSUPPORTED",res.effectiveRegion());assertTrue(res.dishes().isEmpty());
        var row=res.discoveryDishes().getFirst();assertNull(row.estimatedCookCostVnd());assertNull(row.estimatedEatOutPriceVnd());
    }
    @Test void eatOutBudgetScalesPeopleWhileQuoteStaysPerServing() {
        var res=pricedService(false,true).recommend(1L,new NextMealContract.Request(null,null,3,new BigDecimal("100000"),"DN_PILOT",
                List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        assertTrue(res.dishes().isEmpty());
        var row=res.discoveryDishes().getFirst();
        assertEquals(3,row.eatOutBudgetAssessment().people());
        assertEquals(DataAlgorithmAssessment.BudgetStatus.OVER_BUDGET,row.eatOutBudgetAssessment().status());
        assertEquals(new BigDecimal("40000"),row.estimatedEatOutPriceVnd().min());
    }
    @Test void unknownBothModesCannotClaimBudgetAndExclusionsStillWin() {
        var service=pricedService(false,false);
        var res=service.recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal("50000"),null,
                List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        assertTrue(res.dishes().isEmpty());assertEquals(1,res.discoveryDishes().size());
        var excluded=service.recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal("50000"),null,
                List.of(),List.of(39L),List.of(),9,"DATA_ALGORITHM_V1",null,true));
        assertTrue(excluded.dishes().isEmpty());assertTrue(excluded.discoveryDishes().isEmpty());
    }
    @Test void bothModesOverBudgetExcludedButUnknownCounterpartStaysHonestDiscovery() {
        for(boolean eatPrice:new boolean[]{true,false}) {
            var res=pricedService(true,eatPrice).recommend(1L,new NextMealContract.Request(null,null,1,new BigDecimal("1000"),null,
                    List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true));
            assertTrue(res.dishes().isEmpty());
            assertEquals(eatPrice?0:1,res.discoveryDishes().size());
            if(!eatPrice)assertEquals(DataAlgorithmAssessment.BudgetStatus.UNKNOWN,res.discoveryDishes().getFirst().eatOutBudgetAssessment().status());
        }
    }
    @Test void ambiguousReferenceDoesNotFallThroughToPilotAndConfiguredRegionWins() {
        var catalog=mock(RecommendationCatalog.class);when(catalog.load(any(),any(),any())).thenReturn(new Catalog(List.of(),false));
        var source=mock(DataAlgorithmPriceSource.class);when(source.eligibleReferenceRegions(any())).thenReturn(java.util.Set.of("A","B"));
        when(source.load(any(),any(),any(),anyBoolean())).thenReturn(DataAlgorithmPriceSource.Snapshot.unavailable());
        var service=new NextMealRecommendationService(catalog,null,null,null,null,null,null,
                Clock.fixed(Instant.parse("2026-12-05T05:00:00Z"),ZoneOffset.UTC),source);
        var req=new NextMealContract.Request(null,null,1,null,null,List.of(),List.of(),List.of(),9,"DATA_ALGORITHM_V1",null,true);
        assertNull(service.recommend(1L,req).effectiveRegion());
        when(source.resolveEffectiveRegion(null)).thenReturn("CONFIGURED");
        assertEquals("CONFIGURED",service.recommend(1L,req).effectiveRegion());
    }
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
        return dishWithAllergen(id, foodId, title, kcalPer100g, List.of(), AllergenStatus.UNKNOWN);
    }

    private static Candidate dishWithAllergen(long id, Long foodId, String title, String kcalPer100g,
            List<String> allergenTags, AllergenStatus allergenStatus) {
        Ingredient ing = new Ingredient("ing-" + id, "Nguyen lieu " + id, FoodState.RAW, source(), allergenTags, allergenStatus);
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
                List.of(
                        dishWithAllergen(1L, 10L, "Canh chua tôm", "200", List.of("seafood", "shellfish"), AllergenStatus.VERIFIED_TAGGED),
                        dishWithAllergen(2L, 11L, "Thịt kho trứng", "260", List.of("NONE"), AllergenStatus.VERIFIED_TAGGED),
                        dishWithAllergen(3L, 12L, "Món chưa rõ dị ứng", "220", List.of(), AllergenStatus.UNKNOWN),
                        dishWithAllergen(4L, 13L, "Món gia vị tổng hợp", "230", List.of("soy"), AllergenStatus.COMPOUND_MAY_CONTAIN)),
                false));

        var user = new User();
        var profile = new UserProfile();
        profile.setAgeYears(28);
        profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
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
        assertEquals("CLEAR_STRUCTURED", res.dishes().get(0).allergyCheckStatus());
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

    @Test
    void vegetarianUserExcludesMeatAndKeepsVegetarianDishes() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(
                        dishWithAllergen(1L, 10L, "Thịt kho trứng", "260", List.of("egg"), AllergenStatus.VERIFIED_TAGGED),
                        dishWithAllergen(2L, 11L, "Canh chua tôm", "200", List.of("seafood"), AllergenStatus.VERIFIED_TAGGED),
                        dishWithAllergen(3L, 12L, "Cà rốt xào nấm mỡ", "180", List.of("NONE"), AllergenStatus.VERIFIED_TAGGED)),
                false));

        var user = new User();
        var profile = new UserProfile();
        profile.setAgeYears(27);
        profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
        profile.setHeightCm(new BigDecimal("165"));
        profile.setCurrentWeightKg(new BigDecimal("58"));
        var profiles = mock(UserProfileRepository.class);
        when(profiles.findById(5L)).thenReturn(Optional.of(profile));

        var goals = mock(UserGoalRepository.class);
        var goal = new UserGoal();
        goal.setDailyCaloriesKcal(new BigDecimal("1850"));
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(5L)).thenReturn(Optional.of(goal));

        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(any(), any(), any())).thenReturn(List.of());
        var diaryItems = mock(DiaryItemRepository.class);
        var allergyRepo = mock(UserAllergyRepository.class);
        when(allergyRepo.findByUserIdOrderByIdAsc(5L)).thenReturn(List.of());
        var prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(5L)).thenReturn(List.of(new UserDietaryPreference(user, "vegetarian", "Ăn chay")));

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems,
                allergyRepo, prefRepo, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.recommend(5L, null);

        assertEquals(1, res.dishes().size());
        assertEquals("Cà rốt xào nấm mỡ", res.dishes().get(0).nameVi());
    }

    @Test
    void minorOptInWithEatOutLeavesBalanceScoreNullWithoutNpe() {
        var catalog = mock(RecommendationCatalog.class);
        when(catalog.load(any(), any(), any())).thenReturn(new Catalog(
                List.of(dishWithAllergen(1L, 39L, "Phở bò", "260", List.of("NONE"), AllergenStatus.VERIFIED_TAGGED)), false));

        var profile = new UserProfile();
        profile.setAgeYears(15);
        profile.setAgeGroup(UserProfile.AgeGroup.TEEN);
        profile.setHeightCm(new BigDecimal("162"));
        profile.setCurrentWeightKg(new BigDecimal("54"));
        var profiles = mock(UserProfileRepository.class);
        when(profiles.findById(6L)).thenReturn(Optional.of(profile));

        var goals = mock(UserGoalRepository.class);
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(6L)).thenReturn(Optional.empty());
        var diaryMeals = mock(DiaryMealRepository.class);
        when(diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(any(), any(), any())).thenReturn(List.of());
        var diaryItems = mock(DiaryItemRepository.class);
        var allergies = mock(UserAllergyRepository.class);
        when(allergies.findByUserIdOrderByIdAsc(6L)).thenReturn(List.of());
        var prefs = mock(UserDietaryPreferenceRepository.class);
        when(prefs.findByUserIdOrderByIdAsc(6L)).thenReturn(List.of());

        var food = mock(com.foodai.backend.entity.Food.class);
        when(food.getId()).thenReturn(39L);
        when(food.getNameVi()).thenReturn("Phở bò");
        when(food.getCatalogStatus()).thenReturn(com.foodai.backend.entity.Food.CatalogStatus.PUBLISHED);
        when(food.hasNutrition()).thenReturn(true);
        when(food.getStandardServingGrams()).thenReturn(new BigDecimal("550"));
        when(food.getCaloriesPer100gKcal()).thenReturn(new BigDecimal("72"));
        when(food.getProteinPer100gG()).thenReturn(new BigDecimal("4.3"));
        when(food.getCarbsPer100gG()).thenReturn(new BigDecimal("9.6"));
        when(food.getFatPer100gG()).thenReturn(new BigDecimal("1.5"));
        var foodRepo = mock(com.foodai.backend.repository.FoodRepository.class);
        when(foodRepo.findAll()).thenReturn(List.of(food));

        var service = new NextMealRecommendationService(catalog, profiles, goals, diaryMeals, diaryItems,
                allergies, prefs, null, foodRepo, Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC), null);
        var req = new NextMealContract.Request(NextMealContract.MealType.LUNCH, null, 1, null, "DN_PILOT",
                List.of(), List.of(), List.of(), 6, "DATA_ALGORITHM_V1", null, false);
        var res = service.recommend(6L, req);

        assertEquals(1, res.dishes().size()); // Same canonical food keeps both paths on one card.
        assertTrue(res.dishes().stream().allMatch(d -> d.balanceScore() == null));
        var dish=res.dishes().getFirst();
        assertTrue(dish.cookHomeAvailable());
        assertTrue(dish.eatOutAvailable());
        assertEquals(39L,dish.foodId());
        assertNotNull(dish.estimatedEatOutPriceVnd());
        assertNull(res.context().targetDailyCaloriesKcal());
        assertNull(res.context().targetMealCaloriesKcal());
    }
}
