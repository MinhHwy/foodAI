# FoodAI Maps: Windows DNS and TLS diagnostics

Ngày kiểm tra: 16/11/2026. Branch: `duyanh_closebeta`.

**Kết luận: NOT READY.** Đã xác nhận đường truy vấn tới hai DNS IPv4 do DHCP cấp trả loopback cho `tile.openstreetmap.org`. Ngoài lỗi DNS, connection reset vẫn tái hiện khi thử đường phân giải công khai. Chưa xác định được thiết bị/phần mềm phát reset. Chưa thay đổi Windows hoặc áp dụng remediation.

## 1. Phạm vi và an toàn

- Đã đọc [MAPS-REAL-E2E-REPORT.md](MAPS-REAL-E2E-REPORT.md), kiểm tra branch, Git status và receipt cũ.
- Giữ nguyên toàn bộ thay đổi MAP đang có; index trống. Không commit/push/merge.
- Không mở kết nối database/backend, không migration, không truy cập AI service hoặc credentials.
- **Geoapify requests mới: 0.** Chỉ DNS và một số tile OSM công khai; không dùng vị trí cá nhân.
- Không sửa hosts/DNS/proxy/VPN/firewall/router, không flush cache, không cài chứng chỉ, không tắt xác minh TLS.
- Tooling chẩn đoán riêng đặt trong `artifacts/maps-dns/` đã được Git ignore. Không sửa code ứng dụng hoặc launcher trong lần điều tra này.

## 2. DNS, hosts, cache và nguồn cấu hình

Các truy vấn chính được thực hiện khoảng **09:30 UTC**. Đã chạy ngoài sandbox sau khi các lệnh CIM trong sandbox bị Access denied; không suy diễn lỗi sandbox thành lỗi Windows thực tế.

| Kiểm tra | Bằng chứng hiện tại |
|---|---|
| Hosts | Không có dòng không-comment chứa `tile.openstreetmap.org` hoặc `openstreetmap.org`; không có dòng cần sửa được tìm thấy |
| Adapter Wi-Fi đang Up | InterfaceIndex **15**, DNS IPv4 **210.245.31.220, 210.245.31.221**, DNS IPv6 router link-local **fe80::1** |
| Nguồn DNS IPv4 | Registry interface: `NameServer` rỗng, `DhcpNameServer` chứa hai resolver trên; không phải static DNS IPv4 đặt tại adapter |
| Default `Resolve-DnsName`, DNS-only/no-hosts | A **127.0.0.1**, AAAA **::1** |
| Explicit resolver `.220`, DNS-only/no-hosts | A **127.0.0.1**, AAAA **::1** |
| Explicit resolver `.221`, DNS-only/no-hosts | A **127.0.0.1**, AAAA **::1** |
| `nslookup` trực tiếp `.220` và `.221` | Cả hai trả **127.0.0.1**, tái hiện bằng công cụ khác |
| `nslookup` mặc định | Chọn **fe80::1**, timeout với timeout 2 giây/retry 1; đây là lỗi DNS IPv6 quan sát được riêng |
| Explicit `1.1.1.1` và `8.8.8.8` | CNAME `dualstack.n.sni.global.fastly.net`, A và AAAA công khai; không loopback |
| `nslookup ... 1.1.1.1` | Xác nhận CNAME và A công khai |
| DNS TCP tới `.220`/`.221` | Truy vấn thất bại; không có bằng chứng trả lời qua TCP. Không kết luận nguyên nhân của thất bại này |
| Cache trước loạt lookup | Không thấy bản ghi target trong kết quả lọc |
| Cache sau lookup | Chứa **127.0.0.1** và **::1**, TTL còn khoảng 2.283/3.573 giây tại thời điểm đọc |
| NRPT effective | Không tìm thấy rule target hoặc namespace toàn cục trong kết quả đọc |

