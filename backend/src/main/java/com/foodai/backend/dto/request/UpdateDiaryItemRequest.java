package com.foodai.backend.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** HITL fields are optional; a changed foodId/variantId re-captures the snapshot from the catalog. */
public record UpdateDiaryItemRequest(
        @Positive Long foodId,
        @DecimalMin("0.001") @DecimalMax("999999.999") BigDecimal portionMultiplier,
        @DecimalMin(value = "0.01", message = "Khối lượng phải lớn hơn hoặc bằng 0,01 g.")
        @DecimalMax(value = "5000.00", message = "Khối lượng không được vượt quá 5.000 g.")
        BigDecimal consumedGrams,
        @Positive Long variantId,
        @Size(max = 200) String customVariantName,
        @Size(max = 10) String portionKey,
        @DecimalMin("0.01") @DecimalMax("20") BigDecimal quantity) {
    public UpdateDiaryItemRequest(Long foodId, BigDecimal portionMultiplier, BigDecimal consumedGrams) {
        this(foodId, portionMultiplier, consumedGrams, null, null, null, null);
    }
    public boolean empty() {
        return foodId == null && portionMultiplier == null && consumedGrams == null && variantId == null
                && customVariantName == null && (portionKey == null || portionKey.isBlank());
    }
}
