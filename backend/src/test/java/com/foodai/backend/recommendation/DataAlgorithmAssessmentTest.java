package com.foodai.backend.recommendation;

import static com.foodai.backend.recommendation.DataAlgorithmAssessment.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Synthetic arithmetic only; no profile, diary, DB or provider access. */
class DataAlgorithmAssessmentTest {
    private static BigDecimal b(String value) { return new BigDecimal(value); }
    private static Cost complete(String lower, String upper, Verification verification) {
        return new Cost(Coverage.COMPLETE, verification, b(lower), b(upper), null, List.of(), List.of());
    }
    private static Cost missing() {
        return new Cost(Coverage.UNKNOWN, Verification.UNKNOWN, null, null, null, List.of("test"), List.of("MISSING_PRICE"));
    }
    private static BudgetAssessment assess(Cost cost, String budget) {
        return DataAlgorithmAssessment.assess(cost, null, Basis.CONSUMPTION, b(budget), 2, BigDecimal.ZERO);
    }

    @Test void nullCostNeverPassesBudgetAndDiscoveryRequiresOptIn() {
        var budget = DataAlgorithmAssessment.assess(null, null, Basis.CONSUMPTION, b("50000"), 2, b("0"));
        assertEquals(BudgetStatus.UNKNOWN, budget.status());
        assertFalse(budget.qualified());
        assertEquals(Placement.EXCLUDED, placement(false, true, budget, false));
        assertEquals(Placement.DISCOVERY, placement(false, true, budget, true));
    }

    @Test void partialCostCannotQualifyFromKnownSubtotal() {
        var partial = new Cost(Coverage.PARTIAL, Verification.VERIFIED, null, null,
                new Bounds(b("20000"), b("30000")), List.of("missing"), List.of());
        assertEquals(BudgetStatus.UNKNOWN, assess(partial, "50000").status());
        assertEquals(BudgetStatus.OVER_BUDGET, assess(partial, "10000").status());
    }

    @Test void completeEstimatedCostCannotBecomeVerifiedByOptInOrCoverage() {
        var within = assess(complete("20000", "30000", Verification.ESTIMATED), "50000");
        assertEquals(BudgetStatus.ESTIMATED_WITHIN_BUDGET, within.status());
        assertFalse(within.qualified());
        assertEquals(Placement.ESTIMATED_RECOMMENDATION, DataAlgorithmAssessment.placement(false, true, within, true));

        var mayExceed = assess(complete("20000", "60000", Verification.ESTIMATED), "50000");
        assertEquals(BudgetStatus.ESTIMATED_MAY_EXCEED, mayExceed.status());
        assertFalse(mayExceed.qualified());
        assertEquals(Placement.ESTIMATED_RECOMMENDATION, DataAlgorithmAssessment.placement(false, true, mayExceed, true));

        var over = assess(complete("60000", "80000", Verification.ESTIMATED), "50000");
        assertEquals(BudgetStatus.OVER_BUDGET, over.status());
        assertEquals(Placement.EXCLUDED, DataAlgorithmAssessment.placement(false, true, over, true));
    }

    @Test void verifiedUpperAndReserveDetermineQualification() {
        var cost = complete("40000", "60000", Verification.VERIFIED);
        assertEquals(BudgetStatus.UNKNOWN, assess(cost, "50000").status());
        assertEquals(BudgetStatus.QUALIFIED, assess(cost, "60000").status());
        assertEquals(BudgetStatus.OVER_BUDGET, assess(cost, "30000").status());
        assertEquals(BudgetStatus.UNKNOWN, DataAlgorithmAssessment.assess(cost, null, Basis.CONSUMPTION,
                b("60000"), 2, b("0.1")).status());
    }

    @Test void consumptionDoesNotSubstituteForUnknownPurchase() {
        var cost = complete("10000", "20000", Verification.VERIFIED);
        assertEquals(BudgetStatus.UNKNOWN, DataAlgorithmAssessment.assess(cost, null, Basis.PURCHASE,
                b("50000"), 2, b("0")).status());
        assertEquals(BudgetStatus.UNKNOWN, DataAlgorithmAssessment.assess(cost, missing(), Basis.PURCHASE,
                b("50000"), 2, b("0")).status());
    }

    @Test void allergyAndOverBudgetNeverAppearEvenInDiscovery() {
        var qualified = assess(complete("100", "200", Verification.VERIFIED), "50000");
        assertEquals(Placement.EXCLUDED, placement(true, true, qualified, true));
        var over = assess(complete("60000", "70000", Verification.VERIFIED), "50000");
        assertEquals(Placement.EXCLUDED, placement(false, true, over, true));
        assertEquals(Placement.DISCOVERY, placement(false, false, qualified, true));
    }

    @Test void notRequestedIsNotBudgetQualified() {
        var budget = DataAlgorithmAssessment.assess(null, null, Basis.PURCHASE, null, 1, b("0"));
        assertEquals(BudgetStatus.NOT_REQUESTED, budget.status());
        assertFalse(budget.qualified());
        assertEquals(Placement.QUALIFIED_RECOMMENDATION, placement(false, true, budget, false));
    }

    @Test void servingsAndBudgetMatrixUsesTotalNotPerServingCosts() {
        var recipe = complete("24000", "30000", Verification.VERIFIED);
        for (int people : List.of(1, 2, 4)) {
            Cost total = recipe.scaled(b("2"), people);
            for (String budget : List.of("30000", "50000", "100000", "200000")) {
                var assessment = DataAlgorithmAssessment.assess(total, null, Basis.CONSUMPTION, b(budget), people, b("0"));
                assertEquals(total.upper().compareTo(b(budget)) <= 0, assessment.qualified());
            }
        }
        assertEquals(BudgetStatus.OVER_BUDGET, assess(recipe.scaled(b("2"), 4), "30000").status());
    }

    @Test void emptyDoesNotMagicallyBecomeVerifiedFreePurchase() {
        var cost = fromCookAmount(CookHomeCostCalculator.empty(), List.of());
        assertEquals(Coverage.UNKNOWN, cost.status());
        assertFalse(assess(cost, "50000").qualified());
    }

    @Test void genuineKnownZeroIsNotUnknown() {
        assertEquals(BudgetStatus.QUALIFIED, assess(complete("0", "0", Verification.VERIFIED), "1").status());
    }

    @Test void fractionalUpperCannotRoundDownToBudget() {
        var amount = CookHomeCostCalculator.price(b("1"), b("3"),
                new CookHomeCostCalculator.Range(b("2"), b("2"), b("2")), CookHomeCostCalculator.Verification.VERIFIED);
        var cost = fromCookAmount(amount, List.of());
        // A second cost raises the amount just over one VND; presentation rounding is irrelevant.
        var over = new Cost(Coverage.COMPLETE, Verification.VERIFIED, b("1.001"), b("1.001"), null, List.of(), List.of());
        assertTrue(cost.upper().compareTo(b("0.66")) > 0);
        assertFalse(assess(over, "1").qualified());
    }

    @Test void invalidTotalBudgetAndImpossibleCompletenessRejected() {
        for (String budget : List.of("0", "-1", "100000001", "1.001"))
            assertThrows(IllegalArgumentException.class, () -> assess(missing(), budget));
        assertThrows(IllegalArgumentException.class, () -> new Cost(Coverage.PARTIAL, Verification.UNKNOWN,
                b("1"), b("2"), null, List.of("missing"), List.of()));
        assertThrows(IllegalArgumentException.class, () -> complete("2", "1", Verification.VERIFIED));
        assertThrows(IllegalArgumentException.class, () -> missing().scaled(b("2"), 0));
    }
}
