# LOCAL-STORES-01 — Offline local store discovery

Implementation checkpoint2026-11-29. Requirement approved64537e5735b09723,
Plan A2 approved0ea74d97dc6e39ba; Implementation draft, browser QA chưa thực hiện.

Grocery Nearby dùng JSON local cùng origin, Browser Geolocation và Haversine;
không Places API/Geoapify/FOSSGIS hoặc bản đồ nhúng trong luồng này. Tái sử dụng
controller, selection và handoff. Restaurant giữ nhánh provider/map cũ; không xóa
Leaflet/backend/config. Không schema/API/DB migration hoặc chain-aware pricing.

## Catalog v1

frontend/data/local-stores.v1.json có schemaVersion1, catalogVersion, checkedAt
UTC, regionCode DN_PILOT và chains/sources/stores. Release hiện rỗng0records,
không synthetic hoặc coverage được bảo đảm. DN_PILOT là nhãn nội bộ, không mã
hành chính hoặc bằng chứng giá/cửa hàng toàn Đà Nẵng. Fixtures chỉ tests/fixtures.

- Chain: id ASCII ổn định, name, kind CHAIN/INDEPENDENT.
- Source: id/name/sourceUrl HTTPS/checkedAt; permission gồm verified:true, basis,
  evidenceUrl HTTPS, allowedUses STORE_ADDRESS/STORE_COORDINATES/REDISTRIBUTE/
  DISPLAY, attribution, validUntil UTC hoặc null có durationBasis rõ ràng.
- Store: id/chainId/name/address/latitude/longitude/type SUPERMARKET hoặc FOOD_STORE,
  regionCode/checkedAt; provenance gồm addressSourceId/coordinatesSourceId và
  regionEvidenceUrl HTTPS. Evidence dữ liệu/quyền thật cần Owner review riêng.

Validator reject toàn catalog khi một record sai: duplicate IDs/references,
permission thiếu/hết hạn, timestamp UTC invalid/future/order, tọa độ nonfinite/
coerced/out-of-range hoặc type ngoài scope. Giới hạn1MiB,1000stores/200chains/
200sources; string bounds theo Plan. Defensive copy/freeze; không tự gộp hai ID
cùng tọa độ. Permission metadata hợp cấu trúc không tự xác nhận quyền pháp lý.
Loader fixed same-origin URL, redirect:error, credentials:omit, referrerPolicy:
no-referrer, bounded stream; không gửi GPS hoặc tự tải source/evidence URLs.

## Search, UI và privacy

Default1500m, radius500/1000/1500/3000/5000; categories all/supermarket/food.
Haversine Earth radius6371000m, raw d<=radius, sort distance rồi ID lexical,
top20 sau filter. Khoảng cách đường chim bay, không ETA/quãng đường thực.
Empty khác catalog error; không fallback provider hoặc tự nới radius.

User action/consent local và TTL5phút hiện có; không lưu GPS/results vào storage,
log hoặc DB. Browser/OS có thể dùng dịch vụ định vị riêng. Permission revalidate
lúc search và timer invalidate khi hết hạn; selection/snapshot kiểm lại expiry.
Mode transition clear consent/results và abort pending. Grocery direct map/focus
return trước tạo map/tile. Local UI hiển thị chuỗi/địa chỉ/nguồn/ngày kiểm tra,
coverage có thể thiếu/đã đổi; không xác nhận stock/giá/tồn kho/budget chi nhánh.

Directions URL Google Maps destination-only, không key/origin GPS, click mở tab
mới noopener/noreferrer; không prefetch/preconnect. Native GPS hoặc Google route
thực không được suy PASS từ fixtures. Không mở rộng restaurant feature ở task này.

## Evidence và giới hạn

Targeted6files:165Pass/0Fail. Full npm test:208Pass/0Fail/0Skip. Logs:
work/LOCAL-STORES-01/evidence/implement-a2/targeted.log và frontend-final.log.
Historical121/5,129/0,207/1 giữ nguyên; không ghi đè baseline các task khác.
Browser B01–B04/workbook thuộc Test; native GPS/Directions thực và real store
coverage/permission accuracy còn Pending. DATA08 vẫn35observations và0importable/
runtimeaccepted, REC04 TC29 và LIVE không được đóng bởi unit tests này.
Không DB/provider/collection/commit/push trong Implementation.
