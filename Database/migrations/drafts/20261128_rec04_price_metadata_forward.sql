-- PREPARED ONLY. Separate Owner permit/backup required; TCP 127.0.0.1:3306/foodai_staging.
-- Drain runtime. MySQL DDL implicitly commits. Stop on error, never mysql --force.
-- Same-connection independent inputs: @rec04_expected_uuid, @rec04_expected_hostname,
-- @rec04_expected_owner, @rec04_expected_principal, @rec04_permit_sha256,
-- @rec04_backup_sha256, @rec04_permit_expires_utc. Never derive expected from actual.
SET @rec04_guard=FALSE;
SET @rec04_ddl=NULL;
SET @rec04_guard=COALESCE(DATABASE()='foodai_staging' AND @@port=3306
 AND @@server_uuid=@rec04_expected_uuid AND @@hostname=@rec04_expected_hostname
 AND CURRENT_USER()=@rec04_expected_principal
 AND @rec04_permit_sha256 REGEXP '^[0-9a-f]{64}$' AND @rec04_backup_sha256 REGEXP '^[0-9a-f]{64}$'
 AND @rec04_permit_expires_utc>UTC_TIMESTAMP(3)
 AND @rec04_permit_expires_utc<=UTC_TIMESTAMP(3)+INTERVAL 24 HOUR
 AND VERSION() NOT LIKE '%MariaDB%'
 AND (CAST(SUBSTRING_INDEX(VERSION(),'.',1) AS UNSIGNED)>8 OR
      (CAST(SUBSTRING_INDEX(VERSION(),'.',1) AS UNSIGNED)=8 AND
       (CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(VERSION(),'.',2),'.',-1) AS UNSIGNED)>0 OR
        CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(VERSION(),'.',3),'.',-1) AS UNSIGNED)>=16)))
 AND (SELECT COUNT(*) FROM _phase1_scope)=1
 AND EXISTS(SELECT 1 FROM _phase1_scope WHERE owner=@rec04_expected_owner)
 AND (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices'
      AND column_name IN ('cost_basis','amount_upper','valid_until','price_conditions'))=0
 AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND index_name='idx_rec04_price_lookup')
 AND EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' AND engine='InnoDB'),FALSE);
SET @rec04_has_lookup=EXISTS(SELECT 1 FROM
 (SELECT index_name,GROUP_CONCAT(column_name ORDER BY seq_in_index) AS cols FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='ingredient_reference_prices' GROUP BY index_name HAVING SUM(sub_part IS NOT NULL)=0) AS existing_indexes
 WHERE cols='ingredient_id,region_code,observed_at,id');
SET @rec04_ddl=IF(@rec04_guard,CONCAT('ALTER TABLE ingredient_reference_prices',
 ' ADD COLUMN cost_basis VARCHAR(32) NULL,',
 ' ADD COLUMN amount_upper DECIMAL(18,6) NULL,',
 ' ADD COLUMN valid_until DATETIME(3) NULL,',
 ' ADD COLUMN price_conditions VARCHAR(32) NULL,',
 ' ADD CONSTRAINT chk_rec04_basis CHECK(cost_basis IS NULL OR cost_basis IN (''PURCHASE_MASS_ESTIMATE'',''EDIBLE_MASS_REFERENCE'',''LEGACY_UNSPECIFIED'')),',
 ' ADD CONSTRAINT chk_rec04_upper CHECK(amount_upper IS NULL OR amount_upper>=amount),',
 ' ADD CONSTRAINT chk_rec04_expiry CHECK(valid_until IS NULL OR valid_until>observed_at),',
 ' ADD CONSTRAINT chk_rec04_conditions CHECK((cost_basis IS NULL OR price_conditions IS NOT NULL) AND (price_conditions IS NULL OR price_conditions IN (''REGULAR_RETAIL'',''UNCONDITIONAL_PROMOTION'',''CONDITIONAL_PRICE'')))',
 IF(@rec04_has_lookup,'',', ADD INDEX idx_rec04_price_lookup(ingredient_id,region_code,observed_at,id)')),
 'SELECT JSON_EXTRACT(''REC04_GUARD_REJECTED'',''$'')');
-- Failed guard never selects DDL, even if an unsafe client were configured to continue.
PREPARE rec04_statement FROM @rec04_ddl;
EXECUTE rec04_statement;
DEALLOCATE PREPARE rec04_statement;
