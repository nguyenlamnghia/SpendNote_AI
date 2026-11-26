# Bộ dữ liệu S1.4

| Dữ liệu | Đơn vị đánh giá | Dùng ở |
|---|---|---|
| [Danh mục](categories.json) và [mô tả có nhãn](classifier.csv) | Một mô tả của một khoản đã tách, một `category_id` | S3.2, so sánh classifier với baseline từ khóa trên cùng tập test |
| [Đáp án parser](parser_gold.json) | Một câu nhập, một danh sách khoản theo thứ tự nói | S3.3, mục tiêu đúng ít nhất 23/25 câu |
| [Tám câu dành cho thu âm và đáp án](holdout/manifest.json) | Một WAV mới, chấm cả chuỗi từ âm thanh đến các thẻ trước khi sửa | S3.5, số bản đúng trên 8 |

## Mô tả cho classifier

Bộ văn bản được biên soạn cho dự án bằng tiếng Việt. Mỗi danh mục có 25 tình huống chi tiêu, mỗi tình huống có bốn cách diễn đạt. Ví dụ “Rửa xe máy” và “Mang xe đi rửa bùn” cùng thuộc nhóm `transport-12`. Cột `group_id` giữ cả bốn biến thể trong cùng một tập. Dùng `text` làm đầu vào, `category_id` làm nhãn và đọc cột `split` khi huấn luyện hoặc đánh giá.

| Tập | Nhóm mỗi danh mục | Mô tả mỗi danh mục | Tổng mô tả |
|---|---:|---:|---:|
| train | 17 | 68 | 544 |
| val | 4 | 16 | 128 |
| test | 4 | 16 | 128 |

Quy ước gán nhãn dựa trên mục đích chi. Tiền xăng xe và sửa xe thuộc Di chuyển, tiền điện và sửa thiết bị của phòng trọ thuộc Nhà ở. Sách làm bài tập thuộc Học tập, truyện đọc giải trí thuộc Giải trí. Phí ngân hàng, quà mừng và quyên góp thuộc Khác. ID và nhãn tiếng Việt theo [bảng thiết kế](../docs/DESIGN.md#id-dùng-chung-và-ví-dụ-document).

Ở S3.2, tạo từ vựng từ train, dùng val để chọn cấu hình, dùng test để báo cáo kết quả cuối. Tập được cân bằng khi biên soạn. Điểm trên tập này đo khả năng nhận diện các tình huống đã dành riêng trong bộ văn bản, còn độ chính xác trên giọng thật được đo riêng ở S3.5.

## Chấm 25 câu parser

Chạy từng `input` với ngày tham chiếu 01/03/2026 ở múi giờ Việt Nam. Một câu đạt khi đúng số khoản, thứ tự, số tiền nguyên VND, ngày phát sinh và các trường cần xác nhận của **tất cả** các khoản. `description` là mô tả để đối chiếu nội dung và ranh giới khoản. Chấp nhận khác biệt hoa/thường, dấu câu và từ đệm khi vẫn giữ đúng đối tượng, số lượng, giờ hoặc mã hàng. Ví dụ A95 thuộc mô tả, còn 60.000 là số tiền.

Giá trị `null` đi kèm tên trường trong `needsConfirmation`. Với “Cà phê hai mươi lăm”, để trống `amountVnd` cho tới khi người dùng xác nhận đơn vị. Với “tuần trước”, để trống ngày cụ thể. Các trường hợp “hôm qua” và “hôm kia” lần lượt rơi vào 28/02 và 27/02/2026. Trường `expected` giữ nguyên thứ tự thẻ ngay cả khi một thẻ cần xác nhận.

## Thu và chấm tám WAV giữ riêng

Từ thư mục gốc trên Windows, chạy lệnh sau. Mỗi lần nhấn Enter để bắt đầu, đọc câu hiện trên màn hình, rồi nhấn Enter để dừng. Nghe lại lời đọc và gõ `y` để giữ bản rõ. Script tiếp tục từ câu còn thiếu nếu ngắt giữa chừng.

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\record_holdout.ps1
```

Lưu `h01.wav` đến `h08.wav` cạnh manifest, định dạng PCM 16-bit mono 16 kHz. Giữ nguyên sáu WAV PoC ở thư mục `audio_samples`. Tám WAV mới và đáp án được dành riêng cho S3.5, ngoài quá trình huấn luyện, chọn cấu hình hay chỉnh luật. Khi đánh giá, đưa **chỉ âm thanh** qua STT, parser và classifier, rồi so các thẻ đầu ra theo thứ tự với `expected`. Một bản đạt nếu đúng số khoản và đúng cả tiền lẫn danh mục của từng khoản.

Chạy `python tools/check_s14.py` từ gốc repo để kiểm tra danh mục, phân nhóm, đáp án và WAV. Lệnh báo tên từng bản còn thiếu. Với WAV đã có, công cụ kiểm tra định dạng, thời lượng, mức đỉnh và nội dung PCM trùng nhau hoặc trùng PoC. Người thu đối chiếu lời nói với câu nhắc ở bước nghe lại.
