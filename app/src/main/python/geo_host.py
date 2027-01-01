"""Runs the unmodified geo-sleuth scripts inside one Android process.

The scripts expect a desktop: `uv run other_script.py` and `curl` as child processes. Android has neither, so
`subprocess.run` is replaced here: `uv run` executes the sibling script in this interpreter, `curl` becomes an
urllib request. Anything else fails like a missing program, so a script reports it instead of inventing a result.
"""
import ctypes
import io
import json
import os
import runpy
import socket
import ssl
import subprocess
import sys
import threading
import traceback
import urllib.error
import urllib.parse
import urllib.request
from http.client import HTTPException
from pathlib import Path

MAX_BODY = 64 * 1024 * 1024
MAX_OUTPUT = 16_000
OCR_SIDE = 2400   # a quarter of a 12-megapixel photo fits without loss, so small text survives in ocr.py's tiles

_scripts = None
_models = None
_job_lock = threading.Lock()      # one tool call at a time: argv, cwd and stdout belong to the whole process
_child_lock = threading.RLock()   # intake.py starts children from a thread pool
_state_lock = threading.Lock()
_stop = threading.Event()
_job_thread = None


class Cancelled(BaseException):
    """Not an Exception, so the scripts' own `except Exception` blocks cannot swallow it."""


def setup(skill_dir, models_dir):
    global _scripts, _models
    _scripts, _models = Path(skill_dir) / "scripts", Path(models_dir)
    if str(_scripts) not in sys.path:
        sys.path.insert(0, str(_scripts))
    os.environ.update(UV="uv", PYTHONUTF8="1", CLAUDE_SKILL_DIR=str(skill_dir))
    for font in ("/system/fonts/NotoSansCJK-Regular.ttc", "/system/fonts/NotoSansSC-Regular.otf"):
        if os.path.exists(font):
            os.environ.setdefault("GEO_FONT", font)
    subprocess.run = _subprocess_run


def check_stop():
    if _stop.is_set():
        raise Cancelled()


def cancel():
    """Stop the running script: pending downloads see the flag, Python code gets an exception."""
    with _state_lock:
        if _job_thread is None:
            return
        _stop.set()
        ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(_job_thread), ctypes.py_object(Cancelled))


def run(script, args, cwd, timeout=900):
    """Run one skill script. Returns JSON {"code": int, "output": str}; code 124 = timed out, 130 = cancelled."""
    global _job_thread
    with _job_lock:
        _stop.clear()
        # A fresh process would not see what an earlier script left in these modules
        for name, mod in list(sys.modules.items()):
            if str(getattr(mod, "__file__", None) or "").startswith(str(_scripts)):
                del sys.modules[name]
        old = os.getcwd()
        os.chdir(cwd)
        timed_out = threading.Event()
        timer = threading.Timer(timeout, lambda: (timed_out.set(), cancel()))
        timer.daemon = True
        with _state_lock:
            _job_thread = threading.get_ident()
        out = io.BytesIO()
        try:
            timer.start()
            code = _execute(script, list(args), out, out)
        except Cancelled:
            code = 124 if timed_out.is_set() else 130
        finally:
            timer.cancel()
            with _state_lock:
                _job_thread = None
                ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(threading.get_ident()), None)
            os.chdir(old)
        text = out.getvalue().decode("utf-8", "replace")
        if code == 124:
            text += f"\n[stopped after {timeout} s]"
        return json.dumps({"code": code, "output": _clip(text)}, ensure_ascii=False)


def _clip(text):
    if len(text) <= MAX_OUTPUT:
        return text
    half = MAX_OUTPUT // 2
    return f"{text[:half]}\n[... {len(text) - MAX_OUTPUT} characters cut; write to a file with --out and read parts of it ...]\n{text[-half:]}"


def _execute(script, args, out, err):
    path = _scripts / script
    if path.parent != _scripts or not path.is_file():
        raise FileNotFoundError(script)
    if script == "ocr.py":
        args = _ocr_args(args)
    saved = sys.argv, sys.stdout, sys.stderr
    so = io.TextIOWrapper(out, encoding="utf-8", errors="replace", write_through=True)
    se = so if err is out else io.TextIOWrapper(err, encoding="utf-8", errors="replace", write_through=True)
    sys.argv, sys.stdout, sys.stderr = [str(path), *args], so, se
    try:
        runpy.run_path(str(path), run_name="__main__")
        return 0
    except SystemExit as e:
        if e.code is None or isinstance(e.code, int):
            return e.code or 0
        print(e.code, file=se)
        return 1
    except Exception:
        traceback.print_exc(file=se)
        return 1
    finally:
        sys.argv, sys.stdout, sys.stderr = saved
        for s in {so, se}:
            s.detach()   # closing the wrapper would close the caller's buffer


