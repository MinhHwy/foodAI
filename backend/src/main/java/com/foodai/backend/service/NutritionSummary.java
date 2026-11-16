package com.foodai.backend.service;

import com.foodai.backend.dto.response.DiaryResponse.*;
import java.util.List;

/** Counts items, not meals: partial child totals must never disappear from a daily summary. */
public final class NutritionSummary {
    private NutritionSummary() {}
    public static Summary of(List<Nutrition> values, boolean unverified) {
        Nutrition known = NutritionCalculator.zero();
        int count = 0;
        for (Nutrition value : values) {
            if (value != null && value.complete()) {
                known = NutritionCalculator.plus(known, value);
                count++;
            }
        }
        Completeness status = values.isEmpty() ? Completeness.EMPTY : count == 0 ? Completeness.UNKNOWN
                : count == values.size() ? Completeness.COMPLETE : Completeness.PARTIAL;
        Nutrition subtotal = count == 0 && !values.isEmpty() ? null : known;
        return new Summary(status, status == Completeness.COMPLETE || status == Completeness.EMPTY ? known : null,
                subtotal, values.size(), count, values.size() - count, unverified);
    }
}
