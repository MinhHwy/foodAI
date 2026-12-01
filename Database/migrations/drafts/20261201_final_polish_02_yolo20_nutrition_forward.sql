-- FINAL-POLISH-01 (Nutrition Data Completion): 20 YOLO dishes per-100g cooked edible portion.
-- Source: Vietnamese Food Composition Table (NIN Vietnam) & USDA FoodData Central references.
-- All values are marked data_quality='ESTIMATED' (cooked/ready-to-eat mixed dishes vary by preparation).
-- Target: foodai_staging (run only after verified backup and Owner permission; never reset DB).

START TRANSACTION;

UPDATE foods SET
  standard_serving_label = '1 cái (~160 g)', standard_serving_grams = 160.00,
  calories_per_100g_kcal = 220.00, protein_per_100g_g = 7.50, carbs_per_100g_g = 32.00, fat_per_100g_g = 5.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_bao';

UPDATE foods SET
  standard_serving_label = '1 đĩa (~200 g)', standard_serving_grams = 200.00,
  calories_per_100g_kcal = 195.00, protein_per_100g_g = 6.00, carbs_per_100g_g = 27.00, fat_per_100g_g = 7.00,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_can';

UPDATE foods SET
  standard_serving_label = '1 đĩa (~300 g)', standard_serving_grams = 300.00,
  calories_per_100g_kcal = 165.00, protein_per_100g_g = 4.50, carbs_per_100g_g = 27.50, fat_per_100g_g = 3.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_cuon';

UPDATE foods SET
  standard_serving_label = '1 đĩa (~200 g)', standard_serving_grams = 200.00,
  calories_per_100g_kcal = 220.00, protein_per_100g_g = 6.80, carbs_per_100g_g = 22.50, fat_per_100g_g = 12.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_khot';

UPDATE foods SET
  standard_serving_label = '1 ổ (~180 g)', standard_serving_grams = 180.00,
  calories_per_100g_kcal = 245.00, protein_per_100g_g = 10.50, carbs_per_100g_g = 32.00, fat_per_100g_g = 8.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / USDA FDC reference (assembled sandwich 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_mi';

UPDATE foods SET
  standard_serving_label = '1 cái (~220 g)', standard_serving_grams = 220.00,
  calories_per_100g_kcal = 168.00, protein_per_100g_g = 6.20, carbs_per_100g_g = 19.00, fat_per_100g_g = 7.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked crepe 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/banh_xeo';

UPDATE foods SET
  standard_serving_label = '1 tô (~550 g)', standard_serving_grams = 550.00,
  calories_per_100g_kcal = 92.00, protein_per_100g_g = 4.60, carbs_per_100g_g = 11.20, fat_per_100g_g = 2.80,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam Food Composition Table (assembled noodle soup 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/bun_bo';

UPDATE foods SET
  standard_serving_label = '1 suất (~400 g)', standard_serving_grams = 400.00,
  calories_per_100g_kcal = 124.00, protein_per_100g_g = 4.70, carbs_per_100g_g = 16.20, fat_per_100g_g = 4.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam Food Composition Table (assembled dish 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/bun_cha';

UPDATE foods SET
  standard_serving_label = '1 phần (~150 g)', standard_serving_grams = 150.00,
  calories_per_100g_kcal = 175.00, protein_per_100g_g = 17.50, carbs_per_100g_g = 1.50, fat_per_100g_g = 10.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / USDA FDC reference (pan-fried fish 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/ca_chien';

UPDATE foods SET
  standard_serving_label = '1 tô (~450 g)', standard_serving_grams = 450.00,
  calories_per_100g_kcal = 88.00, protein_per_100g_g = 4.20, carbs_per_100g_g = 10.50, fat_per_100g_g = 3.00,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked porridge 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/chao_long';

UPDATE foods SET
  standard_serving_label = '1 đĩa (~350 g)', standard_serving_grams = 350.00,
  calories_per_100g_kcal = 168.00, protein_per_100g_g = 7.50, carbs_per_100g_g = 26.50, fat_per_100g_g = 3.40,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked plate 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/com_ga';

UPDATE foods SET
  standard_serving_label = '1 đĩa (~400 g)', standard_serving_grams = 400.00,
  calories_per_100g_kcal = 148.00, protein_per_100g_g = 6.20, carbs_per_100g_g = 21.50, fat_per_100g_g = 4.00,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (cooked plate 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/com_tam';

UPDATE foods SET
  standard_serving_label = '1 phần (~180 g)', standard_serving_grams = 180.00,
  calories_per_100g_kcal = 190.00, protein_per_100g_g = 25.00, carbs_per_100g_g = 0.50, fat_per_100g_g = 9.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'USDA FoodData Central (roasted chicken meat & skin 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/ga_nuong';

UPDATE foods SET
  standard_serving_label = '1 phần (~180 g)', standard_serving_grams = 180.00,
  calories_per_100g_kcal = 265.00, protein_per_100g_g = 19.50, carbs_per_100g_g = 12.00, fat_per_100g_g = 15.00,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'USDA FoodData Central (breaded fried chicken 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/ga_ran';

UPDATE foods SET
  standard_serving_label = '2 cuốn (~160 g)', standard_serving_grams = 160.00,
  calories_per_100g_kcal = 115.00, protein_per_100g_g = 6.00, carbs_per_100g_g = 17.50, fat_per_100g_g = 2.20,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / USDA FDC reference (fresh spring roll 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/goi_cuon';

UPDATE foods SET
  standard_serving_label = '1 tô (~450 g)', standard_serving_grams = 450.00,
  calories_per_100g_kcal = 122.00, protein_per_100g_g = 5.20, carbs_per_100g_g = 16.50, fat_per_100g_g = 4.20,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (assembled bowl 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/mi_quang';

UPDATE foods SET
  standard_serving_label = '1 phần (~150 g)', standard_serving_grams = 150.00,
  calories_per_100g_kcal = 225.00, protein_per_100g_g = 13.50, carbs_per_100g_g = 6.50, fat_per_100g_g = 16.00,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (grilled pork skewer 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/nem_nuong';

UPDATE foods SET
  standard_serving_label = '1 tô (~550 g)', standard_serving_grams = 550.00,
  calories_per_100g_kcal = 72.00, protein_per_100g_g = 4.30, carbs_per_100g_g = 9.60, fat_per_100g_g = 1.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam Food Composition Table (assembled beef pho 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/pho_bo';

UPDATE foods SET
  standard_serving_label = '1 phần (~200 g)', standard_serving_grams = 200.00,
  calories_per_100g_kcal = 225.00, protein_per_100g_g = 14.00, carbs_per_100g_g = 5.50, fat_per_100g_g = 15.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (braised pork & egg 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/thit_kho_trung';

UPDATE foods SET
  standard_serving_label = '1 gói (~220 g)', standard_serving_grams = 220.00,
  calories_per_100g_kcal = 220.00, protein_per_100g_g = 6.50, carbs_per_100g_g = 31.00, fat_per_100g_g = 7.50,
  nutrition_status = 'AVAILABLE', data_quality = 'ESTIMATED',
  nutrition_source = 'NIN Vietnam / Standard Vietnamese nutrition reference (sticky rice with toppings 100g, ESTIMATED)'
WHERE catalog_key = 'foodai-yolo20-v2/xoi_man';

COMMIT;
