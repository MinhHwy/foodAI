# FoodAI Scanner V3.1 · Hướng dẫn báo cáo

**Chạy ứng dụng chính** · Mở [START_FOODAI.bat](../../../START_FOODAI.bat) và chọn **Quét món AI** tại [127.0.0.1:5500](http://127.0.0.1:5500/). Xem [hướng dẫn tích hợp](../../../foodai-ai-service/README.md). Từ đây trở xuống là tài liệu công cụ kiểm thử riêng, chỉ dùng khi chủ động thử nghiệm.

[Kết quả 3.1, cách quét tranh và khôi phục mô hình](UPDATE-3.1.md) · [Cách ước lượng gam cho ảnh thật](PORTIONS.md).

Với tranh nhiều món trên nền phẳng, để **Tự động** hoặc chọn **Tranh 2D**. Với một hình đơn, chọn **Tranh 2D**. Bấm từng vùng để xem tên và gợi ý khác. Thử **Khoanh vùng** và **Quét vùng này** nếu các hình chạm nhau. Bản vẽ không có số gam.

Các trang thử 8003 và 8002 được tắt khi chuyển sang ứng dụng chính. Các lệnh kiểm chứng cũ dưới đây giả định đã bật riêng công cụ thử. Giao diện 5500 dùng phiên đăng nhập và luồng Cloudinary của dự án.

## Kiểm tra trước buổi báo cáo

1. Mở 8003. Nếu chưa chạy, nhấp đúp [START_SCANNER_V3.cmd](START_SCANNER_V3.cmd) và giữ cửa sổ vừa mở. Nếu báo cổng bận, kiểm tra trang đang chạy trước khi mở thêm. Dừng bằng Ctrl+C tại cửa sổ đã mở.
2. Chạy lệnh dưới đây ở gốc repo. Công cụ đọc hai tệp PT, kiểm tra mã băm ONNX, thử hai cổng và quét ba ảnh có sẵn trong Downloads với cache tắt. Thiếu 8002 chỉ làm mất trang đối chứng. Để mở lại, dùng [START_SCANNER.cmd](../scanner/START_SCANNER.cmd).
3. Đóng tác vụ train và benchmark trên cùng máy trước khi đo độ trễ. Khi thay trọng số hay cấu hình, khởi động lại máy chủ để xóa cache của phiên cũ.

```powershell
foodai-ai-service/venv/Scripts/python.exe work/ai-demo-20/scanner-v3/preflight.py
```

## Kịch bản 3 phút

1. Chọn **Tự động**, mở `Downloads/images (1).jpg`. Mâm có bốn vùng chính. Bấm từng vùng để xem thẻ tương ứng. Bật **Hiện nước chấm** để kiểm hai vùng nhỏ do hình học gợi ý. Vùng phụ có thể là chén rỗng.
2. Mở **Đối chiếu từng lượt**. FoodDetector thấy canh và rau. Khi có hai ứng viên chồng nhau, hệ thống xem lại phần ảnh tương ứng. Ở đĩa bên phải, nên giới thiệu “cá” ở mức nhóm. Ở đĩa dưới, V2 cung cấp nhãn cụ thể hơn là thịt kho trứng. Điểm số của một lượt không phải độ chính xác trên tập ảnh.
3. Mở **Phân đoạn**. Viền đứt biểu thị vùng cần xem lại. Đường tô màu chỉ có khi mô hình trả đa giác. Đa giác có thể ăn sang nước chấm hoặc nền. Chưa đo IoU mặt nạ.
4. Thử **Quét lại vùng** cho canh. Nếu nhãn thay đổi, xem hộp xác nhận. Thử **Tách đôi**, **Gộp**, **Hoàn tác**, hoặc **Khoanh vùng** để bổ sung phần thiếu. Nhập tên và gam theo cân, chọn **Áp dụng**. Xuất ảnh PNG, CSV hoặc JSON trước khi đổi ảnh. Bản xuất chỉ có phần đang hiển thị.
5. Thử ảnh nem nướng và phở bò trong Downloads. **Xem lại kết quả** có thể dùng cache. **Quét lại bằng AI** bỏ qua cache. Hai thao tác đều tạo lại danh sách từ kết quả máy, có hỏi trước khi bỏ các chỉnh sửa.
6. Với ảnh mới, nếu thẻ phủ cả mâm hãy thử **Mâm nhiều món**. Nếu nhiều thành phần trên một đĩa bị tách nhầm, chọn **Một món**. Chụp gần vuông góc mặt bàn, đủ sáng, tránh cắt viền đĩa và chồng đĩa. Nếu vẫn sai, chỉnh từng vùng.

## Cơ chế và giới hạn

- [layout.py](layout.py) tìm các viền đĩa và xác minh bằng hướng gradient. [inclined.py](inclined.py) tìm thêm đĩa nghiêng. Đồ trang trí, màu thực phẩm, bát rỗng, đồ ăn sát nhau và vật thể không tròn có thể đánh lừa hai bước này.
- [scanner.py](scanner.py) ghép V1, V2 và [FoodDetector](EXPERT.md) theo vị trí. Các lượt V2 khác kích thước dùng cùng trọng số. Tách phần theo vị trí giúp hai đĩa trùng tên vẫn có hai thẻ. Khi thiếu bằng chứng, có thể để tên trống. Không có bảo đảm nhận biết được mọi món ngoài danh mục.
- Cần có `foodai-ai-service/models/best.pt`, `demo-v2.pt` và `foodai-ai-service/models/scanner-v31/fooddetector.onnx`. Tệp ONNX chỉ ở máy này. Xem [nguồn, điều kiện dùng và cách khôi phục](EXPERT.md). Thiếu tệp hoặc sai mã băm thì không dùng mô hình bổ sung. Khi đó ba gợi ý nhóm rộng trên ảnh mẫu có thể thiếu hoặc sai.
- API nội bộ nhận thân ảnh JPEG, PNG, WebP tối đa 10 MiB, tối đa 32 triệu điểm ảnh, cạnh ngắn tối thiểu 48 px. Tọa độ sau xoay EXIF và thu nhỏ cạnh dài tối đa 1440 px. Trường `roi` dùng tọa độ đó. Cache RAM 32 kết quả theo ảnh, chế độ và vùng trong một phiên. Mô hình xử lý lần lượt để tránh lẫn trạng thái giữa các yêu cầu.
- Khi chưa có số đo dụng cụ, cân trừ bì và ảnh mẫu để tạo `demo-v2.json`, mọi gam tự động đều trống. Quét mâm và quét từng vùng luôn yêu cầu xác nhận. Không suy ra gam từ kích thước viền đĩa hay suy từ điểm mô hình.
- [Kế hoạch](PLAN.md), [ma trận 50 tình huống và lệnh chạy](QA.md), [nguồn mâm thử và cách chấm](TRAYS.md). Dùng mâm mới cho buổi nghiệm thu sau khi đã tinh chỉnh trên tập hiện tại.

