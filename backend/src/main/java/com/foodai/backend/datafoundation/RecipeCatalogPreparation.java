package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import tools.jackson.databind.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Offline, immutable recipe document. Validation never constitutes Owner publication approval. */
public final class RecipeCatalogPreparation {
    private RecipeCatalogPreparation() {}
    public static final String SOURCE="FoodAI AI-assisted draft; not kitchen-tested";
    public static final String LICENSE="USER_AUTHORIZED_ORIGINAL_DRAFT";
    public record Prepared(String manifestHash,String contextHash,List<Recipe> recipes,
                           String ingredientsHash,String nutritionHash,Map<String,String> ingredientHashes) {
        public Prepared { recipes=List.copyOf(recipes);ingredientHashes=Map.copyOf(ingredientHashes); }
    }
    static void require(boolean ok) { if(!ok)throw new IllegalArgumentException("DATA07 document/authority rejected"); }
    static String text(JsonNode n,String k) { return UsdaOfflineNutrition.text(n,k); }
    static String hash(byte[] b) { return ReferenceRecipePreparation.bytesHash(b); }
    static int integer(JsonNode n,String k,int min,int max) {
        var v=n.path(k);require(v.isInt() && v.asInt()>=min && v.asInt()<=max);return v.asInt();
    }
    @SuppressWarnings("unchecked") static List<Map<String,Object>> rows(JsonNode node) {
        require(node.isArray());return new ObjectMapper().convertValue(node,List.class);
    }
    public static Prepared parse(byte[] manifestBytes,byte[] contextBytes) {
        var mapper=new ObjectMapper();var doc=mapper.readTree(manifestBytes);var context=mapper.readTree(contextBytes);
        require("DATA-07".equals(text(doc,"task")) && doc.path("schemaVersion").isInt() && doc.path("schemaVersion").asInt()==1);
        require("PENDING_OWNER_RECIPE_APPROVAL".equals(text(doc,"status")) && doc.path("approved").isBoolean() && !doc.path("approved").asBoolean());
        require(hash(contextBytes).equals(text(doc,"catalogContextSha256")));
        for(String forbidden:List.of("nutritionValues","prices","conversions"))require(!doc.has(forbidden));
        var ingredientRows=rows(context.path("ingredients"));var nutritionRows=rows(context.path("nutrition"));
        require(ingredientRows.size()==77 && nutritionRows.size()==69);
        var ingredients=new HashMap<String,Map<String,Object>>();var hashes=new HashMap<String,String>();
        for(var i:ingredientRows) {
            String key=i.get("ingredient_key").toString();require(ingredients.put(key,i)==null);hashes.put(key,NutritionBatchImporter.hash(List.of(i)));
        }
        require(SOURCE.equals(text(doc,"sourceName")) && LICENSE.equals(text(doc,"license")));
        String url=text(doc,"sourceUrl");require(url.equals("urn:foodai:authored:data07:v1"));
        Instant retrieved=Instant.parse(text(doc,"retrievedAt"));require(retrieved.equals(retrieved.truncatedTo(java.time.temporal.ChronoUnit.MILLIS)));
        require(doc.path("authoringPermission").isBoolean() && doc.path("authoringPermission").asBoolean());
        require(doc.path("recipes").isArray() && doc.path("recipes").size()==25);
        var recipes=new ArrayList<Recipe>();var keys=new HashSet<String>();var titles=new HashSet<String>();var categories=new HashMap<String,Integer>();
        for(var row:doc.path("recipes")) {
            String key=text(row,"key"),title=text(row,"title"),category=text(row,"category");
            require(key.matches("data07-(m|c|v|b)[0-9]{2}-v1") && keys.add(key) && titles.add(BulkNutritionPreparation.normalize(title)));
            require(title.endsWith("[tự biên soạn; chưa thử bếp]") && row.path("foodId").isNull());
            require("STRUCTURE_REVIEWED_NOT_KITCHEN_TESTED".equals(text(row,"verificationStatus")));
            require(Set.of("MAIN","SOUP","SIDE","BREAKFAST").contains(category));categories.merge(category,1,Integer::sum);
            require(category.equals(switch(key.split("-")[1].charAt(0)){case 'm'->"MAIN";case 'c'->"SOUP";case 'v'->"SIDE";default->"BREAKFAST";}));
            BigDecimal servings=UsdaOfflineNutrition.decimal(row.path("servings"));require(servings!=null && servings.compareTo(new BigDecimal("2"))==0);
            var time=row.path("timeEstimate");int prep=integer(time,"prepMinutes",1,1440),low=integer(time,"cookMinMinutes",1,1440),high=integer(time,"cookMaxMinutes",1,1440);
            require(low<=high && !row.has("kitchenVerified"));String soak=text(time,"soakNote");
            var lines=new ArrayList<RecipeLine>();require(row.path("lines").isArray());
            for(var line:row.path("lines")) {
                String ingredient=text(line,"ingredientKey");var actual=ingredients.get(ingredient);require(actual!=null);
                require(actual.get("food_state").equals(text(line,"state")) && hashes.get(ingredient).equals(text(line,"ingredientRowSha256")));
                BigDecimal quantity=UsdaOfflineNutrition.decimal(line.path("quantity"));require(quantity!=null && quantity.signum()>0 && quantity.compareTo(new BigDecimal("1000000"))<=0);
                require("G".equals(text(line,"unit")));lines.add(new RecipeLine(ingredient,quantity,Unit.G));
            }
            require(row.path("steps").isArray() && row.path("steps").size()>=3);var steps=new ArrayList<String>();
            steps.add("Thời gian dự kiến, chưa thử bếp: sơ chế "+prep+" phút; nấu "+low+"–"+high+" phút; ngâm: "+soak+". Không xác nhận độ chín chỉ theo đồng hồ.");
            for(var step:row.path("steps")){require(step.isString());required(step.asString());steps.add(step.asString());}
            String aid=text(row,"processingAids");steps.add("Lưu ý định lượng: "+aid+" Dinh dưỡng là ước tính từ nguyên liệu, không phải món chín đã đo.");
            var source=new Provenance(SOURCE,key,url,LICENSE,true,null,retrieved);
            var recipe=new Recipe(key,null,title,servings,lines,steps,source);recipe.validate();recipes.add(recipe);
        }
        require(categories.equals(Map.of("MAIN",10,"SOUP",5,"SIDE",5,"BREAKFAST",5)));
        return new Prepared(hash(manifestBytes),hash(contextBytes),recipes,NutritionBatchImporter.hash(ingredientRows),NutritionBatchImporter.hash(nutritionRows),hashes);
    }
    /** trustedPin is external Owner-controlled input, never computed from the supplied receipt by the CLI. */
    public static void authority(Prepared prepared,byte[] receiptBytes,String trustedPin) {
        require(trustedPin!=null && trustedPin.matches("[0-9a-f]{64}") && hash(receiptBytes).equals(trustedPin));
        var r=new ObjectMapper().readTree(receiptBytes);
        require("DATA-07".equals(text(r,"task")) && "FINAL_RECIPE_APPROVAL".equals(text(r,"operation")));
        require(r.path("schemaVersion").isInt() && r.path("schemaVersion").asInt()==1 && r.path("approved").isBoolean() && r.path("approved").asBoolean());
        require(prepared.manifestHash().equals(text(r,"manifestSha256")) && prepared.contextHash().equals(text(r,"catalogContextSha256")));
        text(r,"reviewedBy");Instant.parse(text(r,"reviewedAt"));require(r.path("approvedKeys").isArray());var keys=new HashSet<String>();
        for(var k:r.path("approvedKeys")){require(k.isString() && keys.add(k.asString()));}
        require(keys.equals(new HashSet<>(prepared.recipes().stream().map(Recipe::key).toList())));
    }
}
