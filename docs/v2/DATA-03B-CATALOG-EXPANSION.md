# DATA-03B — Vietnamese recipe catalog expansion

Ngày thực hiện: 2026-11-16. Branch: `duyanh_closebeta`, HEAD giữ nguyên `5a7db9b3e921b184914d05bd4491dcb569d38d12`.

## 1. Kết quả và phạm vi

**PASS cho staging pilot:** catalog tăng từ 1 lên **5 PUBLISHED recipes**. Bốn recipe mới là **bản tự biên soạn có AI hỗ trợ, chưa thử bếp**, theo phương án B được người dùng cho phép. Không gọi chúng là công thức đã kiểm chứng thực nghiệm hoặc công thức Việt chuẩn. Không thay thế bốn recipe nguồn mở bị BLOCKED ở DATA-03 bằng bản sao được sửa số liệu.

**Chưa sẵn sàng cho thực đơn xác nhận ngân sách hoặc production catalog:** chưa có giá, nutrition, kiểm chứng yield và review ẩm thực. Không nhập fixture test vào catalog; đây là bốn bản thảo nội dung thật, có cảnh báo ngay trong title/provenance, được giới hạn ở staging.

Git preflight đúng branch; giữ nguyên toàn bộ modules DATA-02/REC-01/DATA-03 và file untracked `frontend/tests/tiles-network-diagnostic.cjs`. Không commit/stage/push/merge. Không sửa Windows, credentials, AI Service, database production hoặc migration/schema.

## 2. Danh sách công thức và provenance

Tất cả dùng `food_id=NULL`; không tự gán sang foods hoặc 20 YOLO classes. Manifest mới: [authored-pilot.json](../../Database/data/data03b/authored-pilot.json); diễn giải quyền và cách chạy: [PROVENANCE.md](../../Database/data/data03b/PROVENANCE.md).

| Recipe | Khẩu phần | Nguyên liệu, định lượng trước nấu | Bước | Nguồn / xác minh |
|---|---:|---|---:|---|
| Cải mèo luộc — pilot cũ | 2 (convention từ nguồn 2–3) | Cải mèo 300 G; nước 1.5 L | 3 | Sa Pa Cookbook 2024, CC BY 4.0; giữ nguyên attribution DATA-03 |
| Canh cà chua đậu phụ | 2 dự kiến | Đậu phụ trắng không gia vị 200 G; cà chua 200 G; nước 600 ML; muối 2 G; hành lá 10 G | 4 | Tự biên soạn, chưa thử bếp |
| Dưa chuột trộn chua ngọt | 2 dự kiến | Dưa chuột 300 G; giấm gạo thực phẩm 15 ML; đường 8 G; muối 1 G | 4 | Tự biên soạn, chưa thử bếp |
| Bí đỏ hấp | 2 dự kiến | Bí đỏ bỏ vỏ/hạt 400 G; nước tạo hơi 500 ML | 4 | Tự biên soạn, chưa thử bếp; nước hấp là processing aid |
| Cà rốt xào nấm mỡ | 2 dự kiến | Cà rốt 200 G; nấm mỡ 150 G; dầu thực vật 10 ML; nước 30 ML; muối 2 G | 4 | Tự biên soạn, chưa thử bếp |

Các định lượng và thời gian nấu mới là lựa chọn biên soạn, không phải số đo thực nghiệm. Nguồn gốc bốn bản thảo: yêu cầu DATA-03B phương án B; không sao chép văn bản bên thứ ba, không crawl hoặc gọi nguồn ngoài. Cảnh báo `[tự biên soạn; chưa thử bếp]` nằm trong title SQL/API. `source_name=FoodAI AI-assisted draft; not kitchen-tested`, `source_url=urn:foodai:authored:data03b:v1`, ID riêng từng ingredient/recipe và `retrieved_at` pin trong manifest.

