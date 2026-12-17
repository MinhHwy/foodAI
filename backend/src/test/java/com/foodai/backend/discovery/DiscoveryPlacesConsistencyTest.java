package com.foodai.backend.discovery;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.foodai.backend.auth.CurrentUser;
import com.foodai.backend.common.error.ApiExceptionHandler;
import com.foodai.backend.discovery.poi.PoiSearchService;
import com.foodai.backend.discovery.poi.PoiPlacesException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import tools.jackson.databind.ObjectMapper;

class DiscoveryPlacesConsistencyTest {
    private static java.nio.file.Path repositoryRoot() {
        var root = java.nio.file.Path.of("").toAbsolutePath();
        while (root != null
                && !java.nio.file.Files.isDirectory(root.resolve("database"))
                && !java.nio.file.Files.isDirectory(root.resolve("Database"))) root = root.getParent();
        org.junit.jupiter.api.Assertions.assertNotNull(root, "Run from the repository or backend directory");
        return root;
    }

    private static List<String> sqlNames(java.nio.file.Path path, String expression) throws Exception {
        var matcher = java.util.regex.Pattern.compile(expression).matcher(java.nio.file.Files.readString(path));
        var names = new java.util.ArrayList<String>();
        while (matcher.find()) names.add(matcher.group(1));
        return names;
    }

    @Test void sourceCatalogCoverageAndSchemaV2AreConsistentAcrossBackendAndFrontend() throws Exception {
        var root = repositoryRoot();
        var recipes = sqlNames(root.resolve("database/migrations/drafts/20261201_final_polish_03_recipes_editorial_forward.sql"),
                "UPDATE recipes SET title = '([^']+)'");
        var foods = sqlNames(root.resolve("database/data/product-readiness-01/foods-vietnamese-catalog.sql"),
                "UPDATE foods SET name_vi = '([^']+)'");
        // These are source-verifiable counts, not an assertion that the live database has only 50 dishes.
        // The claimed 21st food needs an existing catalog snapshot, not an optional QA fixture.
        org.junit.jupiter.api.Assertions.assertEquals(30, recipes.size());
        org.junit.jupiter.api.Assertions.assertEquals(20, foods.size());
        var normalizer = new com.foodai.backend.discovery.poi.PoiNormalizer();
        var catalogNames = new java.util.LinkedHashSet<String>();
        java.util.stream.Stream.concat(recipes.stream(), foods.stream())
                .map(normalizer::foldVietnamese).forEach(catalogNames::add);
        var backend = java.nio.file.Files.readAllBytes(root.resolve("backend/src/main/resources/data/dish-search-meta.v1.json"));
        org.junit.jupiter.api.Assertions.assertArrayEquals(backend,
                java.nio.file.Files.readAllBytes(root.resolve("frontend/data/dish-search-meta.v1.json")));
        var metadata = new ObjectMapper().readTree(new String(backend, java.nio.charset.StandardCharsets.UTF_8));
        org.junit.jupiter.api.Assertions.assertEquals(2, metadata.path("schemaVersion").asInt());
        var categories = java.util.Set.of("NOODLE_SOUP", "RICE_DISH", "BANH_STREET_FOOD",
                "BRAISED_DISH", "GRILLED_MEAT", "HOME_COOKED_SOUP");
        var names = new java.util.HashSet<String>();
        var dishNormalizer = new com.foodai.backend.discovery.poi.DishSearchNormalizer(normalizer);
        for (var entry : metadata.path("entries")) {
            var name = entry.path("name").asText();
            org.junit.jupiter.api.Assertions.assertFalse(name.isBlank());
            org.junit.jupiter.api.Assertions.assertTrue(names.add(normalizer.foldVietnamese(name)), "Duplicate: " + name);
            org.junit.jupiter.api.Assertions.assertTrue(categories.contains(entry.path("cuisineCategory").asText()), name);
            org.junit.jupiter.api.Assertions.assertTrue(java.util.Set.of("exact", "similar").contains(entry.path("matchType").asText()), name);
            org.junit.jupiter.api.Assertions.assertFalse(entry.path("queryDish").asText().isBlank(), name);
            for (var field : List.of("aliases", "familyTokens")) {
                org.junit.jupiter.api.Assertions.assertTrue(entry.path(field).isArray(), name + ": " + field);
                for (var token : entry.path(field)) org.junit.jupiter.api.Assertions.assertFalse(token.asText().isBlank(), name);
            }
            var normalized = dishNormalizer.normalize(name);
            org.junit.jupiter.api.Assertions.assertNotNull(normalized, name);
            org.junit.jupiter.api.Assertions.assertEquals(entry.path("queryDish").asText(), normalized.queryDish(), name);
            org.junit.jupiter.api.Assertions.assertEquals(entry.path("cuisineCategory").asText(), normalized.cuisineCategory(), name);
            org.junit.jupiter.api.Assertions.assertEquals(name, normalized.dishName());
            org.junit.jupiter.api.Assertions.assertEquals(entry.path("matchType").asText(), normalized.matchType(), name);
            org.junit.jupiter.api.Assertions.assertFalse(normalized.poiCategories().isEmpty(), name);
            if (entry.path("matchType").asText().equals("similar")
                    || java.util.Set.of("BRAISED_DISH", "HOME_COOKED_SOUP").contains(normalized.cuisineCategory())) {
                org.junit.jupiter.api.Assertions.assertFalse(normalized.familyTokens().isEmpty(), name);
                org.junit.jupiter.api.Assertions.assertFalse(normalized.familyTokens().stream()
                        .anyMatch(t -> java.util.Set.of("cơm", "com", "canh", "thịt", "thit").contains(t)), name);
            }
        }
        org.junit.jupiter.api.Assertions.assertEquals(50, catalogNames.size());
        org.junit.jupiter.api.Assertions.assertEquals(51, names.size());
        var legacy = new java.util.HashSet<>(names);
        legacy.removeAll(catalogNames);
        org.junit.jupiter.api.Assertions.assertEquals(java.util.Set.of(normalizer.foldVietnamese("Phở gà")), legacy);
        var missing = new java.util.LinkedHashSet<>(catalogNames);
        missing.removeAll(names);
        org.junit.jupiter.api.Assertions.assertTrue(missing.isEmpty(), "Unmapped source catalog names: " + missing);
    }

