"""Build the FoodAI variant/portion catalog migration from reviewed JSON inputs.

Inputs (same directory):
  variant-catalog.v1.json      variants, aliases, nutrition specs (direct / recipe), serving assumptions
  nutrition-components.v1.json per-100 g component values copied from primary evidence (refresh_components.py)

Outputs:
  variant-catalog.computed.v1.json                                 human-reviewable result
  ../../migrations/drafts/20261215_variant_catalog_01_schema.sql   DDL  (needs CREATE/ALTER/INDEX/REFERENCES)
  ../../migrations/drafts/20261215_variant_catalog_02_seed.sql     DML  (INSERT/SELECT only, one transaction)
  ../../migrations/drafts/20261215_variant_catalog_verify.sql      read-only assertions (nonzero exit on failure)
  ../../migrations/drafts/20261215_variant_catalog_rollback.sql    data-protected idempotent cleanup (DDL)

Pure standard library; no network, no database connection.
direct : per100 = the component record (SAME_DISH -> VERIFIED, PROXY -> ESTIMATED).
recipe : per100 = sum(component_per_100g x grams / 100) / finalEdibleGrams x 100   (always ESTIMATED);
         finalEdibleGrams defaults to the sum of item grams; WATER items (0 nutrients) model absorption.
Rounding HALF_UP to 2 decimals. Variants without a spec stay PENDING (all NULL), never zero.
"""
from __future__ import annotations

import json
import sys
import unicodedata
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

HERE = Path(__file__).resolve().parent
DRAFTS = HERE.parent.parent / "migrations" / "drafts"
TARGET_DB = "foodai_dev_20261215_123848"
PROTECTED_DBS = ("foodai", "foodai_staging")
MODEL_VERSION = "foodai-yolov8-v1"
BASE_NAMES = {
    "banh_bao": "Bánh bao", "banh_can": "Bánh canh", "banh_cuon": "Bánh cuốn", "banh_khot": "Bánh khọt",
    "banh_mi": "Bánh mì", "banh_xeo": "Bánh xèo", "bun_bo": "Bún bò", "bun_cha": "Bún chả",
    "ca_chien": "Cá chiên", "chao_long": "Cháo lòng", "com_ga": "Cơm gà", "com_tam": "Cơm tấm",
    "ga_nuong": "Gà nướng", "ga_ran": "Gà rán", "goi_cuon": "Gỏi cuốn", "mi_quang": "Mì Quảng",
    "nem_nuong": "Nem nướng", "pho_bo": "Phở bò", "thit_kho_trung": "Thịt kho trứng", "xoi_man": "Xôi mặn",
}
EXPECTED_LABELS = tuple(sorted(BASE_NAMES.keys()))
PORTION_LABELS = {"SMALL": "Nhỏ", "MEDIUM": "Vừa", "LARGE": "Lớn"}
MACROS = ("kcal", "protein", "carbs", "fat")
Q2 = Decimal("0.01")
WATER = {"nameVi": "Nước (thay đổi khối lượng khi nấu)", "state": "water", "kcal": 0, "protein": 0, "carbs": 0,
         "fat": 0, "source": {"type": "PHYSICAL_CONSTANT", "id": "WATER", "description": "water, no energy"},
         "verificationStatus": "PRIMARY_SOURCE_VERIFIED"}


def d(value) -> Decimal:
    return Decimal(str(value))


def r2(value: Decimal) -> Decimal:
    return value.quantize(Q2, rounding=ROUND_HALF_UP)


def fold(text: str) -> str:
    """Accent/case-insensitive key used to detect equivalent names."""
    text = text.replace("đ", "d").replace("Đ", "D")
    text = "".join(c for c in unicodedata.normalize("NFD", text) if unicodedata.category(c) != "Mn")
    return " ".join(text.lower().split())


def sql_str(value) -> str:
    if value is None:
        return "NULL"
    return "'" + str(value).replace("\\", "\\\\").replace("'", "''") + "'"


def sql_json(value) -> str:
    if value is None:
        return "NULL"
    return sql_str(json.dumps(value, ensure_ascii=False, separators=(",", ":")))


def source_ref(comp: dict) -> str:
    s = comp["source"]
    short = {"NIN_VN_ONLINE_DB": "NIN", "USDA_FDC_SR_LEGACY": "USDA SR", "USDA_FDC_FNDDS": "USDA FNDDS"}
    return f"{short.get(s['type'], s['type'])} {s['id']}"


