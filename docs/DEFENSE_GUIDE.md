# SpendNote AI — Hướng dẫn bảo vệ & kịch bản demo

Tài liệu này tổng hợp kịch bản trình diễn hai thiết bị, ba tình huống kỹ thuật cần giải thích trực tiếp, bộ câu hỏi phản biện thường gặp, sơ đồ kiến trúc tự vẽ và dàn ý slide/video dự phòng cho buổi bảo vệ **SpendNote AI v1.0**.

---

## 1. Kiến trúc cần nắm vững (tự vẽ lại từ trí nhớ)

```mermaid
flowchart LR
    A["Mic / AudioRecord\n16 kHz mono"] --> B["Sherpa-ONNX\nZipformer vi 30M int8"]
    B --> C["ExpenseParser\nTách khoản, tiền, ngày"]
    C --> D["CategoryClassifier\nTFLite 79 KB · 8 nhãn"]
    D --> E["Màn xem lại\n(Ranh giới riêng tư)"]
    E -->|Batched write + UUID v4| F["Firestore SDK\nCache & hàng đợi offline"]
    F <-->|Chỉ giao dịch & ngân sách| G["Cloud Firestore\n+ Security Rules (uid)"]
    H["Firebase Auth"] --> F
    H --> G
```

**4 mũi tên quan trọng nhất khi thuyết trình:**
1. **Mic → STT → Parser → Classifier → Màn xem lại**: 100% chạy cục bộ trên máy A; âm thanh và bản chép lời **không bao giờ rời thiết bị**.
2. **Màn xem lại → Firestore SDK**: Khi bấm *Lưu tất cả*, Android cấp UUID v4 cho từng thẻ và ghi một **batched write** dùng chung `createdAt` (theo đồng hồ máy) và `updatedAt = FieldValue.serverTimestamp()`.
3. **Firestore SDK ↔ Cloud Firestore**: SDK phát snapshot cục bộ ngay lập tức (`hasPendingWrites = true`), đẩy lên cloud khi có mạng; Security Rules kiểm tra `request.auth.uid == uid`, schema 7 trường và bất biến `createdAt`/`inputSource`.
4. **Cloud Firestore → Máy B**: Listener `MetadataChanges.INCLUDE` trên máy B nhận dữ liệu đã xác nhận, tự tính lại tổng ngày, tổng tháng, phân bổ danh mục và số dư ngân sách.

---

## 2. Kịch bản demo trực tiếp trên 2 thiết bị (5–7 phút)

### Chuẩn bị trước giờ bảo vệ
- Cài cùng bản [SpendNote-AI-v1.0.apk](../artifacts/SpendNote-AI-v1.0.apk) lên **Máy A** (AVD hoặc máy thật) và **Máy B** (AVD thứ hai).
- Chuẩn bị 2 tài khoản Email/Password trên Firebase project `spendnote-ai-hust-261126`: **Tài khoản A** (đăng nhập sẵn trên cả Máy A và Máy B) và **Tài khoản B** (để chứng minh tách biệt sổ).
- Đặt sẵn ngân sách tháng hiện tại trên Tài khoản A (ví dụ **200.000 đ**) để thấy rõ sự thay đổi số dư / vượt ngân sách.
- **Dự phòng phòng ồn**: Nếu micro khó nghe, nhấn giữ nút **Ghi bằng giọng nói** (hoặc vào cuối tab **Tài khoản → Thử mẫu âm thanh (Demo)**) để chạy mẫu *Phở và xăng*.

### Các bước thực hiện
1. **Trạng thái ban đầu (30 giây)**:
   - Mở tab **Thống kê** trên cả A và B: cho thấy cùng tổng tháng và số dư ngân sách ban đầu, trạng thái **Đã đồng bộ**.
2. **Ghi giọng nói ngoại tuyến trên A (90 giây)**:
   - Bật chế độ máy bay / tắt Wi-Fi trên **Máy A**.
   - Ở **Trang chủ A**, bấm **Ghi bằng giọng nói** (nút chuyển sang nền đỏ **Dừng thu**), nói: *"Sáng ăn phở bốn mươi lăm nghìn, đổ xăng sáu mươi nghìn"*, rồi bấm **Dừng thu**.
   - Trên màn **Xem lại khoản chi**: chỉ vào **Câu nhận được**, 2 thẻ theo đúng thứ tự nói (**45.000 đ · Ăn uống**, **60.000 đ · Di chuyển**), minh họa nút **Sửa** nếu STT chép sai từ (ví dụ *đổ sang* → *đổ xăng*).
   - Bấm **Lưu tất cả**: tổng trên **A** tăng ngay **+105.000 đ**, hiện nhãn **Dữ liệu trên máy · Chờ đồng bộ**; trong khi **B** vẫn giữ nguyên tổng cũ.
