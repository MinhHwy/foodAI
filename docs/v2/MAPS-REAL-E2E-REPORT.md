# FoodAI V2 Maps LIVE E2E — 16/11/2026

> Kết quả bên dưới là lịch sử với OSMF tiles. Lần chuyển provider chỉ trong dự án và LIVE E2E bằng network mặc định mới nhất nằm tại [MAPS-TILE-PROVIDER-MIGRATION.md](MAPS-TILE-PROVIDER-MIGRATION.md). Không áp dụng thay đổi DNS Windows được đề xuất trước đó.

**Release readiness: NOT READY.** Root cause of default-network connection refusal is isolated to DNS resolving the tile hostname to loopback. A process-only DNS diagnostic enabled real tile rendering, but 6 transport resets remain. This is not a durable network fix; default-network release remains BLOCKED. See the investigation below; the original live receipt is retained.

## Environment and safety

Branch `duyanh_closebeta`; existing MAP-01–06 changes retained, no commit/push/merge. Spring Boot started through `config/Start-Local.ps1 -ReadOnlyCheck`, actual port **54188**, frontend HTTP **127.0.0.1:5500**. No valid existing listeners were available to reuse. Both datasource guards verified `127.0.0.1:3306/foodai_staging`, Hibernate validate and read-only pool. Frontend served successfully. Owned services were stopped after testing.

Geoapify key was loaded from the existing ignored private file by the launcher. No key, password, JWT, raw login response, browser storage state or raw backend logs were exported. No AI service was needed. Browser GPS was the **only mock** in the live suite: public Ben Thanh Market reference (10.7725,106.6980), not device location. No API interception, synthetic POIs or replacement tile images were used.

An existing active `browser-a-…@example.invalid` QA account was verified using its historical fixture password against the stored BCrypt hash offline. Chromium then filled the real login form and received **HTTP 200 from the actual Spring login API**. No user was created, no password reset, and no locally minted JWT was substituted for login. Login implementation is read-only. Authenticated Places POSTs carried Bearer JWTs, but token values were not recorded.

MySQL SELECT-based row hashes of **all 20 base tables** (18 application tables plus staging metadata) matched before/after: **allRowsUnchanged=true**. No production database connection or SQL write/migration was performed. Raw database rows were not exported.

## Live results

| Case | Result | Evidence |
|---|---|---|
| TC-01 sidebar entry | PASS | Real authenticated frontend route |
| TC-02 grocery selection | PASS | No Places request at selection |
| TC-03 explicit location | PASS | Browser GPS simulation; no Places/tile before consent |
| TC-04 sharing consent | PASS | Leaflet initialized only after selection |
| TC-05 authenticated POST | PASS | Real endpoint, POST JSON, Bearer present |
| TC-06 real Geoapify POIs | PASS | Grocery HTTP 200, 20 POIs |
| TC-07 map/tiles/markers | **FAIL** | Leaflet and POI interactions function; no successful live OSM tile response |
| TC-08 list/API consistency | PASS | Names and order match actual API response |
| TC-09 restaurant | PASS | HTTP 200, 20 real POIs |
| TC-10 filters/radius | PASS | Restaurant category, radius changed to 1,000 m; second explicit query |
| TC-11 list → marker | PASS | Corresponding real POI popup opens |
| TC-12 marker → list | PASS | Matching POI ID selected |
| TC-13 Google directions | PASS | Real new tab URL with correct POI destination, no user-origin parameter |
| TC-14 revoke consent | PASS | Map and results removed |
| TC-15 clear location | PASS | Position null and search disabled; no further provider call. TTL expiry remains unit-tested separately |
| TC-16 console/network/CORS | **FAIL** | Tile connection errors; no page exceptions. Actual cross-origin API reads succeeded |
| TC-17 responsive | PASS | Desktop and 390px mobile, no horizontal overflow |
| TC-18 attribution | PASS | Leaflet/OSM map attribution and Geoapify/OSM list attribution |

Main cases: **16 PASS / 2 FAIL / 0 BLOCKED**. Additional security case: **1 PASS** (unauthenticated request rejected with 401 and no stored location). Combined runner: **17 PASS / 2 FAIL**.

Exactly **2 live Geoapify searches**: grocery/all/1,500 m and restaurant/restaurant/1,000 m; **20 POIs each**. There were **3 POSTs to the backend Places endpoint**, because the third was an intentional no-JWT 401 negative test and did not reach Geoapify. The original runner's `livePlacesRequests:3` field counted backend POSTs, not provider queries; its labels were corrected for future runs without repeating paid/quota traffic. Original receipt retained unchanged.

