package com.foodai.backend.food.service;

import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.FoodPortion;
import com.foodai.backend.entity.FoodVariant;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.food.dto.FoodVariantDtos;
import com.foodai.backend.repository.FoodPortionRepository;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.FoodVariantRepository;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Variant and portion catalog read service (HITL architecture). Data is loaded from the DB, never hard-coded. */
@Service
public class FoodVariantCatalogService {
    private final FoodRepository foods;
    private final FoodVariantRepository variants;
    private final FoodPortionRepository portions;

    public FoodVariantCatalogService(FoodRepository foods, FoodVariantRepository variants,
                                     FoodPortionRepository portions) {
        this.foods = foods;
        this.variants = variants;
        this.portions = portions;
    }

    @Transactional(readOnly = true)
    public FoodVariantDtos.Catalog catalog(Long foodId) {
        Food food = publishedFood(foodId);
        List<FoodVariantDtos.Portion> foodPortions = portions
                .findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(food.getId())
                .stream().map(FoodVariantDtos.Portion::from).toList();
        List<FoodVariantDtos.Variant> list = variants.findByFoodIdAndActiveTrueOrderByDisplayOrderAscIdAsc(food.getId())
                .stream().map(v -> FoodVariantDtos.Variant.from(v, portionsFor(v, foodPortions))).toList();
        return new FoodVariantDtos.Catalog(food.getId(), food.getNameVi(),
                food.hasNutrition() ? Food.NutritionStatus.AVAILABLE : Food.NutritionStatus.PENDING,
                foodPortions, list);
    }

    @Transactional(readOnly = true)
    public List<FoodVariantDtos.Portion> portions(Long foodId, Long variantId) {
        Food food = publishedFood(foodId);
        List<FoodVariantDtos.Portion> foodPortions = portions
                .findByFoodIdAndVariantIsNullAndActiveTrueOrderByDisplayOrderAsc(food.getId())
                .stream().map(FoodVariantDtos.Portion::from).toList();
        if (variantId == null) return foodPortions;
        FoodVariant variant = variants.findById(variantId)
                .filter(v -> v.belongsTo(food) && v.isActive())
                .orElseThrow(() -> new FoodApiException(HttpStatus.BAD_REQUEST, "Biến thể không thuộc món ăn đã chọn."));
        return portionsFor(variant, foodPortions);
    }

    @Transactional(readOnly = true)
    public List<FoodVariantDtos.SearchHit> search(String q, Long foodId, int limit) {
        String query = q == null ? "" : q.strip();
        if (query.length() > 100) throw new FoodApiException(HttpStatus.BAD_REQUEST, "Từ khóa tối đa 100 ký tự.");
        int size = Math.min(50, Math.max(1, limit));
        return variants.search(query, foodId, Food.CatalogStatus.PUBLISHED, PageRequest.of(0, size)).stream()
                .map(FoodVariantDtos.SearchHit::from).toList();
    }

    private List<FoodVariantDtos.Portion> portionsFor(FoodVariant variant, List<FoodVariantDtos.Portion> fallback) {
        List<FoodPortion> specific = portions.findByVariantIdAndActiveTrueOrderByDisplayOrderAsc(variant.getId());
        return specific.isEmpty() ? fallback : specific.stream().map(FoodVariantDtos.Portion::from).toList();
    }

    private Food publishedFood(Long foodId) {
        if (foodId == null || foodId <= 0) throw new FoodApiException(HttpStatus.BAD_REQUEST, "Mã món ăn không hợp lệ.");
        Food food = foods.findById(foodId)
                .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Món ăn không tồn tại."));
        if (food.getCatalogStatus() != Food.CatalogStatus.PUBLISHED)
            throw new FoodApiException(HttpStatus.NOT_FOUND, "Món ăn không tồn tại.");
        return food;
    }
}
