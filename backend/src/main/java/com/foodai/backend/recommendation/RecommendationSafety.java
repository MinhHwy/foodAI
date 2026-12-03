package com.foodai.backend.recommendation;

import com.foodai.backend.datafoundation.DataModel;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserProfile;
import java.util.List;
import java.util.Locale;

/**
 * Shared allergy-matching and minor-safety helpers for NextMeal and CookHome services.
 */
public final class RecommendationSafety {

    public static final String UNVERIFIED_ALLERGY_DISCLAIMER =
            "Lưu ý: Đã áp dụng bộ lọc dị ứng đã khai báo. FoodAI không cam kết món ăn an toàn tuyệt đối nếu thành phần chưa được xác minh đầy đủ.";
    public static final String UNDECLARED_ALLERGY_NOTICE =
            "Bạn chưa khai báo dị ứng thực phẩm. Hãy cập nhật trong Hồ sơ để gợi ý phù hợp hơn.";
    public static final String MINOR_SAFETY_NOTICE =
            "Chế độ gợi ý an toàn cho độ tuổi dưới 18: ưu tiên bữa ăn đầy đủ năng lượng và đa dạng dinh dưỡng, không áp dụng cắt giảm calo.";

    private RecommendationSafety() {}

    static boolean isMinor(UserProfile profile) {
        if (profile == null) return false;
        if (profile.getAgeYears() != null && profile.getAgeYears() < 18) return true;
        return profile.getAgeGroup() == UserProfile.AgeGroup.CHILD
                || profile.getAgeGroup() == UserProfile.AgeGroup.TEEN;
    }

    static boolean isAgeUnspecified(UserProfile profile) {
        if (profile == null) return true;
        return profile.getAgeYears() == null
                && (profile.getAgeGroup() == null || profile.getAgeGroup() == UserProfile.AgeGroup.UNSPECIFIED);
    }

    public static boolean matchesAllergy(DataModel.Recipe recipe, List<UserAllergy> allergies) {
        if (recipe == null || allergies == null || allergies.isEmpty()) return false;
        String title = recipe.title() == null ? "" : recipe.title().toLowerCase(Locale.ROOT);
        for (UserAllergy allergy : allergies) {
            String key = allergy.getAllergenKey() == null ? "" : allergy.getAllergenKey().toLowerCase(Locale.ROOT);
            String label = allergy.getAllergenLabel() == null ? "" : allergy.getAllergenLabel().toLowerCase(Locale.ROOT);
            List<String> tokens = allergenTokens(key, label);
            if (tokens.stream().anyMatch(t -> !t.isBlank() && title.contains(t))) {
                return true;
            }
            for (var line : recipe.ingredients()) {
                String ingKey = line.ingredientKey() == null ? "" : line.ingredientKey().toLowerCase(Locale.ROOT);
                if (tokens.stream().anyMatch(t -> !t.isBlank() && ingKey.contains(t))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static List<String> allergenTokens(String key, String label) {
        return switch (key) {
            case "seafood" -> List.of("hải sản", "tôm", "cua", "cá", "mực", "nghêu", "hàu", "shrimp", "fish", "crab", "squid");
            case "shellfish" -> List.of("tôm", "cua", "ghẹ", "nghêu", "sò", "ốc", "hàu", "shrimp", "crab", "shellfish");
            case "peanut" -> List.of("đậu phộng", "lạc", "peanut");
            case "dairy" -> List.of("sữa", "bơ", "phô mai", "cheese", "milk", "cream");
            case "egg" -> List.of("trứng", "egg");
            case "soy" -> List.of("đậu nành", "đậu phụ", "đậu hũ", "tương", "tofu", "soy");
            case "wheat_gluten" -> List.of("bột mì", "mì", "bánh mì", "wheat", "gluten");
            case "sesame" -> List.of("mè", "vừng", "sesame");
            default -> List.of(key.replace("custom:", "").replace('_', ' '), label);
        };
    }

    public static String allergySafetyNotice(UserProfile.AllergyDeclarationStatus status, List<UserAllergy> allergies) {
        if (status == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES || (allergies != null && !allergies.isEmpty())) {
            return UNVERIFIED_ALLERGY_DISCLAIMER;
        }
        if (status == null || status == UserProfile.AllergyDeclarationStatus.UNDECLARED) {
            return UNDECLARED_ALLERGY_NOTICE;
        }
        return null;
    }
}
