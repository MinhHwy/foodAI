package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Cook arithmetic only. Inputs must have compatible identity/state/price basis. */
public final class CookHomeCostCalculator {
    private CookHomeCostCalculator() {}

    public enum Unit { G, KG, ML, L, PIECE, PACK }
    public enum Verification { VERIFIED, ESTIMATED, UNKNOWN }
    public record Range(BigDecimal lower, BigDecimal reference, BigDecimal upper) {
        public Range {
            Objects.requireNonNull(lower); Objects.requireNonNull(reference); Objects.requireNonNull(upper);
            if (lower.signum() < 0 || reference.compareTo(lower) < 0 || upper.compareTo(reference) < 0)
                throw new IllegalArgumentException("Invalid range");
        }
        Range multiply(BigDecimal factor) {
            return new Range(lower.multiply(factor), reference.multiply(factor), upper.multiply(factor));
        }
        Range add(Range other) {
            return new Range(lower.add(other.lower), reference.add(other.reference), upper.add(other.upper));
        }
    }
    public record Estimate(String status, BigDecimal lower, BigDecimal reference, BigDecimal upper,
                           BigDecimal knownLower, BigDecimal knownReference, BigDecimal knownUpper,
                           int missingIngredientCount, Verification verificationStatus, List<String> reasonCodes) {}
    /** Raw precision remains internal until presentation; never sum rounded response estimates. */
    public record Amount(Range known, int knownCount, int missingCount, Verification verification,
                         List<String> reasons) {
        public Amount { reasons = List.copyOf(reasons); }
        public Estimate present() {
            boolean complete = missingCount == 0;
            String status = complete ? knownCount == 0 ? "EMPTY" : "COMPLETE" : knownCount == 0 ? "UNKNOWN" : "PARTIAL";
            Range full = complete ? known : null;
            Range subtotal = knownCount > 0 || complete ? known : null;
            return new Estimate(status, low(full), ref(full), high(full), low(subtotal), ref(subtotal), high(subtotal),
                    missingCount, complete && knownCount > 0 ? verification : Verification.UNKNOWN, reasons);
        }
        Amount multiply(BigDecimal factor) {
            return new Amount(known.multiply(factor), knownCount, missingCount, verification, reasons);
        }
    }
    public record Summary(Estimate base, Estimate reserve, Estimate estimatedTotal) {}
    public record BudgetRange(BigDecimal lower, BigDecimal reference, BigDecimal upper) {}
    public record Budget(String basis, String status, BigDecimal budgetVnd, BudgetRange remaining,
                         BudgetRange overrun, boolean guaranteed) {}
    public record Purchase(BigDecimal requiredQuantity, BigDecimal pantryUsedQuantity, BigDecimal toBuyQuantity,
                           BigInteger packCount, BigDecimal purchaseQuantity, BigDecimal leftoverQuantity) {}

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Range ZERO_RANGE = new Range(ZERO, ZERO, ZERO);
    private static BigDecimal low(Range r) { return r == null ? null : r.lower.setScale(2, RoundingMode.FLOOR); }
    private static BigDecimal ref(Range r) { return r == null ? null : r.reference.setScale(2, RoundingMode.HALF_UP); }
    private static BigDecimal high(Range r) { return r == null ? null : r.upper.setScale(2, RoundingMode.CEILING); }
    public static Unit base(Unit unit) {
        return switch (unit) { case G, KG -> Unit.G; case ML, L -> Unit.ML; case PIECE -> Unit.PIECE;
            case PACK -> throw new IllegalArgumentException("UNIT_MISMATCH"); };
    }
    public static BigDecimal canonical(BigDecimal quantity, Unit unit) {
        if (quantity == null || quantity.signum() < 0) throw new IllegalArgumentException("Invalid quantity");
        base(unit);
        return unit == Unit.KG || unit == Unit.L ? quantity.multiply(new BigDecimal("1000")) : quantity;
    }
    public static BigDecimal scaled(BigDecimal quantity, BigDecimal yield, int people) {
        if (quantity == null || quantity.signum() <= 0 || yield == null || yield.signum() <= 0 || people < 1 || people > 20)
            throw new IllegalArgumentException("Invalid portion");
        return quantity.multiply(BigDecimal.valueOf(people)).divide(yield, 6, RoundingMode.CEILING);
    }
    public static Amount empty() { return new Amount(ZERO_RANGE, 0, 0, Verification.UNKNOWN, List.of()); }
    public static Amount unknown(String reason) { return new Amount(ZERO_RANGE, 0, 1, Verification.UNKNOWN, List.of(reason)); }
    public static Amount price(BigDecimal quantity, BigDecimal basisQuantity, Range price, Verification verification) {
        if (quantity == null || quantity.signum() < 0 || basisQuantity == null || basisQuantity.signum() <= 0)
            throw new IllegalArgumentException("Invalid price quantity");
        if (quantity.signum() == 0) return empty();
        if (price == null || verification == Verification.UNKNOWN) return unknown("MISSING_PRICE");
        return new Amount(new Range(quantity.multiply(price.lower).divide(basisQuantity, 18, RoundingMode.FLOOR),
                quantity.multiply(price.reference).divide(basisQuantity, 18, RoundingMode.HALF_UP),
                quantity.multiply(price.upper).divide(basisQuantity, 18, RoundingMode.CEILING)), 1, 0, verification, List.of());
    }
    public static Amount sum(List<Amount> amounts) {
        Range range = ZERO_RANGE; int known = 0, missing = 0;
        Verification verification = Verification.VERIFIED; var reasons = new ArrayList<String>();
        for (Amount amount : amounts) {
            range = range.add(amount.known); known += amount.knownCount; missing += amount.missingCount;
            if (amount.knownCount > 0 && amount.verification != Verification.VERIFIED) verification = Verification.ESTIMATED;
            reasons.addAll(amount.reasons);
        }
        return new Amount(range, known, missing, known == 0 ? Verification.UNKNOWN : verification,
                reasons.stream().distinct().toList());
    }
    public static Purchase purchase(BigDecimal required, BigDecimal pantry, BigDecimal packSize) {
        if (required == null || pantry == null || required.signum() < 0 || pantry.signum() < 0 ||
                packSize != null && packSize.signum() <= 0) throw new IllegalArgumentException("Invalid purchase quantity");
        BigDecimal used = required.min(pantry), need = required.subtract(used);
        if (need.signum() == 0) return new Purchase(required, used, need, BigInteger.ZERO, ZERO, ZERO);
        if (packSize == null) return new Purchase(required, used, need, null, null, null);
        BigInteger count = need.divide(packSize, 0, RoundingMode.CEILING).toBigIntegerExact();
        BigDecimal bought = packSize.multiply(new BigDecimal(count));
        return new Purchase(required, used, need, count, bought, bought.subtract(need));
    }
    public static void validateReserve(BigDecimal rate) {
        if (rate == null || rate.signum() < 0 || rate.compareTo(new BigDecimal("0.30")) > 0 || rate.scale() > 4)
            throw new IllegalArgumentException("Invalid reserve rate");
    }
    public static Summary summary(Amount amount, BigDecimal rate) {
        validateReserve(rate);
        return new Summary(amount.present(), amount.multiply(rate).present(), amount.multiply(BigDecimal.ONE.add(rate)).present());
    }
    public static Budget budget(Amount amount, BigDecimal rate, BigDecimal budget, String basis, boolean hasMenu) {
        validateReserve(rate);
        if (budget == null || budget.signum() <= 0 || !List.of("CONSUMPTION", "PURCHASE").contains(basis))
            throw new IllegalArgumentException("Invalid budget");
        if (!hasMenu) return new Budget(basis, "NOT_ASSESSED", budget, null, null, false);
        if (amount.missingCount > 0) return new Budget(basis, "UNVERIFIED_COST", budget, null, null, false);
        Range r = amount.known.multiply(BigDecimal.ONE.add(rate));
        String status = r.upper.compareTo(budget) <= 0 ? "WITHIN_ESTIMATE" : r.lower.compareTo(budget) > 0 ? "OVER_ESTIMATE" : "UNCERTAIN_RANGE";
        return new Budget(basis, status, budget,
                new BudgetRange(budget.subtract(r.upper).setScale(2, RoundingMode.FLOOR), budget.subtract(r.reference).setScale(2, RoundingMode.HALF_UP), budget.subtract(r.lower).setScale(2, RoundingMode.CEILING)),
                new BudgetRange(r.lower.subtract(budget).max(ZERO).setScale(2, RoundingMode.FLOOR), r.reference.subtract(budget).max(ZERO).setScale(2, RoundingMode.HALF_UP), r.upper.subtract(budget).max(ZERO).setScale(2, RoundingMode.CEILING)), false);
    }
}