Địa chỉ A công khai quan sát được: `151.101.1.91`, `151.101.65.91`, `151.101.129.91`, `151.101.193.91`. Đây là bằng chứng tại thời điểm đo, **không phải IP để cấu hình cố định**.

**Lớp đã xác nhận:** đường DNS tới hai resolver IPv4 nhận qua DHCP trả kết quả loopback. Cache lưu lại kết quả đó, nhưng không phải lời giải thích duy nhất: `nslookup` trực tiếp từng resolver vẫn nhận loopback. Sửa hosts hoặc chỉ flush cache không giải quyết được nguồn trả lời sai này.

**Chưa chứng minh:** câu trả lời bị tạo tại chính máy chủ DNS, bị sửa trên đường truyền, bởi router, thiết bị mạng hoặc phần mềm lọc trên máy. Truy vấn DNS thường không xác thực danh tính bên trả lời; chưa có packet capture/quan sát từ mạng khác hoặc quyền quản trị router/ISP để phân định. DHCP cấp địa chỉ resolver không chứng minh router tự tạo câu trả lời loopback. Không gán trách nhiệm cho ISP dựa riêng vào địa chỉ resolver.

## 3. Proxy, VPN, Secure DNS và phần mềm lọc

| Thành phần | Kết quả và giới hạn |
|---|---|
| WinHTTP | Direct, không proxy |
| WinINET | `ProxyEnable=0`; có giá trị ProxyServer tồn dư nhưng không in địa chỉ; AutoConfigURL không được khai báo |
| Proxy environment | Các tên HTTP_PROXY/HTTPS_PROXY/ALL_PROXY/NO_PROXY có mặt trong môi trường công cụ. Không in giá trị. Probe Node dùng kết nối HTTPS trực tiếp; không cấu hình proxy cho Chromium |
| Radmin VPN | Adapter Up, `RvControlSvc` Running; có default route metric **9256**, so với Wi-Fi route metric **0**. Chưa đối chiếu đủ interface metric và đường đi từng packet để khẳng định không ảnh hưởng |
| WARP | `WarpJITSvc` Stopped; không chứng minh trạng thái của mọi thành phần Cloudflare khác |
| Dịch vụ lọc DNS phổ biến | Không thấy service tên khớp AdGuard/dnscrypt/NextDNS trong phép lọc đã chạy; không phải kiểm kê toàn diện driver, AV, extension hoặc phần mềm cài đặt |
| Edge local/default preferences | Không thấy explicit `dns_over_https.mode` hoặc templates trong các file đã đọc |
| Chrome Local State | `dns_over_https.mode=automatic`, không explicit templates; Default preferences không override trường này |
| Browser policy HKLM | Không thấy giá trị DoH/Proxy override trong các key Edge/Chrome đã đọc |
| Windows DoH | Không thấy bản ghi DoH của hai resolver DHCP trong kết quả đọc; chưa xác minh đầy đủ runtime DoH |

Chỉ đọc các trường cấu hình liên quan, không xuất lịch sử duyệt web, cookie, token, extensions hay hồ sơ cá nhân. Preferences/policy không đủ xác nhận Secure DNS runtime; Edge ở lần chạy trước dùng profile test cô lập. Chưa có bằng chứng proxy/VPN gây DNS loopback hoặc reset. Không tắt VPN hay thay đổi Secure DNS.

## 4. Điều tra connection reset

### Giới hạn bằng chứng cũ

Receipt `artifacts/maps-real/2026-11-16T08-46-24-683Z/results.json` ghi **24 HTTP 200, 6 ERR_CONNECTION_RESET**. Runner cũ chỉ lưu hostname/error và không lưu URL tile, request ID hoặc timestamp cho từng lỗi. Vì thế **không thể khôi phục chính xác 6 tile và thời điểm cũ**, hoặc khẳng định chúng trùng với lỗi mới. Không tạo lại dữ liệu còn thiếu bằng suy đoán.

