-- PRODUCT-REDESIGN-01 (Group A) Rollback: Remove only the 5 USDA_FDC nutrition_references inserted by forward script.
DELETE nr
FROM nutrition_references nr
JOIN ingredients i ON i.id = nr.ingredient_id
WHERE nr.source_name = 'USDA_FDC'
  AND nr.energy_method = 'LEGACY'
  AND (
      (i.ingredient_key = 'data03-water' AND nr.source_record_id = '174158') OR
      (i.ingredient_key = 'data03b-cooking-oil' AND nr.source_record_id = '171411') OR
      (i.ingredient_key = 'data03b-salt' AND nr.source_record_id = '173468') OR
      (i.ingredient_key = 'data03b-sugar' AND nr.source_record_id = '169655') OR
      (i.ingredient_key = 'data03b-tofu' AND nr.source_record_id = '172476')
  );
