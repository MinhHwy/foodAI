---
task: CATALOG-COMPLETION-01
stage: plan
status: approved
approved_by: Duy Anh
approved_at: 2026-12-05 00:03 +0700
content_hash: sha256:8bfd20e641d556c1
inputs:
  01-requirement.md: sha256:b980a78d013df4ad
---

# CATALOG-COMPLETION-01 · Plan

## 1. Giải pháp

**Luồng dữ liệu hiện tại:**
1. `JdbcRecommendationCatalog` load recipes từ DB (status=PUBLISHED, permission_verified=1) → cook-home candidates
2. `CookHomePriceCatalog` (cook-home-prices.v1.json) cung cấp giá nguyên liệu → tính cook cost
3. `EatOutPriceCatalog` (eat-out-prices.v1.json) cung cấp giá ăn ngoài → match bằng recipe key hoặc title
4. `loadEatOutCandidates` load foods từ DB → eat-out-only candidates (cookHomeAvailable=false)

**Thay đổi cần thiết (5 phần):**

**A. Recipes cho YOLO foods (SQL migration):** Tạo 20 recipes mới trong DB, mỗi recipe gắn `food_id` tới YOLO food tương ứng. Sử dụng nguyên liệu từ bảng `ingredients` hiện có (77 entries). Mỗi recipe có 3–8 nguyên liệu, 3 bước chế biến, yield_servings=2 (cùng convention data07).

**B. Giá nguyên liệu bổ sung (cook-home-prices.v1.json):** Thêm entries cho nguyên liệu mới cần thiết (gạo tấm, bún, phở, nước mắm, nước dùng, v.v.) mà 50 entries hiện tại chưa có. Ước tính cần thêm ~20–30 entries.

**C. Giá ăn ngoài bổ sung (eat-out-prices.v1.json):** Thêm 8 entries cho dishes đang unpriced.

**D. Dedup cook-home/eat-out:** Trong `loadEatOutCandidates`, skip foods đã có recipe trong cook-home results để tránh món trùng lặp.

**E. Hiển thị giá PARTIAL (frontend):** Khi cost status là PARTIAL, hiển thị khoảng giá dựa trên nguyên liệu có giá kèm ghi chú thay vì "Chưa có giá tham khảo".

**Lý do chọn SQL migration thay vì RecipeBatchImporter:** RecipeBatchImporter yêu cầu manifest JSON phức tạp, Permit system, approval flow. Với 20 recipes đơn giản, SQL migration trực tiếp là minimal effective solution, cùng pattern với `final_polish_03_recipes_editorial_forward.sql`.

**Phương án bảo toàn 30 authored recipes:** Không sửa, không xóa. Chúng vẫn hoạt động trong recommendation vì `JdbcRecommendationCatalog` load mọi recipe PUBLISHED bất kể food_id.

## 2. Khảo sát

| File đã đọc | Điều rút ra |
|---|---|
| `backend/.../NextMealRecommendationService.java` L196–317, L706–817 | Cook-home path load từ recipes, eat-out path load từ foods. Không dedup → cùng food xuất hiện 2 lần nếu có cả recipe và food entry. |
| `backend/.../JdbcRecommendationCatalog.java` L161–164 | Recipe load: status=PUBLISHED, permission_verified=1. food_id NULL OK. |
| `backend/.../CookHomePriceCatalog.java` | Per-ingredient price, eligible check by region+time+hash. |
| `backend/.../EatOutPriceCatalog.java` L40–46 | Match by exact dishKey hoặc nameVi (case-insensitive). |
| `backend/.../cook-home-prices.v1.json` | 50 ingredient entries. SHA256 pinned. |
| `backend/.../eat-out-prices.v1.json` | 12 entries priced, 8 unpriced. SHA256 pinned. |
| `Database/migrations/.../20261116_data02_forward.sql` L22–64 | Schema: recipes, recipe_ingredients, recipe_steps. FK to ingredients và foods. |
| `frontend/.../recommendations.js` L355, L392 | PARTIAL/UNKNOWN → "Chưa có giá". cookHomeAvailable=false → "Chưa có công thức". |
| `Database/data/data07/authored-recipes.pending.json` | 25 data07 recipes, all food_id=null. Provenance: AI-assisted draft, USER_AUTHORIZED_ORIGINAL_DRAFT. |