def component(components: dict, key: str) -> dict:
    if key == "WATER":
        return WATER
    if key not in components:
        raise KeyError(f"undocumented component {key}")
    return components[key]


def compute_direct(spec: dict, components: dict) -> dict:
    comp = component(components, spec["component"])
    eq = spec["equivalence"]
    if eq not in ("SAME_DISH", "PROXY"):
        raise ValueError(f"equivalence must be SAME_DISH or PROXY, got {eq}")
    primary = comp["verificationStatus"] == "PRIMARY_SOURCE_VERIFIED"
    s = comp["source"]
    return {
        "per100": {k: r2(d(comp[k])) for k in MACROS},
        "quality": "VERIFIED" if eq == "SAME_DISH" and primary else "ESTIMATED",
        "method": "DIRECT_REFERENCE",
        "verification": "PRIMARY_SOURCE_VERIFIED" if primary else "SECONDARY_SOURCE_UNVERIFIED",
        "source": (f"{s.get('publisher', s['type'])}: {source_ref(comp)} '{s['description']}'"
                   f"{' (đại diện/proxy)' if eq == 'PROXY' else ''}; truy xuất {s.get('retrievedAt', '')}")[:1000],
        "basis": {"method": "DIRECT_REFERENCE", "component": spec["component"], "equivalence": eq,
                  "source": s, "note": spec.get("note"), "componentAssumptions": comp.get("assumptions", [])},
        "servingGrams": None,
    }


def compute_recipe(spec: dict, components: dict) -> dict:
    sums = {k: Decimal(0) for k in MACROS}
    items, refs, statuses, total = [], [], set(), Decimal(0)
    for entry in spec["items"]:
        key, grams = entry[0], d(entry[1])
        note = entry[2] if len(entry) > 2 else None
        if grams <= 0:
            raise ValueError(f"recipe item {key} grams must be positive")
        comp = component(components, key)
        total += grams
        for k in MACROS:
            sums[k] += d(comp[k]) * grams / Decimal(100)
        items.append({"component": key, "nameVi": comp["nameVi"], "state": comp["state"], "grams": float(grams),
                      "note": note, "per100g": {k: comp[k] for k in MACROS}, "source": comp["source"],
                      "assumptions": comp.get("assumptions", [])})
        if key != "WATER":
            refs.append(source_ref(comp))
        statuses.add(comp["verificationStatus"])
    final = d(spec.get("finalEdibleGrams", total))
    if final <= 0 or final > total * Decimal("1.5"):
        raise ValueError(f"finalEdibleGrams {final} implausible for ingredient total {total}")
    primary = statuses == {"PRIMARY_SOURCE_VERIFIED"}
    uniq = list(dict.fromkeys(refs))
    return {
        "per100": {k: r2(v / final * Decimal(100)) for k, v in sums.items()},
        "quality": "ESTIMATED", "method": "RECIPE_CALCULATION",
        "verification": "PRIMARY_SOURCE_VERIFIED" if primary else "SECONDARY_SOURCE_UNVERIFIED",
        "source": ("FoodAI tính theo công thức (ước tính) từ: " + ", ".join(uniq))[:1000],
        "basis": {"method": "RECIPE_CALCULATION", "items": items, "ingredientTotalGrams": float(total),
                  "finalEdibleGrams": float(final), "cookingWeightChangeGrams": float(final - total),
                  "totalsPerServing": {k: float(r2(v)) for k, v in sums.items()},
                  "assumptions": spec.get("assumptions", [])},
        "servingGrams": final,
    }


def atwater_warning(per100: dict) -> str | None:
    est = 4 * per100["protein"] + 4 * per100["carbs"] + 9 * per100["fat"]
    if abs(est - per100["kcal"]) > max(Decimal(15), per100["kcal"] * Decimal("0.2")):
        return f"Atwater mismatch: {per100}"
    return None


