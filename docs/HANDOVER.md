# HANDOVER — FoodAI V1 + Discovery Phase B + AI Service Monorepo (`duyanh_closebeta`)

## Checkpoint 2026-12-05 — CATALOG-COMPLETION-01 CLOSED

- Trạng thái: **CLOSED / ALL-APPROVED**. Owner đã duyệt Requirement, Plan, Implement, Test, Review; contract stage không áp dụng. `gate.py validate`: 0 lỗi, 0 cảnh báo. Closure chỉ tích hợp local, chưa push/deploy production.
- Nhánh tích hợp: `duyanh_closebeta`; task branch `feat/CATALOG-COMPLETION-01`, commit `74520a423874a923132dcd2aefd812e6f1317269`, merge `6e52601bae688b55c2e7bc708e970d18d22f2ab6`. Giữ lịch sử Phase F và FE Quick Fix `e5a3014`; không rewrite lịch sử.
- **20/20 YOLO foods hỗ trợ Cook Home và Eat Out**; **50 recipes = 30 authored + 20 YOLO**. Giữ authored recipes food_id=NULL; không giới hạn Recommendation chỉ trong YOLO.
- **Cook Home 76/76 eligible**, **Eat Out 20/20 eligible tại thời điểm acceptance 2026-12-05**. Giá là ESTIMATED trong DN_PILOT, không phải giá cửa hàng đã xác minh; có hạn dùng cuối 2026-12, phải kiểm eligibility theo thời điểm sử dụng.
- Recipe loader đọc đầy đủ published recipes hợp lệ, không hardcode catalog size 30/50. Direct lookup theo food/recipe ID dùng bind parameters và publication filters. Search budget/menu ranking và giới hạn kết quả hiển thị giữ nguyên.
- Dedup giữ một card/canonical food và cả hai path; COMPLETE hiện chi phí đầy đủ. PARTIAL không dùng knownSubtotal như tổng; khi chưa có estimate tổng hợp lý vẫn fallback chưa có giá. Nutrition thiếu giữ null/Discovery. Consumption và purchase có nhãn riêng.
- **BUG-CATCOMP-01/02/03/04 CLOSED**, bổ sung metadata quy đổi dầu ăn có cơ sở, không nới validation.
- Evidence: **75/75 targeted tests PASS**, **20/20 live HTTP** (Cook Home COMPLETE, Eat Out mapping, Decimal cost checks), UI Cơm gà/Cơm tấm có 7 nguyên liệu/3 bước và hai hành động; fail-safe 404, không duplicate. Tái sử dụng evidence, không chạy lại migration/full regression khi closure.
- Bảo toàn 30 authored toàn hàng và 29 bảng ngoài catalog tại thời điểm migration; final preflight 28/29 fingerprints khớp, audit_logs đã thay đổi sau hoạt động QA — không tuyên bố audit logs bất biến.
- **Backlog P2 được Owner chấp nhận defer:** lời giải thích PARTIAL fallback; QA Excel workbook (JSON 9 cases và evidence có sẵn, chưa build/merge vì thiếu openpyxl). Excel là yêu cầu workflow được defer rõ ràng cho task này, không gọi là vốn không bắt buộc.
- Cook Home pin: `3a06363e4ddd720eca8cf40fca33b7a50e0671f0046da0cd72234877767e18f4`; Eat Out pin: `722e4d2fdfe56f3c24e0335d036610d430cae53e2adb4a4c91fee925d31625d8`. Pin Cook Home trong config local ignored; khi deploy phải cấu hình pin đúng, không commit credentials/properties riêng tư.
- Evidence/artifact công khai đã lưu trong `foodAI/docs/tasks/CATALOG-COMPLETION-01/`; nguồn workflow canonical vẫn `D:/FoodAI/work/CATALOG-COMPLETION-01/`. Workspace root không có Git repo. Scratch, token, backup riêng tư bị loại khỏi commit. Repo AI service có thay đổi từ trước, không chạm tới.

Các checkpoint cũ bên dưới là lịch sử; số coverage 12 Eat Out/30 recipes trong lịch sử không phải baseline hiện hành.


