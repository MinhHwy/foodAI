# MAP-UX-01 — Nearby UX + Google Maps Directions

Ngày: 2026-11-17. Branch: `duyanh_closebeta`. Trạng thái: **đã sửa BUG-MAPUX01-11 trong stage implement được reopen; developer verification PASS, chờ approval implement và QA retest độc lập**. Không tự duyệt test gate.

## 1. Files changed

- `frontend/js/pages/nearby.js`: header/controls, list-map workspace, category/card helpers, directions có điều kiện, cập nhật từng slot giữ map node/focus/scroll.
- `frontend/css/pages/nearby.css`: desktop hai cột, mobile/tablet một cột, map lớn, selected marker/card, focus và nút/link 44px.
- `frontend/js/events.js`: chọn thân card, không chặn link/nút con.
- `frontend/js/core/nearby-places.js`: validate metadata, dedup ID, selected card/aria-pressed, walking URL.
- `frontend/js/core/nearby-map.js`: mount/sync idempotent, reconcile markers, popup/highlight/selection hai chiều, resize/teardown.
- `frontend/js/router.js`: cập nhật riêng Nearby đã mount; các view khác và hooks REC-02 giữ nguyên.
- `frontend/tests/nearby-places.test.cjs`: thêm boundaries/URL/dedup/metadata tests.
- `frontend/tests/nearby-ux.test.cjs`: 13 unit/VM tests, gồm hai regression mới cho resize/pixel offset.
- `frontend/package.json`: đăng ký Nearby UX unit suite.
- `docs/v2/MAP-UX-01-IMPLEMENTATION.md`: báo cáo này.

Không sửa geolocation.js, script.js, responsive.css, backend, AI Service, DB, credentials hoặc rules workflow. Giữ dirty baseline DATA/REC trước task; không commit/push/merge/xóa untracked.

Lượt bugfix chỉ thay **3 file repo**: nearby-map.js, nearby-ux.test.cjs và báo cáo này. Hai browser integration-test files không thay đổi. Work artifacts/evidence bổ sung tại work/MAP-UX-01; scratch/bugfix-browser-roundtrip.cjs chạy harness hiện có trong bộ nhớ và thêm kiểm chứng round-trip, không sửa file stage test.

## 2. Before/after UX

| Trước | Sau (đã kiểm bằng browser fixtures) |
|---|---|
| Map 350px, nằm trong vùng dọc max-width 900px | Desktop list trái 280–360px, map phải co giãn cao 480–720px theo viewport |
| List nằm dưới map | Desktop list cuộn riêng; dưới 1100px list trước/map sau, tablet map 360px và mobile 320px |
| Card có tên/địa chỉ/distance | Thêm loại địa điểm theo categories API, selected state và nhóm thao tác rõ |
| UI render hủy/tạo map | Cùng Nearby cập nhật controls/results/availability, giữ map container và viewport |

Browser fixture đã kiểm 1280/1440/768/390/320px, không ngang, touch target ≥44px và list/map đúng thứ tự. Bottom nav/padding giữ nguyên. Ảnh before/after từ QA tại work/MAP-UX-01/evidence; before được phục dựng bằng tracked HEAD assets, không tuyên bố runtime trước đây. Ảnh bugfix sau cùng trong evidence/bugfix-browser-final. Tiles dùng PNG trắng fixture, không là tile live.

## 3. Map interactions

Click thân card hoặc nút Xem trên bản đồ đi qua `FoodAINearbyMap.focus(id)`: chọn state/card, đổi marker highlight/z-index, setView đến POI ở zoom tối thiểu 16 và mở popup. Click marker dùng cùng đường, đưa card tương ứng vào vùng nhìn. Directions link không bị handler thân card nuốt.

Map/tile layer được giữ khi container/consent/vị trí vẫn hợp lệ. Markers reconcile theo ID, cập nhật vị trí/text hoặc remove theo results. Thay metadata/status/selection không fitBounds lại. Search/filter xóa results thì xóa POI markers nhưng không reset viewport; tập POI mới hoặc geometry/vị trí mới fit một lần. Repeated render không tạo marker/map trùng.

