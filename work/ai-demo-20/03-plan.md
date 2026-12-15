---
task: ai-demo-20
stage: plan
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-15 19:44 +0700
content_hash: sha256:7537a6ede4cd00c9
inputs:
  01-requirement.md: sha256:83483853da8ad928
  02-contract.md: sha256:234f16d06b11bc2c
---

# ai-demo-20 · Kế hoạch triển khai

## 1. Giải pháp

Giữ nguyên luồng frontend → Spring → Cloudinary HTTPS → FastAPI → Spring → người dùng xác nhận. Giữ mặc định v1, giữ nguyên best.pt và đường upload trực tiếp. Mở v2 cho POST /predict bằng FOODAI_MODEL_VERSION sau khi có mô hình, hiệu chỉnh và ánh xạ đã kiểm. Dùng lại Ultralytics, Pillow, NumPy đi kèm môi trường YOLO, FastAPI, JPA và Playwright. Không thêm dịch vụ, API hoặc dependency mới.

### Dữ liệu và mô hình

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
| work/ai-demo-20/01-requirement.md §5–9, 02-contract.md §2–8 | Đã duyệt, manual. Dùng tên nhãn mặc định của Q1, kiểm AC1–AC6 |
| docs/mvp/AI-CONTRACT.md:3–9 và Demo 20 món §1–4 | Baseline MVP v1 đang dùng, v2 là hợp đồng đích đã duyệt, chưa triển khai |
| foodai-ai-service/app/main.py:25–32,104,133–211, model_loader.py:9–26, predictor.py:6–55, bbox.py:1–20, schemas.py:25–42 | Hai đường gọi predict_food. Tách v2 tại lifespan và predict_from_url, giữ hàm v1. Có sẵn quy tắc làm tròn khung |
| foodai-ai-service/requirements.txt, README.md:8, tests/test_predict_contract.py:20–38, .gitattributes | YOLO đã cài theo requirements, test hiện mock v1. Git LFS cho pt. Git chỉ có best.pt, chưa thấy dữ liệu train hoặc trọng số phân đoạn |
| Database/README.md, Database/FoodAI_Consolidated_Database.sql:214–222, fixtures/staging-e2e.fixture.sql:21–32, catalog/catalog-input.pending.json, data/product-readiness-01/foods-vietnamese-catalog.sql:3–14, tools/data06_catalog.py:47–105 | Có khóa duy nhất phiên bản + nhãn. Fixture QA chỉ có v1, công cụ DATA-06 quản lý nguyên liệu. Bánh mì trong catalog sản phẩm mô tả có nhân |
| backend/.../service/RecognitionService.java:146–193,260–359, RecognitionResultIngestionService.java:42–160, dto/response/RecognitionResponse.java:8–24 | get và confirm dùng chung response, create trả danh sách rỗng. saveAiResults dùng ở processSession và AiRecognitionResultsController. Có sẵn kiểm khung, lưu gam và tra mapping. Thiếu khung trong DTO và chưa bắt buộc khung v2 |
| backend/.../service/CurrentFoodUser.java, auth/SecurityConfig.java:88–113, security/HealthDataAccessConfiguration.java, HealthDataAccessGuard.java | Chủ phiên qua Principal và findByIdAndUserId. Guard sức khỏe hiện bảo vệ nhật ký, không liệt kê RecognitionController |
| frontend/js/router.js:21, js/pages/recognition.js:59–86, js/core/catalog.js:61–63, js/core/recognition-flow.js:44–63, js/events.js:640–684, css/pages/recognition.css:61–65, css/responsive.css:65,107 | Có sửa gam và lưu theo ID. Khối ảnh có giới hạn chiều cao, cần khung bám đúng vùng ảnh. Không cần sửa events.js hay responsive.css đang có thay đổi riêng |
| frontend/package.json, tests/mvp-integration.test.cjs:10–57, tests/phase11-real-services.cjs:75–99, docs/mvp/E2E.md:7–32, backend/.../service/RecognitionResultIngestionServiceTest.java:32–145 | Có kiểm tra mất phản hồi, E2E hiện giả định một món, test khung cũ và danh sách rỗng. Giữ các ca này |

