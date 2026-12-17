"""Offline validation for PRODUCT-REDESIGN-01 Group A data draft."""
import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FORWARD = ROOT / "migrations/drafts/20261201_product_redesign_01_data_forward.sql"
ROLLBACK = ROOT / "migrations/drafts/20261201_product_redesign_01_data_rollback.sql"
REFS = ROOT / "data/data05/reference-definitions.pending.json"


class ProductRedesignDataTest(unittest.TestCase):
    def test_forward_and_rollback_exist_and_are_idempotent(self):
        fwd = FORWARD.read_text(encoding="utf-8")
        rbk = ROLLBACK.read_text(encoding="utf-8")
        self.assertIn("WHERE NOT EXISTS", fwd)
        self.assertIn("permission_verified", fwd)
        self.assertNotIn("DROP TABLE", fwd.upper())
        self.assertNotIn("TRUNCATE", fwd.upper())
        self.assertIn("DELETE nr", rbk)

    def test_values_match_verified_reference_definitions(self):
        fwd = FORWARD.read_text(encoding="utf-8")
        defs = {d["ingredientKey"]: d for d in json.loads(REFS.read_text(encoding="utf-8"))["definitions"]}
        for key in ["data03-water", "data03b-cooking-oil", "data03b-salt", "data03b-sugar", "data03b-tofu"]:
            self.assertIn(key, fwd)
            self.assertIn(defs[key]["selectedFdcId"], fwd)


if __name__ == "__main__":
    unittest.main()
