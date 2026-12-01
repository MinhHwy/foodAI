# PRODUCT-READINESS-01 · Data Provenance & Governance

## 1. Danh mục 20 món ăn tiếng Việt & Đối chiếu Dinh dưỡng (M2)

- **File:** `foods-vietnamese-catalog.sql`
- **Target DB:** `foodai_staging` (đã cập nhật `name_vi` và `description` cho ID `22`–`41`, giữ nguyên `model_food_classes`).
- **Kết quả đối chiếu với 77 `ingredients`, 69 `nutrition_references` và 30 `recipes` (30/11/2026):**
  - Toàn bộ 30 `PUBLISHED` `recipes` (`id` `4`–`33`) đều có `food_id = NULL` và thuộc nhóm món gia đình `DATA-03..07` (không trùng 20 món YOLO).
  - Không có công thức nào trong 30 công thức đạt 100% nguyên liệu có `nutrition_references` (`lines_with_nut_ref < ing_lines`).
  - **Kết luận:** **0/20** món YOLO có thể tính dinh dưỡng suy ra từ 30 công thức hiện có.
- **Phân biệt hai loại dữ liệu dinh dưỡng khi chuẩn bị nạp:**
  1. **Tham chiếu trực tiếp (`VERIFIED`):** Lấy trực tiếp trên 100g từ nguồn chuẩn (Viện Dinh dưỡng Quốc gia Việt Nam / USDA FoodData Central), ghi rõ `nutrition_source` và `data_quality = 'VERIFIED'`.
  2. **Ước tính từ công thức (`ESTIMATED`):** Tính tổng từ `recipe_ingredients` × `nutrition_references` chuẩn hóa về 100g khi 100% nguyên liệu chính có nguồn; ghi rõ là giá trị ước tính, không gắn nhãn `VERIFIED`.
  - Món nào chưa có cả hai nguồn trên thì **bắt buộc giữ `NULL` và `nutrition_status = 'PENDING'`** (không bịa số, không điền `0`).

## 2. Nguồn cửa hàng (M3)

- **File:** `frontend/data/local-stores.v1.json` (`1.1.0-osm-dn`, 11 cửa hàng tại Đà Nẵng từ OSM Nominatim).
- **Giấy phép:** ODbL 1.0 (`© OpenStreetMap contributors (ODbL)`), có `permission.verified = true` và `provenance.regionEvidenceUrl` tới từng node/way OSM.

## 3. Nguồn giá thay thế cho DATA-08 (M4)

- **Open Prices (`currency=VND`):** Đã kiểm tra trả `total = 0`. Không lặp lại truy vấn.
- **Phương án thay thế hợp pháp (tận dụng `price-catalog.v3` & `Data08PriceImport`):**
  1. **Hóa đơn / phiếu tính tiền thực tế (khuyến nghị):** Owner hoặc người thu thập chụp/nhập giá trực tiếp từ hóa đơn mua hàng thực tế tại các chuỗi Đà Nẵng (ví dụ `WinMart+`, `Co.opMart`, `Lotte Mart`, `Bách Hóa Xanh` đã có trong `local-stores.v1.json`), ghi rõ `observedAt`, `regionCode = 'DN_PILOT'`, `channel`, `netQuantity` + `unit`, `costBasis`, giữ ảnh hóa đơn làm chứng từ private (không chứa PII), đóng gói thành `price-catalog.v3.pending.json` và duyệt exact subset trước khi chạy `Data08PriceImport`.
  2. **Bảng giá / xác nhận bằng văn bản từ merchant:** Nếu có thỏa thuận trực tiếp với cửa hàng/nhà cung cấp cho phép hiển thị giá tham khảo.
