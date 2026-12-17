"""Use pre-annotated dish centers. Count exact one-to-one localization, not food accuracy."""

import json
from pathlib import Path

from benchmark import client, scan

HERE = Path(__file__).resolve().parent


def measure(centers, result):
    boxes = [f["box"] for f in result["foods"] if f["kind"] != "sauce"]
    matches = []
    for x, y in centers:
        x *= result["width"]
        y *= result["height"]
        matches.append(
            [i for i, (a, b, c, d) in enumerate(boxes) if a <= x <= c and b <= y <= d]
        )
    found = [ids[0] for ids in matches if len(ids) == 1]
    unique = sum(found.count(i) == 1 for i in found)
    return len(centers) == len(boxes) == unique, unique, len(boxes)


if __name__ == "__main__":
    truth = json.loads((HERE / "trays.json").read_text())
    with client() as s:
        for mode in ["auto", "tray"]:
            correct = hits = expected = returned = 0
            for name, centers in truth.items():
                data = (HERE.parent / "scratch" / "trays" / name).read_bytes()
                result, ms = scan(s, data, mode=mode)
                ok, count, size = measure(centers, result)
                correct += ok
                hits += count
                expected += len(centers)
                returned += size
                print(
                    name,
                    mode,
                    ms,
                    ok,
                    count,
                    len(centers),
                    size,
                    [
                        (f["label"], f["box"])
                        for f in result["foods"]
                        if f["kind"] != "sauce"
                    ],
                    flush=True,
                )
            print(
                mode,
                "exact",
                correct,
                "/",
                len(truth),
                "unique centers",
                hits,
                "/",
                expected,
                "regions",
                returned,
                flush=True,
            )
