package com.foodai.backend.discovery.poi;

import java.net.URI;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class PoiNormalizer {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern PARENTHETICAL = Pattern.compile("\\([^)]*\\)");

    private static final Map<String, OverturePoi.CanonicalCategory> CATEGORY_MAP = Map.ofEntries(
            Map.entry("restaurant", OverturePoi.CanonicalCategory.RESTAURANT),
            Map.entry("casual_eatery", OverturePoi.CanonicalCategory.RESTAURANT),
            Map.entry("cafe", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("coffee_shop", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("tea_house", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("tea_room", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("internet_cafe", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("bubble_tea_shop", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("hong_kong_style_cafe", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("non_alcoholic_beverage_venue", OverturePoi.CanonicalCategory.CAFE),
            Map.entry("fast_food", OverturePoi.CanonicalCategory.FAST_FOOD),
            Map.entry("fast_food_restaurant", OverturePoi.CanonicalCategory.FAST_FOOD),
            Map.entry("food_court", OverturePoi.CanonicalCategory.FOOD_COURT),
            Map.entry("noodle_shop", OverturePoi.CanonicalCategory.NOODLE_SHOP),
            Map.entry("rice_shop", OverturePoi.CanonicalCategory.RICE_SHOP),
            Map.entry("street_food", OverturePoi.CanonicalCategory.STREET_FOOD),
            Map.entry("grocery_market", OverturePoi.CanonicalCategory.GROCERY_MARKET)
    );

    public String foldVietnamese(String input) {
        if (input == null || input.isEmpty()) return "";
        String stripped = PARENTHETICAL.matcher(input).replaceAll(" ");
        String nfc = Normalizer.normalize(stripped, Normalizer.Form.NFC);
        String nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD);
        String noMarks = COMBINING_MARKS.matcher(nfd).replaceAll("");
        String dResolved = noMarks.replace('đ', 'd').replace('Đ', 'D');
        String lower = dResolved.toLowerCase(Locale.ROOT);
        return WHITESPACE.matcher(lower).replaceAll(" ").trim();
    }

    public OverturePoi.CanonicalCategory mapCategory(List<String> rawCategories) {
        if (rawCategories == null || rawCategories.isEmpty()) return null;
        for (String raw : rawCategories) {
            if (raw == null) continue;
            OverturePoi.CanonicalCategory mapped = CATEGORY_MAP.get(raw.toLowerCase(Locale.ROOT).trim());
            if (mapped != null) return mapped;
        }
        for (String raw : rawCategories) {
            if (raw == null) continue;
            String key = raw.toLowerCase(Locale.ROOT).trim();
            if (key.endsWith("_restaurant")) {
                return OverturePoi.CanonicalCategory.RESTAURANT;
            }
        }
        return null;
    }

    public String sanitizeUrl(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null) return null;
            scheme = scheme.toLowerCase(Locale.ROOT);
            if ("http".equals(scheme) || "https".equals(scheme)) {
                if (uri.getHost() == null || uri.getHost().isBlank()) return null;
                return url.trim();
            }
            return null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public String sanitizeText(String text) {
        if (text == null) return null;
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
