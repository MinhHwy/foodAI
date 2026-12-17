package com.foodai.backend.recommendation;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

class RecommendationServiceTest {
    @Test void featureOffRejectsOptInBeforeCatalogRead(){
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var catalog=mock(RecommendationCatalog.class);var engine=new RecommendationEngine(Clock.fixed(RecommendationPricingTest.NOW,ZoneOffset.UTC),Duration.ofDays(7),factory.getValidator());
            var service=new RecommendationService(catalog,engine,factory.getValidator());
            var req=new Request(new java.math.BigDecimal("10000"),2,1,"QA_REGION",1,Set.of(),Set.of(),true,PricingMode.PRICE_AWARE_V1);
            assertEquals(503,assertThrows(RecommendationController.Failure.class,()->service.recommend(req)).status);verifyNoInteractions(catalog);
        }
    }
    @Test void singleInstantIsSharedAcrossCatalogAndResponse(){
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var catalog=mock(RecommendationCatalog.class);var engine=new RecommendationEngine(Clock.fixed(RecommendationPricingTest.NOW,ZoneOffset.UTC),Duration.ofDays(7),factory.getValidator());
            when(catalog.load("QA_REGION",PricingMode.PRICE_AWARE_V1,RecommendationPricingTest.NOW)).thenReturn(new Catalog(List.of(),false));
            var req=new Request(new java.math.BigDecimal("10000"),2,1,"QA_REGION",1,Set.of(),Set.of(),true,PricingMode.PRICE_AWARE_V1);
            var r=new RecommendationService(catalog,engine,factory.getValidator(),true).recommend(req);
            assertEquals(RecommendationPricingTest.NOW,r.pricing().evaluatedAt());assertEquals("REC04_V1",r.pricingVersion());assertEquals("UNKNOWN",r.pricing().menuCost().status());
            verify(catalog).load("QA_REGION",PricingMode.PRICE_AWARE_V1,RecommendationPricingTest.NOW);verifyNoMoreInteractions(catalog);
        }
    }

    @Test void vegetarianUserExcludesMeatDishesInMenuRecommendation() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var now = RecommendationPricingTest.NOW;
            var source = new com.foodai.backend.datafoundation.DataModel.Provenance("QA", "qa", "https://example.invalid/qa", "QA_ONLY", true, now, now);
            var ingVeg = new com.foodai.backend.datafoundation.DataModel.Ingredient("ing-veg", "Cà rốt", com.foodai.backend.datafoundation.DataModel.FoodState.RAW, source, List.of("NONE"), com.foodai.backend.datafoundation.DataModel.AllergenStatus.VERIFIED_TAGGED);
            var ingMeat = new com.foodai.backend.datafoundation.DataModel.Ingredient("ing-meat", "Thịt heo", com.foodai.backend.datafoundation.DataModel.FoodState.RAW, source, List.of("NONE"), com.foodai.backend.datafoundation.DataModel.AllergenStatus.VERIFIED_TAGGED);
            var nut = new com.foodai.backend.datafoundation.DataModel.Nutrition(new java.math.BigDecimal("150"), new java.math.BigDecimal("10"), new java.math.BigDecimal("5"), new java.math.BigDecimal("15"), com.foodai.backend.datafoundation.DataModel.FoodState.RAW, "LEGACY", source);
            var vegRecipe = new com.foodai.backend.datafoundation.DataModel.Recipe("veg-1", 100L, "Cà rốt xào nấm mỡ", java.math.BigDecimal.ONE,
                    List.of(new com.foodai.backend.datafoundation.DataModel.RecipeLine("ing-veg", new java.math.BigDecimal("200"), com.foodai.backend.datafoundation.DataModel.Unit.G)), List.of("Xào"), source);
            var meatRecipe = new com.foodai.backend.datafoundation.DataModel.Recipe("meat-1", 101L, "Thăn heo rim gừng", java.math.BigDecimal.ONE,
                    List.of(new com.foodai.backend.datafoundation.DataModel.RecipeLine("ing-meat", new java.math.BigDecimal("200"), com.foodai.backend.datafoundation.DataModel.Unit.G)), List.of("Rim"), source);
            var vegCand = new Candidate(1L, true, vegRecipe, Map.of("ing-veg", new IngredientData(ingVeg, nut, null)));
            var meatCand = new Candidate(2L, true, meatRecipe, Map.of("ing-meat", new IngredientData(ingMeat, nut, null)));

            var catalog = mock(RecommendationCatalog.class);
            when(catalog.load("QA_REGION", PricingMode.PRICE_AWARE_V1, now)).thenReturn(new Catalog(List.of(vegCand, meatCand), false));
            var allergyRepo = mock(com.foodai.backend.repository.UserAllergyRepository.class);
            when(allergyRepo.findByUserIdOrderByIdAsc(9L)).thenReturn(List.of());
            var prefRepo = mock(com.foodai.backend.repository.UserDietaryPreferenceRepository.class);
            when(prefRepo.findByUserIdOrderByIdAsc(9L)).thenReturn(List.of(new com.foodai.backend.entity.UserDietaryPreference(new com.foodai.backend.entity.User(), "vegetarian", "Ăn chay")));
            var profileRepo = mock(com.foodai.backend.repository.UserProfileRepository.class);
            when(profileRepo.findById(9L)).thenReturn(Optional.empty());

            var engine = new RecommendationEngine(Clock.fixed(now, ZoneOffset.UTC), Duration.ofDays(7), factory.getValidator());
            var service = new RecommendationService(catalog, engine, factory.getValidator(), true, null, allergyRepo, prefRepo, profileRepo);
            var req = new Request(new java.math.BigDecimal("100000"), 1, 1, "QA_REGION", 1, Set.of(), Set.of(), true, PricingMode.PRICE_AWARE_V1);
            var res = service.recommend(req, 9L);

            assertEquals("UNVERIFIED_COST", res.status());
            assertEquals(1, res.meals().get(0).dishes().size());
            assertEquals("Cà rốt xào nấm mỡ", res.meals().get(0).dishes().get(0).title());
        }
    }
}
