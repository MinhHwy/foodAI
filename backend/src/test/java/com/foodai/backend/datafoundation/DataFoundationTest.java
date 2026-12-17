package com.foodai.backend.datafoundation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import java.math.BigDecimal;
import java.net.http.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import tools.jackson.databind.ObjectMapper;
import static com.foodai.backend.datafoundation.DataModel.*;

/** Synthetic arithmetic/import fixtures ONLY, never imported into a real catalog. */
class DataFoundationTest {
    @Test void data05ReviewedNutritionDoesNotFillUnknownStateOrVolumeMass() {
        var n=UsdaOfflineNutrition.reviewed(UsdaOfflineNutritionTest.document()).getFirst().nutrition();
        for(var input:List.of(new RecipeCalculator.Input(b("100"),Unit.G,FoodState.UNKNOWN,null,n,null),
                new RecipeCalculator.Input(b("100"),Unit.ML,FoodState.RAW,null,n,null))) {
            var r=calculate(List.of(input));assertNull(r.metrics().get("kcal").knownSubtotal());assertNull(r.metrics().get("costVnd").total());
        }
        var r=calculate(List.of(new RecipeCalculator.Input(b("200"),Unit.G,FoodState.RAW,null,n,null),line(null,null)));
        assertNull(r.metrics().get("kcal").total());assertEquals(b("25.00"),r.metrics().get("kcal").knownSubtotal());
        assertEquals(b("12.50"),r.metrics().get("kcal").knownPerServing());
    }
    static final Instant NOW=Instant.parse("2026-11-16T00:00:00Z");
    static BigDecimal b(String n) { return new BigDecimal(n); }
    static Provenance source() { return new Provenance("TEST_ONLY","fixture-1","https://example.invalid/test-only","TEST_ONLY",true,null,NOW); }
    static Nutrition nutrition() { return new Nutrition(b("100"),b("10"),null,b("20"),FoodState.RAW,"TEST_ONLY",source()); }
    static Price price(Instant when,String region) { return new Price(b("10000"),b("1"),Unit.KG,"VND",region,when,source()); }
    RecipeCalculator.Result calculate(List<RecipeCalculator.Input> lines) {
        return new RecipeCalculator().calculate(lines,b("2"),"TEST_REGION",NOW,Duration.ofDays(7));
    }
    RecipeCalculator.Input line(Nutrition n,Price p) { return new RecipeCalculator.Input(b("250"),Unit.G,FoodState.RAW,null,n,p); }
    @Test void computesPerMetricCoverageAndPerServingWithoutInventedFat() {
        var result=calculate(List.of(line(nutrition(),price(NOW,"TEST_REGION")),line(null,null)));
        var kcal=result.metrics().get("kcal"); assertEquals(RecipeCalculator.Coverage.PARTIAL,kcal.status());
        assertNull(kcal.total()); assertNull(kcal.perServing()); assertEquals(b("250.00"),kcal.knownSubtotal());
        assertEquals(b("125.00"),kcal.knownPerServing());
        assertEquals(RecipeCalculator.Coverage.UNKNOWN,result.metrics().get("fatG").status());
        assertNull(result.metrics().get("fatG").knownSubtotal());
        assertEquals(b("2500.00"),result.metrics().get("costVnd").knownSubtotal());
        assertTrue(result.referenceOnly());
    }
    @Test void completeCostAndUnknownNutritionAreIndependent() {
        var r=calculate(List.of(line(null,price(NOW,"TEST_REGION"))));
        assertEquals(b("2500.00"),r.metrics().get("costVnd").total());
        assertNull(r.metrics().get("kcal").total());
    }
    @Test void emptyIsExplicitAndRealZeroIsKnown() {
        assertEquals(RecipeCalculator.Coverage.EMPTY,calculate(List.of()).metrics().get("kcal").status());
        var zero=new Nutrition(BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,FoodState.RAW,"TEST_ONLY",source());
        assertEquals(b("0.00"),calculate(List.of(line(zero,null))).metrics().get("kcal").total());
    }
    @Test void staleFutureAndWrongRegionPricesStayUnknown() {
        for (Price p:List.of(price(NOW.minus(Duration.ofDays(8)),"TEST_REGION"),price(NOW.plusSeconds(1),"TEST_REGION"),price(NOW,"OTHER")))
            assertNull(calculate(List.of(line(null,p))).metrics().get("costVnd").total());
    }
    @Test void noMassGuessForSpoonVolumeOrPieceAndNoRawCookedSubstitution() {
        assertNull(RecipeCalculator.grams(b("1"),Unit.ML,null));
        assertEquals(b("1000"),RecipeCalculator.grams(b("1"),Unit.KG,null));
        assertEquals(b("6"),RecipeCalculator.grams(b("2"),Unit.PIECE,new RecipeCalculator.Conversion(b("3"),source())));
        var cooked=new RecipeCalculator.Input(b("100"),Unit.G,FoodState.COOKED,null,nutrition(),null);
        assertNull(calculate(List.of(cooked)).metrics().get("kcal").total());
        assertThrows(IllegalArgumentException.class,()->RecipeCalculator.grams(BigDecimal.ZERO,Unit.G,null));
    }
    @Test void incompatiblePriceDimensionIsNotConvertedWithoutEvidence() {
        var volume=new RecipeCalculator.Input(b("1"),Unit.L,FoodState.RAW,null,null,price(NOW,"TEST_REGION"));
        assertNull(calculate(List.of(volume)).metrics().get("costVnd").total());
    }
    @Test void validatesRecipePermissionYieldStepsAndDuplicates() {
        var ingredient=new RecipeLine("qa-only",b("100"),Unit.G);
        new Recipe("qa-only",null,"QA synthetic",b("2"),List.of(ingredient),List.of("Synthetic test instruction"),source()).validate();
        assertThrows(IllegalArgumentException.class,()->new Recipe("qa",null,"QA",b("0"),List.of(ingredient),List.of("QA"),source()).validate());
        assertThrows(IllegalArgumentException.class,()->new Recipe("qa",null,"QA",b("1"),List.of(ingredient,ingredient),List.of("QA"),source()).validate());
        assertThrows(IllegalArgumentException.class,()->new Recipe("qa",null,"QA",b("1"),List.of(ingredient),List.of(),source()).validate());
        assertThrows(IllegalArgumentException.class,()->new Provenance("x","x","https://example.invalid","UNKNOWN",false,null,NOW).validate());
        assertThrows(IllegalArgumentException.class,()->new Provenance("x","x","https://example.invalid?api_key=private","x",true,null,NOW).validate());
    }
    static byte[] json() { return ("{\"fdcId\":123,\"description\":\"QA fixture ONLY\",\"dataType\":\"Foundation\",\"foodNutrients\":["+
        "{\"nutrient\":{\"id\":2047,\"unitName\":\"kcal\"},\"amount\":111},"+
        "{\"nutrient\":{\"id\":2048,\"unitName\":\"kcal\"},\"amount\":100},"+
        "{\"nutrient\":{\"id\":1003,\"unitName\":\"g\"},\"amount\":10},"+
        "{\"nutrient\":{\"id\":1004,\"unitName\":\"mg\"},\"amount\":10}]}" ).getBytes(java.nio.charset.StandardCharsets.UTF_8); }
    static UsdaClient client(HttpClient transport,String key) {
        return new UsdaClient(transport,new ObjectMapper(),key,Clock.fixed(NOW,ZoneOffset.UTC),UsdaClient.EnergyMethod.ATWATER_SPECIFIC,Duration.ofHours(24));
    }
    @Test void explicitEnergyMethodUnitsMissingStateAndIdMapping() {
        var c=client(mock(HttpClient.class),""); var n=c.map(json(),123,FoodState.UNKNOWN).nutrition();
        assertEquals(b("100"),n.kcal()); assertEquals(b("10"),n.protein()); assertNull(n.fat()); assertNull(n.carbs());
        assertEquals(FoodState.UNKNOWN,n.state()); assertNull(n.provenance().updatedAt()); assertEquals(NOW,n.provenance().retrievedAt());
        assertThrows(UsdaClient.Failure.class,()->c.map(json(),124,FoodState.RAW));
        assertThrows(UsdaClient.Failure.class,()->c.map(new String(json()).replace("Foundation","Branded").getBytes(),123,FoodState.RAW));
    }
    @Test @SuppressWarnings("unchecked") void cachesReviewedIdsAndKeepsKeyOutOfUri() throws Exception {
        var transport=mock(HttpClient.class); HttpResponse<byte[]> response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200); when(response.body()).thenReturn(json());
        doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
        var c=client(transport,"QA_ONLY_NOT_A_SECRET"); c.fetch(123,FoodState.RAW); c.fetch(123,FoodState.RAW);
        var request=org.mockito.ArgumentCaptor.forClass(HttpRequest.class); verify(transport,times(1)).sendAsync(request.capture(),any());
        assertNull(request.getValue().uri().getQuery()); assertFalse(request.getValue().toString().contains("QA_ONLY_NOT_A_SECRET"));
        assertEquals("QA_ONLY_NOT_A_SECRET",request.getValue().headers().firstValue("X-Api-Key").orElseThrow());
    }
    @Test @SuppressWarnings("unchecked") void errorsAreSanitizedAndNotCached() throws Exception {
        var transport=mock(HttpClient.class); HttpResponse<byte[]> response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(429); doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
        var c=client(transport,"QA_ONLY"); assertEquals("USDA_QUOTA",assertThrows(UsdaClient.Failure.class,()->c.fetch(1,FoodState.RAW)).getMessage());
        doReturn(CompletableFuture.failedFuture(new java.io.IOException("private upstream key"))).when(transport).sendAsync(any(),any());
        var error=assertThrows(UsdaClient.Failure.class,()->c.fetch(1,FoodState.RAW)); assertNull(error.getCause()); assertFalse(error.getMessage().contains("private"));
        assertEquals("USDA_NOT_CONFIGURED",assertThrows(UsdaClient.Failure.class,()->client(transport,"").fetch(1,FoodState.RAW)).getMessage());
    }
    @Test void productionWriteGuardFailsBeforeAnyStatement() throws Exception {
        var c=mock(Connection.class);var metadata=mock(DatabaseMetaData.class);when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/foodai");
        assertThrows(IllegalStateException.class,()->DataRepository.guard(c)); verify(c,never()).createStatement();
    }
    @Test @SuppressWarnings("unchecked") void timeoutAndProviderStatusesRemainSafe() throws Exception {
        var transport=mock(HttpClient.class);
        doReturn(CompletableFuture.failedFuture(new HttpTimeoutException("private request"))).when(transport).sendAsync(any(),any());
        assertEquals("USDA_TIMEOUT",assertThrows(UsdaClient.Failure.class,()->client(transport,"QA_ONLY").fetch(1,FoodState.RAW)).getMessage());
        for (int status:List.of(401,403,404,500)) {
            HttpResponse<byte[]> response=mock(HttpResponse.class); when(response.statusCode()).thenReturn(status);
            doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
            var error=assertThrows(UsdaClient.Failure.class,()->client(transport,"QA_ONLY").fetch(1,FoodState.RAW));
            assertNull(error.getCause()); assertFalse(error.getMessage().contains("QA_ONLY"));
        }
    }
    @Test @SuppressWarnings("unchecked") void cacheExpiresAndDoesNotServeUnboundedStaleValues() throws Exception {
        var moment=new java.util.concurrent.atomic.AtomicReference<>(NOW);
        Clock clock=new Clock() {
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId ignored) { return this; }
            public Instant instant() { return moment.get(); }
        };
        var transport=mock(HttpClient.class); HttpResponse<byte[]> response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200); when(response.body()).thenReturn(json());
        doReturn(CompletableFuture.completedFuture(response)).when(transport).sendAsync(any(),any());
        var c=new UsdaClient(transport,new ObjectMapper(),"QA_ONLY",clock,UsdaClient.EnergyMethod.ATWATER_SPECIFIC,Duration.ofHours(1));
        c.fetch(123,FoodState.RAW); moment.set(NOW.plusSeconds(3600)); c.fetch(123,FoodState.RAW);
        verify(transport,times(2)).sendAsync(any(),any());
    }
}
