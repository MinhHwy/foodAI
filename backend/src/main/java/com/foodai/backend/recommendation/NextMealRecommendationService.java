package com.foodai.backend.recommendation;

import com.foodai.backend.datafoundation.DataModel.Nutrition;
import com.foodai.backend.datafoundation.RecipeCalculator;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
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
import java.util.Locale;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * Personalized Next-Meal Recommendation Engine reading Profile, Goals, Diary and time-of-day.
 * Never fabricates missing nutrition (keeps PENDING fields null) and never encourages skipping meals.
 */
public class NextMealRecommendationService {
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Bangkok");
    private static final BigDecimal MAIN_MEAL_MIN_KCAL = new BigDecimal("300");
    private static final BigDecimal SNACK_MIN_KCAL = new BigDecimal("150");

    private final RecommendationCatalog catalog;
    private final UserProfileRepository profiles;
    private final UserGoalRepository goals;
    private final DiaryMealRepository diaryMeals;
    private final DiaryItemRepository diaryItems;
    private final UserAllergyRepository allergies;
    private final UserDietaryPreferenceRepository preferences;
    private final Clock clock;
    private final DataAlgorithmPriceSource priceSource;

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
        this(catalog,profiles,goals,diaryMeals,diaryItems,allergies,preferences,clock,null);
    }

    public NextMealRecommendationService(RecommendationCatalog catalog,UserProfileRepository profiles,UserGoalRepository goals,
            DiaryMealRepository diaryMeals,DiaryItemRepository diaryItems,UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences,Clock clock,DataAlgorithmPriceSource priceSource) {
        this.catalog = catalog;
        this.profiles = profiles;
        this.goals = goals;
        this.diaryMeals = diaryMeals;
        this.diaryItems = diaryItems;
        this.allergies = allergies;
        this.preferences = preferences;
        this.clock = clock;
        this.priceSource = priceSource;
    }

    @Transactional(readOnly = true)
    public NextMealContract.Response recommend(Long userId, NextMealContract.Request request) {
        NextMealContract.Request req = request == null
                ? new NextMealContract.Request(null, null, null, null, null, null, null, null, null)
                : request;

        var now = req.targetAt() != null ? req.targetAt().atZoneSameInstant(DEFAULT_ZONE) : clock.instant().atZone(DEFAULT_ZONE);
        NextMealContract.MealType mealType = req.mealType() != null ? req.mealType() : inferMealType(now.toLocalTime());

        Optional<UserProfile> profileOpt = profiles != null && userId != null ? profiles.findById(userId) : Optional.empty();
        Optional<UserGoal> goalOpt = goals != null && userId != null
                ? goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(userId)
                : Optional.empty();

        boolean profileConfigured = profileOpt.isPresent()
                && profileOpt.get().getHeightCm() != null
                && profileOpt.get().getCurrentWeightKg() != null;
        boolean goalConfigured = goalOpt.isPresent();
        UserProfile profile = profileOpt.orElse(null);
        boolean isMinor = RecommendationSafety.isMinor(profile);
        boolean ageUnspecified = RecommendationSafety.isAgeUnspecified(profile);

        DiaryTotals consumed = loadConsumedToday(userId, now.toLocalDate());

        BigDecimal targetDailyKcal = isMinor || ageUnspecified ? null : goalOpt.map(UserGoal::getDailyCaloriesKcal).orElse(null);
        BigDecimal remainingKcal = targetDailyKcal == null ? null
                : targetDailyKcal.subtract(consumed.calories).setScale(1, RoundingMode.HALF_UP);
        BigDecimal targetMealKcal = isMinor||ageUnspecified?null:computeTargetMealKcal(mealType,targetDailyKcal,remainingKcal,false,false);

        NextMealContract.MacroSummary remainingMacros = (isMinor || ageUnspecified ? Optional.<UserGoal>empty() : goalOpt).map(g -> new NextMealContract.MacroSummary(
                nonNegativeDiff(g.getProteinTargetG(), consumed.protein),
                nonNegativeDiff(g.getCarbsTargetG(), consumed.carbs),
                nonNegativeDiff(g.getFatTargetG(), consumed.fat)
        )).orElse(new NextMealContract.MacroSummary(null, null, null));

        var context = new NextMealContract.Context(
                profileConfigured,
                goalConfigured,
                targetDailyKcal,
                consumed.calories,
                remainingKcal,
                targetMealKcal,
                remainingMacros
        );

        String effectiveRegion = DataAlgorithmPriceSource.resolveRegion(
                req.region(),
                priceSource != null ? priceSource.resolveEffectiveRegion(null) : null);
        RecommendationContract.Catalog snapshot = catalog.load(effectiveRegion, RecommendationContract.PricingMode.PRICE_AWARE_V1, clock.instant());
        var priceSnapshot=priceSource==null?DataAlgorithmPriceSource.Snapshot.unavailable()
                :priceSource.load(snapshot.candidates(),effectiveRegion,clock.instant(),req.maxBudgetVnd()!=null);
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
        String dishAllergyStatus = allergyStatus == UserProfile.AllergyDeclarationStatus.UNDECLARED
                ? "NOT_DECLARED" : "UNVERIFIED";

        List<NextMealContract.Dish> scored = new ArrayList<>();
        List<NextMealContract.Dish> discovery = new ArrayList<>();
        for (var candidate : snapshot.candidates()) {
            if (!candidate.published()) continue;
            var recipe = candidate.recipe();
            if (recipe.foodId() != null && excludedFoods.contains(recipe.foodId())) continue;
            if (recipe.ingredients().stream().anyMatch(l -> excludedIngs.contains(l.ingredientKey()))) continue;
            if (!userAllergies.isEmpty() && RecommendationSafety.matchesAllergy(recipe, userAllergies)) continue;

            RecipeCalculator.Result calc = computeRecipeMetrics(candidate, effectiveRegion);
            BigDecimal estimatedCostLower = calc == null ? null : metricPerServing(calc, "costVnd");
            if (estimatedCostLower != null) {
                estimatedCostLower = estimatedCostLower.multiply(BigDecimal.valueOf(req.effectivePeople())).setScale(0, RoundingMode.HALF_UP);
            }
            var costData=DataAlgorithmMetadata.costs(candidate,req.effectivePeople(),effectiveRegion,clock.instant(),
                    priceSnapshot.quotes(),java.util.Map.of(),priceSnapshot.catalogVersion());
            var budget=DataAlgorithmAssessment.assess(costData.consumption(),costData.purchase(),req.effectiveBudgetBasis(),
                    req.maxBudgetVnd(),req.effectivePeople(),BigDecimal.ZERO);
            if(req.maxBudgetVnd()!=null&&!budget.qualified()&&!budget.estimatedAcceptable()){
                if(!(req.optIn()&&Boolean.TRUE.equals(req.includeDiscovery())))continue;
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
            boolean nutritionQualified=hasNutrition&&profileConfigured&&goalConfigured&&!isMinor&&!ageUnspecified;
            var placement=DataAlgorithmAssessment.placement(false,hasNutrition,budget,Boolean.TRUE.equals(req.includeDiscovery()));
            if(req.optIn()&&placement==DataAlgorithmAssessment.Placement.EXCLUDED)continue;
            double score=scoreCandidate(mealType,targetMealKcal,nutritionPerServing,pantryHits,
                    (budget.qualified()||budget.estimatedAcceptable())?costData.consumption().lower():null,
                    (budget.qualified()||budget.estimatedAcceptable())?req.maxBudgetVnd():null,reasons);
            if(req.optIn()&&!nutritionQualified&&hasNutrition) {
                reasons.add(isMinor||ageUnspecified
                        ?"Gợi ý bữa ăn thông thường an toàn theo ngân sách; không áp dụng mục tiêu cân nặng."
                        :"Gợi ý theo ngân sách và loại bữa; hãy hoàn thiện hồ sơ để cá nhân hóa dinh dưỡng.");
            } else if(req.optIn()&&!hasNutrition) {
                score=Math.min(7,pantryHits*3.5);
                reasons.add("Khám phá công thức; chưa đủ căn cứ xác nhận dinh dưỡng.");
            }
            var safePrefs=isMinor||ageUnspecified?userPrefs.stream().filter(p->!java.util.Set.of("high_protein","low_carb").contains(p.getPreferenceKey())).toList():userPrefs;
            score += applyPreferenceBoost(recipe, nutritionPerServing, safePrefs, reasons);

            var cookCost = estimatedCostLower == null ? null
                    : new NextMealContract.CookCostRange(estimatedCostLower, estimatedCostLower, "COMPLETE");

            if(req.optIn()) {
                cookCost=costData.consumption().status()==DataAlgorithmAssessment.Coverage.COMPLETE
                        ?new NextMealContract.CookCostRange(costData.consumption().lower(),costData.consumption().upper(),"COMPLETE"):null;
                var row=new NextMealContract.Dish(recipe.foodId(),candidate.id(),recipe.title(),null,nutritionStatus,nutritionPerServing,
                        nutritionQualified?Math.round(score*10.0)/10.0:null,List.copyOf(reasons),true,true,cookCost,null,dishAllergyStatus,
                        DataAlgorithmMetadata.nutrition(candidate,calc,req.effectivePeople()),costData,budget,
                        new DataAlgorithmMetadata.Eligibility(placement.name(),nutritionQualified,budget.qualified(),dishAllergyStatus,
                                budget.reasonCodes()),Math.round(score*10.0)/10.0);
                (placement==DataAlgorithmAssessment.Placement.DISCOVERY?discovery:scored).add(row);
                continue;
            }

            scored.add(new NextMealContract.Dish(
                    recipe.foodId(),
                    candidate.id(),
                    recipe.title(),
                    null,
                    nutritionStatus,
                    nutritionPerServing,
                    Math.round(score * 10.0) / 10.0,
                    List.copyOf(reasons),
                    true,
                    true,
                    cookCost,
                    null,
                    dishAllergyStatus
            ));
        }

        Comparator<NextMealContract.Dish> order=Comparator
                .<NextMealContract.Dish>comparingInt(row->{
                    if(row.budgetAssessment()==null)return 3;
                    return switch(row.budgetAssessment().status()){
                        case QUALIFIED,NOT_REQUESTED->0;
                        case ESTIMATED_WITHIN_BUDGET->1;
                        case ESTIMATED_MAY_EXCEED->2;
                        default->3;
                    };
                })
                .thenComparing(Comparator.comparingDouble((NextMealContract.Dish row)->row.rankingScore()!=null?row.rankingScore():row.balanceScore()==null?0:row.balanceScore()).reversed())
                .thenComparing(NextMealContract.Dish::nameVi).thenComparing(NextMealContract.Dish::recipeId);
        scored.sort(order);
        discovery.sort(order);

        List<NextMealContract.Dish> limited = scored.stream().limit(req.effectiveLimit()).toList();
        List<String> notices = new ArrayList<>();
        if(req.optIn()&&!discovery.isEmpty())notices.add("Kết quả khám phá chưa được xác nhận đáp ứng ngân sách hoặc dinh dưỡng.");
        if (isMinor) {
            notices.add(RecommendationSafety.MINOR_SAFETY_NOTICE);
        } else if (!profileConfigured || !goalConfigured) {
            notices.add("Hãy hoàn thiện hồ sơ sức khỏe và mục tiêu để gợi ý sát nhu cầu hơn.");
        }
        if (!isMinor && remainingKcal != null && remainingKcal.compareTo(MAIN_MEAL_MIN_KCAL) < 0) {
            notices.add("Năng lượng còn lại trong ngày khá thấp; hệ thống vẫn ưu tiên bữa ăn nhẹ cân đối, không khuyến khích bỏ bữa.");
        }

        if (effectiveRegion != null && priceSource != null) {
            String configDefault = priceSource.resolveEffectiveRegion(null);
            if (effectiveRegion.equals(configDefault) && (req.region() == null || req.region().isBlank())) {
                notices.add("Giá tham khảo dựa trên khu vực Đà Nẵng. Giá tại địa phương có thể khác.");
            }
        }
        if (limited.stream().anyMatch(d -> d.estimatedCookCostVnd() != null)) {
            notices.add("Giá nguyên liệu là ước tính tham khảo, không phải báo giá cửa hàng.");
        }

        String allergySafetyNotice = RecommendationSafety.allergySafetyNotice(allergyStatus, userAllergies);
        if (allergySafetyNotice != null && (allergyStatus == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES || !userAllergies.isEmpty())) {
            notices.add(allergySafetyNotice);
        }

        String status;
        if (limited.isEmpty()) {
            status = "NO_ELIGIBLE_DISHES";
        } else if (!profileConfigured || !goalConfigured || isMinor || ageUnspecified) {
            status = "PROFILE_INCOMPLETE_FALLBACK";
        } else {
            status = "RECOMMENDED";
        }

        return new NextMealContract.Response(req.optIn()?DataAlgorithmMetadata.VERSION:"NEXT_MEAL_V1", mealType, status, context, limited,
                List.copyOf(notices),allergySafetyNotice,req.optIn()?discovery.stream().limit(req.effectiveLimit()).toList():null);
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
            // Never apply adult calorie deficit / weight-loss floor to CHILD or TEEN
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
            long pantryHits,
            BigDecimal cookCost,
            BigDecimal maxBudget,
            List<String> reasons) {
        double score = 60.0;
        if (nutrition.caloriesKcal() != null && targetMealKcal != null && targetMealKcal.signum() > 0) {
            double diffRatio = nutrition.caloriesKcal().subtract(targetMealKcal).abs()
                    .divide(targetMealKcal, 4, RoundingMode.HALF_UP).doubleValue();
            double calScore = Math.max(0.0, 25.0 * (1.0 - Math.min(1.0, diffRatio)));
            score += calScore;
            reasons.add(String.format("Phù hợp %s (~%s kcal)", mealLabel(mealType), nutrition.caloriesKcal().setScale(0, RoundingMode.HALF_UP)));
        } else {
            reasons.add(String.format("Gợi ý cho %s (chưa đủ dữ liệu dinh dưỡng)", mealLabel(mealType)));
        }
        if (nutrition.proteinG() != null && nutrition.proteinG().compareTo(new BigDecimal("15")) >= 0) {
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
                if (reasons.size() < 3) reasons.add("Chuẩn vị cơm nhà Việt");
            } else if ("quick_meal".equals(key) && recipe.steps().size() <= 5) {
                boost += 4.0;
                reasons.add("Nấu nhanh gọn");
            }
        }
        return boost;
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

    private record DiaryTotals(BigDecimal calories, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {}
}
