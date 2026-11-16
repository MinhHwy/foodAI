-- OPTIONAL QA ONLY: prepared, not executed. Requires separate approval.
-- Only a FRESH EMPTY staging on an isolated instance. Never existing/shared staging.
-- Stop at the first error; NEVER mysql --force. DDL implicitly commits.
USE foodai_staging;
DELIMITER $$
CREATE PROCEDURE _phase1_install_fixture()
SQL SECURITY INVOKER
BEGIN
 DECLARE pos INT DEFAULT 0;
 DECLARE label_value VARCHAR(200);
 DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
 IF DATABASE()<>'foodai_staging' OR
    (SELECT COUNT(*) FROM users)<>0 OR (SELECT COUNT(*) FROM foods)<>0 OR
    (SELECT COUNT(*) FROM model_food_classes)<>0 OR (SELECT COUNT(*) FROM diary_meals)<>0 OR
    (SELECT COUNT(*) FROM recognition_sessions)<>0 THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='QA fixtures require fresh empty staging; no overwrite';
 END IF;
 CREATE TABLE _phase1_scope (
   owner CHAR(36) PRIMARY KEY, server_uuid CHAR(36) NOT NULL, hostname VARCHAR(255) NOT NULL
 ) ENGINE=InnoDB;
 START TRANSACTION;
 INSERT INTO _phase1_scope SELECT UUID(),@@server_uuid,@@hostname;
 WHILE pos<20 DO
  SET label_value=ELT(pos+1,'banh_bao','banh_can','banh_cuon','banh_khot','banh_mi','banh_xeo',
   'bun_bo','bun_cha','ca_chien','chao_long','com_ga','com_tam','ga_nuong','ga_ran','goi_cuon',
   'mi_quang','nem_nuong','pho_bo','thit_kho_trung','xoi_man');
  INSERT INTO foods(catalog_key,name_vi,description,standard_serving_label,nutrition_status,catalog_status)
  VALUES(CONCAT('qa-yolo20/',label_value),CONCAT('STAGING ONLY ',label_value),
   'QA identity only; not a production culinary definition','Weigh in grams','PENDING','PUBLISHED');
  INSERT INTO model_food_classes(model_version,class_label,food_id)
  VALUES('foodai-yolov8-v1',label_value,LAST_INSERT_ID());
  SET pos=pos+1;
 END WHILE;
 -- Reuses the historical sourced QA fixture. Not a YOLO food nutrition profile.
 INSERT INTO foods(name_vi,standard_serving_label,nutrition_status,catalog_status,
 calories_per_100g_kcal,protein_per_100g_g,carbs_per_100g_g,fat_per_100g_g,data_quality,nutrition_source)
 VALUES('STAGING USDA egg hard-boiled','Weigh in grams','AVAILABLE','PUBLISHED',155,12.58,1.12,10.61,'VERIFIED',
 'USDA FoodData Central 173424; per 100g; https://fdc.nal.usda.gov/food-details/173424/nutrients');
 COMMIT;
END$$
CREATE PROCEDURE _phase1_assert_scope()
SQL SECURITY INVOKER
BEGIN
 IF DATABASE()<>'foodai_staging' OR
    (SELECT COUNT(*) FROM _phase1_scope WHERE server_uuid=@@server_uuid AND hostname=@@hostname)<>1 THEN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='STOP: this is not the owned staging fixture';
 END IF;
END$$
DELIMITER ;
-- Install only after explicit review/approval:
-- CALL _phase1_install_fixture();
-- SELECT owner,hostname,server_uuid FROM _phase1_scope;
-- Not idempotent: inspect any partial DDL failure; never retry blindly.
