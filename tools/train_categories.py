"""Train on the frozen group splits. Requires numpy, scikit-learn, flatbuffers and tflite."""
import csv
import json
import re
import unicodedata
from pathlib import Path

import flatbuffers
import numpy as np
import tflite as tf
from sklearn.metrics import confusion_matrix, f1_score
from sklearn.svm import LinearSVC

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/assets/classifier"
REPORT = ROOT / "docs/evidence/s3.2"
# General domain terms, shared by the keyword baseline and classifier.
SEEDS = {
    "food": "ăn|uống|cơm|phở|bún|bánh|trà|cà phê|mì|cháo|chè|nước ngọt|thịt|rau|gạo|trái cây|sữa|trứng|bữa|đồ ăn|buffet|quán|hải sản|kem|nước ép|lẩu",
    "transport": "xe|xăng|tàu|phanh|lốp|săm|taxi|bus|buýt|grab|sân bay|chuyến bay|máy bay|ga|đường bộ|trạm thu phí|bến|phà|gửi xe|nhớt|cao tốc|đi lại",
    "shopping": "áo|quần|váy|giày|dép|ví|balo|ba lô|mũ|nón|điện thoại|máy tính|son|mỹ phẩm|tai nghe|túi xách|thắt lưng|kính mát|đồng hồ|phụ kiện|trang sức|đầm|thời trang|bàn phím|chuột",
    "education": "học|thi|sách|giáo trình|tài liệu|lớp|bút|vở|trường|thư viện|khóa luận|đồ án|luận văn|bảng điểm|giảng|ôn tập|gia sư|bài tập|từ điển|phúc khảo",
    "health": "khám|thuốc|bệnh|bác sĩ|y tế|viện|xét nghiệm|điều trị|trị liệu|sức khỏe|tiêm|máu|nha khoa|răng|chụp phim|nhiệt kế|sơ cứu|vết thương|vitamin|khớp",
    "entertainment": "chơi|phim|nhạc|bóng đá|bơi|cầu lông|bi da|giải trí|game|công viên|tham quan|bảo tàng|xiếc|kịch|truyện tranh|thể thao|dã ngoại|cắm trại|biểu diễn|du lịch|xem|karaoke",
    "housing": "nhà|trọ|tiền phòng|thuê phòng|điện nước|sinh hoạt|chung cư|căn hộ|wifi|máy lạnh|điều hòa|bếp|vệ sinh phòng|thang máy|tiền điện|vòi|cống|dọn phòng|tiền mạng|bồn cầu|chủ nhà",
    "other": "quỹ|quyên góp|từ thiện|ủng hộ|ngân hàng|chuyển khoản|công chứng|giấy tờ|mừng|lì xì|phúng|hộ chiếu|đoàn phí|thú cưng|cho mèo|cho chó|căn cước|bưu điện|nạp thẻ|sinh nhật|công đức|tiền boa"
}


def tokens(text):
    return re.findall(r"[^\W_]+", unicodedata.normalize("NFC", text.lower()))


def features(text):
    words = tokens(text)
    grams = set(words) | {" ".join(pair) for pair in zip(words, words[1:])}
    sentence = " " + " ".join(words) + " "
    hits = [sum(" " + term + " " in sentence for term in terms.split("|")) for terms in SEEDS.values()]
    return grams, hits


def vector(b, start, offsets):
    start(b, len(offsets))
    for offset in reversed(offsets):
        b.PrependUOffsetTRelative(offset)
    return b.EndVector()


