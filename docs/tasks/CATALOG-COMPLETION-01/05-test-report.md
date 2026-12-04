---
task: CATALOG-COMPLETION-01
stage: test
owner: Codex
status: approved
approved_by: Duy Anh
approved_at: 2026-12-05 04:11 +0700
content_hash: sha256:c7fde690207477e6
inputs:
  01-requirement.md: sha256:b980a78d013df4ad
  03-plan.md: sha256:8bfd20e641d556c1
  04-impl-notes.md: sha256:604ea649d2cb2f21
---

# CATALOG-COMPLETION-01 · Test staging

Kết luận hiện hành: **Live acceptance PASS — trình Owner duyệt Test**, artifact vẫn `draft`. Sau remediation đã duyệt, 20/20 YOLO foods có Cook Home COMPLETE và giá Eat Out; UI Cơm gà/Cơm tấm hoạt động với hai path, không trùng món. Không còn blocker sản phẩm trong phạm vi kiểm thử. **Thiếu hồ sơ Excel** do openpyxl chưa được cài; ghi rõ để Owner cân nhắc khi duyệt. Mục 1–8 là lịch sử; mục 9 là kết quả hiện hành.

## 1. Môi trường và checkpoint

- Gate Test: OK sau approval Implement của Owner.
- Nhánh foodAI: `feat/CATALOG-COMPLETION-01`, tạo từ HEAD của `fix/FE-CARD-PRICE-01`, bảo toàn toàn bộ thay đổi chưa commit. Không commit/push.
- Identity SELECT thực tế: `127.0.0.1:3306/foodai_staging`, hostname `LAPTOP-OFV7RB15`, server UUID `6293194d-d380-11f1-8dc9-0250a5fcb6db`; scope owner `f07f9b3c-9dfb-4a33-811e-4dde574e5e50`.
- Không collision ingredient IDs 100–125 trước migration; food IDs 22–41 khớp Plan.
- Backup đầy đủ trước migration: `scratch/backup_before_catalog_completion_01.private.sql`, 27,617,734 bytes, SHA256 `5f65a261a4da9e43a1cc751690fd63b5b8c5ba2780074b790cd969f40a6a5c1b`. Backup chứa dữ liệu riêng tư: không commit/chia sẻ. Chưa thử restore toàn backup; đã thử compensating rollback trong transaction.
- Forward và rollback thử trong cùng transaction: đủ 26/20/128/60 rồi về 0/0/0/0; transaction cuối ROLLBACK. Sau đó chạy forward thật, COMMIT thành công.
- Migration thực tế: `foodAI/Database/migrations/drafts/20261205_catalog_completion_01_forward.sql`; tên ngày khác Plan (20261204), đã có trong checkpoint Implement được duyệt; không đổi file SQL.
- Backend cũ PID 22556 đã xác minh là LocalStagingLauncher trước khi dừng. Backend mới PID 23004 chạy localhost:8080 bằng `config/Start-Local.ps1`, staging guard PASS, Hibernate validate thành công. Frontend phục vụ localhost:5500. Không cần khởi động AI service để kiểm catalog.
- P12: phần migration và startup hoàn thành; phần runtime load catalog / acceptance **chưa đạt**.

## 2. Kết quả acceptance

| Tiêu chí | Kết quả | Evidence |
|---|---|---|
| 20/20 YOLO foods có recipe PUBLISHED, permission_verified và food_id riêng | PASS SQL; API/UI pending | test-migration-forward.log |
| 26 ingredients + 26 nutrition references + 128 recipe_ingredients + 60 steps | PASS | test-migration-forward.log |
| 30 authored recipes bảo toàn | PASS, so sánh toàn hàng trước/sau | test-user-data-fingerprints.json |
| 76 price entries runtime load (AC6) | FAIL: 75/76 entry đọc riêng được, 1 entry làm vô hiệu cả catalog | test-catalog-probe.log, test-backend-startup.log |
| 20/20 Eat Out price mapping (AC3) | Pending runtime | Bị chặn bởi acceptance catalog; chưa xác nhận API/UI |
| Cơm gà/Cơm tấm: công thức, nguyên liệu, hai giá (AC1/AC2) | Pending | Chưa gọi API/thao tác browser |
| Không trùng món Recommendation | Pending runtime | Chưa thực hiện |
| Cook Home và Eat Out hoạt động | FAIL điều kiện runtime Cook Home; Eat Out pending | Catalog Cook Home disabled |
| PARTIAL không hiển thị subtotal như tổng (AC4) | Pending live | Không suy ra pass từ checkpoint |
| Provenance giá/dinh dưỡng ước tính (AC5) | FAIL provenance chuyển đổi nước mắm; phần khác chưa nghiệm thu toàn bộ | Phân tích BUG-CATCOMP-01 |
| Không ảnh hưởng dữ liệu người dùng | PASS tại mốc sau migration, trước startup | Fingerprint 29 bảng ngoài catalog không đổi |
| Fail-safe không fabricate recipe (AC7-fail) | Pending live | Không thực hiện thêm khi blocker xuất hiện |

