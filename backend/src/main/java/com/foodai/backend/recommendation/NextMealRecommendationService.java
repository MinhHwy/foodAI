package com.foodai.backend.recommendation;

import com.foodai.backend.common.time.UtcTimes;
import com.foodai.backend.datafoundation.DataModel.Nutrition;
import com.foodai.backend.datafoundation.EatOutPriceCatalog;
import com.foodai.backend.datafoundation.RecipeCalculator;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.nutrition.service.DailyNutritionService;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import java.util.Locale;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

public class NextMealRecommendationService {
    private static final ZoneId DEFAULT_ZONE = UtcTimes.DEFAULT_ZONE;
    private static final BigDecimal MAIN_MEAL_MIN_KCAL = new BigDecimal("300");
    private static final BigDecimal SNACK_MIN_KCAL = new BigDecimal("150");
    private static final double DIVERSITY_PENALTY = -8.0;
    private static final double MACRO_SCORE_MAX = 15.0;

    private final RecommendationCatalog catalog;
    private final UserProfileRepository profiles;
    private final UserGoalRepository goals;
    private final DiaryMealRepository diaryMeals;
    private final DiaryItemRepository diaryItems;
    private final UserAllergyRepository allergies;
    private final UserDietaryPreferenceRepository preferences;
    private final UserSettingsRepository settingsRepo;
    private final FoodRepository foodRepo;
    private final Clock clock;
    private final DataAlgorithmPriceSource priceSource;
    private final GeminiContextValidator geminiValidator;

    public NextMealRecommendationService(
            RecommendationCatalog catalog,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            Clock clock) {
        this(catalog, profiles, goals, diaryMeals, diaryItems, null, null, clock);
    }

    public NextMealRecommendationService(
            RecommendationCatalog catalog,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences,
            Clock clock) {
        this(catalog, profiles, goals, diaryMeals, diaryItems, allergies, preferences, clock, null);
    }

    public NextMealRecommendationService(RecommendationCatalog catalog, UserProfileRepository profiles, UserGoalRepository goals,
            DiaryMealRepository diaryMeals, DiaryItemRepository diaryItems, UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences, Clock clock, DataAlgorithmPriceSource priceSource) {
        this(catalog, profiles, goals, diaryMeals, diaryItems, allergies, preferences, null, clock, priceSource);
    }

    public NextMealRecommendationService(RecommendationCatalog catalog, UserProfileRepository profiles, UserGoalRepository goals,
            DiaryMealRepository diaryMeals, DiaryItemRepository diaryItems, UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences, UserSettingsRepository settingsRepo,
            Clock clock, DataAlgorithmPriceSource priceSource) {
        this(catalog, profiles, goals, diaryMeals, diaryItems, allergies, preferences, settingsRepo, null, clock, priceSource);
    }

    public NextMealRecommendationService(RecommendationCatalog catalog, UserProfileRepository profiles, UserGoalRepository goals,
            DiaryMealRepository diaryMeals, DiaryItemRepository diaryItems, UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences, UserSettingsRepository settingsRepo, FoodRepository foodRepo,
            Clock clock, DataAlgorithmPriceSource priceSource) {
        this(catalog, profiles, goals, diaryMeals, diaryItems, allergies, preferences, settingsRepo, foodRepo, clock, priceSource, null);
    }

    public NextMealRecommendationService(RecommendationCatalog catalog, UserProfileRepository profiles, UserGoalRepository goals,
            DiaryMealRepository diaryMeals, DiaryItemRepository diaryItems, UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences, UserSettingsRepository settingsRepo, FoodRepository foodRepo,
            Clock clock, DataAlgorithmPriceSource priceSource, GeminiContextValidator geminiValidator) {
        this.catalog = catalog;
        this.profiles = profiles;
        this.goals = goals;
        this.diaryMeals = diaryMeals;
        this.diaryItems = diaryItems;
        this.allergies = allergies;
        this.preferences = preferences;
        this.settingsRepo = settingsRepo;
        this.foodRepo = foodRepo;
        this.clock = clock;
        this.priceSource = priceSource;
        this.geminiValidator = geminiValidator;
    }

