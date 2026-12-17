package com.foodai.backend.recommendation;

import com.foodai.backend.datafoundation.DataModel;
import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserProfile;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class RecommendationSafety {

    public static final String UNVERIFIED_ALLERGY_DISCLAIMER =
            "Lưu ý: Đã áp dụng bộ lọc dị ứng đã khai báo. FoodAI không cam kết món ăn an toàn tuyệt đối nếu thành phần chưa được xác minh đầy đủ.";
    public static final String UNDECLARED_ALLERGY_NOTICE =
            "Bạn chưa khai báo dị ứng thực phẩm. Hãy cập nhật trong Hồ sơ để gợi ý phù hợp hơn.";
    public static final String MINOR_SAFETY_NOTICE =
            "Chế độ gợi ý an toàn cho độ tuổi dưới 18: ưu tiên bữa ăn đầy đủ năng lượng và đa dạng dinh dưỡng, không áp dụng cắt giảm calo.";

    private static final Set<String> MEAT_SEAFOOD_KEYS = Set.of(
            "thit_heo", "thit_bo", "thit_ga", "ga", "heo", "bo",
            "ca", "tom", "muc", "cua", "ngao", "ngheu", "so", "oc", "hau",
            "cha_lua", "gio_lua", "bacon", "lap_xuong",
            "nuoc_mam", "mam_tom", "mam_ruoc",
            "suon", "suon_heo", "thit_ba_chi", "thit_nam", "long_heo",
            "ca_nuc", "ca_thu", "ca_hoi", "ca_basa", "ca_loc");

    private static final Set<String> MEAT_SEAFOOD_TITLE_TOKENS = Set.of(
            "thịt", "gà", "heo", "bò", "cá", "tôm", "mực", "cua",
            "nghêu", "sò", "ốc", "hàu", "sườn", "giò", "chả",
            "bacon", "lạp xưởng", "nước mắm", "mắm tôm");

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

    /**
     * Checks structured allergen metadata on ingredients.
     * When user has allergies, excludes recipes with matching allergen tags
     * OR ingredients with UNKNOWN/COMPOUND_MAY_CONTAIN status.
     */
    public static boolean shouldExcludeForAllergy(DataModel.Recipe recipe,
            Map<String, RecommendationContract.IngredientData> ingredientData,
            List<UserAllergy> allergies, boolean userHasAllergies) {
        if (recipe == null || !userHasAllergies || allergies == null || allergies.isEmpty()) return false;

        Set<String> userAllergenKeys = new java.util.HashSet<>();
        for (UserAllergy allergy : allergies) {
            if (allergy.getAllergenKey() != null) {
                userAllergenKeys.add(allergy.getAllergenKey().toLowerCase(Locale.ROOT));
            }
        }

        for (var line : recipe.ingredients()) {
            var data = ingredientData != null ? ingredientData.get(line.ingredientKey()) : null;
            DataModel.Ingredient ingredient = data != null ? data.ingredient() : null;
            if (ingredient == null) return true;

            DataModel.AllergenStatus status = ingredient.allergenStatus();
            if (status == DataModel.AllergenStatus.UNKNOWN
                    || status == DataModel.AllergenStatus.COMPOUND_MAY_CONTAIN) {
                return true;
            }
            if (status == DataModel.AllergenStatus.VERIFIED_TAGGED) {
                for (String tag : ingredient.allergenTags()) {
                    if (!"NONE".equals(tag) && userAllergenKeys.contains(tag.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
        }

        return matchesAllergy(recipe, allergies);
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

    /** Checks if a recipe contains meat/seafood ingredients unsuitable for vegetarians. */
    public static boolean isVegetarianUnsafe(DataModel.Recipe recipe,
            Map<String, RecommendationContract.IngredientData> ingredientData) {
        if (recipe == null) return false;
        String title = recipe.title() == null ? "" : recipe.title().toLowerCase(Locale.ROOT);
        if (MEAT_SEAFOOD_TITLE_TOKENS.stream().anyMatch(title::contains)) return true;
        for (var line : recipe.ingredients()) {
            String ingKey = line.ingredientKey() == null ? "" : line.ingredientKey().toLowerCase(Locale.ROOT);
            if (MEAT_SEAFOOD_KEYS.contains(ingKey)) return true;
            var data = ingredientData != null ? ingredientData.get(line.ingredientKey()) : null;
            if (data != null && data.ingredient() != null) {
                for (String tag : data.ingredient().allergenTags()) {
                    String lower = tag.toLowerCase(Locale.ROOT);
                    if ("seafood".equals(lower) || "shellfish".equals(lower) || "fish".equals(lower)) return true;
                }
            }
        }
        return false;
    }

    public static String allergyCheckStatus(DataModel.Recipe recipe,
            Map<String, RecommendationContract.IngredientData> ingredientData,
            UserProfile.AllergyDeclarationStatus declarationStatus) {
        if (declarationStatus == null || declarationStatus == UserProfile.AllergyDeclarationStatus.UNDECLARED) {
            return "UNDECLARED";
        }
        return hasUnknownIngredients(recipe, ingredientData) ? "UNKNOWN_ALLERGEN_DATA" : "CLEAR_STRUCTURED";
    }

    private static boolean hasUnknownIngredients(DataModel.Recipe recipe,
            Map<String, RecommendationContract.IngredientData> ingredientData) {
        if (recipe == null) return true;
        for (var line : recipe.ingredients()) {
            var data = ingredientData != null ? ingredientData.get(line.ingredientKey()) : null;
            if (data == null || data.ingredient() == null) return true;
            if (data.ingredient().allergenStatus() != DataModel.AllergenStatus.VERIFIED_TAGGED) return true;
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
