package com.foodai.backend.dto.response;

import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import java.math.BigDecimal;
import java.util.List;

public record RecognitionResponse(
        Long sessionId, RecognitionSession.Status status, String imageUrl,
        String modelVersion, List<Item> items, boolean isMocked) {
    public RecognitionResponse(Long sessionId, RecognitionSession.Status status, String imageUrl,
                               String modelVersion, List<Item> items) {
        this(sessionId, status, imageUrl, modelVersion, items,
                modelVersion != null && modelVersion.startsWith("mock:"));
    }

    /**
     * One detected food instance. bbox* are center-normalized (0..1) values from the AI service.
     * aiVariantHint is optional (only when a variant classifier actually predicted one); the HITL
     * flow never requires it. selectedVariant* / portionKey reflect the user's review.
     */
    public record Item(
            Long id, String predictedLabel, Long predictedFoodId, String predictedFoodName,
            BigDecimal confidenceScore, Long selectedFoodId, String selectedFoodName,
            BigDecimal portionMultiplier, BigDecimal estimatedGrams,
            RecognitionItem.ItemStatus status,
            com.foodai.backend.entity.Food.NutritionStatus nutritionStatus,
            BigDecimal bboxX, BigDecimal bboxY, BigDecimal bboxWidth, BigDecimal bboxHeight,
            String portionMethod, String aiVariantHint,
            Long selectedVariantId, String selectedVariantName, String customVariantName, String portionKey) {
        public Item(Long id, String predictedLabel, Long predictedFoodId, String predictedFoodName,
                    BigDecimal confidenceScore, Long selectedFoodId, String selectedFoodName,
                    BigDecimal portionMultiplier, BigDecimal estimatedGrams, RecognitionItem.ItemStatus status,
                    com.foodai.backend.entity.Food.NutritionStatus nutritionStatus) {
            this(id, predictedLabel, predictedFoodId, predictedFoodName, confidenceScore, selectedFoodId,
                    selectedFoodName, portionMultiplier, estimatedGrams, status, nutritionStatus,
                    null, null, null, null, null, null, null, null, null, null);
        }
    }
}
