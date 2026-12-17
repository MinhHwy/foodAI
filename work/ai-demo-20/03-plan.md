---
task: ai-demo-20
stage: plan
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 15:37 +0700
content_hash: sha256:eedf898ec451cf53
inputs:
  01-requirement.md: sha256:c063fdbbd8dfe3e3
  02-contract.md: sha256:234f16d06b11bc2c
---

# ai-demo-20 · Kế hoạch triển khai

## 1. Giải pháp

Giữ luồng frontend → Spring → Cloudinary HTTPS → FastAPI → Spring → người dùng xác nhận. Dùng chung POST /predict, DTO, kiểm chủ phiên, đường upload cũ, JPA và Playwright. FastAPI khởi động thủ công mặc định v1. Trình khởi động Windows chọn `foodai-scanner-v3.1` cho demo trên 5500 theo yêu cầu mới. Giữ nguyên best.pt. Giữ cấu hình `foodai-yolov8-v2` tắt cho đến khi hoàn thành task nghiệm thu ở §4b.

### Phần bổ sung sau khi mở lại kế hoạch ngày 17/12/2026

1. Một lần chạy START_FOODAI.bat mở frontend 5500, Spring 8080 hoặc 8081, FastAPI 8000. Không chạy thêm máy chủ thử. Kiểm tra cổng, chủ tiến trình, phiên bản mô hình, trọng số và cấu hình trước khi báo sẵn sàng. Không thay cấu hình riêng của người dùng.
2. V3.1 chạy trong tiến trình FastAPI hiện có. Dùng v1 và trọng số phân đoạn ứng viên. Chỉ đối chiếu bổ sung khi có căn cứ. Mỗi vùng tranh chấp phải có bằng chứng tại chính vùng đó, giữ riêng hai phần cùng tên. Tái sử dụng một kết quả FoodDetector toàn ảnh kể cả khi rỗng. Không để mô hình thiếu một trong hai nhãn phân xử tranh chấp trên ảnh nhiều món. ONNX Runtime phục vụ mô hình phụ và CLIP cục bộ, không thêm dịch vụ bên ngoài. Công cụ tạo vector mô tả chạy khi chuẩn bị máy, không tải trọng số trong yêu cầu quét.
3. Dùng nhãn và khung chuẩn hóa theo từng ID. Tách vật chuẩn, nước chấm và vùng chưa biết. Điểm tương đồng tranh vẽ không được trình bày là xác suất. Không dùng khẩu phần tham khảo làm khối lượng đo. Thiếu hiệu chỉnh thì giữ null. Chỉ ghi sau khi người dùng xác nhận đúng món trong danh mục. Không tự biến Cá thành Cá chiên hoặc bánh mì chung thành một biến thể.
4. Kiểm tra toàn bộ dòng được chọn trước PATCH đầu tiên. Lưu theo ID, khóa thao tác trong khi gửi, đối chiếu khi mất phản hồi và giữ gam sau khi đóng hộp thoại. Khối lượng 0,01 g có thể có tỷ lệ khẩu phần nhỏ hơn độ phân giải DECIMAL(9,3). Khi đó chỉ để tỷ lệ dẫn xuất là NULL. Không đổi schema hay quyền ghi nhật ký.
5. Phần bổ sung giữ nguyên AC1–AC6 của 01 và quy tắc v1/v2 của 02. Ảnh 2D và nhãn ngoài bộ 20 chỉ là ca kiểm tra bổ sung của bản demo. Không cộng chúng vào tập nghiệm thu. Xử lý chênh lệch với phạm vi gốc theo Q2 trước khi phát hành.

### Phạm vi bàn giao V3.1

Theo quyết định ngày 17/12, bản này giao luồng quét trên 5500, quản lý từng phần, nhập và lưu gam, công cụ hiệu chỉnh, kiểm tra an toàn ánh xạ và bộ chấm ảnh. Giữ nguyên 01 và 02. Việc hoàn tất kỹ thuật bản demo không xác nhận độ chính xác ngoài thực tế. PR nếu đủ điều kiện chỉ mô tả phần đã kiểm, ghi rõ giới hạn Q2 và các AC còn chờ. Không tự bật v2 hoặc điền gam khi thiếu căn cứ.

### Dữ liệu và mô hình cho task nghiệm thu (§4b)

1. Đo v1 trước trên ảnh nhóm báo sai. Lưu riêng nhãn thật, đầu ra AI, dữ liệu Spring và ảnh hiển thị đã loại thông tin riêng để phân biệt lỗi phát hiện, ánh xạ và giao diện. So sánh trên cùng ảnh với v2. Đóng băng tập nghiệm thu trước khi tinh chỉnh, không xem kết quả tập này để chọn tham số.
2. Chụp gần vuông góc từ trên xuống, cùng mặt phẳng đặt đồ, nhiều khoảng cách và phông nền. Đo đường kính ngoài đĩa, chiều dài một chiếc đũa và muỗng từ đầu đến cuối bằng cm. Cân riêng từng phần sau trừ bì. Ghi mã lần bày, mã phần, nhãn, đa giác vùng nhìn thấy, gam thật, loại và kích thước vật chuẩn, tình trạng che khuất. Có ảnh không món, không chuẩn, dụng cụ cắt mép, hai phần trùng nhãn, bánh mì che nhân và mâm hỗn hợp. Chia theo lần bày trước khi tăng cường ảnh. Tách train, validation, hiệu chỉnh gam và nghiệm thu. Ảnh gốc, đường dẫn riêng và thông tin cá nhân ở ngoài Git.
3. Dùng một mô hình phân đoạn từng đối tượng YOLOv8 riêng cho v2. Giữ 20 chỉ số gốc theo catalog, nối banh_mi_thit, banh_mi_khong, plate, chopstick, spoon ở 20–24. Đây là 25 lớp nội bộ cho 20 nhóm món. Mỗi ổ chỉ gán một nhãn. Dùng banh_mi cho ruột khuất, chỉ gán bánh không khi thấy rõ ruột. Gán mặt nạ món riêng với vật chứa, không tính đĩa hoặc vùng trống vào diện tích. Khung v1 không cung cấp mặt nạ. Một lượt phân đoạn cung cấp cả vùng món và vật chuẩn, tránh ghép kết quả từ hai detector. Dùng CLI sẵn có để train từ cấu hình YOLOv8-seg tương thích, ghi phiên bản, seed, lệnh, hash dữ liệu và trọng số. Không giả định đổi tên best.pt sẽ tạo ra lớp mới.
4. Tối ưu ngưỡng confidence và IoU trên validation. Với các nhãn bánh mì chồng lên cùng một ổ, chỉ giữ một kết quả, lùi về nhãn chung khi bằng chứng biến thể không đủ. Kiểm ảnh hai ổ sát nhau để tránh loại nhầm. Lọc dụng cụ trước giới hạn 50 phần ăn. Dùng normalized_bbox trên cùng ảnh đã chỉnh hướng EXIF như ảnh trình duyệt. Không có món trả []. Không có vật chuẩn vẫn trả món và khung.

### Hiệu chỉnh và ước lượng từng phần

