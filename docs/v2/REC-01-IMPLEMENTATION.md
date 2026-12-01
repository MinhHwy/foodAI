# REC-01 — Dynamic Budget Meal Recommendation Engine

Ngày: **16/11/2026**. Branch `duyanh_closebeta`, HEAD giữ nguyên `5a7db9b3`.

**Đã triển khai API và engine tạo menu động, không ghi menu/catalog hoặc gọi nguồn ngoài.** Unit/mock và HTTP staging catalog rỗng đã PASS. Chưa có recipe được duyệt trong DATA-02, nên chưa sẵn sàng đề xuất thực đơn thật cho người dùng. Không dùng fixtures để giả kết quả production.

## 1. Preflight và architecture

Đã đọc DATA-02 implementation, DATA-01 source research, MAP-07 audit; đối chiếu schema DATA-02, calculator, provenance, API/security hiện tại. Giữ nguyên các file DATA-02/audit/untracked có sẵn và `frontend/tests/tiles-network-diagnostic.cjs`. Ba file `RecommendationCatalog`, `RecommendationContract`, `RecommendationEngine` đã tồn tại untracked khi bắt đầu; tái sử dụng, chỉ sửa hai lỗi có test trong contract/engine, không ghi đè phần còn lại.

SELECT-only guard xác nhận **127.0.0.1:3306/foodai_staging**, sáu bảng DATA-02 tồn tại, mỗi bảng **0 rows**. Không migration mới, không seed/publish/UPDATE recipe, không ghi production `foodai`. Không sửa auth/security config, credentials, Windows/DNS/network hoặc AI Service; không commit/push/merge.

```text
JWT → RecommendationController → RecommendationService
    → JdbcRecommendationCatalog (snapshot SELECT trên DATA-02)
    → RecommendationEngine (scale, estimate, constraints, bounded beam search)
    → menu / ingredients / steps / provenance / coverage
```

Các beans catalog/engine/service bật cùng `foodai.data02.enabled=true` (`FOODAI_DATA02_ENABLED=true` ở process). DATA-02 repository kiểm tra schema khi module bật; REC catalog cũng guard endpoint/selected database staging. Module tắt trả lỗi cấu hình 503 thay vì giả catalog rỗng. Không thêm JPA entity, SQL init, scheduler hoặc persistence recommendation. Các bảng recommendation_runs/items cũ không bị dùng để lưu mọi tổ hợp.

## 2. API contract thực tế

**`POST /api/v1/recommendations/menus`**, JSON, yêu cầu JWT. Áp dụng `anyRequest().authenticated()` của SecurityConfig hiện có; controller còn kiểm tra CurrentUser. Response raw DTO như Places endpoint, `Cache-Control: no-store`.

Ví dụ request cấu trúc (ngân sách là input người dùng, không phải giá được tạo):

```json
{
  "budgetVnd": 100000,
  "people": 2,
  "mealCount": 2,
  "region": "REGION_CODE_FROM_REVIEWED_PRICE_DATA",
  "dishesPerMeal": 1,
  "excludedFoodIds": [],
  "excludedIngredientKeys": [],
  "allowUnverifiedCost": false
}
```

| Field | Validation / ý nghĩa |
|---|---|
| budgetVnd | Required, 1–100.000.000 VND, tối đa 2 chữ số thập phân; **tổng ngân sách cho tất cả người và tất cả bữa**, không phải mỗi người/bữa |
| people | Required 1–20; mỗi dish được scale để phục vụ số người này |
| mealCount | Required 1–7; số bữa đánh số, chưa gắn ngày/breakfast/lunch/dinner |
| region | Optional, strip/blank→null, tối đa 100 ký tự. Không GPS, không tự chọn vùng giá |
| dishesPerMeal | Optional, default 1, 1–3; cùng số dish cho mỗi bữa |
| excludedFoodIds | Optional set ≤100 positive IDs |
| excludedIngredientKeys | Optional set ≤100 nonblank keys, mỗi key ≤100 ký tự |
| allowUnverifiedCost | Optional, missing/null→false; chỉ true mới cho phép kết quả thiếu giá |

