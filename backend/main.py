"""
backend/main.py
FastAPI server for Geo-Sleuth backend.
Provides /jobs, /jobs/{id}/events, /jobs/{id}/files/{name}, and /health endpoints.
"""
import os
import sys
import uuid
import time
import json
import shutil
import asyncio
from typing import Dict, Any, List, Optional
from fastapi import FastAPI, UploadFile, File, Form, HTTPException, BackgroundTasks
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, JSONResponse
from sse_starlette.sse import EventSourceResponse

from agent import GeoSleuthAgent
from tools import get_script_allowlist

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
SKILLS_DIR = os.path.join(BASE_DIR, "skills", "geo-sleuth")
JOBS_DIR = os.path.join("/tmp", "geo_jobs")
os.makedirs(JOBS_DIR, exist_ok=True)

app = FastAPI(
    title="Geo-Sleuth Backend",
    description="Tool-verified photo geolocation and chronolocation API",
    version="1.0.0"
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# In-memory registry of active jobs and SSE subscribers
# job_id -> {"status": ..., "events": [], "subscribers": [asyncio.Queue, ...], "task": ...}
active_jobs: Dict[str, Dict[str, Any]] = {}

def get_job_dir(job_id: str) -> str:
    # Prevent path traversal
    safe_id = "".join(c for c in job_id if c.isalnum() or c in "-_")
    return os.path.join(JOBS_DIR, safe_id)

def run_job_worker(job_id: str, hint: str):
    job_dir = get_job_dir(job_id)
    job_info = active_jobs.get(job_id)

    def event_listener(event_dict: Dict[str, Any]):
        if job_info:
            job_info["events"].append(event_dict)
            # Dispatch to waiting SSE queues
            for q in list(job_info["subscribers"]):
                try:
                    q.put_nowait(event_dict)
                except Exception:
                    pass

    agent = GeoSleuthAgent(
        job_id=job_id,
        job_dir=job_dir,
        skills_dir=SKILLS_DIR,
        hint=hint,
        event_callback=event_listener
    )

    try:
        if job_info:
            job_info["status"] = "running"
        result = agent.run()
        if job_info:
            job_info["status"] = "completed"
            job_info["result"] = result
    except Exception as e:
        if job_info:
            job_info["status"] = "failed"
            job_info["error"] = str(e)
            event_listener({"event": "error", "error": str(e)})

@app.on_event("startup")
async def startup_event():
    # Verify doctor check at startup
    doctor_path = os.path.join(SKILLS_DIR, "scripts", "doctor.py")
    if os.path.exists(doctor_path):
        try:
            import subprocess
            proc = subprocess.run([sys.executable, doctor_path], capture_output=True, text=True)
            print(f"Startup Doctor Check:\n{proc.stdout}")
        except Exception as e:
            print(f"Startup Doctor Error: {e}", file=sys.stderr)

    # Launch background task for 24-hour job cleanup
    asyncio.create_task(periodic_cleanup())

async def periodic_cleanup():
    while True:
        try:
            now = time.time()
            cutoff = now - 24 * 3600  # 24 hours
            if os.path.exists(JOBS_DIR):
                for folder in os.listdir(JOBS_DIR):
                    fpath = os.path.join(JOBS_DIR, folder)
                    if os.path.isdir(fpath):
                        mtime = os.path.getmtime(fpath)
                        if mtime < cutoff:
                            shutil.rmtree(fpath, ignore_errors=True)
                            active_jobs.pop(folder, None)
        except Exception as e:
            print(f"Cleanup error: {e}", file=sys.stderr)
        await asyncio.sleep(3600)  # check hourly

@app.get("/health")
def get_health():
    """
    Returns the doctor diagnostics report, python version, and tool availability.
    """
    doctor_path = os.path.join(SKILLS_DIR, "scripts", "doctor.py")
    doctor_report = {"status": "ok"}
    if os.path.exists(doctor_path):
        try:
            import subprocess
            proc = subprocess.run([sys.executable, doctor_path], capture_output=True, text=True, timeout=10)
            doctor_report["doctor_output"] = proc.stdout
            doctor_report["doctor_exit"] = proc.returncode
        except Exception as e:
            doctor_report["doctor_error"] = str(e)

    allowlist = sorted(list(get_script_allowlist(SKILLS_DIR)))
    return {
        "status": "healthy",
        "service": "geo-sleuth-backend",
        "timestamp": time.time(),
        "scripts_available_count": len(allowlist),
        "scripts_allowlist": allowlist,
        "diagnostics": doctor_report
    }

@app.post("/jobs")
async def create_job(
    photo: UploadFile = File(...),
    hint: Optional[str] = Form(None),
    background_tasks: BackgroundTasks = BackgroundTasks()
):
    """
    Submits a photo for OSINT geolocation.
    Returns {job_id: str, status: 'pending'}
    """
    job_id = f"job_{int(time.time())}_{uuid.uuid4().hex[:8]}"
    job_dir = get_job_dir(job_id)
    os.makedirs(job_dir, exist_ok=True)

    # Save photo as input.jpg inside the job directory
    input_photo_path = os.path.join(job_dir, "input.jpg")
    content = await photo.read()
    with open(input_photo_path, "wb") as f:
        f.write(content)

    active_jobs[job_id] = {
        "job_id": job_id,
        "status": "pending",
        "created_at": time.time(),
        "hint": hint or "",
        "events": [],
        "subscribers": [],
        "result": None
    }

    # Run in background executor so caller returns immediately
    background_tasks.add_task(run_job_worker, job_id, hint or "")

    return {"job_id": job_id, "status": "pending"}

@app.get("/jobs/{job_id}/events")
async def get_job_events(job_id: str):
    """
    Server-Sent Events (SSE) stream for live job progress.
    """
    job = active_jobs.get(job_id)
    if not job:
        job_dir = get_job_dir(job_id)
        if not os.path.exists(job_dir):
            raise HTTPException(status_code=404, detail="Job not found")

    queue = asyncio.Queue()
    if job:
        job["subscribers"].append(queue)
        # Replay past events to this subscriber
        for past_event in job["events"]:
            await queue.put(past_event)

    async def event_generator():
        try:
            while True:
                # Wait for next event
                data = await queue.get()
                yield {
                    "event": data.get("event", "message"),
                    "data": json.dumps(data)
                }
                if data.get("event") in ["done", "error"]:
                    break
        except asyncio.CancelledError:
            pass
        finally:
            if job and queue in job["subscribers"]:
                job["subscribers"].remove(queue)

    return EventSourceResponse(event_generator())

@app.get("/jobs/{job_id}")
def get_job_status(job_id: str):
    """
    Returns the job status, board.json, and result.json if completed.
    """
    job_dir = get_job_dir(job_id)
    if not os.path.exists(job_dir):
        raise HTTPException(status_code=404, detail="Job not found")

    job_info = active_jobs.get(job_id)
    status = job_info.get("status") if job_info else "unknown"

    result_data = None
    result_path = os.path.join(job_dir, "result.json")
    if os.path.exists(result_path):
        status = "completed"
        try:
            with open(result_path, "r") as f:
                result_data = json.load(f)
        except Exception:
            pass

    board_data = None
    board_path = os.path.join(job_dir, "board.json")
    if os.path.exists(board_path):
        try:
            with open(board_path, "r") as f:
                board_data = json.load(f)
        except Exception:
            pass

    return {
        "job_id": job_id,
        "status": status,
        "result": result_data,
        "board": board_data
    }

@app.get("/jobs/{job_id}/files/{name}")
def get_job_file(job_id: str, name: str):
    """
    Serves evidence images or result files restricted to the job directory.
    """
    job_dir = get_job_dir(job_id)
    if not os.path.exists(job_dir):
        raise HTTPException(status_code=404, detail="Job directory not found")

    # Prevent path traversal
    safe_name = os.path.basename(name)
    file_path = os.path.join(job_dir, safe_name)

    if not os.path.exists(file_path):
        raise HTTPException(status_code=404, detail=f"File '{safe_name}' not found")

    # Determine media type
    media_type = "application/octet-stream"
    if safe_name.lower().endswith(".jpg") or safe_name.lower().endswith(".jpeg"):
        media_type = "image/jpeg"
    elif safe_name.lower().endswith(".png"):
        media_type = "image/png"
    elif safe_name.lower().endswith(".json"):
        media_type = "application/json"

    return FileResponse(file_path, media_type=media_type)

@app.delete("/jobs/{job_id}")
def delete_job(job_id: str):
    """
    Deletes the job, input photo, and all outputs.
    """
    job_dir = get_job_dir(job_id)
    if os.path.exists(job_dir):
        shutil.rmtree(job_dir, ignore_errors=True)

    active_jobs.pop(job_id, None)
    return {"success": True, "message": f"Job {job_id} deleted."}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run("main:app", host="0.0.0.0", port=8000, reload=True)
