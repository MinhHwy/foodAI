# FOODAI MASTER SYSTEM KNOWLEDGE — V0.9

## Checkpoint 2026-12-05 — CATALOG-COMPLETION-01 CLOSED

- Trạng thái: **CLOSED / ALL-APPROVED**. Owner đã duyệt Requirement, Plan, Implement, Test, Review; contract stage không áp dụng. `gate.py validate`: 0 lỗi, 0 cảnh báo. Closure chỉ tích hợp local, chưa push/deploy production.
- Nhánh tích hợp: `duyanh_closebeta`; task branch `feat/CATALOG-COMPLETION-01`, commit `74520a423874a923132dcd2aefd812e6f1317269`, merge `6e52601bae688b55c2e7bc708e970d18d22f2ab6`. Giữ lịch sử Phase F và FE Quick Fix `e5a3014`; không rewrite lịch sử.
- **20/20 YOLO foods hỗ trợ Cook Home và Eat Out**; **50 recipes = 30 authored + 20 YOLO**. Giữ authored recipes food_id=NULL; không giới hạn Recommendation chỉ trong YOLO.
- **Cook Home 76/76 eligible**, **Eat Out 20/20 eligible tại thời điểm acceptance 2026-12-05**. Giá là ESTIMATED trong DN_PILOT, không phải giá cửa hàng đã xác minh; có hạn dùng cuối 2026-12, phải kiểm eligibility theo thời điểm sử dụng.
- Recipe loader đọc đầy đủ published recipes hợp lệ, không hardcode catalog size 30/50. Direct lookup theo food/recipe ID dùng bind parameters và publication filters. Search budget/menu ranking và giới hạn kết quả hiển thị giữ nguyên.
- Dedup giữ một card/canonical food và cả hai path; COMPLETE hiện chi phí đầy đủ. PARTIAL không dùng knownSubtotal như tổng; khi chưa có estimate tổng hợp lý vẫn fallback chưa có giá. Nutrition thiếu giữ null/Discovery. Consumption và purchase có nhãn riêng.
- **BUG-CATCOMP-01/02/03/04 CLOSED**, bổ sung metadata quy đổi dầu ăn có cơ sở, không nới validation.
- Evidence: **75/75 targeted tests PASS**, **20/20 live HTTP** (Cook Home COMPLETE, Eat Out mapping, Decimal cost checks), UI Cơm gà/Cơm tấm có 7 nguyên liệu/3 bước và hai hành động; fail-safe 404, không duplicate. Tái sử dụng evidence, không chạy lại migration/full regression khi closure.
- Bảo toàn 30 authored toàn hàng và 29 bảng ngoài catalog tại thời điểm migration; final preflight 28/29 fingerprints khớp, audit_logs đã thay đổi sau hoạt động QA — không tuyên bố audit logs bất biến.
- **Backlog P2 được Owner chấp nhận defer:** lời giải thích PARTIAL fallback; QA Excel workbook (JSON 9 cases và evidence có sẵn, chưa build/merge vì thiếu openpyxl). Excel là yêu cầu workflow được defer rõ ràng cho task này, không gọi là vốn không bắt buộc.
- Cook Home pin: `3a06363e4ddd720eca8cf40fca33b7a50e0671f0046da0cd72234877767e18f4`; Eat Out pin: `722e4d2fdfe56f3c24e0335d036610d430cae53e2adb4a4c91fee925d31625d8`. Pin Cook Home trong config local ignored; khi deploy phải cấu hình pin đúng, không commit credentials/properties riêng tư.
- Evidence/artifact công khai đã lưu trong `foodAI/docs/tasks/CATALOG-COMPLETION-01/`; nguồn workflow canonical vẫn `D:/FoodAI/work/CATALOG-COMPLETION-01/`. Workspace root không có Git repo. Scratch, token, backup riêng tư bị loại khỏi commit. Repo AI service có thay đổi từ trước, không chạm tới.

Các checkpoint cũ bên dưới là lịch sử; số coverage 12 Eat Out/30 recipes trong lịch sử không phải baseline hiện hành.


## Checkpoint 2026-12-04 — FE Quick Fix closure

`FE-CARD-PRICE-01`: CLOSED / ALL-APPROVED theo gate; commit local `e5a3014` trên `fix/FE-CARD-PRICE-01`, chưa push. Chỉ 3 file FE: recommendationDishCosts, CSS giá và regression. Giá consumption/eat-out làm tròn nghìn, hai note ngắn, purchase ẩn khỏi thẻ nhưng dữ liệu giữ nguyên; BE/API/DB/thuật toán không đổi. Evidence hợp lệ: 39 test PASS, desktop 1280/mobile 390/320px, không chạy lại khi đóng. Chi tiết: `work/FE-CARD-PRICE-01/06-review.md`. Task ưu tiên tiếp theo: `RECOGNITION-REGRESSION-01` P0, đang điều tra, chưa kết luận root cause hoặc sửa code. Các checkpoint Phase F bên dưới là lịch sử của nhánh duyanh_closebeta; HEAD Quick Fix hiện nằm trên nhánh riêng nêu trên.

Ngày tổng hợp: 2026-12-04 (Asia/Bangkok). Trạng thái tài liệu: Cập nhật lên **V0.8** — **`CORE-RECOMMENDATION-01` (Phase F) ALL-APPROVED** (`2026-12-04`, nối tiếp `DISCOVERY-POI-QUALITY-01` & `PRODUCT-UI-REMEDIATION-01`) trên nhánh đích chính thức `duyanh_closebeta` (local HEAD `56f1bb610b3b12c12759309e509c146286237600`, merge từ `feat/CORE-REC-01-integration` @ `e0a40872f1b42bcadad9dc7713006b396feea3d4`, working tree clean; chưa push remote).

## Checkpoint Phase F (`CORE-RECOMMENDATION-01` — ALL-APPROVED)

- **Workflow & Review:** `01`–`06` đều **approved** qua `gate.py` (`0` lỗi, `0` cảnh báo). Final Review (`06-review.md`): **Đạt, kèm lưu ý** (`0` Critical, `0` High, `0` Medium, `1` Low accepted).
- **Tính năng đã triển khai & xác minh:**
  - **Personal Nutrition Engine & Age Policy (`UserService`, `MeResponse`):** Chặn `LOSE`/`MAINTAIN`/`GAIN` bằng Mifflin-St Jeor cho `<18`/`CHILD`/`TEEN`/`UNSPECIFIED` (`400`), bỏ qua goal cũ đã lưu, gắn `activityAssumed=true` khi `ADULT` thiếu `activityLevel`.
  - **Personalized Next Meal Ranking (`NextMealRecommendationService`):** Macro scoring mềm (`remainingMacrosG` chỉ `ADULT` có goal), diversity penalty theo diary hôm nay, map đủ 6 onboarding preferences, bảo toàn Cook Home candidates qua `interleaveDishes`, xử lý nullable `balanceScore=null` khi `nutritionQualified=false`.
  - **Menu Recommendation Engine (`RecommendationEngine`, `RecommendationService`, `RecommendationController`):** Bổ sung `nutritionQuality` trong beam search và `matchReasons` ở cấp menu & món (không mô tả sai là goal-personalized); truyền `user.userId()` từ controller để lọc dị ứng & `vegetarian`.
  - **Cook Home & Eat Out Budget Intelligence:** Bảo toàn Cook Home (`consumption` vs `purchase`, `cook-home-prices.v1.json` `ESTIMATED`); bổ sung `eat-out-prices.v1.json` (`ESTIMATED_DISH_CATALOG`, `DN_PILOT`, `validUntil: 2026-12-31`) & `EatOutPriceCatalog`, `P7c` nạp 12 `PUBLISHED` YOLO `foods` qua `FoodRepository`, phân loại 4 trạng thái ngân sách (`ESTIMATED_WITHIN_BUDGET`, `ESTIMATED_MAY_EXCEED`, `OVER_BUDGET`, `UNKNOWN` không bao giờ thành 0/miễn phí), `regionNotice` và `catalogExpiryNotice`.
  - **Dietary Safety & Diary Sync (`RecommendationSafety`, `NextMealRecommendationService`):** Structured allergen metadata (`ingredients.allergen_tags`, `allergen_status`), fail-closed `UNKNOWN`/`COMPOUND_MAY_CONTAIN` khi user khai báo dị ứng (kể cả 12 Eat Out `foods` thiếu metadata), `NONE` không đồng nghĩa an toàn tuyệt đối, `vegetarian` hard constraint trên Next Meal & Menu; đồng bộ `UserSettings.timezoneName` & `diaryCompleteness` (`COMPLETE`/`PARTIAL`/`UNKNOWN`/`EMPTY`).
  - **Recommendation UI/UX (`recommendations.js`, `components.css`):** Hiển thị Eat Out price range (`ESTIMATED`), Cook Home `consumption`/`purchase`, Menu `matchReasons`, notices (`PARTIAL`, `DN_PILOT`, expiry, `activityAssumed`, `UNKNOWN_ALLERGEN_DATA`), nhãn `Chưa có công thức` cho `recipeId=null`, ảnh món/fallback `food-placeholder.svg`.
- **Staging Migration & Kiểm chứng:**
  - Backup `foodai_staging`: `D:\FoodAI\backups\foodai_staging_before_core_rec_01_20261204.sql` (`27,462,176` bytes). Forward migration `20261204_core_rec_01_allergen_forward.sql` (`_rollback.sql` sẵn sàng) chạy thành công trên `foodai_staging` (`77` ingredients, `24` foods, `_core_rec_01_food_images_before` 24 dòng, `ddl-auto=validate` PASS).
  - P7c đóng 2 runtime bugs (`UnsupportedOperationException` trên `List.of()` và `NullPointerException` auto-unboxing `Double`).
  - **Kết quả test:** Backend **49/49 PASS** (`10/10` P7c JUnit + `39/39` baseline), Frontend **241/241 PASS** (`npm test`), Live P7c API & Playwright **7/7 PASS** (`0` console/page/5xx errors).
- **Giới hạn dữ liệu & Backlog (Accepted):** Eat Out catalog hiện phủ 12 món (`ESTIMATED`, `DN_PILOT`), 12 Eat Out `foods` chưa có structured allergen metadata (fail-closed khi có dị ứng/`vegetarian`), 30 authored recipes có `food_id=NULL`, thiếu ảnh ở một số món, giữ `foodai.fc01.enabled=false` cho tới khi `ChainPricingService` được nối `filterCatalogForUser`.

## Checkpoint tiếp tục

