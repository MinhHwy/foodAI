package com.foodai.backend.recommendation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.foodai.backend.recommendation.CookHomeCostCalculator.*;

class CookHomePriceCatalogEligibilityTest {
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
