# REC-03 — Smart Meal Shopping Summary

Implementation stage, 2026-11-26; chờ Owner duyệt Implementation trước browser QA.

Recommendations hiển thị danh sách nguyên liệu tổng hợp ngay khi có menu hợp lệ. Mặc định **Toàn bộ menu**; chọn một bữa bằng action hiện có sẽ chuyển summary sang **Bữa đã chọn**, có thể đổi về toàn menu. Quantities và số người/khu vực lấy từ response, không từ ô nhập đang sửa chưa submit.

Nguyên liệu cùng key/state/dimension và metadata/nguồn nhất quán được cộng. KG→G, L→ML theo hệ số 1000, PIECE riêng; không đổi ML↔G hoặc raw↔cooked. Tên/nguồn khác nhau tạo dòng riêng có cảnh báo. Breakdown giữ từng bữa/món, original quantity/unit và ingredient/nutrition/price/recipe provenance.

Decimal accumulator dùng BigInt nội bộ từ canonical decimal representation của finite Numbers đã nhận, xuất decimal string trong shopping projection. Không có floating-point artifacts khi cộng; không khôi phục precision đã mất trước khi JSON Number được đọc. Quantity gốc/API không đổi, snapshot vẫn JSON-serializable.

**Tìm cửa hàng cho danh sách này** chuyển đúng scope sang Nearby grocery. Legacy tìm cửa hàng theo từng bữa giữ nguyên. Eat Out vẫn không yêu cầu menu và ẩn shopping/ingredient panel; map, location, consent, provider và Directions dùng lại implementation hiện có. Không scope action/handoff nào tự lấy GPS, cấp consent hoặc tìm Places.

Summary không tính nutrition/cost mới. Chỉ hiển thị menu estimates của backend khi scope toàn menu, giữ statuses UNKNOWN/PARTIAL và provenance/date; không phân bổ menu cost cho một bữa hoặc tạo ingredient unit price từ source metadata. Giá là lượng dùng tham khảo, không phải số gói mua hay báo giá/tồn kho của shop. Recipe details/cooking steps/draft warnings của REC-02 vẫn giữ.

## Verification

Từ foodAI/frontend:

```powershell
node --test tests/meal-shopping-context.test.cjs tests/recommendations.test.cjs tests/nearby-ux.test.cjs
npm test
```

Final runs: targeted **70 Pass / 0 Fail / 0 Skip**, frontend/schema **138 Pass / 0 Fail / 0 Skip**; suites overlap. 12 unit tests mới phủ aggregation/precision/units/conflicts, scopes/revision, metadata/price/XSS, real delegated controls, handoff và map-node preservation. Tất cả dùng VM/fixtures offline; không DB/provider/browser live.

Raw logs, original source copies và delta: `D:/FoodAI/work/REC-03/evidence/implement-20261126/`. Giữ cả sandbox EPERM và một lỗi VM fixture ban đầu; không sửa sản phẩm để che test lỗi.

## Còn chờ

Browser QA theo Plan: multiple meals/scopes→Nearby, consent/network, storage events/late responses, responsive 320/390/768/1280 và Directions hit-test. Chưa claim visual/browser/native/live PASS. Không có migration, backend/API change, data import hoặc secret/network configuration change; task deferred và acceptance counts cũ giữ nguyên.
