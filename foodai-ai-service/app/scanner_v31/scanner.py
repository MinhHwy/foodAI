"""Image decoding, model loading and per-dish inference for Scanner V3.1."""

import io
import os
from collections import defaultdict
from time import perf_counter

import cv2
import numpy as np
import torch
from PIL import Image, ImageOps

from app.demo_v2 import (
    BREAD,
    CLASSES,
    FOODS,
    TOOLS,
    grams,
    load_candidate,
    load_demo,
    pixels_per_cm,
)
from app.model_loader import BASE_DIR, load_model

from .bread import refine_bread
from .containers import find_containers
from .expert import LABELS as EXPERT_LABELS
from .expert import Expert
from .illustrations import scan_drawing
from .inclined import inclined_plates
from .layout import find_plates, is_tray, small_bowls


EXPERT_NAMES = {label: label for label in EXPERT_LABELS}
EXPERT_NAMES.update(pho_bo="pho", bun_bo="bun_bo_hue")


def decode(data):
    try:
        with Image.open(io.BytesIO(data), formats=["JPEG", "PNG", "WEBP"]) as image:
            if image.width * image.height > 32_000_000 or min(image.size) < 48:
                raise ValueError("size")
            image.draft("RGB", (1440, 1440))
            oriented = ImageOps.exif_transpose(image)
            oriented.thumbnail((1440, 1440))
            if "A" in oriented.getbands() or "transparency" in oriented.info:
                rgba = oriented.convert("RGBA")
                rgb = Image.new("RGB", rgba.size, "white")
                rgb.paste(rgba, mask=rgba.getchannel("A"))
                return rgb
            return oriented.convert("RGB")
    except (OSError, Image.DecompressionBombError, SyntaxError) as error:
        raise ValueError("image") from error


def project(coords, origin, size):
    return [
        max(0, min(size[i % 2], round(n + origin[i % 2]))) for i, n in enumerate(coords)
    ]


def area(box):
    x, y, r, b = box
    return max(0, r - x) * max(0, b - y)


def iou(a, b):
    overlap = area([max(a[0], b[0]), max(a[1], b[1]), min(a[2], b[2]), min(a[3], b[3])])
    return overlap / max(1, area(a) + area(b) - overlap)


def merge(old, full, small, regions, tray_area=None, bread_threshold=0.50):
    # One vote per pass and label, even for overlapping crops.
    groups = []
    for source, items in enumerate((full, old, small, regions)):
        for item in items:
            if item["label"] not in FOODS:
                continue
            if tray_area and area(item["box"]) >= 0.68 * tray_area:
                continue
            matches = [
                (iou(item["box"], group[0][1]["box"]), i)
                for i, group in enumerate(groups)
            ]
            overlap, idx = max(matches, default=(0, 0))
            if overlap < 0.32:
                groups.append([])
                idx = len(groups) - 1
            groups[idx].append((source, item))
    result = []
    for group in groups:
        votes = defaultdict(dict)
        for source, item in group:
            label = item["label"]
            if label in BREAD and item["score"] < bread_threshold:
                label = BREAD[0]
            previous = votes[label].get(source)
            if previous is None or previous["score"] < item["score"]:
                votes[label][source] = item

        def rank(label, votes=votes):
            v = votes[label]
            return (
                int(1 in v and len(v) > 1 and v[1]["score"] >= 0.85),
                len(v),
                max(d["score"] for d in v.values()),
            )

        labels = sorted(votes, key=rank, reverse=True)
        label = labels[0]
        # Multiple resolutions of the same network are correlated. Only suggest
        # V1 first when both full-frame V2 passes lack a strong prediction.
        anchor = next(
            (k for k in labels if 1 in votes[k] and votes[k][1]["score"] >= 0.90), None
        )
        if anchor and not any(s in (0, 2) and d["score"] >= 0.60 for s, d in group):
            label = anchor
        if all(k in BREAD for k in labels):
            variants = [k for k in labels if k != BREAD[0]]
            if len(variants) == 1:
                variant = variants[0]
                label = (
                    BREAD[0]
                    if BREAD[0] in votes and rank(variant)[2] < 0.70
                    else variant
                )
        sources = votes[label]

        def support(item, sources=sources):
            agreement = sum(
                iou(item["box"], other["box"]) for other in sources.values()
            )
            return (bool(item["mask"]), agreement, item["score"])

        best = max(sources.values(), key=support)
        if len(sources) == 1 and best["score"] < 0.55:
            continue
        if set(sources) == {3} and best["score"] < 0.70:
            continue
        if BREAD[1] in votes and BREAD[2] in votes:
            label = BREAD[0]
        review = (
            1 not in sources
            or len(sources) < 2
            or len(labels) > 1
            or best["score"] < 0.60
            or label == BREAD[0]
        )
        result.append(
            dict(
                best,
                label=label,
                alternatives=[k for k in labels if k != label],
                votes=len(sources),
                review=review,
                grams=None if review else best["grams"],
            )
        )
    return sorted(result, key=lambda d: (d["box"][1], d["box"][0]))[:50]


