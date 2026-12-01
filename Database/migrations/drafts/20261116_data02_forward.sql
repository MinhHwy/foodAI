-- DATA-02 additive schema. Run ONLY with the guarded DATA02 staging runner.
-- Requires verified backup, empty target namespace and 127.0.0.1:3306/foodai_staging.
-- No USE statement: never switch a caller from another database silently.
-- MySQL 8 DDL implicitly commits; no transactional rollback claim.
CREATE TABLE ingredients (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 ingredient_key VARCHAR(100) NOT NULL UNIQUE,
 name_vi VARCHAR(255) NOT NULL,
 food_state VARCHAR(16) NOT NULL,
 source_name VARCHAR(80) NOT NULL,
 source_record_id VARCHAR(255) NOT NULL,
 source_url TEXT NOT NULL,
 license_code VARCHAR(255) NOT NULL,
 permission_verified BOOLEAN NOT NULL,
 source_updated_at DATETIME(3) NULL,
 retrieved_at DATETIME(3) NOT NULL,
 UNIQUE KEY uq_data02_ingredient_source(source_name,source_record_id),
 CONSTRAINT chk_data02_ingredient_state CHECK(food_state IN ('RAW','COOKED','UNKNOWN')),
 CONSTRAINT chk_data02_ingredient_permission CHECK(permission_verified=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE recipes (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 recipe_key VARCHAR(100) NOT NULL UNIQUE,
 food_id BIGINT NULL,
 title VARCHAR(255) NOT NULL,
 yield_servings DECIMAL(12,4) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
 source_name VARCHAR(80) NOT NULL,
 source_record_id VARCHAR(255) NOT NULL,
 source_url TEXT NOT NULL,
 license_code VARCHAR(255) NOT NULL,
 permission_verified BOOLEAN NOT NULL,
 source_updated_at DATETIME(3) NULL,
 retrieved_at DATETIME(3) NOT NULL,
 UNIQUE KEY uq_data02_recipe_source(source_name,source_record_id),
 CONSTRAINT fk_data02_recipe_food FOREIGN KEY(food_id) REFERENCES foods(id) ON DELETE RESTRICT,
 CONSTRAINT chk_data02_yield CHECK(yield_servings>0),
 CONSTRAINT chk_data02_recipe_status CHECK(status IN ('DRAFT','PUBLISHED','ARCHIVED')),
 CONSTRAINT chk_data02_recipe_permission CHECK(permission_verified=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE recipe_ingredients (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 recipe_id BIGINT NOT NULL,
 ingredient_id BIGINT NOT NULL,
 quantity DECIMAL(18,6) NOT NULL,
 unit_code VARCHAR(16) NOT NULL,
 UNIQUE KEY uq_data02_recipe_ingredient(recipe_id,ingredient_id),
 CONSTRAINT fk_data02_line_recipe FOREIGN KEY(recipe_id) REFERENCES recipes(id) ON DELETE RESTRICT,
 CONSTRAINT fk_data02_line_ingredient FOREIGN KEY(ingredient_id) REFERENCES ingredients(id) ON DELETE RESTRICT,
 CONSTRAINT chk_data02_quantity CHECK(quantity>0),
 CONSTRAINT chk_data02_unit CHECK(unit_code IN ('G','KG','ML','L','PIECE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE recipe_steps (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 recipe_id BIGINT NOT NULL,
 step_number INT NOT NULL,
 instruction TEXT NOT NULL,
 UNIQUE KEY uq_data02_step(recipe_id,step_number),
 CONSTRAINT fk_data02_step_recipe FOREIGN KEY(recipe_id) REFERENCES recipes(id) ON DELETE RESTRICT,
 CONSTRAINT chk_data02_step CHECK(step_number>0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE nutrition_references (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 ingredient_id BIGINT NOT NULL,
 basis_grams DECIMAL(12,4) NOT NULL DEFAULT 100,
 kcal DECIMAL(18,6) NULL,
 protein_g DECIMAL(18,6) NULL,
 fat_g DECIMAL(18,6) NULL,
 carbs_g DECIMAL(18,6) NULL,
 food_state VARCHAR(16) NOT NULL,
 energy_method VARCHAR(40) NOT NULL,
 source_name VARCHAR(80) NOT NULL,
 source_record_id VARCHAR(255) NOT NULL,
 source_url TEXT NOT NULL,
 license_code VARCHAR(255) NOT NULL,
 permission_verified BOOLEAN NOT NULL,
 source_updated_at DATETIME(3) NULL,
 retrieved_at DATETIME(3) NOT NULL,
 UNIQUE KEY uq_data02_nutrition_source(ingredient_id,source_name,source_record_id,energy_method),
 CONSTRAINT fk_data02_nutrient_ingredient FOREIGN KEY(ingredient_id) REFERENCES ingredients(id) ON DELETE RESTRICT,
 CONSTRAINT chk_data02_basis CHECK(basis_grams=100),
 CONSTRAINT chk_data02_nutrients CHECK((kcal IS NULL OR kcal>=0) AND (protein_g IS NULL OR protein_g>=0) AND (fat_g IS NULL OR fat_g>=0) AND (carbs_g IS NULL OR carbs_g>=0)),
 CONSTRAINT chk_data02_nutrition_state CHECK(food_state IN ('RAW','COOKED','UNKNOWN')),
 CONSTRAINT chk_data02_nutrition_permission CHECK(permission_verified=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE ingredient_reference_prices (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 ingredient_id BIGINT NOT NULL,
 amount DECIMAL(18,6) NOT NULL,
 basis_quantity DECIMAL(18,6) NOT NULL,
 unit_code VARCHAR(16) NOT NULL,
 currency_code VARCHAR(3) NOT NULL,
 region_code VARCHAR(100) NOT NULL,
 observed_at DATETIME(3) NOT NULL,
 reference_only BOOLEAN NOT NULL DEFAULT TRUE,
 source_name VARCHAR(80) NOT NULL,
 source_record_id VARCHAR(255) NOT NULL,
 source_url TEXT NOT NULL,
 license_code VARCHAR(255) NOT NULL,
 permission_verified BOOLEAN NOT NULL,
 source_updated_at DATETIME(3) NULL,
 retrieved_at DATETIME(3) NOT NULL,
 UNIQUE KEY uq_data02_price_source(ingredient_id,source_name,source_record_id),
 CONSTRAINT fk_data02_price_ingredient FOREIGN KEY(ingredient_id) REFERENCES ingredients(id) ON DELETE RESTRICT,
 CONSTRAINT chk_data02_price CHECK(amount>=0 AND basis_quantity>0 AND currency_code='VND' AND reference_only=1),
 CONSTRAINT chk_data02_price_unit CHECK(unit_code IN ('G','KG','ML','L','PIECE')),
 CONSTRAINT chk_data02_price_permission CHECK(permission_verified=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