- Ngoại lệ workflow: Owner yêu cầu đồng bộ trực tiếp file tổng hợp này như nhiệm vụ tài liệu riêng biệt sau khi `PRODUCT-REDESIGN-01` đã all-approved; không reopen `PRODUCT-REDESIGN-01`, `PRODUCT-READINESS-01` hoặc `LIVE-INTEGRATION-01`.
- Đã đọc & đối chiếu: V0.3 (`S1–S28`, `C1–C6`) và bộ artifact/evidence đã `approved` của `PRODUCT-REDESIGN-01` (`01`, `02`, `03`, `04`, `05`, `06`, `evidence/`).
- Trạng thái `PRODUCT-REDESIGN-01` (size L, `contract_change: yes`): `01-requirement.md`, `02-contract.md`, `03-plan.md`, `04-impl-notes.md`, `05-test-report.md`, `06-review.md` đều đã **approved** qua `gate.py`. Nhánh làm việc của `foodAI`: `feat/PRODUCT-REDESIGN-01` (tách từ baseline `0121242`, chưa commit/push).
- Live stack local đang chạy trên `foodai_staging` (`Frontend :5500`, `Backend :8080`, `AI :8000`, `MySQL :3306/foodai_staging`) để Owner trải nghiệm.

## Quy ước bằng chứng và trạng thái

- **AS-IS**: hành vi/cấu trúc được nguồn mô tả tại thời điểm nguồn; không tự đồng nghĩa đang chạy.
- **TO-BE / PLANNED**: thiết kế, kế hoạch hoặc triển khai tương lai; không trình bày như thực tế.
- **IMPLEMENTED**: nguồn triển khai hoặc kiểm tra source có mục tiêu xác nhận có implementation; chưa chứng minh deployment.
- **MOCK**: fixture, synthetic data, JDBC doubles, VM hoặc provider giả trong kiểm thử.
- **VERIFIED (theo nguồn)**: báo cáo đã kiểm tra với phạm vi và thời điểm cụ thể; phiên tổng hợp này không chạy lại.
- **PENDING**: còn thiếu approval, dữ liệu, môi trường hoặc bằng chứng. Không dùng confidence AI thay accuracy, không dùng test offline thay live acceptance.
- Ưu tiên báo cáo test/review hiện hành cho trạng thái; contract cho interface; tài liệu triển khai cho thiết kế. README MVP là baseline cũ, không phủ nhận các thay đổi DATA/REC mới hơn.

## 1. Tổng quan, phạm vi và actors

FoodAI hỗ trợ nhận diện món ăn từ ảnh, tra catalog/dinh dưỡng, xác nhận và lưu nhật ký ăn uống; mở rộng sang đề xuất thực đơn theo ngân sách, công thức/nguyên liệu và tìm địa điểm ăn/mua nguyên liệu. Luồng MVP: trình duyệt → Spring → Cloudinary → FastAPI YOLO → người dùng xác nhận → MySQL → tải lại nhật ký. Không tự lưu kết quả AI. [S1–S5]

Actors có bằng chứng: người dùng qua frontend; người vận hành/Owner duyệt dữ liệu và thao tác staging; các hệ thống ngoài Cloudinary và AI Service. Actors quyền admin và màn hình ngoài MVP cần đối chiếu endpoint thực trước khi đưa vào use-case triển khai. Không suy từ giao diện demo thành chức năng backend. [S1,S3,S7]

Recommendation hiện có form ngân sách VND, số người/bữa/món, food IDs và ingredient keys loại trừ, region, opt-in giá chưa xác minh; hiển thị công thức, bước nấu, provenance và shopping summary theo toàn menu hoặc bữa. Giá là ước tính nguyên liệu dùng, không phải tồn kho/báo giá cửa hàng hoặc tổng tiền mua tròn gói. [S6–S8]

## 2. Technology stack và repository

| Khu vực | Stack/cấu trúc có bằng chứng | Trạng thái |
|---|---|---|
| `foodAI/frontend/` | HTML/CSS/classic JavaScript, client/router có sẵn, npm dùng test, Playwright cho browser QA; không cần build | AS-IS / IMPLEMENTED |
| `foodAI/backend/` | Java 21, Spring Boot, Maven Wrapper, JPA/Spring Data, JDBC cho catalog/giá, JWT | AS-IS / IMPLEMENTED |
| `foodAI/Database/` | MySQL 8, SQL baseline/migrations, catalog/provenance và công cụ import/validation | AS-IS / IMPLEMENTED; áp dụng từng script phải có bằng chứng riêng |
| `foodai-ai-service/` | Python, FastAPI, YOLOv8 detection, model weights riêng | AS-IS; contract MVP nêu model `foodai-yolov8-v1` |
| `work/<task>/` | Requirement/contract/plan/implementation/test/review và evidence | Nguồn trạng thái task, không phải runtime |

Workspace có hai Git repositories độc lập `foodAI` và `foodai-ai-service`; không đồng nhất mọi thư mục với submodule. Chưa thu thập version dependency chi tiết vì không cần cho kiến trúc V0.1. [AGENTS,S1–S5]

## 3. Kiến trúc tổng thể

Frontend tĩnh gọi REST backend, backend kiểm JWT/ownership và điều phối nghiệp vụ, JPA/JDBC truy cập MySQL. Ảnh upload đi qua backend tới Cloudinary; backend gửi URL HTTPS công khai tới FastAPI `/predict`, nhận detections rồi liên kết raw label qua `(model_version,class_label)` tới catalog. Frontend polling có giới hạn, người dùng kiểm tra/chỉnh và xác nhận trước khi diary được ghi. [S1–S5]

Recommendation đọc catalog/công thức/reference qua backend; UI giữ menu/shopping context trong bộ nhớ và dùng response snapshot để tránh trộn dữ liệu với form chưa submit. REC-04 thêm opt-in `PRICE_AWARE_V1`, cần feature flag và đủ schema; thiếu cấu hình trả 503, không fallback âm thầm. [S6–S8]

Deployment baseline local: FE HTTP `127.0.0.1:5500`, BE `localhost:8080`, AI thường `127.0.0.1:8000`, MySQL staging `127.0.0.1:3306/foodai_staging`. Đây là mô hình local theo README, không phải bằng chứng production topology. [S1–S3]

## 4. Modules, components, trách nhiệm và dependencies

| Component | Trách nhiệm và phụ thuộc | Trạng thái |
|---|---|---|
| FE router/state/API client | Route, trạng thái phiên, HTTP tới BE; recommendation abort khi rời nhóm route, bỏ late response khi token đổi | IMPLEMENTED [S3,S6] |
| FE recognition/diary | Upload, tạo session, polling, review, xác nhận, diary load/reload | IMPLEMENTED; MVP lịch sử VERIFIED [S1,S4] |
| Auth / CurrentUser | Register/login/JWT, cung cấp principal; nghiệp vụ lấy user từ principal | IMPLEMENTED [C1] |
| RecognitionService / ingestion | Lưu session, dispatch AI bất đồng bộ sau commit, validate/map kết quả; phụ thuộc Cloudinary URL, AI, catalog | IMPLEMENTED [C1,C3] |
| FoodDiaryService / NutritionCalculator | Ownership, lưu meal/items và snapshot; không lấp nutrition thiếu bằng zero | IMPLEMENTED [S1,C1] |
| Food/profile/nutrition controllers | Catalog, profile/settings/goals, tính dinh dưỡng; JPA/service | Endpoint IMPLEMENTED; từng màn hình FE chưa xác minh đầy đủ [C1] |
| RecommendationController → Service → JdbcRecommendationCatalog → Engine | JWT, validate, read-only snapshot, scale recipe, bounded beam search; DATA02 calculator/reference | IMPLEMENTED [S11] |
| RecommendationPricing | Decimal/range/basis, tổng theo dish/meal/menu/shopping; phụ thuộc typed metadata và UTC evaluation | IMPLEMENTED, acceptance có giới hạn [S8,S15] |
| FE meal-shopping-context | Gộp ingredient cùng key/state/dimension và metadata; KG→G, L→ML; giữ provenance/breakdown và scope | IMPLEMENTED; MOCK/offline VERIFIED [S7,S17] |
| Nearby restaurant / Places proxy | Location/consent, Leaflet, POST Geoapify, lọc/sắp POI, Google Directions | IMPLEMENTED; có live report lịch sử [S12,S14] |
| Nearby grocery / local-store adapter | Same-origin JSON, kiểm catalog/quyền/expiry, Haversine/filter/top20; không embedded map/Places fallback | IMPLEMENTED; offline VERIFIED, release catalog rỗng [S13,S16] |
| Data preparation/import tools | Kiểm identity/provenance/mapping/receipt, staging guard, backup, batch import/no-op/recovery có phép | IMPLEMENTED theo từng DATA task; không phải API tự động [S9,S18–S20] |

REC engine có cap 30 candidates, beam 128, tối đa 50.000 expansions; không đảm bảo tối ưu toàn cục, không tự lặp món để đủ slot. Không có bằng chứng hard allergen safety, nutrition optimization hoặc checkout/inventory. Hai bảng recommendation lịch sử không đồng nghĩa REC hiện tại lưu menu vào DB: REC-01 mô tả không persist tổ hợp. [S11]

## 5. Connector inventory

| Nguồn → đích | Giao thức / interface | Dữ liệu và phương thức hoạt động |
|---|---|---|
| Browser FE → Spring | HTTP REST/JSON, multipart upload; JWT cho route bảo vệ | Auth, profile, catalog, sessions, diary, recommendation, restaurant Places; polling session có giới hạn [C1,S3] |
| Spring → MySQL | JDBC/JPA/Spring Data; recommendation JDBC read-only snapshot | Quan hệ nghiệp vụ, diary snapshot, catalog/reference; không tự init/migrate [S1,S2,S11] |
| Spring → Cloudinary | Upload integration; trả public HTTPS URL/publicId | Bytes ảnh và metadata; URL dùng cho AI. SDK/version/options chính xác PENDING; không suy từ tên provider [S1,C1] |
| Spring → FastAPI | HTTP POST JSON `/predict` qua RestClient | `{sessionId,imageUrl}` → `{modelVersion,predictions[]}`; dispatch async sau commit rồi ingestion trong BE [C2,C3] |
| FastAPI → Cloudinary | HTTPS GET `res.cloudinary.com`, timeout 20s, không follow redirects | Tải ảnh; giới hạn 10MiB được kiểm sau tải; không suy thành streaming download cap [C2] |
| External/internal caller → BE ingestion callback | POST `/api/v1/internal/recognitions/{sessionId}/results` | Model/predictions; secret header kiểm tại controller, không JWT route. Caller thực tế bên ngoài chưa chứng minh; AI `/predict` hiện trả trực tiếp, không tự callback [C1,C2] |
| Browser → Browser Geolocation | `getCurrentPosition`, thao tác người dùng | GPS/accuracy giữ RAM, TTL 5 phút; không DB/storage; browser/OS có thể dùng provider riêng [S12,S13] |
| Grocery FE → local catalog | GET same-origin fixed JSON, redirect:error, credentials:omit | Chains/sources/stores và provenance; không truyền GPS; search tại browser [S13] |
| Restaurant FE → Spring → Geoapify | POST JSON `/places/nearby`, upstream POST + `x-api-key` | Vùng tìm kiếm, allowlisted category/radius; trả POI/distance, không dữ liệu tồn kho/giá [S12] |
| Restaurant browser Leaflet → FOSSGIS | HTTPS XYZ tiles `tile.openstreetmap.de/{z}/{x}/{y}.png` | Tile theo viewport, chỉ sau consent/location; attribution, không bulk/offline; provider nhận vùng/IP [S14] |
| Browser → Google Maps | URL mở tab mới, destination-only, `noopener noreferrer` | POI/store đích; không nhúng origin GPS, không API key; Google tự xử lý điều hướng [S12,S13] |
| Data tools → nguồn công thức/nutrition/giá | Thu thập/validate/import có review riêng | Không phải dependency gọi on-demand mỗi recommendation. DATA08 còn source-use/mapping/price approval blockers [S9] |

