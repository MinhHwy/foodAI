package com.foodai.backend.discovery.poi;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.foodai.backend.common.error.ApiException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PoiSearchServiceTest {

    // Candidate retrieval is Track A's boundary. These fixtures test service semantics,
    // independently of repository method names; SQL filtering needs Track C integration tests.
    private void candidates(List<OverturePoi> rows) {
        poiRepository = mock(OverturePoiRepository.class, invocation -> {
            if (invocation.getMethod().getName().startsWith("findAssessed")
                    && List.class.isAssignableFrom(invocation.getMethod().getReturnType())) return rows;
            if (invocation.getMethod().getName().equals("countByProviderId")) return (long) rows.size();
            return RETURNS_DEFAULTS.answer(invocation);
        });
        searchService = new PoiSearchService(poiRepository, normalizer, dishNormalizer);
    }

    private OverturePoi named(long id, String name, String confidence) {
        return poi(id, name, normalizer.foldVietnamese(name), new BigDecimal("16.05"),
                new BigDecimal("108.20"), new BigDecimal(confidence));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Phở bò,Phở bò,NAME_MATCH", "pho bo,Phở bò,NAME_MATCH",
            "Bánh cuốn,banh cuon,NAME_MATCH", "Cháo đậu đỏ azuki,chao dau do azuki,NAME_MATCH",
            "Phở bò,Phở gà,FAMILY_MATCH", "Phở bò,Quán phở gà,FAMILY_MATCH",
            "Phở bò,Photography Cafe,CATEGORY_MATCH", "Bún bò,Bungalow,CATEGORY_MATCH",
            "Cơm tấm,Computer Cafe,CATEGORY_MATCH", "Phở bò,Quán ăn An,CATEGORY_MATCH"
    })
    void semanticCasebook(String dish, String placeName, String expectedType) {
        candidates(List.of(named(1, placeName, "0.9")));
        var result = searchService.search(null, null, null, dish, null, null, 2000, false, null, 20);
        assertEquals(1, result.places().size());
        var match = result.places().getFirst();
        assertEquals(expectedType, match.matchType());
        if (expectedType.equals("NAME_MATCH")) assertTrue(match.textRelevance() <= 2);
        if (expectedType.equals("FAMILY_MATCH")) assertTrue(match.textRelevance() >= 3 && match.textRelevance() <= 4);
        if (expectedType.equals("CATEGORY_MATCH")) {
            assertEquals(5, match.textRelevance());
            assertNotNull(match.matchDisclaimer());
            assertFalse(match.matchDisclaimer().isBlank());
        }
    }

    @Test void dishSearchDoesNotInventResultsForAnUnrelatedCategory() {
        var unrelated = named(1, "Siêu thị An", "0.9");
        unrelated.setCanonicalCategory(OverturePoi.CanonicalCategory.GROCERY_MARKET);
        candidates(List.of(unrelated));
        var result = searchService.search(null, null, null, "Phở bò", null, null, 2000, false, null, 20);
        assertTrue(result.places().isEmpty());
        assertFalse(result.hasMore());
        assertNull(result.nextCursor());
    }

    @Test void everyMetadataAliasHasTheSameCanonicalQueryAndCategory() throws Exception {
        try (var stream = getClass().getResourceAsStream("/data/dish-search-meta.v1.json")) {
            assertNotNull(stream);
            var root = new tools.jackson.databind.ObjectMapper().readTree(
                    new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            int aliasesChecked = 0;
            for (var entry : root.path("entries")) {
                var expected = dishNormalizer.normalize(entry.path("name").asText());
                for (var alias : entry.path("aliases")) {
                    var actual = dishNormalizer.normalize(alias.asText());
                    assertEquals(expected.queryDish(), actual.queryDish(), alias.asText());
                    assertEquals(expected.cuisineCategory(), actual.cuisineCategory(), alias.asText());
                    aliasesChecked++;
                }
            }
            assertTrue(aliasesChecked > 0, "Casebook must exercise sourced aliases");
        }
    }

    @Test void dishRankingIsStableAcrossCandidateOrderAndEveryCursorPage() {
        var rows = List.of(named(5, "Quán ăn", "0.99"), named(4, "Phở gà", "0.99"),
                named(3, "Phở bò", "0.80"), named(2, "Phở bò", "0.95"), named(1, "Phở bò", "0.95"));
        candidates(rows);
        var whole = searchService.search(null, null, null, "Phở bò", null, null, 2000, false, null, 20);
        var expected = List.of(1L, 2L, 3L, 4L, 5L);
        assertEquals(expected, whole.places().stream().map(p -> p.poi().getId()).toList());
        var reversed = new java.util.ArrayList<>(rows);
        java.util.Collections.reverse(reversed);
        candidates(reversed);
        var walked = new java.util.ArrayList<Long>();
        String cursor = null;
        int pages = 0;
        do {
            assertTrue(++pages <= rows.size(), "Cursor must terminate");
            var page = searchService.search(null, null, null, "Phở bò", null, null, 2000, false, cursor, 2);
            walked.addAll(page.places().stream().map(p -> p.poi().getId()).toList());
            assertEquals(5, page.totalApprox());
            assertEquals(page.hasMore(), page.nextCursor() != null);
            cursor = page.nextCursor();
        } while (cursor != null);
        assertEquals(expected, walked);
        assertEquals(walked.size(), new java.util.HashSet<>(walked).size());
    }

    @Test void distancePrecedesConfidenceWithinTheSameDishTier() {
        var near = named(2, "Phở bò", "0.5");
        var far = named(1, "Phở bò", "0.99");
        far.setLatitude(new BigDecimal("16.06"));
        candidates(List.of(far, near));
        var result = searchService.search(null, null, null, "Phở bò", 16.05, 108.20, 5000, true, null, 20);
        assertEquals(List.of(2L, 1L), result.places().stream().map(p -> p.poi().getId()).toList());
    }

    private OverturePoiRepository poiRepository;
    private PoiNormalizer normalizer;
    private DishSearchNormalizer dishNormalizer;
    private PoiSearchService searchService;

    @BeforeEach
    void setUp() {
        poiRepository = mock(OverturePoiRepository.class);
        normalizer = new PoiNormalizer();
        dishNormalizer = new DishSearchNormalizer(normalizer);
        searchService = new PoiSearchService(poiRepository, normalizer, dishNormalizer);
    }

    private OverturePoi poi(long id, String name, String nameFolded, BigDecimal lat, BigDecimal lon, BigDecimal confidence) {
        OverturePoi p = new OverturePoi();
        p.setId(id);
        p.setName(name);
        p.setNameFolded(nameFolded);
        p.setLatitude(lat);
        p.setLongitude(lon);
        p.setSourceConfidence(confidence);
        p.setCanonicalCategory(OverturePoi.CanonicalCategory.RESTAURANT);
        p.setOvertureId("ov-" + id);
        return p;
    }

    @Test
    void prefixMatchRankedAboveContains() {
        OverturePoi phoBO = poi(1, "Phở Bò", "pho bo",
                new BigDecimal("16.05"), new BigDecimal("108.20"), new BigDecimal("0.9"));
        OverturePoi miPho = poi(2, "Mì Phở", "mi pho",
                new BigDecimal("16.05"), new BigDecimal("108.20"), new BigDecimal("0.9"));

        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(phoBO, miPho));
        when(poiRepository.findAssessedByNameFolded(isNull(), eq("pho"))).thenReturn(List.of(phoBO, miPho));
        when(poiRepository.countAssessed(any())).thenReturn(2L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);

        PoiSearchService.SearchResult result = searchService.search(
                "pho", null, null, null, 2000, false, null, 20);

        assertEquals(2, result.places().size());
        assertEquals(1L, result.places().get(0).poi().getId());
        assertEquals(2L, result.places().get(1).poi().getId());
        assertEquals(1, result.places().get(0).textRelevance());
        assertEquals(2, result.places().get(1).textRelevance());
    }

    @Test
    void noResults_emptyList() {
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of());
        when(poiRepository.countAssessed(any())).thenReturn(0L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(1L);

        PoiSearchService.SearchResult result = searchService.search(
                "xyz", null, null, null, 2000, false, null, 20);

        assertTrue(result.places().isEmpty());
        assertFalse(result.hasMore());
        assertNull(result.nextCursor());
    }

    @Test
    void limitEnforced() {
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(
                poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null),
                poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null),
                poi(3, "C", "c", new BigDecimal("16.05"), new BigDecimal("108.20"), null)
        ));
        when(poiRepository.countAssessed(any())).thenReturn(3L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(3L);

        PoiSearchService.SearchResult result = searchService.search(
                null, null, null, null, 2000, false, null, 2);

        assertEquals(2, result.places().size());
        assertTrue(result.hasMore());
        assertNotNull(result.nextCursor());
    }

    @Test
    void pagination_nextPage() {
        OverturePoi p1 = poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi p2 = poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi p3 = poi(3, "C", "c", new BigDecimal("16.05"), new BigDecimal("108.20"), null);

        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(p1, p2, p3));
        when(poiRepository.countAssessed(any())).thenReturn(3L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(3L);

        PoiSearchService.SearchResult page1 = searchService.search(
                null, null, null, null, 2000, false, null, 2);
        assertEquals(2, page1.places().size());
        assertEquals(1L, page1.places().get(0).poi().getId());

        PoiSearchService.SearchResult page2 = searchService.search(
                null, null, null, null, 2000, false, page1.nextCursor(), 2);
        assertEquals(1, page2.places().size());
        assertEquals(3L, page2.places().get(0).poi().getId());
        assertFalse(page2.hasMore());
    }

    @Test
    void staleCursor_throws() {
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of());
        when(poiRepository.countAssessed(any())).thenReturn(0L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(99L);

        String fakeCursor = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("0||0.9|1|dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        assertThrows(PoiPlacesException.class, () ->
                searchService.search(null, null, null, null, 2000, false, fakeCursor, 20));
    }

    @Test
    void distanceSort_withConsent() {
        OverturePoi near = poi(1, "Near", "near",
                new BigDecimal("16.050"), new BigDecimal("108.200"), null);
        OverturePoi far = poi(2, "Far", "far",
                new BigDecimal("16.060"), new BigDecimal("108.200"), null);

        when(poiRepository.findAssessedInBoundingBox(any(), any(), any(), any(), any()))
                .thenReturn(List.of(near, far));
        when(poiRepository.countAssessed(any())).thenReturn(2L);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);

        PoiSearchService.SearchResult result = searchService.search(
                null, null, 16.050, 108.200, 5000, true, null, 20);

        assertEquals(2, result.places().size());
        assertTrue(result.places().get(0).distanceMeters() <= result.places().get(1).distanceMeters());
    }

    @Test
    void haversine_knownDistance() {
        double d = PoiSearchService.haversine(16.05, 108.20, 16.06, 108.20);
        assertTrue(d > 1000 && d < 1200);
    }

    @Test
    void textRelevance_exact() {
        assertEquals(0, searchService.computeTextRelevance("pho bo", "pho bo"));
    }

    @Test
    void textRelevance_prefix() {
        assertEquals(1, searchService.computeTextRelevance("pho bo ha noi", "pho bo"));
    }

    @Test
    void textRelevance_contains() {
        assertEquals(2, searchService.computeTextRelevance("mi pho bo", "pho bo"));
    }

    @Test
    void textRelevance_noMatch() {
        assertEquals(-1, searchService.computeTextRelevance("bun cha", "pho"));
    }

    @Test
    void textRelevance_nullQuery() {
        assertEquals(0, searchService.computeTextRelevance("anything", null));
    }

    @Test void unavailableDatasetIs503NotAnEmptySearch() {
        var ex = assertThrows(PoiPlacesException.class, () ->
                searchService.search(null, null, null, null, 2000, false, null, 20));
        assertEquals(503, ex.getStatus().value());
        assertEquals("PROVIDER_UNAVAILABLE", ex.getCode());
    }

    @Test void areaIsFoldedAndCountsOnlyMatchingPublishedCandidates() {
        OverturePoi a = poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi b = poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        a.setAreaLabel("Hải Châu"); b.setAreaLabel("Sơn Trà");
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(a, b));
        var result = searchService.search(null, null, "hai chau", null, null, 2000, false, null, 20);
        assertEquals(List.of(1L), result.places().stream().map(p -> p.poi().getId()).toList());
        assertEquals(1L, result.totalApprox());
    }

    @Test void sameCountContentChangeInvalidatesCursor() {
        OverturePoi a = poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi b = poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(a, b));
        var first = searchService.search(null, null, null, null, 2000, false, null, 1);
        b.setSourceConfidence(new BigDecimal("0.99"));
        searchService.invalidateSnapshotCache();
        var ex = assertThrows(PoiPlacesException.class, () -> searchService.search(
                null, null, null, null, 2000, false, first.nextCursor(), 1));
        assertEquals("STALE_CURSOR", ex.getCode());
    }

    @Test void cursorCannotSilentlyRestartAfterChangingFilters() {
        OverturePoi a = poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi b = poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(a, b));
        var first = searchService.search(null, null, null, null, 2000, false, null, 1);
        var ex = assertThrows(PoiPlacesException.class, () -> searchService.search(
                "B", null, null, null, 2000, false, first.nextCursor(), 1));
        assertEquals("STALE_CURSOR", ex.getCode());
    }

    @Test void absentCursorAnchorDoesNotReplayFirstPage() {
        OverturePoi a = poi(1, "A", "a", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        OverturePoi b = poi(2, "B", "b", new BigDecimal("16.05"), new BigDecimal("108.20"), null);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(a, b));
        var first = searchService.search(null, null, null, null, 2000, false, null, 1);
        String tuple = new String(java.util.Base64.getUrlDecoder().decode(first.nextCursor()), java.nio.charset.StandardCharsets.UTF_8);
        String missingAnchor = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                tuple.replace("|1|", "|999|").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var ex = assertThrows(PoiPlacesException.class, () -> searchService.search(
                null, null, null, null, 2000, false, missingAnchor, 1));
        assertEquals("STALE_CURSOR", ex.getCode());
    }

    @Test void malformedCursorFailsClosed() {
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(1L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of());
        var ex = assertThrows(PoiPlacesException.class, () -> searchService.search(
                null, null, null, null, 2000, false, "%%%", 20));
        assertEquals("INVALID_FILTER", ex.getCode());
    }

    @Test void legacyEightDigitSnapshotCursorIsStaleRatherThanAnInvalidFilter() {
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(1L);
        String cursor = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                "0|||1|deadbeef".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var ex = assertThrows(PoiPlacesException.class, () -> searchService.search(
                null, null, null, null, 2000, false, cursor, 20));
        assertEquals("STALE_CURSOR", ex.getCode());
    }

    @Test void completeMultiPageWalkHasNoMissingOrDuplicateIds() {
        List<OverturePoi> rows = new java.util.ArrayList<>();
        for (long id = 43; id > 0; id--) rows.add(poi(id, "Cafe", "cafe",
                new BigDecimal("16.05"), new BigDecimal("108.20"), new BigDecimal("0.9")));
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(43L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(rows);
        when(poiRepository.findAssessedByNameFolded(isNull(), eq("cafe"))).thenReturn(rows);
        List<Long> ids = new java.util.ArrayList<>();
        String cursor = null;
        do {
            var page = searchService.search("cafe", null, null, null, 2000, false, cursor, 20);
            ids.addAll(page.places().stream().map(p -> p.poi().getId()).toList());
            assertEquals(43, page.totalApprox());
            cursor = page.nextCursor();
        } while (cursor != null);
        assertEquals(java.util.stream.LongStream.rangeClosed(1, 43).boxed().toList(), ids);
    }

    @Test void dishOnlySearchRetrievesCrossCategoryNameAndFamilyMatches() {
        var exact = named(1, "Phở bò An", "0.9");
        var family = named(2, "Phở gà An", "0.8");
        exact.setCanonicalCategory(OverturePoi.CanonicalCategory.CAFE);
        family.setCanonicalCategory(OverturePoi.CanonicalCategory.CAFE);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(2L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(exact, family));
        when(poiRepository.findAssessedByCategories(any())).thenReturn(List.of());
        when(poiRepository.findAssessedByNameFolded(isNull(), eq("pho bo"))).thenReturn(List.of(exact));
        when(poiRepository.findAssessedByNameFolded(isNull(), eq("pho"))).thenReturn(List.of(exact, family));
        var result = searchService.search(null, null, null, "Phở bò", null, null, 2000, false, null, 20);
        assertEquals(List.of(1L, 2L), result.places().stream().map(p -> p.poi().getId()).toList());
        assertEquals(List.of("NAME_MATCH", "FAMILY_MATCH"),
                result.places().stream().map(PoiSearchService.ScoredPoi::matchType).toList());
        verify(poiRepository).findAssessedByNameFolded(isNull(), eq("pho"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Thịt kho trứng,Thịt kho An", "Thịt kho trứng,Cơm phần An",
            "Canh cà chua đậu phụ,Cơm nhà An", "Thăn heo rim gừng,Heo rim An",
            "Cá chép om cà chua,Cá chép om An", "Cải mèo luộc,Cơm phần An"})
    void enrichedFamilyPhrasesKeepHonestFamilyTier(String dish, String name) {
        candidates(List.of(named(1, name, "0.9")));
        var result = searchService.search(null, null, null, dish, null, null, 2000, false, null, 20);
        assertEquals(1, result.places().size());
        assertEquals("FAMILY_MATCH", result.places().getFirst().matchType());
        assertEquals(3, result.places().getFirst().textRelevance());
        assertNotNull(result.places().getFirst().matchDisclaimer());
    }

    @Test void explicitCategoryPreventsUnrestrictedDishNameUnion() {
        var cafe = named(1, "Phở bò An", "0.9");
        cafe.setCanonicalCategory(OverturePoi.CanonicalCategory.CAFE);
        when(poiRepository.countByProviderId("overture-dn")).thenReturn(1L);
        when(poiRepository.findAssessedByCategory(any())).thenReturn(List.of(cafe));
        when(poiRepository.findAssessedByCategories(java.util.Set.of(OverturePoi.CanonicalCategory.CAFE)))
                .thenReturn(List.of(cafe));
        var result = searchService.search(null, OverturePoi.CanonicalCategory.CAFE, null,
                "Phở bò", null, null, 2000, false, null, 20);
        assertEquals(List.of(1L), result.places().stream().map(p -> p.poi().getId()).toList());
        verify(poiRepository, never()).findAssessedByNameFolded(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Cải mèo luộc,Cơm gia đình", "Ba chỉ kho dứa,Cơm niêu",
            "Canh rau dền nấu tôm,Cơm gia đình"})
    void similarRepresentativeQueryIsFamilyNotOriginalDishName(String dish, String place) {
        candidates(List.of(named(1, place, "0.9")));
        var result = searchService.search(null, null, null, dish, null, null, 2000, false, null, 20);
        assertEquals(1, result.places().size());
        assertEquals("FAMILY_MATCH", result.places().getFirst().matchType());
        assertEquals(3, result.places().getFirst().textRelevance());
        assertNotNull(result.places().getFirst().matchDisclaimer());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Thịt kho trứng", "Canh cà chua đậu phụ", "Cải mèo luộc"})
    void homeDishesExcludeUnrelatedRestaurantsAndKeepEmptySemantics(String dish) {
        var steak = named(1, "Prime Steakhouse", "0.99");
        steak.setRawCategories("[\"steakhouse\",\"restaurant\"]");
        var sushi = named(2, "Sushi", "0.99");
        sushi.setRawCategories("[\"japanese_restaurant\",\"sushi_restaurant\"]");
        candidates(List.of(steak, sushi, named(3, "Generic Restaurant", "0.99")));
        var result = searchService.search(null, null, null, dish, null, null, 2000, false, null, 20);
        assertTrue(result.places().isEmpty());
        assertEquals(0, result.totalApprox());
        assertFalse(result.hasMore());
        assertNull(result.nextCursor());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Thịt kho trứng", "Canh cà chua đậu phụ"})
    void vietnameseCuisineIsIndirectEvidenceWithDisclaimer(String dish) {
        var vietnamese = named(1, "An", "0.8");
        vietnamese.setRawCategories("[\"vietnamese_restaurant\"]");
        candidates(List.of(vietnamese));
        var result = searchService.search(null, null, null, dish, null, null, 2000, false, null, 20);
        assertEquals(1, result.places().size());
        var match = result.places().getFirst();
        assertEquals("FAMILY_MATCH", match.matchType());
        assertEquals(4, match.textRelevance());
        assertTrue(match.matchDisclaimer().contains("chưa xác minh"));
        assertEquals(OverturePoi.MenuEvidence.NONE, match.poi().getMenuEvidence());
    }
}
