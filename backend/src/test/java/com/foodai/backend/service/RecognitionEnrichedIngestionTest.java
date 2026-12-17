package com.foodai.backend.service;

import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.ModelFoodClassRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.RecognitionSessionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Tests for the enriched AI prediction payload: detection metadata, portion-method
 * resolution and validation of the new estimation/variant fields. */
class RecognitionEnrichedIngestionTest {

    private final ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);

    private RecognitionSessionRepository freshSessions() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionSession session = new RecognitionSession();
        session.setStatus(RecognitionSession.Status.UPLOADED);
        when(sessions.findLockedById(9L)).thenReturn(Optional.of(session));
        return sessions;
    }

    private RecognitionItem ingest(RecognitionResultIngestionService.Prediction p,
                                   RecognitionItemRepository items) {
        var service = new RecognitionResultIngestionService(freshSessions(), items, classes);
        service.saveAiResults(9L, "v1", List.of(p));
        ArgumentCaptor<RecognitionItem> capture = ArgumentCaptor.forClass(RecognitionItem.class);
        verify(items).save(capture.capture());
        return capture.getValue();
    }

    private RecognitionResultIngestionService.Prediction prediction(
            BigDecimal grams, String estimationMethod, String scaleSource,
            String variant, String variantSource, List<String> variantOptions,
            Boolean needsConfirmation, BigDecimal kcal, String explanation) {
        return new RecognitionResultIngestionService.Prediction(
                "banh_mi", new BigDecimal("0.9"), grams,
                new BigDecimal("0.5"), new BigDecimal("0.5"),
                new BigDecimal("0.4"), new BigDecimal("0.4"),
                estimationMethod, scaleSource, variant, variantSource, variantOptions,
                needsConfirmation, kcal, explanation);
    }

    @Test
    void legacyAllNullPayloadGetsSafeDefaults() {
        RecognitionItem noGrams = ingest(new RecognitionResultIngestionService.Prediction(
                "banh_mi", new BigDecimal("0.9"), null,
                new BigDecimal("0.5"), new BigDecimal("0.5"),
                new BigDecimal("0.4"), new BigDecimal("0.4"),
                null, null, null, null, null, null, null, null),
                mock(RecognitionItemRepository.class));
        assertEquals(RecognitionItem.PortionMethod.UNKNOWN, noGrams.getPortionMethod());
        Map<String, Object> metadata = noGrams.getDetectionMetadata();
        assertEquals("bbox_approx", metadata.get("estimationMethod"));
        assertEquals("default", metadata.get("scaleSource"));
        assertEquals(Boolean.TRUE, metadata.get("needsConfirmation"));
        assertEquals(List.of(), metadata.get("variantOptions"));
        assertNull(metadata.get("variant"));
        assertNull(metadata.get("kcalEstimate"));

        // Legacy with grams -> AI_ESTIMATE, but still flagged for confirmation.
        RecognitionItem withGrams = ingest(new RecognitionResultIngestionService.Prediction(
                "banh_mi", new BigDecimal("0.9"), new BigDecimal("100"),
                new BigDecimal("0.5"), new BigDecimal("0.5"),
                new BigDecimal("0.4"), new BigDecimal("0.4"),
                null, null, null, null, null, null, null, null),
                mock(RecognitionItemRepository.class));
        assertEquals(RecognitionItem.PortionMethod.AI_ESTIMATE, withGrams.getPortionMethod());
        assertEquals(Boolean.TRUE, withGrams.getDetectionMetadata().get("needsConfirmation"));
    }

    @Test
    void portionMethodMappingMatrix() {
        checkMethod("default_portion", null, RecognitionItem.PortionMethod.UNKNOWN);
        checkMethod("geometry", "plate_override", RecognitionItem.PortionMethod.REFERENCE_OBJECT);
        checkMethod("geometry", "ref_object:plate_20cm", RecognitionItem.PortionMethod.REFERENCE_OBJECT);
        checkMethod("geometry", "fixed_camera", RecognitionItem.PortionMethod.AI_ESTIMATE);
        checkMethod("geometry", "default", RecognitionItem.PortionMethod.AI_ESTIMATE);
        checkMethod("bbox_approx", "default", RecognitionItem.PortionMethod.AI_ESTIMATE);
    }

    private void checkMethod(String estimationMethod, String scaleSource,
                             RecognitionItem.PortionMethod expected) {
        var p = prediction(new BigDecimal("150"), estimationMethod, scaleSource,
                null, null, null, null, null, null);
        assertEquals(expected, ingest(p, mock(RecognitionItemRepository.class)).getPortionMethod(),
                "method=" + estimationMethod + " scale=" + scaleSource);
    }

    @Test
    void enrichedPayloadPersistsAllMetadataFields() {
        var p = prediction(new BigDecimal("180"), "geometry", "ref_object:coin",
                "thit", "model", List.of("thit", "ga", "chay"),
                Boolean.FALSE, new BigDecimal("340.5"), "Banh mi thit, portion estimated from coin reference.");
        RecognitionItem item = ingest(p, mock(RecognitionItemRepository.class));
        Map<String, Object> metadata = item.getDetectionMetadata();
        assertEquals("geometry", metadata.get("estimationMethod"));
        assertEquals("ref_object:coin", metadata.get("scaleSource"));
        assertEquals("thit", metadata.get("variant"));
        assertEquals("model", metadata.get("variantSource"));
        assertEquals(List.of("thit", "ga", "chay"), metadata.get("variantOptions"));
        assertEquals(new BigDecimal("340.5"), metadata.get("kcalEstimate"));
        assertEquals(RecognitionItem.PortionMethod.REFERENCE_OBJECT, item.getPortionMethod());
        assertEquals("Banh mi thit, portion estimated from coin reference.", item.getExplanation());
        // Model identified a variant with a source; user-provided flag stays false.
        assertEquals(Boolean.FALSE, metadata.get("needsConfirmation"));
    }

    @Test
    void needsConfirmationDefaultsToTrueForUnidentifiedOrDefaultVariants() {
        var noVariant = prediction(new BigDecimal("100"), "geometry", "plate_override",
                null, null, null, null, null, null);
        assertEquals(Boolean.TRUE,
                ingest(noVariant, mock(RecognitionItemRepository.class)).getDetectionMetadata().get("needsConfirmation"));
        var defaultVariant = prediction(new BigDecimal("100"), "geometry", "plate_override",
                "thit", "default", null, false, null, null);
        assertEquals(Boolean.TRUE,
                ingest(defaultVariant, mock(RecognitionItemRepository.class)).getDetectionMetadata().get("needsConfirmation"));
    }

    @Test
    void rejectsExplanationLongerThan1000Chars() {
        String explanation = "x".repeat(1001);
        var p = prediction(new BigDecimal("100"), "bbox_approx", "default",
                null, null, null, null, null, explanation);
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        var service = new RecognitionResultIngestionService(freshSessions(), items, classes);
        assertThrows(FoodApiException.class, () -> service.saveAiResults(9L, "v1", List.of(p)));
        verify(items, never()).save(any());
    }

    @Test
    void acceptsExplanationAtExactly1000Chars() {
        String explanation = "x".repeat(1000);
        var p = prediction(new BigDecimal("100"), "bbox_approx", "default",
                null, null, null, null, null, explanation);
        assertEquals(1000, ingest(p, mock(RecognitionItemRepository.class)).getExplanation().length());
    }

    @Test
    void rejectsInvalidEstimationFields() {
        assertBadRequest("magic", "default", null, null, null, null, null);
        assertGood("geometry", "fixed_camera", null, null, null, null, null);
        assertBadRequest("geometry", "ref_object:Coin", null, null, null, null, null); // uppercase ref key
        assertGood("geometry", "ref_object:coin_53", null, null, null, null, null);
    }

    @Test
    void rejectsInvalidVariantSourceAndPairedVariant() {
        assertBadRequest(null, null, "thit", "magic", null, null, null);
        // variant present without source.
        assertBadRequest(null, null, "thit", null, null, null, null);
        // source present without variant.
        assertBadRequest(null, null, null, "model", null, null, null);
        assertGood(null, null, "thit", "user", null, null, null);
    }

    @Test
    void rejectsNegativeKcalAndOversizeVariantOptions() {
        assertBadRequest(null, null, null, null, null, new BigDecimal("-1"), null);
        assertGood(null, null, null, null, null, BigDecimal.ZERO, null);
        List<String> tooMany = java.util.stream.IntStream.range(0, 51)
                .mapToObj(i -> "v" + i).toList();
        assertBadRequest(null, null, null, null, tooMany, null, null);
        List<String> blankOption = List.of("ok", "");
        assertBadRequest(null, null, null, null, blankOption, null, null);
    }

    private void assertBadRequest(String estimationMethod, String scaleSource, String variant,
                                  String variantSource, List<String> variantOptions,
                                  BigDecimal kcal, String explanation) {
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        var p = prediction(new BigDecimal("100"), estimationMethod, scaleSource,
                variant, variantSource, variantOptions, null, kcal, explanation);
        var service = new RecognitionResultIngestionService(freshSessions(), items, classes);
        FoodApiException ex = assertThrows(FoodApiException.class,
                () -> service.saveAiResults(9L, "v1", List.of(p)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(items, never()).save(any());
    }

    private void assertGood(String estimationMethod, String scaleSource, String variant,
                            String variantSource, List<String> variantOptions,
                            BigDecimal kcal, String explanation) {
        var p = prediction(new BigDecimal("100"), estimationMethod, scaleSource,
                variant, variantSource, variantOptions, null, kcal, explanation);
        var service = new RecognitionResultIngestionService(freshSessions(),
                mock(RecognitionItemRepository.class), classes);
        assertDoesNotThrow(() -> service.saveAiResults(9L, "v1", List.of(p)));
    }
}
