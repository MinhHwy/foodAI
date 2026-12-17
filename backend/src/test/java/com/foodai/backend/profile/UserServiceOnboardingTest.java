package com.foodai.backend.profile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodai.backend.common.error.ApiException.BadRequestException;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;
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
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class UserServiceOnboardingTest {

	private final ObjectMapper mapper = new ObjectMapper();
	private UserRepository userRepo;
	private UserProfileRepository profileRepo;
	private UserSettingsRepository settingsRepo;
	private UserGoalRepository goalRepo;
	private WeightLogRepository weightRepo;
	private UserAllergyRepository allergyRepo;
	private UserDietaryPreferenceRepository prefRepo;
	private UserService service;
	private User user;
	private UserProfile profile;
	private UserSettings settings;

	@BeforeEach
	void setUp() {
		userRepo = mock(UserRepository.class);
		profileRepo = mock(UserProfileRepository.class);
		settingsRepo = mock(UserSettingsRepository.class);
		goalRepo = mock(UserGoalRepository.class);
		weightRepo = mock(WeightLogRepository.class);
		allergyRepo = mock(UserAllergyRepository.class);
		prefRepo = mock(UserDietaryPreferenceRepository.class);
		service = new UserService(userRepo, profileRepo, settingsRepo, goalRepo, weightRepo, allergyRepo, prefRepo);

		user = new User();
		user.setFullName("Test User");
		user.setEmail("test@foodai.local");
		user.setRole(User.Role.USER);

		profile = new UserProfile();
		profile.setUser(user);
		profile.setBiologicalSex(UserProfile.BiologicalSex.FEMALE);

		settings = new UserSettings();
		settings.setUser(user);
		settings.setTimezoneName("Asia/Ho_Chi_Minh");
		settings.setEnergyUnit(UserSettings.EnergyUnit.KCAL);
		settings.setWeightUnit(UserSettings.WeightUnit.KG);
		settings.setDailyRemindersEnabled(Boolean.TRUE);

		when(userRepo.findById(any())).thenReturn(Optional.of(user));
		when(profileRepo.findById(any())).thenReturn(Optional.of(profile));
		when(settingsRepo.findById(any())).thenReturn(Optional.of(settings));
		when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(any())).thenReturn(Optional.empty());
		when(allergyRepo.findByUserIdOrderByIdAsc(any())).thenReturn(List.of());
		when(prefRepo.findByUserIdOrderByIdAsc(any())).thenReturn(List.of());
	}

	@Test
	void completeOnboardingSavesAllergiesPreferencesAndCompletedStatus() throws Exception {
		var body = mapper.readTree("""
			{
				"fullName": "Minh Anh",
				"ageYears": 24,
				"onboardingStatus": "COMPLETED",
				"allergies": [{ "key": "seafood", "label": "Hải sản" }],
				"preferences": [{ "key": "vietnamese_home", "label": "Cơm nhà Việt" }],
				"dietaryNotes": "Ít cay"
			}
			""");
		when(allergyRepo.findByUserIdOrderByIdAsc(any()))
				.thenReturn(List.of(new UserAllergy(user, "seafood", "Hải sản")));
		when(prefRepo.findByUserIdOrderByIdAsc(any()))
				.thenReturn(List.of(new UserDietaryPreference(user, "vietnamese_home", "Cơm nhà Việt")));

		MeResponse res = service.patchProfile(1L, body);
		assertEquals("COMPLETED", res.profile().onboardingStatus());
		assertNotNull(res.profile().onboardingCompletedAt());
		assertEquals("ADULT", res.profile().ageGroup());
		assertEquals("HAS_ALLERGIES", res.profile().allergyDeclarationStatus());
		assertEquals(1, res.profile().allergies().size());
		assertEquals(1, res.profile().preferences().size());
		assertEquals("Ít cay", res.settings().dietaryNotes());
	}

	@Test
	void noneDeclaredAllergiesWithNonEmptyListThrows400() throws Exception {
		var body = mapper.readTree("""
			{
				"allergyDeclarationStatus": "NONE_DECLARED",
				"allergies": [{ "key": "peanut", "label": "Đậu phộng" }]
			}
			""");
		assertThrows(BadRequestException.class, () -> service.patchProfile(1L, body));
	}

	@Test
	void skippedOnboardingDoesNotDowngradeCompleted() throws Exception {
		profile.setOnboardingStatus(UserProfile.OnboardingStatus.COMPLETED);
		var body = mapper.readTree("""
			{ "onboardingStatus": "SKIPPED" }
			""");
		MeResponse res = service.patchProfile(1L, body);
		assertEquals("COMPLETED", res.profile().onboardingStatus());
	}

	@Test
	void minorCannotSetLoseGoal() {
		profile.setAgeYears(15);
		profile.setAgeGroup(UserProfile.AgeGroup.TEEN);
		profile.setHeightCm(new BigDecimal("160"));
		profile.setCurrentWeightKg(new BigDecimal("52"));
		var req = new GoalsUpdateRequest(UserGoal.GoalType.LOSE, new BigDecimal("48"));
		assertThrows(BadRequestException.class, () -> service.putGoals(1L, req));
	}

	@Test
	void minorCannotSetMaintainGoal() {
		profile.setAgeYears(15);
		profile.setAgeGroup(UserProfile.AgeGroup.TEEN);
		profile.setHeightCm(new BigDecimal("160"));
		profile.setCurrentWeightKg(new BigDecimal("52"));
		var req = new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null);
		BadRequestException ex = assertThrows(BadRequestException.class, () -> service.putGoals(1L, req));
		assertTrue(ex.getMessage().contains("độ tuổi") || ex.getMessage().contains("Mifflin-St Jeor"));
		verify(goalRepo, never()).save(any());
	}

	@Test
	void unspecifiedAgeCannotSetGainGoal() {
		profile.setAgeYears(null);
		profile.setAgeGroup(UserProfile.AgeGroup.UNSPECIFIED);
		profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
		profile.setHeightCm(new BigDecimal("168"));
		profile.setCurrentWeightKg(new BigDecimal("60"));
		var req = new GoalsUpdateRequest(UserGoal.GoalType.GAIN, new BigDecimal("65"));
		BadRequestException ex = assertThrows(BadRequestException.class, () -> service.putGoals(1L, req));
		assertTrue(ex.getMessage().contains("độ tuổi") || ex.getMessage().contains("Mifflin-St Jeor"));
		verify(goalRepo, never()).save(any());
	}

	@Test
	void adultWithoutActivitySetsActivityAssumed() {
		profile.setAgeYears(28);
		profile.setAgeGroup(UserProfile.AgeGroup.ADULT);
		profile.setBiologicalSex(UserProfile.BiologicalSex.MALE);
		profile.setHeightCm(new BigDecimal("172"));
		profile.setCurrentWeightKg(new BigDecimal("68"));
		profile.setActivityLevel(null);
		when(goalRepo.save(any())).thenAnswer(inv -> {
			UserGoal saved = inv.getArgument(0);
			when(goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(any()))
					.thenReturn(Optional.of(saved));
			return saved;
		});
		MeResponse res = service.putGoals(1L, new GoalsUpdateRequest(UserGoal.GoalType.MAINTAIN, null));
		assertTrue(res.activityAssumed());
		assertEquals("MAINTAIN", res.goals().goalType());
	}
}
