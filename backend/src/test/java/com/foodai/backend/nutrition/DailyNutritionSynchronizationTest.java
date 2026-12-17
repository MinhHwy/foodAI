package com.foodai.backend.nutrition;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.chat.FoodChatRequest;
import com.foodai.backend.chat.FoodChatResponse;
import com.foodai.backend.chat.FoodChatService;
import com.foodai.backend.dto.request.CreateDiaryMealRequest;
import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.entity.MealType;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.nutrition.service.DailyNutritionService;
import com.foodai.backend.recommendation.CookHomeDishContract;
import com.foodai.backend.recommendation.EatOutRecommendationContract;
import com.foodai.backend.recommendation.HitlCatalogNextMealService;
import com.foodai.backend.recommendation.HitlCookHomeService;
import com.foodai.backend.recommendation.NextMealContract;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import com.foodai.backend.service.FoodDiaryService;
import com.foodai.backend.service.NutritionCalculator;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

class DailyNutritionSynchronizationTest {

    private static final Long USER_A_ID = 1L;
    private static final Long USER_B_ID = 2L;
    // 2026-12-16T18:55:00Z == 2026-12-17 01:55:00 +07:00 (Asia/Ho_Chi_Minh past midnight while UTC is still 16th!)
    private static final Clock VN_PAST_MIDNIGHT_CLOCK =
            Clock.fixed(Instant.parse("2026-12-16T18:55:00Z"), ZoneOffset.UTC);

    private FoodRepository foodRepo;
    private FoodVariantRepository variantRepo;
    private FoodPortionRepository portionRepo;
    private RecognitionItemRepository recognitionItemRepo;
    private UserProfileRepository profileRepo;
    private UserGoalRepository goalRepo;
    private DiaryMealRepository mealRepo;
    private DiaryItemRepository itemRepo;
    private UserAllergyRepository allergyRepo;
    private UserDietaryPreferenceRepository prefRepo;
    private UserSettingsRepository settingsRepo;

    private DailyNutritionService dailyNutritionService;
    private FoodDiaryService foodDiaryService;
    private HitlCatalogNextMealService hitlNextMealService;
    private HitlCookHomeService hitlCookHomeService;

    private User userA;
    private User userB;
    private Food goiCuonFood;
    private Food banhMiFood;
    private Food phoBoFood;

    private final AtomicLong mealIdSeq = new AtomicLong(100);
    private final AtomicLong itemIdSeq = new AtomicLong(500);
    private final List<DiaryMeal> persistedMeals = new ArrayList<>();
    private final Map<Long, List<DiaryItem>> persistedItemsByMeal = new HashMap<>();

