# Bộ kiểm tra tách mâm B10

Đã xem 17 ảnh và chọn 10 cảnh bữa ăn có 2–6 phần nhìn rõ, tổng cộng 36 phần. Các tâm trong [trays.json](trays.json) được đánh dấu bằng mắt trước khi chạy bộ nhận diện trên các ảnh này. Ảnh 27, 28, 29, 38, 53, 62 và 77 để riêng vì nhiều phần sát mép, quy ước món phụ dễ gây tranh cãi hoặc bàn tiệc vượt phạm vi mâm nhỏ. Không thay ảnh hoặc sửa tâm theo kết quả nhận diện.

## Cách chấm

- Mỗi phần ăn chung có một tâm trong vùng thức ăn, theo thứ tự mô tả dưới đây. Mỗi cặp tọa độ là [x / chiều rộng, y / chiều cao], gốc trên trái. Khi máy chủ thu nhỏ ảnh, nhân với chiều rộng và cao của phản hồi.
- Tính riêng hai đĩa cùng món. Một đĩa có nhiều nguyên liệu vẫn tính một phần. Bỏ qua chén chấm, đồ uống, bát cá nhân, đồ đựng rỗng, vật xa phía sau mâm và món bị cắt đến mức mất tâm. Đĩa bị cắt nhẹ ở vành nhưng thấy phần chính vẫn tính.
- Mâm đạt khi mỗi tâm nằm trong đúng một khung chính, mỗi khung chứa đúng một tâm và số khung khớp. Bỏ các khung đánh dấu là nước chấm. Thẻ chưa biết tên có thể đạt phần vị trí. Chấm tên món riêng vì tên mô tả dưới đây chỉ là nhận xét bằng mắt, chưa có nhãn nguyên liệu xác minh.
- Ghi riêng tự động và ép chế độ mâm. Tránh lấy kết quả tốt nhất của hai chế độ cho từng ảnh. Nếu thay thuật toán sau khi xem các lỗi B10, dùng thêm bộ mới cho lần nghiệm thu độc lập.

## Nguồn và thứ tự tâm

Cả 10 ảnh do Phương Huy đăng trên Wikimedia Commons theo [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), theo metadata trong `../scratch/trays/sources.json`. Số tệp là chỉ số bắt đầu từ 0 trong danh sách nguồn. Các bản ảnh thử ở `../scratch/trays/` rộng 960 px. Dùng liên kết ở cột đầu để xem nguồn gốc. Đây là các bữa khác nhau nhưng chỉ có một tác giả, có thể trùng bộ bát đĩa. Chưa loại trừ ảnh tương tự trong dữ liệu huấn luyện của các mô hình.

|Ảnh|Số phần|Mô tả theo thứ tự tâm|
|---|---:|---|
|[2.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/93189769)|3|Cá, rau xanh, canh. Bỏ chồng bát bên trái và chén nước chấm.|
|[7.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/93189790)|3|Thịt xào, trứng, canh rau có viên.|
|[9.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/93189870)|4|Dưa leo, cá trong chảo, canh cá cà chua, trứng. Bỏ ấm trà và nắp nồi.|
|[10.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/128975432)|2|Rau sống và đĩa món kho. Hai bát trắng phía sau ngoài mâm và chén chấm có thìa không tính.|
|[17.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/128975439)|5|Rau củ luộc, đậu hũ, món chay kho bên phải, món chay chiên bên trái, món chay kho phía dưới.|
|[24.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/138046517)|4|Canh rau bên trái, tôm và thịt, canh rau bên phải, cá.|
|[44.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/137694000)|3|Món kho trong nồi, xúc xích, rau sống. Lá rau rơi trên bàn không tính riêng.|
|[57.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/137695017)|3|Trứng rau, canh, mực. Bỏ chén nước chấm và bát cá nhân bị cắt ở mép phải.|
|[61.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/92984418)|6|Canh, đĩa món khô nhỏ, cơm, đậu que, món kho, món sợi. Bỏ bát cá nhân.|
|[65.jpg](https://commons.wikimedia.org/wiki/Special:Redirect/page/137724250)|3|Đậu hũ sốt, rau củ trộn, cơm. Bỏ gói thực phẩm phía sau và đĩa cơm chỉ thấy mép phải.|

## Kết quả đối chiếu

|Lượt|Tâm có vùng riêng, tự động|Tâm có vùng riêng, ép mâm|Số mâm đủ, tự động / ép mâm|
|---|---:|---:|---:|
|[Trước khi xem dự đoán trên tập này](../evidence/implement-v3-trays.log)|2/36|15/36|0/10 và 0/10|
|[Mở rộng tìm viền nghiêng](../evidence/implement-v3-v3b-trays.log)|20/36|26/36|3/10 và 3/10|
|[Bản đang chạy](../evidence/implement-v3-release-trays.log)|13/36|26/36|3/10 và 3/10|

Chọn điều kiện tự tách chặt hơn vì bản thử giữa làm tách sai một số ảnh đơn, chỉ đạt 81/97 theo nhóm. Bản cuối đạt 86/97. Khi biết chắc có nhiều món, chọn **Mâm nhiều món**. Trong thử nghiệm, các mâm 2, 7 và 24 có đủ vị trí. Ở mâm 24, vùng cá được gợi ý bún bò. Mâm 57 và 65 có đủ tâm khi ép mâm nhưng dư một khung. Cần người xác nhận. Các lượt sau lượt đầu đã dùng chính bộ này để sửa thuật toán.

Giữ nguyên mười ảnh, thứ tự tâm và hai chế độ. Dùng `python work/ai-demo-20/scanner-v3/benchmark_trays.py` từ gốc repo để đo lại. Trước lần nghiệm thu tiếp theo cần bộ ảnh chưa từng dùng chỉnh ngưỡng, nhiều người chụp và cả các dụng cụ cố định của nhóm.