## Bảng mapping 20 YOLO foods ↔ Recipes

| # | YOLO class | Food name | Food ID | Recipe hiện có | Action | Recipe key mới |
|---|---|---|---|---|---|---|
| 1 | banh_bao | Bánh bao | 22 | Không | Tạo mới | yolo-banh-bao-v1 |
| 2 | banh_can | Bánh căn | 23 | Không | Tạo mới | yolo-banh-can-v1 |
| 3 | banh_cuon | Bánh cuốn | 24 | Không | Tạo mới | yolo-banh-cuon-v1 |
| 4 | banh_khot | Bánh khọt | 25 | Không | Tạo mới | yolo-banh-khot-v1 |
| 5 | banh_mi | Bánh mì | 26 | Không | Tạo mới | yolo-banh-mi-v1 |
| 6 | banh_xeo | Bánh xèo | 27 | Không | Tạo mới | yolo-banh-xeo-v1 |
| 7 | bun_bo | Bún bò | 28 | Không | Tạo mới | yolo-bun-bo-v1 |
| 8 | bun_cha | Bún chả | 29 | Không | Tạo mới | yolo-bun-cha-v1 |
| 9 | ca_chien | Cá chiên | 30 | Không | Tạo mới | yolo-ca-chien-v1 |
| 10 | chao_long | Cháo lòng | 31 | Không | Tạo mới | yolo-chao-long-v1 |
| 11 | com_ga | Cơm gà | 32 | Không | Tạo mới | yolo-com-ga-v1 |
| 12 | com_tam | Cơm tấm | 33 | Không | Tạo mới | yolo-com-tam-v1 |
| 13 | ga_nuong | Gà nướng | 34 | Không | Tạo mới | yolo-ga-nuong-v1 |
| 14 | ga_ran | Gà rán | 35 | Không | Tạo mới | yolo-ga-ran-v1 |
| 15 | goi_cuon | Gỏi cuốn | 36 | Không | Tạo mới | yolo-goi-cuon-v1 |
| 16 | mi_quang | Mì Quảng | 37 | Không | Tạo mới | yolo-mi-quang-v1 |
| 17 | nem_nuong | Nem nướng | 38 | Không | Tạo mới | yolo-nem-nuong-v1 |
| 18 | pho_bo | Phở bò | 39 | Không | Tạo mới | yolo-pho-bo-v1 |
| 19 | thit_kho_trung | Thịt kho trứng | 40 | Không | Tạo mới | yolo-thit-kho-trung-v1 |
| 20 | xoi_man | Xôi mặn | 41 | Không | Tạo mới | yolo-xoi-man-v1 |

**Ghi chú:** 30 authored recipes hiện tại (data03/data03b/data07) không tương đương trực tiếp với bất kỳ YOLO food nào (chúng là các món nấu tại nhà đa dạng: rim, xào, hấp, canh, cháo). Giữ nguyên 30 recipes với food_id=NULL.

## Coverage giá nguyên liệu — Nguyên liệu cần bổ sung

Các nguyên liệu cần thêm vào cook-home-prices.v1.json (chưa có trong 50 entries hiện tại):

