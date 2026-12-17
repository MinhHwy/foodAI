package com.foodai.backend.nutrition.controller;

import com.foodai.backend.dto.response.ApiResponse;
import com.foodai.backend.nutrition.dto.NutritionPreviewDtos;
import com.foodai.backend.nutrition.service.NutritionPreviewService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** POST /api/v1/nutrition/preview - variant/portion aware calculation for the scan result UI. */
@RestController
@RequestMapping("/api/v1/nutrition")
public class NutritionPreviewController {
    private final NutritionPreviewService service;

    public NutritionPreviewController(NutritionPreviewService service) {
        this.service = service;
    }

    @PostMapping("/preview")
    public ApiResponse<NutritionPreviewDtos.Response> preview(@Valid @RequestBody NutritionPreviewDtos.Request request) {
        return ApiResponse.success("Nutrition preview calculated.", service.preview(request));
    }
}
