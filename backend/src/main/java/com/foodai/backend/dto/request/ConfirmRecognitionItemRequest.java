package com.foodai.backend.dto.request;

import com.foodai.backend.entity.RecognitionItem.ItemStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Review of one AI detection. CONFIRMED may correct the base food (foodId) and, in the HITL
 * architecture, carries the user-confirmed variant and portion. REJECTED removes an incorrect
 * or duplicate detection and accepts no food/portion values.
 */
public record ConfirmRecognitionItemRequest(
        @NotNull ItemStatus status,
        @Positive Long foodId,
        @DecimalMin(value = "0.001") @DecimalMax(value = "999999.999") BigDecimal portionMultiplier,
        @DecimalMin(value = "0.01", message = "Khối lượng phải lớn hơn hoặc bằng 0,01 g.")
        @DecimalMax(value = "5000.00", message = "Khối lượng không được vượt quá 5.000 g.")
        BigDecimal consumedGrams,
        @Size(max = 500) String correctionNote,
        @Positive Long variantId,
        @Size(max = 200) String customVariantName,
        @Size(max = 10) String portionKey,
        @DecimalMin("0.01") @DecimalMax("20") BigDecimal quantity) {
    public ConfirmRecognitionItemRequest(ItemStatus status, Long foodId, BigDecimal portionMultiplier,
                                         BigDecimal consumedGrams, String correctionNote) {
        this(status, foodId, portionMultiplier, consumedGrams, correctionNote, null, null, null, null);
    }
    public boolean hasHitlSelection() {
        return variantId != null || customVariantName != null || (portionKey != null && !portionKey.isBlank());
    }
}
