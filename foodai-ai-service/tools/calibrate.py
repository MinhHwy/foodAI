"""Build a demo calibration from independently weighed servings and binary masks."""
import argparse
import hashlib
import json
from pathlib import Path
from statistics import median
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app.demo_v2 import CLASSES, FOODS, VERSION, area_cm2, pixels_per_cm, positive, validate


def calibrate(manifest, root, weights):
    config = dict(manifest["settings"], version=VERSION, foods={},
                  sha256=hashlib.sha256(weights.read_bytes()).hexdigest())
    groups = {}
    splits = {}
    for sample in manifest["samples"]:
        scene, split = sample["scene"], sample["split"]
        if not scene or split not in ("train", "validation", "calibration", "test"):
            raise ValueError("Invalid scene or split")
        if splits.setdefault(scene, split) != split:
            raise ValueError(f"Scene in multiple splits: {scene}")
        if split != "calibration":
            continue
        shape = None
        objects = []
        for obj in sample["objects"]:
            if obj["label"] not in CLASSES:
                raise ValueError(f"Unknown label in {scene}")
            with Image.open(root / obj["mask"]) as image:
                mask = np.asarray(image.convert("L")) > 0
            if shape is not None and mask.shape != shape:
                raise ValueError(f"Mask sizes differ: {scene}")
            shape = mask.shape
            objects.append((obj["label"], mask))
        scale = pixels_per_cm(objects, config)
        for (label, mask), obj in zip(objects, sample["objects"]):
            if label not in FOODS:
                continue
            area = area_cm2(mask, scale)
            if not area or not positive(obj.get("grams")):
                raise ValueError(f"Invalid area, scale or weight: {scene}/{label}")
            groups.setdefault(label, []).append((scene, area, obj["grams"] / area))
    for label, rows in groups.items():
        if len({row[0] for row in rows}) < 3:
            continue
        areas = [row[1] for row in rows]
        config["foods"][label] = dict(minArea=min(areas), maxArea=max(areas),
                                      gPerCm2=median(row[2] for row in rows))
    validate(config)
    return config


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("weights", type=Path)
    args = parser.parse_args()
    calibration = calibrate(json.loads(args.manifest.read_text(encoding="utf8")),
                            args.manifest.parent, args.weights)
    args.weights.with_suffix(".json").write_text(
        json.dumps(calibration, indent=2, sort_keys=True, allow_nan=False) + "\n", encoding="utf8")