- Đo khoảng cách pixel trên mặt nạ vật chuẩn trong hệ tọa độ ảnh gốc. Dùng đường kính ngoài cho đĩa đủ vành, trục dài cho đũa hoặc muỗng thấy đủ hai đầu. Loại mẫu cắt biên, nghiêng nhiều hoặc khuất, kiểm tra tỷ lệ trục và độ tin cậy trên validation. Mỗi tỷ lệ s = chiều dài pixel / chiều dài cm. Dùng trung vị các tỷ lệ nhất quán trên cùng mặt phẳng. Nếu mâu thuẫn vượt ngưỡng đã hiệu chỉnh hoặc không còn chuẩn hợp lệ thì để gam null.
- A = số pixel mặt nạ món / s². Với mỗi nhãn đủ mẫu, ước lượng ban đầu bằng A × trung vị(gam cân / A) từ tập hiệu chỉnh cùng kiểu bày và độ dày. Lưu khoảng diện tích được hỗ trợ, đơn vị, kích thước chuẩn, ngưỡng, phiên bản và SHA-256 model cùng hệ số. Hai loại bánh mì hiệu chỉnh riêng. Không đủ mẫu, vượt khoảng, thiếu mặt nạ tin cậy, kết quả không hữu hạn hoặc ngoài miền hợp đồng thì trả null riêng cho phần đó. Làm tròn gam 2 chữ số. Không thay null bằng suất chuẩn.
- Diện tích không thể hiện chiều sâu tô hoặc lượng nước. Với món dạng tô và món xếp chồng, cố định kiểu đựng và kiểm nhiều mức đầy khi cân mẫu. Nếu trên validation ảnh có cùng diện tích nhưng gam phân tán lớn, đánh dấu chưa hỗ trợ và báo phần trượt. Không loại khỏi mẫu số AC4. Chỉ phát hành khi qua ngưỡng trên dữ liệu độc lập.

### Triển khai và quay lại v1

Làm trước kiểm thử, DTO, hiển thị khung, công cụ đo và xử lý mặt nạ giả lập. Huấn luyện và tính hệ số cần dữ liệu mục trên. Kiểm checksum, loại model, thứ tự lớp và bản hiệu chỉnh khi khởi động v2. Nếu thiếu thành phần hoặc không khớp thì báo lỗi khởi động v2, không gắn tên v2 lên kết quả v1. Đưa Spring và frontend tương thích v1 lên trước, nạp mapping rồi mới bật v2 và tắt mock. Quay lại bằng FOODAI_MODEL_VERSION=foodai-yolov8-v1 và khởi động lại AI. Giữ phiên cũ và nhãn v2 đã lưu.

## 2. Khảo sát

| File đã đọc | Điều rút ra |
|---|---|
| work/ai-demo-20/01-requirement.md §5–9, 02-contract.md §2–8 | Đã duyệt lại ngày 17/12 ở chế độ auto. Giữ 20 nhóm, tên nhãn đã duyệt và AC1–AC6. |
| docs/mvp/AI-CONTRACT.md:3–9 và Demo 20 món §1–4 | Baseline MVP v1 đang dùng, v2 là hợp đồng đích đã duyệt, chưa triển khai |
| foodai-ai-service/app/main.py:25–32,104,133–211, model_loader.py:9–26, predictor.py:6–55, bbox.py:1–20, schemas.py:25–42 | Hai đường gọi predict_food. Tách v2 tại lifespan và predict_from_url, giữ hàm v1. Có sẵn quy tắc làm tròn khung |
| foodai-ai-service/requirements.txt, README.md:8, tests/test_predict_contract.py:20–38, .gitattributes | YOLO đã cài theo requirements, test hiện mock v1. Git LFS cho pt. Git chỉ có best.pt, chưa thấy dữ liệu train hoặc trọng số phân đoạn |
| Database/README.md, Database/FoodAI_Consolidated_Database.sql:214–222, fixtures/staging-e2e.fixture.sql:21–32, catalog/catalog-input.pending.json, data/product-readiness-01/foods-vietnamese-catalog.sql:3–14, tools/data06_catalog.py:47–105 | Có khóa duy nhất phiên bản + nhãn. Fixture QA chỉ có v1, công cụ DATA-06 quản lý nguyên liệu. Bánh mì trong catalog sản phẩm mô tả có nhân |
| backend/.../service/RecognitionService.java:146–193,260–359, RecognitionResultIngestionService.java:42–160, dto/response/RecognitionResponse.java:8–24 | get và confirm dùng chung response, create trả danh sách rỗng. saveAiResults dùng ở processSession và AiRecognitionResultsController. Có sẵn kiểm khung, lưu gam và tra mapping. Thiếu khung trong DTO và chưa bắt buộc khung v2 |
| backend/.../service/CurrentFoodUser.java, auth/SecurityConfig.java:88–113, security/HealthDataAccessConfiguration.java, HealthDataAccessGuard.java | Chủ phiên qua Principal và findByIdAndUserId. Guard sức khỏe hiện bảo vệ nhật ký, không liệt kê RecognitionController |
| frontend/js/router.js:21, js/pages/recognition.js:59–86, js/core/catalog.js:61–63, js/core/recognition-flow.js:44–63, js/events.js:640–684, css/pages/recognition.css:61–65, css/responsive.css:65,107 | Có sửa gam và lưu theo ID. Khung cần bám đúng vùng ảnh. Giữ riêng thay đổi đăng nhập và responsive.css |
| frontend/package.json, tests/mvp-integration.test.cjs:10–57, tests/phase11-real-services.cjs:75–99, docs/mvp/E2E.md:7–32, backend/.../service/RecognitionResultIngestionServiceTest.java:32–145 | Có kiểm tra mất phản hồi, E2E hiện giả định một món, test khung cũ và danh sách rỗng. Giữ các ca này |

Đã tra callers và tests bằng codegraph.py cho lifespan, predict_from_url, RecognitionService.response, RecognitionResultIngestionService.saveAiResults và recognitionView (xem các tệp `evidence/plan-*-callers.log` và `evidence/plan-*-tests.log`). Đối chiếu thêm bằng rg cho router, handler FastAPI và các lời gọi gián tiếp.

### Quyết định nghiệp vụ áp dụng

Đối chiếu lại 01 §2, §7 và 02 §2–5 với docs/mvp/AI-CONTRACT.md dòng 3–11 và mục Demo 20 món. Không có nguồn quyết định nghiệp vụ riêng trong AGENTS.md. Phiên bản và ánh xạ mở rộng cho V3.1 là điểm cần làm rõ trước khi duyệt phát hành.

| Nguồn và trạng thái | Quy tắc | AC | Bước | Test |
|---|---|---|---|---|
| MVP v1 dòng 3–7 đang áp dụng, v2 §1–2 đã duyệt | HTTPS, đúng phiên bản, khung theo tâm, từ chối biên sai, cho phép phiên cũ | AC1, AC3, AC6 | P4, P6, P7, P1 (test) | U1, U3, U4, I1, I3 |
| MVP dòng 7 và v2 §1 đã duyệt | Không tự gán công thức, chỉ dùng mapping đã công bố, không trùng khung cha | AC2 | P4, P8, P2 (§4b) | U1, U4, I1, I2 |
| v2 §1–3 đã duyệt | Gam riêng, thiếu căn cứ trả null, dụng cụ không phải món | AC3, AC4, AC5 | P4–P7, P3 (§4b) | U2, U3, U5, I1, I2 |
| MVP dòng 9, v2 §3–4 đã duyệt | Chỉ chủ phiên, xác nhận trước khi lưu, giữ NULL, xử lý gửi lại | AC5, AC6 | P6–P8, P9 (§4b) | U4, U5, I2, I3 |
| 01 §7, 02 §3, §5 giữ nguyên | Tách từng phần, không dùng 0 thay khối lượng trống, tránh ghi nhầm khi sửa món | AC3–AC6 | P11–P15 | U6–U9, I4–I5 |
| Yêu cầu bổ sung demo 5500, chờ đối chiếu Q2 | Một bản local, kiểm chứng từng vùng, tách riêng điểm ảnh 2D và nhãn chưa ánh xạ | AC1–AC3, AC6 | P10–P12, P15 | U6–U7, I4 |

