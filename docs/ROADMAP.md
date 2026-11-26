# SpendNote AI — Thiết kế sản phẩm và lộ trình Android

## 1. Người dùng và giá trị

SpendNote AI là sổ chi tiêu cá nhân bằng tiếng Việt. Đối tượng chính là sinh viên thường trả tiền nhiều món nhỏ trong ngày, ngại mở biểu mẫu sau từng lần thanh toán. Người dùng nói một câu khi còn nhớ, xem lại các khoản ứng dụng tách được, rồi lưu. Cuối tháng, họ xem tiền đã đi vào danh mục nào và còn bao nhiêu trong ngân sách. Khi đổi điện thoại, đăng nhập lại sẽ mở đúng sổ.

> “Sáng ăn phở bốn mươi lăm nghìn, đổ xăng sáu mươi nghìn.” Màn hình xem lại hiện **Ăn uống · 45.000 đ** và **Di chuyển · 60.000 đ**. Lưu hai khoản làm tổng chi tăng **105.000 đ**, kể cả khi đang ngoại tuyến. Máy thứ hai thấy hai khoản sau khi máy đầu đồng bộ thành công.

**Phạm vi v1.0** gồm một sổ riêng cho mỗi tài khoản, tiền VND, ghi bằng giọng nói hoặc nhập tay, xem lại và sửa, lịch sử, thống kê theo danh mục, ngân sách tháng, nhắc ghi chi tiêu buổi tối và đồng bộ qua Firebase. Bốn đến năm tuần là ước lượng để sắp thứ tự thử nghiệm. Mốc hoàn thành dựa vào bằng chứng ở từng sprint. Nhánh OCR dùng chung bước xem lại, phân loại và lưu sổ khi luồng giọng nói đã ổn định.

## 2. Các tình huống sử dụng

| Mã | Ý định của người dùng | Hành vi và kết quả cần thấy |
|---|---|---|
| UC1 | Tạo sổ hoặc lấy lại quyền truy cập | Tạo tài khoản, đăng nhập email/mật khẩu, đặt lại mật khẩu qua email khi có mạng. Lần mở đầu trên máy mới cần mạng. Máy có phiên đăng nhập có thể mở phần sổ đã lưu đệm khi ngoại tuyến. |
| UC2 | Ghi nhanh một hoặc nhiều khoản bằng giọng nói | Chạm mic, nói, dừng. App hiện câu nhận được và một thẻ cho mỗi khoản. Người dùng sửa tiền, mô tả, ngày, danh mục hoặc bỏ thẻ rồi bấm **Lưu tất cả**. Hủy bản nháp giữ nguyên tổng chi. |
| UC3 | Ghi đúng khi đầu vào khó hiểu | “Cà phê hai mươi lăm” thiếu đơn vị được đánh dấu cần xác nhận. Danh mục chưa rõ cho phép chọn lại. Nếu từ chối quyền mic, phòng ồn hoặc kết quả trống, người dùng vẫn nhập tay. Mọi khoản cần số tiền nguyên VND dương trước khi lưu. |
| UC4 | Kiểm tra và sửa sổ | Xem lịch sử nhóm theo ngày, tìm mô tả, lọc tháng/danh mục, sửa hoặc xác nhận xóa. Trang chủ và thống kê cùng đọc từ repository nên cập nhật theo cùng thay đổi. |
| UC5 | Biết mình đã chi bao nhiêu | Xem tổng tháng, phân bổ theo danh mục, đặt ngân sách tháng. Còn lại = ngân sách − tổng chi. Khi vượt, hiện số tiền vượt. Tháng chưa đặt ngân sách vẫn xem được tổng chi. |
| UC6 | Tiếp tục dùng sổ trên máy khác | Máy A ghi khi mất mạng và hiện **Chờ đồng bộ**. Máy B đăng nhập cùng tài khoản, nhận dữ liệu từ server khi trực tuyến. Sửa một khoản trên B, A thấy cùng kết quả. Máy mới chỉ có thể tải phần đã tới server. |
| UC7 | Dùng máy chung hoặc đăng xuất | Cho biết còn thay đổi chờ gửi trước khi đổi tài khoản. Có thể quay lại sổ hoặc chờ đồng bộ xong để đăng xuất. Sau khi đổi tài khoản, lịch sử, tổng tháng và bản nháp trên giao diện đều thuộc phiên hiện tại. |

