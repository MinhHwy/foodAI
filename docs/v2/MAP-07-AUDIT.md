# MAP-07 — Audit kiến trúc thực đơn, nguyên liệu và mua sắm

Ngày: 16/11/2026. Repository: `D:\FoodAI\foodAI`.
Checkpoint HEAD: `5a7db9b3e921b184914d05bd4491dcb569d38d12`, branch `duyanh_closebeta`.
Chế độ: đọc source/schema/tài liệu; chỉ tạo báo cáo này. Không chạy ứng dụng/test, SQL hoặc Geoapify trong lượt audit.

## 1. Executive summary

**MAP-07 chưa được triển khai.** MAP-01–06 cung cấp tìm POI thật, vị trí tạm, consent, bản đồ và chỉ đường; chưa có cầu nối từ thực đơn đến nguyên liệu. Recommendation hiện có hai entity/repository làm nền tảng lưu kết quả, nhưng không tìm thấy controller/service/thuật toán tạo thực đơn theo tiền, API recipe hoặc giá nguyên liệu. Trang recommendations thực chất hiển thị catalog.

Không đủ dữ liệu để hứa thực đơn nằm trong ngân sách: thiếu recipe đã duyệt, định lượng theo khẩu phần, đơn vị/quy đổi và giá có nguồn/thời điểm. `foods.ingredients_summary` không thay thế được BOM nguyên liệu. `PlacesBudget` là quota request, không phải ngân sách mua thực phẩm.

Phương án tối thiểu: xây dữ liệu recipe và giá trước, tạo engine rule-based có giải thích/coverage, rồi mở trang Nearby ở mode grocery với shopping list nội bộ. Giữ việc tìm POI là thao tác riêng có consent, không suy luận cửa hàng có hàng hay giá rẻ nhất. Vị trí không cần gửi cho recommendation engine nếu không dùng nguồn giá theo vùng có căn cứ.

## 2. Phạm vi bằng chứng và tài liệu

- Đã xác nhận HEAD/branch/Git status. Trước audit chỉ có `frontend/tests/tiles-network-diagnostic.cjs` untracked; giữ nguyên file này, không chạy nó.
- Đối chiếu `docs/v2/MAP-01-02.md`, `MAP-03-06.md`, `GEOAPIFY-LIVE-REPORT.md`, `MAPS-REAL-E2E-REPORT.md`, `MAPS-DNS-DIAGNOSTICS.md`, `MAPS-TILE-PROVIDER-MIGRATION.md`; cùng README project/database và MVP checkpoint/contract.
- Tài liệu cũ có mô tả theo thời điểm triển khai: MAP-03–06 còn đoạn default OSMF và provider chưa live. Báo cáo tile migration mới nhất là bằng chứng lịch sử live thành công, không chứng minh recommendation hoàn thành.
- Không tìm thấy Proposal/SRS hoặc tài liệu PDF/DOCX có tên tương ứng trong cây repository được liệt kê, kể cả tìm tên file ẩn ngoài `.git`, dependencies, build/artifacts. Yêu cầu gốc về ngân sách/phạm vi vị trí từ các tài liệu đó: **UNKNOWN**. Không suy ra tài liệu ngoài repo không tồn tại.
- Schema được audit là SQL trong repo, không phải `INFORMATION_SCHEMA` live. Trạng thái schema/data MySQL hiện tại, số recipe, độ phủ giá và chất lượng nutrition live: **UNKNOWN**, không kết nối DB để suy diễn.

## 3. Inventory và truy vết recommendation

Đường dẫn backend bên dưới tính từ `backend/src/main/java/com/foodai/backend/`.

