package com.foodai.backend.nutrition.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * One entry of POST /api/v1/nutrition/calculate-multiple:
 * {"foodId": 1, "weight": 200} (grams). Food ids may repeat when the same
 * food is eaten twice; each item is calculated independently.
 */
public record NutritionCalculationItem(
		@NotNull(message = "foodId là bắt buộc.")
		@Positive(message = "foodId phải là số nguyên dương.")
		Long foodId,

		@NotNull(message = "Vui lòng nhập khối lượng.")
		@DecimalMin(value = "0.01", message = "Khối lượng phải lớn hơn hoặc bằng 0,01 g.")
		@DecimalMax(value = "5000.00", message = "Khối lượng không được vượt quá 5.000 g.")
		@Digits(integer = 4, fraction = 2, message = "Khối lượng không được vượt quá 5.000 g và tối đa 2 chữ số thập phân.")
		BigDecimal weight) {
}
