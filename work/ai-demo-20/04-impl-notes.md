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
| P2 | Đã tích hợp ứng viên 25 lớp, chờ tập nghiệm thu | Kiểm cục bộ với 1.310 ảnh val và 2 mâm ngoài tập. Chưa bật v2 | evidence/implement-v2-val.log |
| P3 | Đã viết công cụ, chờ cân | unittest sửa lỗi kiểu NumPy, chạy lại đạt | evidence/implement-final-ai.log |
| P4 | Xong phần code | unittest test_demo_v2 đạt | evidence/implement-final-ai.log |
| P5 | Xong phần code | unittest test_predict_contract đạt | evidence/implement-final-ai.log |
| P6 | Xong phần code | Maven mock 62/62 đạt | evidence/implement-final-backend.log |
| P7 | Xong phần code | npm ci --ignore-scripts rồi npm test 254/254 | evidence/implement-final-frontend.log |
| P8 | Đã viết SQL, chưa chạy MySQL | Đối chiếu tĩnh SHA, 20/25 lớp và 22 nhãn Spring/SQL đạt | evidence/implement-P8.log |
| P9 | Chờ dữ liệu và giai đoạn test | Thiếu ảnh nghiệm thu, kích thước chuẩn và số cân | — |

## 2. File đã thay đổi

Nhánh feat/ai-demo-20. Tổng cộng 16 file sản phẩm, tài liệu và test trong phạm vi.

| Thư mục | File |
|---|---|
| foodai-ai-service | README.md, models/demo-v2.pt, app/main.py, app/demo_v2.py, tools/calibrate.py, tests/test_demo_v2.py, tests/test_predict_contract.py |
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

## Bước tiếp theo

P2–P3 cần ảnh thật có nhãn riêng từng phần, ưu tiên mâm, hai loại bánh mì, đĩa và đũa. Thư mục demo20/images rỗng, references.csv và weights.csv chưa có số đo. Chưa tạo demo-v2.json. Cần hiệu chỉnh từ cân mẫu và kiểm tập độc lập trước khi bật v2 theo P9.

Cập nhật 2026-12-16, Codex.
