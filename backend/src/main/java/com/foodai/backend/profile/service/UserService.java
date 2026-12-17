package com.foodai.backend.profile.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import com.foodai.backend.common.error.ApiException.BadRequestException;
import com.foodai.backend.common.time.UtcTimes;
import com.foodai.backend.profile.dto.GoalPreviewResponse;
import com.foodai.backend.profile.dto.GoalsUpdateRequest;
import com.foodai.backend.profile.dto.MeResponse;
import com.foodai.backend.entity.User;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;
import com.foodai.backend.entity.WeightLog;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import com.foodai.backend.repository.WeightLogRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * User profile service. All write paths derive the user id from the
 * authenticated SecurityContext (passed through by the controller), never from
 * the request body, so a user can only ever read/modify their own data.
 */
@Service
public class UserService {

	// Boundaries mirror the database CHECK constraints.
	public static final int MIN_AGE = 1;
	public static final int MAX_AGE = 120;
	public static final BigDecimal MIN_HEIGHT = new BigDecimal("30");
	public static final BigDecimal MAX_HEIGHT = new BigDecimal("300");
	public static final BigDecimal MIN_WEIGHT = new BigDecimal("1");
	public static final BigDecimal MAX_WEIGHT = new BigDecimal("600");
	public static final int MAX_DIETARY_NOTES = 1000;
	public static final int MAX_TAG_ITEMS = 30;
	private static final Pattern TAG_KEY_PATTERN = Pattern.compile("^[a-z0-9_:-]{1,64}$");

	// Documented, configurable goal policy: Mifflin-St Jeor BMR, standard activity
	// multipliers, fixed daily adjustment per goal type with a safe floor for
	// losing weight, and a 30/45/25 protein/carbs/fat split (matches the frontend
	// sample where 2,000 kcal -> 150g / 225g / 55g).
	public static final BigDecimal CALORIE_DEFICIT_PER_DAY = new BigDecimal("500");
	public static final BigDecimal CALORIE_SURPLUS_PER_DAY = new BigDecimal("300");
	public static final BigDecimal MIN_LOSE_DAILY_CALORIES = new BigDecimal("1200");
	public static final BigDecimal PROTEIN_SHARE = new BigDecimal("0.30");
	public static final BigDecimal CARBS_SHARE = new BigDecimal("0.45");
	public static final BigDecimal FAT_SHARE = new BigDecimal("0.25");
	public static final String CALCULATION_METHOD = "mifflin-st-jeor (P30/C45/F25)";

	private static final BigDecimal ACTIVITY_MULTIPLIER_SEDENTARY = new BigDecimal("1.2");
	private static final BigDecimal ACTIVITY_MULTIPLIER_LIGHT = new BigDecimal("1.375");
	private static final BigDecimal ACTIVITY_MULTIPLIER_MODERATE = new BigDecimal("1.55");
	private static final BigDecimal ACTIVITY_MULTIPLIER_ACTIVE = new BigDecimal("1.725");
	private static final BigDecimal ACTIVITY_MULTIPLIER_VERY_ACTIVE = new BigDecimal("1.9");

	private final UserRepository userRepository;
	private final UserProfileRepository userProfileRepository;
	private final UserSettingsRepository userSettingsRepository;
	private final UserGoalRepository userGoalRepository;
	private final WeightLogRepository weightLogRepository;
	private final UserAllergyRepository userAllergyRepository;
	private final UserDietaryPreferenceRepository userDietaryPreferenceRepository;

	public UserService(UserRepository userRepository, UserProfileRepository userProfileRepository,
			UserSettingsRepository userSettingsRepository, UserGoalRepository userGoalRepository,
			WeightLogRepository weightLogRepository) {
		this(userRepository, userProfileRepository, userSettingsRepository, userGoalRepository, weightLogRepository,
				null, null);
	}

