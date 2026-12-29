# SpendNote AI — Sổ chi tiêu cá nhân bằng giọng nói tiếng Việt (Android)

**SpendNote AI** là ứng dụng Android Kotlin ghi nhận chi tiêu cá nhân bằng **giọng nói tiếng Việt hoàn toàn ngoại tuyến** (on-device AI), kết hợp xem lại bản nháp, lịch sử có tìm/lọc, thống kê theo danh mục, ngân sách tháng, nhắc ghi chi tiêu buổi tối và đồng bộ nhiều thiết bị qua Firebase.

> **Ví dụ đầu cuối:** Nói *"Sáng ăn phở bốn mươi lăm nghìn, đổ xăng sáu mươi nghìn"* khi đang tắt mạng → ứng dụng tách thành 2 thẻ (**Ăn uống · 45.000 đ** và **Di chuyển · 60.000 đ**), lưu nguyên tử bằng batched write, tăng tổng chi thêm **105.000 đ** ngay lập tức và đồng bộ sang máy thứ hai ngay khi có mạng trở lại.

---

## 1. Tính năng chính (`v1.0`)

- **Ghi chi bằng giọng nói tiếng Việt offline (On-device AI)**:
  - Thu âm `AudioRecord` PCM16 mono 16 kHz (giới hạn 15 giây), nhận dạng bằng **Sherpa-ONNX 1.12.35** + **Zipformer vi 30M int8** đóng gói sẵn trong APK.
  - **Semantic Parser theo luật** (`ExpenseParser.kt`): tách câu nhiều khoản (có hoặc không có dấu phẩy), trích xuất tiền VND bằng cả chữ lẫn số (gồm `k`, `ca`, `nghìn`, `ngàn`, `triệu`, `củ`, `rưỡi`, `chục`, `bốn lăm`, `550.000đ`, `2,5 triệu`), phân giải ngày tương đối (`hôm nay/qua/kia`) và ngày lịch cụ thể (`Ngày 12 tháng 11`, `12/11`), bảo toàn số lượng/giờ/mã hàng và đánh dấu trường mơ hồ để xác nhận.
  - **Classifier 8 danh mục cục bộ** (`CategoryClassifier.kt` + `category.tflite`, 79,2 KB): mô hình `LinearSVC` + chuẩn hóa L2 đạt **Macro-F1 = 0,852** (vượt baseline từ khóa `0,772`).
- **Xem lại & lưu nguyên tử**: Kiểm tra câu STT gốc, sửa tiền/mô tả/danh mục/ngày hoặc bỏ từng thẻ trước khi **Lưu tất cả** bằng Firestore batched write (UUID v4 ổn định qua retry và xoay màn hình).
- **Sổ chi tiêu cá nhân đa thiết bị (Offline-first)**:
  - Firebase Authentication (Email/Password, đăng ký, quên mật khẩu, đổi tài khoản an toàn với `waitForPendingWrites()`).
  - Cloud Firestore + Security Rules chặt chẽ theo `uid` (`users/{uid}/transactions/{id}` và `users/{uid}/budgets/{yyyy-MM}`), hiển thị rõ trạng thái *Dữ liệu trên máy*, *Chờ đồng bộ*, *Đã đồng bộ*.
- **Lịch sử, Thống kê & Ngân sách tháng**:
  - Lịch sử nhóm theo ngày, tìm mô tả (hỗ trợ cả không dấu và có dấu tiếng Việt), lọc theo tháng và danh mục.
  - Thống kê theo tháng, phân bổ chi tiêu theo 8 danh mục kèm tỷ lệ % và tóm tắt bằng chữ, đặt/sửa/xóa ngân sách tháng và cảnh báo vượt ngân sách.
- **Nhắc ghi chi tiêu buổi tối**: `PeriodicWorkRequest` 24 giờ nhắm tới 21:00 giờ địa phương bằng WorkManager + Preferences DataStore, đối chiếu quyền `POST_NOTIFICATIONS` (Android 13+) và tự reset khi đăng xuất.
- **Khả năng tiếp cận (Accessibility)**: Vùng chạm ≥ 48dp, nhãn TalkBack động cho mic, nhãn phân biệt từng thẻ duyệt và mô tả biểu đồ bằng chữ.

---

## 2. Kiến trúc tổng quan

```mermaid
flowchart TD
    Mic["Mic (16 kHz mono)"] --> STT["Sherpa-ONNX · Zipformer vi 30M int8"]
    STT --> Parse["ExpenseParser · tách khoản, tiền VND & ngày"]
    Parse --> Clf["LiteRT / TFLite · 8 danh mục (79 KB)"]
    Clf --> Review["Màn xem lại bản nháp (Ranh giới riêng tư)"]
    Manual["Nhập tay"] --> Review
    Review -->|Xác nhận| VM["SessionViewModel (StateFlow)"]
    VM --> Repo["ExpenseRepository theo uid"]
    Repo --> SDK["Firestore Android SDK · cache & ghi offline"]
    SDK <-->|Chỉ giao dịch đã duyệt & ngân sách| Cloud["Cloud Firestore + Security Rules"]
    Auth["Firebase Auth · uid"] --> Repo
    Auth --> Cloud
```

- **Ranh giới riêng tư**: Âm thanh, bản chép lời STT và các dự đoán trung gian chỉ nằm cục bộ trên thiết bị. Chỉ giao dịch đã được người dùng xác nhận và hạn mức ngân sách được đồng bộ lên Firestore.

---

## 3. Cấu trúc dự án & tài liệu

