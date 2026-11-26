# SpendNote AI — Quyết định thiết kế v1.0

S1.3 chốt thiết kế ngày 26/11/2026 sau PoC nhận dạng giọng nói. Các luồng dưới đây là đặc tả cho Sprint 2–4. Kết quả chạy Android hiện có ở [báo cáo S1.2](AI_REPORT.md), các tình huống UC1–UC7 ở [lộ trình](ROADMAP.md).

## Quyết định từ PoC giọng nói

| Quan sát trên Pixel_7 API 37 x86_64, chế độ máy bay | Quyết định cho luồng ghi chi |
|---|---|
| Nạp recognizer lần đầu mất 15.675 ms. Khi dùng lại recognizer, lượt giải mã thứ hai trung bình 491 ms cho mỗi WAV dài 8 giây. [Hai lượt chạy trên sáu WAV](evidence/s1.2/s12-wav-1795694574278.json) | S3.1 dùng Sherpa-ONNX 1.12.35 với Zipformer vi 30M int8 cục bộ. Khi người dùng chọn mic và đã cấp quyền, nạp model ngoài luồng UI, hiện “Đang chuẩn bị giọng nói” và cho phép chuyển sang nhập tay. Dùng lại recognizer cho các lượt thu tiếp theo trong cùng phiên. |
| Một lượt mic mất 11.687 ms từ dừng thu đến có chữ, gồm 9.971 ms nạp recognizer mới và 694 ms giải mã. [Lượt thu mic](evidence/s1.2/s12-mic-1795695109703.json) | Sau khi dừng, hiện “Đang nhận dạng” và khóa nút thu lặp. Ở S3.1 đo lại từ lúc dừng đến có chữ cho cả lượt đầu và lượt dùng lại model. |
| Cả 7 cụm tiền đúng trên 6 WAV của một người. Câu hai khoản được chép liền, với “đổ xăng” thành “đổ sang”. Parser và classifier thuộc Sprint 3. [Đối chiếu từng câu](AI_REPORT.md) | Parser cần xử lý cả câu thiếu dấu phân cách. Màn xem lại giữ nguyên câu nhận được để đối chiếu với từng thẻ. Người dùng sửa được mô tả “đổ sang”, chọn lại Di chuyển và kiểm tra 60.000 đ trước khi lưu. |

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
    Start -->|Có| Home
    Auth -->|Thành công| Home
    Tabs["Thanh điều hướng sổ"]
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
| Trang chủ | Tổng hôm nay, các khoản gần nhất, nút mic và nhập tay. Luồng mic đi qua xin quyền, chuẩn bị model, thu (hiện nút Dừng), nhận dạng, rồi mở bản nháp khi có chữ. Nếu thiếu quyền, lỗi model hoặc kết quả rỗng, hiện lý do cùng lựa chọn thử lại hoặc nhập tay. Nhập tay mở một thẻ trống ngay. Khi người dùng đã chuyển sang nhập tay, bỏ qua kết quả mic đến muộn. |
| Xem lại bản nháp | Hiện câu nhận được và các thẻ theo thứ tự nói. Sửa tiền, mô tả, ngày, danh mục hoặc bỏ từng thẻ. Xoay màn hình giữ nội dung, thứ tự và UUID. Bật **Lưu tất cả** khi còn thẻ, từng số tiền là số nguyên VND dương, ngày và danh mục hợp lệ, các trường mơ hồ đã được xác nhận. Chạm Lưu khóa nút để tránh gửi lặp. Về Trang chủ khi snapshot cục bộ phản ánh cả nhóm. Hủy hoặc Quay lại bỏ bản nháp và giữ nguyên tổng chi. |
| Lịch sử | Danh sách nhóm theo ngày, tìm mô tả và lọc tháng/danh mục. Chạm dòng mở form sửa hoặc xác nhận xóa. Xóa bộ lọc nếu truy vấn không có kết quả. |
| Thống kê | Bộ chọn tháng, tổng, phân bổ danh mục và ngân sách. Tháng trống hiện tổng 0 khi dữ liệu đã xác nhận đầy đủ. Có thể đặt ngân sách từ màn này. |
| Tài khoản | Email phiên hiện tại, trạng thái đồng bộ, công tắc nhắc và đăng xuất. Khi còn ghi chờ, cho phép hủy chờ để dùng tiếp sổ. |

