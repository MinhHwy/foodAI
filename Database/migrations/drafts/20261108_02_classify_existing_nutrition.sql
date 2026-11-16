-- DRAFT ONLY: NOT RUN. Run after 01; connection stops on error, NEVER mysql --force.
-- Preflight: abort if any food has only SOME of the four nutrition values.
SELECT id FROM foods WHERE
 (calories_per_100g_kcal IS NULL)+(protein_per_100g_g IS NULL)+
 (carbs_per_100g_g IS NULL)+(fat_per_100g_g IS NULL) NOT IN (0,4);
-- Must return zero rows. Also audit AVAILABLE sources/quality below before proceeding.
START TRANSACTION;
-- Preserve updated_at: classification adds metadata, not a new nutrition observation.
UPDATE foods SET nutrition_status=CASE
 WHEN calories_per_100g_kcal IS NOT NULL AND protein_per_100g_g IS NOT NULL
  AND carbs_per_100g_g IS NOT NULL AND fat_per_100g_g IS NOT NULL THEN 'AVAILABLE'
 ELSE 'PENDING' END, updated_at=updated_at
WHERE nutrition_status IS NULL;
SELECT id,name_vi,nutrition_status,data_quality,nutrition_source FROM foods;
-- AVAILABLE means numerically complete, NOT trusted. Placeholder sources remain unverified.
-- No archive, catalog insert, mapping or historical backfill in this migration.
COMMIT;
