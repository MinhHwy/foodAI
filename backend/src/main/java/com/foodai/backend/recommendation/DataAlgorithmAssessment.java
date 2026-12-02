package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Pure cost eligibility. No user data, persistence, clock or provider access. */
public final class DataAlgorithmAssessment {
    private DataAlgorithmAssessment() {}

    public enum Coverage { COMPLETE, PARTIAL, UNKNOWN }
    public enum Verification { VERIFIED, ESTIMATED, UNKNOWN }
    public enum Basis { CONSUMPTION, PURCHASE }
    public enum BudgetStatus { QUALIFIED, ESTIMATED_WITHIN_BUDGET, ESTIMATED_MAY_EXCEED, OVER_BUDGET, UNKNOWN, NOT_REQUESTED }
    public enum Placement { QUALIFIED_RECOMMENDATION, ESTIMATED_RECOMMENDATION, DISCOVERY, EXCLUDED }

    public record Bounds(BigDecimal lower, BigDecimal upper) {
        public Bounds {
            if (lower == null || upper == null || lower.signum() < 0 || upper.compareTo(lower) < 0)
                throw new IllegalArgumentException("Invalid cost bounds");
        }
        Bounds scale(BigDecimal factor) {
            return new Bounds(lower.multiply(factor), upper.multiply(factor));
        }
    }

    public record Cost(Coverage status, Verification verificationStatus,
                       BigDecimal lower, BigDecimal upper, Bounds knownSubtotal,
                       List<String> missingIngredientKeys, List<String> reasonCodes) {
        public Cost {
            Objects.requireNonNull(status);
            Objects.requireNonNull(verificationStatus);
            missingIngredientKeys = List.copyOf(missingIngredientKeys);
            reasonCodes = List.copyOf(reasonCodes);
            if (status == Coverage.COMPLETE) {
                new Bounds(lower, upper);
                if (!missingIngredientKeys.isEmpty())
                    throw new IllegalArgumentException("Complete cost cannot have missing ingredients");
            } else if (lower != null || upper != null) {
                throw new IllegalArgumentException("Incomplete totals must remain null");
            }
        }

        /** Caller supplies total costs for the requested people, never per-serving costs. */
        public Cost scaled(BigDecimal recipeServings, int people) {
            validatePeople(people);
            if (recipeServings == null || recipeServings.signum() <= 0)
                throw new IllegalArgumentException("Invalid recipe yield");
            // Keep lower/upper conservative; no rounding down an upper bound into a budget.
            BigDecimal lowFactor = BigDecimal.valueOf(people).divide(recipeServings, 18, java.math.RoundingMode.FLOOR);
            BigDecimal highFactor = BigDecimal.valueOf(people).divide(recipeServings, 18, java.math.RoundingMode.CEILING);
            Bounds known = knownSubtotal == null ? null : new Bounds(
                    knownSubtotal.lower().multiply(lowFactor), knownSubtotal.upper().multiply(highFactor));
            return new Cost(status, verificationStatus,
                    lower == null ? null : lower.multiply(lowFactor),
                    upper == null ? null : upper.multiply(highFactor), known, missingIngredientKeys, reasonCodes);
        }
    }

    public record BudgetAssessment(Basis basis, BigDecimal requestedVnd, int people,
                                   BudgetStatus status, List<String> reasonCodes) {
        public BudgetAssessment { reasonCodes = List.copyOf(reasonCodes); }
        public boolean qualified() { return status == BudgetStatus.QUALIFIED; }
        public boolean estimatedAcceptable() {
            return status == BudgetStatus.ESTIMATED_WITHIN_BUDGET || status == BudgetStatus.ESTIMATED_MAY_EXCEED;
        }
    }

