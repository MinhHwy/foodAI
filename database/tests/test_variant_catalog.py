"""Invariant tests for the HITL variant/nutrition catalog generator (pure Python, no DB, no network).

Run: python -B -m unittest database/tests/test_variant_catalog.py   (from application)
"""
import json
import sys
import unittest
from decimal import Decimal
from pathlib import Path

VARIANTS = Path(__file__).resolve().parents[1] / "catalog" / "variants"
sys.path.insert(0, str(VARIANTS))
import build_variant_catalog as b  # noqa: E402

COMPUTED, ERRORS = b.build()
COMPONENTS = json.loads((VARIANTS / "nutrition-components.v1.json").read_text(encoding="utf-8"))["components"]
ALL = [(label, v) for label, f in COMPUTED["foods"].items() for v in f["variants"]]


class CatalogInvariants(unittest.TestCase):
    def test_build_has_no_errors(self):
        self.assertEqual(ERRORS, [])

    def test_twenty_foods_each_with_other_and_at_least_one_nutrition_variant(self):
        self.assertEqual(len(COMPUTED["foods"]), 20)
        for label, food in COMPUTED["foods"].items():
            others = [v for v in food["variants"] if v["isOther"]]
            self.assertEqual(len(others), 1, label)
            self.assertEqual(others[0]["nutritionStatus"], "PENDING", label)
            self.assertIsNone(others[0]["per100"], label)
            self.assertTrue(any(v["nutritionStatus"] == "AVAILABLE" for v in food["variants"]), label)

    def test_pending_is_null_never_zero_and_available_is_positive(self):
        for label, v in ALL:
            if v["nutritionStatus"] == "PENDING":
                self.assertIsNone(v["per100"], f"{label}.{v['key']}")
                self.assertIsNone(v["dataQuality"])
            else:
                self.assertGreater(Decimal(v["per100"]["kcal"]), 0, f"{label}.{v['key']}")
                self.assertIn(v["dataQuality"], ("VERIFIED", "ESTIMATED"))
                self.assertTrue(v["source"])

    def test_verified_only_for_same_dish_direct_entries(self):
        for label, v in ALL:
            if v["dataQuality"] == "VERIFIED":
                self.assertEqual(v["method"], "DIRECT_REFERENCE")
                self.assertEqual(v["basis"]["equivalence"], "SAME_DISH")
                self.assertEqual(v["verification"], "PRIMARY_SOURCE_VERIFIED")
            if v["method"] == "RECIPE_CALCULATION":
                self.assertEqual(v["dataQuality"], "ESTIMATED")

    def test_recipe_per100_recomputes_from_components_and_final_weight(self):
        for label, v in ALL:
            if v["method"] != "RECIPE_CALCULATION":
                continue
            basis = v["basis"]
            final = Decimal(str(basis["finalEdibleGrams"]))
            kcal = sum(Decimal(str(i["per100g"]["kcal"])) * Decimal(str(i["grams"])) / 100 for i in basis["items"])
            self.assertEqual(b.r2(kcal / final * 100), Decimal(v["per100"]["kcal"]), f"{label}.{v['key']}")
            self.assertEqual(v["portions"]["MEDIUM"], str(b.r2(final)))

    def test_components_are_primary_and_atwater_consistent(self):
        for key, c in COMPONENTS.items():
            self.assertEqual(c["verificationStatus"], "PRIMARY_SOURCE_VERIFIED", key)
            self.assertTrue(c["source"]["id"], key)
            est = 4 * c["protein"] + 4 * c["carbs"] + 9 * c["fat"]
            self.assertLessEqual(abs(est - c["kcal"]), max(15, 0.2 * c["kcal"]), key)

    def test_identical_values_only_for_documented_equivalent_variants(self):
        seen = {}
        allowed = {frozenset({"banh_mi.trung", "banh_mi.op_la"})}
        for label, v in ALL:
            if v["per100"]:
                seen.setdefault(tuple(sorted(v["per100"].items())), []).append(f"{label}.{v['key']}")
        for keys in seen.values():
            if len(keys) > 1:
                self.assertIn(frozenset(keys), allowed, keys)

    def test_v1_secondary_values_were_replaced_by_nin(self):
        self.assertEqual(COMPONENTS["GIO_LUA"]["source"]["id"], "7069")
        self.assertEqual(COMPONENTS["GIO_LUA"]["kcal"], 205.0)
        self.assertEqual(COMPONENTS["BREAD_VN"]["kcal"], 250.0)

    def test_generated_sql_guards_target_database(self):
        for name in ("01_schema", "02_seed", "verify", "rollback"):
            sql = (b.DRAFTS / f"20261215_variant_catalog_{name}.sql").read_text(encoding="utf-8")
            self.assertIn("DATABASE() = 'foodai_dev_20261215_123848'", sql, name)
            self.assertIn("NOT IN ('foodai', 'foodai_staging')", sql, name)
            self.assertNotIn("USE foodai", sql, name)
        seed = (b.DRAFTS / "20261215_variant_catalog_02_seed.sql").read_text(encoding="utf-8")
        self.assertNotIn("CREATE TABLE", seed)
        self.assertNotIn("ALTER TABLE", seed)
        self.assertIn("START TRANSACTION;", seed)

    def test_fix1_check_constraint_explicit_not_null_and_nonblank_source(self):
        schema = (b.DRAFTS / "20261215_variant_catalog_01_schema.sql").read_text(encoding="utf-8")
        for col in ("calories_per_100g_kcal", "protein_per_100g_g", "carbs_per_100g_g", "fat_per_100g_g"):
            self.assertIn(f"{col} IS NOT NULL AND {col} >= 0", schema)
            self.assertIn(f"{col} IS NULL", schema)
        self.assertIn("nutrition_source IS NOT NULL AND CHAR_LENGTH(TRIM(nutrition_source)) > 0", schema)
        self.assertIn("CONSTRAINT chk_food_variants_other_pending CHECK (is_other = FALSE OR nutrition_status = 'PENDING')", schema)

    def test_fix2_seed_pre_commit_assertions(self):
        seed = (b.DRAFTS / "20261215_variant_catalog_02_seed.sql").read_text(encoding="utf-8")
        commit_pos = seed.index("\nCOMMIT;")
        before_commit = seed[:commit_pos]
        for guard in (
            "variants_count_guard", "available_count_guard", "estimated_count_guard",
            "verified_count_guard", "pending_count_guard", "other_count_guard",
            "portions_count_guard", "all_20_base_foods_covered_guard",
            "available_variant_three_portions_guard", "no_available_null_nutrition_guard",
            "no_pending_nonnull_nutrition_guard", "portion_variant_food_integrity_guard",
            "variant_food_integrity_guard",
        ):
            self.assertIn(guard, before_commit, f"missing pre-COMMIT assertion {guard}")

    def test_fix3_exact_20_model_mapping_guards(self):
        for name in ("01_schema", "02_seed", "verify"):
            sql = (b.DRAFTS / f"20261215_variant_catalog_{name}.sql").read_text(encoding="utf-8")
            for guard in ("model_mapping_total_20_guard", "model_mapping_exact_labels_guard",
                          "model_mapping_unique_labels_guard", "model_mapping_distinct_foods_guard"):
                self.assertIn(guard, sql, f"{name} missing {guard}")
            for label in b.EXPECTED_LABELS:
                self.assertIn(f"'{label}'", sql, f"{name} missing label {label}")

    def test_fix4_rollback_protects_diary_data_and_handles_partial_schema(self):
        rb = (b.DRAFTS / "20261215_variant_catalog_rollback.sql").read_text(encoding="utf-8")
        self.assertIn("SET @foodai_has_variant_col =", rb)
        self.assertIn("FROM diary_items WHERE variant_id IS NOT NULL", rb)
        self.assertIn("diary_data_protection_guard", rb)
        self.assertLess(rb.index("diary_data_protection_guard"), rb.index("DROP FOREIGN KEY"))

    def test_fix5_windows_approval_procedure_safety(self):
        doc = (b.DRAFTS / "20261215_variant_catalog_APPROVAL.md").read_text(encoding="utf-8")
        self.assertIn(r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe", doc)
        self.assertIn(r"C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe", doc)
        self.assertIn("--default-character-set=utf8mb4", doc)
        self.assertIn("Get-FileHash", doc)
        self.assertIn("foodai_restore_check_20261215", doc)
        self.assertIn("$LASTEXITCODE -ne 0", doc)
        self.assertNotIn("Get-Content \"$dir", doc)

    def test_fix6_verify_script_enforces_nonzero_exit_and_diary_integrity(self):
        ver = (b.DRAFTS / "20261215_variant_catalog_verify.sql").read_text(encoding="utf-8")
        self.assertIn("target_database_guard", ver)
        self.assertIn("diary_items_variant_integrity_guard", ver)
        self.assertIn("available_variant_three_portions_guard", ver)
        self.assertIn("(SELECT 1 UNION ALL SELECT 2)", ver)

    def test_fix7_estimated_recipes_with_primary_ingredients_stay_estimated(self):
        primary_estimated = [
            f"{l}.{v['key']}" for l, v in ALL
            if v["verification"] == "PRIMARY_SOURCE_VERIFIED" and v["dataQuality"] == "ESTIMATED"
        ]
        self.assertEqual(len(primary_estimated), 137)
        fe = (VARIANTS.parents[2] / "frontend" / "js" / "core" / "meal-review.js").read_text(encoding="utf-8")
        self.assertIn("p.dataQuality === 'VERIFIED' ? 'Đã xác minh' : 'Ước tính'", fe)


if __name__ == "__main__":
    unittest.main()
