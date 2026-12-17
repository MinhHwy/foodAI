# Ước lượng gam theo khẩu phần

Mỗi thẻ tính độc lập trong trình duyệt. Gợi ý chỉ giúp đổi số phần sang gam. Hệ thống chưa biết phần ăn trong ảnh lớn bao nhiêu hoặc nặng bao nhiêu. Khi chưa hiệu chỉnh, trường `grams` trong kết quả quét vẫn trống. Các mốc dưới đây dùng để minh họa cách quy đổi, không dùng làm chỉ tiêu ăn uống.

## Cách dùng

1. Kiểm tra tên món. Với bánh mì, chọn **Bánh mì thịt** hoặc **Bánh mì không** nếu biết nhân. Nếu chưa rõ, có thể giữ tên bánh mì chung.
2. Bấm **Ước lượng** ở thẻ. Đọc đơn vị mẫu, chỉnh số phần trên đĩa và số người chia đều. Với phần riêng, giữ số người là 1. Nếu ăn nửa ổ, nhập 0,5 phần. Khi thiết bị yêu cầu dấu chấm thập phân, nhập 0.5.
3. Bấm **Dùng khoảng … g / người** rồi **Áp dụng**. Với món khác, điền khối lượng một phần đã cân hoặc có trên bao bì. Nếu có số cân trực tiếp cho phần của mình, nhập vào ô **Gam** thay cho giá trị quy đổi.
4. Đổi tên món, tách hoặc gộp vùng thì tính lại gam. Nếu thao tác nhầm, dùng **Hoàn tác**. Không thay đổi trực tiếp kết quả trên máy chủ hay ghi nhật ký.

## Mốc tham khảo

|Món|Đơn vị để so sánh|Khối lượng|Cơ sở|
|---|---|---:|---|
|Thịt heo, bò, gà, thịt nướng hoặc kho|Thịt đã nấu, cỡ một bộ bài, không xương|60–90 g|[Diabetes UK, Portion sizes](https://www.diabetes.org.uk/living-with-diabetes/eating/portion-sizes)|
|Cá hoặc cá chiên|Phần cá thịt trắng đã nấu, bỏ xương, cỡ ½–1 bàn tay|140 g|[Diabetes UK](https://www.diabetes.org.uk/living-with-diabetes/eating/portion-sizes), chưa tính phần bột hoặc sốt thêm|
|Cơm, bún hoặc mì|125 ml đã nấu|75–120 g|[Eat for Health, Serve sizes](https://www.eatforhealth.gov.au/food-essentials/how-much-do-we-need-each-day/serve-sizes)|
|Rau, salad|125 ml rau nấu hoặc 250 ml rau lá sống|75 g|[Eat for Health](https://www.eatforhealth.gov.au/food-essentials/how-much-do-we-need-each-day/serve-sizes), chưa tính sốt|
|Trứng lớn|1 quả|60 g|[Eat for Health](https://www.eatforhealth.gov.au/food-essentials/how-much-do-we-need-each-day/serve-sizes), chia đôi khối lượng 2 quả|
|Đậu hũ|1 suất tham khảo|170 g|[Eat for Health](https://www.eatforhealth.gov.au/food-essentials/how-much-do-we-need-each-day/serve-sizes)|
|Canh|250 ml canh rau|252 g|[Health Canada, bảng súp](https://www.canada.ca/en/health-canada/services/food-nutrition/healthy-eating/nutrient-data/table-13-soups-nutrient-value-some-common-foods-2008.html), dùng dòng Vegetable làm ví dụ. Canh nhiều cái có thể khác đáng kể.|
|Bánh mì không|1 ổ cỡ vừa|80 g|[Eat for Health](https://www.eatforhealth.gov.au/food-essentials/how-much-do-we-need-each-day/serve-sizes), nhân đôi mốc 40 g cho nửa ổ. Chưa xác minh riêng kích thước ổ Việt Nam.|
|Bánh mì thịt|Ví dụ 1 ổ + 1 phần thịt|140–170 g|Cộng 80 g bánh và 60–90 g thịt theo mốc trên. Chưa tính rau, sốt, pa-tê hoặc nhân khác.|
|Thịt kho trứng|Ví dụ 1 phần thịt + 1 trứng lớn|120–150 g|Cộng 60–90 g thịt và 60 g trứng. Chưa tính nước kho.|

Các mốc có nguồn ngoài được chép thành hằng số cục bộ. Khi quét và ước lượng, trình duyệt không liên hệ website nguồn. Món ghép là phép cộng minh họa của dự án, chưa được cân kiểm chứng. Mỗi khoảng thể hiện độ biến thiên của đơn vị tham khảo. Không có ước tính sai số đo trên ảnh. Nếu khẩu phần khác mô tả, dùng số gam đã cân.

## Phép tính và xuất dữ liệu

Lấy mỗi cận của khối lượng một đơn vị nhân số phần rồi chia số người. Đề xuất điểm giữa làm tròn đến gam. Ví dụ ba phần thịt chia đều hai người cho khoảng 90–135 g mỗi người. Giá trị điền khi bấm dùng là 113 g. Chỉ những thẻ có cùng phạm vi người ăn mới so sánh được với nhau.

- JSON có `gramSource` bằng `reference` cho ước lượng theo khẩu phần, `sample` cho phép tính từ số gam mẫu người dùng cung cấp, `manual` cho số nhập trực tiếp, `calibrated` cho số có sẵn từ mô hình đã hiệu chỉnh hoặc `null` nếu trống. Khi ước lượng, `portion` lưu đơn vị, mốc thấp và cao, nguồn, số phần, số người và gam mỗi người.
- CSV ghi nguồn, đơn vị, số phần và số người. PNG ghi loại nguồn cùng số gam. Khi thay số ước lượng bằng số nhập tay, thông tin mốc cũ bị xóa.
- Test Chrome trong `test_ui.cjs` kiểm tra chưa xác nhận thì gam vẫn trống, đổi nhân bánh xóa gam cũ, số người bằng 0 bị từ chối, sửa tay, mẫu riêng, xuất JSON/CSV và giao diện 375 px.
