package com.foodai.backend.discovery.poi;

import com.foodai.backend.discovery.DiscoveryContract;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.math.BigDecimal;

class PoiRemediationTest {
    @TempDir Path temp;
    final ObjectMapper mapper = new ObjectMapper();
    static final Map<String,String> FIXTURE_HASHES=Map.of("duplicates","1".repeat(64),"spatial","2".repeat(64),"reviews","3".repeat(64));
    static final String SOURCES = """
        [{"dataset":"meta","record_id":"123","property":"","license":"CDLA-Permissive-2.0","update_time":"2026-11-02T00:00:00Z"},
         {"dataset":"Overture","record_id":null,"property":"/properties/confidence","license":"CDLA-Permissive-2.0","update_time":"2026-11-11T00:00:00Z"}]
        """;
    String row(String id, String category) {
        return "{\"id\":\""+id+"\",\"names\":{\"primary\":\"Cafe test\"},\"coordinates\":[108.2,16.05],"
            +"\"taxonomy\":{\"primary\":\""+category+"\",\"hierarchy\":[\"food_and_drink\",\""+category+"\"]},\"sources\":"+SOURCES+"}";
    }
    Path file(String name, String content) throws IOException { return Files.writeString(temp.resolve(name),content); }
    PoiConflictData conflicts() {
        return new PoiConflictData(Set.of(),Set.of(),Set.of(),Set.of(),FIXTURE_HASHES);
    }
    PoiImportScope pinFixture(Path input, PoiConflictData data) throws IOException {
        return PoiImportScope.pin(input,PoiImportScope.sha256(Files.readAllBytes(input)),data,FIXTURE_HASHES);
    }

    @Test void malformedNullAndUnknownRightsFailClosed__AC6() {
        for(String bad : List.of("[ garbage \"dataset\" \"license\"", "[{\"dataset\":null,\"license\":null}]", "{}")) {
            assertFalse(PoiAttributionCodec.valid(bad));
        }
        String valid = PoiAttributionCodec.fromRawSources(mapper.readTree(SOURCES));
        assertFalse(PoiAttributionCodec.valid(valid.replace("CDLA-Permissive-2.0", "UNLICENSED")));
        assertFalse(PoiAttributionCodec.valid(valid.replace("meta", "unknown")));
        assertFalse(PoiAttributionCodec.valid(valid.replace("sourceName\":\"meta", "sourceName\":null")));
    }

    @Test void sourcePropertiesRoundTripToContract__AC6() {
        String canonical=PoiAttributionCodec.fromRawSources(mapper.readTree(SOURCES));
        assertTrue(PoiAttributionCodec.valid(canonical));
        var attr=mapper.readValue(canonical, DiscoveryContract.PoiAttribution.class);
        assertEquals(2,attr.sources().size());
        assertEquals("123",attr.sources().get(0).recordId());
        assertEquals("/properties/confidence",attr.sources().get(1).property());
        assertNull(attr.sources().get(1).recordId()); assertNull(attr.checkedAt());
        assertEquals("2026-11-11T00:00:00Z",attr.sources().get(1).updateTime());
    }

    @Test void contributorSpecificLicensesPreserved__AC6() {
        for (String[] entry : List.of(new String[]{"Foursquare","Apache-2.0"},new String[]{"AllThePlaces","CC0-1.0"})) {
            String raw=SOURCES.replace("meta",entry[0]).replaceFirst("CDLA-Permissive-2.0",entry[1]);
            String canonical=PoiAttributionCodec.fromRawSources(mapper.readTree(raw));
            assertTrue(PoiAttributionCodec.valid(canonical));
            assertEquals(entry[1], mapper.readValue(canonical,DiscoveryContract.PoiAttribution.class).sources().get(0).license());
        }
    }

