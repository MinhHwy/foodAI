package com.foodai.backend.datafoundation;

import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import tools.jackson.databind.JsonNode;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Pure internal bulk boundary; no automatic approval or application endpoint. */
public final class BulkNutritionPreparation {
    private BulkNutritionPreparation() {}
    public record Entry(Ingredient ingredient,Nutrition nutrition,List<String> aliases,String archiveHash) {
        public Entry { aliases=List.copyOf(aliases); }
    }
    public static String normalize(String text) {
        return Normalizer.normalize(text,Normalizer.Form.NFKC).strip().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
    }
    static void require(boolean ok) { if(!ok)throw new IllegalArgumentException("DATA06 definition/approval conflict"); }
    public static void validate(List<Entry> entries) {
        require(!entries.isEmpty()&&entries.size()<=20);
        var keys=new HashSet<String>();var aliases=new HashMap<String,String>();var references=new HashSet<String>();
        for(var entry:entries) {
            var i=entry.ingredient();var n=entry.nutrition();i.validate();n.validate();
            for(var source:List.of(i.provenance(),n.provenance())) {
                require(source.retrievedAt().equals(source.retrievedAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)));
                require(source.updatedAt()==null||source.updatedAt().equals(source.updatedAt().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)));
            }
            require(i.key().matches("data03(?:b)?-[a-z-]+")&&keys.add(i.key()));
            require(i.state()!=FoodState.UNKNOWN&&i.state()==n.state());
            require(entry.archiveHash()!=null&&entry.archiveHash().matches("[0-9a-f]{64}"));
            require(references.add(n.provenance().sourceUrl()+"|"+n.provenance().externalId()+"|"+n.state()));
            require(!entry.aliases().isEmpty());
            for(String alias:entry.aliases()) {
                require(alias!=null&&!normalize(alias).isBlank());String token=normalize(alias);
                String previous=aliases.putIfAbsent(token,i.key());require(previous==null||previous.equals(i.key()));
            }
        }
    }
    /** Wrapper intentionally embeds the unchanged DATA05 validated nutrient-subset format. */
    static Ingredient ingredientDefinition(JsonNode row) {
        var p=row.path("provenance");require(p.path("permissionVerified").isBoolean());
        var source=new Provenance(UsdaOfflineNutrition.text(p,"source"),UsdaOfflineNutrition.text(p,"externalId"),UsdaOfflineNutrition.text(p,"sourceUrl"),UsdaOfflineNutrition.text(p,"license"),p.path("permissionVerified").asBoolean(false),
            p.path("updatedAt").isNull()||p.path("updatedAt").isMissingNode()?null:Instant.parse(p.path("updatedAt").asString()),Instant.parse(UsdaOfflineNutrition.text(p,"retrievedAt")));
        var ingredient=new Ingredient(UsdaOfflineNutrition.text(row,"key"),UsdaOfflineNutrition.text(row,"nameVi"),FoodState.valueOf(UsdaOfflineNutrition.text(row,"state")),source);ingredient.validate();return ingredient;
    }
    public static List<Entry> reviewed(JsonNode document) {
        return reviewed(document,null);
    }
    public static List<Entry> reviewed(JsonNode document,ReferenceRecipePreparation.ApprovedDefinitions context) {
        require(context!=null);context.requireWrapper(document);
        require("DATA-06".equals(document.path("task").asString())&&document.path("approved").isBoolean()&&document.path("approved").asBoolean(false));
        UsdaOfflineNutrition.text(document,"reviewedBy");Instant.parse(UsdaOfflineNutrition.text(document,"reviewedAt"));
        var nutrients=UsdaOfflineNutrition.reviewed(document.path("nutritionSubset"),context);
        require(document.path("ingredients").isArray()&&document.path("ingredients").size()==nutrients.size());
        var rows=new HashMap<String,JsonNode>();
        for(var row:document.path("ingredients")){context.requireIngredient(row);require(rows.put(UsdaOfflineNutrition.text(row,"key"),row)==null);}
        var entries=new ArrayList<Entry>();
        for(var selected:nutrients) {
            var row=rows.get(selected.ingredientKey());require(row!=null&&row.path("approved").isBoolean()&&row.path("approved").asBoolean(false));
            var ingredient=ingredientDefinition(row);
            require(row.path("aliases").isArray());var aliases=new ArrayList<String>();for(var alias:row.path("aliases")) {require(alias.isString());aliases.add(alias.asString());}
            entries.add(new Entry(ingredient,selected.nutrition(),aliases,selected.archiveHash()));
        }
        validate(entries);return List.copyOf(entries);
    }
}
