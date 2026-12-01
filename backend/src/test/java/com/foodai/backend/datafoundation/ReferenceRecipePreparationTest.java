package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.*;
import tools.jackson.databind.node.ObjectNode;
import java.nio.file.*;
import java.math.BigDecimal;
import java.util.function.Consumer;
import static com.foodai.backend.datafoundation.DataModel.*;
import static org.junit.jupiter.api.Assertions.*;

/** Real local pending proposals plus explicitly synthetic conversion/review fixtures; no DB/network. */
class ReferenceRecipePreparationTest {
    /** Synthetic authority pin represents Owner-controlled invocation, never catalog data. */
    static class AuthorityFixture {
        final ObjectNode proposal=M.createObjectNode(),manifest=M.createObjectNode(),wrapper=M.createObjectNode(),receipt=M.createObjectNode();
        final ObjectNode nutrientDocument=UsdaOfflineNutritionTest.document(),row=UsdaOfflineNutritionTest.row(nutrientDocument),definition=M.createObjectNode(),ingredient=M.createObjectNode();
        AuthorityFixture() {
            row.put("ingredientKey","data03b-bulk-qa");nutrientDocument.put("mappingBasis","ESTIMATED_REFERENCE");
            proposal.put("task","DATA-06");var original=row.deepCopy();original.put("dataEligibility","SOURCE_ELIGIBLE_PROPOSAL");proposal.putArray("mappings").add(original);
            String by=row.path("reviewedBy").asString(),at=row.path("reviewedAt").asString();
            definition.put("referenceBasis","ESTIMATED_REFERENCE");definition.put("status","APPROVED");definition.put("ingredientKey","data03b-bulk-qa");definition.put("selectedFdcId","123");definition.put("canonicalName","QA definition");definition.put("referenceVersion","QA1");definition.put("limitation","SYNTHETIC_NOT_CATALOG");definition.putArray("conditions").add("QA only edible material");
            for(String name:new String[]{"sourceReview","mappingReview","stateReview"}) {
                var review=definition.putObject(name);review.put("status",name.equals("sourceReview")?"VERIFIED_SOURCE_RECORD":name.equals("mappingReview")?"APPROVED_ESTIMATED_REFERENCE":"APPROVED");review.put("reviewedBy",by);review.put("reviewedAt",at);review.putArray("evidence").add("QA-only evidence");
            }
            ((ObjectNode)definition.path("stateReview")).put("proposedState","RAW");definition.set("sourceRecord",row.deepCopy());definition.put("sourceRecordSha256",ReferenceRecipePreparation.contentHash(row));
            ingredient.put("key","data03b-bulk-qa");ingredient.put("nameVi","QA definition");ingredient.put("state","RAW");ingredient.put("approved",true);ingredient.putArray("aliases").add("QA alias");
            var p=ingredient.putObject("provenance");p.put("source","QA ONLY");p.put("externalId","QA");p.put("sourceUrl","https://example.invalid/qa");p.put("license","QA_ONLY");p.put("permissionVerified",true);p.put("retrievedAt",at);
            definition.set("ingredientDefinition",ingredient.deepCopy());row.set("referenceDefinition",definition.deepCopy());
            wrapper.put("task","DATA-06");wrapper.put("approved",true);wrapper.put("reviewedBy",by);wrapper.put("reviewedAt",at);wrapper.set("nutritionSubset",nutrientDocument);wrapper.putArray("ingredients").add(ingredient.deepCopy());
            manifest.put("task","DATA-06");manifest.put("schemaVersion",1);manifest.putArray("definitions").add(definition.deepCopy());
            receipt.put("task","DATA-06");receipt.put("operation","FINAL_MAPPING_APPROVAL");receipt.put("schemaVersion",1);receipt.put("approved",true);receipt.put("reviewedBy",by);receipt.put("reviewedAt",at);receipt.putArray("approvedKeys").add("data03b-bulk-qa");bind();
        }
        static byte[] bytes(JsonNode node){return node.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);}
        void bind() {
            receipt.put("proposalSha256",ReferenceRecipePreparation.bytesHash(bytes(proposal)));receipt.put("definitionsSha256",ReferenceRecipePreparation.bytesHash(bytes(manifest)));receipt.put("subsetSha256",ReferenceRecipePreparation.bytesHash(bytes(wrapper)));
        }
        String pin(){return ReferenceRecipePreparation.bytesHash(bytes(receipt));}
        ReferenceRecipePreparation.ApprovedDefinitions context(String trustedPin) {
            return ReferenceRecipePreparation.ApprovedDefinitions.fromTrusted(bytes(proposal),bytes(manifest),bytes(wrapper),bytes(receipt),trustedPin);
        }
    }
    @Test void approvedData06ContextAcceptsNewKeyWhileLegacyStillRejectsIt() {
        var f=new AuthorityFixture();var c=f.context(f.pin());
        assertDoesNotThrow(()->ReferenceRecipePreparation.requireApprovedReference(f.definition,f.row,c));
        assertThrows(IllegalArgumentException.class,()->ReferenceRecipePreparation.requireApprovedReference(f.definition,f.row));
        assertEquals(1,BulkNutritionPreparation.reviewed(f.wrapper,c).size());
        assertThrows(IllegalArgumentException.class,()->BulkNutritionPreparation.reviewed(f.wrapper));
    }
    @Test void selfApprovedOrRehashedPayloadCannotReplaceTrustedReceipt() {
        var f=new AuthorityFixture();assertThrows(IllegalArgumentException.class,()->f.context(null));assertThrows(IllegalArgumentException.class,()->f.context("f".repeat(64)));
        String pin=f.pin();f.receipt.put("approved",false);assertThrows(IllegalArgumentException.class,()->f.context(pin));
        assertThrows(IllegalArgumentException.class,()->f.context(f.pin()));
    }
    @Test void receiptVersionTaskTamperAndHoldFailEvenIfHashesRebound() {
        for(String fault:new String[]{"TASK","VERSION","VERSION_STRING","HOLD","SOURCE","STATE","ALIAS","FDC","DUPLICATE"}) {
            var f=new AuthorityFixture();
            switch(fault) {
                case "TASK" -> f.receipt.put("task","OTHER");
                case "VERSION" -> f.receipt.put("schemaVersion",99);
                case "VERSION_STRING" -> f.receipt.put("schemaVersion","1");
                case "HOLD" -> ((ObjectNode)f.proposal.path("mappings").get(0)).put("dataEligibility","HOLD");
                case "SOURCE" -> f.row.put("sourceUrl","https://example.invalid/tamper");
                case "STATE" -> f.row.put("state","COOKED");
                case "ALIAS" -> ((ObjectNode)f.wrapper.path("ingredients").get(0)).putArray("aliases").add("broader alias");
                case "FDC" -> f.row.put("fdcId","999");
                case "DUPLICATE" -> ((tools.jackson.databind.node.ArrayNode)f.manifest.path("definitions")).add(f.definition.deepCopy());
            }
            f.bind();assertThrows(IllegalArgumentException.class,()->f.context(f.pin()),fault);
        }
    }
    @Test void immutableContextRejectsLateMutationAndUnapprovedOrOutsideSubset() {
        var f=new AuthorityFixture();var c=f.context(f.pin());
        f.row.put("fdcId","999");assertThrows(IllegalArgumentException.class,()->UsdaOfflineNutrition.reviewed(f.nutrientDocument,c));
        var fresh=new AuthorityFixture();var other=new AuthorityFixture();other.row.put("status","PENDING");
        assertThrows(IllegalArgumentException.class,()->UsdaOfflineNutrition.reviewed(other.nutrientDocument,fresh.context(fresh.pin())));
        f.ingredient.putArray("aliases").add("new alias");assertThrows(IllegalArgumentException.class,()->c.requireIngredient(f.ingredient));
    }
    @Test void separateApprovedContextsDoNotAuthorizeEachOthersDefinitions() {
        var first=new AuthorityFixture();var firstContext=first.context(first.pin());
        var other=new AuthorityFixture();other.ingredient.put("nameVi","QA OTHER");other.definition.put("canonicalName","QA OTHER");other.definition.set("ingredientDefinition",other.ingredient.deepCopy());other.row.set("referenceDefinition",other.definition.deepCopy());
        ((tools.jackson.databind.node.ArrayNode)other.manifest.path("definitions")).set(0,other.definition.deepCopy());
        ((tools.jackson.databind.node.ArrayNode)other.wrapper.path("ingredients")).set(0,other.ingredient.deepCopy());other.bind();
        var secondContext=other.context(other.pin());
        assertDoesNotThrow(()->ReferenceRecipePreparation.requireApprovedReference(other.definition,other.row,secondContext));
        assertThrows(IllegalArgumentException.class,()->ReferenceRecipePreparation.requireApprovedReference(other.definition,other.row,firstContext));
        assertDoesNotThrow(()->ReferenceRecipePreparation.requireApprovedReference(first.definition,first.row,firstContext));
    }
    static final ObjectMapper M=new ObjectMapper();
    static JsonNode[] proposals() throws Exception {
        Path dir=Path.of("../Database/data/data05");
        return new JsonNode[]{M.readTree(Files.readString(dir.resolve("reference-definitions.pending.json"))),
            M.readTree(Files.readString(dir.resolve("recipe-normalization.pending.json"))),
            M.readTree(Files.readString(dir.resolve("conversions.pending.json")))};
    }
    static ObjectNode definition(JsonNode[] p,String key) {
        for(var d:p[0].path("definitions"))if(key.equals(d.path("ingredientKey").asString()))return (ObjectNode)d;
        throw new AssertionError("Missing definition");
    }
    static void rebind(JsonNode[] p) {
        String hash=ReferenceRecipePreparation.contentHash(p[0]);
        ((ObjectNode)p[1]).put("definitionsSha256",hash);((ObjectNode)p[2]).put("definitionsSha256",hash);
    }
    static void reject(Consumer<JsonNode[]> mutation) throws Exception {
        var p=proposals();mutation.accept(p);rebind(p);
        assertThrows(RuntimeException.class,()->ReferenceRecipePreparation.validate(p[0],p[1],p[2]));
    }
    @Test void realPendingProposalsCrossLanguageHashesAndSelectionAreNotApproval() throws Exception {
        var p=proposals();var s=ReferenceRecipePreparation.validate(p[0],p[1],p[2]);
        assertEquals(10,s.definitions());assertEquals(5,s.recipes());assertEquals(2,s.conversions());
        assertEquals(0,s.approved());assertFalse(s.databaseAccess());assertFalse(s.eligibleForStagingApply());
        for(var c:p[2].path("conversions"))assertTrue(c.path("gramsPerMl").isNull());
        assertThrows(RuntimeException.class,()->ReferenceRecipePreparation.requireApprovedReference(definition(p,"data03b-carrot"),definition(p,"data03b-carrot").path("sourceRecord")));
    }
    @Test void definitionStateAndSourceTamperingFailClosed() throws Exception {
        reject(p->definition(p,"data03-water").put("status","APPROVED"));
        reject(p->((ObjectNode)definition(p,"data03-water").path("stateReview")).put("proposedState","RAW"));
        reject(p->definition(p,"data03b-tofu").put("conditional",false));
        reject(p->definition(p,"data03b-carrot").put("selectedFdcId","169251"));
        reject(p->((ObjectNode)definition(p,"data03b-carrot").path("sourceRecord").path("nutrients")).put("kcal","999"));
        reject(p->((ObjectNode)p[2].path("conversions").get(0)).put("gramsPerMl","1"));
    }
    @Test void recipeChangesCannotHideBehindRecomputedRecipeHash() throws Exception {
        reject(p->((ObjectNode)p[1].path("recipes").get(0).path("proposed")).put("servings",99));
        reject(p->((ObjectNode)p[1].path("recipes").get(0).path("proposed")).putArray("steps").add("Synthetic replacement"));
        reject(p->((ObjectNode)p[1].path("recipes").get(0).path("proposed").path("lines").get(0)).put("quantity",1));
        reject(p->{var r=(ObjectNode)p[1].path("recipes").get(0);r.put("proposedVersionKey",r.path("originalKey").asString());});
        reject(p->{var r=(ObjectNode)p[1].path("recipes").get(0);((ObjectNode)r.path("original")).put("servings","0.00001");
            ((ObjectNode)r.path("proposed")).put("servings","0.00001");r.put("originalSha256",ReferenceRecipePreparation.contentHash(r.path("original")));});
    }
    static ObjectNode conversion() {
        return (ObjectNode)M.readTree("""
        {"ingredientKey":"data03-water","selectedFdcId":"174158","referenceVersion":"TEST_ONLY_v1",
        "conditions":"SYNTHETIC_NOT_FOR_CATALOG","status":"APPROVED","reviewedBy":"TEST_ONLY",
        "reviewedAt":"2026-11-26T00:00:00Z","gramsPerMl":"0.8",
        "source":{"reviewStatus":"VERIFIED_SOURCE_MEASURE","recordId":"TEST_ONLY_RATIO","fdcId":"174158",
        "name":"SYNTHETIC_UNIT_TEST","url":"https://example.invalid/test-only","license":"TEST_ONLY",
        "permissionVerified":true,"retrievedAt":"2026-11-26T00:00:00Z","massUnit":"g","volumeUnit":"mL","mass":"8","volume":"10"}}
        """);
    }
    static BigDecimal mass(String amount,Unit unit,ObjectNode c) {
        return ReferenceRecipePreparation.reviewedMass(new BigDecimal(amount),unit,"data03-water","TEST_ONLY_v1","SYNTHETIC_NOT_FOR_CATALOG","TEST_ONLY_RATIO",c);
    }
    @Test void mlAndLHaveSameMassWithoutDefaultDensityOrDoubleScaling() {
        assertEquals(0,new BigDecimal("80").compareTo(mass("100",Unit.ML,conversion())));
        assertEquals(0,mass("100",Unit.ML,conversion()).compareTo(mass("0.1",Unit.L,conversion())));
        assertEquals(0,new BigDecimal("0.000001").compareTo(mass("0.00000125",Unit.ML,conversion())));
        assertEquals(0,new BigDecimal("999999999999.999999").compareTo(mass("1249999999999.99999875",Unit.ML,conversion())));
    }
    @Test void conversionRequiresExactProductVersionConditionsSourceUnitsAndReview() {
        for(String field:new String[]{"ingredientKey","selectedFdcId","referenceVersion","conditions","status","reviewedAt"}) {
            var c=conversion();c.put(field,"WRONG");assertThrows(RuntimeException.class,()->mass("1",Unit.ML,c),field);
        }
        for(String field:new String[]{"fdcId","recordId","massUnit","volumeUnit","reviewStatus","url"}) {
            var c=conversion();((ObjectNode)c.path("source")).put(field,"WRONG");assertThrows(RuntimeException.class,()->mass("1",Unit.ML,c),field);
        }
        var c=conversion();((ObjectNode)c.path("source")).put("permissionVerified",false);
        assertThrows(RuntimeException.class,()->mass("1",Unit.ML,c));
        assertThrows(RuntimeException.class,()->mass("1",Unit.G,conversion()));
    }
    @Test void nonPositiveNonRepresentableAndRoundedConversionsAreRejected() {
        for(String amount:new String[]{"0","-1","0.0000001","1250000000000"})assertThrows(RuntimeException.class,()->mass(amount,Unit.ML,conversion()),amount);
        for(String factor:new String[]{"0","-1","1","0.8000001"}) {
            var c=conversion();c.put("gramsPerMl",factor);assertThrows(RuntimeException.class,()->mass("1",Unit.ML,c));
        }
        var c=conversion();((ObjectNode)c.path("source")).put("mass","1").put("volume","3");c.put("gramsPerMl","0.333333");
        assertThrows(RuntimeException.class,()->mass("1",Unit.ML,c));
    }
}
