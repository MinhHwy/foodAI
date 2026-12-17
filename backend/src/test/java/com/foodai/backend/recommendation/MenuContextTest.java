package com.foodai.backend.recommendation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.recommendation.ChainPricingServiceTest.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

class MenuContextTest {
    @Test void hashPinsQuantityPeopleRegionAndRecipeNotChainOrPrices(){
        var a=data("qa-a","10000","15000",RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE);
        var b=data("qa-b","20000","25000",RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE);
        var hash=MenuContext.capture(2,"DN_PILOT",selection(),a).hash();
        assertEquals(hash,MenuContext.capture(2,"DN_PILOT",selection(),b).hash());
        assertNotEquals(hash,MenuContext.capture(3,"DN_PILOT",selection(),a).hash());
        assertNotEquals(hash,MenuContext.capture(2,"OTHER",selection(),a).hash());
    }
    @Test void goldenUtf8HashMatchesIndependentFixture()throws Exception{
        var mapper=new tools.jackson.databind.ObjectMapper();
        try(var input=getClass().getResourceAsStream("/fc01-contract-fixtures.json")){
            assertNotNull(input);var fixture=mapper.readTree(input);
            assertEquals(fixture.path("menuContextHash").asString(),MenuContext.capture(2,"DN_PILOT",selection(),data("qa-a","10000","15000",RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE)).hash());
        }
    }
}
