-- DATA-ALGORITHM-01 Nutrition Data Completion (Forward)
-- Target: foodai_staging (MySQL 8 / InnoDB)
-- Sources: USDA FoodData Central SR Legacy (2018-04, CC0-1.0) & Foundation Foods (2026-10, CC0-1.0),
--          NIN Vietnam Food Composition Table (2017, ISBN 978-604-66-2880-4) for 20 YOLO dishes (ESTIMATED).

START TRANSACTION;

-- 1. Align food_state = 'RAW' for 6 unheated/raw ingredients previously marked UNKNOWN
UPDATE ingredients
SET food_state = 'RAW'
WHERE id IN (8, 9, 11, 14, 15, 19)
  AND food_state = 'UNKNOWN';

-- 2. Complete lineage and food_state for references 73-77 (USDA SR Legacy 2018-04)
UPDATE nutrition_references
SET food_state = 'RAW',
    source_name = 'USDA_FDC:SR_LEGACY:2018-04',
    source_url = CONCAT('https://fdc.nal.usda.gov/food-details/', source_record_id),
    license_code = 'CC0-1.0',
    permission_verified = 1
WHERE id IN (73, 74, 75, 76, 77);

-- 3. Fill missing kcal for broccoli (USDA Foundation 2026-10 FDC 321900, nutrient 1008 = 32.0 kcal/100g)
UPDATE nutrition_references
SET kcal = 32.000000
WHERE id = 11 AND ingredient_id = 22 AND source_record_id = '321900' AND kcal IS NULL;

-- 4. Insert 3 missing nutrition_references from USDA SR Legacy 2018-04 (CC0-1.0)
INSERT INTO nutrition_references (
    id, ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g,
    food_state, energy_method, source_name, source_record_id, source_url,
    license_code, permission_verified, source_updated_at, retrieved_at
) VALUES
    (78, 7, 100.0000, 27.000000, 2.860000, 0.420000, 4.670000, 'RAW', 'ATWATER_SPECIFIC',
     'USDA_FDC:SR_LEGACY:2018-04', '169256', 'https://fdc.nal.usda.gov/food-details/169256',
     'CC0-1.0', 1, '2018-04-01 00:00:00.000', UTC_TIMESTAMP(3)),
    (79, 16, 100.0000, 26.000000, 1.000000, 0.100000, 6.500000, 'RAW', 'ATWATER_SPECIFIC',
     'USDA_FDC:SR_LEGACY:2018-04', '168448', 'https://fdc.nal.usda.gov/food-details/168448',
     'CC0-1.0', 1, '2018-04-01 00:00:00.000', UTC_TIMESTAMP(3)),
    (80, 14, 100.0000, 18.000000, 0.000000, 0.000000, 0.040000, 'RAW', 'ATWATER_SPECIFIC',
     'USDA_FDC:SR_LEGACY:2018-04', '172237', 'https://fdc.nal.usda.gov/food-details/172237',
     'CC0-1.0', 1, '2018-04-01 00:00:00.000', UTC_TIMESTAMP(3))
ON DUPLICATE KEY UPDATE
    kcal = VALUES(kcal),
    protein_g = VALUES(protein_g),
    fat_g = VALUES(fat_g),
    carbs_g = VALUES(carbs_g),
    food_state = VALUES(food_state),
    source_name = VALUES(source_name),
    source_record_id = VALUES(source_record_id),
    source_url = VALUES(source_url),
    license_code = VALUES(license_code),
    permission_verified = VALUES(permission_verified);

-- 5. Add structured citation metadata to the 20 YOLO foods (id 22-41), preserving data_quality='ESTIMATED'
UPDATE foods
SET nutrition_source = CASE
    WHEN id IN (34, 35) THEN CONCAT(
        'USDA FDC SR Legacy (2018-04, CC0-1.0, https://fdc.nal.usda.gov/); ',
        COALESCE(nutrition_source, 'cooked 100g, ESTIMATED')
    )
    ELSE CONCAT(
        'NIN Vietnam Food Composition Table (2017, ISBN 978-604-66-2880-4, https://viendinhduong.vn/); ',
        COALESCE(nutrition_source, 'cooked 100g, ESTIMATED')
    )
END
WHERE id BETWEEN 22 AND 41
  AND nutrition_source NOT LIKE '%ISBN 978-604-66-2880-4%'
  AND nutrition_source NOT LIKE '%https://fdc.nal.usda.gov/%';

COMMIT;
