package com.foodai.backend.service;

import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Single authority for the Human-in-the-loop selection: base food + user-confirmed variant +
 * portion/grams -> authoritative nutrition. Used by the nutrition preview API, recognition
 * review and diary persistence so that every path applies identical validation and rounding.
 *
 * Rules (owner-approved HITL architecture, 2026-12-15):
 *  - a variant must be active and belong to the selected base food (otherwise 400);
 *  - a custom variant name is accepted only together with the food's "other" variant;
 *  - "other" / PENDING variants never borrow nutrition from another variant or the base food;
 *  - grams come either from the user (USER_ENTERED) or from a portion definition
 *    (PORTION_ESTIMATE = portion grams x quantity), never both in one request;
 *  - values = per100 x grams / 100, BigDecimal HALF_UP to 2 decimals (same as NutritionCalculator).
 */
@Component
public class CatalogSelectionResolver {
    public static final BigDecimal MAX_ITEM_GRAMS = new BigDecimal("5000");
    public static final BigDecimal MAX_QUANTITY = new BigDecimal("20");
    public static final int MAX_CUSTOM_NAME = 120;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public enum WeightSource { USER_ENTERED, PORTION_ESTIMATE, AI_ESTIMATE, LEGACY_MULTIPLIER, UNKNOWN }

    public record Selection(Food food, FoodVariant variant, String customVariantName, FoodPortion portion,
                            BigDecimal quantity, BigDecimal grams, WeightSource weightSource,
                            BigDecimal referencePortionGrams) {
        public String displayName() {
            if (variant == null) return food.getNameVi();
            if (variant.isOther() && customVariantName != null) {
                String name = food.getNameVi() + " – " + customVariantName + " (tự nhập)";
                return name.length() <= 200 ? name : name.substring(0, 200);
            }
            return variant.getNameVi();
        }
        public boolean customVariant() { return variant != null && variant.isOther(); }
        public BigDecimal portionMultiplier() {
            if (grams == null || referencePortionGrams == null || referencePortionGrams.signum() <= 0) return null;
            BigDecimal ratio = grams.divide(referencePortionGrams, 3, RoundingMode.HALF_UP);
            return ratio.signum() > 0 ? ratio : null;
        }
    }

    private final FoodVariantRepository variants;
    private final FoodPortionRepository portions;

    public CatalogSelectionResolver(FoodVariantRepository variants, FoodPortionRepository portions) {
        this.variants = variants;
        this.portions = portions;
    }

    /** Resolves and validates a selection. consumedGrams and portionKey are mutually exclusive. */
    public Selection select(Food food, Long variantId, String customVariantName, String portionKey,
                            BigDecimal quantity, BigDecimal consumedGrams) {
        if (food == null) throw bad("Món ăn không tồn tại.");
        if (food.getCatalogStatus() != Food.CatalogStatus.PUBLISHED) throw bad("Chỉ có thể chọn món đã được xuất bản.");
        FoodVariant variant = null;
        if (variantId != null) {
            variant = variants.findById(variantId).orElseThrow(() -> bad("Biến thể không tồn tại."));
            if (!variant.belongsTo(food)) throw bad("Biến thể không thuộc món ăn đã chọn.");
            if (!variant.isActive()) throw bad("Biến thể này đã ngừng sử dụng.");
        }
        String custom = normalizeCustomName(customVariantName);
        if (custom != null && (variant == null || !variant.isOther())) {
            throw bad("Tên biến thể tự nhập chỉ dùng với lựa chọn \"Khác\".");
        }
        if (consumedGrams != null && portionKey != null && !portionKey.isBlank()) {
            throw bad("Chỉ chọn khẩu phần hoặc nhập số gram, không đồng thời cả hai.");
        }
        if (quantity != null && (quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0)) {
            throw bad("Số lượng khẩu phần phải lớn hơn 0 và không quá 20.");
        }
        List<FoodPortion> available = portionsFor(food, variant);
        BigDecimal reference = available.stream().filter(p -> p.getPortionKey() == FoodPortion.PortionKey.MEDIUM)
                .map(FoodPortion::getGrams).findFirst().orElse(food.getStandardServingGrams());
        if (consumedGrams != null) {
            return new Selection(food, variant, custom, null, null, validGrams(consumedGrams),
                    WeightSource.USER_ENTERED, reference);
        }
        if (portionKey != null && !portionKey.isBlank()) {
            FoodPortion.PortionKey key = parsePortionKey(portionKey);
            FoodPortion portion = available.stream().filter(p -> p.getPortionKey() == key).findFirst()
                    .orElseThrow(() -> bad("Khẩu phần không có sẵn cho món/biến thể đã chọn."));
            BigDecimal qty = quantity == null ? BigDecimal.ONE : quantity;
            BigDecimal grams = validGrams(portion.getGrams().multiply(qty).setScale(2, RoundingMode.HALF_UP));
            return new Selection(food, variant, custom, portion, qty, grams, WeightSource.PORTION_ESTIMATE, reference);
        }
        return new Selection(food, variant, custom, null, null, null, WeightSource.UNKNOWN, reference);
    }

    /** Variant-specific portions win; otherwise the food-level portions apply. */
    public List<FoodPortion> portionsFor(Food food, FoodVariant variant) {
        if (variant != null && variant.getId() != null) {
            List<FoodPortion> specific = portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(variant.getId());
            if (!specific.isEmpty()) return specific;
        }
        return food.getId() == null ? List.of() :
                portions.findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(food.getId());
    }

