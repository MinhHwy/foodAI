package com.foodai.backend.recommendation;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GeminiContextValidator {
    private static final Logger log = LoggerFactory.getLogger(GeminiContextValidator.class);

    private final String apiKey;
    private final String model;
    private final int timeoutMs;
    private final long cacheTtlMs;
    private final int maxCandidates;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient;
    private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    public GeminiContextValidator(String apiKey, String model, int timeoutMs, long cacheTtlMinutes, int maxCandidates) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutMs = timeoutMs;
        this.cacheTtlMs = cacheTtlMinutes * 60_000L;
        this.maxCandidates = maxCandidates;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
    }

    public int maxCandidates() {
        return maxCandidates;
    }

    public List<MealContextResult> validateBatch(List<String> dishNames, String mealContext) {
        if (apiKey == null || apiKey.isBlank()) {
            return dishNames.stream().map(n -> MealContextResult.fallback()).toList();
        }
        List<MealContextResult> results = new ArrayList<>(dishNames.size());
        List<Integer> missIndices = new ArrayList<>();
        for (int i = 0; i < dishNames.size(); i++) {
            String key = cacheKey(dishNames.get(i), mealContext);
            CacheEntry entry = cache.get(key);
            if (entry != null && !entry.isExpired()) {
                results.add(new MealContextResult(entry.result.classification(), entry.result.confidence(),
                        entry.result.reason(), ResultSource.CACHE));
            } else {
                results.add(null);
                missIndices.add(i);
            }
        }
        if (missIndices.isEmpty()) return results;

        List<CompletableFuture<MealContextResult>> futures = new ArrayList<>(missIndices.size());
        for (int idx : missIndices) {
            final String dish = dishNames.get(idx);
            final String ctx = mealContext;
            futures.add(CompletableFuture.supplyAsync(() -> callGemini(dish, ctx), executor));
        }

        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(timeoutMs + 1000L, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.warn("Gemini batch timeout/error: {}", e.getMessage());
        }

        for (int i = 0; i < missIndices.size(); i++) {
            int originalIdx = missIndices.get(i);
            MealContextResult result;
            try {
                result = futures.get(i).getNow(MealContextResult.fallback());
            } catch (Exception e) {
                result = MealContextResult.fallback();
            }
            results.set(originalIdx, result);
            if (result.source() == ResultSource.GEMINI) {
                String key = cacheKey(dishNames.get(originalIdx), mealContext);
                cache.put(key, new CacheEntry(result, System.currentTimeMillis() + cacheTtlMs));
            }
        }
        return results;
    }

    private MealContextResult callGemini(String dishName, String mealContext) {
        try {
            return callGeminiWithRetry(dishName, mealContext, false);
        } catch (Exception e) {
            log.warn("Gemini call failed for '{}': {}", dishName, e.getMessage());
            return MealContextResult.fallback();
        }
    }

    private MealContextResult callGeminiWithRetry(String dishName, String mealContext, boolean isRetry) throws Exception {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;

        String prompt = "Classify whether the dish \"" + escapeJson(dishName)
                + "\" is suitable for " + escapeJson(mealContext)
                + " in Vietnamese cuisine. Respond with JSON only.";

        String requestBody = mapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseSchema", Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "classification", Map.of("type", "STRING", "enum", List.of("SUITABLE", "UNKNOWN", "LESS_SUITABLE")),
                                        "confidence", Map.of("type", "NUMBER"),
                                        "reason", Map.of("type", "STRING")
                                ),
                                "required", List.of("classification", "confidence")
                        )
                )
        ));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofMillis(timeoutMs))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();

        if (status == 429 || status == 400 || status == 401 || status == 403) {
            log.warn("Gemini returned {} for '{}', no retry", status, dishName);
            return MealContextResult.fallback();
        }
        if (status >= 500 && !isRetry) {
            log.warn("Gemini returned {}, retrying once for '{}'", status, dishName);
            return callGeminiWithRetry(dishName, mealContext, true);
        }
        if (status >= 400) {
            return MealContextResult.fallback();
        }

        return parseResponse(response.body());
    }

    private MealContextResult parseResponse(String body) {
        try {
            JsonNode root = mapper.readTree(body);
            JsonNode candidates = root.get("candidates");
            if (candidates == null || !candidates.isArray() || candidates.isEmpty()) {
                return MealContextResult.fallback();
            }
            JsonNode content = candidates.get(0).get("content");
            if (content == null) return MealContextResult.fallback();
            JsonNode parts = content.get("parts");
            if (parts == null || !parts.isArray() || parts.isEmpty()) return MealContextResult.fallback();
            String jsonText = parts.get(0).path("text").asText(null);
            if (jsonText == null || jsonText.isBlank()) return MealContextResult.fallback();

            JsonNode parsed = mapper.readTree(jsonText);
            String classStr = parsed.path("classification").asText(null);
            if (classStr == null) return MealContextResult.fallback();

            MealClassification classification;
            try {
                classification = MealClassification.valueOf(classStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return MealContextResult.fallback();
            }
            double confidence = Math.max(0.0, Math.min(1.0, parsed.path("confidence").asDouble(0.0)));
            String reason = parsed.path("reason").asText(null);
            return new MealContextResult(classification, confidence, reason, ResultSource.GEMINI);
        } catch (Exception e) {
            log.warn("Failed to parse Gemini response: {}", e.getMessage());
            return MealContextResult.fallback();
        }
    }

    private static String cacheKey(String dishName, String mealContext) {
        return (dishName == null ? "" : dishName.trim().toLowerCase(Locale.ROOT))
                + "|" + (mealContext == null ? "" : mealContext.trim().toLowerCase(Locale.ROOT));
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private record CacheEntry(MealContextResult result, long expiresAt) {
        boolean isExpired() { return System.currentTimeMillis() > expiresAt; }
    }
}