| Thành phần | Bằng chứng file / symbol | Trạng thái |
|---|---|---|
| Trang khám phá món | `frontend/js/pages/recommendations.js::recommendationsView()` hiển thị food grid, thông báo chưa gợi ý theo ngân sách calo | Có UI catalog thật, chưa có recommender |
| Catalog API | `frontend/js/core/catalog.js::loadCatalog()` → `GET /api/v1/foods?q=...&page=...&size=20` | Có request/pagination; không ranking theo ngân sách |
| Backend catalog | `food/controller/FoodController.java::catalog()` → trực tiếp `FoodRepository.searchCatalog()` → `foods`, `food_aliases`, category FK | Có; không có service recommendation trung gian |
| Catalog filter/DTO | `repository/FoodRepository.java::searchCatalog()` lọc PUBLISHED; `food/dto/CatalogFoodResponse.java` chứa identity/status/reference serving | Không trả ingredients/recipe/price; không chỉ chọn AVAILABLE |
| Nutrition nguyên bản | `FoodController.nutrition()` → `findById()` → `FoodNutritionResponse.from()`; `GET /api/v1/foods/{foodId}/nutrition` | Có per-100g/status/source; endpoint này không lọc PUBLISHED như catalog |
| Nutrition scale | `service/NutritionCalculator.java::forGrams()` trả null nếu thiếu grams/nutrition hoặc không AVAILABLE | Có phép tính; không suy ra giá/recipe từ nutrition |
| Tổng dinh dưỡng | `service/NutritionSummary.java`, `frontend/js/core/catalog.js::summarizeNutrition()` | Có EMPTY/COMPLETE/PARTIAL/UNKNOWN, knownSubtotal; tái sử dụng nguyên tắc coverage |
| Recommendation persistence | `entity/RecommendationRun.java`, `entity/RecommendationItem.java`, hai repository cùng tên | Chỉ entity/JpaRepository; tìm usages không thấy pipeline gọi engine |
| API/engine thực đơn | Không tìm thấy RecommendationController/Service hoặc API recommendation trong controllers/api client được rà soát | MISSING |
| Ngân sách tiền ăn | Không thấy request DTO, currency, cost model, price repository hay thuật toán ràng buộc tiền | MISSING |
| Nguyên liệu có định lượng | `entity/Food.java::ingredientsSummary` là TEXT nullable | PARTIAL dữ liệu mô tả; chưa có quan hệ/quantity/unit |
| Công thức và bước nấu | Không tìm thấy recipe entity/service/API/structured steps | MISSING |
| Thực đơn nhiều món | RecommendationItem có nhiều hàng/rank, nhưng chưa có quantities/servings/menu composition | Chưa phải generator nhiều món; MISSING |
| Route chi tiết/gắn diary | `frontend/js/router.js` chuyển cả recommendations/recommend-detail vào cùng view; `events.js` nhánh apply-recommendation chỉ đặt mealChoice và chuyển recognition-save | Placeholder/đường UI tồn tại; không chứng minh thực đơn được tạo hoặc lưu đúng |

Luồng hiện thực:

```text
recommendationsView ← foods trong bộ nhớ
    loadCatalog → FoodController.catalog → FoodRepository.searchCatalog → foods/aliases

RecommendationRunRepository / RecommendationItemRepository → hai bảng tương ứng
    [không tìm thấy controller/service nối với UI hoặc engine]

Nearby UI → createNearbyPlaces.search → PlacesController.nearby
    → PlacesService.search → GeoapifyClient.search → POI → Leaflet/list/directions
    [không có recipe/shopping-list context]
```

Các route mẫu `calorie-status` trong router có số liệu ngày mẫu hardcode; không dùng làm bằng chứng engine hay dữ liệu cá nhân. SourceType RECOMMENDATION trong diary là enum cho phép phân loại, không phải bằng chứng luồng khuyến nghị đã chạy. Không cần mở rộng hoặc sửa các placeholder này trong lượt audit.

## 4. Maps có thể tái sử dụng

