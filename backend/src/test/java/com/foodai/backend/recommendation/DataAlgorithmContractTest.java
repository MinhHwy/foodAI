package com.foodai.backend.recommendation;

import static com.foodai.backend.datafoundation.DataModel.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserGoalRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class DataAlgorithmContractTest {
    static final Instant NOW=Instant.parse("2026-12-01T00:00:00Z");
    static BigDecimal b(String value){return new BigDecimal(value);}
    static Provenance source(){return new Provenance("TEST_ONLY","fixture","https://example.invalid/test-only","TEST_ONLY",true,NOW,NOW);}
    static RecommendationContract.Candidate candidate(long id,boolean nutrition){
        String key="test-"+id;
        var ingredient=new Ingredient(key,key,FoodState.RAW,source());
        var recipe=new Recipe("recipe-"+id,null,"TEST_ONLY "+id,b("1"),List.of(new RecipeLine(key,b("200"),Unit.G)),List.of("TEST_ONLY"),source());
        var n=nutrition?new Nutrition(b("200"),b("10"),b("5"),b("20"),FoodState.RAW,"TEST_ONLY",source()):null;
        return new RecommendationContract.Candidate(id,true,recipe,Map.of(key,new RecommendationContract.IngredientData(ingredient,n,null)));
    }
    static CookHomePriceCatalog.Quote quote(long id,String amount){
        return new CookHomePriceCatalog.Quote(id,"test-"+id,"RAW",CookHomeCostCalculator.Unit.G,b("1000"),
                new CookHomeCostCalculator.Range(b(amount),b(amount),b(amount)),"TEST_REGION","PURCHASE_MASS_ESTIMATE","MEDIAN",
                CookHomeCostCalculator.Verification.VERIFIED,"HIGH",NOW,NOW.plusSeconds(86400),
                List.of(new CookHomePriceCatalog.Source("OBSERVATION","TEST_ONLY","https://example.invalid/test-only","fixture",null,true,NOW,NOW)),
                b("1000"),"TEST_ONLY");
    }
    static NextMealRecommendationService service(Integer age,List<RecommendationContract.Candidate> candidates,Map<String,CookHomePriceCatalog.Quote>quotes){
        var catalog=mock(RecommendationCatalog.class);
        when(catalog.load(any(),any(),any())).thenReturn(new RecommendationContract.Catalog(candidates,false));
        var profiles=mock(UserProfileRepository.class); var p=new UserProfile();
        p.setAgeYears(age); p.setAgeGroup(age==null?UserProfile.AgeGroup.UNSPECIFIED:age<18?UserProfile.AgeGroup.TEEN:UserProfile.AgeGroup.ADULT);
        p.setHeightCm(b("170"));p.setCurrentWeightKg(b("60"));when(profiles.findById(7L)).thenReturn(Optional.of(p));
        var goals=mock(UserGoalRepository.class);var goal=new UserGoal();goal.setDailyCaloriesKcal(b("1200"));goal.setGoalType(UserGoal.GoalType.LOSE);
        when(goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(7L)).thenReturn(Optional.of(goal));
        var prices=mock(DataAlgorithmPriceSource.class);
        when(prices.load(any(),any(),any(),anyBoolean())).thenReturn(new DataAlgorithmPriceSource.Snapshot("TEST_ONLY",quotes));
        return new NextMealRecommendationService(catalog,profiles,goals,null,null,null,null,Clock.fixed(NOW,ZoneOffset.UTC),prices);
    }
    static NextMealContract.Request request(int people,String budget,DataAlgorithmAssessment.Basis basis,boolean discovery){
        return new NextMealContract.Request(null,null,people,b(budget),"TEST_REGION",null,null,null,12,
                DataAlgorithmMetadata.VERSION,basis,discovery);
    }

    @Test void budgetAndPeopleChangeOnlyTheActuallyEligibleSet(){
        var svc=service(30,List.of(candidate(1,true),candidate(2,true)),Map.of("test-1",quote(1,"20000"),"test-2",quote(2,"120000")));
        for(int people:List.of(1,2,4))for(String budget:List.of("30000","50000","100000","200000")){
            var response=svc.recommend(7L,request(people,budget,DataAlgorithmAssessment.Basis.CONSUMPTION,false));
            int expected=(b("4000").multiply(BigDecimal.valueOf(people)).compareTo(b(budget))<=0?1:0)
                    +(b("24000").multiply(BigDecimal.valueOf(people)).compareTo(b(budget))<=0?1:0);
            assertEquals(expected,response.dishes().size());
            for(var row:response.dishes())assertTrue(row.budgetAssessment().qualified());
        }
    }
    @Test void purchaseDoesNotUseConsumptionCostAndMissingPricesOnlyDiscovery(){
        var svc=service(30,List.of(candidate(1,true),candidate(2,true),candidate(3,true)),Map.of("test-1",quote(1,"20000"),"test-2",quote(2,"120000")));
        var response=svc.recommend(7L,request(1,"30000",DataAlgorithmAssessment.Basis.PURCHASE,true));
        assertEquals(List.of(1L),response.dishes().stream().map(NextMealContract.Dish::recipeId).toList());
        assertEquals(List.of(3L),response.discoveryDishes().stream().map(NextMealContract.Dish::recipeId).toList());
        assertFalse(response.discoveryDishes().getFirst().budgetAssessment().qualified());
        assertEquals(DataAlgorithmAssessment.BudgetStatus.UNKNOWN,response.discoveryDishes().getFirst().budgetAssessment().status());
    }
    @Test void missingNutritionCannotEnterConfirmedResultsEvenWithVerifiedBudget(){
        var svc=service(30,List.of(candidate(1,false)),Map.of("test-1",quote(1,"20000")));
        var response=svc.recommend(7L,request(1,"30000",DataAlgorithmAssessment.Basis.CONSUMPTION,true));
        assertEquals("NO_ELIGIBLE_DISHES",response.status());assertTrue(response.dishes().isEmpty());
        assertNull(response.discoveryDishes().getFirst().balanceScore());
        assertFalse(response.discoveryDishes().getFirst().eligibility().nutritionQualified());
    }
    @Test void minorsAndUnknownAgeDoNotReceiveRestrictiveGoalOrBalanceScore(){
        for(Integer age:java.util.Arrays.asList(15,null)){
            var response=service(age,List.of(candidate(1,true)),Map.of("test-1",quote(1,"20000")))
                    .recommend(7L,request(1,"30000",DataAlgorithmAssessment.Basis.CONSUMPTION,true));
            assertNull(response.context().targetDailyCaloriesKcal());
            assertEquals("PROFILE_INCOMPLETE_FALLBACK", response.status());
            assertNull(response.dishes().getFirst().balanceScore());
            assertFalse(response.dishes().getFirst().eligibility().nutritionQualified());
            assertNull(response.context().remainingMacrosG().protein());
        }
    }
    @Test void optInWireNamesNullsAndLegacyShapeAreStable(){
        var svc=service(30,List.of(candidate(1,false)),Map.of());
        var mapper=new ObjectMapper();
        var value=mapper.readTree(mapper.writeValueAsString(svc.recommend(7L,request(2,"50000",DataAlgorithmAssessment.Basis.PURCHASE,true))));
        assertEquals(DataAlgorithmMetadata.VERSION,value.path("recommendationVersion").asString());
        var row=value.path("discoveryDishes").get(0);assertTrue(row.has("balanceScore"));assertTrue(row.get("balanceScore").isNull());
        assertEquals("UNKNOWN",row.path("costData").path("purchase").path("status").asString());
        assertTrue(row.path("costData").path("purchase").path("lower").isNull());
        var legacy=mapper.readTree(mapper.writeValueAsString(svc.recommend(7L,null)));
        assertFalse(legacy.has("discoveryDishes"));assertFalse(legacy.path("dishes").get(0).has("eligibility"));
    }
    @Test void optInFieldsRequireSupportedVersion(){
        assertThrows(IllegalArgumentException.class,()->new NextMealContract.Request(null,null,1,null,null,null,null,null,1,null,DataAlgorithmAssessment.Basis.PURCHASE,false));
        assertThrows(RecommendationController.Failure.class,()->new NextMealContract.Request(null,null,1,null,null,null,null,null,1,"OTHER",null,false));
    }
}
