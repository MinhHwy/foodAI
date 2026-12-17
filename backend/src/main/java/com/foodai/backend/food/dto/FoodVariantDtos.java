package com.foodai.backend.food.dto;

import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import java.math.BigDecimal;
import java.util.List;

/** Read models for GET /api/v1/foods/{foodId}/variants and related catalog endpoints. */
public final class FoodVariantDtos {
    private FoodVariantDtos() {}

    public record Portion(Long id, FoodPortion.PortionKey portionKey, String labelVi, String servingUnit,
                          BigDecimal grams, FoodPortion.WeightBasis weightBasis, String basisNote,
                          boolean variantSpecific) {
        public static Portion from(FoodPortion p) {
            return new Portion(p.getId(), p.getPortionKey(), p.getLabelVi(), p.getServingUnit(), p.getGrams(),
                    p.getWeightBasis(), p.getBasisNote(), p.getVariant() != null);
        }
    }

    /**
     * Nutrition values are exposed only when the variant really has them; PENDING and "other"
     * variants return null values plus nutritionStatus=PENDING (never zero).
     */
    public record Variant(Long id, Long foodId, String variantKey, String nameVi, List<String> aliases,
                          boolean other, int displayOrder, boolean active, Food.NutritionStatus nutritionStatus,
                          BigDecimal caloriesPer100gKcal, BigDecimal proteinPer100gG, BigDecimal carbsPer100gG,
                          BigDecimal fatPer100gG, Food.DataQuality dataQuality,
                          FoodVariant.EstimationMethod estimationMethod,
                          FoodVariant.VerificationStatus verificationStatus, String nutritionSource,
                          List<Portion> portions) {
        public static Variant from(FoodVariant v, List<Portion> portions) {
            boolean has = v.hasNutrition();
            return new Variant(v.getId(), v.getFood().getId(), v.getVariantKey(), v.getNameVi(),
                    v.getAliasesVi() == null ? List.of() : v.getAliasesVi(), v.isOther(), v.getDisplayOrder(),
                    v.isActive(), has ? Food.NutritionStatus.AVAILABLE : Food.NutritionStatus.PENDING,
                    has ? v.getCaloriesPer100gKcal() : null, has ? v.getProteinPer100gG() : null,
                    has ? v.getCarbsPer100gG() : null, has ? v.getFatPer100gG() : null,
                    has ? v.getDataQuality() : null, has ? v.getEstimationMethod() : null,
                    v.getVerificationStatus(), has ? v.getNutritionSource() : null, portions);
        }
    }

    public record Catalog(Long foodId, String foodNameVi, Food.NutritionStatus baseNutritionStatus,
                          List<Portion> foodPortions, List<Variant> variants) {}

    public record SearchHit(Long variantId, String variantKey, String variantNameVi, boolean other,
                            Food.NutritionStatus nutritionStatus, Long foodId, String foodNameVi) {
        public static SearchHit from(FoodVariant v) {
            return new SearchHit(v.getId(), v.getVariantKey(), v.getNameVi(), v.isOther(),
                    v.hasNutrition() ? Food.NutritionStatus.AVAILABLE : Food.NutritionStatus.PENDING,
                    v.getFood().getId(), v.getFood().getNameVi());
        }
    }
}
