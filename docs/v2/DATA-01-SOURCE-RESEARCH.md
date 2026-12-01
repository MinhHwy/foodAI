# DATA-01 — FoodAI Data Source Research & Feasibility

Ngày nghiên cứu: **16/11/2026**. Branch `duyanh_closebeta`, HEAD `5a7db9b3e921b184914d05bd4491dcb569d38d12`.

## 1. Executive summary

**Khả thi theo mô hình hybrid, chưa đủ điều kiện nhập dữ liệu production hoặc cam kết thực đơn đúng ngân sách.** Chọn USDA FoodData Central làm nguồn dinh dưỡng nền có giấy phép rõ; ưu tiên bổ sung nguồn Việt Nam sau khi xác minh quyền tái sử dụng. Recipe Việt pilot nên do nhóm/đối tác biên soạn, định lượng và cấp quyền rõ ràng; TheMealDB phù hợp thử adapter, chưa phải catalog Việt được duyệt. Giá tham khảo nên nhập có kiểm chứng từ nguồn được phép hoặc khảo sát trực tiếp, chưa tìm được API bán lẻ Việt Nam mở đủ điều kiện trong phạm vi này.

Không lưu trước hàng nghìn thực đơn. Lưu recipe/ingredient/nutrition/quote đã chuẩn hóa và phiên bản; engine kết hợp động theo người ăn, ngân sách và điều kiện dữ liệu. Maps tìm POI độc lập, không cung cấp tồn kho/giá nguyên liệu.

Đã thực hiện **5 GET API nhỏ**, tất cả HTTP 200: TheMealDB 3, USDA 2. Không crawl, tải ảnh, tải dataset bulk hoặc lưu response vào database. Việc đọc tài liệu bằng web search/open là riêng, không nằm trong số 5 request kiểm tra API. Báo cáo chỉ lưu metadata và trích yếu tối thiểu, không chép nguyên văn công thức/hình ảnh.

## 2. Preflight và hiện trạng FoodAI

- Git đúng nhánh/checkpoint. Trước nghiên cứu có hai file untracked `docs/v2/MAP-07-AUDIT.md`, `frontend/tests/tiles-network-diagnostic.cjs`; giữ nguyên cả hai. Không có staged changes.
- Đã đọc MAP-07 audit và đối chiếu tài liệu V2 liên quan. Không tìm thấy tài liệu REC-01 trong cây `docs`; yêu cầu/phê duyệt REC-01 ngoài repository là UNKNOWN.
- `Database/FoodAI_Consolidated_Database.sql`: `foods.ingredients_summary` là TEXT; nutrition PENDING/AVAILABLE, source/quality; có recommendation_runs/items nhưng chưa có recipes, recipe_ingredients hoặc price quotes.
- `backend/.../entity/Food.java`, `food/dto/CatalogFoodResponse.java`: catalog identity/status/serving không phải dữ liệu recipe. `entity/RecommendationRun.java` và `RecommendationItem.java`, cùng repositories tương ứng, có remaining calories/algorithm/rank nhưng không có monetary budget hoặc recipe quantity.
- `food/controller/FoodController.java::catalog` → `FoodRepository.searchCatalog` → foods/aliases; `frontend/js/core/catalog.js::loadCatalog` → `recommendationsView` trong `frontend/js/pages/recommendations.js`: catalog thật, không engine tạo menu.
- `NutritionCalculator.forGrams` và `NutritionSummary` có thể tái dùng nguyên tắc nullable/coverage; không dùng ingredients_summary hoặc nhãn YOLO để sinh nutrition/recipe giả.
- Audit schema là file trong repo; không kết nối MySQL, không xác minh data live. Không sửa code/config, chạy test hoặc migration. Chỉ tạo báo cáo DATA-01.

## 3. Nhãn bằng chứng

- **VERIFIED:** đã quan sát trực tiếp response/nội dung tại URL trong lượt này; chỉ đúng đối với thuộc tính đã kiểm tra.
- **DOCUMENTED:** tài liệu chính thức mô tả, chưa thử thực thi hoặc chưa đối chiếu đủ mẫu.
- **UNKNOWN:** thiếu bằng chứng, quyền/coverage/phiên bản chưa xác minh; không tương đương bị cấm.
- **NOT SUITABLE:** không phù hợp mục đích hiện tại hoặc có hạn chế rõ; không tự suy ra nguồn bất hợp pháp nói chung.

