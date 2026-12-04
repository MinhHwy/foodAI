---
task: CATALOG-COMPLETION-01
stage: implement
owner: Duy Anh
started_at: 2026-12-05 00:15
status: approved
approved_by: Duy Anh
approved_at: 2026-12-05 04:02 +0700
content_hash: sha256:604ea649d2cb2f21
inputs:
  01-requirement.md: sha256:b980a78d013df4ad
  03-plan.md: sha256:8bfd20e641d556c1
---

# CATALOG-COMPLETION-01 · Implement

## 1. Tiến độ

| Bước | Trạng thái | Lệnh kiểm tra và kết quả | Log |
|---|---|---|---|
| P1 | ✅ xong | 26 ingredients (ID 100–125) | `20261205_catalog_completion_01_forward.sql` |
| P2 | ✅ xong | 20 recipes yolo-*-v1, food_id 22–41 | ditto |
| P3 | ✅ xong | 128 recipe_ingredients via JOIN | ditto |
| P4 | ✅ xong | 60 recipe_steps (3 per recipe) | ditto |
| P5 | ✅ xong | rollback script | `20261205_catalog_completion_01_rollback.sql` |
| P6 | ✅ xong | 26 price entries (ID 100–125), total 76 | `cook-home-prices.v1.json` |
| P7 | ✅ xong | 8 eat-out prices added, 20/20 priced | `eat-out-prices.v1.json` |
| P8 | ✅ xong | SHA256 `3a06363e…` in local application.properties and eligibility test fixture | `evidence/implement-oil-conversion.json` |
| P9 | ✅ xong | SHA256 `722e4d2f…` in EatOutPriceCatalog.java | `evidence/implement-eatout-update.json` |
| P10 | ✅ xong | dedup cookHomeFoodIds + eat-out fallback by food nameVi | `NextMealRecommendationService.java` |
| P11 | ✅ xong | PARTIAL hiển thị "(ước tính)" | `recommendations.js` L355 |
| P12 | migration xong; live acceptance pending | Migration đã áp dụng ở Test trước; không chạy lại trong hotfix | `05-test-report.md` |
| P13 | ✅ xong | PARTIAL acceptance + "(ước tính)" label test | `recommendations.test.cjs` |

## 2. File đã thay đổi

| Submodule | Nhánh | File |
|---|---|---|
| database | duyanh_closebeta | `Database/migrations/drafts/20261205_catalog_completion_01_forward.sql` |
| database | duyanh_closebeta | `Database/migrations/drafts/20261205_catalog_completion_01_rollback.sql` |
| backend | duyanh_closebeta | `backend/src/main/resources/data/cook-home-prices.v1.json` |
| backend | duyanh_closebeta | `backend/src/main/resources/data/eat-out-prices.v1.json` |
| backend | duyanh_closebeta | `backend/src/main/java/.../NextMealRecommendationService.java` |
| backend | duyanh_closebeta | `backend/src/main/java/.../EatOutPriceCatalog.java` (SHA256 only) |
| frontend | duyanh_closebeta | `frontend/js/pages/recommendations.js` |
| frontend | duyanh_closebeta | `frontend/tests/recommendations.test.cjs` |

Kết quả `scope.py --stage implement`: OK, `evidence/implement-timestamp-scope.log`. Script chỉ nhận diện workspace work/ ở cấu trúc hai repo độc lập; file sản phẩm thực tế được kiểm tra theo nhánh/diff foodAI và phạm vi hotfix bên dưới.

## 3. Kết quả test cuối

| Submodule | Lệnh | Kết quả (pass/fail/skip) | Log |
|---|---|---|---|
| backend | `mvnw -Dtest=NutritionCalculatorTest,FoodDiaryServiceTest,OwnershipTest test` | 14/14 pass | BUILD SUCCESS |
| frontend | `npm test` | 244/244 pass | duration 621ms |
| backend hotfix hiện tại | `mvnw.cmd -Dtest=CookHomeContractTest,CookHomePriceCatalogEligibilityTest test` | **9/9 pass, 0 fail/error/skip** | `evidence/implement-timestamp-after.log` |

