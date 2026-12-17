package com.foodai.backend.discovery.poi;


import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PoiSearchService {

    public static final String SNAPSHOT_VERSION = "2026-11-18.0";
    public static final String POLICY_VERSION = PoiAssessmentService.POLICY_VERSION;

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;
    private static final int MAX_LIMIT = 20;

    private static final Map<String, List<String>> CUISINE_RAW_KEYWORDS = Map.of(
            "NOODLE_SOUP", List.of("noodle"),
            "RICE_DISH", List.of("rice"),
            "BANH_STREET_FOOD", List.of("street_food", "bakery"),
            "GRILLED_MEAT", List.of("barbecue", "grill"),
            "BRAISED_DISH", List.of("vietnamese"),
            "HOME_COOKED_SOUP", List.of("vietnamese")
    );

    private final OverturePoiRepository poiRepository;
    private final PoiNormalizer normalizer;
    private final DishSearchNormalizer dishNormalizer;

    private volatile String cachedSnapshotHash;
    private volatile long cachedPoiCount = -1;

    public PoiSearchService(OverturePoiRepository poiRepository, PoiNormalizer normalizer,
            DishSearchNormalizer dishNormalizer) {
        this.poiRepository = poiRepository;
        this.normalizer = normalizer;
        this.dishNormalizer = dishNormalizer;
    }

    public void invalidateSnapshotCache() {
        this.cachedSnapshotHash = null;
        this.cachedPoiCount = -1;
    }

    public record SearchResult(
            List<ScoredPoi> places,
            String nextCursor,
            long totalApprox,
            boolean hasMore,
            String snapshotVersion,
            String snapshotHash) {}

    public record ScoredPoi(
            OverturePoi poi,
            int textRelevance,
            Double distanceMeters,
            String matchType,
            String matchDisclaimer) {}

    public SearchResult search(
            String query,
            OverturePoi.CanonicalCategory category,
            Double lat, Double lon,
            int radiusMeters,
            boolean consent,
            String cursor,
            int limit) {

        return search(query, category, null, null, lat, lon, radiusMeters, consent, cursor, limit);
    }

    public SearchResult search(String query, OverturePoi.CanonicalCategory category, String area,
            Double lat, Double lon, int radiusMeters, boolean consent, String cursor, int limit) {
        return search(query, category, area, null, lat, lon, radiusMeters, consent, cursor, limit);
    }

    public SearchResult search(String query, OverturePoi.CanonicalCategory category, String area,
            String dishQuery,
            Double lat, Double lon, int radiusMeters, boolean consent, String cursor, int limit) {
        int effectiveLimit = Math.min(Math.max(limit, 1), MAX_LIMIT);
        String foldedQuery = query != null && !query.isBlank() ? normalizer.foldVietnamese(query) : null;
        String foldedArea = area != null && !area.isBlank() ? normalizer.foldVietnamese(area) : null;

        DishSearchNormalizer.DishSearchResult dishMeta = null;
        if (dishQuery != null && !dishQuery.isBlank()) {
            dishMeta = dishNormalizer.normalize(dishQuery);
        }

        String snapshotHash = fingerprint(java.util.Arrays.asList(computeSnapshotHash(), foldedQuery, category,
                foldedArea, dishQuery, consent, lat, lon, radiusMeters));

        if (cursor != null && !cursor.isBlank()) {
            DecodedCursor dc = decodeCursor(cursor);
            if (!snapshotHash.equals(dc.snapshotHash)) {
                throw staleCursor();
            }
        }

        boolean hasGeo = consent && lat != null && lon != null;

        List<OverturePoi> candidates = loadCandidates(
                dishMeta, category, foldedQuery, hasGeo, lat, lon, radiusMeters);

        List<ScoredPoi> scored = new ArrayList<>();
        for (OverturePoi poi : candidates) {
            if (foldedArea != null && !normalizer.foldVietnamese(
                    (poi.getAreaLabel() == null ? "" : poi.getAreaLabel()) + " "
                    + (poi.getAddress() == null ? "" : poi.getAddress())).contains(foldedArea)) continue;

            String matchType = null;
            String matchDisclaimer = null;
            int textRelevance;

            if (dishMeta != null) {
                int tier = computeDishRelevance(poi, dishMeta, foldedQuery);
                if (tier < 0) continue;
                textRelevance = tier;
                if (tier <= 2) {
                    matchType = "NAME_MATCH";
                    if ("similar".equals(dishMeta.matchType())) {
                        matchDisclaimer = "Kết quả dựa trên món tương tự ("
                                + dishMeta.queryDish() + "), chưa xác minh thực đơn cụ thể.";
                    }
                } else if (tier <= 4) {
                    matchType = "FAMILY_MATCH";
                    matchDisclaimer = "Quán có thể phục vụ món tương tự, chưa xác minh thực đơn cụ thể.";
                } else {
                    matchType = "CATEGORY_MATCH";
                    matchDisclaimer = "Quán thuộc danh mục phù hợp, chưa xác minh có bán món này.";
                }
            } else {
                textRelevance = computeTextRelevance(poi.getNameFolded(), foldedQuery);
                if (foldedQuery != null && textRelevance < 0) continue;
            }

            Double distance = null;
            if (hasGeo) {
                distance = haversine(lat, lon,
                        poi.getLatitude().doubleValue(), poi.getLongitude().doubleValue());
                if (distance > radiusMeters) continue;
            }

            scored.add(new ScoredPoi(poi, textRelevance, distance, matchType, matchDisclaimer));
        }

        scored.sort(poiComparator());

        int startIndex = 0;
        if (cursor != null && !cursor.isBlank()) {
            DecodedCursor dc = decodeCursor(cursor);
            startIndex = findCursorPosition(scored, dc);
        }

        int endIndex = Math.min(startIndex + effectiveLimit, scored.size());
        List<ScoredPoi> page = scored.subList(startIndex, endIndex);
        boolean hasMore = endIndex < scored.size();

        String nextCursor = null;
        if (hasMore && !page.isEmpty()) {
            ScoredPoi last = page.get(page.size() - 1);
            nextCursor = encodeCursor(last, snapshotHash);
        }

        long totalApprox = scored.size();

        return new SearchResult(page, nextCursor, totalApprox, hasMore,
                SNAPSHOT_VERSION, snapshotHash);
    }

    private List<OverturePoi> loadCandidates(
            DishSearchNormalizer.DishSearchResult dishMeta,
            OverturePoi.CanonicalCategory category,
            String foldedQuery,
            boolean hasGeo, Double lat, Double lon, int radiusMeters) {

        if (dishMeta != null) {
            Set<OverturePoi.CanonicalCategory> queryCategories = category != null
                    ? Set.of(category) : dishMeta.poiCategories();

            List<OverturePoi> candidates;
            if (hasGeo) {
                BigDecimal[] bbox = computeBoundingBox(lat, lon, radiusMeters);
                candidates = new ArrayList<>(poiRepository.findAssessedByCategoriesInBoundingBox(
                        queryCategories, bbox[0], bbox[1], bbox[2], bbox[3]));
                if (foldedQuery != null) {
                    candidates = mergeUnique(candidates,
                            poiRepository.findAssessedByNameFoldedInBoundingBox(
                                    category, foldedQuery, bbox[0], bbox[1], bbox[2], bbox[3]));
                }
                if (category == null) {
                    for (String term : buildDishNameSearchTerms(dishMeta)) {
                        candidates = mergeUnique(candidates,
                                poiRepository.findAssessedByNameFoldedInBoundingBox(
                                        null, term, bbox[0], bbox[1], bbox[2], bbox[3]));
                    }
                }
            } else {
                candidates = new ArrayList<>(poiRepository.findAssessedByCategories(queryCategories));
                if (foldedQuery != null) {
                    candidates = mergeUnique(candidates,
                            poiRepository.findAssessedByNameFolded(category, foldedQuery));
                }
                if (category == null) {
                    for (String term : buildDishNameSearchTerms(dishMeta)) {
                        candidates = mergeUnique(candidates,
                                poiRepository.findAssessedByNameFolded(null, term));
                    }
                }
            }
            return candidates;
        }

        if (foldedQuery != null) {
            if (hasGeo) {
                BigDecimal[] bbox = computeBoundingBox(lat, lon, radiusMeters);
                return poiRepository.findAssessedByNameFoldedInBoundingBox(
                        category, foldedQuery, bbox[0], bbox[1], bbox[2], bbox[3]);
            }
            return poiRepository.findAssessedByNameFolded(category, foldedQuery);
        }

        if (hasGeo) {
            BigDecimal[] bbox = computeBoundingBox(lat, lon, radiusMeters);
            return poiRepository.findAssessedInBoundingBox(
                    category, bbox[0], bbox[1], bbox[2], bbox[3]);
        }

        // No text filter, no geo, optional category only.
        // When category is null this loads all assessed POIs (full scan).
        return poiRepository.findAssessedByCategory(category);
    }

    private List<String> buildDishNameSearchTerms(DishSearchNormalizer.DishSearchResult dishMeta) {
        List<String> terms = new ArrayList<>();
        String queryFolded = normalizer.foldVietnamese(dishMeta.queryDish());
        if (queryFolded.length() >= 3) terms.add(queryFolded);

        String nameFolded = normalizer.foldVietnamese(dishMeta.dishName());
        if (!nameFolded.equals(queryFolded) && nameFolded.length() >= 3 && !terms.contains(nameFolded)) {
            terms.add(nameFolded);
        }

        for (String alias : dishMeta.aliases()) {
            String af = normalizer.foldVietnamese(alias);
            if (af.length() >= 3 && !terms.contains(af)) terms.add(af);
        }

        for (String token : dishMeta.familyTokens()) {
            String tf = normalizer.foldVietnamese(token);
            if (tf.length() >= 3 && !terms.contains(tf)) terms.add(tf);
        }
        return terms;
    }

    private int computeDishRelevance(OverturePoi poi, DishSearchNormalizer.DishSearchResult dishMeta,
            String foldedQuery) {
        String nameFolded = poi.getNameFolded();
        if (nameFolded == null) nameFolded = "";

        if (foldedQuery != null) {
            int direct = computeTextRelevance(nameFolded, foldedQuery);
            if (direct >= 0) return direct;
        }

        boolean isSimilar = "similar".equals(dishMeta.matchType());

        String dishNameFolded = normalizer.foldVietnamese(dishMeta.dishName());
        int dishNameDirect = computePhraseRelevance(nameFolded, dishNameFolded);
        if (dishNameDirect >= 0) return dishNameDirect;

        String queryDishFolded = normalizer.foldVietnamese(dishMeta.queryDish());
        if (!queryDishFolded.equals(dishNameFolded)) {
            int qDirect = computePhraseRelevance(nameFolded, queryDishFolded);
            if (qDirect >= 0) {
                return isSimilar ? 3 : qDirect;
            }
        }

        for (String alias : dishMeta.aliases()) {
            String aliasFolded = normalizer.foldVietnamese(alias);
            int aliasDirect = computePhraseRelevance(nameFolded, aliasFolded);
            if (aliasDirect >= 0) return aliasDirect;
        }

        for (String token : dishMeta.familyTokens()) {
            String foldedToken = normalizer.foldVietnamese(token);
            if (matchesTokenBoundary(nameFolded, foldedToken)) return 3;
        }

        String rawCategories = poi.getRawCategories();
        if (rawCategories != null && matchesCuisineKeywords(rawCategories, dishMeta.cuisineCategory())) {
            return 4;
        }

        if (poi.getCanonicalCategory() != null && dishMeta.poiCategories().contains(poi.getCanonicalCategory())) {
            String cuisine = dishMeta.cuisineCategory();
            if ("BRAISED_DISH".equals(cuisine) || "HOME_COOKED_SOUP".equals(cuisine) || isSimilar) {
                return -1;
            }
            return 5;
        }

        return -1;
    }

    static boolean matchesTokenBoundary(String text, String token) {
        if (token.isEmpty()) return false;
        int idx = 0;
        while ((idx = text.indexOf(token, idx)) >= 0) {
            boolean startOk = idx == 0 || text.charAt(idx - 1) == ' ';
            int end = idx + token.length();
            boolean endOk = end == text.length() || text.charAt(end) == ' ';
            if (startOk && endOk) return true;
            idx++;
        }
        return false;
    }

    private static boolean matchesCuisineKeywords(String rawCategories, String cuisineCategory) {
        List<String> keywords = CUISINE_RAW_KEYWORDS.getOrDefault(cuisineCategory, List.of());
        if (keywords.isEmpty()) return false;
        String lower = rawCategories.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (lower.contains(kw)) return true;
        }
        return false;
    }

    int computePhraseRelevance(String nameFolded, String phrase) {
        if (phrase == null || phrase.isEmpty()) return 0;
        if (nameFolded == null) return -1;
        if (nameFolded.equals(phrase)) return 0;
        if (nameFolded.startsWith(phrase)
                && (nameFolded.length() == phrase.length() || nameFolded.charAt(phrase.length()) == ' ')) return 1;
        if (matchesTokenBoundary(nameFolded, phrase)) return 2;
        return -1;
    }

    private static List<OverturePoi> mergeUnique(List<OverturePoi> primary, List<OverturePoi> secondary) {
        Set<Long> seen = new HashSet<>(primary.size());
        for (OverturePoi p : primary) seen.add(p.getId());
        List<OverturePoi> merged = new ArrayList<>(primary);
        for (OverturePoi p : secondary) {
            if (seen.add(p.getId())) merged.add(p);
        }
        return merged;
    }

    int computeTextRelevance(String nameFolded, String foldedQuery) {
        if (foldedQuery == null || foldedQuery.isEmpty()) return 0;
        if (nameFolded == null) return -1;
        if (nameFolded.equals(foldedQuery)) return 0;
        if (nameFolded.startsWith(foldedQuery)) return 1;
        if (nameFolded.contains(foldedQuery)) return 2;
        return -1;
    }

    private static Comparator<ScoredPoi> poiComparator() {
        return Comparator.comparingInt(ScoredPoi::textRelevance)
                .thenComparing((a, b) -> {
                    if (a.distanceMeters == null && b.distanceMeters == null) return 0;
                    if (a.distanceMeters == null) return 1;
                    if (b.distanceMeters == null) return -1;
                    return Double.compare(a.distanceMeters, b.distanceMeters);
                })
                .thenComparing((a, b) -> {
                    BigDecimal ca = a.poi.getSourceConfidence();
                    BigDecimal cb = b.poi.getSourceConfidence();
                    if (ca == null && cb == null) return 0;
                    if (ca == null) return 1;
                    if (cb == null) return -1;
                    return cb.compareTo(ca);
                })
                .thenComparingLong(sp -> sp.poi.getId());
    }

    private int findCursorPosition(List<ScoredPoi> sorted, DecodedCursor dc) {
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).poi.getId().equals(dc.lastId)) {
                return i + 1;
            }
        }
        throw staleCursor();
    }

    static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_METERS * c;
    }

    private static BigDecimal[] computeBoundingBox(double lat, double lon, int radiusMeters) {
        double latDelta = radiusMeters / EARTH_RADIUS_METERS * (180.0 / Math.PI);
        double lonDelta = latDelta / Math.cos(Math.toRadians(lat));
        return new BigDecimal[]{
                BigDecimal.valueOf(lat - latDelta).setScale(7, RoundingMode.HALF_UP),
                BigDecimal.valueOf(lat + latDelta).setScale(7, RoundingMode.HALF_UP),
                BigDecimal.valueOf(lon - lonDelta).setScale(7, RoundingMode.HALF_UP),
                BigDecimal.valueOf(lon + lonDelta).setScale(7, RoundingMode.HALF_UP)
        };
    }

    String computeSnapshotHash() {
        String cached = this.cachedSnapshotHash;
        if (cached != null) return cached;

        if (poiRepository.countByProviderId("overture-dn") == 0) throw PoiPlacesException.unavailable();
        List<OverturePoi> published = new ArrayList<>(poiRepository.findAssessedByCategory(null));
        published.sort(Comparator.comparingLong(OverturePoi::getId));
        List<Object> fields = new ArrayList<>();
        fields.add(SNAPSHOT_VERSION);
        fields.add(POLICY_VERSION);
        for (OverturePoi p : published) {
            fields.addAll(java.util.Arrays.asList(p.getId(), p.getOvertureId(), p.getName(), p.getNameFolded(),
                    p.getCanonicalCategory(), p.getRawCategories(), p.getAddress(), p.getAreaLabel(),
                    p.getLatitude(), p.getLongitude(), p.getSourceConfidence(), p.getSourceAttribution(),
                    p.getPhone(), p.getOperationalStatus(), p.getMenuEvidence(), p.getUpdatedAt()));
        }
        String hash = fingerprint(fields);
        this.cachedSnapshotHash = hash;
        this.cachedPoiCount = published.size();
        return hash;
    }

    private static String fingerprint(List<?> fields) {
        try {
            var hash = java.security.MessageDigest.getInstance("SHA-256");
            for (Object field : fields) {
                hash.update((byte) (field == null ? 0 : 1));
                byte[] bytes = String.valueOf(field).getBytes(StandardCharsets.UTF_8);
                hash.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                hash.update(bytes);
            }
            return java.util.HexFormat.of().formatHex(hash.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static PoiPlacesException staleCursor() {
        return PoiPlacesException.badRequest("STALE_CURSOR", "Dữ liệu đã được cập nhật. Vui lòng tìm kiếm lại.");
    }

    private static String encodeCursor(ScoredPoi sp, String snapshotHash) {
        String raw = sp.textRelevance
                + "|" + (sp.distanceMeters != null ? String.format(java.util.Locale.ROOT, "%.2f", sp.distanceMeters) : "")
                + "|" + (sp.poi.getSourceConfidence() != null ? sp.poi.getSourceConfidence().toPlainString() : "")
                + "|" + sp.poi.getId()
                + "|" + snapshotHash;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static DecodedCursor decodeCursor(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", -1);
            if (parts.length != 5) {
                throw PoiPlacesException.badRequest("INVALID_FILTER", "Cursor không hợp lệ.");
            }
            DecodedCursor decoded = new DecodedCursor(
                    Integer.parseInt(parts[0]),
                    parts[1].isEmpty() ? null : Double.parseDouble(parts[1]),
                    parts[2].isEmpty() ? null : new BigDecimal(parts[2]),
                    Long.parseLong(parts[3]),
                    parts[4]
            );
            if (decoded.textRelevance < 0 || decoded.textRelevance > 5 || decoded.lastId <= 0
                    || (decoded.distance != null && (!Double.isFinite(decoded.distance) || decoded.distance < 0))
                    || (decoded.confidence != null && (decoded.confidence.signum() < 0
                        || decoded.confidence.compareTo(BigDecimal.ONE) > 0))
                    || !decoded.snapshotHash.matches("(?:[a-f0-9]{8}|[a-f0-9]{64})")) {
                throw new IllegalArgumentException("Invalid cursor tuple");
            }
            return decoded;
        } catch (IllegalArgumentException e) {
            throw PoiPlacesException.badRequest("INVALID_FILTER", "Cursor không hợp lệ.");
        }
    }

    private record DecodedCursor(
            int textRelevance,
            Double distance,
            BigDecimal confidence,
            Long lastId,
            String snapshotHash) {}

}