Không hỗ trợ ngầm allergy safety, diet tags, calorie target hoặc món chính/canh/rau vì DATA-02 chưa có metadata đủ căn cứ. Exclusion không phải bảo đảm không dị ứng hoặc đầy đủ thành phần.

Response gồm:

- `status`, `budgetStatus`, `dataStatus`, budget/people/mealCount/region echo.
- `meals[]`: mealNumber, dishes; mỗi dish có recipeId/key, optional foodId, title, scaled servings, ingredients quantity/unit/name/state, ordered steps và recipeSource.
- Mỗi ingredient có nguồn identity/nutrition/price nếu hợp lệ; không gửi raw provider response/key. Nguồn giá null nếu giá không thể tính cho request.
- `estimates` theo kcal, proteinG, fatG, carbsG, costVnd: status, total, knownSubtotal, perPersonAllMeals, missingIngredientCount. Tổng chỉ có khi COMPLETE; perPersonAllMeals là tổng trên mọi bữa chia số người, không phải mục tiêu mỗi bữa.
- Mỗi dish có `RecipeCalculator.Result` riêng với total/knownSubtotal/perServing/knownPerServing.
- `referenceOnly=true`, `costBasis=INGREDIENT_USE_ESTIMATE_NOT_STORE_CHECKOUT`, algorithmVersion `REC01_BEAM_V1`, evaluatedRecipes, searchExpansions, searchTruncated, notices.

`dataStatus` là COMPLETE nếu mọi metric hoàn chỉnh, PARTIAL nếu có ít nhất phần dữ liệu biết nhưng chưa đầy đủ, UNKNOWN nếu hoàn toàn thiếu. Một menu có giá đầy đủ nhưng thiếu toàn bộ nutrition có budgetStatus đủ ngân sách tham khảo và dataStatus PARTIAL; kcal vẫn UNKNOWN/null.

### Business statuses (HTTP 200)

| status | Ý nghĩa |
|---|---|
| RECOMMENDED | Tổ hợp có đủ giá tham khảo, tổng bảo thủ ≤ budget; budgetStatus WITHIN_ESTIMATED_BUDGET |
| UNVERIFIED_COST | Có menu tham khảo với giá thiếu, chỉ khi opt-in; không khẳng định đáp ứng budget |
| NO_ELIGIBLE_RECIPES | Không có recipe đủ điều kiện trong catalog ứng viên được duyệt/đã kiểm tra |
| INSUFFICIENT_DISTINCT_RECIPES | Không đủ món khác nhau cho mealCount × dishesPerMeal; không lặp món để lấp chỗ |
| INSUFFICIENT_COST_DATA | Strict mode bị chặn bởi giá thiếu trong tập ứng viên |
| NO_FEASIBLE_MENU | Không tìm được tổ hợp trong ngân sách với tập/giới hạn chưa bị truncate |
| SEARCH_LIMIT_REACHED | Search bị giới hạn mà chưa tìm được đủ menu, không tuyên bố vô nghiệm toàn cục |

Các kết quả không có menu trả meals=[], estimates={}, budgetStatus NOT_ASSESSED và dataStatus UNKNOWN, không HTTP 500.

Lỗi HTTP: 400 INVALID_RECOMMENDATION_REQUEST; 401 UNAUTHORIZED/JWT failure; 503 RECOMMENDATIONS_NOT_CONFIGURED khi DATA-02 tắt, hoặc RECOMMENDATIONS_UNAVAILABLE cho lỗi dependency/schema. Advice không xuất exception/cause, SQL, rejected body hoặc credentials. Không sửa cơ chế JWT/CORS hiện có.

## 3. Catalog đọc và eligibility

`JdbcRecommendationCatalog.load(region)` chạy read-only transaction REPEATABLE_READ. Kiểm tra JDBC URL chính xác staging và SELECT DATABASE. Lấy tối đa 31 headers theo ID để phát hiện truncation, dùng tối đa 30 ứng viên.

