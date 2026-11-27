# SpendNote AI — Thiết kế tầng xử lý ngữ nghĩa (Semantic Pipeline)

Tài liệu này mô tả cách SpendNote AI chuyển một câu tiếng Việt nói tự nhiên thành các khoản chi có cấu trúc (`description`, `amountVnd`, `expenseDate`, `categoryId`), lý do chọn kiến trúc lai (Rule-based Parser + Lightweight ML Classifier), và ranh giới rõ ràng giữa **use case cốt lõi được xử lý tường minh**, **trường hợp mơ hồ đánh dấu xác nhận** và **trường hợp phụ chủ động để ngoài phạm vi v1.0**.

## 1. Kiến trúc xử lý ngữ nghĩa 3 tầng cục bộ

```mermaid
flowchart LR
    Audio["Âm thanh 16 kHz mono"] --> STT["Tầng 1 · STT cục bộ\nSherpa-ONNX Zipformer vi 30M int8"]
    STT -->|Văn bản tiếng Việt| Parser["Tầng 2 · Semantic Parser theo luật\nExpenseParser.kt"]
    Parser -->|Danh sách khoản: mô tả, tiền, ngày| Clf["Tầng 3 · Phân loại danh mục\nCategoryClassifier.kt + category.tflite"]
    Clf -->|Thẻ bản nháp có nhãn gợi ý| Review["Cổng kiểm duyệt\nNgười dùng xem lại & sửa"]
    Review -->|Xác nhận lưu| Ledger["Firestore SDK · Sổ cá nhân"]
```

### Tại sao dùng kiến trúc lai thay vì chỉ dùng luật hoặc gọi LLM cloud?
1. **Chạy 100% offline, độ trễ thấp**: Toàn bộ bước hiểu câu nói chạy trên CPU điện thoại, không gửi âm thanh hay bản chép lời lên server. Trên AVD `Pixel_7` API 37, tầng Parser + Classifier chỉ tốn **3–14 ms/câu** sau lượt đầu; mô hình phân loại `category.tflite` chỉ nặng **79,2 KB**.
2. **Tách biệt phần cần tính tất định với phần ngữ nghĩa mở**:
   - **Số tiền VND và ngày lịch** đòi hỏi độ chính xác tuyệt đối và kiểm soát lỗi minh bạch → dùng **luật ngữ pháp tiếng Việt có cấu trúc** (`ExpenseParser.kt`) để đảm bảo không tự bịa số tiền khi thiếu đơn vị hoặc ngày mơ hồ.
   - **Phân loại 8 danh mục** có lượng cách diễn đạt mở rộng theo từng người dùng → dùng **mô hình học máy tuyến tính (`LinearSVC` + chuẩn hóa L2)** chạy bằng LiteRT/TFLite, đạt **Macro-F1 = 0,852** trên tập test giữ riêng (cao hơn baseline chỉ đếm từ khóa **0,772**).
3. **Human-in-the-loop tại màn duyệt**: Ranh giới riêng tư và ranh giới an toàn dữ liệu đều đặt ở màn xem lại bản nháp. Hệ thống không tự ghi sổ mù quáng khi gặp nhiễu STT hoặc câu mơ hồ.

---

## 2. Cơ chế hoạt động của từng tầng xử lý ngữ nghĩa

### Tầng 2 — Trích xuất cấu trúc (`ExpenseParser.kt`)
Mã nguồn: [ExpenseParser.kt](../app/src/main/java/vn/edu/hust/spendnote/ExpenseParser.kt) · Kiểm thử: [ParserGoldTest.kt](../app/src/androidTest/java/vn/edu/hust/spendnote/ParserGoldTest.kt)

1. **Chuẩn hóa đầu vào**: Đưa văn bản về Unicode NFC, chữ thường, bỏ dấu câu kết câu (`.`, `!`, `?`).
2. **Tách vế đa khoản**:
   - Tách theo dấu ngăn cách `,`, `;`, xuống dòng — nhưng **bảo toàn dấu phẩy giữa hai chữ số** (`2,5 triệu` không bị cắt thành 2 vế).
   - Trong mỗi vế, quét lần lượt các cụm tiền tệ từ trái sang phải để tách cả **câu nói liền không có dấu phẩy** (ví dụ *"Sáng ăn phở bốn mươi lăm nghìn đổ xăng sáu mươi nghìn"*).
