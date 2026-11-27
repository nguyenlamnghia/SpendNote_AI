# Bằng chứng nghiệm thu S4.2 — Nhắc buổi tối & rà soát UC1–UC7

Ngày đo: 27/11/2026 · AVD `emulator-5554` (Pixel_7 API 37 x86_64) · Firebase Auth & Firestore Emulator (`demo-spendnote`).

## 1. Nhắc ghi chi tiêu buổi tối (`npm.cmd run test:reminder`)

| Ca kiểm thử | Trước | Hành động | Sau / Kết quả |
|---|---|---|---|
| Tính độ trễ tới 21:00 địa phương | 20:00, 21:00, 22:30 (`Asia/Ho_Chi_Minh`) | Gọi `EveningReminder.delayUntilNext21Local` | Lần lượt 60 phút, 24 giờ, 22 giờ 30 phút. |
| Từ chối quyền `POST_NOTIFICATIONS` | Công tắc tắt, chưa cấp quyền | Bật công tắc, chọn *Don't allow* trên hộp thoại hệ thống | Công tắc giữ tắt, hiện thông báo cần quyền, DataStore `false`, 0 tác vụ WorkManager, tab Trang chủ hoạt động bình thường. |
| Bật nhắc, lịch duy nhất & chạy worker offline | Đã cấp quyền, công tắc tắt | Bật công tắc, gọi `enable()` lần 2, tắt mạng Firestore và chạy `EveningReminderWorker` | DataStore `true`, đúng 1 `PeriodicWorkRequest` (`ENQUEUED`), worker trả `Success` và phát thông báo `NOTIFICATION_ID = 4201` khi ngoại tuyến. |
| Đăng xuất & đổi tài khoản | Công tắc đang bật, có thông báo đang hiển thị | Đăng xuất và đăng nhập tài khoản B | DataStore đặt về `false`, hủy tác vụ WorkManager (`0` enqueued), xóa thông báo; tài khoản B thấy công tắc tắt. |
| Thu hồi quyền từ Cài đặt hệ thống | Công tắc đang bật, có 1 lịch | `adb shell pm revoke ... POST_NOTIFICATIONS`, chạy worker trước khi mở app, rồi mở lại tab Tài khoản | Worker bỏ qua êm không phát thông báo hay crash; quay lại tab Tài khoản thấy công tắc tự tắt, DataStore `false`, lịch đã hủy. [Ảnh sau khi thu hồi quyền](s42-reminder-revoked.png) |

## 2. Chạy lại toàn bộ hồi quy UC1–UC7 trên bản S4.2

| Bộ kiểm thử | Phạm vi UC | Kết quả |
|---|---|---|
| `npm.cmd test` | Quyền trên server (`firestore.rules`) | **57/57 đạt** |
| `npm.cmd run test:accounts` | UC1 (đăng ký, đặt lại mật khẩu, đăng nhập sạch, mở offline), UC7 | **3/3 đạt** |
| `npm.cmd run test:review` | UC2, UC3 (xem lại bản nháp, sửa/bỏ/hủy, rollback batch, retry) | **1/1 đạt** |
| `npm.cmd run test:manual` | UC4, UC6 (nhập/sửa/xóa offline, mở lại, đồng bộ & sửa đồng thời) | **3/3 đạt** |
| `npm.cmd run test:ledger` | UC4, UC6, UC7 (cache/chờ/đã đồng bộ, xoay màn hình, đổi tài khoản) | **2/2 đạt** |
| `npm.cmd run test:stats` | UC4, UC5 (tìm/lọc lịch sử, thống kê danh mục, ngân sách, vượt ngân sách, tháng trống, đồng bộ peer) | **2/2 đạt** |
| `npm.cmd run test:reminder` | Nhắc cuối ngày (WorkManager 24h, DataStore, quyền thông báo, đăng xuất) | **4/4 đạt** |
| `.\gradlew.bat :app:assembleDebug` | Build APK Debug dùng cấu hình Firebase cloud | **BUILD SUCCESSFUL** |
