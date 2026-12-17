package com.foodai.backend.recommendation;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Binds the pinned catalog's numeric IDs to current DB ingredient identity in one query. */
@Component
public class DataAlgorithmPriceSource {
    public record Snapshot(String catalogVersion, Map<String,CookHomePriceCatalog.Quote> quotes) {
        public Snapshot { quotes=Map.copyOf(quotes); }
        public static Snapshot unavailable() { return new Snapshot(null,Map.of()); }
    }
    private static final Set<String> RAW_STAPLE_KEYS = Set.of(
            "data03-water", "data03b-cooking-oil", "data03b-rice-vinegar",
            "data03b-salt", "data03b-sugar", "data03b-tofu");
    private final JdbcTemplate jdbc;
    private final ObjectProvider<CookHomePriceCatalog> catalogs;
    private final String defaultPriceRegion;

    public DataAlgorithmPriceSource(JdbcTemplate jdbc,ObjectProvider<CookHomePriceCatalog> catalogs) {
        this(jdbc, catalogs, "");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DataAlgorithmPriceSource(JdbcTemplate jdbc, ObjectProvider<CookHomePriceCatalog> catalogs,
            @org.springframework.beans.factory.annotation.Value("${foodai.admin.price-region:}") String defaultPriceRegion) {
        this.jdbc=jdbc;this.catalogs=catalogs;
        this.defaultPriceRegion = defaultPriceRegion == null || defaultPriceRegion.isBlank() ? null : defaultPriceRegion.strip();
    }

    public static String resolveRegion(String requestedRegion, String configuredDefaultRegion) {
        if (requestedRegion != null && !requestedRegion.isBlank()) return requestedRegion.strip();
        if (configuredDefaultRegion != null && !configuredDefaultRegion.isBlank()) return configuredDefaultRegion.strip();
        return null;
    }

    public String resolveEffectiveRegion(String requestedRegion) {
        return resolveRegion(requestedRegion, defaultPriceRegion);
    }
    public Set<String> eligibleReferenceRegions(Instant now) {
        var catalog=catalogs.getIfAvailable();
        return catalog==null||!catalog.available()?Set.of():catalog.eligibleReferenceRegions(now);
    }
    public static java.util.Optional<CookHomePriceCatalog.Quote> findQuote(
            CookHomePriceCatalog catalog, long id, String key, String state, String region, Instant now) {
        if (catalog == null) return java.util.Optional.empty();
        var found = catalog.find(id, key, state, region, now);
        if (found.isEmpty() && "RAW".equals(state) && RAW_STAPLE_KEYS.contains(key)) {
            found = catalog.find(id, key, "UNKNOWN", region, now);
        }
        return found;
    }

    public Snapshot load(List<RecommendationContract.Candidate> candidates,String region,Instant now,boolean required) {
        var catalog=catalogs.getIfAvailable();
        if(catalog==null||!catalog.available()) {
            return Snapshot.unavailable();
        }
        Set<String> keys=candidates.stream().flatMap(c->c.recipe().ingredients().stream()).map(l->l.ingredientKey()).collect(Collectors.toSet());
        if(keys.isEmpty())return new Snapshot(catalog.version(),Map.of());
        String placeholders=String.join(",",java.util.Collections.nCopies(keys.size(),"?"));
        Map<String,CookHomePriceCatalog.Quote> quotes=new LinkedHashMap<>();
        jdbc.query("SELECT id,ingredient_key,food_state FROM ingredients WHERE ingredient_key IN ("+placeholders+")", row->{
            String key=row.getString("ingredient_key");
            findQuote(catalog,row.getLong("id"),key,row.getString("food_state"),region,now).ifPresent(q->quotes.put(key,q));
        },keys.toArray());
        return new Snapshot(catalog.version(),quotes);
    }
}
