# BScan status

Where the project actually stands, written for whoever picks it up next with no other context.
Repo: https://github.com/linuxkiller9000/bscan--- (branch `main`, mirrored to `work`).

Offline Android document scanner. Kotlin + Compose + Material 3 + Room, appId `com.bscan.app`,
minSdk 26, compile/target SDK 35, arm64-v8a only. Target device: Realme 5 Pro (Snapdragon 712, 8 GB).
No INTERNET permission, no cloud OCR, no accounts, no analytics.

## Ground rule for this document

Everything here is separated into what is **built**, what is **tested** (and how), and what has been
**run on a physical phone**. The author of this code has never had the device in hand: every number
below comes from JVM unit tests or desktop ONNX benchmarks on a Linux box. The owner (the person who
tests it on the Realme) is the only source of on-device results so far.

## Build

```
cd android
./gradlew testDebugUnitTest assembleDebug
```

Needs JDK 17, Android SDK 35, build-tools 35.0.0, and network to Maven Central / Google / JitPack at
build time only. APK lands at `android/app/build/outputs/apk/debug/app-debug.apk` (~93 MB; the models
are most of it: 31.7 MB UVDoc, 12.8 MB PaddleOCR, 5.5 MB Tesseract data).

Release: push a `v*` tag and `.github/workflows/release-apk.yml` builds the APK and attaches it to a
GitHub release. The workflow has flaked (Maven/JitPack fetch failures) and succeeded on a retry of the
identical commit; it now prints the build log tail in the job summary when it fails.

## Released versions

Latest good release: **v0.4.7** (versionCode 12, commit 62d673a).
https://github.com/linuxkiller9000/bscan---/releases/download/v0.4.7/BScan-v0.4.7-debug.apk
93,339,931 B. Debug-signed, arm64-v8a.

| Version | Commit | What it changed |
|---|---|---|
| v0.4.7 | 62d673a | One shared grid for the ruled/grid templates, sideways text at 90/270, junk-box filter (details in the next section) |
| v0.4.6 | e90d547 | OCR speed setting defaults to Fast; editor auto-crop offers a guess instead of dead-ending |
| v0.4.5 | 4fa110c | OCR speed setting (detection 960/1280) and per-page time shown after a run |
| v0.4.4 | 3da9e10 | Split an open book photo into two pages; "no page found" opens the editor with a guessed quad |
| v0.4.3 | 4660888 | Import and PDF-export resilience (a broken page no longer kills the run) |
| earlier | - | Multi-column reading order, UVDoc flattening, two Paddle recognition models, templates, text document PDF |

Note on v0.4.6's Fast default: detection at 960 px measured 0.981 similarity against 0.981 at 1280 px
on the synthetic two-column exam page, at roughly half the detection time. Quality held because
recognition runs on the full-resolution crop, not on the detector's input.

## Built and tested, in v0.4.7

`testDebugUnitTest` passes (91 tests, 18 suites, 0 failures) and `assembleDebug` builds. None of it has
been looked at on a phone: the on-device behaviour of items 1 and 2 below is unverified.

1. **One grid for the ruled/grid templates** (`core/model/DocumentStyle.kt` → `object DocumentGrid`).
   `lineStep(fontSize, lineSpacing)` is the text line height, and it is the rule pitch.
   `rulePositions(lineBottoms, step, pageHeight)` puts rule *i* under text line *i* and carries the same
   pitch on past the last line. Both the screen preview (`feature/ocr/OcrScreen.kt`, `EditablePageText`)
   and the PDF export (`export/TextDocumentPdf.kt`, `drawTemplate`) call those two functions, so they
   cannot drift apart again. The Compose side also sets `LineHeightStyle(Center, Trim.None)`,
   `PlatformTextStyle(includeFontPadding = false)` and no vertical padding, so the first baseline lands
   on the first rule. Locked by `app/src/test/java/com/bscan/app/core/DocumentGridTest.kt`
   (pitch == line height for every font size and spacing, line *i* on rule *i*, rules continue past the
   last line, empty page, broken pitch terminates).
   Tested: unit test on the maths. Not tested: the alignment on a real screen or in a PDF viewer.
