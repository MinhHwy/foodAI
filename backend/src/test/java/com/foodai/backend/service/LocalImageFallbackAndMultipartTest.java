package com.foodai.backend.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.foodai.backend.controller.FoodImageUploadController;
import com.foodai.backend.dto.request.CreateRecognitionSessionRequest;
import com.foodai.backend.dto.response.ImageUploadResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.ModelFoodClass;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.ModelFoodClassRepository;
import com.foodai.backend.repository.RecognitionFeedbackRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.RecognitionSessionRepository;
import com.foodai.backend.service.impl.CloudinaryServiceImpl;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class LocalImageFallbackAndMultipartTest {

    @TempDir
    Path tempDir;

    private static byte[] samplePngBytes() throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void localFallbackUploadAndServeLocalImageReturnsBytesWithNosniff() throws Exception {
        byte[] png = samplePngBytes();
        CloudinaryServiceImpl service = new CloudinaryServiceImpl(
                null, "foodai/food_images", true, tempDir.toString());
        MockMultipartFile file = new MockMultipartFile("file", "pho_bo.png", "image/png", png);

        ImageUploadResponse uploaded = service.uploadFoodImage(file);
        assertNotNull(uploaded);
        assertTrue(uploaded.getPublicId().startsWith("local/food_"));
        assertTrue(uploaded.getSecureUrl().startsWith("/api/v1/images/local/food_"));
        String filename = uploaded.getSecureUrl().substring("/api/v1/images/local/".length());
        assertTrue(CloudinaryServiceImpl.SAFE_LOCAL_FILENAME.matcher(filename).matches());

        FoodImageUploadController controller = new FoodImageUploadController(service);
        ResponseEntity<byte[]> served = controller.serveLocalFoodImage(filename);
        assertEquals(HttpStatus.OK, served.getStatusCode());
        assertEquals(MediaType.IMAGE_PNG, served.getHeaders().getContentType());
        assertEquals("nosniff", served.getHeaders().getFirst("X-Content-Type-Options"));
        assertArrayEquals(png, served.getBody());
    }

    @Test
    void localImageEndpointRejectsPathTraversalWith404() {
        CloudinaryServiceImpl service = new CloudinaryServiceImpl(
                null, "foodai/food_images", true, tempDir.toString());
        FoodImageUploadController controller = new FoodImageUploadController(service);

        assertEquals(HttpStatus.NOT_FOUND, controller.serveLocalFoodImage("../application.properties").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.serveLocalFoodImage("evil.jpg").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.serveLocalFoodImage("sub/food_1734420000000_0123456789abcdef0123456789abcdef.jpg").getStatusCode());
        assertNull(service.resolveLocalImage("../secret.txt"));
    }

    @Test
    void recognitionSessionAcceptsSafeLocalUrlAndRejectsInvalidUrl400() throws Exception {
        String filename = "food_1734420000000_0123456789abcdef0123456789abcdef.png";
        Files.write(tempDir.resolve(filename), samplePngBytes());

        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        RecognitionFeedbackRepository feedback = mock(RecognitionFeedbackRepository.class);
        FoodRepository foods = mock(FoodRepository.class);
        RecognitionResultIngestionService ingestion = mock(RecognitionResultIngestionService.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);

        when(sessions.save(any())).thenAnswer(inv -> {
            RecognitionSession s = inv.getArgument(0);
            ReflectionTestUtils.setField(s, "id", 42L);
            return s;
        });

        RecognitionService service = new RecognitionService(
                sessions, items, feedback, foods, new NutritionCalculator(), ingestion, txManager,
                "http://localhost:8000/predict", false, false, true, tempDir.toString(), "test-key");

        User user = new User(7L);
        String localUrl = "/api/v1/images/local/" + filename;
        assertNotNull(service.resolveAllowedLocalImage(localUrl));
        assertEquals("http://localhost:8000/predict-multipart",
                RecognitionService.deriveMultipartPredictUrl("http://localhost:8000/predict"));

        var resp = service.create(new CreateRecognitionSessionRequest(localUrl, "local/" + filename, "image/png", 128L), user);
        assertEquals(42L, resp.sessionId());
        assertEquals(RecognitionSession.Status.UPLOADED, resp.status());

        FoodApiException badUrl = assertThrows(FoodApiException.class, () ->
                service.create(new CreateRecognitionSessionRequest("http://127.0.0.1/private.jpg", null, "image/jpeg", 10L), user));
        assertEquals(HttpStatus.BAD_REQUEST, badUrl.getStatus());

        FoodApiException traversalUrl = assertThrows(FoodApiException.class, () ->
                service.create(new CreateRecognitionSessionRequest("/api/v1/images/local/../etc/passwd", null, "image/jpeg", 10L), user));
        assertEquals(HttpStatus.BAD_REQUEST, traversalUrl.getStatus());
    }

    @Test
    void ingestionAcceptsLegacy7FieldAndExtended15FieldPredictions() {
        RecognitionSessionRepository sessions = mock(RecognitionSessionRepository.class);
        RecognitionItemRepository items = mock(RecognitionItemRepository.class);
        ModelFoodClassRepository classes = mock(ModelFoodClassRepository.class);

        RecognitionSession session = new RecognitionSession();
        ReflectionTestUtils.setField(session, "id", 10L);
        session.setStatus(RecognitionSession.Status.PROCESSING);
        when(sessions.findLockedById(10L)).thenReturn(Optional.of(session));
        when(items.existsBySessionId(10L)).thenReturn(false);

        Food pho = new Food();
        ReflectionTestUtils.setField(pho, "id", 17L);
        pho.setNameVi("Phở bò");
        pho.setCatalogStatus(Food.CatalogStatus.PUBLISHED);
        ModelFoodClass mfc = mock(ModelFoodClass.class);
        when(mfc.getFood()).thenReturn(pho);
        when(classes.findByModelVersionAndClassLabel("foodai-yolov8-v1", "pho_bo"))
                .thenReturn(Optional.of(mfc));

        RecognitionResultIngestionService ingestion = new RecognitionResultIngestionService(sessions, items, classes);
        var legacy = new RecognitionResultIngestionService.Prediction(
                "pho_bo", new BigDecimal("0.88"), null,
                new BigDecimal("0.500000"), new BigDecimal("0.500000"),
                new BigDecimal("0.400000"), new BigDecimal("0.400000"));
        var extended = new RecognitionResultIngestionService.Prediction(
                "pho_bo", new BigDecimal("0.91"), new BigDecimal("350.00"),
                new BigDecimal("0.500000"), new BigDecimal("0.500000"),
                new BigDecimal("0.400000"), new BigDecimal("0.400000"),
                "geometry", "plate_override", "tai_chin", "model", List.of("tai", "tai_chin"),
                Boolean.TRUE, new BigDecimal("420"), "Detected pho bo bowl");

        ingestion.saveAiResults(10L, "foodai-yolov8-v1", List.of(legacy, extended));

        ArgumentCaptor<RecognitionItem> captor = ArgumentCaptor.forClass(RecognitionItem.class);
        verify(items, org.mockito.Mockito.times(2)).save(captor.capture());
        List<RecognitionItem> saved = captor.getAllValues();

        assertNull(saved.get(0).getDetectionMetadata());
        assertEquals(RecognitionItem.PortionMethod.UNKNOWN, saved.get(0).getPortionMethod());

        assertNotNull(saved.get(1).getDetectionMetadata());
        assertEquals("tai_chin", saved.get(1).getDetectionMetadata().get("variant"));
        assertEquals(RecognitionItem.PortionMethod.REFERENCE_OBJECT, saved.get(1).getPortionMethod());
        assertEquals("Detected pho bo bowl", saved.get(1).getExplanation());
    }
}
