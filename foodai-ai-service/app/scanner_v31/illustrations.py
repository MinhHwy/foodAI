"""Local flat-background artwork segmentation and zero-shot label suggestions."""

import hashlib
from functools import lru_cache
from time import perf_counter

import cv2
import numpy as np
from PIL import Image, ImageOps

from .prepare_labels import VISION, VOCAB, root

LABELS = [line.split("|")[0] for line in VOCAB.splitlines()]
NAMES = {
    line.split("|")[0]: line.split("|")[1]
    for line in VOCAB.splitlines()
    if not line.startswith("unknown|")
}
NAMES.update(cuon="Bánh cuộn", to_nuoc="Tô món nước")
SOURCE = "CLIP · Tranh 2D"


def drawing_regions(image, forced=False):
    # Cheap early exit for photos. Require a flat background and flat foreground.
    sample = np.asarray(image.resize((128, 128), Image.Resampling.NEAREST))
    r, g, b = (sample.astype(np.int32) // 8).transpose(2, 0, 1)
    palette = r * 1024 + g * 32 + b
    counts = np.bincount(palette.ravel())
    if counts.max() / palette.size < (0.12 if forced else 0.30):
        return []
    bg = np.median(sample[palette == counts.argmax()], axis=0).astype(np.int16)
    im = image.copy()
    im.thumbnail((800, 800))
    w, h = im.size
    a = np.asarray(im)
    foreground = np.max(np.abs(a.astype(np.int16) - bg), axis=2) > 26
    if not forced:
        # Test only foreground pixels so a photo on a white background stays a photo.
        if foreground.mean() < 0.04:
            return []
        variation = np.max(
            cv2.subtract(cv2.dilate(a, None), cv2.erode(a, None)), axis=2
        )[foreground]
        if (variation == 0).mean() < 0.05 or (variation <= 6).mean() < 0.16:
            return []
    span = max(3, round(min(w, h) * 0.025) | 1)
    binary = cv2.morphologyEx(
        foreground.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((span, span), np.uint8)
    )
    n, ids, stats, _ = cv2.connectedComponentsWithStats(binary)
    regions = []
    scale = np.array([image.width / w, image.height / h])
    for idx in range(1, n):
        x, y, bw, bh, area = map(int, stats[idx])
        if area < 0.01 * w * h or min(bw, bh) < max(12, 0.20 * max(bw, bh)):
            continue
        if sum([x == 0, y == 0, x + bw == w, y + bh == h]) >= 3:
            continue
        box = (
            np.rint(np.array([[x, y], [x + bw, y + bh]]) * scale)
            .astype(int)
            .ravel()
            .tolist()
        )
        contours, _ = cv2.findContours(
            (ids[y : y + bh, x : x + bw] == idx).astype(np.uint8),
            cv2.RETR_EXTERNAL,
            cv2.CHAIN_APPROX_SIMPLE,
        )
        poly = cv2.approxPolyDP(max(contours, key=cv2.contourArea), 1.1, True)
        mask = np.rint((poly.reshape(-1, 2) + [x, y]) * scale).astype(int).tolist()
        regions.append((box, mask))
    if not forced and not 2 <= len(regions) <= 12:
        return []
    # Cluster nearby top edges before sorting within a row.
    regions.sort(key=lambda r: r[0][1])
    ordered = []
    while regions:
        top = regions[0][0][1]
        row = [r for r in regions if r[0][1] <= top + 0.10 * image.height]
        ordered.extend(sorted(row, key=lambda r: r[0][0]))
        regions = regions[len(row) :]
    return ordered[:12]


@lru_cache(maxsize=1)
def model():
    import onnxruntime as ort

    path = root / "vision_model_quantized.onnx"
    labels = root / "labels.npy"
    if hashlib.sha256(path.read_bytes()).hexdigest() != VISION:
        raise ValueError("CLIP vision checksum mismatch")
    if (
        hashlib.sha256(VOCAB.encode() + labels.read_bytes()).hexdigest()
        != (root / "labels.sha256").read_text().strip()
    ):
        raise ValueError("Rebuild label embeddings with prepare_labels.py")
    vec = np.load(labels, allow_pickle=False)
    if vec.shape != (len(LABELS), 512) or not np.isfinite(vec).all():
        raise ValueError("CLIP label vectors invalid")
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 3
    opts.add_session_config_entry("session.intra_op.allow_spinning", "0")
    enc = ort.InferenceSession(str(path), opts, providers=["CPUExecutionProvider"])
    return enc, vec


def predict_scores(image, regions):
    enc, vec = model()
    predictions = []
    # Dynamic quantization varies with other inputs in a batch. Run each crop
    # separately to keep the same embedding when the user rescans its box.
    for box, _ in regions:
        crop = image.crop(box)
        frame = ImageOps.pad(
            crop,
            (224, 224),
            method=Image.Resampling.BICUBIC,
            color=crop.getpixel((0, 0)),
        )
        tensor = (np.asarray(frame) / 255.0 - (0.48145466, 0.4578275, 0.40821073)) / (
            0.26862954,
            0.26130258,
            0.27577711,
        )
        feature = enc.run(
            ["image_embeds"],
            {"pixel_values": tensor.transpose(2, 0, 1)[None].astype(np.float32)},
        )[0][0]
        predictions.append(vec @ (feature / max(np.linalg.norm(feature), 1e-8)))
    return predictions


def classify(scores):
    order = np.argsort(-scores, kind="stable")
    best = LABELS[order[0]]
    top = float(scores[order[0]])
    if best == "unknown" or top < 0.245 or not np.isfinite(top):
        return None, []
    near = list(
        dict.fromkeys(
            LABELS[i]
            for i in order
            if scores[i] >= top - 0.025 and LABELS[i] != "unknown"
        )
    )
    # Keep broad categories for ambiguous cuisines and invisible fillings.
    # JPEG artifacts can swap a wrap and a sandwich in a near tie. Require
    # both rolled bread descriptions, and retain the competing suggestion.
    if (
        best == "sandwich"
        and {"burrito", "wrap"}.issubset(near)
        and LABELS[order[1]] in ("burrito", "wrap")
        and top - scores[order[1]] < 0.01
    ):
        return "cuon", [LABELS[order[1]], best]
    if best in ("burrito", "wrap", "goi_cuon"):
        return "cuon", [best] + [key for key in ("wrap", "goi_cuon") if key != best][:1]
    if (
        best in ("pho", "mi_nuoc", "ramen", "canh")
        and len(set(near) & {"pho", "mi_nuoc", "ramen", "canh"}) >= 2
    ):
        if len(set(near) & {"pho", "mi_nuoc", "ramen"}) >= 2:
            return "mi_nuoc", [key for key in near if key in ("pho", "ramen", "canh")][
                :2
            ]
        return "to_nuoc", near[:2]
    if best in ("hamburger", "sandwich"):
        return "sandwich", ["hamburger"]
    return best, near[1:3]


def scan_drawing(image, mode, roi=None):
    started = perf_counter()
    regions = [(roi, [])] if roi else drawing_regions(image, mode == "drawing")
    if not regions:
        if mode != "drawing":
            return None
        if np.asarray(image.convert("L")).std() >= 6:
            regions = [([0, 0, *image.size], [])]
    start = perf_counter()
    warnings = [
        "Tranh 2D · Hãy kiểm tra từng gợi ý. Không thể suy ra khối lượng từ hình vẽ."
    ]
    try:
        scores = predict_scores(image, regions) if regions else []
    except Exception as exc:
        # Optional local runtime can raise provider-specific errors.
        if not isinstance(
            exc, (ImportError, OSError, ValueError, RuntimeError)
        ) and not type(exc).__module__.startswith("onnxruntime."):
            raise
        print("CLIP unavailable:", exc)
        scores = None
    if scores is None:
        warnings.append("CLIP chưa sẵn sàng. Bạn có thể nhập tên cho từng vùng.")
    foods = []
    raw = []
    for i, (box, mask) in enumerate(regions):
        row = scores[i] if scores is not None else None
        label, alternatives = classify(row) if row is not None else (None, [])
        item = {
            "box": box,
            "mask": mask,
            "score": None,
            "grams": None,
            "source": SOURCE,
        }
        raw_key = LABELS[int(np.argmax(row))] if row is not None else None
        raw.append(
            dict(
                item,
                label=None if raw_key == "unknown" else raw_key,
                similarity=round(float(row.max()), 5) if row is not None else None,
            )
        )
        foods.append(
            dict(
                item,
                label=label,
                alternatives=alternatives,
                id=f"r{i + 1}",
                kind="drawing",
                review=True,
                status="review" if label else "unknown",
                votes=1 if label else 0,
            )
        )
    run = {
        "name": SOURCE,
        "ms": round((perf_counter() - start) * 1000),
        "items": raw,
        "region": roi,
    }
    return {
        "drawing": True,
        "names": NAMES,
        "layoutMs": round((start - started) * 1000),
        "width": image.width,
        "height": image.height,
        "expert": False,
        "calibrated": False,
        "regions": [box for box, _ in regions],
        "tray": len(regions) > 1,
        "foods": foods,
        "runs": [run],
        "tools": [],
        "warnings": warnings,
    }