def build() -> tuple[dict, list[str]]:
    catalog = json.loads((HERE / "variant-catalog.v1.json").read_text(encoding="utf-8"))
    components = json.loads((HERE / "nutrition-components.v1.json").read_text(encoding="utf-8"))["components"]
    scale = {k: d(v) for k, v in catalog["portionScale"].items()}
    errors: list[str] = []
    foods_out = {}
    if set(catalog["foods"]) != set(BASE_NAMES):
        errors.append(f"catalog foods differ from the 20 model labels: {sorted(set(catalog['foods']) ^ set(BASE_NAMES))}")
    for label, food in catalog["foods"].items():
        seen_keys, seen_names = set(), {}
        variants = []
        base_name = BASE_NAMES[label]
        food_medium = d(food["mediumGrams"])
        entries = list(food["variants"]) + [{
            "key": "khac", "nameVi": f"{base_name} khác", "aliases": ["khác", "không có trong danh sách"], "isOther": True}]
        for order, v in enumerate(entries, start=1):
            key = v["key"]
            if not key.replace("_", "").isalnum() or key != key.lower():
                errors.append(f"{label}.{key}: key must be lower snake_case ascii")
            if key in seen_keys:
                errors.append(f"{label}: duplicate variant key {key}")
            seen_keys.add(key)
            folded = fold(v["nameVi"])
            if folded in seen_names:
                errors.append(f"{label}: equivalent variant names '{v['nameVi']}' and '{seen_names[folded]}'")
            seen_names[folded] = v["nameVi"]
            out = {"key": key, "nameVi": v["nameVi"], "aliases": v.get("aliases", []),
                   "aiKeys": v.get("aiKeys", []), "isOther": bool(v.get("isOther")), "order": order * 10,
                   "nutritionStatus": "PENDING", "per100": None, "dataQuality": None, "method": None,
                   "verification": "UNVERIFIED", "source": None, "basis": None, "portions": None}
            if v.get("isOther") and ("direct" in v or "recipe" in v):
                errors.append(f"{label}.{key}: the 'Khác' variant must not carry nutrition")
            if "direct" in v and "recipe" in v:
                errors.append(f"{label}.{key}: use either direct or recipe, not both")
            res = None
            try:
                if "direct" in v:
                    res = compute_direct(v["direct"], components)
                elif "recipe" in v:
                    res = compute_recipe(v["recipe"], components)
            except (KeyError, ValueError) as exc:
                errors.append(f"{label}.{key}: {exc}")
            if res:
                warn = atwater_warning(res["per100"])
                if warn:
                    errors.append(f"{label}.{key}: {warn}")
                out.update({"nutritionStatus": "AVAILABLE", "per100": {k: str(x) for k, x in res["per100"].items()},
                            "dataQuality": res["quality"], "method": res["method"],
                            "verification": res["verification"], "source": res["source"], "basis": res["basis"]})
            medium = res["servingGrams"] if res and res["servingGrams"] else (d(v["mediumGrams"]) if "mediumGrams" in v else None)
            if medium is not None:
                out["portions"] = {pk: str(r2(medium * s)) for pk, s in scale.items()}
                out["servingUnit"] = v.get("servingUnit", food["servingUnit"])
                out["portionFromRecipe"] = bool(res and res["servingGrams"])
            variants.append(out)
        foods_out[label] = {
            "nameVi": base_name, "servingUnit": food["servingUnit"],
            "portions": {pk: str(r2(food_medium * s)) for pk, s in scale.items()},
            "nameNote": food.get("nameNote"), "variants": variants}
    return {"schema": "foodai-variant-catalog-computed/v2", "modelVersion": catalog["modelVersion"],
            "foods": foods_out}, errors


def _assert_sql(condition: str, label: str) -> str:
    """Aborts mysql client (error 1242, nonzero exit) when condition is false. Never use --force."""
    return f"SELECT IF(({condition}), '{label} ok', (SELECT 1 UNION ALL SELECT 2)) AS {label}_guard;"


def target_guard() -> str:
    protected = ", ".join(sql_str(x) for x in PROTECTED_DBS)
    return "\n".join([
        "-- SAFETY GUARD: raises error 1242 ('Subquery returns more than 1 row') and stops mysql.exe",
        "-- with a nonzero exit code (NEVER use --force) unless connected to the authorized dev database.",
        _assert_sql(f"DATABASE() = {sql_str(TARGET_DB)} AND DATABASE() NOT IN ({protected})", "target_database"),
    ])


