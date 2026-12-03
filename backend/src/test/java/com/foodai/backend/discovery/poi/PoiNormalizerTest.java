package com.foodai.backend.discovery.poi;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class PoiNormalizerTest {

    private final PoiNormalizer normalizer = new PoiNormalizer();

    @Test
    void foldVietnamese_phoBaNam() {
        assertEquals("pho ba nam", normalizer.foldVietnamese("Phở Bà Năm"));
    }

    @Test
    void foldVietnamese_daNang() {
        assertEquals("da nang", normalizer.foldVietnamese("Đà Nẵng"));
    }

    @Test
    void foldVietnamese_stripsParenthetical() {
        assertEquals("quan pho ba nam", normalizer.foldVietnamese("Quán Phở Bà Năm (Hải Châu)"));
    }

    @Test
    void foldVietnamese_collapsesWhitespace() {
        assertEquals("a b c", normalizer.foldVietnamese("  a   b   c  "));
    }

    @Test
    void foldVietnamese_null() {
        assertEquals("", normalizer.foldVietnamese(null));
    }

    @Test
    void foldVietnamese_empty() {
        assertEquals("", normalizer.foldVietnamese(""));
    }

    @Test
    void mapCategory_fastFood() {
        assertEquals(OverturePoi.CanonicalCategory.FAST_FOOD,
                normalizer.mapCategory(List.of("fast_food")));
    }

    @Test
    void mapCategory_fastFoodRestaurant() {
        assertEquals(OverturePoi.CanonicalCategory.FAST_FOOD,
                normalizer.mapCategory(List.of("fast_food_restaurant")));
    }

    @Test
    void mapCategory_restaurant() {
        assertEquals(OverturePoi.CanonicalCategory.RESTAURANT,
                normalizer.mapCategory(List.of("restaurant")));
    }

    @Test
    void mapCategory_cafe() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("cafe")));
    }

    @Test
    void mapCategory_teaRoom() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("tea_room")));
    }

    @Test
    void mapCategory_coffeeShop() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("coffee_shop")));
    }

    @Test
    void mapCategory_internetCafe() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("internet_cafe")));
    }

    @Test
    void mapCategory_firstMatchWins() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("cafe", "restaurant")));
    }

    @Test
    void mapCategory_hierarchyCafeNotMaskedByFoodAndDrink() {
        assertEquals(OverturePoi.CanonicalCategory.CAFE,
                normalizer.mapCategory(List.of("cafe", "casual_eatery", "food_and_drink")));
    }

    @Test
    void mapCategory_restaurantSuffixFallback() {
        assertEquals(OverturePoi.CanonicalCategory.RESTAURANT,
                normalizer.mapCategory(List.of("vietnamese_restaurant")));
    }

    @Test
    void mapCategory_chickenRestaurantFallback() {
        assertEquals(OverturePoi.CanonicalCategory.RESTAURANT,
                normalizer.mapCategory(List.of("chicken_restaurant")));
    }

    @Test
    void mapCategory_unknownReturnsNull() {
        assertNull(normalizer.mapCategory(List.of("unknown_type")));
    }

    @Test
    void mapCategory_nullReturnsNull() {
        assertNull(normalizer.mapCategory(null));
    }

    @Test
    void mapCategory_emptyReturnsNull() {
        assertNull(normalizer.mapCategory(List.of()));
    }

    @Test
    void sanitizeUrl_validHttps() {
        assertEquals("https://ok.com", normalizer.sanitizeUrl("https://ok.com"));
    }

    @Test
    void sanitizeUrl_validHttp() {
        assertEquals("http://ok.com", normalizer.sanitizeUrl("http://ok.com"));
    }

    @Test
    void sanitizeUrl_ftpReturnsNull() {
        assertNull(normalizer.sanitizeUrl("ftp://bad.com"));
    }

    @Test
    void sanitizeUrl_nullReturnsNull() {
        assertNull(normalizer.sanitizeUrl(null));
    }

    @Test
    void sanitizeUrl_blankReturnsNull() {
        assertNull(normalizer.sanitizeUrl("  "));
    }

    @Test
    void sanitizeUrl_malformedReturnsNull() {
        assertNull(normalizer.sanitizeUrl("not a url at all :::"));
    }

    @Test
    void sanitizeText_escapesHtml() {
        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;",
                normalizer.sanitizeText("<script>alert(1)</script>"));
    }

    @Test
    void sanitizeText_escapesAmpersand() {
        assertEquals("a &amp; b", normalizer.sanitizeText("a & b"));
    }

    @Test
    void sanitizeText_nullReturnsNull() {
        assertNull(normalizer.sanitizeText(null));
    }
}
