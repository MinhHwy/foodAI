package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;

class CookHomePriceCatalogEligibilityTest {
    @Test void oilGramRecipeUsesDocumentedEstimatedVolumeConversion() throws Exception {
        try(var stream=getClass().getResourceAsStream("/data/cook-home-prices.v1.json")) {
            byte[] bytes=stream.readAllBytes();
            var catalog=CookHomePriceCatalog.read(bytes,java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
            var quote=catalog.find(19L,"data03b-cooking-oil","UNKNOWN","DN_PILOT",Instant.now()).orElseThrow();
            assertEquals(new BigDecimal("10.869570"),quote.quantity(new BigDecimal("10"),Unit.G));
            assertEquals(Verification.ESTIMATED,quote.verificationStatus());
            assertTrue(quote.sources().getFirst().estimationBasis().contains("0.920 g/ml"));
        }
    }
    @Test void all76PackagedPricesAreEligibleAtCurrentSystemTime() throws Exception {
        try(var stream=getClass().getResourceAsStream("/data/cook-home-prices.v1.json")) {
            assertNotNull(stream);
            byte[] bytes=stream.readAllBytes();
            var root=new tools.jackson.databind.ObjectMapper().readTree(bytes);
            var catalog=CookHomePriceCatalog.read(bytes,java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
            Instant now=Instant.now();
            assertEquals(76,root.get("entries").size());
            for(var entry:root.get("entries")) {
                assertTrue(catalog.find(entry.get("ingredientId").asLong(),entry.get("ingredientKey").asText(),
                        entry.get("state").asText(),"DN_PILOT",now).isPresent(),
                        ()->entry.get("ingredientKey")+" must be eligible at "+now);
            }
        }
    }
    @Test void packagedCatalogMatchesExistingApprovalReceiptAndNeverPromotesEstimatedQuote() throws Exception {
        try(var stream=getClass().getResourceAsStream("/data/cook-home-prices.v1.json")) {
            assertNotNull(stream);
            byte[] bytes=stream.readAllBytes();
            // Existing COOK-HOME-02 approval receipt; not a newly computed approval.
            String approvedPin="3a06363e4ddd720eca8cf40fca33b7a50e0671f0046da0cd72234877767e18f4";
            assertEquals(approvedPin,java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(bytes)));
            var catalog=CookHomePriceCatalog.read(bytes,approvedPin);
            assertTrue(catalog.available());
            var quote=catalog.find(7L,"data03-hmong-mustard-greens","RAW","DN_PILOT",Instant.parse("2026-12-02T00:00:00Z")).orElseThrow();
            assertEquals(Verification.ESTIMATED,quote.verificationStatus());
            assertThrows(IllegalArgumentException.class,()->CookHomePriceCatalog.read(bytes,"0".repeat(64)));
            assertThrows(IllegalArgumentException.class,()->CookHomePriceCatalog.read(bytes,""));
        }
    }
    private static CookHomePriceCatalog.Quote estimatedQuote(Instant updatedAt, Instant validUntil) {
        var source = new CookHomePriceCatalog.Source(
                "ESTIMATION", "FoodAI Vietnam Market Estimate", null, null,
                "Test estimation basis", false, null, updatedAt);
        return new CookHomePriceCatalog.Quote(
                7L, "data03-hmong-mustard-greens", "RAW", Unit.G, new BigDecimal("1000"),
                new Range(new BigDecimal("20000"), new BigDecimal("28000"), new BigDecimal("38000")),
                "DN_PILOT", "PURCHASE_MASS_ESTIMATE", "AI_ASSISTED_ESTIMATE",
                Verification.ESTIMATED, "MEDIUM", updatedAt, validUntil,
                List.of(source), new BigDecimal("500"), "VEGETABLES");
    }

    @Test
    void updatedAtInPastBeforeValidUntilIsEligible() {
        Instant now = Instant.parse("2026-11-30T17:54:08Z");
        var q = estimatedQuote(Instant.parse("2026-11-30T17:15:00Z"), Instant.parse("2026-12-31T23:59:59Z"));
        assertTrue(q.eligible("DN_PILOT", now));
    }

    @Test
    void updatedAtInFutureIsRejected() {
        Instant now = Instant.parse("2026-11-30T17:54:08Z");
        var q = estimatedQuote(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z"));
        assertFalse(q.eligible("DN_PILOT", now));
    }

    @Test
    void updatedAtEqualToNowIsEligible() {
        Instant now = Instant.parse("2026-11-30T17:54:08Z");
        var q = estimatedQuote(now, Instant.parse("2026-12-31T23:59:59Z"));
        assertTrue(q.eligible("DN_PILOT", now));
    }

    @Test
    void expiredValidUntilIsRejected() {
        Instant validUntil = Instant.parse("2026-12-31T23:59:59Z");
        var q = estimatedQuote(Instant.parse("2026-11-30T17:15:00Z"), validUntil);
        assertFalse(q.eligible("DN_PILOT", validUntil));
        assertFalse(q.eligible("DN_PILOT", validUntil.plusSeconds(1)));
    }

    @Test
    void utcAndUtcPlus7ConversionMatchesExpectedInstant() {
        Instant fromUtcPlus7 = OffsetDateTime.parse("2026-12-01T00:15:00+07:00").toInstant();
        Instant expectedUtc = Instant.parse("2026-11-30T17:15:00Z");
        assertEquals(expectedUtc, fromUtcPlus7);

        Instant serverUtcNow = OffsetDateTime.parse("2026-12-01T00:54:08+07:00").toInstant();
        assertTrue(estimatedQuote(fromUtcPlus7, Instant.parse("2026-12-31T23:59:59Z"))
                .eligible("DN_PILOT", serverUtcNow));
        assertFalse(estimatedQuote(Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z"))
                .eligible("DN_PILOT", serverUtcNow));
    }
}