### Khảo sát bổ sung

| File đã đọc | Vai trò và điểm cần giữ |
|---|---|
| tools/launcher/FoodAI-Launcher.psm1:5,263–269, Test-Launcher.ps1:4–10, serve_frontend.py:9–31 | Trình khởi động đặt phiên bản và cổng. Máy chủ tĩnh truyền đúng cổng Spring vào cấu hình frontend |
| foodai-ai-service/app/main.py:29–66,152–202 và demo_v2.py:26–53, scanner_v31/scanner.py:270–295,420–575, expert.py:13–76 | Nạp một lần, chuyển kết quả sang DTO, danh sách nhãn ONNX khác mô hình chính. Cần kiểm nhánh không có mô hình phụ |
| backend/.../service/RecognitionResultIngestionService.java:110–128, NutritionCalculator.java:39–53, FoodDiaryService.java:111–112,180–205, security/HealthDataAccessConfiguration.java:46–50,64–86 | Chỉ tái sử dụng nhãn đã kiểm cùng nghĩa. Dùng chung xử lý tỷ lệ cho tạo và sửa. Giữ guard theo từng yêu cầu nhật ký |
| frontend/js/core/recognition-flow.js:55–80, events.js:226–235,631–704,920–970, shared/dialogs.js:1–55, pages/dashboard.js:147, pages/recognition.js:61–131 | Đồng bộ thẻ, hộp xác nhận và nhật ký theo ID. Có thay đổi đăng nhập riêng trong events.js |

Tra cứu bằng codegraph.py callers và tests trong evidence/plan-reopen-*.log. Đối chiếu handler, liên kết từ router và test Node chạy qua VM bằng rg trong [log tra cứu](evidence/plan-reopen-dispatch.log) vì chỉ mục không thấy hết lời gọi động.

## 3. File sẽ thay đổi (ranh giới phạm vi)

| Đường dẫn | Thêm / sửa / xóa | Mục đích |
|---|---|---|
| foodai-ai-service/README.md | Sửa | Quy trình thu mẫu, lệnh train, cấu hình, kiểm hash và quay lại v1 |
| foodai-ai-service/app/main.py | Sửa | Chọn v2 khi khởi động, gọi đúng luồng /predict |
| foodai-ai-service/app/demo_v2.py | Thêm | Luồng mặt nạ, lọc trùng và tính gam mà predictor v1 chỉ dùng khung chưa có |
| foodai-ai-service/tools/calibrate.py | Thêm | Tạo hệ số từ số cân bằng cùng phép đo khi suy luận, chưa có công cụ trong repo |
| foodai-ai-service/models/demo-v2.pt | Thêm | Trọng số phân đoạn thật qua LFS, best.pt chỉ phát hiện 20 lớp |
| foodai-ai-service/tests/test_demo_v2.py | Thêm | Kiểm toán học và mặt nạ độc lập khỏi HTTP |
| foodai-ai-service/tests/test_predict_contract.py | Sửa | Kiểm đường v2 và tương thích v1 |
| Database/catalog/ai-demo-20.sql | Thêm | Nạp mapping v2 có kiểm điều kiện, fixture cũ chỉ dùng khi staging trống |
| backend/src/main/java/com/foodai/backend/dto/response/RecognitionResponse.java | Sửa | Bổ sung bốn BigDecimal nullable vào Item |
| backend/src/main/java/com/foodai/backend/service/RecognitionService.java | Sửa | Truyền bốn getter vào response chung |
| backend/src/main/java/com/foodai/backend/service/RecognitionResultIngestionService.java | Sửa | Bắt buộc khung đủ và nhãn hợp lệ cho v2, giữ v1 |
| backend/src/test/java/com/foodai/backend/service/RecognitionResultIngestionServiceTest.java | Sửa | Kiểm quy tắc v2 và nhãn lặp |
| backend/src/test/java/com/foodai/backend/service/OwnershipTest.java | Sửa | Kiểm cô lập phiên, khung và xác nhận lại |
| backend/src/test/java/com/foodai/backend/RecognitionDemoIntegrationTest.java | Thêm | Phiên v2 qua Spring và MySQL, các test mock không kiểm lưu và đọc lại khung |
| frontend/js/pages/recognition.js | Sửa | Dùng chung khung và số thứ tự cho ảnh và dòng món, hiển thị nhãn chưa map |
| frontend/css/pages/recognition.css | Sửa | Tỷ lệ ảnh, lớp phủ, độ tương phản và co giãn |
| frontend/tests/mvp-integration.test.cjs | Sửa | Kiểm render, giữ giá trị null và sửa riêng từng phần |
| frontend/tests/phase11-real-services.cjs | Sửa | Chạy bộ ảnh thật tùy chọn, đo chỉ số, kiểm UI và nhật ký |
| docs/QA/Test_Cases.xlsx | Sửa | Bổ sung ca demo và kết quả theo wf-testcase ở giai đoạn test |
| README.md | Sửa | Hướng dẫn chạy bản chính và cổng Spring thực tế |
| START_FOODAI.bat | Sửa | Khởi động duy nhất bộ dịch vụ V3.1 |
| STATUS_FOODAI.bat | Sửa | Hiển thị trạng thái cổng và phiên bản thật |
| STOP_FOODAI.bat | Sửa | Dừng đúng tiến trình do launcher quản lý |
| tools/launcher/FoodAI-Launcher.psm1 | Sửa | Chọn cổng, kiểm PID và đối chiếu health với V3.1 |
| tools/launcher/Test-Launcher.ps1 | Thêm | Kiểm cổng bận và PID cũ trong môi trường giả lập, tránh dừng dịch vụ thật khi test |
| tools/launcher/serve_frontend.py | Thêm | Máy chủ tĩnh mặc định không truyền được cổng Spring vừa chọn, dùng thư viện chuẩn và chỉ bind loopback |
| foodai-ai-service/.gitignore | Sửa | Giữ ONNX và vector tạo cục bộ ngoài Git |
| foodai-ai-service/requirements.txt | Sửa | Ghim onnxruntime cho suy luận ONNX trên CPU, kiểm cài đặt sạch |
| foodai-ai-service/app/scanner_v31/__init__.py | Thêm | Định vị trọng số trong gói chính, bỏ phụ thuộc thư mục thử |
| foodai-ai-service/app/scanner_v31/scanner.py | Thêm | Đưa logic hợp nhất vùng của bản thử vào dịch vụ, tách khỏi HTTP |
| foodai-ai-service/app/scanner_v31/bread.py | Thêm | Tái dùng bước kiểm nhân và ruột bánh riêng, giữ nhãn chung khi thiếu căn cứ |
| foodai-ai-service/app/scanner_v31/containers.py | Thêm | Phát hiện vùng bát, đĩa khi khung món bao cả mâm |
| foodai-ai-service/app/scanner_v31/inclined.py | Thêm | Nhận dạng viền đĩa nghiêng ngoài trường hợp ảnh thẳng đứng |
| foodai-ai-service/app/scanner_v31/layout.py | Thêm | Đánh giá bố cục mâm và tách bát nhỏ khỏi vùng món |
| foodai-ai-service/app/scanner_v31/expert.py | Thêm | Nạp và kiểm hash bộ phát hiện ONNX có từ vựng riêng |
| foodai-ai-service/app/scanner_v31/illustrations.py | Thêm | Xử lý tranh 2D cục bộ, tách khỏi suy luận khối lượng ảnh thật |
| foodai-ai-service/app/scanner_v31/prepare_labels.py | Thêm | Chuẩn bị vector CLIP trước khi chạy, kiểm tài sản cục bộ |
| backend/src/main/java/com/foodai/backend/service/NutritionCalculator.java | Sửa | Tính tỷ lệ khẩu phần, giữ gam dương khi tỷ lệ làm tròn về 0 |
| backend/src/main/java/com/foodai/backend/service/FoodDiaryService.java | Sửa | Sửa gam dựa trên khẩu phần lịch sử với cùng quy tắc làm tròn |
| backend/src/test/java/com/foodai/backend/service/NutritionCalculatorTest.java | Sửa | Hồi quy số gam cực nhỏ, tỷ lệ đủ biểu diễn và giá trị 0 |
| frontend/js/core/recognition-flow.js | Sửa | Kiểm trước toàn bữa và giữ dữ liệu từng ID trước PATCH |
| frontend/js/events.js | Sửa | Chỉ các đoạn xử lý nhận diện, gam, kcal, đóng hộp và lưu. Loại phần đăng nhập riêng |
| frontend/js/pages/dashboard.js | Sửa | Hiển thị số gam lẻ của món còn thiếu dinh dưỡng |
| frontend/js/shared/dialogs.js | Sửa | Liên kết preview kcal với từng ID và giữ đúng khối lượng |
| frontend/tests/catalog-nutrition.test.cjs | Sửa | Hồi quy hiển thị khối lượng và kcal của các phần trùng tên |

