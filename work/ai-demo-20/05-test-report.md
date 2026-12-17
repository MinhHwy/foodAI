---
task: ai-demo-20
stage: test
owner: dyuuanq05
started_at: 2026-12-17 11:13
status: approved
approved_by: dyuuanq05
approved_at: 2026-12-17 17:01 +0700
content_hash: sha256:abec10a2389bbc96
inputs:
  01-requirement.md: sha256:c063fdbbd8dfe3e3
  02-contract.md: sha256:234f16d06b11bc2c
  03-plan.md: sha256:eedf898ec451cf53
  04-impl-notes.md: sha256:4f8338f63d686f84
---

# ai-demo-20 · Kiểm thử tích hợp Scanner V3.1

**Luồng demo V3.1 và hồi quy P8 đạt trong phạm vi đã chạy.** Hồi quy tích hợp toàn bộ còn lỗi Phase1 và Profile. Nghiệm thu độc lập chuyển sang ai-demo-20-acceptance theo Plan mới.

## 1. Môi trường

- Nhánh `fix/ai-demo-20` từ `origin/main` 4605b88, bản triển khai 8f0bd40 và thay đổi test P1. Checkpoint implement đã đạt. Không trộn thay đổi đăng nhập của nhánh gốc. Công cụ workflow và log cục bộ nằm ở checkout gốc.
- Windows, JDK 21, Node 24, Chrome qua Playwright. Dùng venv AI đã có trong PATH, tệp ONNX và vector CLIP cục bộ theo README. Máy mới cần chuẩn bị các tài sản này. Đã nạp biến DB và Cloudinary từ cấu hình riêng. Không ghi bí mật vào bản test hay Git.
- Đọc [định danh](evidence/test-identity.log) qua JDBC chỉ đọc bằng LiveRead.java cục bộ. Đúng `127.0.0.1:3306/foodai_staging`, DATABASE(), hostname, UUID máy và owner duy nhất trùng mốc đã lưu. Giữ validate, không reset, không chạy migration, không nạp fixture mới vào staging có dữ liệu. Tạo tài khoản và bữa QA riêng. Các bản ghi thử và ảnh đã upload không tự xóa.
- [START_FOODAI.bat](evidence/test-launch.log) với FOODAI_NONINTERACTIVE=1, web 5500, Spring 8081 vì 8080 đã có tiến trình khác, FastAPI 8000. V3.1, không mock. [Kiểm launcher](evidence/test-launcher.log) và [khởi động v1 riêng trong TestClient](evidence/test-v1.log) đạt. Không chạy lại toàn bộ kịch bản trình duyệt v1 lịch sử.
- `npm run test:e2e` trong frontend. Đặt FOODAI_REAL_SERVICES_E2E=true và các biến staging theo docs/mvp/E2E.md. FOODAI_E2E_CONFIG trỏ tới JSON riêng với demo20=true, database=foodai_staging, runId mới, frontend và backend là hai origin trên 127.0.0.1, channel=chrome, fixtures là thư mục ảnh, artifacts là thư mục đầu ra có sẵn. combo, tray và drawing là đường dẫn ảnh QA được phép upload. Tệp cấu hình, thông tin tài khoản và ảnh không đưa vào Git.

## 2. Kết quả theo tiêu chí chấp nhận

| AC | Bằng chứng và giới hạn | Kết quả |
|---|---|---|
| AC1 | I4 phở đơn và ảnh ghép qua Spring đạt. I1 cần 5 ảnh độc lập cho mỗi nhóm, 20 nhóm. P8 dry-run đạt, I1 thật chuyển sang task nghiệm thu. | Chưa nghiệm thu |
| AC2 | I3 bánh mì chung không tự gán foodId, PATCH thiếu lựa chọn trả 400. test_bread đạt với đầu vào giả lập. Chưa có 5 ảnh từng biến thể và ảnh che nhân. | Chưa nghiệm thu |
| AC3 | I2, I4, I5 kiểm hai phần phở, ảnh ghép 2 và 4 phần, mâm thật. Khung ảnh ngang mixed khớp sai lệch dưới 2 px ở 390 và 1440 px. Chưa có 10 mâm độc lập, cần kiểm mắt thêm ảnh dọc và ngang. | Đạt ca demo, chưa nghiệm thu |
| AC4 | test_reference_geometry kiểm tỷ lệ mặt nạ mẫu. [Dữ liệu](evidence/test-compare.log) có 0 ảnh demo20, 0/338 dòng net_g và 0/3 kích thước. Gam nhập tay không chứng minh sai số ước lượng. | Chưa đo |
| AC5 | I2, I3 và I5 kiểm sửa tên, sửa gam, bỏ chọn, giữ NULL, hai ngày, xác nhận lặp và đồng thời. Khớp SQL cả hai lượt. | Đạt các ca đã chạy |
| AC6 | I3 đọc phiên v1 thiếu khung. I4 ảnh trắng không có món. Unit chặn URL trước tải, kiểm khung biên và chỉ có dụng cụ. Thiếu ảnh dụng cụ thật. | Đạt một phần |