3. **Kết nối lại & đồng bộ hai chiều A ↔ B (90 giây)**:
   - Bật mạng lại cho **A**: sau vài giây, nhãn chờ biến mất → **Đã đồng bộ**; trên **B**, hai khoản xuất hiện với đúng số tiền và cùng thứ tự sắp xếp, tab **Thống kê** trên cả hai máy cập nhật phân bổ danh mục và số dư ngân sách (nếu tổng > 200.000 đ sẽ hiện cảnh báo đỏ **Vượt ngân sách**).
   - Trên **B**, chạm vào một khoản và sửa số tiền → cho thấy **A** tự cập nhật tổng tương ứng.
4. **Cách ly theo tài khoản & nhắc cuối ngày (60 giây)**:
   - Mở tab **Tài khoản** trên A, chỉ công tắc **Nhắc ghi chi tiêu buổi tối** (21:00 hằng ngày bằng WorkManager), bấm **Đăng xuất** và đăng nhập bằng **Tài khoản B**: sổ mới hoàn toàn sạch, không lóe dữ liệu của Tài khoản A, công tắc nhắc tự reset về tắt.

---

## 3. Ba tình huống bắt buộc giải thích khi bảo vệ

| Tình huống | Ví dụ thực tế trong dự án | Cách giải thích rõ ràng |
|---|---|---|
| **1. Một lần AI sai** | Trong bộ PoC câu 5: STT chép *"đổ xăng"* → *"đổ sang"* nên classifier gợi ý **Khác** thay vì **Di chuyển** (tương tự `h05` *"đo mắt"* → *"đo mất"*, `h08` *"bánh giò"* → *"bánh dò"*). | Lỗi phát sinh ở **Tầng 1 (STT)** chứ không phải Parser (tiền `60.000 đ` vẫn đúng). Vì màn duyệt luôn hiển thị nguyên văn câu STT gốc kèm nút **Sửa**, người dùng phát hiện và sửa mô tả/danh mục trong 1 chạm trước khi lưu. |
| **2. Một lần ghi chờ / từ chối** | Máy A ghi 2 khoản khi tắt mạng → hiện **Chờ đồng bộ**. Trong `VoiceBatchTest`, nếu 1 trong 2 thẻ vi phạm Firestore Rules, server từ chối **cả batch**. | Firestore SDK lưu cục bộ ngay để không gián đoạn trải nghiệm, nhưng chỉ xác nhận khi `!isFromCache && !hasPendingWrites`. Nếu server từ chối batch, SDK tự hoàn nguyên cả 2 khoản và tổng tiền, app giữ lại bản nháp trong phiên để người dùng bấm **Xem lại thao tác** sửa và gửi lại cùng UUID. |
| **3. Một lần từ chối quyền** | Từ chối `RECORD_AUDIO` khi bấm mic, hoặc từ chối / thu hồi `POST_NOTIFICATIONS` sau khi đã bật nhắc 21:00. | Từ chối mic → app hiện lý do rõ ràng và người dùng vẫn bấm **Nhập tay** ghi sổ bình thường. Thu hồi quyền thông báo trong Cài đặt hệ thống → `EveningReminderWorker` kiểm tra lại quyền trước khi phát (bắt cả `SecurityException`) nên bỏ qua êm không crash; khi quay lại tab Tài khoản, `onResume` đối chiếu lại và tự tắt công tắc + hủy lịch WorkManager. |

---

## 4. Bộ câu hỏi cốt lõi của giảng viên & trọng tâm trả lời

1. **AI nằm ở đâu? Phần nào do em tự thiết kế?**
   - Hai mô hình suy luận chạy ngay trên thiết bị: STT dùng trọng số mở `Zipformer vi 30M int8` chạy qua Sherpa-ONNX; phần em tự xây dựng gồm bộ dữ liệu 800 mô tả (chia nhóm chống rò rỉ), huấn luyện và xuất mô hình TFLite `LinearSVC` + L2-norm (`Macro-F1 = 0,852`), bộ luật parser tiền/ngày tiếng Việt (25/25 câu chuẩn + 18 ca khẩu ngữ/ngày lịch), luồng kiểm duyệt bản nháp và bộ đánh giá từng tầng.
2. **Em xử lý ngữ nghĩa câu nói thế nào? Gặp câu lạ thì sao?**
   - Dùng kiến trúc lai 3 tầng (xem chi tiết [SEMANTIC_PIPELINE.md](SEMANTIC_PIPELINE.md)): luật ngữ pháp tất định cho tiền/ngày + học máy nhẹ cho 8 danh mục. Phân định rõ 3 nhóm: xử lý chuẩn use case chính (kể cả lỗi STT `"k"` → `"ca"`, ngày lịch cụ thể, `sáng hôm qua`, `bốn lăm nghìn`), đánh dấu cần xác nhận (`null`) cho trường hợp mơ hồ (*hôm trước*, *Cà phê hai mươi lăm*), và giao các ca ngoại lệ cho màn duyệt.
3. **Tại sao AI chạy offline mà vẫn cần server Firebase?**
   - AI offline giúp ghi nhanh, không tốn phí API và bảo vệ riêng tư (âm thanh không rời máy). Server Firebase đảm nhiệm xác thực tài khoản (`uid`), kiểm soát quyền bằng Security Rules và đồng bộ sổ khi đổi máy hoặc dùng nhiều thiết bị.
