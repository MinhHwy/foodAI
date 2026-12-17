package com.foodai.backend.nutrition.dto;

import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodVariant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/** POST /api/v1/nutrition/preview - server-side calculation for the scan result cards (nothing is persisted). */
public final class NutritionPreviewDtos {
    private NutritionPreviewDtos() {}

    public record Request(@NotEmpty @Size(max = 50) List<@NotNull @Valid Item> items) {}

    public record Item(
            @Size(max = 64) String clientKey,
            @NotNull @Positive Long foodId,
            @Positive Long variantId,
            @Size(max = 200) String customVariantName,
            @Size(max = 10) String portionKey,
            @DecimalMin("0.01") @DecimalMax("20") BigDecimal quantity,
            @DecimalMin("0.01") @DecimalMax("5000") BigDecimal consumedGrams) {}

    /** calculationStatus: CALCULATED | UNAVAILABLE | INVALID (error explains why). */
    public record ItemResult(String clientKey, Long foodId, String foodNameVi, Long variantId, String variantNameVi,
                             boolean otherVariant, String customVariantName, String displayName,
                             String portionKey, String portionLabel, BigDecimal quantity, BigDecimal grams,
                             String weightSource, DiaryResponse.Nutrition nutrition, String calculationStatus,
                             List<String> missingReasons, Food.DataQuality dataQuality,
                             FoodVariant.VerificationStatus verificationStatus, String nutritionSource,
                             boolean unverified, String error) {}

    public record Response(List<ItemResult> items, DiaryResponse.Summary summary) {}
}
