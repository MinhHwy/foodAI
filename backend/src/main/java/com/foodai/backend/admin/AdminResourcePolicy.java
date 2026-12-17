package com.foodai.backend.admin;

import java.util.Map;
import java.util.Set;

/** Fixed public-resource allowlists, not a generic SQL or entity-update API. */
public final class AdminResourcePolicy {
    private AdminResourcePolicy() {}
    public enum Resource {
        foods, variants, portions, recipes, ingredients, nutrition, prices, recognition_feedback, locations, users, audit_logs;
        public String path(){
            return switch(this){
                case audit_logs->"audit-logs";
                case recognition_feedback->"recognition-feedback";
                default->name();
            };
        }
        public String table(){return switch(this){
            case variants->"food_variants";
            case portions->"food_portions";
            case nutrition->"nutrition_references";
            case prices->"ingredient_reference_prices";
            case recognition_feedback->"recognition_feedback";
            case locations->"";
            case audit_logs->"audit_logs";
            default->name();
        };}
        public Set<String> methods(){return switch(this){
            case users,variants,portions->Set.of("GET","PATCH");
            case audit_logs,recognition_feedback,locations->Set.of("GET");
            case prices->Set.of("GET","POST","PATCH");
            default->Set.of("GET","POST","PATCH","DELETE");
        };}
        public Set<String> filters(){return switch(this){
            case foods,users->Set.of("q","page","size","status");
            case variants->Set.of("q","page","size","status","foodId","verificationStatus");
            case portions->Set.of("q","page","size","foodId","variantId");
            case recipes->Set.of("q","page","size","status","ingredientId");
            case ingredients->Set.of("q","page","size","status","recipeId");
            case nutrition->Set.of("q","page","size","status","ingredientId");
            case prices->Set.of("q","page","size","status","ingredientId","region");
            case recognition_feedback->Set.of("q","page","size","status");
            case locations->Set.of("q","page","size");
            case audit_logs->Set.of("q","page","size","status","from","to");
        };}
        public Set<String> patchFields(){return switch(this){
            case foods->Set.of("nameVi","nameEn","regionVi","catalogStatus","nutritionStatus","caloriesKcal","proteinG","carbsG","fatG","nutritionSource","standardServingLabel","standardServingGrams","sourceMetadata");
            case variants->Set.of("nameVi","nutritionStatus","caloriesKcal","proteinG","carbsG","fatG","dataQuality","verificationStatus","nutritionSource","active");
            case portions->Set.of("labelVi","servingUnit","grams","weightBasis","basisNote","active");
            case recipes->Set.of("title","foodId","servings","preparationMinutes","status","ingredients","steps","sourceMetadata");
            case ingredients->Set.of("name","sourceMetadata");
            case nutrition->Set.of("caloriesKcal","proteinG","carbsG","fatG","status","sourceMetadata");
            case prices->Set.of("approvalStatus");
            case users->Set.of("role","status");
            case audit_logs,recognition_feedback,locations->Set.of();
        };}
    }
    public static Resource resource(String path){
        for(var resource:Resource.values())if(resource.path().equals(path))return resource;
        throw new AdminFailure(404,"RESOURCE_NOT_FOUND");
    }
    public static void method(Resource resource,String method){if(!resource.methods().contains(method))throw new AdminFailure(405,"METHOD_NOT_ALLOWED");}
    public static void query(Resource resource,Map<String,String[]>parameters){
        if(parameters.keySet().stream().anyMatch(k->!resource.filters().contains(k))||parameters.values().stream().anyMatch(v->v.length!=1))
            throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
    }
    public static void patch(Resource resource,tools.jackson.databind.JsonNode body){
        method(resource,"PATCH");
        if(body==null||!body.isObject()||body.isEmpty()||body.propertyNames().stream().anyMatch(k->!resource.patchFields().contains(k)))
            throw new AdminFailure(400,"INVALID_ADMIN_REQUEST");
    }
}
