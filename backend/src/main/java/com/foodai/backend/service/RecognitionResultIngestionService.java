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
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Internal BE-07 integration point for the TRUSTED server-side AI client.
 * Deliberately no public HTTP endpoint for injecting predicted labels/confidence.
 */
@Service
public class RecognitionResultIngestionService {
    private static final String SCANNER = "foodai-scanner-v3.1";
    private static final Set<String> TOOLS = Set.of("plate", "chopstick", "spoon");
    private static final Set<String> DEMO_LABELS = Set.of(
            "banh_bao", "banh_can", "banh_cuon", "banh_khot", "banh_mi", "banh_xeo",
            "bun_bo", "bun_cha", "ca_chien", "chao_long", "com_ga", "com_tam",
            "ga_nuong", "ga_ran", "goi_cuon", "mi_quang", "nem_nuong", "pho_bo",
            "thit_kho_trung", "xoi_man", "banh_mi_thit", "banh_mi_khong");

    public record Prediction(String label, BigDecimal confidence, BigDecimal estimatedGrams,
                             BigDecimal bboxX, BigDecimal bboxY,
                             BigDecimal bboxWidth, BigDecimal bboxHeight) {}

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
            if (p == null || p.label() == null || p.label().isBlank() || p.label().length() > 200 ||
                    p.confidence() == null || p.confidence().compareTo(BigDecimal.ZERO) < 0 ||
                    p.confidence().compareTo(BigDecimal.ONE) > 0 ||
                    (p.estimatedGrams() != null && (p.estimatedGrams().signum() <= 0 ||
                    p.estimatedGrams().compareTo(new BigDecimal("9999999.99")) > 0 ||
                    p.estimatedGrams().setScale(2, RoundingMode.HALF_UP).signum() <= 0))) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid AI prediction.");
            }
            checkBox(p);
            boolean v2 = "foodai-yolov8-v2".equals(modelVersion);
            boolean scanner = SCANNER.equals(modelVersion);
            if ((v2 || scanner) && (p.bboxX() == null ||
                    (p.estimatedGrams() != null && p.estimatedGrams().stripTrailingZeros().scale() > 2))) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid detection box or gram precision.");
            }
            if (v2 && !DEMO_LABELS.contains(p.label())) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid v2 detection.");
            }
            if (scanner && (TOOLS.contains(p.label()) || "human".equals(p.label()))) {
                throw new FoodApiException(HttpStatus.BAD_REQUEST, "Invalid scanner detection.");
            }
            Food food = publishedFood(modelVersion, p.label());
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
            if (food != null && p.estimatedGrams() != null &&
                    food.getStandardServingGrams() != null && food.getStandardServingGrams().signum() > 0) {
                BigDecimal ratio = p.estimatedGrams().divide(
                        food.getStandardServingGrams(), 3, RoundingMode.HALF_UP);
                if (ratio.signum() > 0 && ratio.compareTo(new BigDecimal("999999.999")) <= 0)
                    item.setPortionMultiplier(ratio);
            }
            item.setPortionMethod(p.estimatedGrams() == null ?
                    RecognitionItem.PortionMethod.UNKNOWN : RecognitionItem.PortionMethod.AI_ESTIMATE);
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

    private Food publishedFood(String version, String label) {
        boolean scanner = SCANNER.equals(version);
        if (scanner && ("banh_mi".equals(label) || "chua_ro_mon".equals(label))) return null;

        var mapping = classes.findByModelVersionAndClassLabel(version, label);
        if (scanner && DEMO_LABELS.contains(label)) {
            mapping = mapping.or(() -> classes.findByModelVersionAndClassLabel("foodai-yolov8-v2", label));
            if (!label.startsWith("banh_mi_")) {
                mapping = mapping.or(() -> classes.findByModelVersionAndClassLabel("foodai-yolov8-v1", label));
            }
        }
        // A withdrawn mapping must block fallback to an older catalog entry.
        return mapping.map(ModelFoodClass::getFood)
                .filter(f -> f.getCatalogStatus() == Food.CatalogStatus.PUBLISHED).orElse(null);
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
