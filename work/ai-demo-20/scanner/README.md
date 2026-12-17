# FoodAI Smart Scanner 2.5 · Bản thử nghiệm cục bộ

Chạy `START_SCANNER.cmd` tại đây khi máy chủ chưa chạy rồi mở http://127.0.0.1:8002/. Cần venv của AI-service và hai file Git LFS thật trong `foodai-ai-service/models` gồm `best.pt` và `demo-v2.pt`. Có thể khởi động từ gốc repo bằng PowerShell.

```powershell
.\foodai-ai-service\venv\Scripts\python.exe work/ai-demo-20/scanner/scanner.py
```

Không cần đăng nhập, MySQL hay GPU. Chỉ dùng trên máy demo. Ảnh xử lý trong RAM. Dịch vụ lưu 32 kết quả gần nhất theo SHA-256 nội dung và chế độ quét trong tiến trình. Khởi động lại sau khi thay mô hình, mã suy luận hoặc cấu hình. Ctrl+C dừng khi chạy qua tệp lệnh.

## Kịch bản trình bày

1. Dán hoặc chọn ảnh nem nướng ở chế độ Tự động. Mở V2 · 640 rồi V2 · 416 và Vùng 1 để đối chiếu. Về tổng hợp, xem mặt nạ. Mặt nạ có thể lẫn rau, không dùng nó để khẳng định số gam.
2. Chọn phở bò. Bản V1 có thể được đề xuất trước khi hai lượt V2 đều yếu. Khung nét đứt nghĩa là chỉ có hộp. Chỉ số % là điểm của lượt chọn, không phải xác suất tổng hợp. Những lượt dùng cùng V2 không độc lập.
3. Dùng Mâm nhiều món cho ảnh chụp từ trên xuống. Xem Vùng quét để phân biệt vùng cắt và món phát hiện. Dùng Khoanh phần bị bỏ sót nếu cần, đánh dấu đúng phần nhập tay. Bỏ gợi ý sai. Mâm ngoài danh mục vẫn có thể nhận sai.
4. Chọn Xác nhận hoặc sửa phần ăn, nhập gam nếu đã cân. Quét lại sẽ xóa chỉnh sửa tạm và đọc kết quả gốc từ cache nếu còn. Không ghi nhật ký. Ngay cả khi có cấu hình thật, phần phân vân, ảnh cảnh báo hoặc mâm vẫn không tự gán gam.

## Kiểm tra

Từ gốc repo chạy `foodai-ai-service/venv/Scripts/python.exe -m unittest discover -s work/ai-demo-20/scanner`. Hai lệnh tùy chọn sau cần dịch vụ đang chạy và dữ liệu thử cục bộ của nhóm, không đóng gói ảnh vào Git.

- `node work/ai-demo-20/scanner/test_ui.cjs` dùng Chrome và Playwright của frontend, ba ảnh gốc trong Downloads. Tạo thư mục work/ai-demo-20/scratch trước nếu chưa có.
- `python work/ai-demo-20/scanner/check_live.py` đọc chỉ mục ab-nem.json trong E:/FoodAI-data/evaluation-v2 và ảnh nguồn. So tên nhóm món trên 97 ảnh đơn và 24 nền. Không tính IoU. Các ca này đã dùng trong phát triển nên chưa thể thay tập nghiệm thu độc lập. Thử quét lại 100 lần đo cache, không đo 100 lần suy luận độc lập.
