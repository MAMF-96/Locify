"""Drives an installed APK on a running emulator with taps, the way a person would.

e2e.py case <apk>              one full case against a scripted model server on this computer
e2e.py update <old apk> <version>  the old app must find, download and install <version> from GitHub
"""
import http.server
import json
import re
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "com.aistudio.applet.wvyota"
OUT = Path("e2e-output")
CONCLUSION = "Test answer: Rue Cler, Paris"


def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    return r.stdout if binary else r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")


def shot(name):
    OUT.mkdir(exist_ok=True)
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    xml = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    try:
        return list(ET.fromstring(xml[xml.index("<?xml"):xml.rindex("</hierarchy>") + 12]).iter("node"))
    except (ValueError, ET.ParseError):  # the screen was still moving
        return []


def find(pattern):
    for n in nodes():
        if re.search(pattern, n.get("text")) or re.search(pattern, n.get("content-desc")):
            return [int(x) for x in re.findall(r"\d+", n.get("bounds"))]


def wait(pattern, seconds=60, scroll=False):
    end = time.time() + seconds
    while time.time() < end:
        box = find(pattern)
        if box and box[3] > box[1]:
            return (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
        if scroll:  # the emulator screen is 320x640
            adb("shell", "input", "swipe", "160", *(("250", "160", "450") if scroll == "up" else ("450", "160", "250")), "300")
        time.sleep(1)
    shot("failure")
    raise SystemExit(f"never saw {pattern!r}; on screen: {[n.get('text') for n in nodes() if n.get('text')]}\n"
                     + adb("logcat", "-d", "-t", "150", "*:E"))


def tap(pattern, seconds=60, scroll=False):
    x, y = wait(pattern, seconds, scroll)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1)


def type_into(label, text):
    tap(label, scroll=True)
    adb("shell", "input", "text", text)
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")
    time.sleep(1)


def run(script, *args):
    return "run_script", {"script": script, "args": list(args)}


FINISH = "finish", {"conclusion": CONCLUSION, "lat": 48.8566, "lon": 2.3062, "radius_m": 60, "reasoning": "Scripted.",
                    "missing": "Everything; this is a test.", "confidence": {"city": "high"}, "evidence_image": "evidence.jpg"}
# (tool call, what its output must contain)
SCRIPT = [
    (run("intake.py", "photo.jpg", "--out-dir", "intake"), "exit code 0"),
    (("read_file", {"path": "intake/intake.md"}), "48.85"),  # the GPS position survived the file picker
    (("view_image", {"path": "photo.jpg"}), "1200x800"),
    (run("ocr.py", "photo.jpg"), "CLER"),
    (run("match.py", "rank", "--query", "photo.jpg", "--images", ".", "--method", "both"), "exit code 0"),
    (run("tiles.py", "fetch", "48.8566,2.3062", "--radius", "1", "--zoom", "17", "--out", "evidence.jpg"), "exit code 0"),
    (run("board.py", "init", "--photo", "photo.jpg"), "exit code 0"),
    (run("board.py", "add", "Cler", "--level", "point", "--bbox", "48.855,2.305,48.858,2.308"), "exit code 0"),
    (run("board.py", "clue", "sign", "--kind", "text", "--status", "read", "--file", "photo.jpg"), "exit code 0"),
    (run("board.py", "evidence", "--clue", "K1", "--for", "Cler:5", "--why", "sign", "--file", "photo.jpg"), "exit code 0"),
    (FINISH, None),
    (FINISH, None),
]

QUICK = "Quick estimate: Paris"
QUICK_SCRIPT = [("view_image", {"path": "photo.jpg", "box": [100, 280, 1000, 520]}),
                ("finish", {"conclusion": QUICK, "lat": 48.86, "lon": 2.3, "radius_m": 5000, "reasoning": "Scripted.", "missing": "All of it."})]


