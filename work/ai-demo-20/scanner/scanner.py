"""Standalone local evaluation harness. No Spring, diary or remote image traffic."""

import hashlib
import io
import os
import sys
from collections import OrderedDict, defaultdict
from pathlib import Path
from threading import Lock
from time import perf_counter
from typing import Literal

import cv2
import numpy as np
import torch
import uvicorn
from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from PIL import Image, ImageOps
from starlette.concurrency import run_in_threadpool
from starlette.middleware.trustedhost import TrustedHostMiddleware

HERE = Path(__file__).resolve().parent
SERVICE = HERE.parents[2] / "foodai-ai-service"
sys.path.insert(0, str(SERVICE))
os.environ["YOLO_OFFLINE"] = "true"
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
from app.model_loader import load_model

LIMIT = 10 * 1024 * 1024


def decode(data):
    try:
        with Image.open(io.BytesIO(data), formats=["JPEG", "PNG", "WEBP"]) as image:
            if image.width * image.height > 32_000_000 or min(image.size) < 48:
                raise ValueError("size")
            image.draft("RGB", (1440, 1440))
            rgb = ImageOps.exif_transpose(image).convert("RGB")
            rgb.thumbnail((1440, 1440))
            return rgb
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
            return (len(votes[label]), max(d["score"] for d in votes[label].values()))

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
                    if BREAD[0] in votes and rank(variant)[1] < 0.70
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


def tray_regions(image, force):
    w, h = image.size
    scale = min(1, 640 / max(w, h))
    gray = cv2.resize(np.asarray(image.convert("L")), None, fx=scale, fy=scale)
    side = min(gray.shape)
    circles = cv2.HoughCircles(
        cv2.GaussianBlur(gray, (7, 7), 1.5),
        cv2.HOUGH_GRADIENT,
        1.2,
        side * 0.26,
        param1=110,
        param2=48,
        minRadius=max(6, int(side * 0.105)),
        maxRadius=int(side * 0.30),
    )
    boxes = []
    if circles is not None:
        for cx, cy, radius in circles[0][:6] / scale:
            r = radius * 1.06
            boxes.append(project([cx - r, cy - r, cx + r, cy + r], (0, 0), image.size))
    if len(boxes) >= 2 or not force:
        return boxes
    return [
        [int(x * w), int(y * h), round((x + 0.56) * w), round((y + 0.56) * h)]
        for x in (0, 0.44)
        for y in (0, 0.44)
    ]


class Scanner:
    def __init__(self):
        torch.set_num_threads(5)
        models = SERVICE / "models"
        if not (models / "demo-v2.pt").is_file():
            raise FileNotFoundError("Missing models/demo-v2.pt. Run git lfs pull.")
        self.old = load_model()
        if tuple(self.old.names.values()) != CLASSES[:20]:
            raise ValueError("Unexpected V1 classes")
        if (models / "demo-v2.json").exists():
            self.new, self.config = load_demo(models)
        else:
            self.new, self.config = load_candidate(models / "demo-v2.pt"), None

    def __call__(self, image, mode):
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

        old = infer("V1 · 640", 640, old=True)
        full = infer("V2 · 640", 640)
        small = infer("V2 · 416", 416)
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
        regions_before_tray = len(regions)
        if mode == "tray" or (
            not old and any(area(d["box"]) > 0.7 * w * h for d in full)
        ):
            detected = tray_regions(image, mode == "tray")
            if mode == "tray" or len(detected) >= 3:
                regions.extend(detected)
        tray = len(regions) > regions_before_tray
        regional = []
        for i, box in enumerate(regions):
            regional.extend(
                infer(f"Vùng {i + 1}", 416 if i >= regions_before_tray else 640, box)
            )
        foods = merge(
            old,
            full,
            small,
            regional,
            w * h if tray else None,
            settings["breadConfidence"],
        )
        gray = np.array(image.convert("L"))
        warnings = []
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
        return {
            "foods": foods,
            "tools": instruments,
            "runs": runs,
            "warnings": warnings,
            "width": w,
            "height": h,
            "calibrated": bool(self.config),
        }


def create_app(predict):
    app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)
    app.add_middleware(
        TrustedHostMiddleware, allowed_hosts=["127.0.0.1", "localhost", "testserver"]
    )
    cache = OrderedDict()
    lock = Lock()

    @app.get("/")
    def home():
        return FileResponse(HERE / "index.html", headers={"Cache-Control": "no-store"})

    def run(data, mode):
        # This cache lives only as long as this fixed pair of model instances.
        key = (mode, hashlib.sha256(data).digest())
        with lock:
            if key in cache:
                cache.move_to_end(key)
                return dict(cache[key], cached=True)
            try:
                image = decode(data)
            except ValueError:
                raise HTTPException(
                    400, "Ảnh hỏng hoặc kích thước không hỗ trợ."
                ) from None
            result = predict(image, mode)
            cache[key] = result
            if len(cache) > 32:
                cache.popitem(last=False)
            return dict(result, cached=False)

    @app.post("/scan")
    async def scan(request: Request, mode: Literal["auto", "tray"] = "auto"):
        if request.headers.get("x-foodai") != "scanner":
            raise HTTPException(403)
        data = bytearray()
        async for chunk in request.stream():
            if len(data) + len(chunk) > LIMIT:
                raise HTTPException(413, "Ảnh vượt 10 MB.")
            data.extend(chunk)
        return await run_in_threadpool(run, data, mode)

    return app


if __name__ == "__main__":
    uvicorn.run(
        create_app(Scanner()), host="127.0.0.1", port=8002, limit_concurrency=16
    )
