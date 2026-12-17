"""Local QA only. Run from repo root on the machine with the external evaluation set."""

import json
import statistics
import time
from collections import Counter
from pathlib import Path

import requests

s = requests.Session()


def scan(data, mode="auto"):
    r = s.post(
        "http://127.0.0.1:8002/scan",
        params={"mode": mode},
        data=data,
        headers={"X-FoodAI": "scanner"},
        timeout=45,
    )
    r.raise_for_status()
    return r.json()


def group(label):
    return "banh_mi" if label.startswith("banh_mi") else label


if __name__ == "__main__":
    root = Path("E:/FoodAI-data")
    rows = json.loads((root / "evaluation-v2/ab-nem.json").read_text())
    stats = Counter()
    durations = []
    for i, r in enumerate(rows[:121]):
        b = (root / "sources-v2/photos" / (r["key"] + ".jpg")).read_bytes()
        start = time.perf_counter()
        d = scan(b)
        durations.append(time.perf_counter() - start)
        labels = [group(x["label"]) for x in d["foods"]]
        truth = [] if i >= 97 else [group(r["expected"])]
        stats["negative" if i >= 97 else "single"] += int(labels == truth)
        if i < 97:
            stats["review"] += int(any(x["review"] for x in d["foods"]))
            stats["empty"] += not labels
        print(i, r["key"], truth, labels)
    print(stats, "median", statistics.median(durations), "p95", sorted(durations)[114])
    for pattern in [
        "mach-ban-cach-lam-nem-nuong-bang-chao-202106181648022849.jpg",
        "Pho-bo-Ha-Noi-7-vnexpress*.jpg",
        "bua-com-gia-dinh-gia-re-3.png",
    ]:
        raw = next((Path.home() / "Downloads").glob(pattern)).read_bytes()
        base = scan(raw)
        start = time.perf_counter()
        for _ in range(100):
            check = scan(raw)
            assert check["cached"] and check["foods"] == base["foods"]
        print(
            "100 identical cached",
            [x["label"] for x in base["foods"]],
            (time.perf_counter() - start) * 10,
            "ms avg",
        )