| Khả năng | File / symbol và giới hạn |
|---|---|
| JWT, POST body, validation | `places/PlacesController.java::nearby/Search`; `/api/v1/places/nearby`; lat ±90, lon ±180; radius 100–5000m; mode grocery/restaurant; consent=true. `auth/SecurityConfig.java` giữ các API ngoài allowlist có auth |
| Nhóm cửa hàng | `PlacesService.categories()` allowlist market/supermarket/convenience/food; restaurant/cafe/fast_food. Không có ingredientId/recipeId trong request |
| Mapping POI | `PlacesService.search()` bỏ geometry/group/ID lỗi, dedup ID, lọc radius, sort khoảng cách; limit 20; trường name/address có thể null |
| Khoảng cách | `PlacesService.distance()` Haversine, làm tròn mét; STRAIGHT_LINE, không phải đường đi/giá vận chuyển |
| Upstream thật | `places/GeoapifyClient.java::search()` POST `https://api.geoapify.com/v2/places`, x-api-key ở backend, connect timeout 3s/deadline 6s, body ≤512KiB; không retry tự động |
| Quota cục bộ | `places/PlacesBudget.java::acquire()` default service dailyLimit=1000, clamp 1–3000; 4 requests/s, 10/user/phút, tối đa 1000 user buckets/phút. In-memory/process, reset khi restart; không phải đồng bộ quota account hoặc ngân sách tiền |
| Consent/location | `frontend/js/core/geolocation.js::createLocationService()` retention 5 phút, request chủ động, không persist; `nearby-places.js::createNearbyPlaces()` hủy/chặn stale response khi clear/expiry/revoke |
| UI/filters | `frontend/js/pages/nearby.js::nearbyView/nearbyCategories`; UI radius 500/1000/1500/3000/5000; đổi filter không tự gọi provider |
| Bản đồ | `frontend/js/core/nearby-map.js::mount/destroy/focus`; Leaflet, FOSSGIS raster, marker/list, trạng thái tải/lỗi; load sau consent |
| Chỉ đường | `nearby-places.js::placeDirectionsUrl()` mở Google Maps destination, không origin người dùng |

API trả `{places,provider,distanceType,limit}`, mỗi Place có id/name/address/coordinates/categories/distance. **Không có tồn kho, SKU, giá nguyên liệu hoặc xác nhận món đang bán** trong contract/code. Không dùng phân loại supermarket làm chứng cứ bán đủ shopping list; không gọi 20 search theo 20 nguyên liệu. POI có thể thiếu/cũ; limit 20 không bảo đảm liệt kê toàn bộ cửa hàng trong radius.

Bằng chứng LIVE gần nhất trong `MAPS-TILE-PROVIDER-MIGRATION.md`: 19/19 cases, grocery/restaurant mỗi nhóm 20 POI, tile HTTP 200 và desktop/mobile; đó là kết quả trước audit, không chạy lại lần này. Không xác minh quota/provider hiện tại bằng request mới.

## 5. Schema/API gap analysis

Baseline: `Database/FoodAI_Consolidated_Database.sql`, hướng dẫn `Database/README.md`; schema-only cho fresh staging, không được dùng để upgrade DB đã tồn tại. Nutrition drafts trong `Database/migrations/drafts/` không phải migration MAP-07 và không được chạy sau baseline một cách máy móc.

| Dữ liệu trong schema repo | Có / thiếu |
|---|---|
| foods | Có identity, category, ingredients_summary, serving label/grams, nullable per-100g nutrition, nutrition_source, quality, DRAFT/PUBLISHED/ARCHIVED |
| ingredients / recipes / recipe_ingredients / recipe_steps | Không thấy CREATE TABLE hoặc entity tương ứng trong repo |
| Giá và nguồn giá | Không thấy bảng/field ingredient price, currency, vendor quote, price date/region; ingredients_summary không định lượng |
| recommendation_runs | user_id NOT NULL FK users CASCADE; goal_id nullable FK goals SET NULL; target_date/meal_type, remaining_calories nullable, algorithm_version, created_at. Không monetary budget/servings/location |
| recommendation_items | run_id NOT NULL FK run CASCADE; food_id nullable FK foods SET NULL; rank_position unique trong run, score nullable check [0,1], reason_text. Rank là thứ tự ứng viên, không mô tả thành phần thực đơn |
| Food → recipe → ingredient | Chưa có quan hệ; không tự phân tích free text thành ground truth |
| Diary lịch sử | Có snapshots/nullable nutrition từ MVP. Không cần sửa hoặc tính lại để nối MAP-07 |

Không có bằng chứng seed chuẩn recipe/giá đã duyệt. Baseline schema-only và staging fixture không được coi là nguồn công thức/giá thật. 20 YOLO labels là danh mục nhận diện, không phải 20 recipe chuẩn; một food có nhiều biến thể recipe.

## 6. Kiến trúc tối thiểu đề xuất — CHƯA TRIỂN KHAI

