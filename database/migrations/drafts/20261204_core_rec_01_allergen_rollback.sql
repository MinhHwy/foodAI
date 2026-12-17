-- DRAFT ONLY. MySQL 8. Never executed by Track B1.
-- Same verified backup/UUID and stop-on-error requirements as forward; never --force.
-- Roll back application readers before removing columns. DDL commits implicitly.
DELIMITER $$
CREATE PROCEDURE core_rec_01_rollback_preflight()
BEGIN
    IF DATABASE() IS NULL OR DATABASE()<>'foodai_staging' OR @core_rec_01_expected_uuid IS NULL
       OR @@server_uuid<>@core_rec_01_expected_uuid THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='CORE_REC_01 rollback identity not verified';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE()
                   AND table_name='_core_rec_01_food_images_before')
       OR (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
           AND table_name='ingredients' AND column_name IN ('allergen_tags','allergen_status'))<>2 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='CORE_REC_01 snapshot/schema missing; manual recovery required';
    END IF;
END$$
DELIMITER ;
CALL core_rec_01_rollback_preflight();
DROP PROCEDURE core_rec_01_rollback_preflight;
START TRANSACTION;
-- Restore only migration-owned changes; preserve nonempty old URLs and later unrelated edits.
-- Identity prevents restoring into reused food IDs. Original NULL and blanks are restored exactly.
UPDATE foods f JOIN _core_rec_01_food_images_before b ON b.id=f.id AND (b.catalog_key <=> f.catalog_key)
SET f.image_url=b.image_url
WHERE (b.image_url IS NULL OR TRIM(b.image_url)='')
  AND f.image_url IN ('images/4360301e-fdba-4722-84fa-df1e0c6747de.png','images/014fe67b-34dd-403d-99aa-fe77a91c404f.png','images/0fa47306-aff1-4c57-b429-216b9e8407b4.png');
COMMIT;
ALTER TABLE ingredients DROP CHECK chk_core_rec_01_allergen_status,
    DROP COLUMN allergen_tags, DROP COLUMN allergen_status;
-- Keep snapshot for audit/recovery; archive/drop only after validating rollback.
-- No preexisting food/ingredient/recipe/nutrition/price row is deleted.