ResizeObserver (fallback window.resize) gộp requestAnimationFrame. Bugfix dùng trackResize=false để có một chủ thể cập nhật kích thước; native Leaflet window resize không còn chạy đua với observer. Chỉ xử lý khi container có kích thước dương và thực sự thay đổi. Giữ center/zoom trước invalidateSize({animate:false,pan:true}); nếu Leaflet vẫn thay center do rounding thì setView(center,zoom,{animate:false,reset:true}) trên **cùng instance/layers**, không fitBounds/recreate map. Resize không đổi size hoặc render đơn thuần không setView/reset. Guard instance/observer/rAF teardown vẫn giữ nguyên.

### Root cause có bằng chứng

1. nearby-map.js cũ dùng pan=false, trong khi Leaflet 1.9.4 Map.js:557–597 chỉ `_rawPanBy(offset)` khi pan=true. Với kích thước mới, mất bước bù pixel offset làm lệch tâm. Đường observer và native `_onResize` (Map.js:1333) đều invalidate: nếu lần đầu đã tiêu thụ size delta thì lần sau không còn bù được.
2. Chỉ đổi pan=true đã được chạy browser và **vẫn FAIL** (evidence/bugfix-places.log): Leaflet tính `oldSize/2` và `newSize/2` rồi round mỗi phía. Chênh lệch chiều cao lẻ (65vh: 624→585 trong ca browser) có thể để lại sai lệch nửa pixel. getCenter không còn bằng saved center theo tolerance mặc định; zoom/instance vẫn đúng.
3. Native setView pan nhanh cũng làm tròn pixel offset, nên sửa cuối dùng reset:true có điều kiện để phục hồi đúng geographic center sau resize thực. Không reset map khi render, không thêm listener/marker, không timeout che lỗi.

Unit regression gọi chính hàm invalidateSize đọc từ Leaflet đã cài và FAIL trước sửa (0 compensation thay vì 1). Unit mới kiểm desktop/mobile, observer/fallback, cùng selectedId/marker/instance và no-op size; browser kiểm center địa lý thật trên Leaflet, là bằng chứng quyết định. Không chỉ dựa stub đếm call như trước.

Popup dùng textContent, không HTML từ provider. Categories không nhận diện được ghi Chưa rõ loại địa điểm; tên/địa chỉ thiếu báo rõ. Không thêm rating, giờ mở cửa, giá hoặc tồn kho.

## 4. Google Maps directions

Tái sử dụng helper `placeDirectionsUrl(place)`, bổ sung `travelmode=walking`. Chỉ number hữu hạn trong bounds latitude ±90, longitude ±180, gồm zero/biên. Null/string/NaN/Infinity/out-of-range trả null; view không tạo anchor khi URL invalid.

URL cố định `https://www.google.com/maps/dir/?api=1&destination=...&travelmode=walking`, destination encodeURIComponent tọa độ POI từ API. Không origin người dùng, JWT hoặc API key. Link target=_blank, rel=noopener noreferrer; Google Maps được mở do click chỉ đường, không do chọn card/marker. Người dùng có thể chỉnh hành trình trong Google Maps. Không Maps JS SDK/key/routing API mới.

## 5. Test results

| Kiểm tra lượt bugfix hiện tại | Kết quả |
|---|---|
| Regression mới trước sửa | **1 FAIL đúng nguyên nhân**, size change không bù offset |
| Nearby UX focused sau sửa | **12 PASS** trước khi thêm ca no-op/fractional; full suite sau cùng bao gồm cả 13 UX tests |
| Full frontend/schema `npm test`, ngoài sandbox | **81 PASS, 0 FAIL, 0 SKIP** |
| Places browser hiện có + round-trip verification | **22 PASS, 0 FAIL** (21 suite cases + 1 scratch verification) |
| Geolocation browser sau fix cuối | **11 PASS, 0 FAIL** |
| Live provider/OS geolocation | NOT RUN; không cần DB/provider để xác minh resize |

