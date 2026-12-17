---
task: ai-demo-20
stage: implement
owner: dyuuanq05
started_at: 2026-12-15 19:45
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 17:01 +0700
content_hash: sha256:4f8338f63d686f84
inputs:
  01-requirement.md: sha256:c063fdbbd8dfe3e3
  02-contract.md: sha256:234f16d06b11bc2c
  03-plan.md: sha256:eedf898ec451cf53
---

# ai-demo-20 · Implement

## 1. Tiến độ

| Bước | Trạng thái | Kiểm tra | Log |
|---|---|---|---|
| P4 | Xong | Unit test mặt nạ mẫu kiểm tỷ lệ khi đổi độ phân giải, trả NULL khi thiếu căn cứ và tách hai ổ bánh | evidence/implement-final-ai.log |
| P5 | Xong | Unit test hợp đồng predict, khởi động sai cấu hình, đối chiếu SHA-256 best.pt và thứ tự 20/25 nhãn | evidence/implement-pr-ai-final.log, evidence/implement-auto-P8-labels.log |
| P6 | Xong | Maven mock 62/62 đạt | evidence/implement-final-backend.log |
| P7 | Xong | npm ci --ignore-scripts rồi npm test 254/254 | evidence/implement-final-frontend.log |
| P8 | Xong | MySQL cô lập kiểm hai cấu trúc, định danh sai, rollback, chạy lặp và xung đột. Staging xác minh đúng định danh và đạt dry run bằng SQL nguyên bản. I3 lượt test trước đã kiểm quyền hai tài khoản và audit. | evidence/implement-auto-P8-mysql.log, evidence/implement-auto-P8-staging.log, evidence/test-integration.log |
| P10 | Xong | Kiểm cổng, PID, phiên bản và I4 trên bản tách ở lượt test trước | evidence/implement-pr-launcher.log, evidence/test-e2e-2.log |
| P11 | Xong | Đối chiếu xung đột từng vùng, ảnh ghép, không gán phiên bản lạ cho v1 | evidence/implement-pr-ai-final.log, evidence/implement-pr-model-final.log |
| P12 | Xong | Kiểm mapping, bỏ qua dụng cụ và người, chặn số gam quá hai chữ số lẻ. Giới hạn phát hành theo Q2 | evidence/implement-pr-java-focused.log |
| P13 | Xong | I5 sửa lượng về 0,01 g và đối chiếu SQL | evidence/implement-pr-java-focused.log, evidence/test-compare.log |
| P14 | Xong | Đối chiếu cả giá trị trống sau mất phản hồi, kiểm sửa và lưu, khóa thao tác khi gửi | evidence/implement-pr-frontend-final.log |
| P15 | Xong | Lượt test trước đã lưu bằng chứng I4–I5 và 37 ca trong sổ Excel. Mục thiếu dữ liệu và lỗi P8 ghi riêng trong 05. | evidence/test-e2e-2.log, evidence/test-workbook.log |

P1 chuyển sang giai đoạn test theo Plan §4a. Bộ chấm hiện có thể bắt đầu quét khi manifest thiếu toàn bộ ảnh đơn và chưa báo riêng số ca nhầm nhãn. Giữ [bằng chứng tái hiện](evidence/implement-auto-r1-P1.log) và [bài kiểm tra bộ chấm hiện tại](evidence/test-scorer.log).

P2, P3 và P9 bàn giao cho `ai-demo-20-acceptance` theo Plan §4b. P2 đã có ứng viên 25 lớp và [kết quả trên tập validation](evidence/implement-v2-val.log). P3 đã có công cụ hiệu chỉnh và các bài kiểm tra mặt nạ mẫu. P9 chờ cả ảnh nghiệm thu độc lập, kích thước chuẩn và số cân thật. Giữ các mục này ở trạng thái chưa nghiệm thu. [Kiểm kê dữ liệu](evidence/implement-auto-r1-data.log).

## 2. File đã thay đổi

Nhánh làm việc feat/ai-demo-20. Nhánh dự kiến gửi PR là fix/ai-demo-20, tạo từ origin/main tại 4605b88. Có 42 tệp trong bảng kế hoạch và một tài liệu contract đã duyệt, chưa tính artifact trong work. Bảng dưới ghi phần ban đầu.

| Thư mục | File |
|---|---|
| foodai-ai-service | README.md, models/demo-v2.pt, app/main.py, app/demo_v2.py, tools/calibrate.py, tests/test_demo_v2.py, tests/test_predict_contract.py |
| backend | RecognitionResponse.java, RecognitionResultIngestionService.java, RecognitionService.java, OwnershipTest.java, RecognitionResultIngestionServiceTest.java |
| frontend | js/pages/recognition.js, css/pages/recognition.css, tests/mvp-integration.test.cjs |
| Database | catalog/ai-demo-20.sql |

Phần bổ sung gồm nhóm scanner_v31, requirements và tệp loại trọng số phụ khỏi Git, ba tệp khởi động và ba công cụ launcher, README gốc, hai service Java cùng test tỷ lệ khẩu phần, xử lý hộp lưu, trạng thái nhật ký và test giao diện. [Các tệp chuyển](evidence/implement-pr-isolate-clean.log). Theo [kiểm tra phạm vi](evidence/implement-pr-scope-source.log), chưa có cấu hình hiệu chỉnh demo-v2.json. Ba tệp RecognitionDemoIntegrationTest.java, phase11-real-services.cjs và Test_Cases.xlsx dành cho giai đoạn test.

## 3. Kết quả test cuối

Lượt cập nhật theo Plan mới đã đối chiếu đủ log cho 11 bước, chạy lại `python .agents/scripts/scope.py ai-demo-20 --stage implement` và `git diff --check` cho SQL và báo cáo. [Phạm vi](evidence/implement-split-scope.log), [kiểm diff](evidence/implement-split-diff.log). Các kết quả chức năng dưới đây thuộc những lượt đã ghi log. Coordinator chạy bộ lệnh của checkpoint trên bản chuẩn bị gửi PR.

### Bản tách từ main ngày 17/12/2026

Các lệnh chạy trong bản tách với JDK 21, dùng lại venv và tài sản ONNX cục bộ. Kết quả không có lần ghi staging mới. Nhật ký 19 dòng ở phần sau là bằng chứng thử trước khi tách, cần chạy I4–I5 trên đúng mã chuẩn bị gửi PR.

