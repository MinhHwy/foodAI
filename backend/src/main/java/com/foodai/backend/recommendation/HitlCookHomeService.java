package com.foodai.backend.recommendation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.foodai.backend.nutrition.dto.DailyNutritionDto;
import com.foodai.backend.nutrition.service.DailyNutritionService;
import com.foodai.backend.repository.FoodRepository;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Read-only Cook-at-Home fallback service using the 30 existing workspace home-cooked
 * Vietnamese recipes (cook-home-recipes.v1.json) and 76 approved ingredient price estimates
 * (cook-home-prices.v1.json). Requires zero database schema changes and never fabricates
 * recipes, prices, or allergen safety claims.
 */
@Service
public class HitlCookHomeService {

    public static final String HANDOFF_VERSION = "COOK_HOME_DISH_V1";
    private static final String RECIPES_RESOURCE = "data/cook-home-recipes.v1.json";
    private static final String PRICES_RESOURCE = "data/cook-home-prices.v1.json";

    public record CatalogSummaryItem(
            long recipeId,
            String recipeKey,
            String title,
            String category,
            int servings,
            int ingredientCount,
            int stepCount,
            int pricedIngredientCount,
            String verificationStatus,
            String sourceName,
            boolean notKitchenTested,
            boolean allergenSafetyVerified
    ) {}

    public record DiscoveryRecipeSummary(
            long recipeId,
            String recipeKey,
            Long foodId,
            String title,
            int servings,
            boolean hasCompleteIngredients,
            String ingredientsSummary,
            String costStatus,
            BigDecimal perServingMinVnd,
            BigDecimal perServingMaxVnd
    ) {}

    public record CatalogResponse(
            String catalogVersion,
            String provenance,
            int yoloBaseFoodsCovered,
            int yoloBaseFoodsTotal,
            int homeCookedRecipesCount,
            String priceRegionDefault,
            List<CatalogSummaryItem> recipes,
            @JsonInclude(JsonInclude.Include.NON_NULL) DailyNutritionDto dailyNutrition
    ) {
        public CatalogResponse(
                String catalogVersion,
                String provenance,
                int yoloBaseFoodsCovered,
                int yoloBaseFoodsTotal,
                int homeCookedRecipesCount,
                String priceRegionDefault,
                List<CatalogSummaryItem> recipes) {
            this(catalogVersion, provenance, yoloBaseFoodsCovered, yoloBaseFoodsTotal,
                    homeCookedRecipesCount, priceRegionDefault, recipes, null);
        }
    }

    private record RecipeIngredientSpec(String ingredientKey, String nameVi, BigDecimal quantity, String unit, String state) {}

    private record RecipeSpec(
            long recipeId,
            String recipeKey,
            Long foodId,
            String title,
            String category,
            int servings,
            String verificationStatus,
            String sourceName,
            boolean notKitchenTested,
            boolean allergenSafetyVerified,
            List<String> steps,
            List<RecipeIngredientSpec> ingredients
    ) {}

    private record PriceSpec(
            String ingredientKey,
            String unit,
            BigDecimal basisQuantity,
            BigDecimal minimum,
            BigDecimal reference,
            BigDecimal maximum,
            String region,
            String verificationStatus
    ) {}

    private final FoodRepository foodRepository;
    private final DailyNutritionService dailyNutritionService;
    private final String catalogVersion;
    private final String provenance;
    private final int yoloBaseFoodsCovered;
    private final int yoloBaseFoodsTotal;
    private final String priceRegionDefault;
    private final Map<Long, RecipeSpec> recipesById;
    private final Map<String, PriceSpec> pricesByKey;

    public HitlCookHomeService(FoodRepository foodRepository, ObjectMapper objectMapper) {
        this(foodRepository, objectMapper, null);
    }