Một nguồn có thể VERIFIED về HTTP nhưng UNKNOWN về quyền nhập nội dung bên thứ ba. Public website/PDF, HTTP 200 và robots.txt không tự tạo quyền sao chép hoặc scraping.

## 4. Source comparison matrix và official URLs

| Nguồn | Giao diện và dữ liệu | Việt Nam / xử lý sống-chín | Quyền và trạng thái | Đề xuất |
|---|---|---|---|---|
| Viện Dinh dưỡng Quốc gia | [Cổng chính thức](https://viendinhduong.vn/), [công cụ tra cứu](https://viendinhduong.vn/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-thuc-ph), [landing app](https://viendinhduong.vn/landing-page) | Hướng đến thực phẩm/món Việt; trang có link thực phẩm và món ăn riêng. Chưa kiểm tra được record API/basis sống-chín | VERIFIED trang có nội dung “Không có dữ liệu” tại phần công cụ và footer copyright; public API/export/license nhập lại UNKNOWN | Ưu tiên liên hệ quyền/dữ liệu, chưa crawl/import |
| Bảng thành phần thực phẩm Việt Nam | [Thư viện VDD](https://chuyentrang.viendinhduong.vn/viewfilenew/vi/thu-vien-sach-chuyen-nganh/189/1.html), [FAO directory](https://www.fao.org/food-composition/tables-and-databases/16/en) | FAO liệt kê bản 2007, 2017 và SMILING Vietnam 2013; không coi là một version. Cần đọc đúng edition/basis cho mỗi record | DOCUMENTED sự tồn tại/edition qua FAO; VDD file open lỗi 502, không tải bulk. API/machine format và license tái phân phối UNKNOWN | Không OCR/import trước khi được cấp quyền và nhận bản xác định |
| USDA FoodData Central | [API guide](https://fdc.nal.usda.gov/api-guide/), [CSV/JSON downloads](https://fdc.nal.usda.gov/download-datasets/), [data types](https://fdc.nal.usda.gov/data-documentation/) | Có raw/cooked trong mô tả; Foundation, FNDDS, SR Legacy, Branded khác mục đích. Chưa đo coverage 20 món Việt | DOCUMENTED CC0/public domain; VERIFIED search/detail và macros/energy thực tế | Chọn nguồn nền cho ingredient mapping, review thực phẩm tương đương |
| Open Food Facts | [API/reuse help](https://support.openfoodfacts.org/help/en-gb/12-api-data-reuse/94-are-there-conditions-to-use-the-api), [official API docs](https://github.com/openfoodfacts/openfoodfacts-server/blob/main/docs/api/index.md), [terms](https://world.openfoodfacts.org/terms-of-use) | Phù hợp sản phẩm đóng gói, không phải công thức chuẩn món Việt; coverage Việt và nutrient completeness UNKNOWN | DOCUMENTED ODbL qua help chính thức; trang terms trả bot notice, không bypass. Chưa test API vì chưa hoàn tất usage requirements | Nguồn bổ sung có điều kiện; tách nguồn/licensing, không trộn mặc định vào catalog proprietary |
| TheMealDB | [API guide](https://www.themealdb.com/docs_api_guide.php), [terms](https://www.themealdb.com/terms_of_use.php), [FAQ](https://www.themealdb.com/faq.php) | VERIFIED filter Vietnamese trả 27 items, không đồng nghĩa 27 recipe Việt chuẩn. Recipe mẫu tiếng Anh, quantity dạng chuỗi, thiếu yield/time/nutrition fields | Chính thức cho dùng nội dung từ API, cấm scrape website; third-party content cần quyền riêng. VERIFIED endpoints, quyền từng recipe có thể UNKNOWN | Adapter thử nghiệm; review nguồn/quyền/servings trước nhập |
| Món Ngon Mỗi Ngày / Ajinomoto | [Terms chính thức](https://monngonmoingay.com/dieu-khoan-su-dung/) | Có nội dung ẩm thực Việt; chưa đánh giá dữ liệu bằng crawl/API | VERIFIED terms yêu cầu sự đồng ý khi sử dụng/sao chép/thay đổi nội dung ngoài ngoại lệ; không tìm được open-data grant/API public trong tài liệu đã đọc | NOT SUITABLE cho tự động sao chép hiện tại; chỉ hợp tác/cấp phép hoặc dẫn link |
| RecipeNLG | [Trang dự án](https://recipenlg.cs.put.poznan.pl/), [dataset](https://recipenlg.cs.put.poznan.pl/dataset) | Coverage recipe Việt/quantity/yield UNKNOWN | Trang gốc timeout; chưa xác minh trực tiếp license và quyền nội dung nguồn. Không dựa vào license mirror hoặc giấy phép code để cấp quyền dataset | UNKNOWN, không chọn/import trong DATA-02 khi chưa làm rõ |
| Wikibooks Cookbook | [Trang ứng viên Việt](https://en.wikibooks.org/wiki/Cookbook:Vietnamese_cuisine), [Wikimedia terms](https://foundation.wikimedia.org/wiki/Policy:Terms_of_Use) | Trang cụ thể không truy cập được qua web tool; không xác nhận số recipe/định lượng | Chưa xác minh revision/page license/media cụ thể. Quyền văn bản mở của Wikimedia không thay kiểm tra từng trang/ảnh | Nguồn mở cần nghiên cứu tiếp; chưa chọn cho pilot |
| Recipe nhóm/đối tác tự biên soạn | Chưa có dataset được cung cấp trong repo | Có thể thiết kế đúng tiếng Việt, khẩu phần, raw/cooked và biến thể địa phương | UNKNOWN số lượng hiện có; chỉ nhận sau contributor agreement/quyền ảnh và review | Nguồn recipe pilot ưu tiên, không phải dữ liệu đã tồn tại |

FAO là directory giúp tìm bảng; việc được liệt kê không chứng minh giấy phép mở hoặc được FAO chứng nhận chất lượng. Không gọi bản 2007 là “mới nhất”. Năm/edition của file VDD đã tìm chưa xác minh từ file gốc; không dùng ngày crawl/upload làm publication year. [FAO directory](https://www.fao.org/food-composition/tables-and-databases/16/en).

### Dinh dưỡng: units, version và quyền tự động

USDA là phương án có căn cứ tự động rõ nhất: API cần key; mặc định 1.000 requests/giờ/IP theo guide, theo dõi rate-limit headers và xử lý 429. Public DEMO_KEY dùng kiểm tra với hạn mức thấp hơn: api.data.gov công bố 30/giờ, 50/ngày/IP; không dùng cho production, không tạo key cá nhân trong lượt này. [USDA guide](https://fdc.nal.usda.gov/api-guide/), [api.data.gov developer manual](https://api.data.gov/docs/developer-manual/).

Downloads có CSV/JSON theo release; trang hiện liệt kê Foundation 10/2026, SR Legacy 04/2018. Đây là version dataset, không phải publicationDate mọi record. Không tải các ZIP trong DATA-01. Chỉ import/review subset và pin release/hash sau phê duyệt DATA-02. [Downloads](https://fdc.nal.usda.gov/download-datasets/).

Phân biệt ingredient raw/cooked, phần ăn được và per100g/per-serving. Cần giữ nutrient ID, unit và phương pháp energy; không tìm theo chữ “Energy” rồi lấy bản đầu, không tự thay kcal bằng kJ. Không lấy dinh dưỡng sản phẩm đóng gói làm giá trị đại diện cho món nấu khác. Độ phủ thành phần Việt của USDA/OFF chưa được đo; không có tỷ lệ coverage nào được tuyên bố. [USDA data types](https://fdc.nal.usda.gov/data-documentation/), sample ở phần 6.

VDD có thông tin chính thống nhưng chưa có bằng chứng cho phép extraction hàng loạt/tái phân phối. Metadata license/API/refresh của bảng Việt: UNKNOWN; cần hỏi rõ quyền lưu server, xuất public API, biến đổi, attribution, hình ảnh và update feed. Không sử dụng một bản PDF mirror làm căn cứ cấp quyền.

## 5. Giá nguyên liệu Việt Nam

| Phương án | Bằng chứng chính thức | Feasibility / quyết định |
|---|---|---|
| NSO/GSO thống kê giá | [Trang thống kê giá](https://www.nso.gov.vn/gia/), [phương pháp chỉ tiêu](https://www.nso.gov.vn/du-lieu-dac-ta/2019/03/giai-thich-thuat-ngu-noi-dung-va-phuong-phap-tinh-mot-so-chi-tieu-thong-ke-gia/) | DOCUMENTED chủ yếu CPI/chỉ số; chỉ số phần trăm không phải quote VND/kg cho món hàng cụ thể. NOT SUITABLE để trực tiếp tính giỏ nguyên liệu; không suy ra giá tuyệt đối từ CPI |
| Cổng điều tra giá | [NSO collection portal](https://datacollection.nso.gov.vn/dieutragiatieudung/home) | Có mô tả điều tra; không chứng minh raw survey/API bán lẻ mở được cấp quyền. Không đăng nhập hoặc khai thác dữ liệu tác nghiệp |
| Nhà bán lẻ, ví dụ Bách Hóa Xanh | [Website chính thức](https://www.bachhoaxanh.com/), [chính sách thành viên](https://www.bachhoaxanh.com/chinh-sach-khach-hang) | Public storefront không đồng nghĩa open API/license. API giá, quyền tự động và rehost: UNKNOWN. Không gọi private storefront API, chọn địa chỉ hoặc crawl catalog. Cần feed/hợp đồng cấp quyền trực tiếp |
| Giá tham khảo do nhóm khảo sát | Quy trình đề xuất, chưa có quote được cung cấp | Khả thi sau consent/quyền sử dụng bằng chứng và review. Ghi facts/giá quan sát từ khảo sát được phép; không sao chép ảnh/cả bảng giá có bản quyền hoặc bỏ qua điều khoản nguồn |

Không tìm thấy API bán lẻ Việt Nam có thể chốt ngay theo yêu cầu trong lượt này; đây là giới hạn nghiên cứu, không khẳng định toàn thị trường không có API. Dataset metadata “copyright=no” của một bảng thống kê không cấp quyền cho mọi bảng hoặc tạo ra quote ingredient có thể dùng.

**Price quote bắt buộc:** ingredientId/specification (loại/cắt/phẩm cấp/raw-cooked), amount, currency, basisQuantity/unit, regionCode, observedAt, sourceUrl/reference, collectedAt, collector/reviewer, referenceOnly=true, price type (regular/promotion/market), validity và quyền nguồn. Shop ID chỉ lưu nếu thực sự nguồn quote thuộc shop đó; không map theo shop gần GPS cho tiện.

Không có số giá thử nào được tạo. Pilot nên chọn một vùng giá có nguồn, định kỳ cập nhật theo freshness do chủ dữ liệu duyệt; gợi ý vận hành là review hàng tuần và hiển thị ngày quan sát, **không phải SLA hoặc độ ổn định thị trường đã chứng minh**. Giá stale/missing phải làm cost PARTIAL/UNKNOWN. Geoapify không nằm trong price adapters: `PlacesController.Place` hiện chỉ POI/coordinates/categories/distance.

## 6. Sample response findings — kiểm tra thực tế

Đợt đầu bắt đầu **2026-11-16T10:39:02Z**, hai request bổ sung cùng phiên nghiên cứu. Dùng HTTP client với xác minh TLS bình thường, không sửa mạng, không bypass bot/rate-limit. Response chỉ xử lý trong bộ nhớ; không lưu raw dataset/artwork/instructions.

| # | Request đã thử | Kết quả quan sát |
|---|---|---|
| 1 | [TheMealDB Vietnamese filter](https://www.themealdb.com/api/json/v1/1/filter.php?a=Vietnamese) | HTTP 200 application/json; meals array **27**, có id/name/thumbnail URL. Không tải thumbnail |
| 2 | [Lookup 53239](https://www.themealdb.com/api/json/v1/1/lookup.php?i=53239) | HTTP 200; “Bang bang prawn salad”, area Vietnamese; **8 ingredient lines**, strInstructions có dữ liệu; sample `Rice Noodles: 140g`, `Peanut Butter: 3 tablespoons`. Không có key chứa serving/yield/time/calorie trong mẫu; strSource có giá trị, strCreativeCommons=null; dateModified `2025-11-21 22:52:05` |
| 3 | [USDA search](https://api.nal.usda.gov/fdc/v1/foods/search?api_key=DEMO_KEY&query=rice%20raw&dataType=Foundation&pageSize=1) | HTTP 200 JSON; totalHits **174**, trả **1** food do pageSize; fdcId **2710825**, “Rice, black, unenriched, raw”, Foundation |
| 4 | [USDA detail](https://api.nal.usda.gov/fdc/v1/food/2710825?api_key=DEMO_KEY) | HTTP 200; cùng description/type, publicationDate **10/31/2024**, foodClass FinalFood; **27 nutrient entries** |
| 5 | [TheMealDB Beef pho](https://www.themealdb.com/api/json/v1/1/lookup.php?i=53238) | HTTP 200; **17 ingredient lines**, instructions present; strSource host **www.bbcgoodfood.com**, strCreativeCommons=null, strServings không có giá trị; dateModified `2025-11-21 22:40:23` |

`1` và `DEMO_KEY` trong các link trên là khóa thử công khai chính thức, không phải credentials local. Không đọc hay sử dụng secret FoodAI.

USDA search sample nutrient values (số có thật trong response, chưa nhập FoodAI): protein ID1003 **7,57 G**, fat ID1004 **3,44 G**, carbohydrate-by-difference ID1005 **77,2 G**; energy ID2047 **370 KCAL** (Atwater General) và ID2048 **361 KCAL** (Atwater Specific). Cần chốt method/basis khi mapping; không coi hai energy là duplicate để cộng, không dùng số cho gạo trắng hoặc cơm chín. Detail publicationDate và release dataset là hai metadata khác nhau. [Search/details links ở bảng].

### Chất lượng và mapping mẫu

- Vietnamese filter còn trả tên “Turkish lahmacun”; đây là dấu hiệu cần review category, không khẳng định nội dung recipe đó sai khi chưa đọc. Area tag không chứng minh tính bản địa hoặc coverage.
- Có ứng viên Beef pho cho `pho_bo`, nhưng không auto map: recipe ID, biến thể, beef cut/yield và nguồn quyền phải duyệt. Không gán banh_bao theo tên pork buns, không đồng nhất com_tam với mọi rice bowl hoặc bun_bo với một recipe cụ thể.
- Không truy vấn/infer toàn bộ 20 class. Số match chính xác được duyệt: **0**; ứng viên được inspect liên quan pho_bo: **1**. Coverage phần còn lại UNKNOWN, không tính tỷ lệ dựa tên search.
- Chuỗi measures không phải numeric quantity chuẩn; tablespoon cần volume và density có nguồn nếu đổi sang mass. Không có serving/yield nghĩa không thể tính per-person recipe đáng tin. Nội dung nấu tiếng Anh không được coi là tiếng Việt chỉ vì area Vietnamese.
- Có source BBC và CC=null nên quyền sử dụng bên thứ ba **UNKNOWN** theo chính terms TheMealDB; không nhập nguyên văn recipe này vào production. HTTP/JSON VERIFIED không tương đương license VERIFIED.
- Không thử OFF, VDD data endpoint, retailer API hoặc download RecipeNLG khi quyền/API chưa đủ rõ. VDD library lỗi 502, RecipeNLG timeout, OFF terms bot notice, Wikibooks tool inaccessible: ghi đúng giới hạn, không bypass hoặc kết luận server đã ngừng hoạt động.

## 7. API/crawling và licensing gates

TheMealDB cho phép nội dung lấy qua official API, không scrape website; free phù hợp development, app-store/public production cần kiểm tra supporter/commercial tier. FAQ nói unlimited, nhưng terms vẫn nhắc rate limit; **không coi unlimited là quyền tải hàng loạt** hoặc SLA. Chưa xác minh con số rate production; adapter dùng bounded calls, backoff và dừng 429. Artwork có license/third-party rights riêng, không tự tải ảnh. [Terms](https://www.themealdb.com/terms_of_use.php), [guide](https://www.themealdb.com/docs_api_guide.php), [FAQ](https://www.themealdb.com/faq.php).

USDA CC0 cho phép lưu/biến đổi dữ liệu, nên là lựa chọn nutrition khả thi; giữ attribution và provenance dù không có nghĩa vụ copyright như nguồn hạn chế. Không trộn OFF ODbL hay recipe CC-BY-SA vào một nguồn “CC0 tổng hợp”; phải review nghĩa vụ attribution/share-alike và derivative database riêng. [USDA licensing](https://fdc.nal.usda.gov/api-guide/), [OFF official reuse help](https://support.openfoodfacts.org/help/en-gb/12-api-data-reuse/94-are-there-conditions-to-use-the-api).

Permission gate phải tách: quyền truy cập API, lưu/cache, biến đổi/dịch, hiển thị public, redistribute/API downstream, media, sử dụng thương mại. Code MIT của một adapter hoặc dataset xuất hiện trên GitHub/Hugging Face không tự cấp quyền cho nội dung recipe gốc. Không claim nguồn Việt cho phép scraping khi chỉ thấy trang tra cứu.

## 8. Recommended data sources

1. **Nutrition:** USDA Foundation/SR hoặc FNDDS theo mục đích; chọn record có food state đúng và reviewer duyệt equivalence. VDD bổ sung địa phương sau permission/version gate; không tự ưu tiên một giá trị chỉ vì tên trùng.
2. **Recipes:** pilot tự biên soạn/đối tác cấp phép, đủ quantity/yield/steps/tiếng Việt. TheMealDB adapter proof-of-feasibility đã thành công, chỉ dùng record vượt kiểm tra quyền bên thứ ba và completeness; không import 27 entries thành 27 recipe chuẩn.
3. **Prices:** khảo sát/quote nhập tay có nguồn được phép cho một region, audit trail và freshness; hợp đồng retailer feed sau. Không dùng CPI làm VND/kg, không dùng Geoapify hoặc AI để điền giá.
4. **Deferred:** OFF cho packaged products sau ODbL review; Wikibooks/RecipeNLG sau xác minh cụ thể. Ajinomoto chỉ khi có quyền/hợp tác, không crawl.

## 9. Proposed Hybrid Data Architecture — chưa triển khai

```text
External sources / permitted authored data
  → source adapters (rate/permission scoped)
  → validation + quarantine
  → ingredient normalization + reviewed aliases
  → nutrition mapping + price quote mapping
  → versioned recipe catalog
  → dynamic recommendation engine
  → menu + shopping list → consented Nearby grocery / Places
```

### Adapters, provenance và refresh

- `UsdaFdcAdapter`: server-side secret key riêng ở DATA-02; allowlist API, pagination giới hạn; fetch by reviewed fdcId, pin release/record dates. Không browser key, không request-per-user-recipe-ingredient fan-out.
- `VietnamFctAdapter`: chỉ sau license; nhận file/API được cấp, ghi edition/page/table/record, không OCR tự động mù hoặc private endpoint scraping.
- `MealDbAdapter`: ID-specific request, track original strSource, không kéo website source tự động. Publication gate chặn unknown rights/yield/quantity; không lưu unrestricted external text vào production.
- `AuthoredRecipeImport` và `ReferencePriceImport`: contract/template với mandatory sources, review; không thêm dữ liệu giả để pass validation.
- `SourceRegistry`: source URL, owner, license/version, scope/access method, permission reference, attribution text, checkedAt, allowed cache/redistribution, revoke/delete policy. `SourceRecord`: external ID, retrievedAt, effective/observedAt, content hash khi được phép lưu, parser version, reviewer/status.
- Staging/quarantine dataset tách production. Cache theo quyền: USDA snapshot versioned, refresh theo release; recipes version bất biến sau duyệt; giá theo freshness được chốt. License UNKNOWN không cache raw content; chỉ metadata evidence tối thiểu. Refresh lỗi giữ record cũ có nhãn stale, không âm thầm thay nguồn.

### Normalization và dedup

Ingredient ID tách tiếng Việt/Anh/alias, brand/cut/species, raw/cooked, edible fraction. Unicode NFC/casefold phục vụ tìm kiếm, không tự bỏ mọi dấu để merge. Rice noodle khác rice grain; cooked không merge raw. Stable source+externalId chống nhập lại; cùng tên recipe chỉ là candidate duplicate, khác vùng/yield/version có thể là biến thể hợp lệ. Không dùng YOLO class làm unique recipe key; Food 1→N Recipe, Recipe N↔N Ingredient.

Unit model mass/volume/count riêng. g↔kg, ml↔l là conversion xác định; volume↔mass cần density theo ingredient/state có nguồn; piece/bunch cần reference weight cụ thể. Quantity range/to-taste/optional và unparsed measures được giữ nguyên với review status, không ép thành 0. Yield là số khẩu phần có nguồn, không mặc định 1 vì API thiếu.

### Calories và nutrition

Tổng nutrient recipe = tổng phần ăn được sử dụng của từng ingredient nhân nutrient per100g/100; scale theo số khẩu phần/yield được duyệt. Nếu cooking thay đổi yield/retention phải có method/yield/retention factors có nguồn; không coi tổng nguyên liệu sống là nutrition đo chính xác của món chín. Dầu hút vào, nước dùng bỏ đi, phần bỏ và nước thêm phải được mô hình hóa hoặc gắn uncertainty.

Giữ nguồn/basis và nutrient IDs. Chọn phương pháp energy ưu tiên qua policy và reviewer; không cộng 2047/2048, không tự thay giá trị thiếu bằng công thức 4-4-9 rồi gọi là số đo. Có thể thêm energy calculated riêng sau approval, khác giá trị phân tích. Không tính song song whole-dish nutrition và ingredients rồi cộng hai lần. PENDING/UNKNOWN khi thiếu; PARTIAL + knownSubtotal + missingCoverage không gọi là total. Hard nutrition constraint chỉ áp dụng nếu đủ dữ liệu theo policy.

### Chi phí và menu động

Cost sử dụng = tổng quantity chuẩn hóa / quote basisQuantity × priceAmount; quote phải phù hợp currency, region, specification, freshness. Cost cần mua theo package rounding là phép tính khác: chỉ làm khi có pack quantity và giá pack có nguồn. Hiển thị rõ estimate/referenceOnly, chưa gồm delivery/promotion eligibility nếu chưa xác minh.

Engine không enumerate/persist mọi tổ hợp: lấy published recipes đã đủ dữ liệu, filter safety/preferences, chọn candidate bounded theo vai trò món/servings; dùng constrained search/knapsack có giới hạn runtime và giải thích constraint. Budget là hard cap chỉ trên estimated cost có coverage đầy đủ (hoặc upper bound đáng tin); không menu khả thi trả NO_FEASIBLE_MENU; thiếu giá trả COST_UNKNOWN, không hứa đủ tiền. Chỉ persist run đã chọn cùng recipe/version/price snapshots nếu UX yêu cầu, không lưu thousands menus trước.

Khu vực là region code do người dùng chọn phù hợp quote, không cần GPS chính xác. GPS chỉ cho Nearby sau hành động/consent; không gửi cho data adapters/LLM. Không gắn giá vùng vào mọi POI hoặc claim cửa hàng có shopping list. Recipe list/cost sources hiển thị dù Maps lỗi.

## 10. DATA-02 implementation plan và dependencies

1. **Quyết định dữ liệu:** duyệt phạm vi phi/thương mại, recipe quyền gì, budget tiêu dùng hay giỏ mua, region pilot, freshness, người review, energy policy. Chưa có REC-01 nên không tự chốt requirements thay người dùng.
2. **Source registry + data contracts:** ingredient/state/unit, recipe ingredient/steps/yield, nutrition measurements, price quote metadata; compatibility với foods PENDING/AVAILABLE và history snapshots. Schema/migrations draft chỉ ở task được cấp quyền, không thực thi DATA-01.
3. **Pilot curated:** lấy một tập recipe/nguyên liệu do chủ dữ liệu cung cấp đủ tạo ≥1 menu nhiều món; số lượng và coverage target phải đo sau inventory, không bịa quota. Recipe/ảnh có contributor permission, quote có evidence tối thiểu được phép.
4. **USDA adapter trước:** fetch reviewed IDs; validator units/IDs/missing energy; fixtures được phép từ CC0, bounded requests và test 429/timeout bằng mocks. Không đưa key vào source/log.
5. **Mapping/review workflow:** ingredient alias/state/density/yield, external IDs, duplicate candidates, approvals; source/license blockers không được auto publish.
6. **Cost/nutrition calculators:** decimal arithmetic, basis/serving consistency, uncertainty coverage, snapshots/versioning. Test trên dữ liệu có nguồn, không giả production values.
7. **Recipe API và engine:** tiếp nối MAP-07 design, không lấy existing rank list làm menu membership; chọn persistence/stateless rõ ràng.
8. **Frontend + Nearby:** budget/region/people, recipe details/shopping list, grocery explicit search. Không gọi một Places query cho mỗi ingredient. Regression MVP và live staging chỉ khi được phép ở task sau.

## 11. Acceptance criteria, risks và unknowns

### Gate trước nhập/publication

- Mỗi record có source ID/version, license evidence, allowed-use decision và reviewer; copyright UNKNOWN bị quarantine. Không crawl sources chưa có quyền, không tải artwork khi chưa kiểm tra license ảnh.
- Ingredient quantities/units/yield đầy đủ và quy đổi có căn cứ; name-only hoặc area tag không tự tạo mapping. 20 label YOLO phải có bảng candidate/review status riêng nếu yêu cầu phủ toàn bộ; hiện chưa VERIFIED coverage đó.
- Giá: currency/quantity/specification/region/date/source/referenceOnly bắt buộc; không có quote thì không budget PASS. Không tạo giá để đủ test.
- Nutrition: đúng 100g/serving, raw/cooked/edible fraction, energy method và source; không null→0 hoặc dùng black rice sample cho mọi loại gạo.
- Engine test ngân sách boundary/infeasible/missing prices, serving scaling, duplicate/version/stale data; menu nhiều món có thể sinh động, không dựa thousands precomputed menus.
- Quyền nguồn ngoài API được xác minh riêng, ngày kiểm tra được lưu; phát hiện revoked license hoặc record lỗi có thể unpublish an toàn mà không sửa lịch sử đã snapshot.
- Adapter tests/mock rate-limit khác feasibility LIVE; production key/quota/cache/refresh phải test riêng. 5 request HTTP 200 không chứng nhận uptime, coverage hay quyền mọi nội dung.

### Unknowns còn mở

Quyền/phiên bản/API của dữ liệu VDD; đủ dữ liệu recipe Việt có yield và quyền ảnh; density/retention factors; số quote hợp lệ/region/freshness; public retailer feed hợp lệ; OFF full reuse obligations cho deployment cụ thể; Wikibooks/RecipeNLG license-record suitability; production tier TheMealDB và quyền BBC recipe; chất lượng dữ liệu live MySQL; REC-01/Proposal ngoài repo. Không có giá hoặc coverage estimate nào được ngụy tạo để lấp các khoảng trống này.

**Kết luận DATA-01:** USDA adapter khả thi đã được kiểm chứng nhỏ; TheMealDB transport/schema khả thi nhưng chưa đáp ứng toàn bộ quyền và dữ liệu recipe Việt cho production. Ưu tiên hybrid curated recipes + USDA nutrition + reference-price workflow có nguồn. Chưa triển khai pipeline hoặc nhập bất kỳ dữ liệu nào; sẵn sàng thảo luận DATA-02 sau khi duyệt các gate trên.