Các policy/quota provider ở nguồn là ghi nhận lịch sử, không được tái xác minh trực tuyến trong phiên này. Không suy SLA hoặc quyền dùng hiện tại từ HTTP 200 cũ.

## 6. Danh mục API ở cấp kiến trúc

Đối chiếu có mục tiêu annotations toàn bộ `*Controller.java`, không phân tích từng method. Prefix BE `/api/v1` trừ `/api/health`. Danh mục dưới là **IMPLEMENTED trong source**, không khẳng định tất cả caller FE đã nối hoặc đã live-test. `ApiResponse<T>` được nhiều MVP route dùng; auth và recommendation/Places dùng DTO riêng, không ép một envelope chung. [C1]

| Method / endpoint | Caller → handler | Request → response / mục đích |
|---|---|---|
| POST `/auth/register` | Auth client → AuthController | RegisterRequest → UserSummaryResponse (201); đăng ký |
| POST `/auth/login` | Auth client → AuthController | LoginRequest → AuthResponse; đăng nhập/JWT |
| GET `/me` | Profile client → UserController | Principal → thông tin người dùng |
| PATCH `/me/profile` | Profile client → UserController | Profile patch DTO → kết quả profile; chi tiết field PENDING |
| PATCH `/me/settings` | Settings client → UserController | Settings patch DTO → settings; chi tiết field PENDING |
| PUT `/me/goals` | Goals client → UserController | Goals DTO → goals; chi tiết field PENDING |
| GET `/foods` | FE catalog → FoodController | `q` và tham số phân trang theo controller → CatalogFoodResponse.Page |
| GET `/foods/{foodId}/nutrition` | Nutrition client → FoodController | foodId → nutrition; field schema chi tiết PENDING |
| POST `/nutrition/calculate` | Nutrition client → NutritionController | Calculation DTO → kết quả tính; field schema chi tiết PENDING |
| POST `/nutrition/calculate-multiple` | Nutrition client → NutritionController | Multiple calculation DTO → kết quả; field schema chi tiết PENDING |
| POST `/images/upload` | FE upload → FoodImageUploadController | multipart file → ImageUploadResponse (URL/metadata theo DTO) |
| DELETE `/images/{publicId}` | Image client, FE usage PENDING → cùng controller | publicId → map kết quả; xóa ảnh |
| GET `/images/health` | Monitoring → cùng controller | Không body → ApiResponse<String>; không chứng minh provider authenticated |
| POST `/recognitions/sessions` | FE recognition → RecognitionController | imageUrl, cloudinaryPublicId, mimeType, fileSizeBytes → RecognitionResponse (201) |
| GET `/recognitions/{sessionId}` | FE polling → RecognitionController | Owned session ID → RecognitionResponse |
| PATCH `/recognitions/{sessionId}/items/{itemId}/review` | FE review → RecognitionController | status, foodId, portionMultiplier, consumedGrams, correctionNote → RecognitionResponse |
| POST `/internal/recognitions/{sessionId}/results` | Internal caller, thực tế PENDING → AiRecognitionResultsController | AiRecognitionResultsRequest + secret header → ApiResponse<Void>; ingestion |
| POST `/diary/meals` | FE confirmation → FoodDiaryController | mealType, eatenAt có offset, notes, items(foodId/recognitionItemId, portionMultiplier/consumedGrams) → DiaryResponse.Meal (201) |
| GET `/diary/meals/{mealId}` | FE diary → FoodDiaryController | Owned meal ID → DiaryResponse.Meal |
| GET `/diary/daily` | FE diary → cùng controller | `date` ISO → DiaryResponse.History |
| GET `/diary/history` | FE history → cùng controller | `from,to` ISO → DiaryResponse.History |
| PATCH `/diary/meals/{mealId}` | Diary client → cùng controller | UpdateDiaryMealRequest → Meal |
| PUT `/diary/meals/{mealId}/items/{itemId}` | Diary client → cùng controller | UpdateDiaryItemRequest → Meal |
| DELETE `/diary/meals/{mealId}` | Diary client → cùng controller | Owned meal ID → ApiResponse<Void> |
| POST `/recommendations/menus` | FE recommendations → RecommendationController | Budget/people/meals/exclusions/region/opt-ins → menu/estimates/provenance/pricing; xem dưới |
| POST `/places/nearby` | Restaurant FE; legacy provider client → PlacesController | lat/lon/radius/mode/category/consent → places/provider/distanceType/limit |
| GET `/audit-logs` | Audit client, FE role PENDING → AuditLogController | Filters/page → Page<AuditLogResponse> |
| POST `/audit-logs` | Audit client, FE role PENDING → AuditLogController | Create DTO → AuditLogResponse |
| GET `/audit-logs/actions` | Audit client → AuditLogController | Không body → danh sách action |
| GET `/api/health` (không prefix v1) | Monitoring → HealthController | Không body → health; exact payload PENDING |

Recommendation request: budgetVnd 1–100.000.000, ≤2 decimals; people 1–20; mealCount 1–7; dishesPerMeal 1–3; region optional ≤100; mỗi exclusions set ≤100; `allowUnverifiedCost` mặc định false. REC04 thêm `pricingMode=LEGACY_SCALAR|PRICE_AWARE_V1`; bỏ field giữ legacy JSON, opt-in cần flag/schema và response `pricingVersion=REC04_V1`. Trả meals/dishes/ingredients/steps/source, estimates COMPLETE/PARTIAL/UNKNOWN và search limits; HTTP200 có business statuses RECOMMENDED, UNVERIFIED_COST, NO_ELIGIBLE_RECIPES, INSUFFICIENT_DISTINCT_RECIPES, INSUFFICIENT_COST_DATA, NO_FEASIBLE_MENU, SEARCH_LIMIT_REACHED. Errors 400/401/503, no-store. Typed pricing dùng upper<=budget khi đủ dữ liệu, crossing interval chỉ với opt-in; thiếu giá không bảo đảm budget. [S8,S11,S15; contract `work/REC-04/02-contract.md` là nguồn cần đọc khi đặc tả field sâu hơn]

Places request lat [-90,90], lon [-180,180], radius integer 100–5000, consent=true, allowlist mode/category. Response `{places,provider,distanceType:"STRAIGHT_LINE",limit:20}`; POI id/name/address/coordinates/categories/distanceMeters. Errors 400 INVALID_SEARCH, 401, 429 budget/quota, 503 config, 504 timeout, 502 provider/invalid response. Đây vẫn là API tồn tại dù grocery local không gọi nó. [S12,S13]

AI Service riêng: GET `/`, GET `/health`; POST `/api/v1/recognize` multipart file → success/total_detections/predictions với pixel bbox; POST `/predict` JSON sessionId/imageUrl → modelVersion/predictions với normalized center bbox. Backend dùng `/predict`, không nhầm hai contract bbox. [C2]

## 7. Database: tables, keys, relationships và trách nhiệm

Schema được đọc tĩnh: baseline 18 bảng và DATA02 thêm 6 bảng; không query DB. Các count runtime ở mục 11 chỉ là snapshot trong report. PK baseline là `id`, trừ `user_profiles`/`user_settings` dùng `user_id` vừa PK vừa FK. DATA02 dùng auto-increment BIGINT `id`. [S1,C4]

| Table(s) | Trách nhiệm / relationships và keys nổi bật |
|---|---|
| users | Identity, unique email; cha của profile/settings/goals/weight/session/diary/runs |
| auth_codes | Mã xác thực đã hash; FK user_id → users |
| user_profiles, user_settings | Quan hệ user 1:1, PK/FK user_id; JPA @MapsId |
| user_goals, weight_logs | User 1:N goals và cân nặng; không suy rằng mọi bảng có API CRUD |
| food_categories | Category, unique name_vi |
| foods | Food catalog/nutrition/status; unique catalog_key, category_id nullable; created_by/updated_by → users |
| food_aliases | Food 1:N alias, unique(food_id,alias_name,language_tag) |
| model_food_classes | Mapping raw label → food, unique(model_version,class_label), FK food_id RESTRICT |
| recognition_sessions | User 1:N phiên, ảnh/processing metadata |
| recognition_items | Session 1:N detection; predicted_food_id và selected_food_id nullable → foods; bbox/status/review |
| recognition_feedback | Liên kết item/user/previous_food/corrected_food; feedback correction |
| diary_meals | User 1:N meal; thời gian/loại bữa |
| diary_items | Meal 1:N items; food_id/recognition_item_id nullable; lượng ăn và JSON nutrition snapshot bảo toàn lịch sử |
| recommendation_runs, recommendation_items | Schema lưu runs/items, user/goal và food; unique(run_id,rank_position); REC01 hiện không ghi tổ hợp vào đây |
| audit_logs | Nhật ký nghiệp vụ, actor_user_id nullable; API tồn tại, chưa kết luận RBAC/append-only enforcement |
| ingredients | Ingredient identity/state/source; unique(source_name,source_record_id) |
| recipes | Recipe/yield/status/provenance/permission, optional food_id → foods RESTRICT; unique(source_name,source_record_id) |
| recipe_ingredients | Nối recipe ↔ ingredient với quantity/unit; unique(recipe_id,ingredient_id), FKs RESTRICT |
| recipe_steps | Recipe 1:N ordered steps; unique(recipe_id,step_number), FK RESTRICT |
| nutrition_references | Ingredient 1:N nguồn dinh dưỡng, state/basis/verification/energy_method; unique(ingredient_id,source_name,source_record_id,energy_method) |
| ingredient_reference_prices | Ingredient 1:N giá vùng/đơn vị/observation/source/reference; unique(ingredient_id,source_name,source_record_id) |

REC04 additive metadata trên ingredient_reference_prices: nullable cost_basis VARCHAR(32), amount_upper DECIMAL(18,6), valid_until DATETIME(3), price_conditions VARCHAR(32), 4 enforced CHECK và index `(ingredient_id,region_code,observed_at,id)`. Báo cáo staging 28/11 xác nhận áp dụng; README ghi chưa chạy là lịch sử cũ. Không có backfill hoặc nhập giá trong migration. [S15,S21]