| Phần | Lệnh và kết quả | Bằng chứng trong evidence |
|---|---|---|
| Frontend | npm ci --ignore-scripts --no-audit --no-fund, npm test đạt 260/260. Ba ca hồi quy từng trượt trước sửa | [Trước](evidence/implement-pr-red-ui.log), [sau](evidence/implement-pr-frontend-final.log) |
| AI | python -m unittest discover -s tests đạt 17/17. Cấu hình phiên bản không hỗ trợ phải dừng khởi động | [Trước](evidence/implement-pr-red-ai.log), [sau](evidence/implement-pr-ai-final.log) |
| Scanner | unittest discover ở scanner-v3, nhập mô-đun từ nhánh sạch, 39 đạt và 11 HTTP trang thử cũ bỏ qua. Chạy live31_model.py với trọng số thật, hai phần phở vẫn riêng | [Kiểm offline](evidence/implement-pr-offline-final.log), [suy luận](evidence/implement-pr-model-final.log) |
| Launcher | tools/launcher/Test-Launcher.ps1 đạt, gồm cổng bận, phiên bản khác và PID cũ | [Kết quả](evidence/implement-pr-launcher.log) |
| Spring | mvnw.cmd -o với 11 lớp liệt kê ở bộ ban đầu bên dưới đạt 65/65, gồm kiểm quyền và audit nhật ký | [Trước](evidence/implement-pr-red-java.log), [sau](evidence/implement-pr-java-focused.log) |
| Spring mở rộng | mvnw.cmd -o test với danh sách lớp offline, đạt 609/614. Bốn assertion sai và một lỗi tệp nguồn | [Danh sách](evidence/implement-pr-java-selection.log), [kết quả](evidence/implement-pr-java-final.log), [main](evidence/implement-pr-baseline.log) |
| Database | python -m unittest discover -s Database/tests đạt 81/83, thiếu nguồn DATA-06. check_labels.py khớp SHA-256 v1, thứ tự 20/25 lớp và 22 nhãn SQL, chưa chạy script ghi DB | [Kết quả](evidence/implement-pr-db.log), [main](evidence/implement-pr-db-baseline.log), [đối chiếu](evidence/implement-pr-labels.log) |

Đối chiếu năm lớp Java lỗi và test_data06_catalog.py từ git archive origin/main. [Bảy tên ca trượt khớp](evidence/implement-pr-compare.log). Các lỗi ngoài phạm vi vẫn cần xử lý riêng. Không cộng kết quả bộ Spring tập trung lần nữa vào bộ mở rộng.

### Lần kiểm ban đầu trước khi tách

| Phần | Lệnh và kết quả | Log trong evidence/ |
|---|---|---|
| AI | venv/Scripts/python.exe -B -m unittest discover -s tests -v đạt 11/11. Sửa kiểu số của diện tích NumPy sau lần đầu | implement-final-ai.log, implement-P3-initial.log |
| Frontend | npm ci --ignore-scripts --no-audit --no-fund để lấy Leaflet bị thiếu, npm test đạt 254/254 | implement-P7-initial.log, implement-npm-ci.log, implement-final-frontend.log |
| Bố cục | node work/ai-demo-20/scratch/layout.cjs qua Chrome với hình giả lập ngang/dọc ở 375 và 1280 px. Sửa giới hạn chiều cao 300 px, sai số tối đa còn 0,011 px | implement-P7-layout-initial.log, implement-P7-layout.log |
| Spring | mvnw.cmd -o -Dtest=NutritionCalculatorTest,FoodDiaryServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,RecognitionResultIngestionServiceTest,JwtTokenServiceTest,SecurityConfigTest,MvpHttpContractTest,HealthDataAccessGuardTest,HealthDataAccessRegistrationTest test đạt 62/62 | implement-final-backend.log |
| Spring mở rộng | mvnw.cmd -o '-Dtest=*Test,!*IntegrationTest,!*E2E*Test,!*Staging*Test' test đạt 606/611, gồm cả nhóm trên. 4 failure, 1 error | implement-final-backend-all.log, implement-baseline-backend.log |
| Database | python -B -m unittest discover -s Database/tests đạt 81/83, hai lỗi thiếu tệp DATA-06. Kiểm tĩnh bằng scratch/check_labels.py đạt | implement-final-db.log, implement-baseline-db.log, implement-P8.log |

Đối chứng bằng git archive từ b735c35 trong scratch/baseline, chạy lại năm lớp Java lỗi và test_data06_catalog.py. Cả bảy ca đều lỗi tương tự trước thay đổi. PriceCatalogPreparationTest lỗi xác thực CLI, DiscoveryPlacesConsistencyTest khác độ dài danh mục, DataAlgorithmContractTest khác tập giá, RecommendationControllerTest thiếu status, PoiRemediationTest thiếu dữ liệu OVERTURE. Hai ca Python thiếu work/DATA-06/01-requirement.md. Không sửa các phần ngoài phạm vi.

## 3b. Bộ test case Excel

Làm ở giai đoạn test.

## 4. Migration

Vòng sửa P8 kiểm tên DB, cổng, hostname và UUID theo giá trị đã xác minh độc lập. Chỉ chuẩn bị truy vấn theo bộ cột hiện có và yêu cầu đúng một dòng owner. Báo riêng lỗi định danh đích, cấu trúc không hỗ trợ và dòng scope không khớp. Giữ mặc định rollback và chỉ ánh xạ khóa catalog PUBLISHED.

MySQL 9.7.0 trên instance cô lập phát hiện thêm lỗi 1137 do tham chiếu bảng tạm hai lần. Đã gộp đếm nhãn và kiểm xung đột vào một phép tổng hợp. `python -u work/ai-demo-20/scratch/p8_isolated.py` đạt 15 ca trên dữ liệu tổng hợp. Ca từ chối cổng sai dùng nguyên script. Các ca khác thay duy nhất cổng của SQL trong harness để chạy trên instance loopback riêng. [Log MySQL](evidence/implement-auto-P8-mysql.log). [Kiểm hash và nhãn](evidence/implement-auto-P8-labels.log) đạt. [Bộ Database](evidence/implement-auto-db.log) chạy 83 ca, 81 đạt, hai lỗi cũ thiếu tài liệu DATA-06.