def model_mapping_guards() -> str:
    """Exact 20-label check for foodai-yolov8-v1: exact set, 1 row per label, 20 distinct foods."""
    labels_sql = ", ".join(sql_str(x) for x in EXPECTED_LABELS)
    mv = sql_str(MODEL_VERSION)
    return "\n".join([
        "-- MODEL MAPPING GUARDS: exact 20 expected labels, one mapping each, 20 distinct foods.",
        _assert_sql(f"(SELECT COUNT(*) FROM model_food_classes WHERE model_version = {mv}) = 20", "model_mapping_total_20"),
        _assert_sql(
            f"(SELECT COUNT(*) FROM model_food_classes WHERE model_version = {mv} AND class_label IN ({labels_sql})) = 20",
            "model_mapping_exact_labels",
        ),
        _assert_sql(
            f"(SELECT COUNT(DISTINCT class_label) FROM model_food_classes WHERE model_version = {mv} AND class_label IN ({labels_sql})) = 20",
            "model_mapping_unique_labels",
        ),
        _assert_sql(
            f"(SELECT COUNT(DISTINCT m.food_id) FROM model_food_classes m JOIN foods f ON f.id = m.food_id "
            f"WHERE m.model_version = {mv} AND m.class_label IN ({labels_sql})) = 20",
            "model_mapping_distinct_foods",
        ),
    ])


def catalog_counts(computed: dict) -> dict[str, int]:
    all_v = [v for f in computed["foods"].values() for v in f["variants"]]
    return {
        "foods": len(computed["foods"]),
        "variants": len(all_v),
        "available": sum(1 for v in all_v if v["nutritionStatus"] == "AVAILABLE"),
        "estimated": sum(1 for v in all_v if v["dataQuality"] == "ESTIMATED"),
        "verified": sum(1 for v in all_v if v["dataQuality"] == "VERIFIED"),
        "pending": sum(1 for v in all_v if v["nutritionStatus"] == "PENDING"),
        "other": sum(1 for v in all_v if v["isOther"]),
        "portions": 3 * len(computed["foods"]) + sum(3 for v in all_v if v["portions"]),
    }


def catalog_invariant_assertions(computed: dict) -> str:
    """Executable SQL assertions for pre-COMMIT seed validation and post-migration verify.sql."""
    c = catalog_counts(computed)
    labels_sql = ", ".join(sql_str(x) for x in EXPECTED_LABELS)
    mv = sql_str(MODEL_VERSION)
    return "\n".join([
        "-- CATALOG INVARIANT ASSERTIONS (every check aborts with error 1242 on mismatch).",
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants) = {c['variants']}", "variants_count"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status = 'AVAILABLE') = {c['available']}", "available_count"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants WHERE data_quality = 'ESTIMATED') = {c['estimated']}", "estimated_count"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants WHERE data_quality = 'VERIFIED') = {c['verified']}", "verified_count"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants WHERE nutrition_status = 'PENDING') = {c['pending']}", "pending_count"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_variants WHERE is_other = TRUE) = {c['other']}", "other_count"),
        _assert_sql("(SELECT COUNT(*) FROM food_variants WHERE is_other = TRUE AND nutrition_status <> 'PENDING') = 0", "other_always_pending"),
        _assert_sql(f"(SELECT COUNT(*) FROM food_portions) = {c['portions']}", "portions_count"),
        _assert_sql(
            f"(SELECT COUNT(DISTINCT v.food_id) FROM food_variants v "
            f"JOIN model_food_classes m ON m.food_id = v.food_id "
            f"WHERE m.model_version = {mv} AND m.class_label IN ({labels_sql})) = {c['foods']}",
            "all_20_base_foods_covered",
        ),
        _assert_sql(
            f"(SELECT COUNT(*) FROM model_food_classes m WHERE m.model_version = {mv} AND m.class_label IN ({labels_sql}) "
            f"AND NOT EXISTS (SELECT 1 FROM food_variants v WHERE v.food_id = m.food_id AND v.is_other = TRUE)) = 0",
            "every_base_food_has_other",
        ),
        _assert_sql(
            f"(SELECT COUNT(*) FROM model_food_classes m WHERE m.model_version = {mv} AND m.class_label IN ({labels_sql}) "
            f"AND NOT EXISTS (SELECT 1 FROM food_variants v WHERE v.food_id = m.food_id AND v.nutrition_status = 'AVAILABLE')) = 0",
            "every_base_food_has_available",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants v WHERE v.nutrition_status = 'AVAILABLE' AND ("
            "CASE WHEN EXISTS (SELECT 1 FROM food_portions vp WHERE vp.variant_id = v.id AND vp.is_active = TRUE) "
            "THEN (SELECT COUNT(DISTINCT vp.portion_key) FROM food_portions vp WHERE vp.variant_id = v.id AND vp.is_active = TRUE) "
            "ELSE (SELECT COUNT(DISTINCT fp.portion_key) FROM food_portions fp WHERE fp.food_id = v.food_id AND fp.variant_id IS NULL AND fp.is_active = TRUE) "
            "END) <> 3) = 0",
            "available_variant_three_portions",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants WHERE nutrition_status = 'AVAILABLE' AND ("
            "calories_per_100g_kcal IS NULL OR protein_per_100g_g IS NULL OR carbs_per_100g_g IS NULL OR fat_per_100g_g IS NULL "
            "OR data_quality IS NULL OR estimation_method IS NULL OR nutrition_source IS NULL OR CHAR_LENGTH(TRIM(nutrition_source)) = 0)) = 0",
            "no_available_null_nutrition",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants WHERE nutrition_status = 'PENDING' AND ("
            "calories_per_100g_kcal IS NOT NULL OR protein_per_100g_g IS NOT NULL OR carbs_per_100g_g IS NOT NULL OR fat_per_100g_g IS NOT NULL)) = 0",
            "no_pending_nonnull_nutrition",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_portions p WHERE p.variant_id IS NOT NULL "
            "AND NOT EXISTS (SELECT 1 FROM food_variants v WHERE v.id = p.variant_id AND v.food_id = p.food_id)) = 0",
            "portion_variant_food_integrity",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants v WHERE NOT EXISTS (SELECT 1 FROM foods f WHERE f.id = v.food_id)) = 0",
            "variant_food_integrity",
        ),
    ])