## 4. Checklist triển khai V3.1

Giữ mã bước gốc để đối chiếu log. Bảng tiến độ trong 04 chỉ theo dõi 11 bước P4–P8 và P10–P15. Khi cập nhật 04, chuyển các ghi chú cũ về P1, P2, P3, P9 sang đoạn bàn giao ngoài bảng, nêu rõ chưa nghiệm thu. Giữ các log và kết quả chưa đạt. Không ghi Xong cho công việc chuyển đi. P15 dùng bằng chứng đã có về bộ E2E, việc sửa test, chạy lại và cập nhật Excel thuộc 05.

P4–P5 giữ kiểm tra kỹ thuật của P2–P3 trên mã đã có. Đối chiếu SHA-256 best.pt, thứ tự 20 nhãn gốc và 25 lớp ứng viên, kiểm công cụ calibrate.py bằng mặt nạ mẫu, tỷ lệ không đổi khi đổi độ phân giải và trả NULL khi thiếu chuẩn. Chưa phát hành hệ số cân thật.

- [ ] P4 [AI] Lọc dụng cụ, hợp nhất nhãn bánh mì cùng ổ, trả từng phần có khung, ghép gam theo đối tượng — file: app/demo_v2.py, tests/test_demo_v2.py — AC: AC1–AC6 — xong khi: hai ổ vẫn tách riêng, ảnh chỉ dụng cụ trả rỗng, số phần không vượt 50.
- [ ] P5 [AI] Nạp mô hình một lần, xác thực phiên bản và cấu hình, tái dùng kiểm URL, giới hạn tải và normalized_bbox — file: app/main.py, tests/test_predict_contract.py — AC: AC1–AC6 — xong khi: chạy được cả v1 và v2 bằng fixture, sai hash không khởi động v2, upload cũ không đổi.
- [ ] P6 [backend] Bổ sung kiểm tra v2 ở saveAiResults và trả khung trong response, giữ kiểm chủ phiên trên từng request — file: ba file Java chính và hai unit test ở §3 — AC: AC1–AC6 — xong khi: GET và PATCH trả khung đúng ID, không lộ phiên người khác, lỗi một phần không lưu dở.
- [ ] P7 [frontend] Dùng ảnh theo đúng tỷ lệ tự nhiên trong vùng chứa tương đối, lớp phủ theo % và số khớp dòng theo item.id. Hiện tên Việt an toàn với nhãn chưa map, yêu cầu chọn món, giữ sửa gam và bỏ chọn từng phần — file: recognition.js, recognition.css, mvp-integration.test.cjs — AC: AC2, AC3, AC5, AC6 — xong khi: khung không lệch khi đổi kích thước, thiếu khung vẫn xem được, không lấy tên hiển thị làm foodId.
- [ ] P8 [Database] Kiểm staging theo §6, chạy thử giao dịch ánh xạ và kiểm quyền trên hai tài khoản — file: Database/catalog/ai-demo-20.sql, RecognitionDemoIntegrationTest.java — AC: AC1, AC2, AC5, AC6 — xong khi: mapping đúng, chạy lại an toàn, xung đột không ghi một phần, v1 giữ nguyên, kiểm nhật ký và audit đạt.

- [ ] P10 [phạm vi] Tách phần ứng dụng khỏi thay đổi sẵn có theo §7. Kiểm máy mới có thể cài theo README và chạy một bộ dịch vụ — file: README.md, ba tệp .bat, tools/launcher ở §3 — AC: AC1, AC3, AC6 — xong khi: chỉ frontend 5500, đúng Spring, AI 8000 và đúng phiên bản. Dừng và mở lại không ảnh hưởng tiến trình khác.
- [ ] P11 [AI] Tái hiện lỗi ảnh phở đơn đúng nhưng ảnh ghép sai, kiểm bất đồng tại từng vùng. Kiểm hai phần trùng nhãn và hai món khác nhau, giữ bánh căn khi bộ phụ chỉ biết bánh khọt — file: nhóm scanner_v31 ở §3, main.py, demo_v2.py, requirements.txt, .gitignore, test_demo_v2.py, test_predict_contract.py — AC: AC1–AC4, AC6 — xong khi: không dùng bằng chứng từ vùng kề, nhiều nhất một lần gọi bổ sung toàn ảnh, không cấp gam cho tranh.
- [ ] P12 [Spring] Đối chiếu mapping V3.1, kiểm tính tương thích với 02 theo Q2 và giữ trạng thái chưa chọn khi không có mã chính xác — file: RecognitionResultIngestionService.java và test tương ứng — AC: AC1–AC3, AC5–AC6 — xong khi: không gán biến thể cho nhãn chung, không lưu nhãn chưa xác nhận hoặc món chưa công bố.
- [ ] P13 [nhật ký] Tái hiện lỗi tỷ lệ 0,000 trên 0,01 g, kiểm cả tạo và sửa — file: NutritionCalculator.java, FoodDiaryService.java, NutritionCalculatorTest.java — AC: AC4–AC5 — xong khi: giữ 0,01 g, từ chối 0 g, tỷ lệ quá nhỏ là null, xem lại sau chỉnh sửa vẫn đúng.
- [ ] P14 [frontend] Tái hiện lỗi sửa rồi đóng, preview cũ, làm tròn và xác nhận dở khi món sau sai. Kiểm đồng bộ, chặn nhập sai trước PATCH, giữ món trùng tên khi đổi hoặc bỏ một dòng — file: recognition-flow.js, events.js, dashboard.js, dialogs.js, recognition.js và hai test Node ở §3 — AC: AC2–AC3, AC5 — xong khi: hai ID độc lập, đóng bằng Hủy hoặc Escape giữ cùng giá trị, lưu lặp không nhân bữa.
- [ ] P15 [tích hợp] Chuyển các ca thực tế có thể lặp lại từ thử nghiệm cục bộ sang bộ E2E. Kiểm I4–I5, đủ testcases.json, sổ Excel và log đã lọc — file: phase11-real-services.cjs, RecognitionDemoIntegrationTest.java, docs/QA/Test_Cases.xlsx — AC: AC1–AC6 — xong khi: có bằng chứng theo từng AC, các mục chưa có dữ liệu được ghi chưa kiểm, chưa đề nghị merge khi còn thiếu.

