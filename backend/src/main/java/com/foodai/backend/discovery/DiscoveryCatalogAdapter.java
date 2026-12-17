package com.foodai.backend.discovery;

import com.foodai.backend.datafoundation.DataModel;
import com.foodai.backend.entity.Food;
import com.foodai.backend.recommendation.DataAlgorithmPriceSource;
import com.foodai.backend.recommendation.HitlCookHomeService;
import com.foodai.backend.recommendation.RecommendationCatalog;
import com.foodai.backend.recommendation.RecommendationContract;
import com.foodai.backend.repository.FoodRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Builds a dynamic, deduplicated dish catalog from FoodRepository and RecommendationCatalog.
 * Never hardcodes a fixed list; links recipes to foods when available.
 */
@Component
public class DiscoveryCatalogAdapter {

    private static final Logger logger = LoggerFactory.getLogger(DiscoveryCatalogAdapter.class);
    private static final String GOOGLE_MAPS_BASE = "https://www.google.com/maps/search/?api=1&query=";
    private static final long CACHE_TTL_MILLIS = 5 * 60 * 1000L;

    private final FoodRepository foodRepository;
    private final RecommendationCatalog recommendationCatalog;
    private final DataAlgorithmPriceSource priceSource;
    private final HitlCookHomeService hitlCookHomeService;
    private final ConcurrentHashMap<String, CachedCatalog> catalogCache = new ConcurrentHashMap<>();

    private record CachedCatalog(List<CatalogItem> items, long loadedAtMillis) {}

