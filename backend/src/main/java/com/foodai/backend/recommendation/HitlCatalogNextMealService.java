package com.foodai.backend.recommendation;

import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.nutrition.service.DailyNutritionService;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Authoritative HITL-catalog recommendation engine powering both:
 * - POST /api/v1/recommendations/eat-out (Personalized Eat Out with variant + portion selection)
 * - POST /api/v1/recommendations/next-meal (HITL catalog fallback when optional data02 tables are absent)
 *
 * Uses live database catalog (foods, food_variants, food_portions), live health goals,
 * today's recorded diary consumption, declared allergies, dietary preferences, and reference budgets.
 * Never fabricates nutrition for PENDING variants, never silently converts unknown diary totals to zero,
 * and never prescribes meal-skipping when daily calorie targets are exceeded.
 */
@Service
public class HitlCatalogNextMealService {
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal DEFAULT_TARGET_MEAL_KCAL = new BigDecimal("550.00");
    private static final BigDecimal DEFAULT_SNACK_KCAL = new BigDecimal("220.00");
    private static final BigDecimal LIGHT_BALANCED_MAIN_KCAL = new BigDecimal("280.00");
    private static final BigDecimal LIGHT_BALANCED_SNACK_KCAL = new BigDecimal("140.00");

    private static final Map<String, List<String>> ALLERGEN_KEYWORDS = Map.ofEntries(
            Map.entry("seafood", List.of("hai san", "tom", "cua", "ca ", "ca chien", "muc", "ngheu", "so", "oc", "cha ca")),
            Map.entry("shellfish", List.of("tom", "cua", "ghe", "ngheu", "so", "oc", "hai san")),
            Map.entry("fish", List.of("ca ", "ca chien", "ca kho", "ca loc", "ca thu", "cha ca", "mam")),
            Map.entry("egg", List.of("trung", "op la", "omelet", "thit kho trung")),
            Map.entry("peanut", List.of("dau phong", "lac", "bo dau phong")),
            Map.entry("soy", List.of("dau nanh", "dau hu", "dau phu", "tau hu", "chay", "tuong")),
            Map.entry("dairy", List.of("sua", "pho mai", "bo sua", "cheese", "kem")),
            Map.entry("gluten", List.of("banh mi", "banh bao", "mi quang", "mi ")),
            Map.entry("wheat", List.of("banh mi", "banh bao", "mi quang")),
            Map.entry("beef", List.of("bo", "pho bo", "bun bo", "tai", "nam", "gau", "gan", "bo vien")),
            Map.entry("pork", List.of("heo", "lon", "thit kho", "bun cha", "nem nuong", "suon", "bi", "cha", "xoi man", "chao long", "long", "xa xiu", "thit nguoi", "pate")),
            Map.entry("chicken", List.of("ga", "com ga", "ga nuong", "ga ran", "pho ga"))
    );

    private final FoodVariantRepository variants;
    private final FoodPortionRepository portions;
    private final UserProfileRepository profiles;
    private final UserGoalRepository goals;
    private final DiaryMealRepository diaryMeals;
    private final DiaryItemRepository diaryItems;
    private final UserAllergyRepository allergies;
    private final UserDietaryPreferenceRepository preferences;
    private final UserSettingsRepository settings;
    private final Clock clock;
    private final DailyNutritionService dailyNutrition;
    private final Map<String, NextMealContract.EatOutPriceRange> eatOutPricesByNormName;

    public HitlCatalogNextMealService(
            FoodVariantRepository variants,
            FoodPortionRepository portions,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            UserSettingsRepository settings) {
        this(variants, portions, profiles, goals, diaryMeals, diaryItems, allergies, null, settings, Clock.systemUTC(), null);
    }

    HitlCatalogNextMealService(
            FoodVariantRepository variants,
            FoodPortionRepository portions,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            UserSettingsRepository settings,
            Clock clock) {
        this(variants, portions, profiles, goals, diaryMeals, diaryItems, allergies, null, settings, clock, null);
    }

    @Autowired
    public HitlCatalogNextMealService(
            FoodVariantRepository variants,
            FoodPortionRepository portions,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            @Autowired(required = false) UserDietaryPreferenceRepository preferences,
            UserSettingsRepository settings,
            @Autowired(required = false) DailyNutritionService dailyNutrition) {
        this(variants, portions, profiles, goals, diaryMeals, diaryItems, allergies, preferences, settings, Clock.systemUTC(), dailyNutrition);
    }

    public HitlCatalogNextMealService(
            FoodVariantRepository variants,
            FoodPortionRepository portions,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences,
            UserSettingsRepository settings,
            Clock clock) {
        this(variants, portions, profiles, goals, diaryMeals, diaryItems, allergies, preferences, settings, clock, null);
    }

