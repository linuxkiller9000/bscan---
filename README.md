# BScan

Offline Android document scanner (Kotlin, Jetpack Compose, Material 3, Room). Arabic and English UI. The app declares no INTERNET permission, so nothing leaves the phone: no cloud OCR, accounts or analytics.

App ID `com.bscan.app`, minSdk 26, target/compile SDK 35, built for arm64-v8a (target device: Realme 5 Pro).

## Features
- Camera scanning with CameraX: permission handling, flash, tap to focus, multi-page, retake, no-camera fallback to gallery import.
- Import photos from the gallery into a project.
- Page editor (non-destructive, original file is never modified): manual crop with draggable corners, automatic edge detection, optional UVDoc flattening, original / grayscale / black-and-white filters, brightness, contrast, rotation, compare with original.
- Project screen: page strip, reorder, delete, retake, add pages.
- OCR with PaddleOCR PP-OCRv5 mobile (default; Arabic, English and mixed lines, line and paragraph structure, logical RTL order) or Tesseract as fallback. Page is first auto-cropped and cleaned (modes: auto grayscale, black and white, as edited). Progress, cancel, copy, share. Results display with per-paragraph text direction (RTL for Arabic).
- PDF export: multi-page, A4 portrait or landscape per page, quality choice (small, balanced, high), share or save. Pages are rendered and written one at a time, so large projects are not held in memory.
- Room database with a migration from v1 to v2 (existing projects are kept).

## Models (all bundled in the APK, no downloads)
| File in APK (assets/) | What | Size | Licence |
|---|---|---|---|
| `ppocr/ppocr_det_v5_mobile.onnx` | PaddleOCR PP-OCRv5 mobile text detector (ONNX) | 4,826,518 B | Apache-2.0 |
| `ppocr/ppocr_rec_arabic_v5_mobile.onnx` | PaddleOCR PP-OCRv5 mobile Arabic recogniser (also reads Latin text and digits) | 7,998,947 B | Apache-2.0 |
| `ppocr/ppocr_arabic_dict.txt` | Its character list | 2,368 B | Apache-2.0 |
| `tessdata_fast/eng.traineddata` | Tesseract English model (tessdata_fast) | 4,113,088 B | Apache-2.0 |
| `tessdata_fast/ara.traineddata` | Tesseract Arabic model (tessdata_fast) | 1,432,056 B | Apache-2.0 |
| `uvdoc/uvdoc_grid.onnx` | UVDoc document-unwarping network, cut before its final GridSample so it outputs the sampling grid (made by `tools/make_uvdoc_grid.py`) | 31,683,860 B | Apache-2.0 (derived from UVDoc) |

The original `models/uvdoc/uvdoc.onnx` is kept in the repo but excluded from the APK: its output is only 488x712, too blurry. The grid model lets the app warp the full-resolution photo. SHA-256 checksums are in `models/ASSET-SOURCES.md` and checked at runtime before a model is used.
Libraries: Tesseract4Android 4.7.0 (Apache-2.0), ONNX Runtime Android 1.19.2 (MIT), CameraX (Apache-2.0).

## Build
Requirements: JDK 17, Android SDK platform 35 and build-tools 35.0.0. Build time only: network access to Maven Central, Google and JitPack (Tesseract4Android is only on JitPack).
```
cd android
./gradlew testDebugUnitTest assembleDebug
```
APK: `android/app/build/outputs/apk/debug/app-debug.apk` (large, about 72 MB, because it carries the 31 MB UVDoc model plus ONNX Runtime and Tesseract native libraries).

## Offline behaviour
No INTERNET permission. Models are copied from assets to private storage on first use and verified by checksum.

## Limitations
- Only English and Arabic OCR. Handwriting and low-quality photos give poor text.
- UVDoc flattening is slow on a mid-range phone and can fail on non-document images; the manual crop is the fallback.
- Debug-signed APK only.
- Unit tests run on the JVM. Camera, OCR speed and UVDoc on a real device have NOT been tested by the author of this change; see the checklist.

## Manual checklist for a Realme 5 Pro (not yet run)
1. Install the APK, open the app, deny then grant camera permission.
2. Scan 3 pages, reorder, delete one, retake one.
3. Edit: crop, detect edges, flatten, B&W, rotate, compare.
4. OCR an English page, an Arabic page, and a mixed page. Check RTL, copy, share.
5. Export PDF at each quality; open it in a PDF viewer; share and save.
6. Airplane mode: repeat steps 2-5.
7. Rotate the phone; background and return mid-OCR.
