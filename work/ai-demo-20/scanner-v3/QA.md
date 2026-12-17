# Kiểm chứng cục bộ Scanner V3 · 16/12/2026

Số liệu bên dưới là mốc V3. [Kết quả kiểm lại V3.1](UPDATE-3.1.md) gồm kiểm tra ảnh thật, 100 lần quét tranh 2D và các giới hạn còn lại.

Chỉ dùng 127.0.0.1:8003. Bộ 121 ảnh là bộ hồi quy đã dùng khi phát triển. Kết quả ở đây không ước lượng độ chính xác trên người dùng mới. Ma trận gồm 50 tình huống, mỗi dòng có thể gồm nhiều mẫu. Ô chờ hoặc thiếu dữ liệu không tính là đạt.

## Chạy lại

Chạy máy chủ theo README. Từ gốc repo, trong PowerShell dùng Python có requests và Pillow.

```powershell
$qa = 'work/ai-demo-20/scanner-v3'
$log = 'work/ai-demo-20/evidence/implement-v3-qa'
python -u "$qa/benchmark.py" 2>&1 | Tee-Object "$log-compare.log"
python -u "$qa/benchmark_trays.py" 2>&1 | Tee-Object "$log-trays.log"
node "$qa/test_ui.cjs" 2>&1 | Tee-Object "$log-ui.log"
python -u "$qa/test_api.py" 2>&1 | Tee-Object "$log-api.log"
python -u "$qa/benchmark.py" --repeat 100 --cached 2>&1 | Tee-Object "$log-cached.log"
python -u "$qa/benchmark.py" --repeat 100 --sample tray 2>&1 | Tee-Object "$log-refresh.log"
```

Đọc 121 dòng đầu của E:/FoodAI-data/evaluation-v2/ab-nem.json và ảnh ở sources-v2/photos. Đổi thư mục bằng --root. Bốn ảnh minh họa ở Downloads có mẫu tên trong benchmark.py. Đối chứng lấy từ evidence/implement-scanner-compare.log nếu còn. Chạy test_api.py trực tiếp, hoặc đặt SCANNER_LIVE=1 khi khám phá test. Thiếu ảnh thì phải khôi phục bộ thử trước khi so số.

- Khớp nhóm yêu cầu đúng một thẻ, nhãn đúng sau gộp 3 lớp bánh mì. Thẻ dư, thiếu hoặc chưa rõ đều trượt. Khớp chính xác giữ nguyên tên lớp. Chưa chấm mask IoU hoặc thành phần dinh dưỡng.
- Độ trễ tính từ máy khách gửi POST đến khi giải mã JSON, trung vị và p95 lấy theo thứ hạng làm tròn lên. Máy chủ có thể đang xử lý việc khác. Không so thành tốc độ toàn website.
- Mỗi lượt lặp so toàn bộ danh sách foods với lần tham chiếu, gồm thứ tự, khung, điểm và mặt nạ. Bắt buộc đúng cờ cached. Mỗi lượt không cache dùng refresh=true. Phép thử này chỉ xét cùng máy và cùng phiên.
- Hai ảnh mâm thật ban đầu và mười mâm Wikimedia đã được dùng phát triển. Khi đánh giá trên mâm mới, đánh dấu trước tâm từng phần. Đạt tách vùng nếu mỗi tâm chỉ thuộc một vùng chính và không có vùng chính dư. Chấm tên món riêng. Mười ảnh composite*.jpg có khung và tên vẽ sẵn nên loại khỏi phép đo này.

## Kết quả

### Kết quả trên máy demo

Đối chiếu với [log V2.5](../evidence/implement-scanner-compare.log) và [121 lần quét mới](../evidence/implement-v3-release-compare.log). Đúng nhóm từ 80/97 lên 86/97, tăng 6,19 điểm phần trăm. Số lỗi nhóm giảm từ 17 xuống 11. Trong đó 77 ảnh món đơn có ít nhất một thẻ cần xác nhận. Đo chính xác biến thể riêng, đặc biệt bánh mì. Giữ 24/24 nền không báo món.

