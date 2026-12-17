# Bộ nhận diện bổ sung cho mâm cơm

## Nguồn và phạm vi

[FoodDetector](https://github.com/nvhnam/FoodDetector/tree/ebd169bdf2a2c7b333f80b08b0a8f24022973fd2) của Nguyen Viet Hoang Nam, [mã nguồn MIT](https://github.com/nvhnam/FoodDetector/blob/ebd169bdf2a2c7b333f80b08b0a8f24022973fd2/LICENSE). Tệp [ONNX](https://github.com/nvhnam/FoodDetector/blob/ebd169bdf2a2c7b333f80b08b0a8f24022973fd2/model/yolov10/YOLOv10m_new_total_VN_5_SGD.onnx) ở cây mã nguồn có metadata riêng ghi AGPL-3.0, Ultralytics 8.1.34, YOLOv10m, xuất ngày 28/08/2024. Bản thử chạy cục bộ, không đưa trọng số vào Git. Cần rà soát giấy phép mô hình trước khi phân phối hay mở dịch vụ công cộng.

Đọc trực tiếp metadata bằng ONNX Runtime cho thấy 58 lớp, trong đó loại lớp 27 (người), còn 57 lớp thực phẩm. Chỉ số trên README về VietFood67 và YOLOv10b không chứng minh chất lượng tệp này. Bảng LABELS trong expert.py dùng chỉ số của tệp đã xác minh. Giữ nhãn chung như cá, thịt kho, phở và bánh mì. Chỉ suy ra cách chế biến, nguyên liệu hoặc biến thể cụ thể hơn khi có bằng chứng riêng. Không lấy số gam, dinh dưỡng hay mặt nạ từ hộp dự đoán.

## Cài lại khi đổi máy

Máy hiện tại đã có mô hình trong thư mục models/scanner-v31 của dịch vụ AI. Chỉ chạy đoạn sau ở gốc repo khi thiếu tệp. Kiểm tra SHA-256 trước khi lưu, kiểm tra lại trong bộ nạp. Git blob SHA-1 đối chiếu tại lần tải đầu là `80dce2caf5ecac2e6fc031d1817e5154f4261ebf`. Kiểm tra này xác nhận trùng khớp với bản đã khảo sát, không phải chứng thư của tác giả.

```powershell
$ErrorActionPreference = 'Stop'
$dir = 'foodai-ai-service/models/scanner-v31'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$dest = Join-Path $dir 'fooddetector.onnx'
if (Test-Path -LiteralPath $dest) { throw 'Đã có mô hình. Giữ nguyên tệp hiện tại.' }
$url = 'https://raw.githubusercontent.com/nvhnam/FoodDetector/ebd169bdf2a2c7b333f80b08b0a8f24022973fd2/model/yolov10/YOLOv10m_new_total_VN_5_SGD.onnx'
$tmp = Join-Path $dir ([guid]::NewGuid().ToString() + '.part')
Invoke-WebRequest -Uri $url -OutFile $tmp
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $tmp).Hash -ne '6e8ee58d4a05ee5a785dc5377727ab0835404a3c9c8d649acc9e37403ef018e9') { throw 'Sai mã kiểm tra. Dừng tại đây.' }
Move-Item -LiteralPath $tmp -Destination $dest
```

OpenCV DNN có sẵn trong venv của AI service. Bộ nạp đọc 30.865.560 byte, chạy CPU tại máy, mỗi lần một ảnh RGB đệm xám đến 640 × 640. Không cài thêm thư viện, không truy cập mạng khi suy luận. Cần gọi tuần tự vì setInput và forward dùng chung trạng thái. Ngưỡng 0,35 chỉ dùng lọc ứng viên.

## Đối chiếu trên ảnh 516 × 387 của nhóm

Số đo đơn lẻ với ba luồng OpenCV trong [log](../evidence/implement-v3-expert-tray.log). Đây là điểm mô hình trả về, chưa có nhãn kiểm chứng độc lập.

| Vị trí | Xem cả mâm | Cắt riêng |
|---|---|---|
| Trên | Canh 0,972 | Canh 0,966 |
| Trái | Rau 0,768 | Phở 0,790 |
| Phải | Thịt gà 0,742 và cá 0,510, cùng khung | Cá 0,868 |
| Dưới | Thịt kho 0,958 và nhiều trứng nhỏ | Trứng 0,665 và xôi 0,608 |

Toàn ảnh mất 357 ms. Bốn lần cắt riêng cộng lại mất 1.577 ms, chưa bao gồm YOLO của FoodAI và giao diện. Đề xuất ghép dự đoán toàn ảnh theo vùng đĩa trước, cho kiểm tra lại vùng có hai tên tranh chấp. Bỏ qua trứng nhỏ khi đếm phần chính. Khi hai nguồn bất đồng, cho người dùng xác nhận. Kiểm tra lại trên ảnh khác trước khi chọn ngưỡng.

## Kiểm tra lại

Khi chạy trực tiếp scanner.py, đặt `$env:FOODAI_EXPERT = '1'` trước lúc khởi động để bật hoặc `$env:FOODAI_EXPERT = '0'` để tắt. Xác minh trường `expert` trong phản hồi quét. Sau khi thay đổi cấu hình cần khởi động lại máy chủ.

```powershell
foodai-ai-service/venv/Scripts/python.exe -m unittest discover -s work/ai-demo-20/scanner-v3 -p test_expert.py
ruff check work/ai-demo-20/scanner-v3/expert.py work/ai-demo-20/scanner-v3/test_expert.py
```

[Bốn kiểm tra](../evidence/implement-v3-expert-green.log) bao gồm mã kiểm tra, thứ tự lớp, ánh xạ tọa độ kèm lọc người và ảnh trống. Ca ảnh trống được bỏ qua nếu thiếu ONNX. [Kết quả Ruff](../evidence/implement-v3-expert-lint.log).

Đợt đánh giá tiếp theo cần tách ảnh phát triển khỏi ít nhất 10 mâm mới có nhãn từng vùng. Giữ nguyên tọa độ, máy và cấu hình, lần lượt đo tắt và bật bộ bổ sung, bỏ cache. Ghép một đối một ở IoU ≥ 0,5. Báo riêng số vùng đúng, gợi ý đúng nhóm, gợi ý đúng biến thể, vùng không rõ, phần thừa và độ trễ p50/p95. Kiểm riêng ảnh món đơn, nền trống và nhiều đĩa cùng món. Không tính tên nhóm chung thành đúng biến thể.
