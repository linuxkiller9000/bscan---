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

Latest good release: **v0.5.0** (versionCode 13, commit 3e30f8a). Debug-signed, arm64-v8a.
Asset: https://github.com/linuxkiller9000/bscan---/releases/tag/v0.5.0

| Version | Commit | What it changed |
|---|---|---|
| v0.5.0 | 3e30f8a | Same-layout text document as the default mode (line boxes stored, Room v5), flow text kept |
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

### The text document: "Same layout" is built, per-line editing is not

Built in v0.5.0 (commit 3e30f8a):

- `ocr/OcrModels.kt` → `OcrLine(text, left, top, right, bottom, rotationDegrees)`, normalised 0..1
  against the page image, plus `OcrLinesCodec` (tab-separated, escaped, unit-tested) and
  `OcrResult.lines`.
- `ocr/paddle/PaddleOcrEngine.kt` returns one `OcrLine` per kept line, with the rotation the recogniser
  needed (0/90/180/270) and the line's union box.
- `PageEntity.ocr_lines` (TEXT, nullable) with `MIGRATION_4_5` in `core/data/db/BscanDatabase.kt`;
  schema `5.json`; existing projects keep everything and simply have no boxes.
- `core/model/SameLayout.kt` places the lines: the scan's aspect is fitted inside the text area, each box
  maps into that rectangle, font size comes from the box height (a sideways line from its width), capped.
  One function for both renderers. Tested in `app/src/test/java/com/bscan/app/core/SameLayoutTest.kt`.
- `core/model/DocumentStyle.kt` → `TextLayoutMode { SAME_LAYOUT, FLOW }`, default SAME_LAYOUT, persisted
  in `PreferencesStore` (`doc_layout_mode`).
- PDF: `export/TextDocumentPdf.kt` draws each line at its place, turned where it was turned; a line longer
  than its box grows sideways rather than down onto the next line. Templates are off in same layout.
- Screen: `SameLayoutPage` in `feature/ocr/OcrScreen.kt` draws the same placement, and the mode chips sit
  at the top of the style controls.

What is still missing in it:

1. **Per-line editing in same layout.** Today the same-layout page is read-only and says so ("switch to
   flow text to correct the words"). His rule was: editing a line replaces that line's text in place,
   added lines append below in flow. Needs an `edited_lines` column (fold it into a v6 migration or reuse
   the same codec), a tap-a-line editor, and `editedText` kept in step so flow mode shows the same words.
2. **Fallback rule for pages edited in flow mode.** If `editedText` is set and no per-line edits exist,
   same layout currently draws the engine lines, which are the pre-edit words. Either the renderer should
   fall back to flow for that page or the edit should be applied per line. Not decided in code yet.
3. **No corpus test.** Eight real pages from the owner (two chemistry covers/pages, five English question
   pages with tables and graphs, two dense Arabic worksheets) exist as local fixtures only. Nothing has
   been measured on them yet: no before/after text, no per-page timings. That is the next measurement job.

### Promised but not built

- **"Cut into two pages" as an explicit editor action.** v0.4.4 splits an open book automatically when
  the gutter is a shadow (it detects a dark valley). Measured on a synthetic spread with no shadow in
  the gutter: the ink profile is identical to a landscape page, so auto-splitting would cut a real
  landscape page in half. The decision was therefore to not auto-split that case, and to offer the user
  a manual action instead. **That action does not exist yet.** It belongs in
  `feature/editor/EditorScreen.kt` / `EditorViewModel.kt`: split the current page's quad down the middle
  into two pages, second one inserted after the first, originals kept.


## Corpus run, first pass (desktop harness, 14 Dec)

Eight real pages from the owner (kept as local fixtures, never in the repo) were run through a Python
port of the app's pipeline: grayscale + illumination flatten + stretch, detection at 960 px (the app's
Fast default), DB post-processing, column grouping, rotation retries, junk filter. **No crop and no
UVDoc**, and Arabic is shown before the app's bidi conversion. Times are one x86 core, so they are a
proxy, not phone numbers.

