---
task: ai-demo-20
title: Nhận diện 20 nhóm món và ước lượng gam trên mâm cơm
type: feature
stage: requirement
size: L
contract_change: yes
automation_mode: auto
affected: [foodai-ai-service, backend, Database, frontend, docs]
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 15:01 +0700
content_hash: sha256:c063fdbbd8dfe3e3
---

# ai-demo-20 · Nhận diện từng món trong ảnh mâm cơm

## 1. Mục tiêu

Người dùng chụp một ảnh, xem tên và vị trí từng phần ăn, kiểm tra số gam ước lượng rồi sửa hoặc xác nhận trước khi lưu. Nhóm demo dùng bộ dụng cụ cố định và cân mẫu.

## 2. Phạm vi

### Trong phạm vi

- Giữ 20 nhóm theo thứ tự trong catalog. Phân biệt bánh mì thịt và bánh mì không trong nhóm bánh mì khi nhìn rõ phần nhân hoặc ruột. Ghi nhận lỗi quét hiện có bằng ảnh gốc, kết quả mong đợi và kết quả thực tế.
- Nhận diện riêng từng phần ăn, kể cả hai phần cùng loại. Dùng đĩa, đũa hoặc muỗng đã đo làm vật chuẩn. Đối chiếu từng phần với khối lượng thực sau khi trừ bì.
- Hiển thị khung, tên, gam ước lượng theo từng phần và cho phép sửa, bỏ chọn, xác nhận.

### Ngoài phạm vi

- Dụng cụ bất kỳ chưa đo, món ngoài danh sách, nhận diện nguyên liệu bị che kín và cam kết độ chính xác tương đương cân.

## 3. Bối cảnh & nguồn đã đọc

| Nguồn | Điều rút ra |
|---|---|
| Yêu cầu nhóm ngày 15/12/2026 và AGENTS.md mục Dự án | Đã chốt bộ dụng cụ cố định và cân mẫu. Giữ luồng ảnh qua Spring. |
| foodai-ai-service/models/best.pt và Database/catalog/catalog-input.pending.json (bánh mì dòng 80) | SHA-256 khớp tài liệu, 20 tên lớp đúng thứ tự. Chỉ có banh_mi, thiếu lớp dụng cụ. |
| foodai-ai-service/app/predictor.py:6–55, main.py:177–210, schemas.py:30–42 | Duyệt nhiều khung, ngưỡng 0,25. POST /predict luôn gán estimatedGrams bằng null. |
| foodai-ai-service/tests/test_predict_contract.py:20–38 | Test dùng dự đoán giả lập cho khung sát biên và kiểm URL. Chưa đo độ chính xác ảnh thật. |
| backend/src/main/java/com/foodai/backend/service/RecognitionResultIngestionService.java:25–85 và RecognitionService.java:180–181,346–359 | Spring lưu tọa độ nhưng bỏ chúng khi trả danh sách cho giao diện. |
| frontend/js/core/recognition-flow.js:25–61, frontend/js/pages/recognition.js:26–53, frontend/js/events.js:640–656 | Đã chọn màn hình theo số phần và ưu tiên gam người dùng sửa. |

### Quyết định nghiệp vụ áp dụng

docs/mvp/AI-CONTRACT.md:3–9, MVP foodai-yolov8-v1 đang áp dụng, không có mã quyết định riêng. URL HTTPS qua Spring và khung chuẩn hóa theo tâm áp dụng cho AC1, AC3, AC6. Ánh xạ theo phiên bản và nhãn, không tự suy công thức từ tên chung áp dụng cho AC2. Xác nhận trước khi lưu và giữ NULL khi thiếu dinh dưỡng áp dụng cho AC5. Chưa có ngưỡng chất lượng được duyệt.

## 4. Submodule bị ảnh hưởng

| Thư mục | Ảnh hưởng | Lý do |
|---|---|---|
| foodai-ai-service | Có | Nhãn chi tiết, phát hiện nhiều phần và ước lượng gam |
| backend | Có | Trả vị trí từng phần cho client, bảo toàn lựa chọn |
| Database | Có | Đối chiếu ánh xạ phiên bản, biến thể và catalog |
| frontend | Có | Gắn khung với đúng phần và cho sửa từng phần |
| docs | Có | Đặc tả, bộ kiểm thử và kết quả đo |
| tools/launcher | Không | Giữ luồng khởi chạy |

## 5. Thay đổi API contract

- contract_change: yes. Bổ sung tọa độ từng phần trong phản hồi phiên nhận diện Spring và quy định cách biểu diễn biến thể bánh mì theo phiên bản ở POST /predict. Giữ estimatedGrams có thể null. Giữ tương thích các phiên cũ thiếu tọa độ.

## 6. Vùng rủi ro và bất biến bị chạm

- Kiểm Git LFS, phiên bản, thứ tự lớp, catalog, khung sát biên và test hợp đồng. Tách ảnh hiệu chỉnh khỏi ảnh đánh giá, kể cả ảnh khác góc của cùng khẩu phần. Không dùng confidence làm thước đo độ chính xác.
- Chỉ ghi test tích hợp sau khi xác minh staging theo Database/README.md và docs/mvp/E2E.md. Không reset DB dùng chung.

