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
    public static final BigDecimal MIN_ITEM_GRAMS = new BigDecimal("0.01");
    public static final BigDecimal MAX_ITEM_GRAMS = new BigDecimal("5000.00");
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public BigDecimal positive(BigDecimal value, String name) {
        if (value == null || value.signum() <= 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, name + " phải lớn hơn 0.");
        }
        return value;
    }

    /** Enforces the application business rule: 0.01 <= grams <= 5000.00 per item (no silent clamping). */
    public BigDecimal validateGrams(BigDecimal value) {
        if (value == null) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Vui lòng nhập khối lượng.");
        }
        if (value.compareTo(MIN_ITEM_GRAMS) < 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
        }
        if (value.compareTo(MAX_ITEM_GRAMS) > 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng không được vượt quá 5.000 g.");
        }
        BigDecimal scaled = value.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(MIN_ITEM_GRAMS) < 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
        }
        if (scaled.compareTo(MAX_ITEM_GRAMS) > 0) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng không được vượt quá 5.000 g.");
        }
        return scaled;
    }

    public DiaryResponse.Nutrition forGrams(Food food, BigDecimal grams) {
        if (grams != null) validateGrams(grams);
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
            BigDecimal ratio = grams.divide(food.getStandardServingGrams(), 3, RoundingMode.HALF_UP);
            return ratio.signum() > 0 ? ratio : null;
        }
        return fallback == null ? null : positive(fallback, "portionMultiplier");
    }

    public BigDecimal grams(Food food, BigDecimal suppliedGrams, BigDecimal portions) {
        if (suppliedGrams != null) return validateGrams(suppliedGrams);
        if (portions == null) return null;
        positive(portions, "Số khẩu phần");
        if (food.getStandardServingGrams() == null) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST,
                    "Vui lòng nhập khối lượng (gram) khi chưa có khối lượng khẩu phần chuẩn.");
        }
        BigDecimal result = food.getStandardServingGrams().multiply(portions).setScale(2, RoundingMode.HALF_UP);
        return validateGrams(result);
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
