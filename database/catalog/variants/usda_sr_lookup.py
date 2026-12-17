"""Offline lookup in the official USDA FoodData Central SR Legacy CSV release (April 2018).

Archive: sources/usda/FoodData_Central_sr_legacy_food_csv_2018-04.zip
SHA-256 (verified 2026-12-15): b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0
(identical to the checksum recorded in database/data/data05/sources.json).
Reads the archive in place (no extraction). Nutrient ids: 1008 kcal, 1003 protein, 1004 fat, 1005 carbohydrate.

Usage: python usda_sr_lookup.py "description words" [...]     (all words must match, case-insensitive)
       python usda_sr_lookup.py --id 173423 [...]
"""
from __future__ import annotations

import csv
import io
import sys
import zipfile
from pathlib import Path

ZIP = Path(__file__).resolve().parent / "sources" / "usda" / "FoodData_Central_sr_legacy_food_csv_2018-04.zip"
IDS = {"1008": "kcal", "1003": "protein", "1004": "fat", "1005": "carbs"}


def _member(z: zipfile.ZipFile, name: str) -> str:
    return next(n for n in z.namelist() if n.endswith("/" + name) or n == name)


def load_foods(z: zipfile.ZipFile) -> dict[str, str]:
    with z.open(_member(z, "food.csv")) as fh:
        return {r["fdc_id"]: r["description"] for r in csv.DictReader(io.TextIOWrapper(fh, "utf-8"))}


def load_macros(z: zipfile.ZipFile, wanted: set[str]) -> dict[str, dict]:
    out: dict[str, dict] = {fid: {} for fid in wanted}
    with z.open(_member(z, "food_nutrient.csv")) as fh:
        for r in csv.DictReader(io.TextIOWrapper(fh, "utf-8")):
            if r["fdc_id"] in wanted and r["nutrient_id"] in IDS:
                out[r["fdc_id"]][IDS[r["nutrient_id"]]] = float(r["amount"])
    return out


def lookup(ids: list[str] | None = None, words: list[str] | None = None, limit: int = 25) -> list[tuple]:
    with zipfile.ZipFile(ZIP) as z:
        foods = load_foods(z)
        if ids:
            chosen = [i for i in ids if i in foods]
        else:
            ws = [w.lower() for w in words or []]
            chosen = [fid for fid, d in foods.items() if all(w in d.lower() for w in ws)][:limit]
        macros = load_macros(z, set(chosen))
    return [(fid, foods[fid], macros[fid]) for fid in chosen]


def main(argv: list[str]) -> int:
    rows = lookup(ids=argv[1:]) if argv and argv[0] == "--id" else lookup(words=argv)
    for fid, desc, m in rows:
        print(fid, "|", desc, "|", m)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
