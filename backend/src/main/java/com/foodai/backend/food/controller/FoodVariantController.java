package com.foodai.backend.food.controller;

import com.foodai.backend.dto.response.ApiResponse;
import com.foodai.backend.food.dto.FoodVariantDtos;
import com.foodai.backend.food.service.FoodVariantCatalogService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * HITL variant catalog. Authenticated like every non-auth endpoint (SecurityConfig anyRequest().authenticated()).
 *  GET /api/v1/foods/{foodId}/variants          variants + resolved portions of one base food
 *  GET /api/v1/foods/{foodId}/portions          portions (optionally for ?variantId=)
 *  GET /api/v1/food-variants/search?q=&foodId=  variant search across published foods
 */
@RestController
@RequestMapping("/api/v1")
public class FoodVariantController {
    private final FoodVariantCatalogService service;

    public FoodVariantController(FoodVariantCatalogService service) {
        this.service = service;
    }

    @GetMapping("/foods/{foodId}/variants")
    public ApiResponse<FoodVariantDtos.Catalog> variants(@PathVariable Long foodId) {
        return ApiResponse.success("Variants loaded.", service.catalog(foodId));
    }

    @GetMapping("/foods/{foodId}/portions")
    public ApiResponse<List<FoodVariantDtos.Portion>> portions(@PathVariable Long foodId,
            @RequestParam(required = false) Long variantId) {
        return ApiResponse.success("Portions loaded.", service.portions(foodId, variantId));
    }

    @GetMapping("/food-variants/search")
    public ApiResponse<List<FoodVariantDtos.SearchHit>> search(@RequestParam(defaultValue = "") String q,
            @RequestParam(required = false) Long foodId, @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success("Variants found.", service.search(q, foodId, limit));
    }
}