### 4a. P1 thuộc giai đoạn test

Sau khi checkpoint implement đạt, wf_tester sửa `frontend/tests/phase11-real-services.cjs` và ghi bằng chứng P1 vào 05, kèm testcases.json và sổ Excel. Truy vết AC1–AC6, I1–I2, [lỗi đã tái hiện](evidence/implement-auto-r1-P1.log). Giữ ca phở v1 và luồng V3.1. Không đòi bộ ảnh thật để chạy các ca kiểm thuật toán sau.

1. Kiểm toàn bộ danh sách trước lần tải ảnh đầu tiên. Từ chối nếu thiếu nhóm, biến thể, ảnh che nhân, ảnh chỉ có dụng cụ, số mâm hoặc số phần cân và vật chuẩn yêu cầu ở I1. Chặn trùng mã lần bày, trùng ảnh, nhãn hoặc khung sai, tệp ngoài thư mục. Với bộ có đủ 10 mâm nhưng thiếu ảnh đơn hoặc biến thể, khẳng định số yêu cầu tải ảnh và quét đều bằng 0.
2. Dùng bộ dữ liệu tổng hợp đủ số lượng để kiểm đường hợp lệ. Ghép một đối một theo đúng nhãn và IoU ≥ 0,5 trước, sau đó dùng khung còn lại có IoU đạt để nhận diện nhầm nhãn. Báo riêng nhầm, thiếu, dư, từng phần sai gam và tỷ lệ theo món, dụng cụ. Không đếm một khung hai lần. Kiểm hai phần trùng tên, IoU đúng 0,5 và dưới ngưỡng, sai số đúng 25% và trên ngưỡng, NULL và bỏ sót. Ghi rõ các ca giả lập không đóng góp vào điểm model.
3. Dùng Playwright kiểm phiên v1 thiếu cả bốn tọa độ vẫn hiện đúng tên, cho nhập gam và không vẽ khung giả. Tách fixture giao diện khỏi luồng dịch vụ thật. Giữ I2–I5 và chạy lại hồi quy P8 theo §6. P1 chỉ đạt khi có bằng chứng cho cả ba nhóm. Đưa lỗi chưa sửa vào 05 và Bug Report.

### 4b. Bàn giao task tiếp theo `ai-demo-20-acceptance`

Task này chờ dữ liệu ngoài Git. Các mã dưới đây được giữ để truy vết từ 01 §7, 02 và 05. Giữ Pending cho TC-SCAN31-10 đến 13 và TC-GRAM31-09 cho đến khi có số đo thật. Giữ các ngưỡng I1 tại §5 làm điều kiện nghiệm thu. Người phụ trách dữ liệu chuẩn bị ảnh, nhãn và số đo theo §1. Nhóm AI hiệu chỉnh, QA chạy đối chứng và lưu kết quả độc lập.

- **P2 · AC1–AC3, AC6.** Khóa tập độc lập trước khi chọn tham số. Kiểm quyền sử dụng, tách theo lần bày giữa train, validation, hiệu chỉnh và nghiệm thu. Lưu manifest, hash ảnh, nhãn và phiên bản model. So sánh v1 với ứng viên v2 trên cùng tập. Nếu huấn luyện thêm, chọn trọng số theo validation, giữ nguyên best.pt.
- **P3 · AC4–AC5.** Đo đĩa, đũa và muỗng theo cm, ghi khối lượng cả bì, bì và sau trừ bì. Tách các mẫu dùng để tính hệ số khỏi tối thiểu 60 phần kiểm định. Chạy hiệu chỉnh lặp lại, xác minh kết quả và hash model trước khi tạo `foodai-ai-service/models/demo-v2.json`. Không dùng số mặc định thay số đo.
- **P9 · AC1–AC6.** Sau P2, P3 và kiểm mapping, bật v2 trên staging đã xác minh, chạy hai phần I1 qua Spring với isMocked=false và kiểm lại I2–I5, kể cả quay lại v1. Báo cáo theo từng ảnh và từng phần. Giữ mốc 8/10 mâm của AC3, báo thêm mục tiêu 9/10. Chỉ đề nghị phát hành v2 khi đủ ngưỡng và không có lỗi chặn.

Bằng chứng đầu vào hiện tại nằm ở [kiểm kê dữ liệu](evidence/implement-auto-r1-data.log). Việc bàn giao không tạo phê duyệt hoặc kết quả đạt cho task sau.

## 5. Test

### Unit

| Test dự kiến | AC và biên | Nơi chứa |
|---|---|---|
| U1 test_food_instances | AC1–3, AC6. Hai phần cùng nhãn, một ổ hai nhãn, nhân khuất, chỉ dụng cụ, 0/50/51 phần, xoay EXIF | tests/test_demo_v2.py |
| U2 test_calibration_and_grams | AC4–5. Ba dụng cụ, tỷ lệ mâu thuẫn, cắt biên, đổi độ phân giải, mẫu thiếu, gam 0, NaN, vượt miền, hai phần khác gam, split trùng | tests/test_demo_v2.py |
| U3 test_predict_versions | AC1–6. Mock tải ảnh và mô hình, đúng phiên bản, sai hash/lớp, URL sai, ảnh rỗng/quá lớn, lỗi tải, khung sát mép, v1 thiếu gam | tests/test_predict_contract.py |
| U4 validatesV2Detections, reviewKeepsOwnerAndBoxes | AC1–3, AC5–6. Đủ/thiếu bộ, thừa số lẻ, vượt biên, nhãn dụng cụ, nhãn chưa map, giữ v1, sai chủ, item sai phiên, review hai lần | RecognitionResultIngestionServiceTest.java, OwnershipTest.java |
| U5 rendersIndependentItems | AC2–3, AC5–6. Không khung, tên chứa HTML, thứ tự ID thay đổi, null, sửa gam, từ chối hoặc bỏ chọn, gửi lại 409 | frontend/tests/mvp-integration.test.cjs |
| U6 scannerConflicts | AC1–3, AC6. Một, hai hoặc không vùng được xác nhận, nhãn ngoài từ vựng, thiếu mô hình phụ, ảnh trống và tranh 2D | foodai-ai-service/tests/test_demo_v2.py, test_predict_contract.py |
| U7 launcherAndMappings | AC1–3, AC5–6. Cổng rảnh, 8080 bận, cả hai bận, PID đổi, sai phiên bản, mapping riêng và thiếu mapping | tools/launcher/Test-Launcher.ps1, RecognitionResultIngestionServiceTest.java |
| U8 servingRatio | AC4–AC5. 0,01 g, điểm làm tròn 0,11 g trên 220 g, lượng 0, thiếu chuẩn, sửa dựa trên dữ liệu lịch sử | NutritionCalculatorTest.java, kiểm thêm đường cập nhật ở I5 |
| U9 mealPreflight | AC3, AC5. Hai phần trùng tên, kcal riêng, 0,001 và 145,678 g bị chặn, nhập dở, bỏ chọn, null hợp lệ, thử lại sau xác nhận | frontend/tests/mvp-integration.test.cjs, frontend/tests/catalog-nutrition.test.cjs |