def export(weights, bias):
    b = flatbuffers.Builder(1024)
    buffers = []
    for data in [None, weights, bias]:
        raw = b.CreateByteVector(data.astype("<f4").tobytes()) if data is not None else None
        tf.BufferStart(b)
        if raw is not None:
            tf.BufferAddData(b, raw)
        buffers.append(tf.BufferEnd(b))
    classes, width = weights.shape
    tensors = []
    for name, shape, buf in [("features", [1,width],0), ("weights",[classes,width],1),
                              ("bias",[classes],2), ("logits",[1,classes],0)]:
        dims = b.CreateNumpyVector(np.array(shape, np.int32))
        title = b.CreateString(name)
        tf.TensorStart(b)
        tf.TensorAddShape(b,dims)
        tf.TensorAddName(b,title)
        tf.TensorAddBuffer(b,buf)
        tensors.append(tf.TensorEnd(b))
    tf.FullyConnectedOptionsStart(b)
    options = tf.FullyConnectedOptionsEnd(b)
    ins = b.CreateNumpyVector(np.array([0,1,2], np.int32))
    outs = b.CreateNumpyVector(np.array([3], np.int32))
    tf.OperatorStart(b)
    tf.OperatorAddInputs(b,ins)
    tf.OperatorAddOutputs(b,outs)
    tf.OperatorAddBuiltinOptionsType(b,tf.BuiltinOptions.FullyConnectedOptions)
    tf.OperatorAddBuiltinOptions(b,options)
    op = tf.OperatorEnd(b)
    ops = vector(b,tf.SubGraphStartOperatorsVector,[op])
    ts = vector(b,tf.SubGraphStartTensorsVector,tensors)
    inp = b.CreateNumpyVector(np.array([0], np.int32))
    tf.SubGraphStart(b)
    tf.SubGraphAddInputs(b,inp)
    tf.SubGraphAddOutputs(b,outs)
    tf.SubGraphAddTensors(b,ts)
    tf.SubGraphAddOperators(b,ops)
    graph = tf.SubGraphEnd(b)
    tf.OperatorCodeStart(b)
    tf.OperatorCodeAddBuiltinCode(b,tf.BuiltinOperator.FULLY_CONNECTED)
    tf.OperatorCodeAddDeprecatedBuiltinCode(b,tf.BuiltinOperator.FULLY_CONNECTED)
    code = tf.OperatorCodeEnd(b)
    graphs = vector(b,tf.ModelStartSubgraphsVector,[graph])
    codes = vector(b,tf.ModelStartOperatorCodesVector,[code])
    bufs = vector(b,tf.ModelStartBuffersVector,buffers)
    tf.ModelStart(b)
    tf.ModelAddVersion(b,3)
    tf.ModelAddSubgraphs(b,graphs)
    tf.ModelAddOperatorCodes(b,codes)
    tf.ModelAddBuffers(b,bufs)
    b.Finish(tf.ModelEnd(b), file_identifier=b"TFL3")
    (OUT/"category.tflite").write_bytes(bytes(b.Output()))


def save(path, value):
    path.write_text(json.dumps(value,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")


def main():
    OUT.mkdir(exist_ok=True, parents=True)
    REPORT.mkdir(exist_ok=True, parents=True)
    with (ROOT/"datasets/classifier.csv").open(encoding="utf-8") as f:
        rows = list(csv.DictReader(f))
    labels = list(SEEDS)
    vocab = sorted(set.union(*(features(r["text"])[0] for r in rows if r["split"] == "train")))
    indices = {word:i for i,word in enumerate(vocab)}
    def dataset(split):
        examples = [r for r in rows if r["split"] == split]
        x = np.zeros((len(examples),len(vocab)+len(labels)),np.float32)
        for line,r in enumerate(examples):
            words,hits = features(r["text"])
            for w in words:
                if w in indices:
                    x[line,indices[w]]=1
            x[line,len(vocab):]=hits
        norms = np.linalg.norm(x, axis=1, keepdims=True)
        x = np.divide(x, norms, out=np.zeros_like(x), where=norms > 0)
        return examples,x,np.array([labels.index(r["category_id"]) for r in examples])
    _,x,y=dataset("train")
    _,v,vy=dataset("val")
    candidates=[LinearSVC(C=c,max_iter=2000).fit(x,y) for c in [0.1,0.3,0.5,1.0,2.0]]
    model=max(candidates,key=lambda m:f1_score(vy,m.predict(v),average="macro"))
    rows_test,t,ty=dataset("test")
    pred=np.where(t.any(axis=1), model.predict(t), labels.index("other"))
    scores=t[:,len(vocab):]
    base=np.where(scores.max(axis=1)>0,scores.argmax(axis=1),labels.index("other"))
    export(model.coef_,model.intercept_)
    (OUT/"labels.txt").write_text("\n".join(labels)+"\n",encoding="utf-8")
    (OUT/"vocab.txt").write_text("\n".join(vocab)+"\n",encoding="utf-8")
    save(OUT/"keywords.json",{k:v.split("|") for k,v in SEEDS.items()})
    report={"labels":labels,"C":model.C,"valMacroF1":f1_score(vy,model.predict(v),average="macro"),
            "testMacroF1":f1_score(ty,pred,average="macro"),"baselineMacroF1":f1_score(ty,base,average="macro"),
            "confusion":confusion_matrix(ty,pred).tolist(),"baselineConfusion":confusion_matrix(ty,base).tolist(),
            "errors":[{"text":r["text"],"actual":labels[a],"predicted":labels[b]} for r,a,b in zip(rows_test,ty,pred) if a!=b]}
    save(REPORT/"classifier.json",report)
    parity=[{"text":rows_test[i]["text"],"label":labels[pred[i]]} for i in np.linspace(0,len(ty)-1,10,dtype=int)]
    save(ROOT/"app/src/androidTest/assets/category-parity.json",parity)
    print(report["testMacroF1"],report["baselineMacroF1"])


if __name__=="__main__":
    main()
