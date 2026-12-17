-- CATALOG-COMPLETION-01: Add 20 YOLO food recipes with ingredients and steps.
-- Reuses existing 77 ingredients where possible; adds new ones for YOLO-specific items.
-- Target: foodai_staging (run only after verified backup and Owner permission).
-- Idempotent: uses INSERT IGNORE and existence checks to avoid duplicates on re-run.
-- Does NOT alter tables, does NOT modify existing data.

START TRANSACTION;

-- ============================================================
-- PART 1: New ingredients (for YOLO recipes not covered by existing 77)
-- Source: FoodAI AI-assisted reference definition based on USDA FDC SR Legacy
-- ============================================================

-- Explicit IDs 100–125 for new YOLO ingredients (current max ~82–85).
-- Wheat flour (banh bao, banh mi, banh xeo batter)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (100, 'yolo-wheat-flour', 'Bột mì', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-wheat-flour:168936',
  'https://fdc.nal.usda.gov/food-details/168936', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Rice flour (banh cuon, banh khot, banh can, banh xeo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (101, 'yolo-rice-flour', 'Bột gạo', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-rice-flour:169714',
  'https://fdc.nal.usda.gov/food-details/169714', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Tapioca starch (banh cuon, banh khot)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (102, 'yolo-tapioca-starch', 'Bột năng', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-tapioca-starch:169718',
  'https://fdc.nal.usda.gov/food-details/169718', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Ground pork (banh bao, banh cuon, nem nuong, bun cha)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (103, 'yolo-ground-pork', 'Thịt heo xay', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-ground-pork:167902',
  'https://fdc.nal.usda.gov/food-details/167902', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Wood ear mushroom (banh bao, banh cuon)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (104, 'yolo-wood-ear', 'Nấm mèo (mộc nhĩ)', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-wood-ear:174253',
  'https://fdc.nal.usda.gov/food-details/174253', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Broken rice (com tam)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (105, 'yolo-broken-rice', 'Gạo tấm', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-broken-rice:169756',
  'https://fdc.nal.usda.gov/food-details/169756', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Pork ribs (com tam)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (106, 'yolo-pork-ribs', 'Sườn heo', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-pork-ribs:167818',
  'https://fdc.nal.usda.gov/food-details/167818', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Chicken thigh/leg (com ga, ga nuong, ga ran)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (107, 'yolo-chicken-thigh', 'Đùi gà', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-chicken-thigh:171116',
  'https://fdc.nal.usda.gov/food-details/171116', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Rice vermicelli/bun (bun bo, bun cha, goi cuon)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (108, 'yolo-rice-vermicelli', 'Bún tươi', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-rice-vermicelli:168905',
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Pho noodles (pho bo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (109, 'yolo-pho-noodles', 'Phở tươi', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-pho-noodles:168905',
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Mi Quang noodles (mi quang)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (110, 'yolo-mi-quang-noodles', 'Mì Quảng (sợi mì)', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-mi-quang-noodles:168905',
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Beef (bun bo, pho bo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (111, 'yolo-beef', 'Thịt bò', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-beef:174032',
  'https://fdc.nal.usda.gov/food-details/174032', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Beef/pork bones (pho bo, bun bo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (112, 'yolo-soup-bones', 'Xương hầm', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-soup-bones:171721',
  'https://fdc.nal.usda.gov/food-details/171721', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Fish sauce (many dishes)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (113, 'yolo-fish-sauce', 'Nước mắm', 'UNKNOWN',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-fish-sauce:174588',
  'https://fdc.nal.usda.gov/food-details/174588', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Rice paper (goi cuon, nem nuong)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (114, 'yolo-rice-paper', 'Bánh tráng', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-rice-paper:168905',
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Glutinous rice (xoi man)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (115, 'yolo-glutinous-rice', 'Gạo nếp', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-glutinous-rice:169716',
  'https://fdc.nal.usda.gov/food-details/169716', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Bean sprouts (pho bo, bun bo, mi quang, banh xeo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (116, 'yolo-bean-sprouts', 'Giá đỗ', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-bean-sprouts:169956',
  'https://fdc.nal.usda.gov/food-details/169956', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Thai basil (pho bo, bun cha, goi cuon)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (117, 'yolo-thai-basil', 'Rau húng quế', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-thai-basil:172232',
  'https://fdc.nal.usda.gov/food-details/172232', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Pork offal/intestine (chao long)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (118, 'yolo-pork-offal', 'Lòng heo', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-pork-offal:168269',
  'https://fdc.nal.usda.gov/food-details/168269', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Egg (banh xeo, com tam, banh mi, thit kho trung)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (119, 'yolo-egg', 'Trứng gà', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-egg:171287',
  'https://fdc.nal.usda.gov/food-details/171287', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Peanuts (mi quang, goi cuon)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (120, 'yolo-peanuts', 'Đậu phộng', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-peanuts:172430',
  'https://fdc.nal.usda.gov/food-details/172430', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Turmeric (mi quang, banh xeo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (121, 'yolo-turmeric', 'Nghệ', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-turmeric:172231',
  'https://fdc.nal.usda.gov/food-details/172231', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Lettuce (banh mi, bun cha, goi cuon)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (122, 'yolo-lettuce', 'Rau xà lách', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-lettuce:169247',
  'https://fdc.nal.usda.gov/food-details/169247', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Chinese sausage / lap xuong (xoi man)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (123, 'yolo-chinese-sausage', 'Lạp xưởng', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-chinese-sausage:174574',
  'https://fdc.nal.usda.gov/food-details/174574', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Star anise (pho bo, bun bo)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (124, 'yolo-star-anise', 'Hoa hồi', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-star-anise:171326',
  'https://fdc.nal.usda.gov/food-details/171326', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- Lemongrass (bun bo, mi quang)
INSERT IGNORE INTO ingredients (id, ingredient_key, name_vi, food_state, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES (125, 'yolo-lemongrass', 'Sả', 'RAW',
  'FoodAI Owner-reviewed USDA reference definition', 'yolo-lemongrass:168573',
  'https://fdc.nal.usda.gov/food-details/168573', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00');

-- ============================================================
-- PART 2: Nutrition references for new ingredients (per 100g RAW, USDA FDC SR Legacy)
-- energy_method: ATWATER_GENERAL for most; ATWATER_SPECIFIC where data supports
-- ============================================================

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 364, 10.33, 0.98, 76.31, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168936'),
  'https://fdc.nal.usda.gov/food-details/168936', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-wheat-flour'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 366, 5.95, 1.42, 80.13, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169714'),
  'https://fdc.nal.usda.gov/food-details/169714', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-rice-flour'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 358, 0.19, 0.02, 88.69, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169718'),
  'https://fdc.nal.usda.gov/food-details/169718', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-tapioca-starch'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 263, 16.88, 21.19, 0, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':167902'),
  'https://fdc.nal.usda.gov/food-details/167902', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-ground-pork'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 25, 0.48, 0.06, 6.75, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':174253'),
  'https://fdc.nal.usda.gov/food-details/174253', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-wood-ear'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 360, 7.13, 0.55, 79.95, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169756'),
  'https://fdc.nal.usda.gov/food-details/169756', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-broken-rice'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 210, 15.5, 16.4, 0, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':167818'),
  'https://fdc.nal.usda.gov/food-details/167818', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-pork-ribs'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 177, 17.27, 11.57, 0, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':171116'),
  'https://fdc.nal.usda.gov/food-details/171116', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-chicken-thigh'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 108, 0.91, 0.20, 24.9, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168905'),
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-rice-vermicelli'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 108, 0.91, 0.20, 24.9, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168905'),
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-pho-noodles'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 108, 0.91, 0.20, 24.9, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168905'),
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-mi-quang-noodles'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 250, 17.17, 19.29, 0, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':174032'),
  'https://fdc.nal.usda.gov/food-details/174032', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-beef'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 105, 15.95, 4.19, 0, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':171721'),
  'https://fdc.nal.usda.gov/food-details/171721', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-soup-bones'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 35, 5.06, 0.65, 3.64, 'UNKNOWN', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':174588'),
  'https://fdc.nal.usda.gov/food-details/174588', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-fish-sauce'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 108, 0.91, 0.20, 24.9, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168905'),
  'https://fdc.nal.usda.gov/food-details/168905', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-rice-paper'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 370, 6.81, 0.55, 81.68, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169716'),
  'https://fdc.nal.usda.gov/food-details/169716', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-glutinous-rice'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 31, 3.04, 0.18, 5.94, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169956'),
  'https://fdc.nal.usda.gov/food-details/169956', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-bean-sprouts'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 23, 3.15, 0.64, 2.65, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':172232'),
  'https://fdc.nal.usda.gov/food-details/172232', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-thai-basil'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 143, 14.60, 8.70, 1.50, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168269'),
  'https://fdc.nal.usda.gov/food-details/168269', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-pork-offal'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 143, 12.56, 9.51, 0.72, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':171287'),
  'https://fdc.nal.usda.gov/food-details/171287', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-egg'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 567, 25.80, 49.24, 16.13, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':172430'),
  'https://fdc.nal.usda.gov/food-details/172430', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-peanuts'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 354, 7.83, 9.88, 64.93, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':172231'),
  'https://fdc.nal.usda.gov/food-details/172231', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-turmeric'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 15, 1.36, 0.15, 2.87, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':169247'),
  'https://fdc.nal.usda.gov/food-details/169247', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-lettuce'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 397, 24.00, 30.00, 7.00, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':174574'),
  'https://fdc.nal.usda.gov/food-details/174574', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-chinese-sausage'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 337, 9.50, 15.90, 35.45, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':171326'),
  'https://fdc.nal.usda.gov/food-details/171326', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-star-anise'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

INSERT IGNORE INTO nutrition_references (ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g, food_state, energy_method, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
SELECT i.id, 100, 99, 1.82, 0.49, 25.31, 'RAW', 'ATWATER_GENERAL',
  'FoodAI Owner-reviewed USDA reference definition', CONCAT(i.ingredient_key, ':168573'),
  'https://fdc.nal.usda.gov/food-details/168573', 'OWNER_AUTHORIZED_REFERENCE_DEFINITION', 1, '2026-12-05 00:00:00'
FROM ingredients i WHERE i.ingredient_key = 'yolo-lemongrass'
AND NOT EXISTS (SELECT 1 FROM nutrition_references nr WHERE nr.ingredient_id = i.id);

-- ============================================================
-- PART 3: 20 YOLO food recipes
-- Source: FoodAI AI-assisted draft; not kitchen-tested
-- yield_servings: 2 (consistent with data07 convention)
-- ============================================================

-- 1. Bánh bao (food_id=22)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-bao-v1', 22, 'Bánh bao nhân thịt', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-bao-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 2. Bánh căn (food_id=23)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-can-v1', 23, 'Bánh căn', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-can-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 3. Bánh cuốn (food_id=24)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-cuon-v1', 24, 'Bánh cuốn nhân thịt', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-cuon-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 4. Bánh khọt (food_id=25)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-khot-v1', 25, 'Bánh khọt', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-khot-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 5. Bánh mì (food_id=26)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-mi-v1', 26, 'Bánh mì thịt', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-mi-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 6. Bánh xèo (food_id=27)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-banh-xeo-v1', 27, 'Bánh xèo', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-banh-xeo-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 7. Bún bò (food_id=28)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-bun-bo-v1', 28, 'Bún bò Huế', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-bun-bo-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 8. Bún chả (food_id=29)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-bun-cha-v1', 29, 'Bún chả', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-bun-cha-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 9. Cá chiên (food_id=30)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-ca-chien-v1', 30, 'Cá chiên', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-ca-chien-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 10. Cháo lòng (food_id=31)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-chao-long-v1', 31, 'Cháo lòng', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-chao-long-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 11. Cơm gà (food_id=32)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-com-ga-v1', 32, 'Cơm gà', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-com-ga-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 12. Cơm tấm (food_id=33)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-com-tam-v1', 33, 'Cơm tấm sườn', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-com-tam-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 13. Gà nướng (food_id=34)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-ga-nuong-v1', 34, 'Gà nướng', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-ga-nuong-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 14. Gà rán (food_id=35)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-ga-ran-v1', 35, 'Gà rán', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-ga-ran-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 15. Gỏi cuốn (food_id=36)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-goi-cuon-v1', 36, 'Gỏi cuốn', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-goi-cuon-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 16. Mì Quảng (food_id=37)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-mi-quang-v1', 37, 'Mì Quảng', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-mi-quang-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 17. Nem nướng (food_id=38)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-nem-nuong-v1', 38, 'Nem nướng', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-nem-nuong-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 18. Phở bò (food_id=39)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-pho-bo-v1', 39, 'Phở bò', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-pho-bo-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 19. Thịt kho trứng (food_id=40)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-thit-kho-trung-v1', 40, 'Thịt kho trứng', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-thit-kho-trung-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- 20. Xôi mặn (food_id=41)
INSERT IGNORE INTO recipes (recipe_key, food_id, title, yield_servings, status, source_name, source_record_id, source_url, license_code, permission_verified, retrieved_at)
VALUES ('yolo-xoi-man-v1', 41, 'Xôi mặn', 2, 'PUBLISHED',
  'FoodAI AI-assisted draft; not kitchen-tested', 'yolo-xoi-man-v1:authored',
  'urn:foodai:authored:yolo-catalog:v1', 'USER_AUTHORIZED_ORIGINAL_DRAFT', 1, '2026-12-05 00:00:00');

-- ============================================================
-- PART 4: Recipe ingredients (using ingredient_key JOINs for portability)
-- All quantities in grams, unit_code = 'G', per 2 servings
-- ============================================================

-- 1. Bánh bao: bột mì, thịt heo xay, mộc nhĩ, hành tím, nước, muối, đường
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='yolo-wheat-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='yolo-wood-ear';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='data03b-bulk-shallot';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='data03-water';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='data03b-sugar';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 3, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-bao-v1' AND i.ingredient_key='data03b-salt';

-- 2. Bánh căn: bột gạo, trứng, hành lá, tôm, nước mắm, dầu ăn
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='yolo-rice-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='yolo-egg';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='data03b-scallion';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='data03b-bulk-shrimp';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-can-v1' AND i.ingredient_key='data03b-cooking-oil';

-- 3. Bánh cuốn: bột gạo, bột năng, thịt heo xay, mộc nhĩ, hành tím, nước mắm
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='yolo-rice-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='yolo-tapioca-starch';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='yolo-wood-ear';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='data03b-bulk-shallot';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-cuon-v1' AND i.ingredient_key='yolo-fish-sauce';

-- 4. Bánh khọt: bột gạo, bột năng, tôm, hành lá, nước cốt dừa (use water), dầu ăn
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='yolo-rice-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='yolo-tapioca-starch';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='data03b-bulk-shrimp';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='data03b-scallion';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='data03-water';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-khot-v1' AND i.ingredient_key='data03b-cooking-oil';

-- 5. Bánh mì: bột mì, thịt heo xay, dưa chuột, rau xà lách, nước mắm, ớt
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='yolo-wheat-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 50, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='data03b-cucumber';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='yolo-lettuce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-mi-v1' AND i.ingredient_key='data03b-bulk-red-pepper';

-- 6. Bánh xèo: bột gạo, nghệ, tôm, thịt ba chỉ, giá đỗ, hành lá, dầu ăn
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='yolo-rice-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='yolo-turmeric';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='data03b-bulk-shrimp';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='data03b-bulk-pork-belly';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='yolo-bean-sprouts';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='data03b-scallion';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-banh-xeo-v1' AND i.ingredient_key='data03b-cooking-oil';

-- 7. Bún bò: bún, thịt bò, xương hầm, sả, hoa hồi, giá đỗ, rau húng, nước mắm
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-rice-vermicelli';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-beef';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-soup-bones';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-lemongrass';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 3, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-star-anise';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-bean-sprouts';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-thai-basil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-bo-v1' AND i.ingredient_key='yolo-fish-sauce';

-- 8. Bún chả: bún, thịt heo xay, thịt ba chỉ, rau xà lách, rau húng, nước mắm, đường
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='yolo-rice-vermicelli';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='data03b-bulk-pork-belly';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='yolo-lettuce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='yolo-thai-basil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-bun-cha-v1' AND i.ingredient_key='data03b-sugar';

-- 9. Cá chiên: cá rô phi, bột mì, dầu ăn, nước mắm, tỏi
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ca-chien-v1' AND i.ingredient_key='data03b-bulk-tilapia';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ca-chien-v1' AND i.ingredient_key='yolo-wheat-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ca-chien-v1' AND i.ingredient_key='data03b-cooking-oil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ca-chien-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ca-chien-v1' AND i.ingredient_key='data03b-bulk-garlic';

-- 10. Cháo lòng: gạo, lòng heo, gừng, hành lá, nước mắm, nước
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='data03b-bulk-white-rice';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='yolo-pork-offal';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='data03b-bulk-ginger';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='data03b-scallion';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 800, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-chao-long-v1' AND i.ingredient_key='data03-water';

-- 11. Cơm gà: gạo, đùi gà, gừng, hành lá, tỏi, nước mắm, dầu ăn
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='data03b-bulk-white-rice';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='yolo-chicken-thigh';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='data03b-bulk-ginger';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='data03b-scallion';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='data03b-bulk-garlic';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-ga-v1' AND i.ingredient_key='data03b-cooking-oil';

-- 12. Cơm tấm: gạo tấm, sườn heo, trứng, nước mắm, tỏi, dầu ăn, dưa chuột
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='yolo-broken-rice';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 250, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='yolo-pork-ribs';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='yolo-egg';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='data03b-bulk-garlic';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='data03b-cooking-oil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 50, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-com-tam-v1' AND i.ingredient_key='data03b-cucumber';

-- 13. Gà nướng: đùi gà, sả, tỏi, nước mắm, mật ong (dùng đường), dầu ăn
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 500, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='yolo-chicken-thigh';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='yolo-lemongrass';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='data03b-bulk-garlic';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='data03b-sugar';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-nuong-v1' AND i.ingredient_key='data03b-cooking-oil';

-- 14. Gà rán: đùi gà, bột mì, trứng, dầu ăn, muối, tỏi
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 500, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='yolo-chicken-thigh';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='yolo-wheat-flour';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 50, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='yolo-egg';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='data03b-cooking-oil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='data03b-salt';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-ga-ran-v1' AND i.ingredient_key='data03b-bulk-garlic';

-- 15. Gỏi cuốn: bánh tráng, bún, tôm, rau xà lách, rau húng, nước mắm
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 60, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='yolo-rice-paper';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='yolo-rice-vermicelli';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='data03b-bulk-shrimp';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 50, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='yolo-lettuce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='yolo-thai-basil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-goi-cuon-v1' AND i.ingredient_key='yolo-fish-sauce';

-- 16. Mì Quảng: mì Quảng, tôm, thịt heo xay, nghệ, đậu phộng, rau húng, nước mắm
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-mi-quang-noodles';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='data03b-bulk-shrimp';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 150, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-turmeric';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-peanuts';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-thai-basil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-mi-quang-v1' AND i.ingredient_key='yolo-fish-sauce';

-- 17. Nem nướng: thịt heo xay, tỏi, đường, nước mắm, bánh tráng, rau xà lách
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='yolo-ground-pork';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='data03b-bulk-garlic';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='data03b-sugar';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 40, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='yolo-rice-paper';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-nem-nuong-v1' AND i.ingredient_key='yolo-lettuce';

-- 18. Phở bò: phở, thịt bò, xương hầm, hoa hồi, gừng, giá đỗ, rau húng, nước mắm
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-pho-noodles';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-beef';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-soup-bones';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 3, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-star-anise';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='data03b-bulk-ginger';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-bean-sprouts';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-thai-basil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-pho-bo-v1' AND i.ingredient_key='yolo-fish-sauce';

-- 19. Thịt kho trứng: thịt ba chỉ, trứng, nước mắm, đường, nước, tỏi
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 300, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='data03b-bulk-pork-belly';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 200, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='yolo-egg';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 20, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='yolo-fish-sauce';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 15, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='data03b-sugar';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='data03-water';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 5, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-thit-kho-trung-v1' AND i.ingredient_key='data03b-bulk-garlic';

-- 20. Xôi mặn: gạo nếp, lạp xưởng, hành tím, dầu ăn, muối
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 400, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-xoi-man-v1' AND i.ingredient_key='yolo-glutinous-rice';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 100, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-xoi-man-v1' AND i.ingredient_key='yolo-chinese-sausage';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 30, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-xoi-man-v1' AND i.ingredient_key='data03b-bulk-shallot';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 10, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-xoi-man-v1' AND i.ingredient_key='data03b-cooking-oil';
INSERT IGNORE INTO recipe_ingredients (recipe_id, ingredient_id, quantity, unit_code)
SELECT r.id, i.id, 3, 'G' FROM recipes r, ingredients i WHERE r.recipe_key='yolo-xoi-man-v1' AND i.ingredient_key='data03b-salt';

-- ============================================================
-- PART 5: Recipe steps (3 steps each, natural Vietnamese instructions)
-- ============================================================

-- 1. Bánh bao
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Trộn bột mì với nước ấm và đường, nhào kỹ đến khi bột mịn rồi ủ 30 phút cho nở.' FROM recipes r WHERE r.recipe_key='yolo-banh-bao-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Xào thịt heo xay với mộc nhĩ thái nhỏ và hành tím băm, nêm gia vị vừa ăn để nguội.' FROM recipes r WHERE r.recipe_key='yolo-banh-bao-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chia bột thành viên, bọc nhân thịt rồi hấp cách thủy 15–20 phút cho bánh chín phồng.' FROM recipes r WHERE r.recipe_key='yolo-banh-bao-v1';

-- 2. Bánh căn
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Pha bột gạo với nước và chút muối thành hỗn hợp lỏng mịn, để nghỉ 15 phút.' FROM recipes r WHERE r.recipe_key='yolo-banh-can-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Đun nóng khuôn bánh căn, phết dầu, đổ bột vào khuôn, đặt tôm và trứng lên trên.' FROM recipes r WHERE r.recipe_key='yolo-banh-can-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Đậy nắp nướng 3–4 phút cho bánh giòn vàng, dùng nóng với nước mắm pha.' FROM recipes r WHERE r.recipe_key='yolo-banh-can-v1';

-- 3. Bánh cuốn
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Pha bột gạo và bột năng với nước thành hỗn hợp lỏng, lọc mịn.' FROM recipes r WHERE r.recipe_key='yolo-banh-cuon-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Xào thịt heo xay với mộc nhĩ thái nhỏ và hành tím, nêm vừa ăn.' FROM recipes r WHERE r.recipe_key='yolo-banh-cuon-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Tráng bột mỏng trên vải căng nồi hấp, cho nhân rồi cuộn lại, dùng kèm nước mắm.' FROM recipes r WHERE r.recipe_key='yolo-banh-cuon-v1';

-- 4. Bánh khọt
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Pha bột gạo, bột năng và nước thành hỗn hợp lỏng, thêm chút muối và hành lá.' FROM recipes r WHERE r.recipe_key='yolo-banh-khot-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Đun nóng khuôn bánh khọt, phết dầu, đổ bột và đặt tôm lên mỗi khuôn.' FROM recipes r WHERE r.recipe_key='yolo-banh-khot-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chiên 3–4 phút cho bánh giòn vàng, dùng nóng cuốn rau sống chấm nước mắm.' FROM recipes r WHERE r.recipe_key='yolo-banh-khot-v1';

-- 5. Bánh mì
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Nướng ổ bánh mì cho nóng giòn, bổ dọc nhưng không tách rời.' FROM recipes r WHERE r.recipe_key='yolo-banh-mi-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Xào thịt heo xay với tỏi và nước mắm cho thấm vị.' FROM recipes r WHERE r.recipe_key='yolo-banh-mi-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Nhồi thịt, dưa chuột thái lát và rau xà lách vào bánh, thêm ớt tùy thích.' FROM recipes r WHERE r.recipe_key='yolo-banh-mi-v1';

-- 6. Bánh xèo
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Pha bột gạo với nước, nghệ bột và chút muối thành hỗn hợp lỏng vàng.' FROM recipes r WHERE r.recipe_key='yolo-banh-xeo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Cho dầu vào chảo nóng, đổ bột tráng mỏng, xếp tôm, thịt ba chỉ và giá đỗ lên nửa bánh.' FROM recipes r WHERE r.recipe_key='yolo-banh-xeo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chiên đến khi bánh giòn vàng, gập đôi, dùng nóng cuốn rau sống chấm nước mắm.' FROM recipes r WHERE r.recipe_key='yolo-banh-xeo-v1';

-- 7. Bún bò
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Hầm xương với nước, sả đập dập và hoa hồi trên lửa nhỏ 2–3 giờ, hớt bọt.' FROM recipes r WHERE r.recipe_key='yolo-bun-bo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Thái thịt bò mỏng, trụng qua nước dùng sôi cho vừa chín tái.' FROM recipes r WHERE r.recipe_key='yolo-bun-bo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Cho bún vào tô, xếp thịt bò lên, chan nước dùng nóng, thêm giá đỗ và rau thơm.' FROM recipes r WHERE r.recipe_key='yolo-bun-bo-v1';

-- 8. Bún chả
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Nặn thịt heo xay thành viên nhỏ; thái thịt ba chỉ lát mỏng, ướp nước mắm và đường.' FROM recipes r WHERE r.recipe_key='yolo-bun-cha-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nướng chả viên và thịt ba chỉ trên than hoa hoặc lò nướng đến khi vàng thơm.' FROM recipes r WHERE r.recipe_key='yolo-bun-cha-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Pha nước chấm mắm chua ngọt, thả chả vào, dùng kèm bún, rau sống và rau thơm.' FROM recipes r WHERE r.recipe_key='yolo-bun-cha-v1';

-- 9. Cá chiên
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Làm sạch cá, khứa nhẹ hai bên thân, ướp nước mắm và tỏi băm 10 phút.' FROM recipes r WHERE r.recipe_key='yolo-ca-chien-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Lăn cá qua bột mì mỏng, phủi bớt bột thừa.' FROM recipes r WHERE r.recipe_key='yolo-ca-chien-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chiên cá trong dầu nóng vừa lửa đến khi hai mặt vàng giòn, vớt ra để ráo dầu.' FROM recipes r WHERE r.recipe_key='yolo-ca-chien-v1';

-- 10. Cháo lòng
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Sơ chế lòng heo sạch với muối và gừng, luộc chín rồi thái miếng vừa ăn.' FROM recipes r WHERE r.recipe_key='yolo-chao-long-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nấu gạo với nước trên lửa nhỏ đến khi nhừ thành cháo.' FROM recipes r WHERE r.recipe_key='yolo-chao-long-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Cho lòng heo vào cháo, nêm nước mắm vừa ăn, rắc hành lá và tiêu trước khi dùng.' FROM recipes r WHERE r.recipe_key='yolo-chao-long-v1';

-- 11. Cơm gà
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Luộc đùi gà với gừng thái lát cho chín mềm, vớt ra để nguội rồi chặt miếng.' FROM recipes r WHERE r.recipe_key='yolo-com-ga-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nấu cơm bằng nước luộc gà, thêm tỏi phi và chút dầu ăn cho thơm.' FROM recipes r WHERE r.recipe_key='yolo-com-ga-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Xếp cơm ra đĩa, bày gà lên trên, rưới nước mắm gừng và rắc hành lá.' FROM recipes r WHERE r.recipe_key='yolo-com-ga-v1';

-- 12. Cơm tấm
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Ướp sườn heo với tỏi băm và nước mắm 30 phút, nướng hoặc chiên vàng hai mặt.' FROM recipes r WHERE r.recipe_key='yolo-com-tam-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nấu gạo tấm bằng nồi cơm điện, chiên trứng ốp la.' FROM recipes r WHERE r.recipe_key='yolo-com-tam-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Xếp cơm, sườn và trứng ra đĩa, thêm dưa chuột thái lát, dùng kèm nước mắm pha.' FROM recipes r WHERE r.recipe_key='yolo-com-tam-v1';

-- 13. Gà nướng
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Ướp đùi gà với sả băm, tỏi, nước mắm và đường trong 1 giờ cho thấm.' FROM recipes r WHERE r.recipe_key='yolo-ga-nuong-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nướng gà trên than hoa hoặc lò nướng 200°C khoảng 25–30 phút, trở đều.' FROM recipes r WHERE r.recipe_key='yolo-ga-nuong-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Phết thêm nước ướp trong 5 phút cuối cho gà bóng mặt, chặt miếng và dùng nóng.' FROM recipes r WHERE r.recipe_key='yolo-ga-nuong-v1';

-- 14. Gà rán
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Ướp đùi gà với tỏi băm và muối 30 phút, đánh tan trứng ra bát riêng.' FROM recipes r WHERE r.recipe_key='yolo-ga-ran-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nhúng gà qua trứng rồi lăn đều bột mì, để 5 phút cho bột bám chắc.' FROM recipes r WHERE r.recipe_key='yolo-ga-ran-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chiên ngập dầu nóng 170°C khoảng 12–15 phút đến khi vàng giòn, vớt ra để ráo.' FROM recipes r WHERE r.recipe_key='yolo-ga-ran-v1';

-- 15. Gỏi cuốn
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Luộc tôm chín hồng, bóc vỏ, bổ đôi; trụng bún qua nước sôi rồi để ráo.' FROM recipes r WHERE r.recipe_key='yolo-goi-cuon-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nhúng bánh tráng qua nước ấm cho mềm, trải ra mặt phẳng.' FROM recipes r WHERE r.recipe_key='yolo-goi-cuon-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Xếp rau xà lách, bún, tôm và rau thơm lên bánh tráng, cuốn chặt tay, dùng kèm nước mắm.' FROM recipes r WHERE r.recipe_key='yolo-goi-cuon-v1';

-- 16. Mì Quảng
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Phi nghệ với dầu, xào thịt heo xay và tôm cho săn, đổ nước vào nấu sôi thành nước dùng.' FROM recipes r WHERE r.recipe_key='yolo-mi-quang-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Trụng mì Quảng qua nước sôi cho mềm, xếp vào tô.' FROM recipes r WHERE r.recipe_key='yolo-mi-quang-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chan nước dùng xâm xấp, thêm rau thơm và đậu phộng rang, dùng nóng.' FROM recipes r WHERE r.recipe_key='yolo-mi-quang-v1';

-- 17. Nem nướng
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Trộn thịt heo xay với tỏi băm, đường và nước mắm, nhồi kỹ cho dẻo dính.' FROM recipes r WHERE r.recipe_key='yolo-nem-nuong-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Nặn thịt thành viên dài quấn quanh xiên, nướng trên than hoặc lò đến khi vàng thơm.' FROM recipes r WHERE r.recipe_key='yolo-nem-nuong-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Cuốn nem nướng với bánh tráng, rau xà lách và rau thơm, chấm nước mắm chua ngọt.' FROM recipes r WHERE r.recipe_key='yolo-nem-nuong-v1';

-- 18. Phở bò
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Hầm xương bò với gừng nướng và hoa hồi trên lửa nhỏ 3–4 giờ, hớt bọt thường xuyên.' FROM recipes r WHERE r.recipe_key='yolo-pho-bo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Trụng phở tươi qua nước sôi cho mềm, xếp vào tô, thái thịt bò mỏng xếp lên trên.' FROM recipes r WHERE r.recipe_key='yolo-pho-bo-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chan nước dùng sôi vào tô, thêm giá đỗ, rau thơm và nước mắm tùy khẩu vị.' FROM recipes r WHERE r.recipe_key='yolo-pho-bo-v1';

-- 19. Thịt kho trứng
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Thái thịt ba chỉ miếng vuông vừa ăn; luộc trứng chín, bóc vỏ.' FROM recipes r WHERE r.recipe_key='yolo-thit-kho-trung-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Rim đường thành nước màu, cho thịt vào đảo đều rồi thêm nước mắm, nước và tỏi.' FROM recipes r WHERE r.recipe_key='yolo-thit-kho-trung-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Cho trứng vào kho cùng thịt trên lửa nhỏ 30–40 phút đến khi thịt mềm thấm vị.' FROM recipes r WHERE r.recipe_key='yolo-thit-kho-trung-v1';

-- 20. Xôi mặn
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 1, 'Vo gạo nếp sạch, ngâm nước 4 giờ rồi vớt ra để ráo.' FROM recipes r WHERE r.recipe_key='yolo-xoi-man-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 2, 'Hấp gạo nếp cách thủy 25–30 phút cho chín dẻo, giữa chừng rưới chút nước muối.' FROM recipes r WHERE r.recipe_key='yolo-xoi-man-v1';
INSERT IGNORE INTO recipe_steps (recipe_id, step_number, instruction) SELECT r.id, 3, 'Chiên lạp xưởng thái lát và hành tím phi giòn, trộn lên xôi nóng và dùng ngay.' FROM recipes r WHERE r.recipe_key='yolo-xoi-man-v1';

COMMIT;
