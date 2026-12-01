# REC-02 — Dynamic Meal Recommendation Frontend

Trạng thái: **implementation hoàn thành, chờ duyệt stage implement; browser/staging E2E chưa chạy**. Branch `duyanh_closebeta`. Không commit/push/merge.

## 1. Files changed

Task tiếp tục phần REC-02 đã tồn tại chưa commit; không coi toàn bộ dirty tree là code mới của lượt này.

| File | Thay đổi trong stage implement |
|---|---|
| frontend/js/pages/recommendations.js | Hoàn thiện validation ID, kiểm response lồng nhau, thông báo tiếng Việt, cảnh báo search giới hạn, focus feedback, loading trên cả hai route |
| frontend/js/router.js | Giữ request khi chuyển giữa recommendations/recommend-detail; hủy khi rời nhóm route |
| frontend/css/pages/recommendations.css | Focus outline, giới hạn kích thước nút/field để hỗ trợ màn hình hẹp |
| frontend/tests/recommendations.test.cjs | Mở rộng lên 20 test recommendations, gồm boundary, retry, response sai cấu trúc, router và phiên đăng nhập |
| docs/v2/REC-02-FRONTEND-IMPLEMENTATION.md | Báo cáo này |

`frontend/package.json` đã dirty trước lượt này, đã gọi suite recommendations; không cần sửa thêm. Hai browser harness không sửa/chạy trong stage implement. Artifacts workflow và logs tại `D:/FoodAI/work/REC-02/`.

## 2. UI architecture

Giữ HTML/CSS/JS hiện có, không framework hoặc frontend architecture mới. `recommendationsView()` tạo form và kết quả từ state trong bộ nhớ; `recommendationRequest()` kiểm input; `validRecommendationResponse()` kiểm các field dùng khi render; helpers render metrics/provenance. Alias `recommend-detail` dùng cùng giao diện và lifecycle.

Form gồm ngân sách tổng VND cho mọi người/bữa, số người, số bữa, số món mỗi bữa, food IDs/ingredient keys loại trừ, region tùy chọn và checkbox cho phép chi phí chưa xác minh (mặc định false). Danh sách nhận dấu phẩy/xuống dòng; ID/key chính xác, không giả lập tìm theo tên. Food IDs vượt 9007199254740991 bị chặn rõ để tránh JavaScript làm tròn ID.

Cards chia theo bữa, có khẩu phần, ingredient quantity/unit/state, ordered steps và details nguồn công thức/nguyên liệu/nutrition/giá. Grid hiện có 2 cột, breakpoint 700px chuyển 1 cột. Labels, feedback status/alert, focus kết quả/lỗi và native details hỗ trợ bàn phím; responsive thực tế chờ browser test.

## 3. API integration

Chỉ `FoodAIApi.postJson('/api/v1/recommendations/menus', body, {headers, signal})`, dùng JWT hiện có. Không sửa auth/security/core client/backend DTO. Request đối chiếu `RecommendationContract.Request`: budget 1–100000000, tối đa 2 decimals; people 1–20; meals 1–7; dishes 1–3; region tối đa 100; exclusions tối đa 100 mỗi tập, ingredient key tối đa 100 ký tự.

Loading khóa fieldset, guard ngăn double submit. AbortController hủy request khi rời trang; controller identity và token comparison bỏ late response; router reset input/result khi logout/đổi JWT. Không persistence menu, GPS hoặc provider API trực tiếp. Kiểm response trước render để lỗi cấu trúc không thành render crash; 400/401/503/network/timeout có thông báo retry mà không lộ lỗi nội bộ.

## 4. Supported states

| State | Hành vi |
|---|---|
| RECOMMENDED + WITHIN_ESTIMATED_BUDGET | Hiện “Trong ngân sách ước tính theo backend”; luôn phân biệt với thanh toán cửa hàng |
| UNVERIFIED_COST | Hiện menu tham khảo và cảnh báo chưa xác minh giá; không cam kết ngân sách |
| NO_ELIGIBLE_RECIPES | Thông báo không có recipe đủ điều kiện, không tạo món giả |
| INSUFFICIENT_COST_DATA | Giải thích thiếu dữ liệu giá; người dùng có thể chọn opt-in |
| INSUFFICIENT_DISTINCT_RECIPES | Giải thích chưa đủ món khác nhau |
| NO_FEASIBLE_MENU | Đề nghị điều chỉnh yêu cầu, không báo lỗi hệ thống |
| SEARCH_LIMIT_REACHED/searchTruncated | Nêu giới hạn tìm kiếm, không khẳng định tối ưu toàn catalog |
| Nutrition UNKNOWN/PARTIAL/null | “Chưa có dữ liệu dinh dưỡng”; subtotal không thành total |
| Cost UNKNOWN/PARTIAL/null | “Chưa có dữ liệu giá”; không biến thành 0đ |
| COMPLETE numeric zero | Giữ zero thật do backend trả, không coi là missing |
| Invalid input/400/401/503/network/timeout/malformed response | Báo phù hợp, loading kết thúc, cho phép thử lại |

