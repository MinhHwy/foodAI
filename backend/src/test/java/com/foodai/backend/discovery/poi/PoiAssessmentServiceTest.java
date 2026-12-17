package com.foodai.backend.discovery.poi;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Set;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PoiAssessmentServiceTest {

    private PoiAssessmentService service;

    @BeforeEach
    void setUp() {
        service = new PoiAssessmentService();
        service.loadConflicts(new PoiConflictData(Set.of(), Set.of(), Set.of(), Set.of(), Map.of()));
    }

    private OverturePoi validPoi() {
        OverturePoi poi = new OverturePoi();
        poi.setId(1L);
        poi.setOvertureId("test-001");
        poi.setName("Quán Phở Hà Nội");
        poi.setNameFolded("quan pho ha noi");
        poi.setCanonicalCategory(OverturePoi.CanonicalCategory.RESTAURANT);
        poi.setLatitude(new BigDecimal("16.05"));
        poi.setLongitude(new BigDecimal("108.20"));
        poi.setSourceAttribution(validAttribution());
        return poi;
    }

    @Test
    void validRecord_sourceBacked() {
        PoiAssessment result = service.assessRecord(validPoi());

        assertEquals(PoiAssessment.Tier.SOURCE_BACKED, result.getTier());
        assertEquals(PoiAssessment.AssessmentState.ASSESSED, result.getAssessmentState());
        assertEquals(PoiAssessmentService.POLICY_VERSION, result.getPolicyVersion());
        assertNotNull(result.getAssessedAt());
        assertTrue(result.getReasons().contains("IDENTITY_OK"));
        assertTrue(result.getReasons().contains("GEO_VALID"));
        assertTrue(result.getReasons().contains("CATEGORY_MAPPED"));
        assertTrue(result.getReasons().contains("ATTRIBUTION_OK"));
    }

    @Test
    void emptyName_rejected() {
        OverturePoi poi = validPoi();
        poi.setName("");

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
        assertTrue(result.getReasons().contains("NAME_EMPTY"));
    }

    @Test
    void nullName_rejected() {
        OverturePoi poi = validPoi();
        poi.setName(null);

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
    }

    @Test
    void outsideBbox_rejected() {
        OverturePoi poi = validPoi();
        poi.setLatitude(new BigDecimal("10.00"));

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
        assertTrue(result.getReasons().contains("GEO_OUT_OF_BBOX"));
    }

    @Test
    void unmappedCategory_hold() {
        OverturePoi poi = validPoi();
        poi.setCanonicalCategory(null);

        PoiAssessment result = service.assessRecord(poi);

        assertNull(result.getTier());
        assertEquals(PoiAssessment.AssessmentState.HOLD, result.getAssessmentState());
        assertTrue(result.getReasons().contains("CATEGORY_UNMAPPED"));
        assertTrue(result.getHoldReasons().contains("CATEGORY_UNMAPPED"));
    }

    @Test
    void missingAttribution_rejected() {
        OverturePoi poi = validPoi();
        poi.setSourceAttribution(null);

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
        assertTrue(result.getReasons().contains("ATTRIBUTION_INVALID"));
    }

    @Test
    void emptyObjectAttribution_rejected() {
        OverturePoi poi = validPoi();
        poi.setSourceAttribution("{}");

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
        assertTrue(result.getReasons().contains("ATTRIBUTION_INVALID"));
    }

    @Test
    void attributionMissingLicense_rejected() {
        OverturePoi poi = validPoi();
        poi.setSourceAttribution("[{\"dataset\":\"meta\"}]");

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.REJECTED, result.getTier());
        assertTrue(result.getReasons().contains("ATTRIBUTION_INVALID"));
    }

    @Test
    void genericName_softFlag() {
        OverturePoi poi = validPoi();
        poi.setName("ABC");

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.SOURCE_BACKED, result.getTier());
        assertNotNull(result.getSoftFlags());
        assertTrue(result.getSoftFlags().contains("GENERIC_NAME"));
    }

    @Test
    void lowConfidence_softFlag() {
        OverturePoi poi = validPoi();
        poi.setSourceConfidence(new BigDecimal("0.2"));

        PoiAssessment result = service.assessRecord(poi);

        assertEquals(PoiAssessment.Tier.SOURCE_BACKED, result.getTier());
        assertNotNull(result.getSoftFlags());
        assertTrue(result.getSoftFlags().contains("LOW_CONFIDENCE"));
    }

    @Test
    void duplicateSuspect_hold() {
        service = new PoiAssessmentService();
        service.loadConflicts(new PoiConflictData(Set.of("test-001"), Set.of(), Set.of(), Set.of(), Map.of()));
        OverturePoi poi = validPoi();

        PoiAssessment result = service.assessRecord(poi);

        assertNull(result.getTier());
        assertEquals(PoiAssessment.AssessmentState.HOLD, result.getAssessmentState());
        assertNotNull(result.getHoldReasons());
        assertTrue(result.getHoldReasons().contains("DUPLICATE_SUSPECT"));
    }

    @Test
    void spatialConflict_hold() {
        service = new PoiAssessmentService();
        service.loadConflicts(new PoiConflictData(Set.of(), Set.of("test-001"), Set.of(), Set.of(), Map.of()));
        OverturePoi poi = validPoi();

        PoiAssessment result = service.assessRecord(poi);

        assertNull(result.getTier());
        assertEquals(PoiAssessment.AssessmentState.HOLD, result.getAssessmentState());
        assertNotNull(result.getHoldReasons());
        assertTrue(result.getHoldReasons().contains("SPATIAL_CONFLICT"));
    }

    @Test
    void conflictDataNotLoaded_throws() {
        PoiAssessmentService freshService = new PoiAssessmentService();

        assertThrows(IllegalStateException.class, () ->
                freshService.assessRecord(validPoi()));
    }

    @Test
    void policyVersion_alwaysSet() {
        PoiAssessment result = service.assessRecord(validPoi());
        assertEquals("POI_QA_V1", result.getPolicyVersion());
    }

    @Test
    void isAttributionValid_contractObject() {
        assertTrue(PoiAssessmentService.isAttributionValid(validAttribution()));
    }

    static String validAttribution() {
        return PoiAttributionCodec.fromRawSources(new tools.jackson.databind.ObjectMapper().readTree("""
                [{"dataset":"meta","license":"CDLA-Permissive-2.0","record_id":"source-123",
                  "property":"","update_time":"2026-11-02T00:00:00Z"}]
                """));
    }

    @Test
    void isAttributionValid_emptyObject() {
        assertFalse(PoiAssessmentService.isAttributionValid("{}"));
    }

    @Test
    void isAttributionValid_nullString() {
        assertFalse(PoiAssessmentService.isAttributionValid("null"));
    }

    @Test
    void isAttributionValid_notArray() {
        assertFalse(PoiAssessmentService.isAttributionValid("{\"dataset\":\"meta\"}"));
    }
}