I1 được thêm vào phase11-real-services.cjs. Khi đủ dữ liệu, đặt acceptance trong cấu hình demo20 trỏ tới tệp JSON độc lập ngoài Git, chạy với Spring nối model v2. Mỗi dòng dữ liệu trong mảng gồm setup, file tương đối, kind (single, variant, hidden, tray, tools), reference khi có cân và items gồm label, box [tâm x, tâm y, rộng, cao] chuẩn hóa, grams nếu đã cân. Chỉ đưa ảnh được phép dùng Cloudinary vào manifest. Kiểm chia tách với tập train và hiệu chỉnh trước khi chạy. [Năm kiểm tra ghép](evidence/test-scorer.log) dùng dữ liệu tổng hợp, chưa đo chất lượng model. So v1 và v2 trên cùng tập còn chờ. Ngưỡng AC3 đã duyệt 8/10, mục tiêu người dùng 9/10.

P1 ở Plan §4a đã chạy qua chế độ `--scorer-fixture`. Danh sách sai dừng trước khi gọi scan. Bộ giả lập 122 mẫu chạy qua bộ chấm. Kiểm khung, nhãn sai, dư, thiếu, hai phần cùng nhãn và các biên IoU 0,5, gam sai lệch 25%, giá trị NULL. Fixture Playwright dùng phản hồi v1 thiếu cả bốn tọa độ, hiện Phở bò, giữ 100 g và 0 lớp phủ. [Log bộ chấm](evidence/test-split-p1.log) · [Log Playwright](evidence/test-split-e2e.log).

Vòng sửa sau review kiểm chính xác nhãn bánh mì cho AC4 và giữ quy tắc nhóm của AC1. Cả hai chiều nhầm bánh mì thịt và bánh mì không nhân vẫn đạt điểm nhóm AC1 nhưng trượt AC4. IoU dùng dung sai theo diện tích để xử lý sai số máy, gồm khung cạnh 0,015 và biên 0,5. Sai lệch 25% đạt ở cả hai phía, kể cả 100,16 → 125,20 và 75,12 g. Các ca ngay ngoài biên trượt. [Tái hiện trước sửa](evidence/test-r1-p1-red.log) · [Hồi quy sau sửa](evidence/test-r1-p1.log).

H4 được sửa trong lượt kiểm bộ chấm tiếp theo. Khi hai khung cùng nhãn chồng nhau, bộ chấm tìm số cặp tối đa rồi chọn tổng IoU cao nhất. Ca hai phần phở 100 g và 200 g cho cùng kết quả khi đảo thứ tự. Ca chỉ có một dự đoán phù hợp phần thứ hai vẫn ghép đủ hai phần. Khi đảo gam, ghép theo hình học vẫn giữ nguyên và cả hai phần bị tính sai gam. Cặp hòa IoU chọn ổn định theo tọa độ, nhãn, ID. Đã chạy lại toàn bộ fixture offline gồm các biên H2 và H3. Lần chạy Playwright, P8 và Spring ở §3–4 thuộc 6f589db. Thay đổi H4 chỉ tác động bộ chấm offline. [Tái hiện](evidence/test-h4-red.log) · [Hồi quy](evidence/test-h4-p1.log).

