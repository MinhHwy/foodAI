package com.foodai.backend.admin;

import java.util.Map;
import java.util.Set;

/** Fixed public-resource allowlists, not a generic SQL or entity-update API. */
public final class AdminResourcePolicy {
    private AdminResourcePolicy() {}
    public enum Resource {
        foods, recipes, ingredients, nutrition, prices, users, audit_logs;
        public String path(){return this==audit_logs?"audit-logs":name();}
        public String table(){return switch(this){case nutrition->"nutrition_references";case prices->"ingredient_reference_prices";case audit_logs->"audit_logs";default->name();};}
        public Set<String> methods(){return switch(this){case users->Set.of("GET","PATCH");case audit_logs->Set.of("GET");case prices->Set.of("GET","POST","PATCH");default->Set.of("GET","POST","PATCH","DELETE");};}
        public Set<String> filters(){return switch(this){
            case foods,users->Set.of("q","page","size","status");
            case recipes->Set.of("q","page","size","status","ingredientId");
            case ingredients->Set.of("q","page","size","status","recipeId");
            case nutrition->Set.of("q","page","size","status","ingredientId");
            case prices->Set.of("q","page","size","status","ingredientId","region");
            case audit_logs->Set.of("q","page","size","status","from","to");};}
        public Set<String> patchFields(){return switch(this){
            case foods->Set.of("nameVi","nameEn","regionVi","nutritionStatus","caloriesKcal","proteinG","carbsG","fatG","sourceMetadata");
            case recipes->Set.of("title","foodId","servings","preparationMinutes","status","ingredients","steps","sourceMetadata");
            case ingredients->Set.of("name","sourceMetadata");
            case nutrition->Set.of("caloriesKcal","proteinG","carbsG","fatG","status","sourceMetadata");
            case prices->Set.of("approvalStatus");case users->Set.of("role","status");case audit_logs->Set.of();};}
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
