package com.foodai.backend.profile.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;

/**
 * Response of GET /api/v1/me and of every profile mutation. Sensitive fields
 * (password hash, token version, security internals) are intentionally absent.
 */
public record MeResponse(UserDto user, ProfileDto profile, SettingsDto settings, GoalDto goals, boolean activityAssumed) {

    public MeResponse(UserDto user, ProfileDto profile, SettingsDto settings, GoalDto goals) {
        this(user, profile, settings, goals, profile != null && profile.ageYears() != null
                && profile.ageYears() >= 18 && "ADULT".equals(profile.ageGroup()) && profile.activityLevel() == null);
    }

    public MeResponse {
        if (profile == null || profile.ageYears() == null || profile.ageYears() < 18
                || !"ADULT".equals(profile.ageGroup())) {
            goals = null;
            activityAssumed = false;
        }
    }

	public record KeyLabelDto(String key, String label) {}

	public record UserDto(Long id, String fullName, String email, String role, LocalDateTime emailVerifiedAt,
			LocalDateTime createdAt) {

		public static UserDto from(User user) {
			return new UserDto(user.getId(), user.getFullName(), user.getEmail(), user.getRole().name(),
					user.getEmailVerifiedAt(), user.getCreatedAt());
		}
	}

	public record ProfileDto(
			Integer ageYears,
			String biologicalSex,
			BigDecimal heightCm,
			BigDecimal currentWeightKg,
			String activityLevel,
			String avatarUrl,
			LocalDateTime updatedAt,
			String onboardingStatus,
			LocalDateTime onboardingCompletedAt,
			String ageGroup,
			String allergyDeclarationStatus,
			List<KeyLabelDto> allergies,
			List<KeyLabelDto> preferences) {

		public static ProfileDto from(UserProfile profile) {
			return from(profile, List.of(), List.of());
		}

		public static ProfileDto from(UserProfile profile, List<UserAllergy> allergies,
				List<UserDietaryPreference> preferences) {
			return new ProfileDto(
					profile.getAgeYears(),
					profile.getBiologicalSex().name(),
					profile.getHeightCm(),
					profile.getCurrentWeightKg(),
					profile.getActivityLevel() == null ? null : profile.getActivityLevel().name(),
					profile.getAvatarUrl(),
					profile.getUpdatedAt(),
					profile.getOnboardingStatus() == null ? UserProfile.OnboardingStatus.NOT_STARTED.name()
							: profile.getOnboardingStatus().name(),
					profile.getOnboardingCompletedAt(),
					profile.getAgeGroup() == null ? UserProfile.AgeGroup.UNSPECIFIED.name()
							: profile.getAgeGroup().name(),
					profile.getAllergyDeclarationStatus() == null
							? UserProfile.AllergyDeclarationStatus.UNDECLARED.name()
							: profile.getAllergyDeclarationStatus().name(),
					allergies == null ? List.of()
							: allergies.stream().map(a -> new KeyLabelDto(a.getAllergenKey(), a.getAllergenLabel()))
									.toList(),
					preferences == null ? List.of()
							: preferences.stream()
									.map(p -> new KeyLabelDto(p.getPreferenceKey(), p.getPreferenceLabel()))
									.toList());
		}
	}

	public record SettingsDto(String timezoneName, String energyUnit, String weightUnit, Boolean dailyRemindersEnabled,
			String dietaryNotes, LocalDateTime updatedAt) {

		public static SettingsDto from(UserSettings settings) {
			return new SettingsDto(settings.getTimezoneName(), settings.getEnergyUnit().name(),
					settings.getWeightUnit().name(), settings.getDailyRemindersEnabled(), settings.getDietaryNotes(),
					settings.getUpdatedAt());
		}
	}

	public record GoalDto(String goalType, BigDecimal targetWeightKg, BigDecimal dailyCaloriesKcal,
			BigDecimal proteinTargetG, BigDecimal carbsTargetG, BigDecimal fatTargetG, BigDecimal estimatedBmrKcal,
			BigDecimal estimatedTdeeKcal, String calculationMethod, LocalDate effectiveFrom, LocalDate effectiveTo) {

		public static GoalDto from(UserGoal goal) {
			return new GoalDto(goal.getGoalType().name(), goal.getTargetWeightKg(), goal.getDailyCaloriesKcal(),
					goal.getProteinTargetG(), goal.getCarbsTargetG(), goal.getFatTargetG(), goal.getEstimatedBmrKcal(),
					goal.getEstimatedTdeeKcal(), goal.getCalculationMethod(), goal.getEffectiveFrom(),
					goal.getEffectiveTo());
		}
	}
}