Đã tra callers và tests bằng codegraph.py cho lifespan, predict_from_url, RecognitionService.response, RecognitionResultIngestionService.saveAiResults và recognitionView (evidence/plan-*-callers.log và plan-*-tests.log). Đối chiếu thêm bằng rg cho router, handler FastAPI và các lời gọi gián tiếp.

### Quyết định nghiệp vụ áp dụng

| Nguồn và trạng thái | Quy tắc | AC | Bước | Test |
|---|---|---|---|---|
| MVP v1 dòng 3–7 đang áp dụng, v2 §1–2 đã duyệt | HTTPS, đúng phiên bản, khung theo tâm, từ chối biên sai, cho phép phiên cũ | AC1, AC3, AC6 | P1, P4, P6, P7 | U1, U3, U4, I1, I3 |
| MVP dòng 7 và v2 §1 đã duyệt | Không tự gán công thức, chỉ dùng mapping đã công bố, không trùng khung cha | AC2 | P2, P4, P8 | U1, U4, I1, I2 |
| v2 §1–3 đã duyệt | Gam riêng, thiếu căn cứ trả null, dụng cụ không phải món | AC3, AC4, AC5 | P3–P7 | U2, U3, U5, I1, I2 |
| MVP dòng 9, v2 §3–4 đã duyệt | Chỉ chủ phiên, xác nhận trước khi lưu, giữ NULL, xử lý gửi lại | AC5, AC6 | P6–P9 | U4, U5, I2, I3 |

## 3. File sẽ thay đổi (ranh giới phạm vi)

| Đường dẫn | Thêm / sửa / xóa | Mục đích |
|---|---|---|
| foodai-ai-service/README.md | Sửa | Quy trình thu mẫu, lệnh train, cấu hình, kiểm hash và quay lại v1 |
| foodai-ai-service/app/main.py | Sửa | Chọn v2 khi khởi động, gọi đúng luồng /predict |
| foodai-ai-service/app/demo_v2.py | Thêm | Luồng mặt nạ, lọc trùng và tính gam mà predictor v1 chỉ dùng khung chưa có |
| foodai-ai-service/tools/calibrate.py | Thêm | Tạo hệ số từ số cân bằng cùng phép đo khi suy luận, chưa có công cụ trong repo |
| foodai-ai-service/models/demo-v2.pt | Thêm | Trọng số phân đoạn thật qua LFS, best.pt chỉ phát hiện 20 lớp |
| foodai-ai-service/models/demo-v2.json | Thêm | Lưu thông số đã đo gắn với trọng số, không có giá trị giả định |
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

## 4. Checklist

