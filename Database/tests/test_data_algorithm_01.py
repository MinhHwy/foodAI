"""Synthetic offline fixtures only. No DB, provider or runtime catalog mutations."""
from copy import deepcopy
from decimal import Decimal
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

SPEC = importlib.util.spec_from_file_location("data_algorithm_01", Path(__file__).parents[1] / "tools/data_algorithm_01.py")
data = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(data)


def catalog():
    return {"ingredients": [{"id": 1, "ingredient_key": "test", "food_state": "RAW"}],
            "recipes": [{"id": 2, "recipe_key": "test-recipe", "food_id": None,
                         "yield_servings": 2, "status": "PUBLISHED"}],
            "recipe_ingredients": [{"recipe_id": 2, "ingredient_id": 1, "quantity": 200, "unit_code": "G"}]}


def reference():
    return {"sources": [{"sha256": "test-archive", "license": "CC0-1.0"}],
            "mappings": [{"ingredientKey": "test", "status": "APPROVED", "fdcId": "1",
                          "sourceUrl": "https://fdc.nal.usda.gov/food-details/1", "archiveSha256": "test-archive",
                          "basisGrams": 100, "state": "RAW",
                          "nutrients": {"kcal": 100, "protein": 10, "carbs": 20, "fat": 0}}]}


def quote():
    return {"ingredientId": 1, "ingredientKey": "test", "state": "RAW", "unit": "G", "basisQuantity": 1000,
            "minimum": 20000, "reference": 25000, "maximum": 30000, "currency": "VND", "region": "TEST_REGION",
            "updatedAt": "2026-12-01T00:00:00Z", "validUntil": "2026-12-08T00:00:00Z",
            "verificationStatus": "VERIFIED", "packSize": 500, "packVerificationStatus": "VERIFIED",
            "sources": [{"permissionVerified": True, "sourceUrl": "https://example.invalid/test-only",
                         "observedAt": "2026-12-01T00:00:00Z"}]}


class CoverageTests(unittest.TestCase):
    def coverage(self, c=None, r=None):
        return data.recipe_coverage(c or catalog(), [r or reference()])["recipes"][0]

    def test_total_and_per_serving_keep_real_zero(self):
        row = self.coverage()
        self.assertTrue(row["complete"])
        self.assertEqual(Decimal(200), row["metrics"]["kcal"]["total"])
        self.assertEqual(Decimal(100), row["metrics"]["kcal"]["perServing"])
        self.assertEqual(Decimal(0), row["metrics"]["fat"]["total"])
        self.assertIsNone(row["foodId"])

    def test_unknown_metric_does_not_clear_other_metrics_or_become_zero(self):
        r = reference()
        r["mappings"][0]["nutrients"]["kcal"] = None
        row = self.coverage(r=r)
        self.assertFalse(row["complete"])
        self.assertIsNone(row["metrics"]["kcal"]["total"])
        self.assertEqual("COMPLETE", row["metrics"]["protein"]["status"])

    def test_pending_candidate_and_wrong_source_record_are_not_usable(self):
        for field, value in [("status", "PENDING"), ("archiveSha256", "other"),
                             ("sourceUrl", "https://fdc.nal.usda.gov/food-details/999")]:
            r = reference()
            r["mappings"][0][field] = value
            self.assertIsNone(self.coverage(r=r)["metrics"]["kcal"]["total"])

    def test_unknown_state_and_raw_cooked_mismatch_are_not_equivalent(self):
        for state in ["UNKNOWN", "COOKED"]:
            c = catalog()
            c["ingredients"][0]["food_state"] = state
            self.assertIsNone(self.coverage(c=c)["metrics"]["kcal"]["total"])

    def test_missing_line_keeps_known_subtotal_separate(self):
        c = catalog()
        c["ingredients"].append({"id": 3, "ingredient_key": "missing", "food_state": "RAW"})
        c["recipe_ingredients"].append({"recipe_id": 2, "ingredient_id": 3, "quantity": 100, "unit_code": "G"})
        metric = self.coverage(c=c)["metrics"]["kcal"]
        self.assertEqual("PARTIAL", metric["status"])
        self.assertIsNone(metric["total"])
        self.assertEqual(Decimal(200), metric["knownSubtotal"])

    def test_volume_and_piece_require_approved_source_and_exact_unit(self):
        conversion = {"status": "APPROVED", "unit": "ML", "gramsPerUnit": ".8", "sourceUrl": "https://example.invalid/test"}
        self.assertEqual(Decimal(8), data.mass(10, "ML", conversion))
        self.assertIsNone(data.mass(10, "PIECE", conversion))
        self.assertIsNone(data.mass(10, "ML", dict(conversion, status="PENDING")))
        self.assertIsNone(data.mass(10, "ML"))
        self.assertEqual(Decimal(1000), data.mass(1, "KG"))

    def test_duplicate_references_and_invalid_numbers_fail(self):
        with self.assertRaises(ValueError):
            data.references([reference(), reference()])
        for value in ["NaN", "Infinity", -1, True, None]:
            with self.assertRaises(ValueError):
                data.number(value)
        with self.assertRaises(ValueError):
            data.mass(0, "G")

    def test_duplicate_recipe_or_missing_identity_fails(self):
        c = catalog()
        c["recipes"].append(deepcopy(c["recipes"][0]))
        with self.assertRaises(ValueError):
            self.coverage(c=c)
        c = catalog()
        c["recipe_ingredients"][0]["ingredient_id"] = 99
        with self.assertRaises(ValueError):
            self.coverage(c=c)

    def test_generic_yolo_citation_not_source_verified(self):
        sql = """UPDATE foods SET calories_per_100g_kcal=100, protein_per_100g_g=10,
          carbs_per_100g_g=5, fat_per_100g_g=2, nutrition_source='NIN Vietnam / USDA'
          WHERE catalog_key='foodai-yolo20-v2/test';"""
        report = data.yolo_provenance(sql)
        self.assertEqual(1, report["recordCount"])
        self.assertEqual(0, report["verifiedSourceCount"])
        with self.assertRaises(ValueError):
            data.yolo_provenance(sql + sql)

    def test_timestamp_requires_offset(self):
        with self.assertRaises(ValueError):
            data.instant("2026-12-01T00:00:00")

    def test_shortlist_does_not_approve_mapping_or_conversion(self):
        r = reference()
        r["mappings"][0]["status"] = "PENDING"
        coverage = data.recipe_coverage(catalog(), [r])
        result = data.missing_reference_candidates(coverage, [r, r])
        self.assertFalse(result["approved"])
        self.assertFalse(result["eligibleForStagingApply"])
        self.assertEqual(1, len(result["targets"][0]["candidates"]))
        self.assertFalse(result["targets"][0]["conversionApproved"])


