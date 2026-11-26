# S2.5 — Đồng bộ sổ trên hai thiết bị Android

## APK dùng cho nghiệm thu

Bản Release nội bộ dùng package `vn.edu.hust.spendnote`, versionName `0.1`, versionCode `2`. APK được ký bằng khóa phát triển Android của máy build để có thể cài trực tiếp trên AVD. `apksigner verify --verbose` xác nhận chữ ký v2 và v3. SHA-256 của tệp bàn giao là `8b19be09448ae7df8a8cc1a686fc5d389fbafe19a0a1424d09a1d262ad9261ab`. [Tải APK v0.1](../../../artifacts/SpendNote-AI-v0.1.apk)

## Kết quả trên Firebase cloud, ngày 27/11/2026

Máy A là Pixel_7 API 37 và máy B là SpendNote_B_API30 chạy Android 11. Cả hai là AVD x86_64 trên cùng máy Windows, dùng hai phân vùng dữ liệu riêng và cùng bản APK ở trên. Auth và Firestore dùng project Spark `spendnote-ai-hust-261126`, database Standard tại Singapore.

| Ca | Quan sát |
|---|---|
| A thêm offline và mở lại app | Sau khi dừng tiến trình và mở lại, A vẫn hiện một khoản 45.000 đ có nhãn **Chờ đồng bộ**. B và truy vấn trực tiếp lên cloud đều có 0 khoản. [Ảnh A](a-offline.png) |
| A kết nối lại | B nhận đúng một khoản 45.000 đ. Firestore trả đúng một document UUID v4. Từ lệnh bật mạng trên A tới lần đọc giao diện B xác nhận đủ dữ liệu lần lượt là 4,422 và 3,875 giây trong hai lượt sử dụng hai tài khoản thử độc lập. Khoảng đo bao gồm khôi phục mạng Android và đọc cây giao diện qua ADB. [Ảnh B](b-synced.png) |
| B đăng nhập từ dữ liệu ứng dụng sạch | Sau khi xóa dữ liệu cục bộ của bản cài B, đăng nhập cùng tài khoản tải lại đúng khoản 45.000 đ. |
| B sửa khoản đã đồng bộ | B đổi tiền thành 60.000 đ. A nhận được thay đổi qua listener và cloud giữ nguyên UUID. |
| Hai máy sửa số tiền | A sửa offline thành 70.000 đ. Cloud xác nhận 80.000 đ từ B trước. Khi A nối mạng, cả A, B và Firestore cùng về 70.000 đ trên document ban đầu. |
| A xóa, B gửi bản sửa cũ | B đang offline và sửa thành 90.000 đ. Sau khi A xóa thành công, B lưu cục bộ và kết nối lại. B báo **Khoản S25-cloud đã bị xóa**. Hai màn Lịch sử và truy vấn cloud đều có 0 khoản. [Ảnh sau khi Firestore từ chối](b-deleted.png) |
| Đăng xuất khi còn ghi chờ | Với khoản 45.000 đ trên A, chọn **Hủy chờ** giữ nguyên phiên. Ở lần thử sau, A tạo khoản 12.000 đ offline rồi chọn đăng xuất và chờ. B vẫn trống cho đến khi A có mạng. Sau đó A về màn đăng nhập và B nhận đúng 12.000 đ. |

Cả hai lượt hoàn thành đủ chín bước kiểm tra. Ở lượt đầu, Firebase yêu cầu đăng nhập gần đây khi xóa tài khoản. Đã đối chiếu sổ trống, xác minh đúng UID thử bằng thời điểm tạo và email, rồi xóa tài khoản qua API quản lý. Ở lượt thứ hai, kịch bản đăng nhập lại trước bước dọn, xóa document và tài khoản thử thành công, rồi kết thúc với mã 0. [Lượt một](results.json) · [Lượt hai](results-repeat.json)

## Chạy lại trên Windows

Chuẩn bị hai AVD có Internet, A ở màn đăng nhập và B là AVD dành riêng cho thử nghiệm với bộ nhớ ứng dụng mới. Từ thư mục gốc, sau khi có `app/google-services.json` của project `spendnote-ai-hust-261126`, chạy lệnh dưới đây bằng Python 3.11 trở lên. Thay đường dẫn ADB và serial theo kết quả `adb devices -l`.

```powershell
python tools/check_s25_cloud.py --adb D:\Android\Sdk\platform-tools\adb.exe --a emulator-5554 --b emulator-5556 --output app/build/s25-rerun
```

Kịch bản cài cùng APK trên hai máy, kiểm tra hash của từng bản cài và đăng nhập cùng một tài khoản Email/Password mới. Các thao tác thêm, sửa, xóa và đăng xuất đi qua giao diện Android. Script ngắt Wi-Fi và dữ liệu di động trên từng AVD, kiểm tra mạng mặc định của Android và đối chiếu document qua Firestore REST bằng quyền của chính tài khoản thử. Ở bước đăng nhập trên máy sạch, script xóa dữ liệu của bản cài B do lượt chạy đó tạo.

Sau lượt chạy, script khôi phục trạng thái mạng và thời gian tắt màn hình, xóa document cùng tài khoản thử trên cloud và gỡ bản cài tạm trên B. Thư mục output chứa kết quả và ảnh màn hình. [Mã kịch bản](../../../tools/check_s25_cloud.py)