- [ ] P1 [frontend] Thêm chế độ đánh giá theo danh sách ảnh ngoài Git vào E2E, tách khỏi ca phở v1 — file: frontend/tests/phase11-real-services.cjs — AC: AC1–AC6 — xong khi: báo riêng khung thiếu, nhầm, dư, sai gam, ghi nhận v1 thiếu khung ở client và chặn tập ảnh thiếu ca.
- [ ] P2 [AI] Chốt dữ liệu, đối chiếu LFS và thứ tự 20 lớp, huấn luyện phân đoạn, xuất trọng số tốt nhất theo validation — file: foodai-ai-service/README.md, models/demo-v2.pt — AC: AC1, AC2, AC3, AC6 — xong khi: tải được 25 lớp đúng thứ tự, tập nghiệm thu tách biệt và hash v1 giữ nguyên.
- [ ] P3 [AI] Đo diện tích và chuẩn trên mặt nạ, tính hệ số từng nhãn từ cân mẫu — file: app/demo_v2.py, tools/calibrate.py, models/demo-v2.json, tests/test_demo_v2.py — AC: AC4, AC5 — xong khi: cùng mẫu đổi độ phân giải ra cùng gam, chuẩn sai trả null và lặp hiệu chỉnh cho cùng kết quả.
- [ ] P4 [AI] Lọc dụng cụ, hợp nhất nhãn bánh mì cùng ổ, trả từng phần có khung, ghép gam theo đối tượng — file: app/demo_v2.py, tests/test_demo_v2.py — AC: AC1–AC6 — xong khi: hai ổ vẫn tách riêng, ảnh chỉ dụng cụ trả rỗng, số phần không vượt 50.
- [ ] P5 [AI] Nạp mô hình một lần, xác thực phiên bản và cấu hình, tái dùng kiểm URL, giới hạn tải và normalized_bbox — file: app/main.py, tests/test_predict_contract.py — AC: AC1–AC6 — xong khi: chạy được cả v1 và v2 bằng fixture, sai hash không khởi động v2, upload cũ không đổi.
- [ ] P6 [backend] Bổ sung kiểm tra v2 ở saveAiResults và trả khung trong response, giữ kiểm chủ phiên trên từng request — file: ba file Java chính và hai unit test ở §3 — AC: AC1–AC6 — xong khi: GET và PATCH trả khung đúng ID, không lộ phiên người khác, lỗi một phần không lưu dở.
- [ ] P7 [frontend] Dùng ảnh theo đúng tỷ lệ tự nhiên trong vùng chứa tương đối, lớp phủ theo % và số khớp dòng theo item.id. Hiện tên Việt an toàn với nhãn chưa map, yêu cầu chọn món, giữ sửa gam và bỏ chọn từng phần — file: recognition.js, recognition.css, mvp-integration.test.cjs — AC: AC2, AC3, AC5, AC6 — xong khi: khung không lệch khi đổi kích thước, thiếu khung vẫn xem được, không lấy tên hiển thị làm foodId.
- [ ] P8 [Database] Kiểm staging theo §6, chạy thử giao dịch ánh xạ và kiểm quyền trên hai tài khoản — file: Database/catalog/ai-demo-20.sql, RecognitionDemoIntegrationTest.java — AC: AC1, AC2, AC5, AC6 — xong khi: mapping đúng, chạy lại an toàn, xung đột không ghi một phần, v1 giữ nguyên, kiểm nhật ký và audit đạt.
- [ ] P9 [toàn luồng] Bật v2 sau khi P2–P8 đạt, chạy lại tập cố định và ghi bằng chứng — file: phase11-real-services.cjs, docs/QA/Test_Cases.xlsx — AC: AC1–AC6 — xong khi: đủ ngưỡng §5, không mock, có báo cáo từng ca và kiểm lại v1 sau chuyển phiên bản.

P1 có thể chuẩn bị trước, chạy với DB chỉ sau kiểm tra §6. P3–P7 có thể phát triển bằng fixture độc lập trong lúc thiếu dữ liệu P2. Không đánh dấu đạt P2, P3 hoặc P9 bằng fixture.

## 5. Test

### Unit

| Test dự kiến | AC và biên | Nơi chứa |
|---|---|---|
| U1 test_food_instances | AC1–3, AC6. Hai phần cùng nhãn, một ổ hai nhãn, nhân khuất, chỉ dụng cụ, 0/50/51 phần, xoay EXIF | tests/test_demo_v2.py |
| U2 test_calibration_and_grams | AC4–5. Ba dụng cụ, tỷ lệ mâu thuẫn, cắt biên, đổi độ phân giải, mẫu thiếu, gam 0, NaN, vượt miền, hai phần khác gam, split trùng | tests/test_demo_v2.py |
| U3 test_predict_versions | AC1–6. Mock tải ảnh và mô hình, đúng phiên bản, sai hash/lớp, URL sai, ảnh rỗng/quá lớn, lỗi tải, khung sát mép, v1 thiếu gam | tests/test_predict_contract.py |
| U4 validatesV2Detections, reviewKeepsOwnerAndBoxes | AC1–3, AC5–6. Đủ/thiếu bộ, thừa số lẻ, vượt biên, nhãn dụng cụ, nhãn chưa map, giữ v1, sai chủ, item sai phiên, review hai lần | RecognitionResultIngestionServiceTest.java, OwnershipTest.java |
| U5 rendersIndependentItems | AC2–3, AC5–6. Không khung, tên chứa HTML, thứ tự ID thay đổi, null, sửa gam, từ chối hoặc bỏ chọn, gửi lại 409 | frontend/tests/mvp-integration.test.cjs |