    @Test void controllerPreservesContractSourcesAndNeverInventsGenericLicense__AC6() throws Exception {
        var controller=new com.foodai.backend.discovery.DiscoveryController(
                mock(com.foodai.backend.discovery.DiscoveryService.class),mock(PoiSearchService.class),mapper);
        var mapping=controller.getClass().getDeclaredMethod("mapToCanonicalPoi",PoiSearchService.ScoredPoi.class);
        mapping.setAccessible(true);
        OverturePoi poi=validPoi("a");
        var result=(DiscoveryContract.CanonicalPoi)mapping.invoke(controller,new PoiSearchService.ScoredPoi(poi,0,null,null,null));
        assertEquals(2,result.sourceAttribution().sources().size());
        assertEquals("123",result.sourceAttribution().sources().get(0).recordId());
        poi.setSourceAttribution("[{\"dataset\":\"meta\",\"license\":\"CDLA-Permissive-2.0\"}]");
        var error=assertThrows(java.lang.reflect.InvocationTargetException.class,()->mapping.invoke(controller,new PoiSearchService.ScoredPoi(poi,0,null,null,null)));
        assertInstanceOf(IllegalStateException.class,error.getCause());
    }

    @Test void actualConflictSchemasAndArbitraryReviewIdsHold__AC11() throws Exception {
        Path dup=file("d.json","{\"groups\":{\"meta:abc\":[\"a\",\"b\"]}}");
        Path spatial=file("s.json","[{\"a\":\"a\",\"b\":\"b\",\"meters\":2}]");
        Path reviews=file("t.json","{\"checkedAt\":\"2026-12-03\",\"records\":[{\"id\":\"new-unseen-id\",\"result\":\"STRONG_TYPE_CONFLICT\"}]}");
        var data=PoiConflictData.load(dup,spatial,reviews);
        var svc=new PoiAssessmentService(); svc.loadConflicts(data);
        OverturePoi poi=validPoi("new-unseen-id");
        var result=svc.assessRecord(poi);
        assertNull(result.getTier()); assertTrue(result.getHoldReasons().contains("TYPE_CONFLICT"));
        assertEquals(3,data.inputHashes().size());
        assertThrows(IOException.class,()->PoiConflictData.load(file("bad.json","{}"),spatial,reviews));
        assertThrows(IOException.class,()->PoiConflictData.load(dup,file("bad-spatial.json","{}"),reviews));
        assertThrows(IOException.class,()->PoiConflictData.load(dup,spatial,file("bad-review.json","{\"records\":[]}")));
        assertThrows(IOException.class,()->PoiConflictData.load(dup,spatial,temp.resolve("missing.json")));
    }

    @Test void initializationCannotDeclareUnloadedConflictsSafe__AC11() {
        assertThrows(IllegalStateException.class,()->new PoiAssessmentService().markConflictDataLoaded());
    }

    @Test void retainedPilotSchemasLoadWithoutTreatingMissingArraysAsEmpty__AC11() throws Exception {
        Path evidence=Path.of("../../work/OVERTURE-POI-PILOT/evidence");
        var data=PoiConflictData.load(evidence.resolve("source-id-duplicates.json"),
                evidence.resolve("duplicate-candidates.json"),evidence.resolve("targeted-outliers.json"));
        assertEquals(1299,data.duplicateIds().size()); assertEquals(474,data.spatialIds().size());
        assertEquals(3,data.typeIds().size());
        assertEquals(PoiImportScope.PILOT_CONFLICT_SHA256,data.inputHashes());
        var svc=new PoiAssessmentService(); svc.loadConflicts(data);
        for(String id:data.typeIds()) assertEquals(PoiAssessment.AssessmentState.HOLD,svc.assessRecord(validPoi(id)).getAssessmentState());
        assertThrows(IllegalStateException.class,()->svc.setSpatialConflictOvertureIds(Set.of()));
    }

    @Test void malformedPairAndUnknownReviewResultFailClosed__AC11() throws Exception {
        Path dup=file("d.json","{\"groups\":{\"meta:abc\":[\"a\",\"b\"]}}");
        Path reviews=file("t.json","{\"checkedAt\":\"2026-12-03\",\"records\":[]}");
        assertThrows(IOException.class,()->PoiConflictData.load(dup,file("s.json","[{\"a\":\"a\"}]"),reviews));
        Path spatial=file("valid.json","[{\"a\":\"a\",\"b\":\"b\",\"meters\":1}]");
        assertThrows(IOException.class,()->PoiConflictData.load(dup,spatial,file("r.json","{\"checkedAt\":\"2026-12-03\",\"records\":[{\"id\":\"a\",\"result\":\"UNKNOWN\"}]}")));
    }

