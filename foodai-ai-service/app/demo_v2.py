"""Instance segmentation and per-serving calibration for the fixed demo set."""
import hashlib
import json
import math
import os
from pathlib import Path
from statistics import median

import cv2
import numpy as np
from ultralytics import YOLO

from app.bbox import normalized_bbox

VERSION = "foodai-yolov8-v2"
SCANNER_VERSION = "foodai-scanner-v3.1"
BREAD = ("banh_mi", "banh_mi_thit", "banh_mi_khong")
TOOLS = ("plate", "chopstick", "spoon")
FOODS = ("banh_bao", "banh_can", "banh_cuon", "banh_khot", "banh_mi", "banh_xeo",
         "bun_bo", "bun_cha", "ca_chien", "chao_long", "com_ga", "com_tam",
         "ga_nuong", "ga_ran", "goi_cuon", "mi_quang", "nem_nuong", "pho_bo",
         "thit_kho_trung", "xoi_man", *BREAD[1:])
CLASSES = FOODS + TOOLS


def load_scanner():
    """Load the integrated scanner only for the V3.1 profile."""
    from app.scanner_v31.scanner import Scanner

    return Scanner(expert=os.getenv("FOODAI_EXPERT", "1") == "1")


def scanner_predictions(result):
    """Translate pixel boxes once, preserving distinct portions with the same label."""
    rows = []
    for food in result["foods"]:
        label = food.get("label")
        if food.get("kind") == "sauce" or label in TOOLS or label == "human":
            continue
        if not label and food.get("kind") != "vessel":
            continue
        box = dict(zip(("x1", "y1", "x2", "y2"), food["box"], strict=True))
        measured = (result.get("calibrated") and not result.get("drawing")
                    and food.get("kind") == "food" and not food.get("review") and label)
        rows.append({
            "label": label or "chua_ro_mon",
            # Required numeric transport field. CLIP similarities are not probabilities.
            "confidence": food.get("score") or 0.0,
            "estimatedGrams": food.get("grams") if measured else None,
            **normalized_bbox(box, result["width"], result["height"]),
        })
        if len(rows) == 50:
            break
    return rows


def positive(value):
    return type(value) in (float, int) and math.isfinite(value) and value > 0


def validate(config):
    if config["version"] != VERSION or set(config["cm"]) != set(TOOLS):
        raise ValueError("Wrong demo version or reference set")
    if not all(positive(v) for v in config["cm"].values()):
        raise ValueError("Invalid reference dimensions")
    for key in ("confidence", "iou", "spread", "breadConfidence", "plateRatio", "stickRatio", "spoonRatio"):
        if not positive(config[key]) or config[key] >= 1:
            raise ValueError(f"Invalid {key}")
    if not config["foods"]:
        raise ValueError("No calibrated foods")
    if config["breadConfidence"] < config["confidence"]:
        raise ValueError("Bread confidence must be at least the detection threshold")
    for label, row in config["foods"].items():
        if (label not in FOODS or not all(positive(row[k]) for k in ("minArea", "maxArea", "gPerCm2"))
                or row["maxArea"] < row["minArea"]):
            raise ValueError(f"Invalid calibration for {label}")


def load_demo(directory):
    directory = Path(directory)
    config = json.loads((directory / "demo-v2.json").read_text(encoding="utf8"))
    validate(config)
    weights = directory / "demo-v2.pt"
    if hashlib.sha256(weights.read_bytes()).hexdigest() != config["sha256"]:
        raise ValueError("Demo model checksum mismatch")
    return load_candidate(weights), config


def load_candidate(weights):
    model = YOLO(str(weights))
    if model.task != "segment" or tuple(model.names[i] for i in range(len(model.names))) != CLASSES:
        raise ValueError("Expected demo segmentation model with ordered classes")
    return model


def complete(mask):
    return (mask is not None and mask.any() and not mask[[0, -1]].any()
            and not mask[:, [0, -1]].any())