Hai dòng regression cũ là evidence tái sử dụng; không chạy full regression trong hotfix.

## 3b. Bộ test case Excel (chỉ task size S)

Làm ở giai đoạn test.

## 4. Migration

- Forward: `20261205_catalog_completion_01_forward.sql` (26 ingredients, 26 nutrition refs, 20 recipes, 128 recipe_ingredients, 60 recipe_steps)
- Rollback: `20261205_catalog_completion_01_rollback.sql` (DELETE by yolo-* key pattern)
- Idempotent: INSERT IGNORE throughout
- Đã chạy trên staging trong giai đoạn Test trước; preservation được xác minh lại tại `05-test-report.md` mục 7. Hotfix này không truy cập/migration database.

## 5. Ghi chú cho người review

1. **Eat-out lookup fix (critical)**: Cook-home dishes couldn't find eat-out prices because recipe key (`yolo-banh-bao-v1`) doesn't match eat-out catalog key (`banh_bao`). Fixed by adding fallback lookup using `food.nameVi` from `foodRepo.findAll()`.
2. **Ingredient IDs 100–125**: Explicitly assigned to avoid collision with existing max ID ~82. `INSERT IGNORE` ensures idempotency.
3. **PARTIAL display**: Frontend shows "(ước tính)" for PARTIAL status; null lower/upper correctly falls through to "Chưa có giá tham khảo".
4. **Dedup**: `loadEatOutCandidates` skips foods already covered by cook-home recipes. Cook-home cards still show both Cook Home and Eat Out buttons via eat-out price lookup.
5. **Branch hiện tại**: `feat/CATALOG-COMPLETION-01`; bảo toàn toàn bộ thay đổi chưa commit từ checkpoint.
6. **application.properties**: Contains updated cook-home SHA256 hash — gitignored, MUST NOT be committed.

## 6. Phát sinh

- Phát hiện và sửa bug eat-out lookup mismatch (xem mục 5.1)

### 6.1 BUG-CATCOMP-01 remediation (reopen Implement)