    @Transactional(readOnly = true)
    public NextMealContract.Response recommend(Long userId, NextMealContract.Request request) {
        NextMealContract.Request req = request == null
                ? new NextMealContract.Request(null, null, null, null, null, null, null, null, null)
                : request;

        ZoneId userZone = resolveUserTimezone(userId);
        var now = req.targetAt() != null ? req.targetAt().atZoneSameInstant(userZone) : clock.instant().atZone(userZone);
        LocalDate requestedDate = req.date() != null ? req.date() : (req.targetAt() != null ? now.toLocalDate() : null);
        NextMealContract.MealType mealType = req.mealType() != null ? req.mealType() : inferMealType(now.toLocalTime());

        Optional<UserProfile> profileOpt = profiles != null && userId != null ? profiles.findById(userId) : Optional.empty();
        UserProfile profile = profileOpt.orElse(null);
        boolean isMinor = RecommendationSafety.isMinor(profile);
        boolean ageUnspecified = RecommendationSafety.isAgeUnspecified(profile);

        DailyNutritionService dailyService = new DailyNutritionService(profiles, goals, diaryMeals, diaryItems, settingsRepo, clock);
        DailyNutritionDto daily = dailyService.summarize(userId, requestedDate, mealLabel(mealType));
        LocalDate effectiveDate = LocalDate.parse(daily.effectiveDate());

        boolean profileConfigured = daily.profileConfigured();
        boolean goalConfigured = daily.goalConfigured();
        boolean isAdultWithGoal = !isMinor && !ageUnspecified && goalConfigured;
        boolean activityAssumed = !isMinor && !ageUnspecified && profileConfigured
                && profile != null && profile.getActivityLevel() == null;

        String diaryCompleteness = (userId == null || diaryMeals == null || diaryItems == null) ? null : daily.diaryCompleteness();
        BigDecimal consumedKcal = minScale1Max2(daily.consumedCaloriesKcal());
        BigDecimal targetDailyKcal = isAdultWithGoal ? daily.targetDailyCaloriesKcal() : null;
        BigDecimal remainingKcal = (targetDailyKcal == null || daily.remainingCaloriesKcal() == null)
                ? null
                : minScale1Max2(daily.remainingCaloriesKcal());
        BigDecimal targetMealKcal = isMinor || ageUnspecified ? null
                : computeTargetMealKcal(mealType, targetDailyKcal, daily.netRemainingCaloriesKcal(), false, false);

        NextMealContract.MacroSummary remainingMacros = isAdultWithGoal && daily.remainingMacrosG() != null
                ? new NextMealContract.MacroSummary(
                        minScale1Max2(daily.remainingMacrosG().protein()),
                        minScale1Max2(daily.remainingMacrosG().carbs()),
                        minScale1Max2(daily.remainingMacrosG().fat()))
                : new NextMealContract.MacroSummary(null, null, null);
        NextMealContract.MacroSummary targetMacros = isAdultWithGoal && daily.targetMacrosG() != null
                ? new NextMealContract.MacroSummary(
                        daily.targetMacrosG().protein(),
                        daily.targetMacrosG().carbs(),
                        daily.targetMacrosG().fat())
                : null;
        NextMealContract.MacroSummary consumedMacros = daily.consumedMacrosG() != null
                ? new NextMealContract.MacroSummary(
                        daily.consumedMacrosG().protein(),
                        daily.consumedMacrosG().carbs(),
                        daily.consumedMacrosG().fat())
                : null;

        var context = new NextMealContract.Context(
                profileConfigured,
                goalConfigured,
                targetDailyKcal,
                consumedKcal,
                remainingKcal,
                targetMealKcal,
                remainingMacros,
                diaryCompleteness,
                daily.effectiveDate(),
                daily.todayDate(),
                daily.isToday(),
                daily.timezone(),
                daily.goalType(),
                daily.calorieBudgetState(),
                daily.consumedCaloriesKcal(),
                daily.exceededCaloriesKcal(),
                targetMacros,
                consumedMacros,
                daily.recordedItemCount(),
                daily.unknownNutritionItemCount(),
                daily.containsUnverifiedData(),
                daily.guidanceMessageVi()
        );

        // Load eat out price catalog
        EatOutPriceCatalog eatOutCatalog = null;
        try { eatOutCatalog = EatOutPriceCatalog.loadDefault(); } catch (Exception ignored) {}

        String effectiveRegion = DataAlgorithmPriceSource.resolveRegion(
                req.region(),
                priceSource != null ? priceSource.resolveEffectiveRegion(null) : null);
        boolean referenceFallback = false;
        if (effectiveRegion == null) {
            Set<String> referenceRegions = priceSource == null ? Set.of() : priceSource.eligibleReferenceRegions(clock.instant());
            if (referenceRegions.size() == 1) {
                effectiveRegion = referenceRegions.iterator().next();
            } else if (referenceRegions.isEmpty() && eatOutCatalog != null
                    && !clock.instant().isBefore(eatOutCatalog.updatedAt()) && clock.instant().isBefore(eatOutCatalog.validUntil())) {
                effectiveRegion = eatOutCatalog.region();
            }
            referenceFallback = effectiveRegion != null;
        }
        RecommendationContract.Catalog snapshot = catalog.load(effectiveRegion, RecommendationContract.PricingMode.PRICE_AWARE_V1, clock.instant());
        var priceSnapshot = priceSource == null ? DataAlgorithmPriceSource.Snapshot.unavailable()
                : priceSource.load(snapshot.candidates(), effectiveRegion, clock.instant(), req.maxBudgetVnd() != null);
        Set<Long> excludedFoods = new HashSet<>(req.excludedFoodIds());
        Set<String> excludedIngs = new HashSet<>(req.excludedIngredientKeys());
        Set<String> pantryKeys = new HashSet<>(req.pantryIngredientKeys());

        List<UserAllergy> userAllergies = allergies != null && userId != null
                ? allergies.findByUserIdOrderByIdAsc(userId) : List.of();
        List<UserDietaryPreference> userPrefs = preferences != null && userId != null
                ? preferences.findByUserIdOrderByIdAsc(userId) : List.of();
        UserProfile.AllergyDeclarationStatus allergyStatus = profileOpt
                .map(UserProfile::getAllergyDeclarationStatus)
                .orElse(UserProfile.AllergyDeclarationStatus.UNDECLARED);
        boolean userHasAllergies = allergyStatus == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES
                || !userAllergies.isEmpty();
        boolean isVegetarian = userPrefs.stream().anyMatch(p -> "vegetarian".equals(p.getPreferenceKey()));


        // Load effective date's diary food IDs for diversity penalty
        Set<Long> todayFoodIds = loadTodayFoodIds(userId, effectiveDate);

        Map<Long, String> foodNameById = new HashMap<>();
        if (foodRepo != null) {
            for (Food f : foodRepo.findAll()) {
                if (f.getId() != null && f.getNameVi() != null) foodNameById.put(f.getId(), f.getNameVi());
            }
        }

        List<NextMealContract.Dish> scored = new ArrayList<>();
        List<NextMealContract.Dish> discovery = new ArrayList<>();
        Set<Long> cookHomeFoodIds = new HashSet<>();
        for (var candidate : snapshot.candidates()) {
            if (!candidate.published()) continue;
            var recipe = candidate.recipe();
            if (recipe.foodId() != null && excludedFoods.contains(recipe.foodId())) continue;
            if (recipe.foodId() != null) cookHomeFoodIds.add(recipe.foodId());
            if (recipe.ingredients().stream().anyMatch(l -> excludedIngs.contains(l.ingredientKey()))) continue;

            // Structured allergy check (hard exclude)
            if (userHasAllergies && RecommendationSafety.shouldExcludeForAllergy(
                    recipe, candidate.ingredients(), userAllergies, true)) continue;
            // Vegetarian hard constraint
            if (isVegetarian && RecommendationSafety.isVegetarianUnsafe(recipe, candidate.ingredients())) continue;

            RecipeCalculator.Result calc = computeRecipeMetrics(candidate, effectiveRegion);
            BigDecimal estimatedCostLower = calc == null ? null : metricPerServing(calc, "costVnd");
            if (estimatedCostLower != null) {
                estimatedCostLower = estimatedCostLower.multiply(BigDecimal.valueOf(req.effectivePeople())).setScale(0, RoundingMode.HALF_UP);
            }
            var costData = DataAlgorithmMetadata.costs(candidate, req.effectivePeople(), effectiveRegion, clock.instant(),
                    priceSnapshot.quotes(), java.util.Map.of(), priceSnapshot.catalogVersion());
            var budget = DataAlgorithmAssessment.assess(costData.consumption(), costData.purchase(), req.effectiveBudgetBasis(),
                    req.maxBudgetVnd(), req.effectivePeople(), BigDecimal.ZERO);


            // Eat Out price range
            NextMealContract.EatOutPriceRange eatOutPrice = null;
            DataAlgorithmAssessment.BudgetAssessment eatOutBudget = assessEatOutBudget(null, req.maxBudgetVnd(), req.effectivePeople());
            if (eatOutCatalog != null) {
                String lookupKey = recipe.key() != null ? recipe.key() : recipe.title();
                var eatOutQuote = eatOutCatalog.find(lookupKey, effectiveRegion, clock.instant());
                if (eatOutQuote.isEmpty() && recipe.foodId() != null) {
                    String foodName = foodNameById.get(recipe.foodId());
                    if (foodName != null) eatOutQuote = eatOutCatalog.find(foodName, effectiveRegion, clock.instant());
                }
                if (eatOutQuote.isPresent()) {
                    var q = eatOutQuote.get();
                    eatOutPrice = new NextMealContract.EatOutPriceRange(
                            q.prices().min(), q.prices().max(), "VND", EatOutPriceCatalog.SOURCE);
                    eatOutBudget = assessEatOutBudget(q.prices(), req.maxBudgetVnd(), req.effectivePeople());
                }
            }

            BigDecimal kcal = calc == null ? null : metricPerServing(calc, "kcal");
            BigDecimal prot = calc == null ? null : metricPerServing(calc, "proteinG");
            BigDecimal carb = calc == null ? null : metricPerServing(calc, "carbsG");
            BigDecimal fat = calc == null ? null : metricPerServing(calc, "fatG");
            boolean hasNutrition = kcal != null && prot != null && carb != null && fat != null;
            String nutritionStatus = hasNutrition ? "AVAILABLE" : "PENDING";

            var nutritionPerServing = hasNutrition
                    ? new NextMealContract.NutritionPerServing(round1(kcal), round1(prot), round1(carb), round1(fat))
                    : new NextMealContract.NutritionPerServing(null, null, null, null);

            long pantryHits = recipe.ingredients().stream()
                    .map(l -> l.ingredientKey())
                    .filter(pantryKeys::contains)
                    .distinct()
                    .count();

            List<String> reasons = new ArrayList<>();
            boolean nutritionQualified = hasNutrition && profileConfigured && isAdultWithGoal;
        var placement = DataAlgorithmAssessment.placement(false, hasNutrition, budget, Boolean.TRUE.equals(req.includeDiscovery()));
        boolean eatOutIdentityKnown = recipe.foodId() != null && foodNameById.get(recipe.foodId()) != null;
        if (eatOutBudget != null) {
            var eatStatus = eatOutBudget.status();
            boolean affordableRescue = eatStatus == DataAlgorithmAssessment.BudgetStatus.QUALIFIED
                    || eatStatus == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET
                    || eatStatus == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_MAY_EXCEED
                    || eatStatus == DataAlgorithmAssessment.BudgetStatus.NOT_REQUESTED;
            boolean honestUnknownRescue = eatStatus == DataAlgorithmAssessment.BudgetStatus.UNKNOWN && eatOutIdentityKnown;
            if (affordableRescue || honestUnknownRescue) {
                var eatPlacement = DataAlgorithmAssessment.placement(false, hasNutrition, eatOutBudget, Boolean.TRUE.equals(req.includeDiscovery()));
                if (eatPlacement.ordinal() < placement.ordinal()) placement = eatPlacement;
            }
        }
            if (req.optIn() && placement == DataAlgorithmAssessment.Placement.EXCLUDED) continue;
            if (!req.optIn() && req.maxBudgetVnd()!=null && !budget.qualified() && !budget.estimatedAcceptable()
                    && (eatOutBudget==null || !eatOutBudget.estimatedAcceptable())) continue;

            double score = scoreCandidate(mealType, targetMealKcal, nutritionPerServing, remainingMacros,
                    pantryHits, (budget.qualified() || budget.estimatedAcceptable()) ? costData.consumption().lower() : null,
                    (budget.qualified() || budget.estimatedAcceptable()) ? req.maxBudgetVnd() : null, reasons, isAdultWithGoal);

            // Diversity penalty
            boolean eatenToday = recipe.foodId() != null && todayFoodIds.contains(recipe.foodId());
            if (eatenToday) {
                score += DIVERSITY_PENALTY;
                reasons.add("Món đã ghi trong nhật ký hôm nay");
            }

            if (req.optIn() && !nutritionQualified && hasNutrition) {
                reasons.add(isMinor || ageUnspecified
                        ? "Gợi ý bữa ăn thông thường an toàn theo ngân sách; không áp dụng mục tiêu cân nặng."
                        : "Gợi ý theo ngân sách và loại bữa; hãy hoàn thiện hồ sơ để cá nhân hóa dinh dưỡng.");
            } else if (req.optIn() && !hasNutrition) {
                score = Math.min(7, pantryHits * 3.5);
                reasons.add("Khám phá công thức; chưa đủ căn cứ xác nhận dinh dưỡng.");
            }
            var safePrefs = isMinor || ageUnspecified
                    ? userPrefs.stream().filter(p -> !java.util.Set.of("high_protein", "low_carb").contains(p.getPreferenceKey())).toList()
                    : userPrefs;
            score += applyPreferenceBoost(recipe, nutritionPerServing, safePrefs, budget, reasons);
            score += mealContextBoost(recipe.title(), recipe.key(), mealType, reasons);

            var cookCost = estimatedCostLower == null ? null
                    : new NextMealContract.CookCostRange(estimatedCostLower, estimatedCostLower, "COMPLETE");


            String dishAllergyStatus = RecommendationSafety.allergyCheckStatus(recipe, candidate.ingredients(), allergyStatus);
            String imageId = candidate.imageUrl();

            if (req.optIn()) {
                cookCost = costData.consumption().status() == DataAlgorithmAssessment.Coverage.COMPLETE
                        ? new NextMealContract.CookCostRange(costData.consumption().lower(), costData.consumption().upper(), "COMPLETE") : null;
                var row = new NextMealContract.Dish(recipe.foodId(), candidate.id(), recipe.title(), imageId, nutritionStatus, nutritionPerServing,
                        nutritionQualified ? Math.round(score * 10.0) / 10.0 : null, List.copyOf(reasons), true, true, cookCost, eatOutPrice, dishAllergyStatus,
                        DataAlgorithmMetadata.nutrition(candidate, calc, req.effectivePeople()), costData, budget,
                        new DataAlgorithmMetadata.Eligibility(placement.name(), nutritionQualified, budget.qualified(), dishAllergyStatus,
                                budget.reasonCodes()), Math.round(score * 10.0) / 10.0, eatOutBudget);
                (placement == DataAlgorithmAssessment.Placement.DISCOVERY ? discovery : scored).add(row);
                continue;
            }

            scored.add(new NextMealContract.Dish(
                    recipe.foodId(),
                    candidate.id(),
                    recipe.title(),
                    imageId,
                    nutritionStatus,
                    nutritionPerServing,
                    Math.round(score * 10.0) / 10.0,
                    List.copyOf(reasons),
                    true,
                    true,
                    cookCost,
                    eatOutPrice,
                    dishAllergyStatus,
                    null, null, null, null, null, eatOutBudget
            ));
        }

        Comparator<NextMealContract.Dish> order = Comparator
                .<NextMealContract.Dish>comparingInt(row -> {
                    if (row.budgetAssessment() == null) return 3;
                    return switch (row.budgetAssessment().status()) {
                        case QUALIFIED, NOT_REQUESTED -> 0;
                        case ESTIMATED_WITHIN_BUDGET -> 1;
                        case ESTIMATED_MAY_EXCEED -> 2;
                        default -> 3;
                    };
                })
                .thenComparing(Comparator.comparingDouble((NextMealContract.Dish row) -> row.rankingScore() != null ? row.rankingScore().doubleValue() : (row.balanceScore() != null ? row.balanceScore().doubleValue() : 0.0)).reversed())
                .thenComparing(NextMealContract.Dish::nameVi)
                .thenComparing(NextMealContract.Dish::recipeId, Comparator.nullsLast(Comparator.naturalOrder()));
        scored.sort(order);
        scored = applyGeminiContextGrouping(scored, mealType);
        discovery.sort(order);

        List<NextMealContract.Dish> eatOutScored = new ArrayList<>(loadEatOutCandidates(
                eatOutCatalog, req, effectiveRegion, excludedFoods, userHasAllergies, isVegetarian,
                allergyStatus, mealType, targetMealKcal, remainingMacros, todayFoodIds,
                profileConfigured, isMinor, ageUnspecified, isAdultWithGoal, userPrefs, discovery,
                cookHomeFoodIds));
        Comparator<NextMealContract.Dish> eatOutOrder = Comparator
                .<NextMealContract.Dish>comparingInt(row -> {
                    if (row.eatOutBudgetAssessment() == null) return 3;
                    return switch (row.eatOutBudgetAssessment().status()) {
                        case ESTIMATED_WITHIN_BUDGET, NOT_REQUESTED -> 0;
                        case ESTIMATED_MAY_EXCEED -> 1;
                        case OVER_BUDGET -> 2;
                        default -> 3;
                    };
                })
                .thenComparing(Comparator.comparingDouble((NextMealContract.Dish row) -> row.rankingScore() != null ? row.rankingScore().doubleValue() : (row.balanceScore() != null ? row.balanceScore().doubleValue() : 0.0)).reversed())
                .thenComparing(NextMealContract.Dish::nameVi)
                .thenComparing(NextMealContract.Dish::foodId, Comparator.nullsLast(Comparator.naturalOrder()));
        eatOutScored.sort(eatOutOrder);
        List<NextMealContract.Dish> eatOutGrouped = applyGeminiContextGrouping(eatOutScored, mealType);

        List<NextMealContract.Dish> cookHomeLimited = scored.stream().limit(req.effectiveLimit()).toList();
        List<NextMealContract.Dish> eatOutLimited = eatOutGrouped.stream().limit(req.effectiveLimit()).toList();
        List<NextMealContract.Dish> limited = interleaveDishes(cookHomeLimited, eatOutLimited);
        List<String> notices = new ArrayList<>();
        if (req.optIn() && !discovery.isEmpty()) notices.add("Kết quả khám phá chưa được xác nhận đáp ứng ngân sách hoặc dinh dưỡng.");
        if (isMinor) {
            notices.add(RecommendationSafety.MINOR_SAFETY_NOTICE);
        } else if (ageUnspecified) {
            notices.add("Hãy hoàn thiện thông tin tuổi để cá nhân hóa gợi ý dinh dưỡng.");
        } else if (!profileConfigured || !goalConfigured) {
            notices.add("Hãy hoàn thiện hồ sơ sức khỏe và mục tiêu để gợi ý sát nhu cầu hơn.");
        }
        if (!isMinor && !ageUnspecified && remainingKcal != null && remainingKcal.compareTo(MAIN_MEAL_MIN_KCAL) < 0) {
            notices.add("Năng lượng còn lại trong ngày khá thấp; hệ thống vẫn ưu tiên bữa ăn nhẹ cân đối, không khuyến khích bỏ bữa.");
        }
        if ("PARTIAL".equals(diaryCompleteness) || "UNKNOWN".equals(diaryCompleteness)) {
            notices.add("Một số món đã ghi hôm nay thiếu dữ liệu dinh dưỡng; tổng calo còn lại chỉ mang tính tham khảo.");
        }

        if (limited.stream().anyMatch(d -> d.estimatedCookCostVnd() != null)) {
            notices.add("Giá nguyên liệu là ước tính tham khảo, không phải báo giá cửa hàng.");
        }

        String allergySafetyNotice = RecommendationSafety.allergySafetyNotice(allergyStatus, userAllergies);
        if (allergySafetyNotice != null && (allergyStatus == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES || !userAllergies.isEmpty())) {
            notices.add(allergySafetyNotice);
        }

        // Eat Out region/expiry notices
        String regionNotice = null;
        String catalogExpiryNotice = null;
        if (eatOutCatalog != null) {
            regionNotice = eatOutCatalog.regionNotice(effectiveRegion != null ? effectiveRegion : EatOutPriceCatalog.REGION);
            catalogExpiryNotice = eatOutCatalog.catalogExpiryNotice(clock.instant());
        }

        if (referenceFallback) {
            regionNotice = "Chưa xác định vùng của bạn; đang dùng giá tham khảo ước tính tại " + effectiveRegion
                    + ", không phải giá đã xác minh tại vị trí của bạn.";
        } else if (effectiveRegion == null) {
            regionNotice = "Chưa xác định được vùng giá tham khảo phù hợp; chưa thể xác nhận ngân sách.";
        }

        // Assumed defaults
        List<String> assumedDefaults = new ArrayList<>();
        if (activityAssumed) {
            assumedDefaults.add("activityLevel mặc định SEDENTARY do chưa cấu hình");
        }
        boolean timezoneFallback = settingsRepo == null || (userId != null
                && settingsRepo.findById(userId).map(UserSettings::getTimezoneName).isEmpty());
        if (timezoneFallback && userZone.equals(DEFAULT_ZONE)) {
            assumedDefaults.add("Timezone mặc định Asia/Ho_Chi_Minh do chưa cấu hình");
        }

        String status;
        if (limited.isEmpty()) {
            status = "NO_ELIGIBLE_DISHES";
        } else if (!profileConfigured || !goalConfigured || isMinor || ageUnspecified) {
            status = "PROFILE_INCOMPLETE_FALLBACK";
        } else {
            status = "RECOMMENDED";
        }

        return new NextMealContract.Response(
                req.optIn() ? DataAlgorithmMetadata.VERSION : "NEXT_MEAL_V1", mealType, status, context, limited,
                List.copyOf(notices), allergySafetyNotice,
                req.optIn() ? discovery.stream().limit(req.effectiveLimit()).toList() : null,
                effectiveRegion, regionNotice, catalogExpiryNotice,
                activityAssumed ? Boolean.TRUE : null,
                assumedDefaults.isEmpty() ? null : List.copyOf(assumedDefaults));
    }