	@Autowired
	public UserService(UserRepository userRepository, UserProfileRepository userProfileRepository,
			UserSettingsRepository userSettingsRepository, UserGoalRepository userGoalRepository,
			WeightLogRepository weightLogRepository, UserAllergyRepository userAllergyRepository,
			UserDietaryPreferenceRepository userDietaryPreferenceRepository) {
		this.userRepository = userRepository;
		this.userProfileRepository = userProfileRepository;
		this.userSettingsRepository = userSettingsRepository;
		this.userGoalRepository = userGoalRepository;
		this.weightLogRepository = weightLogRepository;
		this.userAllergyRepository = userAllergyRepository;
		this.userDietaryPreferenceRepository = userDietaryPreferenceRepository;
	}

	@Transactional
	public MeResponse getMe(Long userId) {
		User user = requireUser(userId);
		return buildMeResponse(user);
	}

	@Transactional
	public MeResponse patchProfile(Long userId, JsonNode body) {
		requireObjectBody(body, "PATCH /profile");
		User user = requireUser(userId);
		UserProfile profile = ensureProfile(user);
		UserSettings settings = ensureSettings(user);

		if (body.has("fullName")) {
			String fullName = collectText(body, "fullName", 150);
			if (fullName == null || fullName.isBlank()) {
				throw new BadRequestException("fullName không được để trống.");
			}
			user.setFullName(fullName);
		}

		if (body.has("heightCm")) {
			BigDecimal height = collectDecimal(body, "heightCm");
			if (height != null && (height.compareTo(MIN_HEIGHT) < 0 || height.compareTo(MAX_HEIGHT) > 0)) {
				throw new BadRequestException("heightCm phải trong khoảng 30 ÷ 300 cm.");
			}
			profile.setHeightCm(height);
		}

		if (body.has("weightKg")) {
			applyWeightChange(profile, user, body);
		}

		if (body.has("ageYears")) {
			Integer age = collectInteger(body, "ageYears");
			if (age != null && (age < MIN_AGE || age > MAX_AGE)) {
				throw new BadRequestException("ageYears phải trong khoảng 1 ÷ 120.");
			}
			profile.setAgeYears(age);
		}

		if (body.has("biologicalSex")) {
			UserProfile.BiologicalSex sex = parseEnum(collectText(body, "biologicalSex", 20),
					"biologicalSex", UserProfile.BiologicalSex.values());
			// The column is NOT NULL, so an explicit null cannot clear it.
			if (sex == null) {
				throw new BadRequestException(
						"biologicalSex nếu gửi thì phải là một trong: MALE, FEMALE, UNSPECIFIED.");
			}
			profile.setBiologicalSex(sex);
		}

		if (body.has("activityLevel")) {
			UserProfile.ActivityLevel level = parseEnum(collectText(body, "activityLevel", 20),
					"activityLevel", UserProfile.ActivityLevel.values());
			// Nullable column: explicit null clears the current activity level.
			profile.setActivityLevel(level);
		}

		if (body.has("dietaryNotes")) {
			applyDietaryNotes(settings, body);
		}

		applyOnboardingAndTags(user, profile, body);

		return buildMeResponse(user);
	}

