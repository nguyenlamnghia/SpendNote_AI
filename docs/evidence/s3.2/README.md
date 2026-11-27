# Classifier danh mục

Mô hình `LinearSVC` đa lớp học từ 544 mô tả train trên chia tập cố định theo nhóm tình huống (`datasets/classifier.csv`). Đầu vào là vector nhị phân unigram/bigram xuất hiện trong train cộng tám số đếm từ khóa miền, sau đó chuẩn hóa L2 theo từng câu để loại trừ chênh lệch độ dài câu. Chuẩn hóa Unicode NFC, chữ thường, tách chuỗi chữ/số, giữ dấu tiếng Việt. TFLite thực thi một lớp `FULLY_CONNECTED` float32 duy nhất (`category.tflite`). Nhãn theo thứ tự trong `labels.txt`, đầu vào ngoài từ vựng và từ khóa dùng `other` (Khác).

Chọn siêu tham số `C` trong `[0.1, 0.3, 0.5, 1.0, 2.0]` bằng Macro-F1 trên 128 mẫu validation (`C = 0.5` đạt **0,869**). Trên 128 mẫu test giữ nguyên, model đạt **Macro-F1 = 0,852** (vượt mục tiêu **≥ 0,85**), cao hơn baseline từ khóa **0,772** (+7,9 điểm phần trăm). [Ma trận nhầm lẫn, nhãn hàng/cột và từng lỗi](classifier.json)

Để tái tạo, cài `numpy`, `scikit-learn 1.6.1`, `tflite 2.18.0` và `flatbuffers 25.2.10` rồi chạy `python tools/train_categories.py`. Mẫu parity lấy cách đều trong tập test. Android chạy `Interpreter` trực tiếp trên cùng model và khớp **10/10** với Python. [Kiểm thử Android](../../../app/src/androidTest/java/vn/edu/hust/spendnote/CategoryParityTest.kt)