Cập nhật: 2026-12-04 21:13 (Asia/Bangkok)

## 1. Checkpoint hiện tại

- **2026-12-04 — FE-CARD-PRICE-01 CLOSED / ALL-APPROVED:** gate xác nhận requirement, implement, review approved. Commit local riêng `e5a3014` trên `fix/FE-CARD-PRICE-01`, đúng 3 file FE (renderer giá, CSS, regression). Hai dòng Nấu ăn/Ăn ngoài, note ngắn, ẩn purchase; không đổi BE/API/DB/logic nghiệp vụ. Tái sử dụng 39 test PASS + desktop 1280/mobile 390/320px; không chạy lại test, không push. Artifact/evidence: `work/FE-CARD-PRICE-01/`. Root workspace D:/FoodAI không phải Git repo nên artifact và checkpoint root chưa được commit; không tự tạo repo hay chép vào repo khác.
- **Ưu tiên tiếp theo:** RECOGNITION-REGRESSION-01 (Owner P0), điều tra cùng ảnh từng nhận diện PASS nay thất bại; chỉ giai đoạn requirement/bug, chưa được phép sửa sản phẩm.

- **Task hoàn tất & ALL-APPROVED:**
  - **`CORE-RECOMMENDATION-01`** (Phase F — Core Recommendation Engine, Personal Nutrition, Budget Intelligence & Dietary Safety + `P7c` Eat Out Remediation): **ALL-APPROVED** (`01`–`06` đều `approved`, `gate.py validate`: `0 lỗi, 0 cảnh báo`); `7/7` AC **PASS**; Backend **49/49 PASS** (`10/10` P7c JUnit + `39/39` baseline), Frontend **241/241 PASS** (`npm test`), Live P7c API & Playwright Desktop/Mobile **7/7 PASS** (`0` console/page/5xx errors). Hai runtime bugs ở `P7c` (`UnsupportedOperationException` & `Double` auto-unboxing NPE) đã **CLOSED**. Final Review: **Đạt, kèm lưu ý** (`0` Critical, `0` High, `0` Medium, `1` Low accepted).
    - Đã merge local `feat/CORE-REC-01-integration` (`e0a40872f1b42bcadad9dc7713006b396feea3d4`) vào `duyanh_closebeta` tại **`56f1bb610b3b12c12759309e509c146286237600`** (`56f1bb6`, đúng `21` file, working tree clean, chưa push remote).
    - Staging DB (`foodai_staging`, `6293194d-d380-11f1-8dc9-0250a5fcb6db`): đã backup (`D:\FoodAI\backups\foodai_staging_before_core_rec_01_20261204.sql`, `27,462,176` bytes) và chạy `20261204_core_rec_01_allergen_forward.sql` (`_rollback.sql` sẵn sàng), `ddl-auto=validate` PASS.
    - Accepted limitations (backlog): Eat Out catalog phủ 12 món (`ESTIMATED`, `DN_PILOT`, không phải giá đã xác minh), 12 Eat Out `foods` chưa có structured allergen metadata (fail-closed khi có dị ứng/`vegetarian`), 30 authored recipes có `food_id=NULL`, thiếu ảnh ở một số món, giữ `foodai.fc01.enabled=false` cho tới khi `ChainPricingService` được nối `filterCatalogForUser`.
  - **`DISCOVERY-POI-QUALITY-01`** (Phase E — Discovery POI Search Quality & `BUG-E-01/02/03`): **ALL-APPROVED** (`01`, `03`, `04`, `05`, `06` đều `approved`, `gate.py validate`: `0 lỗi, 0 cảnh báo`); `8/8` AC **PASS**, `BUG-E-01`, `BUG-E-02`, `BUG-E-03` **CLOSED**; `71/71` BE targeted + `132/132` BE regression + `241/241` FE `npm test` + `18/18` `ui-remediation-d.test.cjs` + live Playwright Desktop `1280` & Mobile `390` **PASS** (`0` console/page/API errors); `core/gacha.js` bảo toàn. Stage 6 Review: **Đạt, kèm lưu ý** (`0` Critical/High/Medium, `2` Low non-blocking đưa backlog: (1) token `< 3` ký tự bỏ khỏi SQL `buildDishNameSearchTerms()` & `area`-only/`no-filter` full-load `10,483` rows; (2) từ khóa `'Hà Nội'` khớp tên quán tại Đà Nẵng nên test empty-state dùng `'Ngoại tỉnh Test 999'`).
  - **`PRODUCT-UI-REMEDIATION-01`** (Phase D — UI/UX Remediation D1–D3, D5, D4 Integration Hooks + P8 `BUG-D-01`): `01`, `03`, `04`, `05`, `06` đều `approved` (`2026-12-04 15:06 +0700`, `gate.py validate`: `0 lỗi, 0 cảnh báo`); **10/10 AC PASS**, **`BUG-D-01` CLOSED**, `npm test` **241/241 PASS**, `ui-remediation-d.test.cjs` **8/8 PASS**, live Playwright `desktop-1280` & `mobile-390` (`uiCount: 20 === apiCount: 20 === directApiCount: 20`, `0` console/page errors); Stage 6 Review: **Đạt, kèm lưu ý** (`0` Critical/High/Medium, `2` Low). `core/gacha.js` & `#gacha-stage` được bảo toàn cho D4; lưu ý phân biệt tính nhất quán UI–API (`20 === 20`) với độ chính xác ngữ nghĩa POI bán món.
  - **`PRODUCT-LIVE-REMEDIATION-01`** (Phase A–C: Root Cause Audit → Runtime Recovery → Architecture & Algorithm Remediation, `01`–`06` approved, `gate.py validate`: `0 lỗi, 0 cảnh báo`, `164/164` Backend PASS, `241/241` Frontend PASS, `29/29` AC PASS, `BUG-C-01..08` CLOSED). Kế thừa `DISCOVERY-POI-INTEGRATION-01`, `DISCOVERY-GACHA-FOUNDATION-01` và `6beac7e` (One-Click Launcher).
  - `gate.py validate PRODUCT-LIVE-REMEDIATION-01`: `0 lỗi, 0 cảnh báo`.
  - Phase C (`PRODUCT-LIVE-REMEDIATION-01`): sửa CRLF/LF hash (`CookHomePriceCatalog` + `.gitattributes` + `cook-home-prices.v1.json` LF `aa530b81...`), tách Recipe/Nutrition khỏi Price (`CookHomeService`, `RecipeCalculator`, `DataAlgorithmPriceSource`), bật lọc ngân sách `ESTIMATED` không cần `optIn` (`NextMealRecommendationService`), thêm `DishSearchNormalizer` + 3-tier `PoiSearchService` (`NAME_MATCH`/`FAMILY_MATCH`/`CATEGORY_MATCH`) + `afterCommit()` cache invalidation (`OverturePoiIngestService`), map 6 onboarding `UserDietaryPreference` keys + dynamic pool reset (`DiscoveryService`, `gacha.js`), và bảo toàn `backTarget` (`events.js`, `cook-home.js`, `eat-out.js`).
  - **Lưu ý working tree (`foodAI`):** Đã tạo Git checkpoint commit **`45c69c5`** (`45c69c53588dba75ee7541fa7900b92e1e051d12`) trên `duyanh_closebeta` cho Phase E (`DISCOVERY-POI-QUALITY-01`, đúng `10` file, nối tiếp `8f174b4`), working tree hiện **clean** (`0` dirty), chưa push remote.
  - **Phase F (`CORE-RECOMMENDATION-01`):** Đã `approved` `01-requirement.md`, `02-contract.md`, `03-plan.md`, mở gate `implement`, và tạo worktree `D:\FoodAI\worktrees\core-rec-01-b1` (`feat/CORE-REC-01-b1` từ `45c69c5`) cho Track B1 (Codex).
  - Stage 5 (`test`): **26 Pass / 1 Fail** (R6 `TC-DPOI-26` — 46 bản ghi Foursquare timestamp ISO local, Owner accepted/deferred) **/ 0 Pending**.
  - Stage 6 (`review`): **Đạt, kèm lưu ý** (`0 Critical / 0 High / 1 Medium Deferred / 1 Low Observation`).