Vòng H5 trên 791af75 đã chạy 19 bài AI. Fixture H5 giả lập hai đĩa cho thấy bánh căn giữ nhãn có độ tin cậy cao khi nằm ngoài danh sách nhãn FoodDetector, trong khi món còn lại vẫn dùng kết quả FoodDetector. Tập nghiệm thu bánh căn thật vẫn chờ. P1 kiểm đủ 7 tệp ảnh của demo trước khi mở trình duyệt hoặc đăng ký. Ca offline kiểm đủ ảnh và thử thiếu cấu hình hoặc sai đường dẫn cho từng combo, mâm và tranh. [Kết quả AI](evidence/test-h5-ai.log) · [Hồi quy P1](evidence/test-h5-p1.log).

## 3. Kịch bản chất lượng đã phủ

| Kịch bản | Test | Kết quả |
|---|---|---|
| Quyền và cách ly phiên | sessionIsolationAndPersistence | Chủ 200, thiếu JWT 401, khác chủ và sai phiên 404, lượng 0 trả 400. Khóa tài khoản làm JWT cũ bị từ chối 401, CurrentFoodUser chặn riêng 403. |
| Audit từng lần đọc bữa | Cùng test | Chủ có HEALTH_ACCESS_ALLOWED, khác chủ 404 có HEALTH_ACCESS_DENIED. Giả lập adapter lỗi trả 503 cho cả hai. Luồng này dùng chủ sở hữu, chưa có kiểm thử riêng về rút consent của bên thứ ba. |
| Lặp và tranh chấp | simultaneousReviewHasOneWinner, sessionIsolationAndPersistence | Hai PATCH 120 và 240 g cho một phần, đúng một 200 và một 409. SQL khớp bên thắng. POST lặp 409, chỉ một dòng. |
| Xác nhận nhiều phần | unknownGramsAndUnselectedRowsStayNull, saveScan | Đổi món và từ chối phần kia giữ NULL gam và kcal. Khi lượng thứ hai sai, không gửi PATCH hay POST. Nhấp hai lần chỉ gửi một POST. |
| Đăng nhập lại | [Lượt 1](evidence/test-e2e-1.log), [lượt 2](evidence/test-e2e-2.log) | Mỗi lượt 7 ảnh và 1 ca đăng nhập lại đạt. Lượt sau bổ sung đổi món và biên trên. Đủ ba bữa mỗi lượt. Hai lần không phải phép đo 100 lần. |

[MySQL lượt 1](evidence/test-sql-1.log), [lượt 2](evidence/test-sql-2.log) và [so tự động](evidence/test-compare.log) khớp 14/14 dòng của 6 bữa, 12 lượng cụ thể và 2 NULL. Đã so ID dòng, bữa, phần nhận diện, món, tên, gam và kiểm phần chưa xác nhận không sinh dòng. Lượt 2 có hai phần phở 215,75 và 183,5 g trong bữa 133. Dòng 153 đổi Bánh bao thành Gỏi cuốn giữ 183,5 g, dòng 154 Cháo lòng vẫn NULL. Dòng 148 kiểm sửa 0,01 → 111,11 → 0,01 g. Tranh và nhãn ngoài 20 chỉ là demo theo Q2.

Lượt trước trên nhánh PR đạt 9/9 ca gồm 7 ảnh, đăng nhập lại và một ca UI v1. So tự động Playwright với truy vấn JDBC xác nhận 7/7 dòng của 3 bữa, 6 giá trị gam và 1 NULL. [Đối chiếu tự động](evidence/test-split-compare.log). Có một lượt chạy trễ sau khi dừng launcher báo mất kết nối và không được tính là đạt. Log lượt đó được lưu riêng. [Playwright](evidence/test-split-e2e.log) · [MySQL chỉ đọc](evidence/test-split-sql-rerun.log) · [Lượt trễ](evidence/test-split-e2e-deferred.log).

Vòng sửa sau review chạy trên 6f589db và bộ test P1 cập nhật. E2E 9/9. Đọc lại MySQL khớp 7/7 dòng của 3 bữa, 6 lượng cụ thể và 1 NULL. [Playwright](evidence/test-r1-e2e.log) · [MySQL chỉ đọc](evidence/test-r1-sql.log) · [Đối chiếu](evidence/test-r1-compare.log).