Coverage unit: numeric boundaries, missing/escaped text, categories, invalid links, duplicate IDs/selection/no auto-search, map/tile/marker/fit counters, metadata-only updates, coordinate reconciliation, resize coalescing/cleanup, tile error/stale callbacks, slot DOM giữ map/list scroll, events links/trusted click, router exit/logout/REC hook.

Evidence mới tại work/MAP-UX-01/evidence: bugfix-before.log (red), bugfix-unit.log, bugfix-regression-final.log, bugfix-places-final.log, bugfix-geolocation-final.log. Google URL validation, consent, expiry/revoke/logout, injection protection, error/empty/retry và MVP/REC regression vẫn pass. Dữ liệu hoàn toàn synthetic, không gửi backend/catalog/provider.

## 6. Browser E2E

**Đã chạy developer verification theo yêu cầu bugfix**, không thay thế approval/retest của stage test. Harness hiện có + scratch wrapper dùng Leaflet/Chromium thật, auth/Places/tiles/location fixtures. B3 ban đầu đã chuyển sang centerUnchanged=true và zoomUnchanged=true; round-trip 1440→390→1280 giữ center/zoom/node, selectedId/card/marker, 3 markers, không thêm instance/remove/fit. B1 vẫn đo layout/touch ở đủ 5 viewports. Tab Google mở rồi bị intercept trong test, không gửi dữ liệu ra ngoài.

Roles integration-test/testcase-book đã được user cho phép cấu hình ở lượt QA trước; không sửa lại trong bugfix. QA cần retest sau approval implement, cập nhật 05-test-report/spec và chuyển round-trip scratch thành case tích hợp chính thức ở đúng stage. Giữ nguyên báo cáo QA fail cũ làm evidence lịch sử, không tự đổi nó thành PASS hoặc approve test. Browser INVALID_POSITION/watchdog riêng và Excel/openpyxl blocker từ QA trước còn cần xử lý ở stage test.

## 7. Privacy/security

- GPS chỉ sau trusted user activation. Places chỉ POST qua backend/JWT sau vị trí còn hạn + consent + nhấn tìm. Filters và selection không tự tìm Places.
- Tiles vẫn FOSSGIS/OSM Deutschland và chỉ sau consent. Pan/zoom sau consent có thể tải tile theo hoạt động bản đồ; không prefetch/proxy mới.
- Tọa độ/POI/selectedId nằm trong bộ nhớ, không persist/log. Existing expiry 5 phút/clear/logout/route cleanup giữ nguyên; không thêm IP hoặc mock location trong sản phẩm.
- Google link chỉ có POI destination, không FoodAI origin người dùng/key/JWT. Provider text escape/textContent; không unsafe href hoặc HTML popup.
- Không SQL/DB/auth/security/client core change, không keys mới; không thay Windows/DNS/firewall/Chrome policies.

## 8. Known limitations

- Developer browser checks đã pass; QA độc lập và cập nhật Excel/report gate chưa hoàn tất. scrollIntoView behavior có thể khác giữa browser/thiết bị; chưa đánh giá trên thiết bị vật lý.
- Runtime geolocation browser/OS và nguồn POI có thể lỗi độc lập với UI; UI giữ trạng thái lỗi, không tự sửa quyền/hạ security/fallback vị trí.
- Không đánh giá lại provider policy/SLA hoặc tải lớn; giữ giới hạn triển khai FOSSGIS hiện có.
- Không có route/polyline hoặc ETA trong Leaflet; Google xử lý hành trình ngoài FoodAI.
- Scope tool không theo dõi repo độc lập foodAI: đối chiếu baseline SHA-256 riêng để phát hiện file ngoài scope. Không coi PASS scope là dirty tree sạch.

## 9. Readiness for MAP-07

Nearby UX cung cấp chọn POI và mở directions, nhưng **chưa triển khai MAP-07/shopping list bridge**. POI không chứng minh cửa hàng có nguyên liệu/giá/tồn kho. Chưa truyền GPS sang recommendation hoặc lưu location trong recommendation run. MAP-07 cần workflow shopping riêng và evidence dữ liệu, không được suy readiness toàn tính năng từ unit UI PASS.
