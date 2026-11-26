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
