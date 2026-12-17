"""Query the official Vietnamese National Institute of Nutrition (Viện Dinh dưỡng) food database.

Source: https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-thuc-pham (public lookup tool;
this script calls the same public endpoint the page uses). Raw responses are stored in sources/nin/ as provenance.

Usage:
  python nin_search.py --name "bánh mì"
  python nin_search.py --category 67f72d02a27d0000660030d2 [--pages 5]   (Thức ăn truyền thống)
"""
from __future__ import annotations

import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

BASE = "https://viendinhduong.vn/api/fe/foodNatunal/getPageFoodData"
OUT = Path(__file__).resolve().parent / "sources" / "nin"


def fetch(params: dict) -> dict:
    url = BASE + "?" + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers={"Accept": "application/json", "User-Agent": "FoodAI-capstone-research"})
    with urllib.request.urlopen(req, timeout=40) as resp:
        return json.loads(resp.read().decode("utf-8"))


def macros(item: dict) -> dict:
    out = {"kcal": item.get("energy")}
    for n in item.get("nutrition", []):
        if n.get("key") == "protein":
            out["protein"] = n.get("value")
        elif n.get("key") == "total-lipid-fat":
            out["fat"] = n.get("value")
        elif n.get("key") == "carbohydrate-by-difference":
            out["carbs"] = n.get("value")
    return out


def slug(text: str) -> str:
    return re.sub(r"[^a-z0-9]+", "_", text.lower().encode("ascii", "ignore").decode()).strip("_")[:50] or "q"


def main(argv: list[str]) -> int:
    OUT.mkdir(parents=True, exist_ok=True)
    if argv[0] == "--name":
        data = fetch({"page": 1, "pageSize": 50, "name": argv[1]})
        (OUT / f"name_{slug(argv[1])}_{abs(hash(argv[1])) % 10000}.json").write_text(
            json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
        items = data.get("data", [])
    else:
        cat = argv[1]
        pages = int(argv[3]) if len(argv) > 3 else 5
        items = []
        for page in range(1, pages + 1):
            data = fetch({"page": page, "pageSize": 100, "categories": cat})
            batch = data.get("data", [])
            (OUT / f"category_{cat}_p{page}.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
            items.extend(batch)
            if len(batch) < 100:
                break
            time.sleep(1)
    for it in items:
        print(it.get("code"), "|", it.get("name_vi"), "|", it.get("name_en"), "|", macros(it))
    print(f"# {len(items)} items")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