Nguồn null không được ghi thành đã xác minh. Chỉ liên kết HTTPS không có credentials; URN nội bộ hiển thị metadata thuần. Nội dung được escape. Xác minh quyền sử dụng không đồng nghĩa đã thử bếp/xác minh dinh dưỡng; title/source cảnh báo draft được giữ nguyên.

## 5. Test results

| Kiểm tra hiện tại | Kết quả |
|---|---|
| Unit recommendations, chạy không tạo child process | **20 PASS, 0 FAIL, 0 SKIP** |
| Toàn bộ 6 files trong npm test, cùng tiến trình Node | **65 PASS, 0 FAIL, 0 SKIP** |
| `npm test` mặc định/process isolation | **BLOCKED: spawn EPERM**, runner không khởi tạo được child process; không phải 6 lỗi assertion |
| Scope implement | PASS, nhưng công cụ không nhìn vào repo độc lập foodAI; cần đối chiếu baseline riêng |
| `git diff --check` | PASS cho tracked diff; không tự kiểm nội dung untracked |

Lệnh kiểm chứng đã chạy từ frontend:

```powershell
node --test --test-isolation=none tests/recommendations.test.cjs
node --test --test-isolation=none tests/catalog-nutrition.test.cjs tests/mvp-integration.test.cjs tests/geolocation.test.cjs tests/nearby-places.test.cjs tests/recommendations.test.cjs ../Database/tests/bootstrap-schema.test.cjs
```

Logs: `work/REC-02/evidence/implement-P2-P4-retry.log`, `implement-final-frontend.log`, `implement-scope.log`. Fixtures là dữ liệu test cô lập; không nhập vào catalog và không dùng làm bằng chứng API live.

## 6. Browser E2E

**NOT RUN ở stage implement.** Plan dành browser cô lập và live staging cho stage test sau approval. Chưa có screenshot, xác minh responsive trên Chromium hoặc API staging mới trong REC-02. Không dùng kết quả DATA-03B/DATA-04 trước đây làm kết quả QA REC-02.

Stage test cần guard staging, tài khoản QA có sẵn và cấu hình kín, đối chiếu UI với response thực. Không reset/seed/fixture catalog; không hardcode 5 dishes dựa số liệu cũ. COMPLETE nutrition/price live có thể không kiểm được nếu references vẫn thiếu.

## 7. Known limitations

- Theo DATA-04, chưa có nutrition/price references đủ gate; chưa xác minh lại số liệu staging trong stage này. UI không tự tạo dữ liệu để lấp chỗ trống.
- Pilot có original drafts chưa thử bếp; chưa phải thực đơn được chứng minh cân bằng dinh dưỡng hoặc bảo đảm dị ứng.
- Exclusions nhập ID/key, chưa có lookup endpoint theo tên; UI chủ động giới hạn food IDs trong safe integer dù backend dùng Long.
- Một menu/request, search bounded, giá theo lượng nguyên liệu dùng; không tính mua tròn gói/delivery/tồn kho.
- Scope checker chưa quản lý repo độc lập foodAI và AGENTS.md chưa khai báo vai trò integration-test. Stage test cần cấu hình workflow phù hợp nếu checker chặn, không bypass.
- Cần browser desktop/mobile, accessibility thực tế và live staging trước khi kết luận feature QA hoàn tất.

## 8. MAP-07 readiness

REC-02 cung cấp bữa/món, ingredient keys, quantity/unit và provenance từ API làm nền cho shopping list tương lai. **Chưa triển khai MAP-07**, chưa gộp ingredient quantities, nối menu sang Nearby hoặc xác minh cửa hàng có hàng/giá. Không gửi GPS cho recommendation; consent của Maps vẫn tách biệt.

Chỉ có nền UI pilot, chưa sẵn sàng cam kết ngân sách hoặc shopping availability. MAP-07 còn cần workflow shopping list/đơn vị, dữ liệu giá hợp lệ, consent khi tìm POI và test riêng. Audit MAP-07 có nhận định API missing trước REC-01; nhận định lịch sử đó không thay thế source hiện tại.
