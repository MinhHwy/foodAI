package com.foodai.backend.recommendation;

import jakarta.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import com.foodai.backend.datafoundation.DataModel.*;
import com.foodai.backend.datafoundation.RecipeCalculator;
import com.foodai.backend.datafoundation.ChainPriceCatalog;

public final class RecommendationContract {
    private RecommendationContract() {}
    public enum PricingMode { LEGACY_SCALAR, PRICE_AWARE_V1, CHAIN_REFERENCE_V1 }
    public record Request(@NotNull @DecimalMin("1") @DecimalMax("100000000") @Digits(integer=9,fraction=2) BigDecimal budgetVnd,
                          @Min(1) @Max(20) int people, @Min(1) @Max(7) int mealCount,
                          @Size(max=100) String region,
                          @Min(1) @Max(3) Integer dishesPerMeal,
                          @Size(max=100) Set<@Positive Long> excludedFoodIds,
                          @Size(max=100) Set<@NotBlank @Size(max=100) String> excludedIngredientKeys,
                          Boolean allowUnverifiedCost, PricingMode pricingMode,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String chainId,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String priceChannel,
                          @com.fasterxml.jackson.annotation.JsonIgnore boolean chainFieldsPresent) {
        public Request(BigDecimal budgetVnd,int people,int mealCount,String region,Integer dishesPerMeal,Set<Long> excludedFoodIds,Set<String> excludedIngredientKeys,Boolean allowUnverifiedCost,PricingMode pricingMode) {
            this(budgetVnd,people,mealCount,region,dishesPerMeal,excludedFoodIds,excludedIngredientKeys,allowUnverifiedCost,pricingMode,null,null,false);
        }
        public Request(BigDecimal budgetVnd,int people,int mealCount,String region,Integer dishesPerMeal,Set<Long> excludedFoodIds,Set<String> excludedIngredientKeys,Boolean allowUnverifiedCost,PricingMode pricingMode,String chainId,String priceChannel) {
            this(budgetVnd,people,mealCount,region,dishesPerMeal,excludedFoodIds,excludedIngredientKeys,allowUnverifiedCost,pricingMode,chainId,priceChannel,true);
        }
        public Request(BigDecimal budgetVnd,int people,int mealCount,String region,Integer dishesPerMeal,Set<Long> excludedFoodIds,Set<String> excludedIngredientKeys,Boolean allowUnverifiedCost) {
            this(budgetVnd,people,mealCount,region,dishesPerMeal,excludedFoodIds,excludedIngredientKeys,allowUnverifiedCost,PricingMode.LEGACY_SCALAR);
        }
        public Request {
            pricingMode=pricingMode==null?PricingMode.LEGACY_SCALAR:pricingMode;
            region=region==null || region.isBlank() ? null : region.strip();
            dishesPerMeal=dishesPerMeal==null ? 1 : dishesPerMeal;
            allowUnverifiedCost=Boolean.TRUE.equals(allowUnverifiedCost);
            excludedFoodIds=excludedFoodIds==null ? Set.of() : Set.copyOf(excludedFoodIds);
            excludedIngredientKeys=excludedIngredientKeys==null ? Set.of() : Set.copyOf(excludedIngredientKeys);
            if(pricingMode==PricingMode.CHAIN_REFERENCE_V1){
                ChainPriceCatalog.validId(chainId);ChainPriceCatalog.channel(priceChannel);ChainPriceCatalog.require(ChainPriceCatalog.REGION.equals(region));
            }else if(chainFieldsPresent)throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
        }
        private record Base(BigDecimal budgetVnd,int people,int mealCount,String region,Integer dishesPerMeal,Set<Long> excludedFoodIds,Set<String> excludedIngredientKeys,Boolean allowUnverifiedCost,PricingMode pricingMode) {}
        @com.fasterxml.jackson.annotation.JsonCreator(mode=com.fasterxml.jackson.annotation.JsonCreator.Mode.DELEGATING)
        public static Request fromJson(tools.jackson.databind.JsonNode node){
            if(node==null||!node.isObject())throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
            var mapper=new tools.jackson.databind.ObjectMapper().rebuild().disable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
            var base=mapper.treeToValue(node,Base.class);
            if(base.pricingMode()==PricingMode.CHAIN_REFERENCE_V1 && (!node.path("budgetVnd").isNumber()||!node.path("people").isInt()||!node.path("mealCount").isInt()
                    ||node.has("dishesPerMeal")&&!node.path("dishesPerMeal").isNull()&&!node.path("dishesPerMeal").isInt()))throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");
            String chain=nullableText(node,"chainId"),channel=nullableText(node,"priceChannel");
            return new Request(base.budgetVnd(),base.people(),base.mealCount(),base.region(),base.dishesPerMeal(),base.excludedFoodIds(),base.excludedIngredientKeys(),base.allowUnverifiedCost(),base.pricingMode(),chain,channel,node.has("chainId")||node.has("priceChannel"));
        }
        private static String nullableText(tools.jackson.databind.JsonNode node,String key){
            var value=node.path(key);if(value.isMissingNode()||value.isNull())return null;
            if(!value.isString())throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST");return value.asString();
        }
    }
    public record IngredientData(Ingredient ingredient, Nutrition nutrition, Price price, RecommendationPricing.Quote quote) {
        public IngredientData(Ingredient i,Nutrition n,Price p) { this(i,n,p,null); }
    }
    public record Candidate(long id, boolean published, Recipe recipe, Map<String,IngredientData> ingredients,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String imageUrl) {
        public Candidate(long id, boolean published, Recipe recipe, Map<String,IngredientData> ingredients) {
            this(id,published,recipe,ingredients,null);
        }