class PriceTests(unittest.TestCase):
    def report(self, row=None, pin=True, as_of="2026-12-01T12:00:00Z"):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "catalog.json"
            path.write_text(json.dumps({"catalogVersion": "TEST_ONLY", "approved": True,
                                        "entries": [row or quote()]}), encoding="utf-8")
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            return data.price_coverage(catalog(), path, data.instant(as_of), digest if pin else "0" * 64)

    def test_offline_pin_does_not_claim_active_runtime_verified(self):
        report = self.report()
        self.assertTrue(report["fileMatchesSuppliedPin"])
        self.assertFalse(report["activeRuntimePinVerified"])
        self.assertEqual(1, report["verifiedConsumptionCount"])
        self.assertEqual(0, self.report(pin=False)["verifiedConsumptionCount"])

    def test_estimated_price_pack_never_budget_qualified(self):
        row = quote()
        row.update(verificationStatus="ESTIMATED", packVerificationStatus="ESTIMATED")
        report = self.report(row)
        self.assertEqual(0, report["verifiedConsumptionCount"])
        self.assertEqual(0, report["verifiedPurchaseCount"])

    def test_exact_expiry_and_old_source_rejected(self):
        self.assertEqual(0, self.report(as_of="2026-12-08T00:00:00Z")["verifiedConsumptionCount"])
        row = quote()
        row["sources"][0]["observedAt"] = "2026-11-01T00:00:00Z"
        self.assertEqual(0, self.report(row)["verifiedConsumptionCount"])

    def test_missing_pack_is_not_consumption_cost(self):
        row = quote()
        row["packSize"] = None
        report = self.report(row)
        self.assertEqual(1, report["verifiedConsumptionCount"])
        self.assertEqual(0, report["verifiedPurchaseCount"])

    def test_ingredient_id_mismatch_and_permission_missing_rejected(self):
        row = quote()
        row["ingredientId"] = 99
        self.assertEqual(0, self.report(row)["verifiedConsumptionCount"])
        row = quote()
        row["sources"][0]["permissionVerified"] = False
        self.assertEqual(0, self.report(row)["verifiedConsumptionCount"])

    def test_invalid_price_range_fails_instead_of_faking_bounds(self):
        row = quote()
        row["maximum"] = 1
        with self.assertRaises(ValueError):
            self.report(row)


if __name__ == "__main__":
    unittest.main()