JPA quan hệ lazy/unidirectional, không cascade writes/deletes theo mapping README; SQL vẫn có ON DELETE CASCADE/SET NULL/RESTRICT ở từng FK: đây là hai tầng khác nhau. DATETIME(3)→LocalDateTime, DATE→LocalDate, decimal→BigDecimal, JSON→maps. Không tự coi baseline 18 bảng đủ để bootstrap DATA02/REC04 hoặc toàn bộ tables phụ trợ guard. [S1,C4]

## 8. AI Service và tích hợp

Model_loader load `models/best.pt` bằng Ultralytics YOLO một lần ở FastAPI lifespan. Pipeline bytes → Pillow RGB → `model.predict(conf=0.25,verbose=False)` → class names từ result.names + confidence + bbox pixel; `/predict` tải ảnh Cloudinary rồi đổi sang bbox center normalized bằng bbox helper. estimatedGrams=null, không có model ước tính khối lượng được chứng minh. Không tách NMS/preprocess thành implementation tự viết nếu chỉ là hành vi thư viện. [C2]

Danh sách class theo manifest pending, class_id 0–19 theo thứ tự: `banh_bao`, `banh_can`, `banh_cuon`, `banh_khot`, `banh_mi`, `banh_xeo`, `bun_bo`, `bun_cha`, `ca_chien`, `chao_long`, `com_ga`, `com_tam`, `ga_nuong`, `ga_ran`, `goi_cuon`, `mi_quang`, `nem_nuong`, `pho_bo`, `thit_kho_trung`, `xoi_man`. Manifest không chứng minh food naming/scope/publication hiện tại được duyệt, cũng không thay live inspection weights. [C5,S5]

Model version mặc định `foodai-yolov8-v1`, có `FOODAI_MODEL_VERSION` override. Historical weights SHA256 trong S5: `5797fa2d2d35d6bab0f7d424e0c0435c0d1318a666339685d3d452506cbe1eb7`; phiên này không hash hoặc load model nên identity hiện tại PENDING. Accuracy/mAP/dataset split/training provenance không được xác minh trong V0.1; confidence không thay measured accuracy. [S5,C2]

Spring tạo session rồi `CompletableFuture.runAsync` sau commit, gọi AI REST, validate result, ingestion lưu qua model label mapping; frontend polling đọc kết quả. Source có mock recognition path được gắn nhãn synthetic; launcher MVP không bật stub theo docs. Không có bằng chứng durable queue/retry scheduler hoặc khả năng resume job sau crash. [C3,S2]

## 9. Luồng nghiệp vụ end-to-end

1. **Recognition → diary (IMPLEMENTED):** FE upload ảnh → Spring/Cloudinary trả URL → POST session lưu DB → async Spring gọi AI `/predict` → AI GET Cloudinary, inference → Spring ingestion validate bbox/model mapping, lưu items → FE GET polling → người dùng chọn món/lượng và review → POST diary → snapshot dinh dưỡng trong MySQL → reload GET diary. Unknown nutrition giữ null; không tự POST diary do AI hoàn thành. [S1–S5,C1–C3]
2. **Manual diary/catalog (IMPLEMENTED ở API):** FE/client tra foods → nutrition calculation nếu có dữ liệu → chọn food/lượng/thời gian → diary service kiểm owner/đầu vào → persist meal/items → trả Meal/History. Mức nối từng control ngoài MVP PENDING. [C1,S3]
3. **Recommendation/Cook at Home (IMPLEMENTED):** FE submit budget/servings/exclusions/region → JWT controller → read-only catalog snapshot → filter published/permission/reference eligibility → scale/calculate/search bounded → response meals/steps/estimates/provenance → FE render; shopping aggregate ALL_MENU hoặc MEAL từ response snapshot. Không persist menu, không gọi provider để bù giá. [S6–S8,S11]
4. **Price-aware (IMPLEMENTED; real-price PENDING):** FE opt-in → flag/schema guard → load typed reference hợp lệ → cost bounds theo ingredient/dish/meal/menu/shopping → upper/lower/missing budget policy → UI ESTIMATED/source/region/date/expiry. Runtime không giá đã VERIFIED; số học range dựa fixtures không phải market acceptance. [S15,S21]
5. **Grocery local (IMPLEMENTED; offline VERIFIED):** shopping scope handoff → user location/consent → same-origin catalog validate → filter category/radius/Haversine/top20 → cards/select → Google destination link. Catalog release 0 stores, không fallback Geoapify, không gửi GPS với catalog request. [S13,S16]
6. **Eat Out/restaurant (IMPLEMENTED):** không cần menu; user xin location và consent provider → Leaflet/tile khi đủ điều kiện → bấm tìm → Spring Geoapify proxy → filter/map POIs → list/marker → Google Directions. Mode change/route/auth/expiry cleanup bỏ dữ liệu cũ. Grocery chuyển local không thay restaurant path. [S12–S14]
7. **Data onboarding (tooling, có gate riêng):** provenance/mapping/source review → Owner exact subset receipt → offline validate/export → staging operation permit/identity/backup → transaction import → integrity/no-op/recovery theo task. Không tự thu thập/import lúc người dùng bấm recommend; DATA08 real-price chưa đạt. [S9,S18–S20]

## 10. Security, configuration và runtime operations

- Spring Security stateless JWT, CSRF disabled; auth routes, health, OPTIONS và internal recognition path permitAll ở filter; các route khác authenticated. Internal controller kiểm secret riêng, không diễn giải permitAll thành callback không bảo vệ. Ownership recognition/diary lấy principal, không tin userId request. Role/RBAC audit/admin chi tiết PENDING. [C1,C6]
- CORS backend có configured origin patterns (mặc định localhost:3000/127.0.0.1:5500); FE API override `window.FOODAI_API_BASE_URL` phải đặt trước api-config. AI CORS `*`, credentials=false, source không cho thấy auth middleware; network exposure/reverse proxy hardening PENDING. [S3,C2,C6]
- AI URL input chỉ HTTPS hostname `res.cloudinary.com`, không follow redirects; source trả exception text trong một số 500/502. Đây là AS-IS cần xác minh hardening trước public deployment, không tuyên bố sanitized như BE. [C2]
- Không ghi secrets/JWT/password vào docs/log/Git. Private config ignored: `backend/config/credentials.local.properties`, `config/application.properties`, optional geoapify local settings; launcher không thay key đã có. Không đọc nội dung các file này trong tổng hợp. [S2,S12]
- Backend `Start-Local.ps1` guard resolved + actual DataSource staging, `ddl-auto=validate`, không SQL init/migration. ReadOnlyCheck dùng random port/read-only pool; startup PASS không thay E2E. FE static server 5500; AI uvicorn thường 8000. [S1,S2]
- Thực tế kiểm chứng hiện tại sau `LIVE-INTEGRATION-01` và `PRODUCT-READINESS-01` (không thay đổi product Java/Python business logic):
  - **Runtime & cấu hình hiện tại:** Backend PID `1500` (`127.0.0.1:8080`) khởi động qua `Start-Local.ps1` bằng `foodai_arw@127.0.0.1` (non-root) trên `127.0.0.1:3306/foodai_staging`, nạp `geoapify.local.properties` (`GEOAPIFY_API_KEY`), `data02=true`, `rec04=true`, `fc01=false`, `mock=false`, `fallback=false`, `ddl-auto=validate`, SQL init never, migrations disabled, TLS-required pool; AI Service (`127.0.0.1:8000`, `model_loaded: true`); Frontend (`127.0.0.1:5500`).
  - **Writer DB `foodai_arw@127.0.0.1`:** Giữ nguyên quyền least-privilege từ `LIVE-INTEGRATION-01` (4 `SELECT` + 5 bảng QA write + 9 `SELECT` + 6 `REFERENCES`; 6 bảng `REFERENCES`-only bị từ chối `SELECT` `1142`); không mở rộng quyền thường trực khi cập nhật 20 tên món Việt.
  - **Backup security:** Ngoài G5 AES256 (`LIVE-INTEGRATION-01`), backup trước P4 của `PRODUCT-READINESS-01` đã được nén AES256 + header encryption (`foodai_staging_before_p4.7z`), mật khẩu DPAPI CurrentUser, ACL Owner-only, đối chiếu SHA256 giải mã khớp `4B6BC7197F1E8E78E81BD547769ED1ED16239172F17AB67918CC0FA6E65DE3D6`, và bản plaintext `.sql` đã được xóa (`plainDeleted: true`).
- DATA02 feature `foodai.data02.enabled`/`FOODAI_DATA02_ENABLED`; REC04 `foodai.rec04.enabled`/`FOODAI_REC04_ENABLED`, default false theo tài liệu triển khai. Trên staging `LIVE-INTEGRATION-01`, cả hai được bật `true` khi kiểm chứng. [S8,S11]
- Location/results giữ RAM, TTL 5 phút; clear khi rời route/logout/token change/pagehide/expiry; không storage/DB/log vị trí. Consent browser và chia sẻ provider tách biệt. Restaurant proxy no-store, upstream time/body bounds và in-memory budget; counter mỗi process không bảo đảm global billing khi restart/multi-instance. [S12,S13]
- Fresh baseline chỉ cho staging mới; không reset `foodai`/staging hiện hữu. DDL implicit commit, cần authorization riêng, backup/identity/ownership/expiry và drain runtime; approval tính năng không cấp phép DB operations. Import/recovery DATA08 cần receipt/permit mới, permit migration REC04 đã dùng không tái sử dụng. [S10,S15,S21]

## 11. Trạng thái triển khai, kiểm thử, pending và blockers

**Không có test/runtime/DB/provider nào được chạy trong phiên tổng hợp.** Các con số sau trích báo cáo hiện hành; không cộng các suite chồng lặp thành tổng coverage. Frontmatter `approved` được ghi nhận theo file; chưa chạy lại gate/hash validation nên không chứng nhận approval còn hợp lệ hôm nay. Câu “chờ duyệt/draft” trong thân một số report là prose trước approval, phải đọc cùng header/ngày. [S15–S24]