3. **Trích xuất tiền tệ VND**:
   - Chỉ nhận cụm số đi kèm đơn vị tiền rõ ràng (`nghìn`, `ngàn`, `k`, `triệu`, `củ`, `đồng`, `đ`, và `ca` khi STT chép âm chữ `"k"` thành `"ca"`).
   - Hỗ trợ số viết liền (`70k`, `85000đ`), dấu chấm phân tách hàng nghìn (`550.000đ`), số thập phân kèm đơn vị (`2,5 triệu`), số bằng chữ tiếng Việt (`bốn mươi lăm nghìn`, `hai triệu ba trăm nghìn`), khẩu ngữ phổ biến (`một triệu rưỡi`, `năm chục nghìn`, `bốn lăm nghìn`).
   - Dùng negative lookahead trên `"ca"` để tránh nhận nhầm các cụm không phải tiền như *"ca sáng"*, *"ca trực"*, *"ca học"*, *"ca làm"*, *"ca nước"*.
   - **Bảo toàn số ngữ cảnh**: Các số không gắn đơn vị tiền như số lượng (*2 ly*, *3 quả*), giờ (*lúc 12 giờ*), mã hàng/tuyến (*A95*, *USB 3.0*, *tuyến 08*) được giữ lại trong phần mô tả.
4. **Phân giải ngày chi (`expenseDate`)**:
   - Đọc các vế từ trái sang phải; ngày hiện hành khởi tạo bằng ngày lịch địa phương lúc tạo bản nháp (`reference`).
   - Cho phép tiền tố buổi trong ngày đứng trước mốc ngày (`sáng hôm qua`, `tối hôm kia`, `trưa ngày 12 tháng 11`).
   - **Mốc tương đối xác định**: `hôm nay` (`reference`), `hôm qua` (`reference - 1`), `hôm kia` (`reference - 2`).
   - **Ngày lịch cụ thể**: `ngày / mùng / mồng <ngày> tháng <tháng> [năm <năm>]` (bằng cả số lẫn chữ, gồm *tháng giêng*, *tháng chạp*) và dạng `dd/MM[/yyyy]`. Nếu thiếu năm thì dùng `reference.year`; nếu ngày lịch không tồn tại (như `31/02`) thì trả `null`.
   - **Mốc mơ hồ**: `hôm trước`, `tuần trước`, `tháng trước`, `thứ hai..chủ nhật` → đặt `date = null` để người dùng xác nhận.
   - Mốc ngày ở đầu vế trước tự động lan truyền sang vế sau cùng câu cho đến khi gặp mốc ngày mới (*"Hôm qua ăn phở 45k, uống cà phê 30k"* → cả hai mang ngày hôm qua; *"Hôm qua ăn phở 45k, hôm nay uống cà phê 30k"* → mỗi khoản đúng ngày riêng).
5. **Làm sạch mô tả**: Bỏ động từ dẫn ở đầu (*mua, ăn, uống, trả, đổ*), tiền tố buổi (*lúc tối, sáng, trưa…*), cụm *chưa nhớ giá* và từ lặp *hết (+ số lặp do STT)* để mô tả gọn và dễ phân loại hơn.

### Tầng 3 — Phân loại 8 danh mục (`CategoryClassifier.kt`)
Mã nguồn: [CategoryClassifier.kt](../app/src/main/java/vn/edu/hust/spendnote/CategoryClassifier.kt) · Huấn luyện: [train_categories.py](../tools/train_categories.py)

- **Đầu vào**: Mô tả đã làm sạch của **từng khoản riêng lẻ** (tránh nhiễu giữa hai khoản khác danh mục trong cùng một câu).
- **Đặc trưng**: Chuẩn hóa NFC + tách token giữ dấu tiếng Việt → vector nhị phân unigram/bigram từ từ vựng train (2.452 chiều) nối với 8 số đếm từ khóa miền, sau đó **chuẩn hóa L2** theo từng mẫu để loại trừ chênh lệch độ dài câu.
- **Suy luận**: Một lớp `FULLY_CONNECTED` float32 trong `category.tflite` (xuất từ `LinearSVC`, `C = 0,5` chọn trên tập validation). Nếu toàn bộ vector đặc trưng bằng 0 (ngoài từ vựng và từ khóa), trả về `other` (`Khác`).
- **Đối chiếu Android–Python**: Khớp **10/10** mẫu kiểm tra (`CategoryParityTest`).

---

## 3. Phân định phạm vi: Use case chính vs trường hợp phụ