## Errors and release blocker

`tile.openstreetmap.org` produced **9 ERR_CONNECTION_REFUSED** failed requests. There were also **31 ERR_ABORTED** tile requests during map remount/cleanup; cancellation alone is not proof of provider refusal. No tile HTTP response was observed. The live console/network aggregate therefore fails; this is **not** a Geoapify authentication, POI mapping or CORS failure. At the time of the original run the underlying network/proxy/firewall/host cause had not been isolated (superseded by the DNS investigation below); no claim is made that OSM banned or rate-limited FoodAI.

No page exception occurred. Nine connection-refused resource console messages were observed before TC-16; the later expected 401 security test added one HTTP-error console message. Do not suppress these errors or substitute mock tiles to label live E2E PASS. No TLS bypass or provider substitution was applied.

403/503 provider errors were not deliberately forced with bad/removed credentials. Their sanitization and status handling passed mock regression tests, not live verification. No quota exhaustion/load test was performed; remaining Geoapify credits were not queried or inferred.

## Security/privacy

- No Places POST before consent; requests used body fields, not coordinate query parameters.
- Browser requests were checked for provider `apiKey` query parameters and `x-api-key` headers; neither appeared. Backend owns the actual key.
- Browser storage contained no origin coordinates; frontend source/key scan is separate from JWT storage used by the existing MVP.
- Consent withdrawal and location clear removed the map/results and disabled searching. Before/after DB hashes prove no location persistence or other row changes in this run.
- No credentials were modified. API 401 was tested live; 403/503 handling is covered by mocks only. No raw authentication artifacts were saved.

## Artifacts

Live run: `artifacts/maps-real/2026-11-16T08-00-31-906Z/` (ignored).

- `results.json`: original sanitized live receipt, including failure diagnostics.
- `desktop-grocery.png`, `mobile-restaurant.png`: real POI/marker UI, with the failed raster layer visible.
- `TC-07-failure.png`, `TC-16-failure.png`.
- `artifacts/maps-live/database-verification.json`: 20-table unchanged-data proof, no raw rows.

The first attempt was blocked by Chromium spawn EPERM before login/provider traffic; it used **0 provider requests**. The second ran outside the sandbox with approved execution permissions. No additional live search was made to improve the result.

## Regression (separate mock/unit evidence)

| Suite | Result |
|---|---|
| Backend Places + MVP unit/mock | **53 PASS** |
| Frontend/schema | **45 PASS** |
| MAP-02 Chromium regression | **11/11 PASS**, API/GPS fixtures |
| MAP-03–06 Chromium regression | **9/9 PASS**, provider/tile/GPS fixtures |

These do not change the live NOT READY verdict. Next: diagnose real tile connectivity on the deployment network, verify tiles over the intended HTTPS domain without changing provider policy/attribution, and rerun the affected tile/network cases. Keep existing live POI evidence and minimize additional quota. Physical GPS/Safari/iOS and broader POI coverage remain unverified. No recognition/diary code was changed by this E2E task.


## Tile root-cause investigation and LIVE rerun ? 16/11/2026

### Evidence before any changes

Branch remained `duyanh_closebeta`; existing uncommitted MAP changes were preserved. The index is empty. `frontend/js/core/nearby-map.js:20` uses **`https://tile.openstreetmap.org/{z}/{x}/{y}.png`**, with deployment override through `FoodAIMapConfig.tileUrl` and visible OSM attribution. No alternate provider URL was configured in the tested page. The application map module was not changed by this investigation.

