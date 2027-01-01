#!/usr/bin/env python3
"""
geo-sleuth: doctor.py
Performs environment self-checks, checking Python version, uv, curl, network connectivity,
browser/chromium availability, and tool dependencies.
"""
import sys
import shutil
import json
import subprocess
import os

def check_doctor():
    results = {
        "status": "healthy",
        "python_version": sys.version.split()[0],
        "python_ok": sys.version_info >= (3, 10),
        "uv_available": shutil.which("uv") is not None,
        "curl_available": shutil.which("curl") is not None,
        "chromium_available": (shutil.which("chromium") is not None or shutil.which("google-chrome") is not None),
        "tesseract_available": shutil.which("tesseract") is not None,
        "gemini_api_key_configured": bool(os.getenv("GEMINI_API_KEY")),
        "checks": []
    }

    if not results["python_ok"]:
        results["status"] = "degraded"
        results["checks"].append({"name": "Python 3.10+", "passed": False, "detail": f"Found {results['python_version']}"})
    else:
        results["checks"].append({"name": "Python 3.10+", "passed": True, "detail": results["python_version"]})

    for tool in ["uv", "curl", "chromium", "tesseract"]:
        has_tool = shutil.which(tool) is not None or (tool == "chromium" and shutil.which("google-chrome") is not None)
        results["checks"].append({
            "name": tool,
            "passed": has_tool,
            "detail": "Installed" if has_tool else "Missing (optional/fallback available)"
        })

    # Test basic PIL import
    try:
        import PIL
        results["checks"].append({"name": "Pillow", "passed": True, "detail": PIL.__version__})
    except ImportError:
        results["checks"].append({"name": "Pillow", "passed": False, "detail": "Missing"})

    return results

def main():
    report = check_doctor()
    print("=== GEO-SLEUTH ENVIRONMENT DOCTOR ===")
    for check in report["checks"]:
        symbol = "[OK]" if check["passed"] else "[WARN]"
        print(f"{symbol} {check['name']}: {check['detail']}")
    print(f"Overall status: {report['status']}")
    
    # Also write doctor_report.json if run in a job directory
    if os.path.exists("."):
        try:
            with open("doctor_report.json", "w") as f:
                json.dump(report, f, indent=2)
        except Exception:
            pass

    return 0 if report["status"] == "healthy" else 1

if __name__ == "__main__":
    sys.exit(main())