Lượt H5 trên 791af75 đạt 9/9 ca qua launcher, gồm bảy ảnh thử (có mâm thật từ lượt trước), UI v1 và đối chiếu nhật ký sau đăng nhập lại. JDBC chỉ đọc khớp 7/7 dòng của 3 bữa và giữ 1 lượng NULL. Thay đổi H5 và bước kiểm tệp ảnh không sửa mã Spring, DB hoặc P8. Kết quả Spring đầy đủ và P8 bên dưới dùng bằng chứng từ lượt trước trong phiên này. [E2E](evidence/test-h5-e2e.log) · [Định danh staging](evidence/test-h5-identity.log) · [Đối chiếu JDBC](evidence/test-h5-compare.log).

## 4. Toàn bộ bộ test tích hợp

- `mvnw.cmd -o -Dtest=RecognitionDemoIntegrationTest test` lần đầu [3 đạt, 1 lỗi](evidence/test-new.log). Sau khi thêm ca đổi món và NULL, bộ đầy đủ có 4/5 ca mới đạt, 1 lỗi P8.
- Lần trước trong backend chạy `mvnw.cmd -o "-Dtest=*IntegrationTest" "-Dhikaricp.configurationFile=<scratch>/hikari-qa.properties" test`. [Log đã lọc](evidence/test-integration.log). 78 giây, **60 ca, 35 đạt, 13 thất bại, 11 lỗi, 1 bỏ qua**. Auth 9/9, Nutrition 18/18, Profile 4/17, Phase1 0/10, RecognitionDemo 4/5, DATA02 0/1 chưa opt-in DB riêng. Không bật kết nối DATA02 yêu cầu URL múi giờ UTC khác với URL đã xác minh.
- Lượt trước chạy cùng lệnh trên nhánh PR. **60 ca, 36 đạt, 13 thất bại, 10 lỗi, 1 bỏ qua**. Auth 9/9, Nutrition 18/18, Profile 4/17, Phase1 0/10, RecognitionDemo 5/5, DATA02 0/1 chưa opt-in. Nhóm lỗi toàn suite vẫn giống lượt trước ngoài P8 đã đạt. [Log lọc](evidence/test-split-integration.log).
- P8 có cả 15 ca MySQL cô lập đạt, gồm hai cấu trúc bảng, định danh sai, dry run, chạy lặp và xung đột. Spring staging chạy thêm dry run nguyên bản, rollback và giữ nguyên mapping. Harness dùng cổng loopback riêng, thay đúng giá trị điều kiện cổng khi chạy trên instance tạm. [Log cô lập](evidence/test-split-p8-isolated.log).
- Vòng sửa sau review chạy cùng suite Spring. **60 ca, 36 đạt, 13 thất bại Profile, 10 lỗi fixture Phase1, 1 DATA02 bỏ qua**. RecognitionDemo 5/5 và hồi quy MySQL cô lập 15/15. Đây là kết quả vòng hiện tại. [Spring](evidence/test-r1-integration.log) · [MySQL cô lập](evidence/test-r1-p8-isolated.log).
- Giới hạn chờ khóa cho riêng kết nối test bằng `connectionInitSql=SET SESSION innodb_lock_wait_timeout=3`. Hai lần ở cấu hình mặc định bị dừng sau khi tái hiện chờ khóa 50 giây. Cách đặt qua Spring Hikari bị từ chối do pool đã khởi tạo, không tính lượt lỗi cấu hình đó. Không thay đổi timeout toàn MySQL hay nới điều kiện kiểm tra. Bản gốc cục bộ test-integration-fast.log có thông tin do MockMvc in khi lỗi, không chia sẻ. [Khóa](evidence/test-lock.log) trên users.PRIMARY.
- Lượt trước có [Frontend](evidence/test-frontend.log) `npm test` 260/260, [AI](evidence/test-ai.log) `python -m unittest discover -v -s tests` 17/17. [Biên nhập gam](evidence/test-grams.log) đạt cả bốn điểm, biên trên chỉ kiểm preflight.
- Lượt trước có [Backend ngoài tích hợp](evidence/test-java.log) `mvnw.cmd -o "-Dtest=*Test,!*IntegrationTest,!*E2E*Test,!*Staging*Test" test` 609/614. [Database](evidence/test-database.log) `python -m unittest discover -s tests` 81/83. Cùng tên 7 ca trong [đối chiếu main của 04](evidence/implement-pr-compare.log). Chưa chạy lại baseline trong 05. Không quy 24 ca tích hợp lỗi cho main.
- `python .agents/scripts/scope.py ai-demo-20 --stage test` [đạt ở checkout duyệt](evidence/test-scope.log). [git diff --check origin/main](evidence/test-diff.log) ở nhánh tách đạt.