```text
Budget/servings/preferences → RecommendationController
  → MenuRecommendationService
    → RecipeRepository + IngredientRepository + PriceQuoteRepository
    → CostEstimator + deterministic constrained candidate selection
  → menu + recipes/steps + aggregated shopping list + cost/nutrition coverage

Người dùng bấm xem nơi mua → context shopping list trong bộ nhớ
  → Nearby grocery → chủ động lấy vị trí + consent → API Places hiện có
  → cửa hàng quanh người dùng, không xác nhận tồn kho/giá từng shop
```

Giữ hai concern riêng: recommendation có thể chạy không có GPS; vị trí dùng tìm shop sau consent. Nếu UX nhập ngân sách và vị trí cùng một trang, không gửi GPS sang API thực đơn khi engine chưa dùng nguồn giá vùng. Không tự suy ra vùng giá từ GPS hoặc reverse-geocode mới. Chọn phạm vi giá/regionCode công khai có nguồn, hoặc region UNKNOWN. Không lưu tọa độ trong run/log/database.

### Quy tắc chi phí và dữ liệu thiếu

- Chốt một bữa, số người/khẩu phần, VND và định nghĩa ngân sách trước: **chi phí lượng nguyên liệu sử dụng** hay **số tiền cần mua theo đóng gói**. Hai giá trị khác nhau; đề xuất MVP hiển thị chi phí sử dụng ước tính, không gọi đó là số tiền chắc chắn tại quầy.
- Quote phải có amount, currency, quantity/unit cơ sở, nguồn, ngày quan sát và phạm vi địa lý. Dùng BigDecimal/DECIMAL; không cộng khác currency/unit thiếu conversion.
- Scale quantity theo recipe yield/servings; chỉ gộp cùng ingredient và đơn vị quy đổi tương thích. Không coi thiếu giá là 0, không tự đổi “1 bó” sang gram.
- Chỉ đánh dấu WITHIN_ESTIMATED_BUDGET nếu mọi nguyên liệu bắt buộc đã có giá hợp lệ theo chính sách freshness, conversion và tổng ước tính ≤ budget. Nếu thiếu: COST_UNKNOWN/PARTIAL với knownSubtotal, missing ingredients, không khẳng định nằm ngân sách.
- Nếu khoảng giá được dùng, ràng buộc theo upper bound và nêu rõ nguồn; chưa có upper bound thì không chứng nhận budget. NO_FEASIBLE_MENU khác thiếu dữ liệu; không trả menu vượt tiền hoặc bịa giá để đủ kết quả.
- Dinh dưỡng độc lập chi phí. Food PENDING có thể hiển thị recipe có nguồn, nhưng không đạt hard nutrition constraint nếu thiếu dữ liệu. Không suy ra nutrition recipe bằng cách cộng food per100g và ingredient nutrition gây double count; phải chốt nguồn/yield và quy tắc tính. Giữ UNKNOWN/PARTIAL thay vì 0.
- Dị ứng/chế độ ăn chỉ filter khi có dữ liệu kiểm chứng; không hứa an toàn dị ứng dựa tên món hoặc ingredients_summary thiếu thành phần.

### Schema additive dự kiến (thiết kế, không phải SQL thực thi)

1. `ingredients`: id, canonical name, base_unit, review_status, source/license metadata. Aliases là tùy chọn sau.
2. `recipes`: id, food_id FK, version, title, yield_servings, status, source/license/reviewed_at; food một-nhiều recipe. ARCHIVED không được dùng cho đề xuất mới; dữ liệu lịch sử phải có version/snapshot.
3. `recipe_ingredients`: recipe_id, ingredient_id, positive quantity, unit, optional/preparation note; không cho NULL quantity trong recipe được công bố nếu cần tính ngân sách.
4. `recipe_steps`: recipe_id, sequence unique, instruction có nguồn; thời gian/ảnh có thể trì hoãn.
5. `ingredient_price_quotes`: ingredient_id, price_amount, currency, basis_quantity/unit, observed_at, region_code nullable, source/reference/license, verification status. Không mặc định quote thuộc Geoapify POI hoặc shop gần nhất.
6. Nếu cần lưu recommendation: mở rộng run với nullable monetary_budget/currency/servings/algorithm/data-version metadata; **tạo bảng menu membership riêng** chứa recipe version và servings, không đổi nghĩa recommendation_items.rank_position thành món trong cùng menu. Lưu cost/recipe snapshots hoặc immutable versions để giá thay đổi không sửa lịch sử. Chọn persistence sau khi chốt UX; bản đề xuất tạm stateless không bắt buộc ghi run.