- **Git & Remote (Monorepo `foodAI`, nhánh đích chính thức: `duyanh_closebeta`):**
  - `duyanh_closebeta` HEAD (local): `8f174b4bd6e79e81dbbdd8641374b31be4beaf41` (`8f174b4`) — checkpoint Phase C + Phase D; `origin/duyanh_closebeta` vẫn tại `6beac7ee4ba3eb2b41be3ca352b4fd666d99d0d9` (`6beac7e`, thêm **One-Click Launcher** `START_FOODAI.bat`, `STATUS_FOODAI.bat`, `STOP_FOODAI.bat`, `tools/launcher/FoodAI-Launcher.psm1`, cập nhật `README.md` & `.gitignore`), kế thừa `57e8f4c` (monorepo `foodai-ai-service/` + Git LFS `5797fa2d2d`), `ebf2a9a` (`DISCOVERY-POI-INTEGRATION-01`) và `9a04f6b` (`feat/FOODAI-V1-INTEGRATION`).
  - Remote: `origin` (`https://github.com/MinhHwy/foodAI.git`) — đã push `origin/duyanh_closebeta` (`6beac7e`) và Git LFS object `5797fa2d2d` (1/1, 22 MB). Không force push, không merge `main`/`develop`, không xóa `feat/DISCOVERY-POI-INTEGRATION-01` (`ebf2a9a`) hay repo gốc `D:/FoodAI/foodai-ai-service`.
  - Đã loại trừ khỏi commit: `venv/`, `__pycache__/`, `.git` nội bộ, `.env`, `backend/config/*.private.json`, `*.dpapi`, `application.properties`, `credentials.local.properties`, `artifacts/`.
  - `tools/live-accept-01/`: giữ nguyên các script QA offline/live (`catalog-oracle.cjs`, `evidence.cjs`, `preflight.cjs`, `run.cjs`, `support.test.cjs`), không chứa dữ liệu tạm hoặc nhạy cảm.
