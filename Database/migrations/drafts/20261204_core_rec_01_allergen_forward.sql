-- DRAFT ONLY. MySQL 8. Never executed by Track B1.
-- Operator: verify full external backup; bind @core_rec_01_expected_uuid; stop on first error.
-- Run once with mysql client DELIMITER support, never --force. DDL commits implicitly.
-- Record each DDL for partial-failure recovery; do not claim atomic DDL+DML rollback.
DELIMITER $$
CREATE PROCEDURE core_rec_01_preflight()
BEGIN
    IF DATABASE() IS NULL OR DATABASE()<>'foodai_staging' OR @core_rec_01_expected_uuid IS NULL
       OR @@server_uuid<>@core_rec_01_expected_uuid THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='CORE_REC_01 identity not verified';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
               AND table_name='ingredients' AND column_name IN ('allergen_tags','allergen_status'))
       OR EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE()
                  AND table_name='_core_rec_01_food_images_before') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='CORE_REC_01 already/partially applied; inspect ledger';
    END IF;
END$$
DELIMITER ;
CALL core_rec_01_preflight();
DROP PROCEDURE core_rec_01_preflight;

-- Persistent snapshot retains original NULL, blank and nonempty image URLs and identities.
CREATE TABLE _core_rec_01_food_images_before AS SELECT id,catalog_key,image_url FROM foods;
ALTER TABLE _core_rec_01_food_images_before ADD PRIMARY KEY(id);
ALTER TABLE ingredients
    ADD COLUMN allergen_tags VARCHAR(500) NULL,
    ADD COLUMN allergen_status VARCHAR(32) NOT NULL DEFAULT 'UNKNOWN',
    ADD CONSTRAINT chk_core_rec_01_allergen_status
        CHECK (allergen_status IN ('VERIFIED_TAGGED','COMPOUND_MAY_CONTAIN','UNKNOWN'));
