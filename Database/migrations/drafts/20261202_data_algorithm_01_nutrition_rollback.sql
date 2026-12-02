-- DATA-ALGORITHM-01 Nutrition Data Completion (Rollback)
START TRANSACTION;

DELETE FROM nutrition_references WHERE id IN (78, 79, 80);

UPDATE nutrition_references
SET kcal = NULL
WHERE id = 11 AND ingredient_id = 22 AND source_record_id = '321900';

UPDATE nutrition_references
SET food_state = 'UNKNOWN',
    source_name = 'USDA_FDC'
WHERE id IN (73, 74, 75, 76, 77);

UPDATE ingredients
SET food_state = 'UNKNOWN'
WHERE id IN (8, 9, 11, 14, 15, 19);

COMMIT;
