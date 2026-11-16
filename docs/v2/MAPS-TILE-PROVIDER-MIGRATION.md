# FoodAI Maps: chuyển tile provider trong mã nguồn

Ngày: **16/11/2026**. Branch: `duyanh_closebeta`.

**READY cho luồng Maps staging/đồ án phi thương mại đã kiểm thử.** LIVE E2E dùng DNS và Chromium mặc định đạt **19 PASS / 0 FAIL**, TC-07 và TC-16 PASS. Đây không phải chứng nhận SLA, tải lớn, triển khai thương mại hoặc toàn bộ FoodAI V2.

## 1. Nguyên nhân và phạm vi

Provider cũ dùng URL đúng `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, nhưng đường DNS hiện tại trả loopback, gây connection refused. Thử nghiệm trước dùng phân giải khác còn gặp TLS reset; xem [DNS diagnostics](MAPS-DNS-DIAGNOSTICS.md) và [LIVE E2E cũ](MAPS-REAL-E2E-REPORT.md). Thay đổi lần này chuyển **dịch vụ tile**, không sửa hoặc tuyên bố đã sửa DNS/TLS của hostname cũ.

Không đổi DNS IPv4/IPv6 Windows, hosts, firewall, proxy, VPN, Wi-Fi, router, registry, chứng chỉ hoặc policy. Không chạy script đổi DNS/rollback đã chuẩn bị trước đó. Chromium LIVE không có resolver rule, proxy flag, TLS bypass hay network workaround. Không sửa database/migration, AI Service, credentials hoặc logic recognition/diary/menu. Không commit/push/merge; giữ nguyên các thay đổi chưa commit có sẵn.

## 2. So sánh provider và kiểm tra thực tế

Probe dùng DNS mặc định, Node HTTPS HEAD và Chromium mặc định. Không truyền key vào browser. Các tile thử ở khu vực công khai Bến Thành, hai ô lân cận z15; không thu thập tile hàng loạt. Receipt: [provider probe](../../artifacts/maps-dns/providers-2026-11-16T09-54-42-083Z/results.json). Các artifact nằm trong thư mục Git-ignore.

| Provider | HTTPS / Chromium thực tế | Điều kiện, key, chi phí | Quyết định |
|---|---|---|---|
| Geoapify raster | HEAD 200; 1 ảnh thật decoded, DNS mặc định | Leaflet XYZ; tài liệu yêu cầu key. Browser key cần referrer/origin restriction; không dùng secret Places. Free công bố 3.000 credits/ngày, tối đa 5 requests/s; tile 0,25 credit. Attribution OSM, Geoapify, OpenMapTiles tùy style | Không chọn vì chưa có browser key riêng với restrictions được xác minh. Một response không key không chứng minh quyền dùng anonymous hoặc ổn định |
| CARTO Voyager | HEAD 200; Chromium decoded nhưng ảnh ghi **API KEY REQUIRED**, không phải basemap sử dụng được | Raster tương thích Leaflet, yêu cầu CARTO key. Tài liệu hiện tại công bố free non-commercial tới 5M requests/tháng; commercial tới 1M. Attribution OSM + CARTO; restrictions/quota cần cấu hình riêng | Không chọn; HTTP 200 không được coi là PASS khi là ảnh cảnh báo. Không tự tạo key hoặc đăng ký dịch vụ |
| **OSM Deutschland / FOSSGIS** | HEAD 200; **4/4 ảnh decoded**, desktop/mobile, 0 network failure | HTTPS XYZ dùng Leaflet trực tiếp, không key. Chính sách website cho phép nhúng phi thương mại, giới hạn băng thông/rate theo IP; không công bố quota số cố định. Có thể chậm/rate-limit; không dành cho tải lớn | **Chọn cho đồ án phi thương mại**, sau probe nhiều tile/viewport và LIVE E2E riêng |
| OpenTopoMap | HEAD 200; **4/4 ảnh decoded**, desktop/mobile, 0 failure | Raster Leaflet, no key; tài liệu usage nêu CC-BY-SA, OSM/SRTM/OpenTopoMap attribution. Topographic thay vì street basemap | Không chọn: lớp đường phố FOSSGIS phù hợp luồng tìm địa điểm hơn. Chưa kiểm thử mọi zoom hoặc LIVE app với OpenTopoMap |
| OSM France | Không gọi tile sau kiểm tra policy | Miễn phí có điều kiện tích lũy, trong đó bản đồ phải truy cập công khai không cần login | Không phù hợp trang Nearby hiện yêu cầu đăng nhập; không đổi auth để dùng provider |

Không chọn dựa vào một response: FOSSGIS được kiểm tra bằng HTTP client, hai tile trên hai viewport, xem ảnh, rồi toàn luồng ứng dụng với tile vùng/zoom khác. Provider probe có 10 image response 200 tổng cộng, trong đó CARTO là warning image. Số này tách khỏi LIVE app; không cộng ảnh cảnh báo vào thành công của bản đồ.

Nguồn chính thức đã kiểm tra:

- [OSM Deutschland usage / German style](https://openstreetmap.de/germanstyle/) và [dịch vụ OSM Deutschland](https://openstreetmap.de/nutzen/dienste-osm-de/): nhúng website phi thương mại, hạn chế bandwidth, không bulk/offline. Trang điều khoản chi tiết FOSSGIS được liên kết trả Anubis Access Denied khi đọc bằng công cụ web; không bypass. Quyết định giới hạn ở phạm vi phi thương mại được nêu rõ trên trang chính thức đọc được.
- [Trang tile FOSSGIS](https://tile.openstreetmap.de/): attribution/licence ảnh bản đồ CC BY-SA 2.0. Style có nhãn/localization Đức bên cạnh tên địa phương, đã thấy trên preview; không phải lớp Geoapify Places.
- [Geoapify Maps](https://apidocs.geoapify.com/docs/maps/map-tiles/), [key restrictions](https://myprojects.geoapify.com/help/api-keys/), [pricing](https://www.geoapify.com/pricing/), [credit costs](https://www.geoapify.com/pricing-details/). Browser/server key nên riêng; mọi key trong cùng project chia sẻ quota. Không suy luận quota tài khoản từ giá công bố.
- [CARTO key và free tiers](https://carto.com/basemaps/apikey/), [terms](https://carto.com/legal/basemap-terms/): tài liệu hiện tại yêu cầu key; không áp dụng hướng dẫn cũ rằng hosted CARTO luôn dùng anonymous miễn phí.
- [OSM France policy](https://www.openstreetmap.fr/usage/) và [OpenTopoMap usage](https://www.de.opentopomap.org/about): OpenTopoMap có bản trích nội dung usage trong search, nhưng open toàn trang bị lỗi decode/502; không coi đã đọc toàn bộ điều khoản triển khai của phương án này.

## 3. Provider được chọn và thay đổi tối thiểu

URL mặc định mới:

```text
https://tile.openstreetmap.de/{z}/{x}/{y}.png
```

Giữ nguyên Leaflet tự host và Geoapify Places qua Spring Boot. Không key mới, không proxy/cache tile ở backend, không retry vô hạn hoặc fallback ngầm sang provider khác. Browser cache hoạt động bình thường; không thêm prefetch/offline/download. Chỉ tải sau có vị trí tạm và consent.

Attribution hiển thị trên bản đồ: OpenStreetMap contributors, Tiles FOSSGIS, CC BY-SA 2.0, có link tương ứng. Attribution Geoapify/OSM của danh sách POI giữ nguyên. Consent nêu rõ tile provider FOSSGIS nhận vùng bản đồ/IP.

| File sửa/tạo trong nhiệm vụ này | Mục đích |
|---|---|
| `frontend/js/core/nearby-map.js` | Đổi default tile URL/attribution; trạng thái loading, ready, error theo Leaflet events; danh sách POI vẫn sử dụng được khi tile lỗi |
| `frontend/js/pages/nearby.js` | Cập nhật nội dung consent đúng nhà cung cấp tile |
| `frontend/tests/maps-real-e2e.cjs` | Theo dõi hostname mới, URL/time; loại khả năng launch DNS override, dừng nếu env diagnostic cũ được đặt; kiểm tra mọi tile DOM hiện tại decoded, attribution FOSSGIS và network |
| `frontend/tests/places-browser.cjs` | Đổi tile fixture route; regression tile lỗi vẫn giữ POI và phục hồi khi tải map mới |
| `docs/v2/MAPS-TILE-PROVIDER-MIGRATION.md` | Báo cáo này |
| `docs/v2/MAPS-REAL-E2E-REPORT.md` | Thêm liên kết kết quả mới, giữ nguyên bằng chứng thất bại cũ |
| `artifacts/maps-dns/provider-probe.cjs` (ignored) | Probe mặc định, không dùng credentials/Places hoặc sửa hệ thống |

Các file MAP khác, backend launcher và module Places đang uncommitted đã tồn tại từ trước, không phải thay đổi mới trong nhiệm vụ này. `git diff --stat` không hiển thị nội dung module đang untracked; danh sách trên là phạm vi sửa của lần này.

Deployment override `FoodAIMapConfig` vẫn tồn tại để không phá cấu hình đang có. Nếu đổi provider qua override phải cập nhật cả attribution/consent và đánh giá lại policy; LIVE lần này dùng default mới, không override.

## 4. LIVE E2E với dịch vụ thật

Run: **2026-11-16T09:57:48Z**, [receipt](../../artifacts/maps-real/2026-11-16T09-57-48-625Z/results.json).

- Frontend thật: `http://127.0.0.1:5500`.
- Spring Boot thật: port **50630**, khởi chạy bằng launcher hiện có với `-ReadOnlyCheck`; Hibernate validate, datasource guard và `SELECT DATABASE()` xác minh **127.0.0.1:3306/foodai_staging**.
- Tài khoản QA staging đã có, đăng nhập UI thật HTTP **200**. Không tạo user/reset password/token giả.
- Geoapify thật, tiles FOSSGIS thật. **Chỉ GPS được giả lập** tại 10.7725,106.6980; browser network mặc định, không interception LIVE.
- Hai query Geoapify mới: grocery/all/1.500 m và restaurant/restaurant/1.000 m, mỗi query **20 POI HTTP 200**. Có ba backend Places POST vì thêm một test thiếu JWT trả 401, không tới provider. Không cố tình vượt quota; không đọc remaining credits hoặc bật trả phí.

