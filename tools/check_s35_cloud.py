"""v0.5 acceptance with real Firebase, two AVDs and recorded Vietnamese speech through AudioRecord."""
import os
import re
import subprocess
from pathlib import Path
from check_s25_cloud import ROOT, PKG, main


def tap_node(device, node):
    x1,y1,x2,y2 = map(int,re.findall(r"\d+",node.get("bounds")))
    device.shell("input","tap",str((x1+x2)//2),str((y1+y2)//2))
    device.nodes = []


def demo(a,b,documents,record,out):
    a.network(False)
    a.tap("home")
    permission = "android.permission.RECORD_AUDIO"
    granted = permission + ": granted=true" in a.shell("dumpsys","package",PKG)
    a.shell("pm","grant",PKG,permission)
    try:
        run_voice(a,b,documents,record,out)
    finally:
        if not granted:
            a.shell("pm","revoke",PKG,permission)


def run_voice(a,b,documents,record,out):
    env = dict(os.environ, ANDROID_SERIAL=a.serial, ANDROID_HOME=str(Path(a.prefix[0]).resolve().parents[1]))
    feeder = subprocess.Popen(["node", str(ROOT/"tools/feed_s35.cjs")],env=env,
                              stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True)
    try:
        if feeder.stdout.readline().strip() != "ready": raise RuntimeError("Virtual mic unavailable")
        a.tap("mic")
        a.wait(lambda:a.values("mic") == ["Dừng thu"], "real AudioRecord recording")
        feeder.stdin.write("feed\n")
        feeder.stdin.flush()
        if feeder.stdout.readline().strip() != "injected": raise RuntimeError("WAV injection failed")
        a.wait(lambda:len(a.values("card_amount"))==2, "STT to two review cards")
    finally:
        feeder.stdin.close()
        code = feeder.wait(timeout=25)

    assert code == 0
    assert a.values("card_amount") == ["45.000 đ","60.000 đ"]
    raw = a.values("review_transcript")[0]
    assert not documents()
    a.screenshot(out/"review.png")
    record("mic_offline_review",transcript=raw,amounts=[45000,60000],suggestions=a.values("card_detail"))
    # Confirm the fuel category and description even when STT renders 'xăng' as 'sang'.
    tap_node(a,a.matches("edit_card")[1])
    a.type("edit_description","Xang")
    a.tap("edit_category")
    a.wait(lambda:any(n.get("text")=="Di chuyển" for n in a.nodes),"category choices")
    tap_node(a,next(n for n in a.nodes if n.get("text")=="Di chuyển"))
    a.tap("save_expense")
    a.tap("save_group")
    a.wait(lambda:a.values("total")==["Hôm nay · 105.000 đ"],"local total")
    a.history()
    a.wait(lambda:len(a.values("pending"))==2,"both queued")
    b.ledger()
    assert not documents()
    record("offline_atomic",aVnd=105000,bRows=0,cloudRows=0)
    a.network(True)
    for dev in (a,b):
        dev.wait(lambda:len(dev.values("description"))==2 and dev.values("ledger_status")==["Đã đồng bộ"],"two synced rows")
    docs = sorted(documents(),key=lambda d:d["name"])
    assert len(docs)==2
    fields = [d["fields"] for d in docs]
    assert len({f["createdAt"]["timestampValue"] for f in fields})==1
    assert all(f["inputSource"]["stringValue"]=="voice" and len(f)==7 for f in fields)
    assert {(int(f["amountVnd"]["integerValue"]),f["categoryId"]["stringValue"]) for f in fields}=={(45000,"food"),(60000,"transport")}
    ordered = [f["description"]["stringValue"] for f in fields]
    assert a.values("description")==b.values("description")==ordered
    b.screenshot(out/"synced-b.png")
    record("both_devices",totalVnd=105000,documentIds=[d["name"].split("/")[-1] for d in docs],
           commonCreatedAt=fields[0]["createdAt"]["timestampValue"],displayOrder=ordered)



if __name__=="__main__":
    main(demo, ROOT/"artifacts/SpendNote-AI-v0.5.apk", "0.5")
