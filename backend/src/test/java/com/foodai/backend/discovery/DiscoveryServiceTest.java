package com.foodai.backend.discovery;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.datafoundation.DataModel;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.recommendation.RecommendationCatalog;
import com.foodai.backend.recommendation.RecommendationContract;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

class DiscoveryServiceTest {

    private static Food publishedFood(long id, String nameVi, String summary) {
        Food f = new Food();
        ReflectionTestUtils.setField(f, "id", id);
        ReflectionTestUtils.setField(f, "nameVi", nameVi);
        ReflectionTestUtils.setField(f, "ingredientsSummary", summary);
        ReflectionTestUtils.setField(f, "catalogStatus", Food.CatalogStatus.PUBLISHED);
        return f;
    }

    private static DataModel.Recipe recipe(String key, Long foodId, String title, String ingredientKey, BigDecimal qty) {
        return new DataModel.Recipe(
                key,
                foodId,
                title,
                BigDecimal.ONE,
                List.of(new DataModel.RecipeLine(ingredientKey, qty, DataModel.Unit.G)),
                List.of("Nấu chín"),
                new DataModel.Provenance("INTERNAL", key, "https://example.com", "CC0", true, Instant.now(), null)
        );
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerOf(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }

    @Test
    void dynamicCatalogDeduplicatesLinkedFoodAndRecipe() {
        FoodRepository foodRepo = mock(FoodRepository.class);
        Food pho = publishedFood(39L, "Phở bò", "Bánh phở, thịt bò");
        Food bunCha = publishedFood(25L, "Bún chả", null);
        when(foodRepo.findAll()).thenReturn(List.of(pho, bunCha));

        RecommendationCatalog recCat = region -> new RecommendationContract.Catalog(
                List.of(new RecommendationContract.Candidate(
                        1L, true,
                        recipe("rec-1", 39L, "Phở bò", "beef", BigDecimal.valueOf(150)),
                        java.util.Map.of("beef", new RecommendationContract.IngredientData(
                                new DataModel.Ingredient("beef", "Thịt bò", DataModel.FoodState.RAW,
                                        new DataModel.Provenance("LOCAL", "i1", "https://example.com", "CC0", true, Instant.now(), null)),
                                null,
                                new DataModel.Price(BigDecimal.valueOf(250000), BigDecimal.valueOf(1000), DataModel.Unit.G, "VND", "DN_PILOT", Instant.now(),
                                        new DataModel.Provenance("LOCAL", "p1", "https://example.com", "CC0", true, Instant.now(), null))
                        ))
                )),
                false
        );

        DiscoveryCatalogAdapter adapter = new DiscoveryCatalogAdapter(foodRepo, providerOf(recCat), null);
        List<DiscoveryCatalogAdapter.CatalogItem> items = adapter.loadDynamicCatalog("DN_PILOT");

        assertEquals(2, items.size());
        assertEquals("recipe:1", items.get(0).dish().dishKey());
        assertEquals(39L, items.get(0).dish().foodId());
        assertEquals(DiscoveryContract.IngredientCoverageStatus.COMPLETE, items.get(0).dish().ingredientCoverageStatus());
        assertEquals("food:25", items.get(1).dish().dishKey());
        assertEquals(DiscoveryContract.IngredientCoverageStatus.UNKNOWN, items.get(1).dish().ingredientCoverageStatus());
    }

    @Test
    void gachaExcludesIncompleteCoverageAndConflictingAllergensWhenUserHasAllergy() {
        FoodRepository foodRepo = mock(FoodRepository.class);
        Food standaloneFood = publishedFood(25L, "Bún chả", null); // UNKNOWN coverage
        when(foodRepo.findAll()).thenReturn(List.of(standaloneFood));

        RecommendationCatalog recCat = region -> new RecommendationContract.Catalog(
                List.of(
                        new RecommendationContract.Candidate(1L, true, recipe("rec-1", null, "Canh tôm rau dền", "shrimp", BigDecimal.valueOf(100)), java.util.Map.of()),
                        new RecommendationContract.Candidate(2L, true, recipe("rec-2", null, "Cơm gà luộc", "chicken", BigDecimal.valueOf(200)), java.util.Map.of())
                ),
                false
        );

        UserProfileRepository profileRepo = mock(UserProfileRepository.class);
        UserProfile profile = new UserProfile();
        ReflectionTestUtils.setField(profile, "allergyDeclarationStatus", UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
        when(profileRepo.findById(10L)).thenReturn(Optional.of(profile));

        UserAllergyRepository allergyRepo = mock(UserAllergyRepository.class);
        UserAllergy seafood = new UserAllergy();
        ReflectionTestUtils.setField(seafood, "allergenKey", "seafood");
        ReflectionTestUtils.setField(seafood, "allergenLabel", "Hải sản");
        when(allergyRepo.findByUserIdOrderByIdAsc(10L)).thenReturn(List.of(seafood));

        UserDietaryPreferenceRepository prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(10L)).thenReturn(List.of());

        DiscoveryService service = new DiscoveryService(
                new DiscoveryCatalogAdapter(foodRepo, providerOf(recCat), null),
                profileRepo,
                allergyRepo,
                prefRepo,
                new Random(1)
        );

        DiscoveryContract.GachaResponse res = service.spinGacha(10L, null);
        assertEquals(DiscoveryContract.GachaStatus.PICKED, res.status());
        assertEquals(1, res.poolSize());
        assertEquals("recipe:2", res.dish().dishKey());
        assertTrue(res.allergyContext().hasActiveAllergies());
    }

    @Test
    void gachaReturnsEmptyWithoutRelaxingAllergyWhenPoolIsEmpty() {
        FoodRepository foodRepo = mock(FoodRepository.class);
        when(foodRepo.findAll()).thenReturn(List.of(publishedFood(25L, "Bún chả", null))); // UNKNOWN

        RecommendationCatalog recCat = region -> new RecommendationContract.Catalog(
                List.of(new RecommendationContract.Candidate(1L, true, recipe("rec-1", null, "Canh tôm", "shrimp", BigDecimal.valueOf(100)), java.util.Map.of())),
                false
        );

        UserProfileRepository profileRepo = mock(UserProfileRepository.class);
        UserProfile profile = new UserProfile();
        ReflectionTestUtils.setField(profile, "allergyDeclarationStatus", UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
        when(profileRepo.findById(10L)).thenReturn(Optional.of(profile));

        UserAllergyRepository allergyRepo = mock(UserAllergyRepository.class);
        UserAllergy seafood = new UserAllergy();
        ReflectionTestUtils.setField(seafood, "allergenKey", "seafood");
        ReflectionTestUtils.setField(seafood, "allergenLabel", "Hải sản");
        when(allergyRepo.findByUserIdOrderByIdAsc(10L)).thenReturn(List.of(seafood));

        UserDietaryPreferenceRepository prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(10L)).thenReturn(List.of());

        DiscoveryService service = new DiscoveryService(
                new DiscoveryCatalogAdapter(foodRepo, providerOf(recCat), null),
                profileRepo,
                allergyRepo,
                prefRepo,
                new Random(1)
        );

        DiscoveryContract.GachaResponse res = service.spinGacha(10L, null);
        assertEquals(DiscoveryContract.GachaStatus.NO_ELIGIBLE_DISHES, res.status());
        assertEquals(0, res.poolSize());
        assertNull(res.dish());
    }

    @Test
    void gachaAvoidsImmediateRepeatUsingExcludeDishKeys() {
        FoodRepository foodRepo = mock(FoodRepository.class);
        when(foodRepo.findAll()).thenReturn(List.of());

        RecommendationCatalog recCat = region -> new RecommendationContract.Catalog(
                List.of(
                        new RecommendationContract.Candidate(1L, true, recipe("rec-1", null, "Phở bò", "beef", BigDecimal.valueOf(100)), java.util.Map.of()),
                        new RecommendationContract.Candidate(2L, true, recipe("rec-2", null, "Cơm gà", "chicken", BigDecimal.valueOf(100)), java.util.Map.of())
                ),
                false
        );

        UserProfileRepository profileRepo = mock(UserProfileRepository.class);
        when(profileRepo.findById(5L)).thenReturn(Optional.empty());
        UserAllergyRepository allergyRepo = mock(UserAllergyRepository.class);
        when(allergyRepo.findByUserIdOrderByIdAsc(5L)).thenReturn(List.of());
        UserDietaryPreferenceRepository prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(5L)).thenReturn(List.of());

        DiscoveryService service = new DiscoveryService(
                new DiscoveryCatalogAdapter(foodRepo, providerOf(recCat), null),
                profileRepo,
                allergyRepo,
                prefRepo,
                new Random(0)
        );

        DiscoveryContract.GachaResponse res = service.spinGacha(5L,
                new DiscoveryContract.GachaRequest(null, null, null, null, List.of("recipe:1")));
        assertEquals(DiscoveryContract.GachaStatus.PICKED, res.status());
        assertEquals("recipe:2", res.dish().dishKey());
        assertEquals(0, res.remainingUnseenCount());
    }

