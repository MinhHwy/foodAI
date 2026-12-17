package com.foodai.backend.recommendation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.foodai.backend.entity.Food;
import com.foodai.backend.repository.FoodRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class HitlCookHomeServiceTest {

    private FoodRepository foodRepository;
    private HitlCookHomeService service;

    @BeforeEach
    void setUp() {
        foodRepository = mock(FoodRepository.class);
        service = new HitlCookHomeService(foodRepository, new ObjectMapper());
    }

    @Test
    void catalogLoads30ExistingWorkspaceRecipesAndReportsZeroOf20YoloFoodsHonesty() {
        HitlCookHomeService.CatalogResponse cat = service.catalog();
        assertEquals(30, cat.homeCookedRecipesCount());
        assertEquals(30, cat.recipes().size());
        assertEquals(0, cat.yoloBaseFoodsCovered());
        assertEquals(20, cat.yoloBaseFoodsTotal());
        assertEquals("DN_PILOT", cat.priceRegionDefault());
        assertTrue(cat.recipes().stream().allMatch(r -> r.stepCount() > 0 && r.ingredientCount() > 0));
        assertTrue(cat.recipes().stream().noneMatch(HitlCookHomeService.CatalogSummaryItem::allergenSafetyVerified));
    }

    @Test
    void dishScalesServingsSubtractsPantryAndCalculatesEstimatedCostWithoutZeroingUnknownPrices() {
        // Recipe 1: Cải mèo luộc (2 servings, 300g data03-hmong-mustard-greens + water/salt)
        CookHomeDishContract.Request req4People = new CookHomeDishContract.Request(
                null, 1L, 4, "DN_PILOT",
                List.of(new CookHomeDishContract.PantryItem("data03-hmong-mustard-greens", new BigDecimal("200"), "G")),
                true);

        CookHomeDishContract.Response res = service.dish(1L, req4People);
        assertEquals(1L, res.recipeId());
        assertEquals(4, res.servings());
        assertFalse(res.steps().isEmpty());
        assertFalse(res.ingredients().isEmpty());

        CookHomeDishContract.IngredientLine greens = res.ingredients().stream()
                .filter(i -> "data03-hmong-mustard-greens".equals(i.ingredientKey()))
                .findFirst().orElseThrow();
        // 300g for 2 servings -> 600g for 4 servings; 200g in pantry -> 400g to buy
        assertEquals(0, new BigDecimal("600.00").compareTo(greens.requiredQuantity()));
        assertEquals(0, new BigDecimal("200.00").compareTo(greens.inPantryQuantity()));
        assertEquals(0, new BigDecimal("400.00").compareTo(greens.toBuyQuantity()));
        assertEquals("ESTIMATED", greens.estimatedCostVnd().status());
        assertNotNull(greens.estimatedCostVnd().lower());
        assertTrue(greens.estimatedCostVnd().lower().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    void dishForUnsupportedYoloBaseFoodReturnsHonestUnavailableInsteadOf503() {
        Food pho = new Food();
        pho.setNameVi("Phở bò");
        when(foodRepository.findById(22L)).thenReturn(Optional.of(pho));

        CookHomeDishContract.Response res = service.dish(1L,
                new CookHomeDishContract.Request(22L, null, 2, null, List.of(), false));

        assertEquals(22L, res.foodId());
        assertNull(res.recipeId());
        assertTrue(res.ingredients().isEmpty());
        assertTrue(res.steps().isEmpty());
        assertEquals("UNKNOWN", res.shoppingSummary().estimatedTotalCostVnd().status());
        assertNull(res.shoppingSummary().estimatedTotalCostVnd().lower());
        assertTrue(res.notices().contains("RECIPE_UNAVAILABLE_FOR_BASE_FOOD"));
    }
}