**Bốn màn hình chính** gồm Trang chủ (mic, nhập tay, tổng hôm nay), Lịch sử, Thống kê (gồm ngân sách) và Tài khoản (đăng nhập, trạng thái dữ liệu, bật/tắt nhắc buổi tối, đăng xuất). Form đăng nhập đứng trước màn hình sổ. Màn xem lại giọng nói hiển thị bản nháp. Quay màn hình trong khi xem lại giữ nội dung đang sửa.

## 3. Kiến trúc và đường đi của một khoản chi

```mermaid
flowchart TD
    Mic["Mic / WAV mẫu"] --> STT["Sherpa-ONNX · âm thanh thành chữ"]
    STT --> Parse["Quy tắc · tách khoản, tiền và ngày"]
    Parse --> Class["LiteRT / TFLite · gợi ý danh mục"]
    Class --> Draft["Bản nháp · người dùng xem lại"]
    Manual["Nhập tay"] --> Draft
    Draft -->|Xác nhận| VM["ViewModel"]
    VM --> Repo["ExpenseRepository theo uid"]
    Repo --> Local["Firestore SDK Android · cache và ghi ngoại tuyến"]
    Local -->|Snapshot và metadata| Repo
    Repo -->|Dữ liệu sổ| UI["Lịch sử, tổng tháng và ngân sách"]
    Local <-->|Giao dịch đã xác nhận và ngân sách| Cloud["Cloud Firestore · Security Rules"]
    Auth["Firebase Authentication · tài khoản và uid"] --> Repo
    Auth -->|Danh tính cho kiểm tra quyền| Cloud
```

