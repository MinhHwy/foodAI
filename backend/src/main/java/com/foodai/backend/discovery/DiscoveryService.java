package com.foodai.backend.discovery;

import com.foodai.backend.entity.UserAllergy;
import com.foodai.backend.entity.UserDietaryPreference;
import com.foodai.backend.entity.UserProfile;
import com.foodai.backend.recommendation.RecommendationSafety;
import com.foodai.backend.repository.UserAllergyRepository;
import com.foodai.backend.repository.UserDietaryPreferenceRepository;
import com.foodai.backend.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Discovery Feed & Food Gacha business service.
 * Enforces strict server-side allergy filtering and dynamic catalog loading.
 */
@Service
public class DiscoveryService {

    private static final String STRICT_ALLERGY_NOTICE =
            "Đã loại trừ các món xung đột dị ứng và món chưa đủ dữ liệu thành phần. FoodAI không tuyên bố an toàn tuyệt đối.";
    private static final String EMPTY_ALLERGY_NOTICE =
            "Không tìm thấy món đủ dữ liệu thành phần phù hợp bộ lọc và dị ứng hiện tại. Vui lòng điều chỉnh bộ lọc bữa ăn hoặc ngân sách; FoodAI không nới lỏng điều kiện dị ứng.";

    private final DiscoveryCatalogAdapter catalogAdapter;
    private final UserProfileRepository profileRepository;
    private final UserAllergyRepository allergyRepository;
    private final UserDietaryPreferenceRepository preferenceRepository;
    private final Random random;

    @Autowired
    public DiscoveryService(
            DiscoveryCatalogAdapter catalogAdapter,
            UserProfileRepository profileRepository,
            UserAllergyRepository allergyRepository,
            UserDietaryPreferenceRepository preferenceRepository) {
        this(catalogAdapter, profileRepository, allergyRepository, preferenceRepository, new SecureRandom());
    }

    public DiscoveryService(
            DiscoveryCatalogAdapter catalogAdapter,
            UserProfileRepository profileRepository,
            UserAllergyRepository allergyRepository,
            UserDietaryPreferenceRepository preferenceRepository,
            Random random) {
        this.catalogAdapter = catalogAdapter;
        this.profileRepository = profileRepository;
        this.allergyRepository = allergyRepository;
        this.preferenceRepository = preferenceRepository;
        this.random = random != null ? random : new SecureRandom();
    }