| Check | Observed result | Interpretation |
|---|---|---|
| Default DNS A lookup | `127.0.0.1` | Browser tries local machine instead of OSM CDN |
| Configured Wi-Fi DNS `210.245.31.220`, explicit DNS-only/no-hosts query | `127.0.0.1` | Loopback answer reproduced from configured DNS path; not just browser DNS/cache |
| Public DNS `1.1.1.1`, DNS-only/no-hosts query | Fastly CNAME and `151.101.193.91`, `151.101.1.91`, `151.101.65.91`, `151.101.129.91` | Different resolver path returns public CDN addresses |
| Hosts file target-domain search | No OSM/Geoapify entry found | No matching hosts override identified |
| Windows WinHTTP / WinINET | Direct / ProxyEnable=0, no PAC URL | No enabled Windows proxy found by these checks |
| Sandbox proxy variables | HTTP/HTTPS/ALL proxy points to loopback port 9; localhost excluded | Sandbox HTTP attempts have a separate proxy restriction; not used to infer real browser failure |
| HTTP client outside sandbox, normal DNS | Connection failure to tile host:443 | Refusal reproduced without frontend/Leaflet |
| HTTP client, process-only `--resolve`, hostname/TLS preserved | Connection reset | Alternate DNS does not guarantee reliable egress |
| Installed Edge, visible window, isolated clean profile | `ERR_CONNECTION_REFUSED`, no decoded tile | Reproduced in installed browser, not limited to headless Playwright; not the user's personal profile |
| Playwright Chromium default | `ERR_CONNECTION_REFUSED`, no decoded tile | Same failure |
| Playwright Chromium, process-only hostname resolution to freshly queried public CDN IP | World tile HTTP **200**, `image/png`, decoded | Same real hostname, TLS and provider work via alternate resolution |

**Proven cause of ERR_CONNECTION_REFUSED:** configured DNS path returns loopback for the OSM hostname. A process-local resolution change removes that specific refusal. The actor/reason for that DNS answer is **not established**: no claim of intentional ISP/provider blocking, VPN involvement, firewall rule or OSM ban. A Radmin VPN adapter exists, but adapter presence alone does not establish responsibility. Firewall responsibility was not established. No system setting was changed.

The same tile fails outside the app, and succeeds as a decoded real image under an alternate process-local DNS path. Leaflet URL, CSP/CORS and mixed content are therefore not the primary cause of this refusal. HTTPS remains enabled and certificate validation was never disabled. The 6 later connection resets are real unresolved transport errors; their origin cannot be attributed to a specific firewall, provider or network device from available evidence.

Diagnostic artifact: `artifacts/tile-diagnostic/2026-11-16T08-38-40-051Z/results.json`, plus Edge/default Chromium/alternate-resolution screenshots. Three real image attempts: **1 HTTP 200 / 2 refused**, no mock tiles. DNS/CDN addresses are time-specific diagnostic observations, not a stable production configuration.

### Safe change and boundaries

Only test tooling and this report changed during this task:

- Added `frontend/tests/tiles-network-diagnostic.cjs`: installed Edge/default Chromium/alternate-resolution comparison; real world tile, no provider key or Places calls.
- Updated `frontend/tests/maps-real-e2e.cjs`: explicit `FOODAI_TILE_DIAGNOSTIC_IP` opt-in applies a Chromium-process-only resolver rule. Default remains normal networking. Added successful image-response counts, decoded tile checks on desktop/mobile, transport failure and cancellation counts, and explicit network-mode labeling. Expected Leaflet `ERR_ABORTED` lifecycle cancellations remain recorded separately; other failures still fail TC-16. In this rerun there were zero cancellations, so no error was excluded by that rule.
- Updated this report. Existing product, launcher and MAP changes were preserved.

No Windows DNS/proxy/firewall/hosts/certificate change; no pinned CDN address in the application, no backend tile proxy/cache, no provider switch. The tested CDN IP must **not** become a permanent workaround: it can change and residual resets remain. The diagnostic test's observed IP is time-specific. This is investigation tooling, not a shipped fix for users' normal browsers.

### New LIVE results: diagnostic network only

Actual backend startup through `Start-Local.ps1 -ReadOnlyCheck`: **PASS**, random port **59101**. Actual `SELECT DATABASE()` and both launcher guards verified **`foodai_staging` on 127.0.0.1:3306**; Hibernate validate and read-only pool. Frontend **127.0.0.1:5500**. Existing staging QA fixture login via the real UI: **HTTP 200**. Only browser GPS was simulated, at the public Ben Thanh reference. Backend, Geoapify and OSM image responses were real, without interception or mock fallback.

| Result | Default network (original run) | New process-only DNS diagnostic |
|---|---|---|
| TC-07 map/markers | FAIL, no tile HTTP response | **PASS** for decoded real tiles and matching 20 markers |
| TC-16 network/console | FAIL, refused tiles | **FAIL**, 6 `ERR_CONNECTION_RESET` tile failures |
| Real grocery | 20 POIs, HTTP 200 | **20 POIs, HTTP 200** |
| Real restaurant | 20 POIs, HTTP 200 | **20 POIs, HTTP 200** |
| Main cases TC-01?18 | 16 PASS / 2 FAIL | **17 PASS / 1 FAIL** |
| Additional security case | PASS | **PASS**, expected unauthorized 401 |
| Combined | 17 PASS / 2 FAIL | **18 PASS / 1 FAIL / 0 BLOCKED** |