### Probe mới có URL và timestamp

Artifact: [results.json](../../artifacts/maps-dns/2026-11-16T09-32-27-009Z/results.json). Script: `artifacts/maps-dns/probe.cjs` (ignored).

Hai tile công khai được thử: `/0/0/0.png` và `/15/26095/15397.png` (khu vực tham chiếu Chợ Bến Thành). Browser desktop 1280px và mobile 390px dùng ảnh thật, không Leaflet, không backend/provider interception. Có hai chế độ tách biệt:

- **DEFAULT_NETWORK:** dùng phân giải bình thường.
- **FRESH_PUBLIC_DNS_DIAGNOSTIC:** lấy A mới qua `1.1.1.1` lúc chạy, áp dụng trong tiến trình thử nghiệm, không lưu cấu hình DNS hoặc cố định IP CDN. Hostname/SNI/HTTPS/certificate validation giữ nguyên. Đây không phải default-network verification hoặc bản sửa cho người dùng.

| Client / đường mạng | Kết quả |
|---|---|
| curl HTTPS hostname, DNS mặc định | Exit 7, không kết nối được port 443 sau khoảng 2.043 ms |
| Node HTTPS hostname, DNS mặc định | **ECONNREFUSED**, 64 ms |
| Node HTTPS với lookup công khai mới | TCP connect **50 ms**; **ECONNRESET ở 67 ms**, chưa phát sự kiện `secureConnect` |
| Chromium default, 2 tile x 2 viewport | **4 refused**, 0 HTTP response, 0 ảnh decoded |
| Chromium diagnostic, 2 tile x 2 viewport | **3 reset, 1 HTTP 200**; không có cancellation |

Các request reset mới, UTC:

| Tile | Bắt đầu | Quan sát reset | Context |
|---|---|---|---|
| `/0/0/0.png` | 09:32:31.798 | 09:32:31.986 | Desktop, fresh public DNS diagnostic |
| `/15/26095/15397.png` | 09:32:31.798 | 09:32:31.988 | Desktop, fresh public DNS diagnostic |
| `/0/0/0.png` | 09:32:32.063 | 09:32:32.211 | Mobile, fresh public DNS diagnostic |

Tile `/15/26095/15397.png` được yêu cầu lại lúc **09:32:32.063**, trả **HTTP 200 lúc 09:32:32.362**, **HTTP/2 + TLS 1.3**, `fromDiskCache=false`, ảnh decoded. Remote IP là địa chỉ vừa phân giải, không phải URL IP thay thế. Cùng tile có thể reset rồi thành công; chưa chứng minh lỗi phụ thuộc nội dung tile. Desktop diagnostic 0/2 decoded; mobile diagnostic 1/2 decoded. Không thể gọi kết quả này ổn định.

**Phân tích:** reset tái hiện ngoài Leaflet và ngoài quy trình chuyển mode/map cleanup; CDP ghi `canceled=false`. Native client kết nối TCP được nhưng bị reset trước khi hoàn tất TLS. Vì vậy ít nhất reset native ở giai đoạn kết nối/TLS, không phải response HTTP lỗi hoặc CORS. Browser cũng có kết nối TLS 1.3 hợp lệ thành công, nên không có cơ sở tắt kiểm tra chứng chỉ. Chưa có bằng chứng xác định RST do CDN, middlebox, AV, VPN hoặc firewall gửi; cần packet capture được cho phép/đối chiếu mạng khác nếu muốn xác định sâu hơn.

Ảnh minh chứng (ignored):

- [Default desktop](../../artifacts/maps-dns/2026-11-16T09-32-27-009Z/DEFAULT_NETWORK-1280.png)
- [Default mobile](../../artifacts/maps-dns/2026-11-16T09-32-27-009Z/DEFAULT_NETWORK-390.png)
- [Diagnostic desktop](../../artifacts/maps-dns/2026-11-16T09-32-27-009Z/FRESH_PUBLIC_DNS_DIAGNOSTIC-1280.png)
- [Diagnostic mobile](../../artifacts/maps-dns/2026-11-16T09-32-27-009Z/FRESH_PUBLIC_DNS_DIAGNOSTIC-390.png)