## 3. Migration và bảo toàn dữ liệu

- Không reset staging, không ALTER schema, không truy cập production.
- Fingerprint SHA256 output SELECT toàn hàng của 29 bảng ngoài 5 bảng catalog: trước/sau giống nhau; snapshot authored recipes cũng giống nhau. So sánh này áp dụng cho thời điểm migration, không chứng minh mọi chức năng hiện có.
- Rollback SQL đã thực thi thử thành công trước commit thật. Chưa rollback migration đã commit; giữ dữ liệu mới để sửa và retest. Nếu rollback về sau cần kiểm tra lại tham chiếu phát sinh và phạm vi pattern `yolo-%`.
- Lệnh: `D:/Py env/python.exe work/CATALOG-COMPLETION-01/scratch/migrate.py` (dry-run; script cố ý dừng sau dry-run), sau đó `.../scratch/apply_forward.py` (forward thật).
- Logs: `evidence/test-staging-preflight.log`, `test-migration-dry-run.log`, `test-migration-forward.log`, `test-user-data-fingerprints.json`.

## 4. Blocker sản phẩm

**BUG-CATCOMP-01 — High / P1: toàn bộ Cook Home price catalog unavailable.**

- Kỳ vọng: runtime đọc đủ 76 entries, Cook Home hoạt động với provenance hợp lệ.
- Thực tế: startup log cảnh báo `Cook catalog unavailable: missing or invalid approved catalog pin; endpoint remains disabled.`
- Pin KHỚP SHA256 sau chuẩn hóa LF: `d21861b196da2faa3d8652e4c6c56f30f6e23e03716783eea40e480674c78532`. Không phải lỗi hash do CRLF.
- Probe gọi trực tiếp `CookHomePriceCatalog.read` từng entry: entry 113 `yolo-fish-sauce` bị từ chối; 75 entry còn lại được chấp nhận riêng lẻ.
- Nguyên nhân xác định từ dữ liệu và điều kiện parser: `conversionBasis = "1g nước mắm ≈ 1ml nước mắm"` không xuất hiện trong bất kỳ `sources[].estimationBasis`; parser yêu cầu provenance chứa nguyên văn cơ sở quy đổi. Không được bỏ qua validator.
- Ảnh hưởng đáng kể: mất catalog giá Cook Home; vi phạm AC6 và acceptance 76 runtime entries. Đây là blocker chức năng cốt lõi, không phải clean code/non-blocking.
- Hướng sửa tối thiểu tại Implement: xác nhận cơ sở quy đổi và đơn vị/pack 500ml tương ứng, bổ sung provenance đúng, cập nhật normalized pin. Sau đó restart và chạy live acceptance còn thiếu. Không tự sửa trong Test.
- Rủi ro kế tiếp cần retest: các entry mới có updatedAt `2026-12-05T00:00:00Z`; tại startup log 03:20 +07 chúng còn ở tương lai, nên có thể chưa eligible ngay cả sau khi parser đọc được. Không thay clock hoặc ngày để làm test pass.

## 5. Regression và phạm vi

- Tái sử dụng checkpoint lịch sử FE 244/244 và BE 14/14 theo Owner; không chạy lại toàn regression. Chưa có raw logs này trong thư mục evidence task, vì vậy không khẳng định kiểm chứng mới hoặc dùng chúng để thay thế runtime acceptance thất bại.
- Không chạy toàn browser/integration suite vì blocker runtime đã xác định. Không skip/nới assertion để có pass.
- `scope.py CATALOG-COMPLETION-01 --stage test`: OK, log `evidence/test-scope.log`.
- Working tree checkpoint: `evidence/test-working-tree.log`; code chưa commit vẫn giữ nguyên. Không chạm repo ai-service có thay đổi từ trước.

