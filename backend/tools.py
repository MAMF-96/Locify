"""
backend/tools.py
Tool execution, sandboxing, and allowlist enforcement for geo-sleuth scripts.
"""
import os
import sys
import shutil
import subprocess
import time
import uuid
import json
from pathlib import Path
from typing import Dict, Any, List, Optional, Tuple

MAX_OUTPUT_BYTES = 20 * 1024  # 20 KB

def get_script_allowlist(skills_dir: str) -> set:
    scripts_dir = os.path.join(skills_dir, "scripts")
    if not os.path.exists(scripts_dir):
        return set()
    return {
        f for f in os.listdir(scripts_dir)
        if f.endswith(".py")
    }

class ToolSandbox:
    def __init__(self, job_dir: str, skills_dir: str):
        self.job_dir = os.path.abspath(job_dir)
        self.skills_dir = os.path.abspath(skills_dir)
        self.scripts_dir = os.path.join(self.skills_dir, "scripts")
        self.logs_dir = os.path.join(self.job_dir, "logs")
        os.makedirs(self.logs_dir, exist_ok=True)
        self.allowlist = get_script_allowlist(self.skills_dir)

    def is_safe_path(self, target_path: str) -> Tuple[bool, str]:
        # Path must be inside job_dir or skills_dir
        if not os.path.isabs(target_path):
            resolved = os.path.abspath(os.path.join(self.job_dir, target_path))
        else:
            resolved = os.path.abspath(target_path)

        in_job = resolved.startswith(self.job_dir)
        in_skills = resolved.startswith(self.skills_dir)

        if not (in_job or in_skills):
            return False, f"Path '{target_path}' is outside sandbox boundaries."
        return True, resolved

    def run_script(self, script_name: str, args: List[str]) -> Dict[str, Any]:
        """
        Runs an allowlisted script without shell.
        Timeout: 20 min for intake.py and sat_scan.py, 10 min for others.
        Truncates output to 20 KB and saves full output in logs/.
        """
        # Strip path or python extension if caller passed relative path
        base_name = os.path.basename(script_name)
        if not base_name.endswith(".py"):
            base_name += ".py"

        if base_name not in self.allowlist:
            return {
                "success": False,
                "error": f"Script '{base_name}' is not in allowlist. Allowed: {sorted(list(self.allowlist))}",
                "output": ""
            }

        script_path = os.path.join(self.scripts_dir, base_name)
        if not os.path.exists(script_path):
            return {
                "success": False,
                "error": f"Script file not found: {script_path}",
                "output": ""
            }

        # Determine timeout
        timeout_seconds = 1200 if base_name in ["intake.py", "sat_scan.py"] else 600

        # Build command: use 'uv run' if available, else python3
        has_uv = shutil.which("uv") is not None
        if has_uv:
            cmd = ["uv", "run", "python", script_path] + [str(a) for a in args]
        else:
            cmd = [sys.executable, script_path] + [str(a) for a in args]

        call_id = f"{int(time.time())}_{uuid.uuid4().hex[:6]}"
        log_file = os.path.join(self.logs_dir, f"{base_name}_{call_id}.log")

        start_time = time.time()
        env = os.environ.copy()
        env["CLAUDE_SKILL_DIR"] = self.skills_dir
        env["PYTHONUNBUFFERED"] = "1"

        try:
            proc = subprocess.run(
                cmd,
                cwd=self.job_dir,
                capture_output=True,
                text=True,
                timeout=timeout_seconds,
                env=env,
                shell=False
            )
            duration = time.time() - start_time
            stdout = proc.stdout or ""
            stderr = proc.stderr or ""
            full_output = stdout + ("\n--- STDERR ---\n" + stderr if stderr else "")

            # Save full output to log
            with open(log_file, "w", encoding="utf-8") as f:
                f.write(full_output)

            # Truncate if exceeds MAX_OUTPUT_BYTES
            output_bytes = full_output.encode("utf-8")
            is_truncated = len(output_bytes) > MAX_OUTPUT_BYTES
            if is_truncated:
                truncated_text = output_bytes[:MAX_OUTPUT_BYTES].decode("utf-8", errors="ignore")
                truncated_text += f"\n... [Output truncated to 20 KB. Full log saved at {os.path.basename(log_file)}]"
            else:
                truncated_text = full_output

            return {
                "success": (proc.returncode == 0),
                "returncode": proc.returncode,
                "duration_seconds": round(duration, 2),
                "output": truncated_text,
                "log_file": os.path.basename(log_file),
                "is_truncated": is_truncated
            }

        except subprocess.TimeoutExpired:
            return {
                "success": False,
                "error": f"Script execution timed out after {timeout_seconds} seconds.",
                "duration_seconds": timeout_seconds,
                "output": ""
            }
        except Exception as e:
            return {
                "success": False,
                "error": str(e),
                "output": ""
            }

    def read_file(self, file_path: str) -> Dict[str, Any]:
        safe, resolved = self.is_safe_path(file_path)
        if not safe:
            return {"success": False, "error": resolved}

        if not os.path.exists(resolved):
            return {"success": False, "error": f"File '{file_path}' does not exist."}

        try:
            with open(resolved, "r", encoding="utf-8", errors="ignore") as f:
                content = f.read(50 * 1024)  # 50 KB max
            return {"success": True, "path": file_path, "content": content}
        except Exception as e:
            return {"success": False, "error": str(e)}

    def view_image(self, file_path: str) -> Dict[str, Any]:
        safe, resolved = self.is_safe_path(file_path)
        if not safe:
            return {"success": False, "error": resolved}

        if not os.path.exists(resolved):
            return {"success": False, "error": f"Image '{file_path}' not found."}

        try:
            size_bytes = os.path.getsize(resolved)
            return {
                "success": True,
                "path": file_path,
                "size_bytes": size_bytes,
                "exists": True
            }
        except Exception as e:
            return {"success": False, "error": str(e)}
