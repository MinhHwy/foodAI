package com.foodai.backend.discovery;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Proposal API contract records for Discovery Feed & Food Gacha (Phase A).
 */
public final class DiscoveryContract {

    private DiscoveryContract() {}

    public enum MealType { ALL, BREAKFAST, LUNCH, DINNER, SNACK }

    public enum Mode { ALL, COOK_HOME, EAT_OUT }

    public enum DiscoveryIntent { EXACT_POPULAR_DISH, SIMILAR_RESTAURANT, HOME_COOKING_ONLY }

    public enum IngredientCoverageStatus { COMPLETE, PARTIAL, UNKNOWN }

    public enum GachaStatus { PICKED, NO_ELIGIBLE_DISHES }

    public record CostData(
            String status,
            BigDecimal minVnd,
            BigDecimal maxVnd,
            String currency
    ) {}

    public record DishSearchMeta(
            String canonicalDishName,
            List<String> searchAliases,
            DiscoveryIntent discoveryIntent,
            String googleMapsSearchUrl
    ) {}

    public record DiscoveryDish(
            String dishKey,
            Long foodId,
            Long recipeId,
            String nameVi,
            String imageUrl,
            String imageStatus,
            List<String> mealTypes,
            String cuisineCategory,
            IngredientCoverageStatus ingredientCoverageStatus,
            boolean cookHomeAvailable,
            boolean eatOutAvailable,
            String effectiveRegion,
            CostData costData,
            DishSearchMeta dishSearchMeta
    ) {}

    public record AllergyContext(
            boolean hasActiveAllergies,
            List<String> excludedAllergens,
            String safetyNotice
    ) {}

    public record FeedResponse(
            List<DiscoveryDish> items,
            AllergyContext allergyContext,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record GachaRequest(
            MealType mealType,
            Mode mode,
            @Min(1) @Max(100000000) BigDecimal maxBudgetVnd,
            @Size(max = 20) List<@Size(max = 60) String> preferredTags,
            @Size(max = 200) List<@Size(max = 60) String> excludeDishKeys
    ) {
        public GachaRequest {
            mealType = mealType == null ? MealType.ALL : mealType;
            mode = mode == null ? Mode.ALL : mode;
            preferredTags = preferredTags == null ? List.of() : List.copyOf(preferredTags);
            excludeDishKeys = excludeDishKeys == null ? List.of() : List.copyOf(excludeDishKeys);
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GachaResponse(
            GachaStatus status,
            int poolSize,
            int remainingUnseenCount,
            DiscoveryDish dish,
            AllergyContext allergyContext
    ) {}

    // --- Phase B: Places (POI) DTOs ---

    public enum PoiCategory {
        ALL, RESTAURANT, CAFE, FAST_FOOD, FOOD_COURT,
        NOODLE_SHOP, RICE_SHOP, STREET_FOOD, GROCERY_MARKET
    }

    public record PoiSource(
            String sourceName,
            String recordId,
            String property,
            String license,
            String licenseUrl,
            String updateTime
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PoiAttribution(
            String sourceName,
            String license,
            String release,
            String checkedAt,
            List<PoiSource> sources
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PoiOptionalFields(
            Object rating,
            Object reviewCount,
            Object priceLevel,
            Object openingHours,
            String phone,
            Object imageUrl,
            String operationalStatus,
            String menuEvidence
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CanonicalPoi(
            String id,
            String name,
            String canonicalCategory,
            List<String> rawCategories,
            String address,
            String areaLabel,
            BigDecimal latitude,
            BigDecimal longitude,
            Integer distanceMeters,
            String distanceType,
            String googleMapsUrl,
            String dataQualityTier,
            PoiAttribution sourceAttribution,
            PoiOptionalFields optionalFields,
            String matchType,
            String matchDisclaimer
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PlacesPagination(
            String cursor,
            String nextCursor,
            int limit,
            long totalApprox,
            boolean hasMore
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record GoogleMapsFallback(
            String url,
            String label
    ) {}

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PlacesResponse(
            String providerId,
            boolean isMock,
            String snapshotVersion,
            String qualityPolicyVersion,
            boolean attributionRequired,
            String disclaimer,
            List<CanonicalPoi> places,
            PlacesPagination pagination,
            GoogleMapsFallback googleMapsFallback
    ) {}
}
