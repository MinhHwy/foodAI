package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.time.*;
import tools.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;

class ChainPriceCatalogTest {
    static final Clock CLOCK=Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"),ZoneOffset.UTC);
    static final String HASH="a".repeat(64);
    static String registry(){return """
        {"schemaVersion":1,"registryVersion":"QA_ONLY","checkedAt":"2026-11-29T00:00:00Z","chains":[
        {"id":"qa-chain","name":"QA ONLY","region":"DN_PILOT","permissionVerified":true,
         "permissionBasis":"Synthetic fixture only","evidenceUrl":"https://example.invalid/qa",
         "evidenceSha256":"%s","checkedAt":"2026-11-29T00:00:00Z"}]}
        """.formatted(HASH);}
    @Test void strictRegistryAndImmutableIdentity(){
        byte[] raw=registry().getBytes(StandardCharsets.UTF_8);var r=ChainPriceCatalog.registry(raw,CLOCK);
        assertEquals(ReferenceRecipePreparation.bytesHash(raw),r.hash());assertEquals("QA ONLY",r.required("qa-chain").name());
        assertThrows(UnsupportedOperationException.class,()->r.chains().clear());
        assertThrows(IllegalArgumentException.class,()->r.required("unknown"));
        for(String bad:new String[]{registry().replace("true","false"),registry().replace("DN_PILOT","OTHER"),registry().replace("https://","http://"),registry().replace("2026-11-29T00:00:00Z","2027-01-01T00:00:00Z")})
            assertThrows(IllegalArgumentException.class,()->ChainPriceCatalog.registry(bad.getBytes(StandardCharsets.UTF_8),CLOCK));
    }
    @Test void scopeRequiresEvidenceAndDoesNotAssertBranchPrice(){
        var s=new ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","BRANCH_PUBLICATION","QA branch", "https://example.invalid/qa",HASH,"QA only scope","UNVERIFIED","NOT_ASSERTED");
        ChainPriceCatalog.validateScope(s);assertEquals(s,ChainPriceCatalog.scope(new ObjectMapper().readTree(ChainPriceCatalog.json(s))));
        assertThrows(IllegalArgumentException.class,()->ChainPriceCatalog.validateScope(new ChainPriceCatalog.Scope(s.type(),s.region(),s.channel(),s.observationScope(),null,s.evidenceUrl(),s.evidenceSha256(),s.basisOfUse(),s.branchApplicability(),s.priceUniformity())));
        for(String value:new String[]{"", " a", "qa/chain", "x".repeat(81)})assertThrows(IllegalArgumentException.class,()->ChainPriceCatalog.validId(value));
        assertThrows(IllegalArgumentException.class,()->ChainPriceCatalog.https("https://secret@example.invalid/"));
    }
    @Test void shippedRegistryIsEmptyAndContainsNoSyntheticFacts()throws Exception{
        try(var input=getClass().getResourceAsStream("/data/chain-registry.v1.json")){
            assertNotNull(input);assertTrue(ChainPriceCatalog.registry(input.readAllBytes(),CLOCK).chains().isEmpty());
        }
    }
}
