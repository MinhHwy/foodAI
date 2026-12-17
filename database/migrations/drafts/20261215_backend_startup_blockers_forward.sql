-- DRAFT ONLY: NOT RUN. Requires separate owner approval + verified backup + maintenance window.
-- Purpose: unblock `spring.jpa.hibernate.ddl-auto=validate` on an EXISTING `foodai`
--          database whose schema predates the current entity model.
-- Evidence (file-only audit, 2026-12-15):
--   * diary_items.nutrition_snapshot: EXISTS in live schema (JSON column).
--   * foods.nutrition_status: EXISTS in live schema (enum column).
--   * user_profiles.onboarding_completed_at: MISSING from live schema.
--   * user_allergies table: MISSING from live schema.
--   * user_dietary_preferences table: MISSING from live schema.
--   * discovery_pois table: MISSING from live schema.
--   * discovery_poi_assessments table: MISSING from live schema.
--
-- SAFETY CONTRACT:
--   * Additive/nullable only. No UPDATE/DELETE. No backfill.
--   * ALTER TABLE implicitly commits in MySQL: do NOT rely on transaction ROLLBACK.
--   * Run ONCE, in order, via a deployment ledger. Never re-import consolidated SQL.
--   * Stop writers first. Verify a restorable backup on an ISOLATED instance first.
--   * This file contains ONLY verified missing schema objects.
--
-- PRECONDITIONS (owner performs interactively; never paste secrets into an agent shell):
--   1. mysqldump --single-transaction --routines --triggers foodai > backup-YYYYMMDD-HHMMSS.sql
--      then restore it on an isolated MySQL instance and checksum-compare row counts.
--   2. Run 0_preflight SELECTs below and attach the output to the ledger entry.
--   3. Confirm MySQL server is 8.0.x (JSON type + information_schema checks require it).
--
-- ============================================================
-- 0. PREFLIGHT (read-only; safe to run anytime; no writes)
-- ============================================================
SELECT DATABASE() AS selected_db, VERSION() AS mysql_version;

SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_completed_at')
    OR TABLE_NAME IN ('user_allergies', 'user_dietary_preferences')
    OR TABLE_NAME IN ('discovery_pois', 'discovery_poi_assessments'))
ORDER BY TABLE_NAME, COLUMN_NAME;

-- Which user_profiles columns does the entity expect?
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_profiles'
ORDER BY ORDINAL_POSITION;

-- ============================================================
-- 1. FORWARD (run ONLY the statements the preflight proves missing)
-- ============================================================

-- 1a. user_profiles.onboarding_completed_at (nullable datetime)
--     Mirrors UserProfile.java.
ALTER TABLE user_profiles
  ADD COLUMN onboarding_completed_at datetime NULL;

-- 1b. UserAllergy table (JPA has it, live schema does not exist)
CREATE TABLE IF NOT EXISTS user_allergies (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    allergen_key        VARCHAR(64)     NOT NULL,
    allergen_label      VARCHAR(120)    NOT NULL,
    created_at          DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id)
);

-- 1c. UserDietaryPreference table (JPA has it, live schema does not exist)
CREATE TABLE IF NOT EXISTS user_dietary_preferences (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    preference_key      VARCHAR(64)     NOT NULL,
    preference_label    VARCHAR(120)    NOT NULL,
    created_at          DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id)
);

-- 1d. Discovery POI tables
CREATE TABLE IF NOT EXISTS discovery_pois (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    overture_id         VARCHAR(100)    NOT NULL,
    name                VARCHAR(255)    NOT NULL,
    name_folded         VARCHAR(255)    NOT NULL,
    raw_categories      JSON            NOT NULL,
    address             VARCHAR(500)    NOT NULL,
    area_label          VARCHAR(200)    NOT NULL,
    latitude            DECIMAL(10,7)   NOT NULL,
    longitude           DECIMAL(10,7)   NOT NULL,
    source_confidence   DECIMAL(5,4)    NOT NULL,
    source_version      INT             NOT NULL,
    source_attribution  JSON            NOT NULL,
    website_url         VARCHAR(2048)   NOT NULL,
    phone               VARCHAR(50)     NOT NULL,
    source_raw          JSON            NOT NULL,
    ingested_at         DATETIME(3)     NOT NULL,
    updated_at          DATETIME(3)     NOT NULL,
    PRIMARY KEY (id)
);

-- 1e. Discovery POI Assessments table
CREATE TABLE IF NOT EXISTS discovery_poi_assessments (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    policy_version      VARCHAR(20)     NOT NULL,
    assessed_at         DATETIME(3)     NOT NULL,
    reasons             JSON            NOT NULL,
    soft_flags          JSON            NULL,
    hold_reasons        JSON            NULL,
    review_priority     TINYINT         NOT NULL,
    PRIMARY KEY (id)
);

-- ============================================================
-- 2. POST-CHECKS (read-only; then start backend with ddl-auto=validate)
-- ============================================================
SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND ((TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_completed_at')
    OR TABLE_NAME IN ('user_allergies', 'user_dietary_preferences')
    OR TABLE_NAME IN ('discovery_pois', 'discovery_poi_assessments'))
ORDER BY TABLE_NAME, COLUMN_NAME;

-- Expected: onboarding_completed_at present; user_allergies present; user_dietary_preferences present;
--            discovery_pois present; discovery_poi_assessments present.
-- If Hibernate validate still fails, copy the FULL error and extend the migration.
