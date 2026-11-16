-- MANUAL migration for MySQL 8.0.16+. Not run by the application.
-- Select the intended database first, back it up, and pause recognition writes.
-- DDL commits implicitly: do not rely on transaction rollback.
-- Inspect the old constraints and invalid rows below BEFORE calling the procedure.
SELECT CONSTRAINT_NAME, CHECK_CLAUSE, ENFORCED
FROM information_schema.TABLE_CONSTRAINTS tc
JOIN information_schema.CHECK_CONSTRAINTS cc
  USING (CONSTRAINT_SCHEMA, CONSTRAINT_NAME)
WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'recognition_items'
  AND tc.CONSTRAINT_TYPE = 'CHECK';

SELECT id, bbox_x, bbox_y, bbox_width, bbox_height
FROM recognition_items
WHERE NOT (
    (bbox_x IS NULL AND bbox_y IS NULL AND bbox_width IS NULL AND bbox_height IS NULL)
    OR (bbox_x IS NOT NULL AND bbox_y IS NOT NULL AND bbox_width IS NOT NULL AND bbox_height IS NOT NULL
        AND bbox_x BETWEEN 0 AND 1 AND bbox_y BETWEEN 0 AND 1
        AND bbox_width > 0 AND bbox_width <= 1 AND bbox_height > 0 AND bbox_height <= 1
        AND bbox_x - bbox_width / 2 >= 0 AND bbox_x + bbox_width / 2 <= 1
        AND bbox_y - bbox_height / 2 >= 0 AND bbox_y + bbox_height / 2 <= 1));

DELIMITER $$
CREATE PROCEDURE migrate_recognition_bbox_center_20261106()
BEGIN
    DECLARE old_constraints INT DEFAULT 0;
    DECLARE invalid_rows BIGINT DEFAULT 0;
    IF DATABASE() IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Select the intended database first';
    END IF;

    -- Only accept the two known legacy expressions. Unexpected/already migrated
    -- schemas stop here without changing the table. Whitespace/backticks/parens
    -- are removed to accommodate MySQL CHECK_CLAUSE formatting.
    SELECT COUNT(*) INTO old_constraints
    FROM information_schema.TABLE_CONSTRAINTS tc
    JOIN information_schema.CHECK_CONSTRAINTS cc
      USING (CONSTRAINT_SCHEMA, CONSTRAINT_NAME)
    WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'recognition_items'
      AND tc.CONSTRAINT_TYPE = 'CHECK' AND tc.ENFORCED = 'YES'
      AND ((tc.CONSTRAINT_NAME = 'chk_recognition_bbox_right'
            AND REGEXP_REPLACE(LOWER(cc.CHECK_CLAUSE), '[[:space:]`()]+', '') =
                'bbox_xisnullorbbox_widthisnullorbbox_x+bbox_width<=1')
        OR (tc.CONSTRAINT_NAME = 'chk_recognition_bbox_bottom'
            AND REGEXP_REPLACE(LOWER(cc.CHECK_CLAUSE), '[[:space:]`()]+', '') =
                'bbox_yisnullorbbox_heightisnullorbbox_y+bbox_height<=1'));
    IF old_constraints <> 2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Legacy bbox constraints differ or migration already applied; inspect schema';
    END IF;

    SELECT COUNT(*) INTO invalid_rows FROM recognition_items
    WHERE NOT (
        (bbox_x IS NULL AND bbox_y IS NULL AND bbox_width IS NULL AND bbox_height IS NULL)
        OR (bbox_x IS NOT NULL AND bbox_y IS NOT NULL AND bbox_width IS NOT NULL AND bbox_height IS NOT NULL
            AND bbox_x BETWEEN 0 AND 1 AND bbox_y BETWEEN 0 AND 1
            AND bbox_width > 0 AND bbox_width <= 1 AND bbox_height > 0 AND bbox_height <= 1
            AND bbox_x - bbox_width / 2 >= 0 AND bbox_x + bbox_width / 2 <= 1
            AND bbox_y - bbox_height / 2 >= 0 AND bbox_y + bbox_height / 2 <= 1));
    IF invalid_rows <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Existing bbox rows violate center semantics; review manually, no data changed';
    END IF;

    -- A single atomic MySQL 8/InnoDB ALTER validates existing rows as well.
    -- Keep the existing per-field range checks; reinforce ranges in the new
    -- complete check even if a deployment lacks those per-field checks.
    ALTER TABLE recognition_items
        DROP CHECK chk_recognition_bbox_right,
        DROP CHECK chk_recognition_bbox_bottom,
        ADD CONSTRAINT chk_recognition_bbox_complete CHECK (
            (bbox_x IS NULL AND bbox_y IS NULL AND bbox_width IS NULL AND bbox_height IS NULL)
            OR (bbox_x IS NOT NULL AND bbox_y IS NOT NULL AND bbox_width IS NOT NULL AND bbox_height IS NOT NULL
                AND bbox_x BETWEEN 0 AND 1 AND bbox_y BETWEEN 0 AND 1
                AND bbox_width > 0 AND bbox_width <= 1 AND bbox_height > 0 AND bbox_height <= 1)),
        ADD CONSTRAINT chk_recognition_bbox_left CHECK (bbox_x IS NULL OR bbox_width IS NULL OR bbox_x - bbox_width / 2 >= 0),
        ADD CONSTRAINT chk_recognition_bbox_top CHECK (bbox_y IS NULL OR bbox_height IS NULL OR bbox_y - bbox_height / 2 >= 0),
        ADD CONSTRAINT chk_recognition_bbox_right CHECK (bbox_x IS NULL OR bbox_width IS NULL OR bbox_x + bbox_width / 2 <= 1),
        ADD CONSTRAINT chk_recognition_bbox_bottom CHECK (bbox_y IS NULL OR bbox_height IS NULL OR bbox_y + bbox_height / 2 <= 1);
END$$
DELIMITER ;

-- Execute manually ONLY after reviewing the preflight output:
-- CALL migrate_recognition_bbox_center_20261106();
-- SHOW CREATE TABLE recognition_items;
-- DROP PROCEDURE migrate_recognition_bbox_center_20261106;
-- No rows are updated/deleted. Do not guess whether legacy coordinates are
-- centers or corners: resolve any invalid rows separately with their owner.