    private PoiSearchService search;
    private MockMvc mvc;

    @BeforeEach void setUp() {
        search = mock(PoiSearchService.class);
        when(search.search(any(), any(), any(), any(), any(), any(), anyInt(), anyBoolean(), any(), anyInt()))
                .thenReturn(new PoiSearchService.SearchResult(List.of(), null, 0, false, "2026-11-18.0", "hash"));
        mvc = MockMvcBuilders.standaloneSetup(new DiscoveryController(mock(DiscoveryService.class), search, new ObjectMapper()))
                .setControllerAdvice(new ApiExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    public boolean supportsParameter(MethodParameter p) { return p.getParameterType() == CurrentUser.class; }
                    public Object resolveArgument(MethodParameter p, ModelAndViewContainer m, NativeWebRequest w,
                            WebDataBinderFactory b) { return new CurrentUser(99L, "qa@foodai.test", "QA", "USER", 1); }
                }).build();
    }

    @ParameterizedTest
    @CsvSource({"lat=16&lon=108,CONSENT_REQUIRED", "lat=16,INVALID_COORDINATES",
            "lat=NaN&lon=108&consent=true,INVALID_COORDINATES",
            "lat=Infinity&lon=108&consent=true,INVALID_COORDINATES",
            "lat=91&lon=108&consent=true,INVALID_COORDINATES", "lat=abc,INVALID_COORDINATES",
            "category=BAD,INVALID_FILTER", "limit=0,INVALID_FILTER", "limit=21,INVALID_FILTER",
            "limit=abc,INVALID_FILTER", "radiusMeters=99,INVALID_FILTER",
            "radiusMeters=5001,INVALID_FILTER", "consent=abc,INVALID_FILTER"})
    void invalidRequestsHaveContractEnvelope(String params, String code) throws Exception {
        mvc.perform(get("/api/v1/discovery/places?" + params))
                .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value(400)).andExpect(jsonPath("$.error").value(code))
                .andExpect(jsonPath("$.message").isString()).andExpect(jsonPath("$.detail").doesNotExist());
        verifyNoInteractions(search);
    }

    @Test void longQueryRejected() throws Exception {
        mvc.perform(get("/api/v1/discovery/places").param("q", "x".repeat(101)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_FILTER"));
        verifyNoInteractions(search);
    }

    @Test void providerFailureHasContractCode() throws Exception {
        when(search.search(any(), any(), any(), any(), any(), any(), anyInt(), anyBoolean(), any(), anyInt()))
                .thenThrow(new IllegalStateException("private database detail"));
        mvc.perform(get("/api/v1/discovery/places"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").value("PROVIDER_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Dữ liệu địa điểm chưa sẵn sàng. Vui lòng thử lại sau."));
    }

    @Test void phaseATypeErrorsKeepExistingEnvelope() throws Exception {
        mvc.perform(get("/api/v1/discovery/feed?mealType=BAD"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @ParameterizedTest @CsvSource({"FAST_FOOD", "FOOD_COURT"})
    void approvedCategoryEnumsAndEmptyMapsFallback(String category) throws Exception {
        mvc.perform(get("/api/v1/discovery/places").param("category", category)
                        .param("q", "phở").param("area", "Hải Châu"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isMock").value(false))
                .andExpect(jsonPath("$.places").isEmpty()).andExpect(jsonPath("$.pagination.totalApprox").value(0))
                .andExpect(jsonPath("$.googleMapsFallback.label").value("Tìm trên Google Maps"))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(search).search(eq("phở"), any(), eq("Hải Châu"), isNull(), isNull(), isNull(), eq(2000), eq(false), isNull(), eq(20));
    }

    @Test void staleCursorUsesContractEnvelope() throws Exception {
        when(search.search(any(), any(), any(), any(), any(), any(), anyInt(), anyBoolean(), any(), anyInt()))
                .thenThrow(PoiPlacesException.badRequest("STALE_CURSOR", "Search again"));
        mvc.perform(get("/api/v1/discovery/places?cursor=old"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("STALE_CURSOR"))
                .andExpect(jsonPath("$.message").value("Search again"));
    }

    @Test void longAreaRejected() throws Exception {
        mvc.perform(get("/api/v1/discovery/places").param("area", "x".repeat(101)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_FILTER"));
        verifyNoInteractions(search);
    }
}