def match_region(box, items):
    return sorted(
        [d for d in items if iou(box, d["box"]) >= 0.32], key=lambda d: -d["score"]
    )


def separate_objects(items, frame_area):
    """Suppress ingredients contained in another dish, not repeated dish names."""
    result = []
    for item in sorted(items, key=lambda o: (-area(o["box"]), -o["score"])):
        box = item["box"]
        size = area(box)
        if item["score"] < 0.62 or not 0.025 * frame_area <= size <= 0.46 * frame_area:
            continue
        if any(
            iou(box, k["box"]) > 0.22
            or (
                k["box"][0] <= (box[0] + box[2]) / 2 <= k["box"][2]
                and k["box"][1] <= (box[1] + box[3]) / 2 <= k["box"][3]
            )
            for k in result
        ):
            continue
        result.append(item)
    return sorted(result[:8], key=lambda o: (o["box"][1], o["box"][0]))


def reconcile_regions(plates, items, image):
    """Start with independent boxes, then add uncovered rims from the oblique view."""
    w, h = image.size
    candidates = separate_objects(items, w * h)
    found = [(d["box"], 0.0) for d in candidates]
    for box, score in inclined_plates(image):
        if any(
            iou(box, b) > 0.18
            or (
                box[0] < (b[0] + b[2]) / 2 < box[2]
                and box[1] < (b[1] + b[3]) / 2 < box[3]
            )
            for b, _ in found
        ):
            continue
        found.append((box, score))
    if len(found) < 2:
        return plates
    return sorted(found[:8], key=lambda p: (p[0][1], p[0][0]))


def auto_regions(old, full):
    """Run the more expensive tray search only without convincing single-food evidence."""
    if (full and full[0]["score"] >= 0.7) or (old and old[0]["score"] >= 0.85):
        return False
    if old and full and old[0]["label"] == full[0]["label"]:
        return False
    return not any(d["label"] in BREAD for d in old + full)


def supports_multiple(items, frame_area):
    # Separate servings need independent spatial evidence, not just ingredients.
    substantial = [
        d
        for d in separate_objects(items, frame_area)
        if d["score"] >= 0.8 and area(d["box"]) >= 0.045 * frame_area
    ]
    return len(substantial) >= 2


def vessel_card(box, rows, experts):
    """Keep geometry even when the open-set label is unknown."""
    ranked = [
        d for d in sorted(rows, key=lambda d: -d["score"]) if iou(box, d["box"]) >= 0.16
    ]
    local = ranked[0] if ranked else None
    coarse = experts[0] if experts else None
    chosen = coarse if coarse and coarse["score"] >= 0.62 else None
    family = {
        "thit_kho_trung": "thit_kho",
        "ca_chien": "ca",
        "pho_bo": "pho",
        "xoi_man": "xoi",
    }
    if local and local["score"] >= 0.70:
        name = local["label"]
        supported_by_expert = name in EXPERT_NAMES or family.get(name) in EXPERT_NAMES
        if not chosen or not supported_by_expert or chosen["label"] in (name, family.get(name)):
            chosen = local
    label = chosen["label"] if chosen else None
    names = dict.fromkeys(d["label"] for d in experts + ranked if d["label"] != label)
    return {
        "box": box,
        "kind": "vessel",
        "label": label,
        "score": chosen["score"] if chosen else None,
        "mask": chosen.get("mask", []) if chosen else [],
        "source": chosen.get("source", "FoodDetector") if chosen else "Viền đĩa",
        "alternatives": list(names)[:3],
        "votes": int(bool(chosen)),
        "review": True,
        "grams": None,
        "status": "review" if chosen else "unknown",
    }


