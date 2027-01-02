# Locify

An Android app that runs the [geo-sleuth](https://github.com/Oldcircle/geo-sleuth) agent skill on the phone. The skill normally runs inside a desktop AI agent such as Claude Code. Here the app is the agent: it gives your AI model the skill's instructions, runs the skill's own Python scripts when the model asks for them, and shows you every step.

Two ways to ask:

- **Quick answer**: the model looks at the photo and its metadata, zooms in and estimates the place in about 2 to 4 model calls. Nothing is checked against maps, and the app says so.
- **Full investigation**: the model works through the geo-sleuth skill. This takes minutes and often dozens of model calls. It can also check a quick answer.

There is no Locify server and no account. You bring an API key for Anthropic, Google Gemini, OpenAI, or any OpenAI-compatible server.

## Install and update

Download the APK from the [releases page](https://github.com/MAMF-96/Locify/releases/latest). The app looks there for a newer version each time it starts, and under Settings > App updates. It checks the download against GitHub's checksum, and Android installs it only after you agree and only if it is signed with the same key.

A build from another source (AI Studio, a debug build) has another key. Uninstall it first; this deletes its data.

## How it works

```
photo ─► InvestigationService ─► Agent ◄──► your AI provider
                                   │
                                 Tools: run_script, view_image, read_file, write_file, list_files, finish
                                   │
                                 Python 3.10 (Chaquopy): the unmodified geo-sleuth scripts
                                   │
              maps, satellite, elevation, street view     ONNX Runtime and ML Kit on the phone
```

| Path | Content |
|---|---|
| `app/src/main/assets/geo-sleuth/` | The skill, copied unchanged from upstream commit `4f62919e0df45241148ccdd681bf51521a644534` |
| `app/src/main/python/geo_host.py` | Lets the scripts run in one process: replaces `uv run`, `curl`, time limits and cancelling |
| `app/src/main/python/{torch,transformers,rapidocr_onnxruntime}.py` | Small stand-ins that send the scripts' model calls to ONNX Runtime and ML Kit |
| `app/src/main/java/com/geosleuth/engine/` | Agent loop, tools, Python host |
| `app/src/main/java/com/geosleuth/llm/` | One adapter per provider |
| `app/src/main/java/com/geosleuth/data/` | Cases, settings, encrypted keys, photo import |
| `app/src/main/java/com/geosleuth/ui/` | Compose screens |

The model cannot mark its own answer as checked. When it hands in an answer, the app runs `board.py report` and `board.py check` and shows the result. The check looks at whether the work is backed by files; it does not prove that the place is right.

## Build

You need JDK 17 or later, the Android SDK (platform 36.1) and **Python 3.10** on the `PATH`, because Chaquopy compiles the scripts with the same Python version the app contains.

```
./gradlew :app:assembleDebug
```

Tests:

```
pip install numpy==1.26.2 pillow==11.0.0 pytest && pytest app/src/test/python
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs a phone or emulator; loads Python, OCR, the image models and the Keystore
```

`-Dscreenshots=<folder>` on the unit tests saves a picture of every screen.

CI also drives the release build on an emulator through a whole case with a scripted model (`.github/e2e/e2e.py`).

To publish a version, raise `versionCode` and `versionName` in `app/build.gradle.kts` and run the Release workflow. It needs the repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD` and `KEY_PASSWORD`. Losing the signing key means that no installed app can be updated again.

To update the skill, replace the files in `assets/geo-sleuth`, change the commit above and run the Python tests. `Tools.kt` depends on the wording of `board.py check`; a test guards it.

## Privacy

- Your AI provider receives the photo without its metadata, zoomed parts of it, and everything the scripts print. If the photo contains a GPS position and time, the provider receives those as text.
- Map, satellite, elevation and street view services (OpenStreetMap, Nominatim, Overpass, Google, Esri, Baidu, 360 and others named in the skill) receive place names and coordinates, not the photo.
- The first image comparison downloads DINOv2 and CLIP from Hugging Face, pinned by version and checksum.
- Google ML Kit reads text on the phone. It sends Google usage and performance statistics, not the photo or the text.
- GitHub sees a request for the newest version when the app starts.
- API keys are encrypted with a key in the Android Keystore. Photos and cases stay in the app's private storage and are left out of backups. Deleting a case deletes its files.
- Provider terms apply. Claude Opus 5.6, the default Anthropic model, requires 30-day data retention at Anthropic.

Use it only for photos you took or may analyze, and never to find or harass a person.

## Limits

- Reverse image search (`revimg.py`) needs a desktop browser and is not available. The case screen can hand the photo to another app, such as Google Lens, and you can add what you find under Continue.
- On-device OCR reads Latin, Chinese, Japanese and Korean. For other scripts the AI model reads the photo itself.
- Free keys have a small daily limit. In January 2027 Google's free tier allowed 20 requests a day for `gemini-4-hydrogen`: enough for a few quick answers, not for a full investigation. When a model's free day is used up, the app goes on with the next free Gemini model and says so in the steps.
- OpenAI-compatible servers get no web search. Neither do Gemini keys on the free tier, because Google offers search to paid projects only.
- The app runs on 64-bit devices only (ARM and x86_64).
- Android 15 and later allow six hours of background work per day.
- Python 3.10 no longer receives security fixes, and the OpenCV build for it does not support devices with 16 KB memory pages. Newer Python versions have no OpenCV build for Android yet.
- History from version 1 is not shown. That version made up its results.

## Licenses

geo-sleuth is © 2026 Oldcircle, [MIT](app/src/main/assets/geo-sleuth/LICENSE). DINOv2 is Apache 2.0, CLIP is MIT. Map data © OpenStreetMap contributors.
