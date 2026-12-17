# MVP AI integration contract

Spring sends the uploaded public HTTPS image URL to the configured `foodai.ai.base-url` (`FOODAI_AI_BASE_URL`), normally FastAPI `POST /predict`. See the corresponding AI repository implementation; start the actual service separately. No stub is enabled by the local launcher.

Model: `foodai-yolov8-v1`, detection task, 20 ordered class names as recorded in `Database/catalog/catalog-input.pending.json`. Historical `models/best.pt` SHA256: `5797fa2d2d35d6bab0f7d424e0c0435c0d1318a666339685d3d452506cbe1eb7`. The weights belong to the separate AI repository/artifact; this web repository does not bundle or modify them.

The response carries model version, item labels, confidence and normalized **center** bbox coordinates. Each bbox is either wholly absent or has positive width/height and edges inside the image. Keep the AI bbox rounding fix and matching Spring ingestion checks together. Raw labels map through `(model_version,class_label)`; never guess a food ID or silently equate broad labels with a specific recipe.

An AI confidence value is not measured accuracy. Low-confidence and incorrect predictions require user confirmation or catalog correction. No diary write is automatic. Unknown nutrition remains NULL and can still be saved for a published, confirmed food.

Re-run real-service E2E after changing either side of the contract.

## Demo 20 món · đề xuất v2

Đặc tả đích cho `ai-demo-20`. Các ví dụ dùng dữ liệu minh họa. Mọi request và response bên dưới dùng JSON, không có query. ID là số nguyên dương 64 bit. Dấu ? chỉ trường có thể thiếu hoặc null. Các số đo là số hữu hạn. Client bỏ qua trường mới chưa biết.

### 1. Spring → FastAPI · POST /predict

Spring gọi nội bộ, không chuyển JWT người dùng. Endpoint hiện không đòi header xác thực. Không gọi trực tiếp từ trình duyệt. Mỗi lần gọi suy luận độc lập, không ghi phiên hay nhật ký, không có khóa chống gửi trùng.

Request theo PredictRequest gồm sessionId (ID phiên đã tạo) và imageUrl (chuỗi HTTPS tại res.cloudinary.com, tối đa 1024 ký tự do Spring gửi). Không theo chuyển hướng. Ảnh từ 1 đến 10485760 byte. Spring chịu trách nhiệm về ID và giới hạn chiều dài URL.

```json
{"sessionId":12,"imageUrl":"https://res.cloudinary.com/demo/image/upload/tray.jpg"}
```

200 PredictResponse gồm modelVersion (chuỗi không trắng, tối đa 100 ký tự) và predictions (mảng 0–50 AiPrediction). Chỉ trả phần ăn, mỗi phần một phần tử, kể cả hai phần cùng nhãn. Không trả dụng cụ. Nếu chỉ có dụng cụ, trả mảng rỗng. Không suy diễn thứ tự trái phải từ vị trí phần tử.

| Trường AiPrediction | Quy tắc |
|---|---|
| label | Chuỗi không trắng, tối đa 200 ký tự, theo phiên bản bên dưới |
| confidence | Số trong [0,1] cho dự đoán món, không phải độ chính xác của gam |
| estimatedGrams? | Gam riêng của phần ăn, 0,01–9999999,99, tối đa 2 chữ số thập phân. Trả null nếu thiếu vật chuẩn tin cậy, chưa hiệu chỉnh cho món hoặc không đủ thông tin. Không dùng 0 hay thay bằng suất mặc định |
| bboxX?, bboxY?, bboxWidth?, bboxHeight? | Số chuẩn hóa theo mục 2. Bắt buộc đủ bốn số với mỗi phần v2. Cho phép thiếu cả bộ ở dữ liệu cũ |

**Phiên bản và ánh xạ.** Giữ nguyên `foodai-yolov8-v1`. Đề xuất `foodai-yolov8-v2` cho kết quả demo. 20 nhóm gốc và thứ tự trong catalog không đổi. Chỉ nhóm `banh_mi` có ba giá trị đầu ra loại trừ nhau trên một phần ăn.