| Nguyên liệu mới | Món cần dùng | Ghi chú |
|---|---|---|
| Bột mì | Bánh bao, Bánh xèo, Bánh mì | Staple |
| Bột gạo | Bánh cuốn, Bánh khọt, Bánh căn | Staple |
| Bột năng | Bánh cuốn, Bánh khọt | Staple |
| Thịt xay heo | Bánh bao, Bánh cuốn, Nem nướng, Bún chả | Protein |
| Nấm mèo (mộc nhĩ) | Bánh bao, Bánh cuốn | Mushroom |
| Gạo tấm | Cơm tấm | Staple |
| Sườn heo | Cơm tấm | Protein |
| Bì heo | Cơm tấm | Protein |
| Chả trứng | Cơm tấm | Protein |
| Gà nguyên con/đùi gà | Cơm gà, Gà nướng, Gà rán | Protein |
| Bún tươi | Bún bò, Bún chả | Noodle |
| Phở tươi/khô | Phở bò | Noodle |
| Mì Quảng (sợi mì) | Mì Quảng | Noodle |
| Thịt bò | Bún bò, Phở bò | Protein |
| Xương bò/heo | Phở bò, Bún bò | Bone broth |
| Nước mắm | Nhiều món | Condiment |
| Hạt tiêu | Nhiều món | Spice |
| Bánh tráng (rice paper) | Gỏi cuốn, Nem nướng | Wrapper |
| Cá (fillet chung) | Cá chiên | Protein (tái sử dụng data03b-bulk-tilapia) |
| Gạo nếp | Xôi mặn | Staple |
| Lạp xưởng | Xôi mặn | Topping |
| Hành phi | Xôi mặn, Cơm gà | Topping |
| Giá đỗ | Phở bò, Bún bò, Mì Quảng, Bánh xèo | Vegetable |
| Rau thơm (húng quế/kinh giới) | Phở bò, Bún chả, Gỏi cuốn | Herb |
| Lòng heo | Cháo lòng | Protein |
| Bột chiên giòn | Gà rán | Coating |
| Trứng gà | Bánh xèo, Cơm tấm, Bánh mì | Egg |
| Nghệ | Mì Quảng, Bánh xèo | Spice |
| Đậu phộng | Mì Quảng, Gỏi cuốn | Nut |
| Dầu ăn chiên | Gà rán, Cá chiên, Bánh xèo | Oil (tái sử dụng data03b-cooking-oil) |

**Tái sử dụng từ catalog 50 hiện có:** data03b-bulk-pork-belly, data03b-bulk-shrimp, data03b-bulk-shallot, data03b-bulk-garlic, data03b-bulk-ginger, data03b-scallion, data03b-carrot, data03b-cooking-oil, data03b-tomato, data03b-cucumber, data03b-bulk-onion, data03b-bulk-skinless-chicken-breast, data03b-sugar, data03b-salt, data03-water, data03b-bulk-green-pepper, data03b-bulk-red-pepper, data03b-bulk-coriander-leaves.

## Giá Eat Out — 8 món cần bổ sung

| dishKey | nameVi | Min (VND) | Max (VND) | Estimation basis |
|---|---|---|---|---|
| banh_khot | Bánh khọt | 20,000 | 50,000 | Khẩu phần 1 đĩa/phần bánh khọt phổ biến Đà Nẵng |
| bun_cha | Bún chả | 25,000 | 50,000 | 1 phần bún chả thường, không phụ phí |
| ca_chien | Cá chiên | 30,000 | 70,000 | 1 phần cá chiên/cơm cá chiên tại quán |
| ga_nuong | Gà nướng | 40,000 | 100,000 | 1 phần gà nướng, không gà nguyên con |
| ga_ran | Gà rán | 25,000 | 65,000 | 1 phần gà rán (2–3 miếng), không combo |
| goi_cuon | Gỏi cuốn | 15,000 | 40,000 | 1 đĩa/phần gỏi cuốn (4–6 cuốn) |
| nem_nuong | Nem nướng | 25,000 | 55,000 | 1 phần nem nướng cuốn/kèm bún |
| thit_kho_trung | Thịt kho trứng | 25,000 | 50,000 | 1 phần cơm thịt kho trứng tại quán |

Tất cả: verificationStatus=ESTIMATED, source=ESTIMATED_DISH_CATALOG, region=DN_PILOT, servings=1.

