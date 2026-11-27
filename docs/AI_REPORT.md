# S1.2 — PoC nhận dạng tiếng Việt trên Android

## Ứng viên và dữ liệu

PoC dùng Sherpa-ONNX Android 1.12.35 và Zipformer vi 30M int8 phát hành ngày 09/02/2026. Encoder xử lý đặc trưng âm thanh, decoder biểu diễn các token đã nhận, joiner kết hợp hai đầu ra để chọn token tiếp theo. Ứng dụng chạy giải mã greedy trên CPU với hai luồng. Model card của tác giả hynt ghi giấy phép **CC BY-NC-ND 4.0**. Mã Sherpa-ONNX dùng Apache-2.0. Gói model và AAR phục vụ PoC cục bộ được chuẩn bị trên máy phát triển. [Model card](https://huggingface.co/hynt/Zipformer-30M-RNNT-6000h) · [Bản chuyển đổi của Sherpa](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/offline-transducer/zipformer-transducer-models.html) · [Giấy phép runtime](https://github.com/k2-fsa/sherpa-onnx/blob/v1.12.35/LICENSE)

Sáu WAV đã thu ở S1.1 là mẫu thử chức năng, mỗi mẫu 8 giây PCM mono 16 kHz. File JSON kết quả sẽ giữ nguyên văn bản model trả về kể cả khi sai dấu, tên sản phẩm, số hoặc đơn vị.

## Chuẩn bị PoC

1. Tải [AAR Android](https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.35/sherpa-onnx-1.12.35.aar) và [gói ONNX tiếng Việt](https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-zipformer-vi-30M-int8-2026-02-09.tar.bz2) về Downloads. Trong thư mục gốc project, chạy `python tools/prepare_stt.py` bằng Python 3.11 trở lên. Có thể truyền đường dẫn thư mục tải làm đối số. Script đối chiếu SHA-256 chính thức, kiểm tra JNI cho x86_64 và arm64-v8a rồi lấy encoder, decoder, joiner, tokens.txt vào assets của bản debug.
2. Build và chạy bản debug trên AVD. Kiểm tra APK có các thư viện native cho hai ABI và bốn file model. Bật chế độ máy bay, tắt Wi-Fi, xác nhận không còn đường mạng trước khi mở app lần đầu sau khi cài bản PoC. APK debug phải suy luận ngay từ assets đã đóng gói.
3. Mở **SpendNote · Thu WAV → Nhận dạng offline 6 WAV**. Màn hình chạy hai lượt trên cùng engine. Chỉ mẫu số 1 lượt 1 là lần decode đầu của engine này. Độ trễ decode đo từ khi tạo stream tới lúc lấy kết quả, không gồm đọc WAV hay thời gian ghi âm. Thời gian khởi tạo recognizer ghi riêng.
4. Quay về màn thu, đọc thử một câu và đợi hết tám giây. App tự mở kết quả, lưu thêm `stopToTextMs` từ lúc đã nhận đủ âm thanh tới khi xử lý xong văn bản. Phép đo mic này bao gồm cả ghi WAV, chuyển màn hình và khởi tạo recognizer mới.
5. Lấy các file `s12-wav-*.json` và `s12-mic-*.json` qua Device Explorer tại `/sdcard/Android/data/vn.edu.hust.spendnote/files/`. Đối chiếu từng bản chép lời với WAV và chú ý giá trị tiền, đơn vị, số khoản. Ghi cấu hình AVD, lần đo, tải model, decode đầu, các lượt sau và một ví dụ lỗi khi có kết quả.

## Kết quả

### Sáu bản thu S1.1, ngày 26/11/2026

Chạy bản Gradle debug (93.835.725 byte) trên Pixel_7, Android API 37 x86_64, CPU, hai luồng. Trước lần mở màn nhận dạng đầu tiên sau cập nhật APK, AVD đã bật chế độ máy bay, tắt Wi-Fi, hệ thống báo không có mạng mặc định. APK chỉ xin RECORD_AUDIO. Log thiết bị xác nhận đã nạp JNI x86_64. APK cũng chứa JNI arm64-v8a, chưa thử trên máy ARM thật. [Kết quả JSON gốc](evidence/s1.2/s12-wav-1795694574278.json)

| Câu | Nội dung nhận được (bỏ khoảng trắng đầu dòng khi trình bày) | Lượt 1 | Lượt 2 |
|---|---|---:|---:|
| 1 | ĂN PHỞ BỐN MƯƠI LĂM NGHÌN | 830 ms | 504 ms |
| 2 | MUA HAI LY TRÀ SỮA BẢY MƯƠI NGHÌN | 799 ms | 509 ms |
| 3 | ĐỔ XĂNG A CHÍN LĂM SÁU MƯƠI NGÀN | 608 ms | 469 ms |
| 4 | HÔM QUA MUA SÁCH MỘT TRĂM HAI MƯƠI NGHÌN | 625 ms | 487 ms |
| 5 | SÁNG ĂN PHỞ BỐN MƯƠI LĂM NGHÌN ĐỔ SANG SÁU MƯƠI NGHÌN | 825 ms | 500 ms |
| 6 | HÔM KIA TRẢ TIỀN NHÀ MỘT CỦ | 805 ms | 479 ms |

Đối chiếu với sáu câu nhắc trên màn thu sau khi bỏ khác biệt hoa/thường, dấu câu và khoảng trắng: 5/6 câu khớp toàn bộ ở cả hai lượt. Cả bảy cụm tiền trong sáu câu đều hiện đúng bằng chữ. Câu 5 nghe “xăng” thành “sang”, có thể ảnh hưởng gợi ý danh mục Di chuyển. Màn xem lại cần cho sửa mô tả. Phép thử này đánh giá STT trên sáu bản của một người, parser và classifier chưa tham gia.

**Độ trễ.** Khởi tạo recognizer lần đầu mất 15.675 ms. Lần decode đầu mất 830 ms. Lượt thứ hai dùng lại recognizer, trung bình 491 ms mỗi WAV dài 8 giây (469–509 ms). Mục tiêu decode dưới 2 giây đạt trên bộ thử; thời gian khởi tạo cần cải thiện cho trải nghiệm lần đầu. Ở S3.1 nên thử nạp model khi mở tính năng và dùng lại cho các lượt ghi tiếp theo. Giữ Zipformer này làm ứng viên cho Sprint 3 vì đã chạy offline và giữ đúng cụm tiền trên bộ PoC.

### Thu micro trực tiếp, ngày 26/11/2026

Người dùng đọc “Ăn phở bốn mươi lăm nghìn” trên Pixel_7 khi AVD đang bật chế độ máy bay. Model trả về **ĂN PHỞ BỐN MƯƠI LĂM NGHÌN**, khớp câu nhắc sau khi chuẩn hóa hoa/thường và dấu câu. Lần thử này khởi tạo recognizer mới trong 9.971 ms, giải mã trong 694 ms. Tổng từ lúc dừng thu đến khi xử lý xong văn bản là **11.687 ms**, bao gồm cả khâu ghi/đọc WAV và chuyển màn hình. Đây là một lượt đo trực tiếp. [JSON từ lần thu mic](evidence/s1.2/s12-mic-1795695109703.json)

**Quyết định S1.2.** Chọn Sherpa-ONNX 1.12.35 và Zipformer vi 30M int8 cho bước tích hợp. Ở S3.1, nạp recognizer trước khi người dùng dừng nói, dùng lại qua nhiều bản ghi và đo lại chính chỉ số từ dừng thu đến có chữ.

## S3.1 — Giọng nói ở Trang chủ

Từ Trang chủ của phiên đã đăng nhập, chọn **Ghi bằng mic**, cấp quyền và nói khi thấy **Đang thu**. Bấm **Dừng thu** hoặc đợi app tự dừng sau tối đa 15 giây. **Nạp WAV mẫu** mở sáu bản S1.1 để chọn và chạy cùng bộ nhận dạng. Bản chép lời nằm trong bộ nhớ của phiên. Người dùng có thể hủy hoặc chuyển sang **Nhập tay** trong khi nạp model, thu hay giải mã. Parser, classifier và bước duyệt các khoản chi thuộc S3.2–S3.4.

Debug và Release đều cần AAR và model đã chuẩn bị bằng `python tools/prepare_stt.py` từ hai gói có checksum ở mục **Chuẩn bị PoC**. APK đóng gói model, JNI và các WAV mẫu. `AudioRecord` thu PCM16 mono 16 kHz vào RAM. Luồng nền dùng lại recognizer trong cùng phiên, tạo stream mới cho từng câu và giải phóng mic sau mỗi lượt. Chuyển sang phiên khác giải phóng recognizer cũ. [Mã thu và suy luận](../app/src/main/java/vn/edu/hust/spendnote/VoiceInput.kt)

**Chạy lại trên Windows.** Cần AVD đã khởi động, Android SDK có Emulator hỗ trợ gRPC `injectAudio`, model cục bộ như trên và `npm ci` tại gốc repo. Ví dụ cho Pixel_7:

```powershell
$env:ANDROID_HOME = 'D:\Android\Sdk'
$env:ANDROID_SERIAL = 'emulator-5554'
.\gradlew.bat -PlocalAuthTest=true :app:installDebug :app:installDebugAndroidTest
npm.cmd run test:voice
```

Bộ thử tạo phiên Email/Password trên Auth Emulator trong package `vn.edu.hust.spendnote.authtest`, bật chế độ máy bay, tắt Wi-Fi và kiểm tra Android đã mất mạng mặc định. Đường WAV đọc asset trực tiếp. Ở đường mic, host phát lại bản S1.1 “Ăn phở bốn mươi lăm nghìn” vào micro ảo của emulator, app vẫn thu bằng `AudioRecord`. Script khôi phục kết nối và chế độ micro của AVD khi kết thúc. Các WAV giữ riêng ở S1.4 vẫn dành cho S3.5. [Kịch bản host](../tools/check_s31_voice.cjs) · [Kiểm thử Android](../app/src/androidTest/java/vn/edu/hust/spendnote/VoiceFlowTest.kt)

### Số đo ngày 27/11/2026

Đã build Debug (102.791.221 byte) và Release (99.485.727 byte), kiểm tra bốn file model và sáu WAV trong từng APK khớp từng byte với đầu vào, cùng JNI cho x86_64 và arm64-v8a. Cả tám ca hồi quy Android của S2.2–S2.4 đạt trên package thử nghiệm.

Pixel_7 API 37 x86_64, bản thử Android 0.5-dev, CPU hai luồng. Mỗi dòng là một lượt. Tải model được đo khi tạo recognizer. Giải mã được đo từ lúc tạo stream đến lúc lấy chữ. Độ trễ mic bắt đầu khi người dùng bấm Dừng hoặc bộ thu chạm giới hạn và kết thúc khi kết quả được đưa về luồng giao diện.

| Đầu vào | Tải model | Số mẫu PCM | Giải mã | Dừng thu → có chữ |
|---|---:|---:|---:|---:|
| WAV phở/xăng 8 giây | 9.608 ms | 128.000 | 425 ms | — |
| WAV phở 8 giây, cùng recognizer | Dùng lại | 128.000 | 1.067 ms | — |
| Mic ảo, bấm Dừng | 9.955 ms trước khi thu | 143.360 | 862 ms | **1.148 ms** |
| Mic ảo, tự dừng | Dùng lại | 239.616 | 1.453 ms | **1.533 ms** |

Cả hai lượt mic trả về “ĂN PHỞ BỐN MƯƠI LĂM NGHÌN”. Lượt tự dừng có 14,976 giây PCM, đồng hồ của vòng thu ghi 15,013 giây. So với lượt PoC S1.2 mất 11,687 giây từ dừng đến có chữ, S3.1 đã đưa bước nạp model lên trước khi thu. Đầu vào và cách thu của hai phép thử khác nhau. Máy ARM thật và độ trễ trên nhiều người nói sẽ được đo ở các bước đánh giá tiếp theo.

Từ chối quyền trong hộp thoại Android vẫn mở được form nhập tay và nhận dạng WAV. Sau khi cấp quyền qua hộp thoại, app thu được mic. Im lặng cho thông báo thử lại, chuyển sang nhập tay hoặc đưa app xuống nền hủy lượt thu. WAV phở/xăng vẫn có lỗi “đổ sang” đã ghi ở S1.2. [Kết quả gốc](evidence/s3.1/results.json) · [Bản chép lời trên AVD](evidence/s3.1/transcript.png)

## S3.2–S3.5 — Đánh giá trước khi người dùng sửa

| Thành phần | Tập đánh giá | Kết quả |
|---|---|---|
| Classifier TFLite | 128 mô tả test, các nhóm tình huống tách khỏi train và validation | `LinearSVC` + chuẩn hóa L2 (`C = 0,5`) đạt Macro-F1 **0,852** (vượt mục tiêu ≥ 0,85), cao hơn baseline từ khóa **0,772**. Android khớp Python trên 10/10 câu đối chiếu. [Ma trận nhầm lẫn](evidence/s3.2/classifier.json) |
| Parser Kotlin | 25 câu chuẩn (ngày tham chiếu 01/03/2026) + 5 biến thể khẩu ngữ | Đúng 25/25 câu chuẩn và 5/5 biến thể thực tế (`550.000đ`, `một triệu rưỡi`, `2,5 triệu`, `năm chục nghìn`, `hai chục k`). Trường tiền hoặc ngày thiếu căn cứ được để trống để người dùng xác nhận. |
| STT → thẻ | 8 WAV giọng người giữ riêng, chạy trên AVD x86_64 API 30 | Đúng 8/8 về số khoản, tiền và danh mục theo thứ tự trước khi chỉnh. H08 cho hai khoản 300.000 và 20.000 đ. [Đầu ra từng tầng](evidence/s3.5/holdout.json) |

H05 chép “đo mắt” thành “đo mất”. H08 chép “mừng tân gia” thành “mừng tân ra” và “bánh giò” thành “bánh dò”. Đây là lỗi STT ở mô tả. Chạy parser và classifier trên cả bản chép của model lẫn câu tham chiếu đều cho đúng tiền và danh mục trong hai trường hợp này. Tám WAV không tham gia train hay chọn C. Câu nhắc trong manifest đã được xem khi khảo sát repo, và classifier có đặc trưng từ khóa do người triển khai biên soạn. Vì vậy kết quả trên tám bản thu chưa ước lượng được độ chính xác cho người nói mới hoặc câu chưa từng thấy.

Trên tám WAV, giải mã mất 736–1.015 ms/câu. Parser và classifier mất 280 ms ở câu đầu và 4–14 ms/câu ở bảy câu tiếp theo, với một recognizer và một interpreter trong lượt đo. Kết quả này đo đường xử lý trong phép đánh giá, chưa gồm thời gian vẽ màn hình.

Chi tiết thiết kế tầng xử lý ngữ nghĩa (phân định use case chính, trường hợp mơ hồ đánh dấu xác nhận và phạm vi ngoài v1.0) được trình bày riêng tại [docs/SEMANTIC_PIPELINE.md](SEMANTIC_PIPELINE.md).

## S4.4 — Đánh giá bản Release `v1.0` sau tối ưu R8

Ngày đo: 27/11/2026 trên AVD `Pixel_7` API 37 `x86_64` (4 GB RAM, WHPX). Bản Release bật `isMinifyEnabled = true` và `isShrinkResources = true` kèm quy tắc keep trong [proguard-rules.pro](../app/proguard-rules.pro) cho Sherpa-ONNX JNI, TensorFlow Lite JNI, `EveningReminderWorker` và `WorkDatabase_Impl`.

- **Kích thước gói cài đặt**: `SpendNote-AI-v1.0.apk` đạt **56.806.824 byte** (~54,17 MB, giảm 5,21 MB so với `v0.5`), đóng gói đủ hai ABI `arm64-v8a` và `x86_64`, chữ ký v2 hợp lệ.
- **Khởi chạy và bộ nhớ**: khởi chạy nguội **3.289 ms**, **0 crash / 0 ANR**, RAM nhàn rỗi **69,1 MB**, RAM đỉnh khi suy luận STT + TFLite **272,0 MB** Total PSS.
- **Hiệu năng & độ chính xác AI trên 8 WAV giữ riêng**: **8/8** đúng số khoản, tiền và danh mục trước khi sửa; giải mã STT trung bình **229,8 ms** (178–371 ms); Parser + Classifier lượt đầu **96 ms** và 7 lượt sau **3–14 ms**.
- **Giới hạn phép đo**: Các số liệu trên đo trên AVD `x86_64`; phần đo trên điện thoại Android `arm64-v8a` vật lý được tách cột riêng tại [docs/evidence/s4.4/README.md](evidence/s4.4/README.md).
