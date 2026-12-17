-- PREPARED ONLY: separate rollback permit/backup; same independent inputs as forward.
-- Refuse when any new metadata exists. No automatic deletion/backfill to force rollback.
SET @rec04_guard=FALSE;
SET @rec04_ddl=NULL;
SET @rec04_guard=COALESCE(DATABASE()='foodai_staging' AND @@port=3306
 AND @@server_uuid=@rec04_expected_uuid AND @@hostname=@rec04_expected_hostname
 AND CURRENT_USER()=@rec04_expected_principal
 AND @rec04_permit_sha256 REGEXP '^[0-9a-f]{64}$' AND @rec04_backup_sha256 REGEXP '^[0-9a-f]{64}$'
 AND @rec04_permit_expires_utc>UTC_TIMESTAMP(3)
 AND @rec04_permit_expires_utc<=UTC_TIMESTAMP(3)+INTERVAL 24 HOUR
 AND (SELECT COUNT(*) FROM _phase1_scope)=1
 AND EXISTS(SELECT 1 FROM _phase1_scope WHERE owner=@rec04_expected_owner)
 AND (NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name='idx_rec04_price_lookup')
      OR EXISTS(SELECT 1 FROM (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) AS cols,SUM(sub_part IS NOT NULL) AS prefixes
          FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name='idx_rec04_price_lookup') AS owned_index
          WHERE cols='ingredient_id,region_code,observed_at,id' AND prefixes=0))
 AND NOT EXISTS(SELECT 1 FROM ingredient_reference_prices WHERE cost_basis IS NOT NULL OR amount_upper IS NOT NULL OR valid_until IS NOT NULL OR price_conditions IS NOT NULL),FALSE);
SET @rec04_drop_index=IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name='idx_rec04_price_lookup'),', DROP INDEX idx_rec04_price_lookup','');
SET @rec04_ddl=IF(@rec04_guard,CONCAT('ALTER TABLE ingredient_reference_prices',
 ' DROP CHECK chk_rec04_basis, DROP CHECK chk_rec04_upper, DROP CHECK chk_rec04_expiry, DROP CHECK chk_rec04_conditions',
 @rec04_drop_index,', DROP COLUMN cost_basis, DROP COLUMN amount_upper, DROP COLUMN valid_until, DROP COLUMN price_conditions'),
 'SELECT JSON_EXTRACT(''REC04_ROLLBACK_REJECTED'',''$'')');
PREPARE rec04_statement FROM @rec04_ddl;
EXECUTE rec04_statement;
DEALLOCATE PREPARE rec04_statement;
