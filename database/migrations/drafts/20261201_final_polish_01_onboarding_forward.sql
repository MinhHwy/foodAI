-- FINAL-POLISH-01 (Track B / P4): Idempotent forward migration for Onboarding, Allergies & Dietary Preferences.
-- Reuses user_profiles and user_settings (keeps user_settings.dietary_notes for free-form notes).
-- Preserves existing user data; backfills existing configured profiles to onboarding_status = 'COMPLETED'
-- WITHOUT inferring allergy_declaration_status = 'NONE_DECLARED' (stays 'UNDECLARED').

SET @db_name = DATABASE();

-- 1. user_profiles.onboarding_status
SET @has_col = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_status'
);
SET @sql = IF(@has_col = 0,
    "ALTER TABLE user_profiles ADD COLUMN onboarding_status ENUM('NOT_STARTED','SKIPPED','COMPLETED') NOT NULL DEFAULT 'NOT_STARTED' AFTER avatar_url",
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. user_profiles.onboarding_completed_at
SET @has_col = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_completed_at'
);
SET @sql = IF(@has_col = 0,
    'ALTER TABLE user_profiles ADD COLUMN onboarding_completed_at DATETIME(3) NULL DEFAULT NULL AFTER onboarding_status',
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. user_profiles.age_group
SET @has_col = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'age_group'
);
SET @sql = IF(@has_col = 0,
    "ALTER TABLE user_profiles ADD COLUMN age_group ENUM('UNSPECIFIED','CHILD','TEEN','ADULT','SENIOR') NOT NULL DEFAULT 'UNSPECIFIED' AFTER onboarding_completed_at",
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4. user_profiles.allergy_declaration_status
SET @has_col = (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'allergy_declaration_status'
);
SET @sql = IF(@has_col = 0,
    "ALTER TABLE user_profiles ADD COLUMN allergy_declaration_status ENUM('UNDECLARED','NONE_DECLARED','HAS_ALLERGIES') NOT NULL DEFAULT 'UNDECLARED' AFTER age_group",
    'SELECT 1'
);
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 5. Backfill existing configured profiles to COMPLETED (never infer NONE_DECLARED)
UPDATE user_profiles up
LEFT JOIN (
    SELECT DISTINCT user_id FROM user_goals
) ug ON ug.user_id = up.user_id
SET up.onboarding_status = 'COMPLETED',
    up.onboarding_completed_at = COALESCE(up.onboarding_completed_at, up.updated_at, UTC_TIMESTAMP(3))
WHERE up.onboarding_status = 'NOT_STARTED'
  AND (
      up.age_years IS NOT NULL
      OR up.height_cm IS NOT NULL
      OR up.current_weight_kg IS NOT NULL
      OR up.activity_level IS NOT NULL
      OR ug.user_id IS NOT NULL
  );

-- 6. Relational table: user_allergies
CREATE TABLE IF NOT EXISTS user_allergies (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    allergen_key VARCHAR(64) NOT NULL,
    allergen_label VARCHAR(120) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_user_allergies_user_key (user_id, allergen_key),
    KEY idx_user_allergies_user (user_id),
    CONSTRAINT fk_user_allergies_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 7. Relational table: user_dietary_preferences
CREATE TABLE IF NOT EXISTS user_dietary_preferences (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    preference_key VARCHAR(64) NOT NULL,
    preference_label VARCHAR(120) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_user_dietary_preferences_user_key (user_id, preference_key),
    KEY idx_user_dietary_preferences_user (user_id),
    CONSTRAINT fk_user_dietary_preferences_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
