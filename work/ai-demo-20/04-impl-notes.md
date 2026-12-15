---
task: ai-demo-20
stage: implement
status: draft
owner: dyuuanq05
started_at: 2026-12-15 19:45
---

# ai-demo-20 · Implement

## 1. Tiến độ

| Bước | Trạng thái | Kiểm tra | Log |
|---|---|---|---|
| P1 | Chờ test | phase11-real-services.cjs thuộc integration-test | — |
| P2 | Chờ dữ liệu | Giữ nguyên v1. Chưa có ảnh train hoặc mô hình v2 | — |
| P3 | Đã viết công cụ, chờ cân | unittest sửa lỗi kiểu NumPy, chạy lại đạt | evidence/implement-final-ai.log |
| P4 | Xong phần code | unittest test_demo_v2 đạt | evidence/implement-final-ai.log |
| P5 | Xong phần code | unittest test_predict_contract đạt | evidence/implement-final-ai.log |
| P6 | Xong phần code | Maven mock 62/62 đạt | evidence/implement-final-backend.log |
| P7 | Xong phần code | npm ci --ignore-scripts rồi npm test 254/254 | evidence/implement-final-frontend.log |
| P8 | Đã viết SQL, chưa chạy MySQL | Đối chiếu tĩnh SHA, 20/25 lớp và 22 nhãn Spring/SQL đạt | evidence/implement-P8.log |
| P9 | Chờ dữ liệu và giai đoạn test | Chưa có trọng số, ảnh và số cân thật | — |

## 2. File đã thay đổi

Nhánh feat/ai-demo-20. Tổng cộng 15 file sản phẩm, tài liệu và test trong phạm vi.

| Thư mục | File |
|---|---|
| foodai-ai-service | README.md, app/main.py, app/demo_v2.py, tools/calibrate.py, tests/test_demo_v2.py, tests/test_predict_contract.py |
| backend | RecognitionResponse.java, RecognitionResultIngestionService.java, RecognitionService.java, OwnershipTest.java, RecognitionResultIngestionServiceTest.java |
| frontend | js/pages/recognition.js, css/pages/recognition.css, tests/mvp-integration.test.cjs |
| Database | catalog/ai-demo-20.sql |

python .agents/scripts/scope.py ai-demo-20 --stage implement đạt (evidence/implement-scope.log). Hai file model và workbook còn thiếu như dự kiến. git diff --check trên các đường dẫn đã sửa đạt (evidence/implement-diff.log).

## 3. Kết quả test cuối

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

Không đổi schema. Chỉ kiểm tĩnh script MySQL cho 22 nhãn, chưa kết nối hoặc ghi staging. Script mặc định rollback, dùng khóa catalog PUBLISHED và yêu cầu định danh staging độc lập. Cần xác nhận khóa hai biến thể, không dùng món bánh mì có nhân cho nhãn chung. Kiểm xung đột, chạy lại và rollback ở P8 trên môi trường được xác minh.

## 5. Ghi chú cho người review

Theo 01, 02 và 03 đã duyệt, giữ v1 làm mặc định. AC1–3 và AC6 có test nhãn, ID, khung và luồng HTTPS. AC4–5 có test tính gam, thiếu chuẩn, quyền chủ phiên và giữ phần còn lại. Các ca giả lập không chứng minh độ chính xác thực tế. Không thay đổi cơ chế ghi nhật ký.

Đã thử best.pt thật với ảnh PNG trắng 640×480 qua TestClient /predict, giả lập tải HTTP, nhận banh_bao 0,4184. Chạy predict_food ở 0,25 trên ảnh trắng, xám, đen cho ba kích thước 640×480, 480×640, 640×640 thì 8/9 ảnh bị nhận nhầm banh_bao. Xem evidence/implement-P2-v1.log và implement-P2-blank.log. Bổ sung ảnh âm tính vào hướng dẫn, không thay ngưỡng v1 theo mẫu nhỏ này.

## 6. Phát sinh

Nhóm chuẩn bị dữ liệu sau. Chưa huấn luyện hoặc nghiệm thu trên ảnh thật. Công cụ cần ít nhất ba lần bày hiệu chỉnh độc lập cho mỗi nhãn muốn ước lượng, tách riêng tập nghiệm thu. Các tỷ lệ hình học chưa đủ loại trừ mọi trường hợp dụng cụ bị che hoặc khác kích thước. V2 dùng 400 cho ảnh quá lớn theo contract, giữ 413 ở v1.

P1 và phần integration-test của P8, P9 dành cho giai đoạn test theo wf-implement. Không đưa script scratch hoặc bản đối chứng vào commit. Lệnh dọn thư mục đối chứng bị chặn bởi chính sách thực thi, bản sao còn ở scratch/baseline.

## Bước tiếp theo

Đang chờ dữ liệu P2–P3. Tiếp tục implement từ bộ ảnh có nhãn, kích thước dụng cụ và số cân từng phần theo foodai-ai-service/README.md. Chỉ duyệt implement khi có trọng số v2 và bản hiệu chỉnh đã kiểm. Sau đó thực hiện kiểm thử tích hợp và workbook ở test.

Cập nhật 2026-12-15 19:56, Codex.