    public DiscoveryCatalogAdapter(
            FoodRepository foodRepository,
            ObjectProvider<RecommendationCatalog> recommendationCatalogProvider,
            ObjectProvider<DataAlgorithmPriceSource> priceSourceProvider) {
        this(foodRepository, recommendationCatalogProvider, priceSourceProvider, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DiscoveryCatalogAdapter(
            FoodRepository foodRepository,
            ObjectProvider<RecommendationCatalog> recommendationCatalogProvider,
            ObjectProvider<DataAlgorithmPriceSource> priceSourceProvider,
            ObjectProvider<HitlCookHomeService> hitlCookHomeProvider) {
        this.foodRepository = foodRepository;
        this.recommendationCatalog = recommendationCatalogProvider != null
                ? recommendationCatalogProvider.getIfAvailable()
                : null;
        this.priceSource = priceSourceProvider != null
                ? priceSourceProvider.getIfAvailable()
                : null;
        this.hitlCookHomeService = hitlCookHomeProvider != null
                ? hitlCookHomeProvider.getIfAvailable()
                : null;
    }

    public record CatalogItem(
            DiscoveryContract.DiscoveryDish dish,
            DataModel.Recipe recipe,
            String ingredientsSummary
    ) {}

    public List<CatalogItem> loadDynamicCatalog(String requestedRegion) {
        String effectiveRegion = DataAlgorithmPriceSource.resolveRegion(
                requestedRegion,
                priceSource != null ? priceSource.resolveEffectiveRegion(null) : null);

        String cacheKey = effectiveRegion != null ? effectiveRegion : "__default__";
        CachedCatalog cached = catalogCache.get(cacheKey);
        if (cached != null && (System.currentTimeMillis() - cached.loadedAtMillis) < CACHE_TTL_MILLIS) {
            return cached.items;
        }

        List<CatalogItem> result = loadDynamicCatalogInternal(effectiveRegion);
        catalogCache.put(cacheKey, new CachedCatalog(result, System.currentTimeMillis()));
        return result;
    }

    private List<CatalogItem> loadDynamicCatalogInternal(String effectiveRegion) {
        List<Food> publishedFoods = foodRepository == null
                ? List.of()
                : foodRepository.findAll().stream()
                        .filter(f -> f != null && f.getCatalogStatus() == Food.CatalogStatus.PUBLISHED)
                        .toList();

        Map<Long, Food> foodById = new HashMap<>();
        Map<String, Food> foodByNormName = new HashMap<>();
        for (Food food : publishedFoods) {
            if (food.getId() != null) {
                foodById.put(food.getId(), food);
            }
            String norm = normalizeName(food.getNameVi());
            if (!norm.isEmpty()) {
                foodByNormName.putIfAbsent(norm, food);
            }
        }

        RecommendationContract.Catalog recCatalog = safeLoadRecommendationCatalog(effectiveRegion);
        Map<String, CatalogItem> deduplicated = new LinkedHashMap<>();
        Set<Long> linkedFoodIds = new HashSet<>();
        Set<String> linkedNormNames = new HashSet<>();

        if (recCatalog != null && recCatalog.candidates() != null) {
            for (RecommendationContract.Candidate candidate : recCatalog.candidates()) {
                if (candidate == null || !candidate.published() || candidate.recipe() == null) continue;
                DataModel.Recipe recipe = candidate.recipe();
                if (recipe.title() == null || recipe.title().isBlank()) continue;

                Food linkedFood = recipe.foodId() != null
                        ? foodById.get(recipe.foodId())
                        : foodByNormName.get(normalizeName(recipe.title()));
                Long foodId = linkedFood != null ? linkedFood.getId() : recipe.foodId();
                if (foodId != null) linkedFoodIds.add(foodId);
                String normTitle = normalizeName(recipe.title());
                if (!normTitle.isEmpty()) linkedNormNames.add(normTitle);

                Long recipeId = candidate.id() > 0 ? candidate.id() : null;
                String dishKey = recipeId != null
                        ? "recipe:" + recipeId
                        : (recipe.key() != null && !recipe.key().isBlank() ? "recipe:" + recipe.key() : "food:" + foodId);

                DiscoveryContract.CostData costData = estimateCandidateCost(candidate);
                DiscoveryContract.IngredientCoverageStatus coverage = recipe.ingredients() != null && !recipe.ingredients().isEmpty()
                        ? DiscoveryContract.IngredientCoverageStatus.COMPLETE
                        : DiscoveryContract.IngredientCoverageStatus.UNKNOWN;

                String nameVi = recipe.title().trim();
                String imageUrl = linkedFood != null && linkedFood.getImageUrl() != null && !linkedFood.getImageUrl().isBlank()
                        ? linkedFood.getImageUrl()
                        : null;
                String categoryVi = linkedFood != null && linkedFood.getCategory() != null ? linkedFood.getCategory().getNameVi() : null;
                String cuisine = inferCuisineCategory(nameVi, categoryVi);
                DiscoveryContract.DiscoveryIntent intent = linkedFood != null
                        ? DiscoveryContract.DiscoveryIntent.EXACT_POPULAR_DISH
                        : DiscoveryContract.DiscoveryIntent.SIMILAR_RESTAURANT;

                DiscoveryContract.DiscoveryDish dish = new DiscoveryContract.DiscoveryDish(
                        dishKey,
                        foodId,
                        recipeId,
                        nameVi,
                        imageUrl,
                        imageUrl != null ? "CATALOG_URL" : "PLACEHOLDER_FALLBACK",
                        inferMealTypes(nameVi, cuisine),
                        cuisine,
                        coverage,
                        true,
                        intent != DiscoveryContract.DiscoveryIntent.HOME_COOKING_ONLY,
                        effectiveRegion,
                        costData,
                        buildSearchMeta(nameVi, cuisine, intent)
                );
                deduplicated.putIfAbsent(dishKey, new CatalogItem(dish, recipe, linkedFood != null ? linkedFood.getIngredientsSummary() : null));
            }
        }

        if (hitlCookHomeService != null) {
            for (HitlCookHomeService.DiscoveryRecipeSummary rec : hitlCookHomeService.exportRecipesForDiscovery()) {
                String dishKey = "recipe:" + rec.recipeId();
                if (deduplicated.containsKey(dishKey)) continue;

                String nameVi = rec.title();
                String normTitle = normalizeName(nameVi);
                Food linkedFood = rec.foodId() != null
                        ? foodById.get(rec.foodId())
                        : foodByNormName.get(normTitle);
                Long foodId = linkedFood != null ? linkedFood.getId() : rec.foodId();
                if (foodId != null) linkedFoodIds.add(foodId);
                if (!normTitle.isEmpty()) linkedNormNames.add(normTitle);

                String imageUrl = linkedFood != null && linkedFood.getImageUrl() != null && !linkedFood.getImageUrl().isBlank()
                        ? linkedFood.getImageUrl()
                        : null;
                String categoryVi = linkedFood != null && linkedFood.getCategory() != null
                        ? linkedFood.getCategory().getNameVi()
                        : null;
                String cuisine = inferCuisineCategory(nameVi, categoryVi);
                DiscoveryContract.DiscoveryIntent intent = linkedFood != null
                        ? DiscoveryContract.DiscoveryIntent.EXACT_POPULAR_DISH
                        : DiscoveryContract.DiscoveryIntent.SIMILAR_RESTAURANT;
                DiscoveryContract.IngredientCoverageStatus coverage = rec.hasCompleteIngredients()
                        ? DiscoveryContract.IngredientCoverageStatus.COMPLETE
                        : DiscoveryContract.IngredientCoverageStatus.UNKNOWN;
                DiscoveryContract.CostData costData = new DiscoveryContract.CostData(
                        rec.costStatus(), rec.perServingMinVnd(), rec.perServingMaxVnd(), "VND");

                String combinedSummary = rec.ingredientsSummary();
                if (linkedFood != null && linkedFood.getIngredientsSummary() != null && !linkedFood.getIngredientsSummary().isBlank()) {
                    combinedSummary = combinedSummary.isBlank()
                            ? linkedFood.getIngredientsSummary()
                            : combinedSummary + ", " + linkedFood.getIngredientsSummary();
                }

                DiscoveryContract.DiscoveryDish dish = new DiscoveryContract.DiscoveryDish(
                        dishKey,
                        foodId,
                        rec.recipeId(),
                        nameVi,
                        imageUrl,
                        imageUrl != null ? "CATALOG_URL" : "PLACEHOLDER_FALLBACK",
                        inferMealTypes(nameVi, cuisine),
                        cuisine,
                        coverage,
                        true,
                        intent != DiscoveryContract.DiscoveryIntent.HOME_COOKING_ONLY,
                        effectiveRegion,
                        costData,
                        buildSearchMeta(nameVi, cuisine, intent)
                );
                deduplicated.putIfAbsent(dishKey, new CatalogItem(dish, null, combinedSummary));
            }
        }

        for (Food food : publishedFoods) {
            if (food.getId() != null && linkedFoodIds.contains(food.getId())) continue;
            String norm = normalizeName(food.getNameVi());
            if (!norm.isEmpty() && linkedNormNames.contains(norm)) continue;

            String dishKey = "food:" + food.getId();
            String nameVi = food.getNameVi().trim();
            String categoryName = food.getCategory() != null ? food.getCategory().getNameVi() : null;
            String cuisine = inferCuisineCategory(nameVi, categoryName);
            boolean hasIngredientsSummary = food.getIngredientsSummary() != null && !food.getIngredientsSummary().isBlank();
            DiscoveryContract.IngredientCoverageStatus coverage = hasIngredientsSummary
                    ? DiscoveryContract.IngredientCoverageStatus.PARTIAL
                    : DiscoveryContract.IngredientCoverageStatus.UNKNOWN;

            String imageUrl = food.getImageUrl() != null && !food.getImageUrl().isBlank() ? food.getImageUrl() : null;
            DiscoveryContract.DiscoveryDish dish = new DiscoveryContract.DiscoveryDish(
                    dishKey,
                    food.getId(),
                    null,
                    nameVi,
                    imageUrl,
                    imageUrl != null ? "CATALOG_URL" : "PLACEHOLDER_FALLBACK",
                    inferMealTypes(nameVi, cuisine),
                    cuisine,
                    coverage,
                    false,
                    true,
                    effectiveRegion,
                    new DiscoveryContract.CostData("UNKNOWN", null, null, "VND"),
                    buildSearchMeta(nameVi, cuisine, DiscoveryContract.DiscoveryIntent.EXACT_POPULAR_DISH)
            );
            deduplicated.putIfAbsent(dishKey, new CatalogItem(dish, null, food.getIngredientsSummary()));
        }

        return List.copyOf(deduplicated.values());
    }

    private RecommendationContract.Catalog safeLoadRecommendationCatalog(String effectiveRegion) {
        if (recommendationCatalog == null) return null;
        try {
            return recommendationCatalog.load(effectiveRegion, RecommendationContract.PricingMode.PRICE_AWARE_V1, Instant.now());
        } catch (RuntimeException ex) {
            logger.warn("Failed to load recommendation catalog for region={}", effectiveRegion, ex);
            return null;
        }
    }

    private DiscoveryContract.CostData estimateCandidateCost(RecommendationContract.Candidate candidate) {
        DataModel.Recipe recipe = candidate.recipe();
        if (recipe == null || recipe.ingredients() == null || recipe.ingredients().isEmpty()) {
            return new DiscoveryContract.CostData("UNKNOWN", null, null, "VND");
        }
        BigDecimal total = BigDecimal.ZERO;
        int matched = 0;
        for (DataModel.RecipeLine line : recipe.ingredients()) {
            RecommendationContract.IngredientData data = candidate.ingredients().get(line.ingredientKey());
            DataModel.Price price = data != null ? data.price() : null;
            if (price != null && price.amount() != null && price.basisQuantity() != null
                    && price.basisQuantity().compareTo(BigDecimal.ZERO) > 0 && line.quantity() != null) {
                BigDecimal unitPrice = price.amount().divide(price.basisQuantity(), 4, RoundingMode.HALF_UP);
                total = total.add(unitPrice.multiply(line.quantity()));
                matched++;
            }
        }
        if (matched == 0 || total.compareTo(BigDecimal.ZERO) <= 0) {
            return new DiscoveryContract.CostData("UNKNOWN", null, null, "VND");
        }
        BigDecimal servings = recipe.servings() != null && recipe.servings().compareTo(BigDecimal.ZERO) > 0
                ? recipe.servings()
                : BigDecimal.ONE;
        BigDecimal perServing = total.divide(servings, 0, RoundingMode.HALF_UP);
        BigDecimal min = perServing.multiply(BigDecimal.valueOf(0.85)).setScale(-3, RoundingMode.HALF_UP).max(BigDecimal.valueOf(1000));
        BigDecimal max = perServing.multiply(BigDecimal.valueOf(1.15)).setScale(-3, RoundingMode.HALF_UP).max(min);
        String status = matched == recipe.ingredients().size() ? "ESTIMATED" : "PARTIAL";
        return new DiscoveryContract.CostData(status, min, max, "VND");
    }

    private static String normalizeName(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("\\([^)]*\\)", " ")
                .trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private static String inferCuisineCategory(String nameVi, String categoryName) {
        String s = (Objects.toString(nameVi, "") + " " + Objects.toString(categoryName, "")).toLowerCase(Locale.ROOT);
        if (s.contains("phở") || s.contains("bún") || s.contains("mì") || s.contains("miến") || s.contains("cháo")) {
            return "NOODLE_SOUP";
        }
        if (s.contains("cơm") || s.contains("xôi")) {
            return "RICE_DISH";
        }
        if (s.contains("bánh") || s.contains("gỏi cuốn") || s.contains("nem")) {
            return "BANH_STREET_FOOD";
        }
        if (s.contains("canh") || s.contains("súp")) {
            return "HOME_COOKED_SOUP";
        }
        if (s.contains("nướng") || s.contains("chiên") || s.contains("rán")) {
            return "GRILLED_MEAT";
        }
        if (s.contains("xào") || s.contains("luộc") || s.contains("hấp") || s.contains("trộn")) {
            return "STIR_FRY";
        }
        return "BRAISED_DISH";
    }

    private static List<String> inferMealTypes(String nameVi, String cuisine) {
        String s = Objects.toString(nameVi, "").toLowerCase(Locale.ROOT);
        List<String> types = new ArrayList<>();
        if (s.contains("phở") || s.contains("bánh mì") || s.contains("bánh bao") || s.contains("xôi") || s.contains("cháo") || s.contains("sáng")) {
            types.add("BREAKFAST");
        }
        if (!"BANH_STREET_FOOD".equals(cuisine) || s.contains("bánh xèo") || s.contains("bánh cuốn")) {
            types.add("LUNCH");
            types.add("DINNER");
        }
        if ("BANH_STREET_FOOD".equals(cuisine) || s.contains("gỏi") || s.contains("bánh")) {
            types.add("SNACK");
        }
        if (types.isEmpty()) {
            types.add("LUNCH");
            types.add("DINNER");
        }
        return List.copyOf(types);
    }

    private static DiscoveryContract.DishSearchMeta buildSearchMeta(
            String nameVi,
            String cuisine,
            DiscoveryContract.DiscoveryIntent intent) {
        String clean = nameVi.replaceAll("\\([^)]*\\)", " ").trim().replaceAll("\\s+", " ");
        List<String> aliases = new ArrayList<>();
        aliases.add(clean.toLowerCase(Locale.ROOT));
        if ("HOME_COOKED_SOUP".equals(cuisine) || "STIR_FRY".equals(cuisine)) {
            aliases.add("cơm gia đình");
        }
        String query = "quán " + clean + " gần đây";
        String url = GOOGLE_MAPS_BASE + URLEncoder.encode(query, StandardCharsets.UTF_8).replace("+", "%20");
        return new DiscoveryContract.DishSearchMeta(clean, List.copyOf(aliases), intent, url);
    }
}
