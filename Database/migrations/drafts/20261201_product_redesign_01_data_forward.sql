-- PRODUCT-REDESIGN-01 (Group A): Idempotent nutrition_references backfill from verified USDA FDC definitions.
-- Source: Database/data/data05/reference-definitions.pending.json (USDA FDC SR_LEGACY, CC0).
-- Policy: Do NOT fabricate nutrition values. Remaining 3 ingredients (data03-hmong-mustard-greens,
-- data03b-rice-vinegar, data03b-pumpkin) and 17 PENDING YOLO dishes remain NULL/PENDING until verified.

INSERT INTO nutrition_references (
    ingredient_id, basis_grams, kcal, protein_g, fat_g, carbs_g,
    food_state, energy_method, source_name, source_record_id, source_url,
    license_code, permission_verified, source_updated_at, retrieved_at
)
SELECT i.id, 100.0000, v.kcal, v.protein_g, v.fat_g, v.carbs_g,
       'UNKNOWN', 'LEGACY', 'USDA_FDC', v.fdc_id,
       CONCAT('https://fdc.nal.usda.gov/fdc-app.html#/food-details/', v.fdc_id, '/nutrients'),
       'CC0-1.0', 1, '2019-04-01 00:00:00.000', UTC_TIMESTAMP(3)
FROM ingredients i
JOIN (
    SELECT 'data03-water' AS ingredient_key, '174158' AS fdc_id, 0.000000 AS kcal, 0.000000 AS protein_g, 0.000000 AS fat_g, 0.000000 AS carbs_g
    UNION ALL SELECT 'data03b-cooking-oil', '171411', 884.000000, 0.000000, 100.000000, 0.000000
    UNION ALL SELECT 'data03b-salt', '173468', 0.000000, 0.000000, 0.000000, 0.000000
    UNION ALL SELECT 'data03b-sugar', '169655', 387.000000, 0.000000, 0.000000, 99.980000
    UNION ALL SELECT 'data03b-tofu', '172476', 76.000000, 8.080000, 4.780000, 1.870000
) v ON v.ingredient_key = i.ingredient_key
WHERE NOT EXISTS (
    SELECT 1 FROM nutrition_references nr
    WHERE nr.ingredient_id = i.id
      AND nr.source_name = 'USDA_FDC'
      AND nr.source_record_id = v.fdc_id
      AND nr.energy_method = 'LEGACY'
);