2. **Rotated text on a cover** (`ocr/paddle/PaddleOcrEngine.kt`). After detection, each box is
   classified upright or vertical (`TextBox.isVertical()`, `ocr/paddle/PaddleLogic.kt`: taller than
   1.35x its width and taller than 48 px). Vertical boxes are read first with their own rotations
   (90 and 270 degrees), then the upright boxes are read normally, and an upright box is retried at 180
   only if its confidence is under 0.45. Recognition is on the rotated crop, so no second detection
   pass is paid for. Measured on the owner's chemistry cover photo (960x1280, latin model, detection at
   1280): 12 boxes, detection 2.19 s, recognition 0.35 s; before the change the two sideways titles read
   as `''` and `''`, after it `CHEMISTRY` at 1.00 and `MAIN BOOK` at 1.00.
3. **Junk-box filter** (`OcrLineFilter.keep(text, confidence)`): a box is kept only if it has 3+ letters
   or digits, or confidence >= 0.65. Kills the stray `8` read off a logo mark. Tested in
   `app/src/test/java/com/bscan/app/ocr/OcrLineFilterTest.kt`. The thresholds are a judgement call from
   one photo and may drop a real short line on a very small page number.

## Half done / not started

### The text document needs a second mode: "Same layout"

The owner's request: he wants the words in the same place and with the same look, on clean paper.
Today the text document is flow text only. The plan, agreed with him through the assistant:

- **Two modes on the text document page.** `Same layout` is the default; `Flow text` is today's
  behaviour. The mode is one persisted setting (goes in `core/data/preferences/PreferencesStore.kt`
  next to the existing `DocumentStyle`), and switching modes never loses text or positions.