    public HitlCatalogNextMealService(
            FoodVariantRepository variants,
            FoodPortionRepository portions,
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserAllergyRepository allergies,
            UserDietaryPreferenceRepository preferences,
            UserSettingsRepository settings,
            Clock clock,
            DailyNutritionService dailyNutrition) {
        this.variants = variants;
        this.portions = portions;
        this.profiles = profiles;
        this.goals = goals;
        this.diaryMeals = diaryMeals;
        this.diaryItems = diaryItems;
        this.allergies = allergies;
        this.preferences = preferences;
        this.settings = settings;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.dailyNutrition = dailyNutrition != null
                ? dailyNutrition
                : new DailyNutritionService(profiles, goals, diaryMeals, diaryItems, settings, this.clock);
        this.eatOutPricesByNormName = loadEatOutPrices();
    }

    private static Map<String, NextMealContract.EatOutPriceRange> loadEatOutPrices() {
        Map<String, NextMealContract.EatOutPriceRange> map = new HashMap<>();
        try (InputStream in = HitlCatalogNextMealService.class.getResourceAsStream("/data/eat-out-prices.v1.json")) {
            if (in == null) return map;
            JsonNode root = new ObjectMapper().readTree(in);
            JsonNode entries = root.get("entries");
            if (entries != null && entries.isArray()) {
                for (JsonNode e : entries) {
                    String nameVi = e.path("nameVi").asText(null);
                    String dishKey = e.path("dishKey").asText(null);
                    BigDecimal min = e.path("min").isNumber() ? e.path("min").decimalValue() : null;
                    BigDecimal max = e.path("max").isNumber() ? e.path("max").decimalValue() : null;
                    if (min == null || max == null || min.signum() <= 0 || max.compareTo(min) < 0) continue;
                    String regionLabel = "DN_PILOT".equalsIgnoreCase(e.path("region").asText("DN_PILOT"))
                            ? "Đà Nẵng (giá tham khảo)"
                            : e.path("region").asText("");
                    String src = e.path("source").asText("ESTIMATED_DISH_CATALOG") + " · " + regionLabel;
                    NextMealContract.EatOutPriceRange range = new NextMealContract.EatOutPriceRange(min, max, "VND", src);
                    if (nameVi != null && !nameVi.isBlank()) map.put(norm(nameVi), range);
                    if (dishKey != null && !dishKey.isBlank()) map.put(norm(dishKey.replace('_', ' ')), range);
                }
            }
        } catch (Exception ignored) {
            // Unknown prices remain null, never fabricated.
        }
        return map;
    }

    @Transactional(readOnly = true)
    public EatOutRecommendationContract.Response recommendEatOut(
            Long userId,
            EatOutRecommendationContract.Request req) {
        NextMealContract.MealType mealType = req != null && req.mealType() != null
                ? req.mealType() : inferMealType(userId);
        BigDecimal maxBudget = req != null ? req.maxBudgetVnd() : null;
        Set<Long> excluded = req != null && req.excludedFoodIds() != null
                ? new HashSet<>(req.excludedFoodIds()) : Set.of();
        int offset = req != null ? req.effectiveOffset() : 0;
        int limit = req != null ? req.effectiveLimit() : 6;
        LocalDate requestedDate = req != null ? req.date() : null;

        EvaluatedSession eval = evaluateCandidates(userId, mealType, maxBudget, excluded, requestedDate);
        List<CandidateCombo> pool = eval.eligible();

        // Pick best-fitting combo per distinct base food first for variety, then allow secondary variants if needed
        List<CandidateCombo> diverse = buildDiverseRankedPool(pool);
        List<EatOutRecommendationContract.RecommendedEatOutDish> page = new ArrayList<>();
        if (!diverse.isEmpty()) {
            int start = offset % diverse.size();
            for (int i = 0; i < Math.min(limit, diverse.size()); i++) {
                page.add(diverse.get((start + i) % diverse.size()).eatOutDish());
            }
        }

        String status = page.isEmpty() ? "NO_ELIGIBLE_CANDIDATES"
                : !eval.context().goalConfigured() ? "GENERAL_REFERENCE_RECOMMENDATIONS"
                : "PERSONALIZED_RECOMMENDATIONS";

        return new EatOutRecommendationContract.Response(
                "EAT_OUT_HITL_V1",
                mealType,
                mealTypeLabelVi(mealType),
                status,
                eval.context(),
                page,
                diverse.size(),
                eval.allergyDisclaimer(),
                "Dinh dưỡng mỗi món được tính từ danh mục tham chiếu FoodAI theo biến thể và khẩu phần gợi ý; món ăn thực tế tại nhà hàng có thể chênh lệch theo công thức của từng quán.");
    }