| Test | Kết quả |
|---|---|
| TC-07 tiles thật + markers | **PASS**, mọi ảnh tile DOM tại thời điểm kiểm tra decoded, 20 markers |
| TC-16 console/network/CORS | **PASS**, không có tile transport/HTTP error, không page exception |
| Grocery / restaurant | **PASS**, 20 POI mỗi nhóm; tên/order khớp response |
| Consent trước request, revoke/clear | **PASS**, không Places/tile trước consent; xóa map/results và vị trí tạm |
| Category / radius | **PASS**, thay đổi payload sau thao tác chủ động |
| List/marker hai chiều | **PASS** |
| Google Maps directions | **PASS**, mở tab mới với destination đúng, không origin vị trí người dùng |
| Desktop 1280px / mobile 390px | **PASS**, 8 ảnh decoded mỗi viewport lúc kiểm tra; không overflow ngang |
| Attribution | **PASS**, Leaflet/OSM/FOSSGIS và Geoapify/OSM hiển thị |
| Storage / unauthorized API | **PASS**, không lưu tọa độ; thiếu JWT trả 401 |
| Tổng TC-01–18 | **18 PASS / 0 FAIL** |
| Thêm security case | **1 PASS**; tổng runner **19 PASS / 0 FAIL / 0 BLOCKED** |