def pixels_per_cm(objects, config):
    scales = []
    for label, mask in objects:
        if label not in TOOLS or not complete(mask):
            continue
        points = cv2.findNonZero(mask.astype(np.uint8, copy=False))
        short, long = sorted(d + 1 for d in cv2.minAreaRect(points)[1])
        ratio = short / long
        if label == "plate":
            if ratio < config["plateRatio"]:
                continue
        elif ratio > config["stickRatio" if label == "chopstick" else "spoonRatio"]:
            continue
        scales.append(long / config["cm"][label])
    if not scales or max(scales) / min(scales) - 1 > config["spread"]:
        return None
    return float(median(scales))


def area_cm2(mask, scale):
    if not positive(scale) or not complete(mask):
        return None
    return float(np.count_nonzero(mask)) / scale ** 2


def grams(label, mask, scale, config):
    row = config["foods"].get(label)
    area = area_cm2(mask, scale)
    if not row or area is None or not row["minArea"] <= area <= row["maxArea"]:
        return None
    value = round(area * row["gPerCm2"], 2)
    return value if 0 < value <= 9999999.99 else None


def same_loaf(a, b, threshold):
    if a is None or b is None:
        return False
    intersection = np.count_nonzero(a & b)
    return intersection > threshold * np.count_nonzero(a | b)


def predict_demo(image, model, config):
    calibrated = config is not None
    if not calibrated:
        config = dict(confidence=.30, iou=.50, breadConfidence=.50, foods={})
    width, height = image.size
    result = model.predict(source=image, conf=config["confidence"], iou=config["iou"],
                           retina_masks=True, verbose=False)[0]
    if result.boxes is None or not len(result.boxes):
        return []
    masks = result.masks
    if masks is not None and (len(masks.data) != len(result.boxes)
                              or tuple(masks.data.shape[-2:]) != (height, width)):
        raise ValueError("Unaligned segmentation masks")
    objects = []
    for i, box in enumerate(result.boxes):
        label = CLASSES[int(box.cls.item())]
        mask = None if masks is None else masks.data[i].cpu().numpy().astype(bool, copy=False)
        objects.append((label, mask, float(box.conf.item()), box.xyxy[0].tolist()))
    scale = None
    if calibrated:
        scale = pixels_per_cm(((label, mask) for label, mask, _, _ in objects), config)
    predictions = []
    loaves = []
    for label, mask, score, coords in sorted(objects, key=lambda obj: -obj[2]):
        if label in TOOLS:
            continue
        if label in BREAD:
            match = next((p for m, p in loaves if same_loaf(mask, m, config["iou"])), None)
            if match is not None:
                if label != BREAD[0] and label != match["label"] and score >= config["breadConfidence"]:
                    match.update(label=BREAD[0], estimatedGrams=None)
                continue
            if score < config["breadConfidence"] or mask is None or not mask.any():
                label = BREAD[0]
        box = dict(zip(("x1", "y1", "x2", "y2"), coords))
        item = {"label": label, "confidence": round(score, 5),
                "estimatedGrams": grams(label, mask, scale, config),
                **normalized_bbox(box, width, height)}
        if label in BREAD:
            loaves.append((mask, item))
        predictions.append(item)
    return predictions[:50]


if __name__ == "__main__":
    import argparse
    from PIL import Image, ImageOps

    parser = argparse.ArgumentParser(description="Preview demo-v2 locally without estimating grams")
    parser.add_argument("images", type=Path, nargs="+")
    args = parser.parse_args()
    candidate = load_candidate(Path(__file__).resolve().parents[1] / "models/demo-v2.pt")
    for path in args.images:
        with Image.open(path) as source:
            image = ImageOps.exif_transpose(source).convert("RGB")
        print(json.dumps({"image": path.name, "predictions": predict_demo(image, candidate, None)}))
