package com.foodai.backend.discovery.poi;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.Map;

/** Exact snapshot and conflict pin; constructing it is not authorization to write a database. */
public record PoiImportScope(String snapshotHash, Set<String> snapshotIds, PoiConflictData conflicts) {
    public static final String PILOT_SNAPSHOT_SHA256 = "032fab92582345ea7de66ec4606d67319acba15a3e814cb16b27ebcd43777ecd";
    public static final Map<String, String> PILOT_CONFLICT_SHA256 = Map.of(
            "duplicates", "c2fa5896bc80bc019be7a95f1aab53b0f526796df75aadd53730288d32b62429",
            "spatial", "2ac5e4562d1b5d6b470b24c1229165030041126c870aaa5e61de9e1aee462f0e",
            "reviews", "0bc0be97330e2f33da763391039c0e284318bee71f9e9a0c988a173e180941b8");
    public PoiImportScope {
        if (snapshotHash == null || !snapshotHash.matches("[a-f0-9]{64}") || snapshotIds.isEmpty() || conflicts == null)
            throw new IllegalArgumentException("An exact snapshot hash, IDs and conflict inputs are required");
        snapshotIds = Set.copyOf(snapshotIds);
    }

    public static PoiImportScope pin(Path snapshot, String expectedHash, PoiConflictData conflicts) throws IOException {
        return pin(snapshot, expectedHash, conflicts, PILOT_CONFLICT_SHA256);
    }

    public static PoiImportScope pin(Path snapshot, String expectedHash, PoiConflictData conflicts,
            Map<String, String> expectedConflictHashes) throws IOException {
        if (!expectedConflictHashes.keySet().equals(PILOT_CONFLICT_SHA256.keySet())
                || expectedConflictHashes.values().stream().anyMatch(h -> h == null || !h.matches("[a-f0-9]{64}"))
                || !expectedConflictHashes.equals(conflicts.inputHashes())) {
            throw new IOException("Conflict inputs do not match explicitly pinned evidence hashes");
        }
        byte[] bytes = Files.readAllBytes(snapshot);
        if (expectedHash == null || !expectedHash.matches("[a-f0-9]{64}") || !expectedHash.equals(sha256(bytes))) {
            throw new IOException("Snapshot does not match the explicitly pinned SHA256");
        }
        JsonNode root = new ObjectMapper().readTree(bytes);
        if (!root.isArray() || root.isEmpty()) throw new IOException("Snapshot must be a nonempty raw array");
        Set<String> ids = new HashSet<>();
        for (JsonNode row : root) {
            String id = row.path("id").asText(null);
            if (id == null || id.isBlank() || !ids.add(id)) throw new IOException("Missing or repeated snapshot ID");
            JsonNode c = row.path("coordinates");
            if (!c.isArray() || c.size() != 2 || !c.get(0).isNumber() || !c.get(1).isNumber()
                    || !inBbox(c.get(1).asDouble(), c.get(0).asDouble())) {
                throw new IOException("Snapshot record outside authorized geographic scope: " + id);
            }
        }
        if (!ids.containsAll(conflicts.allIds())) throw new IOException("Conflict evidence references records outside snapshot");
        return new PoiImportScope(expectedHash, ids, conflicts);
    }

    public void verify(byte[] input) throws IOException {
        if (!snapshotHash.equals(sha256(input))) throw new IOException("Import input is outside the pinned snapshot");
    }

    public static boolean inBbox(double lat, double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon) && lat >= 15.95 && lat <= 16.15 && lon >= 108.10 && lon <= 108.30;
    }

    public void requireOwned(OverturePoi poi) {
        if (!snapshotIds.contains(poi.getOvertureId()) || !"overture-dn".equals(poi.getProviderId())
                || poi.getLatitude() == null || poi.getLongitude() == null
                || !inBbox(poi.getLatitude().doubleValue(), poi.getLongitude().doubleValue())) {
            throw new IllegalStateException("Existing POI is outside authorized provider/snapshot/geographic scope");
        }
    }

    /** Matches pilot category selection; does not widen candidates using runtime aliases. */
    public static String pilotCategory(JsonNode row) {
        Set<String> cats = new HashSet<>();
        JsonNode t = row.path("taxonomy");
        for (JsonNode value : new JsonNode[]{row.path("basic_category"), t.path("primary")}) {
            if (value.isString()) cats.add(value.asText());
        }
        for (String field : new String[]{"hierarchy", "alternates"}) {
            if (t.path(field).isArray()) for (JsonNode v : t.path(field)) if (v.isString()) cats.add(v.asText());
        }
        if (cats.contains("food_court")) return "FOOD_COURT";
        if (cats.contains("fast_food_restaurant") || cats.contains("fast_food")) return "FAST_FOOD";
        if (cats.stream().anyMatch(Set.of("cafe", "coffee_shop", "coffeehouse", "tea_house", "tea_room")::contains)) return "CAFE";
        if (cats.contains("restaurant") || cats.stream().anyMatch(c -> c.endsWith("_restaurant"))) return "RESTAURANT";
        return null;
    }

    public static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 unavailable", ex); }
    }
}