    @Transactional(readOnly = true)
    public DiscoveryContract.FeedResponse getFeed(
            Long userId,
            String q,
            DiscoveryContract.MealType mealType,
            DiscoveryContract.Mode mode,
            String category,
            BigDecimal maxBudgetVnd,
            String region,
            int page,
            int size) {

        UserSafetyContext safety = loadSafetyContext(userId);
        List<DiscoveryCatalogAdapter.CatalogItem> allItems = catalogAdapter.loadDynamicCatalog(region);

        String queryNorm = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        String categoryNorm = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        DiscoveryContract.MealType targetMeal = mealType == null ? DiscoveryContract.MealType.ALL : mealType;
        DiscoveryContract.Mode targetMode = mode == null ? DiscoveryContract.Mode.ALL : mode;

        List<DiscoveryContract.DiscoveryDish> filtered = allItems.stream()
                .filter(item -> isSafeForUser(item, safety))
                .map(DiscoveryCatalogAdapter.CatalogItem::dish)
                .filter(d -> matchesFilter(d, queryNorm, targetMeal, targetMode, categoryNorm, maxBudgetVnd))
                .toList();

        int safeSize = Math.min(50, Math.max(1, size));
        int safePage = Math.max(0, page);
        int fromIndex = Math.min(safePage * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        List<DiscoveryContract.DiscoveryDish> pageItems = filtered.subList(fromIndex, toIndex);
        int totalPages = filtered.isEmpty() ? 0 : (int) Math.ceil((double) filtered.size() / safeSize);

        return new DiscoveryContract.FeedResponse(
                pageItems,
                new DiscoveryContract.AllergyContext(
                        safety.hasActiveAllergies(),
                        safety.excludedLabels(),
                        safety.notice(false)
                ),
                safePage,
                safeSize,
                filtered.size(),
                totalPages
        );
    }

    @Transactional(readOnly = true)
    public DiscoveryContract.GachaResponse spinGacha(Long userId, DiscoveryContract.GachaRequest request) {
        DiscoveryContract.GachaRequest req = request == null
                ? new DiscoveryContract.GachaRequest(null, null, null, null, null)
                : request;

        UserSafetyContext safety = loadSafetyContext(userId);
        List<DiscoveryCatalogAdapter.CatalogItem> allItems = catalogAdapter.loadDynamicCatalog(null);

        List<DiscoveryContract.DiscoveryDish> eligiblePool = allItems.stream()
                .filter(item -> isSafeForUser(item, safety))
                .map(DiscoveryCatalogAdapter.CatalogItem::dish)
                .filter(d -> matchesFilter(d, "", req.mealType(), req.mode(), "", req.maxBudgetVnd()))
                .toList();

        if (eligiblePool.isEmpty()) {
            return new DiscoveryContract.GachaResponse(
                    DiscoveryContract.GachaStatus.NO_ELIGIBLE_DISHES,
                    0,
                    0,
                    null,
                    new DiscoveryContract.AllergyContext(
                            safety.hasActiveAllergies(),
                            safety.excludedLabels(),
                            safety.notice(true)
                    )
            );
        }

        List<String> effectiveExcluded = req.excludeDishKeys();
        if (effectiveExcluded.size() > eligiblePool.size()) {
            effectiveExcluded = effectiveExcluded.subList(
                    effectiveExcluded.size() - eligiblePool.size(), effectiveExcluded.size());
        }
        Set<String> excluded = new HashSet<>(effectiveExcluded);
        List<DiscoveryContract.DiscoveryDish> unseen = eligiblePool.stream()
                .filter(d -> !excluded.contains(d.dishKey()))
                .toList();

        List<DiscoveryContract.DiscoveryDish> candidates = unseen;
        if (candidates.isEmpty()) {
            // All eligible dishes seen in session: reset cycle while avoiding immediate repeat when pool > 1.
            String lastPicked = req.excludeDishKeys().isEmpty()
                    ? null
                    : req.excludeDishKeys().get(req.excludeDishKeys().size() - 1);
            candidates = eligiblePool.size() > 1 && lastPicked != null
                    ? eligiblePool.stream().filter(d -> !lastPicked.equals(d.dishKey())).toList()
                    : eligiblePool;
        }

        DiscoveryContract.DiscoveryDish picked = pickWeighted(candidates, req.preferredTags(), safety.preferredKeys());
        int remainingUnseen = unseen.isEmpty()
                ? Math.max(0, eligiblePool.size() - 1)
                : Math.max(0, unseen.size() - 1);

        return new DiscoveryContract.GachaResponse(
                DiscoveryContract.GachaStatus.PICKED,
                eligiblePool.size(),
                remainingUnseen,
                picked,
                new DiscoveryContract.AllergyContext(
                        safety.hasActiveAllergies(),
                        safety.excludedLabels(),
                        safety.notice(false)
                )
        );
    }

    private DiscoveryContract.DiscoveryDish pickWeighted(
            List<DiscoveryContract.DiscoveryDish> candidates,
            List<String> requestTags,
            Set<String> profilePrefKeys) {
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        Set<String> tags = new HashSet<>(profilePrefKeys);
        for (String tag : requestTags) {
            if (tag != null && !tag.isBlank()) {
                tags.add(tag.trim().toLowerCase(Locale.ROOT));
            }
        }
        if (tags.isEmpty()) {
            return candidates.get(random.nextInt(candidates.size()));
        }

        List<DiscoveryContract.DiscoveryDish> weighted = new ArrayList<>();
        for (DiscoveryContract.DiscoveryDish dish : candidates) {
            weighted.add(dish);
            if (matchesPreferredTag(dish, tags)) {
                weighted.add(dish); // Gentle 2x preference weight, never calorie/macro scoring
            }
        }
        return weighted.get(random.nextInt(weighted.size()));
    }

    private static final Set<String> VIETNAMESE_HOME_CATEGORIES = Set.of(
            "rice_dish", "braised_dish", "home_cooked_soup", "noodle_soup", "banh_street_food", "grilled_meat");
    private static final Set<String> HIGH_CARB_CATEGORIES = Set.of("rice_dish", "noodle_soup");
    private static final List<String> PROTEIN_NAME_HINTS = List.of("thịt", "gà", "bò", "cá", "trứng", "tôm", "sườn");

    private static boolean matchesPreferredTag(DiscoveryContract.DiscoveryDish dish, Set<String> tags) {
        String name = dish.nameVi() != null ? dish.nameVi().toLowerCase(Locale.ROOT) : "";
        String cuisine = dish.cuisineCategory() != null ? dish.cuisineCategory().toLowerCase(Locale.ROOT) : "";
        for (String tag : tags) {
            switch (tag) {
                case "vietnamese_home":
                    if (VIETNAMESE_HOME_CATEGORIES.contains(cuisine)) return true;
                    continue;
                case "high_protein":
                    for (String kw : PROTEIN_NAME_HINTS) if (name.contains(kw)) return true;
                    continue;
                case "low_carb":
                    if (!cuisine.isEmpty() && !HIGH_CARB_CATEGORIES.contains(cuisine)) return true;
                    continue;
                case "vegetarian":
                    if (name.contains("chay") || name.contains("rau")) return true;
                    continue;
                case "quick_meal":
                    if (dish.mealTypes().contains("SNACK") || "banh_street_food".equals(cuisine)) return true;
                    continue;
                case "budget_friendly":
                    if ("rice_dish".equals(cuisine) || "banh_street_food".equals(cuisine)) return true;
                    continue;
                default: break;
            }
            if (tag.contains("nước") && "noodle_soup".equals(cuisine)) return true;
            if (tag.contains("cơm") && "rice_dish".equals(cuisine)) return true;
            if (tag.contains("nhẹ") && dish.mealTypes().contains("SNACK")) return true;
            if (tag.contains("bánh") && "banh_street_food".equals(cuisine)) return true;
            if (tag.contains("nướng") && "grilled_meat".equals(cuisine)) return true;
            if (tag.contains("kho") && "braised_dish".equals(cuisine)) return true;
            if (!tag.isEmpty() && name.contains(tag)) return true;
        }
        return false;
    }

    private static boolean isSafeForUser(DiscoveryCatalogAdapter.CatalogItem item, UserSafetyContext safety) {
        if (!safety.hasActiveAllergies()) {
            return true;
        }
        // Owner Q3: When user has declared allergies, exclude ANY dish with incomplete ingredient coverage.
        if (item.dish().ingredientCoverageStatus() != DiscoveryContract.IngredientCoverageStatus.COMPLETE) {
            return false;
        }
        if (item.recipe() != null && RecommendationSafety.matchesAllergy(item.recipe(), safety.allergies())) {
            return false;
        }
        return !matchesAllergySummary(item.dish().nameVi(), item.ingredientsSummary(), safety.allergies());
    }

    private static boolean matchesAllergySummary(String nameVi, String summary, List<UserAllergy> allergies) {
        String text = ((nameVi == null ? "" : nameVi) + " " + (summary == null ? "" : summary)).toLowerCase(Locale.ROOT);
        for (UserAllergy allergy : allergies) {
            String key = allergy.getAllergenKey() == null ? "" : allergy.getAllergenKey().toLowerCase(Locale.ROOT);
            String label = allergy.getAllergenLabel() == null ? "" : allergy.getAllergenLabel().toLowerCase(Locale.ROOT);
            List<String> tokens = RecommendationSafety.allergenTokens(key, label);
            if (tokens.stream().anyMatch(t -> !t.isBlank() && text.contains(t))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesFilter(
            DiscoveryContract.DiscoveryDish dish,
            String queryNorm,
            DiscoveryContract.MealType mealType,
            DiscoveryContract.Mode mode,
            String categoryNorm,
            BigDecimal maxBudgetVnd) {
        if (!queryNorm.isEmpty()) {
            String name = dish.nameVi().toLowerCase(Locale.ROOT);
            String cuisine = dish.cuisineCategory().toLowerCase(Locale.ROOT);
            if (!name.contains(queryNorm) && !cuisine.contains(queryNorm)) {
                return false;
            }
        }
        if (mealType != DiscoveryContract.MealType.ALL && !dish.mealTypes().contains(mealType.name())) {
            return false;
        }
        if (mode == DiscoveryContract.Mode.COOK_HOME && !dish.cookHomeAvailable()) {
            return false;
        }
        if (mode == DiscoveryContract.Mode.EAT_OUT && !dish.eatOutAvailable()) {
            return false;
        }
        if (!categoryNorm.isEmpty() && !"ALL".equals(categoryNorm) && !categoryNorm.equalsIgnoreCase(dish.cuisineCategory())) {
            return false;
        }
        if (maxBudgetVnd != null) {
            if (dish.costData() == null || "UNKNOWN".equals(dish.costData().status()) || dish.costData().maxVnd() == null) {
                return false;
            }
            if (dish.costData().maxVnd().compareTo(maxBudgetVnd) > 0) {
                return false;
            }
        }
        return true;
    }

    private UserSafetyContext loadSafetyContext(Long userId) {
        if (userId == null) {
            return new UserSafetyContext(UserProfile.AllergyDeclarationStatus.UNDECLARED, List.of(), Set.of());
        }
        Optional<UserProfile> profileOpt = profileRepository != null ? profileRepository.findById(userId) : Optional.empty();
        List<UserAllergy> allergies = allergyRepository != null ? allergyRepository.findByUserIdOrderByIdAsc(userId) : List.of();
        List<UserDietaryPreference> prefs = preferenceRepository != null ? preferenceRepository.findByUserIdOrderByIdAsc(userId) : List.of();
        Set<String> prefKeys = new HashSet<>();
        for (UserDietaryPreference pref : prefs) {
            if (pref.getPreferenceKey() != null && !pref.getPreferenceKey().isBlank()) {
                prefKeys.add(pref.getPreferenceKey().trim().toLowerCase(Locale.ROOT));
            }
        }
        UserProfile.AllergyDeclarationStatus status = profileOpt.map(UserProfile::getAllergyDeclarationStatus).orElse(null);
        return new UserSafetyContext(status, allergies, prefKeys);
    }

    private record UserSafetyContext(
            UserProfile.AllergyDeclarationStatus status,
            List<UserAllergy> allergies,
            Set<String> preferredKeys
    ) {
        boolean hasActiveAllergies() {
            return status == UserProfile.AllergyDeclarationStatus.HAS_ALLERGIES
                    || (allergies != null && !allergies.isEmpty());
        }

        List<String> excludedLabels() {
            if (allergies == null || allergies.isEmpty()) return List.of();
            return allergies.stream()
                    .map(a -> a.getAllergenLabel() != null && !a.getAllergenLabel().isBlank()
                            ? a.getAllergenLabel()
                            : a.getAllergenKey())
                    .toList();
        }

        String notice(boolean isEmpty) {
            if (hasActiveAllergies()) {
                return isEmpty ? EMPTY_ALLERGY_NOTICE : STRICT_ALLERGY_NOTICE;
            }
            return RecommendationSafety.allergySafetyNotice(status, allergies);
        }
    }
}
