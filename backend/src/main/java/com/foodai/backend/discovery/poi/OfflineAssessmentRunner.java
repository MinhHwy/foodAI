package com.foodai.backend.discovery.poi;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class OfflineAssessmentRunner {

    private final ObjectMapper mapper = new ObjectMapper();
    private final PoiNormalizer normalizer = new PoiNormalizer();

    public record AssessedRecord(
            String overtureId,
            String name,
            String canonicalCategory,
            BigDecimal latitude,
            BigDecimal longitude,
            String tier,
            String assessmentState,
            String reasons,
            String softFlags,
            String holdReasons,
            Integer reviewPriority) {}

    public static void main(String[] args) throws Exception {
        if (args.length < 4 || args.length > 6) {
            System.err.println("Usage: OfflineAssessmentRunner <raw.json> <duplicates.json> <spatial.json> <outputDir> [reviews.json] [expectedRawSHA256]");
            System.exit(1);
        }

        Path inputFile = Path.of(args[0]);
        Path duplicatesFile = Path.of(args[1]);
        Path spatialFile = Path.of(args[2]);
        Path outputDir = Path.of(args[3]);

        OfflineAssessmentRunner runner = new OfflineAssessmentRunner();
        runner.run(inputFile, duplicatesFile, spatialFile,
                args.length > 4 ? Path.of(args[4]) : duplicatesFile.resolveSibling("targeted-outliers.json"),
                outputDir, args.length > 5 ? args[5] : PoiImportScope.PILOT_SNAPSHOT_SHA256);
    }

    public void run(Path inputFile, Path duplicatesFile, Path spatialFile, Path outputDir)
            throws Exception {
        run(inputFile, duplicatesFile, spatialFile, duplicatesFile.resolveSibling("targeted-outliers.json"),
                outputDir, PoiImportScope.PILOT_SNAPSHOT_SHA256);
    }

    public void run(Path inputFile, Path duplicatesFile, Path spatialFile, Path reviewsFile,
            Path outputDir, String expectedHash) throws Exception {
        run(inputFile, duplicatesFile, spatialFile, reviewsFile, outputDir, expectedHash, PoiImportScope.PILOT_CONFLICT_SHA256);
    }

    public void run(Path inputFile, Path duplicatesFile, Path spatialFile, Path reviewsFile,
            Path outputDir, String expectedHash, Map<String, String> expectedConflictHashes) throws Exception {

        System.out.println("=== Offline Assessment Runner ===");
        System.out.println("Policy: " + PoiAssessmentService.POLICY_VERSION);
        System.out.println("Input: " + inputFile);
        System.out.println("Duplicates: " + duplicatesFile);
        System.out.println("Spatial: " + spatialFile);
        System.out.println("Output: " + outputDir);
        System.out.println();

        byte[] inputBytes = Files.readAllBytes(inputFile);
        String inputHash = sha256Hex(inputBytes);
        System.out.println("Input SHA256: " + inputHash);

        PoiConflictData conflicts = PoiConflictData.load(duplicatesFile, spatialFile, reviewsFile);
        PoiImportScope scope = PoiImportScope.pin(inputFile, expectedHash, conflicts, expectedConflictHashes);
        scope.verify(inputBytes);
        Set<String> duplicateIds = conflicts.duplicateIds();
        System.out.println("Duplicate IDs loaded: " + duplicateIds.size());

        Set<String> spatialIds = conflicts.spatialIds();
        System.out.println("Spatial conflict IDs loaded: " + spatialIds.size());

        PoiAssessmentService assessmentService = new PoiAssessmentService();
        assessmentService.loadConflicts(conflicts);

        JsonNode root = mapper.readTree(inputBytes);
        if (!root.isArray()) {
            throw new IOException("Expected JSON array at root");
        }

        List<AssessedRecord> records = new ArrayList<>();
        int totalRaw = 0, skippedNoId = 0;
        int sourceBacked = 0, rejected = 0, held = 0;
        int excluded = 0;

        for (JsonNode node : root) {
            totalRaw++;

            OvertureRawAdapter.RawRecord raw = OvertureRawAdapter.extract(node, mapper);

            if (PoiImportScope.pilotCategory(node) == null) {
                excluded++;
                records.add(new AssessedRecord(raw.overtureId(), raw.name(), null, raw.latitude(), raw.longitude(),
                        null, "EXCLUDED", "[\"FOOD_SCOPE_EXCLUDED\"]", null, null, null));
                continue;
            }

            if (raw.overtureId() == null || raw.overtureId().isBlank()) {
                skippedNoId++;
                continue;
            }

            OverturePoi.CanonicalCategory category = normalizer.mapCategory(raw.categories());

            OverturePoi poi = new OverturePoi();
            poi.setOvertureId(raw.overtureId());
            poi.setName(raw.name() != null ? normalizer.sanitizeText(raw.name()) : "");
            poi.setNameFolded(normalizer.foldVietnamese(raw.name()));
            poi.setCanonicalCategory(category);
            poi.setLatitude(raw.latitude());
            poi.setLongitude(raw.longitude());
            poi.setSourceConfidence(raw.confidence());
            poi.setSourceVersion(raw.version());
            poi.setSourceAttribution(raw.sourceAttribution() != null ? raw.sourceAttribution() : "{}");
            poi.setWebsiteUrl(normalizer.sanitizeUrl(raw.websiteUrl()));
            poi.setPhone(raw.phone());
            poi.setAddress(raw.address() != null ? normalizer.sanitizeText(raw.address()) : null);
            poi.setAreaLabel(raw.areaLabel() != null ? normalizer.sanitizeText(raw.areaLabel()) : null);

            PoiAssessment assessment = assessmentService.assessWithinRollout(poi, node);

            String tierStr = assessment.getTier() != null ? assessment.getTier().name() : null;
            String stateStr = assessment.getAssessmentState() != null
                    ? assessment.getAssessmentState().name() : null;

            records.add(new AssessedRecord(
                    raw.overtureId(),
                    raw.name(),
                    category != null ? category.name() : null,
                    raw.latitude(),
                    raw.longitude(),
                    tierStr,
                    stateStr,
                    assessment.getReasons(),
                    assessment.getSoftFlags(),
                    assessment.getHoldReasons(),
                    assessment.getReviewPriority()));

            if (assessment.getTier() == PoiAssessment.Tier.SOURCE_BACKED) {
                sourceBacked++;
            } else if (assessment.getTier() == PoiAssessment.Tier.REJECTED) {
                rejected++;
            } else if (assessment.getAssessmentState() == PoiAssessment.AssessmentState.HOLD) {
                held++;
            }
        }

        int assessed = records.size() - excluded;
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);

        System.out.println();
        System.out.println("=== Results ===");
        System.out.printf("Total raw: %d, Skipped (no ID): %d%n", totalRaw, skippedNoId);
        System.out.printf("Assessed: %d, SOURCE_BACKED: %d, REJECTED: %d, HOLD: %d%n",
                assessed, sourceBacked, rejected, held);
        System.out.printf("Reconcile: %d + %d + %d = %d (of %d assessed)%n",
                sourceBacked, rejected, held,
                sourceBacked + rejected + held, assessed);

        Files.createDirectories(outputDir);

        Path candidatesPath = outputDir.resolve("assessment-candidates.json");
        if (Files.exists(candidatesPath) || Files.exists(outputDir.resolve("assessment-report.json"))
                || Files.exists(outputDir.resolve("assessment-manifest.json"))) {
            throw new IOException("Use a new output directory; assessment evidence must not be overwritten");
        }
        mapper.writerWithDefaultPrettyPrinter().writeValue(candidatesPath.toFile(), records);
        System.out.println("Candidates: " + candidatesPath);

        Map<String, Object> reportMap = new LinkedHashMap<>();
        reportMap.put("totalRaw", totalRaw);
        reportMap.put("skippedNoId", skippedNoId);
        reportMap.put("assessed", assessed);
        reportMap.put("excluded", excluded);
        reportMap.put("sourceBacked", sourceBacked);
        reportMap.put("rejected", rejected);
        reportMap.put("held", held);
        reportMap.put("reconciledTotal", sourceBacked + rejected + held);
        reportMap.put("reconcileMatch", (sourceBacked + rejected + held) == assessed);
        reportMap.put("rawReconcileMatch", (sourceBacked + rejected + held + excluded + skippedNoId) == totalRaw);
        reportMap.put("policyVersion", PoiAssessmentService.POLICY_VERSION);
        reportMap.put("inputFile", inputFile.toString());
        reportMap.put("inputSHA256", inputHash);
        reportMap.put("duplicateIdsLoaded", duplicateIds.size());
        reportMap.put("spatialConflictIdsLoaded", spatialIds.size());
        reportMap.put("timestamp", timestamp);

        Path reportPath = outputDir.resolve("assessment-report.json");
        mapper.writerWithDefaultPrettyPrinter().writeValue(reportPath.toFile(), reportMap);
        System.out.println("Report: " + reportPath);

        byte[] candidatesBytes = Files.readAllBytes(candidatesPath);
        byte[] reportBytes = Files.readAllBytes(reportPath);

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("policyVersion", PoiAssessmentService.POLICY_VERSION);
        manifest.put("scopePolicy", "PILOT_FOOD_AND_INITIAL_TRIAGE_V1");
        manifest.put("conflictInputSHA256", conflicts.inputHashes());
        manifest.put("timestamp", timestamp);
        manifest.put("inputFile", inputFile.toString());
        manifest.put("inputSHA256", inputHash);
        manifest.put("candidatesFile", candidatesPath.getFileName().toString());
        manifest.put("candidatesSHA256", sha256Hex(candidatesBytes));
        manifest.put("reportFile", reportPath.getFileName().toString());
        manifest.put("reportSHA256", sha256Hex(reportBytes));

        Path manifestPath = outputDir.resolve("assessment-manifest.json");
        mapper.writerWithDefaultPrettyPrinter().writeValue(manifestPath.toFile(), manifest);
        System.out.println("Manifest: " + manifestPath);
    }

    private static String sha256Hex(byte[] data) {
        return PoiImportScope.sha256(data);
    }
}
