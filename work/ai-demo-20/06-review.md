---
task: ai-demo-20
stage: review
status: draft
---

# ai-demo-20 · Review nhánh sạch

## 1. Kết luận

Chưa đạt

## 2. Phạm vi đã review

Nhánh fix/ai-demo-20 tại fd3a229. `git diff --merge-base origin/main`, `git ls-files --others --exclude-standard`, `git diff --check --merge-base origin/main`. [Scope](evidence/review-clean-scope.log) đạt cho 46 tệp ngoài hồ sơ. Chỉ scratch chưa theo dõi ngoài công cụ workflow cục bộ, không đưa vào PR.

## 3. Kết quả theo danh sách

| Mục | Kết quả |
|---|---|
| Đúng yêu cầu | H1, H2, H3 và M1 đã sửa. Còn H4 ở P1. |
| Phạm vi | Chỉ nhánh sạch, không đưa thay đổi đăng nhập vào PR. |
| Contract | Giữ giới hạn Q2 và nghiệm thu thật ở §4b. |
| Bất biến kiến trúc | Kiểm đường Spring, ảnh HTTPS, xác nhận trước ghi, NULL. |
| Bảo mật | MySQL kiểm định danh, thử từ chối quyền và audit trong RecognitionDemo. |
| Xử lý lỗi | FoodDetector sai checksum báo DEGRADED. |
| Hiệu năng | Bộ chấm chỉ có tối đa 5 phần thật một ảnh. |
| Chất lượng test | [Hồi quy](evidence/test-r1-p1.log) và [quét biên](evidence/review-clean-sweep.log) đạt nhưng chưa phủ H4. |
| Dễ đọc và nhất quán | Giữ một hàm ghép cho cả đúng nhãn và phân tích nhầm nhãn. |
| Đối chiếu 04/05 | [E2E](evidence/test-r1-compare.log) 9/9, 7/7 dòng. [Spring](evidence/test-r1-integration.log) 36/60, 13 thất bại, 10 lỗi, 1 bỏ qua. [Excel](evidence/review-clean-excel.log) 36 đạt, 5 chờ. |

## 4. Phát hiện

| Mức | Vị trí | Vấn đề | Đề xuất |
|---|---|---|---|
| High | frontend/tests/phase11-real-services.cjs:317–333,381–398 | H4. Hai phần phở chồng khung, tâm x 0,45 và 0,55 cùng y 0,5 cạnh 0,4. Dự đoán đúng cả hai vẫn bị đảo 100 và 200 g khi thay đổi thứ tự, vì ghép đủ cặp nhưng không ưu tiên IoU cao. [Tái hiện](evidence/review-clean-overlap.log) | Tối đa số cặp rồi tổng IoU, không dùng gam để chọn cặp. Kiểm đảo thứ tự. |

## 5. Mô tả PR

Chưa đề nghị mở PR.

## 6. Ghi chú cho quy trình

Reviewer độc lập phát hiện H4, coordinator tái hiện. Không quy lỗi bộ chấm thành lỗi lưu nhật ký.

## Bước tiếp theo

- Trở lại test để sửa H4 trong P1, sau đó review lại.
- Cập nhật 2026-12-17 16:22, Codex.
