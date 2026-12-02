package com.foodai.backend.recommendation;

import com.foodai.backend.datafoundation.DataModel;
import com.foodai.backend.datafoundation.RecipeCalculator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/** Documented density conversions for liquid ingredients used in ML/L units. */
public final class DataAlgorithmConversions {
    private static final DataModel.Provenance LIQUID_DENSITY_PROVENANCE = new DataModel.Provenance(
            "USDA_FDC_SR_LEGACY_AND_FAO_DENSITY",
            "WATER_1.0_OIL_0.92_VINEGAR_1.01",
            "https://fdc.nal.usda.gov/",
            "CC0-1.0",
            true,
            Instant.parse("2018-04-01T00:00:00Z"),
            Instant.parse("2026-12-02T00:00:00Z")
    );

    private static final Map<String, BigDecimal> GRAMS_PER_ML = Map.of(
            "data03-water", new BigDecimal("1.000"),
            "data03b-cooking-oil", new BigDecimal("0.920"),
            "data03b-rice-vinegar", new BigDecimal("1.010")
    );

    private DataAlgorithmConversions() {}

    public static BigDecimal gramsPerMl(String ingredientKey) {
        return ingredientKey == null ? null : GRAMS_PER_ML.get(ingredientKey);
    }

    public static RecipeCalculator.Conversion forIngredient(String ingredientKey, DataModel.Unit unit) {
        if (ingredientKey == null || unit == null) return null;
        if (unit != DataModel.Unit.ML && unit != DataModel.Unit.L) return null;
        BigDecimal perMl = GRAMS_PER_ML.get(ingredientKey);
        if (perMl == null) return null;
        BigDecimal gramsPerUnit = unit == DataModel.Unit.L ? perMl.multiply(new BigDecimal("1000")) : perMl;
        return new RecipeCalculator.Conversion(gramsPerUnit, LIQUID_DENSITY_PROVENANCE);
    }
}