### Tile accounting và console

- **21 tile request events** trong browser.
- **20 HTTP 200 image-response events**; đây là đếm response headers, không phải 20 download hoàn tất độc lập.
- **0 HTTP errors / 0 connection refused / 0 connection reset / 0 transport failures khác**.
- **2 ERR_ABORTED cancellations**, cùng path `/15/26095/15398.png`, lúc 09:57:52.676 và 09:57:54.615 UTC khi map lifecycle loại tile. Một lần có response headers 200 trước cancellation, nên các số response/cancellation **có thể chồng lấn, không cộng thành tổng request**. Không đổi chúng thành transport success. Không có console tile error tương ứng; mọi tile đang hiển thị tại kiểm tra desktop/mobile đã decoded. Leaflet có thể hủy tile không còn cần khi fitBounds/remount/remove; các cancellation vẫn giữ trong receipt.
- TC-16 chạy trước intentional unauthorized test: console rỗng. Sau security test receipt có **1 console HTTP 401 dự kiến**, không phải lỗi map; không xóa khỏi receipt. `pageErrors=[]`.

Ảnh thật đã xem:

- [Desktop grocery](../../artifacts/maps-real/2026-11-16T09-57-48-625Z/desktop-grocery.png)
- [Mobile restaurant 390px](../../artifacts/maps-real/2026-11-16T09-57-48-625Z/mobile-restaurant.png)

