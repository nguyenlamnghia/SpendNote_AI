# Bằng chứng bản Release v1.0 và benchmark S4.4

Ngày đo: 27/11/2026 · Môi trường đo: **AVD `Pixel_7` API 37 `x86_64`** (4 GB RAM, WHPX trên Windows AMD Ryzen 7 5700). Chưa đo trên điện thoại Android vật lý (`arm64-v8a`); APK đã đóng gói đầy đủ thư viện native `arm64-v8a` để sẵn sàng cài và đo đối chiếu trên máy thật.

## 1. Thông tin gói cài đặt `SpendNote-AI-v1.0.apk`

- Đường dẫn: [artifacts/SpendNote-AI-v1.0.apk](../../../artifacts/SpendNote-AI-v1.0.apk)
- `versionName`: `1.0` · `versionCode`: `4`
- Tối ưu hóa: `isMinifyEnabled = true`, `isShrinkResources = true` (R8 full-mode + [app/proguard-rules.pro](../../../app/proguard-rules.pro))
- Kích thước APK: **56.805.636 byte** (~54,17 MB), giảm **5,21 MB** so với `v0.5` (62.017.230 byte) dù đã bổ sung Thống kê/Ngân sách, Lọc lịch sử, WorkManager và DataStore.
- SHA-256: `cb06511fa20c6d54c35fe0517dc1271417dde3facf3606429ea57fd84433a172`
- Chữ ký: APK Signature Scheme v2 hợp lệ (`apksigner verify`).

### Thành phần native ABI và assets đóng gói

| Thành phần | `arm64-v8a` (đã đóng gói) | `x86_64` (đã chạy trên AVD) | Ghi chú |
|---|---:|---:|---|
| `libonnxruntime.so` | 19,35 MB (nén 6,97 MB) | 23,18 MB (nén 8,28 MB) | Sherpa-ONNX runtime |
| `libsherpa-onnx-{jni,c-api,cxx-api}.so` | 10,69 MB (nén 4,20 MB) | 11,61 MB (nén 4,62 MB) | JNI nhận dạng giọng nói |
| `libtensorflowlite_jni.so` | 3,40 MB (nén 1,38 MB) | 4,54 MB (nén 1,81 MB) | LiteRT / TFLite classifier |
| `libdatastore_shared_counter.so` | 7,1 KB | 6,2 KB | Preferences DataStore |
| `assets/zipformer-vi/*` | 33,92 MB (nén 25,98 MB) | Dùng chung | Encoder int8, decoder, joiner int8, tokens |
| `assets/classifier/*` | 108,4 KB | Dùng chung | `category.tflite` (79,2 KB), vocab, labels, keywords |
| `assets/s11-*.wav` (6 file mẫu) | 1,54 MB | Dùng chung | WAV 16 kHz mono cho trình diễn |

## 2. Xác minh bản Release sau R8

- Trong lần thử chạy bản Release đầu tiên, R8 full-mode đã loại bỏ constructor mặc định của `androidx.work.impl.WorkDatabase_Impl` khiến WorkManager lỗi `NoSuchMethodException` lúc khởi chạy.
- Sau khi bổ sung quy tắc keep cho `RoomDatabase` và `WorkDatabase_Impl` trong [proguard-rules.pro](../../../app/proguard-rules.pro) (cùng `com.k2fsa.sherpa.onnx.**`, `org.tensorflow.lite.**`, `EveningReminderWorker`):
  - Cài `SpendNote-AI-v1.0.apk` lên AVD `Pixel_7` API 37 `x86_64` và khởi chạy nguội (`LaunchState: COLD`): `TotalTime = 3.289 ms`, PID sống ổn định, **0 crash / 0 ANR** trong `logcat`.
  - RAM nhàn rỗi (`dumpsys meminfo`): **69,1 MB** (`70.741 KB` Total PSS).

## 3. Benchmark AI trên AVD (`Pixel_7` API 37 `x86_64`)

- Bộ đo: 8 bản thu giữ riêng (`HoldoutTest#scoreUneditedCards`), đo RAM bằng vòng lặp `dumpsys meminfo` mỗi 400 ms trong suốt quá trình suy luận. [Kết quả từng câu](holdout-avd.json)

| Chỉ số | Giá trị đo trên AVD (`x86_64`) | Điện thoại thật (`arm64-v8a`) |
|---|---|---|
| Chính xác đầu cuối trước khi sửa | **8/8** (100% số khoản, tiền, danh mục) | Chưa đo (sẵn sàng cài `v1.0`) |
| Độ trễ giải mã STT (8 WAV) | Trung bình **229,8 ms** (178–371 ms) | Chưa đo |
| Độ trễ Parser + Classifier | Lượt đầu **96 ms**, 7 lượt sau **3–14 ms** | Chưa đo |
| RAM nhàn rỗi (Release) | **69,1 MB** Total PSS | Chưa đo |
| RAM đỉnh khi suy luận STT + TFLite | **272,0 MB** (`278.508 KB` Total PSS) | Chưa đo |
| Crash / ANR | **0** | Chưa đo |
