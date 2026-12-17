-- PREPARED ONLY. No authorization to apply to staging or production.
-- MySQL8/InnoDB; DDL commits implicitly. Back up and record each completed DDL.
-- A DBA must bind these session variables from independently verified identity:
-- @data_algorithm_01_expected_uuid, @data_algorithm_01_expected_owner.
-- Runtime identity/grants/backup approval and this file hash are separate gates.
-- Run once via mysql client (DELIMITER supported), not as an unguarded JDBC batch.

DELIMITER $$
CREATE PROCEDURE data_algorithm_01_support_preflight()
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
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE()
               AND table_name IN ('admin_request_receipts','admin_catalog_metadata','admin_catalog_metadata_history')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Support tables exist; verify migration ledger/hash before no-op or recovery';
    END IF;
END$$
DELIMITER ;
CALL data_algorithm_01_support_preflight();
DROP PROCEDURE data_algorithm_01_support_preflight;

CREATE TABLE admin_request_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NOT NULL,
    method VARCHAR(6) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    canonical_path_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    status VARCHAR(12) NOT NULL,
    http_status SMALLINT NULL,
    response_json JSON NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    CONSTRAINT uq_da01_receipt UNIQUE(actor_id, method, canonical_path_hash, idempotency_key),
    INDEX idx_da01_receipt_expiry(expires_at),
    CONSTRAINT fk_da01_receipt_actor FOREIGN KEY(actor_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_da01_receipt_method CHECK(method IN ('POST','PATCH','DELETE')),
    CONSTRAINT chk_da01_receipt_status CHECK(status IN ('PENDING','COMPLETED')),
    CONSTRAINT chk_da01_receipt_ttl CHECK(expires_at > created_at),
    CONSTRAINT chk_da01_receipt_result CHECK(
        (status='PENDING' AND http_status IS NULL AND response_json IS NULL) OR
        (status='COMPLETED' AND http_status BETWEEN 200 AND 299 AND response_json IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin_catalog_metadata (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    resource_type VARCHAR(24) NOT NULL,
    resource_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    metadata_json JSON NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT uq_da01_metadata UNIQUE(resource_type, resource_id),
    CONSTRAINT chk_da01_metadata_resource CHECK(resource_type IN ('foods','recipes','ingredients','nutrition','prices','users')),
    CONSTRAINT chk_da01_metadata_id CHECK(resource_id > 0 AND revision > 0),
    CONSTRAINT chk_da01_metadata_object CHECK(JSON_TYPE(metadata_json)='OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin_catalog_metadata_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    resource_type VARCHAR(24) NOT NULL,
    resource_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    metadata_json JSON NOT NULL,
    actor_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT uq_da01_history UNIQUE(resource_type, resource_id, revision),
    INDEX idx_da01_history_created(created_at, id),
    CONSTRAINT fk_da01_history_actor FOREIGN KEY(actor_id) REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_da01_history_resource CHECK(resource_type IN ('foods','recipes','ingredients','nutrition','prices')),
    CONSTRAINT chk_da01_history_id CHECK(resource_id > 0 AND revision > 0),
    CONSTRAINT chk_da01_history_object CHECK(JSON_TYPE(metadata_json)='OBJECT')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DELIMITER $$
CREATE TRIGGER da01_history_no_update BEFORE UPDATE ON admin_catalog_metadata_history
FOR EACH ROW BEGIN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Catalog history is append-only'; END$$
CREATE TRIGGER da01_history_no_delete BEFORE DELETE ON admin_catalog_metadata_history
FOR EACH ROW BEGIN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Catalog history is append-only'; END$$
CREATE TRIGGER da01_audit_no_update BEFORE UPDATE ON audit_logs
FOR EACH ROW BEGIN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Audit history is append-only'; END$$
CREATE TRIGGER da01_audit_no_delete BEFORE DELETE ON audit_logs
FOR EACH ROW BEGIN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Audit history is append-only'; END$$
DELIMITER ;

-- DBA follow-up (not executable grants with guessed account names): API role
-- SELECT/INSERT on audit/history only; revoke UPDATE/DELETE and all DROP/ALTER.
-- MySQL TRUNCATE requires DROP privilege; there is no TRUNCATE trigger.
-- Metadata resource parents must be verified by service under transaction locks.
-- Runtime must remain disabled until schema/privilege checks and separate opt-in.
