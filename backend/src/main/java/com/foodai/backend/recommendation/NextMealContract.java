package com.foodai.backend.recommendation;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Contract DTOs for POST /api/v1/recommendations/next-meal (02-contract.md Â§3.1). */
public final class NextMealContract {
    private NextMealContract() {}

    public enum MealType { BREAKFAST, LUNCH, DINNER, SNACK }

    public record Request(
            MealType mealType,
            OffsetDateTime targetAt,
            @Min(1) @Max(20) Integer people,
            @DecimalMin("1") @DecimalMax("100000000") @Digits(integer = 9, fraction = 2) BigDecimal maxBudgetVnd,
            @Size(max = 100) String region,
            @Size(max = 100) List<@NotBlank @Size(max = 100) String> pantryIngredientKeys,
            @Size(max = 100) List<@Positive Long> excludedFoodIds,
            @Size(max = 100) List<@NotBlank @Size(max = 100) String> excludedIngredientKeys,
            @Min(1) @Max(12) Integer limit,
            String contractVersion,
            DataAlgorithmAssessment.Basis budgetBasis,
            Boolean includeDiscovery,
            LocalDate date
    ) {
        public Request {
            DataAlgorithmMetadata.version(contractVersion);
            if(contractVersion==null&&(budgetBasis!=null||includeDiscovery!=null))throw new IllegalArgumentException("Version required");
            region = region == null || region.isBlank() ? null : region.strip();
            pantryIngredientKeys = pantryIngredientKeys == null ? List.of() : List.copyOf(pantryIngredientKeys);
            excludedFoodIds = excludedFoodIds == null ? List.of() : List.copyOf(excludedFoodIds);
            excludedIngredientKeys = excludedIngredientKeys == null ? List.of() : List.copyOf(excludedIngredientKeys);
        }

        public Request(MealType mealType, OffsetDateTime targetAt, Integer people, BigDecimal maxBudgetVnd, String region,
                       List<String> pantryIngredientKeys, List<Long> excludedFoodIds, List<String> excludedIngredientKeys,
                       Integer limit, String contractVersion, DataAlgorithmAssessment.Basis budgetBasis, Boolean includeDiscovery) {
            this(mealType, targetAt, people, maxBudgetVnd, region, pantryIngredientKeys, excludedFoodIds, excludedIngredientKeys,
                    limit, contractVersion, budgetBasis, includeDiscovery, null);
        }

        public Request(MealType mealType,OffsetDateTime targetAt,Integer people,BigDecimal maxBudgetVnd,String region,
                       List<String> pantryIngredientKeys,List<Long> excludedFoodIds,List<String> excludedIngredientKeys,Integer limit) {
            this(mealType,targetAt,people,maxBudgetVnd,region,pantryIngredientKeys,excludedFoodIds,excludedIngredientKeys,limit,null,null,null,null);
        }
        public boolean optIn() { return DataAlgorithmMetadata.VERSION.equals(contractVersion); }
        public DataAlgorithmAssessment.Basis effectiveBudgetBasis() { return budgetBasis==null?DataAlgorithmAssessment.Basis.CONSUMPTION:budgetBasis; }

        public int effectivePeople() { return people == null ? 1 : people; }
        public int effectiveLimit() { return limit == null ? 6 : limit; }
    }

    public record MacroSummary(BigDecimal protein, BigDecimal carbs, BigDecimal fat) {}

