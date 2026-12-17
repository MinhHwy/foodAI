-- DISCOVERY-POI-INTEGRATION-01 · Forward Migration
-- Tables: discovery_pois, discovery_poi_assessments
-- Requires: foodai_staging backup (AES256) + Owner authorization before execution
-- ddl-auto=validate must pass after migration

CREATE TABLE IF NOT EXISTS discovery_pois (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    overture_id         VARCHAR(100)    NOT NULL,
    provider_id         VARCHAR(40)     NOT NULL DEFAULT 'overture-dn',
    name                VARCHAR(255)    NOT NULL,
    name_folded         VARCHAR(255)    NOT NULL COMMENT 'NFD + casefold + d→d, for search',
    canonical_category  ENUM('RESTAURANT','CAFE','FAST_FOOD','FOOD_COURT',
                             'NOODLE_SHOP','RICE_SHOP','STREET_FOOD','GROCERY_MARKET')
                        NOT NULL,
    raw_categories      JSON            NOT NULL,
    address             VARCHAR(500)    NULL,
    area_label          VARCHAR(200)    NULL,
    latitude            DECIMAL(10,7)   NOT NULL,
    longitude           DECIMAL(10,7)   NOT NULL,
    source_confidence   DECIMAL(5,4)    NULL,
    source_version      INT             NULL,
    source_attribution  JSON            NOT NULL COMMENT 'Full attribution with per-source license refs',
    website_url         VARCHAR(2048)   NULL COMMENT 'Sanitized HTTP(S) only; raw in source_raw',
    phone               VARCHAR(50)     NULL,
    operational_status  ENUM('UNKNOWN','OPEN','TEMPORARILY_CLOSED','PERMANENTLY_CLOSED')
                        NOT NULL DEFAULT 'UNKNOWN',
    menu_evidence       ENUM('NONE')    NOT NULL DEFAULT 'NONE',
    source_raw          JSON            NULL COMMENT 'Original Overture record for audit',
    ingested_at         DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at          DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_overture_id (overture_id),
    INDEX idx_category (canonical_category),
    INDEX idx_name_folded (name_folded(100)),
    INDEX idx_geo (latitude, longitude)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS discovery_poi_assessments (
    id                  BIGINT          AUTO_INCREMENT PRIMARY KEY,
    poi_id              BIGINT          NOT NULL,
    policy_version      VARCHAR(20)     NOT NULL,
    assessed_at         DATETIME(3)     NOT NULL,
    tier                ENUM('SOURCE_BACKED','VERIFIED','REJECTED') NULL,
    assessment_state    ENUM('PENDING','ASSESSED','HOLD') NOT NULL DEFAULT 'PENDING',
    reasons             JSON            NOT NULL,
    soft_flags          JSON            NULL,
    hold_reasons        JSON            NULL,
    review_priority     TINYINT         NULL,
    FOREIGN KEY (poi_id) REFERENCES discovery_pois(id) ON DELETE CASCADE,
    INDEX idx_poi_tier (poi_id, tier),
    INDEX idx_state_priority (assessment_state, review_priority)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
