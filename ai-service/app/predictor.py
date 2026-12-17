from io import BytesIO
from PIL import Image

CROSS_CLASS_DUPLICATE_IOU = 0.75


def box_iou(a: dict, b: dict) -> float:
    """Compute Intersection-over-Union between two {x1,y1,x2,y2} pixel bounding boxes."""
    ix1 = max(a["x1"], b["x1"])
    iy1 = max(a["y1"], b["y1"])
    ix2 = min(a["x2"], b["x2"])
    iy2 = min(a["y2"], b["y2"])
    iw = max(0.0, ix2 - ix1)
    ih = max(0.0, iy2 - iy1)
    inter = iw * ih
    if inter <= 0.0:
        return 0.0
    area_a = max(0.0, a["x2"] - a["x1"]) * max(0.0, a["y2"] - a["y1"])
    area_b = max(0.0, b["x2"] - b["x1"]) * max(0.0, b["y2"] - b["y1"])
    union = area_a + area_b - inter
    return inter / union if union > 0.0 else 0.0


def suppress_cross_class_duplicates(
    predictions: list[dict],
    iou_threshold: float = CROSS_CLASS_DUPLICATE_IOU,
) -> list[dict]:
    """
    Conservative BUG-003 filter: suppress a lower-confidence detection only when it
    heavily overlaps (IoU >= iou_threshold) a higher-confidence detection of a
    DIFFERENT class on approximately the same region. Never merges spatially separate
    portions and never collapses same-class detections.
    """
    if len(predictions) <= 1:
        return predictions
    ranked = sorted(enumerate(predictions), key=lambda pair: (-pair[1]["confidence"], pair[0]))
    kept: list[tuple[int, dict]] = []
    for idx, cand in ranked:
        duplicate = False
        for _, prev in kept:
            if prev["class_id"] != cand["class_id"]:
                if box_iou(prev["bounding_box"], cand["bounding_box"]) >= iou_threshold:
                    duplicate = True
                    break
        if not duplicate:
            kept.append((idx, cand))
    kept.sort(key=lambda pair: pair[0])
    return [item for _, item in kept]


def predict_food(model, image_bytes: bytes, confidence: float = 0.25):
    """
    Run YOLOv8 inference (detect or segment) and return every detected base-food instance.

    Preserves multiple instances (including duplicate classes) and emits bounding-box
    coordinates clamped to image bounds. Optional mask presence is recorded as metadata
    when a segmentation model produces masks, without making masks mandatory for HITL.
    """
    image = Image.open(BytesIO(image_bytes)).convert("RGB")
    image_width, image_height = image.size

    results = model.predict(
        source=image,
        conf=confidence,
        verbose=False,
    )

    predictions = []

    for result in results:
        boxes = getattr(result, "boxes", None)
        if boxes is None:
            continue

        masks = getattr(result, "masks", None)
        mask_count = len(masks.data) if (masks is not None and getattr(masks, "data", None) is not None) else 0
        names = getattr(result, "names", None) or getattr(model, "names", {})

        for idx, box in enumerate(boxes):
            class_id = int(box.cls[0].item())
            score = float(box.conf[0].item())
            food_name = names[class_id] if isinstance(names, dict) else names[class_id]

            raw_x1, raw_y1, raw_x2, raw_y2 = box.xyxy[0].tolist()
            x1 = max(0.0, min(float(image_width), float(raw_x1)))
            y1 = max(0.0, min(float(image_height), float(raw_y1)))
            x2 = max(0.0, min(float(image_width), float(raw_x2)))
            y2 = max(0.0, min(float(image_height), float(raw_y2)))
            if x2 <= x1 or y2 <= y1:
                continue

            predictions.append({
                "food_name": str(food_name),
                "class_id": class_id,
                "confidence": round(max(0.0, min(1.0, score)), 4),
                "bounding_box": {
                    "x1": round(x1, 2),
                    "y1": round(y1, 2),
                    "x2": round(x2, 2),
                    "y2": round(y2, 2),
                },
                "has_mask": idx < mask_count,
            })

    return suppress_cross_class_duplicates(predictions)
