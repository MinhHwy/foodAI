package com.foodai.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.MealType;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class DiaryResponse {
    private DiaryResponse() {}

    public record Nutrition(BigDecimal caloriesKcal, BigDecimal proteinG,
                            BigDecimal carbsG, BigDecimal fatG) {
        public boolean complete() {
            return caloriesKcal != null && proteinG != null && carbsG != null && fatG != null;
        }
    }

    public enum Completeness { EMPTY, COMPLETE, PARTIAL, UNKNOWN }
    public record Summary(Completeness status, Nutrition total, Nutrition knownSubtotal,
                          int itemCount, int calculatedItemCount, int missingItemCount,
                          boolean containsUnverifiedData) {}

    public record Item(Long id, Long foodId, Long recognitionItemId,
                       String foodName, String servingLabel, BigDecimal portionMultiplier,
                       BigDecimal consumedGrams, Nutrition nutrition, String calculationStatus,
                       List<String> missingReasons, boolean unverified,
                       Long variantId, String variantName, String customVariantName,
                       String portionKey, String weightSource, String baseFoodName,
                       String imageUrl, BigDecimal bboxX, BigDecimal bboxY,
                       BigDecimal bboxWidth, BigDecimal bboxHeight) {
        public Item(Long id, Long foodId, Long recognitionItemId, String foodName, String servingLabel,
                    BigDecimal portionMultiplier, BigDecimal consumedGrams, Nutrition nutrition,
                    String calculationStatus, List<String> missingReasons, boolean unverified) {
            this(id, foodId, recognitionItemId, foodName, servingLabel, portionMultiplier, consumedGrams,
                    nutrition, calculationStatus, missingReasons, unverified, null, null, null, null, null, null,
                    null, null, null, null, null);
        }
        public Item(Long id, Long foodId, Long recognitionItemId, String foodName, String servingLabel,
                    BigDecimal portionMultiplier, BigDecimal consumedGrams, Nutrition nutrition,
                    String calculationStatus, List<String> missingReasons, boolean unverified,
                    Long variantId, String variantName, String customVariantName,
                    String portionKey, String weightSource, String baseFoodName) {
            this(id, foodId, recognitionItemId, foodName, servingLabel, portionMultiplier, consumedGrams,
                    nutrition, calculationStatus, missingReasons, unverified, variantId, variantName,
                    customVariantName, portionKey, weightSource, baseFoodName, null, null, null, null, null);
        }
    }

    public record Meal(Long id, MealType mealType, LocalDateTime eatenAtUtc,
                       LocalDate localMealDate, DiaryMeal.SourceType sourceType,
                       String notes, Nutrition total, List<Item> items, Summary nutritionSummary) {}

    public record History(LocalDate from, LocalDate to, Nutrition total,
                          List<Meal> meals, Summary nutritionSummary,
                          @JsonInclude(JsonInclude.Include.NON_NULL) DailyNutritionDto dailyNutrition) {
        public History(LocalDate from, LocalDate to, Nutrition total,
                       List<Meal> meals, Summary nutritionSummary) {
            this(from, to, total, meals, nutritionSummary, null);
        }
    }
    public record DeleteDiaryItemResult(Long mealId,Long itemId,boolean mealDeleted,Meal meal) {}
}
