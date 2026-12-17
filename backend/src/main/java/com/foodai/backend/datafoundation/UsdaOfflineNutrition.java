package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import tools.jackson.databind.JsonNode;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Strict reviewed subset validator. No HTTP, credentials or database access. */
public final class UsdaOfflineNutrition {
    private UsdaOfflineNutrition() {}
    public record Selected(String ingredientKey, Nutrition nutrition, String archiveHash) {}
    static void require(boolean ok) { if (!ok) throw new IllegalArgumentException("DATA05 validation blocked"); }
    static String text(JsonNode n, String key) {
        var value=n.path(key); require(value.isString() && !value.asString().isBlank()); return value.asString();
    }
    static BigDecimal decimal(JsonNode n) {
        if (n.isMissingNode() || n.isNull()) return null;
        require(n.isString() || n.isNumber());
        BigDecimal value=new BigDecimal(n.isString()?n.asString():n.toString());
        require(value.signum()>=0 && value.scale()<=6 && value.compareTo(new BigDecimal("1000000000000"))<0);
        return value;
    }
    public static List<Selected> reviewed(JsonNode document) {
        return reviewed(document,null);
    }
    public static List<Selected> reviewed(JsonNode document,ReferenceRecipePreparation.ApprovedDefinitions context) {
        require("DATA-05".equals(text(document,"task")) && document.path("mappings").isArray() && document.path("sources").isArray());
        String basis=document.has("mappingBasis")?text(document,"mappingBasis"):"EXACT_REFERENCE";
        require(Set.of("EXACT_REFERENCE","ESTIMATED_REFERENCE").contains(basis));
        if(context!=null)context.requireSources(document);
        var result=new ArrayList<Selected>(); var keys=new HashSet<String>();
        for (var row:document.path("mappings")) {
            String status=text(row,"status"); require(Set.of("PENDING","APPROVED","REJECTED").contains(status));
            if(context!=null)require(status.equals("APPROVED"));
            if (!"APPROVED".equals(status)) continue;
            if(row.has("referenceDefinition"))require(basis.equals("ESTIMATED_REFERENCE"));
            if(basis.equals("ESTIMATED_REFERENCE"))ReferenceRecipePreparation.requireApprovedReference(row.path("referenceDefinition"),row,context);
            text(row,"reviewedBy"); Instant.parse(text(row,"reviewedAt"));
            require(row.path("equivalenceVerified").isBoolean() && row.path("equivalenceVerified").asBoolean());
            require(row.path("qualifiersVerified").isBoolean() && row.path("qualifiersVerified").asBoolean());
            require(row.path("issues").isArray() && row.path("issues").isEmpty());
            String key=text(row,"ingredientKey"), id=text(row,"fdcId"), kind=text(row,"dataType"), release=text(row,"release");
            require(key.matches("data03(?:b)?-[a-z-]+") && id.matches("[1-9][0-9]*") && keys.add(key));
            require((kind.equals("FOUNDATION") && release.equals("2026-10")) || (kind.equals("SR_LEGACY") && release.equals("2018-04")));
            String hash=text(row,"archiveSha256"); require(hash.matches("[0-9a-f]{64}"));
            boolean sourceMatch=false;
            for(var source:document.path("sources")) {
                if (kind.equals(source.path("type").asString()) && release.equals(source.path("release").asString())
                        && hash.equals(source.path("sha256").asString()) && "CC0-1.0".equals(source.path("license").asString())
                        && text(row,"retrievedAt").equals(source.path("downloadedAt").asString())) sourceMatch=true;
            }
            require(sourceMatch && new BigDecimal(text(row,"basisGrams")).compareTo(new BigDecimal("100"))==0);
            var state=FoodState.valueOf(text(row,"state"));
            require(state!=FoodState.UNKNOWN && state.name().equals(text(row,"ingredientState")));
            String url=text(row,"sourceUrl"); require(url.equals("https://fdc.nal.usda.gov/food-details/"+id));
            var method=UsdaClient.EnergyMethod.valueOf(text(row,"energyMethod"));
            require(kind.equals("FOUNDATION") ? method!=UsdaClient.EnergyMethod.LEGACY : method==UsdaClient.EnergyMethod.LEGACY);
            if(kind.equals("FOUNDATION")) {
                boolean specific=false;
                for(var raw:row.path("rawNutrients")) if("2048".equals(raw.path("nutrient_id").asString())) specific=true;
                require(method==(specific?UsdaClient.EnergyMethod.ATWATER_SPECIFIC:UsdaClient.EnergyMethod.ATWATER_GENERAL));
            }
            BigDecimal[] values=new BigDecimal[4]; int index=0;
            for(var entry:List.of(Map.entry(method.id,"kcal"),Map.entry(1003,"protein"),Map.entry(1004,"fat"),Map.entry(1005,"carbs"))) {
                require((index==0?"KCAL":"G").equals(row.path("nutrientUnits").path(entry.getKey().toString()).asString()));
                BigDecimal value=decimal(row.path("nutrients").path(entry.getValue()));
                int count=0; JsonNode selected=null;
                for(var raw:row.path("rawNutrients")) if(entry.getKey().toString().equals(raw.path("nutrient_id").asString())) {count++;selected=raw;}
                require(count<=1);
                if(value!=null) {
                    require(selected!=null && id.equals(selected.path("fdc_id").asString()));
                    require(selected.path("loq").isMissingNode() || selected.path("loq").asString().isBlank() || selected.path("loq").asString().equals("0"));
                    require(selected.path("footnote").isMissingNode() || selected.path("footnote").asString().isBlank());
                    var rawValue=decimal(selected.path("amount"));require(rawValue!=null && value.compareTo(rawValue)==0);
                }
                values[index++]=value;
            }
            require(Arrays.stream(values).anyMatch(Objects::nonNull));
            Instant published=null;
            if(!row.path("publicationDate").isNull() && !row.path("publicationDate").isMissingNode())
                published=LocalDate.parse(text(row,"publicationDate")).atStartOfDay(ZoneOffset.UTC).toInstant();
            // Preserve exact download timestamp in manifest; persist explicit DATETIME(3) precision.
            var source=new Provenance("USDA_FDC:"+kind+":"+release,id,url,"CC0-1.0",true,published,
                    Instant.parse(text(row,"retrievedAt")).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
            var n=new Nutrition(values[0],values[1],values[2],values[3],state,method.name(),source);n.validate();
            result.add(new Selected(key,n,hash));
        }
        return List.copyOf(result);
    }
}