| Phạm vi | Bằng chứng hiện có | Giới hạn / pending |
|---|---|---|
| MVP recognition/diary | Historical real Cloudinary/YOLO/Spring/staging browser 7/7 theo CHECKPOINT | Không xác minh mọi thay đổi sau đó hoặc release |
| REC02 | Review header approved; code/fixture regression đạt | 3 Pending live staging/harness/real-device-accessibility [S22] |
| REC03 | Review approved; 18Pass/0Fail/2Pending | Offline; native/live chưa nghiệm thu [S17] |
| DATA05 | Review current checkpoint 26Pass/0Fail/2Pending; 5-reference SQL/API/UI và timestamp fix | Phạm vi pilot; không dùng số 20/0/3 cũ ở section lịch sử [S20] |
| DATA06 | Review approved, 17Pass/0Fail/1Pending, subset64 | TC-DATA06-18 và references chưa liên kết còn pending [S19] |
| DATA07 | Review approved, 21Pass/0Fail/0Pending; first30 recipes, 42 linked references (37 DATA06 +5 DATA05) | 27 unused references/TC-DATA06-18 không tự đóng; không full release [S18] |
| REC04 | Review approved 28/11; 29Pass/0Fail/1Pending; H1 closed, TC27 isolated migration/rollback PASS | TC-REC04-29 real-price SQL→API→UI Pending; 1 Low stale deployment docs [S15] |
| REC04 staging | Report 28/11: 4 columns/4 enforced checks/index applied; runtime legacy/new API + desktop1280/mobile390 PASS | Snapshot 77 ingredients/69 nutrition refs/30 published recipes/157 lines/144 steps/0 price rows; không query lại [S21] |
| DATA08 | Review approved 29/11; 37Pass/0Fail/8Pending và riêng 22 regressionPass; R-H1 closed | Offline capability; 35 historical observations unapproved, 0 importable/runtime accepted; real DB rollback/import/SQL→UI Pending [S9,S23] |
| Local grocery | Test header approved 29/11; synthetic auth/catalog/GPS với frontend thật | Offline capability; real store membership/rights/coordinates/coverage và native Directions Pending; release 0 stores [S13,S16] |
| Restaurant Maps | Tile migration report lịch sử 19Pass/0Fail, default DNS/Chromium, FOSSGIS + Geoapify | Không SLA/current quota/native-device/full-system acceptance [S14] |
| Frontend assets | Review approved; 21Pass/0Fail/0Pending | Không suy offline assets thành không còn external tile/provider dependency [S24] |
| LIVE-ACCEPT-01 | Current review header draft; offline tooling scope đạt theo review | LIVE-ACCEPT-02 nói “all approved” là mâu thuẫn; chưa xác nhận gate chain [S25,S26] |
| LIVE-ACCEPT-02 | Requirement draft, size L, contract_change yes, readiness blocked | Q1–Q3 thiếu evidence/decision; Q4 contract-stage scope blocker; PLANNED [S26] |
| LIVE-INTEGRATION-01 | **All-approved** cho milestone **A-RO + A-RW partial** (01/03/04/05/06 approved; Review Đạt, kèm lưu ý: 0C/0H/0M/2L `R-L1`, `R-L2`). Casebook: **40 Pass / 0 Fail / 15 Pending** (`LIARO` 23/0/0 + `LIARW` 17/0/5 + `LI01P` 0/0/10); 0 product code/schema change | **Partial acceptance PASS; Full live acceptance NOT READY.** Known AI semantic failure (`bánh-xèo -> banh_khot` 0.6743) giữ nguyên; 15 Pending gồm Track B, uninterrupted UI upload→confirm→save, `sizeInBytes` assertion, concurrent duplicate race, cross-user auth, natural multi-food, EatOut/provider, native Directions/device, old-JWT runtime rejection |
| PRODUCT-READINESS-01 | **All-approved** cho milestone **M1 + M2 (tên món Việt) + M3 (cửa hàng OSM + Eat Out)** (`01`/`03`/`04`/`05`/`06` approved; Review Đạt, kèm lưu ý `0C/0H/0M/1L` `R-L1`). Frontend `npm test`: **226 Pass / 0 Fail / 0 Skip** (sau cập nhật `U01`/`U01b`). Casebook `PR01`: **5 Pass / 0 Fail / 4 Pending** (`testcases.xlsx` & `Test_Cases.xlsx`). Backup P4 đã mã hóa AES256/DPAPI/ACL Owner-only và xóa plaintext | **4 Pending còn lại:** `TC-PR01-03` (dinh dưỡng 17 món hỗn hợp đang `PENDING`/`NULL`; đã lập `nutrition-candidates.json`: 1 `VERIFIED` `ga_nuong` USDA `171450`, 2 `ESTIMATED`, 17 `PENDING`; 30 `recipes` chỉ thiếu `nutrition_references` ở 8 nguyên liệu), `TC-PR01-06` (mobile thật Directions), `TC-PR01-07` (`DATA-08` giá thực tế & `FC01` do Open Prices `VND=0`), `TC-PR01-09` (nghiệm thu tổng thể cuối) |

### Phân biệt trạng thái tổng thể (sau PRODUCT-READINESS-01)

- **Implemented:** Toàn bộ code/schema/API hiện có (MVP + REC01–04 + DATA02/08 + Local Stores + Places/Maps) + `foods-vietnamese-catalog.sql` (20 món Việt thay `STAGING ONLY` trên `foodai_staging`) + `local-stores.v1.json` (`1.1.0-osm-dn`, 11 cửa hàng Đà Nẵng OSM kèm ODbL) + `U01`/`U01b` trong `local-stores.test.cjs` + bảng `nutrition-candidates.json`.
- **Tested:**
  - *Frontend unit/static suite (`npm test` sau `U01`/`U01b`):* **226 Pass / 0 Fail / 0 Skip**.
  - *Live API & Browser E2E (`PRODUCT-READINESS-01`):* BE/AI/FE health OK; `GET /api/v1/foods?size=30` trả `21` món (`0` `STAGING ONLY`) & `#dashboard` hiển thị `Phở bò`, `Bánh mì`; `POST /api/v1/places/nearby` Eat Out Geoapify trả `200` (`20` quán thực tế Đà Nẵng) và `consent=false` trả `400`; `local-stores.v1.json` tải HTTP `200` từ browser (`11` stores) & `createLocalStores().search()` PASS (`10` stores trong bán kính 5km).
  - *Kế thừa đã test từ `LIVE-INTEGRATION-01`:* A-RO (23 Pass) & A-RW partial (17 Pass: Cloudinary → AI `/predict` → confirm → diary save/readback, 15 SQL→API→UI).
- **Accepted:**
  - Milestone **A-RO + A-RW partial** của `LIVE-INTEGRATION-01` (40 Pass).
  - Milestone **M1 (Runtime + Eat Out Geoapify) + M2 (20 tên món Việt) + M3 (11 cửa hàng Đà Nẵng OSM & `U01`/`U01b`)** của `PRODUCT-READINESS-01` (**5 Pass** trong `PR01`, approved tại `06-review.md`).
- **Pending (chưa nghiệm thu / chưa chạy):**
  - `TC-PR01-03` (dinh dưỡng 17 món YOLO hỗn hợp + bổ sung 8 nguyên liệu thiếu cho 30 công thức), `TC-PR01-06` (Google Directions trên thiết bị di động thật), `TC-PR01-07` (`DATA-08` giá thực tế từ hóa đơn/merchant + `FC01` migration/bật `fc01=true`), `TC-PR01-09` (nghiệm thu sản phẩm tổng thể cuối), cùng các mục deferred từ `LIVE-INTEGRATION-01` (multi-food tự nhiên, cross-user auth, concurrent duplicate race, old-JWT hết hạn). **Full product/live acceptance vẫn NOT READY.**

Không lấy task đã approved làm bằng chứng production deployment. DATA08 blocker chính là nguồn/usage basis, mapping và exact real-price subset approval, freshness/expiry, permit/import/reconciliation và acceptance. Typed adapter hiện có không tự tạo dữ liệu hoặc cấp quyền import. Local-store capability cũng thiếu catalog thực. Full-system/native/live acceptance và production release vẫn PENDING.

## 11b. Cập nhật PRODUCT-REDESIGN-01 (V0.4 — FoodAI v1.0 Baseline)

| Thành phần | Trạng thái | Chi tiết & Bằng chứng |
|---|---|---|
| **Architecture Freeze** | **VERIFIED** | Giữ nguyên HTML5/CSS3/Vanilla JS (không build step), Java 21 / Spring Boot 4.1.2 / Security JWT, MySQL 8 (`ddl-auto=validate`), FastAPI / YOLOv8 (`foodai-yolov8-v1`), Cloudinary, Geoapify + Leaflet + Google Maps. `ui-ux-pro-max-skill` chưa được cài đặt; Design System tokens và Bento UI triển khai trực tiếp trong CSS/JS. |
| **Next-Meal Recommendation Engine (`POST /api/v1/recommendations/next-meal`)** | **IMPLEMENTED / PARTIAL** | `NextMealRecommendationService` (`NEXT_MEAL_V1`) đọc `UserProfile`, `UserGoal`, `FoodDiary` hôm nay và khung giờ (`Asia/Bangkok`), không khuyến khích bỏ bữa. **VERIFIED** fallback `PROFILE_INCOMPLETE_FALLBACK` trên live staging (`200`, 6 món) và nhánh cá nhân hóa đầy đủ trên unit test (`NextMealRecommendationServiceTest` 2/2 PASS). Live staging với user đã cấu hình Profile/Goal: **PENDING**. |
| **Cook Home Single-Dish Handoff (`POST /api/v1/recommendations/cook-home/dish`)** | **VERIFIED** | `CookHomeService.dish()` (`COOK_HOME_DISH_V1`) trả nguyên liệu, pantry diff, lượng cần mua, chi phí ước tính, các bước nấu. **VERIFIED** qua `CookHomeSingleDishTest` (2/2), Playwright Mock & Live Smoke (`200`, *Ba chỉ kho dứa*, 6 nguyên liệu, 5 bước, highlight đúng `Gợi ý thực đơn`). |
| **Eat Out Single-Dish Handoff (`POST /api/v1/places/nearby` additive)** | **VERIFIED / PARTIAL** | Mở rộng backward-compatible với `foodId`, `dishQuery`, `selectedDish` (`googleMapsSearchUrl`); `handoff-eat-out` chuyển `FoodAINearby` sang mode `restaurant` và giữ banner món đã chọn. Giới hạn: `PlacesService` chưa trả `referencePriceVnd` (`null`), chỉ tìm quán qua Google Maps / Geoapify proxy, không xác minh thực đơn hay giá thực tế tại quán. |
| **Database & Migration (`20261201_product_redesign_01_data_forward.sql`)** | **VERIFIED / PARTIAL** | Đã backup `foodai_staging` (`backup_foodai_staging_20261201.sql`, `174,452 bytes`) và áp dụng idempotent 2 lần (`OK`): thêm 5 `nutrition_references` USDA FDC (`data03-water`, `data03b-cooking-oil`, `data03b-salt`, `data03b-sugar`, `data03b-tofu`). **PARTIAL:** 3 nguyên liệu (`data03-hmong-mustard-greens`, `data03b-pumpkin`, `data03b-rice-vinegar`) và 17 món YOLO giữ `NULL`/`PENDING`; `recipes.food_id` giữ `0/30` (không ép mapping sai vì 30 công thức gia đình không trùng 20 nhãn YOLO). |
| **Recognition, Diary & Frontend Design System** | **IMPLEMENTED / VERIFIED smoke** | Bento Dashboard (`tokens.css` bổ sung `--border`/spacing/radius, `dashboard.css`, `recommendations.css`), ẩn `admin` khỏi menu người dùng cuối (Q2), `hashchange` routing, Recognition hiển thị ảnh tải lên + P/C/F + chỉnh gram gọi `/api/v1/nutrition/calculate`, dọn 27 PNG không tham chiếu (giữ 25 PNG). Live YOLO (`#27` *Phở bò* 53.9% via Cloudinary + FastAPI) **VERIFIED**; live Save Meal sau Recognition trên staging: **PENDING** (đã verify unit `FoodDiaryServiceTest` & mock `mvp-integration.test.cjs`). |
| **Kiểm thử tổng hợp `PRODUCT-REDESIGN-01`** | **VERIFIED** | Live Smoke: **7/7 PASS** (`0` console/page error); Mock Smoke: **7/7 PASS**; Backend JUnit: **25/25 PASS** (`mvnw -DskipTests package` BUILD SUCCESS); Frontend Node: **240/240 PASS**; AI Service Python: **5/5 PASS**; Database offline: **9/9 PASS**. |
| **Post-v1.0 Roadmap** | **PLANNED** | `Gemini Assistant`, `Mascot Coach`, `Food Gacha`, `Admin API & RBAC` (không nằm trong phạm vi v1.0). |