    /** diaryCompleteness: COMPLETE, PARTIAL, UNKNOWN or EMPTY; null for legacy callers. */
    public record Context(
            boolean profileConfigured,
            boolean goalConfigured,
            BigDecimal targetDailyCaloriesKcal,
            BigDecimal consumedTodayCaloriesKcal,
            BigDecimal remainingCaloriesKcal,
            BigDecimal targetMealCaloriesKcal,
            MacroSummary remainingMacrosG,
            @JsonInclude(JsonInclude.Include.NON_NULL) String diaryCompleteness,
            @JsonInclude(JsonInclude.Include.NON_NULL) String effectiveDate,
            @JsonInclude(JsonInclude.Include.NON_NULL) String todayDate,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean isToday,
            @JsonInclude(JsonInclude.Include.NON_NULL) String timezone,
            @JsonInclude(JsonInclude.Include.NON_NULL) String goalType,
            @JsonInclude(JsonInclude.Include.NON_NULL) String calorieBudgetState,
            @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal consumedCaloriesKcal,
            @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal exceededCaloriesKcal,
            @JsonInclude(JsonInclude.Include.NON_NULL) MacroSummary targetMacrosG,
            @JsonInclude(JsonInclude.Include.NON_NULL) MacroSummary consumedMacrosG,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer recordedItemCount,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer unknownNutritionItemCount,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean containsUnverifiedData,
            @JsonInclude(JsonInclude.Include.NON_NULL) String guidanceMessageVi) {
        public Context(boolean profileConfigured,
                boolean goalConfigured,
                BigDecimal targetDailyCaloriesKcal,
                BigDecimal consumedTodayCaloriesKcal,
                BigDecimal remainingCaloriesKcal,
                BigDecimal targetMealCaloriesKcal,
                MacroSummary remainingMacrosG,
                String diaryCompleteness) {
            this(profileConfigured, goalConfigured, targetDailyCaloriesKcal, consumedTodayCaloriesKcal,
                    remainingCaloriesKcal, targetMealCaloriesKcal, remainingMacrosG, diaryCompleteness,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
        public Context(boolean profileConfigured,
            boolean goalConfigured,
            BigDecimal targetDailyCaloriesKcal,
            BigDecimal consumedTodayCaloriesKcal,
            BigDecimal remainingCaloriesKcal,
            BigDecimal targetMealCaloriesKcal,
            MacroSummary remainingMacrosG) {
            this(profileConfigured,goalConfigured,targetDailyCaloriesKcal,consumedTodayCaloriesKcal,remainingCaloriesKcal,targetMealCaloriesKcal,remainingMacrosG,null);
        }
    }

    public record NutritionPerServing(
            BigDecimal caloriesKcal,
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG
    ) {}

    public record CookCostRange(BigDecimal lower, BigDecimal upper, String status) {}

    public record EatOutPriceRange(BigDecimal min, BigDecimal max, String currency, String source) {}

    public record Dish(
            Long foodId,
            Long recipeId,
            String nameVi,
            String imageId,
            String nutritionStatus,
            NutritionPerServing nutritionPerServing,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS) Double balanceScore,
            List<String> matchReasons,
            boolean cookHomeAvailable,
            boolean eatOutAvailable,
            CookCostRange estimatedCookCostVnd,
            EatOutPriceRange estimatedEatOutPriceVnd,
            String allergyCheckStatus,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) DataAlgorithmMetadata.NutritionData nutritionData,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) DataAlgorithmMetadata.CostData costData,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) DataAlgorithmAssessment.BudgetAssessment budgetAssessment,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) DataAlgorithmMetadata.Eligibility eligibility,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Double rankingScore,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) DataAlgorithmAssessment.BudgetAssessment eatOutBudgetAssessment) {
        public Dish(Long foodId,
            Long recipeId,
            String nameVi,
            String imageId,
            String nutritionStatus,
            NutritionPerServing nutritionPerServing,
            Double balanceScore,
            List<String> matchReasons,
            boolean cookHomeAvailable,
            boolean eatOutAvailable,
            CookCostRange estimatedCookCostVnd,
            EatOutPriceRange estimatedEatOutPriceVnd,
            String allergyCheckStatus,
            DataAlgorithmMetadata.NutritionData nutritionData,
            DataAlgorithmMetadata.CostData costData,
            DataAlgorithmAssessment.BudgetAssessment budgetAssessment,
            DataAlgorithmMetadata.Eligibility eligibility,
            Double rankingScore) {
            this(foodId,recipeId,nameVi,imageId,nutritionStatus,nutritionPerServing,balanceScore,matchReasons,cookHomeAvailable,eatOutAvailable,estimatedCookCostVnd,estimatedEatOutPriceVnd,allergyCheckStatus,nutritionData,costData,budgetAssessment,eligibility,rankingScore,null);
        }

        public Dish(Long foodId,Long recipeId,String nameVi,String imageId,String nutritionStatus,NutritionPerServing nutritionPerServing,
                    double balanceScore,List<String> matchReasons,boolean cookHomeAvailable,boolean eatOutAvailable,
                    CookCostRange estimatedCookCostVnd,EatOutPriceRange estimatedEatOutPriceVnd,String allergyCheckStatus) {
            this(foodId,recipeId,nameVi,imageId,nutritionStatus,nutritionPerServing,balanceScore,matchReasons,cookHomeAvailable,eatOutAvailable,
                    estimatedCookCostVnd,estimatedEatOutPriceVnd,allergyCheckStatus,null,null,null,null,null);
        }
        public Dish(
                Long foodId,
                Long recipeId,
                String nameVi,
                String imageId,
                String nutritionStatus,
                NutritionPerServing nutritionPerServing,
                double balanceScore,
                List<String> matchReasons,
                boolean cookHomeAvailable,
                boolean eatOutAvailable,
                CookCostRange estimatedCookCostVnd,
                EatOutPriceRange estimatedEatOutPriceVnd) {
            this(foodId, recipeId, nameVi, imageId, nutritionStatus, nutritionPerServing, balanceScore, matchReasons,
                    cookHomeAvailable, eatOutAvailable, estimatedCookCostVnd, estimatedEatOutPriceVnd, "UNVERIFIED");
        }
    }

    public record Response(
            String recommendationVersion,
            MealType mealType,
            String status,
            Context context,
            List<Dish> dishes,
            List<String> notices,
            String allergySafetyNotice,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<Dish> discoveryDishes,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String effectiveRegion,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String regionNotice,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String catalogExpiryNotice,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Boolean activityAssumed,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> assumedDefaults) {
        public Response(String recommendationVersion,
            MealType mealType,
            String status,
            Context context,
            List<Dish> dishes,
            List<String> notices,
            String allergySafetyNotice,
            List<Dish> discoveryDishes) {
            this(recommendationVersion,mealType,status,context,dishes,notices,allergySafetyNotice,discoveryDishes,null,null,null,null,null);
        }

        public Response(String recommendationVersion,MealType mealType,String status,Context context,List<Dish>dishes,List<String>notices,String allergySafetyNotice) {
            this(recommendationVersion,mealType,status,context,dishes,notices,allergySafetyNotice,null);
        }
        public Response(
                String recommendationVersion,
                MealType mealType,
                String status,
                Context context,
                List<Dish> dishes,
                List<String> notices) {
            this(recommendationVersion, mealType, status, context, dishes, notices, null);
        }
    }
}
