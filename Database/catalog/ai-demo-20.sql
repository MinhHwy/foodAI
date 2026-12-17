-- MySQL 8, dedicated connection to 127.0.0.1:3306/foodai_staging only.
-- Verify identity independently per docs/mvp/E2E.md. Supply @expected_host,
-- @expected_uuid and @expected_owner before sourcing. Run without --force.
-- Optional @meat_key and @plain_key must identify separately reviewed PUBLISHED foods.
-- Review all catalog keys and meanings first. Default is a dry run (ROLLBACK).
-- Only after a clean dry run, set @apply_demo=1 in a fresh verified connection.
SET @scope_shape = (
    SELECT CASE
        WHEN COUNT(*) = 1 AND SUM(column_name = 'owner') = 1 THEN 'owner_only'
        WHEN COUNT(*) = 3
             AND SUM(column_name IN ('owner', 'server_uuid', 'hostname')) = 3 THEN 'full'
        ELSE 'unsupported'
    END
    FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = '_phase1_scope'
);
SET @target_verified = COALESCE(DATABASE() = 'foodai_staging' AND @@port = 3306
    AND CAST(@@hostname AS BINARY) = CAST(@expected_host AS BINARY)
    AND CAST(@@server_uuid AS BINARY) = CAST(@expected_uuid AS BINARY)
    AND NULLIF(TRIM(@expected_owner), '') IS NOT NULL, 0);

START TRANSACTION;
-- Prepare only the statement for the detected columns. No input becomes SQL text.
SET @scope_matches = 0;
SET @scope_sql = CASE
    WHEN @target_verified = 0 THEN 'DO 0'
    WHEN @scope_shape = 'owner_only' THEN
        'SELECT COUNT(*) = 1 AND SUM(CAST(owner AS BINARY) = CAST(@expected_owner AS BINARY)) = 1 INTO @scope_matches FROM _phase1_scope'
    WHEN @scope_shape = 'full' THEN
        'SELECT COUNT(*) = 1 AND SUM(CAST(owner AS BINARY) = CAST(@expected_owner AS BINARY) AND CAST(hostname AS BINARY) = CAST(@expected_host AS BINARY) AND CAST(server_uuid AS BINARY) = CAST(@expected_uuid AS BINARY)) = 1 INTO @scope_matches FROM _phase1_scope'
    ELSE 'DO 0'
END;
PREPARE demo20_verify_scope FROM @scope_sql;
EXECUTE demo20_verify_scope;
DEALLOCATE PREPARE demo20_verify_scope;
SET @verified = @target_verified AND COALESCE(@scope_matches, 0);
SELECT CASE
    WHEN @target_verified = 0 THEN 'TARGET_IDENTITY_MISSING_OR_MISMATCH'
    WHEN @scope_shape = 'unsupported' THEN 'UNSUPPORTED_PHASE1_SCOPE'
    WHEN @verified = 0 THEN 'SCOPE_ROW_MISSING_OR_MISMATCH'
    ELSE 'VERIFIED'
END AS staging_identity_status;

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
UPDATE demo20_map AS d
LEFT JOIN foods AS f ON f.catalog_key = d.food_key AND f.catalog_status = 'PUBLISHED'
LEFT JOIN model_food_classes AS m ON m.model_version = 'foodai-yolov8-v2'
                                  AND m.class_label = d.label
SET d.food_id = f.id, d.previous_id = m.food_id
WHERE @verified = 1;

SELECT d.label, d.food_key, d.food_id, f.name_vi, d.previous_id,
       CASE WHEN d.previous_id IS NOT NULL AND NOT (d.previous_id <=> d.food_id) THEN 'CONFLICT'
            WHEN d.food_id IS NULL THEN 'UNMAPPED'
            WHEN d.previous_id IS NULL THEN 'NEW' ELSE 'UNCHANGED' END AS mapping_status
FROM demo20_map AS d LEFT JOIN foods AS f ON f.id = d.food_id ORDER BY d.label;

-- MySQL permits only one reference to this temporary table per statement.
SELECT COUNT(*) = 22
       AND COALESCE(SUM(previous_id IS NOT NULL AND NOT (previous_id <=> food_id)), 0) = 0
INTO @mapping_ready
FROM demo20_map;
SET @ready = @verified AND @mapping_ready;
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
