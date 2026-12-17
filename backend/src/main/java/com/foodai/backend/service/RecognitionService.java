package com.foodai.backend.service;
import org.springframework.http.MediaType;
import com.foodai.backend.dto.request.ConfirmRecognitionItemRequest;
import com.foodai.backend.dto.request.CreateRecognitionSessionRequest;
import com.foodai.backend.dto.response.RecognitionResponse;
import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.RecognitionFeedback;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.entity.User;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.FoodRepository;
import com.foodai.backend.repository.RecognitionFeedbackRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.RecognitionSessionRepository;
import com.foodai.backend.service.RecognitionResultIngestionService.Prediction;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class RecognitionService {
    private static final Logger log = LoggerFactory.getLogger(RecognitionService.class);
    private static final String MOCK_MODEL_VERSION = "mock:foodai-demo-v1";

    private final RecognitionSessionRepository sessions;
    private final RecognitionItemRepository items;
    private final RecognitionFeedbackRepository feedback;
    private final FoodRepository foods;
    private final NutritionCalculator calculator;
    private final RecognitionResultIngestionService resultIngestion;
    private final RestClient aiClient;
    private final TransactionTemplate transactions;
    private final String aiBaseUrl;
    private final boolean useMock;
    private final boolean fallbackEnabled;
    private final boolean localStorageFallbackEnabled;
    private final java.nio.file.Path localUploadDir;
    private final String aiApiKey;
    /** HITL variant/portion resolver; null in legacy unit tests. */
    private CatalogSelectionResolver resolver;

    @Autowired(required = false)
    void setCatalogSelectionResolver(CatalogSelectionResolver resolver) {
        this.resolver = resolver;
    }

    public RecognitionService(RecognitionSessionRepository sessions,
                              RecognitionItemRepository items,
                              RecognitionFeedbackRepository feedback,
                              FoodRepository foods, NutritionCalculator calculator) {
        this.sessions = sessions;
        this.items = items;
        this.feedback = feedback;
        this.foods = foods;
        this.calculator = calculator;
        this.resultIngestion = null;
        this.aiClient = null;
        this.transactions = null;
        this.aiBaseUrl = null;
        this.useMock = false;
        this.fallbackEnabled = false;
        this.localStorageFallbackEnabled = false;
        this.localUploadDir = java.nio.file.Paths.get("./data/uploads").toAbsolutePath().normalize();
        this.aiApiKey = "";
    }

    public RecognitionService(RecognitionSessionRepository sessions,
                              RecognitionItemRepository items,
                              RecognitionFeedbackRepository feedback,
                              FoodRepository foods, NutritionCalculator calculator,
                              RecognitionResultIngestionService resultIngestion,
                              PlatformTransactionManager transactionManager,
                              String aiBaseUrl,
                              boolean useMock,
                              boolean fallbackEnabled) {
        this(sessions, items, feedback, foods, calculator, resultIngestion, transactionManager,
                aiBaseUrl, useMock, fallbackEnabled, false, "./data/uploads", "");
    }

    @Autowired
    public RecognitionService(RecognitionSessionRepository sessions,
                              RecognitionItemRepository items,
                              RecognitionFeedbackRepository feedback,
                              FoodRepository foods, NutritionCalculator calculator,
                              RecognitionResultIngestionService resultIngestion,
                              PlatformTransactionManager transactionManager,
                              @Value("${foodai.ai.base-url:http://localhost:8000/predict}") String aiBaseUrl,
                              @Value("${foodai.ai.mock:false}") boolean useMock,
                              @Value("${foodai.ai.fallback.enabled:false}") boolean fallbackEnabled,
                              @Value("${foodai.storage.local-fallback-enabled:true}") boolean localStorageFallbackEnabled,
                              @Value("${foodai.storage.local-dir:./data/uploads}") String localUploadDir,
                              @Value("${foodai.ai.api-key:}") String aiApiKey) {
        this.sessions = sessions;
        this.items = items;
        this.feedback = feedback;
        this.foods = foods;
        this.calculator = calculator;
        this.resultIngestion = resultIngestion;
        this.aiClient = buildAiClient();
        this.transactions = new TransactionTemplate(transactionManager);
        this.aiBaseUrl = aiBaseUrl;
        this.useMock = useMock;
        this.fallbackEnabled = fallbackEnabled;
        this.localStorageFallbackEnabled = localStorageFallbackEnabled;
        String dir = (localUploadDir == null || localUploadDir.isBlank()) ? "./data/uploads" : localUploadDir.trim();
        this.localUploadDir = java.nio.file.Paths.get(dir).toAbsolutePath().normalize();
        this.aiApiKey = aiApiKey == null ? "" : aiApiKey.trim();
    }

   private static RestClient buildAiClient() {
    HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    JdkClientHttpRequestFactory requestFactory =
            new JdkClientHttpRequestFactory(httpClient);

    requestFactory.setReadTimeout(Duration.ofSeconds(30));

    return RestClient.builder()
            .requestFactory(requestFactory)
            .build();
}
    @Transactional
    public RecognitionResponse create(CreateRecognitionSessionRequest request, User user) {
        java.nio.file.Path localPath = resolveAllowedLocalImage(request.imageUrl());
        if (localPath == null) {
            try {
                URI uri = URI.create(request.imageUrl());
                if (!"https".equalsIgnoreCase(uri.getScheme()) ||
                        !"res.cloudinary.com".equalsIgnoreCase(uri.getHost())) {
                    throw new IllegalArgumentException("Not a Cloudinary HTTPS image URL");
                }
            } catch (IllegalArgumentException ex) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST,
                        "imageUrl must be a valid HTTPS Cloudinary URL or local FoodAI upload URL from BE-05.");
            }
        }
        if (request.fileSizeBytes() != null &&
                (request.fileSizeBytes() < 1 || request.fileSizeBytes() > 10485760)) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Image size must be 1..10485760 bytes.");
        }
        RecognitionSession session = new RecognitionSession();
        session.setUser(user);
        session.setImageUrl(request.imageUrl());
        session.setCloudinaryPublicId(request.cloudinaryPublicId());
        session.setMimeType(request.mimeType());
        session.setFileSizeBytes(request.fileSizeBytes());
        session.setStatus(RecognitionSession.Status.UPLOADED);
        RecognitionSession saved = sessions.save(session);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            Long sessionId = saved.getId();
            String imageUrl = saved.getImageUrl();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(() -> processSession(sessionId, imageUrl));
                }
            });
        }
        return new RecognitionResponse(saved.getId(), saved.getStatus(),
                saved.getImageUrl(), null, List.of(), false);
    }

    private void processSession(Long sessionId, String imageUrl) {
        try {
            transactions.executeWithoutResult(status -> {
                RecognitionSession session = sessions.findLockedById(sessionId)
                        .orElseThrow(() -> new IllegalStateException("Recognition session disappeared."));
                if (session.getStatus() != RecognitionSession.Status.UPLOADED) return;
                session.setStatus(RecognitionSession.Status.PROCESSING);
                sessions.save(session);
            });

            if (useMock) {
                completeWithMock(sessionId);
                return;
            }

            java.nio.file.Path localPath = resolveAllowedLocalImage(imageUrl);
            AiResult result;
            if (localPath != null) {
                byte[] fileBytes = java.nio.file.Files.readAllBytes(localPath);
                String fname = localPath.getFileName().toString();
                String lower = fname.toLowerCase(java.util.Locale.ROOT);
                MediaType partMedia = lower.endsWith(".png") ? MediaType.IMAGE_PNG
                        : lower.endsWith(".webp") ? MediaType.parseMediaType("image/webp")
                        : MediaType.IMAGE_JPEG;
                org.springframework.core.io.ByteArrayResource resource = new org.springframework.core.io.ByteArrayResource(fileBytes) {
                    @Override
                    public String getFilename() {
                        return fname;
                    }
                };
                org.springframework.http.HttpHeaders partHeaders = new org.springframework.http.HttpHeaders();
                partHeaders.setContentType(partMedia);
                org.springframework.util.MultiValueMap<String, Object> multipart = new org.springframework.util.LinkedMultiValueMap<>();
                multipart.add("file", new org.springframework.http.HttpEntity<>(resource, partHeaders));

                var reqSpec = aiClient.post()
                        .uri(deriveMultipartPredictUrl(aiBaseUrl))
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .accept(MediaType.APPLICATION_JSON);
                if (!aiApiKey.isEmpty()) {
                    reqSpec = reqSpec.header("X-API-Key", aiApiKey);
                }
                result = reqSpec.body(multipart).retrieve().body(AiResult.class);
            } else {
                var reqSpec = aiClient.post()
                        .uri(aiBaseUrl)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON);
                if (!aiApiKey.isEmpty()) {
                    reqSpec = reqSpec.header("X-API-Key", aiApiKey);
                }
                result = reqSpec.body(java.util.Map.of(
                        "sessionId", sessionId,
                        "imageUrl", imageUrl
                )).retrieve().body(AiResult.class);
            }
            if (result == null || result.modelVersion() == null || result.predictions() == null) {
                throw new IllegalStateException("AI service returned an incomplete response.");
            }
            List<Prediction> predictions = result.predictions().stream()
                    .map(p -> new Prediction(p.label(), p.confidence(), p.estimatedGrams(),
                            p.bboxX(), p.bboxY(), p.bboxWidth(), p.bboxHeight(),
                            p.estimationMethod(), p.scaleSource(),
                            p.variant(), p.variantSource(), p.variantOptions(),
                            p.needsConfirmation(), p.kcalEstimate(), p.explanation()))
                    .toList();
            resultIngestion.saveAiResults(sessionId, result.modelVersion(), predictions);
        } catch (Exception ex) {
            log.error("AI recognition failed for session {}.", sessionId, ex);
            if (fallbackEnabled) {
                try {
                    completeWithMock(sessionId);
                    return;
                } catch (Exception mockException) {
                    log.error("Mock recognition fallback failed for session {}.", sessionId, mockException);
                }
            }
            markFailed(sessionId);
        }
    }

    private void completeWithMock(Long sessionId) {
        log.error("MOCK RECOGNITION ENABLED for session {}: generated results are synthetic and are NOT real AI predictions.",
                sessionId);
        transactions.executeWithoutResult(status -> {
            RecognitionSession session = sessions.findLockedById(sessionId)
                    .orElseThrow(() -> new IllegalStateException("Recognition session disappeared."));
            if (session.getStatus() != RecognitionSession.Status.PROCESSING ||
                    items.existsBySessionId(sessionId)) {
                throw new IllegalStateException("Session cannot accept mock recognition results.");
            }
            List<Food> mockFoods = new ArrayList<>();
            foods.findById(1L).ifPresent(mockFoods::add);
            foods.findById(2L).ifPresent(mockFoods::add);
            if (mockFoods.isEmpty()) {
                throw new IllegalStateException("Mock recognition requires food record ID 1 or 2.");
            }
            for (Food food : mockFoods) {
                RecognitionItem item = new RecognitionItem();
                item.setSession(session);
                item.setPredictedLabel(food.getNameVi());
                item.setPredictedFood(food);
                item.setConfidenceScore(new BigDecimal("0.95000"));
                item.setEstimatedGrams(food.getStandardServingGrams() == null
                        ? new BigDecimal("100.00") : food.getStandardServingGrams());
                item.setPortionMultiplier(BigDecimal.ONE.setScale(3));
                item.setPortionMethod(RecognitionItem.PortionMethod.AI_ESTIMATE);
                item.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
                items.save(item);
            }
            session.setModelVersion(MOCK_MODEL_VERSION);
            session.setStatus(RecognitionSession.Status.COMPLETED);
            session.setFinishedAt(finishedAt(session));
            sessions.save(session);
        });
    }

    private void markFailed(Long sessionId) {
        try {
            transactions.executeWithoutResult(status -> sessions.findLockedById(sessionId).ifPresent(session -> {
                session.setStatus(RecognitionSession.Status.FAILED);
                session.setErrorCode("AI_SERVICE_FAILURE");
                session.setFinishedAt(finishedAt(session));
                sessions.save(session);
            }));
        } catch (Exception ex) {
            log.error("Could not mark recognition session {} as failed.", sessionId, ex);
        }
    }

    private java.nio.file.Path resolveAllowedLocalImage(String imageUrl) {
        if (!localStorageFallbackEnabled || imageUrl == null || imageUrl.isBlank()) {
            return null;
        }
        try {
            String pathPart;
            if (imageUrl.startsWith("/")) {
                pathPart = URI.create("http://local.invalid" + imageUrl).getPath();
            } else {
                URI uri = URI.create(imageUrl);
                if (uri.getQuery() != null || uri.getFragment() != null) {
                    return null;
                }
                pathPart = uri.getPath();
            }
            String prefix = "/api/v1/images/local/";
            if (pathPart == null || !pathPart.startsWith(prefix)) {
                return null;
            }
            String filename = pathPart.substring(prefix.length());
            if (!com.foodai.backend.service.impl.CloudinaryServiceImpl.SAFE_LOCAL_FILENAME.matcher(filename).matches()) {
                return null;
            }
            java.nio.file.Path target = localUploadDir.resolve(filename).normalize();
            if (!target.startsWith(localUploadDir) || !java.nio.file.Files.isRegularFile(target)) {
                return null;
            }
            return target;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String deriveMultipartPredictUrl(String predictUrl) {
        if (predictUrl == null || predictUrl.isBlank()) {
            return "http://localhost:8000/predict-multipart";
        }
        String trimmed = predictUrl.trim();
        if (trimmed.endsWith("/predict")) {
            return trimmed.substring(0, trimmed.length() - "/predict".length()) + "/predict-multipart";
        }
        if (trimmed.endsWith("/")) {
            return trimmed + "predict-multipart";
        }
        return trimmed + "/predict-multipart";
    }

    private static LocalDateTime finishedAt(RecognitionSession session) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return session.getCreatedAt() != null && now.isBefore(session.getCreatedAt())
                ? session.getCreatedAt() : now;
    }

    private record AiRequest(Long sessionId, String imageUrl) {}
    private record AiResult(String modelVersion, List<AiPrediction> predictions) {}
    private record AiPrediction(String label, BigDecimal confidence, BigDecimal estimatedGrams,
                                BigDecimal bboxX, BigDecimal bboxY,
                                BigDecimal bboxWidth, BigDecimal bboxHeight,
                                String estimationMethod, String scaleSource,
                                String variant, String variantSource, List<String> variantOptions,
                                Boolean needsConfirmation, BigDecimal kcalEstimate,
                                String explanation) {}

    @Transactional(readOnly = true)
    public RecognitionResponse get(Long sessionId, User user) {
        RecognitionSession session = sessions.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Recognition session not found."));
        return response(session);
    }

    @Transactional
    public RecognitionResponse confirm(Long sessionId, Long itemId,
                                       ConfirmRecognitionItemRequest request, User user) {
        RecognitionSession session = sessions.findByIdAndUserId(sessionId, user.getId())
                .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Recognition session not found."));
        if (session.getStatus() != RecognitionSession.Status.COMPLETED) {
            throw new FoodApiException(HttpStatus.CONFLICT, "Recognition session has not completed.");
        }
        RecognitionItem item = items.findLockedById(itemId)
                .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Recognition item not found."));
        if (!sessionId.equals(item.getSession().getId())) {
            throw new FoodApiException(HttpStatus.NOT_FOUND, "Recognition item not found in session.");
        }
        if (request.status() != RecognitionItem.ItemStatus.CONFIRMED &&
                request.status() != RecognitionItem.ItemStatus.REJECTED) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "status must be CONFIRMED or REJECTED.");
        }
        if (item.getItemStatus() != RecognitionItem.ItemStatus.PREDICTED) {
            throw new FoodApiException(HttpStatus.CONFLICT, "Recognition item has already been reviewed.");
        }

        Food previousFood = item.getSelectedFood() != null ? item.getSelectedFood() : item.getPredictedFood();
        BigDecimal previousPortion = item.getPortionMultiplier();
        Food selected = null;
        BigDecimal portion = null;

        if (request.status() == RecognitionItem.ItemStatus.CONFIRMED) {
            Long foodId = request.foodId() != null ? request.foodId() :
                    (item.getPredictedFood() != null ? item.getPredictedFood().getId() : null);
            if (foodId == null) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "foodId is required for an unmapped label.");
            }
            selected = foods.findById(foodId)
                    .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Food not found."));
            if (selected.getCatalogStatus() != Food.CatalogStatus.PUBLISHED) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Only published foods may be selected.");
            }
            BigDecimal requestedPortion = request.portionMultiplier() != null ?
                    request.portionMultiplier() : item.getPortionMultiplier();
            BigDecimal grams;
            if (request.hasHitlSelection()) {
                if (resolver == null) throw new FoodApiException(HttpStatus.SERVICE_UNAVAILABLE, "Variant catalog is unavailable.");
                CatalogSelectionResolver.Selection s = resolver.select(selected, request.variantId(),
                        request.customVariantName(), request.portionKey(), request.quantity(), request.consumedGrams());
                grams = s.grams();
                portion = s.portionMultiplier();
                Map<String, Object> metadata = item.getDetectionMetadata() == null ? new LinkedHashMap<>()
                        : new LinkedHashMap<>(item.getDetectionMetadata());
                Map<String, Object> selection = new LinkedHashMap<>();
                selection.put("variantId", s.variant() == null ? null : s.variant().getId());
                selection.put("variantKey", s.variant() == null ? null : s.variant().getVariantKey());
                selection.put("variantName", s.variant() == null ? null : s.variant().getNameVi());
                selection.put("customVariantName", s.customVariantName());
                selection.put("portionKey", s.portion() == null ? null : s.portion().getPortionKey().name());
                selection.put("quantity", s.quantity());
                selection.put("weightSource", s.weightSource().name());
                metadata.put("userSelection", selection);
                item.setDetectionMetadata(metadata);
            } else {
                grams = request.consumedGrams() != null ? request.consumedGrams() :
                        (request.portionMultiplier() != null ? null : item.getEstimatedGrams());
                grams = calculator.grams(selected, grams, requestedPortion);
                portion = calculator.multiplier(grams, selected, requestedPortion);
            }
            if (grams != null) {
                if (grams.compareTo(NutritionCalculator.MIN_ITEM_GRAMS) < 0) {
                    throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng phải lớn hơn hoặc bằng 0,01 g.");
                }
                if (grams.compareTo(NutritionCalculator.MAX_ITEM_GRAMS) > 0) {
                    throw new FoodApiException(HttpStatus.BAD_REQUEST, "Khối lượng không được vượt quá 5.000 g.");
                }
            }
            if (portion != null && (portion.signum() <= 0 || portion.compareTo(new BigDecimal("999999.999")) > 0)) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Số khẩu phần không hợp lệ.");
            }
            item.setSelectedFood(selected);
            item.setPortionMultiplier(portion);
            item.setEstimatedGrams(grams);
            item.setPortionMethod(grams == null ? RecognitionItem.PortionMethod.UNKNOWN : RecognitionItem.PortionMethod.MANUAL);
        } else {
            if (request.foodId() != null || request.portionMultiplier() != null || request.consumedGrams() != null
                    || request.hasHitlSelection()) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "REJECTED does not accept food or portion values.");
            }
            item.setSelectedFood(null);
        }
        item.setItemStatus(request.status());
        items.save(item);

        boolean changedFood = !Objects.equals(
                previousFood == null ? null : previousFood.getId(),
                selected == null ? null : selected.getId());
        boolean changedPortion = previousPortion != null && portion != null &&
                previousPortion.compareTo(portion) != 0;
        if (changedFood || changedPortion ||
                (request.correctionNote() != null && !request.correctionNote().isBlank())) {
            RecognitionFeedback change = new RecognitionFeedback();
            change.setRecognitionItem(item);
            change.setUser(user);
            change.setPreviousFood(previousFood);
            change.setCorrectedFood(selected);
            change.setPreviousPortionMultiplier(previousPortion);
            change.setCorrectedPortionMultiplier(portion);
            change.setCorrectionNote(request.correctionNote());
            feedback.save(change);
        }
        return response(session);
    }

    private RecognitionResponse response(RecognitionSession session) {
        List<RecognitionResponse.Item> result = items.findBySessionIdOrderByIdAsc(session.getId())
                .stream().map(RecognitionService::toItem)
                .toList();
        return new RecognitionResponse(session.getId(), session.getStatus(),
                session.getImageUrl(), session.getModelVersion(), result);
    }

    private static Long id(Food food) { return food == null ? null : food.getId(); }

    /** Maps an item, exposing the bbox and the optional AI variant hint (never required). */
    @SuppressWarnings("unchecked")
    static RecognitionResponse.Item toItem(RecognitionItem i) {
        Map<String, Object> meta = i.getDetectionMetadata() == null ? Map.of() : i.getDetectionMetadata();
        Map<String, Object> selection = meta.get("userSelection") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        Object aiVariant = meta.get("variant");
        Object source = meta.get("variantSource");
        // A "default" variant is a placeholder, not a model prediction; only expose model output as a hint.
        String hint = aiVariant != null && "model".equals(String.valueOf(source)) ? aiVariant.toString() : null;
        return new RecognitionResponse.Item(
                i.getId(), i.getPredictedLabel(), id(i.getPredictedFood()),
                i.getPredictedFood() == null ? null : i.getPredictedFood().getNameVi(),
                i.getConfidenceScore(), id(i.getSelectedFood()),
                i.getSelectedFood() == null ? null : i.getSelectedFood().getNameVi(),
                i.getPortionMultiplier(), i.getEstimatedGrams(), i.getItemStatus(),
                i.getSelectedFood() != null ? i.getSelectedFood().getNutritionStatus() :
                    i.getPredictedFood() == null ? null : i.getPredictedFood().getNutritionStatus(),
                i.getBboxX(), i.getBboxY(), i.getBboxWidth(), i.getBboxHeight(),
                i.getPortionMethod() == null ? null : i.getPortionMethod().name(), hint,
                FoodDiaryService.longValue(selection.get("variantId")),
                FoodDiaryService.stringValue(selection.get("variantName")),
                FoodDiaryService.stringValue(selection.get("customVariantName")),
                FoodDiaryService.stringValue(selection.get("portionKey")));
    }
}