    @BeforeEach
    void setUp() {
        foodRepo = mock(FoodRepository.class);
        variantRepo = mock(FoodVariantRepository.class);
        portionRepo = mock(FoodPortionRepository.class);
        recognitionItemRepo = mock(RecognitionItemRepository.class);
        profileRepo = mock(UserProfileRepository.class);
        goalRepo = mock(UserGoalRepository.class);
        mealRepo = mock(DiaryMealRepository.class);
        itemRepo = mock(DiaryItemRepository.class);
        allergyRepo = mock(UserAllergyRepository.class);
        prefRepo = mock(UserDietaryPreferenceRepository.class);
        settingsRepo = mock(UserSettingsRepository.class);

        userA = new User();
        ReflectionTestUtils.setField(userA, "id", USER_A_ID);
        userA.setEmail("usera@foodai.test");

        userB = new User();
        ReflectionTestUtils.setField(userB, "id", USER_B_ID);
        userB.setEmail("userb@foodai.test");

        goiCuonFood = buildFood(15L, "Gỏi cuốn");
        banhMiFood = buildFood(5L, "Bánh mì");
        phoBoFood = buildFood(18L, "Phở bò");
        phoBoFood.setStandardServingGrams(new BigDecimal("450.00"));
        phoBoFood.setCaloriesPer100gKcal(new BigDecimal("115.00"));
        phoBoFood.setProteinPer100gG(new BigDecimal("9.20"));
        phoBoFood.setCarbsPer100gG(new BigDecimal("14.00"));
        phoBoFood.setFatPer100gG(new BigDecimal("2.40"));
        when(foodRepo.findById(15L)).thenReturn(Optional.of(goiCuonFood));
        when(foodRepo.findById(5L)).thenReturn(Optional.of(banhMiFood));
        when(foodRepo.findById(18L)).thenReturn(Optional.of(phoBoFood));

        FoodVariant phoTai = buildVariant(101L, phoBoFood, "pho_tai", "Phở bò tái",
                "115.00", "9.20", "14.00", "2.40", Food.DataQuality.VERIFIED);
        FoodVariant banhMiThit = buildVariant(102L, banhMiFood, "thit_nguoi", "Bánh mì thịt",
                "256.72", "11.50", "35.20", "7.65", Food.DataQuality.ESTIMATED);
        FoodVariant goiCuonTom = buildVariant(104L, goiCuonFood, "goi_cuon_tom", "Gỏi cuốn tôm",
                "145.00", "9.80", "18.50", "3.20", Food.DataQuality.ESTIMATED);
        when(variantRepo.findAllAvailablePublished()).thenReturn(List.of(phoTai, banhMiThit, goiCuonTom));
        when(portionRepo.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(anyLong())).thenReturn(List.of());
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(18L))
                .thenReturn(threePortions(10L, phoBoFood, "320.00", "450.00", "580.00", "tô"));
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(5L))
                .thenReturn(threePortions(20L, banhMiFood, "120.00", "165.00", "210.00", "ổ"));
        when(portionRepo.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(15L))
                .thenReturn(threePortions(30L, goiCuonFood, "150.00", "260.00", "390.00", "phần"));

        configureAdultUser(USER_A_ID, "1788.00", "134.10", "201.15", "49.67", LocalDate.of(2026, 12, 1));
        configureAdultUser(USER_B_ID, "2200.00", "165.00", "247.50", "61.11", LocalDate.of(2026, 12, 1));

        when(mealRepo.save(any(DiaryMeal.class))).thenAnswer(inv -> {
            DiaryMeal m = inv.getArgument(0);
            if (m.getId() == null) {
                ReflectionTestUtils.setField(m, "id", mealIdSeq.incrementAndGet());
            }
            persistedMeals.removeIf(existing -> existing.getId().equals(m.getId()));
            persistedMeals.add(m);
            return m;
        });
        when(itemRepo.save(any(DiaryItem.class))).thenAnswer(inv -> {
            DiaryItem it = inv.getArgument(0);
            if (it.getId() == null) {
                ReflectionTestUtils.setField(it, "id", itemIdSeq.incrementAndGet());
            }
            List<DiaryItem> list = persistedItemsByMeal.computeIfAbsent(it.getMeal().getId(), k -> new ArrayList<>());
            list.removeIf(existing -> existing.getId().equals(it.getId()));
            list.add(it);
            return it;
        });
        when(mealRepo.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(anyLong(), any(), any()))
                .thenAnswer(inv -> {
                    Long uid = inv.getArgument(0);
                    LocalDate from = inv.getArgument(1);
                    LocalDate to = inv.getArgument(2);
                    return persistedMeals.stream()
                            .filter(m -> m.getUser().getId().equals(uid)
                                    && !m.getLocalMealDate().isBefore(from)
                                    && !m.getLocalMealDate().isAfter(to))
                            .toList();
                });
        when(itemRepo.findByMealIdInOrderByIdAsc(any())).thenAnswer(inv -> {
            List<Long> mealIds = inv.getArgument(0);
            List<DiaryItem> out = new ArrayList<>();
            for (Long mid : mealIds) {
                out.addAll(persistedItemsByMeal.getOrDefault(mid, List.of()));
            }
            return out;
        });

        dailyNutritionService = new DailyNutritionService(
                profileRepo, goalRepo, mealRepo, itemRepo, settingsRepo, VN_PAST_MIDNIGHT_CLOCK);
        foodDiaryService = new FoodDiaryService(
                mealRepo,
                itemRepo,
                foodRepo,
                recognitionItemRepo,
                settingsRepo,
                new NutritionCalculator(),
                null,
                dailyNutritionService);
        hitlNextMealService = new HitlCatalogNextMealService(
                variantRepo,
                portionRepo,
                profileRepo,
                goalRepo,
                mealRepo,
                itemRepo,
                allergyRepo,
                prefRepo,
                settingsRepo,
                VN_PAST_MIDNIGHT_CLOCK,
                dailyNutritionService);
        hitlCookHomeService = new HitlCookHomeService(
                foodRepo, new ObjectMapper(), dailyNutritionService);
    }

    @Test
    void sameDate98909AndTarget1788ProducesExact79891AcrossAllFiveModules() {
        LocalDate effectiveDate = LocalDate.of(2026, 12, 17);
        // Log Gỏi cuốn tôm (565.50 kcal) + Bánh mì thịt (423.59 kcal) = 989.09 kcal on 2026-12-17
        addPersistedMeal(userA, effectiveDate, MealType.BREAKFAST,
                buildSnapshotItem(goiCuonFood, "Gỏi cuốn tôm", "390.00", "565.50", "38.22", "72.15", "12.48", true));
        addPersistedMeal(userA, effectiveDate, MealType.LUNCH,
                buildSnapshotItem(banhMiFood, "Bánh mì thịt", "165.00", "423.59", "18.98", "58.08", "12.62", true));

        // 1. Authoritative Daily Summary (Home Dashboard & Food Diary summary endpoint)
        DailyNutritionDto summary = dailyNutritionService.summarize(USER_A_ID, effectiveDate);
        // 2. Food Diary daily payload
        DiaryResponse.History diary = foodDiaryService.history(userA, effectiveDate, effectiveDate);
        // 3. Meal Recommendations (/next-meal)
        NextMealContract.Response nextMeal = hitlNextMealService.recommend(
                USER_A_ID, nextMealReq(NextMealContract.MealType.DINNER, effectiveDate));
        // 4. Home Cooking (/cook-home/catalog and /cook-home/dish)
        HitlCookHomeService.CatalogResponse cookCatalog = hitlCookHomeService.catalog(USER_A_ID, effectiveDate);
        CookHomeDishContract.Response cookDish = hitlCookHomeService.dish(
                USER_A_ID, new CookHomeDishContract.Request(null, 1L, 2, "DN_PILOT", List.of(), true, "DATA_ALGORITHM_V1", effectiveDate));
        // 5. Personalized Eat-Out (/eat-out)
        EatOutRecommendationContract.Response eatOut = hitlNextMealService.recommendEatOut(
                USER_A_ID, new EatOutRecommendationContract.Request(NextMealContract.MealType.DINNER, null, null, 0, 6, effectiveDate));

        BigDecimal expectedTarget = new BigDecimal("1788.00");
        BigDecimal expectedConsumed = new BigDecimal("989.09");
        BigDecimal expectedRemaining = new BigDecimal("798.91");
        BigDecimal expectedProtein = new BigDecimal("57.20");
        BigDecimal expectedCarbs = new BigDecimal("130.23");
        BigDecimal expectedFat = new BigDecimal("25.10");

        for (DailyNutritionDto dn : List.of(summary, diary.dailyNutrition(), cookCatalog.dailyNutrition(), cookDish.dailyNutrition())) {
            assertNotNull(dn);
            assertEquals("2026-12-17", dn.effectiveDate());
            assertEquals("2026-12-17", dn.todayDate());
            assertTrue(dn.isToday());
            assertEquals("COMPLETE", dn.diaryCompleteness());
            assertTrue(dn.containsUnverifiedData(), "ESTIMATED items must flag containsUnverifiedData");
            assertBD(expectedTarget, dn.targetDailyCaloriesKcal());
            assertBD(expectedConsumed, dn.consumedCaloriesKcal());
            assertBD(expectedRemaining, dn.remainingCaloriesKcal());
            assertBD(expectedProtein, dn.consumedMacrosG().protein());
            assertBD(expectedCarbs, dn.consumedMacrosG().carbs());
            assertBD(expectedFat, dn.consumedMacrosG().fat());
            assertBD(new BigDecimal("76.90"), dn.remainingMacrosG().protein());
            assertBD(new BigDecimal("70.92"), dn.remainingMacrosG().carbs());
            assertBD(new BigDecimal("24.57"), dn.remainingMacrosG().fat());
        }

        assertBD(expectedConsumed, diary.nutritionSummary().total().caloriesKcal());

        // Next Meal context
        assertEquals("2026-12-17", nextMeal.context().effectiveDate());
        assertTrue(nextMeal.context().isToday());
        assertBD(expectedTarget, nextMeal.context().targetDailyCaloriesKcal());
        assertBD(expectedConsumed, nextMeal.context().consumedTodayCaloriesKcal());
        assertBD(expectedRemaining, nextMeal.context().remainingCaloriesKcal());
        assertBD(expectedProtein, nextMeal.context().consumedMacrosG().protein());
        assertBD(expectedCarbs, nextMeal.context().consumedMacrosG().carbs());
        assertBD(expectedFat, nextMeal.context().consumedMacrosG().fat());

        // Personalized Eat-Out context
        assertEquals("2026-12-17", eatOut.context().effectiveDate());
        assertTrue(eatOut.context().isToday());
        assertBD(expectedTarget, eatOut.context().targetDailyCaloriesKcal());
        assertBD(expectedConsumed, eatOut.context().consumedTodayCaloriesKcal());
        assertBD(expectedRemaining, eatOut.context().remainingCaloriesKcal());
        assertBD(expectedProtein, eatOut.context().consumedMacrosG().protein());
        assertBD(expectedCarbs, eatOut.context().consumedMacrosG().carbs());
        assertBD(expectedFat, eatOut.context().consumedMacrosG().fat());
    }

    @Test
    void differentDatesNeverMislabelFutureOrPastDiaryAsTodayAndRespectVietnamMidnightBoundary() {
        // Clock is 2026-12-16T18:55:00Z -> Vietnam today is 2026-12-17 (UTC is still 2026-12-16!)
        LocalDate futureDiaryDate = LocalDate.of(2026, 12, 19);
        addPersistedMeal(userA, futureDiaryDate, MealType.LUNCH,
                buildSnapshotItem(goiCuonFood, "Gỏi cuốn tôm", "390.00", "565.50", "38.22", "72.15", "12.48", true),
                buildSnapshotItem(banhMiFood, "Bánh mì thịt", "165.00", "423.59", "18.98", "58.08", "12.62", true));

        // Default (null date) MUST evaluate Vietnam today (2026-12-17), NOT UTC 2026-12-16 and NOT 2026-12-19
        NextMealContract.Response todayRec = hitlNextMealService.recommend(
                USER_A_ID, nextMealReq(NextMealContract.MealType.LUNCH, null));
        assertEquals("2026-12-17", todayRec.context().effectiveDate());
        assertEquals("2026-12-17", todayRec.context().todayDate());
        assertTrue(todayRec.context().isToday());
        assertEquals("EMPTY", todayRec.context().diaryCompleteness());
        assertBD(new BigDecimal("0.00"), todayRec.context().consumedTodayCaloriesKcal());
        assertBD(new BigDecimal("1788.00"), todayRec.context().remainingCaloriesKcal());

        // Explicit selected date 2026-12-19 MUST report isToday=false, remaining=798.91, and never claim "hôm nay"
        NextMealContract.Response selectedDateRec = hitlNextMealService.recommend(
                USER_A_ID, nextMealReq(NextMealContract.MealType.LUNCH, futureDiaryDate));
        assertEquals("2026-12-19", selectedDateRec.context().effectiveDate());
        assertEquals("2026-12-17", selectedDateRec.context().todayDate());
        assertFalse(selectedDateRec.context().isToday());
        assertEquals("COMPLETE", selectedDateRec.context().diaryCompleteness());
        assertBD(new BigDecimal("989.09"), selectedDateRec.context().consumedTodayCaloriesKcal());
        assertBD(new BigDecimal("798.91"), selectedDateRec.context().remainingCaloriesKcal());
        assertTrue(selectedDateRec.context().guidanceMessageVi().contains("19/12/2026"));
        assertFalse(selectedDateRec.context().guidanceMessageVi().toLowerCase().contains("hôm nay"),
                "Non-today guidance must never refer to selected date's meals as today's intake");

        // Verify Vietnam midnight boundary conversion on meal creation:
        // 2026-12-16T23:59:00+07:00 -> localMealDate 2026-12-16 (UTC 16:59)
        // 2026-12-17T00:01:00+07:00 -> localMealDate 2026-12-17 (UTC 17:01 on Dec 16)
        CreateDiaryMealRequest beforeMidnight = new CreateDiaryMealRequest(
                MealType.SNACK,
                OffsetDateTime.parse("2026-12-16T23:59:00+07:00"),
                "Late snack",
                List.of(new CreateDiaryMealRequest.Item(18L, null, null, new BigDecimal("450.00"))));
        CreateDiaryMealRequest afterMidnight = new CreateDiaryMealRequest(
                MealType.BREAKFAST,
                OffsetDateTime.parse("2026-12-17T00:01:00+07:00"),
                "Early meal",
                List.of(new CreateDiaryMealRequest.Item(18L, null, null, new BigDecimal("450.00"))));

        when(mealRepo.findByIdAndUserId(anyLong(), eq(USER_A_ID))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return persistedMeals.stream().filter(m -> m.getId().equals(id)).findFirst();
        });
        when(itemRepo.findByMealIdOrderByIdAsc(anyLong())).thenAnswer(inv ->
                persistedItemsByMeal.getOrDefault(inv.getArgument(0), List.of()));

        DiaryResponse.Meal savedDec16 = foodDiaryService.create(userA, beforeMidnight);
        DiaryResponse.Meal savedDec17 = foodDiaryService.create(userA, afterMidnight);

        assertEquals(LocalDate.of(2026, 12, 16), savedDec16.localMealDate());
        assertEquals(LocalDate.of(2026, 12, 17), savedDec17.localMealDate());
    }

    @Test
    void pendingAndIncompleteNutritionNeverBecomeZeroWhileKnownNumericValuesAreIncluded() {
        LocalDate today = LocalDate.of(2026, 12, 17);

        // Case A: Only PENDING/custom item with null nutrition -> UNKNOWN, null consumed & null remaining (NEVER 0!)
        DiaryMeal pendingMeal = addPersistedMeal(userA, today, MealType.BREAKFAST,
                buildSnapshotItem(banhMiFood, "Bánh mì tự nhập (PENDING)", "150.00", null, null, null, null, true));

        DailyNutritionDto unknownSnap = dailyNutritionService.summarize(USER_A_ID, today);
        NextMealContract.Response unknownNext = hitlNextMealService.recommend(
                USER_A_ID, nextMealReq(NextMealContract.MealType.LUNCH, today));
        EatOutRecommendationContract.Response unknownEatOut = hitlNextMealService.recommendEatOut(
                USER_A_ID, new EatOutRecommendationContract.Request(NextMealContract.MealType.LUNCH, null, null, 0, 6, today));

        assertEquals("UNKNOWN", unknownSnap.diaryCompleteness());
        assertNull(unknownSnap.consumedCaloriesKcal(), "Unavailable calories must remain null, never 0");
        assertNull(unknownSnap.remainingCaloriesKcal(), "Remaining calories must remain null when all logged items are PENDING");
        assertNull(unknownSnap.consumedMacrosG());
        assertNull(unknownNext.context().consumedTodayCaloriesKcal());
        assertNull(unknownEatOut.context().consumedTodayCaloriesKcal());

        // Case B: Add a complete item (423.59 kcal) alongside the PENDING item -> PARTIAL (1 incomplete of 2)
        addPersistedMeal(userA, today, MealType.LUNCH,
                buildSnapshotItem(banhMiFood, "Bánh mì thịt", "165.00", "423.59", "18.98", "58.08", "12.62", true));

        DailyNutritionDto partialSnap = dailyNutritionService.summarize(USER_A_ID, today);
        assertEquals("PARTIAL", partialSnap.diaryCompleteness());
        assertEquals(2, partialSnap.recordedItemCount());
        assertEquals(1, partialSnap.unknownNutritionItemCount());
        assertBD(new BigDecimal("423.59"), partialSnap.consumedCaloriesKcal());
        assertBD(new BigDecimal("1364.41"), partialSnap.remainingCaloriesKcal());
        assertBD(new BigDecimal("18.98"), partialSnap.consumedMacrosG().protein());
        assertBD(new BigDecimal("58.08"), partialSnap.consumedMacrosG().carbs());
        assertBD(new BigDecimal("12.62"), partialSnap.consumedMacrosG().fat());

        // Case C: Single partial-field item where fatG is missing/null -> fat stays null (never 0), known kcal/P/C preserved
        persistedItemsByMeal.clear();
        persistedMeals.clear();
        addPersistedMeal(userA, today, MealType.DINNER,
                buildSnapshotItem(goiCuonFood, "Gỏi cuốn thiếu dữ liệu chất béo", "200.00", "300.00", "20.00", "40.00", null, true));
        DailyNutritionDto missingFatSnap = dailyNutritionService.summarize(USER_A_ID, today);
        assertEquals("PARTIAL", missingFatSnap.diaryCompleteness());
        assertEquals(1, missingFatSnap.unknownNutritionItemCount());
        assertBD(new BigDecimal("300.00"), missingFatSnap.consumedCaloriesKcal());
        assertNull(missingFatSnap.consumedMacrosG().fat(), "Missing fatG on all items must stay null, never 0");
        assertNull(missingFatSnap.remainingMacrosG().fat());
        assertNotNull(pendingMeal);
    }

    @Test
    void exceededCalorieTargetHandledSafelyWithoutRecommendingSkippingMealsAndPrioritizesLightCooking() {
        LocalDate today = LocalDate.of(2026, 12, 17);
        // Consume 2150.45 kcal against 1788.00 kcal target -> exceeded by 362.45 kcal
        addPersistedMeal(userA, today, MealType.LUNCH,
                buildSnapshotItem(phoBoFood, "Bữa lớn", "950.00", "2150.45", "110.00", "240.00", "72.00", false));

        DailyNutritionDto snap = dailyNutritionService.summarize(USER_A_ID, today);
        NextMealContract.Response nextRes = hitlNextMealService.recommend(
                USER_A_ID, nextMealReq(NextMealContract.MealType.DINNER, today));
        EatOutRecommendationContract.Response eoRes = hitlNextMealService.recommendEatOut(
                USER_A_ID, new EatOutRecommendationContract.Request(NextMealContract.MealType.DINNER, null, null, 0, 6, today));
        HitlCookHomeService.CatalogResponse cookRes = hitlCookHomeService.catalog(USER_A_ID, today);

        assertEquals("TARGET_EXCEEDED", snap.calorieBudgetState());
        assertBD(new BigDecimal("0.00"), snap.remainingCaloriesKcal());
        assertBD(new BigDecimal("-362.45"), snap.netRemainingCaloriesKcal());
        assertBD(new BigDecimal("362.45"), snap.exceededCaloriesKcal());
        assertTrue(snap.guidanceMessageVi().toLowerCase().contains("không nên bỏ bữa"),
                "Exceeded target guidance must explicitly discourage skipping meals");
        assertFalse(nextRes.dishes().isEmpty(), "Next Meal must still provide safe light meal options");
        assertFalse(eoRes.recommendations().isEmpty(), "Eat Out must still provide safe small-portion options");

        // Cook-home catalog prioritizes light boiled/soup dish first when TARGET_EXCEEDED
        String topCookTitle = cookRes.recipes().get(0).title().toLowerCase();
        assertTrue(topCookTitle.contains("luộc") || topCookTitle.contains("canh")
                        || topCookTitle.contains("hấp") || topCookTitle.contains("cháo"),
                "Expected light soup/boiled recipe first when TARGET_EXCEEDED, got: " + cookRes.recipes().get(0).title());
    }

    @Test
    void mutationsAndAccountIsolationKeepUsersStrictlySeparated() {
        LocalDate today = LocalDate.of(2026, 12, 17);
        DiaryMeal mealA = addPersistedMeal(userA, today, MealType.LUNCH,
                buildSnapshotItem(goiCuonFood, "Gỏi cuốn tôm", "390.00", "565.50", "38.22", "72.15", "12.48", true));

        assertBD(new BigDecimal("565.50"), dailyNutritionService.summarize(USER_A_ID, today).consumedCaloriesKcal());
        assertBD(new BigDecimal("1222.50"), dailyNutritionService.summarize(USER_A_ID, today).remainingCaloriesKcal());

        DailyNutritionDto userBSnap = dailyNutritionService.summarize(USER_B_ID, today);
        assertEquals("EMPTY", userBSnap.diaryCompleteness());
        assertBD(new BigDecimal("0.00"), userBSnap.consumedCaloriesKcal());
        assertBD(new BigDecimal("2200.00"), userBSnap.remainingCaloriesKcal());

        // Edit User A's item portion (double calories to 1131.00) -> immediately reflected
        DiaryItem itemA = persistedItemsByMeal.get(mealA.getId()).get(0);
        itemA.setCaloriesKcal(new BigDecimal("1131.00"));
        assertBD(new BigDecimal("1131.00"),
                hitlNextMealService.recommendEatOut(USER_A_ID, new EatOutRecommendationContract.Request(
                        NextMealContract.MealType.DINNER, null, null, 0, 6, today)).context().consumedTodayCaloriesKcal());
        assertBD(new BigDecimal("657.00"),
                hitlCookHomeService.catalog(USER_A_ID, today).dailyNutrition().remainingCaloriesKcal());

        // Delete User A's meal -> back to EMPTY (0.00 consumed, 1788.00 remaining)
        persistedItemsByMeal.remove(mealA.getId());
        persistedMeals.remove(mealA);
        DailyNutritionDto afterDelete = dailyNutritionService.summarize(USER_A_ID, today);
        assertEquals("EMPTY", afterDelete.diaryCompleteness());
        assertBD(new BigDecimal("0.00"), afterDelete.consumedCaloriesKcal());
        assertBD(new BigDecimal("1788.00"), afterDelete.remainingCaloriesKcal());
    }

    @Test
    void chatbotSynchronizesWithDailyNutritionExactDecimalsPartialMacrosContextDateAndMinorGuard() {
        FoodChatService chatService = new FoodChatService(
                "", "gemini-3.5-flash-lite", 5000, 30,
                mealRepo, itemRepo, goalRepo, profileRepo, settingsRepo,
                variantRepo, portionRepo, dailyNutritionService, VN_PAST_MIDNIGHT_CLOCK);

        LocalDate todayVn = LocalDate.of(2026, 12, 17);
        LocalDate dec19 = LocalDate.of(2026, 12, 19);

        // Configure User A with exact 1787.50 kcal Mifflin-St Jeor target (BMR 1906.25, TDEE 2287.50)
        configureAdultUser(USER_A_ID, "1787.50", "134.06", "201.09", "49.65", LocalDate.of(2026, 12, 17));
        UserGoal goalA = goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(USER_A_ID).orElseThrow();
        goalA.setEstimatedBmrKcal(new BigDecimal("1906.25"));
        goalA.setEstimatedTdeeKcal(new BigDecimal("2287.50"));

        addPersistedMeal(userA, dec19, MealType.LUNCH,
                buildSnapshotItem(goiCuonFood, "Gỏi cuốn tôm", "500.00", "565.50", "39.00", "77.00", "9.50", true));
        addPersistedMeal(userA, dec19, MealType.DINNER,
                buildSnapshotItem(banhMiFood, "Bánh mì thịt", "180.00", "423.59", "21.69", "59.50", "12.79", true));

        // 1. Exact 1787.50 - 989.09 = 798.41 kcal when viewing 2026-12-19 screen contextDate
        DailyNutritionDto sync17875 = dailyNutritionService.summarize(USER_A_ID, dec19);
        assertBD(new BigDecimal("1787.50"), sync17875.targetDailyCaloriesKcal());
        assertBD(new BigDecimal("989.09"), sync17875.consumedCaloriesKcal());
        assertBD(new BigDecimal("798.41"), sync17875.remainingCaloriesKcal());

        FoodChatResponse rCtx = chatService.chatForUser(
                USER_A_ID, "usera@foodai.test",
                new FoodChatRequest("Mục tiêu calo còn lại của tôi là bao nhiêu?", List.of(), "2026-12-19"));
        assertEquals("FOODAI_LOCAL_DATA", rCtx.source());
        assertNull(rCtx.estimatedCalories(), "Daily summary must not return per-serving estimatedCalories integer");
        assertTrue(rCtx.reply().contains("1787.5"), rCtx.reply());
        assertTrue(rCtx.reply().contains("989.09"), rCtx.reply());
        assertTrue(rCtx.reply().contains("798.41 kcal"), rCtx.reply());
        assertFalse(rCtx.reply().contains("Hôm nay"), "Non-today contextDate must never be mislabeled as today: " + rCtx.reply());

        // 2. Explicit "hôm nay" query while viewing 2026-12-19 must still answer for today (2026-12-17 = 0 kcal), never 2026-12-19!
        FoodChatResponse rExplicitToday = chatService.chatForUser(
                USER_A_ID, "usera@foodai.test",
                new FoodChatRequest("Hôm nay tôi đã ăn bao nhiêu calo?", List.of(), "2026-12-19"));
        assertTrue(rExplicitToday.reply().contains("Hôm nay (2026-12-17)"), rExplicitToday.reply());
        assertTrue(rExplicitToday.reply().contains("chưa ghi nhận món ăn nào"), rExplicitToday.reply());
        assertTrue(rExplicitToday.reply().contains("còn lại 1787.5 kcal"), rExplicitToday.reply());
        assertFalse(rExplicitToday.reply().contains("989.09"), rExplicitToday.reply());

        // 3. BMR & TDEE query returns exact 2-decimal Mifflin-St Jeor figures
        FoodChatResponse rBmr = chatService.chatForUser(
                USER_A_ID, "usera@foodai.test",
                new FoodChatRequest("BMR và TDEE của tôi là bao nhiêu?", List.of()));
        assertTrue(rBmr.reply().contains("BMR 1906.25 kcal/ngày"), rBmr.reply());
        assertTrue(rBmr.reply().contains("TDEE 2287.5 kcal/ngày"), rBmr.reply());

        // 4. Exact 1788.00 - 989.09 = 798.91 kcal on explicit date query
        configureAdultUser(USER_A_ID, "1788.00", "134.10", "201.15", "49.67", LocalDate.of(2026, 12, 1));
        FoodChatResponse r1788 = chatService.chatForUser(
                USER_A_ID, "usera@foodai.test",
                new FoodChatRequest("Ngày 19/12/2026 tôi đã ăn gì và còn lại bao nhiêu calo?", List.of()));
        assertTrue(r1788.reply().contains("989.09 kcal"), r1788.reply());
        assertTrue(r1788.reply().contains("Đạm 60.69 g"), r1788.reply());
        assertTrue(r1788.reply().contains("Chất béo 22.29 g"), r1788.reply());
        assertTrue(r1788.reply().contains("1788 kcal/ngày"), r1788.reply());
        assertTrue(r1788.reply().contains("còn lại 798.91 kcal"), r1788.reply());

        // 5. PARTIAL item with null fatG must never output "Chất béo 0.0 g" or "Chất béo 0 g"
        addPersistedMeal(userA, todayVn, MealType.BREAKFAST,
                buildSnapshotItem(phoBoFood, "Phở bò thiếu dữ liệu béo", "350.00", "310.25", "19.45", "42.10", null, true));
        FoodChatResponse rPartial = chatService.chatForUser(
                USER_A_ID, "usera@foodai.test",
                new FoodChatRequest("Hôm nay tôi đã ăn gì?", List.of()));
        assertTrue(rPartial.reply().contains("310.25 kcal"), rPartial.reply());
        assertTrue(rPartial.reply().contains("Đạm 19.45 g"), rPartial.reply());
        assertTrue(rPartial.reply().contains("Chất béo chưa rõ"), rPartial.reply());
        assertFalse(rPartial.reply().contains("Chất béo 0"), "Null fat macro must never be converted to 0: " + rPartial.reply());

        // 6. Minor profile (< 18) suppresses adult weight-loss calorie goal in Chatbot
        UserProfile minorProfile = new UserProfile();
        minorProfile.setAgeYears(15);
        minorProfile.setAgeGroup(UserProfile.AgeGroup.TEEN);
        when(profileRepo.findById(USER_B_ID)).thenReturn(Optional.of(minorProfile));
        FoodChatResponse rMinor = chatService.chatForUser(
                USER_B_ID, "userb@foodai.test",
                new FoodChatRequest("Mục tiêu calo của tôi là bao nhiêu?", List.of()));
        assertTrue(rMinor.reply().contains("dưới 18 tuổi"), rMinor.reply());
        assertFalse(rMinor.reply().contains("2200"), rMinor.reply());
    }

    private static NextMealContract.Request nextMealReq(NextMealContract.MealType mealType, LocalDate date) {
        return new NextMealContract.Request(
                mealType, null, 1, null, null, List.of(), List.of(), List.of(),
                6, "DATA_ALGORITHM_V1", null, true, date);
    }

    private void configureAdultUser(
            Long userId, String targetKcal, String proteinG, String carbsG, String fatG, LocalDate effectiveFrom) {
        UserProfile profile = new UserProfile();
        profile.setAgeYears(21);
        profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
        profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
        profile.setHeightCm(new BigDecimal("176.0"));
        profile.setCurrentWeightKg(new BigDecimal("66.4"));
        profile.setActivityLevel(UserProfile.ActivityLevel.LIGHT);
        when(profileRepo.findById(userId)).thenReturn(Optional.of(profile));
        when(settingsRepo.findById(userId)).thenReturn(Optional.empty());
        when(allergyRepo.findByUserIdOrderByIdAsc(userId)).thenReturn(List.of());
        when(prefRepo.findByUserIdOrderByIdAsc(userId)).thenReturn(List.of());

        UserGoal goal = new UserGoal();
        goal.setGoalType(UserGoal.GoalType.LOSE);
        goal.setDailyCaloriesKcal(new BigDecimal(targetKcal));
        goal.setProteinTargetG(new BigDecimal(proteinG));
        goal.setCarbsTargetG(new BigDecimal(carbsG));
        goal.setFatTargetG(new BigDecimal(fatG));
        goal.setEffectiveFrom(effectiveFrom);
        goal.setEffectiveTo(null);
        when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(userId))
                .thenReturn(Optional.of(goal));
    }

    private DiaryMeal addPersistedMeal(
            User owner, LocalDate localDate, MealType type, DiaryItem... items) {
        DiaryMeal meal = new DiaryMeal();
        meal.setUser(owner);
        meal.setMealType(type);
        meal.setLocalMealDate(localDate);
        meal.setEatenAtUtc(LocalDateTime.of(localDate, LocalTime.of(5, 0)));
        meal.setSourceType(DiaryMeal.SourceType.MANUAL);
        mealRepo.save(meal);
        for (DiaryItem item : items) {
            item.setMeal(meal);
            itemRepo.save(item);
        }
        return meal;
    }

    private DiaryItem buildSnapshotItem(
            Food food,
            String snapshotName,
            String grams,
            String kcal,
            String protein,
            String carbs,
            String fat,
            boolean unverified) {
        DiaryItem item = new DiaryItem();
        item.setFood(food);
        item.setFoodNameSnapshot(snapshotName);
        item.setConsumedGrams(grams != null ? new BigDecimal(grams) : null);
        item.setPortionMultiplier(BigDecimal.ONE);
        item.setCaloriesKcal(kcal != null ? new BigDecimal(kcal) : null);
        item.setProteinG(protein != null ? new BigDecimal(protein) : null);
        item.setCarbsG(carbs != null ? new BigDecimal(carbs) : null);
        item.setFatG(fat != null ? new BigDecimal(fat) : null);
        Map<String, Object> snap = new HashMap<>();
        snap.put("version", 1);
        snap.put("quality", unverified ? "ESTIMATED" : "VERIFIED");
        item.setNutritionSnapshot(snap);
        return item;
    }

    private Food buildFood(Long id, String nameVi) {
        Food f = new Food();
        ReflectionTestUtils.setField(f, "id", id);
        f.setNameVi(nameVi);
        f.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        f.setNutritionStatus(Food.NutritionStatus.AVAILABLE);
        f.setDataQuality(Food.DataQuality.VERIFIED);
        return f;
    }

    private FoodVariant buildVariant(
            Long id,
            Food food,
            String key,
            String nameVi,
            String kcal,
            String p,
            String c,
            String fat,
            Food.DataQuality quality) {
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
        v.setFatPer100gG(new BigDecimal(fat));
        v.setDataQuality(quality);
        v.setEstimationMethod(FoodVariant.EstimationMethod.DIRECT_REFERENCE);
        v.setNutritionSource("NIN / USDA Reference");
        return v;
    }

    private List<FoodPortion> threePortions(
            long baseId, Food food, String smallG, String medG, String largeG, String unitVi) {
        return List.of(
                portion(baseId + 1, food, FoodPortion.PortionKey.SMALL, "Nhỏ (~" + smallG + " g)", unitVi, smallG),
                portion(baseId + 2, food, FoodPortion.PortionKey.MEDIUM, "Vừa (~" + medG + " g)", unitVi, medG),
                portion(baseId + 3, food, FoodPortion.PortionKey.LARGE, "Lớn (~" + largeG + " g)", unitVi, largeG));
    }

    private FoodPortion portion(
            long id, Food food, FoodPortion.PortionKey key, String label, String unit, String grams) {
        FoodPortion p = new FoodPortion();
        p.setId(id);
        p.setFood(food);
        p.setPortionKey(key);
        p.setLabelVi(label);
        p.setServingUnit(unit);
        p.setGrams(new BigDecimal(grams));
        p.setWeightBasis(FoodPortion.WeightBasis.ESTIMATED_SERVING);
        p.setActive(true);
        return p;
    }

    private static void assertBD(BigDecimal expected, BigDecimal actual) {
        assertNotNull(actual, "Expected " + expected + " but got null");
        assertEquals(0, expected.compareTo(actual), "Expected " + expected + " but got " + actual);
    }
}