Lần chạy này có trung vị 972,8 ms, p95 3.037,8 ms. Lần ghi V2.5 trước đó có trung vị 882 ms, p95 2.154 ms. Máy có tải khác nhau, cách lấy p95 của bản cũ dùng chỉ số 114 trong 121 ảnh, bản mới dùng thứ hạng 115. Chưa chứng minh tăng tốc quét mới. [Thử ghép lô](../evidence/implement-v3-batch.log) cho bốn vùng ở 416 px chậm hơn quét lần lượt, trung vị 393,4 so với 364,1 ms trên năm lượt sau khởi động, một số dự đoán cũng thay đổi. Giữ xử lý tuần tự.

[Đo lại theo mâm](../evidence/implement-v3-release-trays.log) sau khi chỉnh trên cùng 10 ảnh. Tự động ghép đúng 13/36 tâm, ép mâm 26/36. Cả hai đạt trọn 3/10 mâm. Đếm vùng chưa biết tên nếu đúng vị trí. Không dùng số này làm độ chính xác tên món. [Xem nguồn và cách chấm](TRAYS.md).

[Cache](../evidence/implement-v3-release-cached.log) có trung vị 2,55–3,99 ms trên ba tệp. [Lần chạy không cache đầu tiên](../evidence/implement-v3-qa-refresh.log) dùng bản trước khi bổ sung đĩa nghiêng và quét lại ROI, đạt 100/100 trên từng ảnh nem, phở, mâm. So mã băm danh sách foods của ba tệp với phiên cuối. [Lặp mâm bản cuối](../evidence/implement-v3-release-refresh.log) dùng refresh=true. Cả 100 lần trả về cùng danh sách, trung vị 1.936,76 ms, p95 5.589,81 ms. Lượt chậm nhất 11.856,52 ms. Có lúc thử nhiều ứng dụng đồng thời. [Đối chiếu mã băm qua ba phiên](../evidence/implement-v3-release-restart.log).

Các log nằm tại work/ai-demo-20/evidence trên máy này. Mở [unit](../evidence/implement-v3-release-unit.log), [HTTP](../evidence/implement-v3-release-api.log), [Chrome](../evidence/implement-v3-release-ui.log), [trước demo](../evidence/implement-v3-release-preflight.log) và [AI service](../evidence/implement-v3-release-service.log).

## Ma trận nghiệm thu

