package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import com.foodai.backend.recommendation.RecommendationEngine;

/** Existing production calculator/engine under fixed clocks; not real price assertions. */
class PriceCalculationCompatibilityTest {
    @Test void data08TypedQuoteMatchesRec04CostRangesExpiryAndBudgetWithoutYieldClaims()throws Exception{
        var f=new PriceCatalogPreparationTest.Fixture();var q=PriceCatalogPreparationTest.typed(f);
        q.remove("amount");q.put("kind","INTERVAL_SOURCE").put("lower","10000").put("upper","20000").put("intervalEvidenceSha256","f".repeat(64))
                .put("validUntil",NOW.plusSeconds(1).toString()).put("expiryEvidenceSha256","e".repeat(64));
        var entry=f.prepare().points().getFirst();var p=entry.price();var m=entry.metadata();
        var quote=new com.foodai.backend.recommendation.RecommendationPricing.Quote(p.amount(),m.upper(),p.basisQuantity(),p.unit(),p.region(),p.observedAt(),m.validUntil(),
                com.foodai.backend.recommendation.RecommendationPricing.Basis.valueOf(m.basis()),entry.conditions(),p.provenance());
        for(int people:List.of(1,2,4,20)){
            var line=com.foodai.backend.recommendation.RecommendationPricing.line(quote,b(Integer.toString(people*100)),Unit.G,"DN_PILOT",NOW,people);
            assertEquals("ESTIMATED",line.quality());assertEquals("ELIGIBLE",line.eligibility());assertEquals("COMPLETE",line.cost().status());
            assertEquals(b(Integer.toString(people*1000)+".00"),line.cost().lower());assertEquals(b(Integer.toString(people*2000)+".00"),line.cost().upper());
            assertEquals(b("1000.00"),line.cost().perPersonLower());assertEquals(b("2000.00"),line.cost().perPersonUpper());assertTrue(line.unitPrice().referenceOnly());
        }
        assertEquals("EXPIRED",com.foodai.backend.recommendation.RecommendationPricing.eligibility(quote,Unit.G,"DN_PILOT",NOW.plusSeconds(1)));
        assertEquals("REGION_MISMATCH",com.foodai.backend.recommendation.RecommendationPricing.eligibility(quote,Unit.G,"HCM",NOW));
        assertEquals("UNIT_MISMATCH",com.foodai.backend.recommendation.RecommendationPricing.eligibility(quote,Unit.ML,"DN_PILOT",NOW));
        var complete=com.foodai.backend.recommendation.RecommendationPricing.line(quote,b("1000"),Unit.G,"DN_PILOT",NOW,2).cost();
        for(var budget:Map.of("20000","WITHIN_REFERENCE_BUDGET","15000","UNCERTAIN_RANGE","9999","OVER_REFERENCE_BUDGET").entrySet()){
            var assessment=com.foodai.backend.recommendation.RecommendationPricing.assess(complete,b(budget.getKey()));assertEquals(budget.getValue(),assessment.status());assertFalse(assessment.guaranteed());
        }
        var partial=com.foodai.backend.recommendation.RecommendationPricing.sum(List.of(complete,com.foodai.backend.recommendation.RecommendationPricing.unknown(1,2)),2);
        assertNull(partial.lower());assertNotNull(partial.knownLower());assertEquals("UNVERIFIED_COST",com.foodai.backend.recommendation.RecommendationPricing.assess(partial,b("100000")).status());
    }
    static final Instant NOW=PriceCatalogPreparationTest.NOW;
    static BigDecimal b(String s){return new BigDecimal(s);}
    static Provenance source(){return new Provenance("SYNTHETIC PRICE","qa","https://example.invalid/price","QA_ONLY",true,null,NOW);}
    static Price price(Instant observed,String region,Unit unit){return new Price(b("10000"),BigDecimal.ONE,unit,"VND",region,observed,source());}
    static RecipeCalculator.Result calculate(Price p,Unit unit){return new RecipeCalculator().calculate(List.of(new RecipeCalculator.Input(b("200"),unit,FoodState.RAW,null,null,p)),b("2"),"DN_PILOT",NOW,Duration.ofDays(7));}
    @Test void usedPortionIsNotPackageInvoiceAndMissingNutritionStaysUnknown(){
        var r=calculate(price(NOW,"DN_PILOT",Unit.KG),Unit.G);
        assertEquals(b("2000.00"),r.metrics().get("costVnd").total());assertEquals(b("1000.00"),r.metrics().get("costVnd").perServing());assertNull(r.metrics().get("kcal").total());
    }
    @TestFactory Stream<DynamicTest> freshnessBoundaryRegionAndMissingRemainFailClosed(){
        return Stream.of("boundary","stale","future","wrongRegion","missing","volumeForMass").map(name->DynamicTest.dynamicTest(name,()->{
            Price p=switch(name){case "boundary"->price(NOW.minus(Duration.ofDays(7)),"DN_PILOT",Unit.KG);case "stale"->price(NOW.minus(Duration.ofDays(7)).minusMillis(1),"DN_PILOT",Unit.KG);case "future"->price(NOW.plusMillis(1),"DN_PILOT",Unit.KG);case "wrongRegion"->price(NOW,"HCM",Unit.KG);case "missing"->null;default->price(NOW,"DN_PILOT",Unit.L);};
            var r=calculate(p,Unit.G).metrics().get("costVnd");if(name.equals("boundary"))assertEquals("COMPLETE",r.status().name());else{assertEquals("UNKNOWN",r.status().name());assertNull(r.total());assertNull(r.knownSubtotal());}
        }));
    }
    @Test void engineScalesOneTwoFourTwentyAndDoesNotGuaranteeMissingCost(){
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var engine=new RecommendationEngine(Clock.fixed(NOW,ZoneOffset.UTC),Duration.ofDays(7),factory.getValidator());var ingredient=new Ingredient("qa-salt","Synthetic ingredient",FoodState.UNKNOWN,source());
            var recipe=new Recipe("qa-price-recipe",null,"Synthetic recipe",b("2"),List.of(new RecipeLine(ingredient.key(),b("200"),Unit.G)),List.of("Synthetic only"),source());
            for(int people:List.of(1,2,4,20)){
                var request=new Request(b("100000"),people,1,"DN_PILOT",1,Set.of(),Set.of(),false);
                var candidate=new Candidate(1,true,recipe,Map.of(ingredient.key(),new IngredientData(ingredient,null,price(NOW,"DN_PILOT",Unit.KG))));
                var response=engine.recommend(request,new Catalog(List.of(candidate),false));assertEquals("RECOMMENDED",response.status());
                assertEquals(b(Integer.toString(people*1000)+".00"),response.estimates().get("costVnd").total());assertNull(response.estimates().get("kcal").total());
                var missing=new Candidate(1,true,recipe,Map.of(ingredient.key(),new IngredientData(ingredient,null,null)));
                assertEquals("INSUFFICIENT_COST_DATA",engine.recommend(request,new Catalog(List.of(missing),false)).status());
                var allowed=new Request(b("100000"),people,1,"DN_PILOT",1,Set.of(),Set.of(),true);var partial=engine.recommend(allowed,new Catalog(List.of(missing),false));assertEquals("UNVERIFIED_COST",partial.budgetStatus());assertNull(partial.estimates().get("costVnd").total());
            }
        }
    }
}