Chạy python -m unittest discover -s tests trong venv AI, npm test trong frontend, node --check frontend/tests/phase11-real-services.cjs từ gốc. Trong backend chạy bộ Maven mock theo AGENTS.md gồm OwnershipTest, SecurityConfigTest, JwtTokenServiceTest, AiCallbackTest, RecognitionResultIngestionServiceTest, CatalogNutritionDecouplingTest và MvpHttpContractTest, thêm HealthDataAccessGuardTest và HealthDataAccessRegistrationTest.

### Tích hợp

| Test dự kiến | AC / kịch bản chất lượng | Nơi chứa và tiêu chí |
|---|---|---|
| I1 demo20RealImages (§4b) | AC1–4, AC6 | frontend/tests/phase11-real-services.cjs, npm run test:e2e với bộ ảnh v2 riêng. Từ dự đoán và khung thật tìm ghép một-một nhiều cặp nhất đúng nhãn và IoU ≥ 0,5. Báo riêng số dư/thiếu. Mỗi nhóm ≥4/5 ảnh đơn đúng duy nhất. Mỗi biến thể ≥4/5 ảnh rõ, kiểm thêm nhân khuất. Ít nhất 8/10 mâm 3–5 phần đúng toàn bộ, có trùng loại và hai biến thể. Chỉ dụng cụ phải rỗng |
| I1 weighedPortions (§4b) | AC4 | Cùng file. ≥3 phần cân độc lập mỗi nhóm, có cả ba dụng cụ và mâm nhiều món. Từng phần phải đúng món và abs(dự đoán − gam thật)/gam thật ≤ 0,25. Thiếu, null, sai nhãn đều trượt. Tổng đạt ≥80%, báo theo dụng cụ, món và tỷ lệ có ước lượng |
| I2 reviewTray | AC2–3, AC5–6 | Cùng file. Kiểm thủ công ảnh dọc/ngang và mobile/desktop. Sửa tên, gam, bỏ một phần, không chuẩn cho nhập tay, phiên cũ thiếu khung. GET trước và sau PATCH giữ khung, chưa lưu thì không có meal, sau lưu chỉ còn đúng ID đã chọn, dinh dưỡng thiếu vẫn NULL |
| I3 sessionIsolationAndPersistence | AC1, AC3, AC5–6 | backend/src/test/java/com/foodai/backend/RecognitionDemoIntegrationTest.java. Kiểm mapping §6 và DB sau giao dịch, owner thành công, thiếu token 401, tài khoản không hoạt động ở CurrentFoodUser 403, khác chủ/khác phiên 404, sai dữ liệu 400, lặp 409. Kiểm tách quyền từng request, không rò ảnh/khung. Nhật ký qua guard có audit cho phép/từ chối, lỗi ghi audit chặn trả dữ liệu. Chạy Maven -Dtest=RecognitionDemoIntegrationTest test trên staging đã xác minh |
| I4 scannerThroughLauncher | AC1–3, AC5–6 | frontend/tests/phase11-real-services.cjs. Khởi động bằng START_FOODAI.bat, đăng nhập QA, ảnh phở đơn, ghép đôi và ghép bánh xèo, mâm thật, ảnh không món, tranh. Kiểm Cloudinary HTTPS, isMocked=false, V3.1, số khung, tên và ID. Thử khởi động v1 độc lập. Đo thời gian tải, quét riêng. |
| I5 savedRowsAndOwnership | AC3–6 | frontend/tests/phase11-real-services.cjs và RecognitionDemoIntegrationTest.java. Kiểm trước lưu không ghi, nhấp lặp, đóng rồi mở lại, sai món thứ hai không gửi PATCH, đổi món giữ gam, bỏ chọn, hai ngày, null, 0,01 g, chỉnh lượng sau lưu. Đăng nhập lại, so từng ID và tên giữa UI, API ngày, lịch sử và SQL chỉ đọc. Kiểm tài khoản thứ hai bị từ chối, consent và audit ở từng request, mất khả năng ghi audit phải chặn trả dữ liệu. |

### Thao tác nghiệm thu

Không dùng ảnh đã train hoặc hiệu chỉnh làm bằng chứng đạt. Kiểm danh sách ảnh, phiên bản, hash, trạng thái isMocked=false và dữ liệu cân trước chấm. Giữ log đã loại token, URL và dữ liệu riêng trong evidence của giai đoạn tương ứng. Dữ liệu thiếu ghi chưa kiểm, không tính là đạt.

## 5b. Lệnh kiểm tự động

Chạy checkpoint từ gốc checkout chứa mã cần kiểm tra. Dùng Python hệ thống có openpyxl để gọi checkpoint.py, đặt thư mục Scripts của venv AI lên đầu PATH để lệnh python nạp đúng thư viện. Cần JDK 21, kho Maven offline đã nạp, npm ci theo README, Git LFS và origin/main. Dùng công cụ .agents của dự án tại checkout được kiểm tra. Không chép khóa, thông tin đăng nhập hoặc đường dẫn riêng vào lệnh.