def tiles(w, h):
    return [
        [int(x * w), int(y * h), round((x + 0.56) * w), round((y + 0.56) * h)]
        for y in (0, 0.44)
        for x in (0, 0.44)
    ]


class Scanner:
    decode = staticmethod(decode)

    def __init__(self, *, expert=None):
        torch.set_num_threads(5)
        cv2.setNumThreads(3)
        self.expert = None
        if expert is None:
            expert = os.getenv("FOODAI_EXPERT") == "1"
        if expert:
            try:
                self.expert = Expert()
            except (OSError, ValueError, cv2.error) as exc:
                print("Expert disabled:", exc)
        models = BASE_DIR / "models"
        if not (models / "demo-v2.pt").is_file():
            raise FileNotFoundError("Missing models/demo-v2.pt. Run git lfs pull.")
        self.old = load_model()
        if tuple(self.old.names.values()) != CLASSES[:20]:
            raise ValueError("Unexpected V1 classes")
        if (models / "demo-v2.json").exists():
            self.new, self.config = load_demo(models)
        else:
            self.new, self.config = load_candidate(models / "demo-v2.pt"), None

    def __call__(self, image, mode, roi=None):
        if mode in ("auto", "drawing"):
            result = scan_drawing(image, mode, roi)
            if result is not None:
                return result
        w, h = image.size
        runs, instruments, masks = [], [], []
        settings = self.config or {
            "confidence": 0.30,
            "iou": 0.5,
            "breadConfidence": 0.50,
        }

        def infer(title, size, region=None, old=False):
            start = perf_counter()
            origin = region[:2] if region else (0, 0)
            model = self.old if old else self.new
            pred = model.predict(
                image.crop(region) if region else image,
                imgsz=size,
                conf=0.25 if old else settings["confidence"],
                iou=0.7 if old else settings["iou"],
                retina_masks=True,
                verbose=False,
                max_det=50,
                device="cpu",
            )[0]
            polygons = pred.masks.xy if pred.masks is not None else []
            rows = []
            for i, b in enumerate(pred.boxes):
                label = model.names[int(b.cls.item())]
                box = project(b.xyxy[0].tolist(), origin, image.size)
                if not area(box):
                    continue
                mask = []
                if i < len(polygons) and len(polygons[i]) >= 3:
                    poly = cv2.approxPolyDP(polygons[i], 1.0, True).reshape(-1, 2)
                    mask = (poly + origin).round().astype(int).tolist()
                item = {
                    "label": label,
                    "score": round(b.conf.item(), 5),
                    "box": box,
                    "mask": mask,
                    "grams": None,
                    "source": title,
                }
                rows.append(item)
                if not old and not region and size == 640:
                    if label in TOOLS:
                        instruments.append(item)
                    if self.config and i < len(polygons):
                        masks.append(
                            (item, pred.masks.data[i].cpu().numpy().astype(bool))
                        )
            runs.append(
                {
                    "name": title,
                    "ms": round((perf_counter() - start) * 1000),
                    "region": region,
                    "items": rows,
                }
            )
            return [x for x in rows if x["label"] in FOODS]

        warnings = []

        def supplemental(region=None):
            if not self.expert:
                return []
            started = perf_counter()
            try:
                items = self.expert.predict(image.crop(region) if region else image)
            except cv2.error:
                warnings.append("Không chạy được mô hình bổ sung. Đang dùng V1 và V2.")
                return []
            for row in items:
                if region:
                    row["box"] = project(row["box"], region[:2], image.size)
                row.update(source="FoodDetector", mask=[], grams=None)
            runs.append(
                {
                    "name": "FoodDetector",
                    "ms": round((perf_counter() - started) * 1000),
                    "region": region,
                    "items": items,
                }
            )
            return items

        # A complete mask on one large region cannot veto multiple dish proposals.
        old = [] if roi or mode == "tray" else infer("V1 · 640", 640, old=True)
        full = [] if roi else infer("V2 · 640", 640)
        started = perf_counter()
        inspect = mode == "tray" or (mode == "auto" and auto_regions(old, full))
        plates = [(roi, 1.0)] if roi else []
        tray = bool(roi)
        small = None
        if inspect and not roi:
            proposals = find_containers(image)
            # A fast secondary pass can distinguish several toppings on one dish
            # from a tray when the full-frame label is moderately confident.
            if (
                mode == "auto"
                and len(proposals) >= 2
                and full
                and full[0]["score"] >= 0.5
            ):
                small = infer("V2 · 416", 416)
                if any(
                    d["label"] == full[0]["label"] and d["score"] >= 0.65 for d in small
                ):
                    proposals = []
            if len(proposals) >= 2 or mode == "tray":
                plates = find_plates(image) if len(proposals) not in (2, 3) else []
                if is_tray(plates):
                    tray = True
                elif len(proposals) >= 2 and (
                    mode == "tray" or len(proposals) >= 3 or not full
                ):
                    plates = sorted(
                        proposals[:10],
                        key=lambda p: (
                            round((p[0][1] + p[0][3]) / (0.30 * h)),
                            p[0][0],
                        ),
                    )
                    tray = True
        layout_ms = round((perf_counter() - started) * 1000)
        # None means the full-frame expert has not run. Cache even an empty result.
        extra = supplemental() if tray or mode == "tray" else None
        if not tray and mode == "tray":
            plates = reconcile_regions(plates, extra, image)
            tray = len(plates) >= 2
            if not tray:
                old = infer("V1 · 640", 640, old=True)
        if tray:
            foods = []
            retries = 1
            for i, (box, _) in enumerate(plates):
                matches = match_region(box, extra)
                # The local model cannot refine broad classes outside its vocabulary.
                clear = bool(
                    matches
                    and matches[0]["score"] >= 0.75
                    and matches[0]["label"] not in FOODS
                    and matches[0]["label"] not in ("thit_kho", "ca", "pho", "xoi")
                )
                rows = [] if clear else infer(f"Đĩa {i + 1}", 416, box)
                if (
                    len(matches) > 1
                    and matches[0]["score"] - matches[1]["score"] < 0.30
                    and iou(matches[0]["box"], matches[1]["box"]) > 0.7
                ):
                    nearby = match_region(box, supplemental(box))
                    matches = [
                        m
                        for m in nearby
                        if m["score"] >= 0.8
                        and m["label"] in {k["label"] for k in matches}
                    ] + matches
                elif (
                    not matches
                    and retries
                    and not any(o["score"] >= 0.70 for o in rows)
                ):
                    retries -= 1
                    matches = match_region(box, supplemental(box))
                if roi and not matches and not any(o["score"] >= 0.70 for o in rows):
                    rows.extend(infer("V1 · 640", 640, box, old=True))
                foods.append(vessel_card(box, rows, matches))
            if roi:
                foods[0]["kind"] = "food"
                tray = False
            elif not any(o["label"] for o in foods):
                warnings.append(
                    "Thấy nhiều vùng nhưng chưa rõ tên món. Hãy kiểm tra từng phần."
                )
            if len(plates) >= 3:
                for box in small_bowls(image, plates):
                    foods.append(dict(vessel_card(box, [], []), kind="sauce"))
        if not tray and not roi:
            agree = (
                len(old) == len(full) == 1
                and old[0]["label"] == full[0]["label"]
                and min(old[0]["score"], full[0]["score"]) >= 0.75
                and iou(old[0]["box"], full[0]["box"]) >= 0.55
            )
            if small is None:
                small = [] if agree else infer("V2 · 416", 416)
            if self.config:
                ratio = pixels_per_cm(((o["label"], m) for o, m in masks), self.config)
                for o, m in masks:
                    if o["label"] in FOODS:
                        o["grams"] = grams(o["label"], m, ratio, self.config)
            regions = []
            for o in old:
                if (
                    o["score"] >= 0.65
                    and not any(
                        n["label"] == o["label"] and iou(n["box"], o["box"]) >= 0.5
                        for n in full
                    )
                    and min(o["box"][2] - o["box"][0], o["box"][3] - o["box"][1]) >= 48
                ):
                    regions.append(o["box"])
                if len(regions) >= 3:
                    break
            if mode == "tray":
                regions = tiles(w, h)
            regional = []
            for i, box in enumerate(regions):
                regional.extend(
                    infer(f"Vùng {i + 1}", 416 if mode == "tray" else 640, box)
                )
            foods = merge(
                old,
                full,
                small,
                regional,
                w * h if mode == "tray" else None,
                settings["breadConfidence"],
            )
            if mode == "tray":
                warnings.append(
                    "Chưa thấy rõ viền đĩa. Đã thử quét theo ô, hãy kiểm tra lại từng phần."
                )
            elif inspect and len(foods) <= 1 and len(plates) >= 1:
                warnings.append(
                    "Nếu ảnh có nhiều đĩa, hãy thử chế độ Mâm nhiều món hoặc khoanh vùng."
                )
            if mode == "single" and len(foods) > 1:
                foods = [max(foods, key=lambda o: (o["votes"], o["score"]))]
            # Corroborate each disputed region independently, sharing one expert pass.
            for index, main in enumerate(foods):
                if (
                    mode == "tray"
                    or not main["review"]
                    or main["label"] in BREAD
                    or main["score"] >= 0.88
                    # A multi-dish tie requires an expert that knows both labels.
                    or (len(foods) > 1 and main["label"] not in EXPERT_NAMES)
                ):
                    continue
                conflict = [
                    x
                    for x in old + full + small
                    if x["label"] != main["label"]
                    and x["label"] in EXPERT_NAMES
                    and iou(x["box"], main["box"]) >= 0.45
                ]
                if not conflict or (
                    main["score"] >= 0.60 and not any(x["score"] >= 0.70 for x in conflict)
                ):
                    continue
                if extra is None:
                    extra = supplemental()
                matches = match_region(main["box"], extra)
                if not matches or matches[0]["score"] < 0.75:
                    continue
                confirmation = matches[0]
                for other in sorted(conflict, key=lambda x: -x["score"]):
                    label = other["label"]
                    if other["score"] < 0.65 or label in BREAD[1:]:
                        continue
                    if len(foods) > 1 and iou(confirmation["box"], other["box"]) < 0.45:
                        continue
                    if confirmation["label"] == EXPERT_NAMES[label]:
                        foods[index] = dict(
                            other, review=True, grams=None, votes=1, alternatives=[main["label"]]
                        )
                        break
        if (
            not tray
            and extra is None
            and any(d["label"] in BREAD for d in full)
            and any(f["label"] not in BREAD and (f["score"] or 0) < 0.55 for f in foods)
        ):
            supplemental()
        foods = [refine_bread(image, f, runs) for f in foods]
        gray = np.asarray((image.crop(roi) if roi else image).convert("L"))
        if gray.mean() < 48:
            warnings.append("Ảnh tối. Hãy thử chụp gần nguồn sáng.")
        if cv2.Laplacian(gray, cv2.CV_64F).var() < 28:
            warnings.append("Ảnh thiếu chi tiết. Hãy lấy nét lại.")
        if gray.std() < 6:
            foods = []
        for food in foods:
            if area(food["box"]) > 0.85 * w * h:
                food.update(review=True, grams=None)
        if tray:
            if len(foods) < 2:
                warnings.append("Chưa tách được nhiều phần. Hãy chụp từng đĩa gần hơn.")
            for food in foods:
                food.update(review=True, grams=None)
        if warnings:
            for food in foods:
                food.update(review=True, grams=None)
        for i, food in enumerate(foods, 1):
            food.update(
                id=f"r{i}",
                kind=food.get("kind", "food"),
                status="unknown"
                if food["label"] is None
                else ("review" if food["review"] else "suggested"),
            )
        return {
            "layoutMs": layout_ms,
            "regions": [box for box, _ in plates] if tray else [],
            "expert": bool(self.expert),
            "tray": tray,
            "foods": foods,
            "tools": instruments,
            "runs": runs,
            "warnings": warnings,
            "width": w,
            "height": h,
            "calibrated": bool(self.config),
        }
