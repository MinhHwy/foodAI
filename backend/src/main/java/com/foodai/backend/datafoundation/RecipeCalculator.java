package com.foodai.backend.datafoundation;

import java.math.*;
import java.time.*;
import java.util.*;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Reference estimates, not measured cooked-dish nutrients or a store quotation. */
public final class RecipeCalculator {
    public enum Coverage { EMPTY, COMPLETE, PARTIAL, UNKNOWN }
    public record Conversion(BigDecimal gramsPerUnit, Provenance provenance) {
        public Conversion { positive(gramsPerUnit); provenance.validate(); }
    }
    public record Input(BigDecimal quantity, Unit unit, FoodState state, Conversion conversion,
                        Nutrition nutrition, Price price) {}
    public record Metric(Coverage status, BigDecimal total, BigDecimal knownSubtotal,
                         BigDecimal perServing, BigDecimal knownPerServing, int missingCount) {}
    public record Result(Map<String, Metric> metrics, String basis, boolean referenceOnly) {}

    public static BigDecimal grams(BigDecimal quantity, Unit unit, Conversion conversion) {
        positive(quantity); if (unit == null) throw invalid();
        return switch (unit) {
            case G -> quantity;
            case KG -> quantity.multiply(new BigDecimal("1000"));
            default -> conversion == null ? null : quantity.multiply(conversion.gramsPerUnit());
        };
    }
    private static BigDecimal canonical(BigDecimal quantity, Unit unit) {
        return unit == Unit.KG || unit == Unit.L ? quantity.multiply(new BigDecimal("1000")) : quantity;
    }
    private static int dimension(Unit unit) { return switch (unit) { case G, KG -> 0; case L, ML -> 1; case PIECE -> 2; }; }
    public Result calculate(List<Input> lines, BigDecimal servings, String region, Instant now, Duration priceMaxAge) {
        positive(servings);
        if (now == null || priceMaxAge == null || priceMaxAge.isNegative() || priceMaxAge.isZero() || lines.size() > 100) throw invalid();
        Map<String,List<BigDecimal>> values = new LinkedHashMap<>();
        for (String key : List.of("kcal","proteinG","fatG","carbsG","costVnd")) values.put(key,new ArrayList<>());
        for (Input line : lines) {
            BigDecimal mass = grams(line.quantity(),line.unit(),line.conversion());
            Nutrition n = line.nutrition();
            if (n != null) n.validate();
            boolean matched = n != null && mass != null && line.state() != null && line.state() != FoodState.UNKNOWN && n.state() == line.state();
            BigDecimal[] nutrients = matched ? new BigDecimal[]{n.kcal(),n.protein(),n.fat(),n.carbs()} : new BigDecimal[4];
            int i = 0;
            for (String key : List.of("kcal","proteinG","fatG","carbsG")) {
                BigDecimal amount = nutrients[i++];
                values.get(key).add(amount == null ? null : amount.multiply(mass).divide(new BigDecimal("100"),12,RoundingMode.HALF_UP));
            }
            Price p = line.price(); BigDecimal cost = null;
            if (p != null) {
                p.validate();
                boolean fresh = !p.observedAt().isAfter(now) && !p.observedAt().isBefore(now.minus(priceMaxAge));
                if (fresh && region != null && p.region().equals(region) && dimension(p.unit()) == dimension(line.unit()))
                    cost = canonical(line.quantity(),line.unit()).multiply(p.amount()).divide(canonical(p.basisQuantity(),p.unit()),12,RoundingMode.HALF_UP);
            }
            values.get("costVnd").add(cost);
        }
        Map<String,Metric> metrics = new LinkedHashMap<>();
        values.forEach((key, entries) -> {
            long known = entries.stream().filter(Objects::nonNull).count();
            Coverage status = entries.isEmpty() ? Coverage.EMPTY : known == 0 ? Coverage.UNKNOWN : known == entries.size() ? Coverage.COMPLETE : Coverage.PARTIAL;
            BigDecimal subtotal = known == 0 && !entries.isEmpty() ? null : entries.stream().filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
            BigDecimal total = status == Coverage.COMPLETE || status == Coverage.EMPTY ? subtotal : null;
            metrics.put(key,new Metric(status,round(total),round(subtotal),portion(total,servings),portion(subtotal,servings),entries.size()-(int)known));
        });
        return new Result(Collections.unmodifiableMap(metrics),"INGREDIENT_ESTIMATE_NOT_MEASURED_COOKED_RECIPE",true);
    }
    private static BigDecimal round(BigDecimal value) { return value == null ? null : value.setScale(2,RoundingMode.HALF_UP); }
    private static BigDecimal portion(BigDecimal value,BigDecimal servings) { return value == null ? null : value.divide(servings,2,RoundingMode.HALF_UP); }
}
