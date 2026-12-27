"""Conservative subtype review for already detected baguettes. No new model calls."""

import cv2
import numpy as np

GENERIC, FILLED, PLAIN = "banh_mi", "banh_mi_thit", "banh_mi_khong"


def _matches(a, b):
    x, y, r, s = a
    l, t, u, v = b
    overlap = max(0, min(r, u) - max(x, l)) * max(0, min(s, v) - max(y, t))
    return overlap >= 0.4 * max(1, (r - x) * (s - y) + (u - l) * (v - t) - overlap)


def _appearance(image, box):
    # Ignore plate edges and the outer background. Color can support a model
    # hypothesis but cannot identify a meat filling by itself.
    pixels = np.asarray(image.crop(box))
    core = cv2.resize(pixels, (96, 96), interpolation=cv2.INTER_AREA)[12:84, 12:84]
    h, s, v = cv2.split(cv2.cvtColor(core, cv2.COLOR_RGB2HSV))
    crust = np.mean((h >= 6) & (h < 30) & (s > 25) & (v > 90))
    greens = np.mean((h >= 33) & (h < 96) & (s > 50) & (v > 45))
    reds = np.mean(((h < 6) | (h > 164)) & (s > 90) & (v > 70))
    return crust, greens + reds


def refine_bread(image, food, runs):
    """Use the strongest matching model hypothesis, never add correlated scores."""
    label = food["label"]
    if not label or label in (PLAIN, FILLED) or food.get("kind") == "sauce":
        return food
    if label != GENERIC and (
        (food.get("score") or 0) >= 0.55
        or not any(
            run["name"].startswith("FoodDetector")
            and any(
                row["label"] == GENERIC
                and row["score"] >= 0.8
                and _matches(food["box"], row["box"])
                for row in run["items"]
            )
            for run in runs
        )
    ):
        return food
    evidence = {}
    for run in runs:
        if run["name"].startswith(("V1", "FoodDetector")):
            continue
        for item in run["items"]:
            name = item["label"]
            if (
                name in (GENERIC, FILLED, PLAIN)
                and _matches(food["box"], item["box"])
                and (name not in evidence or item["score"] > evidence[name]["score"])
            ):
                evidence[name] = item
    if (FILLED in evidence) == (PLAIN in evidence):
        return food
    target = PLAIN if PLAIN in evidence else FILLED
    candidate = evidence[target]
    x, y, r, b = candidate["box"]
    if min(r - x, b - y) < 32:
        return food
    crust, contrast = _appearance(image, candidate["box"])
    if target == PLAIN:
        if candidate["score"] < 0.30 or crust < 0.60 or contrast > 0.02:
            return food
    elif (
        candidate["score"] < 0.55
        or contrast < 0.035
        or candidate["score"] < evidence.get(GENERIC, {}).get("score", 0)
    ):
        return food
    alternatives = dict.fromkeys([GENERIC, label, *food.get("alternatives", [])])
    return dict(
        food,
        label=target,
        score=candidate["score"],
        source=candidate["source"],
        alternatives=[k for k in alternatives if k != target],
        votes=1,
        review=True,
        status="review",
        grams=None,
        mask=candidate.get("mask", []) if candidate["box"] == food["box"] else [],
    )
