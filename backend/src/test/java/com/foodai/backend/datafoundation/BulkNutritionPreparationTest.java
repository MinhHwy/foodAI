package com.foodai.backend.datafoundation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import tools.jackson.databind.ObjectMapper;
import static com.foodai.backend.datafoundation.DataModel.*;

class BulkNutritionPreparationTest {
    @Test void selfApprovedSyntheticWrapperCannotProvideAuthority() {
        var mapper=new ObjectMapper();var doc=mapper.createObjectNode();doc.put("task","DATA-06");doc.put("approved",true);doc.put("reviewedBy","QA ONLY");doc.put("reviewedAt","2026-01-01T00:00:00Z");
        var subset=UsdaOfflineNutritionTest.document();doc.set("nutritionSubset",subset);
        var selected=UsdaOfflineNutrition.reviewed(subset).getFirst();
        var i=doc.putArray("ingredients").addObject();i.put("key",selected.ingredientKey());i.put("nameVi","QA carrot, not catalog data");i.put("state",selected.nutrition().state().name());i.put("approved",true);i.putArray("aliases").add("QA carrot");
        var p=i.putObject("provenance");p.put("source","QA ONLY");p.put("externalId","qa-definition");p.put("sourceUrl","https://example.invalid/qa");p.put("license","QA_ONLY");p.put("permissionVerified",true);p.put("retrievedAt","2026-01-01T00:00:00Z");
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.reviewed(doc)); // DATA06 no longer trusts wrapper flags without external context.
        i.put("key","data03b-other");assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.reviewed(doc));
        i.put("key",selected.ingredientKey());doc.put("approved","true");assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.reviewed(doc));
    }
    static BulkNutritionPreparation.Entry entry(String key,String name,String alias,FoodState state) {
        var p=new Provenance("QA ONLY",key,"https://example.invalid/qa","QA_ONLY",true,null,Instant.parse("2026-01-01T00:00:00Z"));
        return new BulkNutritionPreparation.Entry(new Ingredient(key,name,state,p),new Nutrition(BigDecimal.ONE,null,null,null,state,"QA",p),List.of(alias),"a".repeat(64));
    }
    @Test void validNullNutrientsStayNullAndNoAutoApprovalParser()throws Exception {
        var row=entry("data03b-bulk-carrot","Cà rốt","CARROT",FoodState.RAW);
        assertDoesNotThrow(()->BulkNutritionPreparation.validate(List.of(row)));assertNull(row.nutrition().protein());
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.reviewed(new ObjectMapper().readTree("{\"task\":\"DATA-06\",\"approved\":false}")));
    }
    @Test void unicodeCaseSpaceAliasesCannotCollideAcrossKeys() {
        var a=entry("data03b-a","A","  CÀ   RỐT ",FoodState.RAW);var b=entry("data03b-b","B","cà rốt",FoodState.RAW);
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(a,b)));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(a,a)));
    }
    @Test void unknownStateEmptyOversizeAndBlankAliasFail() {
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of()));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(entry("data03b-a","A","A",FoodState.UNKNOWN))));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(entry("data03b-a","A"," ",FoodState.RAW))));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(Collections.nCopies(21,entry("data03b-a","A","A",FoodState.RAW))));
    }
    @Test void unsupportedArchiveAndMismatchedStateRejected() {
        var a=entry("data03b-a","A","A",FoodState.RAW);
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(new BulkNutritionPreparation.Entry(a.ingredient(),a.nutrition(),a.aliases(),"bad"))));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(new BulkNutritionPreparation.Entry(new Ingredient(a.ingredient().key(),"A",FoodState.COOKED,a.ingredient().provenance()),a.nutrition(),a.aliases(),a.archiveHash()))));
        var sameSource=new BulkNutritionPreparation.Entry(new Ingredient("data03b-b","B",FoodState.RAW,a.ingredient().provenance()),a.nutrition(),List.of("B"),a.archiveHash());
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(a,sameSource)));
        var p=a.ingredient().provenance();var precise=new Provenance(p.source(),p.externalId(),p.sourceUrl(),p.license(),true,null,Instant.parse("2026-01-01T00:00:00.123456Z"));
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.validate(List.of(new BulkNutritionPreparation.Entry(new Ingredient(a.ingredient().key(),"A",FoodState.RAW,precise),a.nutrition(),a.aliases(),a.archiveHash()))));
    }
    @Test void backupInstantRoundTripPreservesCanonicalHashes() throws Exception {
        var row=new HashMap<String,Object>();row.put("id",1);row.put("retrieved_at",Instant.parse("2026-11-26T10:44:50.286Z"));row.put("missing",null);
        var backup=new NutritionBatchImporter.BulkSnapshot(new NutritionBatchImporter.Identity("QA","UUID","OWNER","QA@127.0.0.1"),Instant.parse("2026-01-01T00:00:00Z"),List.of(row),List.of(),"a".repeat(64),"b".repeat(64));
        var mapper=new ObjectMapper();var restored=mapper.readValue(mapper.writeValueAsString(backup),NutritionBatchImporter.BulkSnapshot.class);
        assertEquals(NutritionBatchImporter.hash(backup.ingredients()),NutritionBatchImporter.hash(restored.ingredients()));
    }
}