New tile accounting: **30 requests started = 24 HTTP 200 image responses + 6 transport resets**; 0 HTTP error responses, 0 cancellations. Desktop and 390px mobile each had **8 decoded tile images** at their respective checks. Successful rendering does not imply every requested tile succeeded. Six resource-error console entries were present before TC-16; the later intentional 401 security test added a separate expected entry. No JavaScript page exceptions occurred. Grocery/restaurant list-to-marker, marker-to-list, category/radius, directions link, consent withdrawal, clear-position and attribution checks passed. Screenshots were inspected and show genuine street-map imagery; mobile no-horizontal-overflow assertion passed, but wider device/visual usability is not certified.

Exactly **2 additional live Geoapify queries** in this investigation, one per mode (limit 20). Three backend Places POSTs include the intentional unauthorized negative request, which does not reach Geoapify. Including the original run, **4 live Geoapify queries** are documented. No quota exhaustion test or account-credit inspection occurred; HTTP 200 does not prove remaining quota. No further requests were made to chase a green network result.

New ignored artifacts: `artifacts/maps-real/2026-11-16T08-46-24-683Z/`:

- [Sanitized live receipt](../../artifacts/maps-real/2026-11-16T08-46-24-683Z/results.json)
- [Desktop grocery screenshot](../../artifacts/maps-real/2026-11-16T08-46-24-683Z/desktop-grocery.png)
- [Mobile 390px restaurant screenshot](../../artifacts/maps-real/2026-11-16T08-46-24-683Z/mobile-restaurant.png)
- TC-16 failure screenshot; no key/token/storage dump.

`artifacts/maps-live/database-verification.json` now records the latest run: **all 20 tables unchanged**, rawDataExported=false. Only SELECTs were used; owned backend/frontend processes were stopped. No DB, schema, credentials, AI service or migration was changed.

### Provider assessment and next action

The current endpoint is the exact recommended OSM HTTPS endpoint. OSM tiles are best-effort, require visible attribution, valid browser Referer and cache-header compliance, and prohibit bulk/offline fetching. Normal browser tile loads were used, not prefetch or cache bypass. Source: [OSMF tile usage policy](https://operations.osmfoundation.org/policies/tiles/).

Geoapify raster tiles are Leaflet-compatible, but documented tile URLs authenticate with an API key. Using the existing secret in a frontend URL would expose it and is rejected. A protected tile architecture would require an explicit review of provider terms, caching/proxy permissions, attribution, rate limits and budget; Places caching permission must not be assumed to authorize a tile proxy. No such proxy/cache was implemented. Sources: [Geoapify map tiles and attribution](https://apidocs.geoapify.com/docs/maps/map-tiles/), [Geoapify terms](https://www.geoapify.com/terms-and-conditions/).

Published pricing at review: **0.25 credits/tile**, while a Places request with limit at most 20 uses **1 credit**. Map usage adds a separate credit budget and is not a free fallback to Places. Account plan, remaining credits and any paid overage behavior were not inspected or enabled. Source: [Geoapify pricing details](https://www.geoapify.com/pricing-details/).

**Next action:** network owner should investigate the configured resolver returning loopback and the residual HTTPS resets, then rerun default-network TC-07/TC-16 with fresh DNS and certificate validation enabled. A change to system DNS/proxy/firewall requires separate authorization and is outside this task. Alternatively approve a reviewed key-protecting managed-tile design before changing provider. Do not ship a fixed CDN IP or suppress the network failures.

### Regression and final verdict

This task reran **npm test: 45 PASS / 0 FAIL** (catalog/nutrition, MVP polling/auth/save retry, geolocation, Places and schema-source checks). Both changed test scripts passed `node --check`; `git diff --check` passed. Earlier 53 backend mock/unit, 11 MAP-02 browser and 9 Places mock-browser passes remain historical evidence, not newly rerun results. No recognition/diary/AI product code changed and no new full recognition/diary real-services test was run.

**NOT READY / default-network fix BLOCKED.** Root cause of refusal is evidenced and a real-map diagnostic rerun is available, but default DNS still fails and alternate-path network errors remain. TC-07 is PASS only under the explicitly labeled process DNS diagnostic; TC-16 remains FAIL. No claim that the production/default-browser issue is resolved.
