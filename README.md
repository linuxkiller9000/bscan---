# BScan

Offline Android document scanner (Kotlin, Jetpack Compose, Material 3, Room). Arabic and English UI. The app declares no INTERNET permission, so nothing leaves the phone: no cloud OCR, accounts or analytics.

App ID `com.bscan.app`, minSdk 26, target/compile SDK 35, built for arm64-v8a (target device: Realme 5 Pro).

**Current state, what is half-done and what is known imperfect: [docs/STATUS.md](docs/STATUS.md).** Read that first if you are picking the project up.

## Start here

The build to use is **[v0.6.0](https://github.com/linuxkiller9000/bscan---/releases/tag/v0.6.0)**. Its release notes open with a five-minute checklist for the phone, and they are the only device evidence that exists so far: nothing in this project has been run on a real phone yet.

Two things before installing: builds before v0.5.6 were signed with a different key, so an older install has to be uninstalled once (everything from v0.5.6 on installs over the previous build). Uninstalling wipes the app's private storage, so export any old projects to PDF first - that PDF is the only copy that survives.

## Features
- Camera scanning with CameraX: permission handling, flash, tap to focus, multi-page, retake, no-camera fallback to gallery import.
- Live document detection in the viewfinder: the detected page is drawn as an outline, and when it holds still the photo is taken automatically (toggle "Auto: on/off" in the top bar, on by default). The captured page keeps the detected corners, so the crop matches what the outline showed. Corners can still be dragged by hand in the editor.
- Import photos from the gallery into a project.
- Page editor (non-destructive, original file is never modified): manual crop with draggable corners, automatic edge detection, optional UVDoc flattening, original / grayscale / black-and-white filters, brightness, contrast, rotation, compare with original.
- Project screen: page strip, reorder, delete, retake, add pages.
- OCR with PaddleOCR PP-OCRv5 mobile (default) or Tesseract as fallback. Two Paddle recognition models ship in the app: an Arabic one (Arabic, English, mixed) and a Latin/European one (German, French and other Latin-script languages, with umlauts and accents). "Text language" picks Arabic, Latin/European or Both; Both runs each line through both models and keeps the more confident reading, which is slower.
- Sideways text: after detection, a box that is clearly taller than it is wide is read at 90 and 270 degrees, so a title running down a book cover is recognised instead of coming back empty. Short low-confidence boxes read off a logo or a graphic are dropped.
- Multi-column reading order: detected lines are clustered into columns, columns are read left to right and lines top to bottom inside a column, so a two-column textbook page is not interleaved line by line.
- One unreadable page (file deleted from storage, corrupt image) no longer stops an OCR run: the page is skipped, the rest are saved, and the screen says how many failed. The page is first auto-cropped and cleaned (modes: auto grayscale, black and white, as edited), then rotated upright, then run through the engine. Progress, cancel, mean per-page confidence.
- Extracted text is an editable document. Each page's text can be corrected in place, and the raw OCR result is kept untouched in its own column, so "Reset to original OCR" always restores it. Copy and share use what the page shows.
- Page templates: clean, lined or grid, with text size, line spacing and margin controls. The ruled and grid templates are one grid: the rule pitch is the text line height, so every text line sits on a rule, and the screen preview and the PDF export call the same two functions (unit-tested in `DocumentGridTest`). The style is one persisted setting, shared by the preview and the PDF. Switching template never touches the text.
- "Export document as PDF": the corrected text is laid out on A4 pages with the chosen template, one PDF page per scanned page, flowing onto more pages when long. Arabic paragraphs are shaped right-to-left, English and mixed paragraphs pick their own direction.
- PDF export: multi-page, A4 portrait or landscape per page, quality choice (small, balanced, high), share or save. Pages are rendered and written one at a time, so large projects are not held in memory.
- Room database with migrations v1 to v7 (existing projects are kept; v7 adds the normalised search column, backfilled in the migration).
- Page-by-page reading in the editor: previous and next arrows walk a chapter, saving the page you are leaving first, so a correction is never lost by moving on.
- Read only the pages that are missing: a project half-read yesterday finishes the rest, with the full re-read still available.
- Cross-project search over every page's text, matching Arabic with or without its marks and stretching character.
- Export a page range, not only the whole project.
- Copy diagnostics, from Settings and from the crash notice: device, Android version, app version and build, language, library counts, the last few capture and read timings, and the last crash with its stack. No page text, no project names, no file paths, no images.
- Arabic and English throughout, with proper Arabic plural and dual forms, and text colours measured against the app's background rather than eyeballed.

## Models (all bundled in the APK, no downloads)
| File in APK (assets/) | What | Size | Licence |
|---|---|---|---|
| `ppocr/ppocr_det_v5_mobile.onnx` | PaddleOCR PP-OCRv5 mobile text detector (ONNX) | 4,826,518 B | Apache-2.0 |
| `ppocr/ppocr_rec_arabic_v5_mobile.onnx` | PaddleOCR PP-OCRv5 mobile Arabic recogniser (also reads Latin text and digits) | 7,998,947 B | Apache-2.0 |
| `ppocr/ppocr_arabic_dict.txt` | Its character list | 2,368 B | Apache-2.0 |
| `ppocr/ppocr_rec_latin_v5_mobile.onnx` | PaddleOCR PP-OCRv5 mobile Latin/European recogniser | 8,042,023 B | Apache-2.0 |
| `ppocr/ppocr_latin_dict.txt` | Its character list | 2,615 B | Apache-2.0 |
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
APK: `android/app/build/outputs/apk/debug/app-debug.apk`, about 86 MB uncompressed (85.2 MB as the published v0.2.1 asset). The size is the bundled models: 31.7 MB UVDoc, 12.8 MB PaddleOCR, 5.5 MB Tesseract data, plus ONNX Runtime and Tesseract native libraries. The PaddleOCR models alone added +12.85 MB over the pre-OCR build (72.30 MB to 85.16 MB).

## Offline behaviour
No INTERNET permission. Models are copied from assets to private storage on first use and verified by checksum.

## Measured numbers
What was actually measured, and where:
- OCR accuracy (desktop proxy, not the phone): synthetic printed Arabic, English and mixed pages compared with the known text. Flat page: PaddleOCR 0.985 similarity, Tesseract 0.80. Photographed scenes after auto-crop and grayscale: PaddleOCR 0.95-0.987, Tesseract 0.83-0.93. Uncropped angled photos: PaddleOCR 0.00-0.80, Tesseract 0.00-0.88. Cropping before OCR is the largest single factor.
- OCR speed (desktop, onnxruntime on one core): 0.2-0.35 s per page for detection plus recognition. Not measured on the Realme 5 Pro.
- Reading order on a two-column exam page (his textbook page rebuilt at full resolution, known text): top-to-bottom ordering 0.393 similarity, column ordering 0.981. At a degraded 640 px width the same comparison is 0.346 against 0.976, so the column step does not depend on a sharp photo.
- Recognition model comparison on a synthetic full-resolution German exam page (two columns, A-D answer options, known text): similarity to the truth text 0.512 with the Arabic model, 0.573 with the Latin model. Words the Arabic model gets wrong and the Latin model gets right: Musterprüfung, Straße, Erzähle, wünsche, müde.
- Detection input size on the same page: 960 px 0.556, 1280 px 0.573, 1920 px 0.574 similarity, with detection taking 0.33 s, 0.60 s and 1.35 s. Above 1280 px there is no accuracy gain worth the time, so 1280 stays.
- APK size: v0.2.0 72,301,976 B, v0.2.1 85,156,183 B.
- Per-page time, memory use and thermal behaviour on the Realme 5 Pro: not measured. Nothing in this project has been run on a physical phone by the author of these changes.

## Limitations
- Only English and Arabic OCR. Handwriting is not solved: PaddleOCR reads part of English handwriting, Arabic handwriting comes out wrong, and Tesseract is worse on both. Low-quality photos give poor text.
- A line that starts with English and continues in Arabic can lose its first word in the bidi reordering.
- Templates and the document PDF have not been checked on a real screen or in a PDF viewer on the phone; layout was only verified by unit tests of the page-splitting logic.
- UVDoc flattening is slow on a mid-range phone and can fail on non-document images; the manual crop is the fallback.
- Debug-signed APK only.
- Unit tests run on the JVM. Camera, OCR speed and UVDoc on a real device have NOT been tested by the author of this change; see the checklist.

## Manual checklist for a Realme 5 Pro (not yet run)

The same checklist opens the [v0.6.0 release notes](https://github.com/linuxkiller9000/bscan---/releases/tag/v0.6.0), which is where a person installing the APK will see it. The longer version below is for a deeper pass.
1. Install the APK, open the app, deny then grant camera permission. Point the camera at a page: the outline should follow it and it should capture by itself when steady; toggle Auto off and capture manually.
2. Scan 3 pages, reorder, delete one, retake one.
3. Edit: crop, detect edges, flatten, B&W, rotate, compare.
4. OCR an English page, an Arabic page, and a mixed page. Check RTL, copy, share, per-page confidence.
4b. Correct a word in the text, switch template (clean / lined / grid) and text size, confirm the text survives, then Reset to original OCR.
4c. Export document as PDF, open it, check the template, Arabic shaping and page breaks.
5. Export PDF at each quality; open it in a PDF viewer; share and save.
6. Airplane mode: repeat steps 2-5.
7. Rotate the phone; background and return mid-OCR.
