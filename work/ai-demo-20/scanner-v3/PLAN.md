# FoodAI V3 · Gói 2 · Kế hoạch giao việc 16/12

Đây là kế hoạch và mốc ban đầu. Xem [tiến độ 3.1](UPDATE-3.1.md) cho lượt tối ưu mâm, bánh mì, khẩu phần và tranh 2D.

Phạm vi là công cụ thử cục bộ ở 8003. Giữ nguyên 8002 làm đối chứng, không đổi Spring, MySQL, /predict, trọng số đang dùng hay các tài liệu đã duyệt.

|Mốc|Chủ trì|Đầu ra|Cách nghiệm thu|
|---|---|---|---|
|01|Điều phối|Đối chứng V2.5, phân tích mâm|80/97 nhóm đơn, 24/24 nền, ảnh mâm 1 khung sai. Ghi rõ nguồn và giới hạn.|
|02|Điều phối|layout.py, scanner.py|Tìm viền đĩa, kiểm tra theo vùng, giữ vùng yếu, không gộp hai đĩa cùng tên, thử ảnh mâm 4 phần, nem và phở.|
|03|Expert|EXPERT.md và thử nghiệm khi có nguồn phù hợp|Xác minh nguồn, nhãn, chi phí và mẫu trái lớp trước khi dùng. Không tải mã thực thi tùy tiện.|
|04|UI|index.html, test_ui.cjs|Thẻ độc lập, chỉnh sửa và hoàn tác, quét lại, xuất kết quả. Chrome desktop và điện thoại mô phỏng.|
|05|Điều phối|cache và đường chạy|Khóa theo mode, bytes, vùng và phiên máy chủ. Thử batch. Không biến cache thành bằng chứng suy luận độc lập.|
|06|QA|QA.md, benchmark.py, test_api.py|50 ca, 121 ảnh, lặp cache và chạy lại, lưu log, ghi rõ chưa đo.|
|07|Điều phối|README.md, kiểm tra chéo, launcher|Chạy lại bản cuối. Mục tiêu 85/97, 24/24, 8/10 mâm thật nếu có dữ liệu, 100/100 cùng kết quả. Báo thực đo và sai lệch.|
|08|Nhóm demo|18/12 chỉ thử nghiệm|Dùng bộ mâm độc lập, xác nhận nhãn, kiểm tra tốc độ, khởi động lại và lối quay về 8002.|

## Điều kiện dừng

Giữ bản thử tách biệt nếu thiếu cân, tập nghiệm thu hoặc có hồi quy. Không tự ghi nhật ký. Không tính số gam từ khung đĩa. Mọi chỉnh sửa giao diện chỉ ở phiên hiện tại. Mục tiêu tăng 100 lần chỉ được công bố nếu cùng phép đo, phần cứng và tập kiểm chứng cho ra tỷ lệ đó.

## Đối chiếu ngày 16/12

|Mốc|Kết quả|
|---|---|
|01–02|Đã giữ đường đối chứng. Ảnh mâm ra bốn phần riêng. Hai lượt chạy V2 dùng chung trọng số. Tên có thể để trống.|
|03|Đã kiểm tệp ONNX, 58 lớp trong metadata, loại nhãn người. Chỉ nạp bản cục bộ đúng mã băm.|
|04|Đã kiểm trên Chrome, cả khung 375 px. Sửa thiếu ngữ cảnh khi quét lại, tách nước chấm và bỏ mặt nạ cũ sau đổi tên.|
|05|Đã tách khóa cache và khóa mô hình. Thử theo lô chậm hơn trên máy này. Chọn quét lần lượt.|
|06|Đã thực hiện bộ hồi quy, so hai chế độ trên 10 mâm và ghi 50 tình huống trong [QA.md](QA.md). Thiếu số cân.|
|07|Có hướng dẫn và chạy thử trước demo. Đạt 86/97 theo nhóm và 24/24 nền. Chưa đạt 8/10 mâm hoặc mục tiêu tốc độ.|
|08|Chưa diễn ra. Dành cho kiểm tra ngày báo cáo, không thay mô hình tự động.|

## Bước tiếp theo

Dùng [hướng dẫn](README.md) để trình diễn tại 8003. Kiểm tra trước bằng preflight.py. Giữ 8002 dự phòng. Khi có ảnh và cân thật, ưu tiên gán từng vùng riêng và chia tập theo buổi chụp trước khi điều chỉnh thêm.
