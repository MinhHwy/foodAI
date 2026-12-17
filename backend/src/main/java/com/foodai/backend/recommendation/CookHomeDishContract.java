package com.foodai.backend.recommendation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Contract DTOs for POST /api/v1/recommendations/cook-home/dish (02-contract.md §3.2). */
public final class CookHomeDishContract {
    private CookHomeDishContract() {}

    public record PantryItem(
            @NotBlank @Size(max = 100) String ingredientKey,
            @NotNull @DecimalMin("0.0001") BigDecimal quantity,
            @NotBlank @Size(max = 32) String unit
    ) {}

    public record Request(
            @Positive Long foodId,
            @Positive Long recipeId,
            @Min(1) @Max(20) Integer people,
            @Size(max = 100) String region,
            @Size(max = 100) List<@Valid PantryItem> pantry,
            Boolean allowUnverifiedCost,
            String contractVersion,
            LocalDate date
    ) {
        public Request {
            DataAlgorithmMetadata.version(contractVersion);
            region = region == null || region.isBlank() ? null : region.strip();
            pantry = pantry == null ? List.of() : List.copyOf(pantry);
        }
        public Request(Long foodId, Long recipeId, Integer people, String region, List<PantryItem> pantry, Boolean allowUnverifiedCost, String contractVersion) {
            this(foodId, recipeId, people, region, pantry, allowUnverifiedCost, contractVersion, null);
        }
        public Request(Long foodId,Long recipeId,Integer people,String region,List<PantryItem>pantry,Boolean allowUnverifiedCost) {
            this(foodId,recipeId,people,region,pantry,allowUnverifiedCost,null,null);
        }
        public boolean optIn(){return DataAlgorithmMetadata.VERSION.equals(contractVersion);}

        public int effectivePeople() { return people == null ? 1 : people; }
        public boolean effectiveAllowUnverifiedCost() { return Boolean.TRUE.equals(allowUnverifiedCost); }
    }

    public record CostRange(BigDecimal lower, BigDecimal upper, String status) {}

    public record IngredientLine(
            String ingredientKey,
            String nameVi,
            BigDecimal requiredQuantity,
            String unit,
            BigDecimal inPantryQuantity,
            BigDecimal toBuyQuantity,
            CostRange estimatedCostVnd
    ) {}

    public record ShoppingSummary(
            int totalItemsToBuy,
            CostRange estimatedTotalCostVnd,
            int missingPriceCount
    ) {}

    public record Step(int stepNumber, String instruction) {}

    public record Response(
            String handoffVersion,
            Long foodId,
            Long recipeId,
            String nameVi,
            int servings,
            NextMealContract.NutritionPerServing nutritionPerServing,
            List<IngredientLine> ingredients,
            ShoppingSummary shoppingSummary,
            List<Step> steps,
            List<String> notices,
            @JsonIgnore DataAlgorithmCookHomeMetadata metadata,
            @JsonInclude(JsonInclude.Include.NON_NULL) DailyNutritionDto dailyNutrition
    ) {
        public Response(String version, Long foodId, Long recipeId, String nameVi, int servings,
                        NextMealContract.NutritionPerServing nutrition, List<IngredientLine> ingredients,
                        ShoppingSummary shopping, List<Step> steps, List<String> notices,
                        DataAlgorithmCookHomeMetadata metadata) {
            this(version, foodId, recipeId, nameVi, servings, nutrition, ingredients, shopping, steps, notices, metadata, null);
        }
        public Response(String version,Long foodId,Long recipeId,String nameVi,int servings,NextMealContract.NutritionPerServing nutrition,
                        List<IngredientLine>ingredients,ShoppingSummary shopping,List<Step>steps,List<String>notices){
            this(version,foodId,recipeId,nameVi,servings,nutrition,ingredients,shopping,steps,notices,null,null);
        }
    }
}
