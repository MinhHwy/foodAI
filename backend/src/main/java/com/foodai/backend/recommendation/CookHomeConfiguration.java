package com.foodai.backend.recommendation;

import java.time.Clock;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name={"foodai.data02.enabled","foodai.cook-home.enabled"},havingValue="true")
public class CookHomeConfiguration {
    @Bean CookHomePriceCatalog cookHomePriceCatalog(@Value("${foodai.cook-home.catalog-sha256:}")String pin){
        try(var input=getClass().getResourceAsStream("/data/cook-home-prices.v1.json")){
            if(input==null)return CookHomePriceCatalog.unavailable();
            return CookHomePriceCatalog.read(input.readNBytes(1024*1024+1),pin);
        }catch(java.io.IOException|IllegalArgumentException invalid){
            org.slf4j.LoggerFactory.getLogger(CookHomeConfiguration.class).warn("Cook catalog unavailable: missing or invalid approved catalog pin; endpoint remains disabled.");
            return CookHomePriceCatalog.unavailable();
        }
    }
    @Bean CookHomeCatalogAdapter cookHomeCatalogAdapter(RecommendationCatalog catalog,JdbcTemplate jdbc){return new CookHomeCatalogAdapter(catalog,jdbc);}
    @Bean CookHomeService cookHomeService(
            CookHomeCatalogAdapter catalog,
            CookHomePriceCatalog prices,
            com.foodai.backend.repository.UserAllergyRepository allergies,
            com.foodai.backend.repository.UserProfileRepository profiles,
            @Value("${foodai.admin.price-region:}") String defaultPriceRegion) {
        return new CookHomeService(catalog, prices, allergies, profiles, Clock.systemUTC(), defaultPriceRegion);
    }
}