| Nhóm | Phạm vi | Cách ứng dụng xử lý | Lý do thiết kế |
|---|---|---|---|
| **A. Use case cốt lõi (ưu tiên xử lý chuẩn)** | Câu 1–3 khoản có đơn vị tiền Việt phổ biến (`k/ca/nghìn/ngàn/triệu/củ/đ`, `rưỡi`, `chục`, `bốn lăm`), ngày tương đối xác định (`hôm nay/qua/kia`), ngày lịch cụ thể (`ngày 12 tháng 11`, `12/11`), số lượng/giờ/mã hàng trong mô tả | Tách khoản, tính đúng `amountVnd`, phân giải `expenseDate`, gợi ý `categoryId` | Phủ đa số cách nói tự nhiên hằng ngày của sinh viên, kiểm chứng bằng **25/25** câu chuẩn + **18** ca khẩu ngữ/ngày lịch + **8/8** WAV giữ riêng |
| **B. Mơ hồ có chủ đích (Fail-safe)** | Thiếu đơn vị tiền (*"Cà phê hai mươi lăm"*), chưa nhớ giá, mốc ngày mơ hồ (*"hôm trước"*, *"tuần trước"*), ngày lịch không hợp lệ (*"31/2"*), mô tả ngoài từ vựng | Đặt `amount = null` hoặc `date = null` (khóa nút **Lưu tất cả**), hoặc gợi ý `Khác` | An toàn dữ liệu tài chính: thà bắt người dùng chạm xác nhận còn hơn lưu sai số tiền hay sai ngày |
| **C. Use case phụ (ngoài phạm vi v1.0)** | Chia tiền nhóm (*"400k chia 4"*), ngoại tệ (`USD/EUR`), câu tự sửa ý giữa chừng (*"45k à nhầm 50k"*), lỗi STT đồng âm sâu (*"đổ xăng"* → *"đổ sang"*) | Không nhồi thêm luật phức tạp; giữ nguyên câu STT gốc ở màn duyệt để người dùng sửa trực tiếp trên thẻ | Tránh luật chồng chéo gây sai ngầm (false positive) trên câu thông thường; chi phí sửa tay trên thẻ chỉ 1–2 chạm |

---

## 4. Ví dụ luồng dữ liệu qua từng tầng

| Câu nói / Bản chép STT | Đầu ra Tầng 2 (`ExpenseParser`) | Đầu ra Tầng 3 (`CategoryClassifier`) | Trạng thái màn duyệt |
|---|---|---|---|
| *"Sáng ăn phở bốn mươi lăm nghìn đổ sang sáu mươi nghìn"* (lỗi STT: xăng → sang) | 1) `phở`, `45000`, hôm nay<br>2) `đổ sang`, `60000`, hôm nay | 1) `food` (Ăn uống)<br>2) `other` (Khác) | Hiện câu STT gốc; người dùng sửa mô tả thẻ 2 thành *Đổ xăng* và chọn *Di chuyển* |
| *"Ngày mười hai tháng mười một ăn trưa hết năm mươi ca"* | `trưa`, `50000`, `2026-11-12` | `food` (Ăn uống) | Hợp lệ, bấm **Lưu tất cả** ngay |
| *"Sáng hôm qua ăn phở hết mười bốn mươi nghìn"* (lặp STT) | `phở`, `40000`, `reference - 1` | `food` (Ăn uống) | Dọn được tiền tố buổi và từ lặp `hết mười` |
| *"Hôm trước mua sách 80 nghìn"* | `sách`, `80000`, `null` | `education` (Học tập) | Hiện **Cần xác nhận ngày chi**, khóa nút Lưu tới khi chọn ngày |
| *"Cà phê hai mươi lăm"* | `cà phê`, `null`, hôm nay | `food` (Ăn uống) | Hiện **Cần xác nhận số tiền**, tránh đoán nhầm 25 đ hay 25.000 đ |

---

## 5. Gợi ý trả lời khi giảng viên hỏi về xử lý ngữ nghĩa

- **“Em xử lý ngữ nghĩa câu nói bằng cách nào?”**
  → Em tách thành kiến trúc lai 3 tầng chạy hoàn toàn offline trên Android: Sherpa-ONNX chuyển âm thanh thành chữ; tầng parser theo luật trích xuất tiền VND, tách nhiều khoản và phân giải ngày lịch; tầng classifier TFLite (`LinearSVC` + chuẩn hóa L2) phân loại mô tả từng khoản vào 8 danh mục, cuối cùng qua màn duyệt để người dùng xác nhận.
- **“Tại sao không dùng luôn một mô hình LLM hay NER lớn?”**
  → Với bài toán ghi chi tiêu cá nhân trên di động, yêu cầu cốt lõi là chạy offline, phản hồi nhanh (< 2 giây) và không được sai ngầm số tiền. Parser theo luật cho độ trễ chỉ vài mili-giây và kiểm soát được biên mơ hồ (`null` → bắt xác nhận), còn classifier TFLite 79 KB đạt Macro-F1 **0,852** mà không tốn RAM lớn hay chi phí API cloud.
- **“Nếu người dùng nói câu lạ, câu chia tiền hay STT nghe nhầm thì sao?”**
  → Nhóm em chủ động phân định 3 vùng: xử lý chuẩn các mẫu nói chi tiêu chính (gồm cả lỗi STT phổ biến như `"k"` → `"ca"` và ngày lịch cụ thể), đánh dấu cần xác nhận với các trường hợp mơ hồ (*hôm trước*, thiếu đơn vị tiền), và giao các ca ngoại lệ/lỗi đồng âm sâu cho màn duyệt vốn đã hiển thị sẵn câu STT gốc để người dùng sửa trong 1 chạm.
