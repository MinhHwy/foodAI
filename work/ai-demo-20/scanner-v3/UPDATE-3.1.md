# FoodAI Scanner 3.1 · Bản thử ngày 16/12/2026

Báo cáo này mô tả giai đoạn thử ngày 16/12 ở cổng 8003. Phiên bản đã tích hợp ngày 17/12 dùng [START_FOODAI.bat](../../../START_FOODAI.bat) và [trang 5500](http://127.0.0.1:5500/).

## Trình diễn tranh 2D

1. Chọn **Tự động**, dán ảnh hoặc chọn tệp. Nền đồng màu, hình rời và ít nhiễu giúp máy tách từng cụm. **Tranh 2D** dùng cho hình đơn hoặc khi máy chuyển nhầm sang ảnh thật. **Một món** và **Mâm nhiều món** luôn dùng luồng ảnh chụp.
2. Xem viền, bấm thẻ để kiểm tra. Hai cuốn đứng sát nhau trong ảnh mẫu cùng một nhóm. Miếng chanh cạnh tô cũng được gộp vào tô. Từng thẻ có gợi ý và có thể đổi tên, xóa, tách đôi, ghép hoặc quét lại. Nếu hình chạm nhau hoặc nền nhiều họa tiết, dùng **Khoanh vùng** rồi **Quét vùng này**.
3. [Ảnh chụp giao diện](../scratch/v31-drawing.png) có bốn gợi ý theo thứ tự đọc, gồm bánh cuộn, taco, bánh mì kẹp và mì nước. Chưa biết chắc kiểu cuốn, nhân bánh hoặc nước dùng. Không tính gam, không hiển thị điểm tương đồng dưới dạng phần trăm tin cậy. Xuất JSON, CSV hoặc PNG sau khi kiểm tra.
4. [Kiểm tra lặp](../evidence/implement-v31-2d-final-repeat.log) trên cùng máy, cùng tệp PNG và cùng phiên. 100/100 kết quả từng phần trùng khớp khi bỏ cache. Sau lượt đầu 540 ms, trung vị 183 ms, p95 294 ms và chậm nhất 1.216 ms. Quét lại 4/4 vùng giữ tên. Năm bản JPEG ở chất lượng 75, 80, 85, 92, 98 và một WebP ở chất lượng 85 đều giữ bốn tên. Đây là các biến thể của một bức đã dùng để chỉnh thuật toán. Chưa có tập tranh độc lập có nhãn để đo độ chính xác.

[illustrations.py](illustrations.py) ước lượng màu nền, kiểm tra độ biến thiên màu bên trong hình, lọc dải sát biên và tách thành phần liên thông. Chế độ tự động cần 2–12 cụm. Chế độ tranh xử lý tối đa 12 cụm, có thể trả một vùng toàn ảnh khi khó tách. Mặt nạ là viền hình theo màu, có thể bao cả đĩa hoặc phụ kiện. Sau khi tách, [CLIP](https://huggingface.co/openai/clip-vit-base-patch32) đối chiếu từng vùng với 38 mô tả món và 4 mô tả vật khác. Xử lý riêng từng vùng để giảm sai khác do lượng tử hóa theo lô. Mô tả cạnh tranh có thể được gom về một tên chung. Tranh ngoài danh sách, chữ và đồ vật vẫn có thể bị nhận nhầm. Không so khớp tệp mẫu, tên tệp hoặc tọa độ cứng.

Thử ban đầu chuyển nhầm một ảnh gỏi cuốn nền tối. Sau khi kiểm độ đồng màu cục bộ, [0/135 ảnh đối chứng](../evidence/implement-v31-2d-photos-fixed.log) đi nhầm luồng. Trường hợp [JPEG đổi tên bánh cuộn](../evidence/implement-v31-2d-jpeg.log) được sửa bằng kiểm tra hai mô tả bánh cuộn cùng ủng hộ khi điểm bánh mì kẹp sát nút. Đây là quy tắc thử nghiệm. Không suy rộng độ ổn định sang mọi hình hoặc phiên bản mô hình.

## Ảnh thật và khối lượng

| Phép đo | V3 | V3.1 | Cách hiểu |
|---|---:|---:|---|
| Mâm đủ vùng | 3/10 | 9/10 | Cả tự động và ép mâm. Đếm đúng vị trí, kể cả thẻ chưa đặt tên |
| Tâm món ghép duy nhất, tự động | 13/36 | 33/36 | 34 vùng trả về trên bộ phát triển 10 mâm |
| Tâm món ghép duy nhất, ép mâm | 26/36 | 33/36 | Chưa kiểm chứng trên mâm mới |
| Món đơn khớp nhóm | 86/97 | 87/97 | V3.1 khớp nhãn cụ thể 84/97 và có 78 ảnh cần xem lại |
| Nền không có món | 24/24 | 24/24 | Không có thẻ món trên bộ âm tính sẵn có |

Xem [mốc V3](QA.md), [định nghĩa phép chấm](TRAYS.md), [log mâm](../evidence/implement-v31-check-trays.log) và [log 121 ảnh](../evidence/implement-v31-check-compare.log). Các phép đo này chạy trước khi nối bộ phân luồng tranh. Sau đó đã kiểm tra riêng quyết định phân luồng trên cả bộ. [containers.py](containers.py) bổ sung tìm đường viền elip bị đứt và lọc bát rỗng. Mâm 61.jpg vẫn chỉ ghép được 3/6 tâm. Trên 24.jpg còn nhầm tên, 44.jpg có vùng trống tên. Mẫu trình diễn trong Downloads có bốn gợi ý canh, rau, cá và thịt kho trứng.

[bread.py](bread.py) đối chiếu tín hiệu V2 tại cùng vùng và kiểm tra màu vỏ cùng phần nhân lộ ra. [Chạy lại bước quyết định trên 175 dự đoán đã lưu](../evidence/implement-v31-bread.log) tăng khớp nhãn từ 106 lên 120. Bánh mì thịt tăng 43 lên 62/93, nhãn chung giảm 62 xuống 57/80, bánh mì không giữ 1/2. Đây là thử riêng với kết quả chế độ một món đã lưu. Trên bộ 121 ảnh quét thật, ba nhóm lần lượt đạt 3/5, 3/5 và 2/2. Hai ảnh bánh mì không còn quá ít. Cần ảnh ghép cặp cùng góc với nhân lộ, nhân khuất và ổ rỗng.

Với **ảnh thật**, bấm **Ước lượng**, chỉnh số phần, số người chia hoặc nhập mẫu cân riêng rồi chọn **Áp dụng**. Nguồn khối lượng được giữ trong kết quả xuất. [Hướng dẫn và căn cứ quy đổi](PORTIONS.md). Khi chưa có dữ liệu cân và hiệu chỉnh vật chuẩn, máy không tự suy gam từ diện tích hình.

## Tốc độ và cách kiểm tra

Bỏ một số lượt trùng khi quét mâm, giới hạn thử lại theo vùng và ưu tiên ONNX Runtime CPU cho FoodDetector. Có thể đặt `FOODAI_ORT=0` trước khi khởi động để so với OpenCV. [Năm lượt thử riêng](../evidence/implement-v31-ort-speed.log) cho trung vị 245 ms so với 335 ms bằng OpenCV. Tốc độ toàn luồng còn phụ thuộc số vùng và tải máy. Lần đo 121 ảnh V3.1 có trung vị 1.024 ms, p95 3.624 ms so với V3 là 973 và 3.038 ms. Chưa chứng minh được tăng tốc toàn luồng. [Đợt đo ngắn ban đầu](../evidence/implement-v31-before.log) và [đo lại trên cùng đầu vào](../evidence/implement-v31-final-speed.log).

Trên 12 mẫu ở chế độ mâm, trung vị giảm từ 2.018 xuống 1.488 ms nhưng có một lượt tới 11.549 ms. Trên 14 mẫu tự động, trung vị tăng từ 1.088 lên 1.447 ms. Máy có tải thay đổi giữa các lượt. Không dùng kết quả này làm cam kết độ trễ.

Máy hiện tại đã cài mô hình. Khi đổi máy, làm theo [hướng dẫn V3](README.md) và [thiết lập FoodDetector](EXPERT.md). Lệnh dưới đây chỉ cần cho lần thiết lập tranh. [Bản ONNX đã ghim phiên bản](https://huggingface.co/Xenova/clip-vit-base-patch32/tree/6b7c523703ae26e39be4b03774966f8571c7f523) được đối chiếu SHA-256 trước khi ghi vào `foodai-ai-service/models/scanner-v31/clip31`. Khi quét, chỉ dùng bộ mã hóa ảnh và bảng mô tả đã tính cục bộ. Nếu thiếu, các vùng cần nhập tên thủ công. Thay mô tả thì chạy lại prepare_labels.py rồi khởi động lại dịch vụ AI.

```powershell
$py = 'foodai-ai-service/venv/Scripts/python.exe'
$d = 'work/ai-demo-20/scanner-v3'
& $py -m pip install onnxruntime==1.27.0 tokenizers==0.22.2
& $py "$d/prepare_labels.py" --download
```

Chạy ở gốc repo. Đặt `FOODAI_CARTOON` thành đường dẫn ảnh gốc để bật phần kiểm tranh cụ thể trong Chrome. Các lệnh HTTP yêu cầu 8003 đang chạy, ảnh kiểm thử và tập đánh giá cục bộ. Không đưa tệp riêng của người dùng vào Git.

```powershell
& $py -m unittest discover -s $d
python "$d/test_api.py"
node "$d/test_ui.cjs"
& $py "$d/preflight.py"
python "$d/benchmark_trays.py"
python "$d/benchmark.py"
python "$d/benchmark.py" --image "$env:FOODAI_CARTOON" --repeat 100
ruff check "$d"
```

[39 ca kiểm tra cục bộ](../evidence/implement-v31-final-unit.log), [11 ca HTTP chạy riêng](../evidence/implement-v31-final-api.log), [Chrome desktop và di động mô phỏng](../evidence/implement-v31-v311-ui.log), [kiểm tra trước báo cáo](../evidence/implement-v31-v311-preflight.log), [Ruff](../evidence/implement-v31-ruff.log).

