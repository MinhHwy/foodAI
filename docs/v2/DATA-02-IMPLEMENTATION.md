# DATA-02 — Implementation and verification

Ngày: 16/11/2026. Branch `duyanh_closebeta`, baseline HEAD `5a7db9b3`.

**Đã triển khai nền tảng backend và migration staging; chưa có dữ liệu recipe/giá production được duyệt.** Có thể tiếp tục REC-01 ở mức contract/thuật toán/test, nhưng chưa đủ điều kiện hứa thực đơn thật theo ngân sách. Live USDA trong module mới chưa kiểm chứng vì `USDA_API_KEY` MISSING; không tạo key giả hoặc dùng key Places.

## 1. Architecture và phạm vi

Đã đọc DATA-01/MAP-07, baseline SQL, entities/repositories và test MVP. Giữ nguyên các file untracked sẵn có `DATA-01-SOURCE-RESEARCH.md`, `MAP-07-AUDIT.md`, `tiles-network-diagnostic.cjs`. Không sửa các file đó, code MVP, credentials, cấu hình Windows/DNS/mạng hoặc AI Service. Không commit/push/merge.

Module độc lập `com.foodai.backend.datafoundation` gồm typed Java records, JDBC repository/importer, USDA client và calculator. Dùng JDBC thay vì thêm JPA entities để **không khiến `ddl-auto=validate` của MVP bắt buộc schema mới trước rollout**. Khi bật module, repository kiểm tra staging scope và SELECT các cột bắt buộc của sáu bảng trước nhận import. CHECK/FK/unique của MySQL bảo vệ phía DB; đây không phải Hibernate schema validation cho model JDBC. Không đổi `Food` hoặc các bảng recognition/diary.

Module mặc định tắt. Bật qua property `foodai.data02.enabled=true` hoặc biến môi trường tiến trình `FOODAI_DATA02_ENABLED=true` sau migration. Không sửa launcher/config local hiện có. Bean import có guard cứng cho `jdbc:mysql://127.0.0.1:3306/foodai_staging` và `SELECT DATABASE(),@@port`; chưa có đường ghi production.

Không thêm public HTTP write API: các method import chỉ dành cho trusted backend workflow được review, không cho browser tự khai báo đã có license. RecipeCalculator và UsdaClient có thể dùng trong engine sau này; lần này không xây recommendation controller/UI/engine.

## 2. Files changed / added

Tất cả file dưới đây **được thêm mới**:

| File | Vai trò |
|---|---|
| `backend/src/main/java/com/foodai/backend/datafoundation/DataModel.java` | Ingredient, Recipe, RecipeLine, Nutrition, Price, Provenance, enums/state và validation |
| `backend/src/main/java/com/foodai/backend/datafoundation/DataRepository.java` | JDBC import có transaction, staging guard, resolve identity chính xác, duplicate constraints, schema SELECT checks |
| `backend/src/main/java/com/foodai/backend/datafoundation/RecipeCalculator.java` | Quy đổi có căn cứ, nutrition/cost coverage từng chỉ số và mỗi khẩu phần |
| `backend/src/main/java/com/foodai/backend/datafoundation/UsdaClient.java` | Bounded HTTP adapter, explicit energy mapping, sanitized errors và TTL cache |
| `backend/src/main/java/com/foodai/backend/datafoundation/DataFoundationConfiguration.java` | Opt-in beans, environment USDA key, không tự migrate hoặc gọi upstream |
| `backend/src/test/java/com/foodai/backend/datafoundation/DataFoundationTest.java` | 13 unit/mock tests, dữ liệu tổng hợp TEST_ONLY |
| `backend/src/test/java/com/foodai/backend/datafoundation/Data02StagingIntegrationTest.java` | Opt-in JDBC test, fixture transaction rollback, không tạo Spring DB context production |
| `Database/migrations/drafts/20261116_data02_forward.sql` | Sáu CREATE TABLE additive, không seed |
| `Database/migrations/drafts/20261116_data02_rollback.sql` | Rollback sáu bảng mới trống, chỉ qua guarded runner |
| `Database/tools/data02_staging.py` | Inspect/apply/rollback guard, backup, receipt ownership, schema signatures, row hashes |
| `Database/tools/data02_test.py` | Chạy test staging với env riêng, không in credentials, xác minh row hashes |
| `docs/v2/DATA-02-IMPLEMENTATION.md` | Báo cáo này |