    private ZoneId resolveUserTimezone(Long userId) {
        if (settingsRepo == null || userId == null) return DEFAULT_ZONE;
        return settingsRepo.findById(userId)
                .map(UserSettings::getTimezoneName)
                .map(name -> {
                    try { return ZoneId.of(name); }
                    catch (Exception e) { return DEFAULT_ZONE; }
                })
                .orElse(DEFAULT_ZONE);
    }

    static NextMealContract.MealType inferMealType(LocalTime time) {
        int hour = time.getHour();
        if (hour >= 5 && hour < 11) return NextMealContract.MealType.BREAKFAST;
        if (hour >= 11 && hour < 15) return NextMealContract.MealType.LUNCH;
        if (hour >= 15 && hour < 18) return NextMealContract.MealType.SNACK;
        return NextMealContract.MealType.DINNER;
    }

    private BigDecimal computeTargetMealKcal(
            NextMealContract.MealType mealType,
            BigDecimal dailyTarget,
            BigDecimal remaining,
            boolean isMinor,
            boolean ageUnspecified) {
        BigDecimal share = switch (mealType) {
            case BREAKFAST -> new BigDecimal("0.25");
            case LUNCH -> new BigDecimal("0.35");
            case DINNER -> new BigDecimal("0.30");
            case SNACK -> new BigDecimal("0.15");
        };
        if (isMinor) {
            return mealType == NextMealContract.MealType.SNACK ? new BigDecimal("200") : new BigDecimal("500");
        }
        BigDecimal floor = mealType == NextMealContract.MealType.SNACK
                ? SNACK_MIN_KCAL
                : (ageUnspecified ? new BigDecimal("400") : MAIN_MEAL_MIN_KCAL);
        if (dailyTarget == null) {
            return new BigDecimal("2000").multiply(share).setScale(0, RoundingMode.HALF_UP);
        }
        BigDecimal ideal = dailyTarget.multiply(share);
        if (remaining != null && remaining.compareTo(BigDecimal.ZERO) > 0 && remaining.compareTo(ideal) < 0) {
            return remaining.max(floor).setScale(0, RoundingMode.HALF_UP);
        }
        if (remaining != null && remaining.compareTo(BigDecimal.ZERO) <= 0) {
            return floor;
        }
        return ideal.max(floor).setScale(0, RoundingMode.HALF_UP);
    }