| label v2 | Cách hiểu |
|---|---|
| banh_mi_thit | Nhìn rõ nhân thịt |
| banh_mi_khong | Nhìn rõ ruột bánh không có nhân |
| banh_mi | Bánh mì chưa xác định loại, gồm trường hợp bị che nhân. Yêu cầu chọn món khi chưa ánh xạ |

Khi đánh giá theo nhóm, quy cả ba về banh_mi. Khi đánh giá biến thể phải đúng nhãn chi tiết. Không phát thêm khung cha. Không thay đổi chỉ số lớp trong best.pt. Triển khai ánh xạ (model_version, class_label) cho cả các nhãn giữ nguyên trước khi bật v2. Không tự dùng ánh xạ v1 cho v2. Chỉ liên kết món PUBLISHED phù hợp, thiếu ánh xạ thì giữ nhãn thô và để ID/tên dự đoán null. Không ánh xạ nhãn chung sang một biến thể cụ thể.

```json
{"modelVersion":"foodai-yolov8-v2","predictions":[
  {"label":"banh_mi_thit","confidence":0.91,"estimatedGrams":155.5,"bboxX":0.25,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.6},
  {"label":"banh_mi_khong","confidence":0.87,"estimatedGrams":null,"bboxX":0.75,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.5}
]}
```

| HTTP | Body và điều kiện |
|---|---|
| 400 | detail là chuỗi khi sai HTTPS/host, ảnh rỗng hoặc quá lớn. Ví dụ khi gửi imageUrl bằng HTTP |
| 422 | detail là mảng lỗi FastAPI, mỗi lỗi gồm loc (mảng chuỗi hoặc số), msg và type (chuỗi), có thể có thêm trường. Thiếu trường hoặc sai kiểu request |
| 502 | detail là chuỗi khi tải ảnh lỗi, kể cả phản hồi chuyển hướng |
| 500 | detail là chuỗi khi xử lý ảnh hoặc suy luận phát sinh ngoại lệ trong handler |

```json
{"detail":"Image URL must use HTTPS"}
```

Không có 401/403/404/409 nghiệp vụ tại /predict. Khi tắt mock fallback (bắt buộc khi nghiệm thu), HTTP lỗi hoặc kết quả không hợp lệ làm phiên chuyển FAILED. Nếu bật fallback khi phát triển, phiên có thể hoàn tất với isMocked=true. Giữ nguyên callback nội bộ và cơ chế xác thực riêng của callback.

### 2. Tọa độ dùng chung

Gốc trên trái của ảnh nguồn dùng cho suy luận, X tăng sang phải, Y tăng xuống dưới. Tâm (x,y) và kích thước (w,h) chia theo chiều rộng và chiều cao tương ứng, tối đa 6 chữ số thập phân. Sau làm tròn, w,h > 0 và cả x ± w/2, y ± h/2 nằm trong [0,1]. Spring từ chối bộ thiếu một phần, vượt biên hoặc quá độ chính xác. Không tự điền 0.

Trên ảnh thực hiển thị có góc (L,T), kích thước W×H, góc khung là (L + (x − w/2)W, T + (y − h/2)H), kích thước wW × hH. Giữ cùng hướng ảnh, tính cả khoảng đệm hoặc phần bị cắt. Dùng ID phần ăn để nối khung với dòng kết quả. Thiếu cả bộ thì chỉ hiện dòng. Khung chỉ định vị món, không biểu thị thể tích.

### 3. Spring → frontend · phiên nhận diện

Tiền tố `/api/v1/recognitions`. Mọi route yêu cầu Authorization Bearer JWT của tài khoản đang hoạt động. Xác định chủ phiên từ Principal trên từng request. Không nhận userId, không chia sẻ giữa tài khoản. Không cache quyết định quyền. Không ghi URL ảnh hay kết quả món vào log ứng dụng.

