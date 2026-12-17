package com.foodai.backend.recommendation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.math.*;
import java.time.*;
import java.util.*;
import com.foodai.backend.datafoundation.*;
import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static com.foodai.backend.recommendation.RecommendationPricing.*;
import static com.foodai.backend.recommendation.ChainPricingContract.*;

class ChainPricingServiceTest {
    @Test void rh1DirectComparisonAndGenerationCannotAcceptScopedLegacyBasis(){
        var f=new Fake();f.data.put("qa-a",data("qa-a","10000","10000",Basis.LEGACY_UNSPECIFIED));
        var service=new ChainPricingService(f,registry(),CLOCK,true);
        var compared=service.compare(request(f));
        assertEquals("INSUFFICIENT_DATA",compared.comparison().status());assertNull(compared.comparison().cheapestChainId());
        assertNull(compared.chainResults().getFirst().lines().getFirst().pricing().unitPrice());
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var req=new Request(b("10000"),2,1,"DN_PILOT",1,Set.of(),Set.of(),true,PricingMode.CHAIN_REFERENCE_V1,"qa-a","RETAIL");
            var generated=service.recommend(req,new RecommendationEngine(CLOCK,Duration.ofDays(7),factory.getValidator()));
            assertNotEquals("COMPLETE",generated.pricing().menuCost().status());
        }
    }
    static final Instant NOW=Instant.parse("2026-11-29T00:00:00Z");
    static final Clock CLOCK=Clock.fixed(NOW,ZoneOffset.UTC);
    static BigDecimal b(String value){return new BigDecimal(value);}
    static Provenance source(String id){return new Provenance("QA_ONLY",id,"https://example.invalid/qa","TEST_ONLY",true,null,NOW);}
    static ChainPriceCatalog.Registry registry(){return new ChainPriceCatalog.Registry("a".repeat(64),"QA_ONLY",NOW,Map.of("qa-a",new ChainPriceCatalog.Chain("qa-a","QA ONLY A"),"qa-b",new ChainPriceCatalog.Chain("qa-b","QA ONLY B")));}
    static Candidate candidate(String chain,String lower,String upper,Basis basis){
        var ingredient=new Ingredient("qa-rice","QA gạo",FoodState.RAW,source("qa-ingredient"));
        var recipe=new Recipe("qa-recipe",null,"QA cơm",b("2"),List.of(new RecipeLine("qa-rice",b("200"),Unit.G)),List.of("QA only; not a real recipe"),source("qa-recipe"));
        var scope=new ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","CHAIN_PUBLICATION",null,"https://example.invalid/qa-scope","b".repeat(64),"Synthetic only","UNVERIFIED","NOT_ASSERTED");
        Quote quote=lower==null?null:new Quote(b(lower),b(upper),b("1"),Unit.KG,"DN_PILOT",NOW,null,basis,"REGULAR_RETAIL",source("qa-price"),new ChainPriceCatalog.Metadata(registry().required(chain),registry().hash(),"c".repeat(64),scope));
        return new Candidate(1,true,recipe,Map.of(ingredient.key(),new IngredientData(ingredient,null,null,quote)));
    }
    static List<MealSelection> selection(){return List.of(new MealSelection(1,List.of(new DishSelection(1))));}
    static Catalog data(String chain,String lower,String upper,Basis basis){return new Catalog(List.of(candidate(chain,lower,upper,basis)),false);}
    static final class Fake implements RecommendationCatalog {
        Map<String,Catalog> data=new TreeMap<>(Map.of("qa-a",data("qa-a","10000","15000",Basis.PURCHASE_MASS_ESTIMATE),"qa-b",data("qa-b","20000","25000",Basis.PURCHASE_MASS_ESTIMATE)));
        int calls;
        public Catalog load(String region){throw new AssertionError("Legacy fallback forbidden");}
        public Catalog loadChain(String region,String channel,String id,ChainPriceCatalog.Registry registry,Instant now,List<Long> ids){calls++;return data.get(id);}
        public ChainSnapshot loadChains(String region,String channel,List<String> ids,ChainPriceCatalog.Registry registry,Instant now,List<Long> recipes){calls++;return new ChainSnapshot(data.get(ids.getFirst()),data);}
        public Map<String,Long> chainCounts(String region,String channel,ChainPriceCatalog.Registry registry,Instant now){calls++;return Map.of("qa-a",1L,"qa-b",1L);}
    }
    static CompareRequest request(Fake f){return new CompareRequest("FC01_CHAIN_V1",MenuContext.capture(2,"DN_PILOT",selection(),f.data.get("qa-a")).hash(),2,"DN_PILOT","RETAIL",b("10000"),List.of("qa-b","qa-a"),selection());}
    @Test void compareSameMenuWithoutRegenerationAndKeepProjectionSourcesSeparate(){
        var f=new Fake();var response=new ChainPricingService(f,registry(),CLOCK,true).compare(request(f));
        assertEquals(1,f.calls);assertEquals("DETERMINATE",response.comparison().status());assertEquals("qa-a",response.comparison().cheapestChainId());
        assertEquals(b("200.000000000000"),response.menu().getFirst().dishes().getFirst().ingredients().getFirst().quantity());
        assertNull(response.menu().getFirst().dishes().getFirst().ingredients().getFirst().priceSource());
        assertEquals("qa-a",response.chainResults().getFirst().lines().getFirst().pricing().unitPrice().chainId());
        assertEquals(0,response.chainResults().getFirst().coverage().missingLineCount());assertFalse(response.chainResults().getFirst().budgetAssessment().guaranteed());
    }
    @Test void incompleteOverlapTouchingAndBasisDoNotBecomeCheapest(){
        for(String fault:List.of("missing","overlap","touch","basis")){
            var f=new Fake();f.data.put("qa-b",switch(fault){
                case "missing"->data("qa-b",null,null,Basis.PURCHASE_MASS_ESTIMATE);
                case "basis"->data("qa-b","20000","25000",Basis.EDIBLE_MASS_REFERENCE);
                case "touch"->data("qa-b","15000","20000",Basis.PURCHASE_MASS_ESTIMATE);
                default->data("qa-b","12000","20000",Basis.PURCHASE_MASS_ESTIMATE);});
            var result=new ChainPricingService(f,registry(),CLOCK,true).compare(request(f));
            assertNull(result.comparison().cheapestChainId());
            assertEquals(fault.equals("missing")?"INSUFFICIENT_DATA":fault.equals("basis")?"BASIS_MISMATCH":"OVERLAPPING_RANGES",result.comparison().status());
        }
    }
    @Test void disabledContextChangedAndUnknownChainFailBeforeFalseSuccess(){
        var f=new Fake();var req=request(f);
        assertEquals(503,assertThrows(RecommendationController.Failure.class,()->new ChainPricingService(f,registry(),CLOCK,false).compare(req)).status);assertEquals(0,f.calls);
        var bad=new CompareRequest(req.pricingVersion(),"0".repeat(64),req.people(),req.region(),req.priceChannel(),req.budgetVnd(),req.chainIds(),req.meals());
        assertEquals(409,assertThrows(RecommendationController.Failure.class,()->new ChainPricingService(f,registry(),CLOCK,true).compare(bad)).status);
    }
    @Test void chainGenerationNegotiatesHashAndDoesNotLeakLegacyFields()throws Exception{
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var f=new Fake();var service=new ChainPricingService(f,registry(),CLOCK,true);var engine=new RecommendationEngine(CLOCK,Duration.ofDays(7),factory.getValidator());
            var req=new Request(b("10000"),2,1,"DN_PILOT",1,Set.of(),Set.of(),true,PricingMode.CHAIN_REFERENCE_V1,"qa-a","RETAIL");
            var response=service.recommend(req,engine);var json=new tools.jackson.databind.ObjectMapper().valueToTree(response);
            assertEquals("FC01_CHAIN_V1",response.pricingVersion());assertEquals("qa-a",json.path("pricing").path("chain").path("id").asString());
            assertTrue(json.path("pricing").path("menuContextHash").asString().matches("[0-9a-f]{64}"));assertFalse(json.path("pricing").has("chainSummary"));
        }
    }
}