- **Android** dùng Kotlin, Single Activity, AndroidX Fragments, Navigation, ViewModel, StateFlow, Coroutines và RecyclerView. UI quan sát thay đổi từ repository theo tài khoản. Tiền được lưu dưới dạng số nguyên VND. Ngày chi là ngày lịch do người dùng xác nhận, mặc định hôm nay trên thiết bị, độc lập với thời điểm đồng bộ.
- **AI** dùng hai mô hình cục bộ và một bước xử lý theo luật. Sherpa-ONNX nhận dạng tiếng Việt. Parser chuẩn hóa cả chữ lẫn số, tách từng khoản, hiểu đơn vị rõ như “nghìn”, “triệu”, “k”. Mô hình TFLite tự huấn luyện trên máy phát triển nhận mô tả từng khoản để gợi ý một trong tám danh mục. Người dùng có quyền sửa mọi trường. Model, từ vựng và nhãn đi kèm bản cài để lần suy luận đầu cũng chạy offline. [Model tiếng Việt của Sherpa-ONNX](https://k2-fsa.github.io/sherpa/onnx/pretrained_models/offline-transducer/zipformer-transducer-models.html)
- **Server** theo yêu cầu môn học được phép chọn nền tảng cloud. Cloudflare là gợi ý của giảng viên. SpendNote AI dùng một Firebase project gói Spark, Email/Password và Cloud Firestore Standard trong hạn mức miễn phí. Authentication xác minh tài khoản. Firestore lưu sổ, thực thi Security Rules và cung cấp dữ liệu cho các thiết bị. Phần sinh viên tự thiết kế phía server gồm cấu trúc document, quy tắc quyền và kiểm tra tính hợp lệ. SDK Android quản lý cache bền vững và gửi các thay đổi khi có mạng. Đây cũng là cơ chế đồng bộ duy nhất của phiên bản này. [Gói Spark](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans) · [Hạn mức Firestore](https://firebase.google.com/docs/firestore/quotas) · [Firebase Authentication](https://firebase.google.com/docs/auth/android/password-auth)
- **Ranh giới riêng tư** đặt tại màn xác nhận. Âm thanh, bản chép lời đầy đủ và các dự đoán trung gian chỉ phục vụ xử lý cục bộ. Cloud nhận thông tin giao dịch người dùng đã duyệt và ngân sách. File WAV demo dùng bản ghi dành riêng cho thử nghiệm.

### Dữ liệu và quyền

| Đường dẫn Firestore | Dữ liệu chính | Ý nghĩa |
|---|---|---|
| `users/{uid}/transactions/{id}` | `amountVnd`, `description`, `categoryId`, `expenseDate` (YYYY-MM-DD), `inputSource`, `createdAt`, `updatedAt` | Mỗi thẻ nháp giữ một UUID v4 do Android cấp. Trong từng ngày, xếp theo thời điểm tạo rồi ID. Rules giữ nguyên createdAt khi sửa. updatedAt do server ghi nhận. |
| `users/{uid}/budgets/{yyyy-MM}` | `limitVnd`, `updatedAt` | Một ngân sách theo tháng của tài khoản. Tổng chi tính từ giao dịch, tránh lưu hai con số có thể lệch nhau. |

Tám danh mục khởi điểm là Ăn uống, Di chuyển, Mua sắm, Học tập, Sức khỏe, Giải trí, Nhà ở và Khác. Gán ID ổn định, dùng chung giữa ứng dụng, dữ liệu huấn luyện và Security Rules. Trong Rules, mọi lượt đọc/ghi đều cần `request.auth.uid == uid` và người dùng đã đăng nhập. Kiểm tra riêng tạo/sửa với danh sách trường cho phép, tiền kiểu số nguyên dương, danh mục và nguồn ghi hợp lệ. Kiểm tra xóa theo chủ sổ. Thử cả yêu cầu đọc, ghi, xóa chéo tài khoản bằng Firebase Emulator Suite. [Điều kiện trong Security Rules](https://firebase.google.com/docs/firestore/security/rules-conditions) · [Kiểm tra các trường dữ liệu](https://firebase.google.com/docs/firestore/security/rules-fields)

### Ngoại tuyến và nhiều thiết bị

| Tình huống | Quyết định thiết kế và cách kiểm chứng |
|---|---|
| Ghi khi ngoại tuyến | Dùng batched write khi lưu một câu nhiều khoản để server chấp nhận hoặc từ chối cả nhóm. UI cập nhật từ snapshot cục bộ ngay, chặn chạm Lưu lặp. Mở lại app trên cùng máy khi vẫn offline phải thấy thay đổi đang chờ. [Batched writes](https://firebase.google.com/docs/firestore/manage-data/transactions) |
| Hiển thị trạng thái | Lắng nghe cả thay đổi metadata. `hasPendingWrites` cho biết còn ghi cục bộ. `isFromCache` cho biết nguồn snapshot. Chỉ xác nhận dữ liệu mới nhất từ server khi snapshot đến từ server và hết ghi chờ. Với lịch sử chỉ đọc từ cache, ghi rõ “Dữ liệu trên máy” vì bộ nhớ đệm có thể chưa chứa đủ cả tháng. [Snapshot listeners](https://firebase.google.com/docs/firestore/query-data/listen) · [Offline persistence](https://firebase.google.com/docs/firestore/manage-data/enable-offline) |
| Server từ chối | Hiện lỗi lưu, phản ánh kết quả rollback của SDK trong danh sách/tổng tiền, cho sửa và thử lại từ thông tin thao tác còn trong phiên. Test với một batch bị Rules từ chối để kiểm tra cả hai khoản. |
| Hai máy cùng sửa | Với cùng trường của một khoản, lần ghi được backend áp dụng sau cùng quyết định giá trị. Màn sửa chỉ cập nhật các trường đã thay đổi bằng thao tác update trên document hiện có. Nếu khoản đã bị xóa từ máy khác, báo khoản đã bị xóa khi cập nhật thất bại. Kiểm tra hai máy hội tụ sau khi cùng online. [Quy tắc đồng bộ Firestore](https://firebase.google.com/docs/firestore/manage-data/enable-offline) |
| Đăng xuất và đổi tài khoản | Khóa thao tác ghi mới khi bắt đầu đăng xuất. Khi còn thay đổi chờ gửi, người dùng có thể hủy chờ và quay lại sổ. Hoàn tất đăng xuất sau khi hàng đợi được xử lý. Cache trên đĩa có thể còn dữ liệu của phiên trước. Xử lý lỗi từng thao tác ghi. Gỡ listener và xóa state UI của phiên cũ trước khi mở truy vấn cho uid mới. [SDK Android và waitForPendingWrites](https://firebase.google.com/docs/reference/kotlin/com/google/firebase/firestore/FirebaseFirestore) |
| Đổi máy, mất máy hoặc xóa dữ liệu ứng dụng | Cài app trên máy B, đăng nhập cùng tài khoản khi có mạng, SDK tải sổ theo uid. Khoản chỉ đang chờ gửi trên máy A cần A kết nối lại. Xóa một khoản đã đồng bộ cũng xóa khoản đó khỏi sổ trên các thiết bị. |

## 4. Lộ trình theo bằng chứng

Bốn sprint dưới đây diễn ra trong khoảng **4–5 tuần dự kiến**. Có thể kéo dài một sprint để kiểm chứng hành vi thực tế trước khi chuyển mốc. Theo dõi trạng thái ở [PROGRESS.md](PROGRESS.md).

### Sprint 1 — Chứng minh AI và chốt thiết kế

| Mã | Công việc | Bằng chứng hoàn thành |
|---|---|---|
| S1.1 | Khởi tạo Android Kotlin, dựng AVD Pixel 7 API 33/34 x86_64 trên Windows AMD Ryzen 7 5700, RAM AVD dự kiến 4 GB, bật virtual microphone. Chuẩn bị 5–8 WAV giọng Việt 16 kHz mono dùng cho PoC. | App trống chạy, mic ghi được âm, có câu một khoản, hai khoản và khẩu ngữ. Ghi cấu hình thực tế. |
| S1.2 | Chạy PoC Sherpa-ONNX với ứng viên Zipformer vi 30M int8. Kiểm tra thư viện x86_64 và arm64-v8a, license, model và từ vựng đóng gói. Nếu kém ở số tiền, thử engine/model thứ hai trên cùng bộ câu. | Mở PoC khi đã ngắt mạng trước lần suy luận đầu, thử mic và WAV. Ghi nguyên văn kết quả, lỗi đơn vị, thời gian tải và độ trễ sau khi dừng nói, tách lần đầu và các lần sau. |
| S1.3 | Đối chiếu đặc tả sáu màn hình, sơ đồ điều hướng và trạng thái UI trong [DESIGN.md](DESIGN.md) với kết quả PoC. Rà lại bảng ID, hai mẫu document và bản nháp Rules trước Sprint 2. | Tự vẽ lại luồng giọng nói và đồng bộ hai máy, giải thích mỗi mũi tên truyền dữ liệu gì. |
| S1.4 | Tạo datasets/categories.json, tập văn bản có nhãn, 25 câu chuẩn có đáp án và 8 bản ghi **giữ riêng để đánh giá đầu cuối**. Mục tiêu tập train/val/test tổng cộng khoảng 800–1.000 câu. | Soát nhãn, cân bằng danh mục, nhóm các biến thể cùng mẫu trước khi chia tập. Đưa tám ví dụ tiền, số lượng, giờ, mã sản phẩm và ngày tương đối trong DESIGN.md vào bộ 25 ca. |

### Sprint 2 — Sổ cá nhân sử dụng được trên hai thiết bị

| Mã | Công việc | Bằng chứng hoàn thành |
|---|---|---|
| S2.1 | Tạo Firebase Spark, bật Email/Password và Firestore, cấu hình schema và Security Rules cho giao dịch/ngân sách. | Test tài khoản A được phép thao tác sổ A, bị từ chối trên sổ B. Thử ma trận trong DESIGN.md, gồm sửa createdAt/inputSource và updatedAt sai thời gian server trên cả luồng online và ghi chờ. |
| S2.2 | Dựng navigation, đăng ký, đăng nhập, quên mật khẩu, quản lý phiên, đăng xuất và chuyển tài khoản. | Tài khoản demo đặt lại mật khẩu được, đăng nhập lại trên AVD sạch. Đổi tài khoản không lóe dữ liệu phiên trước. |
| S2.3 | Repository theo uid, snapshot kèm metadata, ViewModel, danh sách nhóm theo ngày bằng ListAdapter + DiffUtil. | Xoay màn hình giữ state. Phân biệt dữ liệu từ cache, ghi chờ và cập nhật từ server. |
| S2.4 | Nhập, sửa, xóa thủ công và xác nhận dữ liệu. | Ghi offline, đóng mở app, còn đúng số tiền. Hủy thao tác giữ nguyên sổ. Gửi lại cùng thao tác tạo chỉ có một khoản. Sửa mô tả giữ nguyên thứ tự trong ngày. |
| S2.5 | Thử xuyên suốt trên hai thiết bị với Firebase cloud thực. | A thêm offline rồi online, B nhận đúng một khoản. B sửa, A thấy giá trị mới. Thử sửa cùng trường, sửa sau xóa và đăng xuất khi đang chờ ghi. Ghi kết quả cho từng ca. APK v0.1. |

### Sprint 3 — Giọng nói thành giao dịch

| Mã | Công việc | Bằng chứng hoàn thành |
|---|---|---|
| S3.1 | Ghi bằng AudioRecord, PCM mono 16 kHz, xin quyền mic, giới hạn bản ghi 15 giây, cho nạp WAV mẫu. Dùng engine đã chọn ở S1.2. | Mic/WAV chạy ở chế độ máy bay, từ chối quyền vẫn nhập tay được. |
| S3.2 | Train classifier 8 danh mục, xuất .tflite, vocab, labels và quy tắc tiền xử lý. So sánh với baseline từ khóa trên cùng tập test. | Báo cáo Macro-F1, confusion matrix, nhãn dễ nhầm. Mục tiêu F1 ≥ 0,85. Đối chiếu nhãn dự đoán Android–Python trên 10 câu mẫu. |
| S3.3 | Hoàn thiện parser tiền/ngày, câu nhiều khoản, xử lý mơ hồ. Chạy classifier riêng trên mô tả từng khoản. | Mục tiêu ít nhất 23/25 câu chuẩn cho đúng kết quả kỳ vọng, gồm ca cần xác nhận. Kiểm tra riêng tám ví dụ trong DESIGN.md với ngày tham chiếu cố định. Ghi rõ loại lỗi. |
| S3.4 | Nối pipeline vào màn xem lại, chỉnh từng thẻ và lưu theo batch. | Câu phở/xăng hiện hai thẻ theo thứ tự nói. Lưu cùng createdAt và kiểm tra hai máy xếp lịch sử cùng thứ tự. Thử xác nhận, hủy, chạm lưu hai lần, và một batch bị từ chối. Tổng tháng và lịch sử nhất quán. |
| S3.5 | Đánh giá đầu cuối từ WAV giữ riêng và thử nói trực tiếp trên AVD. | Ghi số bản đúng toàn bộ **số khoản, tiền và danh mục trước khi sửa** trên 8 bản. Với ca sai, xác định lỗi STT, parser hay classifier. Lặp demo hai máy với đầu vào giọng nói. APK v0.5. |

### Sprint 4 — Hoàn thiện trải nghiệm và bảo vệ

| Mã | Công việc | Bằng chứng hoàn thành |
|---|---|---|
| S4.1 | Thống kê theo tháng/danh mục, ngân sách tháng, tìm và lọc lịch sử. | Tổng chi và phần ngân sách còn lại đúng sau thêm/sửa/xóa, đổi tháng và đổi máy, có trạng thái tháng trống. |
| S4.2 | Hoàn thiện trạng thái mic, bản nháp, mạng, lỗi, đổi tài khoản và dữ liệu đệm. Thêm công tắc nhắc buổi tối bằng PeriodicWorkRequest 24 giờ, lần đầu nhắm tới 21h địa phương. | Thử bật/tắt, từ chối quyền và kích hoạt worker trên AVD. Thu hồi quyền sau khi đã bật nhắc, kiểm tra worker và công tắc khi quay lại màn hình. Xác minh chỉ một lịch và reset cờ DataStore khi đăng xuất. Chạy lại UC1–UC7. Mỗi tình huống có trạng thái trước/sau và ít nhất một ảnh hoặc kết quả ghi nhận. |
| S4.3 | Kiểm tra khả năng tiếp cận bằng TalkBack, Accessibility Scanner, nhãn mic, vùng chạm và cả nội dung biểu đồ bằng chữ. | Người dùng có thể ghi, kiểm tra thẻ và lưu khi bật TalkBack. |
| S4.4 | Build Release có x86_64 và arm64-v8a, thử lại AI native sau tối ưu, đo trên môi trường thực tế. | Ghi APK size, RAM đỉnh, độ trễ, độ chính xác, số lượt và lỗi. Phân biệt đo AVD với đo điện thoại thật. APK v1.0. |
| S4.5 | Hoàn thiện README.md ở gốc dự án, docs/AI_REPORT.md, docs/DEFENSE_GUIDE.md, slide và video dự phòng. | Diễn tập demo hai thiết bị, giải thích một lần AI sai, một lần ghi chờ và một lần từ chối quyền. Tự vẽ lại kiến trúc từ trí nhớ. |

**Mở rộng sau v1.0**. E1.1 chọn ảnh hóa đơn và OCR cục bộ bằng ML Kit bundled. E1.2 bóc dòng tổng và kiểm thử trên 10 hóa đơn. E1.3 nối vào bản nháp, sửa và lưu dùng chung. Các ý tưởng khác gồm xuất CSV và STT streaming. Chọn theo nhu cầu người dùng sau khi đánh giá phiên bản chính.

## 5. Kịch bản bảo vệ và câu hỏi cốt lõi

1. Đăng nhập A và B cùng tài khoản, cho thấy số dư ngân sách hoặc tổng tháng ban đầu. Ngắt mạng A, nói một câu hai khoản. Chỉ vào văn bản, số tiền, nhãn gợi ý và nút sửa. Bấm lưu, thấy tổng trên A tăng và B chưa đổi.
2. Cho A kết nối lại. Đối chiếu hai khoản trên B, sửa một khoản ở B và thấy tổng ở A thay đổi. Mở lại bằng tài khoản khác để chứng minh mỗi người có sổ riêng.
3. Trình bày một ca sai thật trong bộ đánh giá. Chỉ ra tầng gây lỗi và cách người dùng sửa trước khi ghi sổ. Chuẩn bị WAV, hai AVD hoặc một AVD và một máy thật, video dự phòng.

| Câu hỏi của giảng viên | Điều cần giải thích |
|---|---|
| AI nằm ở đâu? Phần nào do em thiết kế? | Hai mô hình suy luận ngay trên thiết bị. STT dùng trọng số có sẵn. Phần tự làm gồm dữ liệu phân loại, huấn luyện classifier, luật tiền Việt, luồng kiểm duyệt và đánh giá từng bước. |
| Tại sao cần server khi AI chạy offline? | Server xác thực người dùng, kiểm tra quyền và giữ dữ liệu để đăng nhập trên máy khác. Chỉ giao dịch đã xác nhận và ngân sách đi qua mạng. |
| Bật mạng thì máy B có thấy ngay không? | Phụ thuộc kết nối, xác thực và việc server chấp nhận thay đổi. Metadata, phản hồi lỗi và dữ liệu trên B là ba bằng chứng khác nhau. |
| Nếu hai thiết bị sửa hoặc một thiết bị bị mất? | Minh họa quy tắc áp dụng ghi trên cùng trường. Máy mới tải được phần đã tới server. Phần còn chờ trên thiết bị mất có thể mất theo. |
| Sao biết mô hình có ích? | Đưa ví dụ so với baseline từ khóa, số liệu trên tập giữ riêng và một câu người dùng phải sửa. Tách độ chính xác từng tầng với kết quả người dùng nhận được. |
