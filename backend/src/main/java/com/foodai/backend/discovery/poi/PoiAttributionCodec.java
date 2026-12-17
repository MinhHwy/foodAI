package com.foodai.backend.discovery.poi;

import com.foodai.backend.discovery.DiscoveryContract;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;

/** Contract v2 representation. Original source fields remain unchanged in source_raw. */
public final class PoiAttributionCodec {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Map<String, String> LICENSES = Map.of(
            "meta", "CDLA-Permissive-2.0", "Microsoft", "CDLA-Permissive-2.0",
            "Overture", "CDLA-Permissive-2.0", "Foursquare", "Apache-2.0",
            "AllThePlaces", "CC0-1.0");
    private static final Map<String, String> URLS = Map.of(
            "CDLA-Permissive-2.0", "https://cdla.dev/permissive-2-0/",
            "Apache-2.0", "https://www.apache.org/licenses/LICENSE-2.0",
            "CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/");

    private PoiAttributionCodec() {}

    public static String fromRawSources(JsonNode sources) {
        if (!sources.isArray() || sources.isEmpty()) return null;
        var entries = new ArrayList<DiscoveryContract.PoiSource>();
        for (JsonNode s : sources) {
            String license = text(s, "license");
            entries.add(new DiscoveryContract.PoiSource(text(s, "dataset"), text(s, "record_id"),
                    text(s, "property"), license, license == null ? null : URLS.get(license), text(s, "update_time")));
        }
        return MAPPER.writeValueAsString(new DiscoveryContract.PoiAttribution(
                "Overture Maps Foundation", "MULTIPLE_SOURCE_LICENSES", PoiSearchService.SNAPSHOT_VERSION,
                null, entries));
    }

    public static boolean valid(String json) {
        if (json == null || json.isBlank()) return false;
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isObject() || !"Overture Maps Foundation".equals(text(root, "sourceName"))
                    || !"MULTIPLE_SOURCE_LICENSES".equals(text(root, "license"))
                    || !PoiSearchService.SNAPSHOT_VERSION.equals(text(root, "release"))
                    || !root.has("checkedAt") || !root.get("checkedAt").isNull()) return false;
            JsonNode sources = root.path("sources");
            if (!sources.isArray() || sources.isEmpty()) return false;
            boolean businessSource = false;
            for (JsonNode source : sources) {
                String name = text(source, "sourceName"), license = text(source, "license");
                if (name == null || license == null || !license.equals(LICENSES.get(name))
                        || !URLS.get(license).equals(text(source, "licenseUrl"))) return false;
                String property = text(source, "property"), recordId = text(source, "recordId");
                if (property == null) return false;
                if ("Overture".equals(name)) {
                    if (!"/properties/confidence".equals(property)) return false;
                } else {
                    if (!property.isEmpty() || recordId == null || recordId.isBlank()) return false;
                    businessSource = true;
                }
                String updated = text(source, "updateTime");
                if (updated == null) return false;
                Instant.parse(updated);
            }
            return businessSource;
        } catch (IllegalArgumentException | java.time.DateTimeException | tools.jackson.core.JacksonException ex) {
            return false; // Invalid external payload is an assessment rejection, never a guessed license.
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isString() ? value.asText() : null;
    }
}