## 6. Bộ test case Excel

- Spec `testcases.json`; file task `testcases.xlsx`; file tổng `foodAI/docs/QA/Test_Cases.xlsx`.
- Kết quả và log build/merge: `evidence/testcase-xlsx.log` (xem output thực tế).
- Spec: 9 cases, 3 Pass / 1 Fail / 5 Pending. `validate`, `build`, `merge` đều không chạy được vì interpreter thiếu `openpyxl`; chưa tạo workbook task hoặc cập nhật file tổng. Theo wf-testcase không tự cài dependency. Owner có thể chuẩn bị bằng `& 'D:/Py env/python.exe' -m pip install openpyxl`.
- Live cases chưa chạy giữ Pending; lỗi runtime ghi Fail, không trình bày acceptance hoàn tất.

## 7. Targeted live retest sau remediation

- Gate `test`: OK bằng `& 'D:/Py env/python.exe' .agents/scripts/gate.py CATALOG-COMPLETION-01 test`; Implement approval 03:30 +07 hợp lệ. Không tự approve/reopen.
- Branch `foodAI`: `feat/CATALOG-COMPLETION-01`; working tree giữ nguyên các thay đổi Implement. Repo AI service ở `main` có thay đổi từ trước, không chạm tới. Danh sách nằm trong `evidence/retest-working-tree.log`.
- Identity staging vẫn khớp hostname/UUID/owner ở mục 1. SELECT chỉ đọc xác nhận đủ 26 ingredients, 26 nutrition references, 20 recipes/20 food IDs, 128 ingredient lines, 60 steps, 30 authored recipes. Fingerprint toàn hàng của cả 29 bảng ngoài catalog khớp checkpoint sau migration. Evidence: `retest-staging-preservation.log`. Không chạy lại migration hoặc backup.
- Xác minh PID 23004 là `java.exe` chạy `LocalStagingLauncher` rồi dừng; restart qua `config/Start-Local.ps1`. Backend mới PID 536, localhost:8080, guard/DDL validation và startup thành công lúc 03:32:31 +07. Evidence: `retest-backend-startup.log`, `retest-backend-stderr.log`. Không có cảnh báo catalog unavailable.
- Probe dùng production parser trên **target/classes/data/cook-home-prices.v1.json**, với pin đọc từ config local của launcher: `available=true`, parsed 76/76. Sau đó gọi production `find(..., DN_PILOT, Instant.now())` cho từng entry: **50/76 eligible**. Đây là probe trên artifact runtime, không phải introspection bean trong process HTTP. Evidence: `retest-runtime-catalog.log`.
- **BUG-CATCOMP-02 — P1 / High, blocker theo thời gian:** 26 entries mới đều `updatedAt=2026-12-05T00:00:00Z` (07:00 +07), trong khi thời điểm probe là `2026-12-04T20:32:53Z` (03:32:53 +07). Production `Quote.eligible` từ chối giá có updatedAt sau hiện tại. Cook Home không thể đạt coverage COMPLETE cho 20 YOLO recipes tại thời điểm retest. Không đổi clock, không chọn thời điểm tương lai để làm pass, không sửa validator/catalog trong Test.
- BUG-CATCOMP-01: **resolved tại tầng parsing**; không còn entry 113 làm vô hiệu catalog. AC6 startup/parser PASS; acceptance đủ 76 giá usable còn BLOCKED bởi BUG-CATCOMP-02.
- AC1/AC2 live, AC3 live coverage, dedup, Cook Home/Eat Out UI, PARTIAL và fail-safe vẫn Pending; chưa gọi API hoặc chạy browser sau khi xác định blocker. Không suy ra pass từ SQL/parser.
- Tái sử dụng evidence migration, rollback, preservation và regression trước remediation; ghi nhận Implement targeted 22/22 PASS theo artifact đã duyệt, không chạy lại full regression.
- `scope.py ... --stage test`: OK. `openpyxl` vẫn chưa có; workbook vẫn chưa build/merge. Không tự cài dependency. Spec giữ evidence lịch sử, case runtime được cập nhật theo retest.

## 8. Live retest sau timestamp hotfix — kết quả hiện hành