## 7. Tiêu chí chấp nhận

Giữ nguyên các ngưỡng đã duyệt. Chốt bộ ảnh trước khi đo và chạy cùng bộ trên bản gốc và bản mới. Báo lỗi theo món, bao gồm ảnh quét sai nhóm cung cấp.

| ID | Given / When / Then | Mức test |
|---|---|---|
| AC1 | Với 5 ảnh đơn độc lập mỗi nhóm, khi quét qua Spring, ít nhất 4/5 ảnh mỗi nhóm có đúng một kết quả đúng nhóm và khung giao trên hợp (IoU) với nhãn thật ≥ 0,5. Kiểm đủ 20 nhóm. | integration |
| AC2 | Với 5 ảnh rõ mỗi biến thể, khi quét, đúng ít nhất 4/5 mỗi loại. Với ảnh che kín nhân, chỉ báo bánh mì chung hoặc yêu cầu chọn. Không gán món cụ thể cho nhãn chung. | integration |
| AC3 | Với 10 ảnh mâm có 3–5 phần, gồm hai phần cùng loại và một mâm có cả hai biến thể, khi quét, ít nhất 8/10 mâm đúng trọn vẹn. Mỗi phần khớp một khung IoU ≥ 0,5 và đúng tên, không thừa hoặc trùng. Kiểm bằng mắt khung vẫn khớp khi đổi kích thước màn hình. | integration và manual để kiểm vị trí hiển thị |
| AC4 | Với ít nhất 3 phần cân độc lập mỗi nhóm, phủ cả ba loại vật chuẩn và ảnh nhiều món, khi quét thì ít nhất 80% tổng số phần đúng món và sai lệch tuyệt đối ≤ 25% khối lượng cân. Tính cả phần thiếu gam hoặc bỏ sót là trượt. Báo riêng từng loại dụng cụ. Không đưa dụng cụ vào danh sách ăn. | manual để đo và cân, integration để đối chiếu |
| AC5 | Khi thiếu vật chuẩn tin cậy, trả gam null và cho nhập tay. Khi sửa tên, gam hoặc loại một phần, các phần khác giữ nguyên. Trước xác nhận không ghi nhật ký. Sau xác nhận chỉ lưu phần đã chọn, giữ NULL cho dinh dưỡng thiếu. | integration |
| AC6 | Khi ảnh chỉ có dụng cụ, không trả món. Với khung sát biên, tọa độ nằm trong ảnh. Phiên cũ thiếu khung vẫn xem được. URL không tin cậy bị từ chối trước khi tải. | unit và integration |

## 8. Câu hỏi mở

Không có câu hỏi mới về yêu cầu khi đổi chế độ chạy. Giữ phạm vi nghiệm thu của 20 nhóm món.

## 9. Giả định

- Hai biến thể thuộc một trong 20 nhóm. Bộ chuẩn do nhóm xác nhận. Cần ghi kích thước thực, ảnh có nhãn vị trí và số gam từng phần trước khi đánh giá. Chưa có kết quả đo thực nghiệm.

## 10. Phát sinh

- Ngày 17/12/2026, người dùng yêu cầu dùng `wf-auto` để điều phối triển khai, kiểm thử và review sau khi thiết kế được duyệt lại. Dù task liên quan đến MySQL và mô hình, tự động hóa giúp kiểm tra lại từng vòng sửa bằng cùng một bộ lệnh. Vẫn phải xác minh staging trước khi ghi, giữ nguyên dữ liệu dùng chung và báo rõ các tiêu chí thiếu ảnh hoặc cân mẫu. Người duyệt vẫn quyết định việc chấp nhận kết quả trước khi mở PR.

- Người dùng yêu cầu tạo nhánh từ sungduyanh tại d0d67e8 và giữ nguyên thay đổi. Lệnh python .agents/scripts/scope.py ai-demo-20 --stage requirement báo 89 tệp ngoài phạm vi (evidence/requirement-scope.log). Đã đối chiếu với git status --porcelain -uall ngoài thư mục task (evidence/requirement-before.log, 82 tệp) và git diff --name-only main...d0d67e8 (evidence/requirement-inherited.log, 7 tài liệu). Không chỉnh các tệp này ở giai đoạn yêu cầu.

## 11. Size

- size: L do phối hợp mô hình, catalog, Spring và giao diện, có thay đổi hợp đồng.

## Bước tiếp theo

- Người duyệt chạy `python .agents/scripts/gate.py approve ai-demo-20 requirement` rồi mở lại contract bằng `python .agents/scripts/gate.py reopen ai-demo-20 contract`. Sau khi đối chiếu, duyệt lại bằng `python .agents/scripts/gate.py approve ai-demo-20 contract` vì đầu vào đã thay đổi.
- Bổ sung khối `automation-checks` vào kế hoạch trước khi duyệt lại plan. Chỉ giao việc tự động sau khi đủ ba phê duyệt thiết kế.
- Cập nhật lần cuối 2026-12-17 14:48, Codex.
