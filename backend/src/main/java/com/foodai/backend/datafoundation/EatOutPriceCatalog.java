package com.foodai.backend.datafoundation;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import tools.jackson.databind.*;
import com.foodai.backend.datafoundation.DataModel.EatOutPriceRange;

/** Local dish estimates only. No provider calls, restaurant pricing or inferred missing prices. */
public final class EatOutPriceCatalog {
    public static final String RESOURCE = "/data/eat-out-prices.v1.json";
    public static final String SHA256 = "6ea818e45625871c63e12f35b5cb17251a0eb80da2aabae869b5b2f4a9eca167";
    public static final String REGION = "DN_PILOT";
    public static final String SOURCE = "ESTIMATED_DISH_CATALOG";
    public enum ServingUnit { BOWL, SANDWICH, PORTION, PIECE }
    public record Quote(String dishKey, String nameVi, EatOutPriceRange prices, int servings,
                        ServingUnit servingUnit, String estimationBasis, String sourceUrl, LocalDate retrievedOn) {}

    private final String version;
    private final Instant updatedAt;
    private final Instant validUntil;
    private final List<Quote> quotes;

    private EatOutPriceCatalog(String version, Instant updatedAt, Instant validUntil, List<Quote> quotes) {
        this.version = version;
        this.updatedAt = updatedAt;
        this.validUntil = validUntil;
        this.quotes = List.copyOf(quotes);
    }
    public String version() { return version; }
    public String region() { return REGION; }
    public Instant updatedAt() { return updatedAt; }
    public Instant validUntil() { return validUntil; }
    public List<Quote> quotes() { return quotes; }

    /** Exact canonical key or Vietnamese name only; never fuzzy-match another dish. */
    public Optional<Quote> find(String dishKeyOrName, String region, Instant now) {
        Objects.requireNonNull(now, "now");
        if (!REGION.equals(region) || now.isBefore(updatedAt) || !now.isBefore(validUntil)
                || dishKeyOrName == null) return Optional.empty();
        String identity = dishKeyOrName.strip();
        return quotes.stream().filter(q -> q.dishKey().equals(identity)
                || q.nameVi().equalsIgnoreCase(identity)).findFirst();
    }
    public String regionNotice(String requestedRegion) {
        return REGION.equals(requestedRegion) ? null
                : "Giá ăn ngoài chỉ là ước tính tham khảo tại Đà Nẵng (DN_PILOT); chưa có giá cho vùng đã chọn.";
    }
    public String catalogExpiryNotice(Instant now) {
        Objects.requireNonNull(now, "now");
        if (now.isBefore(updatedAt)) return "Bảng giá ăn ngoài chưa có hiệu lực.";
        if (!now.isBefore(validUntil)) return "Bảng giá ăn ngoài đã hết hạn; chưa đủ dữ liệu giá hiện hành.";
        return !now.isBefore(validUntil.minus(Duration.ofDays(30)))
                ? "Bảng giá ăn ngoài ước tính sắp hết hạn (2026-12-31)." : null;
    }
    public static EatOutPriceCatalog loadDefault() {
        try (var stream = EatOutPriceCatalog.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IllegalStateException("Eat Out catalog resource missing");
            return read(stream.readNBytes(1024 * 1024 + 1), SHA256);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read Eat Out catalog", failure);
        }
    }
    /** Hash normalizes CRLF to LF, matching the existing Cook Home catalog mechanism. */
    public static EatOutPriceCatalog read(byte[] bytes, String expectedHash) {
        try {
            if (bytes == null || bytes.length > 1024 * 1024 || expectedHash == null
                    || !expectedHash.matches("[a-f0-9]{64}")) throw invalid();
            byte[] normalized = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .getBytes(StandardCharsets.UTF_8);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalized));
            if (!hash.equals(expectedHash)) throw invalid();
            JsonNode root = new ObjectMapper().readTree(normalized);
            if (!REGION.equals(text(root, "region")) || !SOURCE.equals(text(root, "source"))
                    || !"ESTIMATED".equals(text(root, "verificationStatus"))
                    || !root.path("entries").isArray() || root.path("entries").size() > 1000) throw invalid();
            Instant updated = Instant.parse(text(root, "updatedAt"));
            Instant until = Instant.parse(text(root, "validUntil"));
            if (!until.isAfter(updated)) throw invalid();
            var quotes = new ArrayList<Quote>();
            var keys = new HashSet<String>();
            var names = new HashSet<String>();
            for (JsonNode item : root.path("entries")) {
                String key = text(item, "dishKey"), name = text(item, "nameVi");
                if (!key.matches("[a-z0-9_]+") || !keys.add(key) || !names.add(name.toLowerCase(Locale.ROOT))
                        || !"ESTIMATED".equals(text(item, "verificationStatus"))
                        || !item.path("servings").isInt() || item.path("servings").asInt() != 1) throw invalid();
                var prices = new EatOutPriceRange(amount(item, "min"), amount(item, "max"),
                        text(item, "currency"), text(item, "source"));
                String sourceUrl = text(item, "sourceUrl");
                var uri = java.net.URI.create(sourceUrl);
                if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) throw invalid();
                LocalDate retrieved = LocalDate.parse(text(item, "retrievedOn"));
                if (retrieved.isAfter(updated.atZone(ZoneId.of("Asia/Bangkok")).toLocalDate())) throw invalid();
                quotes.add(new Quote(key, name, prices, 1, ServingUnit.valueOf(text(item, "servingUnit")),
                        text(item, "estimationBasis"), sourceUrl, retrieved));
            }
            return new EatOutPriceCatalog(text(root, "catalogVersion"), updated, until, quotes);
        } catch (Exception failure) {
            throw new IllegalArgumentException("Invalid or unpinned Eat Out catalog", failure);
        }
    }
    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isString() || value.asString().isBlank() || value.asString().length() > 2048) throw invalid();
        return value.asString();
    }
    private static BigDecimal amount(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) throw invalid();
        BigDecimal amount = value.decimalValue();
        if (amount.signum() <= 0 || amount.compareTo(new BigDecimal("100000000")) > 0 || amount.scale() > 2) throw invalid();
        return amount;
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid Eat Out catalog"); }
}
