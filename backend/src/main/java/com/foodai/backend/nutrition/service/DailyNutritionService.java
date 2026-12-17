package com.foodai.backend.nutrition.service;

import com.foodai.backend.common.time.UtcTimes;
import com.foodai.backend.entity.DiaryItem;
import com.foodai.backend.entity.DiaryMeal;
import com.foodai.backend.entity.UserGoal;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.repository.DiaryItemRepository;
import com.foodai.backend.repository.DiaryMealRepository;
import com.foodai.backend.repository.UserGoalRepository;
import com.foodai.backend.repository.UserProfileRepository;
import com.foodai.backend.repository.UserSettingsRepository;
import com.foodai.backend.service.DiaryNutritionSnapshot;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single authoritative daily nutrition aggregator for an authenticated user and effective local date.
 *
 * Guarantees:
 * - User timezone defaults to Asia/Ho_Chi_Minh and determines today's local date across UTC midnight boundaries.
 * - Selected non-today dates are never mislabelled as today's intake.
 * - VERIFIED and ESTIMATED items contribute exact 2-decimal numeric nutrition while preserving containsUnverifiedData.
 * - PENDING / custom / incomplete items never convert unavailable nutrients to zero; known numeric fields are summed
 *   while missing items/fields preserve PARTIAL or UNKNOWN completeness warnings.
 * - Exceeded daily calorie targets never recommend skipping meals.
 */
@Service
public class DailyNutritionService {

    public static final ZoneId DEFAULT_ZONE = UtcTimes.DEFAULT_ZONE;
    private static final BigDecimal NEAR_TARGET_THRESHOLD_KCAL = new BigDecimal("320.00");
    private static final DateTimeFormatter VI_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final UserProfileRepository profiles;
    private final UserGoalRepository goals;
    private final DiaryMealRepository diaryMeals;
    private final DiaryItemRepository diaryItems;
    private final UserSettingsRepository settings;
    private final Clock clock;

    @Autowired
    public DailyNutritionService(
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserSettingsRepository settings) {
        this(profiles, goals, diaryMeals, diaryItems, settings, Clock.systemUTC());
    }

