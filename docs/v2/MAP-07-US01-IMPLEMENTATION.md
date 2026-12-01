# MAP-07-US01 — Cook at Home

Implementation stage, 2026-11-22. Chưa nghiệm thu QA/review, chưa có live E2E US01. Requirements/plan: `D:/FoodAI/work/MAP-07-US01/01-requirement.md`, `03-plan.md`.

## Hành vi

Từ kết quả Gợi ý thực đơn, chọn một bữa để mở ingredients theo từng món. Bấm “Tìm cửa hàng thực phẩm gần đây” để chuyển sang Nearby grocery. Lượng nguyên liệu/số khẩu phần lấy từ response đã validate, không scale theo ô nhập chưa submit hoặc cộng nguyên liệu cùng tên giữa các món.

Controller `frontend/js/core/meal-shopping-context.js` giữ defensive snapshot trong memory, identity bằng result revision/index. Không dùng tên món/mealNumber làm khóa; không giữ token/GPS/POI/input ngân sách trong context hoặc URL/storage. Snapshot chỉ chứa fields recipe/provenance/metrics cần hiển thị. Invalid data xóa context thay vì dùng partial/stale selection.

Recommendations sở hữu response và kiểm lại auth/result/revision trước selection. Submit/reset/result replacement invalidate context trước async. Rời nhóm REC/Nearby, logout/token change và pagehide xóa context; quay REC có thể chọn lại từ kết quả hiện tại, không khôi phục lựa chọn cũ. Clear/revoke/expiry vị trí có thể giữ recipe không GPS trong cùng phiên nhưng không khôi phục consent/POI hoặc tự search. Auth expiry phát hiện qua cơ chế 401 hiện có; không thêm background token polling.

Nearby có slot recipe riêng, chỉ hiện grocery. Slot cập nhật không thay map container; restaurant hiện có không trình bày ingredients như menu quán. Dùng lại location service/TTL, provider consent, Leaflet/FOSSGIS, category/radius, list-marker selection và Google Maps destination-only. Handoff không xin GPS, không tự cấp consent hoặc gọi Places. Người dùng vẫn phải bấm lấy vị trí, đồng ý chia sẻ với provider và chủ động tìm.

## API và dữ liệu

Không đổi backend/API/schema. Giữ `POST /api/v1/recommendations/menus` và `POST /api/v1/places/nearby`; không gửi ingredients hoặc budget sang Geoapify. Không sửa database/seed hoặc sửa recipe không đạt validator để ép thành công.

UNKNOWN/PARTIAL/null giữ nguyên, không chuyển null thành 0. Metrics theo món, không dùng tổng menu nhiều bữa làm giá bữa chọn. Giữ provenance, draft/not-kitchen-tested và giới hạn giá/nutrition. POI không chứng minh cửa hàng bán nguyên liệu, tồn kho, giá mua hay khả năng đáp ứng ngân sách.

## File implementation

- Thêm controller và `frontend/tests/meal-shopping-context.test.cjs`.
- Sửa `frontend/index.html`, `js/pages/recommendations.js`, `js/pages/nearby.js`, `js/events.js`, `js/router.js`, `js/script.js`.
- Sửa CSS Recommendations/Nearby, đăng ký unit file trong package.json và bổ sung regression trong recommendations.test.cjs.
- Tạo tài liệu này; giữ nguyên backend/AI/database/core Maps/Places và browser integration files/workbook.

## Kiểm chứng

`npm test` từ frontend: **115 PASS / 0 FAIL / 0 SKIP** (101 baseline +14 tests mới). Gồm controller, actual frontend handlers/router bằng VM spies, quantity/provenance/null, missing/stale context, handoff zero implicit requests, lifecycle/auth/races, panel update và regression recognition/diary/geolocation/Maps/schema static/PRE helpers.

Lượt full regression đầu có 1 failure do clear location dư ở router; đã chuyển session invalidation vào resetRecommendations sau khi đồng bộ owner token và chạy lại PASS. Không sửa/yếu hóa assertion baseline. Node spawn bị sandbox EPERM, chạy lại được cho phép ngoài sandbox; đây không phải lỗi ứng dụng. Log/evidence nằm work/MAP-07-US01/evidence, không chứa credential hoặc vị trí cá nhân.

## Chưa kiểm chứng / gate tiếp theo

- Browser QA B1–B10, mobile390px/focus/Leaflet thật và live read-only staging/provider chưa chạy ở implement. Unit DOM stubs không thay browser proof.
- REC-02 chưa hoàn tất test/review; cần approvals trước nghiệm thu US01.
- Không gọi Places live, không chạm MySQL, không tạo fixtures trong catalog. Không kết luận release READY.
- Testcase spec/workbook thuộc stage test sau implement approval. Nếu QA cần sửa application/helper phải reopen implement đúng workflow.
- Không triển khai US02 trước khi US01 được duyệt nghiệm thu; không commit/push/merge.
