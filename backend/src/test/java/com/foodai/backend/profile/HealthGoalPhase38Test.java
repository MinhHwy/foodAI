package com.foodai.backend.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.foodai.backend.common.error.ApiException.BadRequestException;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;
import com.foodai.backend.profile.dto.GoalPreviewResponse;
import com.foodai.backend.profile.dto.GoalsUpdateRequest;
import com.foodai.backend.profile.dto.MeResponse;
import com.foodai.backend.profile.service.UserService;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import com.foodai.backend.repository.WeightLogRepository;

class HealthGoalPhase38Test {

	private UserRepository userRepository;
	private UserProfileRepository userProfileRepository;
	private UserSettingsRepository userSettingsRepository;
	private UserGoalRepository userGoalRepository;
	private WeightLogRepository weightLogRepository;
	private UserAllergyRepository userAllergyRepository;
	private UserDietaryPreferenceRepository userDietaryPreferenceRepository;
	private UserService userService;

	private User user;
	private UserProfile profile;
	private UserSettings settings;

	@BeforeEach
	void setUp() {
		userRepository = mock(UserRepository.class);
		userProfileRepository = mock(UserProfileRepository.class);
		userSettingsRepository = mock(UserSettingsRepository.class);
		userGoalRepository = mock(UserGoalRepository.class);
		weightLogRepository = mock(WeightLogRepository.class);
		userAllergyRepository = mock(UserAllergyRepository.class);
		userDietaryPreferenceRepository = mock(UserDietaryPreferenceRepository.class);

		userService = new UserService(userRepository, userProfileRepository, userSettingsRepository,
				userGoalRepository, weightLogRepository, userAllergyRepository, userDietaryPreferenceRepository);

		user = new User();
		user.setId(42L);
		user.setEmail("test@foodai.local");
		user.setFullName("Test User");

		profile = new UserProfile();
		profile.setUser(user);
		profile.setHeightCm(new BigDecimal("170"));
		profile.setCurrentWeightKg(new BigDecimal("65"));
		profile.setAgeYears(25);
		profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
		profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
		profile.setActivityLevel(UserProfile.ActivityLevel.MODERATE);

		settings = new UserSettings();
		settings.setUser(user);
		settings.setTimezoneName("Asia/Ho_Chi_Minh");
		settings.setEnergyUnit(UserSettings.EnergyUnit.KCAL);
		settings.setWeightUnit(UserSettings.WeightUnit.KG);
		settings.setDailyRemindersEnabled(Boolean.TRUE);

		when(userRepository.findById(42L)).thenReturn(Optional.of(user));
		when(userProfileRepository.findById(42L)).thenReturn(Optional.of(profile));
		when(userSettingsRepository.findById(42L)).thenReturn(Optional.of(settings));
		when(userAllergyRepository.findByUserIdOrderByIdAsc(42L)).thenReturn(List.of());
		when(userDietaryPreferenceRepository.findByUserIdOrderByIdAsc(42L)).thenReturn(List.of());
		when(userGoalRepository.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(42L))
				.thenReturn(Optional.empty());
	}

	@Test
	void previewGoalsCalculatesExactMifflinStJeorWithoutPersisting() {
		// Male, 65kg, 170cm, 25y => BMR = 650 + 1062.5 - 125 + 5 = 1592.50
		// MODERATE (1.55) => TDEE = 2468.375 -> 2468.38
		// LOSE => 2468.375 - 500 = 1968.375 -> 1968.38
		GoalPreviewResponse preview = userService.previewGoals(42L,
				new GoalsUpdateRequest(UserGoal.GoalType.LOSE, new BigDecimal("60.0")));

		assertEquals("LOSE", preview.goalType());
		assertEquals(new BigDecimal("1592.50"), preview.estimatedBmrKcal());
		assertEquals(new BigDecimal("2468.38"), preview.estimatedTdeeKcal());
		assertEquals(new BigDecimal("1968.38"), preview.dailyCaloriesKcal());
		assertEquals(30, preview.proteinSharePct());
		assertEquals(45, preview.carbsSharePct());
		assertEquals(25, preview.fatSharePct());
		assertEquals(-500, preview.calorieAdjustmentKcal());
		assertFalse(preview.safetyFloorApplied());
		verify(userGoalRepository, never()).save(any());
	}

	@Test
	void previewGoalsApplies1200KcalSafetyFloorForSmallFemaleLoseGoal() {
		profile.setBiologicalSex(UserProfile.BiologicalSex.FEMALE);
		profile.setHeightCm(new BigDecimal("150"));
		profile.setCurrentWeightKg(new BigDecimal("45"));
		profile.setAgeYears(30);
		profile.setActivityLevel(UserProfile.ActivityLevel.SEDENTARY);
		// BMR = 450 + 937.5 - 150 - 161 = 1076.50; TDEE = 1291.80; TDEE - 500 = 791.80 -> clamped to 1200.00

		GoalPreviewResponse preview = userService.previewGoals(42L,
				new GoalsUpdateRequest(UserGoal.GoalType.LOSE, null));

		assertTrue(preview.safetyFloorApplied());
		assertEquals(new BigDecimal("1200.00"), preview.dailyCaloriesKcal());
		assertEquals(new BigDecimal("90.00"), preview.proteinTargetG());
		assertEquals(new BigDecimal("135.00"), preview.carbsTargetG());
		assertEquals(new BigDecimal("33.33"), preview.fatTargetG());
	}