    @Test void candidateSelectionMatchesPilotRatherThanBroadRuntimeAliases__AC3() {
        assertNull(PoiImportScope.pilotCategory(mapper.readTree(row("excluded","non_alcoholic_beverage_venue"))));
        assertEquals("CAFE",PoiImportScope.pilotCategory(mapper.readTree(row("cafe","cafe"))));
        assertEquals("FAST_FOOD",PoiImportScope.pilotCategory(mapper.readTree(row("fast","fast_food_restaurant"))));
        var svc=new PoiAssessmentService(); svc.loadConflicts(conflicts());
        var result=svc.assessWithinRollout(validPoi("fast"),mapper.readTree(row("fast","fast_food_restaurant")));
        assertNull(result.getTier()); assertTrue(result.getHoldReasons().contains("OUTSIDE_APPROVED_TRIAGE"));
    }

    @Test void wrongSnapshotAndGeographyRejectedBeforeRepositoryAccess__AC11() throws Exception {
        Path input=file("raw.json","["+row("a","cafe")+"]");
        var scope=pinFixture(input,conflicts());
        var repo=mock(OverturePoiRepository.class); var assessments=mock(PoiAssessmentRepository.class);
        var ingest=new OverturePoiIngestService(repo,assessments,new PoiAssessmentService(),new PoiNormalizer(),mapper,mock(PoiSearchService.class));
        assertThrows(IOException.class,()->ingest.ingest(input));
        assertThrows(IOException.class,()->ingest.ingest(file("different.json","["+row("b","cafe")+"]"),scope));
        verifyNoInteractions(repo,assessments);
        Path outside=file("outside.json","["+row("a","cafe").replace("108.2,16.05","100,10")+"]");
        assertThrows(IOException.class,()->pinFixture(outside,conflicts()));
        assertThrows(IOException.class,()->PoiImportScope.pin(input,PoiImportScope.sha256(Files.readAllBytes(input)),conflicts()));
    }

    @Test void ownedScopePreventsForeignProviderAndOutsideIdDeletion__AC11() throws Exception {
        Path input=file("raw.json","["+row("a","cafe")+"]");
        var data=new PoiConflictData(Set.of(),Set.of(),Set.of("a"),Set.of(),FIXTURE_HASHES);
        var scope=pinFixture(input,data);
        var repo=mock(OverturePoiRepository.class); var assessments=mock(PoiAssessmentRepository.class);
        var ingest=new OverturePoiIngestService(repo,assessments,new PoiAssessmentService(),new PoiNormalizer(),mapper,mock(PoiSearchService.class));
        OverturePoi foreign=validPoi("a"); foreign.setProviderId("other-provider");
        when(repo.findByOvertureId("a")).thenReturn(Optional.of(foreign));
        assertThrows(IllegalStateException.class,()->ingest.ingest(input,scope));
        verify(repo,never()).delete(any()); verify(repo,never()).save(any());
        verify(repo,never()).findByOvertureId("outside-id"); verifyNoInteractions(assessments);
    }

    @Test void demotionOnlyTouchesPresentOwnedFoodIdAndKeepsNotNullDDL__AC11() throws Exception {
        Path input=file("raw.json","["+row("a","cafe")+","+row("excluded","non_alcoholic_beverage_venue")+"]");
        var scope=pinFixture(input,new PoiConflictData(Set.of(),Set.of(),Set.of("a"),Set.of(),FIXTURE_HASHES));
        var repo=mock(OverturePoiRepository.class); var assessments=mock(PoiAssessmentRepository.class);
        OverturePoi existing=validPoi("a"); when(repo.findByOvertureId("a")).thenReturn(Optional.of(existing));
        var ingest=new OverturePoiIngestService(repo,assessments,new PoiAssessmentService(),new PoiNormalizer(),mapper,mock(PoiSearchService.class));
        var report=ingest.ingest(input,scope);
        assertEquals(1,report.removed()); assertEquals(1,report.held());
        verify(repo).findByOvertureId("a"); verify(repo).delete(existing); verifyNoMoreInteractions(repo);
        verifyNoInteractions(assessments);
        assertFalse(OverturePoi.class.getDeclaredField("canonicalCategory").getAnnotation(jakarta.persistence.Column.class).nullable());
        assertArrayEquals(new Class[]{Exception.class},OverturePoiIngestService.class.getMethod("ingest",Path.class,PoiImportScope.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class).rollbackFor());
    }

