---
task: ai-demo-20
stage: review
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 17:01 +0700
content_hash: sha256:d63ee928b68f62a3
inputs:
  01-requirement.md: sha256:c063fdbbd8dfe3e3
  02-contract.md: sha256:234f16d06b11bc2c
  03-plan.md: sha256:eedf898ec451cf53
  04-impl-notes.md: sha256:4f8338f63d686f84
  05-test-report.md: sha256:abec10a2389bbc96
---

# ai-demo-20 · Review tích hợp V3.1 trên cổng 5500

## 1. Kết luận

Đạt, kèm lưu ý

Phạm vi kết luận là bản demo theo 03 §4a, §4b và Q2. Đã sửa H1–H3 và M1. Phiên review độc lập phát hiện thêm H4 và H5. Vòng 1/2 sửa ghép khung H4 ở test. Vòng 2/2 sửa phân xử nhãn H5 ở implement và chặn thiếu ảnh E2E ở test. Chưa đủ dữ liệu để công bố độ chính xác mô hình, nghiệm thu gam, mở rộng contract hay đề nghị phát hành v2. Bộ tích hợp Spring toàn dự án còn lỗi.

## 2. Phạm vi đã review

| Repo | Lệnh đối chiếu |
|---|---|
| foodAI, fix/ai-demo-20 tại 08952e4 so với origin/main | `git diff --merge-base origin/main`, `git ls-files --others --exclude-standard`, `git diff --check --merge-base origin/main` |

[Phạm vi](evidence/review-r2-scope.log) đạt với 46 tệp ngoài hồ sơ và không có thay đổi sau mốc test. [Kiểm khoảng trắng](evidence/review-r2-diff.log) không báo lỗi. Giữ nguyên checkout feat/ai-demo-20 và tách các đoạn đăng nhập theo §7. Khoanh riêng 9 bản sao công cụ workflow local qua scratch/workflow-local.exclude, đã [so nội dung với gốc](evidence/review-clean-inventory.log). Không đưa scratch, ảnh, tài khoản QA và log vào PR.

## 3. Kết quả theo danh sách

| Mục | Kết quả |
|---|---|
| Đúng yêu cầu | AC1 và AC2 kiểm thuật toán P1 và ánh xạ bánh mì. AC3 kiểm mâm, trùng nhãn và H4. AC4 kiểm ngưỡng và giữ null. AC5 kiểm lưu từng phần qua MySQL. AC6 kiểm v1 thiếu khung và URL. Nghiệm thu 5 ca thực địa thuộc ai-demo-20-acceptance. |
| Phạm vi | Gate trên worktree sạch. Chỉ thay ứng dụng, bộ test và hồ sơ task. |
| Contract | V3.1 trên máy demo có tranh, nhãn mở rộng và fallback mapping theo Q2. Không công nhận các phần này là yêu cầu v2. /health báo expert_loaded cho scanner. |
| Bất biến kiến trúc | Frontend gọi Spring, FastAPI kiểm HTTPS Cloudinary, nhật ký chỉ ghi sau xác nhận. [SQL](evidence/test-h5-sql.log) ghi hai phần phở 215,75 và 183,50 g riêng, cháo lòng giữ NULL. |
| Bảo mật | Kiểm chủ sở hữu, audit, định danh staging trước ghi. [MySQL cô lập](evidence/test-r1-p8-isolated.log) kiểm cả trường hợp từ chối và rollback. Không chạy migration staging. |
| Xử lý lỗi | M1 tái hiện [trước sửa](evidence/implement-m1-before.log), [sau sửa](evidence/implement-m1-launcher.log) báo DEGRADED khi FoodDetector không nạp được. |
| Hiệu năng | Thuật toán ghép giới hạn 5 phần thật, tối đa 32 tập con. Không suy tốc độ model từ test bộ chấm. |
| Chất lượng test | H1 tách đúng nhóm AC1 khỏi đúng nhãn AC4. H2 và H3 kiểm ngưỡng thập phân. [Kiểm bổ sung](evidence/review-h4-sweep.log) 14.184 phép so IoU và 150.000 phép so gam không lệch. Đây là dữ liệu tổng hợp. |
| Dễ đọc và nhất quán | Một hàm ghép tối đa số cặp rồi tổng IoU, không dùng khối lượng chọn cặp. [Ca cũ](evidence/review-clean-overlap.log) đảo 100 và 200 g. [Sau sửa](evidence/review-h4-overlap.log) đúng 3/3 cả hai thứ tự. [Đối chứng vét cạn](evidence/review-oracle.log) khớp 1.000 lượt. |
| Đối chiếu 04/05 | [Implement](evidence/implement-r2-verify.log) 7 lệnh, [test](evidence/test-r2-verify.log) 8 lệnh. AI 19, Node 260, Spring mục tiêu 65 đều đạt. [E2E và MySQL](evidence/test-h5-compare.log) 9/9 và 7/7 dòng của 3 bữa sau H5. H4 chỉ sửa bộ chấm offline, [chạy lại fixture](evidence/test-h5-p1.log). [Sổ Excel](evidence/test-h5-workbook.log) và [spec](evidence/review-r2-excel.log) 36 Pass, 5 Pending. Giữ lịch sử TC-DIARY31-15 trong 05. |

