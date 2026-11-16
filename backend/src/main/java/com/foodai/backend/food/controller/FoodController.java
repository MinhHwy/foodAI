package com.foodai.backend.food.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.foodai.backend.common.error.ApiException;
import com.foodai.backend.entity.Food;
import com.foodai.backend.food.dto.FoodNutritionResponse;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.food.dto.CatalogFoodResponse;
import com.foodai.backend.dto.response.ApiResponse;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

/**
 * GET /api/v1/foods/{foodId}/nutrition — publishes the raw nutrition data of a
 * food exactly as stored in the `foods` table (per-100g reference values plus
 * the standard serving portion). This endpoint responds with data only; the
 * scaled calculations for requested weights live in the nutrition module
 * (POST /api/v1/nutrition/calculate…).
 */
@RestController
@RequestMapping("/api/v1/foods")
public class FoodController {

	private final FoodRepository foodRepository;

	public FoodController(FoodRepository foodRepository) {
		this.foodRepository = foodRepository;
	}

	@GetMapping("/{foodId}/nutrition")
	FoodNutritionResponse nutrition(@PathVariable Long foodId) {
		Food food = foodRepository.findById(foodId)
				.orElseThrow(() -> new ApiException.NotFoundException("Món ăn không tồn tại (id=" + foodId + ")."));
		return FoodNutritionResponse.from(food);
	}

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<CatalogFoodResponse.Page> catalog(@RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long categoryId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = foodRepository.searchCatalog(Food.CatalogStatus.PUBLISHED, q.trim(), categoryId,
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)), Sort.by("nameVi", "id")));
        return ApiResponse.success("Catalog loaded.", new CatalogFoodResponse.Page(
                result.getContent().stream().map(CatalogFoodResponse::from).toList(), result.getNumber(),
                result.getSize(), result.getTotalElements(), result.getTotalPages()));
    }
}