|Mã|Tình huống và điều kiện đạt|Bằng chứng hoặc trạng thái|
|---|---|---|
|A01|Nem nướng từng nhầm bánh xèo, đúng một nhãn nem_nuong|Đạt HTTP|
|A02|Phở bò, đúng một nhãn pho_bo|Đạt HTTP|
|A03|97 ảnh đơn, ít nhất 85 đúng nhóm|Đạt 86/97 (88,66%)|
|A04|97 ảnh đơn, chấm giữ nguyên nhãn|82/97 (84,54%)|
|A05|5 ảnh bánh mì chung, chấm tên gốc|4/5|
|A06|5 ảnh bánh mì thịt, chấm từng loại|1/5, còn yếu|
|A07|2 ảnh bánh mì không, chấm từng loại|1/2, chưa đủ mẫu|
|A08|24 ảnh âm, không trả thẻ nào|Đạt 24/24|
|A09|Đếm ảnh không có thẻ và ảnh thừa thẻ trong 97 mẫu|3 ảnh không thẻ, 1 ảnh thừa thẻ|
|A10|Tìm ảnh đổi từ đúng sang sai và ngược lại theo key|6 ảnh tốt lên, 0 ảnh từ đúng sang sai theo nhóm|
|B01|Mâm người dùng, tự động có 4 vùng bao đúng 4 tâm|Đạt HTTP|
|B02|Cùng mâm, ép chế độ mâm có 4 vùng chính|Đạt HTTP|
|B03|Vùng dưới gợi ý thịt kho trứng|Đạt HTTP|
|B04|Mâm thứ hai có ít nhất hai thẻ|Đạt HTTP|
|B05|Các thẻ có ID khác nhau và khung nằm trong ảnh|Đạt HTTP|
|B06|Vùng chưa rõ cần xác nhận và giữ trống gam|Đạt HTTP|
|B07|Hai đĩa cùng món không gộp vì trùng tên|Đạt ở UI mô phỏng, chưa chấm trên ảnh thật|
|B08|Hai món trên cùng đĩa có thể tách thủ công|Đạt thao tác chia ở UI|
|B09|Nước chấm hiển thị riêng, không cộng vào món chính|Đạt UI, 2 vùng nhỏ trên ảnh thật|
|B10|Đạt tách vùng trên 8/10 mâm mới|Chưa đạt. 3/10 ở mỗi chế độ. Xem TRAYS.md|
|C01|Không đưa plate, spoon, chopstick vào danh sách món|Đạt HTTP|
|C02|Chưa hiệu chỉnh thì giữ trống gam|Đạt HTTP|
|C03|So số gam với cân sau trừ bì|Thiếu số cân|
|C04|Quét lại ROI dưới, kết quả nằm trong ROI theo tọa độ toàn ảnh|Đạt HTTP|
|C05|ROI sai cú pháp, âm, ngược, quá nhỏ, ngoài ảnh bị từ chối|Đạt HTTP|
|C06|Sửa tên một phần không thay đổi các thẻ còn lại|Đạt UI|
|C07|Điền gram thủ công và bỏ phần|Đạt UI|
|C08|Gộp, hoàn tác, khôi phục các phần|Đạt UI|
|C09|Khoanh thêm phần thiếu|Đạt UI|
|C10|Xuất PNG, CSV, JSON, trình duyệt nhận đúng đuôi|Đạt UI|
|D01|Ảnh JPEG đen, PNG trắng và WebP xám không sinh món|Đạt HTTP|
|D02|Ảnh tối có cảnh báo và không tự điền gam|Đạt HTTP|
|D03|Ảnh mờ có cảnh báo và không tự điền gam|Đạt HTTP|
|D04|EXIF 6 đổi chiều 160×100 thành 100×160|Đạt HTTP|
|D05|Ảnh rỗng, JPG giả và ảnh cắt cụt trả 400|Đạt HTTP|
|D06|BMP không hỗ trợ trả 400|Đạt HTTP|
|D07|Ảnh cạnh 47 px trả 400|Đạt HTTP|
|D08|Vượt 10 MiB trả 413|Đạt HTTP|
|D09|Thiếu X-FoodAI hoặc sai Host bị từ chối|Đạt HTTP|
|D10|Chế độ không tồn tại trả 422|Đạt HTTP|
|E01|Lặp 100 lần nem nướng có cache|Đạt 100/100|
|E02|Lặp 100 lần phở bò có cache|Đạt 100/100|
|E03|Lặp 100 lần mâm có cache|Đạt 100/100|
|E04|Lặp 100 lần mâm bỏ qua cache|Đạt 100/100 trên bản cuối|
|E05|Đồng thời 4 luồng không lẫn ảnh và chế độ|Đạt HTTP|
|E06|Quét lại ROI khi cho phép cache giữ đúng kết quả|Đạt HTTP|
|E07|Khởi động lại, so cùng ảnh với phiên trước|Đạt. Mã băm foods trùng cả 3 ảnh qua các lần khởi động|
|E08|Màn hình hẹp không tràn ngang|Đạt UI 375 px|
|E09|Tải ảnh hỏng không giữ kết quả cũ|Đạt UI|
|E10|Dừng mạng ngoài, thử quét và chuyển sang 8002|Đã chặn mạng ngoài ở trình duyệt và mở 8002 thành công. Chưa ngắt mạng hệ điều hành|