FK/index/check cụ thể cần review riêng: quantity/yield >0, amount ≥0, currency/unit allowlist, step uniqueness, recipe publication completeness, index published recipes và quote ingredient/region/date. Không cascade xóa recipe đã có lịch sử; dùng archive/restrict hoặc snapshot. SQL MySQL 8 DDL có implicit commit: cần migration theo giai đoạn, backup và rollback riêng sau phê duyệt, không hứa transaction rollback toàn bộ DDL. Giữ ddl-auto=validate và entity/schema đồng bộ khi rollout.

### API dự kiến — tất cả endpoint mới dưới đây CHƯA TỒN TẠI

| API đề xuất | Contract tối thiểu |
|---|---|
| `GET /api/v1/foods/{foodId}/recipes` | Recipe được công bố, version/yield/source; không biến catalog DTO hiện có thành payload lớn |
| `GET /api/v1/recipes/{recipeId}` | Ingredients với quantity/unit, ordered steps, nguồn/review status; nutrition/cost thiếu phải explicit |
| `POST /api/v1/recommendations/menus` | budgetAmount/currency/servings/meal scope; tùy chọn filters và regionCode có nguồn; không GPS. Validate bounds và giới hạn tổ hợp phía server |
| Response menu | Các recipe/version/servings, shopping list đã gộp, estimated cost/status/knownSubtotal/missing price lines/source dates, nutrition coverage, reason/algorithmVersion; không store inventory claim |
| Shopping list → Nearby | Frontend context tạm chỉ recipe/ingredient IDs và quantity/unit; vẫn gọi POST Places hiện tại sau consent. Không thêm tự động search theo từng nguyên liệu |

Quyết định API có persistence: nếu tạo run, cần ownership, idempotency key, GET run và snapshot; nếu stateless chỉ preview, không trả runId giả. Khi lưu/ghi diary sau này cần explicit user action và giữ idempotency hiện có; không thêm auto diary write vào MAP-07 tối thiểu.

## 7. Dữ liệu bắt buộc và có thể trì hoãn

**Bắt buộc trước budget recommendation có ý nghĩa:** recipe được review, nguồn/quyền sử dụng, ingredient identities, unit/quantity/yield, steps, giá có nguồn/ngày/vùng/quy mô đơn vị, quy tắc freshness và định nghĩa budget. Phải có đủ recipes tạo ít nhất một menu nhiều món khả thi trong phạm vi đã duyệt, không mặc định phải làm đủ 20 class trước pilot. Số lượng recipe/quote hiện có hợp lệ: UNKNOWN; số cần bổ sung phải kiểm kê sau khi chủ dữ liệu cung cấp, không bịa quota.

**Trì hoãn:** tồn kho/giá realtime từng shop, marketplace checkout, tối ưu tuyến đường, favorite shop, chia giỏ giữa nhiều cửa hàng, tự scrape giá, ingredient nutrition đầy đủ, ảnh/video hướng dẫn, cá nhân hóa ML, persistent shopping list, tối ưu thực đơn nhiều ngày. Không dùng Places API để thay thế các nguồn này.

## 8. Kế hoạch triển khai theo phụ thuộc

1. Duyệt scope một bữa/nhiều món, servings, currency, ý nghĩa ngân sách, nutrition hard/soft, dị ứng, freshness, quyền dùng dữ liệu. Xác nhận Proposal/SRS nếu có ngoài repo.
2. Audit/cung cấp dữ liệu recipe + quote có nguồn, xây publication gate; chưa đủ giá thì chỉ làm recipe browsing, không gắn nhãn budget PASS.
3. Duyệt schema/migration/rollback tách biệt, test DB cô lập và Hibernate validate trước khi áp dụng; giữ nguyên seed/history MVP.
4. Xây recipe read API + frontend chi tiết, test quantity/steps/source/archived.
5. Xây CostEstimator, unit normalization và constrained engine deterministic có giới hạn runtime/candidate count; unit tests về rounding, missing data, infeasible và budget boundaries.
6. Thêm UI budget/menu/shopping list; selection giữ trong memory, không đưa lat/lon vào route/localStorage. Phân biệt money budget, calorie target và Places quota.
7. Nối nút “Xem nơi mua gần tôi” tới grocery context. Router hiện clear location khi rời nearby: phải thiết kế chuyển context trước, không phá việc clear GPS. Context không tự cấp consent hoặc tự gọi provider.
8. Regression mock + isolated schema tests, rồi E2E staging với tối thiểu một search grocery thật sau dữ liệu test có nguồn. Không cần gọi provider cho từng món/nguyên liệu. Chỉ rollout sau review dữ liệu, security và policy tile.