- Gate Test: OK sau Implement approval mới; branch vẫn `feat/CATALOG-COMPLETION-01`, working tree giữ nguyên checkpoint Implement. Không đổi 04 hoặc approval.
- Staging preflight/preservation chỉ đọc: vẫn đủ 26/26/20/128/60, 30 authored recipes; 29 fingerprint bảng ngoài catalog khớp checkpoint trước live requests (`live-staging-preservation.log`). Tái sử dụng evidence migration/rollback, không chạy lại migration.
- Restart đúng tiến trình `java.exe`/`LocalStagingLauncher` đang giữ port 8080; launcher mới PID **18896**, startup hoàn thành 03:42:19 +07; staging guard và Hibernate validate PASS. Evidence `live-backend-startup.log`, `live-backend-stderr.log`.
- Production parser/find trên target/classes và pin local sau restart: **available=true, parsed=76, eligible=76/76** tại `2026-12-04T20:43:50Z` (`live-runtime-catalog.log`). Không introspect bean HTTP; live request thực tế kiểm riêng phía dưới. BUG-CATCOMP-01/02 resolved; không còn blocker giá vì timestamp.
- Dùng credential QA-owned DATA-07 đã có, kiểm tra chỉ đọc account ACTIVE/profile/settings tồn tại trước đăng nhập thật qua `/api/v1/auth/login` thành công. Không sửa account/profile, không log credential/token; session riêng chỉ nằm scratch, không commit.
- `POST /api/v1/recommendations/next-meal` với `{region:DN_PILOT,people:1,limit:12,excludedFoodIds:[]}`: HTTP 200, chỉ authored recipes `foodId=null`, **0/20 YOLO coverage** trong response đầu. Không tuyên bố request này tự chứng minh toàn bộ coverage: truy vấn loader bên dưới và 20 direct dish requests xác nhận blocker. Evidence `live-next-meal.json`.
- `POST /api/v1/recommendations/cook-home/dish` cho từng foodId **22–41**, people=1, region=DN_PILOT, allowUnverifiedCost=true: **20/20 HTTP 404 `DISH_RECIPE_NOT_FOUND`**. Riêng Cơm gà foodId=32 / recipeId=64 và Cơm tấm foodId=33 / recipeId=65 đều 404. Evidence `live-cook-home.json`.

### BUG-CATCOMP-03 — High / P1: 20 YOLO recipes nằm ngoài loader limit

- Kỳ vọng: recipes đã PUBLISHED/permission_verified và food PUBLISHED được phục vụ bởi Recommendation/Cook Home; AC1/AC2 hoạt động cho Cơm gà, Cơm tấm.
- Thực tế: schema/data có đủ 50 eligible recipes nhưng `JdbcRecommendationCatalog.java:163` truy vấn `ORDER BY r.id LIMIT 31`, sau đó chỉ xử lý `headers.stream().limit(RecommendationEngine.CANDIDATE_LIMIT)`; constant bằng **30**. 30 authored recipes ID 4–33 chiếm toàn bộ slot; YOLO recipes ID 54–73 bị loại trước khi tính giá/chọn món. `CookHomeCatalogAdapter.load` gọi cùng bounded catalog; `CookHomeService.dish` tìm trong snapshot đó và trả 404.
- Evidence SELECT đúng điều kiện loader: `live-recipe-limit.log` ghi đủ 50 hàng, thứ tự/ID và mapping. Không phải thiếu migration, không phải timestamp, không phải lọc dị ứng của account QA.
- Ảnh hưởng: người dùng không mở được công thức của toàn bộ YOLO foods; Cơm gà/Cơm tấm và coverage 20/20 không đạt. Đây là lỗi chức năng cốt lõi/bắt buộc AC, không phải finding kỹ thuật non-blocking.
- Remediation tối thiểu cần thiết tại Implement: cho candidate pool nhìn thấy catalog 50 recipes và bảo đảm dish lookup truy cập recipe theo identity; giữ giới hạn tính toán phù hợp, không bỏ validation/provenance, không sửa dữ liệu để đưa món vào 30 slot. Cần Owner reopen Implement; Test không sửa code.

| Acceptance hiện tại | Kết quả |
|---|---|
| AC6 startup/catalog parsing và eligibility 76/76 | PASS artifact runtime + startup; live usable coverage bị chặn tại loader recipe |
| AC1 20 YOLO recipes qua live API | FAIL — 20 direct dish requests trả 404 |
| AC2 Cơm gà/Cơm tấm có công thức/nguyên liệu/giá trên UI | FAIL điều kiện API — hai món trả 404; chưa chạy browser |
| AC3 Eat Out 20/20 live mapping | Pending — không suy ra pass từ JSON catalog |
| AC4 PARTIAL display | Pending — chưa chạy browser khi gặp blocker |
| AC5 provenance/ESTIMATED | Tái sử dụng Implement evidence, chưa hoàn tất live acceptance |
| AC7-fail và dedup/two-path UI | Pending — không dùng 404 của recipe tồn tại để chứng minh fail-safe |