- Recipe phải PUBLISHED, permission_verified=true; nếu có food_id thì food cũng PUBLISHED. Recipe không map food vẫn hợp lệ nếu identity/provenance đủ.
- Ingredients/steps lấy tối đa 101 để loại document >100 thay vì âm thầm cắt thành recipe khác. Ingredient identities và provenance được validate; recipe cần positive yield, ingredients/steps không rỗng.
- Nutrition reference đúng ingredient/state, basis=100g, verified; chọn record mới nhất theo retrieved_at rồi ID. Chưa có policy ưu tiên nguồn/energy giữa các reference; không gộp nhiều nguồn. Invalid reference được để thiếu khi validation nhận diện được, không tạo giá trị thay thế.
- Giá phải reference_only, VND, verified và region đúng; chọn mới nhất observedAt/ID. Engine kiểm tra freshness **7 ngày**, không future, cùng dimension đơn vị. Không fallback ngầm sang giá cũ nếu record mới nhất không hợp lệ/stale. Region null không tự dùng vùng khác.
- Không auto publish DRAFT hoặc import USDA/TheMealDB. Không lưu POI/location hoặc dùng Geoapify để lấy giá.

Query bị chặn ở 30 recipes, mỗi recipe ≤100 lines/steps; không có external API N+1. SQL reference subqueries phụ thuộc index DATA-02, chưa load-test catalog lớn. Tập ID đầu tiên có thể bỏ lỡ recipe tốt hơn phía sau; searchTruncated/notices ghi rõ, không nhận là global optimum.

## 4. Thuật toán dynamic

1. Validate request trước đọc catalog, engine validate thêm khi gọi trực tiếp.
2. Sắp candidates theo recipe ID để input order không làm thay đổi kết quả; bỏ unpublished/invalid/unlicensed/excluded.
3. Scale ingredient quantity = recipe quantity × people / recipe yield, precision 12 với CEILING để không tính thiếu quantity. Không tạo ingredient/serving mới bằng suy đoán.
4. Dùng DATA-02 calculator cho nutrition với raw/cooked matching. Không đổi volume/count thành grams khi chưa có density/conversion có nguồn. Giá theo dimension G/KG, ML/L, PIECE; freshness/region strict.
5. Chi phí recipe tính precision cao rồi round **lên** 2 decimals trước budget test. Không cộng energy methods hoặc whole-dish food nutrition lần nữa.
6. Beam search tổ hợp tăng dần index, tránh permutation dư thừa; identity distinct theo foodId nếu có, nếu không theo recipeKey. Không lặp cùng food bằng hai recipe variants trên các bữa.
7. Candidate cap **30**, beam width **128**, tối đa **50.000 expansions**, slots tối đa 7×3=21. Không lưu các tổ hợp vào DB.
8. Strict mode bỏ dish thiếu giá. Opt-in unverified vẫn loại tổ hợp nếu **known subtotal** đã vượt budget; thiếu giá không trở thành số 0 trong response.
9. Ranking: cost coverage COMPLETE trước; sau đó số nutrition metrics hoàn chỉnh, rồi mức dùng ngân sách (cost cao hơn trong cap), cuối cùng stable index tie-break. Không gọi ranking này là cân bằng dinh dưỡng tối ưu.
10. Chia các dish đã chọn vào các bữa liên tiếp; chưa có metadata để phân vai món, đa dạng nhóm thực phẩm hoặc đổi bữa theo ngày. Tổng và provenance đi kèm response.

Beam truncation có thể loại tổ hợp rẻ hơn còn khả thi. Nếu bị truncate, response có `BOUNDED_SEARCH_NOT_GLOBAL_OPTIMUM`; không có menu thì SEARCH_LIMIT_REACHED. NO_ELIGIBLE khi candidate scope truncate phải đọc cùng searchTruncated để không hiểu nhầm là toàn database không có recipe.

## 5. Missing data handling và bảo toàn dữ liệu

