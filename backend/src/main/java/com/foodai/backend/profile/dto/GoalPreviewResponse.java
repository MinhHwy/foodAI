package com.foodai.backend.profile.dto;

import java.math.BigDecimal;

/**
 * Authoritative Mifflin-St Jeor preview of daily calorie and macro targets
 * returned by POST /api/v1/me/goals/preview before the user confirms and saves.
 */
public record GoalPreviewResponse(
		String goalType,
		BigDecimal targetWeightKg,
		BigDecimal dailyCaloriesKcal,
		BigDecimal proteinTargetG,
		BigDecimal carbsTargetG,
		BigDecimal fatTargetG,
		BigDecimal estimatedBmrKcal,
		BigDecimal estimatedTdeeKcal,
		String calculationMethod,
		int proteinSharePct,
		int carbsSharePct,
		int fatSharePct,
		int calorieAdjustmentKcal,
		boolean safetyFloorApplied,
		String explanation
) {
}
