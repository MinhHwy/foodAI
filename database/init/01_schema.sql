-- ============================================================================
-- FOODAI CLEAN PRODUCTION SCHEMA INITIALIZATION (27 TABLES, ZERO USER DATA)
-- Engine: MySQL 8.0+ (InnoDB, utf8mb4_0900_ai_ci, enforced CHECK constraints)
-- Compatible with Spring Boot 4.1.2 (spring.jpa.hibernate.ddl-auto=validate)
-- Hard-denies execution against protected historical schemas (foodai, foodai_staging).
-- ============================================================================
SET NAMES utf8mb4;
SELECT IF((DATABASE() IS NOT NULL AND DATABASE() NOT IN ('foodai', 'foodai_staging')), 'clean_init_target_db ok', (SELECT 1 UNION ALL SELECT 2)) AS target_db_guard;
SET FOREIGN_KEY_CHECKS = 0;

-- Table: audit_logs
CREATE TABLE `audit_logs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `actor_user_id` bigint DEFAULT NULL,
  `actor_email` varchar(190) DEFAULT NULL COMMENT 'Optional audit snapshot; do not use as login identity',
  `action_code` varchar(100) NOT NULL,
  `object_type` varchar(80) DEFAULT NULL,
  `object_id` bigint DEFAULT NULL,
  `outcome` enum('SUCCESS','FAILURE') NOT NULL DEFAULT 'SUCCESS',
  `details_json` json DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_audit_actor_created` (`actor_user_id`,`created_at`),
  KEY `idx_audit_action_created` (`action_code`,`created_at`),
  CONSTRAINT `fk_audit_logs_actor` FOREIGN KEY (`actor_user_id`) REFERENCES `users` (`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: auth_codes
CREATE TABLE `auth_codes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `code_hash` char(64) NOT NULL COMMENT 'Store a hash of verification/reset code, not raw code',
  `purpose` enum('VERIFY_EMAIL','RESET_PASSWORD') NOT NULL,
  `attempts` smallint unsigned NOT NULL DEFAULT '0',
  `expires_at` datetime(3) NOT NULL,
  `consumed_at` datetime(3) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_auth_user_purpose_expiry` (`user_id`,`purpose`,`expires_at`),
  CONSTRAINT `fk_auth_codes_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_auth_attempts` CHECK ((`attempts` <= 10)),
  CONSTRAINT `chk_auth_expiration` CHECK ((`expires_at` > `created_at`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: diary_items
CREATE TABLE `diary_items` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `meal_id` bigint NOT NULL,
  `food_id` bigint DEFAULT NULL,
  `variant_id` bigint DEFAULT NULL,
  `recognition_item_id` bigint DEFAULT NULL,
  `food_name_snapshot` varchar(200) NOT NULL,
  `serving_label_snapshot` varchar(80) DEFAULT NULL,
  `portion_multiplier` decimal(9,3) DEFAULT NULL,
  `consumed_grams` decimal(9,2) DEFAULT NULL,
  `calories_kcal` decimal(10,2) DEFAULT NULL,
  `protein_g` decimal(10,2) DEFAULT NULL,
  `carbs_g` decimal(10,2) DEFAULT NULL,
  `fat_g` decimal(10,2) DEFAULT NULL,
  `nutrition_snapshot` json DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_diary_items_meal` (`meal_id`),
  KEY `idx_diary_items_food` (`food_id`),
  KEY `idx_diary_items_recognition_item` (`recognition_item_id`),
  KEY `idx_diary_items_variant` (`variant_id`,`food_id`),
  CONSTRAINT `fk_diary_items_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_diary_items_meal` FOREIGN KEY (`meal_id`) REFERENCES `diary_meals` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_diary_items_recognition_item` FOREIGN KEY (`recognition_item_id`) REFERENCES `recognition_items` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_diary_items_variant` FOREIGN KEY (`variant_id`, `food_id`) REFERENCES `food_variants` (`id`, `food_id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_diary_items_calories` CHECK ((`calories_kcal` >= 0)),
  CONSTRAINT `chk_diary_items_carbs` CHECK ((`carbs_g` >= 0)),
  CONSTRAINT `chk_diary_items_fat` CHECK ((`fat_g` >= 0)),
  CONSTRAINT `chk_diary_items_grams` CHECK (((`consumed_grams` is null) or (`consumed_grams` > 0))),
  CONSTRAINT `chk_diary_items_portion` CHECK ((`portion_multiplier` > 0)),
  CONSTRAINT `chk_diary_items_protein` CHECK ((`protein_g` >= 0)),
  CONSTRAINT `chk_diary_nutrition_complete` CHECK ((((`calories_kcal` is null) and (`protein_g` is null) and (`carbs_g` is null) and (`fat_g` is null)) or ((`calories_kcal` is not null) and (`protein_g` is not null) and (`carbs_g` is not null) and (`fat_g` is not null) and (`consumed_grams` is not null) and (`consumed_grams` > 0))))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: diary_meals
CREATE TABLE `diary_meals` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `meal_type` enum('BREAKFAST','LUNCH','DINNER','SNACK') NOT NULL,
  `eaten_at_utc` datetime(3) NOT NULL,
  `local_meal_date` date NOT NULL COMMENT 'Computed by backend using the user timezone',
  `source_type` enum('MANUAL','RECOGNITION','RECOMMENDATION') NOT NULL DEFAULT 'MANUAL',
  `notes` varchar(500) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_diary_meals_user_date` (`user_id`,`local_meal_date`,`meal_type`),
  KEY `idx_diary_meals_user_time` (`user_id`,`eaten_at_utc`),
  CONSTRAINT `fk_diary_meals_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: discovery_poi_assessments
CREATE TABLE `discovery_poi_assessments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `poi_id` bigint NOT NULL,
  `policy_version` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `assessed_at` datetime(3) NOT NULL,
  `tier` enum('SOURCE_BACKED','VERIFIED','REJECTED') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `assessment_state` enum('PENDING','ASSESSED','HOLD') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'PENDING',
  `reasons` json NOT NULL,
  `soft_flags` json DEFAULT NULL,
  `hold_reasons` json DEFAULT NULL,
  `review_priority` tinyint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_poi_tier` (`poi_id`,`tier`),
  KEY `idx_state_priority` (`assessment_state`,`review_priority`),
  CONSTRAINT `discovery_poi_assessments_ibfk_1` FOREIGN KEY (`poi_id`) REFERENCES `discovery_pois` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Table: discovery_pois
CREATE TABLE `discovery_pois` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `overture_id` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `provider_id` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'overture-dn',
  `name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `name_folded` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'NFD + casefold + d???d, for search',
  `canonical_category` enum('RESTAURANT','CAFE','FAST_FOOD','FOOD_COURT','NOODLE_SHOP','RICE_SHOP','STREET_FOOD','GROCERY_MARKET') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
  `raw_categories` json NOT NULL,
  `address` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `area_label` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `latitude` decimal(10,7) NOT NULL,
  `longitude` decimal(10,7) NOT NULL,
  `source_confidence` decimal(5,4) DEFAULT NULL,
  `source_version` int DEFAULT NULL,
  `source_attribution` json NOT NULL COMMENT 'Full attribution with per-source license refs',
  `website_url` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT 'Sanitized HTTP(S) only; raw in source_raw',
  `phone` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `operational_status` enum('UNKNOWN','OPEN','TEMPORARILY_CLOSED','PERMANENTLY_CLOSED') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'UNKNOWN',
  `menu_evidence` enum('NONE') CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'NONE',
  `source_raw` json DEFAULT NULL COMMENT 'Original Overture record for audit',
  `ingested_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_overture_id` (`overture_id`),
  KEY `idx_category` (`canonical_category`),
  KEY `idx_name_folded` (`name_folded`(100)),
  KEY `idx_geo` (`latitude`,`longitude`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Table: food_aliases
CREATE TABLE `food_aliases` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `food_id` bigint NOT NULL,
  `alias_name` varchar(200) NOT NULL,
  `language_tag` varchar(12) NOT NULL DEFAULT 'vi',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_food_alias_language` (`food_id`,`alias_name`,`language_tag`),
  KEY `idx_food_aliases_search` (`alias_name`),
  CONSTRAINT `fk_food_aliases_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: food_categories
CREATE TABLE `food_categories` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name_vi` varchar(100) NOT NULL,
  `name_en` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_food_categories_name_vi` (`name_vi`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: food_portions
CREATE TABLE `food_portions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `food_id` bigint NOT NULL,
  `variant_id` bigint DEFAULT NULL,
  `scope_variant_id` bigint GENERATED ALWAYS AS (ifnull(`variant_id`,0)) STORED,
  `portion_key` enum('SMALL','MEDIUM','LARGE') NOT NULL,
  `label_vi` varchar(80) NOT NULL,
  `serving_unit` varchar(40) NOT NULL,
  `grams` decimal(9,2) NOT NULL,
  `weight_basis` enum('ESTIMATED_SERVING','MEASURED_REFERENCE','MANUFACTURER_LABEL') NOT NULL,
  `basis_note` varchar(500) DEFAULT NULL,
  `display_order` int NOT NULL DEFAULT '0',
  `is_active` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_food_portions_scope` (`food_id`,`scope_variant_id`,`portion_key`),
  KEY `idx_food_portions_variant` (`variant_id`,`food_id`),
  CONSTRAINT `fk_food_portions_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `fk_food_portions_variant` FOREIGN KEY (`variant_id`, `food_id`) REFERENCES `food_variants` (`id`, `food_id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_food_portions_grams` CHECK (((`grams` > 0) and (`grams` <= 5000)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: food_variants
CREATE TABLE `food_variants` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `food_id` bigint NOT NULL,
  `variant_key` varchar(80) NOT NULL,
  `name_vi` varchar(200) NOT NULL,
  `description` text,
  `aliases_vi` json DEFAULT NULL,
  `ai_variant_keys` json DEFAULT NULL,
  `is_other` tinyint(1) NOT NULL DEFAULT '0',
  `display_order` int NOT NULL DEFAULT '0',
  `is_active` tinyint(1) NOT NULL DEFAULT '1',
  `nutrition_status` enum('PENDING','AVAILABLE') NOT NULL DEFAULT 'PENDING',
  `calories_per_100g_kcal` decimal(8,2) DEFAULT NULL,
  `protein_per_100g_g` decimal(8,2) DEFAULT NULL,
  `carbs_per_100g_g` decimal(8,2) DEFAULT NULL,
  `fat_per_100g_g` decimal(8,2) DEFAULT NULL,
  `data_quality` enum('DEMO_UNVERIFIED','ESTIMATED','VERIFIED') DEFAULT NULL,
  `estimation_method` enum('DIRECT_REFERENCE','RECIPE_CALCULATION','MANUFACTURER_LABEL','LABORATORY') DEFAULT NULL,
  `verification_status` enum('UNVERIFIED','SECONDARY_SOURCE_UNVERIFIED','PRIMARY_SOURCE_VERIFIED') NOT NULL DEFAULT 'UNVERIFIED',
  `nutrition_source` varchar(1000) DEFAULT NULL,
  `nutrition_basis` json DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_food_variants_key` (`food_id`,`variant_key`),
  UNIQUE KEY `uq_food_variants_name` (`food_id`,`name_vi`),
  UNIQUE KEY `uq_food_variants_id_food` (`id`,`food_id`),
  KEY `idx_food_variants_active` (`food_id`,`is_active`,`display_order`),
  CONSTRAINT `fk_food_variants_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `chk_food_variants_nutrition` CHECK ((((`nutrition_status` = _utf8mb4'PENDING') and (`calories_per_100g_kcal` is null) and (`protein_per_100g_g` is null) and (`carbs_per_100g_g` is null) and (`fat_per_100g_g` is null)) or ((`nutrition_status` = _utf8mb4'AVAILABLE') and (`calories_per_100g_kcal` is not null) and (`calories_per_100g_kcal` >= 0) and (`protein_per_100g_g` is not null) and (`protein_per_100g_g` >= 0) and (`carbs_per_100g_g` is not null) and (`carbs_per_100g_g` >= 0) and (`fat_per_100g_g` is not null) and (`fat_per_100g_g` >= 0) and (`nutrition_source` is not null) and (char_length(trim(`nutrition_source`)) > 0) and (`data_quality` is not null) and (`estimation_method` is not null)))),
  CONSTRAINT `chk_food_variants_other_pending` CHECK (((`is_other` = false) or (`nutrition_status` = _utf8mb4'PENDING')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: foods
CREATE TABLE `foods` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `category_id` bigint DEFAULT NULL,
  `name_vi` varchar(200) NOT NULL,
  `name_en` varchar(200) DEFAULT NULL,
  `region_vi` varchar(120) DEFAULT NULL,
  `description` text,
  `ingredients_summary` text,
  `image_url` varchar(1024) DEFAULT NULL,
  `standard_serving_label` varchar(80) NOT NULL DEFAULT '1 phần',
  `nutrition_status` enum('PENDING','AVAILABLE') NOT NULL DEFAULT 'PENDING',
  `catalog_key` varchar(100) DEFAULT NULL,
  `standard_serving_grams` decimal(9,2) DEFAULT NULL COMMENT 'Reference portion; NULL if unknown',
  `calories_per_100g_kcal` decimal(8,2) DEFAULT NULL,
  `protein_per_100g_g` decimal(8,2) DEFAULT NULL,
  `carbs_per_100g_g` decimal(8,2) DEFAULT NULL,
  `fat_per_100g_g` decimal(8,2) DEFAULT NULL,
  `data_quality` enum('DEMO_UNVERIFIED','ESTIMATED','VERIFIED') DEFAULT NULL,
  `catalog_status` enum('DRAFT','PUBLISHED','ARCHIVED') NOT NULL DEFAULT 'DRAFT',
  `nutrition_source` varchar(500) DEFAULT NULL,
  `created_by` bigint DEFAULT NULL,
  `updated_by` bigint DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_foods_catalog_key` (`catalog_key`),
  KEY `idx_foods_name_vi` (`name_vi`),
  KEY `idx_foods_category_status` (`category_id`,`catalog_status`),
  KEY `fk_foods_created_by` (`created_by`),
  KEY `fk_foods_updated_by` (`updated_by`),
  CONSTRAINT `fk_foods_category` FOREIGN KEY (`category_id`) REFERENCES `food_categories` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_foods_created_by` FOREIGN KEY (`created_by`) REFERENCES `users` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_foods_updated_by` FOREIGN KEY (`updated_by`) REFERENCES `users` (`id`) ON DELETE SET NULL,
  CONSTRAINT `chk_foods_calories` CHECK ((`calories_per_100g_kcal` >= 0)),
  CONSTRAINT `chk_foods_carbs` CHECK ((`carbs_per_100g_g` >= 0)),
  CONSTRAINT `chk_foods_fat` CHECK ((`fat_per_100g_g` >= 0)),
  CONSTRAINT `chk_foods_nutrition_status` CHECK ((((`nutrition_status` = _utf8mb4'PENDING') and (`calories_per_100g_kcal` is null) and (`protein_per_100g_g` is null) and (`carbs_per_100g_g` is null) and (`fat_per_100g_g` is null) and (`data_quality` is null)) or ((`nutrition_status` = _utf8mb4'AVAILABLE') and (`calories_per_100g_kcal` is not null) and (`protein_per_100g_g` is not null) and (`carbs_per_100g_g` is not null) and (`fat_per_100g_g` is not null) and (`data_quality` is not null) and (`nutrition_source` is not null) and (char_length(trim(`nutrition_source`)) > 0)))),
  CONSTRAINT `chk_foods_protein` CHECK ((`protein_per_100g_g` >= 0)),
  CONSTRAINT `chk_foods_serving_grams` CHECK (((`standard_serving_grams` is null) or (`standard_serving_grams` > 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: model_food_classes
CREATE TABLE `model_food_classes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `model_version` varchar(100) NOT NULL,
  `class_label` varchar(200) NOT NULL,
  `food_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_model_class_version_label` (`model_version`,`class_label`),
  KEY `idx_model_food_classes_food` (`food_id`),
  CONSTRAINT `fk_model_food_classes_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: recognition_feedback
CREATE TABLE `recognition_feedback` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `recognition_item_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `previous_food_id` bigint DEFAULT NULL,
  `corrected_food_id` bigint DEFAULT NULL,
  `previous_portion_multiplier` decimal(9,3) DEFAULT NULL,
  `corrected_portion_multiplier` decimal(9,3) DEFAULT NULL,
  `correction_note` varchar(500) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_recognition_feedback_item_created` (`recognition_item_id`,`created_at`),
  KEY `idx_recognition_feedback_user` (`user_id`,`created_at`),
  KEY `fk_recognition_feedback_previous_food` (`previous_food_id`),
  KEY `fk_recognition_feedback_corrected_food` (`corrected_food_id`),
  CONSTRAINT `fk_recognition_feedback_corrected_food` FOREIGN KEY (`corrected_food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recognition_feedback_item` FOREIGN KEY (`recognition_item_id`) REFERENCES `recognition_items` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_recognition_feedback_previous_food` FOREIGN KEY (`previous_food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recognition_feedback_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_feedback_corrected_portion` CHECK (((`corrected_portion_multiplier` is null) or (`corrected_portion_multiplier` > 0))),
  CONSTRAINT `chk_feedback_previous_portion` CHECK (((`previous_portion_multiplier` is null) or (`previous_portion_multiplier` > 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: recognition_items
CREATE TABLE `recognition_items` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `session_id` bigint NOT NULL,
  `predicted_food_id` bigint DEFAULT NULL,
  `predicted_label` varchar(200) DEFAULT NULL COMMENT 'Keep raw AI label even if mapping is unavailable',
  `selected_food_id` bigint DEFAULT NULL COMMENT 'Food confirmed/selected by user',
  `confidence_score` decimal(6,5) DEFAULT NULL,
  `bbox_x` decimal(7,6) DEFAULT NULL COMMENT 'Normalized center X; all bbox fields absent or present',
  `bbox_y` decimal(7,6) DEFAULT NULL COMMENT 'Normalized center Y',
  `bbox_width` decimal(7,6) DEFAULT NULL,
  `bbox_height` decimal(7,6) DEFAULT NULL,
  `detection_metadata` json DEFAULT NULL COMMENT 'Optional AI metadata; avoid storing image bytes here',
  `estimated_grams` decimal(9,2) DEFAULT NULL,
  `portion_multiplier` decimal(9,3) DEFAULT NULL COMMENT 'Estimated number of standard servings, if available',
  `portion_method` enum('AI_ESTIMATE','REFERENCE_OBJECT','MANUAL','UNKNOWN') NOT NULL DEFAULT 'UNKNOWN',
  `portion_confidence` decimal(6,5) DEFAULT NULL,
  `explanation` varchar(1000) DEFAULT NULL,
  `item_status` enum('PREDICTED','CONFIRMED','REJECTED') NOT NULL DEFAULT 'PREDICTED',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_recognition_items_session` (`session_id`),
  KEY `idx_recognition_items_predicted_food` (`predicted_food_id`),
  KEY `idx_recognition_items_selected_food` (`selected_food_id`),
  CONSTRAINT `fk_recognition_items_predicted_food` FOREIGN KEY (`predicted_food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recognition_items_selected_food` FOREIGN KEY (`selected_food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recognition_items_session` FOREIGN KEY (`session_id`) REFERENCES `recognition_sessions` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_recognition_bbox_bottom` CHECK (((`bbox_y` is null) or (`bbox_height` is null) or ((`bbox_y` + (`bbox_height` / 2)) <= 1))),
  CONSTRAINT `chk_recognition_bbox_complete` CHECK ((((`bbox_x` is null) and (`bbox_y` is null) and (`bbox_width` is null) and (`bbox_height` is null)) or ((`bbox_x` is not null) and (`bbox_y` is not null) and (`bbox_width` is not null) and (`bbox_height` is not null)))),
  CONSTRAINT `chk_recognition_bbox_height` CHECK (((`bbox_height` is null) or ((`bbox_height` > 0) and (`bbox_height` <= 1)))),
  CONSTRAINT `chk_recognition_bbox_left` CHECK (((`bbox_x` is null) or (`bbox_width` is null) or ((`bbox_x` - (`bbox_width` / 2)) >= 0))),
  CONSTRAINT `chk_recognition_bbox_right` CHECK (((`bbox_x` is null) or (`bbox_width` is null) or ((`bbox_x` + (`bbox_width` / 2)) <= 1))),
  CONSTRAINT `chk_recognition_bbox_top` CHECK (((`bbox_y` is null) or (`bbox_height` is null) or ((`bbox_y` - (`bbox_height` / 2)) >= 0))),
  CONSTRAINT `chk_recognition_bbox_width` CHECK (((`bbox_width` is null) or ((`bbox_width` > 0) and (`bbox_width` <= 1)))),
  CONSTRAINT `chk_recognition_bbox_x` CHECK (((`bbox_x` is null) or (`bbox_x` between 0 and 1))),
  CONSTRAINT `chk_recognition_bbox_y` CHECK (((`bbox_y` is null) or (`bbox_y` between 0 and 1))),
  CONSTRAINT `chk_recognition_confidence` CHECK (((`confidence_score` is null) or (`confidence_score` between 0 and 1))),
  CONSTRAINT `chk_recognition_estimated_grams` CHECK (((`estimated_grams` is null) or (`estimated_grams` > 0))),
  CONSTRAINT `chk_recognition_portion_confidence` CHECK (((`portion_confidence` is null) or (`portion_confidence` between 0 and 1))),
  CONSTRAINT `chk_recognition_portion_multiplier` CHECK (((`portion_multiplier` is null) or (`portion_multiplier` > 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: recognition_sessions
CREATE TABLE `recognition_sessions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `image_url` varchar(1024) NOT NULL COMMENT 'Cloudinary secure URL',
  `cloudinary_public_id` varchar(255) DEFAULT NULL,
  `mime_type` varchar(100) DEFAULT NULL,
  `file_size_bytes` bigint DEFAULT NULL,
  `status` enum('UPLOADED','PROCESSING','COMPLETED','REJECTED','FAILED') NOT NULL DEFAULT 'UPLOADED',
  `rejection_reason` varchar(500) DEFAULT NULL,
  `model_version` varchar(100) DEFAULT NULL,
  `error_code` varchar(100) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `finished_at` datetime(3) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_recognition_sessions_user_created` (`user_id`,`created_at`),
  KEY `idx_recognition_sessions_status_created` (`status`,`created_at`),
  CONSTRAINT `fk_recognition_sessions_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_recognition_file_size` CHECK (((`file_size_bytes` is null) or (`file_size_bytes` between 1 and 10485760))),
  CONSTRAINT `chk_recognition_finished` CHECK (((`finished_at` is null) or (`finished_at` >= `created_at`)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: recommendation_items
CREATE TABLE `recommendation_items` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `run_id` bigint NOT NULL,
  `food_id` bigint DEFAULT NULL,
  `rank_position` smallint unsigned NOT NULL,
  `relevance_score` decimal(7,5) DEFAULT NULL,
  `reason_text` varchar(1000) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_recommendation_run_rank` (`run_id`,`rank_position`),
  KEY `idx_recommendation_items_food` (`food_id`),
  CONSTRAINT `fk_recommendation_items_food` FOREIGN KEY (`food_id`) REFERENCES `foods` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recommendation_items_run` FOREIGN KEY (`run_id`) REFERENCES `recommendation_runs` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_recommendation_rank` CHECK ((`rank_position` > 0)),
  CONSTRAINT `chk_recommendation_score` CHECK (((`relevance_score` is null) or (`relevance_score` between 0 and 1)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: recommendation_runs
CREATE TABLE `recommendation_runs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `goal_id` bigint DEFAULT NULL,
  `target_date` date NOT NULL,
  `target_meal_type` enum('BREAKFAST','LUNCH','DINNER','SNACK') DEFAULT NULL,
  `remaining_calories_kcal` decimal(10,2) DEFAULT NULL,
  `algorithm_version` varchar(80) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_recommendation_runs_user_date` (`user_id`,`target_date`),
  KEY `idx_recommendation_runs_goal` (`goal_id`),
  CONSTRAINT `fk_recommendation_runs_goal` FOREIGN KEY (`goal_id`) REFERENCES `user_goals` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_recommendation_runs_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_recommendation_remaining_calories` CHECK (((`remaining_calories_kcal` is null) or (`remaining_calories_kcal` >= 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: user_allergies
CREATE TABLE `user_allergies` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `allergen_key` varchar(64) NOT NULL,
  `allergen_label` varchar(120) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_user_allergies_user_key` (`user_id`,`allergen_key`),
  KEY `idx_user_allergies_user` (`user_id`),
  CONSTRAINT `fk_user_allergies_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: user_dietary_preferences
CREATE TABLE `user_dietary_preferences` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `preference_key` varchar(64) NOT NULL,
  `preference_label` varchar(120) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_user_dietary_preferences_user_key` (`user_id`,`preference_key`),
  KEY `idx_user_dietary_preferences_user` (`user_id`),
  CONSTRAINT `fk_user_dietary_preferences_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: user_goals
CREATE TABLE `user_goals` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `goal_type` enum('LOSE','MAINTAIN','GAIN') NOT NULL,
  `target_weight_kg` decimal(7,2) DEFAULT NULL,
  `daily_calories_kcal` decimal(9,2) NOT NULL,
  `protein_target_g` decimal(9,2) NOT NULL,
  `carbs_target_g` decimal(9,2) NOT NULL,
  `fat_target_g` decimal(9,2) NOT NULL,
  `estimated_bmr_kcal` decimal(9,2) DEFAULT NULL,
  `estimated_tdee_kcal` decimal(9,2) DEFAULT NULL,
  `calculation_method` varchar(80) DEFAULT NULL,
  `effective_from` date NOT NULL,
  `effective_to` date DEFAULT NULL COMMENT 'Exclusive end date; NULL means currently open-ended',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_user_goals_period` (`user_id`,`effective_from`,`effective_to`),
  CONSTRAINT `fk_user_goals_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_goal_bmr` CHECK (((`estimated_bmr_kcal` is null) or (`estimated_bmr_kcal` > 0))),
  CONSTRAINT `chk_goal_calories` CHECK ((`daily_calories_kcal` > 0)),
  CONSTRAINT `chk_goal_carbs` CHECK ((`carbs_target_g` >= 0)),
  CONSTRAINT `chk_goal_fat` CHECK ((`fat_target_g` >= 0)),
  CONSTRAINT `chk_goal_period` CHECK (((`effective_to` is null) or (`effective_to` > `effective_from`))),
  CONSTRAINT `chk_goal_protein` CHECK ((`protein_target_g` >= 0)),
  CONSTRAINT `chk_goal_target_weight` CHECK (((`target_weight_kg` is null) or (`target_weight_kg` > 0))),
  CONSTRAINT `chk_goal_tdee` CHECK (((`estimated_tdee_kcal` is null) or (`estimated_tdee_kcal` > 0)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: user_profiles
CREATE TABLE `user_profiles` (
  `user_id` bigint NOT NULL,
  `age_years` smallint unsigned DEFAULT NULL COMMENT 'Age as requested by current UI; no invented birth date',
  `biological_sex` enum('MALE','FEMALE','UNSPECIFIED') NOT NULL DEFAULT 'UNSPECIFIED',
  `height_cm` decimal(6,2) DEFAULT NULL,
  `current_weight_kg` decimal(7,2) DEFAULT NULL,
  `activity_level` enum('SEDENTARY','LIGHT','MODERATE','ACTIVE','VERY_ACTIVE') DEFAULT NULL,
  `avatar_url` varchar(1024) DEFAULT NULL,
  `onboarding_status` enum('NOT_STARTED','SKIPPED','COMPLETED') NOT NULL DEFAULT 'NOT_STARTED',
  `onboarding_completed_at` datetime(3) DEFAULT NULL,
  `age_group` enum('UNSPECIFIED','CHILD','TEEN','ADULT','SENIOR') NOT NULL DEFAULT 'UNSPECIFIED',
  `allergy_declaration_status` enum('UNDECLARED','NONE_DECLARED','HAS_ALLERGIES') NOT NULL DEFAULT 'UNDECLARED',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_user_profiles_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_profile_age` CHECK (((`age_years` is null) or (`age_years` between 1 and 120))),
  CONSTRAINT `chk_profile_height` CHECK (((`height_cm` is null) or (`height_cm` between 30 and 300))),
  CONSTRAINT `chk_profile_weight` CHECK (((`current_weight_kg` is null) or (`current_weight_kg` between 1 and 600)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: user_settings
CREATE TABLE `user_settings` (
  `user_id` bigint NOT NULL,
  `timezone_name` varchar(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
  `energy_unit` enum('KCAL','KJ') NOT NULL DEFAULT 'KCAL',
  `weight_unit` enum('KG','LB') NOT NULL DEFAULT 'KG',
  `daily_reminders_enabled` tinyint(1) NOT NULL DEFAULT '1',
  `dietary_notes` varchar(1000) DEFAULT NULL COMMENT 'Free-text preference only; not a verified allergy list',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_user_settings_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: users
CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `full_name` varchar(150) NOT NULL,
  `email` varchar(190) NOT NULL,
  `password_hash` varchar(255) NOT NULL COMMENT 'Store BCrypt/Argon2 hash only; never plaintext',
  `role` enum('USER','ADMIN') NOT NULL DEFAULT 'USER',
  `account_status` enum('ACTIVE','SUSPENDED','DELETED') NOT NULL DEFAULT 'ACTIVE',
  `email_verified_at` datetime(3) DEFAULT NULL,
  `token_version` int NOT NULL DEFAULT '0' COMMENT 'Optional JWT invalidation version',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_users_email` (`email`),
  CONSTRAINT `chk_users_token_version` CHECK ((`token_version` >= 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Table: weight_logs
CREATE TABLE `weight_logs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `weight_kg` decimal(7,2) NOT NULL,
  `measured_at_utc` datetime(3) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_weight_logs_user_time` (`user_id`,`measured_at_utc`),
  CONSTRAINT `fk_weight_logs_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE,
  CONSTRAINT `chk_weight_logs_positive` CHECK ((`weight_kg` > 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE admin_request_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_id BIGINT NOT NULL,
    method VARCHAR(16) NOT NULL,
    canonical_path_hash CHAR(64) NOT NULL,
    idempotency_key CHAR(36) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    status ENUM('PENDING', 'COMPLETED') NOT NULL DEFAULT 'PENDING',
    http_status INT NULL,
    response_json JSON NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_admin_request_receipts_key (actor_id, method, canonical_path_hash, idempotency_key),
    KEY idx_admin_request_receipts_expires (expires_at),
    CONSTRAINT chk_admin_receipts_actor_pos CHECK (actor_id > 0),
    CONSTRAINT chk_admin_receipts_method CHECK (method IN ('POST', 'PATCH', 'DELETE')),
    CONSTRAINT chk_admin_receipts_path_hash CHECK (CHAR_LENGTH(canonical_path_hash) = 64),
    CONSTRAINT chk_admin_receipts_idemp_key CHECK (CHAR_LENGTH(idempotency_key) = 36),
    CONSTRAINT chk_admin_receipts_payload_hash CHECK (CHAR_LENGTH(payload_hash) = 64),
    CONSTRAINT chk_admin_receipts_expiry CHECK (expires_at > created_at),
    CONSTRAINT chk_admin_receipts_state CHECK (
        (status = 'PENDING' AND http_status IS NULL AND response_json IS NULL)
        OR (status = 'COMPLETED' AND http_status IS NOT NULL AND http_status >= 200 AND http_status < 300 AND response_json IS NOT NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE admin_catalog_metadata (
    resource_type VARCHAR(64) NOT NULL,
    resource_id BIGINT NOT NULL,
    revision INT NOT NULL DEFAULT 1,
    metadata_json JSON NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (resource_type, resource_id),
    CONSTRAINT chk_admin_meta_resource_nonblank CHECK (CHAR_LENGTH(TRIM(resource_type)) > 0),
    CONSTRAINT chk_admin_meta_resource_id_pos CHECK (resource_id > 0),
    CONSTRAINT chk_admin_meta_revision_pos CHECK (revision >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE admin_catalog_metadata_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    resource_type VARCHAR(64) NOT NULL,
    resource_id BIGINT NOT NULL,
    revision INT NOT NULL,
    metadata_json JSON NOT NULL,
    actor_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_admin_meta_history_rev (resource_type, resource_id, revision),
    KEY idx_admin_meta_history_actor (actor_id, created_at),
    CONSTRAINT chk_admin_hist_resource_nonblank CHECK (CHAR_LENGTH(TRIM(resource_type)) > 0),
    CONSTRAINT chk_admin_hist_resource_id_pos CHECK (resource_id > 0),
    CONSTRAINT chk_admin_hist_revision_pos CHECK (revision >= 1),
    CONSTRAINT chk_admin_hist_actor_pos CHECK (actor_id > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET FOREIGN_KEY_CHECKS = 1;

-- Verify all 27 tables exist
SELECT IF(((SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE') = 27), 'schema_27_tables ok', (SELECT 1 UNION ALL SELECT 2)) AS schema_27_tables_guard;
