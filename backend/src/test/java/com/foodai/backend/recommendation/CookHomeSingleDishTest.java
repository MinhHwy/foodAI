package com.foodai.backend.recommendation;

import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.Verification;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    @Test
    void addsAllergyWarningAndUnverifiedDisclaimerForAllergicUser() {
        var source = new Provenance("QA", "qa", "https://example.invalid/qa", "QA_ONLY", true, NOW, NOW);
        var ing = new Ingredient("qa-shrimp", "Tôm tươi", FoodState.RAW, source);
        var recipe = new Recipe("qa-2", 13L, "Canh chua tôm", new BigDecimal("2"),
                List.of(new RecipeLine("qa-shrimp", new BigDecimal("200"), Unit.G)),
                List.of("Nấu canh."), source);
        var candidate = new Candidate(9L, true, recipe, Map.of("qa-shrimp", new IngredientData(ing, null, null)));

        var adapter = mock(CookHomeCatalogAdapter.class);
        var identity = new CookHomeCatalogAdapter.Identity(43L, "qa-shrimp", "RAW");
        when(adapter.load(any(), any())).thenReturn(new CookHomeCatalogAdapter.Snapshot(
                new Catalog(List.of(candidate), false), Map.of("qa-shrimp", identity), Map.of(43L, identity)));

        var user = new User();
        var profile = new UserProfile();
        profile.setAllergyDeclarationStatus(UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
        var profileRepo = mock(UserProfileRepository.class);
        when(profileRepo.findById(5L)).thenReturn(Optional.of(profile));
        var allergyRepo = mock(UserAllergyRepository.class);
        when(allergyRepo.findByUserIdOrderByIdAsc(5L)).thenReturn(List.of(new UserAllergy(user, "seafood", "Hải sản")));

        var service = new CookHomeService(adapter, new CookHomePriceCatalog("QA", List.of()), allergyRepo, profileRepo, Clock.fixed(NOW, ZoneOffset.UTC));
        var res = service.dish(5L, new CookHomeDishContract.Request(13L, 9L, 1, "VN", List.of(), true));

        assertTrue(res.notices().stream().anyMatch(n -> n.contains("CẢNH BÁO DỊ ỨNG")));
        assertTrue(res.notices().stream().anyMatch(n -> n.contains("không cam kết")));
    }
}
