-- CATALOG-COMPLETION-01 Rollback: Remove YOLO recipes and new ingredients.
-- Safe: only deletes rows with yolo-* keys inserted by the forward migration.

START TRANSACTION;

-- Recipe steps (depends on recipes)
DELETE rs FROM recipe_steps rs
JOIN recipes r ON rs.recipe_id = r.id
WHERE r.recipe_key LIKE 'yolo-%-v1';

-- Recipe ingredients (depends on recipes)
DELETE ri FROM recipe_ingredients ri
JOIN recipes r ON ri.recipe_id = r.id
WHERE r.recipe_key LIKE 'yolo-%-v1';

-- Recipes
DELETE FROM recipes WHERE recipe_key LIKE 'yolo-%-v1';

-- Nutrition references for yolo ingredients
DELETE nr FROM nutrition_references nr
JOIN ingredients i ON nr.ingredient_id = i.id
WHERE i.ingredient_key LIKE 'yolo-%';

-- Ingredients
DELETE FROM ingredients WHERE ingredient_key LIKE 'yolo-%';

COMMIT;
