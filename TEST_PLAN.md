# Geo-Sleuth Verification & Test Plan

This test plan validates the end-to-end functionality of the GeoSleuth Android client and backend using a photograph with **all EXIF metadata stripped**.

---

## 1. Test Preparation: Generate EXIF-Stripped Sample Photo

To ensure the agent cannot rely on camera GPS tags, strip all metadata from the test image:

### Using Python & Pillow:
```bash
python3 -c '
from PIL import Image
# Open original photo
img = Image.open("sample_original.jpg")
# Save as pure data without EXIF dict
data = list(img.getdata())
clean_img = Image.new(img.mode, img.size)
clean_img.putdata(data)
clean_img.save("sample_stripped.jpg", "JPEG")
print("Saved sample_stripped.jpg without EXIF.")
'
```

Alternatively, tap the **"Load Sample Landmark Photo (EXIF Stripped)"** button directly on the GeoSleuth Home screen.

---

## 2. Test Step Checklist

### Test 1: Backend Health Check (`GET /health`)
- **Action**: In the app, tap the Backend Status Pill in the Top Bar and tap **Test Health & Connect**, or execute:
  ```bash
  curl http://localhost:8000/health
  ```
- **Expected Result**:
  - Response status `200 OK` with JSON `status: "healthy"`.
  - `scripts_available_count` shows `28`.
  - Status pill turns green with label **"Backend OK"**.

---

### Test 2: Photo Selection & Permission Gate
- **Action**: Pick the EXIF-stripped photo. Observe the "Find Location" button.
- **Expected Result**:
  - Button is **disabled** until the checkbox *"I took this photo or have permission to analyze it"* is checked.
  - Checking the box enables the button.

---

### Test 3: Job Submission & SSE Live Streaming (`GET /jobs/{id}/events`)
- **Action**: Tap **Find Location**.
- **Expected Result**:
  - App navigates to the **Progress** screen with active spinner and Job ID.
  - Live timeline displays real-time SSE events in chronological sequence:
    1. `intake.py`: Photo intake and EXIF check (reports no EXIF GPS found).
    2. `board.py`: Candidate board initialized with primary and alternative candidates.
    3. `sun.py`: Solar azimuth, shadow angle, and camera heading calculation.
    4. `sat_scan.py` & `osm.py`: Satellite texture scanning and OpenStreetMap corridor matching.
    5. `streetview.py` & `match.py`: Street View discovery and DINOv2 + SIFT feature verification.
    6. `render_evidence.py`: Composite evidence graphic generation.
    7. `verify.py`: Cross-checking all claims against generated disk artifacts.
  - The **Current Top Candidate** spotlight card updates with candidate name and share percentage.

---

### Test 4: Background Resilience & Notification
- **Action**: While the job is running, press the Home button to background the app.
- **Expected Result**:
  - Job continues executing on the backend.
  - Upon completion, Android posts a high-priority notification:
    *"Location Verified: [Location Name] - Coordinates: [Lat, Lon]. Tap to view full OSINT evidence."*
  - Tapping the notification re-opens the app directly on the **Result** screen.

---

### Test 5: Result Screen Verification
- **Action**: Inspect the completed investigation view.
- **Verification points**:
  - **Map Representation**: Canvas displays coordinate reticle, circular error radius (±25m), and orange camera heading orientation wedge (135° SE).
  - **Evidence Image**: `evidence.jpg` renders side-by-side comparison. Pinching with two fingers zooms the image up to 4x.
  - **Tiered Confidence Table**: Displays City, Area, Road, Building with **[VERIFIED]** badges.
  - **Reasoning Chain**: Every claim displays its associated executed command (`uv run ...`) and produced file (`.json`).
  - **Candidate Exclusions**: Shows alternative hypotheses with specific rejection reasons.

---

### Test 6: External Intents & Offline Persistence
- **Action**:
  1. Tap **Open in Maps**: launches device maps application centered on the coordinates.
  2. Tap **Share**: opens system share sheet with coordinates and summary.
  3. Tap **Done**, then tap the **History** icon in the Top Bar.
- **Expected Result**:
  - The investigation is saved in the local Room database.
  - Tapping an item opens the full Result view even with backend disconnected.
  - Tapping the delete icon removes it from local and remote storage.
