-- PREPARED ONLY. First disable Admin mutations and stop readers of new metadata.
-- Rollback is non-destructive by default. Never delete audit/history or active
-- receipt rows to roll back code. If support data exists, keep additive schema.
-- Only an independently authorized DBA may remove empty support tables.
-- MySQL DDL commits implicitly; verify identity/backup/ledger before each step.
DELIMITER $$
CREATE PROCEDURE data_algorithm_01_support_empty_rollback()
BEGIN
    IF DATABASE() IS NULL OR DATABASE() <> 'foodai_staging'
       OR @data_algorithm_01_expected_uuid IS NULL
       OR @data_algorithm_01_expected_owner IS NULL
       OR @@server_uuid <> @data_algorithm_01_expected_uuid THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'DATA_ALGORITHM_01 identity not verified';
    END IF;
    IF (SELECT COUNT(*) FROM _phase1_scope WHERE owner = @data_algorithm_01_expected_owner) <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'DATA_ALGORITHM_01 owner not verified';
    END IF;
    IF @data_algorithm_01_authorize_empty_drop IS NULL OR @data_algorithm_01_authorize_empty_drop <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Empty schema removal needs explicit DBA authorization';
    END IF;
    IF EXISTS (SELECT 1 FROM admin_request_receipts LIMIT 1)
       OR EXISTS (SELECT 1 FROM admin_catalog_metadata LIMIT 1)
       OR EXISTS (SELECT 1 FROM admin_catalog_metadata_history LIMIT 1) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Retain support schema: data/history/receipts exist';
    END IF;
    DROP TABLE admin_catalog_metadata_history;
    DROP TABLE admin_catalog_metadata;
    DROP TABLE admin_request_receipts;
    -- Audit append-only triggers intentionally remain, preserving existing logs.
END$$
DELIMITER ;
CALL data_algorithm_01_support_empty_rollback();
DROP PROCEDURE data_algorithm_01_support_empty_rollback;
