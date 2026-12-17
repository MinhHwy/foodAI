package com.foodai.backend.datafoundation;

import static com.foodai.backend.datafoundation.DataModel.*;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic oracles only; food identity and patient data are not inferred. */
class DataAlgorithmNutritionTest {
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private static BigDecimal b(String value) { return new BigDecimal(value); }
    private static Provenance source() {
        return new Provenance("TEST_ONLY", "synthetic-1", "https://example.invalid/test-only", "TEST_ONLY", true, NOW, NOW);
    }
    private static Nutrition nutrition(BigDecimal kcal) {
        return new Nutrition(kcal, b("10"), b("5"), b("20"), FoodState.RAW, "TEST_ONLY", source());
    }
    private static RecipeCalculator.Input line(String quantity, Unit unit, FoodState state,
                                               RecipeCalculator.Conversion conversion, Nutrition nutrition) {
        return new RecipeCalculator.Input(b(quantity), unit, state, conversion, nutrition, null);
    }
    private static RecipeCalculator.Result calculate(List<RecipeCalculator.Input> lines, String servings) {
        return new RecipeCalculator().calculate(lines, b(servings), "TEST_REGION", NOW, Duration.ofDays(7));
    }

    @Test void totalsAndPortionsUseRawIngredientMassNotCookedDishWeight() {
        var result = calculate(List.of(line("250", Unit.G, FoodState.RAW, null, nutrition(b("100")))), "2");
        assertEquals(b("250.00"), result.metrics().get("kcal").total());
        assertEquals(b("125.00"), result.metrics().get("kcal").perServing());
        assertEquals(b("12.50"), result.metrics().get("proteinG").perServing());
        assertEquals("INGREDIENT_ESTIMATE_NOT_MEASURED_COOKED_RECIPE", result.basis());
    }

    @Test void scalingRecipeForOneTwoFourTwentyPeopleKeepsPerServingNutrition() {
        for (int people : List.of(1, 2, 4, 20)) {
            var result = calculate(List.of(line(Integer.toString(125 * people), Unit.G, FoodState.RAW,
                    null, nutrition(b("100")))), Integer.toString(people));
            assertEquals(b("125.00"), result.metrics().get("kcal").perServing());
            assertEquals(b("125").multiply(BigDecimal.valueOf(people)).setScale(2), result.metrics().get("kcal").total());
        }
    }

    @Test void missingKcalDoesNotFabricateAtwaterEnergyOrDiscardKnownProtein() {
        var result = calculate(List.of(line("100", Unit.G, FoodState.RAW, null, nutrition(null))), "1");
        assertNull(result.metrics().get("kcal").total());
        assertEquals(b("10.00"), result.metrics().get("proteinG").total());
        assertEquals(RecipeCalculator.Coverage.UNKNOWN, result.metrics().get("kcal").status());
    }

    @Test void missingIngredientKeepsKnownSubtotalButFullTotalIsNull() {
        var result = calculate(List.of(line("100", Unit.G, FoodState.RAW, null, nutrition(b("100"))),
                line("100", Unit.G, FoodState.RAW, null, null)), "2");
        var metric = result.metrics().get("kcal");
        assertEquals(RecipeCalculator.Coverage.PARTIAL, metric.status());
        assertNull(metric.total());
        assertNull(metric.perServing());
        assertEquals(b("100.00"), metric.knownSubtotal());
    }

    @Test void rawCookedAndUnknownStateDoNotSubstituteForEachOther() {
        for (FoodState state : List.of(FoodState.COOKED, FoodState.UNKNOWN)) {
            var result = calculate(List.of(line("100", Unit.G, state, null, nutrition(b("100")))), "1");
            assertNull(result.metrics().get("kcal").total());
        }
    }

    @Test void volumeAndPieceRequireExplicitSourcedMassFactor() {
        for (Unit unit : List.of(Unit.ML, Unit.L, Unit.PIECE)) {
            assertNull(calculate(List.of(line("2", unit, FoodState.RAW, null, nutrition(b("100")))), "1")
                    .metrics().get("kcal").total());
        }
        var sourced = new RecipeCalculator.Conversion(b("50"), source());
        assertEquals(b("100.00"), calculate(List.of(line("2", Unit.PIECE, FoodState.RAW, sourced, nutrition(b("100")))), "1")
                .metrics().get("kcal").total());
        assertThrows(IllegalArgumentException.class, () -> new RecipeCalculator.Conversion(b("0"), source()));
    }

    @Test void gramAndKilogramAreEquivalentWithoutDensityGuess() {
        var grams = calculate(List.of(line("1000", Unit.G, FoodState.RAW, null, nutrition(b("100")))), "2");
        var kilograms = calculate(List.of(line("1", Unit.KG, FoodState.RAW, null, nutrition(b("100")))), "2");
        assertEquals(grams.metrics(), kilograms.metrics());
    }

    @Test void zeroIsKnownOnlyWhenExplicitInTheReference() {
        assertEquals(b("0.00"), calculate(List.of(line("100", Unit.G, FoodState.RAW, null, nutrition(b("0")))), "1")
                .metrics().get("kcal").total());
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(), "0"));
        assertThrows(IllegalArgumentException.class, () -> calculate(List.of(line("-1", Unit.G, FoodState.RAW, null, nutrition(b("100")))), "1"));
    }
}
