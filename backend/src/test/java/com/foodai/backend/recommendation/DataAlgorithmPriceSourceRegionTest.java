package com.foodai.backend.recommendation;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DataAlgorithmPriceSourceRegionTest {
    @Test void referenceRegionsAreEligibleOnlyAndDoNotChangeStrictResolver() {
        var now=Instant.parse("2026-12-05T05:00:00Z");
        var a=mock(CookHomePriceCatalog.Quote.class);when(a.region()).thenReturn("A");when(a.eligible("A",now)).thenReturn(true);
        var b=mock(CookHomePriceCatalog.Quote.class);when(b.region()).thenReturn("B");when(b.eligible("B",now)).thenReturn(true);
        assertEquals(Set.of("A","B"),new CookHomePriceCatalog("QA",List.of(a,b)).eligibleReferenceRegions(now));
        assertEquals(Set.of(),new CookHomePriceCatalog("QA",List.of(a,b)).eligibleReferenceRegions(now.plusSeconds(1)));
        @SuppressWarnings("unchecked") ObjectProvider<CookHomePriceCatalog> provider=mock(ObjectProvider.class);
        var source=new DataAlgorithmPriceSource(mock(JdbcTemplate.class),provider,"CONFIGURED");
        assertEquals("EXPLICIT",source.resolveEffectiveRegion("EXPLICIT"));assertEquals("CONFIGURED",source.resolveEffectiveRegion(null));
        assertTrue(source.eligibleReferenceRegions(now).isEmpty());
        when(provider.getIfAvailable()).thenReturn(new CookHomePriceCatalog("QA",List.of(a)));
        assertEquals(Set.of("A"),source.eligibleReferenceRegions(now));
        assertEquals("CONFIGURED",source.resolveEffectiveRegion(null));
        when(provider.getIfAvailable()).thenReturn(CookHomePriceCatalog.unavailable());
        assertTrue(source.eligibleReferenceRegions(now).isEmpty());
    }
}