SCHEMA_DDL = """CREATE TABLE food_variants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    food_id BIGINT NOT NULL,
    variant_key VARCHAR(80) NOT NULL,
    name_vi VARCHAR(200) NOT NULL,
    description TEXT NULL,
    aliases_vi JSON NULL,
    ai_variant_keys JSON NULL,
    is_other BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    nutrition_status ENUM('PENDING','AVAILABLE') NOT NULL DEFAULT 'PENDING',
    calories_per_100g_kcal DECIMAL(8,2) NULL,
    protein_per_100g_g DECIMAL(8,2) NULL,
    carbs_per_100g_g DECIMAL(8,2) NULL,
    fat_per_100g_g DECIMAL(8,2) NULL,
    data_quality ENUM('DEMO_UNVERIFIED','ESTIMATED','VERIFIED') NULL,
    estimation_method ENUM('DIRECT_REFERENCE','RECIPE_CALCULATION','MANUFACTURER_LABEL','LABORATORY') NULL,
    verification_status ENUM('UNVERIFIED','SECONDARY_SOURCE_UNVERIFIED','PRIMARY_SOURCE_VERIFIED') NOT NULL DEFAULT 'UNVERIFIED',
    nutrition_source VARCHAR(1000) NULL,
    nutrition_basis JSON NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_food_variants_key (food_id, variant_key),
    UNIQUE KEY uq_food_variants_name (food_id, name_vi),
    UNIQUE KEY uq_food_variants_id_food (id, food_id),
    KEY idx_food_variants_active (food_id, is_active, display_order),
    CONSTRAINT fk_food_variants_food FOREIGN KEY (food_id) REFERENCES foods(id) ON DELETE RESTRICT,
    CONSTRAINT chk_food_variants_nutrition CHECK (
        (nutrition_status = 'PENDING'
            AND calories_per_100g_kcal IS NULL AND protein_per_100g_g IS NULL
            AND carbs_per_100g_g IS NULL AND fat_per_100g_g IS NULL)
        OR (nutrition_status = 'AVAILABLE'
            AND calories_per_100g_kcal IS NOT NULL AND calories_per_100g_kcal >= 0
            AND protein_per_100g_g IS NOT NULL AND protein_per_100g_g >= 0
            AND carbs_per_100g_g IS NOT NULL AND carbs_per_100g_g >= 0
            AND fat_per_100g_g IS NOT NULL AND fat_per_100g_g >= 0
            AND nutrition_source IS NOT NULL AND CHAR_LENGTH(TRIM(nutrition_source)) > 0
            AND data_quality IS NOT NULL AND estimation_method IS NOT NULL)),
    CONSTRAINT chk_food_variants_other_pending CHECK (is_other = FALSE OR nutrition_status = 'PENDING')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE food_portions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    food_id BIGINT NOT NULL,
    variant_id BIGINT NULL,
    scope_variant_id BIGINT AS (IFNULL(variant_id, 0)) STORED,
    portion_key ENUM('SMALL','MEDIUM','LARGE') NOT NULL,
    label_vi VARCHAR(80) NOT NULL,
    serving_unit VARCHAR(40) NOT NULL,
    grams DECIMAL(9,2) NOT NULL,
    weight_basis ENUM('ESTIMATED_SERVING','MEASURED_REFERENCE','MANUFACTURER_LABEL') NOT NULL,
    basis_note VARCHAR(500) NULL,
    display_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_food_portions_scope (food_id, scope_variant_id, portion_key),
    KEY idx_food_portions_variant (variant_id, food_id),
    CONSTRAINT fk_food_portions_food FOREIGN KEY (food_id) REFERENCES foods(id) ON DELETE RESTRICT,
    CONSTRAINT fk_food_portions_variant FOREIGN KEY (variant_id, food_id) REFERENCES food_variants(id, food_id) ON DELETE RESTRICT,
    CONSTRAINT chk_food_portions_grams CHECK (grams > 0 AND grams <= 5000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE diary_items
    ADD COLUMN variant_id BIGINT NULL AFTER food_id,
    ADD KEY idx_diary_items_variant (variant_id, food_id),
    ADD CONSTRAINT fk_diary_items_variant FOREIGN KEY (variant_id, food_id) REFERENCES food_variants(id, food_id) ON DELETE RESTRICT;
"""