	@Transactional
	public MeResponse patchSettings(Long userId, JsonNode body) {
		requireObjectBody(body, "PATCH /settings");
		User user = requireUser(userId);
		UserSettings settings = ensureSettings(user);

		if (body.has("energyUnit")) {
			UserSettings.EnergyUnit unit = parseEnum(collectText(body, "energyUnit", 20),
					"energyUnit", UserSettings.EnergyUnit.values());
			if (unit == null) {
				throw new BadRequestException("energyUnit phải là một trong: KCAL, KJ.");
			}
			settings.setEnergyUnit(unit);
		}
		if (body.has("weightUnit")) {
			UserSettings.WeightUnit unit = parseEnum(collectText(body, "weightUnit", 20),
					"weightUnit", UserSettings.WeightUnit.values());
			if (unit == null) {
				throw new BadRequestException("weightUnit phải là một trong: KG, LB.");
			}
			settings.setWeightUnit(unit);
		}
		if (body.has("dailyRemindersEnabled")) {
			JsonNode value = body.get("dailyRemindersEnabled");
			if (!value.isBoolean()) {
				throw new BadRequestException("dailyRemindersEnabled phải là true hoặc false.");
			}
			settings.setDailyRemindersEnabled(value.asBoolean());
		}
		if (body.has("timezoneName")) {
			String zone = collectText(body, "timezoneName", 64);
			if (zone == null) {
				throw new BadRequestException("timezoneName không được để trống.");
			}
			try {
				java.time.ZoneId.of(zone);
			}
			catch (RuntimeException ex) {
				throw new BadRequestException("timezoneName phải là tên múi giờ hợp lệ, ví dụ Asia/Ho_Chi_Minh.");
			}
			settings.setTimezoneName(zone);
		}
		if (body.has("dietaryNotes")) {
			applyDietaryNotes(settings, body);
		}

		return buildMeResponse(user);
	}

	private record ComputedGoalTargets(
			BigDecimal bmr,
			BigDecimal tdee,
			BigDecimal dailyCalories,
			BigDecimal protein,
			BigDecimal carbs,
			BigDecimal fat,
			int calorieAdjustmentKcal,
			boolean safetyFloorApplied
	) {}

	private ComputedGoalTargets computeGoalTargets(UserProfile profile, UserGoal.GoalType goalType) {
		if (goalType == null) {
			throw new BadRequestException("Vui lòng chọn mục tiêu cân nặng (LOSE, MAINTAIN hoặc GAIN).");
		}
		if (profile.getHeightCm() == null || profile.getCurrentWeightKg() == null
				|| profile.getAgeYears() == null) {
			throw new BadRequestException(
					"Hồ sơ sức khỏe chưa đủ dữ liệu (chiều cao, cân nặng, độ tuổi). Hãy cập nhật hồ sơ sức khỏe trước.");
		}
		if (profile.getBiologicalSex() == null
				|| profile.getBiologicalSex() == UserProfile.BiologicalSex.UNSPECIFIED) {
			throw new BadRequestException(
					"Cần giới tính sinh học (Nam/Nữ) để tính BMR theo công thức Mifflin-St Jeor.");
		}
		if (isMinor(profile) || isAgeUnspecified(profile)) {
			throw new BadRequestException(
					"Không sử dụng công thức người trưởng thành (Mifflin-St Jeor) để tạo mục tiêu calo/macro cho người dưới 18 tuổi hoặc chưa xác định độ tuổi.");
		}

		BigDecimal bmr = calculateBmr(profile);
		BigDecimal tdee = calculateTdee(bmr, profile.getActivityLevel());
		BigDecimal rawTarget = targetCalories(tdee, goalType);
		boolean floorApplied = false;
		BigDecimal dailyCalories = rawTarget;
		if (goalType == UserGoal.GoalType.LOSE && dailyCalories.compareTo(MIN_LOSE_DAILY_CALORIES) < 0) {
			dailyCalories = MIN_LOSE_DAILY_CALORIES;
			floorApplied = true;
		}
		BigDecimal protein = dailyCalories.multiply(PROTEIN_SHARE).divide(BigDecimal.valueOf(4), 2, RoundingMode.HALF_UP);
		BigDecimal carbs = dailyCalories.multiply(CARBS_SHARE).divide(BigDecimal.valueOf(4), 2, RoundingMode.HALF_UP);
		BigDecimal fat = dailyCalories.multiply(FAT_SHARE).divide(BigDecimal.valueOf(9), 2, RoundingMode.HALF_UP);
		int adjustment = switch (goalType) {
			case LOSE -> -CALORIE_DEFICIT_PER_DAY.intValue();
			case MAINTAIN -> 0;
			case GAIN -> CALORIE_SURPLUS_PER_DAY.intValue();
		};
		return new ComputedGoalTargets(
				bmr.setScale(2, RoundingMode.HALF_UP),
				tdee.setScale(2, RoundingMode.HALF_UP),
				dailyCalories.setScale(2, RoundingMode.HALF_UP),
				protein,
				carbs,
				fat,
				adjustment,
				floorApplied);
	}