Không thay fresh MVP baseline SQL: default module tắt vẫn tương thích baseline cũ; clone mới muốn bật DATA-02 phải chạy migration additive theo guard sau khi đã có schema staging. Không chạy lại baseline lên DB tồn tại.

## 3. Data model và provenance

| Bảng | Nội dung / invariants |
|---|---|
| `ingredients` | key unique, name, RAW/COOKED/UNKNOWN; unique source + external ID |
| `recipes` | key unique, optional food_id FK foods RESTRICT, yield >0, DRAFT/PUBLISHED/ARCHIVED; imports chỉ tạo DRAFT |
| `recipe_ingredients` | FK recipe/ingredient RESTRICT, quantity >0, G/KG/ML/L/PIECE; unique recipe + ingredient |
| `recipe_steps` | FK recipe RESTRICT, step_number >0, unique recipe + order |
| `nutrition_references` | FK ingredient, basis_grams=100, nullable kcal/protein/fat/carbs, state, explicit energy_method; unique ingredient/source/record/method |
| `ingredient_reference_prices` | FK ingredient, amount ≥0, basis_quantity >0, unit, VND, region, observed_at; reference_only=true; unique ingredient/source/record |

Ingredient/recipe/nutrition/price có source_name, source_record_id, source_url, license_code, permission_verified, source_updated_at nullable và retrieved_at bắt buộc. URL nguồn phải HTTPS, không credentials hoặc query API-key. Unknown source date giữ NULL, không thay bằng thời điểm fetch. `UNKNOWN`/`UNVERIFIED` license bị validation từ chối; quyền cần được trusted reviewer xác nhận, boolean không tự chứng minh quyền pháp lý.

Recipe lines/steps kế thừa provenance của recipe document, không chép source riêng từng đoạn chưa rõ quyền. DB permission CHECK chỉ yêu cầu attestation true; validation trusted-import layer và review dữ liệu vẫn bắt buộc. Chưa có workflow UI lưu reviewer/permission document chi tiết; cần thêm trước untrusted/admin HTTP imports.

Không fuzzy-match food hay ingredient. `importRecipe` yêu cầu ingredient_key đã có; foodId nếu cung cấp phải FK hợp lệ và do người review chọn. Không UPDATE/UPSERT để ghi đè record cũ. Duplicate bị unique constraint từ chối. Recipe mới là DRAFT; chưa có API publish, archive hoặc chỉnh sửa catalog này.

## 4. USDA integration

