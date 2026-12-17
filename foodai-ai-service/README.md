# FoodAI AI Service (`foodai-ai-service`)

FastAPI Vietnamese food recognition service using YOLOv8 (`models/best.pt`).

## Bản tích hợp Scanner 3.1 cho ứng dụng hiện tại

Chạy [START_FOODAI.bat](../START_FOODAI.bat) ở gốc dự án. Mở [FoodAI tại 127.0.0.1:5500](http://127.0.0.1:5500/). Launcher chạy Scanner V3.1 trong FastAPI tại cổng 8000, Spring qua `backend/config/Start-Local.ps1` tại 8080 hoặc 8081 khi 8080 bận. Giao diện nhận đúng cổng Spring mỗi lần mở. Xem phiên bản và cổng thực tế bằng [STATUS_FOODAI.bat](../STATUS_FOODAI.bat). Dừng các tiến trình do launcher quản lý bằng [STOP_FOODAI.bat](../STOP_FOODAI.bat).

Giữ nguyên luồng chọn ảnh hoặc chụp, tự quét, xem kết quả và xác nhận lưu. Khung và số thứ tự khớp từng phần. Chọn tên trong danh mục ngay tại thẻ nếu có gợi ý hoặc dùng **Đổi món**. Khi món chưa gắn ID, phần đó mặc định được bỏ qua. Gam tham khảo chỉ vào ô nhập khi người dùng bấm, có thể sửa hoặc xóa. Tranh 2D không dùng khối lượng mẫu.

- Launcher tự đặt `FOODAI_MODEL_VERSION=foodai-scanner-v3.1`, `FOODAI_EXPERT=1` và `FOODAI_AI_BASE_URL=http://127.0.0.1:8000/predict`, tắt mock và fallback. Khi chạy riêng FastAPI bằng tay, đặt biến phiên bản trước khi khởi động để dùng V3.1. Không đặt biến thì mặc định thủ công vẫn là v1. Đường tải tệp trực tiếp giữ nguyên v1. Kiểm tra `model_version` qua [GET /health](http://127.0.0.1:8000/health).
- Mã nhận diện nằm trong [app/scanner_v31](app/scanner_v31/). FastAPI nạp hai tệp `models/best.pt`, `models/demo-v2.pt` và dùng mô hình phụ trong `models/scanner-v31/`. Không cần máy chủ thử, mã trong thư mục work hoặc lệnh khởi động thứ hai. Tệp ONNX và bảng vector cục bộ được loại khỏi Git.
- Spring ưu tiên ánh xạ đúng phiên bản. Với nhãn tương thích, khi thiếu bản ghi riêng có thể dùng lại ánh xạ trùng nhãn v2, sau đó v1 cho 19 món gốc cụ thể. Giữ nguyên phiên bản thật, không tự gán món cho bánh mì chung hay phần chưa rõ. Tranh và vùng chưa rõ dùng 0 cho trường điểm bắt buộc, giao diện 3.1 ẩn điểm đó. Không dùng điểm tương đồng CLIP làm xác suất.
- Chưa có dữ liệu cân mẫu cho toàn bộ món và chưa hoàn thành nghiệm thu P9. [Báo cáo kiểm thử](../work/ai-demo-20/04-impl-notes.md).

### Chuẩn bị mô hình trên máy mới

Sau khi tạo venv, cài requirements và chạy Git LFS như hướng dẫn bên dưới, làm theo [thiết lập FoodDetector](../work/ai-demo-20/scanner-v3/EXPERT.md) để có `models/scanner-v31/fooddetector.onnx`. Chạy các lệnh sau trong thư mục `foodai-ai-service` để tải và kiểm tra tệp CLIP, tạo vector mô tả tranh trong `models/scanner-v31/clip31`. Máy đã có đủ tệp không cần chạy lại.

```powershell
.\venv\Scripts\python.exe -m pip install tokenizers==0.22.2
.\venv\Scripts\python.exe -m app.scanner_v31.prepare_labels --download
```

Khi thiếu mô hình bổ sung, launcher cảnh báo. Khả năng nhận diện mâm và tranh có thể bị hạn chế. Không có quá trình tự tải trọng số khi quét.

## Model & Git LFS

- **Model artifact:** `models/best.pt` (~22.5 MB, tracked via Git LFS `*.pt` in `.gitattributes`).
- **Contract / model version:** `foodai-yolov8-v1` (see `../docs/mvp/AI-CONTRACT.md`).
- Before running on a fresh clone, ensure Git LFS is installed and pull the model binary:
  ```powershell
  git lfs pull
  ```

## Local Setup & Startup

Run from `foodAI/foodai-ai-service`:

```powershell
python -m venv venv
.\venv\Scripts\Activate.ps1
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

## Endpoints

- `GET /` — Service status
- `GET /health` — Health check (`model_loaded`, status)
- `POST /predict` — Accepts Cloudinary HTTPS image URL (`res.cloudinary.com`), returns normalized bounding boxes (`DECIMAL(7,6)` contract) and food class predictions.

## Unit Tests

```powershell
python -m unittest discover -s tests
```

## Demo 20 nhóm món, phiên bản v2

Mặc định vẫn chạy `foodai-yolov8-v1`. Chỉ bật v2 sau khi có trọng số phân đoạn,
hiệu chỉnh theo dụng cụ thật và ánh xạ catalog. Giữ nguyên `models/best.pt` cho v1
và đường upload trực tiếp. Các lệnh dưới đây chạy từ foodai-ai-service trong venv.

### Thử ảnh cục bộ trước khi có số cân

Tải `models/demo-v2.pt` qua Git LFS rồi chạy từ thư mục dịch vụ.

```powershell
python -m app.demo_v2 "D:\anh\mon-don.jpg" "D:\anh\mam.jpg"
```

Mỗi dòng JSON ứng với một ảnh. Khung dùng tọa độ chuẩn hóa sau khi chỉnh hướng EXIF.
Chế độ này bỏ dụng cụ khỏi danh sách món và luôn trả `estimatedGrams: null`.
Khi xem thử, ngưỡng phát hiện là 0,30, IoU là 0,50 và ngưỡng nhận diện
biến thể bánh mì là 0,50. Chưa nghiệm thu trên bộ dụng cụ của nhóm. API v2 vẫn
yêu cầu `demo-v2.json` hợp lệ khớp SHA-256 của trọng số. Chạy lệnh trên không đổi
phiên bản API, không gửi ảnh ra ngoài và không ghi nhật ký ăn uống.

Trọng số thử nghiệm từ FoodAI-7250 dùng cho nghiên cứu phi thương mại.
Giữ gói dữ liệu gốc kèm README.txt và manifest.jsonl để đối chiếu nguồn và
giấy phép từng ảnh trước khi chia sẻ. Không dùng ảnh validation để nghiệm thu.

### Thu dữ liệu

- Đo đường kính ngoài đĩa, chiều dài từng chiếc đũa và muỗng theo cm. Dùng cùng bộ
  này xuyên suốt. Chụp từ trên xuống, thấy trọn ít nhất một vật chuẩn cùng mặt phẳng.
- Gán mã cho mỗi lần bày và từng phần. Cân trừ bì, ghi gam riêng cho từng phần.
  Ví dụ cùng mâm có hai phần phở thì cần hai mã, hai mặt nạ và hai số cân.
  Ghi loại tô và mức đầy. Giữ ảnh gốc cùng bảng cân ngoài Git.
- Chia theo lần bày trước khi tăng cường ảnh. Mọi góc của cùng một khẩu phần ở
  cùng tập. Dùng train để học, validation để chọn ngưỡng, calibration để tính hệ số,
  test chỉ để nghiệm thu. Giữ cả ảnh chỉ dụng cụ, không có chuẩn và bánh bị che nhân.
  Bổ sung ảnh âm tính vào train và validation, gồm nền trơn, bàn trống và bộ
  dụng cụ không có món. V1 từng nhận nhầm nền trơn thành banh_bao. Theo dõi riêng
  tỷ lệ báo nhầm trên ảnh không món khi chọn ngưỡng.
- Dùng tọa độ ảnh đã xoay theo EXIF. Trong bộ YOLO segmentation, vẽ đa giác từng
  vật thể. Không gộp hai phần cùng loại. Không tính đĩa vào diện tích thức ăn.
  Lớp 0–19 theo catalog-input.pending.json. Các lớp 20–24 lần lượt là
  banh_mi_thit, banh_mi_khong, plate, chopstick, spoon. Mỗi ổ một nhãn, chỉ ghi
  banh_mi_khong khi thấy ruột không nhân. Nếu không rõ thì dùng banh_mi.

### Huấn luyện và hiệu chỉnh

Ví dụ lệnh cho bộ dữ liệu ngoài Git. Thay đường dẫn bằng dữ liệu thực, lưu lại
phiên bản thư viện, seed, lệnh và hash của tập đã chốt. data.yaml cần đủ 25 tên
theo đúng thứ tự in ra. Chọn trọng số trên validation.

```powershell
python -c "from app.demo_v2 import CLASSES; print(dict(enumerate(CLASSES)))"
yolo segment train model=yolov8s-seg.yaml data=D:/FoodAI-data/data.yaml seed=42 project=D:/FoodAI-data/runs name=demo20
Copy-Item D:/FoodAI-data/runs/demo20/weights/best.pt models/demo-v2.pt
python tools/calibrate.py D:/FoodAI-data/manifest.json models/demo-v2.pt
```

Ví dụ cấu trúc manifest JSON rút gọn. Các số dưới đây chỉ minh họa định dạng.
Mỗi mask là PNG nhị phân nền đen, vùng vật thể trắng, cùng kích thước ảnh gốc,
đường dẫn tính từ thư mục chứa manifest. Có thể xuất từ đa giác gán nhãn.
Khai báo scene và split của cả bốn tập để phát hiện trùng. Chỉ tập calibration
cần objects. Mỗi nhóm cần ít nhất ba lần bày riêng để công cụ xuất hệ số ban đầu.
Ví dụ một lần bày này chưa đủ để tạo file chạy thật.

```json
{
  "settings": {
    "cm": {"plate": 24, "chopstick": 23, "spoon": 18},
    "confidence": 0.3, "iou": 0.5, "breadConfidence": 0.8,
    "plateRatio": 0.85, "stickRatio": 0.1, "spoonRatio": 0.4, "spread": 0.15
  },
  "samples": [
    {"scene": "tray-01", "split": "calibration", "objects": [
      {"label": "plate", "mask": "masks/tray-01-plate.png"},
      {"label": "com_ga", "mask": "masks/tray-01-a.png", "grams": 210}
    ]}
  ]
}
```

Chọn ngưỡng trên validation. confidence lọc phát hiện, iou dùng khi loại khung
trùng và gộp mặt nạ bánh mì. breadConfidence là ngưỡng nhận biến thể. plateRatio
là tỷ lệ cạnh ngắn/dài tối thiểu của đĩa, stickRatio và spoonRatio là tối đa cho
đũa và muỗng. spread giới hạn tỷ lệ lớn nhất / nhỏ nhất − 1 của các số đo pixel/cm.
Nếu số đo mâu thuẫn, vật chuẩn bị cắt hoặc thiếu hiệu chỉnh, giữ gam null.

Công cụ xuất models/demo-v2.json cùng SHA-256 của trọng số, khoảng diện tích
cm² và trung vị gam/cm² từng nhãn. Kiểm lại trên validation bằng mặt nạ model.
Loại khỏi tập hiệu chỉnh các nhãn không thể ước lượng ổn định do chiều sâu hoặc
lượng nước, tạo lại JSON và vẫn tính các lần thiếu gam là trượt khi nghiệm thu.
Kích thước và dáng vật chuẩn chỉ là dấu hiệu hình học. Hệ thống không xác minh
được một dụng cụ nhìn tương tự có đúng kích thước đã đo hay không.

### Bật thử và hoàn tác

Đối chiếu 22 nhãn trong Database/catalog/ai-demo-20.sql trên staging đã xác minh
theo docs/mvp/E2E.md. Kiểm danh sách NEW, UNMAPPED, CONFLICT và nghĩa từng món.
Không trỏ bánh mì chung vào bánh kẹp nhân. Tắt mock fallback khi nghiệm thu.
Kiểm Git LFS cho trọng số và lưu cả cặp pt/json đã kiểm chứng cùng nhau.

```powershell
$env:FOODAI_MODEL_VERSION = 'foodai-yolov8-v2'
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

V2 từ chối khởi động khi thiếu file, sai hash, loại mô hình hoặc thứ tự lớp.
Để quay lại, dừng tiến trình, đặt `$env:FOODAI_MODEL_VERSION = 'foodai-yolov8-v1'`
và chạy lại Uvicorn. Không cần xóa phiên đã lưu.