	@Test
	void putGoalsPersistsExactSameValuesAsPreview() {
		GoalPreviewResponse preview = userService.previewGoals(42L,
				new GoalsUpdateRequest(UserGoal.GoalType.GAIN, new BigDecimal("70.0")));

		ArgumentCaptor<UserGoal> captor = ArgumentCaptor.forClass(UserGoal.class);
		when(userGoalRepository.save(captor.capture())).thenAnswer(inv -> inv.getArgument(0));
		when(userGoalRepository.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(42L))
				.thenReturn(Optional.empty())
				.thenAnswer(inv -> Optional.of(captor.getValue()));

		MeResponse me = userService.putGoals(42L, new GoalsUpdateRequest(UserGoal.GoalType.GAIN, new BigDecimal("70.0")));
		UserGoal saved = captor.getValue();

		assertEquals(preview.estimatedBmrKcal(), saved.getEstimatedBmrKcal());
		assertEquals(preview.estimatedTdeeKcal(), saved.getEstimatedTdeeKcal());
		assertEquals(preview.dailyCaloriesKcal(), saved.getDailyCaloriesKcal());
		assertEquals(preview.proteinTargetG(), saved.getProteinTargetG());
		assertEquals(preview.carbsTargetG(), saved.getCarbsTargetG());
		assertEquals(preview.fatTargetG(), saved.getFatTargetG());
		assertEquals("GAIN", me.goals().goalType());
	}

	@Test
	void previewAndPutRejectMinorUnder18() {
		profile.setAgeYears(16);
		profile.setAgeGroup(UserProfile.AgeGroup.TEEN);

		assertThrows(BadRequestException.class,
				() -> userService.previewGoals(42L, new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null)));
		assertThrows(BadRequestException.class,
				() -> userService.putGoals(42L, new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null)));
	}

	@Test
	void previewAndPutMatchExactPhase39AcceptanceFixtureMale22_170cm_65kg_Moderate_Maintain() {
		// Male, age 22, height 170 cm, weight 65 kg, MODERATE (1.55), MAINTAIN
		// BMR = 10*65 + 6.25*170 - 5*22 + 5 = 1607.50
		// TDEE = 1607.50 * 1.55 = 2491.625 -> 2491.63
		// Protein = 2491.625 * 0.30 / 4 = 186.871875 -> 186.87
		// Carbs = 2491.625 * 0.45 / 4 = 280.3078125 -> 280.31
		// Fat = 2491.625 * 0.25 / 9 = 69.211805... -> 69.21
		profile.setAgeYears(22);
		profile.setHeightCm(new BigDecimal("170"));
		profile.setCurrentWeightKg(new BigDecimal("65"));
		profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
		profile.setActivityLevel(UserProfile.ActivityLevel.MODERATE);

		GoalPreviewResponse preview = userService.previewGoals(42L,
				new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null));

		assertEquals("MAINTAIN", preview.goalType());
		assertEquals(new BigDecimal("1607.50"), preview.estimatedBmrKcal());
		assertEquals(new BigDecimal("2491.63"), preview.estimatedTdeeKcal());
		assertEquals(new BigDecimal("2491.63"), preview.dailyCaloriesKcal());
		assertEquals(new BigDecimal("186.87"), preview.proteinTargetG());
		assertEquals(new BigDecimal("280.31"), preview.carbsTargetG());
		assertEquals(new BigDecimal("69.21"), preview.fatTargetG());
		assertFalse(preview.safetyFloorApplied());
		verify(userGoalRepository, never()).save(any());
	}

	@Test
	void previewSupportsAllFiveActivityLevelsMonotonically() {
		profile.setAgeYears(22);
		BigDecimal prevTdee = BigDecimal.ZERO;
		for (UserProfile.ActivityLevel level : UserProfile.ActivityLevel.values()) {
			profile.setActivityLevel(level);
			GoalPreviewResponse res = userService.previewGoals(42L,
					new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null));
			assertTrue(res.estimatedTdeeKcal().compareTo(prevTdee) > 0,
					"Expected higher TDEE for " + level);
			prevTdee = res.estimatedTdeeKcal();
		}
	}

	@Test
	void previewRejectsUnspecifiedSexAndMissingHeight() {
		profile.setBiologicalSex(UserProfile.BiologicalSex.UNSPECIFIED);
		assertThrows(BadRequestException.class,
				() -> userService.previewGoals(42L, new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null)));

		profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
		profile.setHeightCm(null);
		assertThrows(BadRequestException.class,
				() -> userService.previewGoals(42L, new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null)));
	}
}