- Không full regression, không mở rộng audit, không sửa sản phẩm, không commit/push/approve. Scope Test OK. Browser acceptance sẽ tiếp tục sau remediation; không nới assertion để có pass.
- Testcase spec hiện 9 cases: **4 Pass / 1 Fail / 4 Pending** (có tái sử dụng evidence hợp lệ theo Owner). Case runtime chuyển Pass; case Cơm gà/Cơm tấm Fail gắn BUG-CATCOMP-03. Excel vẫn chưa build/merge do thiếu openpyxl như checkpoint, không tự cài dependency.

## 9. Final targeted live acceptance sau toàn bộ remediation

### Môi trường và evidence tái sử dụng

- Gate Test OK; branch `feat/CATALOG-COMPLETION-01`, working tree giữ nguyên remediation đã approved (`final-working-tree.log`). Không sửa sản phẩm, 04 hoặc approval; không migration/full regression/commit/push.
- SELECT identity vẫn `foodai_staging`, hostname `LAPTOP-OFV7RB15`, UUID `6293194d-d380-11f1-8dc9-0250a5fcb6db`, owner `f07f9b3c-9dfb-4a33-811e-4dde574e5e50`. Dữ liệu 26 ingredients / 26 references / 20 recipes / 128 lines / 60 steps; 30 authored còn nguyên số lượng. `final-staging-preflight.log`.
- Fingerprint **28/29** bảng ngoài catalog khớp checkpoint; audit_logs đã thay đổi sau hoạt động QA/API trước đó. Script cũ assert tất cả bảng giống nhau nên exit 1; đây không phải gate fail hay migration fail. Không tuyên bố audit_logs vẫn bất biến hoặc đã chứng minh mọi dòng audit mới. Evidence preservation toàn hàng **tại thời điểm migration** vẫn hợp lệ và được tái sử dụng, không ghi đè bằng kết luận mới.
- Restart đúng process java/LocalStagingLauncher giữ port 8080. Backend mới PID **6752**, guard kiểm actual DataSource PASS, Hibernate validate PASS; startup hoàn thành **04:03:36 +07**. Logs `final-backend-startup.log`, `final-backend-stderr.log`. Một request login thử trước startup hoàn thành bị connection refused; đã gọi lại sau log ready, không tính thành lỗi sản phẩm.
- Parser/probe artifact target/classes với pin local hiện hành xác nhận Cook Home **76/76 parsed + eligible**, Eat Out **20 quotes load** (`final-runtime-catalog.log`). Đây không phải introspection bean HTTP; requests live bên dưới xác nhận behavior sử dụng catalog.
- Tái sử dụng Implement **75/75 targeted PASS**, SQL migration/rollback và preservation hợp lệ; không chạy lại full regression. Mở lại QA-owned session có sẵn, không reset/chỉnh profile hay account; credential/token chỉ ở scratch private.

### HTTP acceptance

- Dùng contract frontend hiện hành **POST** `/api/v1/recommendations/next-meal`, `contractVersion=DATA_ALGORITHM_V1`, `includeDiscovery=true`, region DN_PILOT, people=1, limit=12, maxBudgetVnd=100000000. Hai request, request sau excludedFoodIds đã xuất hiện, hợp lệ theo contract: phủ **20/20 YOLO** trong `dishes + discoveryDishes`. Không ép mỗi response trả 20 món, không thay pagination/ranking. Raw responses (đã bỏ context QA cá nhân) `final-next-meal.json`.
- Cả 20 món có `cookHomeAvailable=true`, `eatOutAvailable=true`, consumption COMPLETE/ESTIMATED, giá Eat Out khác null; không trùng foodId trong response. Món thiếu dữ liệu dinh dưỡng nằm Discovery với cảnh báo, không promote nutrition partial thành complete.
- POST `/api/v1/recommendations/cook-home/dish` lần lượt IDs 22–41, people=1, DN_PILOT, empty pantry, allowUnverifiedCost=true: **20/20 HTTP 200**, recipe/ingredients/steps có dữ liệu, missingPriceCount=0, cost COMPLETE. `final-cook-home.json`.
- Đối chiếu độc lập bằng Python Decimal từ quantity/unit/yield thật (SELECT), giá catalog, conversion metadata: **20/20** consumption bounds và CookHome summary rounding khớp, **20/20 Eat Out min/max** khớp mapping canonical đã duyệt. Không dùng tổng các line đã làm tròn thay cho tổng chính xác. Probe ban đầu dùng requiredQuantity đã clean/round trong response nên so sánh quá chặt; đã sửa oracle lấy lượng raw từ DB trước khi tính, không nới tolerance/đổi sản phẩm. `final-http-verification.json`.
- Fail-safe food không tồn tại `9007199254740000`: HTTP **404 DISH_RECIPE_NOT_FOUND**, không tạo recipe giả (`final-http-verification.json`). Đây mới là case thiếu recipe, không dùng các lỗi 404 cũ làm evidence pass.

