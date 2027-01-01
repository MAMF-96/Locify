# GeoSleuth: Mobile Client & Backend for Geo-Sleuth Agent Skill

GeoSleuth is a production-grade Android application and FastAPI backend running the open-source **geo-sleuth** agent skill ([Oldcircle/geo-sleuth](https://github.com/Oldcircle/geo-sleuth)). The skill is a comprehensive investigative OSINT playbook (`SKILL.md`) backed by 28 specialized Python scripts designed to pinpoint the exact location and orientation where a photograph was taken.

---

## Architecture Overview

```
┌───────────────────────────────────────────────┐
│              Android Client                   │
│  (Kotlin + Jetpack Compose, Material 3)       │
│  • Photo Picker (0-permission)                │
│  • Live SSE Progress Timeline                 │
│  • Interactive Canvas Map & Heading Wedge     │
│  • Pinch-to-Zoom Evidence Image Viewer        │
│  • Tiered Confidence Table (City/Area/Road)   │
│  • Tool-Verified Reasoning Chain              │
│  • Offline History (Room Database)            │
└───────────────────────┬───────────────────────┘
                        │ HTTP / SSE / REST
┌───────────────────────▼───────────────────────┐
│           FastAPI Backend (Docker)            │
│  • /health (Doctor diagnostics & allowlist)   │
│  • /jobs (Job orchestration & sandbox)        │
│  • /jobs/{id}/events (Server-Sent Events)     │
│  • /jobs/{id}/files/{name} (evidence.jpg)     │
│  • 24-Hour Auto-Deletion Daemon               │
├───────────────────────────────────────────────┤
│            Geo-Sleuth Agent Loop              │
│  • System Prompt: skills/geo-sleuth/SKILL.md  │
│  • Gemini Function Calling Engine             │
│  • Tool Sandbox (No shell, 20 KB cap)         │
│  • 28 Allowlisted Python Scripts              │
│    (doctor, intake, board, sun, sat_scan,     │
│     osm, overpass, streetview, match, etc.)   │
└───────────────────────────────────────────────┘
```

---

## Core Rules Preserved from SKILL.md

1. **Tool Verification Law**: Never display a claim as verified unless it maps to a script that actually ran and a file it produced. Any claim lacking concrete disk evidence is labeled **Unverified**.
2. **Honest Limits**: If evidence does not support a precise coordinate, the app shows the supported level (e.g. City or Area level), search coverage, and missing evidence instead of hallucinating coordinates.
3. **EXIF as Clue, Not Gospel**: EXIF GPS data is treated as a lead to verify against sun azimuth, shadows, and OpenStreetMap geometry, never as ground truth.
4. **Privacy & Auto-Deletion**: Photos are uploaded directly to the private backend and auto-deleted after 24 hours. No analytics are performed on photo contents.

---

## Backend Deployment Guide

The backend requires at least **4 GB of RAM** and includes Python 3.10+, `uv`, Chromium, and the 28 allowlisted geo-sleuth scripts.

### 1. Deploying to Google Cloud Run

#### Step 1: Set Google Cloud Project & Region
```bash
gcloud config set project YOUR_PROJECT_ID
export REGION="us-central1"
```

#### Step 2: Build and Push Docker Image
```bash
gcloud builds submit --tag gcr.io/YOUR_PROJECT_ID/geo-sleuth-backend:latest .
```

#### Step 3: Deploy Service with 4 GB RAM
```bash
gcloud run deploy geo-sleuth-backend \
  --image gcr.io/YOUR_PROJECT_ID/geo-sleuth-backend:latest \
  --platform managed \
  --region $REGION \
  --memory 4Gi \
  --cpu 2 \
  --timeout 3600 \
  --set-env-vars GEMINI_API_KEY="YOUR_GEMINI_API_KEY" \
  --allow-unauthenticated
```
Take note of the service URL provided (e.g. `https://geo-sleuth-backend-xyz-uc.a.run.app`).

---

### 2. Running via Docker on Any VM / Local Server

#### Build Image
```bash
docker build -f backend/Dockerfile -t geo-sleuth-backend .
```

#### Run Container
```bash
docker run -d \
  --name geo-sleuth \
  -p 8000:8000 \
  -e GEMINI_API_KEY="YOUR_GEMINI_API_KEY" \
  --restart unless-stopped \
  geo-sleuth-backend
```

#### Verify Health Check
```bash
curl http://localhost:8000/health
```

Expected output:
```json
{
  "status": "healthy",
  "service": "geo-sleuth-backend",
  "scripts_available_count": 28,
  "diagnostics": {
    "status": "ok"
  }
}
```

---

## Android Client Configuration

1. In Android Studio or in the running emulator, launch **GeoSleuth**.
2. Tap the **Backend Status Pill** in the top bar (or Settings button).
3. Set your backend URL:
   - For Android Emulator: `http://10.0.2.2:8000` (points to your host machine's port 8000).
   - For Cloud Run / VM: `https://your-service-url.run.app`.
4. Tap **Test Health & Connect**. The indicator will turn **Green ("Backend OK")** once connected.

---

## API Reference

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/health` | Diagnostics report, Python/uv status, allowlisted tool inventory |
| `POST` | `/jobs` | Uploads photo (multipart `photo`) & optional `hint` -> returns `{"job_id": "..."}` |
| `GET` | `/jobs/{id}/events` | Server-Sent Events (SSE) stream for live progress |
| `GET` | `/jobs/{id}` | Status summary, `result.json`, and `board.json` |
| `GET` | `/jobs/{id}/files/{name}` | Serves `evidence.jpg` and verification artifacts |
| `DELETE` | `/jobs/{id}` | Aborts running job and deletes photo and outputs |

---

## Responsible Use & Ethics

GeoSleuth is designed for ethical OSINT research, journalistic verification, humanitarian relief, and personal photo organization. Do not use for non-consensual location tracking, doxxing, or harassment.
