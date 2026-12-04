package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.Verification;

/** Synthetic prices/recipes only, never used as market data or inserted into staging. */
class CookHomeServiceTest {
    static final Instant NOW=Instant.parse("2026-11-30T12:00:00Z");
    static BigDecimal d(String s){return new BigDecimal(s);}
    static Provenance source(){return new Provenance("QA ONLY","qa","https://example.invalid/qa","QA_ONLY",true,NOW,NOW);}
    static Candidate recipe(long id){
        Ingredient ingredient=new Ingredient("qa-rice","QA rice",FoodState.RAW,source());
        Recipe r=new Recipe("qa-"+id,null,"QA recipe "+id,d("2"),List.of(new RecipeLine("qa-rice",d("120"),Unit.G)),List.of("QA step"),source());
        return new Candidate(id,true,r,Map.of("qa-rice",new IngredientData(ingredient,null,null)));
    }
    static CookHomeContract.Request request(String extra){return CookHomeContract.parse(new ObjectMapper().readTree("{\"budgetVnd\":1000,\"people\":2,\"mealCount\":1,\"region\":\"QA_ONLY\""+extra+"}"));}
    CookHomeService service(Verification quality,BigDecimal packSize){
        var adapter=mock(CookHomeCatalogAdapter.class);
        var identity=new CookHomeCatalogAdapter.Identity(42,"qa-rice","RAW");
        when(adapter.load(any(),any())).thenReturn(new CookHomeCatalogAdapter.Snapshot(new Catalog(List.of(recipe(1),recipe(2)),false),Map.of("qa-rice",identity),Map.of(42L,identity)));
        var src=new CookHomePriceCatalog.Source("ESTIMATION","QA ONLY",null,null,"SYNTHETIC TEST ONLY",false,null,NOW);
        var quote=new CookHomePriceCatalog.Quote(42,"qa-rice","RAW",CookHomeCostCalculator.Unit.G,d("100"),new CookHomeCostCalculator.Range(d("50"),d("60"),d("70")),"QA_ONLY","PURCHASE_MASS_ESTIMATE","DOCUMENTED_ESTIMATE",quality,"LOW",NOW,NOW.plusSeconds(3600),List.of(src),packSize,"STAPLES");
        return new CookHomeService(adapter,new CookHomePriceCatalog("QA_FIXTURE",List.of(quote)),Clock.fixed(NOW,ZoneOffset.UTC));
    }
    @Test void strictRejectsEstimatedAndOptInLabelsIt(){
        var s=service(Verification.ESTIMATED,d("100"));assertEquals("INSUFFICIENT_COST_DATA",s.recommend(request(" ")).get("status"));
        var response=s.recommend(request(",\"allowUnverifiedCost\":true"));
        assertEquals("COOK_HOME_V1",response.get("contractVersion"));assertEquals("UNVERIFIED_COST",response.get("status"));
    }
    @Test void sharedIngredientsPantryAndPackRoundAfterAggregation(){
        var response=service(Verification.ESTIMATED,d("100")).recommend(request(",\"allowUnverifiedCost\":true,\"dishesPerMeal\":2,\"pantry\":[{\"ingredientId\":42,\"quantity\":50,\"unit\":\"G\"}]"));
        var rows=(List<?>)response.get("shopping");assertEquals(1,rows.size());var row=(Map<?,?>)rows.getFirst();
        assertEquals(0,((BigDecimal)row.get("requiredQuantity")).compareTo(d("240")));
        assertEquals(0,((BigDecimal)row.get("toBuyQuantity")).compareTo(d("190")));
        assertEquals(0,((BigDecimal)row.get("purchaseQuantity")).compareTo(d("200")));
        assertEquals(2,((List<?>)row.get("contributingLineIds")).size());
    }
    @Test void recalculationPreservesOverBudgetMenuAndValidatesPantryIdentity(){
        var s=service(Verification.ESTIMATED,null);
        var r=request(",\"selection\":[{\"mealNumber\":1,\"recipeIds\":[1]}]");
        var low=new CookHomeContract.Request(d("1"),r.people(),r.mealCount(),r.dishesPerMeal(),r.region(),r.reserveRate(),r.budgetBasis(),false,r.excludedFoodIds(),r.excludedIngredientKeys(),r.preferredIngredientKeys(),r.pantry(),r.selection());
        assertEquals("SELECTED_MENU_OVER_BUDGET",s.recommend(low).get("status"));
        assertThrows(IllegalArgumentException.class,()->s.recommend(request(",\"pantry\":[{\"ingredientId\":999,\"quantity\":1,\"unit\":\"G\"}]")));
        assertEquals("NO_ELIGIBLE_RECIPES",s.recommend(request(",\"excludedIngredientKeys\":[\"qa-rice\"]")).get("status"));
    }
    @Test void catalogPinFailureNeverPromotesCandidate(){
        assertThrows(IllegalArgumentException.class,()->CookHomePriceCatalog.read("{\"approved\":false}".getBytes(),"0".repeat(64)));
        var adapter=mock(CookHomeCatalogAdapter.class);
        var identity=new CookHomeCatalogAdapter.Identity(42,"qa-rice","RAW");
        when(adapter.load(any(),any())).thenReturn(new CookHomeCatalogAdapter.Snapshot(new Catalog(List.of(recipe(1)),false),Map.of("qa-rice",identity),Map.of(42L,identity)));
        var response=new CookHomeService(adapter,CookHomePriceCatalog.unavailable(),Clock.fixed(NOW,ZoneOffset.UTC)).recommend(request(""));
        assertEquals("INSUFFICIENT_COST_DATA",response.get("status"));
    }
    @Test void approvedSyntheticCatalogValidatesExpiryAndNeverPromotesEstimate() throws Exception {
        var source=new CookHomePriceCatalog.Source("ESTIMATION","QA ONLY",null,null,"SYNTHETIC TEST ONLY; QA PACK 100G",false,null,NOW);
        var entry=CookHomeService.object("ingredientId",42,"ingredientKey","qa-rice","state","RAW","unit","G","basisQuantity",100,
                "minimum",50,"reference",60,"maximum",70,"currency","VND","region","QA_ONLY","basis","PURCHASE_MASS_ESTIMATE",
                "method","DOCUMENTED_ESTIMATE","verificationStatus","ESTIMATED","confidence","LOW","updatedAt",NOW,"validUntil",NOW.plusSeconds(3600),
                "sources",List.of(source),"packSize",100,"shoppingGroup","STAPLES","packBasis","QA PACK 100G","packVerificationStatus","ESTIMATED","packSourceIndex",0);
        var mapper=new ObjectMapper();byte[] bytes=mapper.writeValueAsBytes(Map.of("catalogVersion","QA_SYNTHETIC_ONLY","approved",true,"entries",List.of(entry)));
        String pin=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        var catalog=CookHomePriceCatalog.read(bytes,pin);
        assertEquals(Verification.ESTIMATED,catalog.find(42,"qa-rice","RAW","QA_ONLY",NOW).orElseThrow().verificationStatus());
        assertTrue(catalog.find(42,"qa-rice","RAW","OTHER",NOW).isEmpty());
        assertTrue(catalog.find(42,"qa-rice","RAW","QA_ONLY",NOW.plusSeconds(3600)).isEmpty());
        assertThrows(IllegalArgumentException.class,()->CookHomePriceCatalog.read(bytes,"0".repeat(64)));
        var q=catalog.find(42,"qa-rice","RAW","QA_ONLY",NOW).orElseThrow();
        assertThrows(IllegalArgumentException.class,()->q.quantity(d("1"),CookHomeCostCalculator.Unit.PIECE));
        var conversion=new CookHomePriceCatalog.Quote(q.ingredientId(),q.ingredientKey(),q.state(),q.unit(),q.basisQuantity(),q.prices(),q.region(),q.basis(),q.method(),q.verificationStatus(),q.confidence(),q.updatedAt(),q.validUntil(),q.sources(),q.packSize(),q.shoppingGroup(),Map.of(CookHomeCostCalculator.Unit.PIECE,d("150")));
        assertEquals(0,conversion.quantity(d("2"),CookHomeCostCalculator.Unit.PIECE).compareTo(d("300")));
    }
    @Test void medianAndWeightedMedianRequireDistinctApprovedEvidence() throws Exception {
        for(String scenario:List.of("MEDIAN:2","MEDIAN:3","WEIGHTED_MEDIAN:3")){
            String method=scenario.split(":")[0];int count=Integer.parseInt(scenario.split(":")[1]);
            var sources=new ArrayList<CookHomePriceCatalog.Source>();var observations=new ArrayList<Map<String,Object>>();
            for(int i=0;i<count;i++){
                sources.add(new CookHomePriceCatalog.Source("OBSERVATION","QA synthetic observation","https://example.invalid/qa/"+i,"qa-"+i,null,true,NOW,NOW));
                var observation=CookHomeService.object("sourceIndex",i,"amount",count==2?(i==0?10:30):(i+1)*10);
                if(method.equals("WEIGHTED_MEDIAN")){observation.put("weight",i==2?4:1);observation.put("weightEvidence","SYNTHETIC TEST WEIGHT");}
                observations.add(observation);
            }
            var entry=CookHomeService.object("ingredientId",42,"ingredientKey","qa-rice","state","RAW","unit","G","basisQuantity",100,
                    "minimum",10,"reference",method.equals("MEDIAN")?20:30,"maximum",30,"currency","VND","region","QA_ONLY","basis","PURCHASE_MASS_ESTIMATE",
                    "method",method,"verificationStatus","VERIFIED","confidence","HIGH","updatedAt",NOW,"validUntil",NOW.plusSeconds(3600),
                    "sources",sources,"packSize",null,"shoppingGroup","STAPLES","observations",observations);
            var mapper=new ObjectMapper();byte[] bytes=mapper.writeValueAsBytes(Map.of("catalogVersion","QA_ONLY","approved",true,"entries",List.of(entry)));
            String pin=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
            var q=CookHomePriceCatalog.read(bytes,pin).find(42,"qa-rice","RAW","QA_ONLY",NOW).orElseThrow();
            assertEquals(0,q.prices().reference().compareTo(d(method.equals("MEDIAN")?"20":"30")));
            observations.get(1).put("sourceIndex",0);byte[] bad=mapper.writeValueAsBytes(Map.of("catalogVersion","QA_ONLY","approved",true,"entries",List.of(entry)));
            String badPin=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bad));
            assertThrows(IllegalArgumentException.class,()->CookHomePriceCatalog.read(bad,badPin));
        }
    }
}