def schema_sql() -> str:
    return "\n".join([
        "-- FoodAI HITL variant catalog — PART 1/2: SCHEMA (DDL). GENERATED by build_variant_catalog.py.",
        f"-- Target: {TARGET_DB} ONLY. Never run on {', '.join(PROTECTED_DBS)}.",
        "-- Requires CREATE, ALTER, INDEX, REFERENCES on the target schema. The app account foodai_dev_app",
        "-- (SELECT/INSERT/UPDATE/DELETE) cannot run this part; the owner runs it with an account they already control.",
        "-- MySQL commits each DDL statement implicitly. If a statement fails, run the rollback script (idempotent),",
        "-- then rerun this file. The guards below refuse to run twice. NEVER use mysql --force.",
        "SET NAMES utf8mb4;",
        target_guard(),
        model_mapping_guards(),
        _assert_sql(
            "(SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() "
            "AND table_name IN ('food_variants','food_portions')) = 0",
            "tables_absent",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
            "AND table_name = 'diary_items' AND column_name = 'variant_id') = 0",
            "diary_column_absent",
        ),
        "",
        SCHEMA_DDL,
    ])


def seed_sql(computed: dict) -> str:
    mv = sql_str(computed["modelVersion"])
    lines = [
        "-- FoodAI HITL variant catalog — PART 2/2: SEED (DML only). GENERATED by build_variant_catalog.py.",
        f"-- Target: {TARGET_DB} ONLY. Needs SELECT + INSERT (foodai_dev_app is sufficient).",
        "-- Single transaction: pre-COMMIT assertions abort with error 1242 if any invariant fails, so InnoDB",
        "-- rolls back the open transaction on disconnect. NEVER invoke mysql with --force.",
        "SET NAMES utf8mb4;",
        target_guard(),
        model_mapping_guards(),
        _assert_sql(
            "(SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() "
            "AND table_name IN ('food_variants','food_portions')) = 2",
            "schema_present",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants) = 0 AND (SELECT COUNT(*) FROM food_portions) = 0",
            "not_yet_seeded",
        ),
        "",
        "START TRANSACTION;",
    ]
    for label, food in computed["foods"].items():
        lines.append(f"\n-- {label} ({food['nameVi']})")
        for v in food["variants"]:
            p = v["per100"]
            vals = [sql_str(v["key"]), sql_str(v["nameVi"]), sql_json(v["aliases"] or None), sql_json(v["aiKeys"] or None),
                    "TRUE" if v["isOther"] else "FALSE", str(v["order"]), sql_str(v["nutritionStatus"]),
                    p["kcal"] if p else "NULL", p["protein"] if p else "NULL", p["carbs"] if p else "NULL",
                    p["fat"] if p else "NULL", sql_str(v["dataQuality"]), sql_str(v["method"]),
                    sql_str(v["verification"]), sql_str(v["source"]), sql_json(v["basis"])]
            lines.append(
                "INSERT INTO food_variants (food_id, variant_key, name_vi, aliases_vi, ai_variant_keys, is_other, display_order,"
                " nutrition_status, calories_per_100g_kcal, protein_per_100g_g, carbs_per_100g_g, fat_per_100g_g,"
                " data_quality, estimation_method, verification_status, nutrition_source, nutrition_basis)\n"
                f"SELECT m.food_id, {', '.join(vals)}\n"
                f"FROM model_food_classes m WHERE m.model_version = {mv} AND m.class_label = {sql_str(label)};")
        note = sql_str("Ước tính khẩu phần phổ biến của nhóm FoodAI, không phải số đo. Người dùng có thể nhập gram thực tế.")
        for order, (pk, grams) in enumerate(food["portions"].items(), start=1):
            label_vi = sql_str(f"{PORTION_LABELS[pk]} (~{Decimal(grams).normalize():f} g / 1 {food['servingUnit']})")
            lines.append(
                "INSERT INTO food_portions (food_id, variant_id, portion_key, label_vi, serving_unit, grams, weight_basis, basis_note, display_order)\n"
                f"SELECT m.food_id, NULL, {sql_str(pk)}, {label_vi}, {sql_str(food['servingUnit'])}, {grams}, 'ESTIMATED_SERVING', {note}, {order * 10}\n"
                f"FROM model_food_classes m WHERE m.model_version = {mv} AND m.class_label = {sql_str(label)};")
        for v in food["variants"]:
            if not v["portions"]:
                continue
            for order, (pk, grams) in enumerate(v["portions"].items(), start=1):
                unit = v.get("servingUnit", food["servingUnit"])
                label_vi = sql_str(f"{PORTION_LABELS[pk]} (~{Decimal(grams).normalize():f} g / 1 {unit})")
                vnote = sql_str("Vừa = khối lượng ăn được của công thức ước tính; Nhỏ/Lớn = x0.75/x1.25. Không phải số đo."
                                if v.get("portionFromRecipe") else "Ước tính khẩu phần phổ biến của biến thể, không phải số đo.")
                lines.append(
                    "INSERT INTO food_portions (food_id, variant_id, portion_key, label_vi, serving_unit, grams, weight_basis, basis_note, display_order)\n"
                    f"SELECT v.food_id, v.id, {sql_str(pk)}, {label_vi}, {sql_str(unit)}, {grams}, 'ESTIMATED_SERVING', {vnote}, {order * 10}\n"
                    "FROM food_variants v JOIN model_food_classes m ON m.food_id = v.food_id\n"
                    f"WHERE m.model_version = {mv} AND m.class_label = {sql_str(label)} AND v.variant_key = {sql_str(v['key'])};")
    lines.append("\n" + catalog_invariant_assertions(computed))
    lines.append("\nCOMMIT;\n")
    return "\n".join(lines)


