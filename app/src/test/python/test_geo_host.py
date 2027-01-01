"""Desktop checks for the Android host layer. Needs Python 3.10+, numpy, pillow and pytest; no network."""
import http.server
import io
import json
import subprocess
import sys
import threading
import time
from pathlib import Path

import pytest
from PIL import Image

MAIN = Path(__file__).parents[2] / "main"
SKILL = MAIN / "assets/geo-sleuth"
sys.path.insert(0, str(MAIN / "python"))
import geo_host  # noqa: E402


@pytest.fixture(autouse=True)
def host(tmp_path):
    geo_host.setup(str(SKILL), str(tmp_path / "models"))


@pytest.fixture
def server():
    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            code = {"/ok": 200, "/moved": 302, "/out": 302, "/slow": 200}.get(self.path, 404)
            self.send_response(code)
            if code == 302:
                self.send_header("Location", "/ok" if self.path == "/moved" else "http://example.com/")
            self.end_headers()
            try:
                for _ in range(100 if self.path == "/slow" else 1):
                    self.wfile.write(b"body")
                    self.wfile.flush()
                    time.sleep(0.05 if self.path == "/slow" else 0)
            except OSError:
                pass

        def do_POST(self):
            self.send_response(200)
            self.end_headers()
            self.wfile.write(self.rfile.read(int(self.headers["Content-Length"])))

        def log_message(self, *_):
            pass
    s = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{s.server_port}"
    s.shutdown()


def run(script, *args, cwd, timeout=60):
    return json.loads(geo_host.run(script, args, str(cwd), timeout))


def curl(*args, **kw):
    return subprocess.run(["curl", "-q", *args], capture_output=True, **kw)


def test_script_output_and_exit_codes(tmp_path):
    assert "Japan" in run("clues.py", "lookup", "calling-code", "+81", cwd=tmp_path)["output"]
    bad = run("board.py", "rank", cwd=tmp_path)
    assert bad["code"] == 1 and "board.json" in bad["output"]
    assert run("board.py", "no-such-command", cwd=tmp_path)["code"] == 2


def test_board_starts_sibling_scripts(tmp_path):
    (tmp_path / "crop.jpg").write_bytes(b"x")
    assert run("board.py", "init", "--photo", "p.jpg", cwd=tmp_path)["code"] == 0
    r = run("board.py", "apply", "--kind", "plate", "--value", "粤B", "--file", "crop.jpg", cwd=tmp_path)
    assert r["code"] == 0, r["output"]
    assert json.loads((tmp_path / "board.json").read_text("utf-8"))["candidates"]


def test_intake_runs_children_in_threads(tmp_path):
    Image.effect_noise((800, 600), 60).convert("RGB").save(tmp_path / "p.jpg")
    r = run("intake.py", "p.jpg", "--out-dir", "intake", "--no-rev", "--no-ocr", cwd=tmp_path)
    assert r["code"] == 0, r["output"]
    assert len(list((tmp_path / "intake/edges").iterdir())) >= 8
    assert json.loads((tmp_path / "intake/intake.json").read_text("utf-8"))["result"] == "ok"


def test_unknown_programs_and_scripts_fail(tmp_path):
    with pytest.raises(FileNotFoundError):
        subprocess.run(["sh", "-c", "true"])
    with pytest.raises(FileNotFoundError):
        geo_host.run("../../python/geo_host.py", [], str(tmp_path))


def test_curl_matches_what_the_scripts_expect(server, tmp_path):
    assert curl("-s", server + "/ok").stdout == b"body"
    assert curl("-fsSL", server + "/moved").stdout == b"body"
    assert curl("-s", server + "/moved").stdout == b"body" and curl("-s", "-w", "\n%{http_code}", server + "/moved").stdout.endswith(b"302")
    assert curl("-fsS", server + "/none").returncode == 22
    assert curl("-s", server + "/none").returncode == 0
    assert curl("-s", "-o", str(tmp_path / "f"), server + "/ok").stdout == b"" and (tmp_path / "f").read_bytes() == b"body"
    assert curl("-s", "--data-urlencode", "data=a b&c", server + "/").stdout == b"data=a+b%26c"
    assert curl("-s", "http://127.0.0.1:1/").returncode == 7