- **Same layout** stores each recognised line with its normalised box from the scan and draws it at
  that position on a clean page: font size derived from the box height, per-line direction (RTL/LTR
  from the line's own script), lines with a vertical box drawn rotated.
- **Both modes export to PDF** (`export/TextDocumentPdf.kt` already owns the A4 layout; same-layout
  mode needs a second drawing path that maps the page's normalised boxes onto the A4 page).
- **Editing in same-layout mode:** editing a line replaces that line's text in place; lines added by the
  user are appended below in flow.

What exists today (checked, not assumed):

- `ocr/OcrModels.kt` → `data class OcrResult(text, confidence, language)`. **The line boxes are
  thrown away.** `PaddleOcrEngine.recognize()` builds boxes, sorts them into reading order, joins them
  into one string and returns that string.
- `core/data/db/BscanEntities.kt` → `PageEntity` stores `ocr_text`, `ocr_language`, `ocr_confidence`
  and the user's corrected copy. No per-line data, no geometry.
- Room is at `version = 4` (`core/data/db/BscanDatabase.kt`), migrations 1→2, 2→3, 3→4, schema JSONs in
  `android/app/schemas/com.bscan.app.core.data.db.BscanDatabase/1..4.json`.

So the work, in order:

1. Add `OcrLine(text, left, top, right, bottom, rotationDegrees)` with the box normalised 0..1 against
   the page image, plus `lines: List<OcrLine>` on `OcrResult` (default empty, so Tesseract, which does
   not produce them, still works). `PaddleOcrEngine` already has the boxes and the chosen rotation in
   hand where it joins the text; keep them there.
2. New nullable column on `PageEntity` (`ocr_lines TEXT` holding JSON), migration 4→5 keeping existing
   projects, and schema `5.json`. Existing projects get NULL = flow text only; that must render exactly
   as today.
3. `DocumentStyle` (or a sibling setting) gets `textMode: SAME_LAYOUT | FLOW`, default `SAME_LAYOUT`,
   with a fallback to `FLOW` for any page whose `ocr_lines` is NULL so an old project never shows a
   blank document.
4. Screen: a same-layout renderer in `feature/ocr/OcrScreen.kt` (a Canvas or a Box with offset text per
   line, scaled to the preview width). PDF: a same-layout drawing path in `export/TextDocumentPdf.kt`
   using the same normalised boxes and the same font-size-from-box-height rule.
5. Editing: in same-layout mode the text field edits the line list; a changed line keeps its box, an
   added line is appended below the last box in flow. The engine text stays in `ocr_text` untouched
   (see the durability rule below).
6. Tests: line boxes survive the Room round trip; a page with no boxes falls back to flow; switching
   modes twice returns the identical document; a PDF with same-layout content contains the expected
   number of text runs.

Not started. Nothing of the above is written yet.

### Promised but not built

- **"Cut into two pages" as an explicit editor action.** v0.4.4 splits an open book automatically when
  the gutter is a shadow (it detects a dark valley). Measured on a synthetic spread with no shadow in
  the gutter: the ink profile is identical to a landscape page, so auto-splitting would cut a real
  landscape page in half. The decision was therefore to not auto-split that case, and to offer the user
  a manual action instead. **That action does not exist yet.** It belongs in
  `feature/editor/EditorScreen.kt` / `EditorViewModel.kt`: split the current page's quad down the middle
  into two pages, second one inserted after the first, originals kept.

## Known imperfect, honestly

- **Handwriting is not solved.** PaddleOCR reads part of English print-style handwriting; Arabic
  handwriting comes out wrong. Tesseract is worse on both. Do not claim otherwise.
- **Rotated text** works for boxes at 90/270 degrees that are clearly taller than wide (>1.35x, >48 px).
  A near-square box of sideways text, or text at 45 degrees, is not handled. A vertical box's own
  reading order (right-to-left across columns of sideways text) is a heuristic: vertical boxes are read
  as one block before the upright ones.
- **Spread splitting** only triggers on a dark gutter. Flat-lit spreads are not split automatically
  (deliberate, see above); the manual cut action is missing.
- **The template grid** is now one shared grid and unit-tested, but nobody has looked at it on the phone
  or in a PDF viewer. The report from the owner was text floating between rules; the cause was two
  different line-height computations plus font padding, both fixed.
- **Junk filter thresholds** come from a single photo; a very small but real page number may be dropped.
- **OCR speed and memory on the device** are unmeasured by the author. Desktop figures: detection 0.37 s
  at 960 px, 0.72 s at 1280 px (one x86 core). The phone will be several times slower.
- **Arabic line order:** the Arabic model returns visual order and `BidiOrder.visualToLogical` converts
  it. A line that starts in English and continues in Arabic can lose its first word.
- **APK is debug-signed**, 93 MB, arm64-v8a only.
- **CI release workflow flakes** on dependency fetch; retry the identical commit.

## Data durability rules that must not be broken

- The original photo file is never modified by the editor (all edits are parameters).
- `ocr_text` always holds exactly what the engine returned; the user's corrections live in their own
  column, and "Reset to original OCR" restores from `ocr_text`.
- Any new user-visible string needs an English and an Arabic entry in resources; no hard-coded UI text.
- The owner's real photos are private: never commit them. Test scenes are synthetic
  (`android/app/src/test/resources/scenes/*.pgm`).

## Ordered next steps

1. Same-layout mode, steps 1-6 above (data model, migration, both renderers, editing, tests).
2. Screenshots of both modes on the chemistry cover and on an ordinary printed page, with the limits
   spelled out, before it is called done.
3. The manual "cut into two pages" editor action.
4. A device pass on the Realme: grid alignment on screen and in the PDF, rotated cover text, per-page
   OCR time, spread splitting on a real textbook photo.
5. Only then consider more OCR work (per-line confidence display, better vertical-block ordering).