## 12. Evidence references và việc cần xác minh

Các đường dẫn tương đối tính từ workspace `D:/FoodAI`.

| Mã | Nguồn đã đọc | Vai trò |
|---|---|---|
| AGENTS | `AGENTS.md` | Quy tắc workspace, cấu trúc và bất biến |
| S1 | `foodAI/README.md` | Baseline MVP, persistence mapping 18 bảng |
| S2 | `foodAI/backend/README.md` | Backend/runtime an toàn |
| S3 | `foodAI/frontend/README.md` | Frontend và giới hạn màn hình demo |
| S4 | `foodAI/docs/mvp/CHECKPOINT.md` | Baseline lịch sử 15/11; không thay acceptance mới |
| S5 | `foodAI/docs/mvp/AI-CONTRACT.md` | Contract AI, model/bbox/confirmation |
| S6 | `foodAI/docs/v2/REC-02-FRONTEND-IMPLEMENTATION.md` | Recommendation FE |
| S7 | `foodAI/docs/v2/REC-03-IMPLEMENTATION.md` | Shopping summary |
| S8 | `foodAI/docs/v2/REC-04-IMPLEMENTATION.md` | Typed pricing và deployment dự kiến |
| S9 | `foodAI/docs/v2/DATA-08-IMPLEMENTATION.md` | Checkpoint typed v2 29/11, 0 quote được duyệt |
| S10 | `foodAI/Database/README.md` | Baseline/migration; có thể cũ hơn báo cáo staging REC-04 |

| S11 | `foodAI/docs/v2/REC-01-IMPLEMENTATION.md` | Service/catalog/search contract; số liệu catalog rỗng là lịch sử |
| S12 | `foodAI/docs/v2/MAP-03-06.md`, `MAP-01-02.md` | Proxy/consent/location/Places; tile mặc định cũ bị S14 thay thế |
| S13 | `foodAI/docs/v2/LOCAL-STORES-01-IMPLEMENTATION.md` | Grocery local hiện tại; trạng thái chưa browser-QA bị S16 cập nhật |
| S14 | `foodAI/docs/v2/MAPS-TILE-PROVIDER-MIGRATION.md` | FOSSGIS và live report lịch sử; không kiểm terms/quota lại |
| S15 | `work/REC-04/06-review.md` | Final review, 29/0/1, migration/TC27 và Low stale docs; đã đọc phần kết luận/evidence/limitations |
| S16 | `work/LOCAL-STORES-01/05-test-report.md` | Approved offline Test; 119Pass/0Fail/4Pending, 5 browser scenarios synthetic |
| S17 | `work/REC-03/06-review.md` | Current header/verdict và pending |
| S18 | `work/DATA-07/06-review.md` | Current header/verdict, first30/42linked và unused refs |
| S19 | `work/DATA-06/06-review.md` | Current header/verdict, subset64/TC18 pending |
| S20 | `work/DATA-05/06-review.md` | Current summary/final targeted verdict; không lấy sections cũ làm baseline |
| S21 | `work/REC-04/evidence/migration-execution-20261128T131425Z/STAGING-MIGRATION-AND-RUNTIME-REPORT.md` | Actual DDL/runtime snapshot; TC27 pending trong report này bị S15 mới hơn cập nhật PASS |
| S22 | `work/REC-02/06-review.md` | Current header/verdict, 3 Pending |
| S23 | `work/DATA-08/06-review.md` | Current header/verdict, offline scope/R-H1 closed/real data pending |
| S24 | `work/FRONTEND-ASSETS-01/06-review.md` | Current handoff verdict 21/0/0 |
| S25 | `work/LIVE-ACCEPT-01/06-review.md` | Current header draft/current review offline scope |
| S26 | `work/LIVE-ACCEPT-02/01-requirement.md` | Draft blocked campaign continuity; chỉ đọc phần đầu/phạm vi blocker |
| S27 | `work/LIVE-INTEGRATION-01/{01,03,04,05,06}` & `evidence/` | Chuỗi artifact `approved` cho milestone A-RO + A-RW partial (40 Pass / 0 Fail / 15 Pending, 0C/0H/0M/2L) |
| S28 | `work/PRODUCT-READINESS-01/{01,03,04,05,06}` & `evidence/` | Chuỗi artifact `approved` cho milestone M1 + M2 (20 tên món Việt) + M3 (11 cửa hàng OSM + Eat Out Geoapify); `npm test` 226/0/0; Excel 5/0/4; backup AES256/DPAPI |
| S29 | `work/PRODUCT-REDESIGN-01/{01,02,03,04,05,06}` & `evidence/` | Chuỗi artifact `all-approved` (`01`–`06` approved, Review: Đạt, kèm lưu ý); Live Smoke 7/7 PASS trên `foodai_staging`, Mock Smoke 7/7 PASS, migration 5 USDA FDC `nutrition_references` |
| C1 | `foodAI/backend/src/main/java/com/foodai/backend/**/**Controller.java` | Tìm annotations của toàn bộ 12 controllers; đọc có mục tiêu RecognitionController/FoodDiaryController/AiRecognitionResultsController/AuthController |
| C2 | `foodai-ai-service/app/main.py`, `schemas.py`, `model_loader.py`, `predictor.py` | API/model/pipeline/URL constraints; không chạy model, không audit helper nhỏ |
| C3 | `foodAI/backend/src/main/java/com/foodai/backend/service/RecognitionService.java` | Tìm async/mock/client và đọc đoạn session→afterCommit→POST/ingestion |
| C4 | `foodAI/Database/FoodAI_Consolidated_Database.sql`, `migrations/drafts/20261116_data02_forward.sql` | Tìm CREATE/PK/FK/UNIQUE có mục tiêu; không execute SQL |
| C5 | `foodAI/Database/catalog/catalog-input.pending.json` | Class_id/label; không biến pending manifest thành approved catalog |
| C6 | `foodAI/backend/src/main/java/com/foodai/backend/auth/SecurityConfig.java` | Tìm permitAll/auth/CSRF/stateless/CORS/BCrypt; không audit bảo mật toàn hệ thống |

DTO bổ trợ đã đọc: `backend/src/main/java/com/foodai/backend/dto/request/{CreateRecognitionSessionRequest,CreateDiaryMealRequest,ConfirmRecognitionItemRequest}.java` trong repo foodAI. Callback header chính xác `X-FoodAI-AI-Key`, cấu hình `FOODAI_AI_INTERNAL_KEY` tối thiểu 32 ký tự; thiếu cấu hình trả 503, sai key 401, comparison MessageDigest.isEqual. BCryptPasswordEncoder có trong SecurityConfig. [C1,C6]

### Thông tin cần xác minh bổ sung, theo ưu tiên

1. **API field completeness:** request/response DTO cụ thể cho auth/profile/settings/goals/nutrition/audit/image-delete/health, query pagination/filters, error envelopes và caller FE thực tế. Chưa có đủ bằng chứng để viết OpenAPI hoàn chỉnh hoặc coi tất cả màn hình đã nối backend.
2. **Tình trạng hiện tại:** gate/hash approval chain khi cần tiếp tục từng task; giải quyết LIVE-ACCEPT-01 header draft đối lập prose LIVE-ACCEPT-02 nói all-approved. Không tự sửa report hay approval.
3. **Real data:** DATA08 source-use/mapping/quote approval, import có phép và REC04 TC29; grocery catalog thực và quyền redistribution/coordinates. 0 quotes/0 stores là snapshot tài liệu hiện hành, không query live.
4. **AI research:** pinned model revision/current weights hash, dataset/annotation/training split, measured metrics và phạm vi nhãn. Không mở rộng khảo sát audit/datasets trong V0.1; không đưa accuracy thiếu evidence vào đồ án.
5. **Deployment/security:** production topology/host/container/network, TLS/proxy/secret management, AI auth/error sanitization, callback caller, RBAC admin/audit và load/multi-instance limits. Không có bằng chứng để tự vẽ hạ tầng production hoặc queue.
6. **Schema vận hành:** chỉ liệt kê 24 bảng nghiệp vụ; guard/marker tables phụ trợ, toàn bộ CHECK/index và schema drift hiện tại chưa đối chiếu. Không coi một baseline cũ là deployment script đầy đủ.
7. **Tài liệu tổng thể:** chưa thấy file master specification trong tập đường dẫn đã liệt kê. Không tuyên bố workspace hoàn toàn không có bản master ở định dạng/thư mục khác. Đã dừng mở rộng khảo sát để giữ V0.1 hữu ích và tiết kiệm token.

### Quy tắc dùng cho đồ án/sơ đồ sau này

Dùng mục 3–5 cho component/deployment outline và connector; mục 7 cho ERD nền; mục 9 cho sequence nghiệp vụ. Giữ tên interface/bbox, ranh giới grocery-local/restaurant-provider và synchronous HTTP bên trong orchestration async. Mọi phần TO-BE/PLANNED/PENDING phải được đánh dấu riêng; không biến test fixtures thành catalog, historical verification thành runtime hiện tại hoặc approval thành release readiness. File này không chứa Mermaid hay traceability matrix.

---

## 11. Cập nhật V0.5 — FoodAI v1.0 Integration & Live Acceptance (2026-12-02)

