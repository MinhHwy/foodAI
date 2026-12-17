package com.foodai.backend.nutrition.service;

import com.foodai.backend.dto.response.DiaryResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.nutrition.dto.NutritionPreviewDtos;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.service.CatalogSelectionResolver;
import com.foodai.backend.service.NutritionSummary;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authoritative preview of per-item and meal nutrition. Each item is validated independently
 * so one invalid card never hides the results of the others; invalid or unavailable items are
 * counted as missing so the meal total is reported as PARTIAL/UNKNOWN instead of a false total.
 */
@Service
public class NutritionPreviewService {
    private final FoodRepository foods;
    private final CatalogSelectionResolver resolver;

    public NutritionPreviewService(FoodRepository foods, CatalogSelectionResolver resolver) {
        this.foods = foods;
        this.resolver = resolver;
    }

    @Transactional(readOnly = true)
    public NutritionPreviewDtos.Response preview(NutritionPreviewDtos.Request request) {
        List<NutritionPreviewDtos.ItemResult> results = new ArrayList<>();
        List<DiaryResponse.Nutrition> values = new ArrayList<>();
        boolean unverified = false;
        for (NutritionPreviewDtos.Item item : request.items()) {
            NutritionPreviewDtos.ItemResult result = previewOne(item);
            results.add(result);
            values.add(result.nutrition());
            unverified |= result.unverified();
        }
        return new NutritionPreviewDtos.Response(results, NutritionSummary.of(values, unverified));
    }

    private NutritionPreviewDtos.ItemResult previewOne(NutritionPreviewDtos.Item item) {
        Food food = foods.findById(item.foodId()).orElse(null);
        try {
            if (food == null) throw new FoodApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "Món ăn không tồn tại.");
            CatalogSelectionResolver.Selection s = resolver.select(food, item.variantId(), item.customVariantName(),
                    item.portionKey(), item.quantity(), item.consumedGrams());
            DiaryResponse.Nutrition nutrition = resolver.nutrition(s);
            Food.DataQuality quality = resolver.quality(s);
            boolean unverified = nutrition != null && quality != Food.DataQuality.VERIFIED;
            return new NutritionPreviewDtos.ItemResult(item.clientKey(), food.getId(), food.getNameVi(),
                    s.variant() == null ? null : s.variant().getId(),
                    s.variant() == null ? null : s.variant().getNameVi(), s.customVariant(), s.customVariantName(),
                    s.displayName(), s.portion() == null ? null : s.portion().getPortionKey().name(),
                    s.portion() == null ? null : s.portion().getLabelVi(), s.quantity(), s.grams(),
                    s.weightSource().name(), nutrition, nutrition == null ? "UNAVAILABLE" : "CALCULATED",
                    resolver.missingReasons(s), nutrition == null ? null : quality,
                    s.variant() == null ? null : s.variant().getVerificationStatus(),
                    nutrition == null ? null : (s.variant() != null ? s.variant().getNutritionSource() : food.getNutritionSource()),
                    unverified, null);
        } catch (FoodApiException ex) {
            return new NutritionPreviewDtos.ItemResult(item.clientKey(), item.foodId(),
                    food == null ? null : food.getNameVi(), item.variantId(), null, false, null, null,
                    item.portionKey(), null, item.quantity(), item.consumedGrams(), null, null, "INVALID",
                    List.of("INVALID_SELECTION"), null, null, null, false, ex.getMessage());
        }
    }
}
