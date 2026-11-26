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

Chưa có số đo trên thiết bị cho S1.2. Cần ghi kết quả thực tế trước khi chọn engine cho Sprint 3.