- **Ownership & Branch:** Antigravity tiếp quản toàn bộ quyền sở hữu kỹ thuật (FE, BE, DB, Algorithm, Data, Integration, Live Acceptance) trên nhánh `feat/FOODAI-V1-INTEGRATION` (integration base `64c50e9`, chưa commit checkpoint mới, chưa push/merge `main`/`develop`).
- **Kiến trúc & Live Stack (`VERIFIED` trên `foodai_staging`):**
  - **MySQL 8 (`127.0.0.1:3306/foodai_staging`):** 31 bảng InnoDB (`28` bảng trước `DATA-ALGORITHM-01` + `3` support tables `admin_request_receipts`, `admin_catalog_metadata`, `admin_catalog_metadata_history`), runtime principal `foodai_arw@127.0.0.1` (least-privilege DML, không `root`), `spring.jpa.hibernate.ddl-auto=validate`.
  - **AI Service (`127.0.0.1:8000`):** FastAPI + YOLOv8 (`model_loaded=true`), xác minh end-to-end single-food (`sessionId=47`, `COMPLETED`, `itemsCount=1`) và multi-food (`sessionId=48`, `COMPLETED`, `itemsCount=2`: *Phở bò*, *Xôi mặn*).
  - **Backend (`127.0.0.1:8080`):** Java 21 Spring Boot (`LocalStagingLauncher`), `foodai.data02.enabled=true`, `foodai.cook-home.enabled=true`, `foodai.admin.operational-source-offset=+07:00`, `foodai.admin.price-region=DN_PILOT`, pinned catalog `cook-home-prices.v1.json` (`COOK_HOME_ESTIMATED_V1`, SHA-256 `aa530b81edee445768b45eb5986b2a90dc9ace33c3ad99ec0710583da23bf722`).
  - **Frontend (`127.0.0.1:5500`):** Static HTML/CSS/JS, UI Design System giữ nguyên từ `FINAL-POLISH-01` (no redesign), responsive mobile `390×844` (`0` overflow, `0` console/page errors).
- **Nutrition Catalog & Provenance (`VERIFIED` trên staging; `ESTIMATED` cho món composite/giá):**
  - `30/30` công thức đạt `COMPLETE` (`missing=0`) theo `AdminDashboardService.summary`.
  - `77/77` `nutrition_references` đủ 4 chỉ số (`kcal`, `protein_g`, `carbs_g`, `fat_g`, `USDA_FDC` CC0-1.0); `0` `UNKNOWN` state trong `ingredients`; `DataAlgorithmConversions` chuyển đổi `ML`/`L` (`water=1.000`, `cooking-oil=0.920`, `rice-vinegar=1.010` g/ml).
  - `20/20` YOLO `foods` (`id` 22–41) có structured citation (NIN Vietnam 2017 / USDA FDC SR Legacy), giữ nhãn `data_quality='ESTIMATED'`.
- **Recommendation & Cook Home (`IMPLEMENTED` & `VERIFIED` theo Contract Amendment):**
  - `DataAlgorithmAssessment.BudgetStatus`: `QUALIFIED` (chỉ `VERIFIED`), `ESTIMATED_WITHIN_BUDGET`, `ESTIMATED_MAY_EXCEED`, `OVER_BUDGET`, `UNKNOWN`, `NOT_REQUESTED`.
  - `Placement`: `QUALIFIED_RECOMMENDATION`, `ESTIMATED_RECOMMENDATION`, `DISCOVERY`, `EXCLUDED`. `dishes[]` ưu tiên `QUALIFIED` → `ESTIMATED_WITHIN_BUDGET` → `ESTIMATED_MAY_EXCEED`; không chứa `OVER_BUDGET`/`UNKNOWN`; giữ nguyên allergy filters, age-group safety (vị thành niên không dùng mục tiêu giảm cân/hạn chế năng lượng).
  - `DataAlgorithmPriceSource.findQuote`: resolver dùng chung cho `NextMealRecommendationService` và `CookHomeService` (fallback `RAW` → `UNKNOWN` giới hạn đúng 6 staples), giúp `consumption` & `purchase` cost khớp 100% (xác minh live recipe `4, 5, 6`).
  - Frontend (`recommendations.js`, `cook-home.js`): hiển thị khoảng giá `min–max đ`, nhãn `"Chi phí ước tính"`, cảnh báo `"Có thể vượt ngân sách"`, phân biệt consumption vs purchase, trừ pantry, checklist mua sắm, cách nấu.
- **Nearby, Eat Out, Diary, Admin Console (`VERIFIED`):**
  - **Nearby:** 49 cửa hàng OSM hợp lệ (`1.2.0-osm-dn`, Thanh Khê & Hải Châu), Geoapify fallback khi consent, Google Maps fallback.
  - **Eat Out:** Mở Google Maps theo đúng tên món.
  - **Diary:** `DELETE /api/v1/diary/meals/{mealId}/items/{itemId}` atomic; modal xác nhận xóa món cuối và nút Hủy/backdrop (`BUG-DA01DIARY-UI-01` fixed).
  - **Admin Console:** RBAC `403` cho USER, KPI (`30/30` nutrition, `80` users, `24` foods, `30` recipes) + 2 SVG charts (`Promise.allSettled` resilience), 7 resource CRUD + `stores`/`images` read-only + `audit-logs` GET-only (`BUG-DA01ADMIN-01/02/03` fixed). Health data access qua PEP/audit `REQUIRES_NEW` fail-closed.
- **Kết quả kiểm thử & Giới hạn (`Known Limitations` & `PENDING` / `FUTURE WORK`):**
  - `DATA-ALGORITHM-01`: **46 PASS / 0 FAIL / 1 PENDING** (`TC-DA01LIVE-LIVE-001` restore drill giữ `PENDING` theo Quyết định 4).
  - Backend full portable suite: **428/428 PASS** (trước sửa hẹp cuối ở `CookHomeService`/`DataAlgorithmPriceSource`); targeted sau sửa cuối: **33/33 PASS**; Database: **17/17 PASS**; Frontend `npm test`: **PASS** (`0` fail).
  - **Known limitations:** `50` quotes giá vẫn là `ESTIMATED` (`0` DB `VERIFIED` quotes); `22/30` ảnh công thức dùng `food-placeholder.svg`; chưa chạy restore drill trên target DB riêng (`FUTURE WORK` trước production).

---

## 12. Cập nhật V0.6 — Discovery Gacha & Overture POI Integration (2026-12-03)

- **Workflow & Git Checkpoint:**
  - `DISCOVERY-GACHA-FOUNDATION-01` (Phase A) & `DISCOVERY-POI-INTEGRATION-01` (Phase B): **ALL-APPROVED** (`01`–`06` approved, `gate.py validate`: `0 lỗi, 0 cảnh báo`).
  - Commit `ebf2a9a5cf57ea78da7958d86c3b1ea4b5298b90` (`ebf2a9a`) trên nhánh `feat/DISCOVERY-POI-INTEGRATION-01` (tách từ `9a04f6b` cùng nhánh `feat/FOODAI-V1-INTEGRATION`), đã fast-forward tích hợp vào nhánh đích chính thức `duyanh_closebeta` (`5a7db9b..ebf2a9a`).
  - Commit `57e8f4c3a4bec4fd4224c887490b53fbc268432e` (`57e8f4c`) trên `duyanh_closebeta`: tích hợp monorepo `foodai-ai-service/` (kèm `models/best.pt` 22.5 MB qua Git LFS OID `5797fa2d2d`, `.gitattributes`, `.gitignore`, `README.md`, 5/5 Python unit tests & `/health` `model_loaded=true` PASS; giữ nguyên repo gốc `D:/FoodAI/foodai-ai-service`) và push lên `origin` (`https://github.com/MinhHwy/foodAI.git`). Không merge `main`/`develop`; loại trừ `venv/`, `__pycache__/`, `.env`, `.private.json`, `.dpapi`, `artifacts/`.
  - Commit `6beac7ee4ba3eb2b41be3ca352b4fd666d99d0d9` (`6beac7e`) trên `duyanh_closebeta`: thêm **One-Click Launcher** (`START_FOODAI.bat`, `STATUS_FOODAI.bat`, `STOP_FOODAI.bat`, `tools/launcher/FoodAI-Launcher.psm1`, cập nhật `README.md` & `.gitignore`). Launcher kiểm tra MySQL (`3306`), khởi động AI (`8000`), Backend (`8080`, `/api/health`), Frontend (`5500`, bỏ qua WindowsApps Python stub), mở trình duyệt, theo dõi PID an toàn (`pid`, `processName`, `startTimeTicks`) chống kill nhầm khi PID tái sử dụng và dừng đệ quy process tree Backend (`Stop-ProcessTree`). Smoke test thực tế `START` → `STATUS` (`OK (200)`) → `STOP` → PID-reuse check **PASS**.
  - **Task `PRODUCT-LIVE-REMEDIATION-01` (Phase A–C, ALL-APPROVED `01`–`06`, `gate.py validate`: `0` lỗi):**
    - Phase A/B (`00-root-cause-audit.md`, `01-runtime-recovery.md`): xác định lỗi `503 RECOMMENDATIONS_NOT_CONFIGURED` do lệch SHA-256 LF (`aa530b81...`) vs CRLF (`3355ee55...`) trên Windows và thiếu `foodai.admin.price-region`.
    - Phase C (`01`–`06` approved): (C5) LF normalization trong `CookHomePriceCatalog.read()` + `.gitattributes` `eol=lf`; (C1) tách Recipe/Nutrition khỏi Price (`CookHomeService`, `RecipeCalculator` cho phép `region=null`, `DataAlgorithmPriceSource` graceful `Snapshot.unavailable()`); (C2) `NextMealRecommendationService` chấp nhận `ESTIMATED_WITHIN_BUDGET` không cần `optIn`, giữ `optIn && includeDiscovery` bypass cho `UNKNOWN`; (C3) `DishSearchNormalizer` + `PoiSearchService` 3-tier (`NAME_MATCH`/`FAMILY_MATCH`/`CATEGORY_MATCH`) + `OverturePoiIngestService` `afterCommit()` invalidation; (C4) map 6 onboarding `UserDietaryPreference` keys + dynamic pool reset (`DiscoveryService`, `gacha.js`) + `backTarget` (`events.js`, `cook-home.js`, `eat-out.js`). Verification: `164/164` Backend PASS, `241/241` Frontend PASS, `29/29` AC PASS, `BUG-C-01..08` CLOSED, live desktop/mobile PASS.
- **Database & Overture POI Dataset (`VERIFIED` trên `foodai_staging`):**
  - Thêm 2 bảng InnoDB (`20261203_discovery_poi_forward.sql`): `discovery_pois` và `discovery_poi_assessments` (`ON DELETE CASCADE`), `ddl-auto=validate` PASS; `31` bảng nghiệp vụ trước đó giữ nguyên checksums.
  - Dữ liệu đã import idempotent: **10.483** `SOURCE_BACKED` / `ASSESSED` POIs Đà Nẵng (`4.937 CAFE + 5.546 RESTAURANT`, `0 FAST_FOOD` rollout, `0 FOOD_COURT`), `46` Foursquare timestamps không timezone bị `REJECTED` (R6 deferred).