Chạy python -m unittest discover -s tests trong venv AI, npm test trong frontend, node --check frontend/tests/phase11-real-services.cjs từ gốc. Trong backend chạy bộ Maven mock theo AGENTS.md gồm OwnershipTest, SecurityConfigTest, JwtTokenServiceTest, AiCallbackTest, RecognitionResultIngestionServiceTest, CatalogNutritionDecouplingTest và MvpHttpContractTest, thêm HealthDataAccessGuardTest và HealthDataAccessRegistrationTest.

### Tích hợp

| Test dự kiến | AC / kịch bản chất lượng | Nơi chứa và tiêu chí |
|---|---|---|
| I1 demo20RealImages | AC1–4, AC6 | frontend/tests/phase11-real-services.cjs, npm run test:e2e với bộ ảnh v2 riêng. Từ dự đoán và khung thật tìm ghép một-một nhiều cặp nhất đúng nhãn và IoU ≥ 0,5. Báo riêng số dư/thiếu. Mỗi nhóm ≥4/5 ảnh đơn đúng duy nhất. Mỗi biến thể ≥4/5 ảnh rõ, kiểm thêm nhân khuất. Ít nhất 8/10 mâm 3–5 phần đúng toàn bộ, có trùng loại và hai biến thể. Chỉ dụng cụ phải rỗng |
| I1 weighedPortions | AC4 | Cùng file. ≥3 phần cân độc lập mỗi nhóm, có cả ba dụng cụ và mâm nhiều món. Từng phần phải đúng món và abs(dự đoán − gam thật)/gam thật ≤ 0,25. Thiếu, null, sai nhãn đều trượt. Tổng đạt ≥80%, báo theo dụng cụ, món và tỷ lệ có ước lượng |
| I2 reviewTray | AC2–3, AC5–6 | Cùng file. Kiểm thủ công ảnh dọc/ngang và mobile/desktop. Sửa tên, gam, bỏ một phần, không chuẩn cho nhập tay, phiên cũ thiếu khung. GET trước và sau PATCH giữ khung, chưa lưu thì không có meal, sau lưu chỉ còn đúng ID đã chọn, dinh dưỡng thiếu vẫn NULL |
| I3 sessionIsolationAndPersistence | AC1, AC3, AC5–6 | backend/src/test/java/com/foodai/backend/RecognitionDemoIntegrationTest.java. Kiểm mapping §6 và DB sau giao dịch, owner thành công, thiếu token 401, tài khoản không hoạt động ở CurrentFoodUser 403, khác chủ/khác phiên 404, sai dữ liệu 400, lặp 409. Kiểm tách quyền từng request, không rò ảnh/khung. Nhật ký qua guard có audit cho phép/từ chối, lỗi ghi audit chặn trả dữ liệu. Chạy Maven -Dtest=RecognitionDemoIntegrationTest test trên staging đã xác minh |

### Thao tác nghiệm thu

Không dùng ảnh đã train hoặc hiệu chỉnh làm bằng chứng đạt. Kiểm danh sách ảnh, phiên bản, hash, trạng thái isMocked=false và dữ liệu cân trước chấm. Giữ log đã loại token, URL và dữ liệu riêng trong evidence của giai đoạn tương ứng. Dữ liệu thiếu ghi chưa kiểm, không tính là đạt.

## 5b. Lệnh kiểm tự động

Không áp dụng, automation_mode manual.

## 6. Migration

Không đổi schema MySQL, kiểu, khóa, index, enum, grant hay ERD. Không sửa migration cũ, không reset staging. Chỉ thêm script dữ liệu chạy chủ động. Tra cứu hiện tại dùng uq_model_class_version_label và FK foods. Không thêm truy vấn theo từng khung ở response.