## 5. Remediation đề xuất — CHƯA THỰC HIỆN

Ưu tiên báo network owner kiểm tra DNS DHCP/đường truy vấn của `.220`, `.221` và DNS IPv6 router bị timeout. Sửa nguồn DHCP/router cần quyền riêng; hiện chưa có quyền và chưa xác định model/router policy nên không đưa lệnh sửa router phỏng đoán.

Một thử nghiệm có rollback sau khi được duyệt: đổi **chỉ DNS IPv4 của Wi-Fi** sang resolver công khai. Tác động: mọi ứng dụng dùng DNS IPv4 trên adapter sẽ dùng nhà cung cấp mới, có thể ảnh hưởng tên nội bộ/split DNS; không bảo đảm giải quyết connection reset hoặc DNS IPv6 router. Không thay VPN/firewall, không dùng IP CDN cố định. Cần PowerShell Administrator và xác nhận adapter vẫn là Wi-Fi đang dùng trước khi chạy.

```powershell
# ĐỀ XUẤT, CHƯA CHẠY. Kiểm tra/sao lưu cấu hình hiện tại trước khi áp dụng.
Get-DnsClientServerAddress -InterfaceAlias 'Wi-Fi' -AddressFamily IPv4 |
    Export-Clixml -LiteralPath 'D:\FoodAI\foodAI\artifacts\maps-dns\wifi-ipv4-before.xml'

Get-DnsClientServerAddress -InterfaceAlias 'Wi-Fi' -AddressFamily IPv4 |
    Set-DnsClientServerAddress -ServerAddresses @('1.1.1.1', '1.0.0.1')
Clear-DnsClientCache

# Đối chiếu kết quả mặc định sau thay đổi, không truyền -Server:
Resolve-DnsName tile.openstreetmap.org -Type A
Resolve-DnsName tile.openstreetmap.org -Type AAAA
nslookup tile.openstreetmap.org
curl.exe -I --connect-timeout 5 --max-time 15 https://tile.openstreetmap.org/0/0/0.png
```

`Clear-DnsClientCache` là thay đổi trạng thái hệ thống nên cũng **chưa chạy**. IPv6 `fe80::1` chưa được sửa bởi đề xuất IPv4 này; nếu vẫn gây timeout cần phê duyệt và thiết kế thay đổi IPv6/DoH riêng sau kiểm tra reachability, không tự tắt IPv6.

Rollback IPv4 cho trạng thái **đã quan sát là DHCP** (chưa chạy):

```powershell
Get-DnsClientServerAddress -InterfaceAlias 'Wi-Fi' -AddressFamily IPv4 |
    Set-DnsClientServerAddress -ResetServerAddresses
Clear-DnsClientCache
```

