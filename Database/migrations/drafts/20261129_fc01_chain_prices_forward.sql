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
 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND column_name IN ('chain_id','chain_registry_sha256','price_channel','price_scope','source_policy_sha256'))=0
 AND (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND table_name='ingredient_reference_prices' AND constraint_name IN ('chk_rec04_basis','chk_rec04_upper','chk_rec04_expiry','chk_rec04_conditions') AND enforced='YES')=4
 AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name IN ('idx_fc01_chain_price_lookup','idx_fc01_chain_coverage'))
,FALSE);
SET @fc01_ddl=IF(@fc01_guard,'ALTER TABLE ingredient_reference_prices ADD COLUMN chain_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN chain_registry_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN price_channel VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN price_scope JSON NULL,
 ADD COLUMN source_policy_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD CONSTRAINT chk_fc01_chain_scope CHECK ((chain_id IS NULL AND chain_registry_sha256 IS NULL AND price_channel IS NULL AND price_scope IS NULL AND source_policy_sha256 IS NULL) OR (chain_id IS NOT NULL AND chain_registry_sha256 IS NOT NULL AND price_channel IS NOT NULL AND price_scope IS NOT NULL AND source_policy_sha256 IS NOT NULL AND chain_id REGEXP ''^[A-Za-z0-9][A-Za-z0-9._-]{0,79}$'' AND chain_registry_sha256 REGEXP ''^[0-9a-f]{64}$'' AND source_policy_sha256 REGEXP ''^[0-9a-f]{64}$'' AND price_channel IN (''RETAIL'',''ONLINE'') AND cost_basis IS NOT NULL AND cost_basis IN (''PURCHASE_MASS_ESTIMATE'',''EDIBLE_MASS_REFERENCE'') AND amount_upper IS NOT NULL AND amount_upper>=amount AND price_conditions IS NOT NULL AND price_conditions IN (''REGULAR_RETAIL'',''UNCONDITIONAL_PROMOTION'') AND (price_conditions<>''UNCONDITIONAL_PROMOTION'' OR valid_until IS NOT NULL) AND JSON_TYPE(price_scope)=''OBJECT'' AND JSON_CONTAINS_PATH(price_scope,''all'',''$.type'',''$.region'',''$.channel'',''$.observationScope'',''$.originBranchRef'',''$.evidenceUrl'',''$.evidenceSha256'',''$.basisOfUse'',''$.branchApplicability'',''$.priceUniformity'')=1 AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.type''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.region''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.channel''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.observationScope''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.evidenceUrl''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.evidenceSha256''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.basisOfUse''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.branchApplicability''))=''STRING'' AND JSON_TYPE(JSON_EXTRACT(price_scope,''$.priceUniformity''))=''STRING'' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.type''))=''CHAIN_REFERENCE'' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.region''))=region_code AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.region''))=''DN_PILOT'' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.channel''))=price_channel AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.observationScope'')) IN (''CHAIN_PUBLICATION'',''REGIONAL_PUBLICATION'',''BRANCH_PUBLICATION'',''ONLINE_STOREFRONT'') AND (JSON_TYPE(JSON_EXTRACT(price_scope,''$.originBranchRef''))=''NULL'' OR (JSON_TYPE(JSON_EXTRACT(price_scope,''$.originBranchRef''))=''STRING'' AND CHAR_LENGTH(JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.originBranchRef''))) BETWEEN 1 AND 200)) AND (JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.observationScope''))<>''BRANCH_PUBLICATION'' OR JSON_TYPE(JSON_EXTRACT(price_scope,''$.originBranchRef''))=''STRING'') AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.evidenceUrl'')) REGEXP ''^https://'' AND CHAR_LENGTH(JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.evidenceUrl''))) BETWEEN 9 AND 2048 AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.evidenceSha256'')) REGEXP ''^[0-9a-f]{64}$'' AND CHAR_LENGTH(TRIM(JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.basisOfUse'')))) BETWEEN 1 AND 2000 AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.branchApplicability''))=''UNVERIFIED'' AND JSON_UNQUOTE(JSON_EXTRACT(price_scope,''$.priceUniformity''))=''NOT_ASSERTED'')),
 ADD INDEX idx_fc01_chain_price_lookup(ingredient_id,chain_id,region_code,price_channel,observed_at,id),
 ADD INDEX idx_fc01_chain_coverage(chain_id,region_code,price_channel,observed_at,id)','SELECT JSON_EXTRACT(''FC01_MIGRATION_REJECTED'',''$'')');
PREPARE fc01_statement FROM @fc01_ddl;
EXECUTE fc01_statement;
DEALLOCATE PREPARE fc01_statement;
