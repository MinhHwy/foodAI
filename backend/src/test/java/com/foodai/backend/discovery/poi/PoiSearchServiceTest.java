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
}
