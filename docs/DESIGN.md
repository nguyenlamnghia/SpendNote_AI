# SpendNote AI — Quyết định thiết kế v1.0

Các quyết định dưới đây dùng để triển khai và kiểm thử. Sơ đồ tổng thể và UC1–UC7 nằm trong [ROADMAP.md](ROADMAP.md). S1.3 đối chiếu luồng ghi âm và xem lại với kết quả PoC. Bản nháp Rules ở cuối tài liệu được thử trên Emulator Suite tại S2.1.

## Nhắc ghi chi tiêu cuối ngày

Trong màn Tài khoản, người dùng có thể bật **Nhắc ghi chi tiêu buổi tối** trên thiết bị này. Mặc định tắt. App xin quyền thông báo trên Android 13+ khi bật, tạo notification channel và đăng ký một tác vụ định kỳ duy nhất bằng WorkManager. Đặt độ trễ lần đầu tới mốc 21h kế tiếp theo giờ địa phương, rồi dùng `PeriodicWorkRequest` chu kỳ 24 giờ. Android quyết định thời điểm thực thi nên thông báo có thể đến muộn. Thông báo chỉ nhắc mở sổ, chạy được offline. Khi tắt hoặc đăng xuất, hủy lịch và thông báo hiện tại. Nếu người dùng từ chối quyền, công tắc ở trạng thái tắt và sổ vẫn hoạt động. [Lập lịch công việc](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) · [Quyền thông báo](https://developer.android.com/develop/ui/views/notifications/notification-permission)

Lưu cờ bật nhắc trong Preferences DataStore của bản cài. Khi hoàn tất đăng xuất, đặt cờ về tắt trước khi chuyển phiên. Khi màn Tài khoản trở lại foreground, đối chiếu cờ với quyền POST_NOTIFICATIONS trên Android 13+, trạng thái cho phép thông báo của app và của kênh nhắc. Nếu hệ thống đã chặn, đặt cờ về tắt và hủy lịch. Cấp quyền trở lại chỉ cho phép người dùng chủ động bật nhắc lần nữa. Worker đọc lại cờ, phiên và cùng các điều kiện ngay trước khi phát. Nếu quyền vừa bị thu hồi, bỏ qua lượt gửi, xử lý cả SecurityException nếu quyền thay đổi giữa lúc kiểm tra và phát. [Preferences DataStore](https://developer.android.com/topic/libraries/architecture/datastore) · [Kiểm tra quyền trước khi phát](https://developer.android.com/develop/ui/views/notifications/notification-permission)

**Kiểm chứng S4.2.** Bật nhiều lần vẫn chỉ có một lịch. Kích hoạt worker bằng công cụ kiểm thử. Bật nhắc rồi thu hồi quyền trong Cài đặt hệ thống, kích hoạt worker trước khi mở lại app: không có thông báo hay crash. Quay lại màn Tài khoản thấy công tắc tắt. Đăng xuất khi nhắc đang bật rồi đăng nhập tài khoản khác cũng thấy công tắc tắt.

## Danh tính và thứ tự giao dịch

| Thuộc tính | Quyết định |
|---|---|
| Document ID | Android cấp UUID v4 bằng `UUID.randomUUID()` một lần cho mỗi thẻ nháp, kể cả khi hai thẻ có nội dung giống nhau. Giữ ID qua xoay màn hình, lần lưu và retry của cùng thao tác. Ghi vào đường dẫn cố định `users/{uid}/transactions/{id}`. [Android UUID](https://developer.android.com/reference/java/util/UUID) |
| `expenseDate` | Ngày phát sinh khoản chi do người dùng xác nhận, ví dụ 2026-11-25. Sửa ngày có thể chuyển khoản sang nhóm ngày khác. |
| `createdAt` | Timestamp theo đồng hồ thiết bị tại lần xác nhận tạo đầu tiên, lưu cùng ID để dùng lại khi retry và hiển thị ngay lúc offline. Rules yêu cầu kiểu timestamp và giữ nguyên giá trị khi cập nhật. Đồng hồ hai máy có thể lệch. |
| `updatedAt` | Server timestamp khi tạo hoặc sửa thành công, dùng để theo dõi cập nhật. |

Lịch sử nhóm theo `expenseDate` giảm dần. Trong nhóm, sắp theo `createdAt` giảm dần rồi theo ID khi trùng timestamp. Sửa mô tả giữ nguyên vị trí dòng. **Idempotency khi tạo khoản** ở đây nghĩa là chạm lưu lặp hoặc SDK gửi lại cùng thao tác vẫn chỉ tác động tới một đường dẫn cho mỗi thẻ. Khi batch đã vào hàng đợi, giao việc gửi lại cho SDK. Phép thử là số document và tổng tiền sau đồng bộ. [Batched writes](https://firebase.google.com/docs/firestore/manage-data/transactions)

Màn xem lại giữ thứ tự người dùng nói. Khi lưu cả nhóm, lấy một `createdAt` chung cho các thẻ. Trong lịch sử, các khoản cùng ngày và cùng thời điểm tạo được xếp theo UUID tăng dần trên cả hai máy. Vị trí lúc đọc lại có thể khác vị trí thẻ trong bản nháp. Cách này giữ đúng ý nghĩa của thời điểm tạo và đủ cho nhu cầu tra cứu v1.0.

## Đổi tài khoản trên thiết bị


Khi bắt đầu đăng xuất, khóa ghi mới và gọi `waitForPendingWrites()` trong phiên hiện tại. Nếu đang offline và còn ghi chờ, cho phép hủy chờ để trở lại sổ. Chỉ hoàn tất đăng xuất sau khi các lượt ghi đã được xử lý, báo riêng lượt bị từ chối. Gỡ listener, hủy nhắc, xóa bản nháp và state UI của phiên cũ trước khi hiển thị sổ của uid mới. UC7 kiểm tra cả lịch sử lẫn tổng tiền sau khi đổi tài khoản. [FirebaseFirestore Android](https://firebase.google.com/docs/reference/android/com/google/firebase/firestore/FirebaseFirestore)

**Giới hạn trên máy dùng chung.** Dữ liệu đệm của phiên trước có thể còn trong vùng lưu trữ riêng của ứng dụng sau đăng xuất. Phạm vi v1.0 là cách ly dữ liệu qua giao diện và kiểm tra quyền trên server. Firebase mô tả `clearPersistence()` chủ yếu dành cho kiểm thử và không bảo đảm dữ liệu trên đĩa không thể phục hồi. Việc xóa cache mỗi lần đăng xuất cũng có thể làm mất các thay đổi chưa gửi. [Tài liệu về clearPersistence](https://firebase.google.com/docs/reference/android/com/google/firebase/firestore/FirebaseFirestore#clearPersistence())

## Parser tiếng Việt trong v1.0

Ưu tiên cụm số gắn với đơn vị tiền như “k”, “nghìn”, “ngàn”, “triệu”, “củ”, “đ”, “đồng”. Giữ số lượng, giờ và mã sản phẩm trong ngữ cảnh. Nếu không xác định được số tiền hoặc gặp cách nói ngày ngoài phạm vi, đánh dấu trường tương ứng để người dùng xác nhận trên bản nháp. Với “hôm qua” và “hôm kia”, lấy ngày địa phương tại lúc tạo bản nháp, lùi một hoặc hai **ngày lịch**. Giữ mốc đó dù người dùng lưu hoặc đồng bộ sau nửa đêm.

| Câu đưa vào bộ 25 ca của S1.4 | Đáp án cần đạt ở S3.3 |
|---|---|
| “Mua 2 ly trà sữa 70k” | Một khoản 70.000 đ. |
| “Ăn cơm trưa lúc 12 giờ hết 40 nghìn” | Một khoản 40.000 đ. |
| “Đổ xăng A95 60 nghìn” | Một khoản 60.000 đ. |
| “Cà phê hai mươi lăm” | Người dùng xác nhận đơn vị và số tiền trước khi lưu. |
| “Hôm qua mua sách 120k” | Với ngày tham chiếu 01/03/2026 ở Việt Nam, một khoản 120.000 đ ngày 28/02/2026. |
| “Hôm kia ăn lẩu 250 nghìn” | Cùng ngày tham chiếu, một khoản 250.000 đ ngày 27/02/2026. |
| “Hôm qua ăn phở 45k, uống cà phê 30k” | Cả hai khoản mang ngày 28/02/2026. |
| “Hôm qua ăn phở 45k, hôm nay uống cà phê 30k” | Phở ngày 28/02, cà phê ngày 01/03/2026. |

Đọc các vế từ trái sang phải. Ngày đang áp dụng bắt đầu từ ngày tạo bản nháp. Mốc “hôm nay”, “hôm qua” hoặc “hôm kia” ở đầu một vế cập nhật ngày cho khoản đó và các vế tiếp theo. Nếu cách diễn đạt khiến phạm vi ngày mơ hồ, đánh dấu ngày cần xác nhận. Người dùng có thể sửa riêng từng thẻ.

## Màn hình và điều hướng

```mermaid
flowchart TD
    Start{"Có phiên đăng nhập?"} -->|Chưa| Auth["Đăng nhập"]
    Start -->|Có| Tabs["Sổ cá nhân · bốn tab"]
    Auth -->|Thành công| Tabs
    Tabs --- Home["Trang chủ"]
    Tabs --- History["Lịch sử"]
    Tabs --- Stats["Thống kê"]
    Tabs --- Account["Tài khoản"]
    Home -->|Nói hoặc nhập tay| Draft["Xem lại bản nháp"]
    Draft -->|Lưu hoặc hủy| Home
    Account -->|Đăng xuất hoàn tất| Auth
```

| Màn | Thành phần và hành vi |
|---|---|
| Đăng nhập | Email, mật khẩu, đăng ký và quên mật khẩu. Khóa nút gửi khi yêu cầu đang chạy. Sai thông tin hoặc mất mạng thì giữ form và hiện lý do có thể xử lý. Khi đổi phiên, xóa ngăn xếp điều hướng của sổ cũ. |
| Trang chủ | Tổng hôm nay, các khoản gần nhất, nút mic và nhập tay. Khi ghi âm hiện nút dừng. Khi suy luận hiện trạng thái xử lý. Kết quả rỗng hoặc từ chối mic cho phép thử lại hay nhập tay. |
| Xem lại bản nháp | Hiện câu gốc nếu nhập giọng nói và các thẻ theo thứ tự phát hiện. Sửa/bỏ từng thẻ. Cho lưu khi còn ít nhất một thẻ và các trường hợp lệ. Sau khi batch vào hàng đợi cục bộ, về Trang chủ để thấy khoản chờ gửi. Hủy bỏ các thẻ nháp. |
| Lịch sử | Danh sách nhóm theo ngày, tìm mô tả và lọc tháng/danh mục. Chạm dòng mở form sửa hoặc xác nhận xóa. Xóa bộ lọc nếu truy vấn không có kết quả. |
| Thống kê | Bộ chọn tháng, tổng, phân bổ danh mục và ngân sách. Tháng trống hiện tổng 0 khi dữ liệu đã xác nhận đầy đủ. Có thể đặt ngân sách từ màn này. |
| Tài khoản | Email phiên hiện tại, trạng thái đồng bộ, công tắc nhắc và đăng xuất. Khi còn ghi chờ, cho phép hủy chờ để dùng tiếp sổ. |

Trang chủ, Lịch sử và Thống kê hiển thị đang tải cho tới snapshot đầu. Nếu snapshot đến từ cache, hiển thị “Dữ liệu trên máy”; cache trống khi offline hiện “Chưa có dữ liệu trên máy”. Snapshot đã xác nhận từ server mới đủ căn cứ kết luận sổ trống. Khoản có ghi chờ mang nhãn “Chờ đồng bộ”. Nếu server từ chối, báo lỗi thao tác và phản ánh dữ liệu đã hoàn nguyên vào danh sách và tổng tiền.

## ID dùng chung và ví dụ document

| categoryId | Nhãn | categoryId | Nhãn |
|---|---|---|---|
| food | Ăn uống | transport | Di chuyển |
| shopping | Mua sắm | education | Học tập |
| health | Sức khỏe | entertainment | Giải trí |
| housing | Nhà ở | other | Khác |

Kotlin, dataset Python và Rules cùng dùng các ID này. Khi xuất model, lưu thứ tự lớp trong labels.txt để Android ánh xạ đúng chỉ số đầu ra. `inputSource` nhận `voice` hoặc `manual` trong v1.0. Tên `ocr` dành cho E1 và chỉ mở trong Rules khi triển khai tính năng đó.

Ví dụ giao dịch tại `users/{uid}/transactions/5bef2cab-2634-4a94-bd4f-e43e333ee117` và ngân sách tại `users/{uid}/budgets/2026-11`. Hai mẫu JSON biểu diễn timestamp bằng ISO 8601 cho dễ đọc. Khi ghi bằng SDK, `createdAt` dùng Timestamp từ thiết bị và `updatedAt` dùng `FieldValue.serverTimestamp()`. Riêng `expenseDate` là chuỗi ngày địa phương.

```json
{
  "amountVnd": 45000,
  "description": "Ăn phở",
  "categoryId": "food",
  "expenseDate": "2026-11-26",
  "inputSource": "voice",
  "createdAt": "2026-11-26T01:20:00Z",
  "updatedAt": "2026-11-26T01:22:03Z"
}
```

```json
{
  "limitVnd": 3000000,
  "updatedAt": "2026-11-01T02:00:00Z"
}
```

## Bản nháp Firestore Security Rules cho S2.1

Quyền đọc/xóa phụ thuộc chủ sổ. Khi tạo hoặc sửa, Rules kiểm tra toàn bộ document sau ghi. Riêng khi sửa giao dịch, tập trường thay đổi chỉ gồm tiền, mô tả, danh mục, ngày chi và thời điểm cập nhật. Điều này giữ nguyên nguồn ghi và thời điểm tạo. Dấu thời gian cập nhật phải bằng thời gian server nhận yêu cầu, kể cả với khoản được gửi sau một quãng offline. Android kiểm tra ngày lịch hợp lệ bằng LocalDate; Rules bên dưới kiểm tra định dạng và khoảng tháng/ngày. [Kiểm soát trường thay đổi](https://firebase.google.com/docs/firestore/security/rules-fields) · [request.time](https://firebase.google.com/docs/reference/rules/rules.firestore.Request)

```text
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    function owner(uid) {
      return request.auth != null && request.auth.uid == uid;
    }

    function validTransaction(d) {
      let fields = ['amountVnd', 'description', 'categoryId', 'expenseDate',
                    'inputSource', 'createdAt', 'updatedAt'];
      return d.keys().hasAll(fields) && d.keys().hasOnly(fields)
          && d.amountVnd is int && d.amountVnd > 0
          && d.description is string
          && d.categoryId in ['food', 'transport', 'shopping', 'education',
                              'health', 'entertainment', 'housing', 'other']
          && d.expenseDate is string
          && d.expenseDate.matches('[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])')
          && d.inputSource in ['voice', 'manual']
          && d.createdAt is timestamp && d.updatedAt == request.time;
    }

    match /users/{uid}/transactions/{id} {
      allow read, delete: if owner(uid);
      allow create: if owner(uid) && validTransaction(request.resource.data);
      allow update: if owner(uid) && validTransaction(request.resource.data)
          && request.resource.data.diff(resource.data).affectedKeys()
              .hasOnly(['amountVnd', 'description', 'categoryId', 'expenseDate', 'updatedAt']);
    }

    match /users/{uid}/budgets/{month} {
      allow read, delete: if owner(uid);
      allow create, update: if owner(uid)
          && month.matches('[0-9]{4}-(0[1-9]|1[0-2])')
          && request.resource.data.keys().hasOnly(['limitVnd', 'updatedAt'])
          && request.resource.data.limitVnd is int && request.resource.data.limitVnd > 0
          && request.resource.data.updatedAt == request.time;
    }
  }
}
```

**Nghiệm thu trên Emulator Suite.** Thử tạo/đọc/sửa/xóa giao dịch và ngân sách của chủ sổ. Kiểm tra khách và tài khoản khác bị từ chối trên cả hai đường dẫn. Thử sửa mô tả kèm server timestamp, đổi createdAt/inputSource, giữ updatedAt cũ, thiếu trường, thêm trường, số tiền âm, nguồn ocr, ngân sách sai tháng và batch có một khoản sai. Chỉ trường hợp sửa hợp lệ được chấp nhận trong nhóm thử sửa này.