4. **Bật mạng lại thì máy B có thấy ngay không? Nếu hai máy cùng sửa hoặc mất máy thì sao?**
   - Phụ thuộc kết nối, phiên đăng nhập và việc server chấp nhận batch theo Rules. Metadata (`isFromCache`, `hasPendingWrites`), lỗi ghi và dữ liệu trên B là ba lớp bằng chứng tách biệt. Khi hai máy sửa cùng trường, bản ghi tới server sau cùng thắng; nếu máy A xóa trước rồi máy B gửi sửa cũ, server trả `NOT_FOUND` và B báo *"Khoản ... đã bị xóa"*. Máy mới tải toàn bộ phần đã tới server; khoản chỉ còn chờ trên máy mất sẽ không tự lên cloud.
5. **Làm sao biết mô hình phân loại có ích hơn chỉ dùng từ khóa?**
   - Trên cùng 128 mẫu test tách nhóm tình huống hoàn toàn khỏi train/val, baseline đếm từ khóa đạt **Macro-F1 = 0,772**, trong khi mô hình TFLite `LinearSVC` + L2-norm đạt **0,852** (+8,0 điểm phần trăm) với dung lượng chỉ **79,2 KB** và độ trễ **3–14 ms**.
6. **Tại sao có mục *Thử mẫu âm thanh (Demo)* trong tab Tài khoản?**
   - Trang chủ chỉ giữ 2 thao tác cho người dùng thật là **Ghi bằng giọng nói** (nút chính) và **Nhập tay**. Mục thử mẫu đặt kín đáo ở cuối tab Tài khoản chỉ phục vụ kiểm thử lặp lại kết quả và dự phòng khi môi trường bảo vệ quá ồn.

---

## 5. Dàn ý slide (10 trang) & checklist video dự phòng

| Trang | Tiêu đề slide | Nội dung chính |
|---|---|---|
| 1 | Giới thiệu & bài toán | SpendNote AI — sinh viên chi nhiều món nhỏ, ngại nhập form; giá trị: nói 1 câu → tách khoản → đồng bộ đa máy. |
| 2 | Demo nhanh hành trình người dùng | Ảnh 4 màn hình chính (Trang chủ, Xem lại, Lịch sử, Thống kê/Ngân sách). |
| 3 | Kiến trúc hệ thống & ranh giới riêng tư | Sơ đồ luồng offline AI + Firestore SDK + Cloud Security Rules. |
| 4 | Tầng xử lý ngữ nghĩa 3 tầng | Sherpa-ONNX → `ExpenseParser` → `CategoryClassifier` TFLite; bảng 3 nhóm phạm vi (chính / mơ hồ / ngoài v1.0). |
| 5 | Dữ liệu & đánh giá AI | 800 mô tả chia nhóm, Macro-F1 `0,852` vs baseline `0,772`, 25/25 parser gold, 8/8 WAV giữ riêng, 1 ví dụ lỗi STT (`đổ sang`). |
| 6 | Thiết kế dữ liệu & đồng bộ offline | Schema `transactions` + `budgets`, UUID v4, batched write, `isFromCache`/`hasPendingWrites`, xử lý xung đột & đăng xuất. |
| 7 | Bảo mật phía server | `firestore.rules` theo `uid`, bất biến `createdAt`/`inputSource`, `request.time`, 57/57 kiểm thử Emulator. |
| 8 | Hoàn thiện sản phẩm | Tìm/lọc lịch sử, ngân sách & vượt ngân sách, nhắc 21:00 WorkManager + DataStore, rà soát TalkBack/vùng chạm 48dp. |
| 9 | Đóng gói Release `v1.0` & benchmark | R8 tối ưu còn 56,81 MB (`arm64-v8a` + `x86_64`), sửa lỗi R8 `WorkDatabase_Impl`, RAM đỉnh 272 MB, decode TB 229,8 ms, 0 crash. |
| 10 | Demo trực tiếp & hướng mở rộng | Tóm tắt kịch bản 2 máy; hướng phát triển sau v1.0 (E1: OCR hóa đơn ML Kit, xuất CSV, STT streaming). |

**Checklist quay video dự phòng (2–3 phút, 1080p, quay màn hình 2 AVD đặt cạnh nhau):**
- [ ] Hiện trạng thái ban đầu trên A & B (cùng tài khoản, ngân sách 200.000 đ).
- [ ] Ngắt mạng A, nói câu 2 khoản (hoặc chạy mẫu *Phở và xăng*), chỉ vào màn duyệt & sửa 1 thẻ, bấm **Lưu tất cả** → thấy tổng A tăng +105.000 đ và nhãn *Chờ đồng bộ*, B chưa đổi.
- [ ] Bật mạng A → B tự nhận 2 khoản, hiện phân bổ danh mục & cảnh báo vượt ngân sách (nếu vượt).
- [ ] Sửa 1 khoản trên B → A tự cập nhật tổng.
- [ ] Đăng xuất A, đăng nhập Tài khoản B → sổ trống, công tắc nhắc tắt.