## 9. Acceptance criteria / E2E dự kiến

- Menu API thật có thể trả ≥2 món có recipe/version/servings rõ ràng; UI không chỉ tái hiển thị catalog. Tất cả ingredients/steps đến từ nguồn đã duyệt.
- Budget validation từ chối âm/0/unsupported currency/quá bounds; không có menu khả thi trả trạng thái rõ, không vượt ngân sách lặng lẽ.
- Tính quote/unit/servings chính xác theo rounding rule; thiếu giá, nguồn cũ hoặc unit không quy đổi được trả PARTIAL/UNKNOWN, không hiển thị “đủ ngân sách”.
- Shopping list gộp đúng cùng ingredient/unit; không gộp đơn vị không tương thích. Đổi servings cập nhật quantities/cost coverage nhất quán.
- Food/recipe archived không được đề xuất mới; snapshot/version lịch sử không thay đổi khi catalog/quote cập nhật. Food PENDING không biến thành 0 kcal.
- Nút tìm nơi mua giữ menu/list context, mở grocery; GPS chỉ sau click, Places/tile chỉ sau consent thích hợp. Expiry/revoke/logout xóa vị trí và chặn late response; không log/store lat/lon.
- Provider thật trả POI/distance/list/marker trên desktop/mobile 390px; không UI claim shop có nguyên liệu, giá tốt nhất hoặc total thực mua nếu không có nguồn.
- JWT hết hạn, missing key, timeout, 429, empty POI và tile error giữ shopping list đọc được, không tạo dữ liệu giả hoặc retry provider vô hạn.
- Nếu lưu run: ownership chéo user bị chặn, retry idempotent, snapshots không bị tính lại. Không sửa lịch sử recognition/diary tự động.
- MVP recognition/nutrition/diary regression tiếp tục PASS. Ghi rõ mock vs LIVE; bài test có dữ liệu fixture synthetic không được coi là nguồn giá production.

## 10. Rủi ro / UNKNOWN / quyết định cần duyệt

Rủi ro chính là tính hợp lệ và freshness của giá/recipe, quy đổi unit/pack/yield, allergen incompleteness, số tổ hợp menu, quyền sử dụng nội dung, claim về ngân sách, stale context và lịch sử. Quota limiter hiện là per-process, không bảo vệ account nhiều instance; phải giới hạn/provider retry hợp lý thay vì fan-out theo ingredient. Consent provider không đồng nghĩa cho phép lưu GPS hoặc gửi cho engine/LLM khác.

FOSSGIS tile mặc định có phạm vi phi thương mại/lưu lượng vừa phải theo báo cáo migration; sản phẩm thương mại hoặc tải lớn cần provider review riêng. Không mở rộng MAP-07 thành MAP-08/inventory hoặc hứa SLA. Cấu hình gateway/APM/log runtime và dữ liệu MySQL live chưa được kiểm chứng trong audit này.

Cần duyệt: định nghĩa budget; phạm vi menu và serving; nguồn/giấy phép dữ liệu và người review; freshness/region; policy nutrition thiếu; stateless preview hay lưu run/version; yêu cầu dị ứng; mục tiêu phi thương mại và throughput. Chưa thể chốt số recipe/giá cần nhập hoặc migration cuối trước các quyết định đó.

**Kết luận:** có thể tái sử dụng Maps và catalog, nhưng không thể hoàn thiện MAP-07 chỉ bằng thêm nút Nearby. Recipe/ingredient/price và recommendation engine là các dependency còn thiếu. Báo cáo này là thiết kế đề xuất, không phải implementation hoặc bằng chứng E2E MAP-07 thành công.