[Bộ tích hợp Spring đầy đủ trước hai vòng sửa](evidence/test-r1-integration.log) có 36/60 đạt, gồm RecognitionDemo 5/5. Còn 13 thất bại Profile, 10 lỗi Phase1 thiếu thủ tục và 1 DATA02 bỏ qua. Hai vòng sửa không đổi Java và SQL. Không kết luận đây là lỗi có sẵn trên main. Cần xử lý riêng trước khi xác nhận toàn hệ thống.

H5 đã [tái hiện](evidence/implement-h5-before.log) và [kiểm lại](evidence/test-h5-ai.log) ở nhánh tự dò mâm. Mô phỏng hai vùng cho kết quả bánh căn và bánh khọt, giữ gợi ý thay thế và không tự điền gam. [Mâm thật](evidence/test-h5-e2e.log) kiểm canh, rau, cá và thịt kho trứng. Không coi đây là đo độ chính xác bánh căn. Bộ E2E kiểm đủ bảy ảnh trước đăng ký QA, có hồi quy thiếu cấu hình và tệp.

## 4. Phát hiện

| Mức | Vị trí | Vấn đề | Đề xuất |
|---|---|---|---|
| Medium | work/ai-demo-20/scanner/check_live.py:31,53 và scanner-v3/benchmark.py:27,159 | Công cụ thử phụ thuộc thư mục mẫu riêng trên máy. | Cấu hình đường dẫn và kiểm quyền dùng ảnh trước khi công bố điểm. |
| Medium | work/ai-demo-20/scanner/check_live.py:11–21 | Công cụ thử cũ dùng proxy và chuyển hướng mặc định. | Chỉ dùng mẫu được phép và tắt proxy, chuyển hướng như benchmark.py trước khi chạy lại. |

## 5. Mô tả PR


**Tiêu đề đề xuất** — Tích hợp quét V3.1 và lưu từng phần ăn trên cổng 5500 (ai-demo-20)

- Một PR nháp vào main. Chạy START_FOODAI.bat, mở cổng 5500, thử một ảnh đơn và một mâm có món trùng tên. Chỉnh gam, đổi một món, bỏ chọn một phần, lưu và đăng nhập lại để đối chiếu từng dòng. Kiểm khung ở 390 và 1440 px.
- Bằng chứng AC và rủi ro theo mục 3. Máy mới cần Git LFS và tài sản phụ theo README. Không gửi mô hình ONNX ngoài repo, ảnh thử và tài khoản QA. Không bật v2 hoặc nhận đã đạt 9/10 mâm.
- Hoãn nghiệm thu AC1–4 và ảnh chỉ dụng cụ AC6 sang ai-demo-20-acceptance. Các ca TC-SCAN31-10 đến 13 và TC-GRAM31-09 cần ảnh độc lập, nhãn từng phần, số cân và kích thước vật chuẩn.

## 6. Ghi chú cho quy trình

Rà toàn bộ thay đổi theo từng nhóm ứng dụng, dịch vụ AI và công cụ thử. Kiểm lại trên worktree riêng. Chỉ dùng các bản sao công cụ local trùng nội dung với bản gốc. Không sao chép checkpoint từ nhánh khác. Không dùng ảnh tải xuống chưa xác minh quyền làm bằng chứng nghiệm thu.

## Bước tiếp theo

- Người duyệt kiểm 04, 05, 06 trên nhánh fix/ai-demo-20. Chỉ sau khi đủ ba phê duyệt mới push và mở PR nháp.
- Cập nhật 2026-12-17 16:44, Codex.