    private double scoreCandidate(
            NextMealContract.MealType mealType,
            BigDecimal targetMealKcal,
            NextMealContract.NutritionPerServing nutrition,
            NextMealContract.MacroSummary remainingMacros,
            long pantryHits,
            BigDecimal cookCost,
            BigDecimal maxBudget,
            List<String> reasons,
            boolean isAdultWithGoal) {
        double score = 60.0;
        if (nutrition.caloriesKcal() != null && targetMealKcal != null && targetMealKcal.signum() > 0) {
            double diffRatio = nutrition.caloriesKcal().subtract(targetMealKcal).abs()
                    .divide(targetMealKcal, 4, RoundingMode.HALF_UP).doubleValue();
            double calScore = Math.max(0.0, 25.0 * (1.0 - Math.min(1.0, diffRatio)));
            score += calScore;
        }
        reasons.add(nutrition.caloriesKcal() != null
                ? String.format("Năng lượng khoảng %s kcal", nutrition.caloriesKcal().setScale(0, RoundingMode.HALF_UP))
                : "Chưa đủ dữ liệu dinh dưỡng");

        // Macro scoring mềm (only for ADULT with valid goal and remaining macros)
        if (isAdultWithGoal && remainingMacros != null
                && remainingMacros.protein() != null && remainingMacros.carbs() != null && remainingMacros.fat() != null
                && nutrition.proteinG() != null && nutrition.carbsG() != null && nutrition.fatG() != null) {
            double macroScore = computeMacroScore(nutrition, remainingMacros);
            score += macroScore;
            if (macroScore > 5.0) {
                reasons.add("Bổ sung tốt cho dinh dưỡng còn thiếu hôm nay");
            }
        } else if (nutrition.proteinG() != null && nutrition.proteinG().compareTo(new BigDecimal("15")) >= 0) {
            score += 8.0;
            reasons.add("Có thông tin protein từ nguyên liệu tham chiếu");
        }

        if (pantryHits > 0) {
            score += Math.min(7.0, pantryHits * 3.5);
            reasons.add("Tận dụng " + pantryHits + " nguyên liệu sẵn có");
        }
        if (maxBudget != null && cookCost != null && cookCost.compareTo(maxBudget) <= 0) {
            score += 5.0;
            reasons.add("Trong ngân sách dự kiến");
        }
        return Math.min(100.0, score);
    }

