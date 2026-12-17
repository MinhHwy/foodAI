-- V3: deployment scope is an explicit argument, never inferred from a default DB.
-- Staging verification passes foodai_staging; foodai still requires separate approval.
-- DRAFT ONLY: NOT RUN. Separate approval required for the 20 NAMES/SCOPE/mappings.
-- This routine never archives seed foods or edits any recognition/diary table.
-- Install once, outside transactions. CREATE PROCEDURE itself is DDL, not a dry-run.
DELIMITER $$
CREATE PROCEDURE foodai_pending_catalog_v3(IN expected_database VARCHAR(64), IN approved JSON, IN commit_changes BOOLEAN)
SQL SECURITY INVOKER
BEGIN
 DECLARE pos INT DEFAULT 0;
 DECLARE n INT;
 DECLARE food BIGINT;
 DECLARE label_value VARCHAR(200);
 DECLARE name_value VARCHAR(200);
 DECLARE key_value VARCHAR(100);
 DECLARE locked INT DEFAULT 0;
 DECLARE EXIT HANDLER FOR SQLEXCEPTION
 BEGIN
  ROLLBACK;
  DROP TEMPORARY TABLE IF EXISTS tmp_pending_catalog;
  IF locked=1 THEN DO RELEASE_LOCK('foodai:pending-catalog:v2'); END IF;
  RESIGNAL;
 END;
 DECLARE EXIT HANDLER FOR SQLWARNING
 BEGIN
  ROLLBACK;
  DROP TEMPORARY TABLE IF EXISTS tmp_pending_catalog;
  IF locked=1 THEN DO RELEASE_LOCK('foodai:pending-catalog:v2'); END IF;
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='SQL conversion/truncation warning; aborted';
 END;
 IF expected_database IS NULL OR expected_database NOT IN ('foodai','foodai_staging')
 OR DATABASE()<>expected_database OR DATABASE() IS NULL OR approved IS NULL
 OR JSON_TYPE(approved)<>'ARRAY' OR JSON_LENGTH(approved)<>20 THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Wrong database or incomplete approved catalog';
 END IF;
 SELECT GET_LOCK('foodai:pending-catalog:v2',0) INTO locked;
 IF locked IS NULL OR locked<>1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Another catalog job is running'; END IF;
 CREATE TEMPORARY TABLE tmp_pending_catalog (
  class_id INT PRIMARY KEY,label VARCHAR(200) COLLATE utf8mb4_bin NOT NULL UNIQUE,
  name_vi VARCHAR(200) NOT NULL,scope_reference TEXT NOT NULL
 ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
 INSERT INTO tmp_pending_catalog SELECT * FROM JSON_TABLE(approved,'$[*]' COLUMNS(
  class_id INT PATH '$.class_id' ERROR ON EMPTY ERROR ON ERROR,
  label VARCHAR(200) PATH '$.label' ERROR ON EMPTY ERROR ON ERROR,
  name_vi VARCHAR(200) PATH '$.name_vi' ERROR ON EMPTY ERROR ON ERROR,
  scope_reference TEXT PATH '$.scope_evidence' ERROR ON EMPTY ERROR ON ERROR)) j;
 SELECT COUNT(*) INTO n FROM tmp_pending_catalog WHERE class_id NOT BETWEEN 0 AND 19
 OR BINARY label<>BINARY ELT(class_id+1,'banh_bao','banh_can','banh_cuon','banh_khot','banh_mi','banh_xeo',
 'bun_bo','bun_cha','ca_chien','chao_long','com_ga','com_tam','ga_nuong','ga_ran','goi_cuon','mi_quang',
 'nem_nuong','pho_bo','thit_kho_trung','xoi_man')
 OR CHAR_LENGTH(TRIM(name_vi))=0 OR CHAR_LENGTH(TRIM(scope_reference))=0;
 IF n<>0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid class/name/scope; no nutrition approval required'; END IF;
 START TRANSACTION;
 WHILE pos<20 DO
  SELECT label,name_vi INTO label_value,name_value FROM tmp_pending_catalog WHERE class_id=pos;
  SET key_value=CONCAT('foodai-yolo20-v2/',label_value);
  SELECT COUNT(*),MIN(id) INTO n,food FROM foods WHERE catalog_key=key_value;
  IF n=0 THEN
   INSERT INTO foods(catalog_key,name_vi,description,standard_serving_label,nutrition_status,catalog_status,
    standard_serving_grams,calories_per_100g_kcal,protein_per_100g_g,carbs_per_100g_g,fat_per_100g_g,data_quality,nutrition_source)
   SELECT key_value,name_value,scope_reference,'Cân theo gram','PENDING','PUBLISHED',NULL,NULL,NULL,NULL,NULL,NULL,NULL
   FROM tmp_pending_catalog WHERE class_id=pos;
   SET food=LAST_INSERT_ID();
  ELSE
   SELECT COUNT(*) INTO n FROM foods f JOIN tmp_pending_catalog t ON t.class_id=pos
   WHERE f.id=food AND BINARY f.name_vi=BINARY name_value AND BINARY f.description=BINARY t.scope_reference
   AND f.catalog_status='PUBLISHED';
   IF n<>1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Catalog identity/status conflict; no overwrite'; END IF;
   -- A reviewed later nutrition enrichment is retained on rerun, not overwritten with NULL.
  END IF;
  SELECT COUNT(*) INTO n FROM model_food_classes WHERE model_version='foodai-yolov8-v1' AND class_label=label_value;
  IF n=0 THEN
   INSERT INTO model_food_classes(model_version,class_label,food_id) VALUES('foodai-yolov8-v1',label_value,food);
  ELSE
   SELECT COUNT(*) INTO n FROM model_food_classes WHERE BINARY model_version=BINARY 'foodai-yolov8-v1'
    AND BINARY class_label=BINARY label_value AND food_id=food;
   IF n<>1 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Mapping conflict; no overwrite'; END IF;
  END IF;
  SET pos=pos+1;
 END WHILE;
 SELECT m.id mapping_id,m.class_label,m.food_id FROM model_food_classes m
 JOIN foods f ON f.id=m.food_id WHERE f.catalog_key LIKE 'foodai-yolo20-v2/%';
 IF commit_changes IS TRUE THEN COMMIT; ELSE ROLLBACK; END IF;
 DROP TEMPORARY TABLE tmp_pending_catalog;
 DO RELEASE_LOCK('foodai:pending-catalog:v2');
END$$
DELIMITER ;
-- NO CALL: pending JSON still has unapproved names/scope and is intentionally NOT runnable input.
-- Even CALL(...,FALSE) performs writes before rollback and can consume AUTO_INCREMENT IDs.