### UI acceptance Chromium — thật localhost, không mock HTTP

- QA session thật, frontend `127.0.0.1:5500`, backend `127.0.0.1:8080`. Chọn DN_PILOT; dùng exclusions/pantry request hợp lệ để đưa từng món ưu tiên vào danh sách. Chromium ban đầu bị sandbox spawn EPERM; chạy lại với quyền process phù hợp. Bước quay lại Recommendation ban đầu làm reload mất lựa chọn mục tiêu; đã sửa script chọn lại qua request thật trước khi bấm Eat Out.
- **Cơm gà**: một card; giá nấu hiển thị **15.000–26.000đ** (UI làm tròn nghìn từ 15,469.02183–26,224.45667), Eat Out **20.000–65.000đ**. Hai nút enabled cùng card. Cook Home mở **7 nguyên liệu / 3 bước**; consumption hiển thị 15.469–26.224đ và purchase **136.500–238.500đ** có nhãn riêng. Eat Out handoff sang Discovery thành công.
- **Cơm tấm sườn**: một card; nấu **22.000–36.000đ** (từ 22,019.02183–35,924.45667), Eat Out **30.000–60.000đ**; hai nút enabled. Cook Home **7 nguyên liệu / 3 bước**, purchase **181.000–311.500đ** có nhãn riêng; Eat Out handoff thành công.
- Không nhầm purchase với consumption; chi phí mua tròn gói không phải giá nguyên liệu đã tiêu thụ. Không dispatch provider/geolocation để kiểm catalog/handoff; kết quả quán bên ngoài không thuộc acceptance task này.
- Screenshots đã xem: `final-card-32.png`, `final-card-33.png`, `final-cook-32.png`, `final-cook-33.png`. Browser result `final-ui-results.json`: không pageerror. Hình placeholder và thời gian chưa ghi nhận là backlog đã biết, không chặn.
- **PARTIAL safety**: browser chạy renderer thật với fixture PARTIAL có lower/upper=null và knownSubtotal khác null; không hiển thị knownSubtotal như tổng. Fixture riêng, không nói đây là HTTP PARTIAL của 20 YOLO (cả 20 hiện COMPLETE). Fallback là “Chưa có giá tham khảo” khi chưa có estimate tổng đáng tin cậy; chưa triển khai mô hình ước tính phần thiếu. Ghi **P2 backlog**: bổ sung lời giải thích thiếu giá cho fallback PARTIAL thay vì thông báo generic; không coi subtotal là tổng để thỏa label.

### Kết luận theo AC

| AC | Evidence / kết quả hiện hành |
|---|---|
| AC1 | PASS: 20/20 YOLO live Recommendation có recipe, 20 direct CookHome HTTP 200 |
| AC2 | PASS: Cơm gà/Cơm tấm có đủ công thức, nguyên liệu, giá và hai path trên UI |
| AC3 | PASS: 20/20 live Eat Out prices khớp catalog |
| AC4 | PASS về an toàn dữ liệu: COMPLETE hiện range; PARTIAL không promote subtotal. Fallback UX generic ghi P2 như trên, chưa có estimate phần thiếu |
| AC5 | PASS: consumption/live price metadata giữ ESTIMATED, nutrition thiếu giữ null/Discovery; tái sử dụng provenance validation đã duyệt |
| AC6 | PASS: guarded startup/validate, Cook Home 76 eligible, Eat Out 20 load, live calculations thành công |
| AC7-fail | PASS: unknown food trả 404 đúng contract, không fabricate recipe |
| Dedup / hai path | PASS: không duplicate foodId ở HTTP; hai card ưu tiên mỗi món một card/hai hành động hoạt động |