`USER_AUTHORIZED_ORIGINAL_DRAFT` là **mã cơ sở cho phép nội bộ**, không phải license CC hoặc kết luận pháp lý về sở hữu bản quyền. `permission_verified=true` ghi nhận sự cho phép biên soạn/sử dụng của người dùng; **không đồng nghĩa đã thử bếp**. `STRUCTURE_REVIEWED_NOT_KITCHEN_TESTED` được ghi trong manifest; schema chưa có cột riêng cho xác minh ẩm thực, nên title/source vẫn công khai giới hạn qua API. Không yêu cầu ghi công tác giả bên ngoài cho bốn bản thảo; attribution CC BY của recipe Sa Pa giữ nguyên tại [DATA-03 attribution](../../Database/data/data03/ATTRIBUTION.md).

## 3. Validation

**PASS cấu trúc và đối chiếu nội dung:** đơn vị G/ML rõ ràng, quantities dương, servings=2; danh sách nguyên liệu nhận diện cụ thể; từng bước dùng đúng thành phần đã khai báo; không có “vừa ăn” hoặc thành phần ngầm cần định lượng. Nước `data03-water` dùng lại đúng identity/name/state có sẵn, không ghi đè provenance. 11 identity mới có key/source ID riêng. Không đoán raw/cooked cho dầu, muối, giấm, đậu phụ: giữ UNKNOWN. Không tự đổi ML sang G.

Kiểm tra biên soạn cho thấy lượng rau/đậu và gia vị nhất quán về mặt nội dung; **chưa xác minh khẩu phần, khẩu vị, an toàn dị ứng, thiết bị nấu hoặc thời gian chín qua thực nghiệm**. Nước rửa thông thường không hạch toán. Nước hấp có định lượng rõ, được mô tả là processing aid; cần mô hình hóa edible fraction/retention trước khi tính nutrition đầy đủ, không coi toàn bộ nước đó được ăn hết.

Importer kiểm tra recipe/ingredient key trùng, title trùng trong manifest và SQL, ingredient mapping tồn tại, đơn vị enum, steps, quyền sử dụng và trạng thái bản thảo. Khi identity đã có, phải khớp tên, state, source, title, yield, từng quantity/unit và steps; khác biệt bị từ chối trong transaction. Không dùng upsert để ghi đè nội dung cũ.

[Offline validation tests](../../Database/tests/data03b_validation.py): **10/10 PASS**, gồm 1 manifest hợp lệ và 9 rejection cases: ingredient chưa biết, quantity=0, unit không hỗ trợ, servings=0, recipe key trùng, line trùng, steps rỗng, permission=false, giả trạng thái KITCHEN_VERIFIED. Không kết nối DB trong các test này. Kiểm tra này không thay thế review nấu ăn của con người.

## 4. Staging import và bảo toàn dữ liệu

Kết nối thực sự: **TCP 127.0.0.1:3306/foodai_staging**, kiểm tra `SELECT DATABASE(), @@port, @@server_uuid` trước và sau backup. Java repository tiếp tục có staging guard riêng. Credentials local được tái sử dụng kín; không thay đổi hoặc in giá trị.

Tool [data03b_catalog.py](../../Database/tools/data03b_catalog.py) mặc định chỉ SELECT + offline validation. `--apply` chỉ tiếp tục sau guard, validation, kiểm tra Git-ignore backup, mysqldump thành công và đủ CREATE TABLE cho 26 bảng. Import typed qua [Data03bCatalogImport.java](../../Database/tools/Data03bCatalogImport.java), một transaction cho cả bốn recipes; publication chỉ cho đúng key/source-owned DRAFT. Không chạy migration hoặc DDL.

Backup trước lần đầu: `artifacts/data03b/before-import-20261116T161023200214Z.sql`, SHA-256 `f593a3322b6f04684de3389bb43c3f19813ac711bf373ddf55e81b24b02baa76`. Backup và receipts là file private Git-ignored, không đưa vào Git. Manifest SHA-256: `957523f5188a1417ac68f027d9dfa7bf3b0a1f9bb412b6133640594f5568b4c4`.

