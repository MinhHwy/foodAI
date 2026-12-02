package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.util.*;
import tools.jackson.databind.JsonNode;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.Unit;

/** COOK_HOME_V1 request parsing is intentionally independent of legacy coercion. */
public final class CookHomeContract {
    private CookHomeContract() {}
    public record Pantry(long ingredientId, BigDecimal quantity, Unit unit) {}
    public record Selection(int mealNumber, List<Long> recipeIds) {}
    public record Request(BigDecimal budgetVnd, int people, int mealCount, int dishesPerMeal,
                          String region, BigDecimal reserveRate, String budgetBasis, boolean allowUnverifiedCost,
                          Set<Long> excludedFoodIds, Set<String> excludedIngredientKeys,
                          Set<String> preferredIngredientKeys, List<Pantry> pantry, List<Selection> selection,String contractVersion) {
        public Request { DataAlgorithmMetadata.version(contractVersion); }
        public Request(BigDecimal budgetVnd,int people,int mealCount,int dishesPerMeal,String region,BigDecimal reserveRate,String budgetBasis,
                       boolean allowUnverifiedCost,Set<Long>excludedFoodIds,Set<String>excludedIngredientKeys,Set<String>preferredIngredientKeys,
                       List<Pantry>pantry,List<Selection>selection){
            this(budgetVnd,people,mealCount,dishesPerMeal,region,reserveRate,budgetBasis,allowUnverifiedCost,excludedFoodIds,
                    excludedIngredientKeys,preferredIngredientKeys,pantry,selection,null);
        }
        public boolean optIn(){return DataAlgorithmMetadata.VERSION.equals(contractVersion);}
        public boolean recalculation() { return selection != null; }
        public int slots() { return mealCount * dishesPerMeal; }
        public Map<String,Object> echo() {
            return Map.of("budgetVnd",budgetVnd,"people",people,"mealCount",mealCount,"dishesPerMeal",dishesPerMeal,
                    "region",region,"reserveRate",reserveRate,"budgetBasis",budgetBasis,"allowUnverifiedCost",allowUnverifiedCost);
        }
        @Override public String toString() { return "CookHomeRequest[redacted]"; }
    }
    static void require(boolean condition) { if (!condition) throw new IllegalArgumentException("INVALID_RECOMMENDATION_REQUEST"); }
    static void fields(JsonNode node, Set<String> allowed) {
        require(node != null && node.isObject());
        node.propertyNames().forEach(name -> require(allowed.contains(name)));
    }
    static BigDecimal decimal(JsonNode n, BigDecimal min, BigDecimal max, int scale) {
        require(n != null && n.isNumber());
        BigDecimal value = n.decimalValue();
        require(value.scale() <= scale && value.compareTo(min) >= 0 && value.compareTo(max) <= 0);
        return value;
    }
    static int integer(JsonNode n, int min, int max) {
        require(n != null && n.isIntegralNumber() && n.canConvertToInt());
        int value=n.asInt(); require(value>=min && value<=max); return value;
    }
    static long id(JsonNode n) {
        require(n != null && n.isIntegralNumber() && n.canConvertToLong() && n.asLong()>0); return n.asLong();
    }
    static String text(JsonNode n, int max) {
        require(n != null && n.isString()); String value=n.asString().strip();
        require(!value.isEmpty() && value.length()<=max); return value;
    }
    static Set<String> strings(JsonNode n) {
        if(n==null)return Set.of(); require(n.isArray() && n.size()<=100);
        Set<String> values=new LinkedHashSet<>();for(JsonNode v:n)values.add(text(v,100));return Set.copyOf(values);
    }
    static Set<Long> ids(JsonNode n) {
        if(n==null)return Set.of();require(n.isArray() && n.size()<=100);
        Set<Long> values=new LinkedHashSet<>();for(JsonNode v:n)values.add(id(v));return Set.copyOf(values);
    }
    public static Request parse(JsonNode n) {
        fields(n,Set.of("budgetVnd","people","mealCount","dishesPerMeal","region","reserveRate","budgetBasis",
                "allowUnverifiedCost","excludedFoodIds","excludedIngredientKeys","preferredIngredientKeys","pantry","selection","contractVersion"));
        BigDecimal budget=decimal(n.get("budgetVnd"),BigDecimal.ONE,new BigDecimal("100000000"),2);
        int people=integer(n.get("people"),1,20), meals=integer(n.get("mealCount"),1,7);
        int dishes=n.has("dishesPerMeal")?integer(n.get("dishesPerMeal"),1,3):1;
        String region=text(n.get("region"),100);
        BigDecimal reserve=n.has("reserveRate")?decimal(n.get("reserveRate"),BigDecimal.ZERO,new BigDecimal(".30"),4):BigDecimal.ZERO;
        String basis=n.has("budgetBasis")?text(n.get("budgetBasis"),11):"CONSUMPTION";
        require(Set.of("CONSUMPTION","PURCHASE").contains(basis));
        boolean unverified=false;if(n.has("allowUnverifiedCost")){require(n.get("allowUnverifiedCost").isBoolean());unverified=n.get("allowUnverifiedCost").asBoolean();}
        var pantry=new ArrayList<Pantry>();Set<Long> seenPantry=new HashSet<>();
        if(n.has("pantry")){
            JsonNode a=n.get("pantry");require(a.isArray() && a.size()<=100);
            for(JsonNode item:a){fields(item,Set.of("ingredientId","quantity","unit"));long key=id(item.get("ingredientId"));require(seenPantry.add(key));
                BigDecimal quantity=decimal(item.get("quantity"),new BigDecimal(".000001"),new BigDecimal("10000000"),6);
                Unit unit=Unit.valueOf(text(item.get("unit"),5));pantry.add(new Pantry(key,quantity,unit));}
        }
        List<Selection> selection=null;
        if(n.has("selection")){
            JsonNode a=n.get("selection");require(a.isArray() && a.size()==meals);selection=new ArrayList<>();
            Set<Integer> mealNumbers=new HashSet<>();Set<Long> recipeIds=new HashSet<>();
            for(JsonNode item:a){fields(item,Set.of("mealNumber","recipeIds"));int meal=integer(item.get("mealNumber"),1,meals);require(mealNumbers.add(meal));
                JsonNode r=item.get("recipeIds");require(r!=null && r.isArray() && r.size()==dishes);List<Long> list=new ArrayList<>();
                for(JsonNode v:r){long key=id(v);require(recipeIds.add(key));list.add(key);}selection.add(new Selection(meal,List.copyOf(list)));}
            selection.sort(Comparator.comparingInt(Selection::mealNumber));selection=List.copyOf(selection);
        }
        return new Request(budget,people,meals,dishes,region,reserve,basis,unverified,ids(n.get("excludedFoodIds")),
                strings(n.get("excludedIngredientKeys")),strings(n.get("preferredIngredientKeys")),List.copyOf(pantry),selection,
                n.has("contractVersion")?text(n.get("contractVersion"),64):null);
    }
}
