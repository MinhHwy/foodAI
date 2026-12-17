package com.foodai.backend;

import java.nio.file.Path;
import org.springframework.test.context.DynamicPropertyRegistry;

/** Explicit opt-in settings; no developer machine paths or database identity defaults. */
final class StagingTestEnvironment {
    private StagingTestEnvironment() {}

    static String required(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing test setting: " + key);
        return value;
    }

    static Path artifacts(Path repository, String suite, String run) {
        String configured = System.getenv("FOODAI_E2E_ARTIFACTS");
        Path base = configured == null || configured.isBlank() ? repository.resolve("artifacts/e2e") : Path.of(configured);
        return base.resolve(suite).resolve(run).toAbsolutePath();
    }

    static Path fixtures(Path repository) {
        String configured = System.getenv("FOODAI_E2E_FIXTURES");
        return configured == null || configured.isBlank() ? repository.resolve("frontend/tests/fixtures") : Path.of(configured);
    }

    static String aiEndpoint(String fallback) {
        String value = System.getenv("FOODAI_AI_BASE_URL");
        return value == null || value.isBlank() ? fallback : value;
    }

    static void datasourceProperties(DynamicPropertyRegistry registry) {
        if (!Phase1StagingIntegrationTest.URL.equals(required("DB_URL")))
            throw new IllegalStateException("Tests require the explicit staging URL.");
        registry.add("spring.datasource.url", () -> Phase1StagingIntegrationTest.URL);
        registry.add("spring.datasource.username", () -> required("DB_USERNAME"));
        registry.add("spring.datasource.password", () -> required("DB_PASSWORD"));
    }
}