| Bảng DATA-02 | Trước | Sau import | Sau retry |
|---|---:|---:|---:|
| ingredients | 2 | 13 | 13 |
| recipes | 1 | 5 | 5 |
| recipe_ingredients | 2 | 18 | 18 |
| recipe_steps | 3 | 19 | 19 |
| nutrition_references | 0 | 0 | 0 |
| ingredient_reference_prices | 0 | 0 | 0 |

**PASS:** hash toàn bộ hàng của 20 bảng cũ không đổi; kiểm tra mỗi hàng có sẵn trong cả 26 bảng vẫn nguyên vẹn. Pilot DATA-03 cũ không sửa. Lần import thứ hai PASS và hash toàn bộ 26 bảng không đổi, chứng minh idempotency trên dữ liệu thực. Receipt chặn manifest bị sửa sau import; thay đổi nội dung phải tạo version và review mới. Không ghi production `foodai`.

Không tự chạy rollback/xóa. Nếu cần thu hồi pilot, dùng receipt/key ownership và review các reference mới trước khi đề xuất unpublish/rollback trong một nhiệm vụ được duyệt riêng. Không restore toàn bộ backup đè lên staging đang có thêm dữ liệu.

## 5. Recommendation SQL-to-API E2E thực

Khởi động Spring Boot thật qua `Start-Local.ps1 -ReadOnlyCheck`, `FOODAI_DATA02_ENABLED=true`, datasource staging, `ddl-auto=validate`, pool read-only; guard launcher + ứng dụng PASS. Port phiên test **55993**. Login tài khoản QA staging có sẵn, không tạo user mới và không xuất JWT/password. Sau test đã dừng process backend do harness tạo.

| Kiểm tra | Kết quả thực |
|---|---|
| Catalog thật đọc từ SQL | 5 PUBLISHED recipes |
| Không JWT | HTTP 401 |
| Budget 100000 VND, 2 người, strict cost | HTTP 200, INSUFFICIENT_COST_DATA; không tạo khẳng định trong ngân sách |
| Cho phép cost chưa xác minh | HTTP 200, UNVERIFIED_COST, referenceOnly=true, dataStatus=UNKNOWN |
| 4 người × 5 bữa × 1 món | PASS; đủ 5 recipe keys khác nhau; từng quantity đúng base × 4/2; unit không đổi |
| 2 người × 2 bữa × 2 món | PASS; 4 recipe keys khác nhau |
| Xin 6 bữa không lặp với chỉ 5 recipes | INSUFFICIENT_DISTINCT_RECIPES |
| Steps và provenance | Khớp manifest gốc; cả bốn draft giữ nguyên warning/source nội bộ |
| Nutrition và cost từng món/tổng menu | UNKNOWN; total và knownSubtotal NULL, không biến thành 0 |
| Budget=0 | HTTP 400, INVALID_RECOMMENDATION_REQUEST |
| Cache và DB side effects | Cache-Control: no-store; hash cả 26 bảng trước/sau không đổi |
| API ngoài | 0 calls; không USDA/Geoapify quota |

REC-01 hiện trả **một menu xếp hạng tốt nhất mỗi request**, không phải danh sách top-K menu thay thế trong cùng response. Đã kiểm chứng nhiều lựa chọn món và các cấu hình menu khác nhau; không tuyên bố có API top-K. Các món pilot phần lớn là rau/đậu/side dishes; không tuyên bố đây là thực đơn cân bằng dinh dưỡng hoàn chỉnh.

Lần harness đầu FAIL vì đọc sai nested contract (`dish.estimates.metrics`); đã sửa **harness private**, chạy lại PASS. Không phải lỗi backend và không sửa contract để vượt test. Evidence private: `artifacts/data03b/sql-api-result.json`. Chưa chạy UI recipe/recommendation E2E vì task này là pipeline dữ liệu → REC-01 API, chưa có REC-02 UI.

## 6. Files changed và regression

Files được thêm/sửa trong lượt DATA-03B:

- `Database/data/data03b/authored-pilot.json`: 4 original draft recipes, 11 ingredients, reuse water.
- `Database/data/data03b/PROVENANCE.md`: cơ sở cho phép, cảnh báo và thao tác an toàn.
- `Database/tools/Data03bCatalogImport.java`: offline validation và transaction import giới hạn staging.
- `Database/tools/data03b_catalog.py`: guard, backup, receipt, kiểm tra bảo toàn trước/sau.
- `Database/tests/data03b_validation.py`: positive/negative manifest validation không DB.
- `backend/src/main/java/com/foodai/backend/datafoundation/DataModel.java`: chấp nhận URN nội bộ **chỉ** với source/rights code của original draft; giữ HTTPS policy cũ cho nguồn ngoài. Không tạo URL nguồn giả.
- `backend/src/test/java/com/foodai/backend/datafoundation/AuthoredProvenanceTest.java`: kiểm tra origin/permission/rights code của URN.
- `docs/v2/DATA-03B-CATALOG-EXPANSION.md`: báo cáo này.
- Chỉ local ignored: backups/receipts và `artifacts/data03b/sql_api.py`; không đưa account fixture/auth harness vào source hoặc Git.

| Bộ test | PASS | FAIL / SKIP |
|---|---:|---:|
| Backend 14 suites được chọn | 79 | 0 / 0 |
| Offline importer manifest validation | 10 | 0 / 0 |
| Frontend/schema `npm test` | 45 | 0 / 0 |
| Places browser regression | 10 | 0 / 0 |
| Real SQL-to-API + idempotent import | PASS các kiểm tra ở trên | 0 còn tồn tại |

Backend selection: RecommendationEngine/Controller, DataFoundation/AuthoredProvenance, GeoapifyClient/PlacesService/Controller, NutritionCalculator, FoodDiaryService, RecognitionResultIngestionService, Ownership, AiCallback, CatalogNutritionDecoupling, MvpHttpContract. Chỉ đếm XML của các suites chạy lượt này, không tính reports cũ.

Browser ban đầu bị sandbox `spawn EPERM`; chạy lại có quyền khởi chạy Chromium và PASS 10/10. Suite này dùng mock provider/network có chủ đích cho regression, **không** phải live Places/tiles E2E. Không sửa network máy hoặc dùng quota Places.

Kiểm tra cuối: 8 source/data/test/docs files của lượt DATA-03B được đối chiếu kín với các secret local đọc được và mẫu private-key: PASS, không in giá trị. UTF-8 tên món PASS; Git index vẫn rỗng; credentials local và artifacts backup/receipt đều ignored, không tracked. `git diff --check` PASS cho tracked diff (các module DATA-02/REC-01/DATA-03B vẫn untracked nên lệnh này không kiểm tra nội dung chúng). Không coi kiểm tra có phạm vi này là chứng nhận toàn repository không có secret.

## 7. Remaining gaps và bước tiếp theo

1. Cần người phụ trách review/thử bếp cả bốn bản thảo, xác minh yield, định lượng, thời gian nấu và an toàn thực phẩm. Chưa được trình bày là recipe đã kiểm chứng.
2. Chưa có USDA references hoặc giá hợp lệ; nutrition/cost UNKNOWN đúng contract. Không đảm bảo đáp ứng ngân sách, không suy giá/tồn kho từ Maps.
3. Cần phân loại processing aid/edible fraction, oil retention và cooked yield trước khi tính nutrition đầy đủ, đặc biệt nước hấp bí.
4. Schema chưa tách rights verification khỏi culinary verification; hiện cảnh báo được giữ trong manifest/title/source. Muốn dùng production cần workflow/status riêng và review migration riêng.
5. Chưa đánh giá độ đa dạng cho thực đơn hoàn chỉnh, dietary/allergen constraints nâng cao hoặc top-K alternatives. Không nhập thêm dữ liệu kém chất lượng để mở rộng số lượng.
6. **REC-02 có thể tiếp tục cho UI pilot** với nhãn draft rõ ràng, UNKNOWN và UNVERIFIED_COST; chưa sẵn sàng phát hành tính năng “thực đơn trong ngân sách” có đảm bảo hoặc nutrition advice.