- Nutrition thiếu → từng metric UNKNOWN/PARTIAL, total=null, knownSubtotal riêng; không 0 kcal giả.
- Region/price/unit không đủ → strict mode không cam kết budget; unverified mode trả UNVERIFIED_COST nếu tạo được menu tham khảo.
- Giá VND/kg không phải checkout package/shop price; không gồm shipping, gói bán, khuyến mại cá nhân hay tồn kho. Reference estimate có ngày/nguồn không bảo đảm giá lúc mua.
- Recipe thiếu provenance/rights/yield/steps/ingredient mapping không được đoán để đủ menu.
- Không thay đổi foods, nutrition snapshots hoặc recognition/diary history. Không ghi recommendation_runs/items, không thêm publication workflow hoặc dữ liệu fake.

## 6. Files changed

Trong `backend/src/main/java/com/foodai/backend/recommendation/`:

| File | Trạng thái / mục đích |
|---|---|
| RecommendationCatalog.java | Interface có sẵn, giữ nguyên |
| RecommendationContract.java | Có sẵn, sửa Boolean optional để JSON thiếu trường vẫn mặc định false |
| RecommendationEngine.java | Có sẵn, sửa contains(null) khi foodId chưa map; giữ engine bounded làm nền và bổ sung tests chứng minh |
| JdbcRecommendationCatalog.java | Mới: đọc published catalog có guard, metadata/line/reference projection |
| RecommendationService.java | Mới: validate → load catalog → engine |
| RecommendationConfiguration.java | Mới: beans opt-in cùng DATA-02, fixed freshness policy và clock |
| RecommendationController.java | Mới: JWT principal, POST menus, no-store, disabled/config behavior |
| RecommendationAdvice.java | Mới: lỗi sanitization và status rõ ràng |

Tests mới trong `backend/src/test/java/com/foodai/backend/recommendation/`: `RecommendationEngineTest.java`, `RecommendationControllerTest.java`.

Báo cáo mới: `docs/v2/REC-01-IMPLEMENTATION.md`. Harness QA riêng `artifacts/rec01/live_readonly.py` và receipt `live-readonly-result.json` đều Git-ignore; không stage hoặc export token/password. Không sửa files DATA-02, application properties, frontend hoặc migration. Các file vẫn untracked, không stage/commit.

## 7. Tests và bằng chứng thực tế

| Suite | Kết quả |
|---|---|
| REC-01 unit + MockMvc | **16 PASS**: một món, foodId null, nhiều món/bữa, servings scale, thiếu ngân sách, thiếu/mixed giá, thiếu nutrition, catalog rỗng/unpublished, duplicate avoidance/exclusions, invalid request, deterministic ranking, optional region, truncation, conservative rounding, auth/config/HTTP contracts |
| DATA-02 + regression backend MVP/Places | **62 PASS**, gồm 13 DATA-02 và 49 recognition/diary/nutrition/ownership/Maps provider/HTTP mock tests |
| Tổng backend unique tests qua các lượt liên quan | **78 PASS / 0 final failure**, 76 trong full selection rồi thêm 2 edge tests và rerun REC-01 16/16 |
| Frontend/schema `npm test` | **45 PASS / 0 FAIL** |
| Places/Leaflet browser fixtures | **10 PASS / 0 FAIL**, mock có nhãn riêng; không phải provider live |
| Spring Boot + JWT + API thật, DB staging | **PASS** cho empty catalog/validation/auth, chi tiết dưới |

Command full backend selection trước hai edge tests cuối:

```powershell
.\mvnw.cmd -q '-Dtest=RecommendationEngineTest,RecommendationControllerTest,DataFoundationTest,GeoapifyClientTest,PlacesServiceTest,PlacesControllerTest,NutritionCalculatorTest,FoodDiaryServiceTest,RecognitionResultIngestionServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,MvpHttpContractTest' test
```

Sau thêm mixed-price và rounding boundary, chạy lại `-Dtest=RecommendationEngineTest,RecommendationControllerTest`: 16 PASS. Không có production-code changes sau full regression.

