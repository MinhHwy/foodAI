package com.foodai.backend.recommendation;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Authoritative contract for POST /api/v1/recommendations/eat-out (Personalized Eat Out).
 */
public final class EatOutRecommendationContract {
    private EatOutRecommendationContract() {}

    public record Request(
            NextMealContract.MealType mealType,
            @DecimalMin("1") @DecimalMax("100000000") BigDecimal maxBudgetVnd,
            @Size(max = 100) List<@Positive Long> excludedFoodIds,
            @Min(0) @Max(100) Integer offset,
            @Min(1) @Max(12) Integer limit,
            LocalDate date) {
        public Request(
                NextMealContract.MealType mealType,
                BigDecimal maxBudgetVnd,
                List<Long> excludedFoodIds,
                Integer offset,
                Integer limit) {
            this(mealType, maxBudgetVnd, excludedFoodIds, offset, limit, null);
        }
        public int effectiveOffset() {
            return offset == null || offset < 0 ? 0 : offset;
        }
        public int effectiveLimit() {
            return limit == null ? 6 : Math.min(12, Math.max(1, limit));
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record NutritionContext(
            String localDate,
            String timezone,
            boolean profileConfigured,
            boolean goalConfigured,
            String goalType,
            String calorieBudgetState,
            String guidanceMessageVi,
            BigDecimal targetDailyCaloriesKcal,
            BigDecimal consumedTodayCaloriesKcal,
            BigDecimal remainingCaloriesKcal,
            BigDecimal exceededCaloriesKcal,
            BigDecimal targetMealCaloriesKcal,
            NextMealContract.MacroSummary targetMacrosG,
            NextMealContract.MacroSummary consumedMacrosG,
            NextMealContract.MacroSummary remainingMacrosG,
            String diaryCompleteness,
            int recordedItemCount,
            int unknownNutritionItemCount,
            List<String> declaredAllergies,
            List<String> dietaryPreferences,
            String effectiveDate,
            String todayDate,
            Boolean isToday,
            Boolean containsUnverifiedData,
            BigDecimal consumedCaloriesKcal) {
        public NutritionContext(
                String localDate,
                String timezone,
                boolean profileConfigured,
                boolean goalConfigured,
                String goalType,
                String calorieBudgetState,
                String guidanceMessageVi,
                BigDecimal targetDailyCaloriesKcal,
                BigDecimal consumedTodayCaloriesKcal,
                BigDecimal remainingCaloriesKcal,
                BigDecimal exceededCaloriesKcal,
                BigDecimal targetMealCaloriesKcal,
                NextMealContract.MacroSummary targetMacrosG,
                NextMealContract.MacroSummary consumedMacrosG,
                NextMealContract.MacroSummary remainingMacrosG,
                String diaryCompleteness,
                int recordedItemCount,
                int unknownNutritionItemCount,
                List<String> declaredAllergies,
                List<String> dietaryPreferences) {
            this(localDate, timezone, profileConfigured, goalConfigured, goalType, calorieBudgetState, guidanceMessageVi,
                    targetDailyCaloriesKcal, consumedTodayCaloriesKcal, remainingCaloriesKcal, exceededCaloriesKcal,
                    targetMealCaloriesKcal, targetMacrosG, consumedMacrosG, remainingMacrosG, diaryCompleteness,
                    recordedItemCount, unknownNutritionItemCount, declaredAllergies, dietaryPreferences,
                    localDate, localDate, Boolean.TRUE, Boolean.FALSE, consumedTodayCaloriesKcal);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RecommendedEatOutDish(
            Long foodId,
            String baseFoodNameVi,
            Long variantId,
            String variantKey,
            String variantNameVi,
            Long portionId,
            String portionKey,
            String portionLabelVi,
            BigDecimal portionGrams,
            BigDecimal caloriesKcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            String dataQuality,
            String dataQualityLabelVi,
            String nutritionSource,
            NextMealContract.EatOutPriceRange referencePriceVnd,
            String budgetStatus,
            double fitScore,
            String primaryReasonVi,
            List<String> reasons,
            String allergyNoticeVi,
            String placeSearchKeyword,
            String placeCategoryHint) {}

    public record Response(
            String contractVersion,
            NextMealContract.MealType mealType,
            String mealTypeLabelVi,
            String status,
            NutritionContext context,
            List<RecommendedEatOutDish> recommendations,
            int totalEligibleCount,
            String allergyDisclaimerVi,
            String nutritionDisclaimerVi) {}
}
