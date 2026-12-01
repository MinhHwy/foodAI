package com.foodai.backend.datafoundation;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.List;

/** DATA-02 contracts; never infer a recipe, permission, serving or food identity. */
public final class DataModel {
    private DataModel() {}
    public enum FoodState { RAW, COOKED, UNKNOWN }
    public enum Unit { G, KG, ML, L, PIECE }
    public record Provenance(String source, String externalId, String sourceUrl, String license,
                             boolean permissionVerified, Instant updatedAt, Instant retrievedAt) {
        public void validate() {
            bounded(source,80); bounded(externalId,255); bounded(license,255);
            if (license.equalsIgnoreCase("UNKNOWN") || license.equalsIgnoreCase("UNVERIFIED")) throw invalid();
            URI uri;
            try { uri = URI.create(sourceUrl); } catch (Exception ignored) { throw invalid(); }
            // Authored draft provenance is a local identifier, never a fabricated external URL/license.
            boolean authored = "urn".equals(uri.getScheme())
                    && uri.getRawSchemeSpecificPart().matches("foodai:authored:[a-z0-9:.-]+")
                    && "USER_AUTHORIZED_ORIGINAL_DRAFT".equals(license)
                    && "FoodAI AI-assisted draft; not kitchen-tested".equals(source);
            boolean external = "https".equals(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && uri.getQuery() == null;
            if (!permissionVerified || retrievedAt == null || (!authored && !external)) throw invalid();
        }
        @Override public String toString() { return "Provenance[redacted]"; }
    }
    public record Ingredient(String key, String name, FoodState state, Provenance provenance) {
        public void validate() { bounded(key,100); bounded(name,255); if (state == null) throw invalid(); provenance.validate(); }
    }
    public record RecipeLine(String ingredientKey, BigDecimal quantity, Unit unit) {
        public void validate() { required(ingredientKey); positive(quantity); if (unit == null) throw invalid(); }
    }
    public record Recipe(String key, Long foodId, String title, BigDecimal servings,
                         List<RecipeLine> ingredients, List<String> steps, Provenance provenance) {
        public Recipe { ingredients = List.copyOf(ingredients); steps = List.copyOf(steps); }
        public void validate() {
            bounded(key,100); bounded(title,255); positive(servings); provenance.validate();
            if (foodId != null && foodId <= 0 || ingredients.isEmpty() || ingredients.size() > 100
                    || steps.isEmpty() || steps.size() > 100) throw invalid();
            ingredients.forEach(RecipeLine::validate); steps.forEach(DataModel::required);
            if (ingredients.stream().map(RecipeLine::ingredientKey).distinct().count() != ingredients.size()) throw invalid();
        }
    }
    /** All nutrients are nullable, per 100g edible material; energy method is explicit. */
    public record Nutrition(BigDecimal kcal, BigDecimal protein, BigDecimal fat, BigDecimal carbs,
                            FoodState state, String energyMethod, Provenance provenance) {
        public void validate() {
            nonnegative(kcal); nonnegative(protein); nonnegative(fat); nonnegative(carbs);
            if (state == null) throw invalid(); required(energyMethod); provenance.validate();
        }
    }
    public record Price(BigDecimal amount, BigDecimal basisQuantity, Unit unit, String currency,
                        String region, Instant observedAt, Provenance provenance) {
        public void validate() {
            if (amount == null || amount.signum() < 0 || unit == null || !"VND".equals(currency)
                    || observedAt == null) throw invalid();
            positive(basisQuantity); required(region); provenance.validate();
        }
    }
    public static void required(String value) { if (value == null || value.isBlank() || value.length() > 2000) throw invalid(); }
    private static void bounded(String value,int max) { required(value); if (value.length()>max) throw invalid(); }
    public static void positive(BigDecimal value) { if (value == null || value.signum() <= 0) throw invalid(); }
    public static void nonnegative(BigDecimal value) { if (value != null && value.signum() < 0) throw invalid(); }
    public static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid or unlicensed data document"); }
}
