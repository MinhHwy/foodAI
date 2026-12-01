package com.foodai.backend.datafoundation;

import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import tools.jackson.databind.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Pure offline proposals. Never creates a bean, connection, approval or catalog entry. */
public final class ReferenceRecipePreparation {
    private ReferenceRecipePreparation() {}
    static final Map<String,String> SELECTIONS=Map.ofEntries(
        Map.entry("data03-water","174158"),Map.entry("data03b-button-mushroom","169251"),
        Map.entry("data03b-carrot","2258586"),Map.entry("data03b-cooking-oil","171411"),
        Map.entry("data03b-cucumber","2346406"),Map.entry("data03b-salt","173468"),
        Map.entry("data03b-scallion","170005"),Map.entry("data03b-sugar","169655"),
        Map.entry("data03b-tofu","172476"),Map.entry("data03b-tomato","170457"));
    public record Summary(String mode,int definitions,int recipes,int conversions,int approved,
                          boolean eligibleForStagingApply,boolean databaseAccess) {}
    static void require(boolean ok) {if(!ok)throw new IllegalArgumentException("DATA05 reference proposal blocked");}
    static String text(JsonNode n,String k) {return UsdaOfflineNutrition.text(n,k);}
    static boolean hashString(String s) {return s.matches("[0-9a-f]{64}");}
    static String canonical(JsonNode n) {
        if(n.isObject())return "{"+String.join(",",n.properties().stream().sorted(Map.Entry.comparingByKey())
            .map(e->new ObjectMapper().writeValueAsString(e.getKey())+":"+canonical(e.getValue())).toList())+"}";
        if(n.isArray()){var values=new ArrayList<String>();n.forEach(v->values.add(canonical(v)));return "["+String.join(",",values)+"]";}
        return n.toString();
    }
    public static String contentHash(JsonNode n) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical(n).getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    static void header(JsonNode n) {
        require("DATA-05".equals(text(n,"task")) && "REFERENCE_REVIEW_ONLY".equals(text(n,"mode"))
            && n.path("schemaVersion").asInt()==1 && "PENDING".equals(text(n,"status")));
        if(n.has("eligibleForStagingApply"))require(n.path("eligibleForStagingApply").isBoolean() && !n.path("eligibleForStagingApply").asBoolean());
    }
    static BigDecimal quantity(JsonNode n,int scale) {
        var q=UsdaOfflineNutrition.decimal(n);require(q!=null && q.signum()>0);
        require(q.stripTrailingZeros().scale()<=scale);return q;
    }
    public static Summary validate(JsonNode definitions,JsonNode recipes,JsonNode conversions) {
        header(definitions);header(recipes);header(conversions);
        require(hashString(text(definitions,"sourceMappingSha256")) && definitions.path("definitions").isArray());
        require(contentHash(definitions).equals(text(recipes,"definitionsSha256")) && contentHash(definitions).equals(text(conversions,"definitionsSha256")));
        var seen=new HashSet<String>();var targetKeys=new HashSet<String>();var records=new HashMap<String,JsonNode>();
        for(var d:definitions.path("definitions")) {
            String key=text(d,"ingredientKey");require(seen.add(key) && Objects.equals(SELECTIONS.get(key),text(d,"selectedFdcId")));
            text(d,"canonicalName");text(d,"referenceVersion");require("ESTIMATED_REFERENCE".equals(text(d,"referenceBasis")));
            require("PENDING".equals(text(d,"status")) && "OWNER_SELECTED_CANDIDATE".equals(text(d,"selectionStatus")));
            require(targetKeys.add(text(d,"proposedIngredientKey")) && !key.equals(text(d,"proposedIngredientKey")));
            for(String review:List.of("sourceReview","mappingReview"))require("PENDING".equals(text(d.path(review),"status")));
            var state=d.path("stateReview");require("PENDING".equals(text(state,"status")));text(state,"rationale");
            String old=text(state,"originalState");FoodState.valueOf(old);
            var proposed=state.path("proposedState");
            if(!proposed.isNull() && !proposed.isMissingNode()) {
                // Preparation never resolves an unknown original state on its own.
                require(!old.equals("UNKNOWN") && old.equals(proposed.asString()));
            }
            var raw=d.path("sourceRecord");require(raw.isObject() && contentHash(raw).equals(text(d,"sourceRecordSha256")));
            require(key.equals(text(raw,"ingredientKey")) && text(d,"selectedFdcId").equals(text(raw,"fdcId"))
                && old.equals(text(raw,"ingredientState")) && "PENDING".equals(text(raw,"status")));
            if(!proposed.isNull() && !proposed.isMissingNode())require(proposed.asString().equals(text(raw,"state")));
            require(d.path("conditions").isArray() && !d.path("conditions").isEmpty());
            if(key.equals("data03b-tofu"))require(d.path("conditional").isBoolean() && d.path("conditional").asBoolean());
            records.put(key,d);
        }
        require(seen.equals(SELECTIONS.keySet()));
        var unresolved=new HashSet<String>();for(var u:definitions.path("unresolved")){require("PENDING".equals(text(u,"status")));require(unresolved.add(text(u,"ingredientKey")));}
        require(unresolved.equals(Set.of("data03-hmong-mustard-greens","data03b-pumpkin","data03b-rice-vinegar")));
        require(recipes.path("recipes").isArray() && !recipes.path("recipes").isEmpty());var versions=new HashSet<String>();var originalKeys=new HashSet<String>();
        for(var p:recipes.path("recipes")) {
            var original=p.path("original");var proposed=p.path("proposed");
            String key=text(p,"originalKey");require(originalKeys.add(key) && key.equals(text(original,"key")) && contentHash(original).equals(text(p,"originalSha256")));
            String version=text(p,"proposedVersionKey");require(!key.equals(version) && version.equals(text(proposed,"key")) && versions.add(version));
            require(version.equals(key+"-data05-reference-v1") && text(proposed,"title").equals(text(original,"title")+" [tham chiếu USDA — đề xuất]"));
            require("PENDING".equals(text(p,"status")) && p.path("eligibleForStagingApply").isBoolean() && !p.path("eligibleForStagingApply").asBoolean());
            require(quantity(original.path("servings"),4).compareTo(new BigDecimal("100000000"))<0);
            require(original.path("servings").equals(proposed.path("servings")) && original.path("steps").equals(proposed.path("steps")));
            require(original.path("steps").isArray() && !original.path("steps").isEmpty());
            for(var step:original.path("steps"))require(step.isString() && !step.asString().isBlank());
            var lines=original.path("lines");require(lines.isArray() && !lines.isEmpty() && lines.size()==proposed.path("lines").size() && lines.size()==p.path("changes").size());
            var lineKeys=new HashSet<String>();
            for(int i=0;i<lines.size();i++) {
                var before=lines.get(i);var after=proposed.path("lines").get(i);var change=p.path("changes").get(i);
                require(before.equals(change.path("before")) && after.equals(change.path("after")) && "PENDING".equals(text(change,"status")));
                String ingredient=text(before,"ingredientKey");var d=records.get(ingredient);
                require(lineKeys.add(ingredient) && ingredient.equals(text(change,"originalIngredientKey")));
                require(text(after,"ingredientKey").equals(d==null?ingredient:text(d,"proposedIngredientKey")));
                var expectedLine=(tools.jackson.databind.node.ObjectNode)before.deepCopy();
                expectedLine.put("ingredientKey",d==null?ingredient:text(d,"proposedIngredientKey"));require(expectedLine.equals(after));
                require(d==null?change.path("proposedState").isNull():change.path("proposedState").equals(d.path("stateReview").path("proposedState")));
                var q=quantity(before.path("quantity"),6);var unit=Unit.valueOf(text(before,"unit"));
                // Generated review proposal preserves input quantity/unit; approved conversion
                // produces a separate gram suggestion, never rewrites this source line silently.
                require(before.path("quantity").equals(after.path("quantity")) && before.path("unit").equals(after.path("unit")));
                var gram=change.path("gramProposal");
                if(unit==Unit.G || unit==Unit.KG)require(gram.isString() && quantity(gram,6).compareTo(RecipeCalculator.grams(q,unit,null))==0);
                else require(gram.isNull());
            }
        }
        var conversionKeys=new HashSet<String>();require(conversions.path("conversions").isArray());
        for(var c:conversions.path("conversions")) {
            String key=text(c,"ingredientKey");require(conversionKeys.add(key) && Objects.equals(SELECTIONS.get(key),text(c,"selectedFdcId")));
            require(text(c,"referenceVersion").equals(text(records.get(key),"referenceVersion")));
            require("PENDING".equals(text(c,"status")) && c.path("gramsPerMl").isNull() && c.path("source").isNull());
            // Candidate source observations may exist separately; they are not an approved factor.
        }
        require(conversionKeys.equals(Set.of("data03-water","data03b-cooking-oil")));
        return new Summary("REFERENCE_REVIEW_ONLY",seen.size(),versions.size(),conversionKeys.size(),0,false,false);
    }
    /** Only an explicitly reviewed, product/version/condition-bound conversion can be used. */
    public static BigDecimal reviewedMass(BigDecimal amount,Unit unit,String ingredientKey,String version,String conditions,
                                          String expectedSourceId,JsonNode c) {
        require(unit==Unit.ML || unit==Unit.L);positive(amount);
        require("APPROVED".equals(text(c,"status")) && ingredientKey.equals(text(c,"ingredientKey"))
            && version.equals(text(c,"referenceVersion")) && conditions.equals(text(c,"conditions")));
        require(Objects.equals(SELECTIONS.get(ingredientKey),text(c,"selectedFdcId")));
        text(c,"reviewedBy");Instant.parse(text(c,"reviewedAt"));
        var source=c.path("source");require("VERIFIED_SOURCE_MEASURE".equals(text(source,"reviewStatus")) && expectedSourceId.equals(text(source,"recordId")));
        require(text(c,"selectedFdcId").equals(text(source,"fdcId")));
        require("g".equals(text(source,"massUnit")) && "mL".equals(text(source,"volumeUnit")));
        var mass=quantity(source.path("mass"),6);var volume=quantity(source.path("volume"),6);
        var factor=quantity(c.path("gramsPerMl"),6);require(factor.compareTo(mass.divide(volume,6,RoundingMode.UNNECESSARY).stripTrailingZeros())==0);
        var provenance=new Provenance(text(source,"name"),text(source,"recordId"),text(source,"url"),text(source,"license"),
            source.path("permissionVerified").isBoolean() && source.path("permissionVerified").asBoolean(),null,Instant.parse(text(source,"retrievedAt")));
        var value=RecipeCalculator.grams(amount,unit,new RecipeCalculator.Conversion(unit==Unit.L?factor.multiply(new BigDecimal("1000")):factor,provenance));
        require(value.compareTo(new BigDecimal("1000000000000"))<0 && value.stripTrailingZeros().scale()<=6);
        return value;
    }
    public static void requireApprovedReference(JsonNode definition,JsonNode row) {
        requireApprovedReference(definition,row,null);
    }
    public static void requireApprovedReference(JsonNode definition,JsonNode row,ApprovedDefinitions context) {
        require("ESTIMATED_REFERENCE".equals(text(definition,"referenceBasis")) && "APPROVED".equals(text(definition,"status")));
        require(text(row,"ingredientKey").equals(text(definition,"ingredientKey")) && text(row,"fdcId").equals(text(definition,"selectedFdcId")));
        if(context==null)require(Objects.equals(SELECTIONS.get(text(row,"ingredientKey")),text(row,"fdcId")));
        else context.requireRow(definition,row);
        text(definition,"canonicalName");text(definition,"referenceVersion");text(definition,"limitation");
        require(definition.path("conditions").isArray() && !definition.path("conditions").isEmpty());
        for(var pair:List.of(Map.entry("sourceReview","VERIFIED_SOURCE_RECORD"),Map.entry("mappingReview","APPROVED_ESTIMATED_REFERENCE"),Map.entry("stateReview","APPROVED"))) {
            var review=definition.path(pair.getKey());require(pair.getValue().equals(text(review,"status")));text(review,"reviewedBy");Instant.parse(text(review,"reviewedAt"));
            require(review.path("evidence").isArray() && !review.path("evidence").isEmpty());
        }
        require(text(row,"state").equals(text(definition.path("stateReview"),"proposedState")) && !text(row,"state").equals("UNKNOWN"));
        var source=definition.path("sourceRecord");require(contentHash(source).equals(text(definition,"sourceRecordSha256")));
        if(text(row,"ingredientKey").equals("data03b-tofu")) {
            require(definition.path("conditional").isBoolean() && definition.path("conditional").asBoolean());
            require(definition.path("mappingReview").path("conditionsSatisfied").isBoolean() && definition.path("mappingReview").path("conditionsSatisfied").asBoolean());
            require(definition.path("mappingReview").path("referenceRecipeKeys").isArray() && !definition.path("mappingReview").path("referenceRecipeKeys").isEmpty());
        }
        for(String field:List.of("ingredientKey","fdcId","dataType","release","sourceUrl","archiveSha256","energyMethod","basisGrams","state","nutrientUnits","nutrients","rawNutrients"))require(source.path(field).equals(row.path(field)));
    }

