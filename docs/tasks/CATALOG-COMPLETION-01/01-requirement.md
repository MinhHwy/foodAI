---
task: CATALOG-COMPLETION-01
title: Hoàn thiện catalog — công thức, giá nấu ăn, giá ăn ngoài cho toàn bộ món
type: feature
stage: requirement
size: L
contract_change: no
affected: [backend, database]
status: approved
approved_by: Duy Anh
approved_at: 2026-12-04 23:45 +0700
content_hash: sha256:b980a78d013df4ad
---

# CATALOG-COMPLETION-01 · Hoàn thiện catalog — công thức, giá nấu ăn, giá ăn ngoài

## 1. Mục tiêu

Người dùng mở Recommendation thấy giá nấu ăn, giá ăn ngoài và nút "Nấu tại nhà" cho mọi món đang hoạt động, thay vì "Chưa có giá tham khảo" / "Chưa có công thức" như hiện tại.

## 2. Phạm vi

### Trong phạm vi

- A. Mapping `food_id` cho 30 authored recipes (data07) hiện có `food_id=NULL` — liên kết recipe với foods entry tương ứng để eat-out-only dishes cũng có cook-home path.
- B. Bổ sung recipe cho các YOLO foods chưa có recipe: com_ga, com_tam, và các món khác thiếu recipe nhưng có foods entry.
- C. Bổ sung giá nguyên liệu (cook-home-prices.v1.json) cho các nguyên liệu chưa có giá — đảm bảo coverage COMPLETE cho mọi recipe.
- D. Bổ sung giá ăn ngoài (eat-out-prices.v1.json) cho 8 món đang liệt kê trong `unpricedDishes`: banh_khot, bun_cha, ca_chien, ga_nuong, ga_ran, goi_cuon, nem_nuong, thit_kho_trung.
- E. Cho phép hiển thị giá PARTIAL (ước tính khoảng giá dựa trên nguyên liệu có giá) trên frontend nếu backend trả status `PARTIAL`, kèm ghi chú rõ đây là giá ước tính.

### Ngoài phạm vi

- Redesign UI card recommendation.
- Quản lý giá từng cửa hàng/nhà hàng cho eat-out.
- Thay đổi YOLO model hoặc thêm class mới.
- Mở rộng vùng địa lý ngoài DN_PILOT.
- ChainPricingService / FC01.
- Ảnh món ăn (backlog riêng).

## 3. Bối cảnh & nguồn đã đọc

| Nguồn (đường dẫn) | Điều rút ra |
|---|---|
| `HANDOVER.md` | 30 authored recipes có food_id=NULL (accepted limitation). Eat Out catalog phủ 12/20 món. |
| `FOODAI_MASTER_SYSTEM_KNOWLEDGE.md` L187 | 20 YOLO class: banh_bao → xoi_man. foods id 22–41. |
| `backend/.../eat-out-prices.v1.json` | 12 entries priced, 8 unpriced (UNKNOWN). |
| `backend/.../cook-home-prices.v1.json` | 50 ingredient prices, ESTIMATED, DN_PILOT. |
| `backend/.../EatOutPriceCatalog.java` | Exact key/name match. Valid until 2026-12-31. |
| `backend/.../CookHomePriceCatalog.java` | Per-ingredient price, eligible check by region+time. |
| `backend/.../NextMealRecommendationService.java` L276 | Eat-out lookup uses `recipe.key()` or `recipe.title()` cho cook-home dishes. L706–817: eat-out-only dishes come from `foodRepo.findAll()` with `cookHomeAvailable=false`. |
| `backend/.../JdbcRecommendationCatalog.java` L161–164 | Recipes loaded from DB: status=PUBLISHED, permission_verified=1, food_id links to foods table. |
| `frontend/.../recommendations.js` L355,392 | PARTIAL/UNKNOWN cost → "Chưa có giá tham khảo". cookHomeAvailable=false → "Chưa có công thức". |
| `Database/migrations/.../20261201_final_polish_03_recipes_editorial_forward.sql` | 30 recipes: 5 data03/data03b + 25 data07, all PUBLISHED. |
| `backend/.../RecipeCatalogPreparation.java` L48 | data07 recipes designed with `foodId=null`, `servings=2`. |

## 4. Submodule bị ảnh hưởng

| Submodule | Ảnh hưởng? | Lý do |
|---|---|---|
| backend | Có | Thêm/sửa catalog JSON files (cook-home-prices, eat-out-prices), cập nhật hash constants, có thể thêm logic hiển thị PARTIAL |
| database | Có | Migration: mapping food_id cho recipes hiện có, bổ sung recipes mới cho YOLO foods |
| frontend | Có | Hiển thị giá PARTIAL (ước tính) thay vì "Chưa có giá tham khảo" |
| ai-service | Không | Không thay đổi nhận diện |

## 5. Thay đổi API contract

- `contract_change`: no
- Lý do: API response đã có trường `estimatedCookCostVnd` (status COMPLETE/PARTIAL/UNKNOWN), `estimatedEatOutPriceVnd`, `cookHomeAvailable`. Task chỉ thay đổi dữ liệu trả về (nhiều dishes sẽ có giá, nhiều dishes sẽ có cookHomeAvailable=true), không thay đổi schema response.
- Endpoint liên quan (chỉ dùng): `GET /api/recommendations/next-meal`

