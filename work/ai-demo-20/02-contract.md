---
task: ai-demo-20
stage: contract
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 15:02 +0700
content_hash: sha256:234f16d06b11bc2c
inputs:
  01-requirement.md: sha256:c063fdbbd8dfe3e3
---

# ai-demo-20 · API contract

## 1. File đã sửa trong submodule contract

- docs/mvp/AI-CONTRACT.md, mục Demo 20 món. Không cần đổi foodai-ai-service/app/schemas.py vì AiPrediction đã có đủ trường. Các quy tắc v2 là yêu cầu đầu ra của dịch vụ, schema hiện tại vẫn chấp nhận v1.

## 2. Thay đổi

| Endpoint | Thao tác | Tương thích | Tóm tắt |
|---|---|---|---|
| POST /predict | Sửa | Không phá vỡ cấu trúc | Phiên bản mới, nhãn bánh mì chi tiết, gam và khung từng phần |
| POST /api/v1/recognitions/sessions | Sửa schema chung | Không phá vỡ | Giữ 201 và items rỗng khi tạo |
| GET /api/v1/recognitions/{sessionId} | Sửa | Không phá vỡ | Bổ sung bốn trường khung tùy chọn trên Item |
| PATCH /api/v1/recognitions/{sessionId}/items/{itemId}/review | Sửa | Không phá vỡ | Trả toàn phiên với khung gắn theo ID sau khi sửa hoặc bỏ một phần |

## 3. Chi tiết từng endpoint

Theo docs/mvp/AI-CONTRACT.md mục 1 (FastAPI), 2 (tọa độ), 3 (Create, GET, Review), 4 (lỗi Spring). Có ví dụ JSON cho từng route. Không thay đổi callback nội bộ, upload hay API ghi nhật ký. Đối chiếu RecognitionController, RecognitionService, RecognitionResultIngestionService, CurrentFoodUser, SecurityConfig, DTO yêu cầu và phản hồi, FoodApiExceptionHandler và app/main.py.

## 4. Thay đổi phá vỡ và client bị ảnh hưởng

Không có thay đổi phá vỡ định dạng. Spring tra cứu theo phiên bản và nhãn. Cần chuẩn bị ánh xạ v2 trước khi bật dịch vụ v2, kể cả 19 nhóm còn lại. Frontend vẫn hiện danh sách nếu thiếu khung. Có thể quay lại v1 mà không đổi API.

## 5. Đối chiếu tiêu chí chấp nhận

| AC | Endpoint phục vụ |
|---|---|
| AC1 | POST /predict và GET phiên cung cấp nhãn, phiên bản, khung để đối chiếu 20 nhóm |
| AC2 | POST /predict và GET phiên phân biệt hai biến thể, giữ nhãn chung khi bị che |
| AC3 | GET và PATCH giữ ID riêng, kể cả khi trùng nhãn. Mục 2 quy định vị trí hiển thị |
| AC4 | POST /predict trả gam từng phần, loại dụng cụ. Đo sai số trên ảnh cân thật ở giai đoạn test |
| AC5 | GET cho phép thiếu gam. PATCH xác nhận, sửa hoặc từ chối độc lập. Ghi nhật ký riêng sau xác nhận |
| AC6 | POST /predict trả mảng rỗng hoặc lỗi URL theo tình huống. GET hỗ trợ khung sát biên và phiên cũ |

## 6. Kiểm tra đã chạy

| Lệnh | Kết quả | Log |
|---|---|---|
| foodai-ai-service/venv/Scripts/python.exe -B work/ai-demo-20/scratch/validate.py | 11 ví dụ JSON hợp lệ, khớp schema FastAPI, khung đúng biên, sửa phần 41 giữ phần 42 | evidence/contract-validate.log |
| Trong foodai-ai-service, venv/Scripts/python.exe -B -m unittest discover -s tests | 5/5 test hiện có đạt | evidence/contract-tests.log |
| python .agents/scripts/scope.py ai-demo-20 --stage contract | Đúng phạm vi so với mốc requirement | evidence/contract-scope.log |

Đây là kiểm tra ví dụ và hồi quy hiện tại. Chưa chạy tích hợp Spring v2 hoặc đo ảnh thực.

## 7. Câu hỏi mở

Q1 [không chặn] Có dùng foodai-yolov8-v2 cùng banh_mi_thit và banh_mi_khong như đề xuất không? Mặc định khi duyệt là dùng bộ tên này, giữ banh_mi khi chưa rõ nhân. Đổi tên sẽ ảnh hưởng dữ liệu ánh xạ và kiểm thử.

## 8. Phát sinh

- HealthDataAccessConfiguration hiện không liệt kê RecognitionController. Các route hiện hữu dùng CurrentFoodUser và truy vấn theo chủ phiên, trả 404 khi truy cập chéo. Cần đối chiếu phạm vi bảo vệ và kiểm thử quyền ở plan, không coi các route này đã có audit của nhóm nhật ký. Không thêm route hay quyền chia sẻ.
- Các thay đổi chưa commit trước task được giữ nguyên. Log và script kiểm tra cục bộ nằm trong work/ai-demo-20.

## Bước tiếp theo

- Đang chờ người duyệt xem tên phiên bản, nhãn và các ví dụ.
- Chạy `python .agents/scripts/gate.py approve ai-demo-20 contract` trước giai đoạn plan.
- Cập nhật lần cuối 2026-12-15 19:34, Codex.
