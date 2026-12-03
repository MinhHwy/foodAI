package com.foodai.backend.discovery.poi;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class OvertureRawAdapterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode parse(String json) {
        return mapper.readTree(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void extractsNameFromNamesPrimary() {
        JsonNode node = parse("""
                {
                  "id": "test-001",
                  "names": {"primary": "Cà phê Mơn Man"},
                  "coordinates": [108.10, 16.05],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 9
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals("test-001", rec.overtureId());
        assertEquals("Cà phê Mơn Man", rec.name());
    }

    @Test
    void extractsCoordinatesInGeoJsonOrder() {
        JsonNode node = parse("""
                {
                  "id": "test-002",
                  "names": {"primary": "Test"},
                  "coordinates": [108.20, 16.05],
                  "taxonomy": {"primary": "restaurant"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.8, "version": 1
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals(0, new BigDecimal("108.20").compareTo(rec.longitude()));
        assertEquals(0, new BigDecimal("16.05").compareTo(rec.latitude()));
    }

    @Test
    void coordinatesNotSwapped() {
        JsonNode node = parse("""
                {"id": "swap-test", "names": {"primary": "X"},
                 "coordinates": [108.10173432, 16.0547362],
                 "taxonomy": {"primary": "cafe"},
                 "sources": [{"dataset":"meta","license":"CDLA"}],
                 "confidence": 0.4, "version": 9}""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertTrue(rec.longitude().doubleValue() > 100, "longitude should be > 100");
        assertTrue(rec.latitude().doubleValue() < 20, "latitude should be < 20");
    }

    @Test
    void extractsCategoriesWithPriority() {
        JsonNode node = parse("""
                {
                  "id": "cat-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {
                    "primary": "cafe",
                    "hierarchy": ["food_and_drink", "casual_eatery", "cafe"]
                  },
                  "basic_category": "cafe",
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 1
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals("cafe", rec.categories().get(0),
                "taxonomy.primary should be first");
        assertFalse(rec.categories().indexOf("cafe") > rec.categories().indexOf("food_and_drink"),
                "specific category should come before generic in list");
    }

    @Test
    void extractsSourcesAsContractObject() {
        JsonNode node = parse("""
                {
                  "id": "src-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [
                    {"dataset":"meta","license":"CDLA-Permissive-2.0","record_id":"123"},
                    {"dataset":"Overture","license":"CDLA-Permissive-2.0","property":"/properties/confidence"}
                  ],
                  "confidence": 0.4, "version": 9
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNotNull(rec.sourceAttribution());
        assertTrue(rec.sourceAttribution().startsWith("{"));
        assertTrue(rec.sourceAttribution().contains("\"sourceName\""));
        assertTrue(rec.sourceAttribution().contains("\"license\""));
        assertTrue(rec.sourceAttribution().contains("CDLA-Permissive-2.0"));
    }

    @Test
    void extractsConfidenceAndVersion() {
        JsonNode node = parse("""
                {
                  "id": "cv-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.4011858403682709,
                  "version": 9
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNotNull(rec.confidence());
        assertTrue(rec.confidence().doubleValue() > 0.40 && rec.confidence().doubleValue() < 0.41);
        assertEquals(9, rec.version());
    }

    @Test
    void extractsAddressAndArea() {
        JsonNode node = parse("""
                {
                  "id": "addr-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 1,
                  "addresses": [{"freeform": "123 Main St", "locality": "Da Nang"}]
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals("123 Main St", rec.address());
        assertEquals("Da Nang", rec.areaLabel());
    }

    @Test
    void extractsPhoneFromPhonesArray() {
        JsonNode node = parse("""
                {
                  "id": "phone-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 1,
                  "phones": ["+84905664556"]
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals("+84905664556", rec.phone());
    }

    @Test
    void extractsWebsiteFromWebsitesArray() {
        JsonNode node = parse("""
                {
                  "id": "web-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 1,
                  "websites": ["https://example.com"]
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertEquals("https://example.com", rec.websiteUrl());
    }

    @Test
    void missingOptionalFields_returnNull() {
        JsonNode node = parse("""
                {
                  "id": "min-test",
                  "names": {"primary": "X"},
                  "coordinates": [108.0, 16.0],
                  "taxonomy": {"primary": "cafe"},
                  "sources": [{"dataset":"meta","license":"CDLA"}],
                  "confidence": 0.5, "version": 1
                }""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNull(rec.phone());
        assertNull(rec.websiteUrl());
        assertNull(rec.address());
        assertNull(rec.areaLabel());
    }

    @Test
    void missingId_returnsNullId() {
        JsonNode node = parse("""
                {"names": {"primary": "X"},
                 "coordinates": [108.0, 16.0],
                 "taxonomy": {"primary": "cafe"},
                 "sources": [{"dataset":"meta","license":"CDLA"}],
                 "confidence": 0.5, "version": 1}""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNull(rec.overtureId());
    }

    @Test
    void missingCoordinates_returnsNullLatLon() {
        JsonNode node = parse("""
                {"id": "no-coord",
                 "names": {"primary": "X"},
                 "taxonomy": {"primary": "cafe"},
                 "sources": [{"dataset":"meta","license":"CDLA"}],
                 "confidence": 0.5, "version": 1}""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNull(rec.latitude());
        assertNull(rec.longitude());
    }

    @Test
    void missingSources_returnsNullAttribution() {
        JsonNode node = parse("""
                {"id": "no-src",
                 "names": {"primary": "X"},
                 "coordinates": [108.0, 16.0],
                 "taxonomy": {"primary": "cafe"},
                 "confidence": 0.5, "version": 1}""");

        OvertureRawAdapter.RawRecord rec = OvertureRawAdapter.extract(node, mapper);

        assertNull(rec.sourceAttribution());
    }
}