class Model(http.server.BaseHTTPRequestHandler):
    step = 0
    log = []

    def reply(self, body):
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        self.reply({"data": [{"id": "mock"}]})

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        outputs = [m["content"] for m in request["messages"] if m["role"] == "tool"]
        if not any(t["function"]["name"] == "run_script" for t in request["tools"]):
            assert "48.85" in json.dumps(request["messages"]), "the GPS position is missing from the quick request"
            (name, args) = QUICK_SCRIPT[min(len(outputs), 1)]
            return self.call(name, args, len(outputs))
        Model.log = outputs
        (name, args) = SCRIPT[min(len(outputs), len(SCRIPT) - 1)][0]
        self.call(name, args, len(outputs))

    def call(self, name, args, n):
        call = {"id": f"c{n}", "type": "function", "function": {"name": name, "arguments": json.dumps(args)}}
        self.reply({"choices": [{"finish_reason": "tool_calls", "message": {"role": "assistant", "content": f"Step {n + 1}", "tool_calls": [call]}}],
                    "usage": {"total_tokens": 1000}})

    def log_message(self, *a):
        pass


def photo():
    from PIL import Image, ImageDraw, ImageFont
    im = Image.new("RGB", (1200, 800), "white")
    ImageDraw.Draw(im).text((120, 300), "RUE CLER", "black", ImageFont.load_default(180))
    ex = Image.Exif()
    ex[0x8825] = {1: "N", 2: (48.0, 51.0, 23.8), 3: "E", 4: (2.0, 18.0, 22.3)}
    im.save("rue.jpg", exif=ex)


def start(apk):
    print(adb("install", "-r", apk).strip())
    adb("logcat", "-c")
    adb("shell", "am", "start", "-W", "-n", f"{PKG}/com.geosleuth.MainActivity")


def case(apk):
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 8080), Model)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    adb("reverse", "tcp:8080", "tcp:8080")
    photo()
    adb("push", "rue.jpg", "/sdcard/Download/rue.jpg")
    adb("shell", "content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary")
    start(apk)
    tap("^Set up model$")
    tap("^OpenAI-compatible server$")
    type_into("^Server address$", "http://127.0.0.1:8080/v1")
    type_into("^Model$", "mock")
    tap("^Save and test$", scroll=True)
    wait("accepts the key", 30, scroll=True)
    shot("1-settings")
    tap("^Back$")
    tap("^New case$")
    wait(r"^rue\.jpg")
    shot("2-picker")
    box = find(r"^rue\.jpg")
    adb("shell", "input", "tap", str((box[0] + box[2]) // 2), str(box[3] - 6))  # the name; the picture opens a preview
    wait("already know", 120)  # first start of Python
    shot("3-new")
    tap("I took this photo", scroll=True)
    tap("^Quick answer$", scroll=True)
    begin = time.time()
    tap("(?i)^allow$", 20)
    wait(re.escape(QUICK), 120)
    print(f"quick answer after {time.time() - begin:.0f} s")
    shot("4-quick")
    wait("not checked", 20, scroll=True)
    tap("^Full investigation$", scroll=True)
    shot("5-running")
    wait(re.escape(CONCLUSION), 400, scroll="up")
    shot("6-answer")
    wait("^Board check", 20, scroll=True)
    bad = [(want, got[:3000]) for (_, want), got in zip(SCRIPT, Model.log) if want and want not in got]
    (OUT / "tool-output.txt").write_text("\n\n=====\n".join(Model.log))
    for want, got in bad:
        print(f"--- expected {want!r} in:\n{got}")
    if bad or len(Model.log) < len(SCRIPT) - 2:
        raise SystemExit(f"{len(bad)} tool outputs were wrong, {len(Model.log)} seen")
    print("full case passed:", len(Model.log), "tool calls")


def update(apk, version):
    start(apk)
    adb("shell", "appops", "set", PKG, "REQUEST_INSTALL_PACKAGES", "allow")
    wait(rf"Version {re.escape(version)} is available", 60)
    shot("1-available")
    tap("^Download$")
    tap("^Install$", 300)
    shot("2-installer")
    tap("(?i)^(update|install)$", 60)
    for _ in range(60):
        if f"versionName={version}" in adb("shell", "dumpsys", "package", PKG):
            print("updated to", version)
            return
        time.sleep(2)
    shot("failure")
    raise SystemExit("the update was not installed")


{"case": case, "update": update}[sys.argv[1]](*sys.argv[2:])