| Đường dẫn | Nội dung |
|---|---|
| [app/src/main/java/vn/edu/hust/spendnote/](app/src/main/java/vn/edu/hust/spendnote/) | Mã nguồn Android Kotlin (UI, ViewModel, Repository, STT, Parser, Classifier, WorkManager) |
| [app/src/androidTest/java/vn/edu/hust/spendnote/](app/src/androidTest/java/vn/edu/hust/spendnote/) | Bộ kiểm thử Android tự động (Auth, Ledger, Manual, Voice, Parity, Parser, Holdout, Stats, Reminder, A11y) |
| [firestore.rules](firestore.rules) · [tests/firebase.test.mjs](tests/firebase.test.mjs) | Security Rules và 57 ca kiểm thử quyền trên Firebase Emulator |
| [tools/train_categories.py](tools/train_categories.py) · [datasets/](datasets/) | Bộ dữ liệu 800 mô tả (train/val/test theo nhóm), 25 câu chuẩn parser, 8 WAV giữ riêng và script huấn luyện TFLite |
| [artifacts/SpendNote-AI-v1.0.apk](artifacts/SpendNote-AI-v1.0.apk) | Bản cài đặt Release `v1.0` (`arm64-v8a` + `x86_64`, 56,81 MB, ký v2) |
| [docs/ROADMAP.md](docs/ROADMAP.md) · [docs/DESIGN.md](docs/DESIGN.md) | Thiết kế sản phẩm, đặc tả 6 màn hình, schema Firestore và lộ trình 4 sprint |
| [docs/AI_REPORT.md](docs/AI_REPORT.md) · [docs/SEMANTIC_PIPELINE.md](docs/SEMANTIC_PIPELINE.md) | Báo cáo thực nghiệm AI, độ trễ, RAM và đặc tả xử lý ngữ nghĩa |
| [docs/DEFENSE_GUIDE.md](docs/DEFENSE_GUIDE.md) · [docs/PROGRESS.md](docs/PROGRESS.md) | Kịch bản demo 2 máy, bộ câu hỏi bảo vệ, dàn ý slide và nhật ký bằng chứng |

---

## 4. Hướng dẫn build và chạy kiểm thử

### Yêu cầu môi trường
- Android Studio / JDK 21+, Android SDK (`compileSdk 37`, `targetSdk 34`, `minSdk 26`).
- Node.js 20+ và `npm ci` (cho Firebase Emulator Suite).
- Python 3.11+ (nếu cần tải lại model STT bằng `python tools/prepare_stt.py` hoặc huấn luyện lại classifier bằng `python tools/train_categories.py`).

### Build APK
```powershell
# Bản Debug kết nối Firebase project (cần app/google-services.json)
# Để liên kết đặt lại mật khẩu mở trực tiếp trong trình duyệt, thêm
# firebase.browserApiKey=<Browser key cùng dự án Firebase> vào local.properties
# hoặc đặt biến môi trường FIREBASE_BROWSER_API_KEY trước khi build.
# Nếu thiếu khóa này, ứng dụng dùng cấu hình Firebase mặc định.
.\gradlew.bat :app:assembleDebug

# Bản Release v1.0 tối ưu R8 (đóng gói arm64-v8a và x86_64)
.\gradlew.bat :app:assembleRelease
```

### Chạy kiểm thử tự động trên Firebase Emulator & AVD
```powershell
# 1. Kiểm thử 57 ca Firestore Security Rules
npm.cmd test

# 2. Cài APK kiểm thử cách ly (package .authtest, trỏ về demo-spendnote emulator)
.\gradlew.bat -PlocalAuthTest=true :app:installDebug :app:installDebugAndroidTest

# 3. Chạy các bộ kiểm thử Android theo từng nhóm chức năng
npm.cmd run test:accounts   # UC1, UC7: Đăng ký, đặt lại mật khẩu, mở offline, đổi tài khoản
npm.cmd run test:ledger     # UC4, UC6, UC7: Metadata cache/chờ/đồng bộ, xoay màn hình, sửa từ máy B
npm.cmd run test:manual     # UC4, UC6: CRUD offline, idempotency, sửa đồng thời
npm.cmd run test:review     # UC2, UC3: Xem lại bản nháp giọng nói, rollback batch, retry
npm.cmd run test:stats      # UC4, UC5: Tìm/lọc lịch sử, thống kê danh mục, ngân sách & vượt ngân sách
npm.cmd run test:reminder   # S4.2: Nhắc buổi tối WorkManager 24h, DataStore, thu hồi quyền
npm.cmd run test:a11y       # S4.3: Quét vùng chạm >= 48dp, nhãn TalkBack & luồng ghi/lưu
```

---

## 5. Số liệu nổi bật (`v1.0`, đo trên AVD `Pixel_7` API 37 `x86_64`)

| Chỉ số | Kết quả |
|---|---|
| Kích thước APK Release `v1.0` | **56,81 MB** (`arm64-v8a` + `x86_64`, giảm 5,21 MB so với `v0.5` nhờ R8) |
| Khởi chạy nguội Release & độ ổn định | **3.289 ms**, **0 crash / 0 ANR**, RAM nhàn rỗi **69,1 MB** |
| RAM đỉnh khi suy luận STT + TFLite | **272,0 MB** Total PSS |
| Độ trễ giải mã STT (8 WAV giữ riêng) | Trung bình **229,8 ms** (178–371 ms) |
| Độ trễ Parser + Classifier | Lượt đầu **96 ms**, 7 lượt sau **3–14 ms** |
| Classifier Macro-F1 (128 mẫu test) | **0,852** (vượt mục tiêu ≥ 0,85; baseline từ khóa **0,772**; parity Android–Python **10/10**) |
| Parser tiếng Việt | **25/25** câu chuẩn + **18/18** ca khẩu ngữ & ngày lịch cụ thể |
| Đúng đầu cuối trước khi sửa (8 WAV giữ riêng) | **8/8** về số khoản, số tiền và danh mục |