Ảnh full-page mobile có thể thể hiện header/navigation fixed tại vị trí chụp; test không chứng nhận toàn bộ usability trên mọi thiết bị. Street map hiện rõ, attribution xuống dòng trên mobile.

MySQL: [verification](../../artifacts/maps-live/database-verification.json), **20 bảng có row hashes trước/sau giống nhau**, rawDataExported=false. Chỉ SELECT; không export raw rows. Backend/frontend do runner khởi chạy đã được dừng sau test. Không đưa secret, JWT hay raw backend log vào artifact.

## 5. Regression

| Suite chạy lại | Kết quả |
|---|---|
| Backend Places + nutrition/recognition/diary mock/unit và MVP HTTP contract | **49 tests PASS, 10 suites**, 0 fail/error/skip; không Spring DB context |
| `npm test` frontend/schema | **45 PASS / 0 FAIL** |
| MAP-02 browser fixtures | **11 PASS / 0 FAIL** |
| Places/Leaflet browser fixtures, gồm tile-error/recovery mới | **10 PASS / 0 FAIL** |
| LIVE runner | **19 PASS / 0 FAIL**, như trên |
| JS syntax, `git diff --check` | PASS |

Backend command:

```powershell
.\mvnw.cmd -q '-Dtest=GeoapifyClientTest,PlacesServiceTest,PlacesControllerTest,NutritionCalculatorTest,FoodDiaryServiceTest,RecognitionResultIngestionServiceTest,OwnershipTest,AiCallbackTest,CatalogNutritionDecouplingTest,MvpHttpContractTest' test
```

Mock browser receipts tách riêng, không dùng mock để chứng minh LIVE:
`artifacts/places/2026-11-16T09-57-23-739Z/` và `artifacts/maps/2026-11-16T09-58-33-299Z/`.
Không chạy lại recognition/Cloudinary/YOLO E2E thật; regression MVP ở đây là unit/HTTP/frontend fixtures. Không sửa các module đó.

## 6. Giới hạn và quyết định cuối

**READY cho Maps staging/đồ án phi thương mại đã kiểm thử, không còn blocker tile trên đường mạng mặc định trong phiên này.** Phương án không cần API key tile hoặc thay đổi thiết bị. Chọn FOSSGIS có điều kiện: lưu lượng tương tác vừa phải, attribution đầy đủ, không bulk/offline/proxy. Không có SLA hoặc quyền suy diễn cho sản phẩm thương mại/tải lớn; phải đánh giá lại provider trước khi thay đổi mục đích sử dụng.

Độ ổn định dài hạn, mạng khác, browser Safari/iOS, GPS vật lý và mọi mức zoom chưa được chứng minh. DNS/TLS của `tile.openstreetmap.org` cũ vẫn chưa được sửa; FoodAI không còn yêu cầu hostname đó theo cấu hình mặc định mới. Không tự động chuyển qua lại provider. Không triển khai production hoặc tạo release/tag trong nhiệm vụ này.
