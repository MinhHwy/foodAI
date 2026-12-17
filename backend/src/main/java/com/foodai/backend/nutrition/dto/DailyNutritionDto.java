package com.foodai.backend.nutrition.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/**
 * Authoritative daily nutrition aggregation snapshot for an authenticated user and effective local date.
 * Shared across Home Dashboard, Food Diary, Meal Recommendations, Home Cooking, and Personalized Eat-Out.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record DailyNutritionDto(
        String effectiveDate,
        String localDate,
        String todayDate,
        boolean isToday,
        String timezone,
        boolean profileConfigured,
        boolean goalConfigured,
        String goalType,
        String calorieBudgetState,
        String diaryCompleteness,
        int recordedMealCount,
        int recordedItemCount,
        int calculatedItemCount,
        int unknownNutritionItemCount,
        boolean containsUnverifiedData,
        BigDecimal targetDailyCaloriesKcal,
        BigDecimal consumedCaloriesKcal,
        BigDecimal remainingCaloriesKcal,
        BigDecimal netRemainingCaloriesKcal,
        BigDecimal exceededCaloriesKcal,
        MacroTotals targetMacrosG,
        MacroTotals consumedMacrosG,
        MacroTotals remainingMacrosG,
        MacroTotals exceededMacrosG,
        String guidanceMessageVi) {

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MacroTotals(
            BigDecimal protein,
            BigDecimal carbs,
            BigDecimal fat) {}
}
