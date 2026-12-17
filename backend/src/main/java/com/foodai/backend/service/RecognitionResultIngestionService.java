package com.foodai.backend.service;

import com.foodai.backend.entity.Food;
import com.foodai.backend.entity.ModelFoodClass;
import com.foodai.backend.entity.RecognitionItem;
import com.foodai.backend.entity.RecognitionSession;
import com.foodai.backend.exception.FoodApiException;
import com.foodai.backend.repository.ModelFoodClassRepository;
import com.foodai.backend.repository.RecognitionItemRepository;
import com.foodai.backend.repository.RecognitionSessionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Internal BE-07 integration point for the TRUSTED server-side AI client.
 * Deliberately no public HTTP endpoint for injecting predicted labels/confidence.
 */
@Service
public class RecognitionResultIngestionService {
    public record Prediction(String label, BigDecimal confidence, BigDecimal estimatedGrams,
                             BigDecimal bboxX, BigDecimal bboxY,
                             BigDecimal bboxWidth, BigDecimal bboxHeight,
                             String estimationMethod, String scaleSource,
                             String variant, String variantSource, List<String> variantOptions,
                             Boolean needsConfirmation, BigDecimal kcalEstimate,
                             String explanation) {}

    private final RecognitionSessionRepository sessions;
    private final RecognitionItemRepository items;
    private final ModelFoodClassRepository classes;

    public RecognitionResultIngestionService(RecognitionSessionRepository sessions,
                                              RecognitionItemRepository items,
                                              ModelFoodClassRepository classes) {
        this.sessions = sessions;
        this.items = items;
        this.classes = classes;
    }

    @Transactional
    public void saveAiResults(Long sessionId, String modelVersion, List<Prediction> predictions) {
        if (modelVersion == null || modelVersion.isBlank() || modelVersion.length() > 100 ||
                predictions == null || predictions.size() > 50) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid AI model version or predictions.");
        }
        RecognitionSession session = sessions.findLockedById(sessionId)
                .orElseThrow(() -> new FoodApiException(HttpStatus.NOT_FOUND, "Recognition session not found."));
        if ((session.getStatus() != RecognitionSession.Status.UPLOADED &&
                session.getStatus() != RecognitionSession.Status.PROCESSING) ||
                items.existsBySessionId(sessionId)) {
            throw new FoodApiException(HttpStatus.CONFLICT, "AI results have already been processed.");
        }
        for (Prediction p : predictions) {
            validatePrediction(p);
            Food food = classes.findByModelVersionAndClassLabel(modelVersion, p.label())
                    .map(ModelFoodClass::getFood)
                    .filter(f -> f.getCatalogStatus() == Food.CatalogStatus.PUBLISHED).orElse(null);
            RecognitionItem item = new RecognitionItem();
            item.setSession(session);
            item.setPredictedLabel(p.label());
            item.setPredictedFood(food);
            item.setConfidenceScore(p.confidence().setScale(5, RoundingMode.HALF_UP));
            item.setEstimatedGrams(p.estimatedGrams() == null ? null :
                    p.estimatedGrams().setScale(2, RoundingMode.HALF_UP));
            item.setBboxX(normalizedBbox(p.bboxX()));
            item.setBboxY(normalizedBbox(p.bboxY()));
            item.setBboxWidth(normalizedBbox(p.bboxWidth()));
            item.setBboxHeight(normalizedBbox(p.bboxHeight()));
            item.setDetectionMetadata(buildDetectionMetadata(p));
            item.setExplanation(p.explanation() == null ? null :
                    p.explanation().length() > 1000
                            ? p.explanation().substring(0, 1000) : p.explanation());
            if (food != null && p.estimatedGrams() != null &&
                    food.getStandardServingGrams() != null && food.getStandardServingGrams().signum() > 0) {
                BigDecimal ratio = p.estimatedGrams().divide(
                        food.getStandardServingGrams(), 3, RoundingMode.HALF_UP);
                if (ratio.signum() > 0 && ratio.compareTo(new BigDecimal("999999.999")) <= 0)
                    item.setPortionMultiplier(ratio);
            }
            item.setPortionMethod(resolvePortionMethod(p));
            item.setItemStatus(RecognitionItem.ItemStatus.PREDICTED);
            items.save(item);
        }
        session.setModelVersion(modelVersion);
        session.setStatus(RecognitionSession.Status.COMPLETED);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        session.setFinishedAt(session.getCreatedAt() != null && now.isBefore(session.getCreatedAt())
                ? session.getCreatedAt() : now);
        sessions.save(session);
    }

    private static void validatePrediction(Prediction p) {
        if (p == null || p.label() == null || p.label().isBlank() || p.label().length() > 200 ||
                p.confidence() == null || p.confidence().compareTo(BigDecimal.ZERO) < 0 ||
                p.confidence().compareTo(BigDecimal.ONE) > 0 ||
                (p.estimatedGrams() != null && (p.estimatedGrams().signum() <= 0 ||
                p.estimatedGrams().compareTo(new BigDecimal("9999999.99")) > 0 ||
                p.estimatedGrams().setScale(2, RoundingMode.HALF_UP).signum() <= 0)) ||
                (p.estimationMethod() != null &&
                        !p.estimationMethod().matches("geometry|default_portion|bbox_approx")) ||
                (p.scaleSource() != null &&
                        !p.scaleSource().matches("fixed_camera|plate_override|ref_object:[a-z0-9_]+|default")) ||
                (p.variant() != null && p.variant().length() > 200) ||
                (p.variantSource() != null && !p.variantSource().matches("model|default|user")) ||
                (p.variantOptions() != null && p.variantOptions().size() > 50) ||
                (p.kcalEstimate() != null && p.kcalEstimate().compareTo(BigDecimal.ZERO) < 0) ||
                (p.explanation() != null && p.explanation().length() > 1000)) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid AI prediction.");
        }
        if (p.variantOptions() != null &&
                p.variantOptions().stream().anyMatch(o -> o == null || o.isBlank() || o.length() > 200)) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid AI prediction variant options.");
        }
        // A variant must not be declared when its source is missing (legacy payloads carry both null).
        if ((p.variant() != null) != (p.variantSource() != null)) {
            throw new FoodApiException(HttpStatus.BAD_REQUEST, "Variant requires variantSource.");
        }
        checkBox(p);
    }

    private static Map<String, Object> buildDetectionMetadata(Prediction p) {
        Map<String, Object> metadata = new HashMap<>();
        boolean legacy = p.estimationMethod() == null;
        metadata.put("estimationMethod", legacy ? "bbox_approx" : p.estimationMethod());
        metadata.put("scaleSource", legacy ? "default" : p.scaleSource());
        metadata.put("variant", p.variant());
        metadata.put("variantSource", p.variantSource());
        metadata.put("variantOptions", p.variantOptions() == null
                ? List.of() : p.variantOptions());
        boolean needsConfirmation = legacy || Boolean.TRUE.equals(p.needsConfirmation()) ||
                p.variant() == null || "default".equals(p.variantSource());
        metadata.put("needsConfirmation", needsConfirmation);
        metadata.put("kcalEstimate", p.kcalEstimate());
        return metadata;
    }

    private static RecognitionItem.PortionMethod resolvePortionMethod(Prediction p) {
        if (p.estimationMethod() == null) {
            // Legacy payload: no estimation metadata, keep previous behavior.
            return p.estimatedGrams() == null
                    ? RecognitionItem.PortionMethod.UNKNOWN : RecognitionItem.PortionMethod.AI_ESTIMATE;
        }
        if ("default_portion".equals(p.estimationMethod())) {
            return RecognitionItem.PortionMethod.UNKNOWN;
        }
        if ("geometry".equals(p.estimationMethod()) &&
                ("plate_override".equals(p.scaleSource()) ||
                        (p.scaleSource() != null && p.scaleSource().startsWith("ref_object:")))) {
            return RecognitionItem.PortionMethod.REFERENCE_OBJECT;
        }
        // Other geometry (fixed_camera/default scale) and bbox_approx.
        return RecognitionItem.PortionMethod.AI_ESTIMATE;
    }

    private static BigDecimal normalizedBbox(BigDecimal value) {
        return value == null ? null : value.setScale(6, RoundingMode.UNNECESSARY);
    }

    
