"""Compare actual 416 px V2 regional predictions, without changing live inference."""

from pathlib import Path
from statistics import median
from time import perf_counter

import cv2
import torch
from scanner import SERVICE, decode, find_plates, load_candidate

if __name__ == "__main__":
    cv2.setNumThreads(3)
    torch.set_num_threads(5)
    model = load_candidate(SERVICE / "models" / "demo-v2.pt")
    image = decode((Path.home() / "Downloads" / "images (1).jpg").read_bytes())
    crops = [image.crop(box) for box, _ in find_plates(image)]

    def run(batch):
        start = perf_counter()
        kwargs = {
            "imgsz": 416,
            "conf": 0.3,
            "iou": 0.5,
            "retina_masks": True,
            "device": "cpu",
            "verbose": False,
            "max_det": 50,
        }
        results = (
            model.predict(crops, **kwargs)
            if batch
            else [model.predict(img, **kwargs)[0] for img in crops]
        )
        return round((perf_counter() - start) * 1000, 1), [
            [
                [model.names[int(b.cls.item())], round(b.conf.item(), 3)]
                for b in pred.boxes
            ]
            for pred in results
        ]

    samples = {False: [], True: []}
    for step in range(6):
        for batch in (False, True) if step % 2 == 0 else (True, False):
            ms, rows = run(batch)
            if step:
                samples[batch].append(ms)
            print("batch", batch, ms, rows, flush=True)
    print("median", {k: median(v) for k, v in samples.items()})
