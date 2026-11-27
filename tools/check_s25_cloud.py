"""Drive two Android AVDs against SpendNote's real Firebase project (opt-in S2.5 acceptance)."""
import argparse
import hashlib
import json
import re
import secrets
import subprocess
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
PKG = "vn.edu.hust.spendnote"
PROJECT = "spendnote-ai-hust-261126"
APK = ROOT / "artifacts/SpendNote-AI-v0.1.apk"


def request(url, method, data=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = Request(url, data=json.dumps(data).encode() if data is not None else None,
                  headers=headers, method=method)
    signup = "accounts:signUp?" in url
    attempts = 5 if method == "GET" or signup or "accounts:signInWithPassword?" in url else 1
    for attempt in range(attempts):
        try:
            with urlopen(req, timeout=30) as res:
                return json.loads(res.read() or b"{}")
        except HTTPError as error:
            message = json.loads(error.read())["error"]["message"]
            if signup and attempt and message == "EMAIL_EXISTS":
                # A prior request may have succeeded before its response was lost.
                return request(url.replace("accounts:signUp?", "accounts:signInWithPassword?"), method, data)
            raise RuntimeError(f"Cloud returned {error.code}: {message}") from None
        except (URLError, ConnectionError, TimeoutError):
            if attempt + 1 == attempts:
                raise
            print(f"Transient cloud connection error, retry {attempt + 1}", flush=True)
            time.sleep(2 ** attempt)


class Device:
    def __init__(self, adb, serial):
        self.prefix = [adb, "-s", serial]
        self.serial = serial
        self.nodes = []

    def run(self, *args, timeout=60):
        try:
            proc = subprocess.run(self.prefix + list(args), capture_output=True, timeout=timeout)
        except subprocess.TimeoutExpired:
            raise RuntimeError(f"{self.serial}: timed out in ADB {args[0]}") from None
        if proc.returncode:
            # Input arguments can contain the ephemeral account password.
            raise RuntimeError(f"{self.serial}: ADB {args[0]} failed: {proc.stderr.decode(errors='replace')[:200]}")
        return proc.stdout

    def shell(self, *args):
        return self.run("shell", *args).decode("utf-8", errors="replace").strip()

    def installed(self):
        return "package:" + PKG in self.shell("pm", "list", "packages", PKG).splitlines()

    def start(self):
        self.shell("am", "start", "-W", "-n", PKG + "/.MainActivity")
        self.nodes = []

    def tree(self):
        data = self.run("exec-out", "uiautomator", "dump", "/dev/tty", timeout=55)
        start, end = data.find(b"<?xml"), data.find(b"</hierarchy>")
        if start < 0 or end < 0:
            self.nodes = []
            return
        self.nodes = list(ElementTree.fromstring(data[start:end + 12]).iter("node"))

    def matches(self, name):
        return [node for node in self.nodes if node.get("resource-id") == PKG + ":id/" + name]

    def values(self, name):
        return [n.get("text") for n in self.matches(name)]

    def wait(self, check, label, seconds=100):
        limit = time.monotonic() + seconds
        while time.monotonic() < limit:
            self.tree()
            if check():
                return
            message = self.values("message")
            if message and self.matches("password") and self.matches("submit"):
                raise RuntimeError(f"{self.serial}: authentication: {message}")
            time.sleep(.25)
        raise RuntimeError(f"{self.serial}: timed out at {label}; title={self.values('title')}, "
                           f"status={self.values('ledger_status')}, error={self.values('write_error')}")

    def tap(self, name):
        if not self.matches(name):
            self.wait(lambda: bool(self.matches(name)), name)
        node = self.matches(name)[0]
        if node.get("enabled") != "true":
            raise RuntimeError(f"{self.serial}: disabled {name}")
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        self.shell("input", "tap", str((x1+x2)//2), str((y1+y2)//2))
        self.nodes = []

    def type(self, name, value):
        if not re.fullmatch(r"[a-zA-Z0-9.@_-]+", value):
            raise ValueError("Test input must be safe for Android input text")
        self.wait(lambda: bool(self.matches(name)), name)
        previous = self.values(name)[0]
        self.tap(name)
        self.wait(lambda: any(n.get("focused") == "true" for n in self.matches(name)), "focus " + name)
        if previous:
            self.shell("input", "keyevent", "123", *(["67"] * len(previous)))
        self.shell("input", "text", value)
        def filled():
            values = self.values(name)
            if values == [value]:
                return True
            return name == "password" and any(len(s) == len(value) and set(s) <= {"•", "*", "●"} for s in values)
        self.wait(filled, "correct input length/content for " + name, 15)
        if "mInputShown=true" in self.shell("dumpsys", "input_method"):
            self.shell("input", "keyevent", "4")
        self.nodes = []

    def login(self, email, password):
        self.start()
        self.wait(lambda: bool(self.matches("password")), "signed-out start")
        self.type("email", email)
        self.type("password", password)
        self.tap("submit")
        self.wait(lambda: self.values("email") == [email] and bool(self.matches("add_expense")), "signed-in home")

    def history(self):
        self.tap("history")
        self.wait(lambda: self.values("title") == ["Lịch sử"], "history")

    def ledger(self, amount=None, pending=False):
        def correct():
            status = " ".join(self.values("ledger_status"))
            if amount is None:
                return not self.matches("description") and status == "Sổ chưa có khoản chi."
            label = "Chờ đồng bộ" if pending else "Đã đồng bộ"
            return (self.values("amount") == [f"{amount:,} đ".replace(",", ".")]
                    and self.values("description") == ["S25-cloud"] and label in status)
        self.wait(correct, f"one ledger row {amount}, pending={pending}" if amount else "confirmed empty ledger")

    def create(self, amount):
        self.tap("home")
        self.tap("add_expense")
        self.type("edit_amount", str(amount))
        self.type("edit_description", "S25-cloud")
        self.tap("save_expense")
        self.history()

    def edit(self, amount):
        self.tap("description")
        self.type("edit_amount", str(amount))
        self.tap("save_expense")

    def network(self, enabled):
        for service in ("wifi", "data"):
            self.shell("svc", service, "enable" if enabled else "disable")
        expected = time.monotonic() + 65
        while time.monotonic() < expected:
            connectivity = self.shell("dumpsys", "connectivity")
            online = bool(re.search(r"Active default network:\s*\d+", connectivity, re.I))
            if online == enabled:
                return
            time.sleep(1)
        raise RuntimeError(f"{self.serial}: Android default network did not change")

    def screenshot(self, path):
        png = self.run("exec-out", "screencap", "-p")
        if not png.startswith(b"\x89PNG"):
            raise RuntimeError("Expected PNG capture")
        path.write_bytes(png)


def main(voice_demo=None, apk=APK, version="0.1"):
    if not __debug__:
        raise RuntimeError("Run with Python assertions enabled to verify the acceptance criteria")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--a", required=True)
    parser.add_argument("--b", required=True, help="Dedicated test AVD with no SpendNote package installed")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.a == args.b:
        raise ValueError("Two independent AVDs are required")
    a, b = (Device(args.adb, serial) for serial in (args.a, args.b))
    config = json.loads((ROOT / "app/google-services.json").read_text(encoding="utf-8-sig"))
    if config["project_info"]["project_id"] != PROJECT:
        raise ValueError("Expected the SpendNote Firebase project")
    key = next(c for c in config["client"] if c["client_info"]["android_client_info"]["package_name"] == PKG)["api_key"][0]["current_key"]
    services = {}
    devices = {}
    display_timeouts = {}
    for dev in (a, b):
        if dev.shell("getprop", "ro.kernel.qemu") != "1" or dev.shell("getprop", "sys.boot_completed") != "1":
            raise ValueError(f"{dev.serial} must be a booted AVD")
        services[dev] = {svc: dev.shell("settings", "get", "global", setting)
                         for svc, setting in [("wifi", "wifi_on"), ("data", "mobile_data")]}
        if any(s not in ("0", "1") for s in services[dev].values()):
            raise ValueError("Unable to determine original network settings")
        display_timeouts[dev] = dev.shell("settings", "get", "system", "screen_off_timeout")
        avd = dev.run("emu", "avd", "name").decode().splitlines()
        devices[dev.serial] = {"avd": avd[0] if avd else dev.shell("getprop", "ro.product.model"),
                               "api": dev.shell("getprop", "ro.build.version.sdk"),
                               "abi": dev.shell("getprop", "ro.product.cpu.abi")}
    # Clearing B later is safe only because this run owns its installation and its entire test ledger.
    if b.installed():
        raise ValueError("Use a clean B so the fresh-install check preserves existing data")
    if a.installed():
        a.start()
        a.wait(lambda: bool(a.matches("password")), "A must be signed out before the test", 15)
    args.output.mkdir(parents=True, exist_ok=True)
    email = "s25" + secrets.token_hex(8) + "@example.test"
    password = str(secrets.randbelow(9 * 10**19) + 10**19)
    auth_base = "https://identitytoolkit.googleapis.com/v1/accounts:"
    result = {"startedUtc": datetime.now(timezone.utc).isoformat(), "project": PROJECT, "devices": devices,
              "apkSha256": hashlib.sha256(apk.read_bytes()).hexdigest(), "cases": []}
    def record(case, **observed):
        result["cases"].append({"case": case, **observed})
        print(case, observed, flush=True)
    credentials = None
    installed_b = False
    changed_network = set()
    try:
        for dev in (a, b):
            dev.shell("settings", "put", "system", "screen_off_timeout", "1800000")
            if "Success" not in dev.run("install", "-r", str(apk), timeout=150).decode():
                raise RuntimeError("APK installation failed")
            installed_b |= dev is b
            dev.shell("input", "keyevent", "KEYCODE_WAKEUP")
            dev.shell("wm", "dismiss-keyguard")
            dev.start()
            dev.wait(lambda: bool(dev.matches("submit") and dev.matches("password")), "login form")
            assert re.search(r"(?m)^\s*versionName=" + re.escape(version) + r"\s*$", dev.shell("dumpsys", "package", PKG))
            base = dev.shell("pm", "path", PKG).removeprefix("package:")
            assert dev.shell("sha256sum", base).split()[0] == result["apkSha256"]
        credentials = request(auth_base+"signUp?key="+key, "POST", {"email":email,"password":password,"returnSecureToken":True})
        token = credentials["idToken"]
        collection = f"https://firestore.googleapis.com/v1/projects/{PROJECT}/databases/(default)/documents/users/{credentials['localId']}/transactions"
        def documents():
            return request(collection, "GET", token=token).get("documents", [])
        def server(amount, identity=None):
            docs = documents()
            if amount is None:
                assert docs == [], "Unexpected cloud document"
                return
            assert len(docs) == 1 and int(docs[0]["fields"]["amountVnd"]["integerValue"]) == amount
            doc_id = docs[0]["name"].rsplit("/",1)[1]
            assert uuid.UUID(doc_id).version == 4 and (identity is None or doc_id == identity)
            return doc_id
        check = request(auth_base+"signInWithPassword?key="+key, "POST",
                        {"email": email, "password": password, "returnSecureToken": True})
        if check["localId"] != credentials["localId"]:
            raise RuntimeError("Test account identity mismatch")
        for dev in (a, b):
            print("Signing in on", dev.serial, flush=True)
            dev.login(email, password)
            dev.history()
            dev.ledger()
        record("both_online_empty", documents=0)
        if voice_demo:
            changed_network.add(a)
            voice_demo(a, b, documents, record, args.output)
            return
        changed_network.add(a)
        a.network(False)
        a.create(45000)
        a.ledger(45000, pending=True)
        a.shell("am", "force-stop", PKG)
        a.start()
        a.history()
        a.ledger(45000, pending=True)
        b.ledger()
        server(None)
        a.screenshot(args.output / "a-offline.png")
        record("offline_restart", aVnd=45000, bRows=0, cloudRows=0)
        a.tap("account")
        a.tap("logout")
        a.wait(lambda: bool(a.matches("cancel")), "pending logout")
        a.tap("cancel")
        a.wait(lambda: a.values("email") == [email] and bool(a.matches("logout")), "cancelled logout")
        record("cancel_wait", sameSession=True)
        a.history()
        start = time.monotonic()
        a.network(True)
        b.ledger(45000)
        elapsed = round((time.monotonic()-start)*1000)
        a.ledger(45000)
        identity = server(45000)
        b.screenshot(args.output / "b-synced.png")
        record("a_to_b", rows=1, amountVnd=45000, documentId=identity, observedMs=elapsed)
        if b.shell("pm", "clear", PKG) != "Success":
            raise RuntimeError("Could not reset the newly installed B app for the clean-login check")
        b.login(email,password)
        b.history()
        b.ledger(45000)
        record("clean_b_login", rows=1, amountVnd=45000)
        b.edit(60000)
        b.ledger(60000)
        a.ledger(60000)
        server(60000,identity)
        record("b_to_a_edit", bothVnd=60000)
        a.network(False)
        a.edit(70000)
        a.ledger(70000,pending=True)
        b.edit(80000)
        b.ledger(80000)
        server(80000,identity)
        a.network(True)
        a.ledger(70000)
        b.ledger(70000)
        server(70000,identity)
        record("same_field", bCommittedFirstVnd=80000, aQueuedLastVnd=70000, bothFinalVnd=70000)
        changed_network.add(b)
        b.network(False)
        b.tap("description")
        b.type("edit_amount","90000")
        a.tap("description")
        a.tap("delete_expense")
        a.tap("save_expense")
        a.ledger()
        server(None)
        b.tap("save_expense")
        b.ledger(90000,pending=True)
        b.network(True)
        b.wait(lambda: any("đã bị xóa" in s for s in b.values("write_error")), "stale update rejected")
        b.ledger()
        a.ledger()
        server(None)
        b.screenshot(args.output / "b-deleted.png")
        b.tap("dismiss_write")
        record("edit_after_delete", staleVnd=90000, bothRows=0, cloudRows=0, reportedDeleted=True)
        a.network(False)
        a.create(12000)
        a.ledger(12000,pending=True)
        a.tap("account")
        a.tap("logout")
        a.wait(lambda: bool(a.matches("cancel")), "logout waiting for write")
        b.ledger()
        a.network(True)
        a.wait(lambda: bool(a.matches("password")), "logout completed")
        b.ledger(12000)
        server(12000)
        record("finish_wait", aSignedOut=True, bVnd=12000)
    finally:
        try:
            for dev in changed_network:
                for svc, original in services[dev].items():
                    dev.shell("svc", svc, "enable" if original == "1" else "disable")
            if credentials:
                # On a failed UI assertion, leave A signed out of our temporary account.
                a.shell("am", "force-stop", PKG)
                a.start()
                a.wait(lambda: bool(a.matches("password") or a.matches("account")), "restore A session")
                if a.values("email") == [email]:
                    a.tap("account")
                    a.tap("logout")
                    a.wait(lambda: bool(a.matches("password")), "signed out of test account")
        finally:
            try:
                if credentials:
                    recent = request(auth_base+"signInWithPassword?key="+key, "POST",
                                     {"email": email, "password": password, "returnSecureToken": True})
                    if recent["localId"] != credentials["localId"]:
                        raise RuntimeError("Refusing cleanup: temporary UID changed")
                    token = recent["idToken"]
                    for doc in documents():
                        request("https://firestore.googleapis.com/v1/"+doc["name"],"DELETE",token=token)
                    if documents():
                        raise RuntimeError("Temporary ledger cleanup incomplete")
                    request(auth_base+"delete?key="+key,"POST",{"idToken":token})
                    result["cloudFixtureRemoved"] = True
            finally:
                if installed_b:
                    b.run("uninstall", PKG)
                for dev, original in display_timeouts.items():
                    if original == "null":
                        dev.shell("settings", "delete", "system", "screen_off_timeout")
                    else:
                        dev.shell("settings", "put", "system", "screen_off_timeout", original)
                result["finishedUtc"] = datetime.now(timezone.utc).isoformat()
                (args.output/"results.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")


if __name__ == "__main__":
    main()
