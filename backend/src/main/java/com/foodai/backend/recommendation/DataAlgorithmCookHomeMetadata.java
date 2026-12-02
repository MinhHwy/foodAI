package com.foodai.backend.recommendation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Internal metadata and opt-in projection; the legacy record remains wire-compatible. */
public record DataAlgorithmCookHomeMetadata(DataAlgorithmMetadata.NutritionData nutritionData,
        DataAlgorithmMetadata.CostData costData,String allergyCheckStatus,List<DataAlgorithmMetadata.Source>sourceMetadata,
        Map<String,String> ingredientStates,Map<String,List<DataAlgorithmMetadata.Source>> ingredientSources) {
    public DataAlgorithmCookHomeMetadata { sourceMetadata=List.copyOf(sourceMetadata);ingredientStates=Map.copyOf(ingredientStates);ingredientSources=Map.copyOf(ingredientSources); }
    public Map<String,Object> present(CookHomeDishContract.Response legacy) {
        var map=new LinkedHashMap<String,Object>();
        map.put("handoffVersion",legacy.handoffVersion());map.put("foodId",legacy.foodId());map.put("recipeId",legacy.recipeId());
        map.put("nameVi",legacy.nameVi());map.put("servings",legacy.servings());map.put("nutritionPerServing",legacy.nutritionPerServing());
        map.put("ingredients",legacy.ingredients().stream().map(line->{
            var projected=new LinkedHashMap<String,Object>();
            projected.put("ingredientKey",line.ingredientKey());projected.put("nameVi",line.nameVi());
            projected.put("requiredQuantity",line.requiredQuantity());projected.put("unit",line.unit());
            projected.put("inPantryQuantity",line.inPantryQuantity());projected.put("toBuyQuantity",line.toBuyQuantity());
            projected.put("estimatedCostVnd",line.estimatedCostVnd());
            projected.put("state",ingredientStates.getOrDefault(line.ingredientKey(),"UNKNOWN"));
            projected.put("sourceMetadata",ingredientSources.getOrDefault(line.ingredientKey(),List.of()));return projected;
        }).toList());map.put("steps",legacy.steps());map.put("notices",legacy.notices());
        var purchase=costData.purchase();
        map.put("shoppingSummary",new CookHomeDishContract.ShoppingSummary(legacy.shoppingSummary().totalItemsToBuy(),
                new CookHomeDishContract.CostRange(purchase.lower(),purchase.upper(),purchase.status().name()),purchase.missingIngredientKeys().size()));
        map.put("dataContractVersion",DataAlgorithmMetadata.VERSION);map.put("preparationMinutes",null);
        map.put("nutritionData",nutritionData);map.put("costData",costData);
        map.put("nutritionStatus",nutritionData.status().equals("COMPLETE")?"AVAILABLE":"PENDING");
        map.put("allergyCheckStatus",allergyCheckStatus);map.put("sourceMetadata",sourceMetadata);
        return map;
    }
}
