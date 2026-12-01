# DATA-03 — Vietnamese recipe pilot

Ngày: **16/11/2026**, branch `duyanh_closebeta`, HEAD giữ nguyên `5a7db9b3`.

**PARTIAL: 1 recipe có nguồn/quyền đã import và SQL-to-API E2E PASS.** Chưa đạt mục tiêu tối thiểu 5 recipe: **4 recipe bổ sung BLOCKED** vì dữ liệu còn mâu thuẫn/chưa chuẩn hóa đủ. Không có nutrition/giá đủ điều kiện nhập; giữ UNKNOWN. Đây là dữ liệu nguồn thật được chuyển thể có ghi chú, không phải synthetic fixture hoặc chứng minh thực đơn đủ ngân sách.

## 1. Preflight

Đã đọc DATA-01, DATA-02 và REC-01; xác nhận branch/status, giữ nguyên mọi file DATA-02/REC-01/audit chưa commit và `frontend/tests/tiles-network-diagnostic.cjs`. SELECT-only guard xác minh **127.0.0.1:3306/foodai_staging**; sáu bảng DATA-02 tồn tại và đều trống trước import. `USDA_API_KEY` trong môi trường **MISSING**; không đọc/in key hoặc yêu cầu gửi key qua chat.

Không sửa code ứng dụng, schema/migration, Windows/DNS/network, credentials hoặc AI Service. Không kết nối production foodai; không commit/push/merge. Không crawl hàng loạt. Chỉ đọc một số trang nguồn chính thức và một cuốn sách mở để lựa chọn recipe, không tải ảnh hoặc sao chép nguồn chưa rõ quyền.

## 2. Source inventory và license evidence

### Nguồn được dùng

