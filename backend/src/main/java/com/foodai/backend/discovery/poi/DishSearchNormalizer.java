package com.foodai.backend.discovery.poi;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class DishSearchNormalizer {

    public record DishSearchResult(
            String dishName,
            String queryDish,
            String matchType,
            String cuisineCategory,
            List<String> familyTokens,
            Set<OverturePoi.CanonicalCategory> poiCategories,
            List<String> aliases) {}

    private static final Map<String, Set<OverturePoi.CanonicalCategory>> CUISINE_TO_POI = Map.of(
            "NOODLE_SOUP", Set.of(OverturePoi.CanonicalCategory.NOODLE_SHOP, OverturePoi.CanonicalCategory.RESTAURANT),
            "RICE_DISH", Set.of(OverturePoi.CanonicalCategory.RICE_SHOP, OverturePoi.CanonicalCategory.RESTAURANT),
            "BANH_STREET_FOOD", Set.of(OverturePoi.CanonicalCategory.STREET_FOOD, OverturePoi.CanonicalCategory.RESTAURANT),
            "BRAISED_DISH", Set.of(OverturePoi.CanonicalCategory.RESTAURANT),
            "GRILLED_MEAT", Set.of(OverturePoi.CanonicalCategory.RESTAURANT),
            "HOME_COOKED_SOUP", Set.of(OverturePoi.CanonicalCategory.RESTAURANT)
    );

    private static final Map<String, List<String>> FAMILY_TOKENS = Map.ofEntries(
            Map.entry("phở", List.of("phở", "pho")),
            Map.entry("bún", List.of("bún", "bun")),
            Map.entry("mì", List.of("mì", "mi")),
            Map.entry("cháo", List.of("cháo", "chao")),
            Map.entry("cơm", List.of("cơm", "com", "quán cơm", "quan com")),
            Map.entry("bánh", List.of("bánh", "banh")),
            Map.entry("xôi", List.of("xôi", "xoi")),
            Map.entry("gỏi", List.of("gỏi", "goi"))
    );

    private final List<Entry> entries = new ArrayList<>();
    private final PoiNormalizer normalizer;

    private record Entry(String name, String nameFolded, String queryDish,
                         List<String> aliases, List<String> aliasesFolded,
                         String matchType, String cuisineCategory,
                         List<String> familyTokens) {}

    public DishSearchNormalizer(PoiNormalizer normalizer) {
        this.normalizer = normalizer;
        loadMeta();
    }

    private void loadMeta() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("data/dish-search-meta.v1.json")) {
            if (is == null) return;
            JsonNode root = new ObjectMapper().readTree(new String(is.readAllBytes(), StandardCharsets.UTF_8));
            if (!root.path("entries").isArray()) return;
            for (JsonNode item : root.get("entries")) {
                String name = item.path("name").asText("");
                String queryDish = item.path("queryDish").asText(name);
                String cuisine = item.path("cuisineCategory").asText("");
                String matchType = item.path("matchType").asText("exact");

                List<String> aliases = new ArrayList<>();
                List<String> aliasesFolded = new ArrayList<>();
                if (item.path("aliases").isArray()) {
                    for (JsonNode a : item.get("aliases")) {
                        String alias = a.asText("");
                        if (!alias.isEmpty()) {
                            aliases.add(alias);
                            aliasesFolded.add(normalizer.foldVietnamese(alias));
                        }
                    }
                }

                List<String> entryFamilyTokens = new ArrayList<>();
                if (item.path("familyTokens").isArray()) {
                    for (JsonNode t : item.get("familyTokens")) {
                        String token = t.asText("");
                        if (!token.isEmpty()) entryFamilyTokens.add(token);
                    }
                }

                entries.add(new Entry(name, normalizer.foldVietnamese(name), queryDish,
                        aliases, aliasesFolded, matchType, cuisine, entryFamilyTokens));
            }
        } catch (Exception ignored) {}
    }

    public DishSearchResult normalize(String dishQuery) {
        if (dishQuery == null || dishQuery.isBlank()) return null;
        String folded = normalizer.foldVietnamese(dishQuery);

        Entry bestMatch = null;
        for (Entry e : entries) {
            if (e.nameFolded.equals(folded)) {
                bestMatch = e;
                break;
            }
        }
        if (bestMatch == null) {
            outer:
            for (Entry e : entries) {
                for (String af : e.aliasesFolded) {
                    if (af.equals(folded)) {
                        bestMatch = e;
                        break outer;
                    }
                }
            }
        }
        if (bestMatch == null) {
            for (Entry e : entries) {
                if (folded.contains(e.nameFolded) || e.nameFolded.contains(folded)) {
                    bestMatch = e;
                    break;
                }
            }
        }

        String cuisineCategory = bestMatch != null ? bestMatch.cuisineCategory : guessCuisineFromTokens(folded);
        String queryDish = bestMatch != null ? bestMatch.queryDish : dishQuery;
        String dishName = bestMatch != null ? bestMatch.name : dishQuery;
        String matchType = bestMatch != null ? bestMatch.matchType : "exact";

        List<String> familyTokens;
        if (bestMatch != null && !bestMatch.familyTokens.isEmpty()) {
            familyTokens = bestMatch.familyTokens;
        } else {
            familyTokens = extractFamilyTokens(queryDish);
            if (familyTokens.isEmpty()) {
                familyTokens = extractFamilyTokens(dishQuery);
            }
        }

        List<String> aliases = bestMatch != null ? bestMatch.aliases : List.of();

        Set<OverturePoi.CanonicalCategory> poiCategories = CUISINE_TO_POI.getOrDefault(
                cuisineCategory, Set.of(OverturePoi.CanonicalCategory.RESTAURANT));

        return new DishSearchResult(dishName, queryDish, matchType, cuisineCategory, familyTokens, poiCategories, aliases);
    }

    private List<String> extractFamilyTokens(String dishQuery) {
        String lower = dishQuery.toLowerCase(Locale.ROOT);
        List<String> tokens = new ArrayList<>();
        for (var entry : FAMILY_TOKENS.entrySet()) {
            if (lower.contains(entry.getKey())) {
                tokens.addAll(entry.getValue());
            }
        }
        return tokens;
    }

    private String guessCuisineFromTokens(String folded) {
        if (folded.contains("pho") || folded.contains("bun") || folded.contains("mi") || folded.contains("chao"))
            return "NOODLE_SOUP";
        if (folded.contains("com") || folded.contains("xoi")) return "RICE_DISH";
        if (folded.contains("banh")) return "BANH_STREET_FOOD";
        return "";
    }
}
