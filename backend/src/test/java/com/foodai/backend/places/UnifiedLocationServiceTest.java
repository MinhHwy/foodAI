package com.foodai.backend.places;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.foodai.backend.repository.FoodRepository;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UnifiedLocationServiceTest {

    private OsmLocationClient osmClient;
    private PlacesService geoapifyService;
    private FoodRepository foodRepository;
    private UnifiedLocationService service;

    @BeforeEach
    void setUp() {
        osmClient = mock(OsmLocationClient.class);
        when(osmClient.isEnabled()).thenReturn(true);
        geoapifyService = mock(PlacesService.class);
        foodRepository = mock(FoodRepository.class);
        service = new UnifiedLocationService(
                geoapifyService,
                osmClient,
                foodRepository,
                "",
                new PlacesBudget(Clock.systemUTC(), 1000));
    }

    @Test
    void rejectsMissingBothCoordinatesAndManualAreaNeverDefaultsSilentlyToUnrelatedCity() {
        var req = new UnifiedLocationService.SearchRequest(
                "phở bò", null, null, null, null, "EAT_OUT", "ALL",
                "", null, null, false, null, 2000, 20);
        PlacesFailure ex = assertThrows(PlacesFailure.class, () -> service.search(10L, req));
        assertEquals(400, ex.status());
        assertEquals("LOCATION_OR_AREA_REQUIRED", ex.code());
        verifyNoInteractions(osmClient);
    }

    @Test
    void rejectsBrowserCoordinatesWhenConsentIsFalse() {
        var req = new UnifiedLocationService.SearchRequest(
                "cà phê", null, null, null, null, "DISCOVERY", "CAFE",
                null, 16.0589, 108.2194, false, "BROWSER", 1500, 20);
        PlacesFailure ex = assertThrows(PlacesFailure.class, () -> service.search(10L, req));
        assertEquals(400, ex.status());
        assertEquals("CONSENT_REQUIRED", ex.code());
        verifyNoInteractions(osmClient);
    }

    @Test
    void manualAreaSearchGeocodesAreaRanksMatchesAndNeverLeaksUserOriginInDirectionsUrl() {
        when(osmClient.geocodeArea("Hải Châu, Đà Nẵng"))
                .thenReturn(new OsmLocationClient.GeocodedArea("Hải Châu, Đà Nẵng", "Quận Hải Châu, Đà Nẵng, Việt Nam", 16.0589, 108.2194));
        when(osmClient.searchPois(eq(16.0589), eq(108.2194), eq(2500), anyString(), anyString(), anyString()))
                .thenReturn(List.of(
                        new OsmLocationClient.RawPoi(
                                "osm:N:1", "Phở Bò Bắc 63", "63 Hải Phòng, Hải Châu", "Đà Nẵng",
                                16.0600, 108.2200, "amenity", "restaurant",
                                List.of("catering.restaurant", "vietnamese", "pho"), "06:00-22:00", null),
                        new OsmLocationClient.RawPoi(
                                "osm:N:2", "Nhà Hàng Sông Hàn", "10 Bạch Đằng, Hải Châu", "Đà Nẵng",
                                16.0620, 108.2230, "amenity", "restaurant",
                                List.of("catering.restaurant"), null, null)));

        var req = new UnifiedLocationService.SearchRequest(
                null, "phở bò", 18L, "Phở bò tái nạm", "Tô vừa (~480 g)", "EAT_OUT", "ALL",
                "Hải Châu, Đà Nẵng", null, null, false, "MANUAL", 2500, 20);

        var res = service.search(10L, req);
        assertEquals("openstreetmap-live", res.providerId());
        assertEquals("MANUAL_AREA", res.searchCenter().source());
        assertNotNull(res.dishContext());
        assertEquals("Phở bò tái nạm", res.dishContext().variantNameVi());
        assertEquals(2, res.places().size());

        var first = res.places().get(0);
        assertEquals("Phở Bò Bắc 63", first.name());
        assertEquals("NAME_MATCH", first.matchType());
        assertEquals("STRAIGHT_LINE", first.distanceType());
        assertTrue(first.directionsUrl().contains("destination=16.06%2C108.22"));
        assertFalse(first.directionsUrl().contains("origin="), "Must never leak origin coordinates");

        var second = res.places().get(1);
        assertEquals("CATEGORY_MATCH", second.matchType());
        assertNotNull(second.matchDisclaimer());
    }

    @Test
    void preferCenterSwitchesDeterministicallyBetweenBrowserLocationAndManualArea() {
        when(osmClient.geocodeArea("Quận 1, TP.HCM"))
                .thenReturn(new OsmLocationClient.GeocodedArea("Quận 1, TP.HCM", "Quận 1, Thành phố Hồ Chí Minh", 10.7756, 106.7019));
        when(osmClient.searchPois(anyDouble(), anyDouble(), anyInt(), anyString(), anyString(), anyString()))
                .thenReturn(List.of());

        var manualPreferred = new UnifiedLocationService.SearchRequest(
                "bánh mì", null, null, null, null, "DISCOVERY", "ALL",
                "Quận 1, TP.HCM", 16.0589, 108.2194, true, "MANUAL", 1500, 20);
        var resManual = service.search(10L, manualPreferred);
        assertEquals("MANUAL_AREA", resManual.searchCenter().source());
        assertEquals(10.7756, resManual.searchCenter().latitude(), 0.0001);
        assertTrue(resManual.searchCenter().hasAlsoBrowserLocation());

        var browserPreferred = new UnifiedLocationService.SearchRequest(
                "bánh mì", null, null, null, null, "DISCOVERY", "ALL",
                "Quận 1, TP.HCM", 16.0589, 108.2194, true, "BROWSER", 1500, 20);
        var resBrowser = service.search(10L, browserPreferred);
        assertEquals("BROWSER_LOCATION", resBrowser.searchCenter().source());
        assertEquals(16.0589, resBrowser.searchCenter().latitude(), 0.0001);
        assertTrue(resBrowser.searchCenter().hasAlsoManualArea());
    }
}