```automation-checks
{
  "implement": [
    {"argv":["git","diff","--check","origin/main","--","Database/catalog/ai-demo-20.sql","foodai-ai-service","backend/src","frontend/tests","tools/launcher","docs/mvp/AI-CONTRACT.md","work/{task}"]},
    {"argv":["node","--check","frontend/tests/phase11-real-services.cjs"]},
    {"argv":["powershell.exe","-NoProfile","-NonInteractive","-File","tools/launcher/Test-Launcher.ps1"]},
    {"argv":["python","-m","unittest","discover","-v","-s","tests"],"cwd":"foodai-ai-service"},
    {"argv":["python","-c","from pathlib import Path; import sys,json,re,hashlib; sys.path.insert(0,'foodai-ai-service'); from app.demo_v2 import FOODS,CLASSES; names=[r['label'] for r in json.loads(Path('Database/catalog/catalog-input.pending.json').read_text(encoding='utf-8-sig'))]; sql=Path('Database/catalog/ai-demo-20.sql').read_text(encoding='utf8'); labels=re.findall(r\"^\\s*\\('([a-z_]+)',\",sql,re.M); sha=hashlib.sha256(Path('foodai-ai-service/models/best.pt').read_bytes()).hexdigest(); sys.exit(0 if sha=='5797fa2d2d35d6bab0f7d424e0c0435c0d1318a666339685d3d452506cbe1eb7' and len(names)==20 and list(CLASSES)==names+['banh_mi_thit','banh_mi_khong','plate','chopstick','spoon'] and labels==list(FOODS) and \"('banh_mi', NULL)\" in sql else 'Check best.pt, catalog order, SQL labels and generic bread')"]},
    {"argv":["npm.cmd","test"],"cwd":"frontend"},
    {"argv":["cmd.exe","/d","/c","mvnw.cmd","-o","-Dtest=NutritionCalculatorTest,FoodDiaryServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,RecognitionResultIngestionServiceTest,JwtTokenServiceTest,SecurityConfigTest,MvpHttpContractTest,HealthDataAccessGuardTest,HealthDataAccessRegistrationTest","test"],"cwd":"backend","timeout_seconds":900}
  ],
  "test": [
    {"argv":["git","diff","--check","origin/main","--","Database/catalog/ai-demo-20.sql","foodai-ai-service","backend/src","frontend/tests","tools/launcher","docs/mvp/AI-CONTRACT.md","work/{task}"]},
    {"argv":["node","--check","frontend/tests/phase11-real-services.cjs"]},
    {"argv":["powershell.exe","-NoProfile","-NonInteractive","-File","tools/launcher/Test-Launcher.ps1"]},
    {"argv":["python","-m","unittest","discover","-v","-s","tests"],"cwd":"foodai-ai-service"},
    {"argv":["python","-c","from pathlib import Path; import sys,json,re,hashlib; sys.path.insert(0,'foodai-ai-service'); from app.demo_v2 import FOODS,CLASSES; names=[r['label'] for r in json.loads(Path('Database/catalog/catalog-input.pending.json').read_text(encoding='utf-8-sig'))]; sql=Path('Database/catalog/ai-demo-20.sql').read_text(encoding='utf8'); labels=re.findall(r\"^\\s*\\('([a-z_]+)',\",sql,re.M); sha=hashlib.sha256(Path('foodai-ai-service/models/best.pt').read_bytes()).hexdigest(); sys.exit(0 if sha=='5797fa2d2d35d6bab0f7d424e0c0435c0d1318a666339685d3d452506cbe1eb7' and len(names)==20 and list(CLASSES)==names+['banh_mi_thit','banh_mi_khong','plate','chopstick','spoon'] and labels==list(FOODS) and \"('banh_mi', NULL)\" in sql else 'Check best.pt, catalog order, SQL labels and generic bread')"]},
    {"argv":["npm.cmd","test"],"cwd":"frontend"},
    {"argv":["cmd.exe","/d","/c","mvnw.cmd","-o","-Dtest=NutritionCalculatorTest,FoodDiaryServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,RecognitionResultIngestionServiceTest,JwtTokenServiceTest,SecurityConfigTest,MvpHttpContractTest,HealthDataAccessGuardTest,HealthDataAccessRegistrationTest","test"],"cwd":"backend","timeout_seconds":900},
    {"argv":["{python}",".agents/scripts/testcase_xlsx.py","validate","{task}"]}
  ]
}
```

Các lệnh tự kết thúc và không cho phép bỏ qua bài kiểm tra. npm test đã gồm Database/tests/bootstrap-schema.test.cjs. Kiểm tra tĩnh SQL đối chiếu nhãn với catalog và giữ bánh mì chung chưa ánh xạ. Chạy lại bộ kiểm tra sau khi bổ sung test tích hợp, Maven biên dịch cả lớp test mới. Kiểm tra Excel ở giai đoạn test chỉ xác minh spec. Kết quả lệnh không thay thế việc dựng, gộp và đọc lại sổ.

Checkpoint kiểm bảng 04 theo §4. P1 ở §4a do wf_tester thực hiện và báo cáo tại 05. I2–I5 và thử giao dịch P8 vẫn bắt buộc trên môi trường đáp ứng §6. Hai phép đo I1 bằng ảnh thật chuyển sang §4b. Giữ opt-in, lọc log và không gọi dịch vụ thật hoặc ghi DB từ khối tự động. Khi có lỗi sản phẩm trong 05, quay lại implement theo wf-auto. Các lỗi cũ chưa xác minh nguyên nhân phải được ghi rõ khi review.

## 6. Migration

Không đổi schema MySQL, kiểu, khóa, index, enum, grant hay ERD. Không sửa migration cũ, không reset staging. Chỉ thêm script dữ liệu chạy chủ động. Tra cứu hiện tại dùng uq_model_class_version_label và FK foods. Không thêm truy vấn theo từng khung ở response.

Vòng sửa P8 theo BUG-DIARY31-15 trong [báo cáo lần trước](05-test-report.md). Trước khi tham chiếu cột của _phase1_scope, kiểm tra cấu trúc thực tế. Với bảng chỉ chứa owner, vẫn bắt buộc đối chiếu độc lập DATABASE(), @@port, @@hostname và @@server_uuid với cấu hình đã xác minh, kiểm đúng một dòng owner. Với fixture đủ cột, kiểm thêm hostname và server_uuid đã lưu. Không hạ điều kiện khi có cột nhưng giá trị sai. Nếu thiếu thông tin, cấu trúc lạ hoặc định danh không khớp, dừng trước khi ghi và báo rõ nguyên nhân. Không tự thêm cột hay cài thủ tục. I3 cần thử cả hai cấu trúc, sai từng trường định danh và đối chiếu dữ liệu trước/sau trên môi trường cô lập. Không bỏ qua lỗi SQL, đổi kết quả mong đợi hay cấp quyền ghi cho checkpoint.

1. Trước mọi ghi hoặc E2E, đối chiếu Database/README.md và docs/mvp/E2E.md. Kiểm URL đúng 127.0.0.1:3306/foodai_staging, DATABASE(), @@hostname, @@port, @@server_uuid, owner từ _phase1_scope và cấu hình opt-in. Không khớp thì dừng ghi. Chỉ staging mới được cấp riêng mới dùng baseline FoodAI_Consolidated_Database.sql theo quy trình dự án.
2. Đối chiếu đủ 22 nhãn đầu ra với catalog_key và nghĩa thực tế. Lập danh sách ánh xạ rõ ràng, không sao chép v1 theo ID. Không dùng fixture QA làm định nghĩa món thật. Hai biến thể cần hai món PUBLISHED riêng. Nếu thiếu, ghi danh sách thiếu, giữ chưa map và cho chọn thủ công. Không tự xuất bản hoặc tạo số dinh dưỡng. Kiểm khả năng chọn đúng từng biến thể trước demo.
3. Một transaction chỉ thêm cặp v2 đã xác minh. Nếu đã giống thì bỏ qua, trùng khác food_id thì hủy giao dịch. Kiểm lại toàn bộ trước commit, lưu danh sách cặp vừa tạo. Thử rollback trước, chạy lại kiểm không nhân đôi và thử xung đột trên DB cô lập. Khi hoàn tác ưu tiên chuyển về v1, chỉ gỡ cặp do đợt này tạo khi chưa dùng và giá trị còn khớp, không xóa món hay phiên.

## 7. Nhánh git

| Repo | Nhánh |
|---|---|
| foodAI, không có submodule mã nguồn | feat/ai-demo-20 từ sungduyanh, giữ nguyên mọi thay đổi riêng |