Hai lỗi sửa có bằng chứng: Set.of exclusions không chấp nhận contains(null) làm engine bỏ recipe foodId null; Jackson FAIL_ON_NULL_FOR_PRIMITIVES làm field boolean tùy chọn bị thiếu thành HTTP 400. Đã test recipe foodId null và request JSON tối thiểu, không đổi global mapper/security hoặc validation để che lỗi.

### LIVE backend, SELECT-only staging

Receipt: `artifacts/rec01/live-readonly-result.json` (ignored). Spring Boot thật bằng launcher hiện có `-ReadOnlyCheck`, process-only `FOODAI_DATA02_ENABLED=true`, **port 49224**, datasource **127.0.0.1:3306/foodai_staging**, `ddl-auto=validate`, read-only pool. Hai staging guard PASS. Dùng tài khoản QA đã có được kiểm tra offline rồi đăng nhập thật; không register/reset/mint JWT.

| HTTP thực tế | Kết quả |
|---|---|
| QA login | 200, dùng JWT thật trong bộ nhớ, không lưu token |
| POST menus không JWT | **401** |
| POST menus JWT hợp lệ, budget 100000, people 2, mealCount 1 | **200, NO_ELIGIBLE_RECIPES**, meals=[] |
| POST menus budget 0 | **400 INVALID_RECOMMENDATION_REQUEST** |
| Cache-Control | **no-store** |
| Dữ liệu trước/sau | **26 bảng row hashes giữ nguyên**, không export raw rows |
| External API requests | **0**, không USDA/Geoapify |

Owned backend process đã dừng sau kiểm tra. Catalog thật trống nên **chưa test đường SQL populated recipe bằng dữ liệu thật**, chưa chứng minh menu thực tế có giá/recipe hợp lệ. Các case menu nhiều món dùng synthetic unit fixtures, không nhập chúng vào staging/catalog thật. Không chạy migration, không thêm đồ ăn/giá/nutrition thật. Key USDA thiếu không ảnh hưởng engine vì không có fetch on-request.

Browser Maps regression receipt: `artifacts/places/2026-11-16T15-28-42-657Z/`. Không chạy lại LIVE Maps/YOLO/Cloudinary hoặc browser recommendation UI; REC-01 chỉ backend, không tiêu quota để tạo bằng chứng dư thừa.

## 8. Readiness REC-02 / MAP-07 và giới hạn

**Sẵn sàng để REC-02 nối frontend theo contract** và hiển thị honest empty/partial/unverified states. **Chưa sẵn sàng cho người dùng nhận menu thật**: cần recipe/ingredient/nutrition/price được cấp quyền, review, publish; sáu bảng DATA-02 vẫn trống. Không bật DRAFT bằng task này để làm demo PASS.

MAP-07 có thể dùng ingredients theo dish làm shopping-list context và mở grocery; chưa triển khai aggregation shopping list xuyên bữa hoặc router/consent handoff. Khi nối phải giữ memory-only GPS, explicit consent và thao tác tìm riêng; không claim shop có nguyên liệu/giá này.

Giới hạn: một vùng giá/request, freshness hardcoded 7 ngày chưa có governance, cap ID đầu tiên có thể bias, không global optimization, chưa load-test throughput, không rate-limit riêng cho endpoint, chưa HTTP real với populated catalog, chưa admin publication/reviewer/immutable version workflow. Latest-reference policy chưa giải quyết chất lượng nguồn/energy-method preference hoặc fallback nguồn cũ. Không hard allergen/nutrition targets, không package checkout/delivery, không tái sử dụng món khi thiếu diversity; user nhận INSUFFICIENT_DISTINCT_RECIPES thay vì menu lặp.

Không thay guard staging để mở production. Trước rollout thực tế cần data review, populated-query integration tests trên DB test cô lập với dữ liệu được phép, kiểm tra semantic duplicate/food equivalence, publication lifecycle, per-user throughput và UI provenance/estimated-cost wording. Kết quả trên là readiness backend foundation có giới hạn, không phải release toàn bộ Recommendation/Maps.