    public Optional<FoodVariant> findVariant(Long id) {
        return id == null ? Optional.empty() : variants.findById(id);
    }

    /** Authoritative nutrition or null when quantity or per-100 g data is unavailable. */
    public DiaryResponse.Nutrition nutrition(Selection s) {
        if (s.grams() == null) return null;
        Per100 per100 = per100(s);
        if (per100 == null) return null;
        return new DiaryResponse.Nutrition(scale(per100.kcal, s.grams()), scale(per100.protein, s.grams()),
                scale(per100.carbs, s.grams()), scale(per100.fat, s.grams()));
    }

    public List<String> missingReasons(Selection s) {
        List<String> reasons = new ArrayList<>();
        if (s.grams() == null) reasons.add("QUANTITY_UNKNOWN");
        if (s.customVariant()) reasons.add("CUSTOM_VARIANT");
        if (per100(s) == null) reasons.add("NUTRITION_PENDING");
        return reasons;
    }

    public Food.DataQuality quality(Selection s) {
        if (s.variant() != null) return s.variant().hasNutrition() ? s.variant().getDataQuality() : null;
        return s.food().hasNutrition() ? s.food().getDataQuality() : null;
    }

    /** Frozen calculation basis stored in diary_items.nutrition_snapshot (version 2). */
    public Map<String, Object> snapshot(Selection s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", 2);
        m.put("basis", "PER_100G");
        m.put("baseGrams", ONE_HUNDRED);
        m.put("foodId", s.food().getId());
        m.put("foodName", s.food().getNameVi());
        FoodVariant v = s.variant();
        m.put("variantId", v == null ? null : v.getId());
        m.put("variantKey", v == null ? null : v.getVariantKey());
        m.put("variantName", v == null ? null : v.getNameVi());
        m.put("isOtherVariant", v != null && v.isOther());
        m.put("customVariantName", s.customVariantName());
        m.put("portionKey", s.portion() == null ? null : s.portion().getPortionKey().name());
        m.put("portionLabel", s.portion() == null ? null : s.portion().getLabelVi());
        m.put("portionGrams", s.portion() == null ? null : s.portion().getGrams());
        m.put("quantity", s.quantity());
        m.put("weightSource", s.weightSource().name());
        m.put("standardServingGrams", s.referencePortionGrams());
        Per100 per100 = per100(s);
        if (v != null) {
            m.put("nutritionStatus", per100 == null ? Food.NutritionStatus.PENDING : Food.NutritionStatus.AVAILABLE);
            m.put("quality", per100 == null ? null : v.getDataQuality());
            m.put("verification", v.getVerificationStatus());
            m.put("estimationMethod", v.getEstimationMethod());
            m.put("source", per100 == null ? null : v.getNutritionSource());
        } else {
            m.put("nutritionStatus", s.food().getNutritionStatus());
            m.put("quality", s.food().getDataQuality());
            m.put("source", s.food().getNutritionSource());
        }
        if (per100 != null) {
            m.put("calories", per100.kcal);
            m.put("protein", per100.protein);
            m.put("carbs", per100.carbs);
            m.put("fat", per100.fat);
        }
        return m;
    }

    private record Per100(BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {}

    private static Per100 per100(Selection s) {
        FoodVariant v = s.variant();
        if (v != null) {
            return v.hasNutrition() ? new Per100(v.getCaloriesPer100gKcal(), v.getProteinPer100gG(),
                    v.getCarbsPer100gG(), v.getFatPer100gG()) : null;
        }
        Food f = s.food();
        return f.hasNutrition() ? new Per100(f.getCaloriesPer100gKcal(), f.getProteinPer100gG(),
                f.getCarbsPer100gG(), f.getFatPer100gG()) : null;
    }

    static BigDecimal scale(BigDecimal per100, BigDecimal grams) {
        return per100.multiply(grams).divide(ONE_HUNDRED, 6, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP);
    }

    static String normalizeCustomName(String raw) {
        if (raw == null) return null;
        String name = raw.strip().replaceAll("\\s+", " ");
        if (name.isEmpty()) return null;
        if (name.length() > MAX_CUSTOM_NAME) throw bad("Tên biến thể tự nhập tối đa 120 ký tự.");
        if (name.chars().anyMatch(Character::isISOControl)) throw bad("Tên biến thể chứa ký tự không hợp lệ.");
        return name;
    }

    static FoodPortion.PortionKey parsePortionKey(String raw) {
        try {
            return FoodPortion.PortionKey.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw bad("Khẩu phần phải là SMALL, MEDIUM hoặc LARGE.");
        }
    }

    static BigDecimal validGrams(BigDecimal grams) {
        if (grams == null) throw bad("Vui lòng nhập khối lượng.");
        if (grams.compareTo(NutritionCalculator.MIN_ITEM_GRAMS) < 0)
            throw bad("Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
        if (grams.compareTo(NutritionCalculator.MAX_ITEM_GRAMS) > 0)
            throw bad("Khối lượng không được vượt quá 5.000 g.");
        BigDecimal scaled = grams.setScale(2, RoundingMode.HALF_UP);
        if (scaled.compareTo(NutritionCalculator.MIN_ITEM_GRAMS) < 0)
            throw bad("Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
        if (scaled.compareTo(NutritionCalculator.MAX_ITEM_GRAMS) > 0)
            throw bad("Khối lượng không được vượt quá 5.000 g.");
        return scaled;
    }

    private static FoodApiException bad(String message) {
        return new FoodApiException(HttpStatus.BAD_REQUEST, message);
    }
}
