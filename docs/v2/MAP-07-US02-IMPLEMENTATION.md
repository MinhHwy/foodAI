# MAP-07-US02 — Eat Out

Implementation stage, 2026-11-26. Requirement and Plan approved; Implementation awaiting Owner approval.

Recommendations có nút **Ăn ngoài · Tìm quán gần đây** ngoài form tạo thực đơn. Có thể dùng khi chưa có menu, khi đang tạo menu hoặc catalog trả empty/error. Nút không gửi yêu cầu đề xuất thực đơn; nếu một request REC đang chờ, router hiện có hủy request khi chuyển trang.

Luồng: Recommendations → Nearby (`restaurant`, category `all`) → người dùng chủ động lấy vị trí → đồng ý provider → chọn loại/bán kính → Tìm địa điểm → chọn card/marker → Directions. Vào Nearby không tự cấp consent, gọi GPS hoặc tìm Places. Dùng lại cùng Geoapify proxy, Leaflet, tile provider và Google Maps destination-only links; không thêm endpoint/DB/schema.

Loại địa điểm: tất cả nơi ăn uống, nhà hàng/quán ăn, cà phê, ăn nhanh. Bán kính giữ 500/1000/1500/3000/5000 m. Đổi filter không tự search. Không có lọc món/cuisine hoặc dữ liệu menu, giá bán, calories, rating, giờ mở cửa, tồn kho mới. POI chỉ là thông tin provider; khoảng cách là đường chim bay.

Context nguyên liệu US01 vẫn ở bộ nhớ theo lifecycle hiện có, nhưng panel và wrapper được ẩn trong restaurant mode. Quay lại grocery trong cùng phiên giữ context còn hợp lệ. Đổi mode abort/invalidate request và POI selection cũ; response đến muộn không được khôi phục dữ liệu grocery. Auth/consent cleanup dùng cơ chế hiện có.

## Verification trong Implementation

Từ `foodAI/frontend`:

```powershell
node --test tests/recommendations.test.cjs tests/nearby-places.test.cjs tests/nearby-ux.test.cjs tests/meal-shopping-context.test.cjs
npm test
```

- Targeted unit: **69 Pass / 0 Fail / 0 Skip**.
- Frontend/schema regression: **126 Pass / 0 Fail / 0 Skip** (bao gồm targeted tests, không cộng hai số).
- 8 tests mới: entry ngoài form, delegated click, auth/route guards, pending REC abort, meal-context preservation, late grocery rejection, panel lifecycle và restaurant filters.
- Tests dùng synthetic fixtures/VM và router/service thực, không DB/provider/browser live.
- Raw logs/baseline/task delta tại `D:/FoodAI/work/MAP-07-US02/evidence/implement-20261126/`. Lỗi sandbox `spawn EPERM` và lần lỗi fixture camera ban đầu được giữ riêng, final runs exit 0.

## Còn chờ QA

Sau Implementation approval: browser fixture E2E, cross-tab storage event, map/list interaction, Directions, keyboard và responsive 320/390/768/1280px theo Plan. Chưa có browser hoặc visual PASS cho US02 trong lượt implement. Không tuyên bố native-device/live-provider/full release readiness.

LIVE-ACCEPT-01 giữ 46 Pass / 0 Fail / 8 Pending và ZP-B01 chưa đóng; FRONTEND-ASSETS-01 giữ COMPLETED 21/21. Không đổi approved asset visual baseline, credentials hoặc cấu hình hệ thống.
