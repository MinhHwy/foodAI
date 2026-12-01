package com.foodai.backend.recommendation;

import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.datafoundation.DataModel.*;
import static com.foodai.backend.recommendation.RecommendationPricing.*;

/** SYNTHETIC_TEST_ONLY; no real food prices, DB or network. */
class RecommendationPricingTest {
    @Test void rh1ScopedLegacyOrMissingBasisFailsClosedAtDirectPricingEntryPoint(){
        var scope=new com.foodai.backend.datafoundation.ChainPriceCatalog.Scope("CHAIN_REFERENCE","DN_PILOT","RETAIL","CHAIN_PUBLICATION",null,"https://example.invalid/qa","a".repeat(64),"QA_ONLY","UNVERIFIED","NOT_ASSERTED");
        var metadata=new com.foodai.backend.datafoundation.ChainPriceCatalog.Metadata(new com.foodai.backend.datafoundation.ChainPriceCatalog.Chain("qa-chain","QA ONLY"),"b".repeat(64),"c".repeat(64),scope);
        for(Basis basis:new Basis[]{null,Basis.LEGACY_UNSPECIFIED,Basis.UNKNOWN,Basis.MIXED}){
            var q=new Quote(b("10000"),b("10000"),b("1"),Unit.KG,"DN_PILOT",NOW,null,basis,"REGULAR_RETAIL",source(),metadata);
            var result=line(q,b("200"),Unit.G,"DN_PILOT",NOW,2);
            assertNotEquals("ELIGIBLE",result.eligibility(),"scoped basis="+basis);assertNull(result.unitPrice());assertEquals("UNKNOWN",result.cost().status());
        }
        var legacy=new Quote(b("10000"),b("10000"),b("1"),Unit.KG,"DN_PILOT",NOW,null,Basis.LEGACY_UNSPECIFIED,"REGULAR_RETAIL",source());
        assertEquals("ELIGIBLE",line(legacy,b("200"),Unit.G,"DN_PILOT",NOW,2).eligibility());
        for(String missing:List.of("upper","conditions")){
            var scoped=new Quote(b("10000"),missing.equals("upper")?null:b("10000"),b("1"),Unit.KG,"DN_PILOT",NOW,null,Basis.PURCHASE_MASS_ESTIMATE,missing.equals("conditions")?null:"REGULAR_RETAIL",source(),metadata);
            assertNotEquals("ELIGIBLE",line(scoped,b("200"),Unit.G,"DN_PILOT",NOW,2).eligibility());
        }
    }
    static final Instant NOW=Instant.parse("2026-11-28T08:00:00Z");
    static BigDecimal b(String s){return new BigDecimal(s);}
    static Provenance source(){return new Provenance("QA_ONLY","qa-price","https://example.invalid/qa","TEST_ONLY",true,null,NOW);}
    static Quote quote(){return new Quote(b("10000"),b("20000"),b("1"),Unit.KG,"QA_REGION",NOW,null,Basis.PURCHASE_MASS_ESTIMATE,"REGULAR_RETAIL",source());}
    static Quote withTime(Instant observed,Instant expiry){var q=quote();return new Quote(q.lower(),q.upper(),q.basisQuantity(),q.unit(),q.region(),observed,expiry,q.basis(),q.conditions(),q.source());}
    @Test void intervalCostsScaleWithoutInventedMidpointOrYield(){
        var p=line(quote(),b("500"),Unit.G,"QA_REGION",NOW,2);
        assertEquals(b("5000.00"),p.cost().lower());assertEquals(b("10000.00"),p.cost().upper());
        assertEquals(b("2500.00"),p.cost().perPersonLower());assertEquals("ESTIMATED",p.quality());
        assertEquals("RANGE",p.unitPrice().kind());assertEquals("UNCERTAIN_RANGE",assess(p.cost(),b("8000")).status());
        assertFalse(assess(p.cost(),b("8000")).guaranteed());
    }
    @TestFactory Stream<DynamicTest> peopleScaling(){return Stream.of(1,2,4,20).map(people->DynamicTest.dynamicTest("people"+people,()->{
        var c=line(quote(),b("100").multiply(BigDecimal.valueOf(people)),Unit.G,"QA_REGION",NOW,people).cost();
        assertEquals(0,c.lower().compareTo(b("1000").multiply(BigDecimal.valueOf(people))));assertEquals(b("1000.00"),c.perPersonLower());
    }));}
    @Test void temporalBoundariesAndSourceZoneAreExplicit(){
        assertEquals("ELIGIBLE",eligibility(withTime(NOW.minus(Duration.ofDays(7)),null),Unit.G,"QA_REGION",NOW));
        assertEquals("STALE",eligibility(withTime(NOW.minus(Duration.ofDays(7)).minusMillis(1),null),Unit.G,"QA_REGION",NOW));
        assertEquals("FUTURE",eligibility(withTime(NOW.plusMillis(1),null),Unit.G,"QA_REGION",NOW));
        assertEquals("EXPIRED",eligibility(withTime(NOW.minusSeconds(1),NOW),Unit.G,"QA_REGION",NOW));
        assertEquals("ELIGIBLE",eligibility(withTime(NOW.minusSeconds(1),NOW.plusMillis(1)),Unit.G,"QA_REGION",NOW));
        assertEquals(Instant.parse("2026-12-02T17:00:00Z"),throughDate(LocalDate.of(2026,12,2),ZoneId.of("Asia/Ho_Chi_Minh")));
    }
    @Test void unavailablePriceDoesNotBecomeZeroOrComplete(){
        var missing=line(null,b("100"),Unit.G,"QA_REGION",NOW,2);assertNull(missing.cost().knownLower());assertEquals("UNKNOWN",missing.cost().status());
        var partial=sum(List.of(missing.cost(),line(quote(),b("100"),Unit.G,"QA_REGION",NOW,2).cost()),2);
        assertEquals("PARTIAL",partial.status());assertNull(partial.lower());assertEquals(1,partial.missingIngredientCount());
        assertEquals("UNVERIFIED_COST",assess(partial,b("99999")).status());
        assertEquals("REGION_MISMATCH",eligibility(quote(),Unit.G,"OTHER",NOW));
        assertEquals("UNIT_MISMATCH",eligibility(quote(),Unit.ML,"QA_REGION",NOW));
    }
    @Test void malformedBoundsPermissionsAndConditionsFailClosed(){
        var q=quote();
        assertEquals("MISSING",eligibility(new Quote(b("2"),b("1"),q.basisQuantity(),q.unit(),q.region(),NOW,null,q.basis(),q.conditions(),q.source()),Unit.G,"QA_REGION",NOW));
        assertEquals("SOURCE_UNAPPROVED",eligibility(new Quote(q.lower(),q.upper(),q.basisQuantity(),q.unit(),q.region(),NOW,null,q.basis(),q.conditions(),null),Unit.G,"QA_REGION",NOW));
        assertEquals("CONDITIONAL_PRICE",eligibility(new Quote(q.lower(),q.upper(),q.basisQuantity(),q.unit(),q.region(),NOW,null,q.basis(),"MEMBER_ONLY",q.source()),Unit.G,"QA_REGION",NOW));
        assertEquals("UNKNOWN_BASIS",eligibility(new Quote(q.lower(),q.upper(),q.basisQuantity(),q.unit(),q.region(),NOW,null,Basis.UNKNOWN,q.conditions(),q.source()),Unit.G,"QA_REGION",NOW));
    }
    @Test void aggregateBeforeRoundingAndMixedBasisArePreserved(){
        var q=new Quote(b("0.004"),b("0.004"),b("1"),Unit.G,"QA_REGION",NOW,null,Basis.EDIBLE_MASS_REFERENCE,"REGULAR_RETAIL",source());
        var a=line(q,b("1"),Unit.G,"QA_REGION",NOW,2).cost();var c=sum(List.of(a,a,a),2);
        assertEquals(b("0.01"),c.lower());assertEquals(b("0.02"),c.upper());
        var m=sum(List.of(a,line(quote(),b("1"),Unit.G,"QA_REGION",NOW,2).cost()),2);assertEquals(Basis.MIXED,m.basis());
        assertEquals("WITHIN_REFERENCE_BUDGET",assess(c,b("0.02")).status());assertEquals("OVER_REFERENCE_BUDGET",assess(c,b("0.00")).status());
    }
}
