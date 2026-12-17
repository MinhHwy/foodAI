-- Rollback note for 20261201_final_polish_03_recipes_editorial_forward.sql
-- Re-import original texts from database/data/data03/sapa-pilot.json,
-- database/data/data03b/authored-pilot.json, and database/data/data07/authored-recipes.pending.json if needed.
SELECT 'Use source JSON files to restore original pilot/draft recipe strings' AS rollback_note;