## 5. Bộ test case Excel

[Spec](testcases.json) · [Bộ riêng](testcases.xlsx) · [Sổ tổng](../../docs/QA/Test_Cases.xlsx) · [validate, build, merge](evidence/test-h5-xlsx.log) · [Đọc lại](evidence/test-h5-workbook.log)

| Chức năng | Tổng | Pass | Fail | Pending |
|---|---:|---:|---:|---:|
| SCAN31 | 16 | 12 | 0 | 4 |
| GRAM31 | 9 | 8 | 0 | 1 |
| DIARY31 | 16 | 16 | 0 | 0 |
| Tổng | 41 | 36 | 0 | 5 |

Chờ TC-SCAN31-10 đến 13 lần lượt cho 20 nhóm, biến thể bánh mì, mâm, dụng cụ thật và TC-GRAM31-09 cho phần cân độc lập. Các ca này thuộc ai-demo-20-acceptance, cần dữ liệu ngoài Git. TC-DIARY31-15 chuyển từ Fail sang Pass sau hồi quy P8 theo Plan. Bản sổ trước merge trùng hash sổ bản commit c93b9c7 trên nhánh PR. Sổ chỉ thống kê phạm vi chức năng task, không cộng toàn bộ bài hồi quy ngoài phạm vi.

## 5b. Lỗi sản phẩm tìm thấy

Không có lỗi sản phẩm mới được xác nhận trong các ca V3.1, P1 và P8 của lượt này. H1–H4 là lỗi bộ chấm đã sửa và kiểm hồi quy trong §2. H5 có fixture AI hồi quy tại §2. Phần §6 ghi các lỗi chưa xử lý ở bộ tích hợp.

BUG-DIARY31-15 (High, P8) của lượt trước đã được kiểm lại. Lỗi `Unknown column 'server_uuid' in 'where clause'` và ca lỗi MySQL 1137 với bảng tạm đã được xử lý trong 8f0bd40. Dry run đạt với bảng chỉ có owner. Fixture cô lập xác nhận các nhánh từ chối định danh sai và rollback. [Log Spring](evidence/test-split-integration.log) · [Log MySQL cô lập](evidence/test-split-p8-isolated.log).

## 6. Test không ổn định hoặc bị skip

- Bộ Phase1 có 10 lỗi thiết lập do không có thủ tục _phase1_assert_scope. Không cài fixture dành cho DB mới vào staging hiện hữu. Idempotency và xung đột mapping đã chạy trên MySQL cô lập.
- 13 ca Profile trả 503 khi test tạo người dùng trong giao dịch chưa commit và audit chạy REQUIRES_NEW cần khóa tham chiếu đến users. Đã thấy chờ S/X trên khóa chính. Đây là nghi vấn về cách chuẩn bị dữ liệu của bộ test, chưa kết luận sản phẩm ngoài luồng scanner. Cần kiểm bằng fixture đã commit riêng. DATA02 bỏ qua như mục 4.
- I1 chưa chạy ảnh độc lập. Không tính ảnh ghép, tranh hoặc khung mô phỏng vào mốc chấp nhận. Không khẳng định toàn bộ API v2, ước lượng gam hay độ ổn định 100 lần đạt.

## 7. Phát sinh

P8 đã kiểm trên staging chế độ dry-run và trên instance MySQL cô lập. Hai bộ Profile và Phase1 cần xem xét riêng trước khi kết luận toàn bộ tích hợp đạt. Giữ hạn chế phát hành ở Q2 của 03. Không mở rộng scope để sửa Profile, Phase1 hoặc DATA02 trong giai đoạn test.

## Bước tiếp theo

- Coordinator kiểm các log và chạy checkpoint test theo Plan. Đối chiếu lỗi Phase1 và Profile trong review. Người duyệt xem kết quả 04, 05, 06 trước khi gửi PR.
- Bàn giao các ca I1 thật và hiệu chỉnh v2 sang task ai-demo-20-acceptance.
- Cập nhật 17/12/2026, Codex.
