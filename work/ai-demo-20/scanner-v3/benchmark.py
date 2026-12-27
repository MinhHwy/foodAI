"""Offline evaluation against the running Scanner V3 on loopback only."""

import argparse
import ast
import hashlib
import json
import math
import re
import statistics
import time
from collections import Counter
from pathlib import Path

import requests

URL = "http://127.0.0.1:8003/scan"
HEADER = {"X-FoodAI": "scanner"}
SAMPLES = {
    "nem": "mach-ban-cach-lam-nem-nuong-bang-chao-202106181648022849.jpg",
    "pho": "Pho-bo-Ha-Noi-7-vnexpress*.jpg",
    "tray": "images (1).jpg",
    "family": "bua-com-gia-dinh-gia-re-3.png",
}


def sample(name):
    return min((Path.home() / "Downloads").glob(SAMPLES[name])).read_bytes()


def client():
    s = requests.Session()
    s.trust_env = False
    return s


def scan(session, data, refresh=True, **params):
    start = time.perf_counter()
    response = session.post(
        URL,
        params=dict(params, refresh=str(refresh).lower()),
        data=data,
        headers=HEADER,
        timeout=60,
        allow_redirects=False,
    )
    response.raise_for_status()
    result = response.json()
    if refresh and result["cached"]:
        raise RuntimeError("refresh=true returned a cached response")
    return result, round((time.perf_counter() - start) * 1000, 2)


def group(label):
    return "banh_mi" if (label or "").startswith("banh_mi") else label


def report(times):
    ordered = sorted(times)
    return {
        "n": len(times),
        "median_ms": statistics.median(times),
        "p95_ms": ordered[math.ceil(len(times) * 0.95) - 1],
        "max_ms": max(times),
    }


def baseline():
    path = (
        Path(__file__).resolve().parents[1] / "evidence/implement-scanner-compare.log"
    )
    if not path.exists():
        return {}
    results = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        m = re.fullmatch(r"\d+ (\S+) (\[.*?\]) (\[.*\])", line)
        if m:
            results[m[1]] = ast.literal_eval(m[2]) == ast.literal_eval(m[3])
    return results


def compare(root):
    rows = json.loads((root / "evaluation-v2/ab-nem.json").read_text(encoding="utf8"))[
        :121
    ]
    if len(rows) != 121 or any(
        (r["expected"] == "none") != (i >= 97) for i, r in enumerate(rows)
    ):
        raise ValueError("Expected original 97 food + 24 negative manifest")
    before = baseline()
    stats = Counter(
        single=0, negative=0, exact=0, review=0, empty=0, extra=0, unknown=0
    )
    changes = {"gain": [], "loss": []}
    times = []
    with client() as s:
        for i, row in enumerate(rows):
            key, expected = row["key"], row["expected"]
            data = (root / "sources-v2/photos" / (key + ".jpg")).read_bytes()
            result, ms = scan(s, data)
            if i == 0:
                print(
                    "expert",
                    result.get("expert"),
                    "calibrated",
                    result["calibrated"],
                    flush=True,
                )
            times.append(ms)
            foods = [f for f in result["foods"] if f["kind"] != "sauce"]
            stats["sauce"] += len(result["foods"]) - len(foods)
            labels = [f["label"] for f in foods]
            ok = [group(x) for x in labels] == ([group(expected)] if i < 97 else [])
            if i < 97:
                stats["single"] += ok
                stats["exact"] += labels == [expected]
                stats["empty"] += not labels
                stats["extra"] += len(labels) > 1
                stats["unknown"] += None in labels
                stats["review"] += any(f["review"] for f in foods)
                if expected.startswith("banh_mi"):
                    stats[expected] += labels == [expected]
            else:
                stats["negative"] += ok
            if key in before and before[key] != ok:
                changes["gain" if ok else "loss"].append(key)
            print(i, key, expected, labels, ms, ok, flush=True)
    print("summary", dict(stats), report(times), "baseline_rows", len(before), changes)


def repeat(name, count, cached):
    data = name.read_bytes() if isinstance(name, Path) else sample(name)
    times = []
    with client() as s:
        reference, _ = scan(s, data, refresh=not cached)
        for i in range(count):
            result, ms = scan(s, data, refresh=not cached)
            if result["cached"] != cached or result["foods"] != reference["foods"]:
                raise RuntimeError(f"{name} mismatch at {i + 1} cached={cached}")
            times.append(ms)
            if (i + 1) % 25 == 0:
                print(name, i + 1, "identical", flush=True)
    print(
        name,
        hashlib.sha256(data).hexdigest(),
        "foods_sha256",
        hashlib.sha256(
            json.dumps(reference["foods"], sort_keys=True).encode()
        ).hexdigest(),
        [f["label"] for f in reference["foods"]],
        "cached",
        cached,
        report(times),
        flush=True,
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("E:/FoodAI-data"))
    parser.add_argument("--repeat", type=int, default=0)
    parser.add_argument(
        "--sample", choices=SAMPLES, nargs="+", default=["nem", "pho", "tray"]
    )
    parser.add_argument("--cached", action="store_true")
    parser.add_argument("--image", type=Path, help="Local image for --repeat")
    args = parser.parse_args()
    if args.repeat > 0:
        for name in [args.image] if args.image else args.sample:
            repeat(name, args.repeat, args.cached)
    elif args.cached or args.repeat or args.image:
        parser.error("--cached and --image require --repeat > 0")
    else:
        compare(args.root)
