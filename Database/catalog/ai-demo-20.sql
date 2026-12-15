-- MySQL 8, dedicated connection to 127.0.0.1:3306/foodai_staging only.
-- Verify identity independently per docs/mvp/E2E.md. Supply @expected_host,
-- @expected_uuid and @expected_owner before sourcing. Run without --force.
-- Optional @meat_key and @plain_key must identify separately reviewed PUBLISHED foods.
-- Review all catalog keys and meanings first. Default is a dry run (ROLLBACK).
-- Only after a clean dry run, set @apply_demo=1 in a fresh verified connection.
CREATE TEMPORARY TABLE demo20_map (
    label VARCHAR(200) PRIMARY KEY,
    food_key VARCHAR(100) UNIQUE,
    food_id BIGINT UNIQUE,
    previous_id BIGINT
) ENGINE=InnoDB;

INSERT INTO demo20_map (label, food_key) VALUES
    ('banh_bao', 'foodai-yolo20-v2/banh_bao'),
    ('banh_can', 'foodai-yolo20-v2/banh_can'),
    ('banh_cuon', 'foodai-yolo20-v2/banh_cuon'),
    ('banh_khot', 'foodai-yolo20-v2/banh_khot'),
    ('banh_mi', NULL),
    ('banh_xeo', 'foodai-yolo20-v2/banh_xeo'),
    ('bun_bo', 'foodai-yolo20-v2/bun_bo'),
    ('bun_cha', 'foodai-yolo20-v2/bun_cha'),
    ('ca_chien', 'foodai-yolo20-v2/ca_chien'),
    ('chao_long', 'foodai-yolo20-v2/chao_long'),
    ('com_ga', 'foodai-yolo20-v2/com_ga'),
    ('com_tam', 'foodai-yolo20-v2/com_tam'),
    ('ga_nuong', 'foodai-yolo20-v2/ga_nuong'),
    ('ga_ran', 'foodai-yolo20-v2/ga_ran'),
    ('goi_cuon', 'foodai-yolo20-v2/goi_cuon'),
    ('mi_quang', 'foodai-yolo20-v2/mi_quang'),
    ('nem_nuong', 'foodai-yolo20-v2/nem_nuong'),
    ('pho_bo', 'foodai-yolo20-v2/pho_bo'),
    ('thit_kho_trung', 'foodai-yolo20-v2/thit_kho_trung'),
    ('xoi_man', 'foodai-yolo20-v2/xoi_man'),
    ('banh_mi_thit', NULLIF(@meat_key, '')),
    ('banh_mi_khong', NULLIF(@plain_key, ''));

-- Leave the generic label unmapped: the legacy catalog entry describes filled bread.
START TRANSACTION;
SET @verified = COALESCE(DATABASE() = 'foodai_staging' AND @@port = 3306
    AND @@hostname = @expected_host AND @@server_uuid = @expected_uuid
    AND (SELECT COUNT(*) FROM _phase1_scope
         WHERE owner = @expected_owner AND server_uuid = @expected_uuid
           AND hostname = @expected_host) = 1, 0);

UPDATE demo20_map AS d
LEFT JOIN foods AS f ON f.catalog_key = d.food_key AND f.catalog_status = 'PUBLISHED'
LEFT JOIN model_food_classes AS m ON m.model_version = 'foodai-yolov8-v2'
                                  AND m.class_label = d.label
SET d.food_id = f.id, d.previous_id = m.food_id;

SELECT d.label, d.food_key, d.food_id, f.name_vi, d.previous_id,
       CASE WHEN d.previous_id IS NOT NULL AND NOT (d.previous_id <=> d.food_id) THEN 'CONFLICT'
            WHEN d.food_id IS NULL THEN 'UNMAPPED'
            WHEN d.previous_id IS NULL THEN 'NEW' ELSE 'UNCHANGED' END AS mapping_status
FROM demo20_map AS d LEFT JOIN foods AS f ON f.id = d.food_id ORDER BY d.label;

SET @ready = @verified AND (SELECT COUNT(*) FROM demo20_map) = 22
    AND NOT EXISTS (SELECT 1 FROM demo20_map WHERE previous_id IS NOT NULL
                    AND NOT (previous_id <=> food_id));
SELECT @verified AS verified_staging, @ready AS no_conflicts;

INSERT INTO model_food_classes (model_version, class_label, food_id)
SELECT 'foodai-yolov8-v2', label, food_id FROM demo20_map
WHERE @ready = 1 AND previous_id IS NULL AND food_id IS NOT NULL;

SET @complete = NOT EXISTS (
    SELECT 1 FROM demo20_map AS d
    LEFT JOIN model_food_classes AS m ON m.model_version = 'foodai-yolov8-v2'
                                      AND m.class_label = d.label
    WHERE NOT (d.food_id <=> m.food_id)
);
SET @finish = IF(@ready AND @complete AND @apply_demo = 1, 'COMMIT', 'ROLLBACK');
PREPARE demo20_finish FROM @finish;
EXECUTE demo20_finish;
DEALLOCATE PREPARE demo20_finish;
SELECT @finish AS transaction_result;
SET @apply_demo = 0;
DROP TEMPORARY TABLE demo20_map;