| # | Page | Boxes | Sideways boxes | Det | Rec | What actually came out |
|---|---|---|---|---|---|---|
| 1 | chemistry cover, sideways, mixed AR/EN | 47 | 27 | 2.5 s | 3.5 s | Spine and cover English read at 90 deg: "Open BookQuestions"-ish, English, Biology, Physics, Statistics, Applied/Pure Mathematics, bookshop name, web and phone numbers, all 0.9-1.0. The big Arabic title and small Arabic type did not come out. |
| 2 | English questions, quarter turn | 76 | 0 | 3.2 s | 4.6 s | 24 lines. Chemical formulas partly right, prose mostly mangled. |
| 3 | English + data table + facing page | 64 | 4 | 2.4 s | 4.2 s | 29 lines. Numbers and table fragments right, sentences not. |
| 4 | English + two graphs, sideways | 109 | 62 | 3.1 s | 27 s (both models) | Fragments only: reagent names, "(Z) ppt.", "Black (Y) Ppt." |
| 5 | English tables/diagrams, sideways | 42 | 35 | 3.4 s | 20 s (both models) | Fragments only. |
| 6 | dense Arabic, sideways | 42 | 36 | 4.4 s | 36 s (both models) | Words with lam-run noise; some words correct after bidi. |
| 7 | Arabic worksheet, upright | 47 | 0 | 3.2 s | 20 s (both models) | 19 lines; short words right after bidi, longer lines noisy. |
| 8 | Arabic grammar, upright | 50 | 0 | 3.5 s | 14 s (both models) | 14 lines; same pattern, a few lines taken over by the Latin model. |

What the numbers say:

1. **Sideways handling works on clean printed English** (the cover) and **does not work on a whole page
   photographed sideways**: there every line becomes a vertical box, each box is read on its own, and a
   line split into several boxes comes back as fragments. Vertical boxes need grouping into lines the
   way upright boxes are grouped, and then joining.
2. **Arabic recognition is the weak link**, not the bidi conversion: the conversion turns the raw visual
   order into correct words (`ةرضاحملا` → `المحاضرة`), while the recogniser itself emits long repeated-letter
   runs on dense or skewed lines.
3. **AUTO (both models) is expensive**: recognition went from 3.5-5 s to 14-36 s per page on the same
   hardware, and on Arabic pages the Latin model sometimes won a line it could not read.
4. Nothing here is on the phone. This harness also skips the app's auto-crop and UVDoc, so the real app
   should do better on the skewed English pages than these numbers show. Adding those two steps to the
   harness is open work: the numbers above are a stress row, not what he will see.

### Fixes that came out of the corpus (commit db246fd and later)

- `LineGrouper.groupVertical` groups turned boxes into lines (a sideways line is several boxes stacked
  down the page), reads the groups left to right and the words top to bottom, and the engine emits one
  line per group with its union box. Before this, a sideways page came back as fragments.
- `OcrLineFilter.looksLikeGarbage` catches a reading that is mostly one letter repeated (the recogniser
  losing the line). The engine re-reads such a line once on a 15 percent wider crop and, if it is still
  noise, drops it instead of printing it into the document. Tests in `GarbageLineTest`.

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

1. Same layout: per-line editing and the flow-edit fallback (items 1 and 2 above).
2. Run the eight real pages through the current engine, write down what it actually produced per page
   (text, timings, failures) and fix what that shows: sideways pages, tables, dense Arabic, facing-page
   bleed.
3. The manual "cut into two pages" editor action.
4. A device pass on the Realme: grid alignment on screen and in the PDF, rotated cover text, per-page
   OCR time, spread splitting on a real textbook photo.
5. Only then consider more OCR work (per-line confidence display, better vertical-block ordering).
