-- ONLY through guarded runner, AFTER all six DATA02 tables are verified EMPTY.
-- If any data exists: STOP. Export reviewed records and prepare a separately approved rollback.
-- No cascade or FOREIGN_KEY_CHECKS bypass. No existing FoodAI table is changed.
DROP TABLE ingredient_reference_prices;
DROP TABLE nutrition_references;
DROP TABLE recipe_steps;
DROP TABLE recipe_ingredients;
DROP TABLE recipes;
DROP TABLE ingredients;
