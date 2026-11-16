-- DRAFT ONLY: NOT RUN. Requires separate migration approval and verified backup.
-- Target: MySQL 8.0.46. Run ONCE via a versioned migration ledger, not on app startup.
-- Maintenance window; no concurrent writers or DDL. ALTER TABLE implicitly commits.
-- Existing member migrations must be applied/reviewed independently, never re-import consolidated SQL.
ALTER TABLE foods
 ADD COLUMN nutrition_status ENUM('PENDING','AVAILABLE') NULL,
 ADD COLUMN catalog_key VARCHAR(100) NULL,
 ADD UNIQUE KEY uq_foods_catalog_key (catalog_key),
 MODIFY calories_per_100g_kcal DECIMAL(8,2) NULL,
 MODIFY protein_per_100g_g DECIMAL(8,2) NULL,
 MODIFY carbs_per_100g_g DECIMAL(8,2) NULL,
 MODIFY fat_per_100g_g DECIMAL(8,2) NULL,
 MODIFY data_quality ENUM('DEMO_UNVERIFIED','ESTIMATED','VERIFIED') NULL DEFAULT NULL;

ALTER TABLE diary_items
 MODIFY portion_multiplier DECIMAL(9,3) NULL DEFAULT NULL,
 MODIFY calories_kcal DECIMAL(10,2) NULL,
 MODIFY protein_g DECIMAL(10,2) NULL,
 MODIFY carbs_g DECIMAL(10,2) NULL,
 MODIFY fat_g DECIMAL(10,2) NULL,
 ADD COLUMN nutrition_snapshot JSON NULL,
 ADD CONSTRAINT chk_diary_nutrition_complete CHECK (
   (calories_kcal IS NULL AND protein_g IS NULL AND carbs_g IS NULL AND fat_g IS NULL)
   OR (calories_kcal IS NOT NULL AND protein_g IS NOT NULL AND carbs_g IS NOT NULL AND fat_g IS NOT NULL
       AND consumed_grams IS NOT NULL AND consumed_grams > 0));
-- Existing nonnegative/positive constraints remain; NULL explicitly means unavailable.
-- No historical amounts, food FK, names or recognition records are updated.
