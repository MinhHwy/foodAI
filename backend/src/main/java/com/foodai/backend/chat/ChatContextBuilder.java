package com.foodai.backend.chat;

import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.MealType;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.entity.UserSettings;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ChatContextBuilder {

    private static final int CONTEXT_DAYS = 7;
    private static final String MEAL_LABEL_VI_BREAKFAST = "Sáng";
    private static final String MEAL_LABEL_VI_LUNCH = "Trưa";
    private static final String MEAL_LABEL_VI_DINNER = "Tối";
    private static final String MEAL_LABEL_VI_SNACK = "Ăn vặt";

    private final UserSettingsRepository settingsRepo;
    private final UserProfileRepository profileRepo;
    private final UserGoalRepository goalRepo;
    private final UserAllergyRepository allergyRepo;
    private final UserDietaryPreferenceRepository dietaryPrefRepo;
    private final DiaryMealRepository mealRepo;
    private final DiaryItemRepository itemRepo;

    public ChatContextBuilder(UserSettingsRepository settingsRepo,
                              UserProfileRepository profileRepo,
                              UserGoalRepository goalRepo,
                              UserAllergyRepository allergyRepo,
                              UserDietaryPreferenceRepository dietaryPrefRepo,
                              DiaryMealRepository mealRepo,
                              DiaryItemRepository itemRepo) {
        this.settingsRepo = settingsRepo;
        this.profileRepo = profileRepo;
        this.goalRepo = goalRepo;
        this.allergyRepo = allergyRepo;
        this.dietaryPrefRepo = dietaryPrefRepo;
        this.mealRepo = mealRepo;
        this.itemRepo = itemRepo;
    }

    public boolean hasConsent(Long userId) {
        return settingsRepo.findById(userId)
                .map(s -> Boolean.TRUE.equals(s.getChatAiConsent()))
                .orElse(false);
    }

    public String build(Long userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n--- Thông tin cá nhân của người dùng ---\n");

        appendProfile(sb, userId);
        appendGoals(sb, userId);
        appendAllergies(sb, userId);
        appendDietaryPreferences(sb, userId);
        appendDiary(sb, userId);

        return sb.toString();
    }

    private void appendProfile(StringBuilder sb, Long userId) {
        Optional<UserProfile> opt = profileRepo.findById(userId);
        if (opt.isEmpty()) return;
        UserProfile p = opt.get();
        sb.append("Hồ sơ: ");
        if (p.getBiologicalSex() != null) {
            sb.append(switch (p.getBiologicalSex()) {
                case MALE -> "Nam";
                case FEMALE -> "Nữ";
                default -> "";
            });
        }
        if (p.getAgeYears() != null) sb.append(", ").append(p.getAgeYears()).append(" tuổi");
        if (p.getCurrentWeightKg() != null) sb.append(", ").append(fmt(p.getCurrentWeightKg())).append("kg");
        if (p.getHeightCm() != null) sb.append(", ").append(fmt(p.getHeightCm())).append("cm");
        if (p.getActivityLevel() != null) {
            sb.append(", hoạt động: ").append(switch (p.getActivityLevel()) {
                case SEDENTARY -> "ít vận động";
                case LIGHT -> "nhẹ";
                case MODERATE -> "trung bình";
                case ACTIVE -> "nhiều";
                case VERY_ACTIVE -> "rất nhiều";
            });
        }
        sb.append(".\n");
    }

    private void appendGoals(StringBuilder sb, Long userId) {
        Optional<UserGoal> opt = goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(userId);
        if (opt.isEmpty()) return;
        UserGoal g = opt.get();
        sb.append("Mục tiêu: ");
        sb.append(switch (g.getGoalType()) {
            case LOSE -> "Giảm cân";
            case MAINTAIN -> "Giữ cân";
            case GAIN -> "Tăng cân";
        });
        sb.append(", ").append(fmt(g.getDailyCaloriesKcal())).append(" kcal/ngày");
        sb.append(", protein ").append(fmt(g.getProteinTargetG())).append("g");
        sb.append(", carbs ").append(fmt(g.getCarbsTargetG())).append("g");
        sb.append(", fat ").append(fmt(g.getFatTargetG())).append("g");
        sb.append(".\n");
    }

    private void appendAllergies(StringBuilder sb, Long userId) {
        List<UserAllergy> allergies = allergyRepo.findByUserIdOrderByIdAsc(userId);
        if (allergies.isEmpty()) return;
        sb.append("Dị ứng: ");
        sb.append(allergies.stream().map(UserAllergy::getAllergenLabel).collect(Collectors.joining(", ")));
        sb.append(".\n");
    }

    private void appendDietaryPreferences(StringBuilder sb, Long userId) {
        List<UserDietaryPreference> prefs = dietaryPrefRepo.findByUserIdOrderByIdAsc(userId);
        if (prefs.isEmpty()) return;
        sb.append("Chế độ ăn: ");
        sb.append(prefs.stream().map(UserDietaryPreference::getPreferenceLabel).collect(Collectors.joining(", ")));
        sb.append(".\n");
    }

    private void appendDiary(StringBuilder sb, Long userId) {
        LocalDate today = resolveUserToday(userId);
        LocalDate from = today.minusDays(CONTEXT_DAYS - 1);

        List<DiaryMeal> meals = mealRepo.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(userId, from, today);
        if (meals.isEmpty()) {
            sb.append("Nhật ký 7 ngày: Chưa ghi nhật ký.\n");
            return;
        }

        List<Long> mealIds = meals.stream().map(DiaryMeal::getId).toList();
        List<DiaryItem> items = itemRepo.findByMealIdInOrderByIdAsc(mealIds);
        Map<Long, List<DiaryItem>> itemsByMeal = items.stream().collect(Collectors.groupingBy(i -> i.getMeal().getId()));

        Optional<UserGoal> goalOpt = goalRepo.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(userId);
        String dailyTarget = goalOpt.map(g -> fmt(g.getDailyCaloriesKcal())).orElse("?");

        sb.append("Nhật ký 7 ngày gần nhất:\n");

        Map<LocalDate, List<DiaryMeal>> mealsByDate = meals.stream()
                .collect(Collectors.groupingBy(DiaryMeal::getLocalMealDate));

        BigDecimal totalWeekCal = BigDecimal.ZERO;
        int daysWithData = 0;

        for (LocalDate date = from; !date.isAfter(today); date = date.plusDays(1)) {
            List<DiaryMeal> dayMeals = mealsByDate.get(date);
            if (dayMeals == null || dayMeals.isEmpty()) continue;

            daysWithData++;
            BigDecimal dayCal = BigDecimal.ZERO;
            BigDecimal dayP = BigDecimal.ZERO;
            BigDecimal dayC = BigDecimal.ZERO;
            BigDecimal dayF = BigDecimal.ZERO;

            for (DiaryMeal meal : dayMeals) {
                List<DiaryItem> mealItems = itemsByMeal.getOrDefault(meal.getId(), List.of());
                for (DiaryItem item : mealItems) {
                    dayCal = addSafe(dayCal, item.getCaloriesKcal());
                    dayP = addSafe(dayP, item.getProteinG());
                    dayC = addSafe(dayC, item.getCarbsG());
                    dayF = addSafe(dayF, item.getFatG());
                }
            }
            totalWeekCal = totalWeekCal.add(dayCal);

            boolean isToday = date.equals(today);
            String dateLabel = isToday ? date + " (hôm nay)" : date.toString();

            if (isToday) {
                sb.append("- ").append(dateLabel).append(":\n");
                for (DiaryMeal meal : dayMeals) {
                    List<DiaryItem> mealItems = itemsByMeal.getOrDefault(meal.getId(), List.of());
                    if (mealItems.isEmpty()) continue;
                    sb.append("  · ").append(mealTypeLabel(meal.getMealType())).append(": ");
                    sb.append(mealItems.stream().map(i -> {
                        String s = i.getFoodNameSnapshot();
                        if (i.getCaloriesKcal() != null) s += " (" + fmt(i.getCaloriesKcal()) + " kcal)";
                        return s;
                    }).collect(Collectors.joining(", ")));
                    sb.append("\n");
                }
                sb.append("  Tổng tạm: ").append(fmt(dayCal)).append("/").append(dailyTarget).append(" kcal");
                sb.append(", P:").append(fmt(dayP)).append("g");
                sb.append(", C:").append(fmt(dayC)).append("g");
                sb.append(", F:").append(fmt(dayF)).append("g\n");
            } else {
                sb.append("- ").append(dateLabel).append(": ")
                        .append(fmt(dayCal)).append(" kcal")
                        .append(" (P:").append(fmt(dayP)).append("g")
                        .append(" C:").append(fmt(dayC)).append("g")
                        .append(" F:").append(fmt(dayF)).append("g)\n");
            }
        }

        if (daysWithData > 1) {
            BigDecimal avg = totalWeekCal.divide(BigDecimal.valueOf(daysWithData), 0, java.math.RoundingMode.HALF_UP);
            sb.append("Trung bình ").append(daysWithData).append(" ngày: ")
                    .append(fmt(avg)).append(" kcal/ngày (mục tiêu ").append(dailyTarget).append(")\n");
        }
    }

    private LocalDate resolveUserToday(Long userId) {
        return settingsRepo.findById(userId)
                .map(s -> {
                    try {
                        return LocalDate.now(ZoneId.of(s.getTimezoneName()));
                    } catch (Exception e) {
                        return LocalDate.now();
                    }
                })
                .orElse(LocalDate.now());
    }

    private static String mealTypeLabel(MealType type) {
        return switch (type) {
            case BREAKFAST -> MEAL_LABEL_VI_BREAKFAST;
            case LUNCH -> MEAL_LABEL_VI_LUNCH;
            case DINNER -> MEAL_LABEL_VI_DINNER;
            case SNACK -> MEAL_LABEL_VI_SNACK;
        };
    }

    private static BigDecimal addSafe(BigDecimal sum, BigDecimal value) {
        return value == null ? sum : sum.add(value);
    }

    private static String fmt(BigDecimal value) {
        if (value == null) return "0";
        return value.stripTrailingZeros().toPlainString();
    }
}
