-- Rollback for 20261201_final_polish_02_yolo20_nutrition_forward.sql
-- Restores the 20 YOLO dishes to PENDING / NULL nutrition without touching IDs or mappings.

START TRANSACTION;

UPDATE foods SET
  standard_serving_label = 'Cân theo gram',
  standard_serving_grams = NULL,
  calories_per_100g_kcal = NULL,
  protein_per_100g_g = NULL,
  carbs_per_100g_g = NULL,
  fat_per_100g_g = NULL,
  nutrition_status = 'PENDING',
  data_quality = NULL,
  nutrition_source = NULL
WHERE catalog_key LIKE 'foodai-yolo20-v2/%';

COMMIT;
