package com.foodai.backend.discovery.poi;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class PoiAssessmentService {

    public static final String POLICY_VERSION = "POI_QA_V1";

    private static final BigDecimal LAT_MIN = new BigDecimal("15.95");
    private static final BigDecimal LAT_MAX = new BigDecimal("16.15");
    private static final BigDecimal LON_MIN = new BigDecimal("108.10");
    private static final BigDecimal LON_MAX = new BigDecimal("108.30");
    private static final int GENERIC_NAME_MAX_LENGTH = 3;
    private static final BigDecimal LOW_CONFIDENCE_THRESHOLD = new BigDecimal("0.3");

    private volatile Set<String> knownDuplicateOvertureIds = null;
    private volatile Set<String> spatialConflictOvertureIds = null;
    private volatile Set<String> typeConflictOvertureIds = null;
    private volatile Set<String> branchConflictOvertureIds = null;
    private volatile boolean conflictDataLoaded = false;

    public void setKnownDuplicateOvertureIds(Set<String> ids) {
        if (conflictDataLoaded) throw new IllegalStateException("Conflicts cannot change during an assessment run");
        this.knownDuplicateOvertureIds = ids != null ? Set.copyOf(ids) : Set.of();
    }

    public void setSpatialConflictOvertureIds(Set<String> ids) {
        if (conflictDataLoaded) throw new IllegalStateException("Conflicts cannot change during an assessment run");
        this.spatialConflictOvertureIds = ids != null ? Set.copyOf(ids) : Set.of();
    }

    public void markConflictDataLoaded() {
        if (knownDuplicateOvertureIds == null || spatialConflictOvertureIds == null
                || typeConflictOvertureIds == null || branchConflictOvertureIds == null)
            throw new IllegalStateException("All conflict inputs must be explicitly loaded");
        this.conflictDataLoaded = true;
    }

    public void loadConflicts(PoiConflictData data) {
        if (conflictDataLoaded) throw new IllegalStateException("Conflict inputs are immutable for an assessment run");
        knownDuplicateOvertureIds = data.duplicateIds(); spatialConflictOvertureIds = data.spatialIds();
        typeConflictOvertureIds = data.typeIds(); branchConflictOvertureIds = data.branchIds();
        markConflictDataLoaded();
    }

    public PoiAssessmentService forSnapshot(PoiConflictData data) {
        PoiAssessmentService scoped = new PoiAssessmentService();
        scoped.loadConflicts(data);
        return scoped;
    }

    public PoiAssessment assessWithinRollout(OverturePoi poi, tools.jackson.databind.JsonNode raw) {
        PoiAssessment result = assessRecord(poi);
        String category = PoiImportScope.pilotCategory(raw);
        if (result.getTier() == PoiAssessment.Tier.SOURCE_BACKED
                && !"CAFE".equals(category) && !"RESTAURANT".equals(category)) {
            result.setTier(null);
            result.setAssessmentState(PoiAssessment.AssessmentState.HOLD);
            result.setHoldReasons("[\"OUTSIDE_APPROVED_TRIAGE\"]");
            result.setReviewPriority(2);
        }
        return result;
    }

    public PoiAssessment assessRecord(OverturePoi poi) {
        if (!conflictDataLoaded) {
            throw new IllegalStateException(
                    "Conflict data must be loaded before assessment — call markConflictDataLoaded()");
        }

        PoiAssessment assessment = new PoiAssessment();
        assessment.setPoi(poi);
        assessment.setPolicyVersion(POLICY_VERSION);
        assessment.setAssessedAt(LocalDateTime.now());

        List<String> reasons = new ArrayList<>();
        List<String> softFlags = new ArrayList<>();
        List<String> holdReasons = new ArrayList<>();
        boolean rejected = false;

        if (poi.getName() == null || poi.getName().isBlank()) {
            reasons.add("NAME_EMPTY");
            rejected = true;
        } else {
            reasons.add("IDENTITY_OK");
        }

        if (poi.getLatitude() == null || poi.getLongitude() == null
                || poi.getLatitude().compareTo(LAT_MIN) < 0
                || poi.getLatitude().compareTo(LAT_MAX) > 0
                || poi.getLongitude().compareTo(LON_MIN) < 0
                || poi.getLongitude().compareTo(LON_MAX) > 0) {
            reasons.add("GEO_OUT_OF_BBOX");
            rejected = true;
        } else {
            reasons.add("GEO_VALID");
        }

        if (poi.getCanonicalCategory() == null) {
            reasons.add("CATEGORY_UNMAPPED");
            holdReasons.add("CATEGORY_UNMAPPED");
        } else {
            reasons.add("CATEGORY_MAPPED");
        }

        if (!isAttributionValid(poi.getSourceAttribution())) {
            reasons.add("ATTRIBUTION_INVALID");
            rejected = true;
        } else {
            reasons.add("ATTRIBUTION_OK");
        }

        if (!rejected && poi.getName() != null) {
            String trimmed = poi.getName().trim();
            if (trimmed.length() <= GENERIC_NAME_MAX_LENGTH) {
                softFlags.add("GENERIC_NAME");
            }
        }

        if (!rejected && poi.getSourceConfidence() != null
                && poi.getSourceConfidence().compareTo(LOW_CONFIDENCE_THRESHOLD) < 0) {
            softFlags.add("LOW_CONFIDENCE");
        }

        if (!rejected && poi.getOvertureId() != null
                && knownDuplicateOvertureIds.contains(poi.getOvertureId())) {
            softFlags.add("DUPLICATE_SUSPECT");
            holdReasons.add("DUPLICATE_SUSPECT");
        }

        if (!rejected && poi.getOvertureId() != null
                && spatialConflictOvertureIds.contains(poi.getOvertureId())) {
            softFlags.add("SPATIAL_CONFLICT");
            holdReasons.add("SPATIAL_CONFLICT");
        }
        if (poi.getOvertureId() != null && typeConflictOvertureIds.contains(poi.getOvertureId())) {
            holdReasons.add("TYPE_CONFLICT");
        }
        if (poi.getOvertureId() != null && branchConflictOvertureIds.contains(poi.getOvertureId())) {
            holdReasons.add("BRANCH_CONFLICT");
        }

        if (rejected) {
            assessment.setTier(PoiAssessment.Tier.REJECTED);
            assessment.setAssessmentState(PoiAssessment.AssessmentState.ASSESSED);
            assessment.setReviewPriority(null);
        } else if (!holdReasons.isEmpty()) {
            assessment.setTier(null);
            assessment.setAssessmentState(PoiAssessment.AssessmentState.HOLD);
            assessment.setReviewPriority(2);
        } else {
            assessment.setTier(PoiAssessment.Tier.SOURCE_BACKED);
            assessment.setAssessmentState(PoiAssessment.AssessmentState.ASSESSED);
            int priority = softFlags.isEmpty() ? 5 : 3;
            assessment.setReviewPriority(priority);
        }

        assessment.setReasons(toJsonArray(reasons));
        assessment.setSoftFlags(softFlags.isEmpty() ? null : toJsonArray(softFlags));
        assessment.setHoldReasons(holdReasons.isEmpty() ? null : toJsonArray(holdReasons));

        return assessment;
    }

    static boolean isAttributionValid(String attribution) {
        return PoiAttributionCodec.valid(attribution);
    }

    private static String toJsonArray(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(items.get(i).replace("\"", "\\\"")).append("\"");
        }
        sb.append("]");
        return sb.toString();
    }
}
