# Bằng chứng rà soát khả năng tiếp cận S4.3

Ngày kiểm tra: 27/11/2026 · AVD `emulator-5554` (Pixel_7 API 37 x86_64) · `npm.cmd run test:a11y`.

## 1. Các điểm phát hiện và đã khắc phục

| Hạng mục | Trước khi sửa | Sau khi sửa |
|---|---|---|
| Vùng chạm (`≥ 48dp`) | Dòng `expense_item` chỉ có `paddingVertical="10dp"`; `LinkButton` chưa đặt `minWidth="48dp"`; `Spinner` danh mục cố định `height="48dp"` dễ cắt chữ khi phóng to font | Thêm `minHeight="48dp"` cho `expense_item`, `minWidth="48dp"` cho `LinkButton`, đổi `edit_category` sang `wrap_content` + `minHeight="48dp"`. |
| Nhãn mic & điều khiển giọng nói | Nút mic chỉ có văn bản ngắn *Ghi bằng mic* / *Dừng thu*, thiếu mô tả ngữ cảnh | Gán `contentDescription` động theo trạng thái: *Ghi khoản chi bằng giọng nói, tối đa 15 giây*, *Đang thu âm, chạm để dừng và nhận dạng*, *Đang xử lý giọng nói*; bổ sung mô tả cho `sample_wav` và `cancel_voice`. |
| Thẻ duyệt bản nháp | Các thẻ cùng dùng nhãn *Sửa* / *Bỏ khoản* trùng nhau khi duyệt bằng TalkBack | Gán nhãn phân biệt theo thứ tự và tên khoản: *Sửa khoản 1: …*, *Bỏ khoản 1: …*. |
| Nội dung biểu đồ bằng chữ | Thanh tiến độ ngân sách và thanh phần trăm danh mục chỉ là hình ảnh | Thêm tóm tắt bằng chữ `stats_chart_summary` (*Tổng N khoản thuộc M danh mục; chi nhiều nhất là …*), gom mỗi dòng danh mục thành một khối focusable có `contentDescription` đầy đủ (*Danh mục …, số tiền, chiếm X% tổng chi tháng, gồm Y khoản*), ẩn `ProgressBar` trang trí khỏi TalkBack, và gán `contentDescription` cho `budget_progress`. |
| Bộ lọc, tiêu đề & tương phản | Hai `Spinner` lọc lịch sử thiếu `contentDescription`; tiêu đề màn hình chưa đặt `accessibilityHeading`; nhãn phụ dùng màu xám mặc định | Thêm `contentDescription` cho bộ lọc tháng/danh mục và nút chuyển tháng; đặt `ViewCompat.setAccessibilityHeading(..., true)` cho các tiêu đề; dùng `@color/ink_muted` (`#3A5751`) đạt tương phản cao. |

## 2. Kết quả kiểm thử tự động & luồng TalkBack (`AccessibilityAuditTest`)

- **Quét 6 màn hình** (Trang chủ, Lịch sử, Thống kê, Tài khoản, Form nhập tay, Xem lại bản nháp): **0 lỗi vùng chạm `< 48dp`**, **0 lỗi thiếu nhãn đọc được**.
- **Luồng TalkBack đầu cuối**: dùng `AccessibilityNodeInfo.ACTION_CLICK` điều hướng giữa các tab, chạy mẫu WAV phở/xăng, xác minh 2 thẻ có nhãn *Sửa khoản 1* và *Sửa khoản 2* riêng biệt, kích hoạt *Lưu tất cả* qua `ACTION_CLICK` và xác nhận tổng hôm nay tăng từ `140.000 đ` lên `245.000 đ`.
- Ảnh màn Thống kê kèm tóm tắt biểu đồ bằng chữ: [s43-stats-a11y.png](s43-stats-a11y.png).
