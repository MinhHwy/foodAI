package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;

class CookHomeCostCalculatorTest {
    private BigDecimal d(String s) { return new BigDecimal(s); }
    private Range prices() { return new Range(d("50"), d("60"), d("70")); }
    @Test void metricConversionsNeverInferDensityOrPackSize() {
        assertEquals(0, canonical(d("1.5"), Unit.KG).compareTo(d("1500")));
        assertEquals(0, canonical(d("2"), Unit.L).compareTo(d("2000")));
        assertNotEquals(base(Unit.ML), base(Unit.G));
        assertThrows(IllegalArgumentException.class, () -> canonical(d("1"), Unit.PACK));
        assertThrows(IllegalArgumentException.class, () -> scaled(d("1"), d("0"), 2));
        assertEquals(d("0.666667"), scaled(d("1"), d("3"), 2));
    }
    @Test void zeroDemandIsEmptyButMissingPriceIsUnknown() {
        assertEquals("EMPTY", price(d("0"), d("100"), null, Verification.UNKNOWN).present().status());
        var missing = price(d("100"), d("100"), null, Verification.UNKNOWN);
        assertEquals("UNKNOWN", missing.present().status()); assertNull(missing.present().lower());
        var partial = sum(List.of(missing, price(d("200"), d("100"), prices(), Verification.ESTIMATED))).present();
        assertEquals("PARTIAL", partial.status()); assertNull(partial.upper());
        assertEquals(d("140.00"), partial.knownUpper());
    }
    @Test void aggregateBeforePackRoundingAndSubtractPantryOnce() {
        var p = purchase(d("60").add(d("60")), d("50"), d("100"));
        assertEquals(java.math.BigInteger.ONE, p.packCount()); assertEquals(d("70"), p.toBuyQuantity());
        assertEquals(d("30"), p.leftoverQuantity()); assertEquals(d("120"), p.requiredQuantity());
        assertEquals(java.math.BigInteger.ZERO, purchase(d("120"), d("500"), null).packCount());
        assertEquals(new java.math.BigInteger("10000000000000"),purchase(d("10000000"),d("0"),d(".000001")).packCount());
        assertNull(purchase(d("120"), d("0"), null).purchaseQuantity());
        assertThrows(IllegalArgumentException.class, () -> purchase(d("120"), d("0"), d("0")));
    }
    @Test void reserveAndBudgetUseUnroundedAmountsAndExposeOverrun() {
        var cost = price(d("200"), d("100"), prices(), Verification.ESTIMATED);
        var summary = summary(cost, d("0.1"));
        assertEquals(d("132.00"), summary.estimatedTotal().reference());
        assertEquals(d("154.00"), summary.estimatedTotal().upper());
        assertEquals("WITHIN_ESTIMATE", budget(cost, d("0.1"), d("154"), "CONSUMPTION", true).status());
        var crossed = budget(cost, d("0.1"), d("120"), "CONSUMPTION", true);
        assertEquals("UNCERTAIN_RANGE", crossed.status());assertEquals(d("34.00"), crossed.overrun().upper());
        assertFalse(crossed.guaranteed());
        assertEquals("OVER_ESTIMATE", budget(cost, d("0.1"), d("100"), "PURCHASE", true).status());
        assertEquals("UNVERIFIED_COST", budget(unknown("MISSING_PRICE"), d("0"), d("100"), "CONSUMPTION", true).status());
        assertEquals("NOT_ASSESSED", budget(empty(), d("0"), d("100"), "CONSUMPTION", false).status());
        for (String bad : List.of("-.01", ".31", ".12345")) assertThrows(IllegalArgumentException.class, () -> validateReserve(d(bad)));
    }
    @Test void totalsDoNotSumRoundedChildrenAndEstimatesNeverBecomeVerified() {
        var line = price(d("1"), d("3"), new Range(d("1"), d("1"), d("1")), Verification.ESTIMATED);
        var total = sum(List.of(line, line, line)).present();
        assertEquals(d("1.00"), total.reference()); assertEquals(Verification.ESTIMATED, total.verificationStatus());
        assertEquals(d("0.99"), line.present().reference().multiply(d("3")));
    }
}
