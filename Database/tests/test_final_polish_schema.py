import pathlib
import unittest

MIGRATIONS = pathlib.Path(__file__).resolve().parents[1] / "migrations" / "drafts"
FWD = MIGRATIONS / "20261201_final_polish_01_onboarding_forward.sql"
RBK = MIGRATIONS / "20261201_final_polish_01_onboarding_rollback.sql"


class FinalPolishSchemaMigrationTest(unittest.TestCase):
    def test_forward_and_rollback_files_exist(self):
        self.assertTrue(FWD.exists(), f"Missing forward migration: {FWD}")
        self.assertTrue(RBK.exists(), f"Missing rollback migration: {RBK}")

    def test_forward_is_idempotent_and_safe(self):
        sql = FWD.read_text(encoding="utf-8")
        self.assertIn("information_schema.COLUMNS", sql)
        self.assertIn("onboarding_status", sql)
        self.assertIn("'NOT_STARTED','SKIPPED','COMPLETED'", sql)
        self.assertIn("allergy_declaration_status", sql)
        self.assertIn("'UNDECLARED','NONE_DECLARED','HAS_ALLERGIES'", sql)
        self.assertIn("CREATE TABLE IF NOT EXISTS user_allergies", sql)
        self.assertIn("CREATE TABLE IF NOT EXISTS user_dietary_preferences", sql)
        self.assertIn("ON DELETE CASCADE", sql)
        # Must never infer NONE_DECLARED during backfill
        self.assertNotIn("SET up.allergy_declaration_status = 'NONE_DECLARED'", sql)
        self.assertNotIn("DROP DATABASE", sql.upper())

    def test_rollback_drops_new_tables_and_columns(self):
        sql = RBK.read_text(encoding="utf-8")
        self.assertIn("DROP TABLE IF EXISTS user_dietary_preferences", sql)
        self.assertIn("DROP TABLE IF EXISTS user_allergies", sql)
        self.assertIn("DROP COLUMN onboarding_status", sql)
        self.assertIn("DROP COLUMN allergy_declaration_status", sql)


if __name__ == "__main__":
    unittest.main()