START TRANSACTION;
-- ALLERGEN EVIDENCE REVIEW: 2026-12-04, FoodAI B1, not a clinician/supplier certification.
-- Contract 02-contract.md section 3.4 already permits the explicit NONE sentinel.
-- Taxonomy assessed: onboarding seafood,shellfish,peanut,dairy,egg,soy,wheat_gluten,sesame
-- plus existing fish alias. This is NOT an exhaustive list of possible food allergies.
-- VERIFIED_TAGGED = assessed intrinsic composition of the exact plain ingredient definition.
-- NONE = assessed with no intrinsic allergen in that taxonomy; NEVER means allergy-free,
-- tested product, safe for every individual, no cross-contact, or safe restaurant preparation.
-- No label/supplier/brand cross-contact assurance is inferred. Compound ingredients still fail closed.
-- No status is promoted from missing tags. All 50 keys were reviewed individually below.
-- Known celery/mustard concerns outside onboarding remain UNKNOWN pending taxonomy coordination.
-- Sources (retrieved 2026-12-04; factual classification paraphrases, no clinical claims):
-- R1 https://www.fda.gov/food/buy-store-serve-safe-food/food-allergies-what-you-need-know
-- R2 https://allergy.org.au/patients/food-allergy/allergic-and-toxic-reactions-to-seafood/
-- R3 https://www.allergyuk.org/resources/egg-allergy-factsheet/
-- R4 https://www.gov.uk/government/publications/allergen-guidance-for-food-businesses/allergen-guidance-for-food-businesses
-- Identity/recipe manifest Database/data/data03/sapa-pilot.json SHA256 07b4f2169ed3924a59a5fb8299aa1c8fbe2b9023909da0de8c96619e5312d1e8
-- Identity/recipe manifest Database/data/data03b/authored-pilot.json SHA256 957523f5188a1417ac68f027d9dfa7bf3b0a1f9bb412b6133640594f5568b4c4
-- Identity/recipe manifest Database/data/data06/targets.json SHA256 ab69743138575daac06a452b43160fa958c3877f579365659cb23e0bc3814873
-- Identity/recipe manifest Database/data/data07/authored-recipes.pending.json SHA256 e20e3aa00b75faa01950f31c1b83ea871ec851fb78fbd78abd9b7721ffc9e060
-- Manifests establish authored ingredient identities/recipe lines, not allergen certification.
-- Review data03-hmong-mustard-greens | R4 | Mustard-family leafy identity; outside onboarding taxonomy, retain UNKNOWN.
UPDATE ingredients SET allergen_tags='mustard',allergen_status='UNKNOWN' WHERE ingredient_key='data03-hmong-mustard-greens';
-- Review data03-water | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03-water';
-- Review data03b-bulk-adzuki-bean | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-adzuki-bean';
-- Review data03b-bulk-amaranth-leaves | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-amaranth-leaves';
-- Review data03b-bulk-broccoli | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-broccoli';
-- Review data03b-bulk-cabbage | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-cabbage';
-- Review data03b-bulk-carp | R1+R2 | Plain carp is finned fish.
UPDATE ingredients SET allergen_tags='seafood,fish',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-carp';
-- Review data03b-bulk-cauliflower | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-cauliflower';
-- Review data03b-bulk-celery | R4 | Celery is a declared allergen in FSA list but outside onboarding taxonomy; retain UNKNOWN.
UPDATE ingredients SET allergen_tags='celery',allergen_status='UNKNOWN' WHERE ingredient_key='data03b-bulk-celery';
-- Review data03b-bulk-chayote | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-chayote';
-- Review data03b-bulk-coriander-leaves | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-coriander-leaves';
-- Review data03b-bulk-dry-mung-bean | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-dry-mung-bean';
-- Review data03b-bulk-eggplant | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-eggplant';
-- Review data03b-bulk-garlic | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-garlic';
-- Review data03b-bulk-ginger | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-ginger';
-- Review data03b-bulk-green-beans | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-green-beans';
-- Review data03b-bulk-green-peas | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-green-peas';
-- Review data03b-bulk-green-pepper | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-green-pepper';
-- Review data03b-bulk-mustard-greens | R4 | Mustard greens; outside onboarding taxonomy, retain UNKNOWN.
UPDATE ingredients SET allergen_tags='mustard',allergen_status='UNKNOWN' WHERE ingredient_key='data03b-bulk-mustard-greens';
-- Review data03b-bulk-okra | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-okra';
-- Review data03b-bulk-onion | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-onion';
-- Review data03b-bulk-oyster-mushroom | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-oyster-mushroom';
-- Review data03b-bulk-pineapple | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-pineapple';
-- Review data03b-bulk-pork-belly | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-pork-belly';
-- Review data03b-bulk-pork-shoulder | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-pork-shoulder';
-- Review data03b-bulk-pork-tenderloin | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-pork-tenderloin';
-- Review data03b-bulk-quail-egg | R3 | Quail is a bird egg; retain egg tag, no cooking exemption.
UPDATE ingredients SET allergen_tags='egg',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-quail-egg';
-- Review data03b-bulk-red-pepper | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-red-pepper';
-- Review data03b-bulk-shallot | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-shallot';
-- Review data03b-bulk-shiitake | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-shiitake';
-- Review data03b-bulk-shrimp | R1+R2 | Plain shrimp is crustacean shellfish.
UPDATE ingredients SET allergen_tags='seafood,shellfish',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-shrimp';
-- Review data03b-bulk-skinless-chicken-breast | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-skinless-chicken-breast';
-- Review data03b-bulk-spinach | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-spinach';
-- Review data03b-bulk-squid | R2 | Plain squid is molluscan shellfish; do not equate all seafood allergies.
UPDATE ingredients SET allergen_tags='seafood,shellfish',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-squid';
-- Review data03b-bulk-sweet-corn | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-sweet-corn';
-- Review data03b-bulk-sweet-potato-leaves | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-sweet-potato-leaves';
-- Review data03b-bulk-taro | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-taro';
-- Review data03b-bulk-tilapia | R1+R2 | Plain tilapia is finned fish.
UPDATE ingredients SET allergen_tags='seafood,fish',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-tilapia';
-- Review data03b-bulk-white-rice | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-bulk-white-rice';
-- Review data03b-button-mushroom | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-button-mushroom';
-- Review data03b-carrot | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-carrot';
-- Review data03b-cooking-oil | R1+R4 | Unspecified vegetable oil: botanical source/blend/refining and supplier declaration missing.
UPDATE ingredients SET allergen_tags=NULL,allergen_status='COMPOUND_MAY_CONTAIN' WHERE ingredient_key='data03b-cooking-oil';
-- Review data03b-cucumber | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-cucumber';
-- Review data03b-pumpkin | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-pumpkin';
-- Review data03b-rice-vinegar | R4 | Fermented/processed condiment; no full ingredient/additive declaration.
UPDATE ingredients SET allergen_tags=NULL,allergen_status='COMPOUND_MAY_CONTAIN' WHERE ingredient_key='data03b-rice-vinegar';
-- Review data03b-salt | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-salt';
-- Review data03b-scallion | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-scallion';
-- Review data03b-sugar | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-sugar';
-- Review data03b-tofu | R1 | Soy-derived tofu; coagulants/additives and supplier declaration not established.
UPDATE ingredients SET allergen_tags='soy',allergen_status='COMPOUND_MAY_CONTAIN' WHERE ingredient_key='data03b-tofu';
-- Review data03b-tomato | R1+R4 | Exact plain single-ingredient definition assessed against the listed taxonomy; no matching intrinsic source. Other allergies/cross-contact not assessed.
UPDATE ingredients SET allergen_tags='NONE',allergen_status='VERIFIED_TAGGED' WHERE ingredient_key='data03b-tomato';

-- Exact existing asset mappings: frontend/js/shared/{media-config,components}.js.
UPDATE foods SET image_url='images/4360301e-fdba-4722-84fa-df1e0c6747de.png' WHERE (image_url IS NULL OR TRIM(image_url)='') AND (LOWER(name_vi)='phở bò' OR catalog_key='foodai-yolo20-v2/pho_bo');
UPDATE foods SET image_url='images/014fe67b-34dd-403d-99aa-fe77a91c404f.png' WHERE (image_url IS NULL OR TRIM(image_url)='') AND LOWER(name_vi)='phở gà';
UPDATE foods SET image_url='images/0fa47306-aff1-4c57-b429-216b9e8407b4.png' WHERE (image_url IS NULL OR TRIM(image_url)='') AND LOWER(name_vi)='cơm cá hồi';
COMMIT;
-- Retain snapshot and verified external backup through rollback window.
-- Other/new ingredient keys remain UNKNOWN. Track C must reconcile live coverage.