    @Transactional(readOnly = true)
    public NextMealContract.Response recommend(Long userId, NextMealContract.Request req) {
        NextMealContract.MealType mealType = req != null && req.mealType() != null
                ? req.mealType() : inferMealType(userId);
        int limit = req != null ? req.effectiveLimit() : 6;
        BigDecimal maxBudget = req != null ? req.maxBudgetVnd() : null;
        Set<Long> excluded = req != null ? new HashSet<>(req.excludedFoodIds()) : Set.of();
        ZoneId zone = resolveZone(userId);
        LocalDate requestedDate = req == null ? null
                : (req.date() != null ? req.date()
                : (req.targetAt() != null ? req.targetAt().atZoneSameInstant(zone).toLocalDate() : null));

        EvaluatedSession eval = evaluateCandidates(userId, mealType, maxBudget, excluded, requestedDate);
        EatOutRecommendationContract.NutritionContext eCtx = eval.context();

        NextMealContract.Context context = new NextMealContract.Context(
                eCtx.profileConfigured(),
                eCtx.goalConfigured(),
                eCtx.targetDailyCaloriesKcal(),
                eCtx.consumedTodayCaloriesKcal(),
                eCtx.remainingCaloriesKcal(),
                eCtx.targetMealCaloriesKcal(),
                eCtx.remainingMacrosG(),
                eCtx.diaryCompleteness(),
                eCtx.effectiveDate(),
                eCtx.todayDate(),
                eCtx.isToday(),
                eCtx.timezone(),
                eCtx.goalType(),
                eCtx.calorieBudgetState(),
                eCtx.consumedCaloriesKcal(),
                eCtx.exceededCaloriesKcal(),
                eCtx.targetMacrosG(),
                eCtx.consumedMacrosG(),
                eCtx.recordedItemCount(),
                eCtx.unknownNutritionItemCount(),
                eCtx.containsUnverifiedData(),
                eCtx.guidanceMessageVi());

        List<CandidateCombo> diverseMatched = buildDiverseRankedPool(eval.eligible());
        List<NextMealContract.Dish> selected = diverseMatched.stream()
                .limit(limit)
                .map(CandidateCombo::nextMealDish)
                .toList();

        List<NextMealContract.Dish> discoverySelected = maxBudget != null
                ? buildDiverseRankedPool(eval.unpricedDiscovery()).stream().limit(4).map(CandidateCombo::nextMealDish).toList()
                : List.of();

        List<String> notices = new ArrayList<>();
        notices.add("HITL_CATALOG_LIMITED_MODE");
        if (maxBudget != null) {
            notices.add("EAT_OUT_PRICE_ESTIMATED_ONLY");
        }
        if ("PARTIAL".equals(eCtx.diaryCompleteness()) || "UNKNOWN".equals(eCtx.diaryCompleteness())) {
            notices.add("DIARY_PARTIAL");
        }
        List<String> assumedDefaults = eCtx.goalConfigured()
                ? null
                : List.of("Bạn chưa thiết lập mục tiêu cá nhân; mức ~"
                        + eCtx.targetMealCaloriesKcal().setScale(0, RoundingMode.HALF_UP)
                        + " kcal/bữa chỉ là mốc tham khảo chung.");

        String status = selected.isEmpty() ? "NO_CANDIDATES" : "RECOMMENDED_CATALOG_LIMITED";
        return new NextMealContract.Response(
                "HITL_CATALOG_V1",
                mealType,
                status,
                context,
                selected,
                notices,
                eval.allergyDisclaimer(),
                discoverySelected.isEmpty() ? null : discoverySelected,
                "Đà Nẵng (giá tham khảo)",
                null,
                null,
                null,
                assumedDefaults);
    }