- **Backend (`DiscoveryController`, `DiscoveryCatalogAdapter`, `com.foodai.backend.discovery.poi.*`):**
  - `GET /api/v1/discovery/places`: trả `overture-dn`, `isMock=false`, `Cache-Control: no-store`, keyset cursor pagination (`limit ≤ 20`), Vietnamese NFD + `đ→d` search, area/category filtering, bounded bbox + Haversine (`consent=true` → `STRAIGHT_LINE`), Google Maps fallback khi rỗng, localized error codes (`400 CONSENT_REQUIRED`, `INVALID_COORDINATES`, `INVALID_FILTER`, `STALE_CURSOR`, `503 PROVIDER_UNAVAILABLE`).
  - `DiscoveryCatalogAdapter`: log `WARN` kèm `effectiveRegion` khi lỗi, cache catalog đọc-chung theo `effectiveRegion` (TTL 5 phút) và tách biệt hoàn toàn allergy filtering per-user.
  - Phase A endpoints `GET /api/v1/discovery/feed` và `POST /api/v1/discovery/gacha` bảo toàn.
- **Frontend (`discovery.js`, `gacha.js`, `pages/discovery.js`, `eat-out.js`, `api.js`):**
  - Tab **Địa điểm ăn uống** nối live `GET /api/v1/discovery/places`, hiển thị tier `SOURCE_BACKED` (`chưa xác minh hoạt động`), attribution/license chips, disclaimer Overture Maps Foundation, không bịa rating/giờ mở cửa/ảnh/menu, phục hồi `STALE_CURSOR` UI, và bảo toàn handoff **Gacha / Khám phá món → Nấu tại nhà (`#cook-home`) / Ăn ngoài (`#eat-out`)**.
- **Kết quả Stage 5 & 6 (`VERIFIED`):**
  - Workbook: **26 Pass / 1 Fail** (`TC-DPOI-26` R6 Owner accepted/deferred) **/ 0 Pending**.
  - Live API checks (`14/15` PASS + `1` non-blocking Low observation về malformed non-Base64 cursor), Provider 503/200 recovery PASS, Fixture atomicity/cascade/demotion/allergy-isolation/token-revocation (`13/13` PASS, cleanup `0` failures), Live Browser QA (`10/10` PASS, `0` pageErrors trên desktop & mobile `390×844`).

---

## 13. Cập nhật V0.7 — Phase D UI/UX Remediation (2026-12-04)

- **Workflow & Gate Checkpoint:**
  - **`PRODUCT-UI-REMEDIATION-01` (Phase D):** **ALL-APPROVED** (`01-requirement.md`, `03-plan.md`, `04-impl-notes.md`, `05-test-report.md`, `06-review.md` đều `approved`, `gate.py validate`: `0 lỗi, 0 cảnh báo`; `scope.py --stage implement` & `--stage review`: `OK`).
  - **Git Checkpoint (`foodAI`, nhánh `duyanh_closebeta`, local HEAD `8f174b4`):** Đã tạo local commit `8f174b4bd6e79e81dbbdd8641374b31be4beaf41` (`34 files changed, 1004 insertions(+), 186 deletions(-)`) gộp Phase C + Phase D; working tree **clean** (`0` dirty), chưa push remote.
- **Phạm vi kỹ thuật đã hoàn tất (thuần Frontend `foodAI/frontend/`):**
  - **D1 (`Eat Out` / `Find Places` hợp nhất):** Hợp nhất luồng tìm quán từ Next Meal (`handoff-eat-out`), Discovery Dishes và Gacha (`discovery-find-dish-places`) về `#discovery` tab `places`, truyền `dishQuery` qua `FoodAIDiscovery.searchPlaces()` (`core/discovery.js:240`) và tách biệt tìm kiếm `q` thủ công (`setPlaceFilters` trong `pages/discovery.js`), sửa `BUG-D-01`. Tinh gọn card POI, chuyển version/license (`Overture`, `CDLA-Permissive-2.0`, `Apache-2.0`, `CC0-1.0`) xuống footer `<details>`, giải mã HTML entities an toàn giữ XSS protection (`decodeHtmlEntities` + `esc`).
  - **D2 (`Cook Home`) & D3 (`Next Meal` / `Dashboard`):** Hoàn thiện checklist nguyên liệu, các bước nấu đánh số, chi phí tiếng Việt (bỏ lặp `"Chưa có dữ liệu"`, bỏ raw `UNKNOWN`/`UNAVAILABLE`, sửa curly quotes), tách biệt `errorState`/`emptyState`, ẩn raw enums, và thêm cross-feature invalidation (`nextMealState` & `FoodAIDiscoveryPage`) khi đổi token hoặc sửa Profile/Diary.
  - **D5 (`Design System` & Responsive) & Ranh giới D4:** Đồng bộ tokens Emerald `#059669` / Accent `#EA580C` / `Be Vietnam Pro`, responsive `375px–1440px`. Bảo toàn `core/gacha.js` và `#gacha-stage` để tách D4 Food Gacha Animation cho Claude Pro triển khai độc lập.
- **Kết quả kiểm thử & Backlog (`VERIFIED`):**
  - **10/10 AC PASS**, **`BUG-D-01` CLOSED**, `npm test` **241/241 PASS**, `ui-remediation-d.test.cjs` **8/8 PASS**, live Playwright `desktop-1280` & `mobile-390` (`uiCount: 20 === apiCount: 20 === directApiCount: 20`, `0` console/page errors). Lưu ý phân biệt tính nhất quán UI–API (`20 === 20`) với độ chính xác ngữ nghĩa POI bán món.
  - **Backlog `DISCOVERY-POI-INTEGRATION-01` (`OBS-D-02`, Low / non-blocking):** Khi đang ở ngữ cảnh món (`#discovery-place-q` rỗng `""`) và đổi `#discovery-place-category` rồi bấm `Tìm địa điểm`, `events.js:385` truyền `q: ""` khiến `setPlaceFilters` xóa `selectedDishContext`/`dishQuery`. Cần chỉnh `setPlaceFilters` chỉ xóa `selectedDishContext` khi `next.q.trim() !== ''`.

---

## 14. Product-First Development Policy (Owner Decision — 2026-12-04)

- **Ưu tiên cốt lõi:** Ưu tiên giá trị sản phẩm và trải nghiệm người dùng; tập trung theo thứ tự: (1) Recommendation Engine, (2) Personal Nutrition Engine, (3) Budget Intelligence, (4) Cook Home / Eat Out, (5) AI Recognition & Diary, (6) Supporting features.
- **Xử lý defect & remediation:** Chỉ bắt buộc remediation đối với lỗi ảnh hưởng đáng kể đến chức năng, trải nghiệm, an toàn hoặc toàn vẹn dữ liệu (`P0`/`P1`). Finding nhỏ, technical debt và tối ưu không cần thiết (`P2`/`P3`) được đưa vào backlog, không chặn tiến độ.
- **Kiểm thử & bằng chứng:** Tái sử dụng evidence hợp lệ, tránh test lặp lại khi phạm vi liên quan không thay đổi; không tự ý hạ acceptance criteria hoặc bỏ qua lỗi an toàn.
- **Phân công Claude Pro:** Claude Pro chỉ đảm nhiệm logic, coding và complex reasoning; tuyệt đối không giao Test hoặc Review.

---

## 15. Cập nhật V0.8 — Phase E Closure (`DISCOVERY-POI-QUALITY-01`) & Phase F Initiation (`2026-12-04`)

- **Phase E (`DISCOVERY-POI-QUALITY-01`) ALL-APPROVED:** `01`, `03`, `04`, `05`, `06` đều `approved` (`gate.py validate`: `0 lỗi, 0 cảnh báo`); `8/8` AC **PASS**; `BUG-E-01`, `BUG-E-02`, `BUG-E-03` **CLOSED**; `core/gacha.js` bảo toàn nguyên vẹn.
- **Git Checkpoint (`foodAI`, nhánh `duyanh_closebeta`):** Local commit **`45c69c5`** (`45c69c53588dba75ee7541fa7900b92e1e051d12`, đúng `10` file trong scope); working tree clean, chưa push remote.
- **Non-blocking Backlog (Phase E Review — không remediation):** (1) Token `< 3` ký tự bỏ khỏi SQL `buildDishNameSearchTerms()` và `area`-only/`no-filter` nạp `10,483` rows; (2) Chuỗi `'Hà Nội'` khớp tên một số quán tại Đà Nẵng nên test empty-state dùng `'Ngoại tỉnh Test 999'`.
- **Phase F (`CORE-RECOMMENDATION-01`) Ready for Track B1:** `01-requirement.md`, `02-contract.md`, `03-plan.md` đã `approved`; gate `implement` đã mở; worktree `D:\FoodAI\worktrees\core-rec-01-b1` (nhánh `feat/CORE-REC-01-b1` từ `45c69c5`) đã sẵn sàng cho Codex Track B1.

## Owner closure — IMG-UPLOAD-BUG-01 — 2026-12-04

Owner decision: **CLOSED — NOT REPRODUCIBLE AFTER BACKEND RESTART**. This incident is **no longer a release blocker**. This supersedes earlier pending-closure/recognition-investigation guidance for this incident. Neither FIXED nor ROOT CAUSE IDENTIFIED is claimed. Other product release gates remain independent.

Reuse existing evidence only: work/IMG-UPLOAD-BUG-01/evidence/before-cleanup-e2e.json and after-cleanup-e2e.json. Real AI com_tam, food33, nutrition100g, FE render, explicit confirmation, Diary114/115 and persisted read/reload PASS. Nutrition retains unverified source flags. No tests rerun for closure.

Read-only closure verification: foodAI git status/diff clean; temporary printStackTrace/TEMP DEBUG/ApiExceptionHandler caught instrumentation absent. No additional source edits, MultipartConfigElement, business changes, empty source commit or remote push.

Workflow: closure disposition records explicit Owner consent. Requirement approval metadata remains draft until Owner runs in their terminal:
`py -3.12 D:/FoodAI/.agents/scripts/gate.py approve IMG-UPLOAD-BUG-01 requirement`
Then inspect with `py -3.12 D:/FoodAI/.agents/scripts/gate.py IMG-UPLOAD-BUG-01`. The gate has no close command. Approval acknowledges diagnostics/closure; do not proceed to unnecessary implementation/test/review stages. Agent has not run approve or modified approval hashes.

Monitoring backlog: work/IMG-UPLOAD-BUG-01/BACKLOG.md. Reopen only upon recurrence, collect sanitized failure evidence at the actual failing stage, recheck gate/approval before any fix. No proactive retest/remediation planned.

Documentation updated: HANDOVER.md, FOODAI_MASTER_SYSTEM_KNOWLEDGE.md, task requirement and backlog. Root D:/FoodAI is not a Git repository; no repository initialized or artifacts relocated. Source repo remains clean; no commit/push performed. Master Knowledge V0.4 snapshot is preserved.

Next product work follows Owner priorities: Recommendation Engine, Personal Nutrition, Budget Intelligence, Cook Home/Eat Out. Start the next concrete task through its own gate; no second workflow stage executed in this closure turn.