    @Test
    void hitlCookHomeRecipesPopulateDiscoveryAndGachaForAllergicUsersOnCleanInstall() {
        FoodRepository foodRepo = mock(FoodRepository.class);
        when(foodRepo.findAll()).thenReturn(List.of(publishedFood(15L, "Gỏi cuốn", null)));

        com.foodai.backend.recommendation.HitlCookHomeService hitlCookHome =
                new com.foodai.backend.recommendation.HitlCookHomeService(foodRepo, new tools.jackson.databind.ObjectMapper());

        DiscoveryCatalogAdapter adapter = new DiscoveryCatalogAdapter(foodRepo, null, null, providerOf(hitlCookHome));

        UserProfileRepository profileRepo = mock(UserProfileRepository.class);
        UserProfile profile = new UserProfile();
        ReflectionTestUtils.setField(profile, "allergyDeclarationStatus", UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
        when(profileRepo.findById(77L)).thenReturn(Optional.of(profile));

        UserAllergyRepository allergyRepo = mock(UserAllergyRepository.class);
        UserAllergy shellfish = new UserAllergy();
        ReflectionTestUtils.setField(shellfish, "allergenKey", "shellfish");
        ReflectionTestUtils.setField(shellfish, "allergenLabel", "Tôm / Cua / Sò");
        when(allergyRepo.findByUserIdOrderByIdAsc(77L)).thenReturn(List.of(shellfish));

        UserDietaryPreferenceRepository prefRepo = mock(UserDietaryPreferenceRepository.class);
        when(prefRepo.findByUserIdOrderByIdAsc(77L)).thenReturn(List.of());

        DiscoveryService service = new DiscoveryService(adapter, profileRepo, allergyRepo, prefRepo, new Random(42));

        DiscoveryContract.FeedResponse feed = service.getFeed(
                77L, null, DiscoveryContract.MealType.ALL, DiscoveryContract.Mode.COOK_HOME,
                null, BigDecimal.valueOf(80000), null, 0, 50);
        assertFalse(feed.items().isEmpty(), "Clean-room HITL cook-home recipes must populate Discovery feed");
        assertTrue(feed.items().stream().allMatch(DiscoveryContract.DiscoveryDish::cookHomeAvailable));
        assertTrue(feed.items().stream().noneMatch(d -> d.nameVi().toLowerCase(java.util.Locale.ROOT).contains("tôm")),
                "Shellfish recipes must be excluded for shellfish-allergic user");

        DiscoveryContract.GachaResponse gacha = service.spinGacha(
                77L, new DiscoveryContract.GachaRequest(null, DiscoveryContract.Mode.ALL, null, List.of(), List.of()));
        assertEquals(DiscoveryContract.GachaStatus.PICKED, gacha.status());
        assertNotNull(gacha.dish());
        assertFalse(gacha.dish().nameVi().toLowerCase(java.util.Locale.ROOT).contains("tôm"));
    }
}