Nếu cấu hình thực tế đã thay đổi từ lúc audit, dừng và đọc lại snapshot trước khi áp dụng/rollback. Không tự động thực thi các lệnh này. Theo [Microsoft Set-DnsClientServerAddress](https://learn.microsoft.com/en-us/powershell/module/dnsclient/set-dnsclientserveraddress), DNS static override DNS DHCP, còn ResetServerAddresses trả về mặc định DHCP. Địa chỉ resolver tham khảo [Cloudflare 1.1.1.1](https://developers.cloudflare.com/1.1.1.1/ip-addresses/). Đổi DNS không chứng minh TLS reset đã hết.

## 6. Verification và điều kiện tiếp tục

| Hạng mục | Trạng thái |
|---|---|
| Tái hiện DNS loopback | **CONFIRMED**, cả hai resolver DHCP |
| Xác định hosts override | Không thấy bằng chứng |
| Xác định VPN/proxy gây lỗi | **UNCONFIRMED** |
| Tái hiện reset ngoài Leaflet | **CONFIRMED** |
| Xác định thiết bị/phần mềm phát reset | **UNCONFIRMED** |
| Default hostname HTTPS | **FAIL** |
| Default desktop/mobile tile probe | **FAIL**, 0/4 decoded |
| TC-07/TC-16 toàn ứng dụng với DNS mặc định | **BLOCKED / không chạy lại**: điều kiện DNS bình thường chưa đạt |
| Geoapify quota phát sinh | **0 requests** |
| Release | **NOT READY** |

Sau khi có phê duyệt và DNS mặc định không còn trả loopback/timeout: kiểm tra hostname HTTPS trước, chạy tile-only desktop/mobile có URL/timestamp và đợi ảnh decoded. Chỉ khi không còn tile network errors mới chạy lại TC-07/TC-16 toàn ứng dụng ở staging, bỏ mọi process resolver override và dùng backend/provider thật. Nếu tái sử dụng POI receipt không đủ cho test toàn luồng thì phải ghi nhận trước số truy vấn Geoapify cần thiết, không tiêu quota trong điều tra DNS này.

Không đổi provider để che lỗi; không pin CDN, không tắt TLS, không bỏ qua reset để đánh dấu PASS. Việc sửa hệ thống đang chờ phê duyệt theo ràng buộc người dùng.

## 7. Preflight trước phê duyệt đổi DNS — 16/11/2026

Đã kiểm tra lại branch `duyanh_closebeta`, giữ nguyên các thay đổi chưa commit. Wi-Fi vẫn Up, interface index 15; IPv4 DNS nhận qua DHCP vẫn là `210.245.31.220`, `210.245.31.221`; IPv6 DNS vẫn `fe80::1`. WinHTTP direct, WinINET proxy tắt, không PAC URL. DNS mặc định vẫn trả A `127.0.0.1` và AAAA `::1`.

Đã sao lưu cấu hình vào `artifacts/maps-dns/approval-20261116-164535/dns-before.json` (Git ignored), kèm `Rollback-Dns.ps1`. Snapshot lưu danh tính adapter để không nhầm nếu interface index thay đổi, DNS IPv4/IPv6, nguồn DHCP/static và trạng thái proxy; không chứa credentials. Snapshot đọc lại thành công. Rollback yêu cầu cờ `-Approved`, kiểm tra adapter theo GUID và dừng nếu DNS đã bị đổi ngoài thử nghiệm. Vì trạng thái gốc là DHCP, rollback trả riêng DNS IPv4 về DHCP; không đặt hai địa chỉ cũ thành cấu hình static. DNS do DHCP trả về khi rollback cần được kiểm tra lại và có thể thay đổi theo mạng tại thời điểm đó.

Phạm vi đang xin duyệt: **chỉ đổi DNS IPv4 trên đúng Wi-Fi đã xác nhận sang `1.1.1.1`, `1.0.0.1` và xóa DNS cache**. IPv6, hosts, VPN, proxy, firewall và router giữ nguyên. Thay đổi tác động DNS của các ứng dụng dùng adapter, có thể ảnh hưởng tên nội bộ; không bảo đảm sửa được TLS reset hoặc timeout của DNS IPv6. Nếu không cải thiện hoặc ảnh hưởng kết nối, dùng rollback đã chuẩn bị và xác minh lại.

Sau phê duyệt mới kiểm tra lại adapter/snapshot, áp dụng thay đổi, kiểm tra A/AAAA mặc định và HTTPS/TLS bằng hostname. Chỉ chạy Maps LIVE E2E với browser mặc định khi DNS/TLS đủ ổn định; không dùng override hoặc mock tile. **Hiện chưa thực hiện đổi DNS, flush cache hoặc rollback; chưa gọi thêm Geoapify. Đang dừng chờ phê duyệt.**
