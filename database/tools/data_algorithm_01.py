"""Offline DATA-ALGORITHM-01 coverage. No network, DB, approval or runtime writes.

Inputs are explicitly supplied historical snapshots, never current DB evidence.
Output is a preparation report, not an import manifest or an approval receipt.
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
import hashlib
import json
from pathlib import Path
import re

METRICS = ("kcal", "protein", "carbs", "fat")
UNITS = {"G", "KG", "ML", "L", "PIECE"}


def read(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"), parse_float=Decimal)


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def number(value, *, positive=False):
    if value is None or isinstance(value, bool):
        raise ValueError("Missing or non-numeric value")
    try:
        result = Decimal(str(value))
    except InvalidOperation as error:
        raise ValueError("Invalid decimal") from error
    if not result.is_finite() or result < 0 or positive and result == 0:
        raise ValueError("Invalid numeric range")
    return result


def instant(value):
    parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if parsed.tzinfo is None:
        raise ValueError("Explicit timestamp offset required")
    return parsed.astimezone(timezone.utc)


def references(documents):
    """Use reviewed source records only. Never promote candidate name matches."""
    result = {}
    for document in documents:
        subset = document.get("nutritionSubset", document)
        sources = {source["sha256"] for source in subset.get("sources", [])
                   if source.get("license") == "CC0-1.0"}
        for row in subset.get("mappings", []):
            key = row["ingredientKey"]
            if key in result:
                raise ValueError("Ambiguous reference: " + key)
            reasons = []
            if row.get("status") != "APPROVED":
                reasons.append("REFERENCE_NOT_APPROVED")
            if not sources or row.get("archiveSha256") not in sources:
                reasons.append("SOURCE_ARCHIVE_NOT_BOUND")
            if row.get("sourceUrl") != "https://fdc.nal.usda.gov/food-details/" + str(row.get("fdcId")):
                reasons.append("SOURCE_RECORD_NOT_BOUND")
            if number(row.get("basisGrams"), positive=True) != 100:
                reasons.append("BASIS_NOT_100G")
            result[key] = dict(row=row, reasons=reasons)
    return result


def mass(quantity, unit, conversion=None):
    quantity = number(quantity, positive=True)
    if unit not in UNITS:
        raise ValueError("Unsupported recipe unit")
    if unit in {"G", "KG"}:
        return quantity * (1000 if unit == "KG" else 1)
    if not conversion or conversion.get("status") != "APPROVED":
        return None
    if not conversion.get("sourceUrl", "").startswith("https://"):
        return None
    if conversion.get("unit") != unit:
        return None
    return quantity * number(conversion.get("gramsPerUnit"), positive=True)


def recipe_coverage(catalog, docs, conversions=()):
    ingredients = {row["id"]: row for row in catalog["ingredients"]}
    if len(ingredients) != len(catalog["ingredients"]):
        raise ValueError("Duplicate ingredient ID")
    refs = references(docs)
    conversion_map = {}
    for conversion in conversions:
        key = (conversion["ingredientKey"], conversion.get("unit"))
        if key in conversion_map:
            raise ValueError("Ambiguous conversion")
        conversion_map[key] = conversion
    recipes = []
    recipe_ids = set()
    for recipe in sorted(catalog["recipes"], key=lambda row: row["id"]):
        if recipe["id"] in recipe_ids:
            raise ValueError("Duplicate recipe ID")
        recipe_ids.add(recipe["id"])
        if recipe["status"] != "PUBLISHED":
            continue
        servings = number(recipe["yield_servings"], positive=True)
        lines = []
        values = {metric: [] for metric in METRICS}
        for line in catalog["recipe_ingredients"]:
            if line["recipe_id"] != recipe["id"]:
                continue
            ingredient = ingredients.get(line["ingredient_id"])
            if ingredient is None:
                raise ValueError("Recipe ingredient identity missing")
            key = ingredient["ingredient_key"]
            grams = mass(line["quantity"], line["unit_code"],
                         conversion_map.get((key, line["unit_code"])))
            reference = refs.get(key)
            reasons = []
            if grams is None:
                reasons.append("MASS_CONVERSION_MISSING")
            if not reference:
                reasons.append("REFERENCE_MISSING")
            elif reference["reasons"]:
                reasons.extend(reference["reasons"])
            if reference and (ingredient["food_state"] == "UNKNOWN"
                              or reference["row"].get("state") != ingredient["food_state"]):
                reasons.append("STATE_NOT_MATCHED")
            nutrients = reference["row"].get("nutrients", {}) if reference else {}
            for metric in METRICS:
                value = nutrients.get(metric)
                if value is None:
                    reasons.append("MISSING_" + metric.upper())
                values[metric].append(None if reasons_for_metric(reasons, metric) or value is None
                                      else number(value) * grams / 100)
            lines.append(dict(ingredientKey=key, unit=line["unit_code"], quantity=line["quantity"],
                              edibleGrams=grams, state=ingredient["food_state"],
                              sourceUrl=reference["row"].get("sourceUrl") if reference else None,
                              sourceRecordId=reference["row"].get("fdcId") if reference else None,
                              reasonCodes=sorted(set(reasons))))
        if not lines:
            raise ValueError("Published recipe has no ingredients")
        metrics = {}
        for metric, entries in values.items():
            known = [entry for entry in entries if entry is not None]
            status = "COMPLETE" if len(known) == len(entries) else "PARTIAL" if known else "UNKNOWN"
            subtotal = sum(known, Decimal(0)) if known else None
            total = subtotal if status == "COMPLETE" else None
            metrics[metric] = dict(status=status, total=total, perServing=total / servings if total is not None else None,
                                   knownSubtotal=subtotal, missingCount=len(entries) - len(known))
        recipes.append(dict(recipeId=recipe["id"], recipeKey=recipe["recipe_key"],
                            foodId=recipe.get("food_id"), servings=servings,
                            complete=all(item["status"] == "COMPLETE" for item in metrics.values()),
                            metrics=metrics, ingredients=lines))
    return dict(recipeCount=len(recipes), completeCount=sum(recipe["complete"] for recipe in recipes),
                referenceCount=len(refs), recipes=recipes)


def reasons_for_metric(reasons, metric):
    return any(not reason.startswith("MISSING_") or reason == "MISSING_" + metric.upper()
               for reason in reasons)


def yolo_provenance(sql):
    rows = []
    for body, key in re.findall(r"UPDATE\s+foods\s+SET\s+(.*?)WHERE\s+catalog_key\s*=\s*'([^']+)'\s*;",
                               sql, flags=re.IGNORECASE | re.DOTALL):
        if not key.startswith("foodai-yolo20-v2/"):
            continue
        source = re.search(r"nutrition_source\s*=\s*'([^']*)'", body)
        nutrients = {}
        for field in ("calories_per_100g_kcal", "protein_per_100g_g", "carbs_per_100g_g", "fat_per_100g_g"):
            value = re.search(r"\b" + field + r"\s*=\s*(NULL|\d+(?:\.\d+)?)\b", body, re.IGNORECASE)
            if not value:
                raise ValueError("Unsupported/missing YOLO nutrition assignment")
            nutrients[field] = None if value[1].upper() == "NULL" else number(value[1])
        # Generic institution names are not exact food records. No invented external citation.
        rows.append(dict(catalogKey=key, nutrients=nutrients, declaredSource=source[1] if source else None,
                         sourceVerificationStatus="UNRESOLVED",
                         reasonCodes=["EXACT_RECORD_OR_PAGE_EVIDENCE_REQUIRED"]))
    if len({row["catalogKey"] for row in rows}) != len(rows):
        raise ValueError("Duplicate YOLO update")
    return dict(recordCount=len(rows), verifiedSourceCount=0, records=rows)


def price_coverage(catalog, path, as_of, expected_pin=None):
    digest = sha(path)
    document = read(path)
    pinned = bool(expected_pin and re.fullmatch(r"[a-f0-9]{64}", expected_pin) and digest == expected_pin
                  and document.get("approved") is True)
    definitions = {row["ingredient_key"]: row for row in catalog["ingredients"]}
    seen, rows = set(), []
    for quote in document["entries"]:
        identity = (quote["ingredientId"], quote["state"], quote["region"])
        if identity in seen:
            raise ValueError("Duplicate price identity")
        seen.add(identity)
        definition = definitions.get(quote["ingredientKey"])
        reasons = []
        if not pinned:
            reasons.append("RUNTIME_PIN_NOT_VERIFIED")
        if not definition or definition["id"] != quote["ingredientId"] or definition["food_state"] != quote["state"]:
            reasons.append("INGREDIENT_IDENTITY_MISMATCH")
        if instant(quote["updatedAt"]) > as_of or instant(quote["validUntil"]) <= as_of:
            reasons.append("QUOTE_NOT_CURRENT")
        lower, reference, upper = (number(quote[field]) for field in ("minimum", "reference", "maximum"))
        if not lower <= reference <= upper:
            raise ValueError("Invalid price bounds")
        number(quote["basisQuantity"], positive=True)
        if quote["currency"] != "VND" or quote["unit"] not in UNITS:
            reasons.append("UNSUPPORTED_PRICE_DIMENSION_OR_CURRENCY")
        if quote.get("verificationStatus") != "VERIFIED":
            reasons.append("PRICE_NOT_VERIFIED")
        sources = quote.get("sources", [])
        if not sources or any(source.get("permissionVerified") is not True
                              or not source.get("sourceUrl", "")
                              or not source.get("observedAt") for source in sources):
            reasons.append("VERIFIED_SOURCE_EVIDENCE_MISSING")
        elif any(instant(source["observedAt"]) > as_of
                 or (as_of - instant(source["observedAt"])).total_seconds() > 7 * 86400 for source in sources):
            reasons.append("VERIFIED_SOURCE_STALE")
        if quote.get("verificationStatus") == "VERIFIED" and (as_of - instant(quote["updatedAt"])).total_seconds() > 7 * 86400:
            reasons.append("VERIFIED_QUOTE_STALE")
        pack = quote.get("packSize")
        pack_verified = pack is not None and quote.get("packVerificationStatus") == "VERIFIED"
        if pack is not None:
            number(pack, positive=True)
        rows.append(dict(ingredientKey=quote["ingredientKey"], ingredientId=quote["ingredientId"],
                         region=quote["region"], verificationStatus=quote["verificationStatus"],
                         estimationBasis=[s.get("estimationBasis") for s in sources],
                         consumptionQualificationReady=not reasons,
                         purchaseQualificationReady=not reasons and pack_verified,
                         reasonCodes=sorted(set(reasons + ([] if pack_verified else ["PACK_NOT_VERIFIED"])))))
    return dict(catalogVersion=document["catalogVersion"], sha256=digest,
                fileMatchesSuppliedPin=pinned, activeRuntimePinVerified=False,
                note="Supplied pin/file comparison is offline only; active runtime configuration not read.",
                entryCount=len(rows), verifiedConsumptionCount=sum(row["consumptionQualificationReady"] for row in rows),
                verifiedPurchaseCount=sum(row["purchaseQualificationReady"] for row in rows), entries=rows)


def write_new(path, value):
    with Path(path).open("x", encoding="utf-8") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2,
                  default=lambda value: str(value) if isinstance(value, Decimal) else unsupported(value))
        stream.write("\n")


def unsupported(value):
    raise TypeError("Unsupported report value: " + type(value).__name__)


def missing_reference_candidates(coverage, documents):
    """Export existing record evidence for review, never an equivalence decision."""
    needed = sorted({line["ingredientKey"] for recipe in coverage["recipes"]
                     for line in recipe["ingredients"] if line["reasonCodes"]})
    result = []
    for key in needed:
        seen, candidates = set(), []
        for document in documents:
            for row in document.get("mappings", []):
                identity = (row.get("fdcId"), row.get("energyMethod"))
                if row.get("ingredientKey") != key or identity in seen:
                    continue
                seen.add(identity)
                candidates.append({field: row.get(field) for field in (
                    "fdcId", "description", "state", "basisGrams", "energyMethod", "nutrients",
                    "sourceUrl", "archiveSha256", "retrievedAt", "issues")})
        candidates.sort(key=lambda row: (bool(row["issues"]),
                                         any(v is None for v in (row["nutrients"] or {}).values()),
                                         str(row["fdcId"]), str(row["energyMethod"])))
        result.append(dict(ingredientKey=key, status="PENDING_IDENTITY_STATE_EDIBLE_SOURCE_REVIEW",
                           approved=False, candidates=candidates,
                           conversionApproved=False,
                           note="Source record presence does not approve equivalence, state, density or yield."))
    return dict(task="DATA-ALGORITHM-01", approved=False, eligibleForStagingApply=False,
                targets=result)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--catalog", required=True, type=Path)
    parser.add_argument("--reference", action="append", required=True, type=Path)
    parser.add_argument("--conversions", type=Path)
    parser.add_argument("--yolo-sql", required=True, type=Path)
    parser.add_argument("--price-catalog", required=True, type=Path)
    parser.add_argument("--price-pin")
    parser.add_argument("--as-of", required=True)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    paths = [args.catalog, *args.reference, args.yolo_sql, args.price_catalog]
    if args.conversions:
        paths.append(args.conversions)
    catalog = read(args.catalog)
    report = dict(task="DATA-ALGORITHM-01", mode="OFFLINE_HISTORICAL_SOURCE_REVIEW", approved=False,
                  runtimeVerified=False, asOf=args.as_of,
                  inputs=[dict(path=str(path), sha256=sha(path)) for path in paths],
                  nutrition=recipe_coverage(catalog, [read(path) for path in args.reference],
                                            read(args.conversions)["conversions"] if args.conversions else []),
                  yolo=yolo_provenance(args.yolo_sql.read_text(encoding="utf-8")),
                  prices=price_coverage(catalog, args.price_catalog, instant(args.as_of), args.price_pin))
    write_new(args.output, report)


if __name__ == "__main__":
    main()