Sau khi JDBC chỉ đọc xác minh tên DB, host, cổng 3306, UUID và owner theo mốc đã lưu, chạy đúng một phương thức `mvnw.cmd -o -Dtest=RecognitionDemoIntegrationTest#stagingMapDryRunLeavesCatalogIntact__AC1_AC2 test`. Đạt 1/1 trên staging có bảng chỉ chứa owner, test đối chiếu catalog trước và sau rollback. [Định danh](evidence/implement-auto-P8-identity.log) và [kết quả](evidence/implement-auto-P8-staging.log).

## 5. Ghi chú cho người review

FastAPI thủ công mặc định v1, launcher Windows dùng V3.1 cho demo. AC1–3 và AC6 có kiểm thử nhãn, ID, khung và HTTPS. AC4–5 có kiểm tính gam, thiếu chuẩn, quyền chủ phiên và giữ phần còn lại. Chưa đủ bằng chứng nghiệm thu AC1–4. Giữ API ghi nhật ký cũ. Khi bỏ trống một lượng mà máy chủ sẽ tự dùng lại, giao diện yêu cầu nhập số gam hoặc bỏ chọn món. Khi nhận lại trạng thái sau mất phản hồi, lượng trống phải khớp lượng trống.

Đã thử best.pt thật với ảnh PNG trắng 640×480 qua TestClient /predict, giả lập tải HTTP, nhận banh_bao 0,4184. Chạy predict_food ở 0,25 trên ảnh trắng, xám, đen cho ba kích thước 640×480, 480×640, 640×640 thì 8/9 ảnh bị nhận nhầm banh_bao. Xem evidence/implement-P2-v1.log và implement-P2-blank.log. Bổ sung ảnh âm tính vào hướng dẫn, không thay ngưỡng v1 theo mẫu nhỏ này.

## 6. Phát sinh

- Vòng 1 kiểm lại P1. Bộ chấm đếm khung thiếu và dư, tổng hợp số gam đạt theo nhóm và dụng cụ. Nhầm nhãn hiện làm tăng cả thiếu và dư. Điều kiện đủ 5 ảnh đơn mỗi nhóm, 5 ảnh mỗi biến thể và số phần cân tối thiểu được kiểm sau vòng gọi `scan`. Ca mô phỏng không gọi dịch vụ thật xác nhận manifest thiếu toàn bộ ảnh đơn và ảnh biến thể vẫn vào `scan`. Unit frontend xác nhận phần vẫn xuất hiện khi thiếu khung, I3 xác nhận dữ liệu v1 có bboxX null, nhưng ca v1 ở Playwright chưa khẳng định bố cục này. Cần sửa `frontend/tests/phase11-real-services.cjs` trong giai đoạn test để kiểm đủ ca trước upload, báo riêng nhầm nhãn và lỗi gam, kiểm giao diện v1 thiếu khung. [Bằng chứng P1](evidence/implement-auto-r1-P1.log).
- Đã rà `demo20`, `evaluation-v2`, `pilot-v2`, `sources-v2` và metadata của các gói ZIP bên ngoài repo. Các bộ tìm thấy có ảnh ghép, đầu ra mô hình và dữ liệu train/validation. Chưa tìm thấy bộ nghiệm thu độc lập có nhãn theo từng phần kèm cân và kích thước chuẩn. Demo20 có 0 ảnh, 0/338 số cân, 0/3 kích thước và chưa có bản hiệu chỉnh model. Giữ P2, P3 và P9 chưa hoàn thành. [Bằng chứng dữ liệu](evidence/implement-auto-r1-data.log).

- 17/12/2026 sau khi duyệt lại plan. Chuyển các commit của task từ sau d0d67e8, giữ riêng bảy tài liệu dossier. Không chuyển ba đoạn submit đăng nhập trong events.js, 82 tệp kỹ năng hoặc cấu hình cá nhân. Mốc workflow được tạo ở checkout gốc. Kiểm scope.py tại đó và kiểm độc lập toàn bộ thay đổi của nhánh sạch với danh sách kế hoạch cùng contract bằng [đối chiếu đường dẫn](evidence/implement-pr-snapshot.log). [Kiểm khoảng trắng](evidence/implement-pr-diff.log). Các ghi chú cũ bên dưới về 108 tệp là lịch sử trước khi tách.
- Q2 giữ phạm vi nghiệm thu 20 nhóm theo yêu cầu đã duyệt. Các nhãn bổ sung và 2D thuộc demo V3.1. Cần xử lý phạm vi khác contract trước phát hành. Không suy ra đạt điều kiện mở PR từ các test cục bộ. Chưa có kích thước cho 3 dụng cụ và chưa điền số cân nào trong 338 dòng mẫu.

- 17/12/2026. [Kiểm tra phạm vi](evidence/implement-live31-scope.log) báo 108 tệp ngoài kế hoạch, trong đó 100 tệp từ trước. Lần này có thêm FoodDiaryService.java, NutritionCalculator.java, NutritionCalculatorTest.java, recognition-flow.js, events.js, dashboard.js, dialogs.js và catalog-nutrition.test.cjs cho lỗi tái hiện khi kiểm bằng tài khoản thật. Giữ nguyên chỉnh sửa có sẵn ở events.js. Chưa commit, chưa push. Cần cập nhật phạm vi trước khi commit theo quy trình.

- 17/12/2026. Theo yêu cầu kiểm thử thực tế và sửa lỗi lưu từng món, đã tái hiện HTTP 400 khi xác nhận 0,01 g (phiên 90) và lỗi làm tròn ở danh sách trang chủ khi thiếu dinh dưỡng. Phạm vi sửa bổ sung liên quan tới cách tính hệ số khẩu phần khi tạo và sửa nhật ký, kiểm tra khối lượng trước khi xác nhận và hiển thị số gam trên trang chủ, kèm kiểm thử hồi quy. Không sửa schema, quyền truy cập, cấu hình kết nối hoặc nội dung kế hoạch đã duyệt.

