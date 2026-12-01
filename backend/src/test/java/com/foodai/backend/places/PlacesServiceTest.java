package com.foodai.backend.places;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class PlacesServiceTest {
    private final GeoapifyClient provider=mock(GeoapifyClient.class);
    private final ObjectMapper json=new ObjectMapper();
    private final PlacesService service=new PlacesService(provider,json,"QA-not-a-real-key",1000);
    private PlacesController.Search request() { return new PlacesController.Search(10.0,106.0,1500,"grocery","all",true); }
    private byte[] bytes(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    private String feature(String id,double latitude,String category) {
        return "{\"geometry\":{\"type\":\"Point\",\"coordinates\":[106,"+latitude+"]},\"properties\":{\"place_id\":\""+id+"\",\"name\":\"QA ONLY store\",\"formatted\":\"Fixture address\",\"categories\":[\""+category+"\"]}}";
    }
    @Test void mapsDedupeSortsAndRejectsInvalidOrDistantFeatures() throws Exception {
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":["+
                feature("far",10.005,"commercial.supermarket")+","+feature("near",10.001,"commercial.marketplace")+","+
                feature("near",10.001,"commercial.marketplace")+","+feature("outside",20,"commercial.supermarket")+","+
                feature("wrong-group",10.001,"catering.restaurant")+"]}"));
        var result=service.search(1L,request()); assertEquals(2,result.places().size());
        assertEquals("near",result.places().getFirst().id()); assertEquals(111,result.places().getFirst().distanceMeters());
        assertEquals("STRAIGHT_LINE",result.distanceType()); assertEquals(20,result.limit());
        var body=org.mockito.ArgumentCaptor.forClass(byte[].class); verify(provider).search(anyString(),body.capture());
        var sent=json.readTree(body.getValue()); assertEquals("circle",sent.path("filter").path("type").asString());
        assertEquals(20,sent.path("limit").asInt()); assertEquals(106,sent.path("filter").path("lon").asDouble());
    }
    @Test void missingKeyFailsWithoutCallingProvider() {
        var e=assertThrows(PlacesFailure.class,()->new PlacesService(provider,json,"",1000).search(1L,request()));
        assertEquals(503,e.status); assertEquals("PLACES_NOT_CONFIGURED",e.code); verifyNoInteractions(provider);
    }
    @Test void restaurantDropsInvalidNamesBeforeDedupeAndKeepsUnknownOperatingStatus() {
        String valid=feature("same",10.001,"catering.restaurant");
        String invalid=valid.replace("\"QA ONLY store\"","null");
        String blank=feature("blank",10.001,"catering.restaurant").replace("QA ONLY store","   ");
        String numeric=feature("number",10.001,"catering.restaurant").replace("\"QA ONLY store\"","17");
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":["+
                invalid+","+valid+","+blank+","+numeric+"]}"));
        var result=service.search(1L,new PlacesController.Search(10d,106d,1500,"restaurant","all",true));
        assertEquals(1,result.places().size());assertEquals("same",result.places().getFirst().id());
        assertEquals("QA ONLY store",result.places().getFirst().name());
    }
    @Test void rejectsMissingConsentInvalidCoordinatesRadiusAndModeBeforeProvider() {
        for (var r:java.util.List.of(new PlacesController.Search(10d,106d,1500,"grocery","all",false),
            new PlacesController.Search(Double.NaN,106d,1500,"grocery","all",true),
            new PlacesController.Search(91d,106d,1500,"grocery","all",true),
            new PlacesController.Search(10d,181d,1500,"grocery","all",true),
            new PlacesController.Search(10d,106d,5001,"grocery","all",true),
            new PlacesController.Search(10d,106d,99,"grocery","all",true),
            new PlacesController.Search(10d,106d,1500,"restaurant","supermarket",true)))
            assertEquals(400,assertThrows(PlacesFailure.class,()->service.search(1L,r)).status);
        verifyNoInteractions(provider);
    }
    @Test void validEmptyResponseIsEmptyNotFabricated() {
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":[]}"));
        assertTrue(service.search(1L,request()).places().isEmpty());
    }
    @Test void invalidJsonAndSchemaAreSafeErrorsWithoutRawProviderContent() {
        for (String raw:java.util.List.of("private upstream message", "{}")) {
            when(provider.search(anyString(),any())).thenReturn(bytes(raw));
            var ex=assertThrows(PlacesFailure.class,()->service.search(1L,request()));
            assertEquals(502,ex.status); assertNull(ex.getCause()); assertFalse(ex.getMessage().contains(raw));
        }
    }
    @Test void timeoutAndQuotaArePreservedWithoutRetries() {
        when(provider.search(anyString(),any())).thenThrow(new PlacesFailure(504,"PROVIDER_TIMEOUT","Safe timeout"));
        assertEquals(504,assertThrows(PlacesFailure.class,()->service.search(1L,request())).status);
        verify(provider,times(1)).search(anyString(),any());
    }
    @Test void capsResponseAtTwentyAndKeepsUnknownNameNull() {
        String features=java.util.stream.IntStream.range(0,30).mapToObj(i->feature("qa"+i,10.001,"commercial.supermarket")).collect(java.util.stream.Collectors.joining(","));
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":["+features+"]}"));
        assertEquals(20,service.search(1L,request()).places().size());
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":["+
                feature("unknown",10.001,"commercial.supermarket").replace("\"QA ONLY store\"","null")+"]}"));
        assertNull(service.search(1L,request()).places().getFirst().name());
        assertFalse(request().toString().contains("106"));
    }
    @Test void categoryAllowlistAndGeodesicEdgeCases() {
        assertEquals(java.util.List.of("commercial.supermarket"),PlacesService.categories("grocery","supermarket"));
        assertEquals(java.util.List.of("catering.restaurant"),PlacesService.categories("restaurant","restaurant"));
        assertThrows(PlacesFailure.class,()->PlacesService.categories("anything","all"));
        assertEquals(0,PlacesService.distance(0,0,0,0)); assertTrue(PlacesService.distance(0,179.999,0,-179.999)<300);
    }
    @Test void budgetBoundsRateDailyAndPerUserWithoutCoordinateStorage() {
        Clock clock=mock(Clock.class); var now=new AtomicReference<>(Instant.parse("2026-11-16T00:00:00Z"));
        when(clock.instant()).thenAnswer(inv->now.get());
        var daily=new PlacesBudget(clock,2); daily.acquire(1L); daily.acquire(1L);
        assertEquals(429,assertThrows(PlacesFailure.class,()->daily.acquire(2L)).status);
        now.set(now.get().plusSeconds(86400)); daily.acquire(1L);
        var rate=new PlacesBudget(clock,1000); for(int i=0;i<4;i++)rate.acquire((long)i);
        assertThrows(PlacesFailure.class,()->rate.acquire(9L));
        var user=new PlacesBudget(clock,1000);
        for(int i=0;i<10;i++){ now.set(now.get().plusSeconds(2)); user.acquire(1L); }
        assertThrows(PlacesFailure.class,()->user.acquire(1L));
    }
    @Test void optionalDishContextPopulatesSelectedDishWithoutBreakingLegacySearch() {
        when(provider.search(anyString(),any())).thenReturn(bytes("{\"type\":\"FeatureCollection\",\"features\":[]}"));
        var res = service.search(1L, new PlacesController.Search(10.0, 106.0, 1000, "restaurant", "all", true, 12L, "Cơm gà"));
        assertNotNull(res.selectedDish());
        assertEquals(12L, res.selectedDish().foodId());
        assertEquals("Cơm gà", res.selectedDish().nameVi());
        assertTrue(res.selectedDish().googleMapsSearchUrl().contains("google.com/maps/search"));
    }
}
