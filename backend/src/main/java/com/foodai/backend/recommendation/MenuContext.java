package com.foodai.backend.recommendation;

import java.math.*;
import java.util.*;
import tools.jackson.databind.*;
import com.foodai.backend.datafoundation.*;
import static com.foodai.backend.recommendation.ChainPricingContract.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;

/** One immutable recipe definition snapshot; never pins changing prices into a menu identity. */
public final class MenuContext {
    private MenuContext() {}
    public record Snapshot(String hash,List<ContextMeal> menu,Catalog catalog) { public Snapshot { menu=List.copyOf(menu); } }
    private static String decimal(BigDecimal value){return value.signum()==0?"0":value.stripTrailingZeros().toPlainString();}
    private static JsonNode provenance(DataModel.Provenance source,ObjectMapper mapper){
        var n=mapper.createObjectNode();n.put("source",source.source()).put("externalId",source.externalId()).put("sourceUrl",source.sourceUrl()).put("license",source.license()).put("permissionVerified",source.permissionVerified());
        if(source.updatedAt()==null)n.putNull("updatedAt");else n.put("updatedAt",source.updatedAt().toString());
        n.put("retrievedAt",source.retrievedAt().toString());return n;
    }
    private static String recipeVersion(DataModel.Recipe recipe,ObjectMapper mapper){
        var n=mapper.createObjectNode().put("key",recipe.key()).put("title",recipe.title()).put("servings",decimal(recipe.servings()));
        if(recipe.foodId()==null)n.putNull("foodId");else n.put("foodId",recipe.foodId());
        var lines=n.putArray("ingredients");for(var line:recipe.ingredients())lines.addObject().put("ingredientKey",line.ingredientKey()).put("quantity",decimal(line.quantity())).put("unit",line.unit().name());
        var steps=n.putArray("steps");recipe.steps().forEach(steps::add);n.set("provenance",provenance(recipe.provenance(),mapper));
        return ReferenceRecipePreparation.contentHash(n);
    }
    private static String ingredientVersion(DataModel.Ingredient ingredient,ObjectMapper mapper){
        var n=mapper.createObjectNode().put("key",ingredient.key()).put("name",ingredient.name()).put("state",ingredient.state().name());n.set("provenance",provenance(ingredient.provenance(),mapper));
        return ReferenceRecipePreparation.contentHash(n);
    }
    public static Snapshot capture(int people,String region,List<MealSelection> selections,Catalog catalog){
        var mapper=new ObjectMapper();var root=mapper.createObjectNode();
        root.put("version","FC01_MENU_CONTEXT_V1").put("region",region).put("people",people);var canonicalMeals=root.putArray("meals");
        var byId=new HashMap<Long,Candidate>();for(var candidate:catalog.candidates())ChainPriceCatalog.require(byId.put(candidate.id(),candidate)==null);
        var menu=new ArrayList<ContextMeal>();
        for(var selection:selections){
            var cm=canonicalMeals.addObject().put("mealNumber",selection.mealNumber());var cd=cm.putArray("dishes");var dishes=new ArrayList<ContextDish>();
            for(var selected:selection.dishes()){
                var candidate=byId.get(selected.recipeId());if(candidate==null||!candidate.published())throw new RecommendationController.Failure(409,"MENU_CONTEXT_CHANGED");
                var recipe=candidate.recipe();recipe.validate();
                String sourceVersion=recipeVersion(recipe,mapper);
                var d=cd.addObject().put("recipeId",candidate.id()).put("recipeKey",recipe.key()).put("sourceVersionSha256",sourceVersion);var ci=d.putArray("ingredients");
                var ingredients=new ArrayList<IngredientAmount>();
                for(var line:recipe.ingredients()){
                    var data=candidate.ingredients().get(line.ingredientKey());if(data==null)throw new RecommendationController.Failure(409,"MENU_CONTEXT_CHANGED");
                    data.ingredient().validate();var quantity=line.quantity().multiply(BigDecimal.valueOf(people)).divide(recipe.servings(),12,RoundingMode.CEILING);
                    ci.addObject().put("ingredientKey",line.ingredientKey()).put("state",data.ingredient().state().name()).put("unit",line.unit().name())
                        .put("quantity",decimal(quantity)).put("ingredientVersionSha256",ingredientVersion(data.ingredient(),mapper));
                    ingredients.add(new IngredientAmount(line.ingredientKey(),data.ingredient().name(),data.ingredient().state(),quantity,line.unit(),data.ingredient().provenance(),data.nutrition()==null?null:data.nutrition().provenance(),null));
                }
                dishes.add(new ContextDish(candidate.id(),recipe.key(),recipe.title(),BigDecimal.valueOf(people),recipe.steps(),recipe.provenance(),List.copyOf(ingredients)));
            }
            menu.add(new ContextMeal(selection.mealNumber(),List.copyOf(dishes)));
        }
        return new Snapshot(ReferenceRecipePreparation.bytesHash(mapper.writeValueAsBytes(root)),List.copyOf(menu),catalog);
    }
    public static List<MealSelection> selections(List<Meal> meals){return meals.stream().map(m->new MealSelection(m.mealNumber(),m.dishes().stream().map(d->new DishSelection(d.recipeId())).toList())).toList();}
}
