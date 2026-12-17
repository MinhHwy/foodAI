package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import tools.jackson.databind.*;
import tools.jackson.databind.node.*;

/** Synthetic data only. Nothing here is a real merchant quote or a catalog approval. */
class PriceCatalogPreparationTest {
    @Test void rh1V3ImportRejectsMissingOrLegacyTypedFieldsBeforeAuthority()throws Exception{
        for(String fault:List.of("basis_missing","basis_null","basis_legacy","condition_missing","condition_null","upper_missing","upper_null")){
            var f=new Fixture();byte[] registry=chainFixture(f);var q=(ObjectNode)f.doc.path("observations").get(0);
            switch(fault){
                case "basis_missing"->q.remove("costBasis");case "basis_null"->q.putNull("costBasis");case "basis_legacy"->q.put("costBasis","LEGACY_UNSPECIFIED");
                case "condition_missing"->q.remove("conditions");case "condition_null"->q.putNull("conditions");
                default->{q.put("kind","INTERVAL_SOURCE").put("lower","10000").put("upper","20000").put("intervalEvidenceSha256","d".repeat(64));q.remove("amount");if(fault.equals("upper_missing"))q.remove("upper");else q.putNull("upper");}
            }
            assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(M.writeValueAsBytes(f.doc),f.contextBytes,registry,CLOCK),fault);
        }
    }
    @Test void fc01ActualCliOfflineReceiptAndRecoveryNeverRequireCredentials(@org.junit.jupiter.api.io.TempDir Path temp)throws Exception{
        var f=new Fixture();byte[] registry=chainFixture(f);
        Instant liveNow=Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        var q=(ObjectNode)f.doc.path("observations").get(0);
        q.put("observedAt",liveNow.toString()).put("retrievedAt",liveNow.toString())
            .put("validUntil",liveNow.plus(Duration.ofDays(6)).toString()).put("expiryEvidenceSha256","c".repeat(64));
        byte[] document=M.writeValueAsBytes(f.doc);var prepared=PriceCatalogPreparation.parse(document,f.contextBytes,registry,Clock.fixed(liveNow,ZoneOffset.UTC));byte[] receipt=chainReceipt(f,prepared);
        Path doc=temp.resolve("document.json"),ctx=temp.resolve("context.json"),reg=temp.resolve("registry.json"),rec=temp.resolve("receipt.json");
        Files.write(doc,document);Files.write(ctx,f.contextBytes);Files.write(reg,registry);Files.write(rec,receipt);
        Path javaBin=Files.exists(Path.of(System.getProperty("java.home"),"bin","java.exe"))
            ?Path.of(System.getProperty("java.home"),"bin","java.exe")
            :Path.of(System.getProperty("java.home"),"bin","java");
        for(String mode:List.of("--validate","--validate-receipt","--validate-recovery-receipt")){
            var command=new ArrayList<String>(List.of(javaBin.toString(),"--class-path",System.getProperty("java.class.path"),"../database/tools/Data08PriceImport.java",mode,doc.toString(),ctx.toString(),"--registry",reg.toString()));
            if(!mode.equals("--validate")){command.add(rec.toString());command.add(PriceCatalogPreparation.hash(receipt));}
            var processBuilder=new ProcessBuilder(command).redirectErrorStream(true);processBuilder.environment().keySet().removeIf(k->k.startsWith("DATA08_"));
            var process=processBuilder.start();assertTrue(process.waitFor(45,java.util.concurrent.TimeUnit.SECONDS));String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(0,process.exitValue(),output);assertTrue(output.contains("databaseAccess=false"),output);
        }
    }
    static byte[] chainFixture(Fixture f)throws Exception{
        var q=typed(f);byte[] registry=ChainPriceCatalogTest.registry().replace("2026-11-29","2026-11-27").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        f.doc.put("task","FEATURE-COMPLETION-01").put("schemaVersion",3).put("pricingContract","FC01_CHAIN_V1").put("chainRegistrySha256",PriceCatalogPreparation.hash(registry));
        f.doc.set("chains",M.readTree(registry).path("chains"));q.put("chainId","qa-chain");
        q.set("priceScope",M.valueToTree(new ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","CHAIN_PUBLICATION",null,
                "https://example.invalid/qa-scope","a".repeat(64),"QA_ONLY reference","UNVERIFIED","NOT_ASSERTED")));
        return registry;
    }
    static byte[] chainReceipt(Fixture f,PriceCatalogPreparation.Prepared p)throws Exception{
        var r=(ObjectNode)M.readTree(typedReceipt(f,p));r.put("task","FEATURE-COMPLETION-01").put("schemaVersion",3).put("pricingContract","FC01_CHAIN_V1").put("chainRegistrySha256",p.chainRegistryHash());
        var e=p.points().getFirst();r.putArray("selections").addObject().put("observationId",e.id()).put("chainId",e.chain().chain().id())
            .put("channel",e.chain().scope().channel()).put("sourcePolicySha256",e.chain().sourcePolicyHash())
            .put("priceScopeSha256",ReferenceRecipePreparation.contentHash(M.valueToTree(e.chain().scope())));
        return M.writeValueAsBytes(r);
    }
    @Test void v3PinsExternalRegistryScopeAndReceiptWithoutUpgradingLegacy()throws Exception{
        var f=new Fixture();byte[] registry=chainFixture(f),document=M.writeValueAsBytes(f.doc);
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(document,f.contextBytes,CLOCK));
        var p=PriceCatalogPreparation.parse(document,f.contextBytes,registry,CLOCK);var e=p.points().getFirst();
        assertEquals(3,p.version());assertEquals("qa-chain",e.chain().chain().id());assertEquals("UNVERIFIED",e.chain().scope().branchApplicability());
        byte[] receipt=chainReceipt(f,p);assertEquals(Set.of(e.id()),PriceCatalogPreparation.authority(p,receipt,PriceCatalogPreparation.hash(receipt)));
        var changed=(ObjectNode)M.readTree(receipt);((ObjectNode)changed.path("selections").get(0)).put("chainId","wrong");
        byte[] forged=M.writeValueAsBytes(changed);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,forged,PriceCatalogPreparation.hash(forged)));
        var q=(ObjectNode)f.doc.path("observations").get(0);q.put("chainId","unknown");
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(M.writeValueAsBytes(f.doc),f.contextBytes,registry,CLOCK));
    }
    @Test void v3ExpiredOwnedRecoveryRemainsSeparateFromImportFreshness()throws Exception{
        var f=new Fixture();byte[] registry=chainFixture(f);var q=(ObjectNode)f.doc.path("observations").get(0);
        q.put("validUntil",NOW.plusSeconds(1).toString()).put("expiryEvidenceSha256","c".repeat(64));byte[] document=M.writeValueAsBytes(f.doc);
        var original=PriceCatalogPreparation.parse(document,f.contextBytes,registry,CLOCK);byte[] receipt=chainReceipt(f,original);
        Clock later=Clock.fixed(NOW.plusSeconds(2),ZoneOffset.UTC);
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(document,f.contextBytes,registry,later));
        var recovery=PriceCatalogPreparation.parseForRecovery(document,f.contextBytes,registry,later);assertTrue(recovery.recoveryOnly());
        assertEquals(Set.of("qa-observation-1"),PriceCatalogPreparation.authority(recovery,receipt,PriceCatalogPreparation.hash(receipt)));
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.fresh(recovery.points().getFirst(),later));
    }
    @Test void rh1RecoveryRehydratesExpiredOriginalWithoutGrantingRuntimeEligibility()throws Exception{
        var f=new Fixture();typed(f).put("conditions","UNCONDITIONAL_PROMOTION").put("validUntil",NOW.plusSeconds(30).toString()).put("expiryEvidenceSha256","c".repeat(64));
        byte[] document=M.writeValueAsBytes(f.doc);var fresh=f.prepare();byte[] receipt=typedReceipt(f,fresh);String pin=PriceCatalogPreparation.hash(receipt);
        var later=Clock.fixed(NOW.plusSeconds(31),ZoneOffset.UTC);
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(document,f.contextBytes,later));
        var recovery=PriceCatalogPreparation.parseForRecovery(document,f.contextBytes,later);assertTrue(recovery.recoveryOnly());assertFalse(fresh.recoveryOnly());
        assertEquals(fresh.documentHash(),recovery.documentHash());assertEquals(fresh.points(),recovery.points());
        assertEquals(Set.of("qa-observation-1"),PriceCatalogPreparation.authority(recovery,receipt,pin));
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.fresh(recovery.points().getFirst(),later));
        var e=recovery.points().getFirst();var p=e.price();var metadata=e.metadata();
        var quote=new com.foodai.backend.recommendation.RecommendationPricing.Quote(p.amount(),metadata.upper(),p.basisQuantity(),p.unit(),p.region(),p.observedAt(),metadata.validUntil(),
                com.foodai.backend.recommendation.RecommendationPricing.Basis.valueOf(metadata.basis()),e.conditions(),p.provenance());
        assertEquals("EXPIRED",com.foodai.backend.recommendation.RecommendationPricing.eligibility(quote,p.unit(),p.region(),later.instant()));
    }
    @Test void rh1RecoveryPreservesSourcePermissionOriginalReceiptAndTemporalStructure()throws Exception{
        for(String fault:List.of("permission","evidence","pin","receipt","document","future","expiryStructure")){
            var f=new Fixture();var q=typed(f).put("validUntil",NOW.plusSeconds(30).toString()).put("expiryEvidenceSha256","c".repeat(64));
            var original=f.prepare();byte[] receipt=typedReceipt(f,original);String pin=PriceCatalogPreparation.hash(receipt);var later=Clock.fixed(NOW.plusSeconds(31),ZoneOffset.UTC);
            var source=(ObjectNode)f.doc.path("sources").get(0);
            switch(fault){
                case "permission"->source.put("permissionStatus","UNRESOLVED");case "evidence"->source.remove("permissionEvidenceSha256");
                case "document"->q.put("amount","11000");case "future"->q.put("observedAt",NOW.plusSeconds(32).toString());
                case "expiryStructure"->q.put("validUntil",NOW.toString());
            }
            if(Set.of("permission","evidence").contains(fault))q.put("sourcePolicySha256",ReferenceRecipePreparation.contentHash(source));
            if(Set.of("permission","evidence","future","expiryStructure").contains(fault)){
                assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parseForRecovery(M.writeValueAsBytes(f.doc),f.contextBytes,later),fault);continue;
            }
            var recovery=PriceCatalogPreparation.parseForRecovery(M.writeValueAsBytes(f.doc),f.contextBytes,later);
            if(fault.equals("pin"))assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(recovery,receipt,"0".repeat(64)));
            else if(fault.equals("receipt")){
                var r=(ObjectNode)M.readTree(receipt);r.putArray("approvedIds").add("unapproved");var changed=M.writeValueAsBytes(r);
                assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(recovery,changed,pin));
            }else assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(recovery,receipt,pin));
        }
    }
    @Test void rh1StaleLegacyRecoveryIsSeparateFromFreshImport()throws Exception{
        var f=new Fixture();f.point();byte[] document=M.writeValueAsBytes(f.doc);var prepared=f.prepare();byte[] receipt=f.receipt(prepared);
        var later=Clock.fixed(NOW.plus(Duration.ofDays(8)),ZoneOffset.UTC);
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.parse(document,f.contextBytes,later));
        var recovery=PriceCatalogPreparation.parseForRecovery(document,f.contextBytes,later);assertEquals(1,recovery.version());
        assertEquals(prepared.documentHash(),recovery.documentHash());assertDoesNotThrow(()->PriceCatalogPreparation.authority(recovery,receipt,PriceCatalogPreparation.hash(receipt)));
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.fresh(recovery.points().getFirst(),later));
    }
    static ObjectNode typed(Fixture f){
        f.doc.put("schemaVersion",2).put("pricingContract","REC04_V1");
        var source=(ObjectNode)f.doc.path("sources").get(0);
        source.putObject("policyReview").put("accessDecision","ALLOWED").put("reuseScope","FACTUAL_PRICE_STORAGE_DISPLAY")
                .put("checkedAt",NOW.toString()).put("evidenceSha256","d".repeat(64));
        return f.point().put("costBasis","PURCHASE_MASS_ESTIMATE").put("estimateStatus","ESTIMATED").put("edibleBasisVerified",false)
                .put("runtimeEligibility","RUNTIME_ELIGIBLE_PROPOSAL").put("taxStatus","UNKNOWN")
                .put("sourcePolicySha256",ReferenceRecipePreparation.contentHash(source))
                .put("regionEvidenceSha256","e".repeat(64)).put("netMassEvidenceSha256","f".repeat(64)).put("qualifierEvidenceSha256","a".repeat(64));
    }
    static byte[] typedReceipt(Fixture f,PriceCatalogPreparation.Prepared p,String... ids){
        var r=(ObjectNode)M.readTree(f.receipt(p));r.put("schemaVersion",2).put("pricingContract","REC04_V1");
        if(ids.length>0){var a=r.putArray("approvedIds");for(var id:ids)a.add(id);}
        return M.writeValueAsBytes(r);
    }
    @Test void v2PurchasePointAndActualSourceIntervalKeepTypedSemantics()throws Exception{
        var f=new Fixture();var q=typed(f);var p=f.prepare();var e=p.points().getFirst();
        assertEquals(2,p.version());assertEquals("PURCHASE_MASS_ESTIMATE",e.metadata().basis());assertEquals(e.price().amount(),e.metadata().upper());
        assertNull(e.metadata().validUntil());assertEquals("SINGLE_OBSERVATION",p.ranges().getFirst().status());
        q.put("kind","INTERVAL_SOURCE").put("lower","10000").put("upper","12000").put("intervalEvidenceSha256","c".repeat(64));q.remove("amount");
        p=f.prepare();e=p.points().getFirst();assertEquals(new BigDecimal("10000"),e.price().amount());assertEquals(new BigDecimal("12000"),e.metadata().upper());
        assertEquals("SOURCE_INTERVAL",p.ranges().getFirst().status());assertEquals(1,p.points().size());
        byte[] receipt=typedReceipt(f,p);var prepared=p;assertEquals(Set.of(e.id()),PriceCatalogPreparation.authority(prepared,receipt,PriceCatalogPreparation.hash(receipt)));
    }
    @Test void v2CatalogOnlyCanCoexistButCannotBeSelectedOrDowngraded()throws Exception{
        var f=new Fixture();typed(f);var excluded=f.doc.withArray("observations").addObject().put("id","held").put("ingredientKey",f.doc.path("targets").get(1).path("ingredientKey").asString())
                .put("kind","POINT").put("runtimeEligibility","CATALOG_ONLY").put("reason","SOURCE_USE_UNRESOLVED");
        var p=f.prepare();assertEquals(1,p.unknown());byte[] receipt=typedReceipt(f,p);assertEquals(1,PriceCatalogPreparation.authority(p,receipt,PriceCatalogPreparation.hash(receipt)).size());
        byte[] bad=typedReceipt(f,p,"held");assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,bad,PriceCatalogPreparation.hash(bad)));
        byte[] legacy=f.receipt(p);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,legacy,PriceCatalogPreparation.hash(legacy)));
        excluded.put("runtimeEligibility","RUNTIME_ELIGIBLE_PROPOSAL");assertThrows(RuntimeException.class,f::prepare);
    }
    @Test void v2ExactSubsetDoesNotApproveAnotherEligibleQuote()throws Exception{
        var f=new Fixture();var q=typed(f).deepCopy();q.put("id","other").put("sourceRecordId","other-record").put("observationEvidenceSha256","9".repeat(64));f.doc.withArray("observations").add(q);
        var p=f.prepare();var r=typedReceipt(f,p,"other");assertEquals(Set.of("other"),PriceCatalogPreparation.authority(p,r,PriceCatalogPreparation.hash(r)));
        for(var ids:List.of(List.<String>of(),List.of("other","other"),List.of("unknown"))){
            var node=(ObjectNode)M.readTree(r);var a=node.putArray("approvedIds");ids.forEach(a::add);byte[] bytes=M.writeValueAsBytes(node);
            assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,bytes,PriceCatalogPreparation.hash(bytes)));
        }
    }
    @TestFactory Stream<DynamicTest> v2RejectsMalformedAndUnlicensedQuotes(){
        return Stream.of("basis","yield","quality","source","sourcehash","policy","regionEvidence","netMass","qualifier","url","license","amount","precision","overflow","basisQuantity","volume","piece","future","stale","retrieval","expired","ambiguousDate","membership","promoNoExpiry","intervalInverted","intervalNoEvidence","version","downgrade").map(fault->DynamicTest.dynamicTest("v2_"+fault,()->{
            var f=new Fixture();var q=typed(f);var s=(ObjectNode)f.doc.path("sources").get(0);
            switch(fault){
                case "basis"->q.put("costBasis","MIXED");case "yield"->q.put("edibleBasisVerified",true);case "quality"->q.put("estimateStatus","VERIFIED");
                case "source"->s.put("permissionStatus","UNRESOLVED");case "sourcehash"->q.put("sourcePolicySha256","0".repeat(64));case "policy"->((ObjectNode)s.path("policyReview")).put("accessDecision","UNKNOWN");
                case "regionEvidence"->q.remove("regionEvidenceSha256");case "netMass"->q.remove("netMassEvidenceSha256");case "qualifier"->q.remove("qualifierEvidenceSha256");
                case "url"->s.put("url","urn:foodai:authored:price");case "license"->s.put("license","UNKNOWN");case "amount"->q.put("amount","0");case "precision"->q.put("amount","0.0000001");case "overflow"->q.put("amount","1000000000000");case "basisQuantity"->q.put("basisQuantity","0");
                case "volume"->q.put("unit","L");case "piece"->q.put("unit","PIECE");case "future"->q.put("observedAt",NOW.plusMillis(1).toString());case "stale"->q.put("observedAt",NOW.minus(Duration.ofDays(7)).minusMillis(1).toString());case "retrieval"->q.put("retrievedAt",NOW.minusMillis(1).toString());
                case "expired"->q.put("validUntil",NOW.toString()).put("expiryEvidenceSha256","a".repeat(64));case "ambiguousDate"->q.put("sourceEffectiveThroughDate","2026-12-02");case "membership"->q.put("conditions","MEMBER_ONLY");case "promoNoExpiry"->q.put("conditions","UNCONDITIONAL_PROMOTION");
                case "intervalInverted","intervalNoEvidence"->{q.remove("amount");q.put("kind","INTERVAL_SOURCE").put("lower","12000").put("upper",fault.equals("intervalInverted")?"10000":"14000");if(fault.equals("intervalInverted"))q.put("intervalEvidenceSha256","a".repeat(64));}
                case "version"->f.doc.put("schemaVersion",3);case "downgrade"->{f.doc.put("schemaVersion",1);f.doc.remove("pricingContract");}
            }
            // Rebind source hash so permission/URL tests exercise semantic validation too.
            if(Set.of("source","policy","url","license").contains(fault))q.put("sourcePolicySha256",ReferenceRecipePreparation.contentHash(s));
            assertThrows(RuntimeException.class,f::prepare);
        }));
    }
    @Test void v2FreshnessAndShortExpiryHaveExactMillisecondBoundaries()throws Exception{
        var f=new Fixture();var q=typed(f);q.put("observedAt",NOW.minus(Duration.ofDays(7)).toString());assertEquals(1,f.prepare().points().size());
        q.put("observedAt",NOW.toString()).put("conditions","UNCONDITIONAL_PROMOTION").put("validUntil",NOW.plusMillis(1).toString()).put("expiryEvidenceSha256","c".repeat(64));
        var e=f.prepare().points().getFirst();assertDoesNotThrow(()->PriceCatalogPreparation.fresh(e,CLOCK));
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.fresh(e,Clock.fixed(NOW.plusMillis(1),ZoneOffset.UTC)));
        assertThrows(RuntimeException.class,()->PriceCatalogPreparation.fresh(e,Clock.fixed(NOW.plusMillis(2),ZoneOffset.UTC)));
    }
    @Test void v2DateOnlyExpiryRequiresSourceZoneAndExactExclusiveConversion()throws Exception{
        var f=new Fixture();var q=typed(f).put("sourceEffectiveThroughDate","2026-11-28")
                .put("validUntil","2026-11-28T17:00:00Z").put("expiryEvidenceSha256","a".repeat(64));
        assertThrows(RuntimeException.class,f::prepare);
        q.put("sourceTimeZone","Asia/Ho_Chi_Minh");assertEquals(Instant.parse("2026-11-28T17:00:00Z"),f.prepare().points().getFirst().metadata().validUntil());
        q.put("validUntil","2026-11-29T00:00:00Z");assertThrows(RuntimeException.class,f::prepare);
    }
    @Test void purchaseEstimateIsCatalogOnlyAndCannotAuthorizeImport()throws Exception{
        var f=new Fixture();f.point().put("costBasis","PURCHASE_MASS_ESTIMATE").put("estimateStatus","ESTIMATED")
                .put("edibleBasisVerified",false).put("runtimeEligibility","CATALOG_ONLY").put("taxStatus","UNKNOWN");
        var p=f.prepare();assertEquals(1,p.unknown());assertTrue(p.points().isEmpty());
        var r=f.receipt(p);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,r,PriceCatalogPreparation.hash(r)));
    }
    @Test void purchaseEstimateRejectsFalseVerificationStaleAndDensity()throws Exception{
        for(String fault:List.of("verified","edible","runtime","stale","volume")){
            var f=new Fixture();var q=f.point().put("costBasis","PURCHASE_MASS_ESTIMATE").put("estimateStatus","ESTIMATED")
                    .put("edibleBasisVerified",false).put("runtimeEligibility","CATALOG_ONLY");
            switch(fault){case "verified"->q.put("estimateStatus","VERIFIED");case "edible"->q.put("edibleBasisVerified",true);
                case "runtime"->q.put("runtimeEligibility","APPROVED");case "stale"->q.put("observedAt",NOW.minus(Duration.ofDays(7)).minusMillis(1).toString());case "volume"->q.put("unit","ML");}
            assertThrows(RuntimeException.class,f::prepare);
        }
    }
    @Test void expandedTargetsRemainBoundToExistingContext()throws Exception{
        var f=new Fixture();var row=RecipeCatalogPreparation.rows(f.context.path("ingredients")).get(20);
        f.doc.withArray("targets").addObject().put("ingredientKey",row.get("ingredient_key").toString()).put("state","RAW")
                .put("priceStatus","UNKNOWN").put("ingredientRowSha256",NutritionBatchImporter.hash(List.of(row)));
        assertEquals(21,f.prepare().targetHashes().size());
        ((ObjectNode)f.doc.path("targets").get(20)).put("ingredientKey","outside-catalog");assertThrows(RuntimeException.class,f::prepare);
    }
    static final ObjectMapper M=new ObjectMapper();
    static final Instant NOW=Instant.parse("2026-11-28T00:00:00.123Z");
    static final Clock CLOCK=Clock.fixed(NOW,ZoneOffset.UTC);
    static final class Fixture {
        ObjectNode doc,context;byte[] contextBytes;
        Fixture()throws Exception{
            doc=(ObjectNode)M.readTree(Files.readAllBytes(Path.of("../database/data/data08/price-catalog.pending.json")));
            context=M.createObjectNode();var ingredients=context.putArray("ingredients");int id=1;
            for(var target:doc.path("targets")){
                var row=new TreeMap<String,Object>();row.put("id",Integer.toString(id++));row.put("ingredient_key",target.path("ingredientKey").asString());row.put("name_vi","SYNTHETIC QA");row.put("food_state",target.path("state").asString());
                ingredients.add(M.valueToTree(row));((ObjectNode)target).put("ingredientRowSha256",NutritionBatchImporter.hash(List.of(row)));
            }
            while(ingredients.size()<77)ingredients.addObject().put("id",Integer.toString(id++)).put("ingredient_key","qa-unused-"+id).put("name_vi","QA").put("food_state","RAW");
            var n=context.putArray("nutrition");for(int i=1;i<=69;i++)n.addObject().put("id",Integer.toString(i)).putNull("kcal");
            contextBytes=M.writeValueAsBytes(context);doc.put("catalogContextSha256",PriceCatalogPreparation.hash(contextBytes));
            var sources=doc.putArray("sources");sources.addObject().put("id","QA_SOURCE").put("name","SYNTHETIC PRICE ONLY")
                    .put("url","https://example.invalid/synthetic-price").put("license","QA_ONLY")
                    .put("permissionStatus","EVIDENCE_REVIEWED").put("permissionEvidenceSha256","b".repeat(64));
            doc.putArray("observations");
        }
        ObjectNode point(){
            var t=doc.path("targets").get(0);var q=doc.withArray("observations").addObject();
            q.put("id","qa-observation-1").put("ingredientKey",t.path("ingredientKey").asString()).put("kind","POINT")
                    .put("region","DN_PILOT").put("ingredientRowSha256",t.path("ingredientRowSha256").asString()).put("state",t.path("state").asString())
                    .put("edibleBasisVerified",true).put("reviewStatus","REVIEWED_PROPOSAL").put("conditions","REGULAR_RETAIL").put("currency","VND")
                    .put("taxStatus","INCLUDED").put("unit","KG").put("amount","10000").put("basisQuantity","1")
                    .put("observedAt",NOW.toString()).put("retrievedAt",NOW.toString()).putNull("sourceUpdatedAt")
                    .put("sourceId","QA_SOURCE").put("sourceRecordId","qa-record-1").put("observationEvidenceSha256","a".repeat(64));return q;
        }
        PriceCatalogPreparation.Prepared prepare(){return PriceCatalogPreparation.parse(M.writeValueAsBytes(doc),contextBytes,CLOCK);}
        byte[] receipt(PriceCatalogPreparation.Prepared p){
            var r=M.createObjectNode().put("task","DATA-08").put("schemaVersion",1).put("operation","FINAL_PRICE_APPROVAL").put("approved",true).put("region","DN_PILOT")
                    .put("documentSha256",p.documentHash()).put("contextSha256",p.contextHash()).put("reviewedBy","SYNTHETIC QA OWNER").put("reviewedAt",NOW.toString());
            var ids=r.putArray("approvedIds");p.points().forEach(q->ids.add(q.id()));return M.writeValueAsBytes(r);
        }
    }
    @Test void emptyInventoryHasTwentyUnknownTargetsAndCannotAuthorizeImport()throws Exception{
        var f=new Fixture();var p=f.prepare();assertEquals(20,p.targetHashes().size());assertTrue(p.points().isEmpty());
        var receipt=f.receipt(p);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,receipt,PriceCatalogPreparation.hash(receipt)));
    }
    @Test void onePointIsNotAnInventedInterval()throws Exception{
        var f=new Fixture();f.point();var p=f.prepare();assertEquals(1,p.points().size());
        assertEquals("SINGLE_OBSERVATION",p.ranges().getFirst().status());assertNull(p.ranges().getFirst().lower());assertNull(p.ranges().getFirst().upper());
    }
    @Test void twoComparableQuotesNormalizeSameDimensionOnly()throws Exception{
        var f=new Fixture();var q=f.point().deepCopy();q.put("id","qa-2").put("sourceRecordId","qa-record-2").put("observationEvidenceSha256","c".repeat(64)).put("unit","G").put("basisQuantity","1000").put("amount","12000");f.doc.withArray("observations").add(q);
        var range=f.prepare().ranges().getFirst();assertEquals("OBSERVED_MIN_MAX",range.status());assertEquals(2,range.observations());assertEquals(0,range.lower().compareTo(new BigDecimal("10")));assertEquals(0,range.upper().compareTo(new BigDecimal("12")));assertEquals("G",range.basisUnit());
    }
    @Test void differentDimensionsNeverCreateOneRange()throws Exception{
        var f=new Fixture();var q=f.point().deepCopy();q.put("id","qa-2").put("sourceRecordId","qa-record-2").put("observationEvidenceSha256","c".repeat(64)).put("unit","L");f.doc.withArray("observations").add(q);
        var p=f.prepare();assertEquals(2,p.ranges().size());assertTrue(p.ranges().stream().allMatch(r->r.lower()==null));
    }
    @Test void explicitSourceIntervalNeverBecomesTwoPointsOrMidpoint()throws Exception{
        var f=new Fixture();var q=f.point();q.put("kind","INTERVAL_SOURCE");q.remove("amount");q.put("lower","10000").put("upper","12000");var p=f.prepare();assertTrue(p.points().isEmpty());assertEquals("SOURCE_INTERVAL",p.ranges().getFirst().status());assertEquals(1,p.ranges().getFirst().observations());
    }
    @Test void shortPromotionIntervalRemainsCatalogOnly()throws Exception{
        var f=new Fixture();var q=f.point();q.put("kind","INTERVAL_SOURCE").put("conditions","UNCONDITIONAL_PROMOTION").put("validUntil",NOW.plusSeconds(3600).toString());q.remove("amount");q.put("lower","10000").put("upper","12000");var p=f.prepare();assertTrue(p.points().isEmpty());assertEquals(1,p.ranges().size());
    }
    @Test void preparedValuesCannotBeForgedOrMutatedThroughPublicConstructors()throws Exception{
        assertTrue(Arrays.stream(PriceCatalogPreparation.Prepared.class.getDeclaredConstructors()).allMatch(c->java.lang.reflect.Modifier.isPrivate(c.getModifiers())));
        var f=new Fixture();f.point();var p=f.prepare();assertThrows(UnsupportedOperationException.class,()->p.points().clear());assertThrows(UnsupportedOperationException.class,()->p.targetHashes().clear());
    }
    @Test void unknownCandidateRetainsMissingStatusWithoutZero()throws Exception{
        var f=new Fixture();var q=f.point();q.put("kind","UNKNOWN").put("reason","Unverified net weight");q.remove("amount");var p=f.prepare();assertEquals(1,p.unknown());assertTrue(p.points().isEmpty());
    }
    @TestFactory Stream<DynamicTest> invalidQuoteFieldsFailBeforeConnection(){
        return Stream.of("amount","basisQuantity","unit","currency","region","state","ingredientKey","ingredientRowSha256","edibleBasisVerified","reviewStatus","conditions","taxStatus","sourceId","observedAt","retrievedAt","sourceUpdatedAt","validFrom","validUntil","observationEvidenceSha256","permission","sourceUrl","duplicate").map(fault->DynamicTest.dynamicTest(fault,()->{
            var f=new Fixture();var q=f.point();
            switch(fault){
                case "amount","basisQuantity"->q.put(fault,"0");case "unit"->q.put(fault,"BOX");case "currency"->q.put(fault,"USD");case "region"->q.put(fault,"HCM");
                case "state"->q.put(fault,"COOKED");case "ingredientKey"->q.put(fault,"unknown");case "ingredientRowSha256","observationEvidenceSha256"->q.put(fault,"f");
                case "edibleBasisVerified"->q.put(fault,false);case "reviewStatus"->q.put(fault,"APPROVED_BY_MANIFEST");case "conditions"->q.put(fault,"MEMBERS_ONLY");case "taxStatus"->q.put(fault,"UNKNOWN");case "sourceId"->q.put(fault,"MISSING");
                case "observedAt","retrievedAt","sourceUpdatedAt","validFrom"->q.put(fault,NOW.plusSeconds(1).toString());
                case "validUntil"->q.put(fault,NOW.plus(Duration.ofDays(7)).toString());
                case "permission"->((ObjectNode)f.doc.path("sources").get(0)).put("permissionStatus","UNKNOWN");
                case "sourceUrl"->((ObjectNode)f.doc.path("sources").get(0)).put("url","urn:foodai:authored:fake-price");
                case "duplicate"->f.doc.withArray("observations").add(q.deepCopy());default->throw new AssertionError(fault);
            }assertThrows(RuntimeException.class,f::prepare);
        }));
    }
    @Test void boundsPrecisionFutureAndPromotionAreExplicit()throws Exception{
        for(String amount:List.of("-1","0.0000001","1000000000000","NaN")){var f=new Fixture();f.point().put("amount",amount);assertThrows(RuntimeException.class,f::prepare);}
        var f=new Fixture();f.point().put("conditions","UNCONDITIONAL_PROMOTION");assertThrows(RuntimeException.class,f::prepare);
        ((ObjectNode)f.doc.path("observations").get(0)).put("validUntil",NOW.plus(Duration.ofDays(8)).toString());assertEquals(1,f.prepare().points().size());
    }
    @Test void approvalRequiresIndependentPinAndExactMembership()throws Exception{
        var f=new Fixture();f.point();var p=f.prepare();var receipt=f.receipt(p);var pin=PriceCatalogPreparation.hash(receipt);
        assertDoesNotThrow(()->PriceCatalogPreparation.authority(p,receipt,pin));assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,receipt,null));
        var forged=(ObjectNode)M.readTree(receipt);forged.put("approved",false);byte[] changed=M.writeValueAsBytes(forged);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,changed,PriceCatalogPreparation.hash(changed)));
        forged=(ObjectNode)M.readTree(receipt);forged.putArray("approvedIds").add("outside");byte[] other=M.writeValueAsBytes(forged);assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(p,other,PriceCatalogPreparation.hash(other)));
    }
    @Test void changedDocumentCannotReuseEarlierApprovalOrDoubleCountEvidence()throws Exception{
        var f=new Fixture();var q=f.point();var original=f.prepare();var receipt=f.receipt(original);String pin=PriceCatalogPreparation.hash(receipt);
        q.put("amount","11000");var changed=f.prepare();assertThrows(RuntimeException.class,()->PriceCatalogPreparation.authority(changed,receipt,pin));
        var duplicate=q.deepCopy();duplicate.put("id","qa-another").put("sourceRecordId","qa-another-record");f.doc.withArray("observations").add(duplicate);
        assertThrows(RuntimeException.class,f::prepare); // Same source/ingredient/time/evidence, even under another ID.
    }
}