    private static double computeMacroScore(NextMealContract.NutritionPerServing nutrition,
            NextMealContract.MacroSummary remaining) {
        double totalRemaining = remaining.protein().doubleValue() + remaining.carbs().doubleValue() + remaining.fat().doubleValue();
        if (totalRemaining <= 0) return 0;

        double proteinFit = Math.min(1.0, nutrition.proteinG().doubleValue() / Math.max(1, remaining.protein().doubleValue()));
        double carbsFit = Math.min(1.0, nutrition.carbsG().doubleValue() / Math.max(1, remaining.carbs().doubleValue()));
        double fatFit = Math.min(1.0, nutrition.fatG().doubleValue() / Math.max(1, remaining.fat().doubleValue()));

        double proteinWeight = remaining.protein().doubleValue() / totalRemaining;
        double carbsWeight = remaining.carbs().doubleValue() / totalRemaining;
        double fatWeight = remaining.fat().doubleValue() / totalRemaining;

        double weightedFit = proteinFit * proteinWeight + carbsFit * carbsWeight + fatFit * fatWeight;
        double overPenalty = 0;
        if (nutrition.proteinG().doubleValue() > remaining.protein().doubleValue() * 1.5) overPenalty += 2;
        if (nutrition.carbsG().doubleValue() > remaining.carbs().doubleValue() * 1.5) overPenalty += 2;
        if (nutrition.fatG().doubleValue() > remaining.fat().doubleValue() * 1.5) overPenalty += 2;

        return Math.max(0, MACRO_SCORE_MAX * weightedFit - overPenalty);
    }

