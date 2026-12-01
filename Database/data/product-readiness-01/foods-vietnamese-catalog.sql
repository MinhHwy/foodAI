-- PRODUCT-READINESS-01 (M2): Replace STAGING ONLY labels with 20 Vietnamese food names.
-- Target: foodai_staging (only after verified backup and Owner operation permit).
-- Preserves existing food IDs (22..41) and model_food_classes(model_version='foodai-yolov8-v1') foreign keys.
-- Unavailable nutrition values remain NULL (nutrition_status='PENDING'); never fabricate numbers.

USE foodai_staging;

START TRANSACTION;

UPDATE foods SET name_vi = 'Bánh bao', description = 'Bánh bao nhân thịt/trứng hấp truyền thống' WHERE catalog_key = 'foodai-yolo20-v2/banh_bao';
UPDATE foods SET name_vi = 'Bánh căn', description = 'Bánh căn nướng khuôn đất miền Trung' WHERE catalog_key = 'foodai-yolo20-v2/banh_can';
UPDATE foods SET name_vi = 'Bánh cuốn', description = 'Bánh cuốn tráng mỏng nhân thịt mộc nhĩ' WHERE catalog_key = 'foodai-yolo20-v2/banh_cuon';
UPDATE foods SET name_vi = 'Bánh khọt', description = 'Bánh khọt chiên giòn nhân tôm' WHERE catalog_key = 'foodai-yolo20-v2/banh_khot';
UPDATE foods SET name_vi = 'Bánh mì', description = 'Bánh mì Việt Nam kẹp nhân' WHERE catalog_key = 'foodai-yolo20-v2/banh_mi';
UPDATE foods SET name_vi = 'Bánh xèo', description = 'Bánh xèo vỏ giòn nhân tôm thịt giá đỗ' WHERE catalog_key = 'foodai-yolo20-v2/banh_xeo';
UPDATE foods SET name_vi = 'Bún bò', description = 'Bún bò truyền thống với nước dùng hầm xương' WHERE catalog_key = 'foodai-yolo20-v2/bun_bo';
UPDATE foods SET name_vi = 'Bún chả', description = 'Bún chả thịt nướng ăn kèm rau sống và nước mắm' WHERE catalog_key = 'foodai-yolo20-v2/bun_cha';
UPDATE foods SET name_vi = 'Cá chiên', description = 'Cá chiên giòn dùng kèm bữa cơm' WHERE catalog_key = 'foodai-yolo20-v2/ca_chien';
UPDATE foods SET name_vi = 'Cháo lòng', description = 'Cháo nấu gạo kèm lòng heo' WHERE catalog_key = 'foodai-yolo20-v2/chao_long';
UPDATE foods SET name_vi = 'Cơm gà', description = 'Cơm gà truyền thống' WHERE catalog_key = 'foodai-yolo20-v2/com_ga';
UPDATE foods SET name_vi = 'Cơm tấm', description = 'Cơm tấm sườn bì chả' WHERE catalog_key = 'foodai-yolo20-v2/com_tam';
UPDATE foods SET name_vi = 'Gà nướng', description = 'Thịt gà ướp gia vị nướng' WHERE catalog_key = 'foodai-yolo20-v2/ga_nuong';
UPDATE foods SET name_vi = 'Gà rán', description = 'Thịt gà tẩm bột chiên giòn' WHERE catalog_key = 'foodai-yolo20-v2/ga_ran';
UPDATE foods SET name_vi = 'Gỏi cuốn', description = 'Gỏi cuốn bánh tráng tôm thịt rau sống' WHERE catalog_key = 'foodai-yolo20-v2/goi_cuon';
UPDATE foods SET name_vi = 'Mì Quảng', description = 'Mì Quảng đặc sản miền Trung' WHERE catalog_key = 'foodai-yolo20-v2/mi_quang';
UPDATE foods SET name_vi = 'Nem nướng', description = 'Nem thịt nướng xiên hoặc cuốn' WHERE catalog_key = 'foodai-yolo20-v2/nem_nuong';
UPDATE foods SET name_vi = 'Phở bò', description = 'Phở bò truyền thống với bánh phở và nước dùng' WHERE catalog_key = 'foodai-yolo20-v2/pho_bo';
UPDATE foods SET name_vi = 'Thịt kho trứng', description = 'Thịt heo kho tàu cùng trứng' WHERE catalog_key = 'foodai-yolo20-v2/thit_kho_trung';
UPDATE foods SET name_vi = 'Xôi mặn', description = 'Xôi nếp đồ kèm chả lụa, lạp xưởng, chà bông' WHERE catalog_key = 'foodai-yolo20-v2/xoi_man';

COMMIT;
