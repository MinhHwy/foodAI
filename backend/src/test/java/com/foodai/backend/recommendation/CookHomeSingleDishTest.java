package com.foodai.backend.recommendation;

import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.Verification;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CookHomeSingleDishTest {
    private static final Instant NOW = Instant.parse("2026-12-01T05:00:00Z");

    @Test
    void returnsRecipeWithPantryDiffAndShoppingSummary() {
        var source = new Provenance("QA", "qa", "https://example.invalid/qa", "QA_ONLY", true, NOW, NOW);
        var ing = new Ingredient("qa-rice", "Gạo tẻ", FoodState.RAW, source);
        var recipe = new Recipe("qa-1", 12L, "Cơm gà", new BigDecimal("2"),
                List.of(new RecipeLine("qa-rice", new BigDecimal("200"), Unit.G)),
                List.of("Vo gạo và nấu cơm."), source);
        var candidate = new Candidate(8L, true, recipe, Map.of("qa-rice", new IngredientData(ing, null, null)));

        var adapter = mock(CookHomeCatalogAdapter.class);
        var identity = new CookHomeCatalogAdapter.Identity(42L, "qa-rice", "RAW");
        when(adapter.load(any(), any())).thenReturn(new CookHomeCatalogAdapter.Snapshot(
                new Catalog(List.of(candidate), false), Map.of("qa-rice", identity), Map.of(42L, identity)));

        var src = new CookHomePriceCatalog.Source("ESTIMATION", "QA", null, null, "QA_ONLY", false, null, NOW);
        var quote = new CookHomePriceCatalog.Quote(42L, "qa-rice", "RAW", CookHomeCostCalculator.Unit.G,
                new BigDecimal("100"), new CookHomeCostCalculator.Range(new BigDecimal("3000"), new BigDecimal("3500"), new BigDecimal("4000")),
                "VN", "PURCHASE_MASS_ESTIMATE", "DOCUMENTED_ESTIMATE", Verification.VERIFIED, "LOW",
                NOW, NOW.plusSeconds(3600), List.of(src), new BigDecimal("500"), "STAPLES");

        var service = new CookHomeService(adapter, new CookHomePriceCatalog("QA", List.of(quote)), Clock.fixed(NOW, ZoneOffset.UTC));
        var req = new CookHomeDishContract.Request(12L, 8L, 2, "VN",
                List.of(new CookHomeDishContract.PantryItem("qa-rice", new BigDecimal("50"), "g")), false);

        var res = service.dish(req);
        assertEquals("COOK_HOME_DISH_V1", res.handoffVersion());
        assertEquals(8L, res.recipeId());
        assertEquals(12L, res.foodId());
        assertEquals(1, res.ingredients().size());
        assertEquals(new BigDecimal("200"), res.ingredients().get(0).requiredQuantity());
        assertEquals(new BigDecimal("50"), res.ingredients().get(0).inPantryQuantity());
        assertEquals(new BigDecimal("150"), res.ingredients().get(0).toBuyQuantity());
        assertEquals(1, res.shoppingSummary().totalItemsToBuy());
        assertEquals(1, res.steps().size());
    }

    @Test
    void throws404WhenRecipeNotFound() {
        var adapter = mock(CookHomeCatalogAdapter.class);
        when(adapter.load(any(), any())).thenReturn(new CookHomeCatalogAdapter.Snapshot(
                new Catalog(List.of(), false), Map.of(), Map.of()));
        var service = new CookHomeService(adapter, new CookHomePriceCatalog("QA", List.of()), Clock.fixed(NOW, ZoneOffset.UTC));

        var ex = assertThrows(RecommendationController.Failure.class,
                () -> service.dish(new CookHomeDishContract.Request(999L, null, 1, null, null, null)));
        assertEquals(404, ex.status);
        assertEquals("DISH_RECIPE_NOT_FOUND", ex.code);
    }
}
