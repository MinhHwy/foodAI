package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import tools.jackson.databind.*;
import tools.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;

/** Synthetic source values for validation only; not catalog data. */
class UsdaOfflineNutritionTest {
    @Test void manifestContextDoesNotAllowExactFallbackOrChangedSourceAndQualifiers() {
        for(String fault:java.util.List.of("EXACT","UNIT","NUTRIENT","QUALIFIER","METHOD","SOURCE")) {
            var f=new ReferenceRecipePreparationTest.AuthorityFixture();var c=f.context(f.pin());
            switch(fault) {
                case "EXACT" -> f.nutrientDocument.put("mappingBasis","EXACT_REFERENCE");
                case "UNIT" -> ((ObjectNode)f.row.path("nutrientUnits")).put("1003","MG");
                case "NUTRIENT" -> ((ObjectNode)f.row.path("nutrients")).put("protein","999");
                case "QUALIFIER" -> f.row.put("qualifiersVerified",false);
                case "METHOD" -> f.row.put("energyMethod","ATWATER_SPECIFIC");
                case "SOURCE" -> ((ObjectNode)f.nutrientDocument.path("sources").get(0)).put("sha256","f".repeat(64));
            }
            assertThrows(IllegalArgumentException.class,()->UsdaOfflineNutrition.reviewed(f.nutrientDocument,c),fault);
        }
    }
    @Test void estimatedNullEnergyRemainsPartialWithoutRaw1008Substitution() {
        var f=new ReferenceRecipePreparationTest.AuthorityFixture();
        // Synthetic Foundation record mimics missing selected Atwater energy; not a new real approval.
        f.row.put("dataType","FOUNDATION");f.row.put("release","2026-10");f.row.put("energyMethod","ATWATER_GENERAL");
        ((ObjectNode)f.nutrientDocument.path("sources").get(0)).put("type","FOUNDATION").put("release","2026-10");
        ((ObjectNode)f.row.path("nutrientUnits")).put("2047","KCAL");((ObjectNode)f.row.path("nutrients")).putNull("kcal");
        var original=(ObjectNode)f.proposal.path("mappings").get(0);
        for(String field:java.util.List.of("dataType","release","energyMethod","nutrientUnits","nutrients"))original.set(field,f.row.path(field).deepCopy());
        var source=f.row.deepCopy();source.remove("referenceDefinition");f.definition.set("sourceRecord",source);f.definition.put("sourceRecordSha256",ReferenceRecipePreparation.contentHash(source));
        f.row.set("referenceDefinition",f.definition.deepCopy());((tools.jackson.databind.node.ArrayNode)f.manifest.path("definitions")).set(0,f.definition.deepCopy());f.bind();
        var selected=UsdaOfflineNutrition.reviewed(f.nutrientDocument,f.context(f.pin())).getFirst();
        assertNull(selected.nutrition().kcal());assertNotNull(selected.nutrition().protein());
    }
    static final ObjectMapper M=new ObjectMapper();
    static ObjectNode document() {
        return (ObjectNode)M.readTree("""
        {"task":"DATA-05","sources":[{"type":"SR_LEGACY","release":"2018-04","license":"CC0-1.0",
        "sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","downloadedAt":"2026-11-26T00:00:00Z"}],
        "mappings":[{"ingredientKey":"data03b-carrot","status":"APPROVED","fdcId":"123","description":"Synthetic raw fixture",
        "reviewedBy":"QA_FIXTURE_ONLY","reviewedAt":"2026-11-26T00:00:00Z","equivalenceVerified":true,"qualifiersVerified":true,"issues":[],
        "dataType":"SR_LEGACY","release":"2018-04","basisGrams":"100","state":"RAW","ingredientState":"RAW",
        "sourceUrl":"https://fdc.nal.usda.gov/food-details/123","retrievedAt":"2026-11-26T00:00:00Z","publicationDate":null,
        "archiveSha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        "energyMethod":"LEGACY","nutrientUnits":{"1008":"KCAL","1003":"G","1004":"G","1005":"G"},
        "nutrients":{"kcal":"12.5","protein":"0","fat":null,"carbs":null},
        "rawNutrients":[{"fdc_id":"123","nutrient_id":"1008","amount":"12.5"},{"fdc_id":"123","nutrient_id":"1003","amount":"0"}]}]}
        """);
    }
    static ObjectNode row(ObjectNode d) {return (ObjectNode)d.path("mappings").get(0);}
    static ObjectNode estimatedDocument() {
        var d=document();d.put("mappingBasis","ESTIMATED_REFERENCE");var r=row(d);
        r.put("fdcId","2258586").put("sourceUrl","https://fdc.nal.usda.gov/food-details/2258586");
        for(var n:r.path("rawNutrients"))((ObjectNode)n).put("fdc_id","2258586");
        // Synthetic values/review only; this test never exports or approves real records.
        var source=r.deepCopy();var def=M.createObjectNode();
        def.put("ingredientKey","data03b-carrot").put("selectedFdcId","2258586").put("status","APPROVED")
            .put("referenceBasis","ESTIMATED_REFERENCE").put("canonicalName","TEST_ONLY_CARROT")
            .put("referenceVersion","TEST_ONLY_v1").put("limitation","SYNTHETIC_NOT_FOR_CATALOG")
            .put("sourceRecordSha256",ReferenceRecipePreparation.contentHash(source));
        def.putArray("conditions").add("TEST_ONLY");def.set("sourceRecord",source);
        for(String key:new String[]{"sourceReview","mappingReview","stateReview"}) {
            var review=def.putObject(key);review.put("status",key.equals("sourceReview")?"VERIFIED_SOURCE_RECORD":key.equals("mappingReview")?"APPROVED_ESTIMATED_REFERENCE":"APPROVED")
                .put("reviewedBy","TEST_ONLY").put("reviewedAt","2026-11-26T00:00:00Z");
            review.putArray("evidence").add("TEST_ONLY_NO_REAL_APPROVAL");
            if(key.equals("stateReview"))review.put("proposedState","RAW");
        }
        r.set("referenceDefinition",def);return d;
    }
    @Test void estimatedBasisRequiresIndependentSourceMappingAndStateDecisions() {
        assertEquals(1,UsdaOfflineNutrition.reviewed(estimatedDocument()).size());
        for(String key:new String[]{"sourceReview","mappingReview","stateReview"}) {
            var d=estimatedDocument();((ObjectNode)row(d).path("referenceDefinition").path(key)).put("status","PENDING");
            assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d),key);
        }
        var d=estimatedDocument();row(d).remove("referenceDefinition");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
        var exact=estimatedDocument();exact.remove("mappingBasis");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(exact));
    }
    @Test void estimatedReferenceCannotMixSourceNutrientsOrBypassOriginalStateAndQualifierGuards() {
        var d=estimatedDocument();((ObjectNode)row(d).path("nutrients")).put("kcal","15");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
        var s=estimatedDocument();row(s).put("ingredientState","UNKNOWN");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(s));
        var q=estimatedDocument();row(q).put("qualifiersVerified",false);assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(q));
        var e=estimatedDocument();row(e).put("equivalenceVerified",false);assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(e));
        var no=estimatedDocument();row(no).put("status","PENDING");assertTrue(UsdaOfflineNutrition.reviewed(no).isEmpty());
    }
    @Test void strictIdentityUnitsValuesAndProvenance() {
        var n=UsdaOfflineNutrition.reviewed(document()).getFirst().nutrition();
        assertEquals(new BigDecimal("12.5"),n.kcal());assertEquals(BigDecimal.ZERO,n.protein());assertNull(n.fat());
        assertEquals("USDA_FDC:SR_LEGACY:2018-04",n.provenance().source());assertEquals("123",n.provenance().externalId());assertNull(n.provenance().updatedAt());
    }
    @Test void pendingIsNotImported() {var d=document();row(d).put("status","PENDING");assertTrue(UsdaOfflineNutrition.reviewed(d).isEmpty());}
    @Test void invalidIdentityStateReviewAndHashAreRejected() {
        for(String key:new String[]{"fdcId","state","ingredientState","archiveSha256","sourceUrl","release","energyMethod","basisGrams"}) {
            var d=document();row(d).put(key,"BAD");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d),key);
        }
        var d=document();row(d).put("equivalenceVerified",false);assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
        var blank=document();row(blank).put("reviewedBy","");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(blank));
    }
    @Test void unitMismatchAllNullAndNumericBoundsReject() {
        var d=document();((ObjectNode)row(d).path("nutrientUnits")).put("1008","G");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
        for(String value:new String[]{"-1","1.1234567","1000000000000","NaN"}) {
            var v=document();((ObjectNode)row(v).path("nutrients")).put("kcal",value);assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(v));
        }
        var v=document();var nutrients=(ObjectNode)row(v).path("nutrients");nutrients.putNull("kcal");nutrients.putNull("protein");
        assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(v));
    }
    @Test void rawRecordMismatchDuplicateAndLoqReject() {
        var d=document();((ObjectNode)row(d).path("rawNutrients").get(0)).put("fdc_id","124");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
        var v=document();((ObjectNode)row(v).path("rawNutrients").get(1)).put("loq","0.1");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(v));
        var w=document();((tools.jackson.databind.node.ArrayNode)row(w).path("rawNutrients")).add(row(w).path("rawNutrients").get(0).deepCopy());
        assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(w));
    }
    @Test void missingSourceValueCannotBeInvented() {
        var d=document();((ObjectNode)row(d).path("nutrients")).put("fat","1");assertThrows(RuntimeException.class,()->UsdaOfflineNutrition.reviewed(d));
    }
    @Test void persistenceTimestampUsesExplicitMillisWhileSourceRetainsExactDownloadTime() {
        var d=document();String exact="2026-11-26T00:00:00.123456Z";
        row(d).put("retrievedAt",exact);((ObjectNode)d.path("sources").get(0)).put("downloadedAt",exact);
        assertEquals("2026-11-26T00:00:00.123Z",UsdaOfflineNutrition.reviewed(d).getFirst().nutrition().provenance().retrievedAt().toString());
        assertEquals(exact,row(d).path("retrievedAt").asString());
    }
}
