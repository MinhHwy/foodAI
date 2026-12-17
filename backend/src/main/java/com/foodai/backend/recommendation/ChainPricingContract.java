package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import com.foodai.backend.datafoundation.ChainPriceCatalog;
import tools.jackson.databind.*;
import static com.foodai.backend.recommendation.RecommendationContract.*;
import static com.foodai.backend.recommendation.RecommendationPricing.*;

/** Wire DTOs for opt-in, read-only FC01 APIs. */
public final class ChainPricingContract {
    private ChainPricingContract() {}
    static void require(boolean valid){if(!valid)throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");}
    public record ChainInfo(String id,String name,long eligiblePriceCount,boolean hasEligiblePrices) {}
    public record ChainsResponse(String pricingVersion,String region,String priceChannel,Instant evaluatedAt,List<ChainInfo> chains,List<String> notices) {}
    public record DishSelection(long recipeId) {}
    public record MealSelection(int mealNumber,List<DishSelection> dishes) {
        public MealSelection { dishes=List.copyOf(dishes); }
    }
    public record CompareRequest(String pricingVersion,String menuContextHash,int people,String region,String priceChannel,
                                 BigDecimal budgetVnd,List<String> chainIds,List<MealSelection> meals){
        public CompareRequest {
            require(ChainPriceCatalog.VERSION.equals(pricingVersion));ChainPriceCatalog.hash(menuContextHash);
            require(people>=1&&people<=20&&ChainPriceCatalog.REGION.equals(region));ChainPriceCatalog.channel(priceChannel);
            require(budgetVnd!=null&&budgetVnd.scale()<=2&&budgetVnd.compareTo(BigDecimal.ONE)>=0&&budgetVnd.compareTo(new BigDecimal("100000000"))<=0);
            require(chainIds!=null&&!chainIds.isEmpty()&&chainIds.size()<=5&&new HashSet<>(chainIds).size()==chainIds.size());
            chainIds.forEach(ChainPriceCatalog::validId);chainIds=List.copyOf(chainIds);
            require(meals!=null&&!meals.isEmpty()&&meals.size()<=7);meals=List.copyOf(meals);var ids=new HashSet<Long>();
            for(int m=0;m<meals.size();m++){
                var meal=meals.get(m);require(meal.mealNumber()==m+1&&!meal.dishes().isEmpty()&&meal.dishes().size()<=3);
                for(var dish:meal.dishes())require(dish.recipeId()>0&&dish.recipeId()<=9007199254740991L&&ids.add(dish.recipeId()));
            }
        }
        public List<Long> recipeIds(){return meals.stream().flatMap(m->m.dishes().stream()).map(DishSelection::recipeId).toList();}
    }
    public record ContextDish(long recipeId,String recipeKey,String title,BigDecimal servings,List<String> steps,
                              com.foodai.backend.datafoundation.DataModel.Provenance recipeSource,List<IngredientAmount> ingredients) {}
    public record ContextMeal(int mealNumber,List<ContextDish> dishes) {}
    public record ChainLine(int mealNumber,long recipeId,int lineIndex,String ingredientKey,
                            com.foodai.backend.datafoundation.DataModel.FoodState state,BigDecimal quantity,
                            com.foodai.backend.datafoundation.DataModel.Unit unit,LinePricing pricing) {}
    public record Coverage(int totalLineCount,int eligibleLineCount,int missingLineCount) {}
    public record ChainResult(ChainPriceCatalog.Chain chain,String priceScopeType,CostRange menuCost,BudgetAssessment budgetAssessment,
                              List<ShoppingScope> shoppingScopes,List<ChainLine> lines,Coverage coverage) {}
    public record Dominance(String cheaperChainId,String otherChainId) {}
    public record Comparison(String status,String cheapestChainId,List<String> completeChainIds,List<Dominance> dominance) {}
    public record CompareResponse(String pricingVersion,Instant evaluatedAt,String menuContextHash,int people,String region,String priceChannel,
                                  BigDecimal budgetVnd,String currency,String quality,boolean referenceOnly,String branchApplicability,
                                  List<String> notices,List<ContextMeal> menu,List<ChainResult> chainResults,Comparison comparison) {}
    public static final List<String> NOTICES=List.of("REFERENCE_PRICES_NOT_STORE_QUOTES","CHAIN_COVERAGE_NOT_GUARANTEED","BRANCH_PRICE_AND_STOCK_UNVERIFIED");
    private static void keys(JsonNode node,Set<String> keys){require(node!=null&&node.isObject()&&node.properties().stream().allMatch(p->keys.contains(p.getKey()))&&node.properties().size()==keys.size());}
    private static String text(JsonNode n,String key){require(n.path(key).isString());return n.path(key).asString();}
    public static CompareRequest parse(byte[] body){
        require(body!=null&&body.length>0&&body.length<=65536);
        var mapper=new ObjectMapper().rebuild().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
        JsonNode node;try{node=mapper.readTree(body);}catch(RuntimeException invalid){throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");}
        keys(node,Set.of("pricingVersion","menuContextHash","people","region","priceChannel","budgetVnd","chainIds","meals"));
        require(node.path("people").isInt()&&node.path("budgetVnd").isNumber()&&node.path("chainIds").isArray()&&node.path("meals").isArray());
        var ids=new ArrayList<String>();for(var id:node.path("chainIds")){require(id.isString());ids.add(id.asString());}
        var meals=new ArrayList<MealSelection>();
        for(var meal:node.path("meals")){
            keys(meal,Set.of("mealNumber","dishes"));require(meal.path("mealNumber").isInt()&&meal.path("dishes").isArray());
            var dishes=new ArrayList<DishSelection>();for(var dish:meal.path("dishes")){
                keys(dish,Set.of("recipeId"));require(dish.path("recipeId").isIntegralNumber()&&dish.path("recipeId").canConvertToLong());dishes.add(new DishSelection(dish.path("recipeId").asLong()));
            }meals.add(new MealSelection(meal.path("mealNumber").asInt(),dishes));
        }
        return new CompareRequest(text(node,"pricingVersion"),text(node,"menuContextHash"),node.path("people").asInt(),text(node,"region"),text(node,"priceChannel"),node.path("budgetVnd").decimalValue(),ids,meals);
    }
}