    private List<NextMealContract.Dish> applyGeminiContextGrouping(List<NextMealContract.Dish> sorted, NextMealContract.MealType mealType) {
        if (geminiValidator == null || sorted.size() <= 1) return sorted;
        int topN = Math.min(geminiValidator.maxCandidates(), sorted.size());
        List<NextMealContract.Dish> topDishes = sorted.subList(0, topN);
        List<String> names = topDishes.stream().map(NextMealContract.Dish::nameVi).toList();
        String mealContext = switch (mealType) {
            case BREAKFAST -> "breakfast (bữa sáng)";
            case LUNCH -> "lunch (bữa trưa)";
            case DINNER -> "dinner (bữa tối)";
            case SNACK -> "snack (bữa phụ)";
        };
        List<MealContextResult> results = geminiValidator.validateBatch(names, mealContext);

        List<NextMealContract.Dish> suitable = new ArrayList<>();
        List<NextMealContract.Dish> unknown = new ArrayList<>();
        List<NextMealContract.Dish> lessSuitable = new ArrayList<>();
        for (int i = 0; i < topN; i++) {
            MealContextResult r = results.get(i);
            switch (r.classification()) {
                case SUITABLE -> suitable.add(topDishes.get(i));
                case LESS_SUITABLE -> lessSuitable.add(topDishes.get(i));
                default -> unknown.add(topDishes.get(i));
            }
        }
        List<NextMealContract.Dish> regrouped = new ArrayList<>(sorted.size());
        regrouped.addAll(suitable);
        regrouped.addAll(unknown);
        regrouped.addAll(lessSuitable);
        if (topN < sorted.size()) {
            regrouped.addAll(sorted.subList(topN, sorted.size()));
        }
        return regrouped;
    }

