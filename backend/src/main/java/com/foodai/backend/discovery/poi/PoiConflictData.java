package com.foodai.backend.discovery.poi;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Immutable, validated conflict inputs shared by CLI and import. No venue IDs in code. */
public record PoiConflictData(Set<String> duplicateIds, Set<String> spatialIds,
        Set<String> typeIds, Set<String> branchIds, Map<String, String> inputHashes) {
    public PoiConflictData {
        duplicateIds = Set.copyOf(duplicateIds); spatialIds = Set.copyOf(spatialIds);
        typeIds = Set.copyOf(typeIds); branchIds = Set.copyOf(branchIds);
        inputHashes = Map.copyOf(inputHashes);
    }

    public static PoiConflictData load(Path duplicates, Path spatial, Path reviews) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        byte[] d = Files.readAllBytes(duplicates), s = Files.readAllBytes(spatial), t = Files.readAllBytes(reviews);
        JsonNode groups = mapper.readTree(d).path("groups"), pairs = mapper.readTree(s), review = mapper.readTree(t);
        require(groups.isObject() && !groups.isEmpty(), "duplicates.groups must be a nonempty object");
        Set<String> duplicateIds = new HashSet<>(), spatialIds = new HashSet<>(), type = new HashSet<>(), branch = new HashSet<>();
        for (var entry : groups.properties()) {
            JsonNode ids = entry.getValue();
            require(!entry.getKey().isBlank() && ids.isArray() && ids.size() >= 2, "Invalid source-ID group");
            Set<String> unique = new HashSet<>();
            for (JsonNode id : ids) require(unique.add(id(id)), "Repeated ID within source group");
            duplicateIds.addAll(unique);
        }
        require(pairs.isArray() && !pairs.isEmpty(), "spatial conflicts must be a nonempty array");
        Set<String> pairKeys = new HashSet<>();
        for (JsonNode pair : pairs) {
            String a = id(pair.path("a")), b = id(pair.path("b"));
            require(!a.equals(b), "Spatial pair must reference two distinct records");
            String key = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
            require(pairKeys.add(key), "Repeated spatial pair");
            require(pair.path("meters").isNumber() && Double.isFinite(pair.path("meters").asDouble())
                    && pair.path("meters").asDouble() >= 0, "Invalid pair distance");
            spatialIds.add(a); spatialIds.add(b);
        }
        JsonNode records = review.path("records");
        require(review.isObject() && review.path("checkedAt").isString() && records.isArray(), "Invalid review evidence schema");
        try { java.time.LocalDate.parse(review.path("checkedAt").asText()); }
        catch (java.time.DateTimeException ex) { throw new IOException("Invalid review evidence date", ex); }
        Set<String> reviewed = new HashSet<>();
        for (JsonNode row : records) {
            String id = id(row.path("id"));
            require(reviewed.add(id), "Repeated review ID");
            String result = id(row.path("result"));
            switch (result) {
                case "STRONG_TYPE_CONFLICT" -> type.add(id);
                case "STRONG_BRANCH_CONFLICT" -> branch.add(id);
                case "SUBTYPE_REVIEW" -> type.add(id); // unresolved subtype is a type hold, not a verification.
                default -> throw new IOException("Unsupported review result: " + result);
            }
        }
        return new PoiConflictData(duplicateIds, spatialIds, type, branch,
                Map.of("duplicates", PoiImportScope.sha256(d), "spatial", PoiImportScope.sha256(s),
                        "reviews", PoiImportScope.sha256(t)));
    }

    public Set<String> allIds() {
        Set<String> ids = new HashSet<>(duplicateIds);
        ids.addAll(spatialIds); ids.addAll(typeIds); ids.addAll(branchIds);
        return Set.copyOf(ids);
    }

    private static String id(JsonNode value) throws IOException {
        require(value.isString() && !value.asText().isBlank(), "Conflict ID/result must be a nonblank string");
        return value.asText();
    }

    private static void require(boolean valid, String message) throws IOException {
        if (!valid) throw new IOException(message);
    }
}
