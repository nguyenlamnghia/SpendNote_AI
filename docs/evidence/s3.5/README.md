# Nghiệm thu APK v0.5

Bản Release được ký bằng khóa phát triển Android để cài thử. APK chứa model STT, classifier TFLite, từ vựng và tám nhãn. Bộ WAV giữ riêng chỉ nằm trong APK kiểm thử. [APK v0.5](../../../artifacts/SpendNote-AI-v0.5.apk)

APK có versionName 0.5, versionCode 3, kích thước 62.017.230 byte, chữ ký v2/v3. SHA-256 là `ecb505c9ae6a5ad76652b0acee8c8e41e70d45e90d01ff5825f735ac9420db28`.

## Đánh giá trước khi sửa

Trên AVD Android 11 x86_64 ở chế độ máy bay, chạy `HoldoutTest.scoreUneditedCards` bằng AndroidJUnitRunner với bản `-PlocalAuthTest=true`. Bộ thử đọc WAV từ test assets, gọi cùng recognizer, parser và interpreter dùng trong app rồi so từng thẻ theo thứ tự với manifest. Kết quả 8/8 bản đúng số khoản, tiền và danh mục. Các lỗi chép từ ở h05 và h08 vẫn hiển thị trong bản chép gốc. [Từng dự đoán và thời gian](holdout.json) · [Phạm vi của số đo](../../AI_REPORT.md)

## Kết quả trên Firebase cloud ngày 27/11/2026

Hai AVD API 30 x86_64 cài cùng APK đã xác minh SHA-256. Máy A thu bản ghi phở/xăng qua AudioRecord khi ngắt mạng. STT chép “đổ sang”, nên thẻ thứ hai được gợi ý Khác. Người dùng có thể thấy câu gốc, sửa mô tả và chọn Di chuyển trước khi bấm Lưu tất cả. Trong lượt tự động, thẻ phở giữ nguyên 45.000 đ và thẻ xăng giữ nguyên 60.000 đ. [Ảnh màn duyệt](cloud/review.png)

Trước lúc nối mạng, tổng trên A là 105.000 đ, B và Firestore đều có 0 khoản. Sau khi nối mạng, hai máy cùng hiển thị “phở”, “Xang” theo UUID tăng dần. Hai document có cùng `createdAt`, nguồn `voice` và đúng bảy trường của schema. Tài khoản và dữ liệu dùng cho lượt thử đã được xóa. [Kết quả gốc](cloud/results.json) · [Lịch sử trên B](cloud/synced-b.png)

## Lặp demo hai máy

Cần hai AVD có Internet. A có dịch vụ gRPC loopback xác thực để nhận âm thanh và đang ở màn đăng nhập. B là AVD thử nghiệm chưa cài package chính. Script sử dụng một tài khoản Firebase Email/Password tạm trong project SpendNote, ngắt mạng A, phát WAV S1.1 câu phở/xăng qua micro ảo, mở màn duyệt và sửa thẻ xăng. Sau khi xác nhận, script đối chiếu số tiền và thứ tự trên A, B cùng document trên Firestore, rồi khôi phục các thiết lập và dọn dữ liệu thử.

```powershell
python tools/check_s35_cloud.py --adb D:\Android\Sdk\platform-tools\adb.exe --a emulator-5558 --b emulator-5556 --output app/build/s35-rerun
```
