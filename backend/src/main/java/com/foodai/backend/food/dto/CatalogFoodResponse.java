package com.foodai.backend.food.dto;

import com.foodai.backend.entity.Food;
import java.math.BigDecimal;
import java.util.List;

public record CatalogFoodResponse(Long id, String nameVi, String nameEn, Long categoryId, String imageUrl,
        Food.CatalogStatus catalogStatus, Food.NutritionStatus nutritionStatus, Food.DataQuality dataQuality,
        String standardServingLabel, BigDecimal standardServingGrams) {
    public static CatalogFoodResponse from(Food f) {
        return new CatalogFoodResponse(f.getId(), f.getNameVi(), f.getNameEn(),
                f.getCategory() == null ? null : f.getCategory().getId(), f.getImageUrl(), f.getCatalogStatus(),
                f.getNutritionStatus(), f.getDataQuality(), f.getStandardServingLabel(), f.getStandardServingGrams());
    }
    public record Page(List<CatalogFoodResponse> items, int page, int size, long totalElements, int totalPages) {}
}
