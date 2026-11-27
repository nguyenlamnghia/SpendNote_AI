# SpendNote AI — Theo dõi tiến độ và bằng chứng bảo vệ

Thiết kế và tiêu chí hoàn thành nằm trong [ROADMAP.md](ROADMAP.md). Bốn đến năm tuần là thời gian ước lượng, ngày bảo vệ chờ thông báo của giảng viên. Mỗi đầu việc Sx.y bắt đầu trên một branch riêng. Sau khi đạt tiêu chí nghiệm thu, merge branch đó vào main rồi mới tách branch cho đầu việc tiếp theo.

## Quy ước và mốc bàn giao

⬜ Chưa làm · 🔵 Đang làm · ✅ Đã đạt tiêu chí và giải thích được nguyên lý · 🔴 Đang vướng. Với kết quả chạy thử, ghi bản app, thiết bị, ngày đo và đường dẫn bằng chứng.

| Sprint | Mốc bàn giao | Trạng thái | Đạt | Hạn thực tế |
|---|---|:---:|:---:|---|
| 1 | PoC AI offline, thiết kế chi tiết và bộ đánh giá | ✅ | 4/4 | |
| 2 | APK v0.1, tài khoản và sổ nhập tay trên hai thiết bị | ✅ | 5/5 | |
| 3 | APK v0.5, giọng nói thành giao dịch và đồng bộ | ✅ | 5/5 | |
| 4 | APK v1.0, sổ hoàn chỉnh, báo cáo và bảo vệ | 🔵 | 4/5 | |
| E1 | OCR hóa đơn sau v1.0, tùy chọn | ⬜ | 0/3 | |

## Công việc