	@Transactional(readOnly = true)
	public GoalPreviewResponse previewGoals(Long userId, GoalsUpdateRequest request) {
		User user = requireUser(userId);
		UserProfile profile = userProfileRepository.findById(user.getId()).orElse(null);
		if (profile == null) {
			throw new BadRequestException(
					"Hồ sơ sức khỏe chưa đủ dữ liệu (chiều cao, cân nặng, độ tuổi). Hãy cập nhật hồ sơ sức khỏe trước.");
		}
		ComputedGoalTargets targets = computeGoalTargets(profile, request.goalType());
		String explanation = switch (request.goalType()) {
			case LOSE -> targets.safetyFloorApplied()
					? "Tính theo Mifflin-St Jeor, áp dụng ngưỡng an toàn tối thiểu 1.200 kcal/ngày (không thâm hụt quá mức). Tỷ lệ macro tham khảo: 30% Đạm (4 kcal/g), 45% Tinh bột (4 kcal/g), 25% Chất béo (9 kcal/g)."
					: "Tính theo Mifflin-St Jeor, thâm hụt nhẹ 500 kcal/ngày so với TDEE. Tỷ lệ macro tham khảo: 30% Đạm (4 kcal/g), 45% Tinh bột (4 kcal/g), 25% Chất béo (9 kcal/g).";
			case MAINTAIN -> "Tính theo Mifflin-St Jeor, duy trì năng lượng cân bằng bằng TDEE. Tỷ lệ macro tham khảo: 30% Đạm (4 kcal/g), 45% Tinh bột (4 kcal/g), 25% Chất béo (9 kcal/g).";
			case GAIN -> "Tính theo Mifflin-St Jeor, thặng dư nhẹ +300 kcal/ngày so với TDEE. Tỷ lệ macro tham khảo: 30% Đạm (4 kcal/g), 45% Tinh bột (4 kcal/g), 25% Chất béo (9 kcal/g).";
		};
		return new GoalPreviewResponse(
				request.goalType().name(),
				request.targetWeightKg(),
				targets.dailyCalories(),
				targets.protein(),
				targets.carbs(),
				targets.fat(),
				targets.bmr(),
				targets.tdee(),
				CALCULATION_METHOD,
				30,
				45,
				25,
				targets.calorieAdjustmentKcal(),
				targets.safetyFloorApplied(),
				explanation);
	}

	@Transactional
	public MeResponse putGoals(Long userId, GoalsUpdateRequest request) {
		User user = requireUser(userId);
		UserProfile profile = ensureProfile(user);
		ComputedGoalTargets targets = computeGoalTargets(profile, request.goalType());

		LocalDate today = UtcTimes.today(UtcTimes.safeZone(currentSettingsZone(user.getId())));
		Optional<UserGoal> openGoal = userGoalRepository
				.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(user.getId());
		UserGoal goal;
		if (openGoal.isPresent() && today.equals(openGoal.get().getEffectiveFrom())) {
			// Replacing a goal created earlier today updates the same row in place.
			goal = openGoal.get();
		}
		else {
			if (openGoal.isPresent()) {
				UserGoal previous = openGoal.get();
				previous.setEffectiveTo(today);
				userGoalRepository.save(previous);
			}
			goal = new UserGoal();
		}
		applyGoalValues(goal, user, request, targets.dailyCalories(), targets.bmr(), targets.tdee(),
				targets.protein(), targets.carbs(), targets.fat(), today);
		userGoalRepository.save(goal);

		return buildMeResponse(user);
	}

	// ---------------------------------------------------------------- helpers

