"""Query USDA FoodData Central (public API, documented DEMO_KEY) and store raw responses as provenance.

Usage: python fdc_search.py "query" [dataType ...]
   or: python fdc_search.py --id 173423
Raw JSON is written to sources/fdc/ so every value used in the catalog can be traced to an FDC record.
Nutrient numbers: 208 energy kcal, 203 protein, 205 carbohydrate by difference, 204 total fat.
"""
from __future__ import annotations

import json
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent / "sources" / "fdc"
KEY = "DEMO_KEY"  # public USDA demo key (rate limited); no private credential involved
WANT = {"208": "kcal", "203": "protein", "205": "carbs", "204": "fat"}
ALT_ENERGY = {"957", "958"}  # Atwater general/specific energy (Foundation foods)


def fetch(url) -> dict:
    try:
        with urllib.request.urlopen(url, timeout=40) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as err:  # report and continue; never retry in a loop (rate limits)
        body = err.read().decode("utf-8", "replace")[:300]
        target = url if isinstance(url, str) else url.full_url
        print(f"HTTP {err.code} for {target.split('api_key')[0]}: {body}")
        return {}


def macros_from_search(food: dict) -> dict:
    out = {}
    for n in food.get("foodNutrients", []):
        num = str(n.get("nutrientNumber", ""))
        if num in WANT and n.get("value") is not None:
            out[WANT[num]] = n["value"]
        elif num in ALT_ENERGY and "kcal" not in out and n.get("unitName", "").upper() == "KCAL":
            out["kcal_atwater"] = n.get("value")
    return out


def macros_from_detail(food: dict) -> dict:
    out = {}
    for n in food.get("foodNutrients", []):
        nut = n.get("nutrient", {})
        num = str(nut.get("number", n.get("number", "")))
        amount = n.get("amount")
        if num in WANT and amount is not None:
            out[WANT[num]] = amount
    return out


def slug(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", text.lower()).strip("_")[:60]


def main(argv: list[str]) -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    if argv and argv[0] == "--id":
        fid = argv[1]
        data = fetch(f"https://api.nal.usda.gov/fdc/v1/food/{fid}?api_key={KEY}")
        (OUT / f"food_{fid}.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        print(fid, data.get("dataType"), "|", data.get("description"), "|", macros_from_detail(data))
        return 0
    query, types = argv[0], argv[1:] or ["Survey (FNDDS)", "SR Legacy"]
    body = json.dumps({"query": query, "pageSize": 12, "dataType": types}).encode("utf-8")
    req = urllib.request.Request(f"https://api.nal.usda.gov/fdc/v1/foods/search?api_key={KEY}", data=body,
                                 headers={"Content-Type": "application/json"}, method="POST")
    data = fetch(req)
    (OUT / f"search_{slug(query)}.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
    for food in data.get("foods", []):
        print(food.get("fdcId"), food.get("dataType"), "|", food.get("description"), "|", macros_from_search(food))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
