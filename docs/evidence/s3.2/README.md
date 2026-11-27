# Classifier danh mục
Hồi quy logistic đa lớp học từ 544 mô tả train. Đầu vào là vector nhị phân unigram/bigram xuất hiện trong train cộng tám số đếm từ khóa. Chuẩn hóa Unicode NFC, chữ thường, tách chuỗi chữ/số, giữ dấu tiếng Việt. Mỗi cụm từ khóa khớp nguyên từ được đếm một lần. TFLite thực thi lớp fully connected float32. Nhãn theo thứ tự trong labels.txt, đầu vào ngoài từ vựng và từ khóa dùng Khác.

Chọn C trong 0,3 / 1 / 4 bằng Macro-F1 trên 128 mẫu validation, C = 0,3 đạt 0,870. Trên 128 mẫu test, model đạt 0,815, baseline chọn danh mục có nhiều từ khóa khớp nhất đạt 0,750. Mục tiêu 0,85 còn thiếu 0,035. Lỗi thường gặp nhất là Di chuyển → Giải trí (4 mẫu). [Ma trận nhầm lẫn, nhãn hàng/cột và từng lỗi](classifier.json)

Để tái tạo, cài numpy, scikit-learn 1.6.1, tflite 2.18.0 và flatbuffers 25.2.10 rồi chạy `python tools/train_categories.py`. Mẫu parity lấy cách đều trong tập test. Android chạy Interpreter trực tiếp trên cùng model. [Kiểm thử Android](../../../app/src/androidTest/java/vn/edu/hust/spendnote/CategoryParityTest.kt)