def test_only_https_leaves_the_device(server):
    assert curl("-s", "http://example.com/").returncode == 7
    assert curl("-sL", server + "/out").returncode == 7
    assert curl("-s", "file:///etc/passwd").returncode == 7


def _script(monkeypatch, tmp_path, code):
    d = tmp_path / "skill/scripts"
    d.mkdir(parents=True)
    (d / "x.py").write_text(code)
    monkeypatch.setattr(geo_host, "_scripts", d)


@pytest.mark.parametrize("code", ["while True:\n  try:\n    sum(range(99))\n  except Exception:\n    pass",
                                  "import subprocess\nsubprocess.run(['curl', '-s', '{url}/slow'])"])
def test_cancel_and_timeout(monkeypatch, server, tmp_path, code):
    _script(monkeypatch, tmp_path, code.replace("{url}", server))
    t = time.time()
    assert run("x.py", cwd=tmp_path, timeout=0.3)["code"] == 124
    threading.Timer(0.3, geo_host.cancel).start()
    assert run("x.py", cwd=tmp_path)["code"] == 130
    assert time.time() - t < 3
    geo_host.cancel()   # idle: nothing to stop, and the next run is not affected
    (tmp_path / "skill/scripts/x.py").write_text("print('fine')")
    assert run("x.py", cwd=tmp_path) == {"code": 0, "output": "fine\n"}


def test_view_applies_orientation_and_box(tmp_path):
    im = Image.new("RGB", (400, 200), "red")
    ex = im.getexif()
    ex[0x0112] = 6
    im.save(tmp_path / "r.jpg", exif=ex)
    data, w, h = geo_host.view(str(tmp_path / "r.jpg"), 100)
    assert (w, h) == (200, 400) and data[:2] == b"\xff\xd8"
    assert Image.open(io.BytesIO(data)).size == (50, 100)
    with pytest.raises(ValueError):
        geo_host.view(str(tmp_path / "r.jpg"), 100, [900, 0, 950, 10])


def test_board_prints_what_the_app_looks_for(tmp_path):
    """Tools.kt decides "check passed" from these exact words, so a skill update that changes them must fail here."""
    def board(*a):
        return json.loads(geo_host.run("board.py", list(a), str(tmp_path)))

    assert board("init", "--photo", "photo.jpg")["code"] == 0
    assert board("add", "Tower", "--level", "point", "--bbox", "48.857,2.293,48.859,2.296")["code"] == 0
    assert "Result: has FAIL" in board("check")["output"]
    (tmp_path / "proof.txt").write_text("computed")
    clue = board("clue", "height", "--kind", "infra", "--status", "computed", "--file", "proof.txt")
    assert clue["code"] == 0
    r = board("evidence", "--clue", "K1", "--for", "Tower:20", "--why", "fits", "--file", "proof.txt")
    assert r["code"] == 0, r["output"]
    (tmp_path / "evidence.jpg").write_bytes(b"x")

    def result(lat):
        (tmp_path / "result.json").write_text(json.dumps({"conclusion": "x", "lat": lat, "lon": 2.294, "radius_m": 50}))
        return board("report", "--merge", "result.json")["output"]

    assert "\nWARN result.json" in result(10.0)
    assert "\nWARN result.json" not in result(48.858)
    board("falsify", "Tower", "--text", "gone if the river is on the left")
    passed = board("check")["output"]
    assert "Result: pass" in passed, passed


@pytest.mark.parametrize("size, calls", [((3000, 1500), 5), ((1000, 500), 6)])
def test_text_recognition_gets_no_oversized_images(tmp_path, monkeypatch, size, calls):
    seen = []

    def ocr(png):
        w, h = Image.open(io.BytesIO(png)).size
        seen.append((w, h))
        return [{"text": "EDGE", "conf": 0.9, "box": [w // 2, 0, w, h]}] if len(seen) == 1 else []
    monkeypatch.setattr(geo_host, "ocr", ocr)
    Image.new("RGB", size).save(tmp_path / "p.jpg")
    r = run("ocr.py", "p.jpg", "--out", "o.json", cwd=tmp_path)
    assert r["code"] == 0, r["output"]
    assert len(seen) == calls and max(max(s) for s in seen) <= geo_host.OCR_SIDE
    assert json.loads((tmp_path / "o.json").read_text())["items"][0]["box"] == [size[0] // 2, 0, *size]
