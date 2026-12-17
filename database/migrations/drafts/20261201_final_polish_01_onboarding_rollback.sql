-- FINAL-POLISH-01 (Track B / P4): Idempotent rollback migration for Onboarding, Allergies & Dietary Preferences.

DROP TABLE IF EXISTS user_dietary_preferences;
DROP TABLE IF EXISTS user_allergies;

SET @db_name = DATABASE();

SET @has_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'allergy_declaration_status');
SET @sql = IF(@has_col > 0, 'ALTER TABLE user_profiles DROP COLUMN allergy_declaration_status', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'age_group');
SET @sql = IF(@has_col > 0, 'ALTER TABLE user_profiles DROP COLUMN age_group', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_completed_at');
SET @sql = IF(@has_col > 0, 'ALTER TABLE user_profiles DROP COLUMN onboarding_completed_at', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_col = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = @db_name AND TABLE_NAME = 'user_profiles' AND COLUMN_NAME = 'onboarding_status');
SET @sql = IF(@has_col > 0, 'ALTER TABLE user_profiles DROP COLUMN onboarding_status', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
