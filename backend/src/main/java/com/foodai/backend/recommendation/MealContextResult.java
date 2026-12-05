package com.foodai.backend.recommendation;

public record MealContextResult(
        MealClassification classification,
        double confidence,
        String reason,
        ResultSource source
) {
    static MealContextResult fallback() {
        return new MealContextResult(MealClassification.UNKNOWN, 0.0, null, ResultSource.FALLBACK);
    }
}
