package com.foodai.backend.service;

import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.ModelFoodClass;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.ModelFoodClassRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.RecognitionSessionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecognitionResultIngestionServiceTest {
    @Test
    void validatesV2Detections() {
        var sessions = mock(RecognitionSessionRepository.class);
        var items = mock(RecognitionItemRepository.class);
        var classes = mock(ModelFoodClassRepository.class);
        var service = new RecognitionResultIngestionService(sessions, items, classes);
        when(sessions.findLockedById(9L)).thenAnswer(call -> Optional.of(uploadedSession()));
        String version = "foodai-yolov8-v2";
        var half = new BigDecimal("0.5");
        for (String label : List.of("plate", "spoon", "chopstick", "unknown", "banh_mi")) {
            var v = label.equals("banh_mi") ? null : half;
            var bad = new RecognitionResultIngestionService.Prediction(label, half, null, v, v, v, v);
            assertThrows(FoodApiException.class, () -> service.saveAiResults(9L, version, List.of(bad)));
        }
        verify(items, never()).save(any());
        var good = new RecognitionResultIngestionService.Prediction(
                "banh_mi_thit", half, new BigDecimal("120.50"), half, half, half, half);
        service.saveAiResults(9L, version, List.of(good, good));
        verify(items, times(2)).save(any());
        verify(classes, times(2)).findByModelVersionAndClassLabel(version, "banh_mi_thit");
    }

    @Test
    void acceptsCoupledSixDecimalRoundingAtImageEdgeAndRejectsOverflow() {
        for (String width : List.of("0.924796", "0.924797")) {
            var sessions = mock(RecognitionSessionRepository.class);
            var items = mock(RecognitionItemRepository.class);
            var classes = mock(ModelFoodClassRepository.class);
            when(sessions.findLockedById(9L)).thenReturn(Optional.of(uploadedSession()));
            var prediction = new RecognitionResultIngestionService.Prediction("pho_bo", new BigDecimal("0.9"), null,
                new BigDecimal("0.537602"), new BigDecimal("0.663648"), new BigDecimal(width), new BigDecimal("0.604328"));
            var service = new RecognitionResultIngestionService(sessions, items, classes);
            if (width.equals("0.924796")) assertDoesNotThrow(() -> service.saveAiResults(9L,"foodai-yolov8-v1",List.of(prediction)));
            else assertThrows(FoodApiException.class, () -> service.saveAiResults(9L,"foodai-yolov8-v1",List.of(prediction)));
        }
    }

    @Test
    void acceptsCenterBoxesAndNullGramsWithOrWithoutLabelMapping() {
        for (boolean mapped : List.of(false, true)) {
            RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
            RecognitionItemRepository items = mock(RecognitionItemRepository.class);
            ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);
            RecognitionSession session = uploadedSession();
            when(sessions.findLockedById(9L)).thenReturn(Optional.of(session));
            Food food = new Food();
            food.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
            food.setStandardServingGrams(new BigDecimal("100"));
            ModelFoodClass mapping = mock(ModelFoodClass.class);
            when(mapping.getFood()).thenReturn(food);
            when(classes.findByModelVersionAndClassLabel("foodai-yolov8-v1", "pho"))
                    .thenReturn(mapped ? Optional.of(mapping) : Optional.empty());
            // Full image and a box near the right/bottom edge are valid centers;
            // both fail the legacy SQL x + width / y + height interpretation.
            for (String[] box : List.of(new String[]{"0.5", "0.5", "1", "1"},
                    new String[]{"0.75", "0.75", "0.4", "0.4"})) {
                new RecognitionResultIngestionService(sessions, items, classes).saveAiResults(
                        9L, "foodai-yolov8-v1", List.of(new RecognitionResultIngestionService.Prediction(
                                "pho", new BigDecimal("0.91"), null,
                                new BigDecimal(box[0]), new BigDecimal(box[1]),
                                new BigDecimal(box[2]), new BigDecimal(box[3]))));
                session.setStatus(RecognitionSession.Status.UPLOADED);
            }
            ArgumentCaptor<RecognitionItem> captured = ArgumentCaptor.forClass(RecognitionItem.class);
            verify(items, times(2)).save(captured.capture());
            for (RecognitionItem item : captured.getAllValues()) {
                assertSame(mapped ? food : null, item.getPredictedFood());
                assertEquals("pho", item.getPredictedLabel());
                assertNull(item.getEstimatedGrams());
                assertNull(item.getPortionMultiplier());
                assertEquals(RecognitionItem.PortionMethod.UNKNOWN, item.getPortionMethod());
            }
        }
    }

    @Test
    void acceptsAbsentBoxButRejectsPartialOutOfBoundsAndInvalidSizes() {
        String[][] boxes = {
                {null, null, null, null},
                {"0.5", null, "0.2", "0.2"},
                {"0.1", "0.5", "0.4", "0.2"},
                {"0.9", "0.5", "0.4", "0.2"},
                {"0.5", "0.1", "0.2", "0.4"},
                {"0.5", "0.9", "0.2", "0.4"},
                {"0.5", "0.5", "0", "0.2"},
                {"0.5", "0.5", "0.2", "-0.1"},
                {"0.5", "0.5", "1.1", "0.2"},
                {"0.5", "0.5", "0.2", "1.1"}
        };
        for (String[] box : boxes) {
            RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
            RecognitionItemRepository items = mock(RecognitionItemRepository.class);
            ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);
            when(sessions.findLockedById(9L)).thenReturn(Optional.of(uploadedSession()));
            var prediction = new RecognitionResultIngestionService.Prediction(
                    "pho", new BigDecimal("0.91"), null,
                    decimal(box[0]), decimal(box[1]), decimal(box[2]), decimal(box[3]));
            var service = new RecognitionResultIngestionService(sessions, items, classes);
            if (box[0] == null) {
                assertDoesNotThrow(() -> service.saveAiResults(9L, "v1", List.of(prediction)));
                verify(items).save(any());
            } else {
                assertThrows(FoodApiException.class,
                        () -> service.saveAiResults(9L, "v1", List.of(prediction)));
                verify(items, never()).save(any());
            }
        }
    }

    private static BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static RecognitionSession uploadedSession() {
        RecognitionSession session = new RecognitionSession();
        session.setStatus(RecognitionSession.Status.UPLOADED);
        return session;
    }

    @Test
    void completesSessionEvenWhenAiFoundNoFood() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);
        RecognitionSession session = uploadedSession();
        when(sessions.findLockedById(9L)).thenReturn(Optional.of(session));
        new RecognitionResultIngestionService(sessions, items, classes)
                .saveAiResults(9L, "yolo-food-v1", List.of());
        assertEquals(RecognitionSession.Status.COMPLETED, session.getStatus());
        verify(sessions).save(session);
        verify(items, never()).save(any());
    }

    @Test
    void rejectsBboxThatWouldNeedDatabaseRounding() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);
        when(sessions.findLockedById(9L)).thenReturn(Optional.of(uploadedSession()));
        var detection = new RecognitionResultIngestionService.Prediction(
                "pho", new BigDecimal("0.91"), new BigDecimal("120"),
                new BigDecimal("0.1234567"), new BigDecimal("0.2"),
                new BigDecimal("0.2"), new BigDecimal("0.3"));
        FoodApiException ex = assertThrows(FoodApiException.class, () ->
                new RecognitionResultIngestionService(sessions, items, classes)
                        .saveAiResults(9L, "yolo-food-v1", List.of(detection)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        verify(items, never()).save(any());
    }
}