	private static void applyGoalValues(UserGoal goal, User user, GoalsUpdateRequest request,
			BigDecimal dailyCalories, BigDecimal bmr, BigDecimal tdee, BigDecimal protein, BigDecimal carbs,
			BigDecimal fat, LocalDate today) {
		goal.setUser(user);
		goal.setGoalType(request.goalType());
		goal.setTargetWeightKg(request.targetWeightKg());
		goal.setDailyCaloriesKcal(dailyCalories.setScale(2, RoundingMode.HALF_UP));
		goal.setProteinTargetG(protein);
		goal.setCarbsTargetG(carbs);
		goal.setFatTargetG(fat);
		goal.setEstimatedBmrKcal(bmr.setScale(2, RoundingMode.HALF_UP));
		goal.setEstimatedTdeeKcal(tdee.setScale(2, RoundingMode.HALF_UP));
		goal.setCalculationMethod(CALCULATION_METHOD);
		goal.setEffectiveFrom(today);
		goal.setEffectiveTo(null); // open-ended until a future goal replaces it
	}

	private BigDecimal applyWeightChange(UserProfile profile, User user, JsonNode body) {
		BigDecimal weight = collectDecimal(body, "weightKg");
		if (weight != null && (weight.compareTo(MIN_WEIGHT) < 0 || weight.compareTo(MAX_WEIGHT) > 0)) {
			throw new BadRequestException("weightKg phải trong khoảng 1 ÷ 600 kg.");
		}
		BigDecimal previous = profile.getCurrentWeightKg();
		boolean changed = weight == null ? previous != null
				: (previous == null || previous.compareTo(weight) != 0);
		if (!changed) {
			return null; // unchanged -> no weight log per contract
		}
		profile.setCurrentWeightKg(weight);
		if (weight == null) {
			return null; // clearing the weight is not a measurement
		}
		WeightLog weightLog = new WeightLog();
		weightLog.setUser(user);
		weightLog.setWeightKg(weight);
		weightLog.setMeasuredAtUtc(UtcTimes.nowUtc());
		weightLogRepository.save(weightLog);
		return weight;
	}

	private static void applyDietaryNotes(UserSettings settings, JsonNode body) {
		String notes = collectText(body, "dietaryNotes", MAX_DIETARY_NOTES);
		settings.setDietaryNotes(notes); // explicit null clears the notes
	}

