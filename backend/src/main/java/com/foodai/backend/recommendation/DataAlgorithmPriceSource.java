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
    private final JdbcTemplate jdbc;
    private final ObjectProvider<CookHomePriceCatalog> catalogs;
    public DataAlgorithmPriceSource(JdbcTemplate jdbc,ObjectProvider<CookHomePriceCatalog> catalogs) { this.jdbc=jdbc;this.catalogs=catalogs; }
    public Snapshot load(List<RecommendationContract.Candidate> candidates,String region,Instant now,boolean required) {
        var catalog=catalogs.getIfAvailable();
        if(catalog==null||!catalog.available()) {
            if(required)throw new RecommendationController.Failure(503,"RECOMMENDATIONS_NOT_CONFIGURED");
            return Snapshot.unavailable();
        }
        Set<String> keys=candidates.stream().flatMap(c->c.recipe().ingredients().stream()).map(l->l.ingredientKey()).collect(Collectors.toSet());
        if(keys.isEmpty())return new Snapshot(catalog.version(),Map.of());
        String placeholders=String.join(",",java.util.Collections.nCopies(keys.size(),"?"));
        Map<String,CookHomePriceCatalog.Quote> quotes=new LinkedHashMap<>();
        jdbc.query("SELECT id,ingredient_key,food_state FROM ingredients WHERE ingredient_key IN ("+placeholders+")", row->{
            String key=row.getString("ingredient_key");
            catalog.find(row.getLong("id"),key,row.getString("food_state"),region,now).ifPresent(q->quotes.put(key,q));
        },keys.toArray());
        return new Snapshot(catalog.version(),quotes);
    }
}