Đích PR dự kiến là main. Trước khi commit code, so sánh cả phần đã commit từ merge-base với origin/main và phần chưa commit. Nhánh có commit d0d67e8 thêm bảy tệp docs/dossier từ trước task. Nếu vẫn có trong diff, dùng nhánh PR sạch từ main và chuyển riêng thay đổi của task qua checkout tách biệt theo wf-git, không viết lại lịch sử hoặc xóa thay đổi gốc. Kiểm tên nhánh phù hợp với gate trước khi dùng commit.py. Tách từng đoạn nhận diện khỏi phần đăng nhập ở frontend/js/events.js trong bản sạch vì commit.py chọn cả tệp. So sánh diff cuối, chạy lại test trên bản tách và giữ PR nháp cho đến khi review đạt. Không đưa .agents/skills, cấu hình máy, ảnh riêng hoặc tài khoản QA vào PR.

Các tệp thử trong work/ai-demo-20/scanner và scanner-v3 nằm trong thư mục artifact được commit.py thu tự động. Kiểm khả năng tái hiện, đường dẫn máy, quyền dùng dữ liệu và loại bí mật trước khi push. Dịch vụ bản chính không được import từ hai thư mục này.

## 8. Rủi ro

- Tập nhỏ và góc chụp khác nhau dễ cho kết quả thiếu ổn định. Báo tử số/mẫu số theo nhóm, giữ bộ đánh giá riêng, không suy rộng sang dụng cụ khác.
- Phân đoạn tốn thời gian và bộ nhớ. So thời gian từ tạo phiên tới COMPLETED trên máy demo với timeout hiện có, đo riêng lúc khởi động và các lượt sau. Nếu quá hạn, tối ưu kích thước trên validation và đo lại trước phát hành.
- Chưa có dữ liệu thật để cam kết đạt ngưỡng. Giữ v1 sẵn sàng nếu thiếu model, hiệu chỉnh hoặc catalog. Không phát hành trọng số khi chưa rõ quyền dùng dữ liệu.

## 9. Câu hỏi mở

Q2 [chặn phê duyệt mở rộng nghiệp vụ] 01 §2 loại món ngoài danh sách và 02 mô tả bộ nhãn v2. Phiên bản V3.1 trên máy demo có thể trả nhãn ngoài 20 nhóm, tranh 2D và dùng lại mapping phiên bản cũ. Giữ ngưỡng AC1–AC6 hiện hành. Đề xuất mở lại 01 và 02 nếu đưa các hành vi mở rộng này vào tiêu chí chính thức của cùng PR. Nếu giữ nguyên 01–02, giới hạn bản phát hành theo đúng phạm vi đã duyệt, tách phần mở rộng cần hợp đồng mới. Không sửa ngầm hai đầu vào bằng kế hoạch này.

Q1 [chặn huấn luyện và nghiệm thu thực, không chặn code độc lập] Nhóm có sẵn thư mục ảnh, nhãn, kích thước dụng cụ và bảng cân ở đâu? Mặc định chuẩn bị mới ngoài Git theo §1. Nếu có dữ liệu cũ thì kiểm quyền, trùng mẫu và tái sử dụng.

## 10. Phát sinh

- Đã tái hiện lỗi phân xử nhãn trên ảnh ghép. Cần ảnh độc lập để kiểm trên mâm thực. Tên catalog_key chứa v2 không chứng minh có mapping model v2. Kiểm hai khái niệm riêng tại P8.
- Theo hợp đồng giữ truy cập chủ phiên hiện có. Guard và audit sức khỏe áp dụng cho luồng nhật ký đang đăng ký. Không thêm chia sẻ người thân, patient_id hoặc route mới. Không tuyên bố phiên nhận diện có audit sức khỏe. Nếu mở rộng guard cho nhận diện và thêm lỗi 503 cần xem lại hợp đồng trước.
- Kế hoạch lần đầu có 20 đường dẫn, 9 bước. [Báo cáo phạm vi lần triển khai trước](evidence/implement-live31-scope.log) liệt kê 108 tệp phát sinh. Bổ sung đúng 26 tệp ứng dụng, không hợp thức hóa 82 tệp cài kỹ năng. Tách các thay đổi riêng theo §7. Kiểm plan chỉ xét thay đổi từ mốc mở lại. Review kiểm toàn bộ nhánh.
- Đã có [kết quả đối chiếu cục bộ](evidence/implement-live31-comparison.log) cho 19 dòng nhật ký, gồm 18 giá trị gam nhập tay và một giá trị trống. Chưa phải bằng chứng AC4. Chưa có đủ cân mẫu, bộ nghiệm thu độc lập và demo-v2.json.
- Từ [phạm vi trước](evidence/plan-reopen-check.log), chuyển duy nhất demo-v2.json sang §4b. Còn 45 đường dẫn, 11 bước triển khai và P1 ở test. RecognitionDemoIntegrationTest.java đã có từ c93b9c7. Giữ các ca đang có, bổ sung hồi quy P8 ở giai đoạn test và báo riêng lỗi fixture Phase1, khóa Profile và DATA-06. Không sửa ngoài bảng phạm vi.
- Đã thử 8 lệnh khác nhau của §5b trên nhánh tách, mỗi lệnh chung chỉ thử một lần. [Diff](evidence/plan-auto-1.log), [cú pháp Node](evidence/plan-auto-2.log), [launcher](evidence/plan-auto-3.log), [AI 17/17](evidence/plan-auto-4.log), [hash và nhãn SQL](evidence/plan-auto-5.log), [frontend 260/260](evidence/plan-auto-6.log), [Spring 65/65](evidence/plan-auto-7.log), [spec Excel](evidence/plan-auto-8.log). Lần đầu gọi trực tiếp Maven gặp [WinError 2](evidence/plan-auto-maven-initial.log), đã chạy lại qua cmd.exe trong backend. Spec hiện có 31 đạt, 1 lỗi, 5 chờ. Các kết quả này chỉ xác minh lệnh chạy được trước khi duyệt. Chưa chạy checkpoint verify hoặc ghi DB trong vòng plan này.
- [Kiểm cấu hình và phạm vi mới](evidence/plan-split-config.log), [kiểm scope](evidence/plan-split-scope.log). Lệnh §5b giữ nguyên từ bản đã chạy thử.

## Bước tiếp theo

- Người duyệt đọc §4–§6, chạy `python .agents/scripts/gate.py approve ai-demo-20 plan`. Sau khi duyệt thành công, chạy `python .agents/scripts/checkpoint.py reset ai-demo-20` vì vòng sửa cũ dựa trên plan trước khi tách. Không reset DB.
- Coordinator đồng bộ thiết kế đã duyệt, chạy `python .agents/scripts/checkpoint.py next ai-demo-20`. Theo DISPATCH, wf_coder đối chiếu lại 11 bước với bằng chứng hiện có, giữ bản sửa SQL P8 chưa commit, cập nhật 04 và xác minh trước khi commit implement. Sau đó wf_tester xử lý P1, kiểm lại I2–I5 và cập nhật 05 cùng Excel. Các giới hạn Q2 vẫn áp dụng.
- Khi đủ điều kiện, giao wf_tester chạy lại bộ test, coordinator kiểm kết quả từng bước và tự review theo wf-auto. Thực hiện thêm review độc lập theo yêu cầu trước PR. Tối đa hai vòng sửa tự động. Chỉ mở PR sau khi kiểm tra đạt và người duyệt xác nhận 04, 05, 06.
- Cập nhật 17/12/2026, Codex.
