-- DRAFT ONLY: NOT RUN. Run after 02, BEFORE deploying entities with ddl-auto=validate.
-- Abort unless every row satisfies the final invariant. No default-filling missing macros.
ALTER TABLE foods
 MODIFY nutrition_status ENUM('PENDING','AVAILABLE') NOT NULL DEFAULT 'PENDING',
 ADD CONSTRAINT chk_foods_nutrition_status CHECK (
 (nutrition_status='PENDING' AND calories_per_100g_kcal IS NULL AND protein_per_100g_g IS NULL
  AND carbs_per_100g_g IS NULL AND fat_per_100g_g IS NULL AND data_quality IS NULL)
 OR (nutrition_status='AVAILABLE' AND calories_per_100g_kcal IS NOT NULL AND protein_per_100g_g IS NOT NULL
  AND carbs_per_100g_g IS NOT NULL AND fat_per_100g_g IS NOT NULL AND data_quality IS NOT NULL
  AND nutrition_source IS NOT NULL AND CHAR_LENGTH(TRIM(nutrition_source))>0));
-- Check orphan FKs, all exact historical rows, original timestamps and ddl-auto=validate on an isolated restore.
