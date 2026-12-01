# DATA-04 — Verified Nutrition & Ingredient Pricing

Ngày kiểm tra: **2026-11-16**. Repository `D:\FoodAI\foodAI`, branch **duyanh_closebeta**, HEAD `5a7db9b3e921b184914d05bd4491dcb569d38d12` giữ nguyên.

## 1. Kết luận và preflight

**DATA-04: BLOCKED về bổ sung dữ liệu thật.** Chưa có nutrition/price reference đủ điều kiện nhập. Không tạo calories/giá để làm đầy catalog. Đã hoàn thành kiểm tra cấu hình, schema/catalog, backup, nghiên cứu nguồn có giới hạn, quyết định mapping và regression + API E2E với dữ liệu staging hiện có. Phân biệt các kiểm tra này với việc xác minh calculation trên reference thật mới: phần sau **chưa thực hiện được**.

Đã đọc DATA-01 source research, DATA-02 implementation, REC-01 implementation, DATA-03 pilot và DATA-03B expansion; đối chiếu DataModel, DataRepository, UsdaClient, RecipeCalculator, JdbcRecommendationCatalog và recommendation contract thực tế. Giữ nguyên mọi thay đổi chưa commit và file untracked, gồm `frontend/tests/tiles-network-diagnostic.cjs`. Không sửa application code, credentials, Windows/DNS, AI Service hoặc schema/migration. Không commit/stage/push/merge.

| Preflight | Bằng chứng / kết quả |
|---|---|
| Branch | duyanh_closebeta — PASS |
| DB thực tế | TCP **127.0.0.1:3306/foodai_staging**, SELECT DATABASE(), @@port, @@server_uuid trước/sau backup — PASS |
| DATA-02 schema | 6/6 bảng, kiểm tra INFORMATION_SCHEMA.COLUMNS cho columns/basis/state/unit/provenance — PASS |
| Catalog | 13 ingredients, 5 recipes, 18 recipe lines, 19 steps |
| References | nutrition_references=0, ingredient_reference_prices=0 |
| Backup | mysqldump single-transaction, không tablespaces/GTID; exit 0, đủ CREATE TABLE của 26 bảng — PASS |
| Bảo toàn | Hash các hàng của cả 26 bảng trước/sau backup và trước/sau API test không đổi — PASS |
| USDA key | Process/User/Machine MISSING; scoped local declarations MISSING |

Backup riêng trong thư mục Git-ignored: `artifacts/data04/preflight-20261116T162037276769Z.sql`; SHA-256 `8abc718fb6d23c3ca08650ba20873ab0bd439c1c6d1dd3d25e7046f114d7c531`. Không đưa backup vào Git hoặc công khai; có thể chứa dữ liệu QA staging. Receipt/schema evidence: `artifacts/data04/preflight-result.json`, `schema-columns.tsv`, `before-hashes.json`. Không in server UUID, rows người dùng hoặc credentials. Backup PASS không có nghĩa là quyền nhập dữ liệu thiếu nguồn đã PASS.

## 2. Sources và quyền sử dụng

### Nutrition: USDA FoodData Central

