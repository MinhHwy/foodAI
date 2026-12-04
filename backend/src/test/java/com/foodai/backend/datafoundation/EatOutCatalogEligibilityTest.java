package com.foodai.backend.datafoundation;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EatOutCatalogEligibilityTest {
    @Test void all20PinnedQuotesLoadAndAreEligibleNowByKeyAndVietnameseName() {
        var catalog=EatOutPriceCatalog.loadDefault();
        var now=Instant.now();
        assertEquals(20,catalog.quotes().size());
        for(var quote:catalog.quotes()) {
            assertTrue(catalog.find(quote.dishKey(),"DN_PILOT",now).isPresent(),quote.dishKey());
            assertTrue(catalog.find(quote.nameVi(),"DN_PILOT",now).isPresent(),quote.nameVi());
            assertFalse(catalog.find(quote.dishKey(),"OTHER",now).isPresent());
            assertFalse(catalog.find(quote.dishKey(),"DN_PILOT",catalog.updatedAt().minusSeconds(1)).isPresent());
            assertFalse(catalog.find(quote.dishKey(),"DN_PILOT",catalog.validUntil()).isPresent());
        }
    }
}
