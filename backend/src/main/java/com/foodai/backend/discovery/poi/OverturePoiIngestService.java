package com.foodai.backend.discovery.poi;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OverturePoiIngestService {

    private static final Logger logger = LoggerFactory.getLogger(OverturePoiIngestService.class);

    private final OverturePoiRepository poiRepository;
    private final PoiAssessmentRepository assessmentRepository;
    private final PoiAssessmentService assessmentService;
    private final PoiNormalizer normalizer;
    private final ObjectMapper objectMapper;
    private final PoiSearchService poiSearchService;

    public OverturePoiIngestService(
            OverturePoiRepository poiRepository,
            PoiAssessmentRepository assessmentRepository,
            PoiAssessmentService assessmentService,
            PoiNormalizer normalizer,
            ObjectMapper objectMapper,
            PoiSearchService poiSearchService) {
        this.poiRepository = poiRepository;
        this.assessmentRepository = assessmentRepository;
        this.assessmentService = assessmentService;
        this.normalizer = normalizer;
        this.objectMapper = objectMapper;
        this.poiSearchService = poiSearchService;
    }

    public record IngestReport(
            int total, int inserted, int updated, int removed,
            int assessed, int sourceBacked, int rejected, int held) {}

    public IngestReport ingest(Path jsonFile) throws IOException {
        throw new IOException("An explicitly pinned PoiImportScope is required before import");
    }

    @Transactional(rollbackFor = Exception.class)
    public IngestReport ingest(Path jsonFile, PoiImportScope scope) throws IOException {
        int total = 0, inserted = 0, updated = 0, removed = 0;
        int assessed = 0, sourceBacked = 0, rejected = 0, held = 0;

        byte[] bytes = Files.readAllBytes(jsonFile);
        scope.verify(bytes);
        PoiAssessmentService scopedAssessment = assessmentService.forSnapshot(scope.conflicts());
        JsonNode root = objectMapper.readTree(bytes);

        if (!root.isArray()) {
            throw new IOException("Expected JSON array at root");
        }

        for (JsonNode node : root) {
            total++;

            if (PoiImportScope.pilotCategory(node) == null) continue;

            OvertureRawAdapter.RawRecord raw = OvertureRawAdapter.extract(node, objectMapper);

            if (raw.overtureId() == null || raw.overtureId().isBlank()) {
                logger.warn("Skipping record #{}: missing id", total);
                continue;
            }

            OverturePoi.CanonicalCategory category = normalizer.mapCategory(raw.categories());

            OverturePoi candidate = new OverturePoi();
            candidate.setOvertureId(raw.overtureId());
            candidate.setName(raw.name() != null ? normalizer.sanitizeText(raw.name()) : "");
            candidate.setNameFolded(normalizer.foldVietnamese(raw.name()));
            candidate.setCanonicalCategory(category);
            candidate.setLatitude(raw.latitude());
            candidate.setLongitude(raw.longitude());
            candidate.setSourceConfidence(raw.confidence());
            candidate.setSourceVersion(raw.version());
            candidate.setSourceAttribution(raw.sourceAttribution() != null ? raw.sourceAttribution() : "{}");
            candidate.setPhone(raw.phone());

            if (!scope.snapshotIds().contains(raw.overtureId()) || raw.latitude() == null || raw.longitude() == null
                    || !PoiImportScope.inBbox(raw.latitude().doubleValue(), raw.longitude().doubleValue())) {
                throw new IOException("Record outside authorized snapshot/geographic scope");
            }
            PoiAssessment assessment = scopedAssessment.assessWithinRollout(candidate, node);
            assessed++;

            if (assessment.getTier() == PoiAssessment.Tier.SOURCE_BACKED) {
                sourceBacked++;

                Optional<OverturePoi> existing = poiRepository.findByOvertureId(raw.overtureId());
                OverturePoi poi;

                if (existing.isPresent()) {
                    poi = existing.get();
                    scope.requireOwned(poi);
                    updated++;
                } else {
                    poi = new OverturePoi();
                    poi.setOvertureId(raw.overtureId());
                    poi.setIngestedAt(LocalDateTime.now());
                    inserted++;
                }

                poi.setName(candidate.getName());
                poi.setNameFolded(candidate.getNameFolded());
                poi.setCanonicalCategory(category);
                poi.setRawCategories(objectMapper.writeValueAsString(raw.categories()));
                poi.setAddress(raw.address() != null ? normalizer.sanitizeText(raw.address()) : null);
                poi.setAreaLabel(raw.areaLabel() != null ? normalizer.sanitizeText(raw.areaLabel()) : null);
                poi.setLatitude(raw.latitude());
                poi.setLongitude(raw.longitude());
                poi.setSourceConfidence(raw.confidence());
                poi.setSourceVersion(raw.version());
                poi.setSourceAttribution(candidate.getSourceAttribution());
                poi.setWebsiteUrl(normalizer.sanitizeUrl(raw.websiteUrl()));
                poi.setPhone(raw.phone());
                poi.setOperationalStatus(OverturePoi.OperationalStatus.UNKNOWN);
                poi.setMenuEvidence(OverturePoi.MenuEvidence.NONE);
                poi.setSourceRaw(raw.sourceRaw());
                poi.setUpdatedAt(LocalDateTime.now());

                poiRepository.save(poi);

                assessment.setPoi(poi);
                Optional<PoiAssessment> existingAssessment = assessmentRepository.findByPoiId(poi.getId());
                if (existingAssessment.isPresent()) {
                    PoiAssessment ea = existingAssessment.get();
                    ea.setPolicyVersion(assessment.getPolicyVersion());
                    ea.setAssessedAt(assessment.getAssessedAt());
                    ea.setTier(assessment.getTier());
                    ea.setAssessmentState(assessment.getAssessmentState());
                    ea.setReasons(assessment.getReasons());
                    ea.setSoftFlags(assessment.getSoftFlags());
                    ea.setHoldReasons(assessment.getHoldReasons());
                    ea.setReviewPriority(assessment.getReviewPriority());
                    assessmentRepository.save(ea);
                } else {
                    assessmentRepository.save(assessment);
                }
            } else {
                Optional<OverturePoi> existing = poiRepository.findByOvertureId(raw.overtureId());
                if (existing.isPresent()) {
                    scope.requireOwned(existing.get());
                    poiRepository.delete(existing.get());
                    removed++;
                    logger.info("Removed previously eligible POI {}: now {}",
                            raw.overtureId(),
                            assessment.getTier() != null ? assessment.getTier() : "HOLD");
                }

                if (assessment.getTier() == PoiAssessment.Tier.REJECTED) {
                    rejected++;
                } else if (assessment.getAssessmentState() == PoiAssessment.AssessmentState.HOLD) {
                    held++;
                }
            }
        }

        logger.info("Ingest complete: total={}, inserted={}, updated={}, removed={}, assessed={}, " +
                "sourceBacked={}, rejected={}, held={}",
                total, inserted, updated, removed, assessed, sourceBacked, rejected, held);

        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    poiSearchService.invalidateSnapshotCache();
                    logger.info("POI snapshot cache invalidated after ingest commit");
                }
            });
        } else {
            poiSearchService.invalidateSnapshotCache();
            logger.info("POI snapshot cache invalidated (no active transaction synchronization)");
        }

        return new IngestReport(total, inserted, updated, removed, assessed, sourceBacked, rejected, held);
    }

}
