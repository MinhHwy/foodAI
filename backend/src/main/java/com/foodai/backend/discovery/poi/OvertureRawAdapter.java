package com.foodai.backend.discovery.poi;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class OvertureRawAdapter {

    private OvertureRawAdapter() {}

    public record RawRecord(
            String overtureId,
            String name,
            BigDecimal latitude,
            BigDecimal longitude,
            List<String> categories,
            String sourceAttribution,
            BigDecimal confidence,
            Integer version,
            String address,
            String areaLabel,
            String phone,
            String websiteUrl,
            String sourceRaw) {}

    public static RawRecord extract(JsonNode node, ObjectMapper mapper) {
        String id = textOrNull(node, "id");

        String name = null;
        JsonNode namesNode = node.path("names");
        if (!namesNode.isMissingNode() && !namesNode.isNull()) {
            name = textOrNull(namesNode, "primary");
        }

        BigDecimal lat = null;
        BigDecimal lon = null;
        JsonNode coords = node.path("coordinates");
        if (coords.isArray() && coords.size() >= 2) {
            lon = coords.get(0).decimalValue();
            lat = coords.get(1).decimalValue();
        }

        List<String> categories = extractCategories(node);

        String attribution = PoiAttributionCodec.fromRawSources(node.path("sources"));

        BigDecimal confidence = decimalOrNull(node, "confidence");

        Integer version = null;
        JsonNode versionNode = node.path("version");
        if (!versionNode.isMissingNode() && !versionNode.isNull()) {
            version = versionNode.asInt();
        }

        String address = null;
        String areaLabel = null;
        JsonNode addresses = node.path("addresses");
        if (addresses.isArray() && !addresses.isEmpty()) {
            JsonNode addr = addresses.get(0);
            address = textOrNull(addr, "freeform");
            areaLabel = textOrNull(addr, "locality");
        }

        String phone = null;
        JsonNode phones = node.path("phones");
        if (phones.isArray() && !phones.isEmpty()) {
            JsonNode p = phones.get(0);
            if (!p.isNull()) phone = p.asText(null);
            if (phone != null && phone.isBlank()) phone = null;
        }

        String websiteUrl = null;
        JsonNode websites = node.path("websites");
        if (websites.isArray() && !websites.isEmpty()) {
            JsonNode w = websites.get(0);
            if (!w.isNull()) websiteUrl = w.asText(null);
            if (websiteUrl != null && websiteUrl.isBlank()) websiteUrl = null;
        }

        String sourceRaw = mapper.writeValueAsString(node);

        return new RawRecord(id, name, lat, lon, categories, attribution,
                confidence, version, address, areaLabel, phone, websiteUrl, sourceRaw);
    }

    static List<String> extractCategories(JsonNode node) {
        List<String> cats = new ArrayList<>();

        JsonNode taxonomy = node.path("taxonomy");
        if (!taxonomy.isMissingNode() && !taxonomy.isNull()) {
            String primary = textOrNull(taxonomy, "primary");
            if (primary != null) cats.add(primary);
        }

        String basicCat = textOrNull(node, "basic_category");
        if (basicCat != null && !cats.contains(basicCat)) {
            cats.add(basicCat);
        }

        if (!taxonomy.isMissingNode() && !taxonomy.isNull()) {
            JsonNode hierarchy = taxonomy.path("hierarchy");
            if (hierarchy.isArray()) {
                List<String> h = new ArrayList<>();
                for (JsonNode c : hierarchy) {
                    if (!c.isNull()) {
                        String val = c.asText(null);
                        if (val != null && !val.isBlank()) h.add(val);
                    }
                }
                Collections.reverse(h);
                for (String c : h) {
                    if (!cats.contains(c)) cats.add(c);
                }
            }
        }

        return cats;
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) return null;
        String text = child.asText();
        return (text == null || text.isBlank()) ? null : text;
    }

    private static BigDecimal decimalOrNull(JsonNode node, String field) {
        JsonNode child = node.path(field);
        if (child.isMissingNode() || child.isNull()) return null;
        return child.decimalValue();
    }
}
