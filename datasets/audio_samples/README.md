# Thu bộ WAV cho S1.1

Sáu câu của bộ PoC nằm trong màn **SpendNote · Thu WAV** của bản debug. Mỗi lần thu tạo một file WAV PCM 16-bit, mono, 16.000 Hz, dài 8 giây. Tên file chứa số câu và thời điểm thu. Bộ đánh giá giữ riêng ở S1.4 dùng các bản ghi khác.

1. Mở thư mục project SpendNote_AI bằng Android Studio. Trong Device Manager, dùng AVD Pixel 7 x86_64, RAM 4096 MB, API 33/34 theo thiết kế khi đã cài image. AVD API 37 x86_64 có sẵn cũng dùng được để kiểm tra bước đầu.
2. Khởi động AVD. Trong Extended Controls → Microphone, bật **Virtual microphone uses host audio input**. Kiểm tra Windows đã cho ứng dụng desktop dùng micro.
3. Chạy bản debug trên AVD. Màn chính hiện **SpendNote AI**. Mở danh sách ứng dụng, chọn **SpendNote · Thu WAV**. Chọn câu đầu, cấp quyền micro rồi bấm thu. Đọc câu khi màn hình báo **Đang thu**. Thu lần lượt sáu câu, ở lại màn hình cho tới khi tên file xuất hiện.
4. Trong Android Studio Device Explorer, mở `/sdcard/Android/data/vn.edu.hust.spendnote/files/poc_wav/` và lưu các file vào thư mục chứa README này. Hoặc chạy từ PowerShell ở thư mục project với một AVD đang kết nối:

   ```powershell
   & D:\Android\Sdk\platform-tools\adb.exe pull /sdcard/Android/data/vn.edu.hust.spendnote/files/poc_wav/. datasets/audio_samples/
   ```

5. Nghe lại và giữ một bản rõ cho mỗi câu. Ghi vào PROGRESS.md tên AVD, API/ABI, số file nghe rõ và câu nào phải thu lại. Mức tín hiệu chỉ giúp phát hiện bản gần như im lặng. Nghe thấy đúng lời mình vừa đọc mới xác nhận được mic thật đã vào AVD.