private static void checkBox(Prediction p) {
    BigDecimal[] v = {
        p.bboxX(),
        p.bboxY(),
        p.bboxWidth(),
        p.bboxHeight()
    };

    boolean allNull = true;
    boolean allPresent = true;

    for (BigDecimal n : v) {
        allNull &= n == null;
        allPresent &= n != null;
    }

    if (!allNull && !allPresent) {
        throw new FoodApiException(
            HttpStatus.BAD_REQUEST,
            "Incomplete detection bbox."
        );
    }

    for (BigDecimal n : v) {
        if (n != null) {
            try {
                normalizedBbox(n);
            } catch (ArithmeticException ex) {
                throw new FoodApiException(
                    HttpStatus.BAD_REQUEST,
                    "Detection bbox supports at most six digits after the decimal point."
                );
            }
        }
    }

    if (allPresent) {
        BigDecimal half = new BigDecimal("0.5");

        BigDecimal halfWidth = v[2].multiply(half);
        BigDecimal halfHeight = v[3].multiply(half);

        BigDecimal left = v[0].subtract(halfWidth);
        BigDecimal right = v[0].add(halfWidth);

        BigDecimal top = v[1].subtract(halfHeight);
        BigDecimal bottom = v[1].add(halfHeight);

        if (v[0].signum() < 0 ||
            v[1].signum() < 0 ||
            v[2].signum() <= 0 ||
            v[3].signum() <= 0 ||
            left.signum() < 0 ||
            top.signum() < 0 ||
            right.compareTo(BigDecimal.ONE) > 0 ||
            bottom.compareTo(BigDecimal.ONE) > 0) {

            throw new FoodApiException(
                HttpStatus.BAD_REQUEST,
                "Invalid detection bbox (0..1)."
            );
        }
    }
}

}