def _conditional(check_sql: str, statement: str) -> str:
    return (f"SET @foodai_sql = IF(({check_sql}) > 0, {sql_str(statement)}, 'DO 0');\n"
            "PREPARE foodai_stmt FROM @foodai_sql; EXECUTE foodai_stmt; DEALLOCATE PREPARE foodai_stmt;")


def rollback_sql() -> str:
    fk = ("SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema = DATABASE() "
          "AND table_name = 'diary_items' AND constraint_name = 'fk_diary_items_variant'")
    idx = ("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() "
           "AND table_name = 'diary_items' AND index_name = 'idx_diary_items_variant'")
    col = ("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
           "AND table_name = 'diary_items' AND column_name = 'variant_id'")
    ref_guard = (
        "SELECT IF((SELECT COUNT(*) FROM diary_items WHERE variant_id IS NOT NULL) = 0, "
        "'no_diary_variant_refs ok', (SELECT 1 UNION ALL SELECT 2)) AS diary_data_protection_guard"
    )
    return "\n".join([
        "-- Rollback for 20261215_variant_catalog_01_schema.sql + 02_seed.sql. GENERATED by build_variant_catalog.py.",
        f"-- Target: {TARGET_DB} ONLY. NEVER use mysql --force.",
        "-- DATA PROTECTION: refuses execution if any diary_items row already references a variant_id.",
        "-- If diary_items.variant_id does not yet exist (partial schema failure), safely skips the data check",
        "-- and cleans up whichever objects were created. For post-deployment rollback after users have logged",
        "-- variant-linked meals, follow the separate owner-approved recovery procedure in APPROVAL.md.",
        "SET NAMES utf8mb4;",
        target_guard(),
        f"SET @foodai_has_variant_col = ({col});",
        f"SET @foodai_guard_sql = IF(@foodai_has_variant_col > 0, {sql_str(ref_guard)}, "
        "'SELECT ''variant_id_absent_partial_cleanup ok'' AS diary_data_protection_guard');",
        "PREPARE foodai_stmt FROM @foodai_guard_sql; EXECUTE foodai_stmt; DEALLOCATE PREPARE foodai_stmt;",
        _conditional(fk, "ALTER TABLE diary_items DROP FOREIGN KEY fk_diary_items_variant"),
        _conditional(idx, "ALTER TABLE diary_items DROP INDEX idx_diary_items_variant"),
        _conditional(col, "ALTER TABLE diary_items DROP COLUMN variant_id"),
        "DROP TABLE IF EXISTS food_portions;",
        "DROP TABLE IF EXISTS food_variants;",
        "",
    ])