def _ocr_args(args):
    """Leave out ocr.py's double-size pass where OCR_SIDE would undo it: it costs minutes and up to a gigabyte."""
    from PIL import Image
    photo = next((a for a in args if os.path.isfile(a)), None)
    if photo is None or any(a.startswith("--upscale") for a in args):
        return args
    try:
        with Image.open(photo) as im:
            large = max(im.size) >= OCR_SIDE
    except (OSError, Image.DecompressionBombError):
        return args   # ocr.py reports it
    return [*args, "--upscale", "1"] if large else args


def _subprocess_run(cmd, stdout=None, stderr=None, capture_output=False, text=False, encoding=None, errors=None,
                    timeout=None, check=False, cwd=None, env=None, **_):
    check_stop()
    cmd = [str(c) for c in cmd]
    if capture_output:
        stdout = stderr = subprocess.PIPE
    if cmd[0] == "curl":
        code, so, se = _curl(cmd[1:])
    elif cmd[:2] == ["uv", "run"]:
        bo, be = io.BytesIO(), io.BytesIO()
        with _child_lock:
            check_stop()
            code = _execute(os.path.basename(cmd[2]), cmd[3:], bo, be)
        so, se = bo.getvalue(), be.getvalue()
    else:
        raise FileNotFoundError(2, "not available on Android", cmd[0])
    if stdout != subprocess.PIPE:
        so = _pass_on(so, sys.stdout, stdout)
    if stderr != subprocess.PIPE:
        se = _pass_on(se, sys.stderr, stderr)
    if text or encoding:
        so, se = (x if x is None else x.decode(encoding or "utf-8", errors or "strict") for x in (so, se))
    if check and code:
        raise subprocess.CalledProcessError(code, cmd, so, se)
    return subprocess.CompletedProcess(cmd, code, so, se)


def _pass_on(data, stream, target):
    if data and target is None:
        stream.write(data.decode("utf-8", "replace"))
    return None


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *a):
        return None