- BUG-CATCOMP-01/02/03/04 và thiếu conversion dầu ăn: không tái hiện sau remediation trong các check tương ứng. Không phát hiện blocker chức năng mới. Không khẳng định đã kiểm toàn bộ dự án.
- Bộ testcase JSON cập nhật **9 Pass / 0 Fail / 0 Pending**, có chỉ rõ case tái sử dụng evidence theo Owner và fixture PARTIAL. **Workbook task/tổng chưa tạo hoặc gộp**: validate/build/merge vẫn bị thiếu openpyxl (`final-testcase-xlsx.log`), không tự cài theo wf-testcase. Đây là thiếu hồ sơ QA, không phải case sản phẩm Fail; Owner cần biết khi duyệt.
- Scope Test OK (`final-test-scope.log`), git diff --check sạch. Không self-approve, không push.

## Bước tiếp theo — trình Owner duyệt Test

- Báo cáo Test giữ `draft`, live acceptance không còn blocker sản phẩm. Owner cân nhắc thiếu Excel và P2 fallback PARTIAL đã ghi khi duyệt.
- Lệnh duyệt: `& 'D:/Py env/python.exe' .agents/scripts/gate.py approve CATALOG-COMPLETION-01 test`.
- Để hoàn tất Excel, Owner chuẩn bị openpyxl cho interpreter (`& 'D:/Py env/python.exe' -m pip install openpyxl`), sau đó validate/build/merge spec hiện tại; không cần chạy lại live tests khi evidence vẫn hợp lệ. Không tự cài hoặc chạy Review trong lượt này.
- Cập nhật: 2026-12-05, Codex. Backend PID 6752 đang chạy remediation; giữ nguyên staging, không commit scratch private.

## Bước tiếp theo trước remediation (đã thay thế bởi mục 9)

- Chờ Owner reopen Implement: `& 'D:/Py env/python.exe' .agents/scripts/gate.py reopen CATALOG-COMPLETION-01 implement`. Không duyệt Test khi AC1/AC2 vẫn fail.
- Sau sửa và duyệt Implement lại: gate Test, restart Backend nếu code thay đổi, chạy lại đúng targeted API coverage/Cook Home, rồi browser Cơm gà/Cơm tấm, Eat Out, dedup, PARTIAL và fail-safe. Tái sử dụng preservation/migration/hotfix evidence còn hợp lệ; không migration/full regression.
- Backend PID 18896 đang chạy. Không thay clock hoặc chờ 07:00: timestamp blocker đã resolved.
- Chuẩn bị openpyxl để dựng Excel. Artifact Test vẫn draft; không stage scratch (chứa backup/token riêng tư), không sửa 04 đã approved.
- Cập nhật: 2026-12-05 03:44 +07, Codex. Dừng tại blocker sản phẩm có evidence.

## Bước tiếp theo cũ (đã được thay thế bởi mục 8)

- Chờ thời gian thực tới **2026-12-05 07:00 +07** để các giá mới đủ điều kiện; không cần sửa code chỉ để vượt mốc này. Nếu Owner cần giá dùng được trước mốc đó, cần reopen Implement để xác minh/sửa timestamp đúng nguồn; Test không sửa sản phẩm.
- Khi resume: kiểm gate/branch/staging, chạy lại eligibility probe. Nếu đủ 76/76, tiếp tục API 20 YOLO qua request limit tối đa 12, Cơm gà/Cơm tấm UI, hai path, dedup, PARTIAL, provenance và fail-safe. Backend đang chạy với catalog mới; không restart thêm nếu artifact/config không đổi.
- Chuẩn bị `openpyxl` cho interpreter trước khi build/merge Excel; không để thiếu workbook bị hiểu là acceptance đã xong.
- Chưa trình duyệt Test; report vẫn `draft`. Không sửa 04 đã approved, không commit/push.
- Nếu cần lưu checkpoint, chỉ stage artifact/evidence công khai cụ thể; **không `git add work/CATALOG-COMPLETION-01/` nguyên thư mục**, vì scratch chứa backup riêng tư. Chưa chạy lệnh commit nào.
- Cập nhật: 2026-12-05 03:33 +07, Codex. Dừng vì blocker eligibility có evidence.