    @Test void eligibleReimportUsesContractObjectAndDoesNotCreateDuplicate__AC3() throws Exception {
        Path input=file("raw.json","["+row("a","cafe")+"]");
        var scope=pinFixture(input,conflicts());
        var repo=mock(OverturePoiRepository.class); var assessments=mock(PoiAssessmentRepository.class);
        OverturePoi existing=validPoi("a"); existing.setId(1L);
        when(repo.findByOvertureId("a")).thenReturn(Optional.empty(),Optional.of(existing));
        when(repo.save(any())).thenAnswer(inv->{OverturePoi p=inv.getArgument(0);p.setId(1L);return p;});
        when(assessments.findByPoiId(1L)).thenReturn(Optional.empty(),Optional.of(new PoiAssessment()));
        var ingest=new OverturePoiIngestService(repo,assessments,new PoiAssessmentService(),new PoiNormalizer(),mapper,mock(PoiSearchService.class));
        assertEquals(1,ingest.ingest(input,scope).inserted());
        assertEquals(1,ingest.ingest(input,scope).updated());
        verify(repo,never()).delete(any());
        assertTrue(PoiAttributionCodec.valid(existing.getSourceAttribution()));
        assertEquals(2,mapper.readValue(existing.getSourceAttribution(),DiscoveryContract.PoiAttribution.class).sources().size());
    }

    @Test void runnerSmallFixtureExcludesAndHoldsWithReconciledAudit__AC3() throws Exception {
        Path raw=file("raw.json","["+row("a","cafe")+","+row("b","restaurant")+","+row("type-unseen","restaurant")+","+row("fast","fast_food_restaurant")+","+row("nofood","non_alcoholic_beverage_venue")+"]");
        Path duplicates=file("d.json","{\"groups\":{\"meta:x\":[\"a\",\"b\"]}}");
        Path spatial=file("s.json","[{\"a\":\"a\",\"b\":\"b\",\"meters\":1}]");
        Path reviews=file("r.json","{\"checkedAt\":\"2026-12-03\",\"records\":[{\"id\":\"type-unseen\",\"result\":\"STRONG_TYPE_CONFLICT\"}]}");
        Path out=temp.resolve("output");
        var expectedConflicts=PoiConflictData.load(duplicates,spatial,reviews).inputHashes();
        new OfflineAssessmentRunner().run(raw,duplicates,spatial,reviews,out,PoiImportScope.sha256(Files.readAllBytes(raw)),expectedConflicts);
        var report=mapper.readTree(Files.readAllBytes(out.resolve("assessment-report.json")));
        assertEquals(5,report.path("totalRaw").asInt()); assertEquals(1,report.path("excluded").asInt());
        assertEquals(4,report.path("held").asInt()); assertEquals(0,report.path("sourceBacked").asInt());
        assertTrue(report.path("rawReconcileMatch").asBoolean());
        var rows=mapper.readTree(Files.readAllBytes(out.resolve("assessment-candidates.json")));
        assertEquals(5,rows.size());
        assertEquals("EXCLUDED",rows.get(4).path("assessmentState").asText());
        assertTrue(rows.get(2).path("holdReasons").asText().contains("TYPE_CONFLICT"));
        assertTrue(rows.get(3).path("holdReasons").asText().contains("OUTSIDE_APPROVED_TRIAGE"));
    }

    OverturePoi validPoi(String id) {
        var poi=new OverturePoi(); poi.setOvertureId(id); poi.setName("Cafe test");
        poi.setCanonicalCategory(OverturePoi.CanonicalCategory.CAFE);
        poi.setLatitude(new BigDecimal("16.05")); poi.setLongitude(new BigDecimal("108.2"));
        poi.setSourceAttribution(PoiAttributionCodec.fromRawSources(mapper.readTree(SOURCES)));
        return poi;
    }
}