## Dedup cook-home / eat-out (Điều chỉnh Owner #1)

Dedup theo canonical food identity: nếu một food đã có recipe (cook-home path), KHÔNG tạo thêm eat-out-only entry. Thay vào đó, cook-home dish đã được gắn eat-out price qua line 276 (`EatOutPriceCatalog.find(recipe.key())`). Kết quả: một món xuất hiện MỘT LẦN trong Recommendation với đầy đủ cả giá nấu ăn, giá ăn ngoài, công thức và cả hai nút hành động (Nấu tại nhà + Tìm quán ăn).

Cách triển khai: trong `loadEatOutCandidates`, collect `Set<Long> recipeFoodIds` từ cook-home candidates (chỉ lấy non-null food_id), skip food nếu `recipeFoodIds.contains(f.getId())`.

## Logic PARTIAL (Điều chỉnh Owner #2)

PARTIAL KHÔNG hiển thị subtotal của nguyên liệu đã có giá như tổng chi phí món. Chỉ hiển thị khi có phương pháp ước tính hợp lý cho phần thiếu.

- COMPLETE: hiển thị `X – Y đ`
- PARTIAL: hiển thị `Ước tính từ X đ (thiếu giá N nguyên liệu)` — chỉ khi ≥70% nguyên liệu có giá (đủ cơ sở ước tính). Dưới 70% → xử lý như UNKNOWN.
- UNKNOWN: giữ "Chưa có giá tham khảo"

Mục tiêu: đảm bảo 100% nguyên liệu của 20 YOLO recipes có giá (COMPLETE). PARTIAL chỉ là fallback cho trường hợp ngoại lệ.

## 3. File sẽ thay đổi (ranh giới phạm vi)

| Submodule | Đường dẫn | Thêm / sửa / xóa | Mục đích |
|---|---|---|---|
| database | migrations/drafts/20261204_catalog_completion_01_forward.sql | Thêm | Migration: INSERT 20 recipes + recipe_ingredients + recipe_steps cho YOLO foods. Thêm ingredients mới nếu cần. |
| database | migrations/drafts/20261204_catalog_completion_01_rollback.sql | Thêm | Rollback migration |
| backend | src/main/resources/data/cook-home-prices.v1.json | Sửa | Thêm ~25 ingredient price entries |
| backend | src/main/resources/data/eat-out-prices.v1.json | Sửa | Thêm 8 dish price entries, xóa unpricedDishes |
| backend | src/main/java/com/foodai/backend/recommendation/CookHomePriceCatalog.java | Sửa | Cập nhật SHA256 hash constant |
| backend | src/main/java/com/foodai/backend/datafoundation/EatOutPriceCatalog.java | Sửa | Cập nhật SHA256 hash constant |
| backend | src/main/java/com/foodai/backend/recommendation/NextMealRecommendationService.java | Sửa | Dedup: skip foods đã có recipe trong eat-out candidates |
| frontend | js/pages/recommendations.js | Sửa | Hiển thị giá PARTIAL kèm ghi chú |
| backend | src/test/java/**/CookHomePriceCatalogEligibilityTest.java | Sửa | Cập nhật test nếu hash thay đổi |
| frontend | tests/recommendations.test.cjs | Sửa | Test PARTIAL display logic |

## 4. Checklist