- **One-Click Launcher (`foodAI/START_FOODAI.bat`, `STATUS_FOODAI.bat`, `STOP_FOODAI.bat`, `tools/launcher/FoodAI-Launcher.psm1`):**
  - Tự kiểm tra MySQL (`3306`), khởi động AI Service (`8000`), Spring Boot Backend (`8080`, health `/api/health`), Frontend (`5500`, bỏ qua WindowsApps Python stub), mở trình duyệt `http://127.0.0.1:5500`.
  - Theo dõi PID an toàn (`pid`, `processName`, `startTimeTicks` trong `.foodai-pids.json` đã gitignore) và `Stop-ProcessTree` cho Backend; không kill nhầm process khi PID bị tái sử dụng, không dừng MySQL.
  - Smoke test thực tế (`START` -> `STATUS` `OK (200)` -> `STOP` -> PID-reuse check): **PASS**.

## 2. Chức năng sẵn sàng phát triển tiếp

- **Đã ổn định trên `duyanh_closebeta` (`6beac7e`):** One-Click Launcher (`START_FOODAI.bat` / `STATUS_FOODAI.bat` / `STOP_FOODAI.bat`), Auth/JWT, Onboarding/Profile/Allergies, AI Recognition (`foodai-ai-service` YOLOv8 + Cloudinary), Food Diary, Nutrition Calculator, Recommendation + Cook Home (`PRICE_AWARE_V1`), Nearby/Eat Out, Admin Console, Food Gacha, và Discovery Places (`10.483` `SOURCE_BACKED` Overture POIs).
- **Việc tiếp theo:**
  1. **Bàn giao D4 (Food Gacha Animation) cho Claude Pro:**
     - `PRODUCT-UI-REMEDIATION-01` đã **ALL-APPROVED** (`01`, `03`, `04`, `05`, `06` approved).
     - Bảo toàn D1–D3 & D5: `core/gacha.js` chưa sửa trong Phase D, `#gacha-stage` (`data-gacha-status`) và toàn bộ `data-action` hooks (`gacha-spin`, `handoff-cook-home`, `discovery-find-dish-places`, `gacha-pref-tag`), allergy/dietary filtering, `excludeDishKeys`, `backTarget`, `effectiveRegion` được bảo toàn.
     - Tạo task D4 độc lập (ví dụ `PRODUCT-GACHA-ANIMATION-01`) theo phương án B đã chốt với Owner để Claude Pro triển khai animation bên trong `#gacha-stage` / `core/gacha.js` (không sửa Backend/DB/API contract).
  2. **Backlog `DISCOVERY-POI-INTEGRATION-01`:**
     - `OBS-D-02` (Low, non-blocking): Khi đang ở ngữ cảnh tìm quán theo món (`selectedDishContext` đang bật, `#discovery-place-q` rỗng `""`) và đổi `#discovery-place-category` rồi bấm `Tìm địa điểm` (`discovery-places-search`), `events.js:385` truyền `q: ""` khiến `setPlaceFilters` xóa `selectedDishContext`/`dishQuery`. Cần chỉnh `setPlaceFilters` chỉ xóa `selectedDishContext` khi `next.q.trim() !== ''` (hoặc khi `q` thực sự thay đổi).
  3. **Backlog Phase E (đã ghi nhận, chưa xử lý):** `23/51` món thiếu ảnh, `0/51` `imageUrl` từ Backend, thiếu ảnh POI, chất lượng nội dung các bước công thức, độ phủ dữ liệu giá & khu vực ngoài Đà Nẵng.
  4. Push commit `8f174b4` trên `duyanh_closebeta` lên `origin/duyanh_closebeta` khi Owner chỉ thị.
  4. Trên máy mới chạy `git lfs pull` để tải `foodai-ai-service/models/best.pt`, sau đó chạy `START_FOODAI.bat`.
  2. Nếu xử lý R6 (`TC-DPOI-26`, 46 bản ghi Foursquare) hoặc `TC-DA01LIVE-LIVE-001` (restore drill), mở task riêng qua workflow `gate.py`.