1. Trước mọi ghi hoặc E2E, đối chiếu Database/README.md và docs/mvp/E2E.md. Kiểm URL đúng 127.0.0.1:3306/foodai_staging, DATABASE(), @@hostname, @@port, @@server_uuid, owner từ _phase1_scope và cấu hình opt-in. Không khớp thì dừng ghi. Chỉ staging mới được cấp riêng mới dùng baseline FoodAI_Consolidated_Database.sql theo quy trình dự án.
2. Đối chiếu đủ 22 nhãn đầu ra với catalog_key và nghĩa thực tế. Lập danh sách ánh xạ rõ ràng, không sao chép v1 theo ID. Không dùng fixture QA làm định nghĩa món thật. Hai biến thể cần hai món PUBLISHED riêng. Nếu thiếu, ghi danh sách thiếu, giữ chưa map và cho chọn thủ công. Không tự xuất bản hoặc tạo số dinh dưỡng. Kiểm khả năng chọn đúng từng biến thể trước demo.
3. Một transaction chỉ thêm cặp v2 đã xác minh. Nếu đã giống thì bỏ qua, trùng khác food_id thì hủy giao dịch. Kiểm lại toàn bộ trước commit, lưu danh sách cặp vừa tạo. Thử rollback trước, chạy lại kiểm không nhân đôi và thử xung đột trên DB cô lập. Khi hoàn tác ưu tiên chuyển về v1, chỉ gỡ cặp do đợt này tạo khi chưa dùng và giá trị còn khớp, không xóa món hay phiên.

## 7. Nhánh git

| Repo | Nhánh |
|---|---|
| foodAI, không có submodule mã nguồn | feat/ai-demo-20 từ sungduyanh, giữ nguyên mọi thay đổi riêng |

## 8. Rủi ro

- Tập nhỏ và góc chụp khác nhau dễ cho kết quả thiếu ổn định. Báo tử số/mẫu số theo nhóm, giữ bộ đánh giá riêng, không suy rộng sang dụng cụ khác.
- Phân đoạn tốn thời gian và bộ nhớ. So thời gian từ tạo phiên tới COMPLETED trên máy demo với timeout hiện có, đo riêng lúc khởi động và các lượt sau. Nếu quá hạn, tối ưu kích thước trên validation và đo lại trước phát hành.
- Chưa có dữ liệu thật để cam kết đạt ngưỡng. Giữ v1 sẵn sàng nếu thiếu model, hiệu chỉnh hoặc catalog. Không phát hành trọng số khi chưa rõ quyền dùng dữ liệu.

## 9. Câu hỏi mở

Q1 [chặn huấn luyện và nghiệm thu thực, không chặn code độc lập] Nhóm có sẵn thư mục ảnh, nhãn, kích thước dụng cụ và bảng cân ở đâu? Mặc định chuẩn bị mới ngoài Git theo §1. Nếu có dữ liệu cũ thì kiểm quyền, trùng mẫu và tái sử dụng.

## 10. Phát sinh

- Chưa có mẫu lỗi thật để kết luận nguyên nhân. Tên catalog_key chứa v2 không chứng minh có mapping model v2. Kiểm hai khái niệm riêng tại P8.
- Theo hợp đồng giữ truy cập chủ phiên hiện có. Guard và audit sức khỏe áp dụng cho luồng nhật ký đang đăng ký. Không thêm chia sẻ người thân, patient_id hoặc route mới. Không tuyên bố phiên nhận diện có audit sức khỏe. Nếu mở rộng guard cho nhận diện và thêm lỗi 503 cần xem lại hợp đồng trước.
- Không sửa các thay đổi riêng trong frontend, .gitignore hay công cụ workflow. Kiểm phạm vi bằng python .agents/scripts/scope.py ai-demo-20 --stage plan, đạt, lưu evidence/plan-scope.log. Kiểm scope.plan_entries và truy vết AC bằng Python cho kết quả 20 đường dẫn riêng biệt, 9 bước, đủ AC1–AC6 (evidence/plan-check.log).

## Bước tiếp theo

- Đang chờ người duyệt kế hoạch và phạm vi. Nhóm có thể chuẩn bị dữ liệu Q1 song song.
- Chạy `python .agents/scripts/gate.py approve ai-demo-20 plan` trước implement.
- Cập nhật lần cuối 2026-12-15 19:39, Codex.
