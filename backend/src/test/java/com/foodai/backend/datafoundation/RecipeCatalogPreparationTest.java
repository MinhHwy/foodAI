package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.*;
import tools.jackson.databind.node.*;
import java.nio.file.*;
import java.util.*;
import java.math.BigDecimal;
import static com.foodai.backend.datafoundation.DataModel.*;

class RecipeCatalogPreparationTest {
    static final ObjectMapper M=new ObjectMapper();
    /** Portable synthetic context; no private ignored snapshot, credentials or MySQL. */
    static class Fixture {
        ObjectNode doc,context;byte[] manifestBytes,contextBytes;
        Fixture()throws Exception{
            doc=(ObjectNode)M.readTree(Files.readAllBytes(Path.of("../Database/data/data07/authored-recipes.pending.json")));
            context=M.createObjectNode();var ingredients=context.putArray("ingredients");var keys=new LinkedHashMap<String,String>();
            for(var r:doc.path("recipes"))for(var l:r.path("lines"))keys.put(l.path("ingredientKey").asString(),l.path("state").asString());
            int id=1;var hashes=new HashMap<String,String>();
            for(var e:keys.entrySet()){
                var row=new TreeMap<String,Object>();row.put("id",Integer.toString(id++));row.put("ingredient_key",e.getKey());row.put("name_vi","QA fixture "+e.getKey());row.put("food_state",e.getValue());
                ingredients.add(M.valueToTree(row));hashes.put(e.getKey(),NutritionBatchImporter.hash(List.of(row)));
            }
            while(ingredients.size()<77)ingredients.addObject().put("id",Integer.toString(id++)).put("ingredient_key","qa-unused-"+id).put("food_state","RAW").put("name_vi","QA unused");
            var nutrients=context.putArray("nutrition");for(int i=0;i<69;i++)nutrients.addObject().put("id",Integer.toString(i+1)).putNull("kcal");
            for(var r:doc.path("recipes"))for(var l:r.path("lines"))((ObjectNode)l).put("ingredientRowSha256",hashes.get(l.path("ingredientKey").asString()));
            contextBytes=M.writeValueAsBytes(context);doc.put("catalogContextSha256",ReferenceRecipePreparation.bytesHash(contextBytes));bind();
        }
        void bind(){manifestBytes=M.writeValueAsBytes(doc);}
        RecipeCatalogPreparation.Prepared prepared(){bind();return RecipeCatalogPreparation.parse(manifestBytes,contextBytes);}
        byte[] approval(RecipeCatalogPreparation.Prepared p){
            var r=M.createObjectNode();r.put("task","DATA-07");r.put("schemaVersion",1);r.put("operation","FINAL_RECIPE_APPROVAL");r.put("approved",true);r.put("reviewedBy","SYNTHETIC QA ONLY");r.put("reviewedAt","2026-01-01T00:00:00Z");r.put("manifestSha256",p.manifestHash());r.put("catalogContextSha256",p.contextHash());var keys=r.putArray("approvedKeys");p.recipes().forEach(x->keys.add(x.key()));return M.writeValueAsBytes(r);
        }
    }
    @Test void twentyFiveDraftsRemainPendingAndDurationIsOrdinaryStep()throws Exception{
        var f=new Fixture();var p=f.prepared();assertEquals(25,p.recipes().size());assertFalse(f.doc.path("approved").asBoolean());
        assertTrue(p.recipes().stream().allMatch(r->r.steps().size()==5&&r.steps().getFirst().contains("Thời gian dự kiến")&&r.title().contains("chưa thử bếp")&&r.foodId()==null));
        assertEquals(47,p.recipes().stream().flatMap(r->r.ingredients().stream()).map(RecipeLine::ingredientKey).distinct().count());
        assertTrue(p.recipes().stream().flatMap(r->r.ingredients().stream()).allMatch(l->l.unit()==Unit.G));
    }
    @Test void rejectsIdentityStateUnitsQuantitiesDuplicatesAndMissingSteps()throws Exception{
        for(String fault:List.of("KEY","STATE","HASH","UNIT","ZERO","NEGATIVE","TOO_LARGE","DUPLICATE_LINE","DUPLICATE_RECIPE","STEPS","SERVINGS")){
            var f=new Fixture();var row=(ObjectNode)f.doc.path("recipes").get(0);var line=(ObjectNode)row.path("lines").get(0);
            switch(fault){case "KEY"->line.put("ingredientKey","missing");case "STATE"->line.put("state","COOKED");case "HASH"->line.put("ingredientRowSha256","f".repeat(64));case "UNIT"->line.put("unit","ML");case "ZERO"->line.put("quantity","0");case "NEGATIVE"->line.put("quantity","-1");case "TOO_LARGE"->line.put("quantity","1000001");case "DUPLICATE_LINE"->((ArrayNode)row.path("lines")).add(line.deepCopy());case "DUPLICATE_RECIPE"->((ArrayNode)f.doc.path("recipes")).set(1,row.deepCopy());case "STEPS"->row.putArray("steps");case "SERVINGS"->row.put("servings","0");}
            assertThrows(RuntimeException.class,f::prepared,fault);
        }
    }
    @Test void rejectsWrongRightsContextKitchenClaimAndTime()throws Exception{
        for(String fault:List.of("SOURCE","LICENSE","PERMISSION","CONTEXT","KITCHEN","TIME_ZERO","TIME_ORDER","TIME_STRING","TIME_OVER","NUTRIENT_PAYLOAD")){
            var f=new Fixture();var row=(ObjectNode)f.doc.path("recipes").get(0);var time=(ObjectNode)row.path("timeEstimate");
            switch(fault){case "SOURCE"->f.doc.put("sourceName","VERIFIED");case "LICENSE"->f.doc.put("license","UNKNOWN");case "PERMISSION"->f.doc.put("authoringPermission",false);case "CONTEXT"->f.doc.put("catalogContextSha256","0".repeat(64));case "KITCHEN"->row.put("verificationStatus","KITCHEN_VERIFIED");case "TIME_ZERO"->time.put("prepMinutes",0);case "TIME_ORDER"->time.put("cookMinMinutes",100);case "TIME_STRING"->time.put("prepMinutes","10");case "TIME_OVER"->time.put("prepMinutes",1441);case "NUTRIENT_PAYLOAD"->f.doc.putObject("nutritionValues");}
            assertThrows(RuntimeException.class,f::prepared,fault);
        }
    }
    @Test void durationAndMassBoundaryValuesRemainStrict()throws Exception{
        var f=new Fixture();var time=(ObjectNode)f.doc.path("recipes").get(0).path("timeEstimate");time.put("prepMinutes",1);time.put("cookMinMinutes",1440);time.put("cookMaxMinutes",1440);
        ((ObjectNode)f.doc.path("recipes").get(0).path("lines").get(0)).put("quantity","0.000001");assertDoesNotThrow(f::prepared);
        ((ObjectNode)f.doc.path("recipes").get(0).path("lines").get(0)).put("quantity","1000000");assertDoesNotThrow(f::prepared);
    }
    @Test void authorityMustBeSeparatePinnedExactAndCannotBeForgedByFlag()throws Exception{
        var f=new Fixture();var p=f.prepared();byte[] receipt=f.approval(p);String pin=ReferenceRecipePreparation.bytesHash(receipt);
        assertDoesNotThrow(()->RecipeCatalogPreparation.authority(p,receipt,pin));assertThrows(RuntimeException.class,()->RecipeCatalogPreparation.authority(p,receipt,null));
        assertThrows(RuntimeException.class,()->RecipeCatalogPreparation.authority(p,receipt,"0".repeat(64)));
        for(String fault:List.of("task","manifestSha256","catalogContextSha256","approved","approvedKeys")){
            var r=(ObjectNode)M.readTree(receipt);
            if(fault.equals("approved"))r.put(fault,false);else if(fault.equals("approvedKeys"))r.putArray(fault).add("outside");else r.put(fault,"WRONG");
            byte[] changed=M.writeValueAsBytes(r);assertThrows(RuntimeException.class,()->RecipeCatalogPreparation.authority(p,changed,ReferenceRecipePreparation.bytesHash(changed)),fault);
        }
    }
    @Test void calculatorScalesInputButDoesNotImputeMissingOrZeroPrice()throws Exception{
        var f=new Fixture();var p=f.prepared();var recipe=p.recipes().getFirst();var source=recipe.provenance();
        var broccoli=new Nutrition(null,BigDecimal.ONE,BigDecimal.ONE,BigDecimal.ONE,FoodState.RAW,"QA_ONLY",source);
        var calc=new RecipeCalculator();var inputs=List.of(new RecipeCalculator.Input(new BigDecimal("400"),Unit.G,FoodState.RAW,null,broccoli,null),new RecipeCalculator.Input(new BigDecimal("2"),Unit.G,FoodState.UNKNOWN,null,null,null));
        var result=calc.calculate(inputs,new BigDecimal("4"),"NO_REGION",java.time.Instant.parse("2026-01-01T00:00:00Z"),java.time.Duration.ofDays(7));
        assertNull(result.metrics().get("kcal").total());assertEquals(RecipeCalculator.Coverage.UNKNOWN,result.metrics().get("kcal").status());assertEquals(new BigDecimal("1.00"),result.metrics().get("proteinG").knownPerServing());assertNull(result.metrics().get("costVnd").total());
        assertNull(RecipeCalculator.grams(BigDecimal.ONE,Unit.ML,null));assertNull(RecipeCalculator.grams(BigDecimal.ONE,Unit.PIECE,null));
    }
    @Test void all25RecipesUseUnchangedEngineAtPeople1TwoFourAndTwenty()throws Exception{
        var f=new Fixture();var prepared=f.prepared();var candidates=new ArrayList<com.foodai.backend.recommendation.RecommendationContract.Candidate>();
        long id=1;
        for(var recipe:prepared.recipes()){
            var ingredients=new HashMap<String,com.foodai.backend.recommendation.RecommendationContract.IngredientData>();
            for(var line:recipe.ingredients()){
                var node=f.context.path("ingredients").valueStream().filter(n->line.ingredientKey().equals(n.path("ingredient_key").asString())).findFirst().orElseThrow();
                ingredients.put(line.ingredientKey(),new com.foodai.backend.recommendation.RecommendationContract.IngredientData(new Ingredient(line.ingredientKey(),"QA ONLY",FoodState.valueOf(node.path("food_state").asString()),recipe.provenance()),null,null));
            }
            candidates.add(new com.foodai.backend.recommendation.RecommendationContract.Candidate(id++,true,recipe,ingredients));
        }
        try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){
            var engine=new com.foodai.backend.recommendation.RecommendationEngine(java.time.Clock.systemUTC(),java.time.Duration.ofDays(7),factory.getValidator());
            for(int people:List.of(1,2,4,20)){
                var request=new com.foodai.backend.recommendation.RecommendationContract.Request(new BigDecimal("100000"),people,1,null,1,Set.of(),Set.of(),true);
                var response=engine.recommend(request,new com.foodai.backend.recommendation.RecommendationContract.Catalog(candidates,false));
                assertEquals(25,response.evaluatedRecipes());assertEquals("UNVERIFIED_COST",response.budgetStatus());assertFalse(response.meals().isEmpty());
                for(var meal:response.meals())for(var dish:meal.dishes()){
                    var recipe=prepared.recipes().stream().filter(r->r.key().equals(dish.recipeKey())).findFirst().orElseThrow();
                    for(int j=0;j<dish.ingredients().size();j++)assertEquals(0,dish.ingredients().get(j).quantity().compareTo(recipe.ingredients().get(j).quantity().multiply(BigDecimal.valueOf(people)).divide(new BigDecimal("2"))));
                    assertTrue(dish.steps().getFirst().contains("chưa thử bếp"));assertNull(dish.estimates().metrics().get("kcal").total());
                }
            }
        }
    }
}