Trang chủ, Lịch sử và Thống kê hiển thị đang tải cho tới snapshot đầu. Listener nhận cả thay đổi metadata. Nếu `isFromCache` bật, hiển thị “Dữ liệu trên máy”. Cache trống khi offline hiện “Chưa có dữ liệu trên máy”. Chỉ kết luận sổ trống khi snapshot từ server, hết ghi chờ và danh sách rỗng. Khoản có `hasPendingWrites` mang nhãn “Chờ đồng bộ”. [Metadata trên Android](https://firebase.google.com/docs/reference/android/com/google/firebase/firestore/SnapshotMetadata)

### Từ một câu nói trên máy A đến sổ trên máy B

Hai máy đăng nhập cùng uid. Ví dụ sau dùng câu phở/xăng của PoC và số tiền người dùng đã xác nhận. Âm thanh, câu STT và gợi ý trung gian chỉ được xử lý trên A.

```mermaid
sequenceDiagram
    participant A as Trang chủ A
    participant AI as STT, parser và classifier trên A
    participant D as Xem lại trên A
    participant SDK as Repository và SDK trên A
    participant F as Firestore và Rules
    participant B as Sổ trên B
    A->>AI: Âm thanh mono 16 kHz
    AI->>D: Câu STT và hai thẻ gợi ý theo thứ tự nói
    D->>SDK: Lưu hai khoản đã duyệt, 45.000 và 60.000 đ, mỗi khoản một UUID
    SDK-->>A: Snapshot cục bộ, tổng tăng 105.000 đ khi A offline
    SDK->>F: A có mạng, gửi một batch gồm hai document theo uid
    alt Rules chấp nhận cả batch
        F-->>SDK: Xác nhận ghi và trả timestamp server
        SDK-->>A: Snapshot hết ghi chờ
        F-->>B: Listener của B đang online nhận hai khoản, tổng tăng 105.000 đ
    else Một khoản sai Rules
        F-->>SDK: Từ chối cả batch
        SDK-->>A: Hoàn nguyên hai khoản và tổng, báo lỗi để người dùng sửa
        Note over B: Sổ trên B giữ nguyên
    end
```

Nếu B sửa số tiền sau đồng bộ, repository gửi `update` các trường đổi cùng `updatedAt`. Listener trên A nhận giá trị mới và tính lại tổng. Nếu khoản đã bị xóa trước lúc server nhận yêu cầu sửa, báo khoản đã bị xóa. [Ghi theo batch](https://firebase.google.com/docs/firestore/manage-data/transactions) · [Lắng nghe snapshot](https://firebase.google.com/docs/firestore/query-data/listen)

## ID dùng chung và ví dụ document

| categoryId | Nhãn | categoryId | Nhãn |
|---|---|---|---|
| food | Ăn uống | transport | Di chuyển |
| shopping | Mua sắm | education | Học tập |
| health | Sức khỏe | entertainment | Giải trí |
| housing | Nhà ở | other | Khác |

Kotlin, dataset Python và Rules cùng dùng tám ID này. Khi xuất model, ghi các ID vào `labels.txt` theo đúng thứ tự lớp đầu ra. Android tra ID bằng chỉ số lớp rồi mới đổi sang nhãn tiếng Việt.

| `inputSource` | Khi gán cho thẻ |
|---|---|
| `voice` | Thẻ sinh từ câu STT. Sửa mô tả, tiền hoặc danh mục vẫn giữ nguồn này. |
| `manual` | Người dùng chọn Nhập tay, kể cả sau khi từ chối quyền mic. |

Tên `ocr` dành cho E1. Rules v1.0 chỉ chấp nhận hai giá trị trong bảng.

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
      allow create: if owner(uid)
          && id.matches('[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}')
          && validTransaction(request.resource.data);
      allow update: if owner(uid) && validTransaction(request.resource.data)
          && request.resource.data.diff(resource.data).affectedKeys()
              .hasOnly(['amountVnd', 'description', 'categoryId', 'expenseDate', 'updatedAt']);
    }

    match /users/{uid}/budgets/{month} {
      allow read, delete: if owner(uid);
      allow create, update: if owner(uid)
          && month.matches('[0-9]{4}-(0[1-9]|1[0-2])')
          && request.resource.data.keys().hasAll(['limitVnd', 'updatedAt'])
          && request.resource.data.keys().hasOnly(['limitVnd', 'updatedAt'])
          && request.resource.data.limitVnd is int && request.resource.data.limitVnd > 0
          && request.resource.data.updatedAt == request.time;
    }
  }
}
```

### Ca nghiệm thu Rules dự kiến ở S2.1

| Yêu cầu | Kết quả mong đợi |
|---|---|
| Chủ sổ tạo hai document mẫu bằng kiểu SDK, đọc từng document, liệt kê collection theo uid, sửa mô tả hoặc hạn mức kèm server timestamp, rồi xóa | Cho phép từng thao tác. |
| Khách chưa đăng nhập hoặc tài khoản B đọc, liệt kê, tạo, sửa hay xóa trong hai collection của A | Từ chối từng thao tác. |
| Tạo giao dịch với ID sai UUID v4, thiếu/thừa trường, tiền 0/âm/số lẻ, ngày sai định dạng, danh mục lạ, hoặc nguồn `ocr` | Từ chối từng biến thể. |
| Chủ sổ sửa `createdAt`, đổi `inputSource` hoặc giữ `updatedAt` cũ, thử riêng từng ca khi online và khi gửi lại từ hàng đợi offline | Server từ chối. Máy A hoàn nguyên sau khi nhận kết quả. |
| Ghi ngân sách tháng `2026-13`, hạn mức 0, thiếu `limitVnd`, thừa trường hoặc dùng timestamp cũ | Từ chối từng biến thể. |
| A lưu hai khoản offline, một khoản sai danh mục, sau đó kết nối lại | Server từ chối cả batch. Tổng trên A trở về giá trị ban đầu, B giữ nguyên sổ. |