## Owner closure — IMG-UPLOAD-BUG-01 — 2026-12-04

Owner decision: **CLOSED — NOT REPRODUCIBLE AFTER BACKEND RESTART**. This incident is **no longer a release blocker**. This supersedes earlier pending-closure/recognition-investigation guidance for this incident. Neither FIXED nor ROOT CAUSE IDENTIFIED is claimed. Other product release gates remain independent.

Reuse existing evidence only: work/IMG-UPLOAD-BUG-01/evidence/before-cleanup-e2e.json and after-cleanup-e2e.json. Real AI com_tam, food33, nutrition100g, FE render, explicit confirmation, Diary114/115 and persisted read/reload PASS. Nutrition retains unverified source flags. No tests rerun for closure.

Read-only closure verification: foodAI git status/diff clean; temporary printStackTrace/TEMP DEBUG/ApiExceptionHandler caught instrumentation absent. No additional source edits, MultipartConfigElement, business changes, empty source commit or remote push.

Workflow: closure disposition records explicit Owner consent. Requirement approval metadata remains draft until Owner runs in their terminal:
`py -3.12 D:/FoodAI/.agents/scripts/gate.py approve IMG-UPLOAD-BUG-01 requirement`
Then inspect with `py -3.12 D:/FoodAI/.agents/scripts/gate.py IMG-UPLOAD-BUG-01`. The gate has no close command. Approval acknowledges diagnostics/closure; do not proceed to unnecessary implementation/test/review stages. Agent has not run approve or modified approval hashes.

Monitoring backlog: work/IMG-UPLOAD-BUG-01/BACKLOG.md. Reopen only upon recurrence, collect sanitized failure evidence at the actual failing stage, recheck gate/approval before any fix. No proactive retest/remediation planned.

Documentation updated: HANDOVER.md, FOODAI_MASTER_SYSTEM_KNOWLEDGE.md, task requirement and backlog. Root D:/FoodAI is not a Git repository; no repository initialized or artifacts relocated. Source repo remains clean; no commit/push performed. Master Knowledge V0.4 snapshot is preserved.

Next product work follows Owner priorities: Recommendation Engine, Personal Nutrition, Budget Intelligence, Cook Home/Eat Out. Start the next concrete task through its own gate; no second workflow stage executed in this closure turn.
