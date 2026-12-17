package com.foodai.backend.dto.request;

import com.foodai.backend.entity.MealType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** eatenAt includes an explicit offset, e.g. 2026-11-01T12:30:00+07:00. */
public record CreateDiaryMealRequest(
        @NotNull MealType mealType,
        @NotNull OffsetDateTime eatenAt,
        @Size(max = 500) String notes,
        @NotEmpty @Size(max = 50) List<@NotNull @Valid Item> items) {
    /**
     * Exactly one of foodId (manual item) or recognitionItemId (confirmed AI detection).
     * HITL additions (all optional, backward compatible): variantId must belong to the item's food;
     * customVariantName only with the food's "other" variant; portionKey (SMALL|MEDIUM|LARGE) x quantity
     * and consumedGrams are mutually exclusive.
     */
    public record Item(
            @Positive Long foodId,
            @Positive Long recognitionItemId,
            @DecimalMin("0.001") @DecimalMax("999999.999") BigDecimal portionMultiplier,
            @DecimalMin(value = "0.01", message = "Khối lượng phải lớn hơn hoặc bằng 0,01 g.")
            @DecimalMax(value = "5000.00", message = "Khối lượng không được vượt quá 5.000 g.")
            BigDecimal consumedGrams,
            @Positive Long variantId,
            @Size(max = 200) String customVariantName,
            @Size(max = 10) String portionKey,
            @DecimalMin("0.01") @DecimalMax("20") BigDecimal quantity) {
        public Item(Long foodId, Long recognitionItemId, BigDecimal portionMultiplier, BigDecimal consumedGrams) {
            this(foodId, recognitionItemId, portionMultiplier, consumedGrams, null, null, null, null);
        }
        public boolean hasHitlSelection() {
            return variantId != null || customVariantName != null || (portionKey != null && !portionKey.isBlank());
        }
    }
}
