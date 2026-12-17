package com.foodai.backend.datafoundation;

import java.net.http.HttpClient;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

/** Opt-in JDBC module avoids changing the existing JPA validation contract before migration. */
@Configuration
@ConditionalOnProperty(name="foodai.data02.enabled",havingValue="true")
public class DataFoundationConfiguration {
    @Bean UsdaClient usdaClient(ObjectMapper json,@Value("${USDA_API_KEY:}") String key) {
        return new UsdaClient(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build(),json,key,Clock.systemUTC(),
                UsdaClient.EnergyMethod.ATWATER_SPECIFIC,Duration.ofHours(24));
    }
    @Bean RecipeCalculator recipeCalculator() { return new RecipeCalculator(); }
    // Batch imports stay local. No HTTP service should construct the staging writer at startup.
    @Bean @Lazy
    DataRepository dataRepository(JdbcTemplate jdbc) { return new DataRepository(jdbc); }
}