| Method và path sau tiền tố | Request | Thành công | Lỗi ứng dụng |
|---|---|---|---|
| POST /sessions | Create bên dưới | 201, Recognition session created. | 400, 401, 403 |
| GET /{sessionId} | ID phiên trên path, không body | 200, Recognition loaded. | 400, 401, 403, 404 |
| PATCH /{sessionId}/items/{itemId}/review | Hai ID trên path, Review bên dưới | 200, Recognition item reviewed. | 400, 401, 403, 404, 409 |

**Create.** imageUrl bắt buộc như mục 1. cloudinaryPublicId? chuỗi ≤ 255, mimeType? chuỗi ≤ 100, fileSizeBytes? số nguyên 1–10485760. Mỗi POST tạo phiên mới, không có khóa idempotency. Không tự gửi lại khi mất phản hồi. Dùng GET với ID đã nhận để theo dõi. Ví dụ POST /api/v1/recognitions/sessions và 201 tương ứng.

```json
{"imageUrl":"https://res.cloudinary.com/demo/image/upload/tray.jpg","mimeType":"image/jpeg","fileSizeBytes":135200}
```

```json
{"success":true,"message":"Recognition session created.","data":{"sessionId":12,"status":"UPLOADED","imageUrl":"https://res.cloudinary.com/demo/image/upload/tray.jpg","modelVersion":null,"items":[],"isMocked":false},"timestamp":"2026-12-15T19:30:00"}
```

**Phản hồi chung.** ApiResponse gồm success (boolean), message (chuỗi), timestamp (LocalDateTime ISO theo quy ước Spring hiện tại) và data (phiên khi thành công).

| Trường phiên | Kiểu và ý nghĩa |
|---|---|
| sessionId, imageUrl | ID và URL đã gửi |
| status | UPLOADED, PROCESSING, COMPLETED, REJECTED hoặc FAILED. COMPLETED với items rỗng là không thấy món. FAILED là lỗi xử lý, GET vẫn trả 200 |
| modelVersion?, isMocked | Chuỗi phiên bản nếu có và boolean đánh dấu kết quả giả lập. Không dùng dữ liệu giả lập để nghiệm thu |
| items | Mảng Item theo ID tăng dần, rỗng trước khi có kết quả |

| Trường Item | Kiểu và ý nghĩa |
|---|---|
| id, predictedLabel | ID phần ăn và chuỗi label gốc |
| predictedFoodId?, predictedFoodName? | ID và chuỗi tên từ ánh xạ đã công bố |
| selectedFoodId?, selectedFoodName? | ID và chuỗi tên người dùng xác nhận |
| confidenceScore? | Số [0,1], Spring làm tròn 5 chữ số thập phân |
| portionMultiplier?, estimatedGrams? | Số trong miền Review. Gam trước xác nhận là ước lượng, sau xác nhận là giá trị đã chốt, có thể null |
| status, nutritionStatus? | PREDICTED, CONFIRMED hoặc REJECTED. Dinh dưỡng PENDING hoặc AVAILABLE của món đã chọn, nếu chưa chọn thì của món dự đoán, null khi chưa xác định |
| bboxX?, bboxY?, bboxWidth?, bboxHeight? | Bốn trường mới theo mục 2, lấy từ chính Item, giữ sau review. Có thể cùng null hoặc cùng vắng với phiên cũ |

Ví dụ GET /api/v1/recognitions/12 trả 200.

```json
{"success":true,"message":"Recognition loaded.","data":{"sessionId":12,"status":"COMPLETED","imageUrl":"https://res.cloudinary.com/demo/image/upload/tray.jpg","modelVersion":"foodai-yolov8-v2","isMocked":false,"items":[
  {"id":41,"predictedLabel":"banh_mi_thit","predictedFoodId":71,"predictedFoodName":"Bánh mì thịt","confidenceScore":0.91,"selectedFoodId":null,"selectedFoodName":null,"portionMultiplier":null,"estimatedGrams":155.5,"status":"PREDICTED","nutritionStatus":"PENDING","bboxX":0.25,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.6},
  {"id":42,"predictedLabel":"banh_mi_khong","predictedFoodId":null,"predictedFoodName":null,"confidenceScore":0.87,"selectedFoodId":null,"selectedFoodName":null,"portionMultiplier":null,"estimatedGrams":null,"status":"PREDICTED","nutritionStatus":null,"bboxX":0.75,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.5}
]},"timestamp":"2026-12-15T19:30:03"}
```