def verify_sql(computed: dict) -> str:
    c = catalog_counts(computed)
    mv = sql_str(MODEL_VERSION)
    return "\n".join([
        "-- Read-only verification after applying 01_schema + 02_seed (SELECT only; foodai_dev_app is sufficient).",
        "-- Any failed assertion aborts mysql.exe with error 1242 (nonzero exit code). NEVER use --force.",
        "SET NAMES utf8mb4;",
        target_guard(),
        model_mapping_guards(),
        catalog_invariant_assertions(computed),
        _assert_sql(
            "(SELECT COUNT(*) FROM food_variants WHERE nutrition_status = 'AVAILABLE' AND calories_per_100g_kcal = 0) = 0",
            "no_zero_energy_available",
        ),
        _assert_sql(
            "(SELECT COUNT(*) FROM diary_items d WHERE d.variant_id IS NOT NULL "
            "AND NOT EXISTS (SELECT 1 FROM food_variants v WHERE v.id = d.variant_id AND v.food_id = d.food_id)) = 0",
            "diary_items_variant_integrity",
        ),
        "",
        "-- Summary report (informational; compare diary_items_total with pre-migration backup).",
        "SELECT DATABASE() AS db;",
        f"SELECT COUNT(*) AS variants, {c['variants']} AS expected_variants FROM food_variants;",
        f"SELECT COUNT(*) AS available_variants, {c['available']} AS expected_available FROM food_variants WHERE nutrition_status = 'AVAILABLE';",
        f"SELECT COUNT(*) AS verified_variants, {c['verified']} AS expected_verified FROM food_variants WHERE data_quality = 'VERIFIED';",
        f"SELECT COUNT(*) AS estimated_variants, {c['estimated']} AS expected_estimated FROM food_variants WHERE data_quality = 'ESTIMATED';",
        f"SELECT COUNT(*) AS pending_variants, {c['pending']} AS expected_pending FROM food_variants WHERE nutrition_status = 'PENDING';",
        f"SELECT COUNT(*) AS portions, {c['portions']} AS expected_portions FROM food_portions;",
        f"SELECT m.class_label, COUNT(v.id) AS variants, SUM(v.nutrition_status = 'AVAILABLE') AS with_nutrition "
        f"FROM model_food_classes m LEFT JOIN food_variants v ON v.food_id = m.food_id "
        f"WHERE m.model_version = {mv} GROUP BY m.class_label ORDER BY m.class_label;",
        "SELECT COUNT(*) AS diary_items_total, COUNT(variant_id) AS diary_items_with_variant FROM diary_items;",
        "",
    ])


def main() -> int:
    computed, errors = build()
    if errors:
        print("CATALOG ERRORS:\n  " + "\n  ".join(errors), file=sys.stderr)
        return 1
    (HERE / "variant-catalog.computed.v1.json").write_text(
        json.dumps(computed, ensure_ascii=False, indent=1, default=str), encoding="utf-8")
    DRAFTS.mkdir(parents=True, exist_ok=True)
    (DRAFTS / "20261215_variant_catalog_01_schema.sql").write_text(schema_sql(), encoding="utf-8")
    (DRAFTS / "20261215_variant_catalog_02_seed.sql").write_text(seed_sql(computed), encoding="utf-8")
    (DRAFTS / "20261215_variant_catalog_rollback.sql").write_text(rollback_sql(), encoding="utf-8")
    (DRAFTS / "20261215_variant_catalog_verify.sql").write_text(verify_sql(computed), encoding="utf-8")
    old = DRAFTS / "20261215_variant_catalog_forward.sql"
    if old.exists():
        old.unlink()
    c = catalog_counts(computed)
    print(f"foods={c['foods']} variants={c['variants']} with_nutrition={c['available']} "
          f"verified={c['verified']} estimated={c['estimated']} pending={c['pending']} portions={c['portions']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