- 17/12/2026, chuyển bản chính sang V3.1 theo yêu cầu chạy duy nhất START_FOODAI.bat tại 5500. Phần mới của yêu cầu bao gồm trình khởi động, cấu hình, tài liệu và gói Python chính. [scope.py](evidence/implement-main31-scope.log) báo 100 tệp ngoài danh sách cũ, gồm 82 tệp kỹ năng trước đó và 18 tệp triển khai này. Cần cập nhật phạm vi trước khi commit theo quy trình. Giữ nguyên nhánh và thay đổi chưa commit, không đổi mốc hoặc nội dung đã duyệt.

- 17/12/2026. Người dùng yêu cầu tích hợp V3.1, giữ màn hình và giảm số thao tác. Dùng cấu hình cục bộ riêng cho phiên bản `foodai-scanner-v3.1` với cùng frontend, Spring, FastAPI. Không ghi đè bản cũ hoặc tự bật v2. Đề xuất cập nhật phạm vi cho bộ nhận diện, trình khởi động dùng trong bản demo và phần cài Superpowers ở lần duyệt kế tiếp. [Kiểm phạm vi](evidence/implement-integrate-scope.log) vẫn chặn 82 tệp kỹ năng. Không sửa tài liệu đã duyệt, không commit.

- 16/12/2026, V3.1. Thêm phân tích hình 2D, rà soát bánh mì, tách đĩa và quy đổi khẩu phần trong công cụ cục bộ theo yêu cầu mới. `python .agents/scripts/scope.py ai-demo-20 --stage implement` vẫn báo 82 tệp Superpowers ngoài phạm vi. Xem [log](evidence/implement-v31-scope.log). Giữ nguyên thay đổi chưa commit, không sửa phê duyệt hay mốc đối chiếu. Đề xuất xử lý phần cài kỹ năng trong phạm vi riêng.

- 16/12/2026, Gói 2. Bổ sung bản thử và tài liệu trong `work/ai-demo-20/scanner-v3/` theo yêu cầu mới. Kiểm phạm vi vẫn báo 82 tệp Superpowers ngoài danh sách đã duyệt, xem `evidence/implement-v3-scope.log`. Không sửa tài liệu đã duyệt, không dời mốc kiểm, không đưa thay đổi giao diện đăng nhập hoặc cài kỹ năng vào bản thử. Giữ trạng thái nháp.

- 2026-12-16. Lệnh kiểm phạm vi sau khi chạy Smart Scanner báo 82 file ngoài plan, tất cả trong .agents/skills/ do cài Superpowers theo yêu cầu trước đó (evidence/implement-scanner-scope.log). Đề xuất quản lý riêng phần cài skill của dự án và cập nhật phạm vi theo wf-plan nếu cần. Giữ nguyên các skill, chưa commit bản thử nghiệm, không thay baseline hay approval.

Đã huấn luyện thử trên ảnh công khai, chưa nghiệm thu trên ảnh thật của nhóm. Công cụ cần ít nhất ba lần bày hiệu chỉnh độc lập cho mỗi nhãn muốn ước lượng, tách riêng tập nghiệm thu. Các tỷ lệ hình học chưa đủ loại trừ mọi trường hợp dụng cụ bị che hoặc khác kích thước. V2 dùng 400 cho ảnh quá lớn theo contract, giữ 413 ở v1.

P1 và phần integration-test của P8, P9 dành cho giai đoạn test theo wf-implement. Không đưa script scratch hoặc bản đối chứng vào commit. Lệnh dọn thư mục đối chứng bị chặn bởi chính sách thực thi, bản sao còn ở scratch/baseline.

## 7. Huấn luyện thử ngày 15/12