    public static BudgetAssessment assess(Cost consumption, Cost purchase, Basis basis,
                                          BigDecimal budget, int people, BigDecimal reserveRate) {
        Objects.requireNonNull(basis);
        validatePeople(people);
        CookHomeCostCalculator.validateReserve(reserveRate);
        if (budget == null)
            return new BudgetAssessment(basis, null, people, BudgetStatus.NOT_REQUESTED, List.of());
        if (budget.signum() <= 0 || budget.compareTo(new BigDecimal("100000000")) > 0 || budget.scale() > 2)
            throw new IllegalArgumentException("Invalid total budget");
        Cost selected = basis == Basis.PURCHASE ? purchase : consumption;
        if (selected == null)
            return new BudgetAssessment(basis, budget, people, BudgetStatus.UNKNOWN, List.of("MISSING_" + basis + "_COST"));
        var reasons = new ArrayList<>(selected.reasonCodes());
        BigDecimal reserve = BigDecimal.ONE.add(reserveRate);
        BigDecimal lower = selected.lower() != null ? selected.lower()
                : selected.knownSubtotal() == null ? null : selected.knownSubtotal().lower();
        if (lower != null && lower.multiply(reserve).compareTo(budget) > 0)
            return new BudgetAssessment(basis, budget, people, BudgetStatus.OVER_BUDGET, List.of("KNOWN_LOWER_EXCEEDS_BUDGET"));
        if (selected.status() != Coverage.COMPLETE) {
            reasons.add("INCOMPLETE_COST");
        } else if (selected.verificationStatus() == Verification.VERIFIED) {
            if (selected.upper().multiply(reserve).compareTo(budget) <= 0) {
                return new BudgetAssessment(basis, budget, people, BudgetStatus.QUALIFIED, List.of());
            }
            reasons.add("BUDGET_WITHIN_UNCERTAIN_RANGE");
        } else if (selected.verificationStatus() == Verification.ESTIMATED) {
            if (selected.upper().multiply(reserve).compareTo(budget) <= 0) {
                reasons.add("ESTIMATED_COST");
                return new BudgetAssessment(basis, budget, people, BudgetStatus.ESTIMATED_WITHIN_BUDGET, reasons.stream().distinct().toList());
            }
            if (selected.lower().multiply(reserve).compareTo(budget) <= 0) {
                reasons.add("ESTIMATED_COST");
                reasons.add("MAY_EXCEED_BUDGET");
                return new BudgetAssessment(basis, budget, people, BudgetStatus.ESTIMATED_MAY_EXCEED, reasons.stream().distinct().toList());
            }
        } else {
            reasons.add("UNVERIFIED_COST");
        }
        return new BudgetAssessment(basis, budget, people, BudgetStatus.UNKNOWN, reasons.stream().distinct().toList());
    }

    /** Exclusions and allergies win in every group; fallback never upgrades eligibility. */
    public static Placement placement(boolean excludedOrAllergyMatch, boolean nutritionQualified,
                                      BudgetAssessment budget, boolean includeDiscovery) {
        Objects.requireNonNull(budget);
        if (excludedOrAllergyMatch || budget.status() == BudgetStatus.OVER_BUDGET)
            return Placement.EXCLUDED;
        boolean verifiedSatisfied = budget.status() == BudgetStatus.NOT_REQUESTED || budget.qualified();
        if (nutritionQualified && verifiedSatisfied)
            return Placement.QUALIFIED_RECOMMENDATION;
        if (nutritionQualified && budget.estimatedAcceptable())
            return Placement.ESTIMATED_RECOMMENDATION;
        return includeDiscovery ? Placement.DISCOVERY : Placement.EXCLUDED;
    }

    public static Cost fromCookAmount(CookHomeCostCalculator.Amount amount,
                                      List<String> missingIngredientKeys) {
        Objects.requireNonNull(amount);
        var presented = amount.present();
        Coverage coverage = switch (presented.status()) {
            case "COMPLETE" -> Coverage.COMPLETE;
            case "PARTIAL" -> Coverage.PARTIAL;
            default -> Coverage.UNKNOWN;
        };
        // Use internal precision. Presentation rounding must not change eligibility.
        Bounds known = amount.knownCount() > 0 ? new Bounds(amount.known().lower(), amount.known().upper()) : null;
        return new Cost(coverage, Verification.valueOf(presented.verificationStatus().name()),
                coverage == Coverage.COMPLETE ? amount.known().lower() : null,
                coverage == Coverage.COMPLETE ? amount.known().upper() : null,
                known, missingIngredientKeys, amount.reasons());
    }

    private static void validatePeople(int people) {
        if (people < 1 || people > 20) throw new IllegalArgumentException("Invalid people");
    }
}