    @Autowired
    public HitlCookHomeService(
            FoodRepository foodRepository,
            ObjectMapper objectMapper,
            @Autowired(required = false) DailyNutritionService dailyNutritionService) {
        this.foodRepository = foodRepository;
        this.dailyNutritionService = dailyNutritionService;
        Map<String, PriceSpec> loadedPrices = new LinkedHashMap<>();
        String regionDef = "DN_PILOT";
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(PRICES_RESOURCE)) {
            if (in != null) {
                JsonNode root = objectMapper.readTree(in);
                regionDef = root.path("regionDefault").asText("DN_PILOT");
                for (JsonNode e : root.path("entries")) {
                    String key = e.path("ingredientKey").asText("");
                    if (key.isBlank()) continue;
                    BigDecimal min = decimalOrNull(e.get("minimum"));
                    BigDecimal ref = decimalOrNull(e.get("reference"));
                    BigDecimal max = decimalOrNull(e.get("maximum"));
                    BigDecimal basis = decimalOrNull(e.get("basisQuantity"));
                    if (basis == null || basis.compareTo(BigDecimal.ZERO) <= 0) continue;
                    loadedPrices.put(key, new PriceSpec(
                            key,
                            e.path("unit").asText("G").toUpperCase(Locale.ROOT),
                            basis,
                            min,
                            ref,
                            max,
                            e.path("region").asText(regionDef),
                            e.path("verificationStatus").asText("ESTIMATED")));
                }
            }
        } catch (Exception ignored) {
            // Keep empty price map if resource unreadable; prices stay UNKNOWN rather than zero.
        }
        this.pricesByKey = Map.copyOf(loadedPrices);
        this.priceRegionDefault = regionDef;