    private double mealContextBoost(String name, String key, NextMealContract.MealType mealType, List<String> reasons) {
        String raw = name == null || name.isBlank() ? Objects.toString(key, "").replace('_', ' ').replace('-', ' ') : name;
        String normalized = raw.replaceAll("\\[[^]]*]", " ").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        // Compare complete words, including keys without Vietnamese accents; unknown dishes remain neutral.
        String words = " " + java.text.Normalizer.normalize(normalized, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replaceAll("[^a-z0-9]+", " ").trim() + " ";
        boolean matches = switch (mealType) {
            case BREAKFAST -> List.of("pho", "banh mi", "banh bao", "xoi", "chao", "banh cuon").stream()
                    .anyMatch(term -> words.contains(" " + term + " "));
            case LUNCH, DINNER -> List.of("kho", "canh", "xao", "banh xeo").stream()
                    .anyMatch(term -> words.contains(" " + term + " "))
                    || (words.contains(" com ") && !words.contains(" com ruou "));
            case SNACK -> List.of("banh khot", "banh can", "an vat", "bua phu").stream()
                    .anyMatch(term -> words.contains(" " + term + " "));
        };
        if (!matches) return 0;
        reasons.add("Thường dùng cho " + mealLabel(mealType));
        return 6.0;
    }

    private String mealLabel(NextMealContract.MealType type) {
        return switch (type) {
            case BREAKFAST -> "bữa sáng";
            case LUNCH -> "bữa trưa";
            case DINNER -> "bữa tối";
            case SNACK -> "bữa phụ";
        };
    }

    private static double applyPreferenceBoost(
            com.foodai.backend.datafoundation.DataModel.Recipe recipe,
            NextMealContract.NutritionPerServing nutrition,
            List<UserDietaryPreference> prefs,
            DataAlgorithmAssessment.BudgetAssessment budget,
            List<String> reasons) {
        if (prefs == null || prefs.isEmpty()) return 0.0;
        double boost = 0.0;
        for (UserDietaryPreference pref : prefs) {
            String key = pref.getPreferenceKey();
            if ("high_protein".equals(key) && nutrition.proteinG() != null && nutrition.proteinG().doubleValue() >= 20.0) {
                boost += 6.0;
                reasons.add("Giàu đạm theo sở thích");
            } else if ("low_carb".equals(key) && nutrition.carbsG() != null && nutrition.carbsG().doubleValue() <= 35.0) {
                boost += 6.0;
                reasons.add("Ít tinh bột theo sở thích");
            } else if ("vietnamese_home".equals(key)) {
                boost += 3.0;
                if (reasons.size() < 4) reasons.add("Chuẩn vị cơm nhà Việt");
            } else if ("quick_meal".equals(key) && recipe.steps().size() <= 5) {
                boost += 4.0;
                reasons.add("Nấu nhanh gọn");
            } else if ("budget_friendly".equals(key)) {
                if (budget != null && (budget.qualified() || budget.estimatedAcceptable())) {
                    boost += 5.0;
                    reasons.add("Tiết kiệm chi phí");
                }
            }
            // vegetarian is handled as hard constraint, not boost
        }
        return boost;
    }

    private static DataAlgorithmAssessment.BudgetAssessment assessEatOutBudget(
            com.foodai.backend.datafoundation.DataModel.EatOutPriceRange prices, BigDecimal maxBudgetVnd, int people) {
        if (maxBudgetVnd == null) {
            return new DataAlgorithmAssessment.BudgetAssessment(
                    DataAlgorithmAssessment.Basis.CONSUMPTION, null, people,
                    DataAlgorithmAssessment.BudgetStatus.NOT_REQUESTED, List.of());
        }
        if (prices == null) {
            return new DataAlgorithmAssessment.BudgetAssessment(
                    DataAlgorithmAssessment.Basis.CONSUMPTION, maxBudgetVnd, people,
                    DataAlgorithmAssessment.BudgetStatus.UNKNOWN, List.of("MISSING_EAT_OUT_PRICE"));
        }
        if (prices.min().multiply(BigDecimal.valueOf(people)).compareTo(maxBudgetVnd) > 0) {
            return new DataAlgorithmAssessment.BudgetAssessment(
                    DataAlgorithmAssessment.Basis.CONSUMPTION, maxBudgetVnd, people,
                    DataAlgorithmAssessment.BudgetStatus.OVER_BUDGET, List.of("ESTIMATED_PRICE_CATALOG"));
        }
        if (prices.max().multiply(BigDecimal.valueOf(people)).compareTo(maxBudgetVnd) <= 0) {
            return new DataAlgorithmAssessment.BudgetAssessment(
                    DataAlgorithmAssessment.Basis.CONSUMPTION, maxBudgetVnd, people,
                    DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET, List.of("ESTIMATED_PRICE_CATALOG"));
        }
        return new DataAlgorithmAssessment.BudgetAssessment(
                DataAlgorithmAssessment.Basis.CONSUMPTION, maxBudgetVnd, people,
                DataAlgorithmAssessment.BudgetStatus.ESTIMATED_MAY_EXCEED, List.of("ESTIMATED_PRICE_CATALOG"));
    }

    private RecipeCalculator.Result computeRecipeMetrics(RecommendationContract.Candidate candidate, String region) {
        try {
            var recipe = candidate.recipe();
            List<RecipeCalculator.Input> inputs = new ArrayList<>();
            for (var line : recipe.ingredients()) {
                var data = candidate.ingredients().get(line.ingredientKey());
                if (data == null) return null;
                inputs.add(new RecipeCalculator.Input(
                        line.quantity(),
                        line.unit(),
                        data.ingredient().state(),
                        DataAlgorithmConversions.forIngredient(line.ingredientKey(), line.unit()),
                        data.nutrition(),
                        data.price()));
            }
            return new RecipeCalculator().calculate(
                    inputs,
                    recipe.servings(),
                    region == null ? "VN" : region,
                    clock.instant(),
                    java.time.Duration.ofDays(30));
        } catch (IllegalArgumentException invalidCandidate) {
            return null;
        }
    }

    private static BigDecimal metricPerServing(RecipeCalculator.Result result, String key) {
        var metric = result.metrics().get(key);
        if (metric == null || metric.status() != RecipeCalculator.Coverage.COMPLETE) return null;
        return metric.perServing();
    }

    private String computeDiaryCompleteness(Long userId, LocalDate today) {
        if (userId == null || diaryMeals == null || diaryItems == null) return null;
        List<DiaryMeal> todays = diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(userId, today, today);
        if (todays.isEmpty()) return "EMPTY";
        List<Long> mealIds = todays.stream().map(DiaryMeal::getId).filter(Objects::nonNull).toList();
        if (mealIds.isEmpty()) return "EMPTY";
        List<DiaryItem> items = diaryItems.findByMealIdInOrderByIdAsc(mealIds);
        if (items.isEmpty()) return "EMPTY";
        boolean anyNull = items.stream().anyMatch(i -> i.getCaloriesKcal() == null);
        boolean anyPresent = items.stream().anyMatch(i -> i.getCaloriesKcal() != null);
        if (!anyPresent) return "UNKNOWN";
        return anyNull ? "PARTIAL" : "COMPLETE";
    }

    private Set<Long> loadTodayFoodIds(Long userId, LocalDate today) {
        if (userId == null || diaryItems == null || diaryMeals == null) return Set.of();
        List<DiaryMeal> todays = diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(userId, today, today);
        if (todays.isEmpty()) return Set.of();
        List<Long> mealIds = todays.stream().map(DiaryMeal::getId).filter(Objects::nonNull).toList();
        if (mealIds.isEmpty()) return Set.of();
        List<DiaryItem> items = diaryItems.findByMealIdInOrderByIdAsc(mealIds);
        Set<Long> foodIds = new HashSet<>();
        for (DiaryItem item : items) {
            if (item.getFood() != null && item.getFood().getId() != null) {
                foodIds.add(item.getFood().getId());
            }
        }
        return foodIds;
    }

    private DiaryTotals loadConsumedToday(Long userId, LocalDate today) {
        if (userId == null || diaryMeals == null || diaryItems == null) {
            return new DiaryTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        List<DiaryMeal> todays = diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(userId, today, today);
        if (todays.isEmpty()) {
            return new DiaryTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        List<Long> mealIds = todays.stream().map(DiaryMeal::getId).filter(Objects::nonNull).toList();
        if (mealIds.isEmpty()) {
            return new DiaryTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        List<DiaryItem> items = diaryItems.findByMealIdInOrderByIdAsc(mealIds);
        BigDecimal cal = BigDecimal.ZERO, p = BigDecimal.ZERO, c = BigDecimal.ZERO, f = BigDecimal.ZERO;
        for (DiaryItem item : items) {
            if (item.getCaloriesKcal() != null) cal = cal.add(item.getCaloriesKcal());
            if (item.getProteinG() != null) p = p.add(item.getProteinG());
            if (item.getCarbsG() != null) c = c.add(item.getCarbsG());
            if (item.getFatG() != null) f = f.add(item.getFatG());
        }
        return new DiaryTotals(round1(cal), round1(p), round1(c), round1(f));
    }

    private static BigDecimal nonNegativeDiff(BigDecimal target, BigDecimal consumed) {
        if (target == null) return null;
        return target.subtract(consumed).max(BigDecimal.ZERO).setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal round1(BigDecimal value) {
        return value == null ? null : value.setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal minScale1Max2(BigDecimal value) {
        if (value == null) return null;
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        int targetScale = Math.max(1, Math.min(2, scaled.scale()));
        return scaled.setScale(targetScale, RoundingMode.HALF_UP);
    }

    private List<NextMealContract.Dish> loadEatOutCandidates(
            EatOutPriceCatalog eatOutCatalog,
            NextMealContract.Request req,
            String effectiveRegion,
            Set<Long> excludedFoods,
            boolean userHasAllergies,
            boolean isVegetarian,
            UserProfile.AllergyDeclarationStatus allergyStatus,
            NextMealContract.MealType mealType,
            BigDecimal targetMealKcal,
            NextMealContract.MacroSummary remainingMacros,
            Set<Long> todayFoodIds,
            boolean profileConfigured,
            boolean isMinor,
            boolean ageUnspecified,
            boolean isAdultWithGoal,
            List<UserDietaryPreference> userPrefs,
            List<NextMealContract.Dish> discovery,
            Set<Long> cookHomeFoodIds) {
        if (foodRepo == null || eatOutCatalog == null || userHasAllergies || isVegetarian) {
            return new ArrayList<>();
        }
        String lookupRegion = effectiveRegion;
        String dishAllergyStatus = allergyStatus == UserProfile.AllergyDeclarationStatus.UNDECLARED
                ? "UNDECLARED" : "UNKNOWN_ALLERGEN_DATA";
        List<NextMealContract.Dish> result = new ArrayList<>();
        for (Food f : foodRepo.findAll()) {
            if (f.getCatalogStatus() != Food.CatalogStatus.PUBLISHED || f.getId() == null) continue;
            if (excludedFoods.contains(f.getId())) continue;
            if (cookHomeFoodIds.contains(f.getId())) continue;
            var quoteOpt = eatOutCatalog.find(f.getNameVi(), lookupRegion, clock.instant());
            if (quoteOpt.isEmpty()) continue;

            var q = quoteOpt.get();
            var eatOutPrice = new NextMealContract.EatOutPriceRange(
                    q.prices().min(), q.prices().max(), "VND", EatOutPriceCatalog.SOURCE);
            var eatOutBudget = assessEatOutBudget(q.prices(), req.maxBudgetVnd(), req.effectivePeople());
            boolean withinOrMayExceed = eatOutBudget.status() == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET
                    || eatOutBudget.status() == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_MAY_EXCEED
                    || eatOutBudget.status() == DataAlgorithmAssessment.BudgetStatus.NOT_REQUESTED;

            boolean hasNutrition = f.hasNutrition()
                    && f.getStandardServingGrams() != null && f.getStandardServingGrams().signum() > 0;
            String nutritionStatus = hasNutrition ? "AVAILABLE" : "PENDING";
            NextMealContract.NutritionPerServing nutritionPerServing;
            if (hasNutrition) {
                BigDecimal factor = f.getStandardServingGrams().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
                nutritionPerServing = new NextMealContract.NutritionPerServing(
                        round1(f.getCaloriesPer100gKcal().multiply(factor)),
                        round1(f.getProteinPer100gG().multiply(factor)),
                        round1(f.getCarbsPer100gG().multiply(factor)),
                        round1(f.getFatPer100gG().multiply(factor)));
            } else {
                nutritionPerServing = new NextMealContract.NutritionPerServing(null, null, null, null);
            }

            List<String> reasons = new ArrayList<>();
            boolean nutritionQualified = hasNutrition && profileConfigured && isAdultWithGoal;
            double score = scoreCandidate(mealType, targetMealKcal, nutritionPerServing, remainingMacros,
                    0, null, null, reasons, isAdultWithGoal);
            if (todayFoodIds.contains(f.getId())) {
                score += DIVERSITY_PENALTY;
                reasons.add("Món đã ghi trong nhật ký hôm nay");
            }
            if (eatOutBudget.status() == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET) {
                score += 5.0;
                reasons.add("Trong ngân sách ăn ngoài ước tính");
            } else {
                reasons.add("Giá ăn ngoài ước tính (chưa xác minh tại quán)");
            }
            if (req.optIn() && !nutritionQualified && hasNutrition) {
                reasons.add(isMinor || ageUnspecified
                        ? "Gợi ý bữa ăn thông thường an toàn theo ngân sách; không áp dụng mục tiêu cân nặng."
                        : "Gợi ý theo ngân sách và loại bữa; hãy hoàn thiện hồ sơ để cá nhân hóa dinh dưỡng.");
            }
            var safePrefs = isMinor || ageUnspecified
                    ? userPrefs.stream().filter(p -> !Set.of("high_protein", "low_carb").contains(p.getPreferenceKey())).toList()
                    : userPrefs;
            for (UserDietaryPreference pref : safePrefs) {
                String key = pref.getPreferenceKey();
                if ("high_protein".equals(key) && nutritionPerServing.proteinG() != null
                        && nutritionPerServing.proteinG().doubleValue() >= 20.0) {
                    score += 6.0;
                    reasons.add("Giàu đạm theo sở thích");
                } else if ("low_carb".equals(key) && nutritionPerServing.carbsG() != null
                        && nutritionPerServing.carbsG().doubleValue() <= 35.0) {
                    score += 6.0;
                    reasons.add("Ít tinh bột theo sở thích");
                } else if ("budget_friendly".equals(key)
                        && eatOutBudget.status() == DataAlgorithmAssessment.BudgetStatus.ESTIMATED_WITHIN_BUDGET) {
                    score += 5.0;
                    reasons.add("Tiết kiệm chi phí");
                }
            }

            score += mealContextBoost(f.getNameVi(), null, mealType, reasons);
            double roundedScore = Math.round(score * 10.0) / 10.0;
            Double balanceScore = (!req.optIn() || nutritionQualified) ? Double.valueOf(roundedScore) : null;
            Double rankingScore = req.optIn() ? Double.valueOf(roundedScore) : null;
            var dish = new NextMealContract.Dish(
                    f.getId(), null, f.getNameVi(), f.getImageUrl(), nutritionStatus, nutritionPerServing,
                    balanceScore,
                    List.copyOf(reasons), false, true, null, eatOutPrice, dishAllergyStatus,
                    null, null, null, null, rankingScore, eatOutBudget);

            if (!withinOrMayExceed) {
                if (req.optIn() && Boolean.TRUE.equals(req.includeDiscovery())) {
                    discovery.add(dish);
                }
                continue;
            }
            result.add(dish);
        }
        return result;
    }

    private static List<NextMealContract.Dish> interleaveDishes(
            List<NextMealContract.Dish> cookHome, List<NextMealContract.Dish> eatOut) {
        List<NextMealContract.Dish> combined = new ArrayList<>(cookHome.size() + eatOut.size());
        int max = Math.max(cookHome.size(), eatOut.size());
        for (int i = 0; i < max; i++) {
            if (i < cookHome.size()) combined.add(cookHome.get(i));
            if (i < eatOut.size()) combined.add(eatOut.get(i));
        }
        return List.copyOf(combined);
    }

    private record DiaryTotals(BigDecimal calories, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {}
}
