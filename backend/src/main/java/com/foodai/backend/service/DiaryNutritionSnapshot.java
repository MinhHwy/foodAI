package com.foodai.backend.service;

import com.foodai.backend.dto.response.DiaryResponse.Nutrition;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.Food;
import com.foodai.backend.exception.FoodApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** A frozen calculation basis. Editing quantity never refreshes it from the catalog. */
public final class DiaryNutritionSnapshot {
    private DiaryNutritionSnapshot() {}
    public static Map<String, Object> capture(Food food) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("version", 1);
        snapshot.put("basis", "PER_100G");
        snapshot.put("nutritionStatus", food.getNutritionStatus());
        snapshot.put("quality", food.getDataQuality());
        snapshot.put("source", food.getNutritionSource());
        snapshot.put("standardServingGrams", food.getStandardServingGrams());
        // PENDING stores no made-up profile. JSON metadata is retained for provenance.
        snapshot.put("baseGrams", new BigDecimal("100"));
        if (food.getNutritionStatus() == Food.NutritionStatus.AVAILABLE) {
            snapshot.put("calories", food.getCaloriesPer100gKcal());
            snapshot.put("protein", food.getProteinPer100gG());
            snapshot.put("carbs", food.getCarbsPer100gG());
            snapshot.put("fat", food.getFatPer100gG());
        }
        return snapshot;
    }
    public static Map<String, Object> basis(DiaryItem item) {
        if (item.getNutritionSnapshot() != null) return item.getNutritionSnapshot();
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("version", 1);
        legacy.put("basis", "LEGACY_RECORDED_AMOUNT");
        legacy.put("quality", "LEGACY_UNVERIFIED");
        legacy.put("baseGrams", item.getConsumedGrams());
        legacy.put("basePortion", item.getPortionMultiplier());
        legacy.put("calories", item.getCaloriesKcal());
        legacy.put("protein", item.getProteinG());
        legacy.put("carbs", item.getCarbsG());
        legacy.put("fat", item.getFatG());
        return legacy;
    }
    public static BigDecimal decimal(Map<String, Object> snapshot, String key) {
        Object value = snapshot.get(key);
        return value == null ? null : new BigDecimal(value.toString());
    }
    public static Nutrition calculate(Map<String, Object> snapshot, BigDecimal grams) {
        if (grams == null) return null;
        BigDecimal base = decimal(snapshot, "baseGrams");
        if (base == null || base.signum() <= 0) {
            throw new FoodApiException(HttpStatus.CONFLICT, "Historical quantity basis is unavailable; select a published food explicitly.");
        }
        BigDecimal kcal = decimal(snapshot, "calories"), protein = decimal(snapshot, "protein"),
                carbs = decimal(snapshot, "carbs"), fat = decimal(snapshot, "fat");
        if (kcal == null || protein == null || carbs == null || fat == null) return null;
        return new Nutrition(scale(kcal, grams, base), scale(protein, grams, base),
                scale(carbs, grams, base), scale(fat, grams, base));
    }
    private static BigDecimal scale(BigDecimal value, BigDecimal grams, BigDecimal base) {
        return value.multiply(grams).divide(base, 2, RoundingMode.HALF_UP);
    }
    public static boolean unverified(DiaryItem item) {
        return item.getNutritionSnapshot() == null ||
                !"VERIFIED".equals(String.valueOf(item.getNutritionSnapshot().get("quality")));
    }
}