- Nguồn [Vietnamese Food Combined 2026](https://huggingface.co/datasets/jeandeanny/vn-food-combined-2026), tác giả jeandeanny, dựa trên VNFood của Lê Anh Duy. Thẻ nguồn ghi CC BY-NC-SA 4.0. Dùng nội bộ cho thử nghiệm, không đưa dữ liệu vào Git. Bộ nguồn chỉ phân loại, đã tự vẽ gần đúng vùng thức ăn trên ảnh thu nhỏ. Giữ mã ảnh và nguồn trong E:/FoodAI-data/pilot-v2. Không xác minh thành phần nhân qua ảnh.
- Trong scratch/food-pilot, dùng venv AI chạy build.py, train.py cho 2 nhóm, sau đó bread.py và chạy ../train.py trong three cho 3 nhóm. Ultralytics 8.4.239, Torch 2.15.0+cpu, yolov8s-seg.pt từ Ultralytics v8.3.0, ảnh 320, batch 4, freeze 10, AdamW, lr0 0,001, seed 42. Chỉ dùng lớp 0, 10, 20. Xem evidence/implement-pilot-source.log, implement-pilot-train.log, implement-pilot-three.log.
- Lượt cuối gồm 13 ảnh bánh bao, 16 cơm gà, 17 bánh mì được chọn theo hình nhân và 3 nền trơn. Chọn checkpoint theo 13 ảnh validation (14 đối tượng). Mask mAP50 = 0,978 và mAP50–95 = 0,686 trên tập nhỏ này. Không coi là kết quả AC1–AC6. SHA-256 pilot-only-3-groups.pt là 23c5d98b185998820d36ec436805e466c532c3c01d16202f6f1d9ca7b7926029.
- evaluate.py (evidence/implement-pilot-check.log và diagnostics.json) kiểm tra 18 ảnh khác theo mã hàng nguồn, 6 mỗi nhóm, conf 0,25. Cả 18 có nhãn dự kiến, 5 có nhiều khung, chưa kiểm IoU hay số lượng đúng trên các ảnh này. Nền xám 480×640 và 640×640 bị gán bánh mì thịt. Đã dùng ba màu nền tương tự khi train, đây chỉ là chẩn đoán.
- Notebook FoodAI-V2-Colab.ipynb và pilot-data.zip ở cùng thư mục ngoài Git. Kiểm cục bộ phần giải nén và kiểm nhãn bằng verify_notebook.py, thay trình tải tệp và GPU bằng đầu vào local (evidence/implement-pilot-notebook.log). Chưa chạy trên GPU do Chrome chặn tải tệp qua tiện ích. Toàn bộ train thực hiện trên CPU. Mô hình v1, cấu hình và DB không thay đổi.

### Gói thử nghiệm 7.250 ảnh cho Colab

- Ngoài Git tại `E:/FoodAI-data/` có FoodAI-7250.zip, FoodAI-7250-Colab.ipynb, FoodAI-7250-counts.csv và FoodAI-7250-preview.jpg. SHA256 của ZIP là `25429e6f7ca5efac9a0e5a81cde1858f177ce7884093d00d8a49335806a3472c`. Chỉ thử nghiệm phi thương mại. Xem README.txt và manifest.jsonl trong ZIP để tra nguồn và giấy phép từng ảnh.
- 6.621 ảnh từ jeandeanny/vn-food-combined-2026, 600 từ Open Images, 29 từ Wikimedia Commons. Lọc trùng SHA256 và pHash, kể cả ảnh lật. Có 5.940 train, 1.310 val theo 25 ID demo20. 6.850 ảnh có nhãn và 400 ảnh nền lọc theo tag. Ảnh món chủ yếu là nhãn máy FoodSeg103 lấy vùng chính, dụng cụ dùng mask Open Images và ellipse cho đĩa. Nhãn chưa duyệt thủ công toàn bộ, có viền thiếu phần bánh hoặc lẫn món bên cạnh.
- Chưa đạt phân bổ đã đề xuất. Xôi mặn 5 ảnh, bánh mì không 7 (gồm baguette), gà nướng 7, cá chiên 10. Chưa có tập 800 mâm gán đủ từng món, kích thước chuẩn hay khối lượng thực. Val có nhãn máy. Chưa chạy train gói này trên GPU và chưa thay đổi mô hình phục vụ.

- Chạy `python verify.py` bằng venv AI trong scratch/vn-batch. Phần kiểm ZIP và giải nén của notebook, đối chiếu hash, check_det_dataset và verify_image_label đọc đủ 7.250 cặp, 6.940 polygon. Xem evidence/implement-vn-verify.log. Lệnh `python .agents/scripts/scope.py ai-demo-20 --stage implement` đạt, xem evidence/implement-vn-scope.log.

### 2026-12-16 · Ứng viên Colab và thử nghiệm cục bộ

- Gói FoodAI-candidate.zip của nhóm khớp manifest tập 7.250 ảnh. YOLOv8s-seg, 640 px, seed 42, batch 8, chọn epoch 20/28. Lưu nguyên candidate.pt qua LFS thành models/demo-v2.pt, SHA256 da3684f45701f309c4d58ea31da86a539cefc11c383ec9bcd2213561673ace7a. Không bật v2 trong API. Kiểm v1 khớp SHA Git, FastAPI TestClient /health đạt.
- Chạy candidate_eval.py trong scratch bằng venv AI, Ultralytics 8.4.239 CPU. 1.310 ảnh validation, 0 hỏng, mAP50 khung 76,52%, mask 74,30%, mask mAP50–95 52,84%. Đây là lượt đo lại, khác log Colab. Mask AP50 đĩa 0,88%, đũa 14,85%, muỗng 44,60%. Hai ảnh bánh mì không quá ít để kết luận.
- Thử 175 ảnh bánh mì với candidate_bread.py, tắt tính tỷ lệ khi so ngưỡng. Ngưỡng 0,50 thay cho 0,80 trong CLI giúp bánh mì thịt từ 5 lên 67/93, nhãn chung giảm từ 68 còn 48/80, bánh mì không 0/2. Tại 0,50 chạy candidate_predict.py với predict_demo thật, đúng duy nhất nhãn kỳ vọng 72/97 ảnh đơn, đúng danh sách 1/10 ảnh ghép. Hai mâm Wikimedia ngoài tập chỉ trả một khung mỗi ảnh. Chưa tính IoU và chưa nghiệm thu qua Spring.
- Chạy mix_train.py ngoài Git, thêm 120 ảnh ghép từ train và dùng 120 ảnh đơn, so trên 80 ảnh đơn và 24 ảnh ghép từ val. CPU 384 px, seed 42, AdamW 0,00015, freeze 20, batch 4, 3 epoch. Mask mAP50 trên 104 ảnh từ 59,68% lên 61,05%. Chạy candidate_mixed.py trên cùng bộ xem thử cho 69/97 và 1/10, hai mâm trả 0 và 1 khung. Giữ bản Colab. Báo cáo cục bộ ở E:/FoodAI-data/evaluation-v2/report.html.
- python -m unittest discover -s tests đạt 12/12, python -m app.demo_v2 chạy hai ảnh. Log trong evidence/implement-v2-{unit,health,cli,val,bread2,preview,mix,mixed,comparison,scope,diff}.log. Phạm vi đạt và git diff --check chỉ cảnh báo xuống dòng.

### 2026-12-16 · Smart Scanner 2.5, thử nghiệm cho buổi báo cáo

- Theo yêu cầu mới, bổ sung công cụ đánh giá cục bộ tại work/ai-demo-20/scanner. Quyết định giữ cổng 8002 riêng để có thể xem khung, mặt nạ và các lượt kiểm tra mà không thay hợp đồng Spring, không mở v2 khi chưa có hiệu chỉnh. Không gửi ảnh ra ngoài. Không đổi trọng số.
- So V1 với V2 ở 640 và 416 px. Thử crop khi V1 có vùng mạnh chưa khớp. Nếu V1 đạt 0,90 và cả hai lượt V2 toàn ảnh dưới 0,60, cho ưu tiên gợi ý V1 và đánh dấu bất đồng. Chế độ mâm thử phát hiện đường tròn hoặc chia vùng chồng lấn, loại khung bao mâm trước ghép. Đây là heuristic phát triển trên mẫu có sẵn, chưa nghiệm thu AC1–AC6.
- Kết quả kiểm tra kỹ thuật trong evidence/implement-scanner-*.log. Bộ test mới từng thất bại ở red, red2, red3 và ui-red. Sau sửa, unittest discover -s work/ai-demo-20/scanner 8/8 (green), unittest AI-service 12/12 (service), ruff check (lint), node work/ai-demo-20/scanner/test_ui.cjs qua Chrome desktop và mobile (ui). Ảnh gốc nem và phở gợi ý đúng tên, cần xác nhận. Ảnh mâm chỉ gợi ý gà rán, chưa tách đủ. Không suy số gam khi thiếu căn cứ. Có thể khoanh tay, sửa hoặc bỏ từng phần, không lưu nhật ký.
- check_live.py (compare) khớp tên nhóm đơn 80/97, 76 ảnh yêu cầu xem lại, 4 ảnh không có kết quả. 24/24 ảnh nền không trả món. Không chấm IoU. Trung vị 882 ms và p95 2.154 ms trên 121 lượt của lần chạy cuối. Ba ảnh lặp 100 lần mỗi ảnh trả danh sách giống nhau từ cache, trung bình 7,8–14,9 ms. Không suy rộng thành độ chính xác, độ trễ toàn website hoặc kết quả khi đổi máy. Kiểm phạm vi bằng python .agents/scripts/scope.py ai-demo-20 --stage implement (scope).

### 16/12/2026 · Gói 2 cho báo cáo

- [Kế hoạch và phân công](scanner-v3/PLAN.md), [cách chạy](scanner-v3/README.md), [kiểm thử](scanner-v3/QA.md), [nguồn mô hình](scanner-v3/EXPERT.md), [tập mâm](scanner-v3/TRAYS.md). Bổ sung máy chủ cục bộ ở 8003, trang HTML và script kiểm tra trong scanner-v3. Giữ 8002, dịch vụ Spring, cơ sở dữ liệu và trọng số đang chạy. Tệp ONNX đối chiếu SHA-256 ở scratch, không đưa vào Git.
- Rà soát độc lập đã phát hiện mất thẻ chưa rõ tên, thiếu lượt tìm vật chuẩn trên mâm, mất ngữ cảnh khi quét vùng và sai loại khi tách chén nhỏ. Đã xử lý trong bản cục bộ. 22 ca unit V3, 11 ca HTTP chạy riêng, 12 ca dịch vụ AI và Chrome ở hai kích thước đạt. Xem `evidence/implement-v3-release-*.log`.
- So với 2.5, đúng nhóm từ 80 lên 86/97, đúng tên chi tiết 82/97, 24/24 ảnh nền không sinh phần ăn. Độ trễ 121 lượt mới trung vị 972,8 ms và p95 3.037,8 ms. Không có cơ sở công bố tăng tốc. Mâm của nhóm có bốn phần chính và hai vùng phụ tùy chọn. Trên mười mâm khác, mỗi chế độ định vị trọn vẹn 3/10. Tập đã dùng tinh chỉnh nên cần thêm mâm độc lập.

### 16/12/2026 · Gói 2, lượt 3.1 và tranh 2D

- [Tài liệu 3.1, lệnh chạy và log](scanner-v3/UPDATE-3.1.md). Thực hiện các phần độc lập về hình học mâm, bánh mì và gam. Điều phối tiếp quản khi các tác vụ phụ bị ngắt, kiểm tra kết quả tích hợp trên máy chủ 8003. Thêm mô hình CLIP cục bộ và tách viền màu cho tranh, không gửi ảnh ra ngoài. Không đổi hợp đồng /predict.
- Đạt 9/10 mâm ghép đúng vùng ở hai chế độ sau tối ưu trên bộ phát triển. 33/36 tâm, còn sai tên một số món. 87/97 ảnh đơn đúng nhóm, 84/97 đúng nhãn cụ thể, 24/24 nền. Chưa xác nhận tốc độ toàn luồng tăng. Khối lượng dùng khẩu phần hoặc mẫu do người dùng cung cấp. Tranh 2D không dùng chức năng tính gam.
- Ảnh 2D người dùng gửi trả bốn nhóm ổn định [100/100 lượt mới](evidence/implement-v31-2d-final-repeat.log), giữ tên khi quét lại từng vùng và sáu biến thể nén. Chưa có tập tranh độc lập. 39 kiểm tra cục bộ và 11 kiểm tra HTTP chạy riêng, Chrome và preflight đạt. Ruff đạt. Các tệp mô hình bổ sung giữ ở scratch.

### 17/12/2026 · Ghép Scanner 3.1 vào giao diện dự án

- [Chạy ứng dụng](../../foodai-ai-service/README.md). Cổng 8080 đang có ứng dụng khác, phiên cũ ở 5500 dùng 8081 và 8000. Chính sách chạy lệnh chặn thao tác thay tiến trình AI 8000. Giữ nguyên phiên cũ và khởi động thêm cấu hình ứng dụng ở 5501 → 8082 → 8010. Kiểm tra [địa chỉ, CORS và chặn truy cập khi chưa đăng nhập](evidence/implement-integrate-ports.log), [mở lại](evidence/implement-integrate-reopen.log). Không sửa cấu hình riêng, không tạo bảng hoặc chạy migration.
- P4–P5, AC2/3/5/6. app/main.py, app/demo_v2.py dùng chung model với đường tải ảnh cũ, khóa khi suy luận, nạp một lần, gọi thẳng bộ quét trong scanner-v3 sau kiểm URL và dung lượng. Dùng khung chuẩn hóa, không đưa nước chấm, dụng cụ hoặc người vào danh sách. Điểm 0 chưa có xác suất không hiển thị. Giữ null khi chưa thể tính gam. Chạy `python -m unittest discover -s tests` trong venv AI [14/14](evidence/implement-integrate-ai.log). Bộ scanner [39 ca, 11 HTTP gốc bỏ qua](evidence/implement-integrate-scanner-unit.log), [Ruff](evidence/implement-integrate-scanner-lint.log).
- P6, AC2/3/5/6. RecognitionResultIngestionService yêu cầu khung và dùng ánh xạ đã công bố cho đúng nhãn. Không suy mã món từ tên hiển thị. Chạy nhóm mock theo AGENTS.md bằng Maven offline [51/51](evidence/implement-integrate-backend.log), [8/8 ca ingestion](evidence/implement-integrate-spring-green.log).
- P7, AC2/3/5. recognition.js và recognition.css giữ trang cũ, gợi ý nhanh từ danh mục, bỏ qua phần chưa gắn mã, cho nhập lượng tham khảo bằng một lần bấm. `npm test` [256/256](evidence/implement-integrate-front.log). [Chrome trên giao diện dự án](evidence/implement-integrate-ui-live.log) dùng JSON từ suy luận thật, mô phỏng upload, phiên, danh mục và lưu, kiểm chọn từng phần, không tự lưu, màn hình 390 px. [Ảnh mâm](scratch/integrated-tray.png), [tranh 2D](scratch/integrated-drawing.png). Giữ nguyên các chỉnh sửa riêng ở auth, events và router.
- `scratch/integrate_live.py` thử /predict với trọng số thật và mô phỏng phần tải Cloudinary. Mâm ra canh, rau, cá, thịt kho trứng. Nem nướng, phở bò và bốn nhóm tranh khớp kỳ vọng. [Lần máy tải cao](evidence/implement-integrate-live.log) mâm 31,4 giây vượt giới hạn đọc 30 giây của Spring. [Lần đo lại](evidence/implement-integrate-live-recheck.log) mâm 2,214 giây, nem 538 ms, phở 673 ms, tranh 916 ms. Không phải thời gian toàn trang.

### 17/12/2026 · Chuyển V3.1 thành bản chính ở 5500

- [START_FOODAI.bat](../../START_FOODAI.bat) dùng FastAPI 8000 với `foodai-scanner-v3.1`, Spring ở 8080 hoặc 8081 khi bận và frontend ở 5500. Trang tự nhận cổng Spring. Giữ nguyên Apache và MySQL. Đã dừng các tiến trình cũ sau khi kiểm tra đường dẫn, PID và cổng. [Bộ cũ](evidence/implement-main31-replace-old.log), [bộ thử](evidence/implement-main31-retire-demos.log). Lệnh V31 cũ gọi lại bản chính. Không cần mở 5501 hoặc 8003.
- Mã suy luận đặt ở `foodai-ai-service/app/scanner_v31/`. Đối chiếu [SHA-256](evidence/implement-main31-assets.log) sau khi sao chép tệp phụ vào models/scanner-v31. Trọng số phụ ngoài Git. [Cài trên máy mới](../../foodai-ai-service/README.md). Các helper trong work dùng lại gói chính, không duy trì hai bản suy luận.
- [Test-Launcher.ps1](evidence/implement-main31-tests.log) kiểm chọn cổng, phiên bản, PID cũ. Dùng `FOODAI_NONINTERACTIVE=1` khi chạy thử các tệp .bat để bỏ bước mở cửa sổ trình duyệt và chờ phím. Đã kiểm [dừng](evidence/implement-main31-stop.log), [khởi động lại](evidence/implement-main31-final-start.log), [mở lặp](evidence/implement-main31-restart.log), [trạng thái](evidence/implement-main31-status.log), [cổng và CORS](evidence/implement-main31-endpoints.log). Không còn listener ở 5501, 8001–8003, 8010 hoặc 8082.
- [15 kiểm tra AI](evidence/implement-main31-package-service.log) và [39 kiểm tra scanner ngoại tuyến](evidence/implement-main31-package-qa.log) đạt. 11 kiểm tra HTTP giao diện cũ được bỏ qua. [Ruff](evidence/implement-main31-lint.log), [git diff --check](evidence/implement-main31-diff.log). [Thử /predict](evidence/implement-main31-predict.log) nạp trọng số thật, mô phỏng tải ảnh từ Cloudinary. Ảnh mâm 2.141 ms, nem 548 ms, phở 634 ms, tranh 811 ms. [Chrome 5500](evidence/implement-main31-ui-live.log) dùng kết quả suy luận đã ghi, mô phỏng API phiên, danh mục và lưu. Không ghi DB.

### 17/12/2026 · Kiểm tra thực tế từ ảnh đến nhật ký

Đã chạy Chrome qua Playwright ở cổng 5500, dùng giao diện đăng ký và đăng nhập bằng tài khoản QA riêng trên staging. Các yêu cầu đi qua Spring 8081, Cloudinary HTTPS và FastAPI 8000. Tất cả các phiên kiểm tra đều trả về `foodai-scanner-v3.1`, `isMocked=false`. Đã kiểm [định danh DB](evidence/implement-live31-identity.log) và [trạng thái sau khi khởi động lại](evidence/implement-live31-status-final.log). Dùng JDBC chỉ đọc, mọi thay đổi món đều thực hiện qua giao diện. Lần đăng ký đầu tiên tạo được một tài khoản thử phụ, bước lưu thông tin đăng nhập cho trình kiểm thử gặp lỗi nên tài khoản này chưa đăng nhập hoặc ghi bữa nào.

[Đăng nhập lại](evidence/implement-live31-e2e-final.log) và đối chiếu [MySQL](evidence/implement-live31-db-final.log) theo mã bữa, mã dòng nhật ký, mã phần nhận diện. [Kết quả](evidence/implement-live31-comparison.log) khớp 19/19 dòng thuộc 9 bữa của hai ngày 16–17/12, đúng 18 số gam và một giá trị NULL. Không có dòng trùng, 13 phần chưa xác nhận ở các phiên thử không có bản ghi nhật ký. Các bản ghi QA được giữ trên staging. Số gam do người thử nhập, chưa đo sai số ước lượng khối lượng bằng ảnh.

| Ảnh sau sửa | Phiên / bữa | Kiểm tra chính | Tải ảnh đến có kết quả |
|---|---|---|---|
| [Hai phần phở](evidence/implement-live31-e2e-same-class-final.log) | 94 / 123 | Hai dòng cùng mã món, 215,75 g và 325,5 g | 5,85 giây |
| [Bánh xèo và phở](evidence/implement-live31-e2e-mixed-final.log) | 95 / 124 | 0,01 g và 183,5 g, chặn số gam sai trước khi xác nhận bất kỳ dòng nào | 4,93 giây |
| [Bốn món ghép](evidence/implement-live31-e2e-combo-final.log) | 96 / 125 | Gỏi cuốn 137,25 g, bánh bao 183,5 g, cháo lòng để trống, bỏ chọn bánh xèo | 3,77 giây |
| [Ảnh mâm](evidence/implement-live31-e2e-tray-final.log) | 98 / 126 | Chọn Cá chiên cho nhãn Cá, lưu 137,25 g và thịt kho trứng 142,35 g. Canh và rau thiếu mã danh mục, bỏ chọn | 4,53 giây |

- Ba phần phở bị gán nhãn bún bò khi ghép ảnh do chỉ đối chiếu nếu tìm thấy một món. Đã mở rộng bước kiểm chứng theo vùng, dùng tối đa một lượt FoodDetector toàn ảnh, kiểm tra độ chồng lấp và phạm vi nhãn của mô hình phụ trên ảnh nhiều món. [Trước](evidence/implement-live31-model-before.log) và [sau](evidence/implement-live31-model-final.log) nhận đúng ba phần phở sau sửa, 10 ảnh ghép đối chứng giữ danh sách nhãn cũ. Không suy rộng ra độ chính xác của mọi ảnh. [Sửa ba dòng cũ qua giao diện](evidence/implement-live31-e2e-correct-verified.log) giữ nguyên số gam.
- [Trước khi sửa](evidence/implement-live31-e2e-mixed-before.log), 0,01 g dẫn tới HTTP 400 vì tỷ lệ khẩu phần làm tròn về 0. Giờ để trống tỷ lệ dẫn xuất nếu quá nhỏ, giữ nguyên số gam. Đã thử sửa 111,11 g rồi trả lại 0,01 g. Hộp lưu kiểm tất cả món trước lượt xác nhận đầu, khóa khi đang gửi, đồng bộ khối lượng khi đóng và hiển thị lại calo khi sửa. [Tái hiện lỗi đóng hộp](evidence/implement-live31-e2e-tray-close-before.log). Sửa cách hiển thị số gam lẻ trên trang chủ khi thiếu dữ liệu dinh dưỡng.
- Lệnh kiểm thử cục bộ gồm `node work/ai-demo-20/scratch/live31.cjs` với từng ca và cờ staging, `java` chạy LiveRead.java, `python work/ai-demo-20/scratch/live31_match.py`. [npm test](evidence/implement-live31-frontend.log) đạt 258/258, [mvnw.cmd -o test với 9 lớp mock](evidence/implement-live31-maven-green.log) đạt 52/52, [python -m unittest discover -s tests](evidence/implement-live31-ai-final.log) đạt 16/16. [Bộ scanner ngoại tuyến](evidence/implement-live31-scanner-final.log) đạt 39 bài và bỏ qua 11 ca HTTP của giao diện thử cũ. [git diff --check](evidence/implement-live31-diff.log).

### Vòng sửa sau review độc lập · M1

P10/P11 và U7. Health FastAPI thêm `expert_loaded` khi chạy V3.1, lấy từ trạng thái mô hình phụ đã nạp. Launcher vẫn phục vụ khi mô hình chính đúng phiên bản, đồng thời báo `DEGRADED` khi FoodDetector không có hoặc không nạp được. Trạng thái có ở lúc khởi động, mở lại và khi xem bằng STATUS_FOODAI.bat. Thông tin lỗi checksum cụ thể có trong log AI. V1 và V2 giữ định dạng health cũ. Phạm vi kiểm chỉ gồm FoodDetector. Luồng nhận diện, hợp đồng /predict và nhật ký giữ nguyên.

- [Hồi quy trước sửa](evidence/implement-m1-before.log) tái hiện lỗi checksum thật bằng tệp ONNX không khớp hash trong thư mục tạm. Health báo mô hình chính đã nạp nhưng thiếu trạng thái FoodDetector.
- `python -m unittest discover -v -s tests` trong venv AI đạt [18/18](evidence/implement-m1-ai.log). Kiểm checksum sai vẫn chạy, mô hình phụ hoạt động và định dạng V1 tương thích.
- `powershell.exe -NoProfile -NonInteractive -File tools/launcher/Test-Launcher.ps1` [đạt](evidence/implement-m1-launcher.log). Kiểm cả trạng thái suy giảm, phản hồi thiếu trường và sai phiên bản.
- [Kiểm phạm vi implement](evidence/implement-m1-scope.log). Phiên sửa dùng nhánh riêng `fix/ai-demo-20`.

### Vòng sửa 2/2 · H5

P11, AC2–AC3. Khi vùng đĩa có nhãn cục bộ đạt ngưỡng đang dùng (0,70), FoodDetector chỉ được ưu tiên nhãn khác nếu có hỗ trợ nhãn cục bộ hoặc nhóm tương ứng. Bánh căn 0,95 vẫn đứng chính, bánh khọt 0,70 nằm trong gợi ý thay thế. Khi FoodDetector hỗ trợ cả hai nhãn đang xét, giữ quy tắc ưu tiên hiện tại. Vùng mâm vẫn cần xác nhận và để trống gam.

- [Trước sửa](evidence/implement-h5-before.log): hồi quy đi qua `Scanner(image, "auto")` với hai đĩa, không có dự đoán toàn ảnh và chỉ một lượt FoodDetector. Cả hai đĩa nhận bánh khọt.
- [Sau sửa](evidence/implement-h5-ai.log): `python -m unittest discover -v -s tests` đạt 19/19. Đĩa đầu giữ bánh căn, đĩa thứ hai vẫn nhận bánh khọt khi xung đột với bánh cuốn thuộc danh sách FoodDetector. Khung, cờ xác nhận và số gam được kiểm ở cả hai đĩa. Bài này giả lập hộp phát hiện và vùng đĩa.
- [Scope implement](evidence/implement-h5-scope.log) kiểm hai tệp ứng dụng và test.

## Bước tiếp theo

Coordinator chạy checkpoint implement cho 11 bước của Plan §4 và phần sửa M1, H5. Sau khi đạt, giai đoạn test xử lý P1 theo §4a, chạy lại I2–I5 và hồi quy P8 trên môi trường phù hợp rồi cập nhật 05 và sổ Excel.

Dùng [ứng dụng chính](http://127.0.0.1:5500/) để thử. Cần bổ sung món canh và rau cụ thể từ nguồn danh mục đã duyệt để có thể lưu đúng các phần đó. Ưu tiên kiểm tra mâm góc nghiêng, bát rỗng và biến thể bánh mì trên bộ độc lập.

Task `ai-demo-20-acceptance` cần ảnh có nhãn từng phần, số cân và kích thước dụng cụ. Thư mục demo20/images rỗng, references.csv và weights.csv chưa có số đo. Cần tạo demo-v2.json từ dữ liệu cân rồi kiểm tập độc lập trước khi bật v2.

Cập nhật 2026-12-17, Codex.
