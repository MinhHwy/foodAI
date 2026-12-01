package com.foodai.backend.recommendation;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import jakarta.validation.*;
import com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

/** Synthetic QA records only. No catalog inserts, HTTP providers or real price claims. */
class RecommendationEngineTest {
    @Test void rec04ShoppingPartitionsSharedIngredientAcrossMealsWithoutChangingDemand(){
        var template=candidate(1,null,true,true);var data=template.ingredients().values().iterator().next();
        var quote=new RecommendationPricing.Quote(b("10000"),b("10000"),b("1"),Unit.KG,"QA_REGION",NOW,null,RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE,"REGULAR_RETAIL",source("shared-qa"));
        var candidates=new ArrayList<Candidate>();
        for(int n=1;n<=4;n++){
            var recipe=new Recipe("qa-shared-"+n,null,"QA shared "+n,b("2"),template.recipe().ingredients(),template.recipe().steps(),template.recipe().provenance());
            candidates.add(new Candidate(n,true,recipe,Map.of(data.ingredient().key(),new IngredientData(data.ingredient(),data.nutrition(),null,quote))));
        }
        var req=new Request(b("8000"),2,2,"QA_REGION",2,Set.of(),Set.of(),false,PricingMode.PRICE_AWARE_V1);
        var r=engine.recommend(req,new Catalog(candidates,false));
        assertEquals("RECOMMENDED",r.status());assertEquals(b("8000.00"),r.pricing().menuCost().upper());
        var scopes=r.pricing().shoppingScopes();assertEquals(3,scopes.size());
        assertEquals(1,scopes.getFirst().rows().size());assertEquals(0,scopes.getFirst().rows().getFirst().quantity().compareTo(b("800")));
        assertEquals(4,scopes.getFirst().rows().getFirst().contributingLines().size());
        for(var scope:scopes.subList(1,3)){assertEquals(b("4000.00"),scope.cost().upper());assertEquals(2,scope.rows().getFirst().contributingLines().size());}
    }
    @Test void rec04PointMenuRoundsOnceAfterAggregatingRawDishContributions(){
        var candidates=new ArrayList<Candidate>();
        for(int n=1;n<=3;n++){
            var old=candidate(n,null,true,true);var data=old.ingredients().values().iterator().next();
            var q=new RecommendationPricing.Quote(b("0.02"),b("0.02"),b("1"),Unit.KG,"QA_REGION",NOW,null,RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE,"REGULAR_RETAIL",source("qa-precision"+n));
            candidates.add(new Candidate(old.id(),true,old.recipe(),Map.of(data.ingredient().key(),new IngredientData(data.ingredient(),data.nutrition(),null,q))));
        }
        var req=new Request(b("1"),2,1,"QA_REGION",3,Set.of(),Set.of(),false,PricingMode.PRICE_AWARE_V1);
        var r=engine.recommend(req,new Catalog(candidates,false));
        assertEquals("RECOMMENDED",r.status());assertEquals(b("0.02"),r.estimates().get("costVnd").total());
        assertEquals(r.estimates().get("costVnd").total(),r.pricing().menuCost().upper());
        assertEquals(3,r.pricing().shoppingScopes().getFirst().rows().size());
    }
    @Test void rec04RangeOptInUsesBoundsAndNeverMidpointOrScalarProjection(){
        var old=candidate(1,null,true,true);var data=old.ingredients().values().iterator().next();
        var quote=new RecommendationPricing.Quote(b("10000"),b("20000"),b("1"),Unit.KG,"QA_REGION",NOW,null,RecommendationPricing.Basis.PURCHASE_MASS_ESTIMATE,"REGULAR_RETAIL",source("qa-range"));
        var c=new Candidate(old.id(),true,old.recipe(),Map.of(data.ingredient().key(),new IngredientData(data.ingredient(),data.nutrition(),null,quote)));
        var req=new Request(b("3000"),2,1,"QA_REGION",1,Set.of(),Set.of(),true,PricingMode.PRICE_AWARE_V1);
        var r=run(req,c);assertEquals("UNVERIFIED_COST",r.status());assertEquals("UNCERTAIN_RANGE",r.pricing().budgetAssessment().status());
        assertEquals(b("2000.00"),r.pricing().menuCost().lower());assertEquals(b("4000.00"),r.pricing().menuCost().upper());assertNull(r.estimates().get("costVnd").total());
        assertEquals(2,r.pricing().shoppingScopes().size());assertEquals(1,r.pricing().shoppingScopes().getFirst().rows().getFirst().contributingLines().size());
        assertTrue(run(new Request(b("3000"),2,1,"QA_REGION",1,Set.of(),Set.of(),false,PricingMode.PRICE_AWARE_V1),c).meals().isEmpty());
        assertEquals("RECOMMENDED",run(new Request(b("4000"),2,1,"QA_REGION",1,Set.of(),Set.of(),false,PricingMode.PRICE_AWARE_V1),c).status());
        assertTrue(run(new Request(b("1999"),2,1,"QA_REGION",1,Set.of(),Set.of(),true,PricingMode.PRICE_AWARE_V1),c).meals().isEmpty());
    }
    @Test void data05NutritionCoverageNeverCreatesPriceOrBudgetGuarantee() {
        var c=candidate(1,null,true,false);
        assertEquals("INSUFFICIENT_COST_DATA",run(request("100000",2,1,1,false),c).status());
        var r=run(request("100000",2,1,1,true),c);
        assertEquals("COMPLETE",r.estimates().get("kcal").status());
        assertNull(r.estimates().get("costVnd").total());assertEquals("UNVERIFIED_COST",r.budgetStatus());
    }
    static final Instant NOW=Instant.parse("2026-11-16T00:00:00Z");
    static final ValidatorFactory FACTORY=Validation.buildDefaultValidatorFactory();
    static BigDecimal b(String n) { return new BigDecimal(n); }
    final RecommendationEngine engine=new RecommendationEngine(Clock.fixed(NOW,ZoneOffset.UTC),Duration.ofDays(7),FACTORY.getValidator());
    static Provenance source(String id) { return new Provenance("TEST_ONLY",id,"https://example.invalid/qa","TEST_ONLY",true,NOW,NOW); }
    static Candidate candidate(long id,Long foodId,boolean nutrition,boolean price) {
        String key="qa-ingredient-"+id;
        var ingredient=new Ingredient(key,"QA only",FoodState.RAW,source("ingredient"+id));
        var recipe=new Recipe("qa-recipe-"+id,foodId,"QA fixture "+id,b("2"),List.of(new RecipeLine(key,b("200"),Unit.G)),List.of("Synthetic instruction; not production recipe"),source("recipe"+id));
        var n=nutrition?new Nutrition(b("100"),b("10"),b("5"),b("20"),FoodState.RAW,"TEST_ONLY",source("nutrition"+id)):null;
        var p=price?new Price(b("10000"),b("1"),Unit.KG,"VND","QA_REGION",NOW,source("price"+id)):null;
        return new Candidate(id,true,recipe,Map.of(key,new IngredientData(ingredient,n,p)));
    }
    static Request request(String budget,int people,int meals,int dishes,boolean unverified) {
        return new Request(b(budget),people,meals,"QA_REGION",dishes,Set.of(),Set.of(),unverified);
    }
    Response run(Request request,Candidate... candidates) { return engine.recommend(request,new Catalog(List.of(candidates),false)); }
    @Test void oneValidRecipeAndNullFoodMappingAreSupported() {
        var r=run(request("2000",2,1,1,false),candidate(1,null,true,true));
        assertEquals("RECOMMENDED",r.status()); assertEquals("COMPLETE",r.dataStatus());
        assertEquals(b("2000.00"),r.estimates().get("costVnd").total());
        assertEquals(b("200.00"),r.estimates().get("kcal").total());
        assertTrue(r.referenceOnly()); assertEquals(1,r.meals().size());
    }
    @Test void scalesByPeopleAndRecipeYield() {
        var r=run(request("3000",3,1,1,false),candidate(1,null,true,true));
        assertEquals(b("300.000000000000"),r.meals().getFirst().dishes().getFirst().ingredients().getFirst().quantity());
        assertEquals(b("3000.00"),r.estimates().get("costVnd").total());
        assertEquals(b("100.00"),r.estimates().get("kcal").perPersonAllMeals());
    }
    @Test void multipleDishesAndMealsAreDynamicDistinctAndBounded() {
        var r=run(request("8000",2,2,2,false),candidate(4,4L,true,true),candidate(3,3L,true,true),candidate(2,2L,true,true),candidate(1,1L,true,true));
        assertEquals("RECOMMENDED",r.status()); assertEquals(2,r.meals().size());
        assertTrue(r.meals().stream().allMatch(m->m.dishes().size()==2));
        assertEquals(4,r.meals().stream().flatMap(m->m.dishes().stream()).map(Dish::recipeId).distinct().count());
        assertEquals(b("8000.00"),r.estimates().get("costVnd").total());
    }
    @Test void insufficientBudgetNeverReturnsOverBudgetMenu() {
        var r=run(request("1999.99",2,1,1,false),candidate(1,null,true,true));
        assertEquals("NO_FEASIBLE_MENU",r.status()); assertTrue(r.meals().isEmpty());
    }
    @Test void missingPricesRequireExplicitUnverifiedOptIn() {
        var c=candidate(1,null,true,false);
        assertEquals("INSUFFICIENT_COST_DATA",run(request("10000",2,1,1,false),c).status());
        var r=run(request("10000",2,1,1,true),c);
        assertEquals("UNVERIFIED_COST",r.status()); assertEquals("UNVERIFIED_COST",r.budgetStatus());
        assertNull(r.estimates().get("costVnd").total()); assertNull(r.estimates().get("costVnd").knownSubtotal());
    }
    @Test void missingNutritionIsNotZeroAndDoesNotBlockKnownBudget() {
        var r=run(request("2000",2,1,1,false),candidate(1,null,false,true));
        assertEquals("RECOMMENDED",r.status()); assertEquals("PARTIAL",r.dataStatus());
        assertEquals("UNKNOWN",r.estimates().get("kcal").status()); assertNull(r.estimates().get("kcal").total());
    }
    @Test void emptyOrUnpublishedCatalogIsNormal() {
        assertEquals("NO_ELIGIBLE_RECIPES",run(request("10000",2,1,1,false)).status());
        var c=candidate(1,null,true,true);
        assertEquals("NO_ELIGIBLE_RECIPES",run(request("10000",2,1,1,false),new Candidate(c.id(),false,c.recipe(),c.ingredients())).status());
    }
    @Test void excludesFoodAndIngredientsWithoutRepeatingSameFoodVariants() {
        var r=run(request("10000",2,2,1,false),candidate(1,8L,true,true),candidate(2,8L,true,true));
        assertEquals("INSUFFICIENT_DISTINCT_RECIPES",r.status());
        var excluded=new Request(b("10000"),2,1,"QA_REGION",1,Set.of(8L),Set.of(),false);
        assertEquals("NO_ELIGIBLE_RECIPES",run(excluded,candidate(1,8L,true,true)).status());
        var ingredientExcluded=new Request(b("10000"),2,1,"QA_REGION",1,Set.of(),Set.of("qa-ingredient-1"),false);
        assertEquals("NO_ELIGIBLE_RECIPES",run(ingredientExcluded,candidate(1,null,true,true)).status());
    }
    @Test void deterministicRankingPrefersDataCompletenessRegardlessOfInputOrder() {
        var a=candidate(1,null,false,true);var c=candidate(2,null,true,true);
        assertEquals(run(request("10000",2,1,1,false),a,c),run(request("10000",2,1,1,false),c,a));
        assertEquals(2,run(request("10000",2,1,1,false),a,c).meals().getFirst().dishes().getFirst().recipeId());
    }
    @Test void invalidAmountsAndCountsFailValidation() {
        for(var r:List.of(request("0",2,1,1,false),request("100",0,1,1,false),request("100",2,8,1,false),request("100",2,1,4,false)))
            assertThrows(IllegalArgumentException.class,()->run(r));
    }
    @Test void optionalRegionIsUnknownPriceNotInferredLocation() {
        var request=new Request(b("10000"),2,1,null,1,null,null,true);
        var r=run(request,candidate(1,null,true,true));
        assertEquals("UNVERIFIED_COST",r.status()); assertTrue(r.notices().contains("REGION_REQUIRED_FOR_PRICE"));
    }
    @Test void candidateLimitReportsTruncationWithoutClaimingGlobalOptimum() {
        var candidates=new ArrayList<Candidate>();for(int i=1;i<=40;i++) candidates.add(candidate(i,null,true,true));
        var r=engine.recommend(request("10000",2,1,1,false),new Catalog(candidates,false));
        assertTrue(r.searchTruncated()); assertTrue(r.evaluatedRecipes()<=30); assertTrue(r.searchExpansions()<=50000);
        assertTrue(r.notices().contains("BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM"));
    }
    @Test void mixedKnownAndMissingPriceKeepsOnlySubtotal() {
        var r=run(request("10000",2,1,2,true),candidate(1,null,true,true),candidate(2,null,true,false));
        assertEquals("UNVERIFIED_COST",r.status()); assertEquals("PARTIAL",r.estimates().get("costVnd").status());
        assertNull(r.estimates().get("costVnd").total()); assertEquals(b("2000.00"),r.estimates().get("costVnd").knownSubtotal());
    }
    @Test void fractionalCostCeilingNeverCertifiesRoundedDownBudget() {
        var c=candidate(1,null,true,true);var ingredient=c.ingredients().values().iterator().next();
        var recipe=new Recipe(c.recipe().key(),null,c.recipe().title(),b("3"),c.recipe().ingredients(),c.recipe().steps(),c.recipe().provenance());
        var fractional=new Candidate(1,true,recipe,Map.of(ingredient.ingredient().key(),ingredient));
        assertEquals("NO_FEASIBLE_MENU",run(request("666.66",1,1,1,false),fractional).status());
        assertEquals("RECOMMENDED",run(request("666.67",1,1,1,false),fractional).status());
    }
    @AfterAll static void closeFactory() { FACTORY.close(); }
}