[USDA API Guide](https://fdc.nal.usda.gov/api-guide/) xác nhận dữ liệu public domain/CC0 1.0 và yêu cầu API key để dùng API. Endpoint detail hiện có trong adapter là `GET https://api.nal.usda.gov/fdc/v1/food/{fdcId}`; key trong header `X-Api-Key`, không nằm trên URL. DATA-02 bean đọc `${USDA_API_KEY:}`; không tự sử dụng key Geoapify hoặc key khác.

Đã kiểm tra sự hiện diện của USDA_API_KEY trong process, User/Machine environment và những file cấu hình local liên quan ở repository/backend/config/resources; chỉ xuất SET/MISSING, không giá trị. Không tìm thấy literal USDA key. Không khẳng định đã tìm mọi secret store hoặc terminal độc lập trên máy. **USDA live: BLOCKED/MISSING KEY, 0 requests**. Không tự đăng ký, không dùng DEMO_KEY thay thế và không scrape website để vòng qua thiếu key.

USDA có quyền dữ liệu phù hợp, nhưng chưa có record/food equivalence nào được xác minh live trong DATA-04. Không gán FDC ID dựa trên trí nhớ hoặc tìm tên gần giống. Không lấy nutrition từ mô tả quảng cáo retailer. Existing adapter hỗ trợ Foundation/SR Legacy per100g; không nhận Branded/FNDDS khi chưa chuẩn hóa basis. Policy năng lượng hiện có: ATWATER_SPECIFIC (2048); macros 1003/1004/1005 theo G. Nếu record thiếu đúng energy method thì kcal vẫn NULL, không fallback ngầm hoặc tự tính 4-4-9.

### Giá: nghiên cứu có giới hạn, không import

Các trang dưới đây được xem ngày 2026-11-16 để đánh giá tính khả thi, không sao chép toàn bộ trang/ảnh vào catalog. Kết quả web có thể là bản crawl; ngày truy xuất **không** tự chứng minh đó là giá checkout thời gian thực hoặc ngày giá bắt đầu có hiệu lực.

| Nguồn đã xem | Thông tin có thể kiểm chứng | Những gì còn thiếu | Quyết định |
|---|---|---|---|
| [LOTTE Mart — Cà rốt 500G](https://www.lottemart.vn/vi-nsg/product/ca-rot-da-lat-500g-2292070000006-p63021) | Trang sản phẩm ghi pack 500 G, giá hiển thị 28.450 VND; thông báo giá gồm VAT, chưa phí giao hàng | Chưa xác minh quyền lưu/redistribute quote cho FoodAI; chưa xác minh region/store từ phiên người dùng; chưa xác minh cả pack là lượng đã sơ chế ăn được như ingredient catalog | PENDING; không nhập reference price |
| [Kingfoodmart — nhóm cà chua/dưa leo/ớt chuông](https://kingfoodmart.com/ca-chua-dua-leo-ot-chuong) và [homepage](https://kingfoodmart.com/) | Có bán lẻ rau và nhiều loại ưu đãi theo hình thức mua | Không chốt SKU/generic ingredient tương đương, vùng áp dụng và điều kiện giá; chưa có quyền reuse quote | PENDING; không lấy mức khuyến mại làm giá chung |
| [Kingfoodmart — terms](https://kingfoodmart.com/terms-and-conditions) | Điều khoản giao dịch OneLife | Không tìm thấy bằng chứng cấp phép cho FoodAI thu thập/tái phân phối database giá | Permission gate chưa PASS; không kết luận mọi hình thức dùng dữ liệu đều bị cấm |
| [TRF — cà chua](https://trf.com.vn/product/ca-chua/) | Search candidate có nhãn 500 g/giao Hà Nội | Mở trang thất bại bằng công cụ hiện có; chưa xác minh numeric quote, quyền và specification | BLOCKED; không sử dụng snippet làm quote |
| Bách Hóa Xanh | Tìm kiếm nguồn/terms chính thức chưa tìm được bằng chứng đầy đủ cho reuse price feed | Không dùng trang mirror, website có tên tương tự hoặc tracker bên thứ ba thay nguồn chính thức | Chưa đủ bằng chứng; không import |

Trang LOTTE liên quan trả nhiều giá `0 VND` ở các thẻ sản phẩm gợi ý; không thể coi là báo giá hàng miễn phí. Không nhập giá 0 từ loading/placeholder. Region `vi-nsg` trên URL không được tự chuyển thành region_code giá đã xác minh. Không khẳng định cần retailer license cho mọi sự kiện giá theo pháp luật; đây là gate bằng chứng/quyền của nhiệm vụ, chưa có cơ sở ký permission_verified=true cho nguồn hiện có.

Không gọi Geoapify và không suy giá/tồn kho từ POI. Không crawl hàng loạt, không gọi private endpoint retailer, không tự gửi email xin quyền. Hướng khả thi: quote/receipt do người dùng/đối tác cho phép sử dụng, có cửa hàng/khu vực/ngày, SKU, trọng lượng thực và điều kiện giá; hoặc feed retailer được cấp quyền.

## 3. Nutrition coverage và quyết định mapping

**0/13 ingredients có nutrition reference; 0/5 recipes có nutrition COMPLETE.** Đây là coverage thực tế trong staging, không phải đánh giá coverage toàn bộ USDA. Không sửa state/identity của ingredient có sẵn để ép một mapping vào calculator.

| Ingredient key | Tên / state hiện tại | Điều kiện mapping nutrition còn thiếu |
|---|---|---|
| data03-hmong-mustard-greens | Cải mèo / RAW | Xác minh giống/loài và edible raw part; không mặc định bằng mustard greens phổ thông chỉ vì tên gần |
| data03-water | Nước / UNKNOWN | Nước dùng/nước processing aid khác vai trò; không tự gán nước = 0 kcal hoặc đổi state |
| data03b-tofu | Đậu phụ trắng không gia vị / UNKNOWN | Loại đậu phụ, độ ẩm/chất đông tụ/preparation chưa rõ; không ép thành US firm/calcium tofu |
| data03b-tomato | Cà chua / RAW | Chọn record raw tomato tương đương sau kiểm tra specification và FDC detail |
| data03b-salt | Muối ăn / UNKNOWN | Cần spec muối và mapping trạng thái rõ; không tự thêm nutrition zero |
| data03b-scallion | Hành lá / RAW | Xác minh phần dùng, raw green onion/scallion tương đương |
| data03b-cucumber | Dưa chuột / RAW | Xác minh có vỏ/bỏ vỏ; draft hiện không yêu cầu gọt vỏ, không dùng record peeled ngầm |
| data03b-rice-vinegar | Giấm gạo thực phẩm / UNKNOWN | Loại giấm có/không đường, nồng độ; không thay bằng giấm khác; ML cần density có nguồn |
| data03b-sugar | Đường trắng / UNKNOWN | Xác minh đường sucrose/spec; state UNKNOWN hiện bị chặn tính, không tự sửa |
| data03b-pumpkin | Bí đỏ bỏ vỏ/hạt / RAW | Xác minh loại bí; không dùng canned pumpkin/cooked puree cho khối lượng sống |
| data03b-carrot | Cà rốt đã sơ chế / RAW | Chọn edible raw carrot tương đương, tránh cooked/baby substitute chưa review |
| data03b-button-mushroom | Nấm mỡ đã sơ chế / RAW | Xác minh white button species/raw; không dùng mixed mushroom/canned |
| data03b-cooking-oil | Dầu thực vật / UNKNOWN | Chưa biết dầu gì; không mặc định soybean/olive; ML cần density và lượng retention thực dùng |

Không có numeric nutrition/FDC IDs được điền trong bảng này. Các candidate tương đương mới chỉ là tiêu chí review, chưa là mapping được phê duyệt. 7 ingredient RAW, 6 UNKNOWN; RAW không tự đảm bảo equivalence đúng. Schema/loader hiện so state của reference với ingredient; calculator cố ý không tính UNKNOWN. Thay đổi identity/state cần quyết định dữ liệu riêng, không tự viết lại ingredient trong DATA-04.

## 4. Price coverage và đơn vị

**0/13 ingredients có quote đủ gate; 0/5 recipes có cost COMPLETE.** Từng nguyên liệu trong bảng trên vẫn UNKNOWN về giá; chưa có region với coverage hoàn chỉnh. Không coi nước, muối, đường hoặc processing aids là miễn phí vì lượng nhỏ.

Quote hợp lệ phải có: tên/SKU và ingredient key chính xác; source ID/HTTPS URL; priceAmount; basisQuantity >0; G/KG hoặc ML/L/PIECE đúng dimension; VND; region_code thực được xác minh; observed_at và retrieved_at; điều kiện VAT/khuyến mại/delivery; permission evidence. Cần phân biệt khối lượng mua nguyên củ với lượng sau sơ chế; không tự đặt edible yield=100%.

500 G và 1 KG có thể đổi theo hệ mét khi specification tương đương. ML/L không tự chuyển sang G; PIECE không có mass chuẩn thì chưa tính nutrition. Đơn giá tiêu dùng theo lượng dùng khác chi phí phải mua cả gói. Calculator REC-01 hiện trả **INGREDIENT_USE_ESTIMATE_NOT_STORE_CHECKOUT**, không tính tròn số gói/delivery. Giá chỉ tính khi vùng khớp và chưa quá 7 ngày theo REC-01 hiện tại; ngày có evidence cũ không được đổi thành hôm nay để vượt freshness.

Với listing cà rốt nêu trên, chưa chốt ingredient equivalence/edible basis, quyền và vùng nên không chạy phép tính recipe từ giá ấy. Không có quote “đã xác minh” hoặc estimated recipe cost thật nào được tạo ra từ số hiển thị tham khảo.

## 5. Calculation verification

Logic hiện có được kiểm tra lại bằng unit fixtures **chỉ trong tests**, không đưa chúng vào catalog:

- Nutrition = edible grams × nutrient per100g /100 khi state và equivalence phù hợp; servings dùng đúng yield. Không có mật độ được kiểm chứng thì ML/L/PIECE vẫn không có grams.
- Ingredient cost = lượng dùng cùng dimension / quote basisQuantity × amount; không suy region, freshness hoặc package rounding.
- Tính từng metric kcal/protein/fat/carbs/cost riêng: COMPLETE có total; PARTIAL chỉ knownSubtotal/knownPerServing; UNKNOWN giữ NULL; EMPTY tách biệt khỏi missing. Zero chỉ là known khi có reference hợp lệ thực sự cho zero.
- Thiếu giá không thể xác nhận budget. Known subtotal không là upper bound, không là total.
- Nước hấp/luộc bỏ đi, edible fraction, cooked yield và dầu retention chưa được mô hình hóa đầy đủ; không gọi tổng nguyên liệu sống là số đo của món chín.

**Unit/mock arithmetic PASS**, nhưng **verification với numeric reference thật mới: BLOCKED/NOT RUN**, vì chưa có dữ liệu vượt gate. Không dùng test fixtures làm bằng chứng nutrition hoặc giá thật đã đúng.

## 6. Staging import

**NOT RUN / BLOCKED**, 0 INSERT/UPDATE/DELETE/DDL. Chưa có records vượt cả validation + provenance, nên không tạo importer hoặc SQL seed chứa giá trị chưa xác minh. Không có yêu cầu migration mới; sáu bảng DATA-02 đủ lưu references theo 100g và quote hiện tại. Existing generic imports/unique constraints vẫn chưa phải bằng chứng DATA-04 import idempotency.

Trước và sau kiểm tra: ingredients=13, recipes=5, lines=18, steps=19, nutrition=0, prices=0. Hash cả 26 bảng không đổi, gồm foods/recognition/diary và pilot recipes. Không connect/write production foodai. Backup đã thực hiện dù cuối cùng không import. **Idempotent DATA-04 import: NOT RUN**, không đánh dấu PASS khi chưa có import.

Khi có dữ liệu đủ điều kiện, workflow tiếp theo phải: chốt manifest/source evidence + exact ingredient/state mapping → offline validation → staging guard lại → backup mới → transaction insert-only với source IDs duy nhất → compare exact existing references khi retry (khác nội dung thì reject/version mới) → verify original rows + API calculation. Không tự restore backup hoặc upsert ghi đè reference cũ.

## 7. Test results và API E2E thực

Spring Boot thật khởi động qua launcher có guard với `FOODAI_DATA02_ENABLED=true`, `-ReadOnlyCheck`, **ddl-auto=validate**, read-only pool. Port test **56419**, target foodai_staging. Login bằng QA fixture account có sẵn, không log JWT/password. Dừng process do harness tạo sau test; không đổi backend/service đang chạy khác.

| Test | Kết quả DATA-04 |
|---|---|
| Backend selection 14 suites | **79 PASS, 0 FAIL, 0 SKIP** |
| Frontend/schema npm test | **45 PASS, 0 FAIL, 0 SKIP** |
| SELECT staging/schema + backup | PASS |
| POST /api/v1/recommendations/menus không JWT | HTTP 401 |
| Strict cost, budget 100000 VND, people=2 | HTTP 200, INSUFFICIENT_COST_DATA, không có menu giả đủ ngân sách |
| allowUnverifiedCost=true | HTTP 200, UNVERIFIED_COST, referenceOnly=true, dataStatus=UNKNOWN |
| 4 người, 5 bữa × 1 món | 5 recipe keys riêng; quantities khớp manifest ×2; units/steps/source khớp |
| 2 bữa × 2 món | 4 recipe keys không trùng |
| 6 bữa cần 6 món riêng | INSUFFICIENT_DISTINCT_RECIPES |
| Nutrition/cost cả dish và menu | UNKNOWN; total và knownSubtotal NULL |
| Invalid budget=0 | HTTP 400, INVALID_RECOMMENDATION_REQUEST |
| Cache/header và side effects | Cache-Control no-store; hash 26 bảng không đổi |
| USDA live / verified-price import E2E | **BLOCKED / NOT RUN** |
| Browser live recommendation UI | NOT RUN; không có code/UI mới trong lượt này |

Backend suites: RecommendationEngine/Controller, DataFoundation, AuthoredProvenance, GeoapifyClient, PlacesService/Controller, NutritionCalculator, FoodDiaryService, RecognitionResultIngestionService, Ownership, AiCallback, CatalogNutritionDecoupling, MvpHttpContract. DATA-02 mock tests có coverage mapping, missing key/quota/errors, coverage arithmetic, raw/cooked, units, stale/wrong-region prices; không bị trình bày là live provider tests.

Evidence private: `artifacts/data04/sql-api-result.json`. Các harness tái sử dụng QA credentials hiện có kín, không nằm trong source được commit. Không chạy lại Maps browser/live providers vì không sửa application code/network; unit/frontend regression liên quan đã chạy. Không tiêu quota USDA/Geoapify: 0 requests từ harness/app test.

## 8. Remaining blockers và REC-02 readiness

1. **USDA key MISSING:** cần cấu hình USDA_API_KEY riêng trong môi trường backend/local ignored configuration, không gửi qua chat, không thay credentials đang có. Sau đó mới test nhỏ và review detail từng ingredient cần thiết.
2. **Nutrition equivalence:** cần người phụ trách xác minh 13 identities; UNKNOWN states/spec của sáu ingredients không tự sửa để có calories. Cần density/yield/retention có nguồn cho lượng thể tích/processing aids.
3. **Giá có nguồn và quyền:** cần quote/feed được phép dùng, vùng và ngày rõ ràng; hiện thiếu đủ điều kiện cho cả 13 ingredients. Các retailer URL là ứng viên nghiên cứu, không là permission grant hoặc giá checkout đã xác minh.
4. **Recipe quality:** 4/5 recipe là bản thảo tự biên soạn chưa thử bếp; cảnh báo và provenance được giữ. Nutrition references không tự biến các recipe đó thành món đã được xác minh.
5. **Nguồn thật chưa nhập:** chưa thể chứng minh numeric SQL-to-calculation E2E, COMPLETE coverage hoặc menu đáp ứng ngân sách thật. Không đánh dấu DATA-04 hoàn tất về dữ liệu.

**REC-02:** có thể tiếp tục UI pilot để hiển thị rõ UNKNOWN/UNVERIFIED_COST, sources và warning bản thảo; **NOT READY cho lời hứa dinh dưỡng hoàn chỉnh hoặc thực đơn được xác nhận trong ngân sách**. Blockers là dữ liệu/quyền/mapping, không phải lỗi HTTP 500 của catalog thiếu dữ liệu.

## 9. Files và an toàn

File repository được thêm trong lượt này: **chỉ `docs/v2/DATA-04-NUTRITION-PRICING.md`**. Không thay đổi các module/code/test/SQL hiện có. Private ignored artifacts: preflight/SQL-to-API harness, dump backup, schema columns và kết quả sanitized dưới `artifacts/data04/`. Không đưa credentials, raw auth response hoặc backup vào report/Git.
