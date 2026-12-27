package com.foodai.backend.service;

import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.exception.FoodApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class NutritionCalculator {
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public BigDecimal positive(BigDecimal value, String name) {
        if (value == null || value.signum() <= 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, name + " must be greater than zero.");
        }
        return value;
    }

    public DiaryResponse.Nutrition forGrams(Food food, BigDecimal grams) {
        if (grams != null) positive(grams, "consumedGrams");
        if (grams == null || food.getNutritionStatus() != Food.NutritionStatus.AVAILABLE ||
                food.getCaloriesPer100gKcal() == null || food.getProteinPer100gG() == null ||
                food.getCarbsPer100gG() == null || food.getFatPer100gG() == null) return null;
        return new DiaryResponse.Nutrition(
                scale(food.getCaloriesPer100gKcal().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP)),
                scale(food.getProteinPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP)),
                scale(food.getCarbsPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP)),
                scale(food.getFatPer100gG().multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP)));
    }

    public static BigDecimal scale(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal multiplier(BigDecimal grams, Food food, BigDecimal fallback) {
        if (grams != null && food.getStandardServingGrams() != null && food.getStandardServingGrams().signum() > 0) {
            return servingRatio(grams, food.getStandardServingGrams());
        }
        return fallback == null ? null : positive(fallback, "portionMultiplier");
    }

    BigDecimal servingRatio(BigDecimal grams, BigDecimal servingGrams) {
        BigDecimal ratio = positive(grams, "consumedGrams").divide(servingGrams, 3, RoundingMode.HALF_UP);
        // The optional DECIMAL(9,3) ratio may be too small to store. Keep the exact grams.
        return ratio.signum() == 0 ? null : ratio;
    }

    public BigDecimal grams(Food food, BigDecimal suppliedGrams, BigDecimal portions) {
        if (suppliedGrams != null) return positive(suppliedGrams, "consumedGrams");
        if (portions == null) return null;
        positive(portions, "portionMultiplier");
        if (food.getStandardServingGrams() == null) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST,
                    "A positive consumedGrams is required when standard serving size is unavailable.");
        }
        BigDecimal result = food.getStandardServingGrams().multiply(portions).setScale(2, RoundingMode.HALF_UP);
        return positive(result, "consumedGrams");
    }

    public static DiaryResponse.Nutrition zero() {
        return new DiaryResponse.Nutrition(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2),
                BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
    }

    public static DiaryResponse.Nutrition plus(DiaryResponse.Nutrition a, DiaryResponse.Nutrition b) {
        return new DiaryResponse.Nutrition(
                a.caloriesKcal().add(b.caloriesKcal()), a.proteinG().add(b.proteinG()),
                a.carbsG().add(b.carbsG()), a.fatG().add(b.fatG()));
    }
}