- [ ] P1 [database] Soạn SQL migration: thêm ingredients mới cho YOLO recipes — file: migrations/drafts/20261204_catalog_completion_01_forward.sql — AC: AC1 — xong khi: INSERT ingredients thành công trên staging
- [ ] P2 [database] Soạn SQL migration: INSERT 20 recipes với food_id trỏ tới YOLO foods — file: migrations/drafts/20261204_catalog_completion_01_forward.sql — AC: AC1, AC2 — xong khi: recipes liên kết đúng food_id
- [ ] P3 [database] Soạn SQL migration: INSERT recipe_ingredients cho 20 recipes — file: migrations/drafts/20261204_catalog_completion_01_forward.sql — AC: AC1, AC2 — xong khi: mỗi recipe có 3–8 nguyên liệu hợp lệ
- [ ] P4 [database] Soạn SQL migration: INSERT recipe_steps cho 20 recipes — file: migrations/drafts/20261204_catalog_completion_01_forward.sql — AC: AC1 — xong khi: mỗi recipe có 3 bước chế biến
- [ ] P5 [database] Soạn rollback migration — file: migrations/drafts/20261204_catalog_completion_01_rollback.sql — AC: n/a — xong khi: rollback xóa đúng các rows đã INSERT
- [ ] P6 [backend] Bổ sung ~25 ingredient price entries vào cook-home-prices.v1.json — file: src/main/resources/data/cook-home-prices.v1.json — AC: AC2, AC5 — xong khi: mọi nguyên liệu của 20 recipes đều có giá
- [ ] P7 [backend] Bổ sung 8 eat-out price entries vào eat-out-prices.v1.json — file: src/main/resources/data/eat-out-prices.v1.json — AC: AC3, AC5 — xong khi: 20/20 dishes có giá ăn ngoài
- [ ] P8 [backend] Cập nhật SHA256 trong CookHomePriceCatalog.java — file: src/main/java/.../CookHomePriceCatalog.java — AC: AC6 — xong khi: hash match file mới
- [ ] P9 [backend] Cập nhật SHA256 trong EatOutPriceCatalog.java — file: src/main/java/.../EatOutPriceCatalog.java — AC: AC6 — xong khi: hash match file mới
- [ ] P10 [backend] Thêm dedup logic trong loadEatOutCandidates — file: src/main/java/.../NextMealRecommendationService.java — AC: AC1 — xong khi: foods đã có recipe không xuất hiện lần 2
- [ ] P11 [frontend] Sửa logic hiển thị PARTIAL — file: js/pages/recommendations.js — AC: AC4 — xong khi: PARTIAL hiện khoảng giá kèm ghi chú
- [ ] P12 [backend] Chạy migration trên staging — AC: AC6 — xong khi: ddl-auto=validate PASS, backend khởi động thành công
- [ ] P13 [frontend] Cập nhật test recommendations — file: tests/recommendations.test.cjs — AC: AC4 — xong khi: npm test PASS

## 5. Test

### Unit

| Test dự kiến | AC | Submodule |
|---|---|---|
| Test PARTIAL display logic (recommendations.test.cjs) | AC4 | frontend |
| Test CookHomePriceCatalog load với entries mới | AC6 | backend |
| Test EatOutPriceCatalog load 20/20 entries | AC3, AC6 | backend |

### Tích hợp

| Test dự kiến | AC / kịch bản chất lượng | Ghi chú |
|---|---|---|
| GET /api/recommendations/next-meal → 20/20 YOLO foods có cookHomeAvailable=true | AC1 | Cần staging DB + backend chạy |
| GET /api/recommendations/next-meal → com_ga, com_tam có estimatedCookCostVnd != null | AC2 | Verify cook cost COMPLETE |
| Không có dish trùng lặp trong response | Dedup | Verify food_id unique |

## 6. Migration

**Forward:** `20261204_catalog_completion_01_forward.sql`
- INSERT INTO ingredients: ~25 nguyên liệu mới (nếu chưa có)
- INSERT INTO nutrition_references: dinh dưỡng per 100g cho nguyên liệu mới
- INSERT INTO recipes: 20 recipes, food_id trỏ YOLO foods (id 22–41)
- INSERT INTO recipe_ingredients: 3–8 lines/recipe
- INSERT INTO recipe_steps: 3 steps/recipe

**Rollback:** `20261204_catalog_completion_01_rollback.sql`
- DELETE recipe_steps, recipe_ingredients, recipes WHERE recipe_key LIKE 'yolo-%'
- DELETE nutrition_references, ingredients WHERE ingredient_key LIKE 'yolo-%' (nếu có)