**Sa Pa Cookbook: From Sa Pa to your table (2024)**, PRC/CIP, bản song ngữ. [Greenwich Academic Literature Archive](https://gala.gre.ac.uk/id/eprint/51308/) liệt kê Published Version và giấy phép **Creative Commons Attribution**, link đến **[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)**. Kho cho phép tải [PDF](https://gala.gre.ac.uk/id/eprint/51308/7/51308%20NAZIRI_%20Sa_Pa_Cookbook_From_Sa_Pa_To_Your_Table_%28OA%20BOOKLET%29_2024.pdf). Link handle do repository cung cấp chưa fetch được qua web tool; không suy luận đã xác minh bản handle riêng.

License cho phép chia sẻ/chuyển thể với ghi công, link license và nêu thay đổi; không ngụ ý tác giả bảo trợ FoodAI. Chỉ chuyển thể recipe text/ingredient facts; không import ảnh/bản đồ hoặc health claims, không suy rộng quyền sang media bên thứ ba. Attribution đầy đủ nằm trong [ATTRIBUTION.md](../../Database/data/data03/ATTRIBUTION.md), bao gồm tám tác giả, PRC/CIP, nguồn, trang và thay đổi.

Các ứng viên đã đối chiếu (số trang PDF tính từ 1):

| Recipe ứng viên | Source locator | Quyết định / lý do |
|---|---|---|
| **Cải mèo luộc** | Sa Pa, trang in 16 / PDF 21 | **IMPORT 1**; đơn vị G/L, nguồn có định lượng và quy trình; convention serving được công khai bên dưới |
| Sữa bí đỏ | Sa Pa, trang in 6 / PDF 11 | BLOCKED: bảng nguyên liệu và cách nấu ghi lượng sữa khác nhau |
| Gà hầm bí đỏ | Sa Pa, trang in 8 / PDF 13 | BLOCKED: đơn vị thìa chưa có quy đổi xác minh trong model hiện tại; cần review |
| Bí non xào thịt bò | Sa Pa, trang in 12 / PDF 17 | BLOCKED: có nguyên liệu “vừa ăn” và thìa chưa chuẩn hóa |
| Khoai sọ luộc | Sa Pa, trang in 36 / PDF 41 | BLOCKED: bước sơ chế có thành phần chưa định lượng; chưa có policy loại trừ processing aids |
| Phở bò (ứng viên thay thế) | [Wikibooks recipe](https://en.wikibooks.org/wiki/Cookbook:Ph%E1%BB%9F_B%C3%B2_(Vietnamese_Beef_Noodle_Soup)), revision 4518483 | Không import: footer có license text mở nhưng page đánh dấu thiếu servings và có dòng serving không định lượng |

Giấy phép sách Sa Pa đã rõ, nhưng không tự động làm mọi recipe phù hợp DATA-02. Không sửa số liệu, tự chọn lượng gia vị hoặc ép đơn vị để đạt quota 5–10. Mục tiêu pilot giảm xuống 1 trong lượt này; muốn đạt tối thiểu 5 còn thiếu 4 recipe đủ điều kiện, không hứa có đủ 10.

### Chuyển thể serving minh bạch

Nguồn ghi **2–3 người**, DATA-02 hiện chỉ có yield scalar. Pilot chọn **mức 2 nằm trong khoảng nguồn** làm convention scale, không nhận là yield đo thực nghiệm và không âm thầm coi nguồn ghi chính xác 2. Title SQL/API, external ID, manifest và attribution đều nêu sự chuyển thể. Không đổi lượng nguyên liệu. Nếu yêu cầu sản phẩm cần giữ nguyên khoảng phục vụ thay vì scalar, cần workflow/schema riêng sau này; không sửa schema trong task này.

## 3. Imported recipe và provenance

Manifest có thể review: [sapa-pilot.json](../../Database/data/data03/sapa-pilot.json).

| Thuộc tính | Dữ liệu import |
|---|---|
| Recipe key | `data03-sapa-boiled-mustard-yield2-v1` |
| Title | Cải mèo luộc — pilot 2 khẩu phần (nguồn: 2–3) |
| Ingredients | Cải mèo **300 G**, nước **1.5 L**, giữ lượng nguồn |
| Yield | **2**, convention chuyển thể từ khoảng 2–3 |
| Steps | 3 bước tiếng Việt rút gọn từ nguồn; không sao chép mô tả/ảnh ngoài phạm vi recipe |
| Source | Vu et al.; CIP/PRC, Sa Pa Cookbook (2024), repository URL |
| License | CC-BY-4.0, permission_verified=true theo bằng chứng repository |
| Retrieval | **2026-11-16T15:53:38.016372Z**, pin trong manifest |
| Source updated date | NULL: chỉ biết edition 2024, không tạo ngày tháng xuất bản giả |
| food_id | NULL; không gán một YOLO food chỉ vì tên gần giống |
| State | Rau RAW theo nguyên liệu trước nấu; nước UNKNOWN; không gán numeric nutrition |
| Publication | PUBLISHED chỉ cho exact pilot đã review, sau import DRAFT qua DATA-02 |

IDs nguồn là locator do FoodAI tạo từ trang/nguyên liệu/phiên bản chuyển thể, không phải API ID do nhà xuất bản cấp. Hai ingredient keys namespace `data03-` để tránh tự merge với catalog khác. Canonical hóa rộng hơn cần review riêng.

Kết quả SQL cuối: **ingredients=2, recipes=1, recipe_ingredients=2, recipe_steps=3, nutrition_references=0, ingredient_reference_prices=0**. Recipe PUBLISHED=1. Không có fixtures test được nhập vào catalog thật.

## 4. Nutrition và reference prices

**Nutrition: UNKNOWN.** Không gọi USDA live vì thiếu key; không dùng DEMO_KEY thay thế, không lấy số từ mô tả sách hoặc tự tính calorie. Không đồng nhất cải mèo với một USDA leafy vegetable chưa review. Nước không được điền 0 kcal dù có thể có dữ liệu phổ biến; yêu cầu provenance vẫn được giữ. Không thêm hàng nutrition trống giả: không có reference row thì API trả NULL/UNKNOWN.

**Price: UNKNOWN.** Không có quote đủ nguồn/đơn vị/vùng/ngày cập nhật được cung cấp; không gọi retailer API, không crawl giá, không lấy Geoapify POI làm bằng chứng giá/tồn kho. Không tạo row giá 0 hoặc dùng giá fixture. Engine không xác nhận budget đạt.

## 5. Staging import, backup và idempotency

Tools mới:

- [data03_pilot.py](../../Database/tools/data03_pilot.py): default inspect-only; `--apply` xác minh selected database/port/server identity, schema scope, Git-ignore backup; không tự chuyển schema.
- [Data03PilotImport.java](../../Database/tools/Data03PilotImport.java): dùng typed validation và `DataRepository` DATA-02, guard JDBC staging, transaction bao trùm; exact-key/source/quantity/steps checks trên retry.

Trước mỗi lần apply, mysqldump staging `--single-transaction`, kiểm tra exit/file/CREATE TABLE cho toàn bộ 26 bảng, xác nhận lại server identity; chỉ sau đó gọi Java importer. Backup/receipt chứa dữ liệu QA/private nên chỉ lưu Git-ignore `artifacts/data03/`, không stage hoặc in nội dung.

Backup thực tế:

- `before-import-20261116T155456253998Z.sql` — trước lần import đầu.
- `before-import-20261116T155540010331Z.sql` — trước retry idempotency.

Manifest SHA-256 được pin trong receipt. Nếu manifest thay đổi sau import, runner dừng yêu cầu review/version mới. Nếu key đã có nhưng ownership/source/title/servings/lines/steps khác, Java transaction dừng, không ghi đè. Status ARCHIVED không tự unarchive. Recipe đang DRAFT chỉ được publish nếu đúng key/ID/source/permission của pilot; UPDATE chỉ đụng bảng recipes DATA-02, không foods.

Lần đầu thêm đúng các hàng ở phần 3; retry **all_rows_unchanged_on_retry=true**. Dữ liệu **20 bảng cũ** có row hashes trước/sau giống nhau trong cả hai lần. Không chỉ so sánh row count; không export raw rows. Không thêm migration hoặc thay constraints. Không tự cleanup/delete/rollback dữ liệu nguồn đã import.

Ví dụ chạy từ repo sau compile/classpath DATA-02 hiện có:

```powershell
..\foodai-ai-service\venv\Scripts\python.exe -B Database/tools/data03_pilot.py
# Chỉ sau review manifest và nguồn; apply tự backup trước ghi:
..\foodai-ai-service\venv\Scripts\python.exe -B Database/tools/data03_pilot.py --apply
```

Tool hiện dựa môi trường Windows/JDK/MySQL client và credentials.local.properties đã có; không sửa credentials hoặc bắt nhập lại. Backup được kiểm tra tồn tại/schema, chưa restore thử trên instance khác. Nếu có concurrent writes hoặc receipt/schema thay đổi, cần điều tra thay vì overwrite.

## 6. Real SQL-to-API E2E

### Trước import: catalog rỗng

Spring thật, pool read-only, `ddl-auto=validate`, staging guards, tài khoản QA sẵn có/JWT thật. Receipt riêng `artifacts/data03/empty-before-import.json`: port **53690**, đăng nhập 200, thiếu JWT 401, request hợp lệ HTTP **200 NO_ELIGIBLE_RECIPES**, budget 0 trả 400; rows toàn bộ **26 bảng unchanged**. Không tạo user, mint token hoặc fixture.

### Sau import: recipe nguồn thật

Receipt `artifacts/data03/sql-api-result.json`, Spring port **54772**, DATA-02 enabled, datasource **127.0.0.1:3306/foodai_staging**, `ddl-auto=validate`, read-only pool. Dùng chính endpoint `POST /api/v1/recommendations/menus`, không mock catalog/provider/API.

| Kiểm tra | Kết quả |
|---|---|
| Đăng nhập QA thật | HTTP 200, token chỉ trong bộ nhớ |
| Request không JWT | HTTP 401 |
| Strict cost request, people=2, mealCount=1 | HTTP 200, **INSUFFICIENT_COST_DATA**, không tạo menu “đủ ngân sách” |
| allowUnverifiedCost=true, people=4 | HTTP 200, **UNVERIFIED_COST**, budgetStatus UNVERIFIED_COST, dataStatus UNKNOWN |
| Quantity scale từ recipe SQL | **600 G** cải và **3 L** nước; đúng convention 2 servings và lượng nguồn |
| Steps/provenance | Recipe key, foodId=NULL, 3 steps khớp manifest, license CC-BY-4.0 |
| kcal/protein/fat/carbs/cost | Tất cả **UNKNOWN**, total=NULL, không 0 giả |
| Yêu cầu 2 bữa distinct khi chỉ 1 recipe | HTTP 200, **INSUFFICIENT_DISTINCT_RECIPES**, không nhân bản món để giả nhiều bữa |
| Budget 0 | HTTP 400 INVALID_RECOMMENDATION_REQUEST |
| Cache-Control | no-store |
| API trước/sau | Row hashes **26/26 bảng unchanged**, không API writes |
| USDA/Geoapify từ E2E | **0 requests** |

Owned backend processes đã dừng sau từng đợt. Đây là SQL-to-API E2E trên dữ liệu nguồn đã nhập, không phải browser recommendation UI; chưa có recipe/giá đủ để test RECOMMENDED/WITHIN_ESTIMATED_BUDGET bằng dữ liệu thật. Không dùng fake price để làm case đó PASS.

## 7. Regression và kiểm tra an toàn

| Suite chạy lại | Kết quả |
|---|---|
| REC-01 + DATA-02 + recognition/diary/nutrition/Places/MVP HTTP backend | **78 PASS / 0 FAIL / 0 ERROR** |
| Frontend/schema npm test | **45 PASS / 0 FAIL** |
| Maps/Leaflet browser fixtures | **10 PASS / 0 FAIL**, mock được ghi nhãn riêng |
| Importer Java compile | PASS |
| Guard, backup, actual import, exact retry | PASS |
| Empty + populated SQL-to-API | PASS trong các case nêu trên |

Không chạy lại real YOLO/Cloudinary/Maps provider; không thay đổi các module đó. Maps browser receipt: `artifacts/places/2026-11-16T15-57-13-682Z/`. Backup, QA account/token hoặc screenshots không đưa vào source pilot. Không còn process do đợt test này khởi chạy.

## 8. Files mới và giới hạn

Files mới của DATA-03: manifest, attribution, hai import tools và báo cáo này. Harness/receipts nằm Git-ignore `artifacts/data03/`. Không sửa application code/tests hoặc dữ liệu nguồn bên ngoài; giữ nguyên toàn bộ thay đổi/untracked có trước.

**BLOCKED:** thêm ít nhất 4 recipe cho mục tiêu tối thiểu 5; nutrition mapping USDA; nguồn giá có provenance; budget-complete real menu; menu nhiều món/bữa từ catalog đủ đa dạng. Các blocker recipe là chất lượng/model-data, không phải khẳng định sách thiếu quyền. Phở Wikibooks có text license nhưng vẫn thiếu dữ liệu cần thiết.

**REC-02 readiness:** có thể nối frontend với một recipe thật, hiển thị attribution, convention servings, steps và UNVERIFIED_COST/UNKNOWN. Chưa sẵn sàng hứa gợi ý menu cân bằng hoặc đáp ứng ngân sách cho người dùng. UI cần hiển thị credit/license/adaptation cùng recipe; không chỉ hiển thị tên món rồi giấu provenance. Tăng pilot sau khi có công thức/đơn vị được chuẩn hóa hoặc xác nhận bổ sung có nguồn; không tự sửa dữ liệu gốc để đủ số lượng.

Muốn giữ nguyên serving range, optional/to-taste/processing aids hoặc đơn vị truyền thống, cần thiết kế data model và policy rõ trước một task riêng; không dùng giá trị 0/1 giả để lách positive constraints. Pilot hiện tại là bản chuyển thể minh bạch trong range được nguồn nêu, không giả vờ xác minh yield thực nghiệm.
