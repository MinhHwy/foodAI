-- PREPARED ONLY: never executed by offline tests. MySQL DDL implicitly commits.
-- Owner must independently pin endpoint/identity/schema/permit/backup and drain runtime.
-- Do not derive expected values from actual or run mysql --force.
SET @fc01_guard=FALSE;
SET @fc01_ddl=NULL;
SET SESSION group_concat_max_len=65536;
SET @fc01_actual_schema_sha256=SHA2(CONCAT_WS('|',
 (SELECT GROUP_CONCAT(CONCAT_WS(':',column_name,column_type,is_nullable,COALESCE(collation_name,'NULL')) ORDER BY ordinal_position SEPARATOR '|') FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices'),
 (SELECT GROUP_CONCAT(CONCAT_WS(':',tc.constraint_name,cc.check_clause,tc.enforced) ORDER BY tc.constraint_name SEPARATOR '|') FROM information_schema.table_constraints tc JOIN information_schema.check_constraints cc ON cc.constraint_schema=tc.constraint_schema AND cc.constraint_name=tc.constraint_name WHERE tc.constraint_schema=DATABASE() AND tc.table_name='ingredient_reference_prices'),
 (SELECT GROUP_CONCAT(CONCAT_WS(':',index_name,seq_in_index,column_name,non_unique,COALESCE(sub_part,0)) ORDER BY index_name,seq_in_index SEPARATOR '|') FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices')),256);
SET @fc01_guard=COALESCE(DATABASE()='foodai_staging' AND @@port=3306
 AND @fc01_expected_endpoint='127.0.0.1:3306/foodai_staging'
 AND @@server_uuid=@fc01_expected_uuid AND @@hostname=@fc01_expected_hostname
 AND CURRENT_USER()=@fc01_expected_principal
 AND @fc01_permit_sha256 REGEXP '^[0-9a-f]{64}$' AND @fc01_backup_sha256 REGEXP '^[0-9a-f]{64}$'
 AND @fc01_expected_schema_sha256 REGEXP '^[0-9a-f]{64}$'
 AND @fc01_actual_schema_sha256=@fc01_expected_schema_sha256
 AND @fc01_permit_expires_utc>UTC_TIMESTAMP(3)
 AND @fc01_permit_expires_utc<=UTC_TIMESTAMP(3)+INTERVAL 24 HOUR
 AND VERSION() NOT LIKE '%MariaDB%'
 AND (CAST(SUBSTRING_INDEX(VERSION(),'.',1) AS UNSIGNED)>8 OR
  (CAST(SUBSTRING_INDEX(VERSION(),'.',1) AS UNSIGNED)=8 AND
   (CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(VERSION(),'.',2),'.',-1) AS UNSIGNED)>0 OR
    CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(VERSION(),'.',3),'.',-1) AS UNSIGNED)>=16)))
 AND (SELECT COUNT(*) FROM _phase1_scope)=1
 AND EXISTS(SELECT 1 FROM _phase1_scope WHERE owner=@fc01_expected_owner)
 AND EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND engine='InnoDB')
 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND column_name IN ('chain_id','chain_registry_sha256','price_channel','price_scope','source_policy_sha256'))=5
 AND NOT EXISTS(SELECT 1 FROM ingredient_reference_prices WHERE chain_id IS NOT NULL OR chain_registry_sha256 IS NOT NULL OR price_channel IS NOT NULL OR price_scope IS NOT NULL OR source_policy_sha256 IS NOT NULL)
 AND EXISTS(SELECT 1 FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND table_name='ingredient_reference_prices' AND constraint_name='chk_fc01_chain_scope' AND enforced='YES')
 AND (SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name IN ('idx_fc01_chain_price_lookup','idx_fc01_chain_coverage'))=2
,FALSE);
SET @fc01_ddl=IF(@fc01_guard,'ALTER TABLE ingredient_reference_prices DROP CHECK chk_fc01_chain_scope,
 DROP INDEX idx_fc01_chain_price_lookup,
 DROP INDEX idx_fc01_chain_coverage,
 DROP COLUMN chain_id,
 DROP COLUMN chain_registry_sha256,
 DROP COLUMN price_channel,
 DROP COLUMN price_scope,
 DROP COLUMN source_policy_sha256','SELECT JSON_EXTRACT(''FC01_MIGRATION_REJECTED'',''$'')');
PREPARE fc01_statement FROM @fc01_ddl;
EXECUTE fc01_statement;
DEALLOCATE PREPARE fc01_statement;