        Map<Long, RecipeSpec> loadedRecipes = new LinkedHashMap<>();
        String cVer = "COOK_HOME_EXISTING_WORKSPACE_V1";
        String prov = "";
        int covered = 0;
        int totalYolo = 20;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(RECIPES_RESOURCE)) {
            if (in != null) {
                JsonNode root = objectMapper.readTree(in);
                cVer = root.path("catalogVersion").asText(cVer);
                prov = root.path("provenance").asText("");
                covered = root.path("yoloBaseFoodsCovered").asInt(0);
                totalYolo = root.path("yoloBaseFoodsTotal").asInt(20);
                for (JsonNode r : root.path("recipes")) {
                    long rid = r.path("recipeId").asLong(-1);
                    if (rid <= 0) continue;
                    Long fid = r.hasNonNull("foodId") ? r.get("foodId").asLong() : null;
                    List<String> steps = new ArrayList<>();
                    for (JsonNode st : r.path("steps")) {
                        String txt = st.asText("").trim();
                        if (!txt.isEmpty()) steps.add(txt);
                    }
                    List<RecipeIngredientSpec> ings = new ArrayList<>();
                    for (JsonNode ing : r.path("ingredients")) {
                        BigDecimal qty = decimalOrNull(ing.get("quantity"));
                        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) continue;
                        ings.add(new RecipeIngredientSpec(
                                ing.path("ingredientKey").asText(""),
                                ing.path("nameVi").asText(""),
                                qty,
                                ing.path("unit").asText("G").toUpperCase(Locale.ROOT),
                                ing.path("state").asText("RAW")));
                    }
                    loadedRecipes.put(rid, new RecipeSpec(
                            rid,
                            r.path("recipeKey").asText(""),
                            fid,
                            r.path("title").asText(""),
                            r.path("category").asText("HOME_COOKED"),
                            Math.max(1, r.path("servings").asInt(2)),
                            r.path("verificationStatus").asText("ESTIMATED_EXISTING_DATASET"),
                            r.path("sourceName").asText(""),
                            r.path("notKitchenTested").asBoolean(true),
                            r.path("allergenSafetyVerified").asBoolean(false),
                            List.copyOf(steps),
                            List.copyOf(ings)));
                }
            }
        } catch (Exception ignored) {
            // Keep empty recipe map if resource unreadable.
        }
        this.catalogVersion = cVer;
        this.provenance = prov;
        this.yoloBaseFoodsCovered = covered;
        this.yoloBaseFoodsTotal = totalYolo;
        this.recipesById = Map.copyOf(loadedRecipes);
    }

    public CatalogResponse catalog() {
        return catalog(null, null);
    }

    public CatalogResponse catalog(Long userId, LocalDate date) {
        DailyNutritionDto daily = (dailyNutritionService != null && userId != null)
                ? dailyNutritionService.summarize(userId, date, "bữa cơm nấu tại nhà")
                : null;
        List<CatalogSummaryItem> items = new ArrayList<>();
        for (RecipeSpec r : recipesById.values()) {
            int priced = 0;
            for (RecipeIngredientSpec ing : r.ingredients()) {
                PriceSpec ps = pricesByKey.get(ing.ingredientKey());
                if (ps != null && ps.minimum() != null && ps.maximum() != null
                        && ps.unit().equalsIgnoreCase(ing.unit())) priced++;
            }
            items.add(new CatalogSummaryItem(
                    r.recipeId(), r.recipeKey(), r.title(), r.category(), r.servings(),
                    r.ingredients().size(), r.steps().size(), priced,
                    r.verificationStatus(), r.sourceName(), r.notKitchenTested(), r.allergenSafetyVerified()));
        }
        if (daily != null && ("TARGET_EXCEEDED".equals(daily.calorieBudgetState())
                || "NEAR_TARGET".equals(daily.calorieBudgetState()))) {
            items.sort(Comparator.comparingInt(HitlCookHomeService::lightRecipePriority)
                    .thenComparingLong(CatalogSummaryItem::recipeId));
        }
        return new CatalogResponse(
                catalogVersion, provenance, yoloBaseFoodsCovered, yoloBaseFoodsTotal,
                items.size(), priceRegionDefault, List.copyOf(items), daily);
    }

    public List<DiscoveryRecipeSummary> exportRecipesForDiscovery() {
        List<DiscoveryRecipeSummary> out = new ArrayList<>();
        for (RecipeSpec r : recipesById.values()) {
            if (r.title() == null || r.title().isBlank()) continue;
            List<String> ingTokens = new ArrayList<>();
            BigDecimal minTotal = BigDecimal.ZERO;
            BigDecimal maxTotal = BigDecimal.ZERO;
            int priced = 0;
            for (RecipeIngredientSpec ing : r.ingredients()) {
                if (ing.nameVi() != null && !ing.nameVi().isBlank()) {
                    ingTokens.add(ing.nameVi().trim());
                }
                if (ing.ingredientKey() != null && !ing.ingredientKey().isBlank()) {
                    ingTokens.add(ing.ingredientKey().trim().replace('_', ' '));
                }
                PriceSpec ps = pricesByKey.get(ing.ingredientKey());
                if (ps != null && ps.minimum() != null && ps.maximum() != null
                        && ps.basisQuantity() != null && ps.basisQuantity().compareTo(BigDecimal.ZERO) > 0
                        && ps.unit().equalsIgnoreCase(ing.unit()) && ing.quantity() != null) {
                    minTotal = minTotal.add(ps.minimum().multiply(ing.quantity())
                            .divide(ps.basisQuantity(), 2, RoundingMode.HALF_UP));
                    maxTotal = maxTotal.add(ps.maximum().multiply(ing.quantity())
                            .divide(ps.basisQuantity(), 2, RoundingMode.HALF_UP));
                    priced++;
                }
            }
            String costStatus = "UNKNOWN";
            BigDecimal perMin = null;
            BigDecimal perMax = null;
            if (priced > 0 && maxTotal.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal serv = BigDecimal.valueOf(Math.max(1, r.servings()));
                perMin = minTotal.divide(serv, 0, RoundingMode.HALF_UP)
                        .setScale(-3, RoundingMode.HALF_UP)
                        .max(BigDecimal.valueOf(1000));
                perMax = maxTotal.divide(serv, 0, RoundingMode.HALF_UP)
                        .setScale(-3, RoundingMode.HALF_UP)
                        .max(perMin);
                costStatus = (priced == r.ingredients().size()) ? "ESTIMATED" : "PARTIAL";
            }
            out.add(new DiscoveryRecipeSummary(
                    r.recipeId(),
                    r.recipeKey(),
                    r.foodId(),
                    r.title().trim(),
                    Math.max(1, r.servings()),
                    !r.ingredients().isEmpty(),
                    String.join(", ", ingTokens),
                    costStatus,
                    perMin,
                    perMax));
        }
        return List.copyOf(out);
    }

    private static int lightRecipePriority(CatalogSummaryItem item) {
        String cat = item.category() == null ? "" : item.category().toUpperCase(Locale.ROOT);
        String title = item.title() == null ? "" : item.title().toLowerCase(Locale.ROOT);
        if (cat.contains("VEGETABLE") || cat.contains("SOUP")
                || title.contains("luộc") || title.contains("canh") || title.contains("hấp") || title.contains("đậu phụ")) {
            return 0;
        }
        if (title.contains("chiên") || title.contains("rán") || title.contains("kho") || title.contains("ba chỉ")) {
            return 2;
        }
        return 1;
    }

    public CookHomeDishContract.Response dish(Long userId, CookHomeDishContract.Request request) {
        DailyNutritionDto daily = (dailyNutritionService != null && userId != null)
                ? dailyNutritionService.summarize(userId, request != null ? request.date() : null, "bữa cơm nấu tại nhà")
                : null;
        int people = request.effectivePeople();
        RecipeSpec recipe = null;
        if (request.recipeId() != null) {
            recipe = recipesById.get(request.recipeId());
            if (recipe == null) {
                throw new RecommendationController.Failure(404, "RECIPE_NOT_FOUND");
            }
        } else if (request.foodId() != null) {
            for (RecipeSpec candidate : recipesById.values()) {
                if (request.foodId().equals(candidate.foodId())) {
                    recipe = candidate;
                    break;
                }
            }
            if (recipe == null) {
                String foodName = foodRepository == null ? "Món ăn đã chọn"
                        : foodRepository.findById(request.foodId())
                                .map(f -> f.getNameVi() != null ? f.getNameVi() : f.getNameEn())
                                .orElse("Món ăn đã chọn");
                return new CookHomeDishContract.Response(
                        HANDOFF_VERSION,
                        request.foodId(),
                        null,
                        foodName,
                        people,
                        null,
                        List.of(),
                        new CookHomeDishContract.ShoppingSummary(0, new CookHomeDishContract.CostRange(null, null, "UNKNOWN"), 0),
                        List.of(),
                        List.of(
                                "RECIPE_UNAVAILABLE_FOR_BASE_FOOD",
                                "Hiện chưa có công thức nấu tại nhà được xác minh cho món " + foodName
                                        + " trong danh mục 20 món nhận diện YOLO. Bạn có thể chọn một trong "
                                        + recipesById.size() + " công thức món cơm gia đình có sẵn bên dưới hoặc tìm quán ăn gần đây."),
                        null,
                        daily);
            }
        }

        // Index user pantry by ingredientKey (same-unit match)
        Map<String, CookHomeDishContract.PantryItem> pantryByKey = new LinkedHashMap<>();
        for (CookHomeDishContract.PantryItem item : request.pantry()) {
            pantryByKey.put(item.ingredientKey(), item);
        }

        BigDecimal scale = BigDecimal.valueOf(people)
                .divide(BigDecimal.valueOf(recipe.servings()), 6, RoundingMode.HALF_UP);

        List<CookHomeDishContract.IngredientLine> ingredientLines = new ArrayList<>();
        int totalItemsToBuy = 0;
        int missingPriceCount = 0;
        BigDecimal totalLower = BigDecimal.ZERO;
        BigDecimal totalUpper = BigDecimal.ZERO;
        int pricedBoughtCount = 0;

        for (RecipeIngredientSpec ing : recipe.ingredients()) {
            BigDecimal required = ing.quantity().multiply(scale).setScale(2, RoundingMode.HALF_UP);
            BigDecimal inPantry = BigDecimal.ZERO;
            CookHomeDishContract.PantryItem pItem = pantryByKey.get(ing.ingredientKey());
            if (pItem != null && pItem.unit().equalsIgnoreCase(ing.unit())) {
                inPantry = pItem.quantity().min(required).setScale(2, RoundingMode.HALF_UP);
            }
            BigDecimal toBuy = required.subtract(inPantry).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            boolean needToBuy = toBuy.compareTo(BigDecimal.ZERO) > 0;
            if (needToBuy) totalItemsToBuy++;

            CookHomeDishContract.CostRange lineCost;
            PriceSpec ps = pricesByKey.get(ing.ingredientKey());
            if (!needToBuy) {
                lineCost = new CookHomeDishContract.CostRange(BigDecimal.ZERO, BigDecimal.ZERO, "ESTIMATED");
            } else if (ps != null && ps.minimum() != null && ps.maximum() != null
                    && ps.unit().equalsIgnoreCase(ing.unit())) {
                BigDecimal ratio = toBuy.divide(ps.basisQuantity(), 6, RoundingMode.HALF_UP);
                BigDecimal low = ps.minimum().multiply(ratio).setScale(0, RoundingMode.HALF_UP);
                BigDecimal high = ps.maximum().multiply(ratio).setScale(0, RoundingMode.HALF_UP);
                lineCost = new CookHomeDishContract.CostRange(low, high, "ESTIMATED");
                totalLower = totalLower.add(low);
                totalUpper = totalUpper.add(high);
                pricedBoughtCount++;
            } else {
                lineCost = new CookHomeDishContract.CostRange(null, null, "UNKNOWN");
                missingPriceCount++;
            }

            ingredientLines.add(new CookHomeDishContract.IngredientLine(
                    ing.ingredientKey(),
                    ing.nameVi(),
                    required,
                    ing.unit(),
                    inPantry,
                    toBuy,
                    lineCost));
        }

        CookHomeDishContract.CostRange totalCost;
        if (totalItemsToBuy == 0) {
            totalCost = new CookHomeDishContract.CostRange(BigDecimal.ZERO, BigDecimal.ZERO, "ESTIMATED");
        } else if (pricedBoughtCount == 0) {
            totalCost = new CookHomeDishContract.CostRange(null, null, "UNKNOWN");
        } else if (missingPriceCount > 0) {
            totalCost = new CookHomeDishContract.CostRange(totalLower, totalUpper, "PARTIAL");
        } else {
            totalCost = new CookHomeDishContract.CostRange(totalLower, totalUpper, "ESTIMATED");
        }

        List<CookHomeDishContract.Step> steps = new ArrayList<>();
        for (int i = 0; i < recipe.steps().size(); i++) {
            steps.add(new CookHomeDishContract.Step(i + 1, recipe.steps().get(i)));
        }

        List<String> notices = new ArrayList<>();
        notices.add("Chi phí nguyên liệu là giá ước tính tham khảo theo khu vực " + priceRegionDefault
                + " (VND), không phải báo giá cố định tại siêu thị/chợ.");
        if (recipe.notKitchenTested()) {
            notices.add("Công thức biên soạn từ bộ dữ liệu nội bộ FoodAI (chưa kiểm thử thực tế trên bếp).");
        }
        notices.add("Chưa xác minh an toàn dị ứng tự động cho công thức này; vui lòng kiểm tra từng nguyên liệu.");
        if (missingPriceCount > 0) {
            notices.add("Có " + missingPriceCount + " nguyên liệu chưa có dữ liệu giá tham khảo (hiển thị là Chưa có dữ liệu, không quy về 0 đ).");
        }

        return new CookHomeDishContract.Response(
                HANDOFF_VERSION,
                recipe.foodId(),
                recipe.recipeId(),
                recipe.title(),
                people,
                null,
                List.copyOf(ingredientLines),
                new CookHomeDishContract.ShoppingSummary(totalItemsToBuy, totalCost, missingPriceCount),
                List.copyOf(steps),
                List.copyOf(notices),
                null,
                daily);
    }

    public String adminPriceRegionDefault() {
        return priceRegionDefault;
    }

    public int adminIngredientPriceCount() {
        return pricesByKey.size();
    }

    /** Single-source-of-truth read-only recipe list for Admin workspace. */
    public List<Map<String, Object>> adminRecipesSnapshot() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (RecipeSpec r : recipesById.values()) {
            int priced = 0;
            List<Map<String, Object>> ings = new ArrayList<>();
            for (RecipeIngredientSpec ing : r.ingredients()) {
                PriceSpec ps = pricesByKey.get(ing.ingredientKey());
                boolean hasPrice = ps != null && ps.minimum() != null && ps.maximum() != null
                        && ps.unit().equalsIgnoreCase(ing.unit());
                if (hasPrice) priced++;
                Map<String, Object> ingMap = new LinkedHashMap<>();
                ingMap.put("ingredientKey", ing.ingredientKey());
                ingMap.put("nameVi", ing.nameVi());
                ingMap.put("quantity", ing.quantity());
                ingMap.put("unit", ing.unit());
                ingMap.put("state", ing.state());
                ingMap.put("hasReferencePrice", hasPrice);
                ings.add(ingMap);
            }
            List<Map<String, Object>> stepsList = new ArrayList<>();
            for (int i = 0; i < r.steps().size(); i++) {
                Map<String, Object> st = new LinkedHashMap<>();
                st.put("stepNumber", i + 1);
                st.put("instruction", r.steps().get(i));
                stepsList.add(st);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.recipeId());
            row.put("key", r.recipeKey());
            row.put("title", r.title());
            row.put("foodId", r.foodId());
            row.put("category", r.category());
            row.put("servings", r.servings());
            row.put("ingredientCount", r.ingredients().size());
            row.put("stepCount", r.steps().size());
            row.put("pricedIngredientCount", priced);
            row.put("status", "PUBLISHED");
            row.put("verificationStatus", r.verificationStatus());
            row.put("sourceName", r.sourceName());
            row.put("notKitchenTested", r.notKitchenTested());
            row.put("allergenSafetyVerified", r.allergenSafetyVerified());
            row.put("ingredients", List.copyOf(ings));
            row.put("steps", List.copyOf(stepsList));
            row.put("readOnly", true);
            row.put("dataOrigin", "RUNTIME_JSON_CATALOG");
            list.add(row);
        }
        return List.copyOf(list);
    }

    /** Single-source-of-truth read-only ingredient reference price list for Admin workspace. */
    public List<Map<String, Object>> adminIngredientPricesSnapshot() {
        List<Map<String, Object>> list = new ArrayList<>();
        long idx = 1;
        for (PriceSpec ps : pricesByKey.values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", idx++);
            row.put("priceType", "COOK_HOME_INGREDIENT");
            row.put("itemKey", ps.ingredientKey());
            row.put("nameVi", ps.ingredientKey().replace('_', ' '));
            row.put("region", ps.region());
            row.put("basisQuantity", ps.basisQuantity());
            row.put("unit", ps.unit());
            row.put("currency", "VND");
            row.put("lower", ps.minimum());
            row.put("reference", ps.reference());
            row.put("upper", ps.maximum());
            row.put("approvalStatus", "APPROVED");
            row.put("verificationStatus", ps.verificationStatus());
            row.put("readOnly", true);
            row.put("dataOrigin", "RUNTIME_JSON_CATALOG");
            list.add(row);
        }
        return List.copyOf(list);
    }

    private static BigDecimal decimalOrNull(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) return null;
        return node.decimalValue();
    }
}