    public DailyNutritionService(
            UserProfileRepository profiles,
            UserGoalRepository goals,
            DiaryMealRepository diaryMeals,
            DiaryItemRepository diaryItems,
            UserSettingsRepository settings,
            Clock clock) {
        this.profiles = profiles;
        this.goals = goals;
        this.diaryMeals = diaryMeals;
        this.diaryItems = diaryItems;
        this.settings = settings;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public ZoneId resolveUserZone(Long userId) {
        if (settings == null || userId == null) {
            return DEFAULT_ZONE;
        }
        return settings.findById(userId)
                .map(s -> {
                    String name = s.getTimezoneName();
                    if (name == null || name.isBlank()) return DEFAULT_ZONE;
                    try {
                        return ZoneId.of(name.trim());
                    } catch (Exception ex) {
                        return DEFAULT_ZONE;
                    }
                })
                .orElse(DEFAULT_ZONE);
    }

    public LocalDate today(Long userId) {
        ZoneId zone = resolveUserZone(userId);
        return LocalDate.now(clock.withZone(zone));
    }

    @Transactional(readOnly = true)
    public DailyNutritionDto summarize(Long userId, LocalDate requestedDate) {
        return summarize(userId, requestedDate, null);
    }

    @Transactional(readOnly = true)
    public DailyNutritionDto summarize(Long userId, LocalDate requestedDate, String mealTypeLabelVi) {
        ZoneId zone = resolveUserZone(userId);
        LocalDate todayDate = LocalDate.now(clock.withZone(zone));
        LocalDate effectiveDate = requestedDate != null ? requestedDate : todayDate;
        boolean isToday = effectiveDate.equals(todayDate);

        UserProfile profile = (profiles != null && userId != null) ? profiles.findById(userId).orElse(null) : null;
        boolean profileConfigured = profile != null
                && profile.getHeightCm() != null
                && profile.getCurrentWeightKg() != null;
        boolean isMinor = isMinor(profile);

        UserGoal activeGoal = null;
        if (!isMinor && goals != null && userId != null) {
            UserGoal candidate = goals.findFirstByUser_IdAndEffectiveToIsNullOrderByEffectiveFromDesc(userId).orElse(null);
            if (isValidGoalForDates(candidate, effectiveDate, todayDate)) {
                activeGoal = candidate;
            }
        }

        boolean goalConfigured = activeGoal != null && activeGoal.getDailyCaloriesKcal() != null;
        String goalType = goalConfigured && activeGoal.getGoalType() != null ? activeGoal.getGoalType().name() : null;

        List<DiaryMeal> mealsOnDate = (diaryMeals != null && userId != null)
                ? diaryMeals.findByUserIdAndLocalMealDateBetweenOrderByEatenAtUtcDesc(userId, effectiveDate, effectiveDate)
                : List.of();
        List<Long> mealIds = mealsOnDate.stream().map(DiaryMeal::getId).filter(Objects::nonNull).toList();
        List<DiaryItem> itemsOnDate = (!mealIds.isEmpty() && diaryItems != null)
                ? diaryItems.findByMealIdInOrderByIdAsc(mealIds)
                : List.of();

        int recordedMealCount = mealsOnDate.size();
        int recordedItemCount = itemsOnDate.size();

        BigDecimal sumKcal = BigDecimal.ZERO;
        BigDecimal sumP = BigDecimal.ZERO;
        BigDecimal sumC = BigDecimal.ZERO;
        BigDecimal sumF = BigDecimal.ZERO;
        int knownKcalCount = 0;
        int knownPCount = 0;
        int knownCCount = 0;
        int knownFCount = 0;
        int completeItemCount = 0;
        int incompleteItemCount = 0;
        boolean containsUnverifiedData = false;

        for (DiaryItem item : itemsOnDate) {
            BigDecimal kcal = item.getCaloriesKcal();
            BigDecimal p = item.getProteinG();
            BigDecimal c = item.getCarbsG();
            BigDecimal f = item.getFatG();

            if (kcal != null) {
                sumKcal = sumKcal.add(kcal);
                knownKcalCount++;
            }
            if (p != null) {
                sumP = sumP.add(p);
                knownPCount++;
            }
            if (c != null) {
                sumC = sumC.add(c);
                knownCCount++;
            }
            if (f != null) {
                sumF = sumF.add(f);
                knownFCount++;
            }

            boolean fullItem = kcal != null && p != null && c != null && f != null;
            if (fullItem) {
                completeItemCount++;
            } else {
                incompleteItemCount++;
            }
            if ((kcal != null || p != null || c != null || f != null) && safeUnverified(item)) {
                containsUnverifiedData = true;
            }
        }

        boolean anyNumericKnown = knownKcalCount > 0 || knownPCount > 0 || knownCCount > 0 || knownFCount > 0;
        String completeness;
        if (recordedItemCount == 0) {
            completeness = "EMPTY";
        } else if (!anyNumericKnown) {
            completeness = "UNKNOWN";
        } else if (incompleteItemCount == 0) {
            completeness = "COMPLETE";
        } else {
            completeness = "PARTIAL";
        }

        // Empty diary -> legitimate 0.00; recorded items with 0 known values for a nutrient -> null (NEVER 0!).
        BigDecimal consumedKcal = recordedItemCount == 0
                ? scale2(BigDecimal.ZERO)
                : (knownKcalCount > 0 ? scale2(sumKcal) : null);
        BigDecimal consumedP = recordedItemCount == 0
                ? scale2(BigDecimal.ZERO)
                : (knownPCount > 0 ? scale2(sumP) : null);
        BigDecimal consumedC = recordedItemCount == 0
                ? scale2(BigDecimal.ZERO)
                : (knownCCount > 0 ? scale2(sumC) : null);
        BigDecimal consumedF = recordedItemCount == 0
                ? scale2(BigDecimal.ZERO)
                : (knownFCount > 0 ? scale2(sumF) : null);

        DailyNutritionDto.MacroTotals consumedMacros = "UNKNOWN".equals(completeness)
                ? null
                : new DailyNutritionDto.MacroTotals(consumedP, consumedC, consumedF);

        BigDecimal targetDailyKcal = goalConfigured ? activeGoal.getDailyCaloriesKcal() : null;
        DailyNutritionDto.MacroTotals targetMacros = goalConfigured
                ? new DailyNutritionDto.MacroTotals(
                        activeGoal.getProteinTargetG(),
                        activeGoal.getCarbsTargetG(),
                        activeGoal.getFatTargetG())
                : null;

        BigDecimal remainingKcal = null;
        BigDecimal netRemainingKcal = null;
        BigDecimal exceededKcal = null;
        String budgetState;
        String daySubject = isToday ? "hôm nay" : ("ngày " + effectiveDate.format(VI_DATE_FMT));
        String dayCapSubject = isToday ? "Hôm nay" : ("Ngày " + effectiveDate.format(VI_DATE_FMT));
        String mealPhrase = (mealTypeLabelVi != null && !mealTypeLabelVi.isBlank())
                ? mealTypeLabelVi.toLowerCase(Locale.ROOT)
                : "bữa ăn tiếp theo";
        String guidanceVi;

        if (!goalConfigured) {
            budgetState = "NO_GOAL";
            guidanceVi = isMinor
                    ? "Hồ sơ dưới 18 tuổi: ưu tiên bữa ăn đa dạng, đủ dưỡng chất phát triển, không áp đặt thâm hụt calo."
                    : "Bạn chưa đặt mục tiêu calo hằng ngày. Dưới đây là gợi ý cân bằng tham khảo — hãy thiết lập mục tiêu sức khỏe để cá nhân hóa chính xác.";
        } else if (consumedKcal == null) {
            budgetState = "ON_TRACK";
            guidanceVi = "Các món đã lưu " + daySubject + " chưa có dữ liệu năng lượng xác minh (PENDING), nên FoodAI giữ nguyên trạng thái chưa rõ tổng calo (không quy về 0 kcal) và gợi ý khẩu phần cân bằng.";
        } else {
            BigDecimal rawDiff = targetDailyKcal.subtract(consumedKcal).setScale(2, RoundingMode.HALF_UP);
            netRemainingKcal = rawDiff;
            if (rawDiff.signum() < 0) {
                remainingKcal = scale2(BigDecimal.ZERO);
                exceededKcal = scale2(rawDiff.abs());
                budgetState = "TARGET_EXCEEDED";
                guidanceVi = String.format(
                        "%s bạn đã nạp vượt mục tiêu %s kcal. Không nên bỏ bữa hay nhịn ăn cực đoan — FoodAI ưu tiên gợi ý khẩu phần nhỏ, nhẹ bụng và giàu đạm để cân bằng.",
                        dayCapSubject, formatViDecimal(exceededKcal));
            } else if (rawDiff.compareTo(NEAR_TARGET_THRESHOLD_KCAL) < 0) {
                remainingKcal = scale2(rawDiff);
                exceededKcal = scale2(BigDecimal.ZERO);
                budgetState = "NEAR_TARGET";
                guidanceVi = String.format(
                        "Bạn còn %s kcal trong ngân sách %s. FoodAI ưu tiên các biến thể và khẩu phần vừa/nhỏ phù hợp phần năng lượng còn lại.",
                        formatViDecimal(remainingKcal), daySubject);
            } else {
                remainingKcal = scale2(rawDiff);
                exceededKcal = scale2(BigDecimal.ZERO);
                budgetState = "ON_TRACK";
                guidanceVi = recordedItemCount == 0
                        ? String.format("Bạn chưa ghi bữa ăn nào %s (mục tiêu %s kcal/ngày). Gợi ý được cân đối cho %s.",
                                daySubject, formatViDecimal(targetDailyKcal), mealPhrase)
                        : String.format("Bạn còn %s kcal cho phần còn lại %s — dưới đây là các món và khẩu phần khớp mục tiêu %s.",
                                formatViDecimal(remainingKcal), daySubject, mealPhrase);
            }
        }

        if ("PARTIAL".equals(completeness)) {
            guidanceVi = guidanceVi + " Lưu ý: Nhật ký " + daySubject + " có " + incompleteItemCount
                    + " món thiếu dữ liệu dinh dưỡng (PENDING) nên tổng đã nạp và phần còn lại phản ánh phần dữ liệu đã biết.";
        } else if ("UNKNOWN".equals(completeness) && !goalConfigured) {
            guidanceVi = guidanceVi + " Lưu ý: Nhật ký " + daySubject + " có " + incompleteItemCount
                    + " món chưa rõ dinh dưỡng (PENDING), không quy về 0 kcal.";
        }

        DailyNutritionDto.MacroTotals remainingMacros = null;
        DailyNutritionDto.MacroTotals exceededMacros = null;
        if (goalConfigured && !"UNKNOWN".equals(completeness) && targetMacros != null) {
            remainingMacros = new DailyNutritionDto.MacroTotals(
                    clampedRemaining(targetMacros.protein(), consumedP),
                    clampedRemaining(targetMacros.carbs(), consumedC),
                    clampedRemaining(targetMacros.fat(), consumedF));
            exceededMacros = new DailyNutritionDto.MacroTotals(
                    clampedExceeded(targetMacros.protein(), consumedP),
                    clampedExceeded(targetMacros.carbs(), consumedC),
                    clampedExceeded(targetMacros.fat(), consumedF));
        }

        return new DailyNutritionDto(
                effectiveDate.toString(),
                effectiveDate.toString(),
                todayDate.toString(),
                isToday,
                zone.getId(),
                profileConfigured,
                goalConfigured,
                goalType,
                budgetState,
                completeness,
                recordedMealCount,
                recordedItemCount,
                completeItemCount,
                incompleteItemCount,
                containsUnverifiedData,
                targetDailyKcal,
                consumedKcal,
                remainingKcal,
                netRemainingKcal,
                exceededKcal,
                targetMacros,
                consumedMacros,
                remainingMacros,
                exceededMacros,
                guidanceVi);
    }

    private static boolean safeUnverified(DiaryItem item) {
        try {
            return DiaryNutritionSnapshot.unverified(item);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isValidGoalForDates(UserGoal g, LocalDate effectiveDate, LocalDate todayDate) {
        if (g == null || g.getDailyCaloriesKcal() == null || g.getDailyCaloriesKcal().signum() <= 0) {
            return false;
        }
        if (g.getProteinTargetG() != null && g.getProteinTargetG().signum() <= 0) return false;
        if (g.getCarbsTargetG() != null && g.getCarbsTargetG().signum() <= 0) return false;
        if (g.getFatTargetG() != null && g.getFatTargetG().signum() <= 0) return false;
        LocalDate maxDate = effectiveDate.isAfter(todayDate) ? effectiveDate : todayDate;
        LocalDate minDate = effectiveDate.isBefore(todayDate) ? effectiveDate : todayDate;
        if (g.getEffectiveFrom() != null && g.getEffectiveFrom().isAfter(maxDate)) {
            return false;
        }
        if (g.getEffectiveTo() != null && g.getEffectiveTo().isBefore(minDate)) {
            return false;
        }
        return true;
    }

    public static boolean isMinor(UserProfile profile) {
        if (profile == null) return false;
        if (profile.getAgeYears() != null && profile.getAgeYears() < 18) return true;
        return profile.getAgeGroup() == UserProfile.AgeGroup.CHILD
                || profile.getAgeGroup() == UserProfile.AgeGroup.TEEN;
    }

    public static boolean isAgeUnspecified(UserProfile profile) {
        if (profile == null) return true;
        return profile.getAgeYears() == null
                && (profile.getAgeGroup() == null || profile.getAgeGroup() == UserProfile.AgeGroup.UNSPECIFIED);
    }

    private static BigDecimal clampedRemaining(BigDecimal target, BigDecimal consumed) {
        if (target == null || consumed == null) return null;
        return scale2(target.subtract(consumed).max(BigDecimal.ZERO));
    }

    private static BigDecimal clampedExceeded(BigDecimal target, BigDecimal consumed) {
        if (target == null || consumed == null) return null;
        return scale2(consumed.subtract(target).max(BigDecimal.ZERO));
    }

    private static BigDecimal scale2(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    public static String formatViDecimal(BigDecimal value) {
        if (value == null) return "—";
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("vi-VN"));
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        DecimalFormat df = new DecimalFormat("#,##0.##", symbols);
        return df.format(value.setScale(2, RoundingMode.HALF_UP));
    }
}