class _HttpsRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        _require_https(newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _require_https(url):
    u = urllib.parse.urlsplit(url)
    if u.scheme != "https" and not (u.scheme == "http" and u.hostname == "127.0.0.1"):
        raise urllib.error.URLError("only https is allowed")


def _curl(argv):
    """The subset of curl the scripts use. Returns (exit code, stdout, stderr) with curl's exit codes."""
    url = proxy = outfile = fmt = method = None
    headers, form, timeout, fail, follow = {}, [], 60.0, False, False
    it = iter(argv)
    for a in it:
        if a in ("-m", "--max-time"):
            timeout = float(next(it))
        elif a in ("-A", "--user-agent"):
            headers["User-Agent"] = next(it)
        elif a in ("-H", "--header"):
            k, _, v = next(it).partition(":")
            headers[k.strip()] = v.strip()
        elif a in ("-o", "--output"):
            outfile = next(it)
        elif a in ("-w", "--write-out"):
            fmt = next(it)
        elif a in ("-X", "--request"):
            method = next(it)
        elif a in ("-x", "--proxy"):
            proxy = next(it)
        elif a == "--noproxy":
            next(it)
        elif a in ("-d", "--data"):
            form.append(next(it))
        elif a == "--data-urlencode":
            k, eq, v = next(it).partition("=")
            form.append(f"{k}={urllib.parse.quote_plus(v)}" if eq else urllib.parse.quote_plus(k))
        elif a.startswith("-") and not a.startswith("--") and set(a[1:]) <= set("qfsSL"):
            fail, follow = fail or "f" in a, follow or "L" in a
        elif a.startswith("-"):
            return 2, b"", f"curl: option {a} is not supported here".encode()
        else:
            url = a
    headers.setdefault("User-Agent", "curl/8")
    handlers = [urllib.request.ProxyHandler({"http": proxy, "https": proxy} if proxy else {}),
                _HttpsRedirect() if follow else _NoRedirect()]
    status = 0
    try:
        _require_https(url)
        data = "&".join(form).encode() if form else None
        # Scripts may pass raw non-ASCII URLs, which curl accepts and urllib does not
        req = urllib.request.Request(urllib.parse.quote(url, safe="%/:=&?~#+!$,;'@()*[]|"), data=data, headers=headers, method=method)
        try:
            resp = urllib.request.build_opener(*handlers).open(req, timeout=timeout)
        except urllib.error.HTTPError as e:
            resp = e
        with resp:
            status = resp.status
            if fail and status >= 400:
                return 22, b"", f"curl: (22) HTTP {status}".encode()
            body = _read(resp)
    except (socket.timeout, TimeoutError) as e:
        return 28, b"", f"curl: (28) {e}".encode()
    except urllib.error.URLError as e:
        r = e.reason
        code = 28 if isinstance(r, TimeoutError) else 35 if isinstance(r, ssl.SSLError) else 6 if isinstance(r, socket.gaierror) else 7
        return code, b"", f"curl: ({code}) {r}".encode()
    except (OSError, ValueError, HTTPException) as e:
        return 56, b"", f"curl: (56) {e}".encode()
    tail = fmt.replace("\\n", "\n").replace("%{http_code}", f"{status:03d}").encode() if fmt else b""
    if outfile:
        Path(outfile).write_bytes(body)
        return 0, tail, b""
    return 0, body + tail, b""



def _read(resp):
    parts, size = [], 0
    while True:
        check_stop()
        chunk = resp.read(65536)
        if not chunk:
            return b"".join(parts)
        size += len(chunk)
        if size > MAX_BODY:
            raise OSError("response too large")
        parts.append(chunk)


def view(path, max_side, box=None):
    """JPEG bytes of an image as the model and the app should see it: upright, at most max_side pixels."""
    from _image import open_image, orientation, upright
    im = open_image(Path(path), load=False)
    full = im.size[::-1] if orientation(im) >= 5 else im.size
    if not box:
        # Decode a JPEG at reduced size: a 108-megapixel photo would need over 300 MB in full
        im.draft("RGB", (max_side, max_side))
        im.thumbnail((max_side, max_side))
    im = upright(im).convert("RGB")
    if box:
        x0, y0, x1, y1 = box
        x0, x1 = max(0, x0), min(full[0], x1)
        y0, y1 = max(0, y0), min(full[1], y1)
        if x1 <= x0 or y1 <= y0:
            raise ValueError(f"box lies outside the {full[0]}x{full[1]} image")
        im = im.crop((x0, y0, x1, y1))
    im.thumbnail((max_side, max_side))
    buf = io.BytesIO()
    im.save(buf, "JPEG", quality=88)
    return [buf.getvalue(), full[0], full[1]]


# ---- native inference, called by the torch / transformers / rapidocr_onnxruntime stand-ins

_MODELS = {   # name: (repository, revision, file, sha256)
    "dino": ("Xenova/dinov2-small", "c2bb04a51fab207c420665f1946016107bffc701", "onnx/model_quantized.onnx",
             "3afdc8bc63b50558d6e5770f5b799bb82455c2311183a2de43803f343a29d917"),
    "clip-vision": ("Xenova/clip-vit-base-patch32", "6b7c523703ae26e39be4b03774966f8571c7f523", "onnx/vision_model_quantized.onnx",
                    "583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299"),
    "clip-text": ("Xenova/clip-vit-base-patch32", "6b7c523703ae26e39be4b03774966f8571c7f523", "onnx/text_model_quantized.onnx",
                  "73baab855d406190da9faa498cfedf65f15cf309f4cc7385b7b032e6d08e5c3a"),
    "clip-vocab": ("Xenova/clip-vit-base-patch32", "6b7c523703ae26e39be4b03774966f8571c7f523", "vocab.json",
                   "5047b556ce86ccaf6aa22b3ffccfc52d391ea4accdab9c2f2407da5b742d4363"),
    "clip-merges": ("Xenova/clip-vit-base-patch32", "6b7c523703ae26e39be4b03774966f8571c7f523", "merges.txt",
                    "9fd691f7c8039210e0fced15865466c65820d09b63988b0174bfe25de299051a"),
}


def model_file(name):
    """Path of a model file, downloaded once from its pinned revision and checked against its hash."""
    import hashlib
    repo, rev, file, sha = _MODELS[name]
    dest = _models / f"{name}-{sha[:12]}"
    if dest.exists():
        return str(dest)
    _models.mkdir(parents=True, exist_ok=True)
    print(f"downloading {repo} {file}", file=sys.stderr)
    proxy = os.environ.get("GEO_PROXY")
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({"https": proxy} if proxy else {}), _HttpsRedirect())
    part, h = dest.with_suffix(".part"), hashlib.sha256()
    with opener.open(f"https://huggingface.co/{repo}/resolve/{rev}/{file}", timeout=60) as r, open(part, "wb") as f:
        while chunk := r.read(1 << 18):
            check_stop()
            h.update(chunk)
            f.write(chunk)
    if h.hexdigest() != sha:
        part.unlink()
        raise RuntimeError(f"{repo} {file}: checksum mismatch, download discarded")
    part.replace(dest)
    return str(dest)


def infer(name, array):
    """First output of an ONNX model as float32."""
    import numpy as np
    check_stop()
    from java import jclass
    r = jclass("com.geosleuth.engine.NativeModels").INSTANCE.infer(
        model_file(name), array.tobytes(), str(array.dtype), ",".join(map(str, array.shape)))
    return np.frombuffer(bytes(r.getData()), dtype=np.float32).reshape([int(n) for n in str(r.getShape()).split(",")])


def ocr(png):
    """[{text, conf, box:[x0,y0,x1,y1]}] from the on-device text recognizers."""
    check_stop()
    from java import jclass
    return json.loads(str(jclass("com.geosleuth.engine.NativeModels").INSTANCE.ocr(png)))