	private User requireUser(Long userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new BadRequestException("Người dùng không tồn tại."));
	}

	private UserProfile ensureProfile(User user) {
		Optional<UserProfile> existing = userProfileRepository.findById(user.getId());
		return existing.orElseGet(() -> {
			UserProfile profile = new UserProfile();
			profile.setUser(user);
			profile.setBiologicalSex(UserProfile.BiologicalSex.UNSPECIFIED);
			return userProfileRepository.save(profile);
		});
	}

	private UserSettings ensureSettings(User user) {
		return userSettingsRepository.findById(user.getId()).orElseGet(() -> {
			UserSettings settings = new UserSettings();
			settings.setUser(user);
			settings.setTimezoneName(UtcTimes.DEFAULT_ZONE.getId());
			settings.setEnergyUnit(UserSettings.EnergyUnit.KCAL);
			settings.setWeightUnit(UserSettings.WeightUnit.KG);
			settings.setDailyRemindersEnabled(Boolean.TRUE);
			return userSettingsRepository.save(settings);
		});
	}

	private String currentSettingsZone(Long userId) {
		return userSettingsRepository.findById(userId)
				.map(UserSettings::getTimezoneName)
				.orElse(UtcTimes.DEFAULT_ZONE.getId());
	}

	private static void requireObjectBody(JsonNode body, String endpoint) {
		if (body == null || !body.isObject()) {
			throw new BadRequestException("Body của " + endpoint + " phải là một JSON object.");
		}
	}

	private MeResponse buildMeResponse(User user) {
		Optional<UserGoal> goal = userGoalRepository
				.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(user.getId());
		UserProfile profile = ensureProfile(user);
		List<UserAllergy> allergies = userAllergyRepository == null ? List.of()
				: userAllergyRepository.findByUserIdOrderByIdAsc(user.getId());
		List<UserDietaryPreference> preferences = userDietaryPreferenceRepository == null ? List.of()
				: userDietaryPreferenceRepository.findByUserIdOrderByIdAsc(user.getId());
		return new MeResponse(MeResponse.UserDto.from(user),
				MeResponse.ProfileDto.from(profile, allergies, preferences),
				MeResponse.SettingsDto.from(ensureSettings(user)), goal.map(MeResponse.GoalDto::from).orElse(null));
	}

	private void applyOnboardingAndTags(User user, UserProfile profile, JsonNode body) {
		if (body.has("onboardingStatus")) {
			UserProfile.OnboardingStatus nextStatus = parseEnum(collectText(body, "onboardingStatus", 20),
					"onboardingStatus", UserProfile.OnboardingStatus.values());
			if (nextStatus == null) {
				throw new BadRequestException("onboardingStatus phải là NOT_STARTED, SKIPPED hoặc COMPLETED.");
			}
			if (nextStatus == UserProfile.OnboardingStatus.COMPLETED) {
				profile.setOnboardingStatus(UserProfile.OnboardingStatus.COMPLETED);
				if (profile.getOnboardingCompletedAt() == null) {
					profile.setOnboardingCompletedAt(UtcTimes.nowUtc());
				}
			} else if (nextStatus == UserProfile.OnboardingStatus.SKIPPED
					&& profile.getOnboardingStatus() != UserProfile.OnboardingStatus.COMPLETED) {
				profile.setOnboardingStatus(UserProfile.OnboardingStatus.SKIPPED);
			} else if (nextStatus == UserProfile.OnboardingStatus.NOT_STARTED) {
				profile.setOnboardingStatus(UserProfile.OnboardingStatus.NOT_STARTED);
				profile.setOnboardingCompletedAt(null);
			}
		}

		UserProfile.AgeGroup explicitAgeGroup = null;
		if (body.has("ageGroup")) {
			explicitAgeGroup = parseEnum(collectText(body, "ageGroup", 20), "ageGroup",
					UserProfile.AgeGroup.values());
			if (explicitAgeGroup == null) {
				throw new BadRequestException("ageGroup phải là UNSPECIFIED, CHILD, TEEN, ADULT hoặc SENIOR.");
			}
			profile.setAgeGroup(explicitAgeGroup);
		}
		if (profile.getAgeYears() != null) {
			UserProfile.AgeGroup derived = ageGroupForYears(profile.getAgeYears());
			if (explicitAgeGroup != null && explicitAgeGroup != UserProfile.AgeGroup.UNSPECIFIED
					&& explicitAgeGroup != derived) {
				throw new BadRequestException("ageGroup không khớp với ageYears đã khai báo.");
			}
			if (!body.has("ageGroup") || explicitAgeGroup == UserProfile.AgeGroup.UNSPECIFIED) {
				profile.setAgeGroup(derived);
			}
		}

		boolean hasAllergiesField = body.has("allergies");
		List<TagPair> parsedAllergies = hasAllergiesField ? collectTagPairs(body.get("allergies"), "allergies") : null;
		UserProfile.AllergyDeclarationStatus explicitAllergyStatus = null;
		if (body.has("allergyDeclarationStatus")) {
			explicitAllergyStatus = parseEnum(collectText(body, "allergyDeclarationStatus", 24),
					"allergyDeclarationStatus", UserProfile.AllergyDeclarationStatus.values());
			if (explicitAllergyStatus == null) {
				throw new BadRequestException(
						"allergyDeclarationStatus phải là UNDECLARED, NONE_DECLARED hoặc HAS_ALLERGIES.");
			}
		}

		if (explicitAllergyStatus == UserProfile.AllergyDeclarationStatus.NONE_DECLARED
				|| explicitAllergyStatus == UserProfile.AllergyDeclarationStatus.UNDECLARED) {
			if (parsedAllergies != null && !parsedAllergies.isEmpty()) {
				throw new BadRequestException(
						"Không thể gửi danh sách dị ứng khi trạng thái là " + explicitAllergyStatus.name() + ".");
			}
			profile.setAllergyDeclarationStatus(explicitAllergyStatus);
			if (userAllergyRepository != null) {
				userAllergyRepository.deleteByUserId(user.getId());
			}
		} else if (hasAllergiesField) {
			if (parsedAllergies.isEmpty()) {
				profile.setAllergyDeclarationStatus(explicitAllergyStatus != null
						? explicitAllergyStatus
						: UserProfile.AllergyDeclarationStatus.UNDECLARED);
				if (userAllergyRepository != null) {
					userAllergyRepository.deleteByUserId(user.getId());
				}
			} else {
				profile.setAllergyDeclarationStatus(UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES);
				if (userAllergyRepository != null) {
					userAllergyRepository.deleteByUserId(user.getId());
					userAllergyRepository.flush();
					List<UserAllergy> rows = new ArrayList<>();
					for (TagPair pair : parsedAllergies) {
						rows.add(new UserAllergy(user, pair.key(), pair.label()));
					}
					userAllergyRepository.saveAll(rows);
				}
			}
		} else if (explicitAllergyStatus != null) {
			profile.setAllergyDeclarationStatus(explicitAllergyStatus);
		}

		if (body.has("preferences")) {
			List<TagPair> parsedPrefs = collectTagPairs(body.get("preferences"), "preferences");
			if (userDietaryPreferenceRepository != null) {
				userDietaryPreferenceRepository.deleteByUserId(user.getId());
				userDietaryPreferenceRepository.flush();
				if (!parsedPrefs.isEmpty()) {
					List<UserDietaryPreference> rows = new ArrayList<>();
					for (TagPair pair : parsedPrefs) {
						rows.add(new UserDietaryPreference(user, pair.key(), pair.label()));
					}
					userDietaryPreferenceRepository.saveAll(rows);
				}
			}
		}
	}

	private static boolean isMinor(UserProfile profile) {
		if (profile.getAgeYears() != null && profile.getAgeYears() < 18) {
			return true;
		}
		return profile.getAgeGroup() == UserProfile.AgeGroup.CHILD
				|| profile.getAgeGroup() == UserProfile.AgeGroup.TEEN;
	}

	private static boolean isAgeUnspecified(UserProfile profile) {
		return profile.getAgeYears() == null
				&& (profile.getAgeGroup() == null || profile.getAgeGroup() == UserProfile.AgeGroup.UNSPECIFIED);
	}

	private static UserProfile.AgeGroup ageGroupForYears(int ageYears) {
		if (ageYears < 13) return UserProfile.AgeGroup.CHILD;
		if (ageYears < 18) return UserProfile.AgeGroup.TEEN;
		if (ageYears < 60) return UserProfile.AgeGroup.ADULT;
		return UserProfile.AgeGroup.SENIOR;
	}

	private record TagPair(String key, String label) {}

	private static List<TagPair> collectTagPairs(JsonNode node, String field) {
		if (node == null || node.isNull()) {
			return List.of();
		}
		if (!node.isArray()) {
			throw new BadRequestException("Trường '" + field + "' phải là một mảng.");
		}
		if (node.size() > MAX_TAG_ITEMS) {
			throw new BadRequestException("Trường '" + field + "' tối đa " + MAX_TAG_ITEMS + " phần tử.");
		}
		Map<String, TagPair> dedup = new LinkedHashMap<>();
		for (JsonNode item : node) {
			if (!item.isObject()) {
				throw new BadRequestException("Mỗi phần tử trong '" + field + "' phải là object { key, label }.");
			}
			String rawKey = collectText(item, "key", 64);
			String rawLabel = collectText(item, "label", 120);
			if (rawKey == null || rawKey.isBlank() || !TAG_KEY_PATTERN.matcher(rawKey.trim()).matches()) {
				throw new BadRequestException("Mã key trong '" + field + "' không hợp lệ.");
			}
			if (rawLabel == null || rawLabel.isBlank()) {
				throw new BadRequestException("Nhãn label trong '" + field + "' không được để trống.");
			}
			String key = rawKey.trim();
			dedup.putIfAbsent(key, new TagPair(key, rawLabel.trim()));
		}
		return List.copyOf(dedup.values());
	}

	private BigDecimal calculateBmr(UserProfile profile) {
		// Mifflin-St Jeor: 10*weight(kg) + 6.25*height(cm) - 5*age + (male ? +5 : -161)
		BigDecimal base = BigDecimal.TEN.multiply(profile.getCurrentWeightKg())
				.add(new BigDecimal("6.25").multiply(profile.getHeightCm()))
				.subtract(BigDecimal.valueOf(5).multiply(BigDecimal.valueOf(profile.getAgeYears())));
		return profile.getBiologicalSex() == UserProfile.BiologicalSex.MALE
				? base.add(BigDecimal.valueOf(5))
				: base.subtract(BigDecimal.valueOf(161));
	}

	private BigDecimal calculateTdee(BigDecimal bmr, UserProfile.ActivityLevel activity) {
		BigDecimal multiplier = switch (activity == null ? UserProfile.ActivityLevel.SEDENTARY : activity) {
			case SEDENTARY -> ACTIVITY_MULTIPLIER_SEDENTARY;
			case LIGHT -> ACTIVITY_MULTIPLIER_LIGHT;
			case MODERATE -> ACTIVITY_MULTIPLIER_MODERATE;
			case ACTIVE -> ACTIVITY_MULTIPLIER_ACTIVE;
			case VERY_ACTIVE -> ACTIVITY_MULTIPLIER_VERY_ACTIVE;
		};
		return bmr.multiply(multiplier);
	}

	private BigDecimal targetCalories(BigDecimal tdee, UserGoal.GoalType goalType) {
		return switch (goalType) {
			case LOSE -> tdee.subtract(CALORIE_DEFICIT_PER_DAY);
			case MAINTAIN -> tdee;
			case GAIN -> tdee.add(CALORIE_SURPLUS_PER_DAY);
		};
	}

	private static String collectText(JsonNode body, String field, int maxLength) {
		JsonNode value = body.get(field);
		if (value == null || value.isNull()) {
			return null; // explicit null clears / not applicable
		}
		if (!value.isTextual()) {
			throw new BadRequestException("Trường '" + field + "' phải là chuỗi ký tự.");
		}
		String text = value.asText();
		if (text.length() > maxLength) {
			throw new BadRequestException("Trường '" + field + "' tối đa " + maxLength + " ký tự.");
		}
		return text;
	}

	private static BigDecimal collectDecimal(JsonNode body, String field) {
		JsonNode value = body.get(field);
		if (value == null || value.isNull()) {
			return null;
		}
		if (!value.isNumber()) {
			throw new BadRequestException("Trường '" + field + "' phải là số.");
		}
		return value.decimalValue();
	}

	private static Integer collectInteger(JsonNode body, String field) {
		JsonNode value = body.get(field);
		if (value == null || value.isNull()) {
			return null;
		}
		if (!value.isIntegralNumber()) {
			throw new BadRequestException("Trường '" + field + "' phải là số nguyên.");
		}
		return value.intValue();
	}

	private static <E extends Enum<E>> E parseEnum(String raw, String field, E[] allowed) {
		if (raw == null) {
			return null;
		}
		return Arrays.stream(allowed)
				.filter(constant -> constant.name().equalsIgnoreCase(raw))
				.findFirst()
				.orElseThrow(() -> new BadRequestException("Trường '" + field + "' phải thuộc một trong các giá trị: "
						+ String.join(", ", Arrays.stream(allowed).map(Enum::name).toList()) + "."));
	}
}