        public Candidate { ingredients=Map.copyOf(ingredients); }
    }
    public record Catalog(List<Candidate> candidates, boolean truncated) { public Catalog { candidates=List.copyOf(candidates); } }
    public record IngredientAmount(String key,String name,FoodState state,BigDecimal quantity,Unit unit,
                                   Provenance ingredientSource,Provenance nutritionSource,Provenance priceSource,
                                   @JsonInclude(JsonInclude.Include.NON_NULL) RecommendationPricing.LinePricing pricing) {
        public IngredientAmount(String k,String n,FoodState s,BigDecimal q,Unit u,Provenance i,Provenance nu,Provenance p) { this(k,n,s,q,u,i,nu,p,null); }
    }
    public record Dish(long recipeId,String recipeKey,Long foodId,String title,BigDecimal servings,
                       List<IngredientAmount> ingredients,List<String> steps,Provenance recipeSource,
                       RecipeCalculator.Result estimates,@JsonInclude(JsonInclude.Include.NON_NULL) RecommendationPricing.CostRange pricing,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> matchReasons) {
        public Dish(long recipeId,String recipeKey,Long foodId,String title,BigDecimal servings,
                       List<IngredientAmount> ingredients,List<String> steps,Provenance recipeSource,
                       RecipeCalculator.Result estimates,RecommendationPricing.CostRange pricing) {
            this(recipeId,recipeKey,foodId,title,servings,ingredients,steps,recipeSource,estimates,pricing,null);
        }

        public Dish(long id,String key,Long food,String title,BigDecimal servings,List<IngredientAmount> ingredients,List<String> steps,Provenance source,RecipeCalculator.Result estimates) { this(id,key,food,title,servings,ingredients,steps,source,estimates,null); }
    }
    public record Meal(int mealNumber,List<Dish> dishes,@JsonInclude(JsonInclude.Include.NON_NULL) RecommendationPricing.CostRange pricing) {
        public Meal(int n,List<Dish> dishes) { this(n,dishes,null); }
    }
    /** Per-person totals cover ALL meals; not a per-meal calorie target. */
    public record Total(String status,BigDecimal total,BigDecimal knownSubtotal,BigDecimal perPersonAllMeals,
                        int missingIngredientCount) {}
    public record Response(String status,String budgetStatus,String dataStatus,BigDecimal budgetVnd,
                           int people,int mealCount,String region,List<Meal> meals,Map<String,Total> estimates,
                           boolean referenceOnly,String costBasis,String algorithmVersion,int evaluatedRecipes,
                           int searchExpansions,boolean searchTruncated,List<String> notices,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String pricingVersion,
                           @JsonInclude(JsonInclude.Include.NON_NULL) RecommendationPricing.Summary pricing,
            @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) List<String> matchReasons) {
        public Response(String status,String budgetStatus,String dataStatus,BigDecimal budgetVnd,
                           int people,int mealCount,String region,List<Meal> meals,Map<String,Total> estimates,
                           boolean referenceOnly,String costBasis,String algorithmVersion,int evaluatedRecipes,
                           int searchExpansions,boolean searchTruncated,List<String> notices,
                           String pricingVersion,
                           RecommendationPricing.Summary pricing) {
            this(status,budgetStatus,dataStatus,budgetVnd,people,mealCount,region,meals,estimates,referenceOnly,costBasis,algorithmVersion,evaluatedRecipes,searchExpansions,searchTruncated,notices,pricingVersion,pricing,null);
        }

        public Response(String status,String budgetStatus,String dataStatus,BigDecimal budget,int people,int mealCount,String region,List<Meal> meals,Map<String,Total> estimates,boolean referenceOnly,String costBasis,String algorithm,int evaluated,int expansions,boolean truncated,List<String> notices) {
            this(status,budgetStatus,dataStatus,budget,people,mealCount,region,meals,estimates,referenceOnly,costBasis,algorithm,evaluated,expansions,truncated,notices,null,null);
        }
    }
}
