# NEARBY-QUALITY-01

Implementation offline, 30/11/2026. Requirement50c043727ab0ac17,
Plan189581f50a123538. Functional browser/live acceptance chờ Test gate.

Grocery dùng FoodAINearbyMap/Leaflet hiện có: consent và vị trí hợp lệ cho phép
hiện user marker, store markers và vòng radius mét, kể cả0kết quả. Radius/filter/
vị trí đổi thì đồng bộ vùng tìm; chọn card hoặc resize không refit vùng tìm kiếm.
Loại class layout list-only ở renderer, dùng layout map hiện có, không đổi CSS.
Local catalog search giữ nguyên: GPS Grocery không gửi Backend/Geoapify.

Consent Grocery nay nói rõ FOSSGIS nhận IP và vùng map, có thể suy vị trí gần đúng.
Chuyển mode hủy tác vụ/kết quả và reset consent; cần đồng ý lại. Existing location
expiry,leave/logout cleanup được giữ. Thu hồi không thể thu hồi request đã gửi,
nhưng ngăn map mount mới và giải phóng layers/listeners qua destroy.

Eat Out loại tên null/không chuỗi/blank, trim tên hợp lệ ở Backend và browser;
lọc trước dedupe để bản ghi tên không hợp lệ không chiếm ID của bản ghi hợp lệ.
Không thay request/response DTO hoặc provider. Không có evidence field closure
được bảo đảm trong endpoint hiện dùng: không thêm heuristic, không coi thiếu
opening_hours là ngừng hoạt động. Card/popup ghi Geoapify/OpenStreetMap và
“Chưa xác minh hoạt động”. Không có live operational-status acceptance.

Directions vẫn theo tọa độ, không origin. Search Google Maps dùng tên+địa chỉ
có sẵn, URL-encode và base cố định; không truyền Geoapify ID thành Google ID.
Thiếu địa chỉ hiển thị “Chưa có địa chỉ”; search chỉ tên. URL quá2048ký tự không
sinh link thay vì gửi query bị cắt; mọi external open cần click,không tự gọiGoogle.

## Verification

- Frontend `npm test`:230Pass,0Fail,0Skipped.
- Backend offline PlacesServiceTest/PlacesControllerTest/GeoapifyClientTest:
  16tests,0Failures,0Errors,0Skipped; BUILD SUCCESS.
- Unit tests dùng fixtures/mocks; không chứng minh live tiles,provider freshness,
  browser lifecycle hay chất lượng5địa điểm. Existing regression cases được giữ;
  assertion list-only/zero-tile Grocery được cập nhật theo consent mới.
- Evidence và baseline delta: work/NEARBY-QUALITY-01/evidence/.

## Trước live/manual QA

Chỉ Test sau04approved. Detailed FOSSGIS usage/privacy vẫn cần xác minh vì công
cụ bịAnubis chặn;không bypass. Owner cần authorize campaign mới với quota/cost
guard0VND,vùng QA công khai và caps theoPlan§5. Không kế thừa campaign cũ,không
live calls trongImplementation. Google Maps chỉ nguồn đối chiếu,không ground
truth. Mẫu5địa điểm và ratesM/D/U chưa thực hiện,giữPending tớiTest.