    /** Immutable task-local authority, never constructed from an unpinned payload approval flag. */
    public static final class ApprovedDefinitions {
        private final Map<String,JsonNode> definitions,rows,ingredients;
        private final JsonNode sources;
        private final String reviewedBy,reviewedAt;
        private ApprovedDefinitions(Map<String,JsonNode> definitions,Map<String,JsonNode> rows,Map<String,JsonNode> ingredients,JsonNode sources) {
            this.definitions=Map.copyOf(definitions);this.rows=Map.copyOf(rows);this.ingredients=Map.copyOf(ingredients);this.sources=sources.deepCopy();
            var first=rows.values().iterator().next();this.reviewedBy=text(first,"reviewedBy");this.reviewedAt=text(first,"reviewedAt");
        }
        public void requireSources(JsonNode document) {
            require("ESTIMATED_REFERENCE".equals(document.path("mappingBasis").asString())&&sources.equals(document.path("sources")));
        }
        void requireRow(JsonNode definition,JsonNode row) {
            String key=text(row,"ingredientKey");require(definitions.containsKey(key)&&definitions.get(key).equals(definition)&&rows.get(key).equals(row));
        }
        public void requireIngredient(JsonNode ingredient) {
            require(ingredient.equals(ingredients.get(text(ingredient,"key"))));
        }
        public void requireWrapper(JsonNode document) {
            require(reviewedBy.equals(text(document,"reviewedBy"))&&reviewedAt.equals(text(document,"reviewedAt")));
        }
        /** trustedReceiptHash must come from the Owner-controlled invocation, never the document. */
        public static ApprovedDefinitions fromTrusted(byte[] proposalBytes,byte[] definitionBytes,byte[] subsetBytes,byte[] receiptBytes,String trustedReceiptHash) {
            require(trustedReceiptHash!=null&&hashString(trustedReceiptHash)&&bytesHash(receiptBytes).equals(trustedReceiptHash));
            var mapper=new ObjectMapper();var receipt=mapper.readTree(receiptBytes);var proposal=mapper.readTree(proposalBytes);var manifest=mapper.readTree(definitionBytes);var subset=mapper.readTree(subsetBytes);
            require("DATA-06".equals(text(receipt,"task"))&&"FINAL_MAPPING_APPROVAL".equals(text(receipt,"operation"))&&receipt.path("schemaVersion").toString().equals("1"));
            require(receipt.path("approved").isBoolean()&&receipt.path("approved").asBoolean());text(receipt,"reviewedBy");Instant.parse(text(receipt,"reviewedAt"));
            require(bytesHash(proposalBytes).equals(text(receipt,"proposalSha256"))&&bytesHash(definitionBytes).equals(text(receipt,"definitionsSha256"))&&bytesHash(subsetBytes).equals(text(receipt,"subsetSha256")));
            require("DATA-06".equals(text(proposal,"task"))&&"DATA-06".equals(text(manifest,"task"))&&manifest.path("schemaVersion").toString().equals("1")&&"DATA-06".equals(text(subset,"task")));
            require(subset.path("approved").isBoolean()&&subset.path("approved").asBoolean());
            var definitions=new HashMap<String,JsonNode>();var rows=new HashMap<String,JsonNode>();var ingredients=new HashMap<String,JsonNode>();var eligible=new HashMap<String,JsonNode>();
            require(proposal.path("mappings").isArray()&&manifest.path("definitions").isArray()&&subset.path("ingredients").isArray()&&receipt.path("approvedKeys").isArray());
            for(var row:proposal.path("mappings"))if("SOURCE_ELIGIBLE_PROPOSAL".equals(row.path("dataEligibility").asString()))require(eligible.put(text(row,"ingredientKey"),row)==null);
            for(var definition:manifest.path("definitions"))require(definitions.put(text(definition,"ingredientKey"),definition.deepCopy())==null);
            for(var row:subset.path("nutritionSubset").path("mappings"))require(rows.put(text(row,"ingredientKey"),row.deepCopy())==null);
            var aliases=new HashMap<String,String>();
            for(var ingredient:subset.path("ingredients")) {
                String key=text(ingredient,"key");require(ingredients.put(key,ingredient.deepCopy())==null&&ingredient.path("aliases").isArray());
                require(ingredient.path("approved").isBoolean()&&ingredient.path("approved").asBoolean());
                for(var alias:ingredient.path("aliases")) {require(alias.isString()&&!alias.asString().isBlank());String previous=aliases.putIfAbsent(BulkNutritionPreparation.normalize(alias.asString()),key);require(previous==null||previous.equals(key));}
            }
            var allowed=new HashSet<String>();for(var key:receipt.path("approvedKeys")){require(key.isString()&&allowed.add(key.asString()));}
            require(!allowed.isEmpty()&&allowed.size()<=150&&allowed.equals(rows.keySet())&&allowed.equals(definitions.keySet())&&allowed.equals(ingredients.keySet()));
            var fdcIds=new HashSet<String>();
            for(String key:allowed) {
                var row=rows.get(key);var original=eligible.get(key);var definition=definitions.get(key);require(original!=null&&fdcIds.add(text(row,"fdcId")));
                require(text(receipt,"reviewedBy").equals(text(row,"reviewedBy"))&&text(receipt,"reviewedAt").equals(text(row,"reviewedAt")));
                require("APPROVED".equals(text(row,"status"))&&definition.equals(row.path("referenceDefinition"))&&definition.path("ingredientDefinition").equals(ingredients.get(key)));
                require(text(ingredients.get(key),"state").equals(text(row,"state"))&&text(ingredients.get(key),"nameVi").equals(text(definition,"canonicalName")));
                for(String field:List.of("ingredientKey","fdcId","dataType","release","sourceUrl","archiveSha256","energyMethod","basisGrams","state","nutrientUnits","nutrients","rawNutrients","retrievedAt","publicationDate"))require(original.path(field).equals(row.path(field)));
            }
            var context=new ApprovedDefinitions(definitions,rows,ingredients,subset.path("nutritionSubset").path("sources"));
            var selected=UsdaOfflineNutrition.reviewed(subset.path("nutritionSubset"),context);require(selected.size()==allowed.size());
            var checked=new ArrayList<BulkNutritionPreparation.Entry>();
            for(var item:selected) {
                var raw=ingredients.get(item.ingredientKey());var aliasesForItem=new ArrayList<String>();raw.path("aliases").forEach(a->aliasesForItem.add(a.asString()));
                checked.add(new BulkNutritionPreparation.Entry(BulkNutritionPreparation.ingredientDefinition(raw),item.nutrition(),aliasesForItem,item.archiveHash()));
            }
            for(int start=0;start<checked.size();start+=20)BulkNutritionPreparation.validate(checked.subList(start,Math.min(start+20,checked.size())));
            return context;
        }
    }
    public static String bytesHash(byte[] bytes) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