- **Root cause**: Entry 113 (`yolo-fish-sauce`) had `conversionFactors: { "ML": 1 }` with `conversionBasis: "1g nước mắm ≈ 1ml nước mắm"`, but `estimationBasis` in sources did not contain this string. Validation at [CookHomePriceCatalog.java:129](foodAI/backend/src/main/java/com/foodai/backend/recommendation/CookHomePriceCatalog.java#L129) requires `estimationBasis.contains(conversionBasis)` for ESTIMATED entries with conversions.
- **Fix**: Removed `conversionFactors` and `conversionBasis` from entry 113. All 20 recipes using fish sauce specify unit `G` — no ML conversion is needed. This avoids fabricating provenance for an unnecessary conversion.
- **Hash update**: Catalog SHA256 changed from `d21861b1…` → `67b28212a49e321c69d523b452960d94c68c12e7fa8b6d538007463370f8f7ad`. Updated in `application.properties` and test pin in `CookHomePriceCatalogEligibilityTest.java`.
- **Line endings**: Normalized `cook-home-prices.v1.json` to LF to ensure raw and runtime-normalized hashes match.
- **Scan of other entries**: Only 1 other entry (`data03-water`) has `conversionFactors`; its provenance is valid (estimationBasis contains conversionBasis). No other entries affected.
- **Validation**: CookHomeContractTest (2/2), CookHomePriceCatalogEligibilityTest (6/6), plus 14/14 existing backend tests — all pass.

### 6.2 BUG-CATCOMP-02 — Timestamp hotfix theo yêu cầu Owner

- Gate Implement kiểm tra lại: OK; artifact đã được reopen về draft trước khi sửa. Không lập Plan mới theo chỉ thị Owner.
- Chỉ sửa `updatedAt` của 26 entries ID 100–125 và 26 `sources[].updatedAt` đi kèm trong `cook-home-prices.v1.json`: từ `2026-12-05T00:00:00Z` sang **`2026-12-04T20:37:39Z`**, lấy trực tiếp từ `datetime.now(timezone.utc)` lúc cập nhật (03:37:39 ngày 05/12 +07).
- Đồng bộ source timestamp là cần thiết: parser yêu cầu source updatedAt không sau entry updatedAt. Không thay đổi nguồn, estimation basis, giá, verification status hoặc Java business logic.
- So sánh trước/sau khẳng định 50 entries cũ giữ nguyên; chỉ 52 trường timestamp thuộc 26 entries mới thay đổi. `validUntil` giữ nguyên `2026-12-31T23:59:59Z`, sau thời điểm cập nhật. Giữ nguyên region/state/unit và mọi điều kiện validation/eligibility.
- Pin normalized SHA256 mới: **`e38abe7f6915e17edeaa0f10c5f4b763a0e70d6ba0c3ae704e2dc65910a40fc1`**. Đã cập nhật `backend/config/application.properties` (private, ignored; không commit) và fixture `CookHomePriceCatalogEligibilityTest.java`.
- Thêm regression `all76PackagedPricesAreEligibleAtCurrentSystemTime`: chạy production parser/find cho toàn bộ 76 entries tại `Instant.now()`. Trước sửa: 7 tests, 1 fail đúng `yolo-wheat-flour` chưa eligible (`implement-timestamp-before.log`). Sau sửa: eligibility 7/7 và contract 2/2 PASS (`implement-timestamp-after.log`). Các test từ chối future/expired timestamp vẫn PASS.
- Probe trên catalog đã copy vào `target/classes`, đọc pin local thực tế: `available=true parsed=76`, **eligible 76/76** tại `2026-12-04T20:37:58Z` (`implement-timestamp-runtime.log`). Đây là validation artifact runtime, chưa phải live HTTP của Backend đang chạy.
- Evidence sửa dữ liệu và pin: `implement-timestamp-update.log`. Không sửa 05-test-report ở stage Implement, không restart Backend hoặc chạy live acceptance của stage Test trong lượt này.
- Hoàn thành 6/6 mục hotfix. Không migration, không full regression, không tự approve/commit/push.

### 6.3 BUG-CATCOMP-03 — Recipe loader remediation

- Gate Implement OK; branch `feat/CATALOG-COMPLETION-01`. Phạm vi bổ sung loader/lookup và regression theo chỉ thị trực tiếp Owner; không lập Plan mới, không sửa giá/UI/migration.
- Nguyên nhân: `JdbcRecommendationCatalog.loadSelected` dùng SQL LIMIT 31 và cắt còn `RecommendationEngine.CANDIDATE_LIMIT=30`. Đây là sự rò rỉ giới hạn tìm tổ hợp menu vào tầng truy cập catalog: 30 authored recipes chiếm hết slot, 20 YOLO bị loại.
- Bỏ cả hai giới hạn khỏi JDBC catalog. Không thay 30 bằng 50; mọi published recipe hợp lệ được hydrate, vẫn giữ publication/permission, provenance và giới hạn lines/steps từng recipe. Snapshot không đánh dấu truncated chỉ vì vượt 30 nữa.
- Thêm `RecommendationCatalog.loadDish`, JDBC override SELECT identity bằng bind parameters foodId/recipeId (kết hợp cả hai nếu có), chỉ published/permission_verified và food PUBLISHED; chọn recipe đầu theo ID nếu food có nhiều recipes, rồi hydrate đúng selected ID. Cook Home dish dùng đường này qua adapter, không phụ thuộc menu shortlist. Default implementation giữ tương thích các catalog in-memory.
- Rà soát có trọng điểm: selected-recipe recalculation và chain loader dùng chung hydration nên cũng hết giới hạn catalog 30. `RecommendationEngine` vẫn giới hạn 30 candidates/beam/expansion để giữ ngân sách tìm tổ hợp. `CookHomeService.recommend` vẫn giới hạn 30 cho tìm menu (21 selected khi recalculation); không áp dụng cho dish lookup. NextMeal đọc toàn catalog, ranking, limit kết quả, dedup và hai path giữ nguyên. Không đổi pagination/request limit.
- Files sửa lượt này: `RecommendationCatalog.java`, `JdbcRecommendationCatalog.java`, `CookHomeCatalogAdapter.java`, `CookHomeService.java`; tests `JdbcRecommendationCatalogTest.java`, `CookHomeSingleDishTest.java`, `NextMealRecommendationServiceTest.java`.
- Regression catalog với 50/75/125 recipes kiểm toàn bộ entries còn truy cập được, gồm 30 đầu và nhóm 20 tiếp theo; lookup identity ngoài 30 có bind parameters/publication checks. Cook Home success/pantry/allergy/not-found tests chuyển sang direct lookup; menu engine giữ behavior cũ.
- `implement-loader-core.log`: **59/59 PASS** (JDBC 31, CookHomeSingleDish 4, CookHomeService 6, RecommendationEngine 18). Đây là unit doubles, chưa xác nhận live API/staging ở stage Implement. Evidence lỗi trước remediation: `live-cook-home.json`, `live-recipe-limit.log` của Test.
- `implement-loader-final.log`: **66 tests, 65 PASS / 1 FAIL, 0 errors/skip**. NextMeal test đã sửa fixture cùng foodId=39 cho hai path và kỳ vọng một card dedup; kiểm mạnh thêm eat-out price khác null phát hiện blocker bên dưới. Không bỏ/nới assertion. Các lần chạy trung gian có fixture mocks cũ sai đường load đã sửa; log final là kết quả hiện hành.
- **BUG-CATCOMP-04 — High/P1, blocker Eat Out**: production `EatOutPriceCatalog.loadDefault()` báo `Invalid or unpinned Eat Out catalog` (`implement-loader-eatout-blocker.log`). Hash khớp pin, nhưng root `updatedAt=2026-12-04T00:00:00Z` trong khi 8 entries mới có `retrievedOn=2026-12-05`; parser cấm retrievedOn sau ngày update. NextMeal catch lỗi load nên không có giá Eat Out. Không phải lỗi do loader mới; chưa được evidence trước đây xác nhận PASS live. Owner cấm sửa catalog giá trong lượt này nên giữ nguyên và báo blocker, không nới validator.
- Scope script OK (`implement-loader-scope.log`), lưu ý script workspace không nhận diện diff nested repo đầy đủ; file thực tế được kiểm theo scope Owner nêu ở trên. Không full regression, restart/live Test, commit/push/approve.

### 6.4 BUG-CATCOMP-04 và kiểm tra dữ liệu mới — hoàn tất

- Owner đã cho phép sửa dữ liệu/metadata catalog mới trong Implement draft. Gate Implement kiểm tra lại OK, nhánh vẫn `feat/CATALOG-COMPLETION-01`; giữ mọi thay đổi checkpoint, không approve/push.
- Root Eat Out `updatedAt` được cập nhật theo system clock thành **2026-12-04T20:53:21Z** (03:53:21 ngày 05/12 +07). Giữ `retrievedOn=2026-12-05` của 8 estimates mới; đó là ngày local của việc tạo/tra cứu, không backdate thành ngày 04 để ép parser. Parser so sánh ngày theo Asia/Bangkok. `validUntil` giữ nguyên, chưa hết hạn.
- Phát hiện thêm cùng nhóm schema/provenance: 8 entries mới có `sourceUrl=null`, parser bắt buộc HTTPS. Bổ sung URL đã tra cứu làm **ngữ cảnh món/menu**, mở rộng estimationBasis ghi rõ giá vẫn là Owner-authorized AI-assisted estimate, không phải giá quan sát/xác minh tại URL. Không biến URL ngữ cảnh thành bằng chứng cho khoảng giá; không sao chép giá mới hoặc nâng ESTIMATED thành VERIFIED.
- Nguồn ngữ cảnh: [Vietnam Tourism — Vietnamese rolls](https://vietnam.travel/things-to-do/10-delicious-vietnamese-rolls/) cho bánh khọt/gỏi cuốn; [Madame Lân](https://www.madamelan.com.vn/en/news/experience-vietnamese-cuisine-at-madame-lan-restaurant-da-nang.html) cho bún chả/gà nướng và chỉ ngữ cảnh menu Đà Nẵng chung cho cá chiên; [KFC menu](https://kfcvietnam.com.vn/menu/detail) cho gà rán; [Vietnam Tourism authority article](https://vietnamtourism.gov.vn/en/post/18886) cho nem nướng (search index có mô tả, direct fetch hiện chỉ trả footer); [Caramelized pork and eggs](https://en.wikipedia.org/wiki/Caramelized_pork_and_eggs) cho thịt kho trứng. Các nguồn này không được tuyên bố xác minh giá Đà Nẵng. Chi tiết mapping lưu `implement-eatout-update.json`.
- Eat Out SHA256 normalized mới **`722e4d2fdfe56f3c24e0335d036610d430cae53e2adb4a4c91fee925d31625d8`**, cập nhật constant pin. 12 entries cũ giữ nguyên toàn bộ; tất cả 20 giá min/max giữ nguyên. Giữ schema/validator nghiêm ngặt, không sửa logic parser.
- Thêm `EatOutCatalogEligibilityTest`: production parser load đủ 20, lookup bằng canonical key và tên Việt đủ 20/20 tại system time; từ chối sai region, trước updatedAt và tại expiry. Test fail trước sửa (`implement-eatout-before.log`); PASS sau sửa.
- Kiểm tra có trọng điểm dữ liệu mới bằng `NewCatalogDataProbe` trong scratch: xác minh staging identity thực tế trước SELECT; gọi production JDBC loader/recipe validation, direct lookup và CookHomeService calculation, Eat Out food-name fallback. Không HTTP, không startup/restart, không migration/write database. Ban đầu probe dùng recipe title có suffix thay vì food name: đã sửa probe theo đúng fallback production, không đổi dữ liệu để khớp test.
- Probe phát hiện các YOLO recipes chứa dầu ăn theo G trong khi quote dầu hiện có theo ML, thiếu conversion metadata khiến Cook Home PARTIAL. Đã xử lý dữ liệu hỗ trợ recipes mới theo authorization Owner: **chỉ entry 19 dầu ăn được mở rộng metadata conversion, không đổi giá**, giữ 76 entries và eligibility. 75 entries khác byte-equivalent về nội dung; 26 quotes mới không bị sửa trong lượt này.
- Conversion estimate: `G -> ML = 1.086957`, nghịch đảo làm tròn 6 chữ số của hệ số **0.920 g/ml** đã có trong `DataAlgorithmConversions`. [FAO/INFOODS Density Database v2](https://www.fao.org/fileadmin/templates/food_composition/documents/density_DB_v2_0_01.pdf) cung cấp các giá trị dầu quanh mức này; ghi rõ đây là ước tính, thay đổi theo loại dầu/nhiệt độ, không phải đo sản phẩm. Thêm conversionBasis nguyên văn vào estimationBasis, cập nhật timestamp nguồn/entry bằng clock thực tế. Không thêm provenance OBSERVATION/VERIFIED giả, không thay đổi Java validation/business logic.
- Cook Home pin cuối **`3a06363e4ddd720eca8cf40fca33b7a50e0671f0046da0cd72234877767e18f4`**, cập nhật local application.properties (ignored, không commit) và test fixture. Bảo toàn **76/76 valid + eligible**, toàn bộ giá/unit/basisQuantity/packSize cũ giữ nguyên. Evidence `implement-oil-conversion.json`; assertion so sánh trước/sau xác nhận 75 entries khác không đổi.
- Kết quả probe cuối (`implement-new-data-validation.log`): **50 published recipes load được, gồm 30 authored; 20/20 YOLO direct lookup thành công; Cook Home cả 20 có COMPLETE cost/missingPriceCount=0; Eat Out mapping 20/20; 128 lines có nutrition reference hợp lệ và 60 steps**. Không suy ra browser acceptance từ probe; Test vẫn phải restart và nghiệm thu HTTP/UI.
- Targeted regression cuối: **75/75 PASS, 0 failures/errors/skips**, gồm toàn bộ **66/66** suite loader/CookHome/NextMeal/menu engine trước đó, **Eat Out 1/1**, **Cook Home eligibility 8/8**. Regression mới dầu ăn kiểm quy đổi 10g → 10.869570ml và ESTIMATED. Lệnh: `mvnw.cmd -Dtest=JdbcRecommendationCatalogTest,CookHomeSingleDishTest,CookHomeServiceTest,NextMealRecommendationServiceTest,RecommendationEngineTest,EatOutCatalogEligibilityTest,CookHomePriceCatalogEligibilityTest test`; log `implement-eatout-final.log`.
- Phạm vi sửa lượt này: Eat Out JSON + pin constant, Cook Home JSON (conversion metadata entry 19) + local pin/test pin, test mới Eat Out và test dầu ăn. Không UI, SQL/migration, refactor, dependency install hoặc full regression. Scope script OK (`implement-eatout-scope.log`); như đã ghi, script không thay thế kiểm tra diff nested repo.
- BUG-CATCOMP-03/04 đã xử lý ở Implement; không còn blocker trong targeted validation hiện tại. Không mở remediation cho lỗi nhỏ ngoài scope. Excel dependency và browser PARTIAL vẫn thuộc checkpoint Test, không tự trình bày là đã chạy.

## Bước tiếp theo — hiện hành

- **Implement draft sẵn sàng để Owner duyệt lại.** Lệnh: `& 'D:/Py env/python.exe' .agents/scripts/gate.py approve CATALOG-COMPLETION-01 implement`.
- Sau approval và gate Test hợp lệ: restart Backend để nạp loader và hai catalog/pin mới; tiếp tục live acceptance trong 05 cho Cơm gà/Cơm tấm, Cook Home/Eat Out, dedup, PARTIAL và fail-safe. Tái sử dụng toàn bộ evidence hợp lệ; không migration/full regression.
- Không sửa 05-test-report trong lượt Implement, không tự approve/commit/push. Không commit scratch chứa credential/backup. Cập nhật: 2026-12-05 03:57 +07, Codex.

### Bước tiếp theo trước BUG-CATCOMP-04 (đã thay thế)

- **Checkpoint hiện hành: Implement vẫn draft, chưa đạt toàn bộ targeted regression do BUG-CATCOMP-04.** Owner cần cho phép remediation metadata/provenance Eat Out catalog trong Implement để xử lý blocker; không tự sửa khi đã được chỉ thị giữ nguyên catalog giá.
- Sau xử lý: chạy lại targeted NextMeal/Dedup/Eat Out và các test bị ảnh hưởng; trình Owner duyệt Implement. Chưa chuyển Test hoặc approve.
- Phần loader đã hoàn thành; sau Implement approval cần restart và live retest 30 authored/20 YOLO, Cơm gà/Cơm tấm, hai path, dedup và PARTIAL theo checkpoint 05. Không migration/full regression.
- Cập nhật checkpoint: 2026-12-05 03:50 +07, Codex.

### Hướng dẫn bàn giao trước BUG-CATCOMP-03 (đã thay thế)

- Chờ Owner duyệt lại artifact Implement draft này bằng `& 'D:/Py env/python.exe' .agents/scripts/gate.py approve CATALOG-COMPLETION-01 implement`.
- Sau approval và gate Test hợp lệ: restart Backend để nạp dữ liệu mới, tiếp tục targeted live acceptance còn pending tại checkpoint 05; tái sử dụng evidence còn hợp lệ, không chạy lại migration/full regression.
- Cập nhật lần cuối: 2026-12-05 03:38 +07, Codex.