| Mã | Việc và kết quả chính cần lưu | Trạng thái | Bằng chứng / vướng mắc |
|---|---|:---:|---|
| S1.1 | AVD, mic, app Kotlin trống, bộ WAV cho PoC | ✅ | 26/11/2026 · AVD Pixel_7 API 37 x86_64 chạy màn thu debug. SHA-256 của APK trên AVD khớp bản Gradle. Người dùng đã thu đủ 6 câu. Cả 6 WAV trong repo khớp từng byte với file trên AVD, mỗi file 8 giây, PCM 16-bit mono 16 kHz, có tín hiệu và không chạm biên biên độ. Nội dung phiên âm sẽ được đối chiếu ở S1.2. [Bộ WAV PoC](../datasets/audio_samples/) |
| S1.2 | PoC STT mở lần đầu offline, kết quả bản chép lời, độ trễ, phiên bản model và ABI | ✅ | Đã build và chạy trên Pixel_7 x86_64 ở chế độ máy bay. Sáu WAV, hai lượt, 7/7 cụm tiền đúng. Model load 15.675 ms, lượt decode thứ hai trung bình 491 ms. Mic offline đúng câu phở 45 nghìn, 694 ms giải mã và 11.687 ms từ dừng thu đến có chữ. [Báo cáo PoC](AI_REPORT.md) |
| S1.3 | Rà lại [DESIGN.md](DESIGN.md) sau PoC: sáu màn hình, điều hướng, bảng ID, hai mẫu document và bản nháp Rules | ✅ | 26/11/2026 · Đã đối chiếu độ trễ và lỗi “đổ sang” với luồng mic và xem lại. Thiết kế mô tả đường đi của hai khoản từ A đến B, gồm cả trường hợp server từ chối. Đã rà tám ID danh mục, hai nguồn nhập, mẫu giao dịch/ngân sách và các ca Rules dành cho S2.1. [Thiết kế sau PoC](DESIGN.md#quyết-định-từ-poc-giọng-nói) |
| S1.4 | 8 danh mục, dataset phân nhóm, 25 câu chuẩn (gồm tám ví dụ tiền/ngày trong DESIGN.md) và 8 bản ghi giữ riêng | ✅ | 26/11/2026 · Đã kiểm tra 800 mô tả thuộc 200 nhóm (544 train, 128 val, 128 test), cân bằng cả 8 danh mục. Đủ 25 câu parser và tám ví dụ thiết kế. Đã thu trên Windows 8 WAV mới, PCM 16-bit mono 16 kHz, dài 4,00–5,73 giây. Cả 8 có tín hiệu, dữ liệu PCM riêng biệt và khác 6 bản PoC. Dành bộ WAV và đáp án cho S3.5. [Bộ dữ liệu và cách chấm](../datasets/README.md) · [Bản thu và đáp án](../datasets/holdout/) |
| S2.1 | Firebase Spark, Auth, Firestore và test Rules cho giao dịch/ngân sách, trường bất biến và timestamp server | ✅ | 26/11/2026 · Project Spark `spendnote-ai-hust-261126` có `billingEnabled=false`. Đã xác minh Email/Password và Firestore Native Standard `(default)` ở Singapore (`asia-southeast1`). Rules đang phát hành khớp với repo, ruleset `6b486a62-c3c0-4502-8605-6fd53f844b05`. 57/57 kiểm thử đạt trên Auth và Firestore Emulator. Cả Debug và Release đã build với đúng project ID và Android app ID. [Firebase Console](https://console.firebase.google.com/project/spendnote-ai-hust-261126/overview) · [Rules](../firestore.rules) · [Kiểm thử](../tests/firebase.test.mjs) |
| S2.2 | Đăng ký, đăng nhập, đặt lại mật khẩu, đăng xuất và đổi tài khoản | ✅ | 26/11/2026 · Pixel_7 API 37 x86_64, Firebase Auth/Firestore Emulator. Cả 3 ca Android đạt. A đổi mật khẩu bằng mã trong thư mô phỏng. Trên dữ liệu app sạch, mật khẩu cũ bị từ chối và mật khẩu mới mở đúng sổ A. Đổi A sang B, không khung hình được kiểm tra nào còn hiển thị email A. Debug và Release dùng cấu hình cloud đều build thành công. [Kiểm thử Android](../app/src/androidTest/java/vn/edu/hust/spendnote/AccountFlowTest.kt) · [Màn đăng nhập trên AVD](evidence/s2.2/login.png) |
| S2.3 | Repository theo uid, snapshot, metadata, ViewModel, danh sách nhóm theo ngày | ✅ | 26/11/2026 · Pixel_7 API 37 x86_64, Auth/Firestore Emulator. Đã phân biệt cache trống với sổ trống do server xác nhận, hiển thị ghi chờ từng khoản và gỡ nhãn sau xác nhận. Lịch sử nhóm 27 khoản theo 25 ngày, giữ tab và vị trí cuộn khi xoay ngang. Sửa từ client thứ hai cập nhật đúng dòng và tổng. [Lịch sử trên AVD](evidence/s2.3/history.png) · [Kiểm thử Android](../app/src/androidTest/java/vn/edu/hust/spendnote/LedgerFlowTest.kt) |
| S2.4 | CRUD offline, UUID v4 giữ qua retry, createdAt bất biến và thứ tự ổn định trong ngày | ✅ | 26/11/2026 · Pixel_7 API 37 x86_64, Auth/Firestore Emulator. Hai khoản nhập tay giống nhau có hai UUID riêng. Chạm Lưu lặp và gửi lại cùng thao tác tạo vẫn giữ một document cho bản nháp đó. Mở lại app ngoại tuyến thấy tổng 90.000 đ. Sau khi sửa một khoản và xóa khoản kia, server còn đúng một khoản 65.000 đ với UUID, nguồn nhập và thời điểm tạo ban đầu. [Form nhập tay](evidence/s2.4/manual.png) · [Kiểm thử Android](../app/src/androidTest/java/vn/edu/hust/spendnote/ManualExpenseTest.kt) |
| S2.5 | Đồng bộ hai thiết bị qua Firebase cloud, ca xung đột và đăng xuất còn ghi chờ | ✅ | 27/11/2026 · Hai AVD x86_64 API 37 và 30 chạy cùng APK v0.1 trên Firestore cloud Singapore. Đã kiểm tra tạo offline, mở lại, tải sổ trên bản cài sạch, sửa hai chiều, sửa cùng trường, sửa sau xóa và hai lựa chọn khi đăng xuất còn ghi chờ. [Bằng chứng hai máy](evidence/s2.5/README.md) · [APK v0.1](../artifacts/SpendNote-AI-v0.1.apk) |
| S3.1 | Mic/WAV, xử lý quyền và suy luận từ âm thanh trên thiết bị | ✅ | 27/11/2026 · Pixel_7 API 37 x86_64, chế độ máy bay. Đã thử cấp/từ chối quyền, WAV mẫu, mic qua AudioRecord, Dừng sớm và tự dừng ở 15 giây, im lặng và hủy khi rời màn. Hai lượt phát WAV phở vào mic ảo đều nhận đúng câu. [Số đo và cách chạy lại](AI_REPORT.md#s31--giọng-nói-ở-trang-chủ) · [Ảnh AVD](evidence/s3.1/transcript.png) |
| S3.2 | Classifier TFLite, so sánh baseline, kết quả Android và Python | ✅ | 27/11/2026 · Nâng cấp sang `LinearSVC` + chuẩn hóa L2 (`C = 0,5`, chọn trên val = 0,869): Macro-F1 test đạt **0,852** (đạt mục tiêu ≥ 0,85), vượt baseline từ khóa **0,772**. Parity Android/Python đạt 10/10 trên AVD. [Báo cáo](evidence/s3.2/README.md) |
| S3.3 | Parser nhiều khoản, số lượng/giờ/mã hàng, thiếu đơn vị, hôm qua/hôm kia và kiểm thử với ngày tham chiếu cố định | ✅ | 27/11/2026 · Parser Android đúng **25/25** câu chuẩn (gồm 8 ví dụ thiết kế) và **5/5** biến thể khẩu ngữ thực tế (`550.000đ`, `một triệu rưỡi`, `2,5 triệu`, `năm chục nghìn`, `hai chục k`), bảo toàn dấu phẩy thập phân khi tách vế. [Kiểm thử](../app/src/androidTest/java/vn/edu/hust/spendnote/ParserGoldTest.kt) |
| S3.4 | Màn xem lại, sửa, hủy, lưu nhiều thẻ nguyên tử | ✅ | Kiểm thử trên AVD xác minh sửa, bỏ, hủy, tạo lại Activity, chạm lưu lặp và rollback cả batch khi một thẻ sai Rules. Retry cùng UUID cho đúng 105.000 đ. [Ca nghiệm thu](../app/src/androidTest/java/vn/edu/hust/spendnote/VoiceBatchTest.kt) |
| S3.5 | Đánh giá đầu cuối trên bản ghi giữ riêng và demo giọng nói hai máy | ✅ | 8/8 WAV đúng số khoản, tiền và danh mục trước sửa. Demo mic ảo và batch 105.000 đ đạt trên hai AVD với Firebase cloud. [APK v0.5](../artifacts/SpendNote-AI-v0.5.apk) · [Bằng chứng](evidence/s3.5/README.md) |
| S4.1 | Lịch sử, tìm/lọc, thống kê và ngân sách tháng | ✅ | 27/11/2026 · AVD x86_64, Firebase Auth/Firestore Emulator. Cả 2 ca `StatsBudgetHistoryTest` và 2 ca hồi quy `LedgerFlowTest` đều đạt. Đã kiểm tra tìm kiếm không dấu/có dấu, lọc tháng/danh mục, xóa bộ lọc, phân bổ danh mục theo phần trăm, đặt/sửa/xóa ngân sách (kể cả offline chờ đồng bộ), vượt ngân sách, đổi sang tháng trống và đồng bộ ngân sách với client thứ hai. [Kiểm thử](../app/src/androidTest/java/vn/edu/hust/spendnote/StatsBudgetHistoryTest.kt) · [Ảnh ngân sách](evidence/s4.1/s41-stats-budget.png) · [Ảnh vượt ngân sách](evidence/s4.1/s41-stats-over.png) |
| S4.2 | Lịch nhắc buổi tối bằng WorkManager, quyền thông báo, nghiệm thu UC1–UC7 và các tình huống lỗi | ✅ | 27/11/2026 · Pixel_7 API 37 x86_64, Auth/Firestore Emulator. `test:reminder` đạt 4/4 (tính độ trễ 21h, từ chối quyền, lịch duy nhất 24h, kích hoạt worker offline, reset DataStore khi đăng xuất, thu hồi quyền không crash và tự tắt khi quay lại). Chạy lại toàn bộ hồi quy UC1–UC7 (`test`, `test:accounts`, `test:review`, `test:manual`, `test:ledger`, `test:stats`) đều đạt. [Báo cáo S4.2](evidence/s4.2/README.md) · [Kiểm thử](../app/src/androidTest/java/vn/edu/hust/spendnote/EveningReminderTest.kt) · [Ảnh thu hồi quyền](evidence/s4.2/s42-reminder-revoked.png) |
| S4.3 | TalkBack, Scanner, nhãn mic, biểu đồ và kết quả rà soát | ✅ | 27/11/2026 · Pixel_7 API 37 x86_64. Đã sửa vùng chạm ≥ 48dp, nhãn động nút mic, nhãn phân biệt từng thẻ duyệt, mô tả biểu đồ ngân sách/danh mục bằng chữ, `accessibilityHeading` và độ tương phản màu. `npm.cmd run test:a11y` đạt trên cả 6 màn hình cùng luồng TalkBack `ACTION_CLICK` (ghi mẫu phở/xăng → duyệt 2 thẻ → lưu tăng từ 140.000 lên 245.000 đ). [Báo cáo S4.3](evidence/s4.3/README.md) · [Kiểm thử](../app/src/androidTest/java/vn/edu/hust/spendnote/AccessibilityAuditTest.kt) · [Ảnh Thống kê](evidence/s4.3/s43-stats-a11y.png) |
| S4.4 | Bản Release, kiểm tra native ABI và benchmark thực tế | ✅ | 27/11/2026 · Build Release `v1.0` (`versionCode=4`, R8 minify + shrink resources) đạt **56.805.636 byte** (giảm 5,21 MB so với v0.5), đủ ABI `arm64-v8a` và `x86_64`, ký v2 hợp lệ. Đã hoàn thiện Trang chủ ưu tiên nút Ghi bằng giọng nói (`PrimaryButton`) và chuyển mẫu WAV sang tab Tài khoản. Đã phát hiện và sửa lỗi R8 với `WorkDatabase_Impl`. Trên AVD `Pixel_7` API 37 `x86_64`: khởi chạy nguội 3.289 ms, 0 crash/ANR, RAM nhàn rỗi 69,1 MB, RAM đỉnh khi suy luận 272,0 MB, 8/8 holdout đúng, decode TB 229,8 ms. Chưa đo trên điện thoại ARM thật. [Báo cáo S4.4](evidence/s4.4/README.md) · [APK v1.0](../artifacts/SpendNote-AI-v1.0.apk) |
| S4.5 | README, báo cáo AI, slide, hướng dẫn bảo vệ và video | ⬜ | |
| E1.1 | Chọn ảnh và OCR cục bộ | ⬜ | |
| E1.2 | Bóc tổng tiền, kiểm thử 10 hóa đơn | ⬜ | |
| E1.3 | Nối OCR vào bản nháp, lưu và đồng bộ | ⬜ | |

## Hồ sơ môi trường thực nghiệm

| Thành phần | Dự kiến | Thông số đã kiểm tra |
|---|---|---|
| Máy phát triển | Windows, AMD Ryzen 7 5700 | |
| AVD A / thiết bị B | Pixel 7 API 33/34 x86_64, AVD thứ hai hoặc máy Android thật | S1.1 chạy trên Pixel_7 API 37 x86_64 với WHPX. Android báo MemTotal 4.006.188 kB. ADB xác nhận PocRecorderActivity ở foreground và đọc được sáu bản thu. S2.5 dùng thêm AVD SpendNote_B_API30, Android 11 x86_64, dữ liệu riêng. |
| Android Studio / AGP / Kotlin / Android SDK | Ghi phiên bản khi tạo app | Android Studio build AI-262.10968.63.2622.16975389, SDK ở D:\Android\Sdk, Build Tools 36.0.0. AGP 9.3.0 (Kotlin tích hợp), Gradle 9.5.0, compileSdk 37, targetSdk 34. Đã đối chiếu app/build/intermediates/apk/debug/app-debug.apk với APK cài trên máy ảo bằng SHA-256. |
| STT / classifier | Tên và phiên bản engine, model, kích thước assets, ABI đã chạy | Sherpa-ONNX 1.12.35 + Zipformer vi 30M int8 (assets 33,92 MB) + LiteRT/TFLite 2.16.1 `category.tflite` (79,2 KB). Đóng gói `arm64-v8a` và `x86_64`, đã chạy thực tế trên `x86_64`. |
| Firebase | Spark, Email/Password, Firestore Standard, phiên bản Android SDK và Rules | Emulator Suite trên Windows, Node 24.14.1, JDK 21, Firebase CLI 15.37.0, Firestore Emulator 1.22.0 Standard, SDK JavaScript 13.4.0. Android BoM 34.14.0 (Auth 24.1.0, Firestore 26.3.0) build được với Kotlin tích hợp của AGP 9.3.0. |

**Chạy lại S2.1.** Từ gốc repo chạy `npm ci` rồi `npm test` (trên PowerShell có thể dùng `npm.cmd`). CLI khởi động hai emulator cho project `demo-spendnote`, chạy kiểm thử rồi tắt. Bộ thử đăng ký hai tài khoản Email/Password, đăng nhập lại cùng uid ở client thứ hai, kiểm tra cả quyền của khách. Với batch hai khoản 45.000 và 60.000 đ, client thứ hai thấy tổng tăng 105.000 đ sau khi server chấp nhận. Một danh mục sai khiến cả hai khoản bị hoàn nguyên. [Cấu hình emulator](../firebase.json) · [Kịch bản](../tests/firebase.test.mjs)

**Kết nối Android trên máy phát triển mới.** Sau `npm ci` và đăng nhập bằng tài khoản có quyền đọc cấu hình project, chạy lệnh dưới đây tại gốc repo để lấy cấu hình cho package `vn.edu.hust.spendnote`. Gradle đọc `app/google-services.json` khi build.

```powershell
.\node_modules\.bin\firebase.cmd apps:sdkconfig ANDROID 1:422769651875:android:32d0f4bce15a5613230f16 --project spendnote-ai-hust-261126 --out app/google-services.json
```

**Chạy lại S2.2 trên Windows.** Khởi động một AVD, thêm thư mục `platform-tools` của Android SDK vào PATH và chạy các lệnh sau từ gốc repo sau `npm ci`. Bản kiểm thử dùng package `vn.edu.hust.spendnote.authtest` và project cục bộ `demo-spendnote`. Script xóa dữ liệu của riêng package này giữa các lượt để kiểm tra đăng nhập từ đầu, rồi ngắt hai kết nối đến emulator trước khi mở lại phiên đã lưu.

```powershell
.\gradlew.bat -PlocalAuthTest=true :app:installDebug :app:installDebugAndroidTest
npm.cmd run test:accounts
```

**Chạy lại S2.3.** Dùng cùng AVD và hai APK thử nghiệm ở S2.2, chạy `npm.cmd run test:ledger`. Ca đầu kiểm tra nhãn nguồn dữ liệu, số tiền hôm nay và tháng hiện tại. Ghi thêm 12.000 đ khi offline làm tổng tăng từ 45.000 lên 57.000 đ. Sau đó một cập nhật sai Rules làm tổng tạm tăng lên 102.000 đ rồi trở về 57.000 đ sau khi kết nối lại. Ca thứ hai kiểm tra thứ tự ngày, thời điểm tạo và UUID, xoay dọc/ngang, sửa từ một client Firebase độc lập và chuyển sang sổ rỗng của tài khoản B. Dữ liệu kiểm thử chỉ được ghi vào project emulator `demo-spendnote`.

**Chạy lại S2.4.** Dùng AVD và các APK thử nghiệm như S2.2, chạy `npm.cmd run test:manual`. Script chia phép thử thành ba tiến trình Android. Tiến trình đầu nhập hai khoản khi Firestore ngắt mạng. Tiến trình thứ hai mở lại, sửa, hủy và xác nhận xóa trong khi cả hai kết nối ADB tới emulator đã ngắt. Tiến trình cuối kết nối lại và đối chiếu document trên server. Hai client cùng tài khoản được dùng để kiểm tra cập nhật từng trường và báo lỗi khi sửa một khoản đã bị xóa.

## Nghiệm thu sản phẩm

Dùng hai thiết bị A, B và hai tài khoản thử riêng biệt. Ghi kết quả quan sát được trên từng máy. Với ca kiểm tra quyền truy cập trực tiếp, ghi kết quả từ Emulator Suite.

| Tình huống | Kết quả cần chứng minh | Kết quả thực tế |
|---|---|---|
| UC1 · Tài khoản | Đăng ký, đăng nhập máy mới khi online, mở lại phiên cũ offline, đặt lại mật khẩu qua email | S2.2 · Trên AVD, đã đăng ký, yêu cầu và hoàn tất đặt lại mật khẩu bằng mã của Auth Emulator, đăng nhập sau khi xóa dữ liệu app thử, mở lại đúng phiên trong tiến trình mới khi cả hai emulator bị ngắt. Việc nhận thư tại hộp thư thật chưa được đo. |
| UC2 · Giọng nói ngoại tuyến | Câu phở/xăng cho hai thẻ, theo thứ tự nói, sửa được, lưu tăng 105.000 đ với hai giá trị gốc. Lịch sử A/B xếp giống nhau khi trùng createdAt | S3.5 · Hai thẻ theo thứ tự nói, sửa thẻ xăng, lưu offline tăng 105.000 đ. B nhận đủ hai document và có cùng thứ tự với A sau khi kết nối lại. [Kết quả cloud](evidence/s3.5/cloud/results.json) |
| UC3 · Đầu vào chưa đủ | Câu thiếu đơn vị yêu cầu xác nhận, từ chối mic vẫn nhập tay được | S3.1 · Từ chối quyền mic vẫn nhập tay được. Khi không có tiếng nói, app hiện hướng dẫn thử lại. S3.3 · Câu thiếu đơn vị có số tiền trống, phải xác nhận trước khi lưu. |
| UC4 · Sửa và xóa | Gửi lại cùng thao tác tạo chỉ có một khoản và tổng đúng. Sửa mô tả giữ vị trí trong ngày, hủy xóa giữ nguyên khoản | S2.4 · Trên AVD, hủy thêm/sửa/xóa giữ nguyên dữ liệu. Sửa mô tả giữ vị trí dòng, sửa ngày chuyển khoản sang nhóm hôm trước. Sửa mô tả trên A vẫn giữ số tiền 80.000 đ do client khác vừa ghi. Khi emulator từ chối một lượt tạo, mở **Xem lại thao tác** và lưu lại sau khi xử lý xung đột. Server có đúng một khoản 45.000 đ, giữ cả UUID và `createdAt` từ lần xác nhận đầu. |
| UC5 · Thống kê và ngân sách | Đổi tháng, tháng trống, vượt ngân sách và sửa số tiền đều cho kết quả đúng | S4.1 · Trên AVD với Auth/Firestore Emulator, đã xác minh tổng tháng và phân bổ theo danh mục, đặt ngân sách 200.000 đ khi offline và xóa nhãn chờ khi online, thêm khoản để vượt 20.000 đ, sửa/xóa khoản làm số dư còn lại cập nhật tức thì, đổi sang tháng trước trống hiện 0 đ, đồng bộ cập nhật 300.000 đ và xóa ngân sách với client thứ hai. [Kiểm thử](../app/src/androidTest/java/vn/edu/hust/spendnote/StatsBudgetHistoryTest.kt) |
| UC6 · Đồng bộ máy mới | A ghi ngoại tuyến, khởi động lại vẫn thấy khoản chờ. B chỉ thấy sau khi A gửi thành công. Đăng nhập lại trên bản cài sạch tải đúng sổ | S2.5 · A ghi 45.000 đ offline và dừng/mở lại tiến trình. B và cloud còn 0 khoản. A có mạng, B nhận đúng một khoản. Xóa dữ liệu app thử trên B rồi đăng nhập lại vẫn thấy 45.000 đ. |
| UC6 · Xung đột | A và B sửa cùng trường, đối chiếu giá trị cuối. A xóa khoản rồi B gửi thao tác sửa cũ, khoản đã xóa vẫn biến mất trên cả hai máy sau đồng bộ | S2.5 · B ghi 80.000 đ, A gửi 70.000 đ sau. A, B và cloud hội tụ ở 70.000 đ. Sau khi A xóa, bản sửa 90.000 đ từ B bị từ chối, B hiện thông báo khoản đã bị xóa và cloud còn 0 document. |
| UC7 · Đổi tài khoản | Offline còn ghi chờ có thể hủy chờ để trở lại sổ. Sau khi xử lý xong ghi chờ, đổi chủ sổ, màn hình không hiện dữ liệu phiên trước. Cache trên đĩa có thể còn dữ liệu | S2.2 · Hủy chờ đăng xuất, đồng bộ rồi đổi từ A sang B và thấy đúng email B. S2.3 · Khi sổ A có 27 khoản với tổng hôm nay 150.000 đ, đăng xuất và đăng nhập B. B có danh sách trống và tổng hôm nay 0 đ sau snapshot server. S2.5 · Trên cloud, hủy chờ giữ đúng phiên A. Chờ tới khi A có mạng hoàn tất đăng xuất và B nhận khoản 12.000 đ. |
| Nhắc cuối ngày | Bật hai lần chỉ có một lịch. Kích hoạt worker thấy thông báo offline. Tắt nhắc hoặc đăng xuất hủy lịch, thu hồi quyền giữa hai lượt chạy thì worker bỏ qua và công tắc trở về tắt khi mở lại. Đổi tài khoản thấy nhắc tắt | S4.2 · Đã xác minh trên AVD API 37: bật lặp giữ đúng 1 `PeriodicWorkRequest`, worker phát thông báo khi ngắt mạng, đăng xuất reset DataStore + hủy lịch/thông báo và tài khoản B thấy tắt, thu hồi `POST_NOTIFICATIONS` khiến worker bỏ qua êm và màn Tài khoản tự đối chiếu về tắt. [Bằng chứng](evidence/s4.2/README.md) |
| Quyền trên server | Chủ sổ đọc/ghi được. Khách và tài khoản khác bị từ chối dù biết đường dẫn. Batch có một khoản sai bị từ chối toàn bộ | S2.1 & S4.2 · 57/57 kiểm thử Rules đạt trên Auth/Firestore Emulator (`npm test`), gồm CRUD chủ sổ, từ chối khách/tài khoản khác trên cả `transactions` và `budgets`, và rollback toàn bộ batch khi một khoản sai schema. [Kiểm thử](../tests/firebase.test.mjs) |

## Số liệu đưa vào báo cáo

| Chỉ số | Cách đo hoặc mục tiêu dự kiến | PoC | MVP | Release |
|---|---|---|---|---|
| Kích thước APK, assets và RAM đỉnh | Ghi ABI, kích thước bản cài, RAM khi suy luận | Debug 93,8 MB (x86_64 + arm64-v8a) | v0.5: 62,02 MB (x86_64 + arm64-v8a) | v1.0 Release (R8): **56,81 MB** (`arm64-v8a` + `x86_64`), assets ~35,6 MB. AVD `x86_64`: RAM nhàn rỗi 69,1 MB, RAM đỉnh suy luận **272,0 MB** (chưa đo máy thật). |
| Tải model và độ trễ STT | Tách tải lần đầu với từ lúc dừng ghi đến lúc có chữ. Mốc tham khảo < 2 giây cho câu 5 giây sau khi tải model | Pixel_7 API 37: tải lần đầu 15.675 ms. Mic: 11.687 ms từ dừng thu đến có chữ khi nạp mới recognizer, trong đó 694 ms giải mã. | S3.1 · Nạp trước mic 9.955 ms. Từ dừng tới chữ 1.148 ms khi bấm Dừng và 1.533 ms khi tự dừng với cùng engine. Hai lượt trên AVD với WAV S1.1 phát qua mic ảo. | AVD `Pixel_7` API 37: 8 WAV giữ riêng giải mã TB **229,8 ms** (178–371 ms). |
| Parser | Số câu cho đúng đáp án trên 25 câu, mục tiêu ≥ 23/25 | | 25/25 câu chuẩn trên Android, gồm 8 câu thiết kế. | 25/25 câu chuẩn + 5/5 biến thể khẩu ngữ (`550.000đ`, `một triệu rưỡi`, `2,5 triệu`, `năm chục nghìn`, `hai chục k`). |
| Classifier | Macro-F1 trên test giữ riêng, mục tiêu ≥ 0,85. Đặt cạnh kết quả baseline từ khóa | | Macro-F1 **0,852** (`LinearSVC` + L2-norm) so với baseline **0,772** — đạt mục tiêu ≥ 0,85. | Giữ nguyên model `category.tflite` (79,2 KB), parity Android–Python 10/10. |
| Độ trễ parser + classifier | Đo thời gian xử lý từng câu trên AVD, ghi số lần đo | | 8 câu: lượt đầu 280 ms, bảy lượt tiếp theo 4–14 ms. | AVD API 37 (8 câu): lượt đầu **96 ms**, bảy lượt sau **3–14 ms**. |
| Đúng đầu cuối trước khi sửa | Số bản đúng số khoản, tiền và danh mục / 8 bản ghi giữ riêng. Lưu một ca sai và tầng gây lỗi | | 8/8 WAV giữ riêng đúng số khoản, tiền và danh mục. STT chép sai từ ở h05 và h08. | **8/8** WAV giữ riêng đúng số khoản, tiền và danh mục (STT vẫn chép sai mô tả ở h05/h08). |
| Đồng bộ A → B | Từ lúc A có mạng trở lại đến lúc B nhận đúng dữ liệu, kèm điều kiện mạng và số lần thử | | S2.5 · Hai lượt lần lượt mất 4,422 và 3,875 giây từ lệnh bật mạng của A đến khi ADB đọc được khoản đã đồng bộ trên B. Hai AVD dùng Firebase cloud Singapore. [Điều kiện đo](evidence/s2.5/README.md) | Giữ nguyên kiến trúc đồng bộ Firestore SDK, mở rộng sang `budgets/{yyyy-MM}`. |
| Release và khả năng tiếp cận | Số lượt chạy, crash/ANR, phát hiện từ Scanner và kết quả dùng TalkBack | | | Release `v1.0` khởi chạy nguội 3.289 ms, **0 crash / 0 ANR**. S4.3: 0 lỗi vùng chạm `< 48dp` và nhãn đọc trên 6 màn hình; luồng TalkBack `ACTION_CLICK` ghi/duyệt/lưu đạt. |

## Nhật ký quyết định và kiến thức bảo vệ

| Ngày | Quyết định hoặc câu hỏi | Lý do / bằng chứng |
|---|---|---|
| 26/11/2026 | Chọn một Firebase project gói Spark | Authentication quản lý tài khoản email/mật khẩu. Firestore sở hữu bản ghi cloud, thực thi quyền và hỗ trợ Android ghi offline. |
| 26/11/2026 | Giữ giọng nói tiếng Việt, nhập tay, xem lại, lịch sử và ngân sách trong concept v1.0 | Bao trọn hành trình từ ghi nhanh một lần đến xem lại cả tháng, kể cả khi đổi thiết bị. |
| 26/11/2026 | Dùng kết quả PoC để chốt model, dùng mốc sản phẩm để chốt sprint | 4–5 tuần là ước lượng. Phải đo kết quả AI trên Android và chứng minh luồng sổ thực tế. |

Trước buổi bảo vệ, tự vẽ lại đường đi của một khoản chi, chỉ rõ dữ liệu nào rời thiết bị, giải thích quyền theo uid, phân biệt ghi cục bộ với xác nhận của server, rồi kể lại một lỗi AI từ kết quả thực nghiệm. Lưu video chung với kịch bản demo và câu hỏi ở docs/DEFENSE_GUIDE.md.