    private EvaluatedSession evaluateCandidates(
            Long userId,
            NextMealContract.MealType mealType,
            BigDecimal maxBudget,
            Set<Long> excludedFoodIds,
            LocalDate requestedDate) {
        DailyNutritionDto daily = dailyNutrition.summarize(userId, requestedDate, mealTypeLabelVi(mealType));
        boolean profileConfigured = daily.profileConfigured();
        boolean goalConfigured = daily.goalConfigured();
        String goalType = daily.goalType();
        String completeness = daily.diaryCompleteness();
        BigDecimal targetDaily = daily.targetDailyCaloriesKcal();
        BigDecimal remainingKcal = daily.remainingCaloriesKcal();
        BigDecimal exceededKcal = daily.exceededCaloriesKcal();
        String budgetState = daily.calorieBudgetState();
        String guidanceVi = daily.guidanceMessageVi();

        BigDecimal targetMealKcal = computeMealTarget(mealType, targetDaily, remainingKcal, budgetState);

        NextMealContract.MacroSummary targetMacros = toMacroSummary(daily.targetMacrosG());
        NextMealContract.MacroSummary consumedMacros = toMacroSummary(daily.consumedMacrosG());
        NextMealContract.MacroSummary remainingMacros = toMacroSummary(daily.remainingMacrosG());

        List<UserAllergy> userAllergies = allergies != null ? allergies.findByUserIdOrderByIdAsc(userId) : List.of();
        List<UserDietaryPreference> userPrefs = preferences != null ? preferences.findByUserIdOrderByIdAsc(userId) : List.of();

        List<String> declaredAllergyLabels = userAllergies.stream()
                .map(a -> a.getAllergenLabel() != null && !a.getAllergenLabel().isBlank() ? a.getAllergenLabel() : a.getAllergenKey())
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .toList();
        List<String> preferenceLabels = userPrefs.stream()
                .map(p -> p.getPreferenceLabel() != null && !p.getPreferenceLabel().isBlank() ? p.getPreferenceLabel() : p.getPreferenceKey())
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .toList();

        String allergyStatus = !userAllergies.isEmpty() ? "ALLERGIES_DECLARED_SELF_VERIFY" : "UNVERIFIED_CATALOG_DATA";
        String allergyDisclaimer = !userAllergies.isEmpty()
                ? "Đã tự động loại trừ các biến thể khớp dị nguyên bạn khai báo"
                        + (declaredAllergyLabels.isEmpty() ? "" : " (" + String.join(", ", declaredAllergyLabels) + ")")
                        + "; vui lòng tự kiểm tra và xác nhận lại thành phần, gia vị thực tế tại quán."
                : "Món ăn ngoài chưa có bảng thành phần nhà hàng chi tiết để cam kết an toàn dị ứng; vui lòng tự kiểm tra thành phần tại quán nếu bạn có cơ địa nhạy cảm.";

        // Pre-fetch active portions grouped by variantId and foodId to avoid N+1 chaos and evaluate SMALL/MEDIUM/LARGE
        List<FoodVariant> availableVariants = variants.findAllAvailablePublished();
        Map<Long, List<FoodPortion>> portionsByFood = new HashMap<>();
        List<CandidateCombo> eligible = new ArrayList<>();
        List<CandidateCombo> unpricedDiscovery = new ArrayList<>();

        for (FoodVariant v : availableVariants) {
            Food f = v.getFood();
            if (f == null || excludedFoodIds.contains(f.getId())) continue;
            if (violatesAllergies(f, v, userAllergies)) continue;
            if (violatesHardDietaryRestriction(f, v, userPrefs)) continue;

            List<FoodPortion> candidatePortions = resolveActivePortions(f, v, portionsByFood);
            if (candidatePortions.isEmpty()) continue;

            NextMealContract.EatOutPriceRange eatOutPrice = resolveEatOutPrice(f);
            String budgetStatus = evaluateBudgetStatus(maxBudget, eatOutPrice);
            boolean withinBudget = maxBudget == null || "WITHIN_BUDGET".equals(budgetStatus);

            for (FoodPortion portion : candidatePortions) {
                BigDecimal grams = portion.getGrams();
                if (grams == null || grams.signum() <= 0) continue;

                BigDecimal kcal = scale(v.getCaloriesPer100gKcal().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP));
                BigDecimal p = scale(v.getProteinPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP));
                BigDecimal c = scale(v.getCarbsPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP));
                BigDecimal fat = scale(v.getFatPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP));

                double score = scoreCandidate(
                        f, v, portion, kcal, p, c, fat,
                        mealType, targetMealKcal, budgetState, goalType, remainingMacros, userPrefs);
                double roundedScore = Math.round(score * 10.0) / 10.0;

                List<String> reasons = buildExplainableReasons(
                        f, v, portion, grams, kcal, p,
                        mealType, targetMealKcal, budgetState, goalConfigured,
                        remainingMacros, eatOutPrice, maxBudget, userPrefs);

                String dq = v.getDataQuality() == Food.DataQuality.VERIFIED ? "VERIFIED" : "ESTIMATED";
                String dqLabel = "VERIFIED".equals(dq)
                        ? "Đã xác minh nguồn gốc (VERIFIED)"
                        : "Ước tính từ công thức tham chiếu (ESTIMATED)";

                EatOutRecommendationContract.RecommendedEatOutDish eoDish =
                        new EatOutRecommendationContract.RecommendedEatOutDish(
                                f.getId(),
                                f.getNameVi(),
                                v.getId(),
                                v.getVariantKey(),
                                v.getNameVi(),
                                portion.getId(),
                                portion.getPortionKey() != null ? portion.getPortionKey().name() : "MEDIUM",
                                portion.getLabelVi(),
                                scale(grams),
                                kcal,
                                p,
                                c,
                                fat,
                                dq,
                                dqLabel,
                                v.getNutritionSource(),
                                eatOutPrice,
                                budgetStatus,
                                roundedScore,
                                reasons.getFirst(),
                                reasons,
                                !userAllergies.isEmpty() ? "Đã lọc dị nguyên theo tên biến thể — hãy xác nhận lại gia vị tại quán." : null,
                                f.getNameVi(),
                                placeCategoryHintForFood(f));

                String displayTitle = v.getNameVi() + " (" + portion.getLabelVi() + " · "
                        + grams.stripTrailingZeros().toPlainString() + " g)";
                NextMealContract.Dish nmDish = new NextMealContract.Dish(
                        f.getId(),
                        null,
                        displayTitle,
                        String.valueOf(f.getId()),
                        "AVAILABLE",
                        new NextMealContract.NutritionPerServing(kcal, p, c, fat),
                        roundedScore,
                        reasons,
                        false,
                        true,
                        null,
                        eatOutPrice,
                        allergyStatus);

                CandidateCombo combo = new CandidateCombo(f.getId(), v.getId(), roundedScore, eoDish, nmDish);
                if (withinBudget) {
                    eligible.add(combo);
                } else if (eatOutPrice == null) {
                    unpricedDiscovery.add(combo);
                }
            }
        }

        EatOutRecommendationContract.NutritionContext ctx = new EatOutRecommendationContract.NutritionContext(
                daily.effectiveDate(),
                daily.timezone(),
                profileConfigured,
                goalConfigured,
                goalType,
                budgetState,
                guidanceVi,
                targetDaily,
                daily.consumedCaloriesKcal(),
                remainingKcal,
                exceededKcal,
                scale(targetMealKcal),
                targetMacros,
                consumedMacros,
                remainingMacros,
                completeness,
                daily.recordedItemCount(),
                daily.unknownNutritionItemCount(),
                declaredAllergyLabels,
                preferenceLabels,
                daily.effectiveDate(),
                daily.todayDate(),
                daily.isToday(),
                daily.containsUnverifiedData(),
                daily.consumedCaloriesKcal());

        return new EvaluatedSession(ctx, eligible, unpricedDiscovery, allergyDisclaimer);
    }

    private static NextMealContract.MacroSummary toMacroSummary(DailyNutritionDto.MacroTotals totals) {
        if (totals == null) return null;
        return new NextMealContract.MacroSummary(totals.protein(), totals.carbs(), totals.fat());
    }

    private List<CandidateCombo> buildDiverseRankedPool(List<CandidateCombo> raw) {
        if (raw.isEmpty()) return List.of();
        List<CandidateCombo> sorted = new ArrayList<>(raw);
        sorted.sort(Comparator.comparingDouble(CandidateCombo::score).reversed()
                .thenComparing(CandidateCombo::foodId)
                .thenComparing(CandidateCombo::variantId));

        // Pass 1: top combo per base food for strong culinary variety
        Map<Long, CandidateCombo> bestPerFood = new LinkedHashMap<>();
        List<CandidateCombo> secondaries = new ArrayList<>();
        Map<Long, Integer> countPerFood = new HashMap<>();
        Set<Long> usedVariants = new HashSet<>();

        for (CandidateCombo c : sorted) {
            if (!bestPerFood.containsKey(c.foodId())) {
                bestPerFood.put(c.foodId(), c);
                countPerFood.put(c.foodId(), 1);
                usedVariants.add(c.variantId());
            } else if (countPerFood.getOrDefault(c.foodId(), 0) < 2 && usedVariants.add(c.variantId())) {
                secondaries.add(c);
                countPerFood.merge(c.foodId(), 1, Integer::sum);
            }
        }
        List<CandidateCombo> combined = new ArrayList<>(bestPerFood.values());
        combined.addAll(secondaries);
        return combined;
    }

    private List<FoodPortion> resolveActivePortions(
            Food food,
            FoodVariant variant,
            Map<Long, List<FoodPortion>> foodLevelCache) {
        List<FoodPortion> vList = portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(variant.getId());
        if (vList != null && !vList.isEmpty()) {
            return vList;
        }
        List<FoodPortion> fList = foodLevelCache.computeIfAbsent(
                food.getId(),
                id -> {
                    List<FoodPortion> res = portions.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(id);
                    return res == null ? List.of() : res;
                });
        if (!fList.isEmpty()) {
            return fList;
        }
        if (food.getStandardServingGrams() != null && food.getStandardServingGrams().signum() > 0) {
            FoodPortion synthetic = new FoodPortion();
            synthetic.setPortionKey(FoodPortion.PortionKey.MEDIUM);
            synthetic.setLabelVi(food.getStandardServingLabel() != null ? food.getStandardServingLabel() : "1 phần vừa");
            synthetic.setServingUnit("phần");
            synthetic.setGrams(food.getStandardServingGrams());
            return List.of(synthetic);
        }
        return List.of();
    }

    private static double scoreCandidate(
            Food food,
            FoodVariant variant,
            FoodPortion portion,
            BigDecimal kcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            NextMealContract.MealType mealType,
            BigDecimal targetMealKcal,
            String budgetState,
            String goalType,
            NextMealContract.MacroSummary remainingMacros,
            List<UserDietaryPreference> userPrefs) {
        double target = Math.max(120.0, targetMealKcal.doubleValue());
        double diff = Math.abs(kcal.doubleValue() - target);
        // 1. Energy Fit (0..52)
        double energyScore = Math.max(0.0, 52.0 - (diff / target) * 52.0);
        if (("TARGET_EXCEEDED".equals(budgetState) || "NEAR_TARGET".equals(budgetState)) && kcal.doubleValue() > target * 1.15) {
            energyScore -= 14.0;
        }
        if ("TARGET_EXCEEDED".equals(budgetState)) {
            if (portion.getPortionKey() == FoodPortion.PortionKey.SMALL) {
                energyScore += 14.0;
            } else if (portion.getPortionKey() == FoodPortion.PortionKey.LARGE) {
                energyScore -= 18.0;
            } else if (kcal.doubleValue() > 250.0) {
                energyScore -= 10.0;
            }
        }

        // 2. Macro Balance (0..22)
        double macroScore = 10.0;
        double kcalVal = Math.max(50.0, kcal.doubleValue());
        double proteinShare = (proteinG.doubleValue() * 4.0) / kcalVal; // 0..1
        if (remainingMacros != null && remainingMacros.protein() != null) {
            double remP = remainingMacros.protein().doubleValue();
            if (remP >= 25.0) {
                macroScore += Math.min(12.0, proteinG.doubleValue() * 0.35);
            } else {
                macroScore += Math.min(8.0, proteinShare * 28.0);
            }
            if (remainingMacros.fat() != null && remainingMacros.fat().doubleValue() < 12.0 && fatG.doubleValue() > 18.0) {
                macroScore -= 6.0;
            }
        } else {
            macroScore += Math.min(10.0, proteinShare * 30.0);
        }
        if ("LOSE".equalsIgnoreCase(goalType) || "WEIGHT_LOSS".equalsIgnoreCase(goalType)) {
            macroScore += Math.min(5.0, proteinShare * 18.0);
            if (fatG.doubleValue() > 22.0) macroScore -= 4.0;
        } else if ("GAIN".equalsIgnoreCase(goalType) || "WEIGHT_GAIN".equalsIgnoreCase(goalType)) {
            if (proteinG.doubleValue() >= 22.0) macroScore += 4.0;
        }
        macroScore = Math.max(0.0, Math.min(22.0, macroScore));

        // 3. Meal-Type Suitability (0..13)
        double mealScore = mealSuitabilityScore(food, mealType);

        // 4. Dietary Preference Alignment (0..6)
        double prefScore = preferenceBonus(food, variant, proteinG, carbsG, fatG, userPrefs);

        // 5. Data Quality Bonus (0..7)
        double qualityScore = variant.getDataQuality() == Food.DataQuality.VERIFIED ? 7.0 : 4.0;

        return Math.max(1.0, Math.min(99.5, energyScore + macroScore + mealScore + prefScore + qualityScore));
    }

    private static double mealSuitabilityScore(Food food, NextMealContract.MealType mealType) {
        String fn = norm(food.getNameVi());
        return switch (mealType) {
            case BREAKFAST -> (fn.contains("banh mi") || fn.contains("pho") || fn.contains("bun")
                    || fn.contains("banh cuon") || fn.contains("banh bao") || fn.contains("xoi") || fn.contains("chao"))
                    ? 13.0 : 6.5;
            case LUNCH -> (fn.contains("com") || fn.contains("bun") || fn.contains("mi quang")
                    || fn.contains("pho") || fn.contains("thit kho") || fn.contains("ca chien") || fn.contains("ga"))
                    ? 13.0 : 8.0;
            case DINNER -> (fn.contains("com") || fn.contains("pho") || fn.contains("bun")
                    || fn.contains("mi quang") || fn.contains("goi cuon") || fn.contains("ga nuong") || fn.contains("thit kho"))
                    ? 13.0 : 8.0;
            case SNACK -> (fn.contains("goi cuon") || fn.contains("banh bao") || fn.contains("banh can")
                    || fn.contains("banh khot") || fn.contains("banh cuon") || fn.contains("nem"))
                    ? 13.0 : 5.0;
        };
    }

    private static List<String> buildExplainableReasons(
            Food food,
            FoodVariant variant,
            FoodPortion portion,
            BigDecimal grams,
            BigDecimal kcal,
            BigDecimal proteinG,
            NextMealContract.MealType mealType,
            BigDecimal targetMealKcal,
            String budgetState,
            boolean goalConfigured,
            NextMealContract.MacroSummary remainingMacros,
            NextMealContract.EatOutPriceRange eatOutPrice,
            BigDecimal maxBudget,
            List<UserDietaryPreference> userPrefs) {
        List<String> reasons = new ArrayList<>();
        String gramsStr = grams.stripTrailingZeros().toPlainString();
        String kcalStr = kcal.setScale(0, RoundingMode.HALF_UP).toPlainString();
        String targetStr = targetMealKcal.setScale(0, RoundingMode.HALF_UP).toPlainString();

        if ("TARGET_EXCEEDED".equals(budgetState)) {
            reasons.add(String.format("Khẩu phần nhẹ cân bằng (%s · %s g, ~%s kcal) giúp bạn không phải bỏ bữa khi đã vượt mục tiêu ngày",
                    portion.getLabelVi(), gramsStr, kcalStr));
        } else if (goalConfigured) {
            reasons.add(String.format("Khớp mục tiêu %s ~%s kcal (%s · %s g cung cấp %s kcal)",
                    mealTypeLabelVi(mealType).toLowerCase(Locale.ROOT), targetStr, portion.getLabelVi(), gramsStr, kcalStr));
        } else {
            reasons.add(String.format("Khẩu phần tham khảo cân đối cho %s (%s · %s g, ~%s kcal)",
                    mealTypeLabelVi(mealType).toLowerCase(Locale.ROOT), portion.getLabelVi(), gramsStr, kcalStr));
        }

        if (remainingMacros != null && remainingMacros.protein() != null
                && remainingMacros.protein().compareTo(new BigDecimal("15")) >= 0
                && proteinG.compareTo(new BigDecimal("14")) >= 0) {
            reasons.add(String.format("Bổ sung %s g đạm (bạn còn cần ~%s g đạm hôm nay)",
                    proteinG.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(),
                    remainingMacros.protein().setScale(0, RoundingMode.HALF_UP).toPlainString()));
        } else if (proteinG.compareTo(new BigDecimal("18")) >= 0) {
            reasons.add(String.format("Giàu đạm (%s g protein trong khẩu phần này)",
                    proteinG.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()));
        }

        if (maxBudget != null && eatOutPrice != null && eatOutPrice.max().compareTo(maxBudget) <= 0) {
            reasons.add(String.format("Giá ăn ngoài tham khảo (%s–%s đ) nằm trong ngân sách ≤ %s đ",
                    eatOutPrice.min().setScale(0, RoundingMode.HALF_UP),
                    eatOutPrice.max().setScale(0, RoundingMode.HALF_UP),
                    maxBudget.setScale(0, RoundingMode.HALF_UP)));
        }

        if (!userPrefs.isEmpty() && preferenceBonus(food, variant, proteinG, BigDecimal.ZERO, BigDecimal.ZERO, userPrefs) >= 3.0) {
            reasons.add("Phù hợp với ưu tiên khẩu vị trong hồ sơ của bạn");
        }

        reasons.add(variant.getDataQuality() == Food.DataQuality.VERIFIED
                ? "Dữ liệu dinh dưỡng gốc đã xác minh (VERIFIED)"
                : "Dinh dưỡng ước tính minh bạch từ công thức chuẩn (ESTIMATED)");
        return reasons;
    }

    static boolean violatesAllergies(Food food, FoodVariant variant, List<UserAllergy> userAllergies) {
        if (userAllergies == null || userAllergies.isEmpty()) return false;
        String combined = " " + norm(food.getNameVi() + " " + variant.getNameVi() + " " + variant.getVariantKey().replace('_', ' ')) + " ";
        for (UserAllergy a : userAllergies) {
            String keyNorm = norm(a.getAllergenKey() != null ? a.getAllergenKey().replace('_', ' ') : "");
            String labelNorm = norm(a.getAllergenLabel());
            if (!keyNorm.isBlank() && keyNorm.length() >= 2 && combined.contains(keyNorm)) return true;
            if (!labelNorm.isBlank() && labelNorm.length() >= 2 && combined.contains(labelNorm)) return true;
            for (var entry : ALLERGEN_KEYWORDS.entrySet()) {
                if (keyNorm.contains(entry.getKey()) || labelNorm.contains(entry.getKey())
                        || entry.getValue().stream().anyMatch(kw -> !kw.isBlank() && (keyNorm.equals(kw.strip()) || labelNorm.contains(kw.strip())))) {
                    for (String token : entry.getValue()) {
                        if (combined.contains(token.strip())) {
                            // Do not exclude explicitly vegetarian ("chay") variant purely because base food name has meat word unless soy allergy!
                            if (combined.contains(" chay") && !Set.of("soy", "gluten", "wheat", "peanut").contains(entry.getKey())) {
                                continue;
                            }
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static boolean violatesHardDietaryRestriction(Food food, FoodVariant variant, List<UserDietaryPreference> prefs) {
        if (prefs == null || prefs.isEmpty()) return false;
        String combined = " " + norm(food.getNameVi() + " " + variant.getNameVi() + " " + variant.getVariantKey().replace('_', ' ')) + " ";
        for (UserDietaryPreference p : prefs) {
            String pk = norm((p.getPreferenceKey() == null ? "" : p.getPreferenceKey().replace('_', ' '))
                    + " " + (p.getPreferenceLabel() == null ? "" : p.getPreferenceLabel()));
            if (pk.contains("vegetarian") || pk.contains("vegan") || pk.contains("an chay") || pk.equals("chay")) {
                boolean explicitlyVeg = combined.contains(" chay") || combined.contains("khong nhan") || combined.contains("banh mi khong");
                if (!explicitlyVeg) return true;
            }
            if ((pk.contains("no pork") || pk.contains("khong thit heo") || pk.contains("halal"))
                    && ALLERGEN_KEYWORDS.get("pork").stream().anyMatch(t -> combined.contains(t.strip()) && !combined.contains(" chay"))) {
                return true;
            }
            if ((pk.contains("no beef") || pk.contains("khong thit bo"))
                    && ALLERGEN_KEYWORDS.get("beef").stream().anyMatch(t -> combined.contains(t.strip()) && !combined.contains(" chay"))) {
                return true;
            }
        }
        return false;
    }

    private static double preferenceBonus(
            Food food,
            FoodVariant variant,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            List<UserDietaryPreference> prefs) {
        if (prefs == null || prefs.isEmpty()) return 0.0;
        String combined = norm(food.getNameVi() + " " + variant.getNameVi());
        double bonus = 0.0;
        for (UserDietaryPreference p : prefs) {
            String pk = norm((p.getPreferenceKey() == null ? "" : p.getPreferenceKey().replace('_', ' '))
                    + " " + (p.getPreferenceLabel() == null ? "" : p.getPreferenceLabel()));
            if ((pk.contains("high protein") || pk.contains("giau dam")) && proteinG.doubleValue() >= 20.0) bonus += 4.0;
            if ((pk.contains("low fat") || pk.contains("it beo")) && fatG.doubleValue() <= 10.0) bonus += 3.0;
            if ((pk.contains("low carb") || pk.contains("it tinh bot")) && carbsG.doubleValue() <= 35.0) bonus += 3.0;
            if ((pk.contains("mon nuoc") || pk.contains("soup") || pk.contains("noodle"))
                    && (combined.contains("pho") || combined.contains("bun") || combined.contains("mi") || combined.contains("chao"))) bonus += 4.0;
            if ((pk.contains("com") || pk.contains("rice")) && combined.contains("com")) bonus += 4.0;
        }
        return Math.min(6.0, bonus);
    }

    private static String evaluateBudgetStatus(BigDecimal maxBudget, NextMealContract.EatOutPriceRange price) {
        if (maxBudget == null) return "NOT_FILTERED";
        if (price == null) return "UNKNOWN_PRICE";
        if (price.max().compareTo(maxBudget) <= 0) return "WITHIN_BUDGET";
        if (price.min().compareTo(maxBudget) <= 0) return "PARTIAL_OVERLAP";
        return "EXCEEDS_BUDGET";
    }

    private static String placeCategoryHintForFood(Food food) {
        String fn = norm(food.getNameVi());
        if (fn.contains("pho") || fn.contains("bun") || fn.contains("mi quang") || fn.contains("banh canh")) return "NOODLE_SHOP";
        if (fn.contains("com")) return "RICE_SHOP";
        if (fn.contains("banh mi") || fn.contains("banh bao") || fn.contains("xoi")) return "STREET_FOOD";
        return "RESTAURANT";
    }

    static BigDecimal computeMealTarget(
            NextMealContract.MealType mealType,
            BigDecimal targetDaily,
            BigDecimal remainingKcal,
            String budgetState) {
        if ("TARGET_EXCEEDED".equals(budgetState)) {
            return mealType == NextMealContract.MealType.SNACK ? LIGHT_BALANCED_SNACK_KCAL : LIGHT_BALANCED_MAIN_KCAL;
        }
        if (!"NO_GOAL".equals(budgetState) && remainingKcal != null && targetDaily != null) {
            BigDecimal share = switch (mealType) {
                case BREAKFAST -> new BigDecimal("0.28");
                case LUNCH -> new BigDecimal("0.38");
                case DINNER -> new BigDecimal("0.34");
                case SNACK -> new BigDecimal("0.15");
            };
            BigDecimal ideal = targetDaily.multiply(share);
            BigDecimal floor = mealType == NextMealContract.MealType.SNACK
                    ? new BigDecimal("130.00")
                    : new BigDecimal("220.00");
            return ideal.min(remainingKcal).max(floor).setScale(2, RoundingMode.HALF_UP);
        }
        return mealType == NextMealContract.MealType.SNACK ? DEFAULT_SNACK_KCAL : DEFAULT_TARGET_MEAL_KCAL;
    }

    public static String mealTypeLabelVi(NextMealContract.MealType mealType) {
        if (mealType == null) return "Bữa ăn tiếp theo";
        return switch (mealType) {
            case BREAKFAST -> "Bữa sáng";
            case LUNCH -> "Bữa trưa";
            case DINNER -> "Bữa tối";
            case SNACK -> "Bữa phụ";
        };
    }

    private NextMealContract.EatOutPriceRange resolveEatOutPrice(Food food) {
        if (food == null || food.getNameVi() == null) return null;
        NextMealContract.EatOutPriceRange direct = eatOutPricesByNormName.get(norm(food.getNameVi()));
        if (direct != null) return direct;
        if (norm(food.getNameVi()).contains("banh canh")) {
            return eatOutPricesByNormName.get("banh can");
        }
        return null;
    }

    private NextMealContract.MealType inferMealType(Long userId) {
        ZoneId z = resolveZone(userId);
        int hour = clock.instant().atZone(z).getHour();
        if (hour < 10) return NextMealContract.MealType.BREAKFAST;
        if (hour < 14) return NextMealContract.MealType.LUNCH;
        if (hour < 17) return NextMealContract.MealType.SNACK;
        return NextMealContract.MealType.DINNER;
    }

    private ZoneId resolveZone(Long userId) {
        return settings.findById(userId)
                .map(s -> {
                    try {
                        return ZoneId.of(s.getTimezoneName());
                    } catch (Exception e) {
                        return DEFAULT_ZONE;
                    }
                })
                .orElse(DEFAULT_ZONE);
    }

    private static String norm(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.replace('đ', 'd').replace('Đ', 'd').toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static BigDecimal scale(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    private record CandidateCombo(
            Long foodId,
            Long variantId,
            double score,
            EatOutRecommendationContract.RecommendedEatOutDish eatOutDish,
            NextMealContract.Dish nextMealDish) {}

    private record EvaluatedSession(
            EatOutRecommendationContract.NutritionContext context,
            List<CandidateCombo> eligible,
            List<CandidateCombo> unpricedDiscovery,
            String allergyDisclaimer) {}
}