Tham chiếu [API chính thức](https://fdc.nal.usda.gov/api-guide/) và dữ liệu/giấy phép đã nghiên cứu trong [DATA-01](DATA-01-SOURCE-RESEARCH.md).

- Backend GET theo **fdcId**, endpoint cố định `https://api.nal.usda.gov/fdc/v1/food/{id}`; key lấy từ **`USDA_API_KEY`**, truyền bằng `X-Api-Key`, không đưa vào URL/frontend/source.
- Connect timeout 3 giây, deadline toàn bộ response 6 giây, stream body giới hạn 512KiB, không follow redirect/retry tự động.
- Lỗi key thiếu, quota 429, 401/403, 404, upstream, timeout, interrupted và invalid response được chuyển sang mã lỗi cố định; không gắn cause/raw body/request/key.
- Adapter chỉ nhận Foundation hoặc SR Legacy với foodNutrients per100g; Branded/FNDDS chưa hỗ trợ để tránh nhập nhầm basis. Chưa suy luận serving label hay quy đổi nguồn không rõ basis.
- Nutrient IDs: protein 1003, fat 1004, carbs 1005, energy method explicit LEGACY1008/GENERAL2047/SPECIFIC2048. Configuration chọn **ATWATER_SPECIFIC**; nếu không có đúng nutrient/unit thì NULL, không fallback hoặc cộng hai energy. Chỉ nhận G cho macros và KCAL cho energy.
- Caller truyền **reviewed FoodState** RAW/COOKED/UNKNOWN; không auto phân loại từ tên mô tả, không chọn thực phẩm thay thế cho món Việt. Sai equivalence mà người review khai báo vẫn là rủi ro dữ liệu, không thể giải quyết bằng client HTTP.
- Provenance CC0-1.0, source ID và detail URL, retrievedAt; publicationDate khi parse được ghi sourceUpdatedAt; ngày không rõ giữ NULL. Record version/release snapshot sâu hơn chưa có.
- Cache memory tối đa 200 records theo fdcId + reviewed state, default TTL 24 giờ (constructor giới hạn tối đa 7 ngày); hết TTL fetch lại, lỗi không cache; không trả stale ngầm. Fetch là method nội bộ chủ động, không có hook menu/page load. Synchronization tránh cache stampede trong một process, nhưng serialize requests; không phải distributed quota/cache.

**Live integration mới: NOT RUN.** `USDA_API_KEY` trong môi trường kiểm tra đang MISSING. Không yêu cầu nhập lại key khác, không sửa credentials local và không tự đăng ký key. Adapter không gọi upstream lúc startup. Kết quả live DATA-01 bằng DEMO_KEY là bằng chứng lịch sử riêng, không được coi là test client DATA-02.

## 5. Recipe pilot

**Không nhập recipe production.** Chưa có tài liệu recipe được cấp quyền, đủ yield, quantity/unit và steps để chốt pilot. Không sao chép TheMealDB/BBC hoặc ảnh.

Cơ chế pilot hiện có là typed import + validation:
`importIngredient` → ingredient IDs rõ ràng → `importRecipe` → lines + steps trong một transaction → DRAFT. `importNutrition` và `importPrice` nhận provenance được review, không tự viết vào foods.

Fixtures đặt trong Java tests, source `example.invalid`, tên và license TEST_ONLY/SYNTHETIC_TEST_ONLY. Unit fixtures không dùng DB. Integration fixture chỉ INSERT tạm trong transaction staging và rollback toàn bộ, không commit/publish; số hàng cuối cùng của sáu bảng mới vẫn bằng 0. AUTO_INCREMENT có thể tăng khi INSERT rollback; đó không phải dữ liệu catalog hoặc rollback identity sequence. Không tải source data hoặc chạy crawler.

## 6. Nutrition / cost calculation

- Quantity G/KG quy về grams; ML/L/PIECE không tự thành grams. Chỉ nhận gramsPerUnit khi có `Conversion` với provenance đã được review; conversion là runtime input, chưa có bảng density/conversion catalog.
- Nutrition per100g nhân edible ingredient mass /100. Chỉ tính khi nutrition state khớp state của nguyên liệu, không UNKNOWN. Không auto dùng RAW cho COOKED.
- Coverage riêng từng metric: kcal, proteinG, fatG, carbsG, costVnd; **EMPTY/COMPLETE/PARTIAL/UNKNOWN**, total chỉ có khi đầy đủ (hoặc rỗng), knownSubtotal riêng. Toàn bộ thiếu giữ NULL; giá trị 0 thực sự được giữ là known.
- Tổng và mỗi khẩu phần lấy từ số servings dương, cộng precision cao trước khi round 2 decimals; PARTIAL không trả perServing total giả, có knownPerServing rõ ràng.
- Giá chỉ tính nếu region khớp, observedAt không tương lai và không stale theo priceMaxAge được caller truyền. Chỉ quy đổi cùng dimension G/KG, ML/L, PIECE; không đoán giá/kg từ giá/lít hoặc size mỗi chiếc.
- Result gắn `referenceOnly=true` và basis `INGREDIENT_ESTIMATE_NOT_MEASURED_COOKED_RECIPE`. Không giả định retention/cooking yield, edible fraction, dầu hút vào hoặc nước bỏ đi; caller cần cung cấp lượng edible thực dùng. Chưa có engine kiểm soát calorie/budget hoặc lời hứa giá checkout/shop.

## 7. Migration staging và backup thực tế

**Database thực sự:** TCP **127.0.0.1:3306/foodai_staging**. Xác nhận bằng endpoint cố định, `SELECT DATABASE(),@@port,@@server_uuid`; không kết nối production foodai.

Lệnh dùng từ `D:\FoodAI`:

```powershell
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data02_staging.py
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data02_staging.py --apply
# Chỉ khi cả sáu bảng do runner tạo vẫn trống và schema/signature khớp receipt:
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data02_staging.py --rollback
```

Trình tự đã chạy: SELECT-only inspect (0/6 bảng) → backup/forward → apply lại **ALREADY_APPLIED**, không ghi → backup/rollback sáu bảng mới đang trống → backup/forward lại → test transaction staging → kiểm tra apply idempotency sau tests **PASS**. Trạng thái cuối: **sáu bảng tồn tại, không có row catalog mới**.

Mỗi thao tác DDL có mysqldump `--single-transaction --no-tablespaces --set-gtid-purged=OFF`, kiểm tra exit/status/file/schema trước khi chạy; xác nhận lại server identity. Backup chỉ staging, không all-databases. Các backup riêng tư nằm dưới **Git-ignore `artifacts/data02/`**, không đưa vào commit/report dưới dạng raw nội dung:

- `before-forward-20261116T105628391844Z.sql`
- `before-rollback-20261116T105708022296Z.sql`
- `before-forward-20261116T105710587531Z.sql`

Receipt/signature và `verification-*.json` cùng thư mục. Backup có thể chứa dữ liệu QA/account hashes: giữ riêng tư dù đã Git-ignore. Backup đã được tạo/kiểm tra schema, **chưa restore thử toàn bộ dump trên instance khác**.

Runner không `USE` để chuyển một connection không đúng DB sang staging. Nếu namespace đã tồn tại ngoài receipt hoặc schema drift/partial migration, dừng, không overwrite. Rollback chỉ DROP đúng sáu bảng được sở hữu, đủ 0 row và FK theo thứ tự ngược; không tắt FOREIGN_KEY_CHECKS/cascade. Nếu đã có dữ liệu thì BLOCKED, phải export/review và lập rollback riêng. MySQL DDL implicit commit: không hứa atomic/transactional DDL rollback; nếu lỗi giữa chừng cần phục hồi có kiểm soát. Không chạy trực tiếp SQL bypass runner.

Hash row dữ liệu **20 bảng cũ** trước/sau từng forward/rollback đều giống nhau. Integration test so sánh **26 bảng** trước/sau cũng giống nhau; không xuất raw rows. AUTO_INCREMENT mới có thể thay đổi từ test như ghi trên, không thuộc row hash. Không UPDATE/DELETE dữ liệu foods, recognition hoặc diary.

## 8. Tests / startup thực tế

| Kiểm tra | Kết quả cuối |
|---|---|
| DATA-02 unit/mock | **13 PASS**, nutrient mapping/energy units, nullable coverage, per-serving, stale/future/region price, dimensions, source/recipe validation, duplicate lines, cache key/expiry, provider errors và production guard |
| Backend DATA-02 + regression Places/nutrition/recognition/diary/MVP HTTP | **62 PASS / 0 failures / 0 errors / 0 skipped**, gồm 13 mới + 49 regression |
| `Data02StagingIntegrationTest` | **1 PASS**, schema/import recipe lines/steps/nutrition/price, duplicate unique và MySQL CHECK; fixture transaction rollback |
| Staging row verification | **26/26 bảng rows unchanged** sau test; raw_data_exported=false |
| Migration forward/idempotency/empty rollback/reapply | **PASS**, backups trước mỗi DDL |
| Spring Boot DATA-02 enabled | **PASS**, launcher hiện có `-ReadOnlyCheck`, pool read-only, Hibernate validate, random port **62194**, datasource guards PASS; owned process đã dừng |
| Frontend/schema `npm test` | **45 PASS / 0 FAIL** |
| Live USDA DATA-02 | **NOT RUN: USDA_API_KEY MISSING** |
| Browser recognition/diary/Maps real services | Không chạy lại; không thay code frontend/AI/MVP |

Test integration ban đầu FAIL vì MySQL CHECK error 3819 được Spring JDBC ánh xạ thành `UncategorizedSQLException`, khác loại exception assertion cũ. Constraint DB hoạt động đúng; chỉ sửa assertion để kiểm tra đúng error code rồi rerun PASS. Không nới CHECK. Một lần khởi động probe dùng nhầm cwd và dừng trước khi tạo process; đã sửa cwd và startup PASS, không phải lỗi backend.

Chạy unit selection:

```powershell
# Trong backend; không DB context production
.\mvnw.cmd -q '-Dtest=DataFoundationTest,GeoapifyClientTest,PlacesServiceTest,PlacesControllerTest,NutritionCalculatorTest,FoodDiaryServiceTest,RecognitionResultIngestionServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,MvpHttpContractTest' test
```

Test staging chỉ opt-in qua helper (đọc credential local hiện có trong bộ nhớ, không sửa hoặc in):

```powershell
# Trong D:\FoodAI
.\foodai-ai-service\venv\Scripts\python.exe -B foodAI/Database/tools/data02_test.py
```

Helper đặt env chỉ cho subprocess Maven; test xác minh URL/selected DB trước ghi fixture, transaction manager rollback, wrapper so sánh hashes toàn bộ bảng. Không chạy integration này trên database khác.

## 9. Known limitations và REC-01 readiness

**Sẵn sàng:** model/contracts, guarded staging schema, typed import DRAFT, nullable calculation, bounded USDA mock-tested client, test fixture rollback. Có thể xây REC-01 algorithm/contract trên test data được gắn nhãn rõ.

**Chưa sẵn sàng cho đề xuất thực đơn thật:** không recipe/quote/nutrition được review trong catalog mới; live USDA key chưa cấu hình; chưa có publication/admin workflow, HTTP recipe/read/import API, aliases/density database, immutable version history, distributed cache/rate budget, price refresh scheduler hoặc recipe cooking-retention model. Chưa implement authorization cho admin import vì chưa expose endpoint; không cho client tự attestation license. Cần review release/version policy trước khi tái nhập cùng external ID, hiện duplicate bị từ chối thay vì sửa lịch sử.

Chỉ hỗ trợ VND và sáu model tối thiểu; không chốt giá cửa hàng hoặc inventory, không import TheMealDB, không đo coverage 20 class, không tự thay thế món Việt bằng item USDA. Nutrition/price uniqueness bảo vệ exact duplicate, không giải quyết semantic duplicates; canonical keys và equivalence vẫn cần review thủ công. Recipe food_id nullable không chứng minh recipe tương đương YOLO class.

Khi tiến tới production cần quyết định mở scope guard và cách rollout riêng có phê duyệt, không tự nới guard hiện tại. Khi dùng nhiều instance phải thêm quota/cache phối hợp. Chỉ bật module local sau staging migration; giữ `ddl-auto=validate`, không bật update/create. DATA-02 không thay thế DATA-01 licensing gates hoặc MAP-07 acceptance criteria.