**Backup:** Chạy `mysqldump foodai_staging > backup_before_catalog_completion_01.sql` trước khi migration.

**Không ALTER TABLE** — chỉ INSERT data, schema giữ nguyên, ddl-auto=validate an toàn.

**Idempotent (Điều chỉnh Owner #4):** Migration dùng `INSERT IGNORE` hoặc `IF NOT EXISTS` check để không tạo duplicate khi thực thi lại. Rollback xóa đúng các rows đã thêm bằng recipe_key pattern `yolo-%`.

## 7. Nhánh git

| Submodule | Nhánh |
|---|---|
| foodAI (monorepo) | feat/CATALOG-COMPLETION-01 |

## 8. Rủi ro

| Rủi ro | Giảm thiểu |
|---|---|
| SHA256 hash sai sau sửa JSON → backend crash | Tính hash trước khi commit, chạy backend startup test |
| Ingredient FK violation nếu ingredient chưa tồn tại | Migration INSERT ingredients trước recipes |
| Giá ESTIMATED bị hiểu nhầm là giá thực | Label rõ ESTIMATED trong mọi catalog entry |
| 20 recipes mới cùng food_id gây conflict unique constraint | Kiểm tra chưa có recipe với food_id tương ứng trước INSERT |
| Dedup logic ảnh hưởng user không có recipe | Chỉ skip foods ĐÃ CÓ recipe, eat-out-only foods vẫn hiện |

## 9. Câu hỏi mở

Không có.

## 10. Phát sinh

- Food IDs (22–41) lấy từ Master Knowledge. Cần verify trực tiếp trên staging DB trước khi chạy migration. Nếu IDs khác → sửa migration tương ứng.
- 30 authored recipes vẫn food_id=NULL — đúng thiết kế, không phát sinh thêm.

## Quyết định nghiệp vụ áp dụng

| Nguồn | Quy tắc | AC | Pn | Test |
|---|---|---|---|---|
| AGENTS.md — Product-First | Minimal effective solution | Toàn bộ | Toàn bộ | Toàn bộ |
| AGENTS.md — Security | ddl-auto=validate, không reset staging | AC6 | P12 | Integration: startup |
| AGENTS.md — Security | Giá ESTIMATED không phải giá xác minh | AC5 | P6, P7 | Unit: verification status |
| Owner Q1 | Mapping food_id chỉ khi tương đương | AC1 | P2 | Integration: cookHomeAvailable |
| Owner Q2 | Cho phép ESTIMATED eat-out | AC3 | P7 | Unit: 20/20 entries |
| Owner Q3 | Hiển thị PARTIAL kèm ghi chú | AC4 | P11 | Unit: PARTIAL display |

## Điều chỉnh Owner (2026-12-05)

1. **Dedup:** Bảo toàn đồng thời Cook Home + Eat Out cho cùng món. Một món xuất hiện 1 lần với đầy đủ cả hai path.
2. **PARTIAL:** Không hiển thị subtotal như tổng chi phí. Chỉ hiển thị khi có cơ sở ước tính hợp lý.
3. **20 recipes:** Chấp nhận tạo mới vì 30 authored không tương đương ngữ nghĩa. Không trùng lặp.
4. **Migration idempotent:** INSERT IGNORE / IF NOT EXISTS, rollback sạch, không duplicate khi chạy lại.
5. **Dữ liệu có cơ sở:** Giá, dinh dưỡng phải có nguồn tham khảo. Không tạo dữ liệu giả.

## Bước tiếp theo

- Đang chờ: Owner duyệt plan
- Việc cần làm: `py -3.12 D:/FoodAI/.agents/scripts/gate.py approve CATALOG-COMPLETION-01 plan`
- Cập nhật lần cuối: 2026-12-05 00:00, Claude Code
