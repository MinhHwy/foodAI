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
}