## 6. Vùng rủi ro và bất biến bị chạm

- **ddl-auto=validate**: Migration phải tương thích schema hiện tại. Chỉ UPDATE data, không ALTER TABLE.
- **Giá ESTIMATED không phải giá xác minh**: Phải giữ rõ label ESTIMATED cho mọi giá bổ sung. Không trình bày giá ước tính như giá đã xác minh.
- **Recipe provenance**: Recipes mới cần source metadata hợp lệ (source_name, license, permission_verified).
- **CookHomePriceCatalog SHA256 hash**: Mỗi khi sửa cook-home-prices.v1.json phải cập nhật hash trong code.
- **EatOutPriceCatalog SHA256 hash**: Tương tự cho eat-out-prices.v1.json.
- **Ingredient reference prices in DB**: Giá trong cook-home-prices.v1.json được load bởi CookHomePriceCatalog, nhưng CookHomeCostCalculator cũng có thể dùng ingredient_reference_prices trong DB. Cần xác minh rõ path nào đang active.

## 7. Tiêu chí chấp nhận

| ID | Given / When / Then | Mức test |
|---|---|---|
| AC1 | Given 20 YOLO foods đang PUBLISHED / When gọi GET /api/recommendations/next-meal / Then 100% món trả về có `cookHomeAvailable=true` (tức có recipe liên kết) | integration |
| AC2 | Given com_ga và com_tam có recipe với đầy đủ nguyên liệu có giá / When hiển thị Recommendation / Then hiện khoảng giá nấu ăn (không phải "Chưa có giá tham khảo") và nút "Nấu tại nhà" | integration |
| AC3 | Given eat-out-prices.v1.json phủ 20/20 YOLO dishes / When hiển thị Recommendation / Then mọi món có khoảng giá ăn ngoài | unit |
| AC4 | Given recipe có một số nguyên liệu chưa có giá (PARTIAL) / When hiển thị Recommendation / Then hiện khoảng giá ước tính kèm ghi chú, không hiện "Chưa có giá tham khảo" | unit |
| AC5 | Given mọi giá bổ sung / Then verificationStatus luôn là ESTIMATED, không phải VERIFIED | unit |
| AC6 | Given CookHomePriceCatalog và EatOutPriceCatalog hash được cập nhật / When backend khởi động / Then load catalog thành công, không throw exception | integration |
| AC7-fail | Given recipe không tồn tại cho một food / When gọi API / Then món đó không có cookHomeAvailable=true (fail-safe, không fabricate recipe) | unit |

## 8. Câu hỏi mở

Không có — đã chốt toàn bộ với Owner (xem mục 9).

## 9. Giả định & Quyết định Owner (2026-12-04)

- **Q1 → Chốt:** Ưu tiên audit và tái sử dụng 30 authored recipes. Mapping food_id chỉ khi thực sự tương đương về món ăn, không cưỡng ép. Chỉ tạo recipe mới cho YOLO foods chưa có recipe phù hợp. Giữ nguyên authored recipes ngoài phạm vi 20 YOLO classes.
- **Q2 → Chốt:** Bổ sung giá eat-out ESTIMATED cho 8 món còn thiếu. Cho phép AI-assisted estimate.
- **Q3 → Chốt:** Hiển thị giá PARTIAL kèm ghi chú; logic COMPLETE/PARTIAL/UNKNOWN theo requirement.
- Tái sử dụng catalog 50 nguyên liệu từ COOK-HOME-02, bổ sung nguyên liệu còn thiếu.
- Kiểm tra và xử lý trùng lặp cook-home / eat-out path cho cùng một món.
- Không giới hạn Recommendation trong 20 YOLO classes.
- Không xóa dữ liệu hiện có, không redesign UI, không refactor diện rộng.
- Region: DN_PILOT.
- Recipes mới dùng cùng provenance pattern với data07.

## 10. Phát sinh

- 30 authored recipes không liên kết food_id → diversity penalty theo foodId không hoạt động cho nhóm này (đã biết, accepted limitation).
- 23/51 món thiếu ảnh (backlog riêng, ngoài scope task này).

## 11. Size

- `size`: L
- Lý do: Ảnh hưởng 3 submodule (backend, database, frontend). Cần migration dữ liệu, bổ sung catalog entries, có thể sửa logic hiển thị giá. Chạm vùng rủi ro (hash pinning, price catalog integrity, recipe provenance).

## Quyết định nghiệp vụ áp dụng

| Nguồn | Quy tắc | AC |
|---|---|---|
| AGENTS.md — Product-First Development Policy | Ưu tiên minimal effective solution. Không refactor chỉ vì code chưa tối ưu. | Toàn bộ — scope tối thiểu |
| AGENTS.md — Security & Configuration | Preserve ddl-auto=validate; never reset staging. | AC6 |
| AGENTS.md — Security & Configuration | Preserve unavailable nutrition as null. | AC5, AC7-fail |
| HANDOVER.md — Accepted limitations | 30 authored recipes food_id=NULL, Eat Out 12/20 | Baseline cho AC1, AC3 |

## Bước tiếp theo

- Đang chờ: Owner duyệt requirement
- Việc cần làm: `py -3.12 D:/FoodAI/.agents/scripts/gate.py approve CATALOG-COMPLETION-01 requirement`
- Cập nhật lần cuối: 2026-12-04 22:30, Claude Code