**Review.** status bắt buộc CONFIRMED hoặc REJECTED. correctionNote? chuỗi ≤ 500. Khi xác nhận, foodId? là ID món PUBLISHED, bắt buộc nếu thiếu ánh xạ. consumedGrams? số 0,01–9999999,99 ưu tiên hơn portionMultiplier? số 0,001–999999,999. Chỉ gửi hệ số thì tính theo suất món đã chọn. Bỏ cả hai giữ ước lượng nếu có. Khi từ chối, bỏ cả ba giá trị món và lượng. Chỉ xử lý một lần cho cặp (sessionId,itemId) đang PREDICTED trong phiên COMPLETED. Gửi lại trả 409, đọc GET để đối chiếu. Không tự ghi nhật ký. Lưu nhật ký là thao tác riêng sau xác nhận, giữ null khi chưa có dinh dưỡng.

Ví dụ PATCH /api/v1/recognitions/12/items/41/review và 200. Trả lại toàn phiên, phần 42 không thay đổi.

```json
{"status":"CONFIRMED","foodId":71,"consumedGrams":150}
```

```json
{"success":true,"message":"Recognition item reviewed.","data":{"sessionId":12,"status":"COMPLETED","imageUrl":"https://res.cloudinary.com/demo/image/upload/tray.jpg","modelVersion":"foodai-yolov8-v2","isMocked":false,"items":[
  {"id":41,"predictedLabel":"banh_mi_thit","predictedFoodId":71,"predictedFoodName":"Bánh mì thịt","confidenceScore":0.91,"selectedFoodId":71,"selectedFoodName":"Bánh mì thịt","portionMultiplier":null,"estimatedGrams":150,"status":"CONFIRMED","nutritionStatus":"PENDING","bboxX":0.25,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.6},
  {"id":42,"predictedLabel":"banh_mi_khong","predictedFoodId":null,"predictedFoodName":null,"confidenceScore":0.87,"selectedFoodId":null,"selectedFoodName":null,"portionMultiplier":null,"estimatedGrams":null,"status":"PREDICTED","nutritionStatus":null,"bboxX":0.75,"bboxY":0.5,"bboxWidth":0.4,"bboxHeight":0.5}
]},"timestamp":"2026-12-15T19:30:10"}
```

### 4. Lỗi Spring

Các lỗi ứng dụng dùng ApiResponse với success=false, message chuỗi, data=null và timestamp như trên. Riêng 401 từ Spring Security dùng AuthenticationProblem gồm type, title, detail (chuỗi), status (số nguyên 401), timestamp (ISO UTC).

| HTTP | Điều kiện |
|---|---|
| 400 | Sai kiểu path, JSON hoặc ràng buộc, URL không hợp lệ, chọn món chưa công bố, thiếu foodId khi chưa ánh xạ, gửi lượng khi từ chối |
| 401 | Thiếu hoặc sai JWT ở Security, hoặc không xác định được người dùng ở lớp ứng dụng |
| 403 | Tài khoản không hoạt động ở CurrentFoodUser |
| 404 | Không có phiên hoặc phiên thuộc người khác, item không thuộc phiên, món không tồn tại |
| 409 | Phiên chưa hoàn tất hoặc phần đã review |

Ví dụ lần lượt cho POST sai URL (400), GET phiên người khác (404), PATCH lặp (409).

```json
{"success":false,"message":"imageUrl must be a valid HTTPS Cloudinary URL from BE-05.","data":null,"timestamp":"2026-12-15T19:30:00"}
```

```json
{"success":false,"message":"Recognition session not found.","data":null,"timestamp":"2026-12-15T19:30:04"}
```

```json
{"success":false,"message":"Recognition item has already been reviewed.","data":null,"timestamp":"2026-12-15T19:30:11"}
```
