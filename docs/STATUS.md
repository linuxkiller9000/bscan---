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

Latest good release: **v0.5.3** (versionCode 16, commit 7ea500b). Debug-signed, arm64-v8a.
Asset: https://github.com/linuxkiller9000/bscan---/releases/download/v0.5.3/BScan-v0.5.3-debug.apk (93,396,855 B)

| Version | Commit | What it changed |
|---|---|---|
| v0.5.3 | 7ea500b | Cut a page in two, editor undo, crash reason on the home screen |
| v0.5.2 | 6089f1e | Turned pages read upright (3 lines to 26 on his graphs page), line direction by dominant script, text page looks finished, JVM screenshots in the test suite |
| v0.5.1 | 5135eca | Per-line editing in same layout, flow-edit fallback rule, sideways lines joined, lost lines dropped instead of printed |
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

## Built and tested in v0.5.3

- **Cut in two** (`EditorViewModel.splitInTwo`, `ProjectRepository.splitPageInTwo`,
  `Quad.splitVertically`): an open book shot as one page becomes two pages, cut along the photo's own
  edges, both halves keeping the original photo. Tests in `QuadSplitTest`. The confirm dialog and the
  editor top bar were never rendered on screen (see the dialog caveat below).
- **Undo in the editor**: eight steps of the edit recipe, restored with one button.
- **A reason when the app dies**: `core/data/storage/CrashLog.kt` writes the exception and the top of the
  stack to `files/diagnostics/last-crash.txt` from the uncaught handler, and the home screen shows it once
  with a dismiss. Not tested by an actual crash; only compiled.

## Searchable PDF (v0.5.4)

The image PDF now carries an invisible text layer: `PdfWriter.TextLine` per recognised line, written into the
page content stream in rendering mode 3 (`3 Tr`, "do not paint") at the line's own box, so the scan looks
untouched while the words can be selected, searched and copied. A switch on the export screen ("Searchable
PDF"), default on, persisted as `pdf_searchable`.

Verified here, not on a phone: `PdfWriterTextLayerTest` writes a real PDF and checks the words and the
invisible mode are in the file, that a turned line is written turned, that brackets are escaped, and that a
line the base font cannot encode is skipped rather than written as noise. `pdftotext` on the generated file
extracts "Methane reacts with chlorine through a series of substitution reactions.", "Boiling point of
methane" and the turned "CHEMISTRY".

Limits, honestly:
- **Arabic is in the layer (v0.5.5).** The bundled Noto Naskh Arabic (`assets/fonts`, OFL) is embedded as a
  Type0 / Identity-H font, each line's characters are written as glyph ids taken from the font's own cmap
  (`export/TrueTypeCmap.kt`), and a ToUnicode CMap maps every glyph back to its character. The glyphs are
  written in visual order, because a reader reorders RTL runs itself: measured, writing logical order made
  pdftotext return the line reversed. `pdftotext` on a generated page returns `المحاضرة الأولى` in logical
  order. The glyphs are isolated forms (no shaping) because the layer is invisible; only the character map
  matters for search and copy.
- A mixed line (Arabic with Latin words) is written with the Arabic face only, so its Latin words are not in
  the layer. Arabic-only and Latin-only lines are both exact.
- Only pages with stored line boxes get a layer; a page read before v0.5 has none.
- A page corrected in flow mode has stale boxes, so it is skipped for the same reason the text document
  falls back to flow text.
- **Unverified in a PDF viewer**: nobody has opened one of these on a phone and searched it. pdftotext is
  not a phone reader.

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


## Corpus run (desktop harness, 14 Dec)

Eight real pages from the owner (local fixtures only, never in the repo) run through a Python port of the
app's pipeline: UVDoc flattening, grayscale + illumination flatten + stretch, detection at 960 px (the
app's Fast default), DB post-processing, column grouping, rotation retries, sideways line grouping, junk
filter. A second pass with **no flattening and no crop** is kept as the stress row. Arabic below is shown
before the app's bidi conversion; times are one x86 core with 4 threads, a proxy, not phone numbers.

Flattened pass (what the app actually gives the engine):

| # | Page | Boxes | Sideways | Det | Rec | What actually came out |
|---|---|---|---|---|---|---|
| 2 | English questions, quarter turn | 47 | 0 | 2.0 s | 3.7 s | 17 lines. First line is a correct sentence: "Methane reacts with chlorine through a series of substitution reactions." Table numbers right (-162 C, -77 C). Some words wrong; prose further down partial. |
| 3 | English + data table + facing page | 44 | 2 | 2.0 s | 3.5 s | 17 lines. "Concentration", table reads "35 kJ/mol 85 kJ/mol dH=-85 kJ/mol 205 kJ/mol". Prose partial. |
| 1 | Chemistry cover, sideways, AR/EN | 48 | 32 | 1.5 s | 3.4 s | Spine reads as whole lines: bookshop name, web address, phone numbers, barcode digits. The Arabic title does not come out. |
| 4 | English + two graphs, sideways | 92 | 62 | 1.8 s | 6.7 s | Weak. Grouped now ("K,CO3() (Z ppt. CuCl2(aq) Blac (."), not readable text. |
| 5 | English tables/diagrams, sideways | 38 | 35 | 1.9 s | 4.6 s | Grouped fragments only ("(i) Oxide (X).", "compound (Y)."). |
| 7 | Arabic worksheet, upright | 44 | 0 | 2.1 s | 23 s (both models) | 14 lines. Whole sentences appear: after bidi, "وتداخل فيه حكايات كثيرة" and "العقدة والحل" are correct. |
| 8 | Arabic grammar, upright | 41 | 0 | 1.9 s | 15 s (both models) | 11 lines. Sentences appear, with some repeated-letter runs that the garbage filter now drops. |
| 6 | Dense Arabic, sideways | not re-run flattened | | | | |

Stress row (no flatten, no crop) on the same pages was unreadable fragments where the flattened pass gave
sentences, so the app's own preparation is doing most of the work: this harness must keep UVDoc in it.

What the numbers say:

1. **The app's preparation matters more than any model change**: the same page went from "Wight. EsC
   xceso" to a correct sentence once UVDoc flattening was in the pipeline.
2. **A whole page photographed sideways is still the biggest failure.** Grouping turned boxes into lines
   helped (48 separate fragments became 24 lines) but the rotated reads themselves are weak, especially
   where a facing page bleeds in.
3. **Arabic is close on clean upright pages and poor on dense or sideways ones.** The bidi conversion is
   correct; the recogniser is what emits repeated-letter runs, and those lines are now dropped instead of
   shown.
4. **Both models cost 4 to 7 times the recognition time** (3.5-6.7 s became 15-23 s here) and sometimes
   lose a line to the Latin model.

## Final corpus table (flattened + page rotation, 14 Dec)

Same eight pages, harness with the app's own flattening and the new page-rotation rule, detection at 960.
"rot" is the page turn the engine chose. Times are one x86 core with 4 threads; Arabic rows used both
models (the app's Both mode), English rows the Latin model.

| # | Page | rot | Boxes | Lines | Det | Rec | What it produced |
|---|---|---|---|---|---|---|---|
| 1 | chemistry cover, sideways, mixed | 90 | 48 | 17 | 2.6 s | 9.0 s | Arabic title lines now appear, plus the English spine (bookshop, URL, phones, barcode) |
| 2 | English questions, quarter turn | none | 47 | 17 | 2.0 s | 3.7 s | First lines are correct sentences; prose further down partial |
| 3 | English + data table + facing page | none | 44 | 17 | 2.0 s | 3.6 s | Table numbers and units right, prose partial, facing page separate |
| 4 | English + graphs, sideways | 270 | 84 | 26 | 4.5 s | 4.2 s | Real sentences throughout, some words wrong |
| 5 | English tables/diagrams, sideways | 270 | 40 | 16 | 4.6 s | 3.1 s | Fragments: small print inside tables is still lost |
| 6 | dense Arabic, sideways | 270 | 44 | 17 | 7.1 s | 27.3 s | Connected Arabic prose, still word errors |
| 7 | Arabic worksheet, upright | none | 44 | 14 | 2.1 s | 24.9 s | Sentences correct after bidi; two lines noisy |
| 8 | Arabic grammar, upright | none | 41 | 11 | 1.8 s | 14.9 s | Same; lam-run lines dropped by the garbage filter |

Still bad, in order: small print inside tables (page 5), word-level accuracy on dense Arabic (6, 7, 8),
prose below the first lines on English question pages (2, 3), and the cost of Both mode on Arabic pages
(15-27 s here, which will be minutes on his phone).

## Detection resolution on dense pages: measured, not adopted

Same two sideways pages, flattened, page rotation on, garbage filter applied:

| Page | 960 (Fast, default) | 1280 | 1920 |
|---|---|---|---|
| 4, English + graphs | 26 lines, det 4.5 s | 28 lines, det 7.0 s | 28 lines, det 6.7 s |
| 5, English tables | 16 lines, det 4.6 s | 17 lines, det 7.0 s | 17 lines, det 7.1 s |

So a higher detection resolution buys one or two more lines at about 50 percent more detection time, and
the boxes found are the same ones (39 boxes on page 5 at 960, 1280 and 1920). Page 5's remaining failure
is recognising small print, not finding it, so an automatic "dense page" bump was NOT added: it would cost
time on his phone for a line or two. Revisit only if recognition of small crops improves.

## Small print: why it failed, measured, and the fix

The question was whether the detector loses the line, the crop loses part of it, or the model cannot read
that size. Measured on 14 Dec, in that order:

1. **The detector finds the lines.** Page 5 (tables) at the app's settings: 40 boxes, and the smallest
   print inside the table comes back as boxes 24-31 px tall, which the recogniser then reads at
   confidence 0.86-1.00 ("chemical formula.", "and water vapour only?", "Oxide (3)", "35 kJ/mol",
   "CO"). Page 2's boxes are spread over the whole page (6/15/9/10/7 per vertical fifth), so the prose
   further down is not being missed either.
2. **The crop is not losing it.** Padding was already rejected (15 % pulled in neighbouring lines).
3. **The model reads that size when the pixels exist.** A rendered table page with 25-43 px small print
   reads perfectly at every resolution from 1800 px up: table rows, numbers and six small-print lines
   all correct. So the recogniser is not the limit.

What is the limit is the **photo itself, and the detector's downscale**:

- The eight fixture photos are 960x1280 or 1280x960 (they came through a messaging app). On a 960 px wide
  photo of a whole page, table print is 8-14 px tall. Nothing can read that; the failure on page 5 is the
  fixture, not the pipeline. His phone captures 4:3 at full resolution, which is 3-4x these fixtures.
- The detector shrinks the page to a fixed long edge before looking at it. On rendered pages at 2400,
  3200 and 4000 px wide, the smallest print (18-30 px in the photo) is found and read at a detector limit
  of 1280 and is **lost at 960**:

| page width | small print | det 960 | det 1280 |
| --- | --- | --- | --- |
| 2400 | 25 px | 4/4 lines, captions 0/3 | 4/4, captions 3/3 |
| 3200 | 34 px | 4/4, captions 1/3 | 4/4, captions 3/3 |
| 4000 | 43 px | 4/4, captions 0/3 | 4/4, captions 3/3 |

That is why raising the limit looked useless before: it was measured on 960-1280 px fixtures, where the
source was already at or below the limit, so every setting produced the same boxes.

**Change made:** `detectionLimit(setting, sourceLongEdge)` never lets a page be shrunk below 1280 on its
long edge, while a page at or below 1280 keeps the old size. Small imports and gallery photos cost exactly
what they did; full-resolution camera captures now detect at 1280 (detection 0.85 s -> 2.5 s per page on
the harness box, roughly 3x, which is the price of reading small print). The setting can still raise the
limit (SHARP = 1920) for dense pages. Four unit tests pin the rule.

## Two pages in flight: measured (14 Dec)

The harness box has **one core** (`nproc` = 1), so this cannot show the phone's gain; what it does show is
whether page-level concurrency is safe and free of contention. Ten pages of his English pages, identical
text in every configuration (compared line by line):

| configuration | wall | per page | peak RSS |
| --- | --- | --- | --- |
| one page at a time, 4 threads | 76.4 s | 7.64 s | 632 MB |
| two pages, 1 thread each | 59.3 s | 5.93 s | 752 MB |
| two pages, 2 threads each | **54.1 s** | **5.41 s** | 962 MB |

Two pages at once is 29 % faster even on a single core, and the text is unchanged, so there is no lock
contention or serialisation to lose: the work is inference, which releases the interpreter lock. The cost is
memory: +330 MB peak in the harness for the 2x2 configuration, which holds numpy copies the app does not.

**Kept:** `OcrViewModel` now runs at most two pages at a time behind a `Semaphore(2)`, each page prepared,
read, saved and its bitmap recycled inside its own permit, so at most two bitmaps and two sets of OCR
sessions exist at once. `PARALLEL_PAGES` is the single knob.

**Tested.** The loop is `PageRun` (its own class precisely so it can be tested without a container), and
`PageRunTest` covers the behaviours rather than the implementation: never more than two pages in flight
(twelve pages, peak measured at exactly 2), a page that throws is counted and the other five still finish,
every page starts and finishes exactly once, a run where every page fails does not leak a permit (the next
run still gets both), and cancelling stops the queue instead of draining it.

Two of those tests failed the first time, and the failure was in the test, not the app: `runBlocking` runs
its children on one thread, so a blocking `Thread.sleep` in the fake page stopped the second page from ever
starting and the measured peak was 1. Running the tests on `Dispatchers.Default` made them measure what they
claim to. In the app the same shape holds: each page hops to IO for preparation and to Default for
inference, so two pages are genuinely in flight while the UI updates stay on the main thread.

**Camera head start: not done.** Starting OCR on the page just captured while the camera stays open needs a
background queue that competes with the camera pipeline for the same cores, and nothing here can measure
whether that makes scanning better or worse. It is the obvious next step after a device pass.

## The exported PDF, looked at, and a twenty-page project (14 Dec)

**The PDF.** Page 2 of his pages, the lines the engine read from it, and the app's own writer (`PdfWriter`),
exported at each quality tier, then rendered with `pdftoppm -r 110` and looked at next to the photo:

- Page is upright and A4 portrait (595.28 x 841.89 pt). The whole photo fits with white margins, nothing is
  cropped off or stretched.
- The searchable layer is invisible: the rendered page shows no doubled or painted text over the scan, and
  `pdftotext` returns the lines in reading order ("Methane reacts with chlorine through a series of
  substitution reactions." first).
- The layer sits where the words are: the first line's box is y = 86.3 pt of 841.9 (0.103 of the height)
  against 0.10 in the photo, x = 37.1 pt of 595 (0.062) against 0.063.
- Quality tiers on a 960x1280 source: SMALL downscales to 930x1240 (259 KB), BALANCED and HIGH stay at
  960x1280 and differ only in JPEG quality (290 KB and 355 KB). A 300 dpi crop of the balanced page shows no
  visible compression artifacts.
- Not covered by this check: the page JPEG was prepared outside the app (no crop, no filter, no dewarp set),
  so the app's own `PageRenderer` path is exercised by unit tests but not by this render.

**A twenty-page project.** His four English pages repeated to twenty, through the same stages the app runs
(flatten, detect, group, recognise), one page at a time:

- 15 of the 20 pages finished inside the harness time limit in one run: mean 7.3 s per page on this box
  (decode 0.15 s, flatten 0.35 s, detect 2.0 s, recognise 4.6 s), and peak memory was **flat at 607 MB from
  page 5 through page 15**, so nothing grows with page count.
- Export of the twenty-page PDF through the app's writer: 2,440,250 B, 185 ms, peak JVM heap 17 MB, because
  each page is rendered, encoded and written before the next one and its bitmap is recycled.
- These are harness numbers on an x86 box with 4 threads, not phone numbers.

## Device test checklist (five minutes, his phone)

Do these in order and note anything that differs; each line is one thing to look at.

1. Install the APK. Open it. The home screen shows no crash notice; if one appears it says what went wrong last
   time, and Settings has Copy diagnostics to send it.
2. Tap the camera, allow it, and hold the phone over one page of print. A green outline should follow the page,
   and the photo should be taken on its own once the outline holds still. If not, tap the shutter.
3. Open the captured page in the editor. Drag one corner: the crop follows. Switch Original / Gray / B&W and
   back; the page must look the same as before when you return to Original.
4. Import one Arabic page and one English page from the gallery, then run OCR on each. Note the seconds it
   takes per page and whether the Arabic text comes out right-to-left and readable.
5. Export a searchable PDF, open it in any reader, and search for a word you can see on the page. It should
   find it. Repeat on the Arabic page with an Arabic word.
6. If anything goes wrong, open Settings and press Copy diagnostics, then send that text.
7. Tell me, per step, what happened. Nothing in this project has ever run on a phone; these seven lines are
   the only device evidence that exists.

Correction, made after the checklist was first written into a release: step 6 used to tell him to press "Crash on
purpose", and that control only exists in debug builds - it sits inside `if (BuildConfig.DEBUG)` in the settings
screen. A checklist for the release APK must never name a control that is not in it, or the person hunts for
something that is not there and concludes the app is broken. Every other step was re-checked against what the release
build actually shows: the camera, the editor filters, the gallery import, the read buttons, the searchable PDF toggle
and the diagnostics button all exist in release. The debug crash control is the only affordance that does not.

## Joining adjacent boxes into one line: measured, rejected

Idea: the detector splits a line into words, so read the merged crop instead. Measured on pages 2, 3 and 5
with the merged gap allowed at 1.5x and 0.6x the line height:

| Page | separate boxes (current) | joined, gap 1.5x | joined, gap 0.6x |
|---|---|---|---|
| 2, English questions | 17 lines, rec 3.7 s | 15 lines, rec 3.0 s, same text quality | 15 lines, rec 2.9 s |
| 3, English + table | 17 lines, rec 3.6 s | 13 lines, rec 2.6 s | - |
| 5, English tables | 16 lines, rec 3.1 s | **2 lines** | **2 lines** |

Joining does not fix the prose it was meant to fix, it is only slightly faster, and on a table page it
collapses rows into single wide boxes that then fail to read: exactly the table-breaking case to guard
against. Not adopted. Also measured and rejected: padding every crop by 15 percent to catch ascenders
(page 2's correct first sentence became gibberish, page 5 went from 16 lines to 2), because the wider crop
pulls in the line above and below.

So the remaining prose failures on pages 2, 3 and 5 are not crop geometry and not line joining.

**Upscaling the tight crop is not possible with this recogniser.** The bundled PP-OCRv5 mobile recognition
model has a fixed input height of 48: feeding a 96-pixel-tall crop fails with `Got invalid dimensions for
input: x`. Every crop, small or large, is resampled to that same 48 pixels, so scaling a crop up before
recognition cannot give the model more detail; it changes nothing at all (a 2x upscale followed by the
model's own resize is the same image). A second pass on low-confidence lines would have to differ some
other way (another model, or a different preprocessing), and the cheap options are exhausted here.

## Arabic: Both mode is not worth its cost

| Page | Both models | Arabic only |
|---|---|---|
| 7, worksheet | 14 lines, rec 24.9 s | 24 lines, rec 8.5 s |
| 8, grammar | 11 lines, rec 14.9 s | 17 lines, rec 5.4 s |
| 6, dense, sideways | 17 lines, rec 27.3 s, turned 270 | 20 lines, rec 10.7 s, turned 270 |

Arabic only is faster and no worse on these pages, and the lines the Latin model used to win were noise.
Both stays an explicit choice; an Arabic phone defaults to Arabic only. Page 6 also exposed a real bug
(fixed in ae3513a): the page turn was chosen by character count, and a wrongly turned page produced more
characters of garbage than the right one produced of Arabic, so nonsense won. The turn is now chosen by
characters weighted by confidence.

## Looking at the UI without a phone

`app/src/test/java/com/bscan/app/ui/ScreenRenderTest.kt` renders the real Compose screens on the JVM
(Robolectric with native graphics, Roborazzi capture) and writes PNGs to `/downloads/shots`:
`./gradlew testDebugUnitTest --tests com.bscan.app.ui.ScreenRenderTest`. The same-layout page and the
flow-text page are rendered with line boxes and Arabic in the data.

What that has already caught, and would not have been caught otherwise:

- Line direction used to follow the first strong character, so a numbered Arabic question (`٣ - عدد
  النواتج`) or one starting with a Latin letter (`A) حدد الفكرة...`) was laid out left to right with the
  Arabic run in the wrong place. `core/model/LineDirection.kt` now picks the direction from the script
  that dominates the line, on screen and in the PDF.
- The ruled template visibly puts every text line on its rule (the 2 December complaint), seen rather than
  only unit-tested.

**The real AlertDialog has still not been rendered.** With a dialog on screen Compose never reports idle
under Robolectric (it hung for 60 s even when the dialog was rendered alone, with no click involved), so
the tap-a-line editor's capture is disabled and the dialog's own window has never been looked at. If it is
captured later by drawing its content outside a Dialog window, that is a workaround, not proof that the
dialog itself renders correctly.

## Known imperfect, honestly

- **Handwriting is not solved.** PaddleOCR reads part of English print-style handwriting; Arabic
  handwriting comes out wrong. Tesseract is worse on both. Do not claim otherwise.
- **Rotated text** works for boxes at 90/270 degrees that are clearly taller than wide (>1.35x, >48 px).
  A near-square box of sideways text, or text at 45 degrees, is not handled. A vertical box's own
  reading order (right-to-left across columns of sideways text) is a heuristic: vertical boxes are read
  as one block before the upright ones.
- **Spread splitting** only triggers on a dark gutter. Flat-lit spreads are not split automatically
  (deliberate, see above); the manual "Cut in two" action exists and now takes a position (see below).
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

## Search across every project (14 Dec, night)

A student's second need after scanning is finding something weeks later, and there was no search anywhere,
not even inside one project.

- **No migration.** Search reads the text that is already stored on each page (`edited_text`, falling back to
  `ocr_text`), so there is no new table to keep in step and nothing that can lose an existing project. The
  v6 schema is untouched.
- **Substring, not word matching.** A word tokenizer would not find "المحاضرة" when he types "محاضرة". The
  query is `LIKE '%query%'` over both text columns, joined to the project for its name, newest project first,
  capped at 100 hits. At the size of a student's library - hundreds of pages of a few kilobytes - this is a
  scan of a few hundred kilobytes.
- Tested with his words: "محاضرة" finds "المحاضرة", a search finds his edited text rather than only the
  original, a word in the middle of a sentence is found, and a page that does not contain it is not returned.
- The results screen: a search field at the top of the projects list, results as rows with the project name,
  the page name and two lines of context around the match, tapping a row opens that page in the editor. The
  field searches as he types (180 ms debounce, the previous search cancelled), and fewer than two characters
  clears the results instead of searching everything.

### Bug pass over search (14 Dec, late)

- **A `%` or `_` in what he types was a SQL wildcard.** Searching "100%" would have matched every page in
  the library. The query is escaped now (`ESCAPE '\'`) and `SearchText` escapes the three characters that
  matter; a test proves "100%" matches only the page that contains a percent sign.
- **Arabic diacritics broke the match.** "مُحَاضَرَة" did not find "محاضرة". The query drops the harakat, the
  superscript alef and the tatweel, and collapses runs of spaces; four tests.
- **Arabic and English headings looked different in the results list.** The system Arabic face often ships
  only a regular weight, so an Arabic project name read as body text next to a bold English one. The headings
  now ask for synthesis explicitly and run a little larger, and the rendered screenshot shows both scripts at
  the same weight.
- A search that runs while a background read is saving that page reads either the old text or the new one,
  never a half-written row: the save is one `UPDATE` statement, which SQLite applies atomically. No change was
  needed; the results list may simply be a moment behind, which the next keystroke fixes.

## Read one page again from the editor (14 Dec, night)

A wrong crop is the biggest cause of wrong text, so the editor now has "Read this page": it saves the crop he
just set, reads that one page with the current engine settings, and saves the text - without touching the
rest of the project. Before, he had to go to the OCR screen and either read the whole project again or work
out how to target one page.

## Bug pass over tonight's changes (14 Dec, late)

- **Sideways-only pages probed the wrong script.** The routing probe looked only at upright lines, so a page
  whose only text runs down it (a book spine, a cover title) had nothing to probe, defaulted to Latin and read
  Arabic sideways text with the wrong model. The probe now falls back to the sideways boxes. Page 1 of his
  photos is exactly this case.
- **A page queued twice was read twice.** A retake, or two callbacks for one capture, would put the same page
  in the background queue again. The queue now remembers what is waiting and reads a page once; a test pins it.
- Session cache: checked, no bug. The cache holds at most four sessions (detector, two recognisers, and the
  duplicate a second model set would need), and a stale session can only exist if the model files change
  underneath a running process, which the checksum check prevents.

## Failures speak the person's language (14 Dec, night)

Export failures used to be English sentences thrown from the writer, wrapped by the screen in a localised
"Export failed: %s" frame, so an Arabic phone showed an English sentence inside an Arabic frame. The writer
now throws `ExportException` with a reason - `NO_PAGES`, `NONE_READABLE`, `WRITE_FAILED` - and the screen
says each of those in English or Arabic from resources. The three hostile-input tests now assert the reason
rather than a message string, which is the thing the screen actually branches on.

Anything without a known reason still shows the system's own text inside the localised frame; that is honest
about not knowing, rather than pretending.

## Backgrounding a long run: the honest position

There is no foreground service. The work runs in the view model, so it keeps going when the app goes to the
background, but Android may kill the process during a long run - a two-hundred-page OCR is the case to
watch. Two things bound the damage rather than removing the risk:

- each page is saved as soon as it is read, so a killed run loses at most the pages in flight (two), not the
  whole run;
- the run loop is tested to give every page exactly one final state, so a killed page cannot leave a
  half-written row.

A foreground service is the proper fix and is deliberately not done yet: it needs a service type declaration
for targetSdk 35, and a misdeclared service crashes the app on launch. That is not something to ship without
a phone to try it on.

## One model per line, chosen by the page's script (14 Dec, night)

The script setting used to be one model for the whole page, chosen by the phone's language, with a third
"Both" option that ran both models on every line (4 to 7 times the time). Neither is right for his
worksheets, which mix Arabic questions with English words on the same page.

Measured on his pages (harness, one core, detector at 960; characters, Arabic characters, recognition time):

| page | Latin only | Arabic only | routing |
| --- | --- | --- | --- |
| 2, English questions | 17 lines, 342 ch, 4.7 s | 17 lines, 471 ch, 7.4 s | 16 lines, 330 ch, 4.3 s, 0 re-reads |
| 3, English + table | 16 lines, 231 ch, 4.5 s | 16 lines, 284 ch, 6.9 s | 16 lines, 242 ch, 3.7 s, 0 re-reads |
| 7, Arabic worksheet | 4 lines, 28 ch of garbage, 6.5 s | 19 lines, 643 ch, 10.9 s | 19 lines, 643 ch, 10.7 s, 7 of 44 re-reads |

How it works: a probe of up to four lines with the Arabic model (which carries Latin characters too) decides
the page's script; every line is then read with that one model, and a line is re-read with the other model
only when its text holds letters but none of the page's script. The first version used a confidence
threshold instead and re-read 14 of 47 lines on an English page for no gain; the script test is what makes it
cheap.

`PaddleScript.AUTO` now means this routing, and it is the default on every phone regardless of the phone's
language. The setting is still there for anyone who wants to force one model; its label changed from
"Both (slower)" to "Automatic (Arabic and English)".

Also fixed in the same pass: the detector floor from earlier was hurting his 1280 px pages (raising detection
from 960 to 1280 turned page 2's first line into "26 Mthanr wctn."). The floor now applies only to a photo at
least twice the detector's size: `max(setting, min(1280, longEdge/2))`, so his pages stay at 960.

Not measured: page 6 (dense Arabic, sideways). The harness path used for this comparison does not apply the
app's page-rotation step, so its numbers are not comparable; the routing runs after rotation in the app.

## Improvement: a page is read while you keep scanning (14 Dec, night)

A student scanning a chapter had to wait for the whole chapter to be read after the last photo. Now each
captured page is queued for reading as soon as it lands in the project, and the reading happens in the
background while the camera stays open.

- `BackgroundOcr` is a bounded queue (three waiting pages) with one page in flight. One at a time is
  deliberate: while the camera is open the phone must keep producing preview frames and captures, and
  taking the machine for the background read would cost more than it saves.
- When the queue is full the page is simply not queued; it is read normally from the OCR screen later.
- A page that fails is dropped without stopping the queue, and the queue is not tied to any screen, so it
  keeps working if the camera is closed.
- Wired into the camera after a capture, after a two-page spread, and after a retake.

Five unit tests cover the queue: a page is read in the background, never more than one at a time, a full
queue refuses instead of growing, a failing page does not stop the next one, and cancelling stops the work.

Not measured: how the background read competes with the camera on a real phone, and whether it makes the
preview drop frames. That is a device question and it is on the checklist.

## Improvement: the OCR models are loaded once, not once per page (14 Dec, night)

The engine built a fresh ONNX session for the detector and for each recognition model inside every
`recognize()` call, and closed them again afterwards, so every page paid to load 4.8 MB + 8 MB of weights
from disk and initialise them. Measured on the harness box with the same runtime and the same three models:
**building the three sessions takes 390 ms every time** (cold 394 ms, immediately repeated 390 ms), so a
page was paying that on top of its inference, and two pages in flight kept two full copies of every model.

`SessionCache` now keeps one session per model file for the life of the process, and the character lists are
read once instead of per page. Three unit tests pin it: a model is built once and reused, different models
stay apart, and eight pages starting at the same moment still cause exactly one load. The lock is held while
a model is built on purpose - two pages starting together must not both load 13 MB.

Not measured: the real saving on the phone, because ONNX Runtime's Android build cannot run in a JVM unit
test. 390 ms per page on this box is the floor of what it removes.

## Deliberate breakage: what the app does when things go wrong (14 Dec, night)

Every case below was walked on purpose. "Tested" means a unit test does it; "reviewed" means the code path
was read and there is no headless way to run it.

| Case | Verdict |
| --- | --- |
| Empty project exported | Tested: clear "This project has no pages to export", no file left behind |
| Project with one page and no OCR | Tested: exports fine; the searchable layer is simply absent |
| 50 MB image | Tested: decoding samples down (`calculateInSampleSize`), a 2400x3200 photo decodes within the 1600 cap instead of 30 MB of pixels |
| Corrupt or truncated file | Tested: that page is skipped and counted, the other pages still export |
| File that is not an image | Tested: skipped, counted, rest exports |
| Every page unreadable | **Bug found and fixed**: the writer threw "A PDF needs at least one page" (a developer message) instead of a sentence about the pages; the check now runs before the writer finishes |
| Cancel mid-OCR | Tested (PageRunTest): cancelling stops the queue instead of draining it |
| Two exports at once | **Bug found and fixed**: both wrote the same `.name.tmp`, so a fast double tap could corrupt the PDF; temp names are unique now and a reported export is always a real PDF |
| Storage full during export | Tested with a read-only directory: the IO failure surfaces as an error, and the target PDF is only renamed into place at the end, so a half-written export is never presented as complete |
| Process killed mid-export | Reviewed: the target is never partially visible; the stray temp file is now swept after an hour |
| Stray temp files | **Bug found and fixed**: unique temp names would pile up after a kill; files older than an hour are deleted at the start of an export |
| Font cannot render a glyph | **Bug found and fixed**: one character Helvetica cannot encode (a euro sign, a CJK glyph) used to drop the whole line from the searchable layer; now only that character is dropped |
| Arabic-only phone | Tested: every string in `values/strings.xml` has an entry in `values-ar/strings.xml` (and no orphans), and RTL is on |
| Rotating during capture | **Bug found and fixed**: rotation recreated the activity, which cancelled the save coroutine with the screen, losing the page that had just been photographed. The activity now handles the configuration change itself and Compose reflows |
| Backgrounding during OCR or export | Reviewed, limitation: the work runs in the view model, not tied to the screen, so it continues in the background, but there is no foreground service, so the system may kill it on a long run. A 200-page OCR would be the case to watch |
| Camera permission denied | Reviewed: rationale, a permanent-denial message, and a gallery fallback |
| Storage permission denied | Reviewed: nothing to deny - the gallery uses the system photo picker and export uses SAF, and the app's own files are private |
| No camera hardware | Reviewed: `hasCameraHardware` false shows the unavailable state and offers gallery import |
| 200 pages | Tested: 200-page export is 358,639 B in 644 ms, every page present in the file |

Still honestly unfixed: exception text that reaches the screen from the exporter is English inside a
localised "Export failed: %s" frame. The frame is Arabic; the detail is not.

## Signing and updates

Every release up to and including v0.5.5 was an `assembleDebug` build on a fresh GitHub Actions
runner, so each one was signed with a debug key generated on that run: seven releases, seven
different certificates. Measured with `apksigner verify --print-certs` on the published assets:

| release | certificate SHA-256 |
| --- | --- |
| v0.4.6 | f1a7a9a9969e9bfb5108fd3a44fa70c9c19282419fbcada477a55d38514476c0 |
| v0.4.7 | f9d6a5814e58b1cf02fe1afb707da3cb27befced754f06e12ba8355145bbaf0e |
| v0.5.0 | 98b78dfdf34159236ec1d2b747bf939b9976fc3bfd8617332d982a7546a70782 |
| v0.5.1 | 3d0c82be3f99b929224eee2e5a3d1a1dac2c65043ecd0081b8fc122d78bde91f |
| v0.5.3 | 38d73e66551e33451afe569c12ac0e879886b398ec657e7b0eb81f3624faf653 |
| v0.5.4 | c3cc70a98a1ce283b76d1e742ab7ff40560282767efd958f1a279d6c93dd889c |
| v0.5.5 | 92b6c73865831f5999a08caee1d77193f1d3fd9c145d7232d2ef1ca70eb37a65 |

From v0.5.6 on there is one release key:

- Certificate SHA-256 `e6a064a50b93cd1c3bd9759ece3345138f66e441b1d12238d37d9b49dc1f3cd0`,
  RSA 2048, `CN=BScan, O=BScan, C=EG`, alias `bscan`, PKCS12, 10 000 days from 2026-12-14.
- Two consecutive `assembleRelease` builds produced byte-identical APKs carrying that certificate.
- The keystore and its password exist only in the vault, stored as base64 in the password field of two
  login entries ("bscan release keystore (base64, PKCS12, alias bscan)" and "bscan release key
  password (store and key password)"). They are write-only: nothing can print them back, including
  the owner in the vault UI. The copy links shown when they were created are the only route to the
  value for a human, and they expire after seven days.
- Recovery has two routes, and only one of them is verified end to end:
  1. `signing/bscan-release-keystore.jks.enc.b64` in this repo, AES-256-CBC with 200 000 PBKDF2
     iterations, passphrase in the vault. Verified on 2026-12-14 by decrypting the committed blob,
     comparing the bytes with the original keystore and reading the certificate SHA-256 back as
     `e6a064a5...1f3cd0`. This route works as soon as the vault allows sandbox use for the
     passphrase entry, and needs nothing else.
  2. The base64 keystore stored in the vault itself. **Unverified**: nothing can read a vault value
     back without the owner allowing sandbox use for that item once, so nobody has ever read this
     copy back. Treat it as a second place the key might be, not as a proven backup.
- Recovery on a fresh machine: `tools vault write-file --name "<keystore entry>" --key password`
  writes the base64 to a private file, which needs the owner to allow sandbox use for that item once
  (the command returns an approval link until he does). Then `base64 -d` the file to `release.jks`
  and export `BSCAN_KEYSTORE_PATH`, `BSCAN_KEYSTORE_PASSWORD`, `BSCAN_KEY_ALIAS`,
  `BSCAN_KEY_PASSWORD` before `./gradlew assembleRelease`.
- Releases are built, signed and uploaded from the working machine with the repo token. GitHub
  Actions no longer publishes APKs; a push runs the unit tests only. The signing config reads those
  four environment variables and leaves a release build unsigned when they are absent, so a build
  can never quietly fall back to a throwaway debug key.
- If the vault entries are lost, the next release cannot install over v0.5.6 and the owner has to
  uninstall once more, losing whatever is in app storage. Only he can decide whether to keep a
  personal backup of the key somewhere he controls.
- The owner's phone had v0.4.7 installed, whose key cannot be reproduced, so v0.5.6 is a one-time
  uninstall: project data in app storage goes with it, so export PDFs from v0.4.7 first. Every
  release from v0.5.6 on installs over the previous one and keeps his projects.

## Copy-paste order of a mixed Arabic/English line (v0.5.19)

The text layer of a line that mixes scripts used to be written as one text block per script run, so a
reader had to sort the runs by position and the copied text came back with the Arabic words out of order.
It is now one text block for the whole line with the font switched per run and each run placed by its own
matrix. Arabic runs are written word by word with a real space glyph between words and between the scripts.

Measured on the PDF the test writes (`app/build/test-pdfs/mixed.pdf`, line "المحاضرة الأولى Lecture 1"),
copied with three readers:

| reader | copied text |
| --- | --- |
| PyMuPDF `get_text()` | `Lecture 1` then ` المحاضرة الأولى` on the next line |
| MuPDF `mutool draw -F txt` | same |
| Poppler `pdftotext -raw` | `Lecture 1 ‫الأولى‬` then `‫المحاضرة‬` |

Before the change the same readers gave `Lecture 1لمحاضرة الأولى` (no space between the scripts, and
Poppler reordered the Arabic words). Still not right: Poppler puts the two Arabic words on separate lines,
and the Latin run is copied before the Arabic because that is where it sits on the page (the Arabic starts
at the right edge); a reader that sorts by position cannot be told otherwise from inside the PDF. The order
of the Arabic words is correct in two of the three readers. Not tried in a phone PDF viewer yet.

## Scan loop: what the shutter waits for (v0.5.20)

Before: the shutter stayed disabled until the whole save had finished. The camera wrote the photo, then on
the main thread the app copied it into the project folder and fsynced it, inspected it, decoded and wrote a
thumbnail, inserted the page, re-read the project through a Flow just to learn the new page id, wrote the
crop outline as a second database write, and only then re-armed the shutter and queued the OCR. With auto
capture on, the next shot waited for all of that too (`LaunchedEffect(live.isStable, autoCapture, isSaving)`).

Now: the shutter is held only while CameraX writes the photo to the cache file. On `onImageSaved` the button
is live again and the rest goes onto a single save queue that runs the jobs in the order the photos were
taken, one at a time, so page order matches the shots and only one full-size bitmap is in memory. Auto
capture fires again as soon as the camera is free, capped at two queued saves. For a two-page spread the
whole decode + two perspective crops + two quality-95 encodes, previously inside the shutter's path, now run
on the queue.

The page id now comes back from the insert (`addCapturedPageWithId`), which removes the Flow re-read from the
path and fixes a real race: with saves queued, "the last page of the project" could have been the shot after
this one, so the crop outline could attach to the wrong page.

Stage timings are logged on the device under tag `BScanCapture` (`camera <ms>`, `store <ms>`). They are not
measured here: this machine has no phone and no emulator (no KVM), so the milliseconds per stage have to come
from his phone.

## The capture queue belongs to the application (v0.5.21)

v0.5.20 moved the save off the shutter but left the queue inside the camera screen, so leaving the screen
while shots were still queued dropped them. That is the worst kind of bug here: he would find out later, when
a chapter is missing a page and there is no way to tell which.

Now `CaptureSaver` lives in the app container with the app's own coroutine scope, and every shot is written as
a small text record next to its photo in `files/pending-captures/` before it is queued. The record holds the
photo path, the project (or the scan session), the outline he saw, whether it was an open-book spread, and
when it was shot. The record is deleted only once the page is stored. On the next launch the application
picks up everything still in that folder and stores it, oldest shot first, in the same order, so page order
survives a kill. The first shot of a session creates the project and writes its id into the records still
waiting for that session, so a kill between two shots does not split one session into two projects.

What is not silent: a shot whose record could not be written, or which fails to store three times, keeps its
photo and its record and is counted, and the camera screen shows "%d page(s) could not be saved". Photos with
no record at all (the process died between the camera writing the file and the record being written) are
removed after an hour and the count is logged. Nothing is deleted while it might still be a page he shot.

OCR handoff moved with the queue, so a page stored after he has left the camera is still read in the
background. A retake now also goes through the queue and the screen goes back as soon as the photo is written;
if the retake fails the old photo stays, so nothing is lost, and the failure is counted and shown.

Tested: 7 new unit tests on the record format, ordering, unreadable records, the session-to-project rewrite,
record deletion, the orphan sweep, and where the camera writes its shots. Full suite green. Not verified on a
phone: no phone or emulator here (no KVM).

## Bug pass after the capture refactor (v0.5.22)

Found and fixed:
1. A spread could store a page twice. The record stayed whole until both halves were stored, so a kill (or a
   failure on the second half) left a record whose first half had already become a page; picking it up again
   stored that half a second time. The record is now rewritten after each stored half, so a replay resumes
   with the half that is still missing.
2. A shot whose record could not be written was dropped from the queue. The photo stayed on disk, unclaimed,
   and the orphan sweep removed it an hour later: a silent lost page. It is now queued anyway, so it is
   stored whenever the run survives, and the record write failure is counted and logged.
3. The pending and failure counters used `value += 1` from the main thread and the worker at the same time,
   which loses updates. Both use atomic updates now.
4. The stale reading could win. The background read queued when a page was shot and a re-read the user asked
   for after fixing the crop could both run; whichever finished last was saved, so the older, worse text could
   land on top of the newer one. Every reading now takes a token, and only the newest may save (`OcrReadGuard`,
   5 unit tests). The editor says so plainly when its own result was replaced.
5. A search that failed showed "No page contains that." It now says the search could not run, in both languages.
6. Half-written record files (`.tmp`) were never cleaned up; the sweep covers them now.

Checked and deliberately not changed:
- A single-page shot cannot be stored twice by a replayed record: `importLocalFile` moves the photo (deleting
  the source) before the row is inserted, so a replay finds no photo, drops the record and logs it.
- A search cannot read a half-written page: `updateOcr` is one UPDATE statement, so a reader sees the old row
  or the new row, never a mix.
- Double-tapping re-read is already refused by the `busy` guard.

## Search hits now show the words he searched for (v0.5.23)

The snippet under a search hit was cut around the page title, not around the match: on a page of a few
thousand characters it showed the top of the page, which is the one place the match is not. It is cut around
what he typed now.

The snippet also finds the match when the page prints the word with harakat, using the same loose comparison
the query normalisation already used. Measured on the corpus: 1 of the 10 OCR text files contains Arabic
marks (2 marks in 400 characters, the grammar page), so a page that prints them is rare but real, and it is
exactly a page he would search.

Tests: the snippet lands on the match rather than the top of the page, and it finds a marked word from an
unmarked query. Both in `SearchRowTest`, which also renders the row for the screenshot.

That gap is closed (later than this entry was written): `search_text` is a real column, `MIGRATION_6_7`
backfills it for pages that already exist, `ProjectDao.searchPages` matches against it with `ESCAPE '\'`, and
`refreshSearchText` keeps it in step on every write. A page that prints harakat is found by an unmarked query.

## The Arabic heading now measures equal to the Latin one (v0.5.24)

Measured, not eyeballed. Same text size (14sp at 3x), same style object, two rows:

| | ink in the glyph box | ink height | body height |
| --- | --- | --- | --- |
| Latin bold | 0.293 | 41 px | x-height 23 px, cap 30 px |
| Arabic, bold weight | 0.192 | 41 px | 33 px |
| Arabic, black weight (synthesised) | 0.256 | 41 px | 33 px |

So the Arabic was never smaller: its body height (33 px) already sits above the Latin x-height (23 px) and at
the Latin cap height (30 px). It was lighter: 65% of the Latin ink at the same size, because the Arabic face
puts a thinner stroke down. The v0.5.17 change asked for Bold plus size +5%, which did not help, because a
bold cut exists and so no synthesis was applied.

The fix is weight, not size: an Arabic heading asks for 900, which forces synthesis on a face with no black
cut, and lands at 0.256 ink against 0.293 for Latin. On the rendered rows, measured off the screenshot at the
same scale: Arabic 0.265, Latin 0.296, so 89% of the Latin ink where it used to be 65%. What is left is the
Naskh letterform against Roboto, not weight.

The numbers come from `ArabicHeadingMetricsTest`, which prints them so the next change to these rows can be
argued with measurements.

## Search matches a normalised copy of the text (v0.5.25, schema v7)

The database match compared the normalised query against the raw stored text, so a page that prints its words
with harakat was not found at all by a query without them. The snippet already handled it; the match did not.

Now each page carries `search_text`: the text a search reads (his correction when there is one, the engine text
otherwise) with harakat, the superscript alef and tatweel removed and Latin lower-cased. It is written by the
repository on every path that can change that text - a fresh reading, his text correction, his per-line
correction, restoring the previous reading - and `searchPages` matches only against it. The query side is
lower-cased to agree with it.

Migration 6 -> 7 adds the column and backfills every existing page in the migration itself, because a page he
already scanned has to be findable right after the update, not after it is read again. Tested against the
schema v6 that actually shipped (read from the exported `6.json`), with three real rows: one with marks, one
with only his own corrected text, one with no text. `MigrationSixToSevenTest` asserts the marks are stripped,
that his text wins, and that an empty page gets nothing.

`PageSearchTest` gained the end-to-end case: a page whose engine text carries harakat is found by an unmarked
query through the real write path (`LocalProjectRepository.saveOcrResult`), not by a hand-made row.

## Bug pass on the schema change (v0.5.26)

Checked every path that can change what a search reads:
- A fresh reading (background, editor re-read, the OCR screen's own run) all go through
  `saveOcrResult`, so they all refresh the search copy. No caller writes `ocr_text` through the DAO directly.
- His text correction, his per-line correction and "go back to the previous reading" refresh it too.
- The new half from splitting a page carries no text, so its search copy is cleared with it.
- Deleting a page or a project needs no cleanup: search reads the pages table itself, there is no separate
  index to leave behind.

Two real holes, both fixed:
1. The write and the refresh of the search copy could interleave with another text write. A background reading
   finishing while he types in the editor could leave the copy made from the older text in place, so the page
   would be found by the reading he had just replaced. The four text-writing paths are serialised now, so the
   copy always matches the text written last.
2. The migration chain had only been tested as 6 -> 7. A phone still on schema 5 upgrades through 6 to 7 in one
   go, so the chain is tested too: v5 schema, real row with a marked word, both migrations run in order, and
   the backfilled search copy is asserted.

New tests: the chained upgrade, and "going back to the previous reading changes what a fresh search finds"
(through the real repository, not hand-made rows).

## Pages nobody read are now visible (v0.5.27)

The background reading queue is bounded (three waiting, one in flight) and skips a page when it is full, on
purpose: a full queue must not stall the camera. The consequence was invisible - a long chapter could end up
with pages that were never read, so they were not searchable, and nothing said so.

Now a project knows `pagesNotRead`: pages with no engine text and no correction of his own. The project card
says "%d page(s) not read yet - tap to read them" in the warning colour (pending work, not a failure), and
tapping it opens the reading screen for that project. It shows on the home list and the projects list, which
share the card.

Checked visually: the card was rendered with one unread page and one read page, and the line reads clearly in
the amber warning colour without crowding the page count or the date (shot: `shots/project-card-unread.png`).
Tests: `PagesNotReadTest` - unread pages counted, a correction alone counts as read, whitespace is not a
reading, a fully read project counts none.

## Plurals, and reading only what is missing (v0.5.28)

The project card said "1 page(s) not read yet", which reads like a form letter. It is a plural resource now:
English has one and other; Arabic has its own five forms (one, two, few, many, other), written out rather than
built with a placeholder, because "صفحتان" and "3 صفحات" are not the same word with a number in front.

The reading screen can read only what is missing. A run takes a scope: every page, or only the pages with no
engine text and no correction of his. The line on a project card opens the screen in that second mode; the
screen shows which mode it is in and lets him switch to reading everything, and the OCR screen's own start
button still reads the whole project. The selection rule lives in `pagesToRead` (no Android in it), so the test
exercises the real function instead of a copy of it: unread picked, a full run reads everything, a single page
in scope is respected in both modes.

## Bug pass over the unread line and the unread mode (v0.5.29)

Fixed:
1. Unread mode with nothing to read offered a start button that did nothing. `start()` returned silently, so the
   screen looked broken. The state now carries how many pages the run would actually read, and when that is
   zero the screen says "Every page here has been read already." (or "nothing to read in this project yet" for a
   full run) instead of showing the button.

Checked, no change needed, with the reason:
- The unread count on the card follows a reading run: the projects list observes both tables through a Room
  flow, so every page write invalidates it and the card recomputes. Not covered by a test (it is Room's
  invalidation, not our code).
- The plurals under a locale that is neither Arabic nor English fall back to the default `values/` strings,
  which is the English plural resource. No crash path and nothing to add.
- Deep links made before this change (no `unread` query) still open the reading screen: the argument is
  declared with `defaultValue = false`, so the query is optional.
- The unread line is a click inside a clickable card. Verified with a UI test rather than by argument:
  tapping the line fires only the reading action, tapping the project name fires only the card's own click.

## Export a page range, not the whole chapter (v0.5.30)

He scans a sixty-page chapter and wants to send pages twelve to twenty to someone. The export screen wrote the
whole project, every time, and there was no way to ask for a slice.

Now the screen has a range: two ends moved a page at a time (a slider cannot land on page twelve), the count it
will write ("9 of 60"), and "All pages" to go back. The button says how many pages it will write when the range
is not the whole project. The exporter takes the range and writes only those pages, in project order.

Both ends stay inside the project and the right way round, and the range is clamped again when the export runs,
so a project that shrank while the screen was open cannot produce an empty or out-of-bounds export. A range on a
project with no pages yields nothing to export, which is the existing "no pages" reason.

Checked: the row rendered and inspected (`shots/export-range.png`), seven unit tests on the range arithmetic
(whole project, a slice, one page, ends swapped, past the end, project shrank, empty project), full suite green.
Not verified on a phone.

## Contrast audit (v0.5.31)

The "Pages" label on the range row looked almost invisible in the render. The label itself was not the bug: it
takes the ambient content colour, which is correct inside the screen's Scaffold, and my render harness put it in
a bare `Column` where the ambient colour is the light theme's black. The harness is fixed to render on the app's
own background, and the label is bright there.

But checking every colour that is used as text against the surfaces it is used on found three real failures.
WCAG AA asks 4.5:1 for small text:

| colour | was | on | now |
| --- | --- | --- | --- |
| muted text (dates, hints) | 3.20:1 | elevated surface | 4.92:1 |
| muted text | 3.93:1 | background | 6.05:1 |
| muted text, light theme | 4.43:1 | light background | 5.07:1 |
| accent as text, light theme | 3.82:1 | light background | 5.53:1 |
| warning, light theme | 2.97:1 | light background | 4.68:1 |

Everything else already passed: onBackground 17.1, secondary 7.3, accent (dark) 8.7, error 6.8, warning (dark)
11.2, success 9.7.

`ContrastTest` now checks these pairs and fails below 4.5:1, so the next change to a colour token has to argue
with numbers. The muted colour is used by the project card's date line, the settings and the import preview; all
of them get the raised value.

## Disabled controls keep their own colour (v0.5.32)

Raising the muted colour for legibility (v0.5.31) had a side effect worth catching: the import preview used
that same colour to dim a control that cannot be used, so the fix would have made disabled controls look
available.

`disabled` is its own token now: 3.20:1 on the dark background, still dimmer than muted text (6.05:1), used by
the import preview's disabled icon and label. Disabled controls are exempt from the 4.5:1 rule, but they still
have to read as disabled, so `ContrastTest` checks both halves of that: the disabled colour is dimmer than the
muted one, and it is not invisible (at least 3:1).

Rendered and inspected the project card with the raised muted colour: the date line is legible without competing
with the project name or the unread line.

## Open the PDF he just made (v0.5.33)

After an export the screen offered Share and Save to device. There was no way to look at the result before
sending it to anyone, which is the first thing you want after a chapter export: is it the right pages, is the
crop right, did the searchable layer land.

An Open button now hands the file to whatever PDF viewer the phone has, with a read grant on the file, and if
there is no viewer at all the screen says so in his language instead of doing nothing.

Range bug pass, checked by reading the paths rather than by new tests:
- A one-page project hides the range row and exports that page.
- Pages deleted while the screen is open: the range is clamped when the project flow re-emits and again when the
  export runs, so the export can never be empty or out of bounds.
- Changing the range while a run is in progress is refused, and a finished export's file is cleared when the
  range changes, so he cannot share a PDF that does not match the range on screen.

## The page next to its text (v0.5.34)

The reading screen shows each page's text so he can correct it, and showed nothing of the page itself. Correcting
a reading without seeing the page means trusting memory of what it said. Each page now carries a small thumbnail
(44x60 dp) next to its page number, using the stored thumbnail and falling back to the original photo, and
tapping it opens that page at full size in the editor.

Rendered and inspected (`shots/ocr-page-thumb.png`) with one of his own pages: the thumbnail is legible at that
size and the row stays compact next to the page label.

## The thumbnail evidence was wrong, not the thumbnail (no release)

The shot I sent of the page thumbnail showed an empty box with a dot in the middle, and I described it as a page.
What it actually was: the loading spinner, captured before the bitmap arrived. `SampledLocalImage` loads off the
main thread, and the render test captured once after `waitForIdle()`, which does not wait for that load. The
first time I ran the test it happened to have loaded and the shot was a real page; when the same test ran again
inside the full suite under load it had not, and that second, worse shot is the one I sent.

So the app is fine and the harness was racy, and the claim was unsupported either way. `OcrPageHeaderTest` now
captures until the thumbnail box actually contains an image (measuring how much of the box varies from its first
pixel) and fails if it never does, so an empty box cannot be reported as evidence again. Measured on the current
shot: ink fraction 0.991, and the cropped thumbnail shows his own worksheet page.

No APK for this: the app did not change, only the test that watches it.

## Every image-dependent shot now has to prove it has content (no release)

`RenderShot.captureWithContent` captures until a named region of the shot shows variation, keeps that shot and
fails when the content never arrives. It is used by both shots that depend on the image loader: the page
thumbnail on the reading screen (watching the thumbnail box) and the project card (now given a real cover, so it
exercises the loader instead of drawing an empty placeholder).

The other shots - search rows, export range, export switch, flow text, same-layout text, editor actions - are
text only and load nothing asynchronously.

Bug pass on the thumbnail change, checked by reading the paths:
- Sixty pages of thumbnails are safe: the loader is an LRU sized by allocated bytes, and only the visible rows
  compose.
- A missing thumbnail falls back to the original photo; if that is gone too the row shows the broken-image icon,
  not an empty box.
- Tapping a thumbnail whose page was deleted in the meantime lands in the editor, which already reports
  `editor_page_missing` rather than crashing.

## Put a page where it belongs (v0.5.35)

The project screen could move a page one place at a time. A sixty-page chapter shot slightly out of order is not
fixed with fifty-two taps: the page that was shot late has to be able to go straight to its place. The page
actions now have "Move to…", a dialog with the position ("Page 12 of 60") and one confirm, and the page stays
selected where it lands.

The ordering itself is a pure function, `PageOrder.moveTo`, tested with six cases: forward, back, first, last,
positions outside the list (both ends clamp), staying put, an unknown page id and a one-page project.

Checked: full suite green. The dialog is not in a render test, because an AlertDialog never reports idle under
Robolectric in this project (documented earlier); what is verified is the ordering logic and that the screen
compiles and wires the action.

Bug pass on "Move to…", by reading the paths:
- The reorder goes through the same `getPages` + `reorder` pair as the arrow buttons, so the database side is
  unchanged.
- A position past the end clamps inside the list, and the screen's selected index is clamped where the list is
  read, so a clamped move cannot leave the selection pointing past the last page.
- The dialog reopens at the page's current position, and it cannot open for a project with no pages.
- The list refreshes because the screen observes the project, and a reorder touches it.

## Walk the chapter page by page (v0.5.36)

Correcting a chapter meant: open a page, fix it, Back, pick the next page, wait for it to decode. Sixty times. The
editor had no way to move to the next page.

The editor's top bar now has previous and next page arrows, enabled only when there is a page on that side. Each
move saves the current page first through the same path as Save, so a crop or rotation he just made is not
dropped by walking on. In the back stack the move replaces the current page rather than stacking editors, so Back
still returns to the project rather than replaying sixty pages.

The neighbour lookup is a pure function, `PageNeighbours.of`, tested with five cases: middle, first, last, single
page, unknown page id.

## A report he can paste into a chat (v0.5.37)

The bottleneck in every report so far was the same: "it crashed" or "it felt slow" arrives with nothing attached
to it, and answering needs a round trip of questions. Settings now has a **Copy diagnostics** button, and the crash
notice on Home has **Copy** next to **Dismiss**. Both put one block of plain text on the clipboard:

```
BScan diagnostics
device: realme RMX1971
android: 11 (sdk 30)
app: 0.5.37 (50)
locale: ar_EG
library: 3 projects, 41 pages, 7 not read
timings: camera 410ms; store 62ms; read 1890ms
last crash:
time: ... / thread: main / java.lang.IllegalStateException: ... / top 20 frames
```

What it never carries: page text, project names, file paths, images. The crash entry is the one place that could
leak a path, so every absolute path in it is replaced with `<path>` before it leaves the phone
(`DiagnosticsReport.redactPaths`); the tests cover that with a `FileNotFoundException` carrying a page photo path.

Where the numbers come from:

- versions and locale: `PackageManager` and the resources configuration, read at the moment of the copy;
- counts: three `COUNT(*)` queries (projects, pages, pages with neither engine nor edited text), no names read;
- timings: an in-memory ring of the last 8 entries, fed by the three places that already time themselves — the
  camera shot (`camera`), the store of one shot (`store`, added here, measured around the retry loop) and the
  background read of one page (`read`, added here). logcat is useless to him, so the numbers have to live inside
  the app; 8 entries is deliberately small.

Measured: 259 unit tests pass (1 skipped, the known Robolectric dialog hang), including 6 new ones for the report
builder and the redaction. Two render tests assert the pixels: `diagnostics-section.png` (English) and
`diagnostics-section-ar.png` (Arabic, right-to-left, no clipping, the copied line included), plus
`crash-banner-copy.png` where Copy and Dismiss both fit on one line beside a three-line message.

The clipboard is proven too, not just the text: `DiagnosticsClipboardTest` runs the real path under Robolectric
with the real application object, presses the same function the button calls, and reads back what the clipboard
holds — it starts with "BScan diagnostics" and carries the android, app, library and last-crash sections. That
also proves the container can build the report on a device without the app having crashed first.

Not verified on a phone: the system copy toast suppression on Android 13+ (Robolectric has no such UI), whether the
system's own "copied" chip appears on his Realme, and the real timings it produces. The text shape and the
clipboard write are proven; the numbers in it are not.

## The suite has to be worth trusting (build change, no release)

One full run in three failed `OcrPageHeaderTest` with a Compose-internal error ("Asking for measurement result of
unmeasured layout modifier") while the same test passed alone and passed on the next full run. A suite that has to
be re-run until it is green is worse than no suite: it teaches the habit that eventually buries a real failure.

Cause: every test class in one JVM. Compose and Robolectric both keep process-wide state, and a render test that
runs after a dozen others can land inside Compose's own layout machinery in a state no single test creates.

Fix: the suite runs in two halves, because only the render classes need the isolation and forking every class
costs a minute for nothing.

- `-Pisolate` runs `com.bscan.app.ui.*` with `forkEvery = 1` (a fresh JVM per class) and two forks at a time.
- The plain run excludes that package and keeps one JVM for the 237 logic tests, which touch no Compose.
- `tools/check.sh` runs both. A plain `./gradlew testDebugUnitTest` deliberately skips the render classes rather
  than running them unsafely, so nobody gets a green number that left them out by accident.

Measured, this machine: render half 1m51s (23 tests, 1 skipped, 0 failed), logic half 39s (237 tests, 0 failed).
260 tests, 1 skipped, 0 failed in total - the same numbers as before the split, and every render class now starts
from a fresh JVM.

## Open items from the page-walk bug pass (read, not yet fixed)

Reading the three cases the last change could have broken:

1. Neighbour deleted between the move and the open: the editor is opened for a page that no longer exists, and
   `EditorViewModel.init` already handles it (`editor_page_missing`, no crash). Nothing to fix.
2. Save then open after a failed save: `save` calls `onDone` only on success; the failure path shows the message and
   does not navigate. Nothing to fix.
3. Fast double tap opening two editors: the arrows are disabled while `busy`, but `busy` is set *inside* the
   coroutine that `save` launches, so between the tap and the coroutine starting the button is still enabled. Two
   taps inside that window would launch two saves and two navigations. Fix: set `busy` synchronously in `save`
   before launching and return early if it is already set. Not done yet, and it needs a ViewModel test with a fake
   container to prove it.

## One tap, one save (v0.5.38)

The editor's page arrows were disabled while the screen was busy, and that looked like enough to stop a double tap
opening two editors. It was not: `busy` was set inside the coroutine `save()` launched, so between the tap and that
coroutine starting the button was still enabled. Two taps in that gap launched two saves and two navigations, and
the back stack ended up with the editor twice.

Fix: `SaveGate`, taken synchronously in the click handler's own call, before the state flag is touched and before
anything is launched. `save()` returns immediately when the gate is held, and releases it in `finally`, so a failed
save cannot lock the editor out of saving.

Measured: 240 logic tests (3 new for the gate: a second tap gets nothing, the next save works after release, a
failure still frees it) and 23 render tests (1 skipped) - 263 total, 0 failed, run through `tools/check.sh`.
`lintVitalRelease` clean.

Not verified on a phone: the double tap itself. The gate is proven, and the ordering that caused the race (state
set inside the coroutine) is gone from the code, but nobody has tapped two arrows 60 ms apart on a real device.

## The same gap in the export screen (found, fixed, tested)

The export half of the bug pass started with the pattern the editor had: `createPdf()` guarded itself with
`if (s.value.working) return`, and `working` was set inside the coroutine it launched. Two taps on Create PDF
before the next frame would start two exports of the same project, both writing the same output file.

The gate from v0.5.38 was the answer, so it moved out of the editor and into `core/util/SingleFlight.kt`, where both
screens use it: taken synchronously in the click handler's own call, released in `finally`. `ExportViewModel` now
takes it before it touches any state, and the `working` flag is set synchronously too, so the screen is busy from
the first tap rather than from the first frame after it.

Measured: 240 logic tests, 0 failed (the 3 gate tests moved with it) and 23 render tests (1 skipped), 263 total,
through `tools/check.sh`. `lintVitalRelease` clean. Released as v0.5.39.

Not verified on a phone: the double tap on Create PDF. The gate is proven; the two taps are not.

## The Android 11 pass (v0.5.40)

His phone is a Realme 5 Pro on Android 11 (API 30), and the floor is API 26. Everything below was read out of the
source and the manifest, not guessed.

What the code does not do, which is most of why this is short: no receivers, no PendingIntent, no exact alarms, no
MediaStore, no `Environment.getExternalStorageDirectory`, no `ImageDecoder`, no `getParcelableExtra`, no
`java.time`/`java.nio.file`, no NNAPI. Exactly two places branch on the SDK level and both are right: the copy
toast is suppressed on 33+, and `longVersionCode` is read on 28+ with the deprecated field below it. `lintVitalRelease`
(which fails the build on `NewApi`) is clean, so no call above minSdk sits unguarded.

Manifest: CAMERA only, with the camera declared not-required so a phone without one can still read and export.
`READ_EXTERNAL_STORAGE` (maxSdk 32) was declared and never requested or needed - picked files arrive with their own
grant through SAF - so it is gone. In the built APK the merged manifest shows CAMERA plus androidx's own
`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which androidx.core declares for itself; that one is not ours and the
source-manifest test does not claim to cover it.

Checked and found already right: FileProvider paths cover `files/exports/`, which is where both share and open send
a PDF from (a path outside that declaration would throw at runtime); opening a PDF is wrapped in `runCatching` and
reports "no viewer" instead of crashing; the root Scaffold applies its insets, so edge-to-edge does not push content
under the status bar on 30; the camera permission path handles a null activity and permanent denial; models are
installed and OCR runs off the main thread on `Dispatchers.Default`, so a slow 2019 CPU cannot ANR on first read;
CameraX uses a 4:3 resolution strategy with `FALLBACK_AUTO` and an analysis stream pinned near 640x480, which is what
a mid-range 2019 device needs rather than a modern-camera assumption; the picker is `PickMultipleVisualMedia`, which
falls back to `ACTION_OPEN_DOCUMENT` when the Android 13 picker is absent, and the code also catches
`ActivityNotFoundException` around both paths.

New guard: `ManifestPermissionsTest` reads the manifest and fails if the permission list ever grows past CAMERA, if
INTERNET appears, or if a storage permission comes back. It strips XML comments first - the manifest carries a note
saying there is deliberately no INTERNET permission, and a naive search read that note as the permission.

Measured: 244 logic tests and 23 render tests (1 skipped), 267 total, 0 failed; `lintVitalRelease` clean.

Cannot be verified without his phone: the camera pipeline on a 2019 sensor, the ColorOS picker and share sheets, the
first OCR model install time, and memory under a real 8 GB device with a slow CPU.

## v0.6.0 and the consolidation (nothing deleted)

One release carries the current build: v0.6.0, built from HEAD, versionCode 60, same certificate, asset downloaded
back byte-identical. Every older release (53 of them, v0.2.0 through v0.5.40) is marked pre-release, so the repo
shows one Latest and the history is tucked underneath and still reachable. No tag and no release was deleted: that
waits until he has the build and says he does not want the history.

The release notes open with the five-minute phone checklist (the seven steps from this file), then the two things
that bite before installing (one uninstall because of the old signing key, and projects not surviving an uninstall,
so old ones must be exported to PDF first), then a changelog written for someone using the app rather than for us.

README: the feature list now describes the app as it is (page walk, read-only-missing, cross-project search, export
ranges, diagnostics, plurals and contrast), points at v0.6.0 as the build to use, and says where the checklist lives
instead of hiding it.

## The first phone report (v0.6.1)

His v0.6.0 test, in his words: manual cropping "sucks and it is so bad and unusable", text "better than before",
"nothing getting read while i was still taking photos", camera "not at the best of it but definitely better". Two
screenshots came with it. Three defects were visible in them and are fixed here; the fourth is a question about the
camera that the screenshots cannot answer.

**The editor title was crushed.** On his 360dp screen the toolbar held back, previous page, next page, Cut in two and
Save changes, and the title was squeezed to about two letters and wrapped into "Edi / t / od" down the side. Fixed by
moving the page arrows out of the toolbar and onto the image, where a page turn belongs, and by shortening the two
long labels to Cut and Save (the long wording stays in the dialog). Rendered at 360dp: "Edit page" now reads in full
with Undo / Cut / Save beside it (`shots/editor-toolbar-360dp.png`). The first attempt only ellipsized the title -
still unreadable at "Ed…" - and the screenshot is what caught that, not the test.

**Same-layout text ran off the sheet.** A recognised box is often narrower than the words in it (the engine merges
two columns, or a line reaches the photo's edge), and the text was drawn at the box's height with no width limit, so
long lines were cut by the screen edge with no sign they continued. Each line is now clamped to what is left of the
sheet and ends in an ellipsis (`SameLayout.lineWidthLimit`, unit-tested; `shots/same-layout-long-line-360dp.png`).

**"Nothing getting read while I was taking photos" - both answers were true.** Reading *was* wired: every stored
page is queued for background OCR as soon as it is stored. But the queue held three pages, and a page that arrived
when it was full was dropped in silence; on a phone where one page takes seconds, shooting a chapter quickly meant
most pages were never queued. And nothing on the camera screen said reading was happening, so even the pages that
were read were invisible. Fixed on both sides: the queue holds 12, dropped pages are counted, and the camera now
says "Reading N pages…" while it works and "N pages will be read when you open the text" when pages were left over.
Which of the two mattered more on his phone is still unmeasured - the diagnostics text he sends will show it.

**The guessed crop included the facing page.** Not fixed here: the outline in his screenshot spans the whole open
book, so the guess took the spread. That needs the detector work and a decision about what a guess should be when
both pages are equally plausible; it is next, ahead of the clean-paper work.

Measured: 248 logic tests and 25 render tests (1 skipped), 0 failed; the two new render tests are the 360dp ones
above; lintVitalRelease clean.

## Manual crop: the gesture, reproduced on a narrow screen (no release yet)

He called manual cropping unusable, so the first thing to establish was whether the drag itself works. A
Robolectric compose test now reproduces the one gesture the mode depends on at 360dp: it puts a finger on the
top-left handle and moves it, and the quad changes. That passes, which means the coordinate mapping (bitmap fitted
and letterboxed inside the canvas) and the drag maths are sound.

Two attempts at that test failed first, and both failures were the test's fault, not the app's: the first started
the touch outside the padded canvas, the second used dp for a distance that the harness measures in raw pixels. Worth
writing down because "the test failed" is not the same as "the feature is broken".

What did come out of it is a real fix: the corner grab radius was 56dp, so a thumb landing beside the dot did
nothing at all, which reads as dragging being broken. It is 120dp now, the nearest corner wins, and a second test
drags from about 140px away from the corner and asserts the corner moves - it failed at 56dp and passes now.

The handles themselves are 16dp across now, with a white ring, up from 10-13dp: with a 120dp grab area the dot is
the only thing telling him where to put his finger, and at 10dp it was hard to find on a phone screen. Rendered at
360dp and looked at (`shots/crop-handles-360dp.png`).

Still open on manual crop, in the order I would take it: the fitted image can shrink to a small box on a narrow phone
because the controls column takes up to 300dp, and dragging on a small box is fiddly; and nobody has yet tried the
gesture on the device, which is the only place the real finger size and touch slop apply.

## Clean paper: the algorithm, measured on synthetic pages (not wired yet)

His ask: turn the paper white and keep the marks, including red and yellow, and treat it as the automatic default
once it is proven. The existing filters cannot do it - grayscale loses colour and black-and-white binarises, which
throws away faint pencil along with the tint.

`processing/CleanPaper.kt` is the algorithm, and nothing calls it yet. Each small tile of the page estimates its own
paper colour from its brightest pixels (90th percentile of brightness, then the average colour of the pixels at least
that bright), and every pixel is divided by its tile's paper colour. Paper becomes white wherever it is; ink keeps
its own colour; a tile that is mostly ink still estimates the paper behind it.

Measured on synthetic pages, five tests, all passing: cream paper (246,240,205) goes to 250+ on every channel while
print stays under 70; a red pen (198,58,56) keeps R-G above 60 instead of going grey; a yellow highlighter keeps
B at least 30 below R; faint pencil (206,204,198 on 248,246,240) stays more than 20 darker than the paper it sits on,
which a threshold would have deleted; and a page lit unevenly (one half at 196,190,160) comes out one even white
sheet.

Not done, in order: wiring it as a page filter next to Original / Gray / B&W; measuring it on his real photos (they
stay local and are not committed); the PDF path, which renders through the same `PageColor.apply`; the default-on
question, which needs the real-photo comparison first; and the separate hypothesis that the paper-colour estimate
can help the crop guess.

## Clean paper, connected and measured on a real page (v0.6.2)

`ScanFilter.CLEAN_PAPER` is a page filter now, next to Original / Gray / B&W, with its chip in the editor and both
languages. It runs through `PageColor.apply`, so the screen, the thumbnail and the PDF all get it from one place,
and the original photo is untouched as always.

Measured on his own page photo (local fixture, never committed) by `CleanPaperFilterTest`: the page's mean brightness
rises, the ink does not disappear, and before/after PNGs are written for inspection. What the inspection showed, in
the order it happened:

1. First version: paper whiter, print intact, but the desk and the shadowed gap around the book were blown into
   coloured speckle. Cause: a tile whose "paper" is dark is not paper, and dividing by it amplifies noise. Fixed by
   skipping tiles whose paper luminance is below 150. A test now pins that a dark background is left byte-identical.
2. Second: no speckle, but rectangles of white where the paper estimate jumped between tiles, and faint print
   inside a shadowed tile was read as grain and wiped. Fixed by sampling the paper colour bilinearly between tile
   centres on a finer 32x32 grid, and by tightening the grain threshold from 0.985 to 0.995.
3. Third: the faint print in the brightest, blurriest strip - the inside curve of the facing page - still went
   white. Dividing alone squeezes low-contrast print towards paper. Fixed by stretching the ratio through a window
   (below 0.55 is ink, above 0.95 is paper) after the division. The same photo now keeps the tables, the boxed
   question numbers and the print darker than before, on a whiter sheet.

Known limit, measured and not papered over: that bright blurred strip is still the weakest area. Its contrast is only
a few percent, so at the current window it is mostly paper. Tuning it further needs more real pages than one, and
the constants (0.55 / 0.95 / 0.995) are where that tuning happens.

Not default, on purpose: he asked for it automatic after crop if it works. It works on the main page and is weak in
one strip of one photo, so it stays a filter he can pick until it has been measured on more of his pages.

## The fourth filter chip (same release)

Adding Clean paper made four filter chips in one `Row`. Four labels - Original, Grayscale, B&W document, Clean paper
- do not fit a 360dp phone, and a Row would have pushed the last one off the edge: the same class of bug as the
crushed editor title, one row lower. They are in a `FlowRow` now and wrap.

## The jagged boundary, after his look at the render (same release)

He inspected the side-by-side and found what I had missed: a hard, jagged white-to-grey edge across question 29,
with question 30 essentially uncleaned. Cause was exactly the dark-tile cutoff - a tile below 150 luminance was
skipped entirely, so the shadow crossing the page became a staircase of cleaned and untouched tiles.

Three changes, each with the render checked afterwards:

1. The cutoff became a ramp: the effect fades in between paper luminance 110 and 170 instead of switching at 150.
   A gradient-page test asserts no step larger than 12 levels between neighbouring columns, that the lit side reaches
   white, and that shadowed paper is still lifted. The jagged edge is gone and question 30 is cleaned.
2. The ramp exposed the next one: dividing each channel on its own multiplied the camera's colour noise in the
   shadowed half into coloured speckle. The lift is now applied to luminance and each pixel's own colour offsets are
   kept, so brightness is corrected without the chroma noise being multiplied with it.
3. Keeping the offsets kept the paper's tint too, so colour is kept only below the paper level: a pixel at or above
   its tile's paper goes neutral white, anything below keeps its own colour. Cream paper whitens; red and yellow
   marks stay themselves.

Still visible and not fixed: colour speckle in the deepest shadow between the pages, where the camera's chroma noise
is as large as the signal. A desaturation step for near-neutral dark pixels is the obvious next attempt. And this is
one photo: the constants are tuned to it, so the comparison needs more pages before anything is called default.

## Clean paper on a cropped page, and what the pale marks taught (not released)

The earlier comparison was the whole uncropped spread, which is not an input the app renders: the desk and the
facing page were inside the frame, and the paper estimate was being asked to reason about them. Redone on one page.

Crop: rectangular, not perspective, because Robolectric's Matrix refuses `setPolyToPoly` with "Degenerate crop" even
on a good quad. So the filter runs on exactly what the app would hand it - a bitmap of one page - and the
corner-to-corner mapping is the one step that is skipped. Said plainly, not presented as the full pipeline.

On that page: mean brightness 140 -> 215, ink pixels 91,671 -> 91,594 (99.9% kept), print and tables crisp, question
numbers intact. The ghost texture Main saw is mostly gone once the non-page content is out of the crop; what is left
at the right edge is the facing page's own print, which was inside my rectangular crop.

Two real defects came out of doing it properly:

1. Faint coloured marks were being erased. A pale highlighter and a faint red pen on that page both came back neutral
   grey: (245,245,245) and (255,255,255) where the marks had been. Cause: colour was kept only for pixels below the
   paper level, so a bright pale mark was treated as paper. Now a pixel keeps its colour when it has more colour than
   its own paper does - the paper's tint is subtracted and whatever is left above a threshold is the mark's colour.
   The same page now keeps the highlighter at (255,255,99) and the pen at (171,31,33).
2. The test was drawing nothing at one point: `drawLine` with a stroke paint does not reach the bitmap under
   Robolectric's native canvas, so the "faint red pen" case was silently testing a blank area. It is a thin filled
   bar now. A test that draws nothing proves nothing.

Still not default, still not released. One page is not enough to tune the constants on, and the honest next step is
the same comparison on the other seven photos.

## Correction from Main's second look, and the numbers behind it

Main looked again and was right: the cropped output still shows grey ghosting across questions 29-30 and a large
part of the facing page inside the frame, and it must not be described as a clean single-page export. My wording was
too generous.

The eight-photo sweep backs him up. On his photos, counting pixels darker than 100 after cleaning:

    image-4bcf5c6f  140 -> 215   ink 91,671 -> 91,594  (1.00)
    image-73e40367  173 -> 210   ink 148,815 -> 180,715 (1.21)
    image-85eae986  196 -> 218   ink 62,392 -> 121,777  (1.95)
    image-8e3c7598  146 -> 180   ink 302,280 -> 333,057 (1.10)
    image-96fa831b  194 -> 217   ink 57,924 -> 110,491  (1.91)
    image-b135181b  143 -> 224   ink 63,111 -> 70,217   (1.11)
    image-e236a9b6  148 -> 221   ink 43,584 -> 73,447   (1.69)
    image-219b4af8  182 -> 219   ink 76,637 -> 124,449  (1.62)

Ink going *up* by 1.2 to 1.95x is not ink being found - it is the contrast stretch pushing texture and camera noise
below the ink threshold. That is the ghosting, quantified. The filter whitens paper well and keeps real print, but it
darkens texture it should have left alone.

So: tuning stops here, the filter stays optional, the default stays off, and the next work is the manual crop layout
and the updater. What would make this worth another pass is a texture-aware step (a local flatness test, so a
low-contrast region with no edges is treated as paper rather than amplified), not more constant-fiddling.

## The updater: approved scope, and why the permission is not in yet

Main approved the INTERNET permission for a manual, user-initiated update check and download. Recorded here so the
next session does not re-ask:

- Manual only. A button the person presses. No automatic checks, no analytics, nothing on a schedule.
- Every scanning, OCR, search and export feature stays offline. Nothing else in the app may open a socket.
- Show the download size before downloading, and ask before falling back to a full APK. Never switch silently.
- Verify the installed base, the reconstructed APK and the signer before handing anything to Android's installer.
- The installed v0.6.0/v0.6.1 have no updater, so gaining it needs one more full APK install.

Why the permission is not added on its own: an APK with INTERNET and no updater in it would claim a network
capability and give the person nothing for it, and the README's "declares no INTERNET permission" promise would be
false in the meantime. The permission, the updater UI, the downloader, the signer check and the manifest/README
updates land together in one release, and `ManifestPermissionsTest` changes in the same commit so it asserts exactly
that set: CAMERA plus INTERNET, still no storage permission.

## Crop mode on a 360dp phone, rendered from the real screen (commit cca6a8e, proven now)

The 210dp cap on the controls column is proven, not assumed. `EditorCropLayoutTest` builds the app's own container,
puts a page in the real database, opens the real `EditorScreen` with the real view model in crop mode at 360x720, and
captures it (`shots/editor-crop-360dp.png`). In that render the page fills most of the screen - roughly 600dp of the
~640dp between the toolbar and the controls - with the four corner handles fully on screen and the controls (hint,
Detect edges, Reset corners, Save, Cancel) below them. In his screenshot the page had about half the screen.

The toolbar in the same shot reads "Edit page" in full with Cut and Save beside it, which is the other thing he saw
crushed.

## The manual updater (v0.6.2)

Main approved the INTERNET permission for a user-initiated update check. It is in, with the app's offline promise
narrowed honestly rather than quietly: `ManifestPermissionsTest` now asserts exactly CAMERA plus INTERNET and still
no storage permission, and a second test fails the build if any source file other than `UpdateClient.kt` opens a
connection - so the permission cannot acquire a second purpose by accident.

How it works, in the order the person sees it:
1. Settings has an Updates block. Nothing happens until "Check for updates" is pressed.
2. That fetches `docs/update.json` from the repository (five fields: version code, version name, URL, size, SHA-256).
   The parser refuses anything malformed, any non-HTTPS URL and any checksum that is not 64 hex characters, and
   returns null rather than throwing. It reads the fields with patterns instead of `org.json`, which is an Android
   stub that returns nothing in a JVM unit test.
3. If the published build is newer, the screen shows its version and its download size before anything is fetched.
4. "Download" fetches the APK, reporting progress, and checks it against the published SHA-256. A mismatch deletes
   the file.
5. The downloaded APK must then pass `ApkSigner.matchesInstalled`: same package name, and a signing certificate
   identical to the installed app's. A checksum proves the bytes are intact, not that they came from us, so this is
   a separate gate and it runs before the installer is offered.
6. Only then does "Install" hand a FileProvider URI to Android's own installer. The app cannot install anything by
   itself and the system still asks.

Measured: the manifest parser and the signer comparison have unit tests (valid file, HTTP refused, short checksum
refused, nonsense refused; digest stability, different certificate, empty signer set). `lintVitalRelease` clean.

Not in this build, and next: the delta path (this downloads the whole APK, with its size shown first), and a rendered
screenshot of the Updates block - neither has been done, and the whole update flow has never run against the real
repository from a phone.

## Handles off the screen edge (same release, proven)

Main spotted it in the crop render: all four handles sat against a horizontal edge and were clipped by it, so half of
each one was outside the screen. The fitted page rect is now inset by the handle radius (20dp), so the whole circle
stays inside while the page keeps every pixel it can - the render shows all four handles complete, still large, with
the page filling the screen.

Still open, and it stays on the list until there is evidence: the guessed crop taking the whole open book instead of
one page. Nothing has been done to the detector for that yet.

## Delta feasibility, measured between two published APKs

No delta tool exists in this environment: no `bsdiff`, `bspatch`, `xdelta3`, `rdiff`, `zstd`, and no `bsdiff4`
module. So the delta has to be built rather than called, and the first question is whether there is anything to
build on. Measured directly between the two published APKs (v0.6.1, 89,674,169 B and v0.6.2, 89,697,261 B):

- 64 KB blocks, aligned: **0 of 1368 identical**. One shifted zip entry breaks every aligned block, so a naive
  block diff would be useless and would produce a "patch" as big as the APK.
- 4 KB blocks, aligned: 19,721 of 21,898 identical (90.1%).
- 1 KB blocks, aligned: 78,886 of 87,594 identical (90.1%).

So the content is overwhelmingly the same and only the alignment moves: about 90% of the bytes are shared at 4 KB.
That is what a rolling-hash (rsync-style) delta is for, and it means a real patch is plausible at roughly a tenth of
the APK rather than nothing.

The plan this implies, for the next session: generate the patch offline with a rolling-hash differ written here (no
dependency available), reconstruct the newer APK from the exact published base, and require the result to be
byte-identical to the published APK by SHA-256 before anything else is built on it. Then port the applier to Kotlin,
keeping the existing SHA-256 and signer gates after reconstruction, with the full APK still an explicit choice.

## Yank is reusable: the format is documented and the applier is source we can take

Checked `github.com/linuxkiller9000/yank-app` (cloned, read, not modified):

- `app/src/main/java/com/linuxkiller9000/yank/Patcher.kt` (199 lines) applies a delta to the installed APK. The
  format is bsdiff4's algorithm with the three blocks deflated with zlib instead of bzip2, because Android ships
  zlib. Magic `YANKP1`, a 38-byte header (new size, then raw and compressed lengths for ctrl/diff/extra), then the
  three zlib streams; control triples in bsdiff's sign-magnitude 64-bit form. It already refuses truncated or
  oversized patches, checks every length against the declared sizes, and caps the output at 512 MB.
- `PatcherTest.kt` exists alongside it, and `DeltaUpdate.kt` holds the download-and-apply flow.
- `tools/release.sh` is the generator's driver: it calls `python3 /downloads/at/tools/mkpatch.py OLD NEW PATCH`,
  verifies by applying with `applypatch.py` and comparing sha256 against the new APK, and refuses to publish a patch
  that does not reproduce it. Those two Python scripts live in the build environment at `/downloads/at/tools`, which
  does not exist on this machine - so the generator has to be written here, to the format Patcher.kt documents.

So the route is: take Yank's applier (BSD-3-Clause, attributed), write a generator here that emits exactly that
format, and gate everything on byte-identical reconstruction plus the existing SHA-256 and signer checks. That is
strictly better than inventing a format, and it is the same format already proven on a real phone in Yank.

## The delta path, proven at full size by the shipped code (unreleased)

The Python generator and verifier are build tools; what ships is `core/update/DeltaPatch.kt`. Main's standard is
that the shipped code, not the Python, has to be proven against the real published APKs. So `DeltaPatch` was
rewritten to stream and then run against them.

Streaming, not buffering. The first version read the whole patch into a byte array and copied its three compressed
blocks into three more arrays, which is roughly 25 MB of heap for an 8 MB patch and would have been far worse for a
larger one. Now only the 38-byte header and the decompressed control block (a few thousand 24-byte triples) are held
in memory; the diff and extra blocks are read through bounded region streams straight off the patch file, the old
APK is read at offsets through `RandomAccessFile`, and the rebuild goes to a `.part` file through a 64 KB buffer.

Measured, running the shipped applier (not Python) on the published files:

| | |
|---|---|
| old | `BScan-v0.6.1.apk`, 89,674,169 bytes |
| patch | 8,311,695 bytes, 9.3% of the old APK |
| rebuilt | 89,697,261 bytes in 2.2 s |
| rebuilt sha256 | `3044dd93…b33325`, identical to the published v0.6.2 APK |
| peak heap | 17 MB of a 494 MB cap, sampled every 5 ms |

That 17 MB includes the test JVM's own overhead, so the applier's working set is below it. The rebuild is byte
identical at full size in a plain JVM with a 494 MB cap, which is the evidence for the phone; it has not been run on
the phone.

The harness is `app/src/test/java/com/bscan/app/core/update/DeltaPatchFullSizeTest.kt`, driven by
`tools/delta-harness.sh OLD.apk PATCH NEW.apk [SHA256]`. It skips itself when the files are not given, so the normal
test run stays green without a 90 MB fixture.

The installed base is pinned by content, not by a number. A versionCode says which build a phone thinks it has; it
does not say the bytes are the ones the patch was built from. `UpdateManifest.Patch` therefore carries
`fromSha256`, the app hashes the installed APK before applying, and a mismatch abandons the delta with
`BASE_MISMATCH` rather than rebuilding something that will not install. The five patch fields are all-or-nothing in
the manifest: a half-published patch is refused instead of half-used.

## 0.6.3 published as the bootstrap build (released)

89,715,033 bytes, versionCode 63, signed with the same certificate as every earlier release
(`e6a064a5…1f3cd0`), `unzip -t` clean, sha256 `f01781b8…96674b`, and the file downloaded back from the release
matched that hash exactly. `docs/update.json` now points at it.

Before publishing: the Updates block was rendered at 360dp in three states and looked at (an update offered with a
delta size, a download in progress, a failure); `docs/INSTALLER-HANDOFF.md` records what Android 11 requires and
what is still unverified; the logic half, both render halves and `lintVitalRelease` all passed on this build.

What this build deliberately does not do: it publishes no patch. The delta path is in the app, but with no patch in
the manifest every phone updating to 0.6.3 still downloads the whole APK. The first real patch will be generated
from this exact published file and hosted with the next release, so the pair is a real one rather than a test
vector. The 0.6.1 -> 0.6.2 patch stays in the test suite as a fixture and is not offered to anyone.

## 0.6.4: the first real delta, from the published bootstrap (released)

| | |
|---|---|
| installed base | published `BScan-v0.6.3.apk`, 89,715,033 B, sha256 `f01781b8…96674b` |
| new build | `BScan-v0.6.4.apk`, 89,715,745 B, versionCode 64, sha256 `f056aaad…b04e17` |
| patch | `BScan-v0.6.3-to-v0.6.4.patch`, 8,170,541 B (9.1% of the APK), sha256 `a262d75f…d13e07` |

Both files were downloaded back from the release and hashed: all three match what is written here and what
`docs/update.json` publishes. Then the applier that ships (`DeltaPatch`, the same code in the APK) rebuilt the
published 0.6.4 from the published 0.6.3 and the published patch: 2.1 s, byte identical, 17 MB peak heap of a
494 MB cap. That is the pair the app will actually use: `patchFromVersionCode` 63 with `patchFromSha256` pinning the
installed bytes.

0.6.4 also closes the handoff gap 0.6.3 documented: pressing Install when Android has not allowed installing from
BScan opens the unknown-apps page for this app, and the block says why. `UpdateInstallTest` covers both intents and
that the permission is declared. Still not verified on a phone: the prompt, the switch, and an in-place update.

## The published manifest is frozen at 0.6.4 (standing rule)

`docs/update.json` must not move past 0.6.4 while the user is away, for a specific reason: it advertises one base
build, and the delta that base gets is `patchFromVersionCode` 63 with `patchFromSha256` pinning the published 0.6.3
bytes. Advancing the manifest would replace that patch, and the 0.6.3 -> 0.6.4 route he is meant to try would stop
being offered.

It may advance when either of these is true:

- he has run the 0.6.3 -> 0.6.4 update on the phone and it worked, or
- the new manifest still offers a verified delta from 0.6.3, the actual handoff build, not only from the build that
  came after it. With one patch field that means generating the new patch against the published 0.6.3 file, not
  against 0.6.4.

The second option is the one to build if the freeze lasts: either generate every patch against the handoff build, or
let the manifest carry more than one base so both a 0.6.3 install and a 0.6.4 install are served. Until then, later
builds can be made and tested locally but are not published to the manifest.

## Clean Paper: a gentler curve cuts the ghosting, and washes the colour out (measured, not shipped)

The recorded defect was grey ghosting: paper pixels that end up mid-grey instead of white, and ink counts rising
1.2-1.95x. A Python replica of the shipped algorithm (`tools/clean-paper-lab/proto.py`, same tile estimate, same
ratio window) measures it on his eight photos: **5.44% of paper pixels end between 96 and 240**, and on the worst
photo (`image-96fa831b.jpg`) **21.82%**. That is the ghosting, in a number.

A gentler curve was tried: a smoothstep over a wider window (LO 0.45, HI 0.90) plus a dead zone that sends anything
within 0.99 of the paper level straight to white.

| variant | paper left grey | faint mid-tones whitened | ink delta |
|---|---|---|---|
| shipped (LO 0.55, HI 0.95) | 5.44% | 36.10% | +3.35 |
| smoothstep, dead zone 0.99, HI 0.90 | **0.10%** | 47.89% | +1.80 |

The ghosting falls by more than fifty times. But two things stop it being a win:

1. It whitens more mid-tones (47.89% against 36.10%). The proxy for "faint marks" here is any pixel between 96 and
   170 in the original, which cannot tell faint pencil from paper shading, so this number alone is not decisive.
2. Looking at the crops settles it: in `clean-paper-v2-96fa831b.png` (original | shipped | variant) the pale yellow
   and green bars come out nearly white under the variant while the shipped pass keeps them. The dead zone forces
   anything near the paper level to 255 before the colour test runs, so pale colour - a highlighter, a printed
   coloured rule - is exactly what it throws away. That is the opposite of the goal.

So it is not shipped. Clean paper stays as it is: optional, default off. The next measurement has to be labelled
crops (a known highlighter stroke, known faint pencil, known blank paper) rather than a whole-photo proxy, because
the two numbers above move in opposite directions and the proxy cannot arbitrate between them.

## Clean Paper: the scroll-prize idea, tried three ways, and what it actually costs (not shipped)

His question, as Main relayed it: ink detection picks ink out of carbonized ancient material, so can it pick ink out
of ordinary paper? The transferable idea, from the scroll prize's own ink-detection tutorial, is not a filter. The
model looks at a small local patch and predicts, per pixel, the probability that there is ink, and where the
evidence is thin the input is preserved rather than pushed. That is the opposite of a stronger contrast curve, and
it is the thing worth testing here.

Three candidates, measured on his seven paper photos (`image-96fa831b.jpg` is a photo of a phone screen and is
excluded; the two are not comparable), with `tools/clean-paper-lab`:

| method | mottle in flat paper (high-pass std) | paper turned white | faint marks kept | colour kept |
|---|---|---|---|---|
| shipped (LO 0.55, HI 0.95) | 0.87 | 98.3% | 57.7% | 43.6% |
| gentler curve, dead zone 0.99 | **0.20** | 100.0% | 44.0% | 41.5% |
| per-pixel classifier, unsure pixels left alone | 6.64 | 93.4% | **86.4%** | **52.5%** |
| confident paper white + shipped lift elsewhere | 1.12 | 98.3% | 56.1% | 39.2% |
| smooth confidence damping the lift (T0 0.015 / 0.02 / 0.03) | 11.08 / 8.24 / 5.13 | 62.8 / 72.4 / 88.5% | 92.8 / 88.8 / 81.2% | 50.9 / 48.8 / 46.5% |

The mottle column was first computed as the plain standard deviation of the output in flat-paper areas, which
counts a page's gentle shading as noise and pushed every "preserve" variant the wrong way. It is a high-pass
residual now: only the speckle counts.

The classifier is the best of the four at keeping faint marks (86.4% against 57.7%) and colour, which is exactly
what the idea promises. It is also, visually, the worst: in `clean-paper-faithful-vs-clean.png` (original |
shipped | classifier) the page comes out covered in grey speckle. A hard two-state mask does that - a pixel either
goes to 255 or keeps the camera's noisy value, and the boundary between them is the texture of the paper itself.
The shipped pass does not have this problem because its whitening is smooth (bilinear between tiles); the mottle
number, 0.87 against 6.64, says the same thing the picture says.

The smooth-confidence variants, which were the sensible next try, came out worse on noise than the shipped pass
(5.13 at best against 0.87) while keeping more faint marks. That is the real finding here: preserving the input
where confidence is thin also preserves the camera's noise. On the scroll data the input is a high-signal CT
volume, so leaving it alone costs little; on a JPEG of paper, leaving it alone means leaving the grain and the
compression artefacts on the page, which is what "preserve" looks like in the comparison.

So nothing changed in the app. Clean paper stays as it is: optional, default off. What the numbers do establish:

- The defect is mottling, not paper tint. A metric that counts "paper not white" was measuring the wrong thing; the
  one that matters is how much grey noise appears inside areas that were flat paper.
- The idea is worth another try, but only as a smooth confidence field multiplying the existing lift, never as a
  hard mask.
- The dead-zone curve is still the only variant that beats the shipped one on mottle, and it is still unusable
  because it takes pale colour with it.

Next measurement: labelled crops for the three things that decide this - blank paper, real pale marks, and
reverse-side bleed-through, which none of these numbers has separated yet.

## Clean Paper: measured properly, the shipped pass wins, and the earlier "defect" was overstated

Two things were wrong with the earlier measurements. "Mottle" was a plain standard deviation, which counts a page's
gentle shading as noise. And "faint marks kept" counted absolute darkness, which penalises whitening for doing its
job: a pencil dot at 216 against paper at 237 has a contrast of 21, and the same dot at 230 against paper at 255 has
24. The number that matters is contrast against the local paper, and a high-pass residual for noise.

Five methods, seven paper photos, measured on those two axes plus how much of the paper actually goes white:

| method | contrast out (in: 123.9) | paper turned white | mottle (high-pass) |
|---|---|---|---|
| **shipped (LO 0.55, HI 0.95)** | **198.9** | **98.3%** | **0.87** |
| gentler curve, dead zone 0.99 | 188.7 | 100.0% | 0.20 |
| per-pixel confidence classifier | 170.3 | 93.4% | 6.64 |
| never lighten a mark (hard) | 198.6 | 93.4% | 5.61 |
| never lighten a coherent mark (3x3 median) | 198.7 | 93.5% | 5.54 |

The shipped pass is the best of the five on contrast and on whitening, and second only to the dead-zone curve on
noise, which is the one that loses pale colour. Nothing here justifies changing it, so nothing changed.

Labelled crops, per class, on `image-85eae986.jpg` (`clean-paper-labelled-crops.png` shows each region before and
after): strong text 132 -> 57 against paper 222 -> 254, contrast 90 -> 197; coloured fill 150 -> 72 against paper
235 -> 255, contrast 85 -> 183; pale printed dots 216 -> 230 against paper 237 -> 255, contrast 21 -> 25. Every
class gains contrast against its own paper. The dots are not being wiped; they are being kept at a constant
distance from a paper that moved up.

Correction to the correction, from Main's look at the same crops: the red border comes out much darker than it was,
and labelled crops of a few regions cannot overturn the broad artefacts visible on the earlier full-page example.
The honest claim is narrower than the one written above: the shipped pass did best among the variants tested, on the
axes measured. The full-page artefacts are not disproved, colour fidelity is not settled, and bleed-through is not
settled either. Tuning is parked until better labelled evidence exists.

What is still genuinely open: reverse-side bleed-through, which none of these photos shows clearly enough to label,
so it remains unmeasured rather than assumed either way.

## The facing-page crop guess: what the real detector does with his photos (measured, not fixed)

`tools/gutter-harness.sh` runs the shipped `QuadDetector.detectAll` over the photos themselves (converted to raw
grey first; the photos stay out of the repository). Result on his seven paper photos:

| photo | pages found | proposal only | what it returned |
|---|---|---|---|
| image-4bcf5c6f | 0 | yes | nothing |
| image-73e40367 | 1 | yes | x 0.10..1.00, the whole frame |
| image-85eae986 | 1 | yes | x 0.02..1.00 |
| image-8e3c7598 | 1 | yes | x 0.00..1.00 |
| image-b135181b | 0 | yes | nothing |
| image-e236a9b6 | 1 | yes | x 0.00..1.00 |
| image-219b4af8 | 0 | yes | nothing |

Two findings, and the first one matters more than the split:

1. **No photo is split.** The spread guard (a shadowed gutter, body aspect 1.15..3.6, the gutter running at least
   half the height) held on all seven, including the two landscape ones. So the specific failure of cutting a
   landscape page in half did not reproduce here.
2. **Nothing was accepted either.** Six of seven came back as proposals, and three came back with no page at all.
   A proposal that spans x 0.00..1.00 is the frame, so the corners the person is offered cover the whole photo,
   facing page included. That is the reported symptom seen from the other side: not a wrong split, but no page
   found, so the default outline is everything in frame.

The second is the thing to fix, and it is a proposal-quality problem, not a splitting problem. A better default
outline when nothing scores - the largest bright region's own corners with a small inset, rather than the frame -
would keep the facing page out of the starting outline without any new guess about where a gutter is.

## The bright-region outline, tried and rejected on the photos (measured)

Main's instruction was to try the largest bright region as a *suggestion only*, compared against hand-marked page
corners, on the facing-page photo and on a legitimate landscape page. Both were done, and the idea loses on both.

| photo | bright share of frame | proposed outline | hand-marked page | verdict |
|---|---|---|---|---|
| `image-b135181b.jpg` (landscape) | 91% | x 0.01..0.99, y 0.01..0.99 | x 0.08..0.90, y 0.10..0.92 | the whole frame; no better than today's fallback |
| `image-73e40367.jpg` (facing page) | 81% | x 0.32..0.99, y 0.01..0.99 | x 0.09..0.74, y 0.09..0.95 | **the bright facing page**, not the target page, and it runs over the top of the frame |

On the facing-page photo the brightest large region is the facing page and the lit background above the book. A
suggestion built from brightness therefore proposes cropping to the wrong page, which is the exact failure that was
to be avoided. On the landscape photo 91% of the frame is bright, so the region is the frame and the suggestion says
nothing.

So nothing was implemented. The frame fallback stays, the detector's guard stays, and the full original stays. The
conclusion worth keeping: brightness cannot separate a target page from a bright facing page or a lit background -
if this is revisited, the cue has to be structure (edges, text lines), not how much light a region receives.

## Structure experiment: the gutter cue fires harder where there is no gutter (bounded, abstained)

The experiment Main authorised: a cue built on structure rather than brightness, compared against the frame
fallback, and abstaining if it cannot keep the target content reliably.

The cue: horizontal gradient energy per column (text strokes are vertical edges), averaged over the middle 70% of
the frame height; a gutter is a narrow band with almost no energy flanked by bands with plenty. No brightness
anywhere in it. `tools/clean-paper-lab/structure.py`.

| photo | what it is | band found at | band / flank energy | share of rows empty in the band |
|---|---|---|---|---|
| image-73e40367 | spread, target page left | **0.776** | 0.68 | 0.88 |
| image-8e3c7598 | single surface (book cover) | 0.598 | **0.14** | 0.96 |
| image-e236a9b6 | single page, sideways | 0.395 | **0.20** | 0.88 |
| image-b135181b | single page, sideways | 0.746 | 0.42 | 0.78 |
| image-219b4af8 | single page, sideways | 0.559 | 0.59 | 0.66 |
| image-4bcf5c6f | spread, target page left | 0.265 | 0.88 | 0.60 |
| image-85eae986 | single page | 0.650 | 0.93 | 0.58 |

It finds the real gutter on the one photo that has one, at the right place (0.776, where the facing page starts).
It also finds a *stronger* empty band on the book cover (0.14 against 0.68) and on a single page (0.20), because a
printed cover and a column gap are as empty as a gutter is. So the cue cannot, by itself, tell a gutter from the
middle of a page: it would crop a single page in half while looking more confident than it does on the real spread.

**Abstained.** No detector change, no suggestion, no release, no manifest change. The frame fallback and the
existing guard stay, and the editor remains the place a crop is corrected.

Two limits on this evidence, stated rather than papered over:
- The hand-marked corners used earlier were wrong: on `image-73e40367.jpg` the green outline ran through the last
  question and left content outside it. Relabelling against the physical page edge puts the gutter at about 0.78,
  not 0.74, which is what the cue found. Main's correction was right.
- His photos contain no true single landscape sheet and no low-contrast single page, so those two negatives are
  still missing. What stands in for them are a printed cover and sideways pages, which are single surfaces but not
  the same test. A reliable verdict needs the real ones.

## Parked, by Main's call (state of the work, 09:25)

Automatic crop research is parked. The structure cue's false positives make abstaining the right answer, and there
is no further detector work that would not be guessing. Standing arrangement:

- `docs/update.json` stays frozen at 0.6.4 with `patchFromVersionCode` 63 and `patchFromSha256` f01781b8…, the
  published 0.6.3 bytes. It moves only if the 0.6.3 -> 0.6.4 update is tested on the phone, or if a new manifest
  still offers a verified delta from the handoff build.
- The original photo is never overwritten, the manual crop stays, and the frame fallback and detector guard are
  unchanged. Nothing becomes authoritative on its own.
- Clean paper stays optional with the default off; its tuning is parked with the numbers recorded above.
- No scheduled research runs until there is new phone evidence or Main asks. No request to the user for more photos.
- The facing-page item stays open, with the two missing negatives named: a true single landscape sheet and a
  low-contrast single page.

## "Cut in two" now cuts where the gutter actually is (unreleased, source only)

The manual cut was fixed at the middle. On his own photos the gutter sits at about 78% of the page, so a cut at
50% slices the target page and leaves the facing page's edge in the right-hand half - the exact thing the cut is
meant to fix. The position is now his to choose.

- `Quad.splitVertically(at)` cuts both the top and the bottom edge at the same fraction, so a page photographed at
  an angle splits into two page-shaped quads rather than wedges, and the fraction is clamped to 0.05..0.95 so a
  half is never a sliver.
- `splitPageInTwo(pageId, atFraction)` clamps to 0.15..0.85 before cutting, so a stray value cannot produce a
  one-pixel page.
- The dialog has a slider, 15% to 85%, starting at the middle, with the position written out ("Cut at 78% across
  the page"). Both languages.

Tested: `QuadSplitTest` gained the gutter-position case (0.78, both edges), the clamp case, and the slanted-page
case that checks the top and bottom fractions agree. `SplitDialogRenderTest` renders the dialog at 360dp and it was
looked at: the slider thumb is reachable and the copy fits. The logic half of the suite passes with the new
signature.

Two things this does not fix, recorded rather than glossed:
- The left-hand page keeps the OCR text of the whole photo, because the text belongs to the page record that was
  split. Re-reading the half is the way to correct it. Clearing it automatically would throw away his edits.
- Both halves share the original page's thumbnail, which is a thumbnail of the whole photo.

Neither is new with the slider; both are the older 50/50 cut's behaviour and are the next thing to fix here.

Not published: `docs/update.json` stays at 0.6.4 with the 0.6.3 base until that route is proven on the phone. When
a release does go out it will carry a patch generated from the published 0.6.3 file, so the delivered route keeps
working.

## The cut is on the page now, it can be undone, and neither half inherits the whole photo's text (unreleased)

Three things Main asked for before any release, done in source.

**The cut line is drawn on the page.** The dialog shows the page itself with a red line where the cut will land, and
the line follows the slider. The first version drew the line at 78% of the dialog's width, which put it in the
margin beside a letterboxed page - caught by looking at the render, fixed by mapping the fraction onto the drawn
image rect instead of the box.

**It can be undone from where he is.** After a cut the editor stays open on the half he is now on, shows "Cut into
two pages", and offers "Undo the cut" in the toolbar for as long as he stays on the page. Undo deletes the
right-hand page, pulls the pages after it back up, restores the previous crop and puts the text back.

**Neither half presents the whole photo's text as its own, and nothing is thrown away.** The whole-photo text (his
correction if he made one, otherwise the engine text) moves into `ocr_previous_text` on both halves, which is what
"restore previous OCR" reads. Both halves are left with no text and no search copy, which is what puts them in the
re-read queue. Before this, the left half kept the whole photo's text and both halves shared its thumbnail.

Tested (`PageSplitTest`, 5 cases, in-memory Room):
- both halves are crops of the same original file, cut at 78% on both edges, and the page after them shifts down;
- neither half shows the text or the correction, neither is found by searching the whole page's words, and both keep
  it in `ocr_previous_text`;
- both halves read back as real pages with valid crops and ordered positions;
- undo restores the crop, brings the text back and removes the new page;
- a page with no text splits without inventing any.

Also `QuadSplitTest` (gutter position, clamp, slanted page) and `SplitDialogRenderTest`, whose render was inspected
after the line fix. The logic half of the suite passes.

Still to do on this feature: each half's *thumbnail* is still the whole photo's until the page is re-rendered. That
needs the renderer in the split path, and it is the next step here.

## Split and undo, checked against the ways it could lose his work (unreleased)

Main asked four specific questions before any release. Each one turned out to be a real hole, and each is closed.

**A re-read of a half would have destroyed the only copy of his whole-page correction.** `ocr_previous_text` is
recycled by every re-read (`updateOcr` sets it to the old `ocr_text`), so a half that got read would overwrite the
correction the split had parked there. The rollback copy now lives in its own column, `split_snapshot`
(schema v8, `MIGRATION_7_8`), holding the pre-cut crop, engine text, corrected text and per-line edits, each part
Base64 so any text survives. Tested: after a re-read of a half, the snapshot still decodes to his correction.

**Undo restored the engine text only.** It now restores the engine text, his correction and his per-line edits, each
into its own column, and clears the snapshot. Tested with a page that had per-line edits before it was cut.

**Deleting one half would have deleted the other half's photo.** Both halves point at the same original file, and
`deletePage` deleted that path unconditionally. It now checks whether another page still uses the file
(`countPagesUsingFile`) and leaves it alone when one does. Tested with a real file on disk: delete one half, the
file is still there.

**Undo could silently discard work done after the cut.** It now refuses when either half has been read or corrected
since the split, and says so. Tested: after a re-read of the right half, undo fails, both halves remain, and the new
text is untouched.

Thumbnails: after a cut, each half's thumbnail is rendered from its own crop (`PageRenderer.render` at 320 px) and
written with the page. This is the one piece with no test - it runs a real bitmap through the renderer, which needs a
device or an instrumented test - so it is recorded here as implemented but unverified.

Real spread: `split-dialog-real-spread.png` renders the dialog over `image-73e40367.jpg` at 78%. The line lands in the
gutter, between the target page and the facing page, which is what the feature is for.

Suite: 292 tests, 0 failures, on the logic half.

## Migration, guards and the two thumbnails, checked (unreleased)

**The v7 -> v8 migration, on a real v7 database.** `MigrationV7ToV8Test` builds a database with the exported v7
schema verbatim (the schema Room wrote to `app/schemas/.../7.json`), inserts a project and two pages - one with a
corrected text, one with per-line edits - then runs the shipped `MIGRATION_7_8`. Everything survives: the project,
both pages, `ocr_text`, `edited_text`, `edited_lines`, the search copy and the confidence, and the new
`split_snapshot` column exists and is empty.

**The undo guard now covers more than OCR.** It refuses when either half has been re-read or corrected, when the
pages have been reordered, and when either half has been re-cropped or re-presetted. To do that the snapshot also
records the fraction the cut was made at, so the guard recomputes both halves from the pre-cut crop and compares them
with what is on the pages now. Two tests: a re-crop of the right half, and a reorder of the two halves. Both are
refused, and nothing is deleted when they are.

A bug found while writing that guard: the fraction was being Base64-encoded with the text fields, so it decoded as a
missing value and fell back to the middle. The guard then thought every fresh cut had been re-cropped. The fraction
is written as a plain number now.

**The whole-page backup survives leaving the editor.** `restorePreviousOcr` - the entry point that exists outside the
editor - now checks for a snapshot first and restores the engine text, his correction and his per-line edits from it.
Tested: split, re-read the half (which replaces `ocr_previous_text`), then restore; all three come back.

**Both thumbnails, looked at.** `SplitThumbnailTest` renders both halves through the real `PageRenderer` on
`image-73e40367.jpg`: 187x320 for the target page and 53x320 for the facing-page sliver. Two visibly different
images, written to `split-thumb-left.png` and `split-thumb-right.png` and inspected. This proves the renderer and the
crop, not the view-model call that stores them; that path still needs a device.

Suite: 300 tests, 0 failures, logic half.

## The spread backup is its own thing, and the cut line is the real segment (unreleased)

Two corrections from Main's read of the last change, plus two bugs the tests then found.

**"Restore previous OCR" no longer reaches into the whole-spread backup.** That entry point is a half's own OCR
history, and using it to bring the whole spread back would put stale whole-spread words into that half's search and
its line boxes would no longer match the half's crop. The split now leaves `ocr_previous_text` empty on both halves,
and the spread lives only in `split_snapshot`. The only path back is the full undo, which restores crop and text
together. Tested: a re-read of a half followed by a normal restore leaves the snapshot alone and does not pull the
spread in; the full undo is what brings it back.

**The preview line is the segment the split actually makes.** A vertical line at a percentage is not the cut: the
split takes the point a fraction along the top edge and the point the same fraction along the bottom edge, and on a
page photographed at an angle those are not above one another. The dialog now draws the segment between exactly those
two points, mapped through the same letterboxing as the image. `CutLineMathTest` checks the drawn endpoints against
the split's corners in screen coordinates on a skewed crop, checks the line is genuinely slanted there, and checks it
stays inside the page across the slider's range. `split-dialog-360dp.png` shows the slanted line.

Two bugs found while doing that:
- The whole-spread text was still being written into the left half's `ocr_previous_text`, which is exactly the leak
  above; caught by the test that asserts a half's own history is empty after a cut.
- Both halves were called the same thing. The right half is now named "<left name> (right)".

Suite: 301 tests, 0 failures, logic half.

## Recovery after the editor is gone: two paths, both tested through a database reopen (unreleased)

A cut could only be undone from the editor, so closing the app made it unreachable even though the backup was safe in
the database. The page screen now offers the way back itself.

`splitRecovery(pageId)` returns whether the cut can be undone, why not when it cannot, and the pre-cut text either
way. The guard is one function (`undoBlockers`) shared by the undo and by the card, so the reason shown and the
reason enforced cannot drift apart. The card sits above the page list and is refreshed whenever the set of pages
changes, which includes a fresh launch.

| state | what it offers |
|---|---|
| nothing changed since the cut | "Put the page back together", which restores the crop, the engine text, his correction and his per-line edits |
| either half read, corrected, re-cropped or reordered | the reason in words, and "Copy the text from before the cut" - the two halves are left exactly as they are |

Tested (`PageSplitRecoveryTest`, on a file-backed database that is closed and opened again between the cut and the
recovery):
- after a reopen, the cut is offered and the undo restores crop and correction;
- after a reopen and a re-read of the right half, the undo is blocked, the reason names the right half, the pre-cut
  text is still returned, and the refused undo leaves both halves and the new text untouched;
- a page that was not cut offers no recovery.

Rendered and looked at: `split-recovery-undoable.png` and `split-recovery-blocked.png`. The first version put the two
long labels side by side and squeezed the second into a one-word column; they are stacked and full width now.

Suite: 304 tests, 0 failures, logic half. `lintVitalRelease` passes.

Not done, and the last honest gap in this feature: none of this has run on a phone. The card, the undo and the copy
are all exercised in Robolectric and in the database, not on his device.

## The junk filter cannot be measured here, and the halves' export can (unreleased)

Main asked for the junk filter measured against his eight real pages. It cannot be done on this machine, and the
reason is concrete rather than a lack of effort: `OcrLineFilter.keep` takes a recognised text and the recogniser's
confidence, so it needs real engine output. The engine is Paddle via ONNX Runtime for Android, and the models are
bundled inside the APK as assets - there is no loose model file here and no Android runtime to load `onnxruntime-android`
in a JVM test. Running the eight pages therefore needs his phone (or an instrumented test on a device). Until then the
filter's known risk stays exactly as recorded: a one- or two-character reading is kept only when the recogniser is at
least 65% confident, so a small but real page number can be dropped.

What was measured instead, on the feature that is actually new: **the two halves export as their own crops.**
`CutHalvesExportTest` builds a project whose two pages are the 78/22 halves of `image-73e40367.jpg`, exports the PDF
through the real `PdfExporter` and `PageRenderer`, and checks the embedded page images: two images, and the first more
than twice the width of the second. Both PDF pages are A4 by design, so the page box is not the evidence - the images
are. Had both halves exported the whole photo, this test would fail.

## The dead switch is gone (unreleased, in 0.6.5)

"Sequential single-page processing" was a switch nothing read: stored, shown, toggled, and no code consulted it in
either position. Removed from the preference model, the store, the view model, the settings screen and both string
files. The release note says one line about it, as asked: a setting that never did anything was removed.

Two defaults are now pinned by `SettingsDefaultsTest` so a future change cannot quietly move them: auto capture on,
preview quality Balanced, OCR speed Fast, and a page's filter starts at ORIGINAL - which is what keeps Clean Paper off
unless he picks it for that page.

If OCR memory or speed ever turns out to be a real problem on his phone, a real serial option earns its place then,
with the default set so nothing changes for him.

0.6.5 rebuilt after the removal: 89,735,025 bytes, sha256 `5fad16ec…37acff`, patch from the published 0.6.3
8,334,259 bytes (sha256 `0172da05…7cb4ef`), rebuilt byte-identically by the shipped applier in 2.2 s. 308 tests,
lint clean.

## A cut's rollback copy follows the half that survives (unreleased, in 0.6.5)

The pre-cut snapshot lived only on the left half. That made one delete path lose his whole-page text: delete the left
half and the right half stays, but with no copy of the spread's text and no card to reach it. The copy is now handed
to the surviving half before the page is removed (`ProjectRepository.deletePage`), so the text stays reachable from
whichever half he keeps, and undo correctly reports itself unavailable because there is no other half left to put
back. The blocked card also says "the other half is gone" now instead of leaving the reason line empty.

Three tests cover it: `aDeletedRightHalfIsSaidOutLoudNotLeftBlank` and `splittingTheLastPageAndThenAHalfAgainKeepsTheOrderSane`
(previous pass), and `deletingTheHalfThatHoldsTheBackupHandsItToTheOtherHalf`, which deletes the left half, asserts
the right half still carries the snapshot, that the recovery card still offers his corrected text, and that undo is
off. Without the handoff that test fails on the null snapshot.

0.6.5 rebuilt after the change: 89,735,025 bytes, sha256 `5b914287…a291b`, patch from the published 0.6.3 8,335,386
bytes (sha256 `30610335…40f8bc`), and the shipped applier rebuilt 0.6.5 from the published 0.6.3 APK and that patch
byte for byte. Logic suite green, all 14 render classes green, lint clean.

## The manifest can carry a patch per base (unreleased, in 0.6.5)

One patch field can only serve one installed build, so a second phone on a different build was facing the whole 90 MB.
`UpdateManifest` now also reads an optional `patches` array: each entry is pinned to its own base by versionCode and by
the exact base APK's SHA-256, `patchFor` picks the entry matching what is installed, and anything else still falls
back to the whole APK. The old single fields are read unchanged, so a build that predates the array keeps working -
which matters, because 0.6.3 and 0.6.4 are already out and cannot be changed.

A malformed entry is dropped instead of taking the manifest down with it: the applier checks the base SHA itself, so a
dropped entry can cost a phone the small download and nothing else. Top-level fields are read from the text before the
array, so a patch entry's own `bytes` and `sha256` can never be mistaken for the app's.

Both patches are built and proven: 0.6.3→0.6.5 is 8,337,395 B (sha256 `accd15bf…3a98ea`) and 0.6.4→0.6.5 is
8,337,397 B (sha256 `144e0642…d62289`), and the shipped applier rebuilt 0.6.5 byte for byte from each published APK.
`PreparedManifestEntryTest` parses the exact entry `docs/RELEASE-0.6.5.md` says will be published and asserts both
bases find their patch, so the file is proven readable before it is applied rather than after.

The choice the release still has to make: the single fields can name only one base, and 0.6.3/0.6.4 phones read only
those. The prepared entry names 0.6.4.

0.6.5 rebuilt after the change: 89,735,109 bytes, sha256 `7dabadf8…d6a335`, versionCode 65, same signing key, `unzip -t`
clean.

## Two static checks, because a green test run misses both of these (in 0.6.5)

`tools/check.sh` now runs the two unit halves and then two checks that no unit test would catch:

- `tools/check-settings.py` - a preference key the store never reads, or a setting the store exposes that nothing
  outside the store and the settings screen ever reads. That second shape is exactly what the removed "Sequential
  single-page processing" switch was, and this check fails on it. Proven by inventing a dead field in
  `ProcessingPreferences`: the check named it and exited 1, and it passes again once the field is gone.
- `tools/check-strings.py` - every string and plural the Kotlin asks for exists in English and in Arabic, and every
  Arabic plural carries all six forms. It found one real gap: `project_pages_not_read` had no `zero` form, so a
  count of zero would have fallen back to another form in Arabic. Added.

Neither check is a test, so they run in `tools/check.sh` rather than gradle. Both are cheap (well under a second).

## The update check would have failed on Android 8, and lint said so (in 0.6.5)

`lintRelease` reported four `NewApi` errors in `ApkSigner`: `signingInfo` and `GET_SIGNING_CERTIFICATES` arrived in API
28, and the app declares a minimum of 26. On a 26 or 27 phone the update check would have thrown or silently refused
every update. His phone is API 30, so it would not have shown there - which is exactly why it was worth catching
before hand-off rather than after. The check now asks for the older signature flag below API 28 and reads `signatures`
there instead of `signingInfo`.

`lintVitalRelease` (the gate the release build runs) is now green without being skipped, and `lintRelease` reports no
errors. The pre-28 branch is written and reasoned but cannot be exercised here: the Robolectric jar cache holds only
the API 34 runtime, so a 26 test would not run offline. It is recorded as unproven rather than claimed.

0.6.5 rebuilt after the fix: 89,735,109 bytes, sha256 `7dabadf8…d6a335`, patches 8,337,395 B (sha256 `accd15bf…3a98ea`)
and 8,337,397 B (sha256 `144e0642…d62289`), both proven byte for byte through the shipped applier.

## The settings screen renders, and its groups are where they should be (in 0.6.5)

`SettingsScreenRenderTest` builds the real screen with a real view model on an in-memory database, scrolls the column,
and asserts all six group headers are present: OCR languages, Processing & memory, Storage management, Updates,
Support, About & privacy. It fails if a group disappears or a section stops composing, which no logic test would
notice. Two screenshots were inspected on disk: the top shows the title, the OCR group, and Processing & memory with
the auto-capture switch and the preview-resolution choices; the bottom shows Updates, Support and About & privacy with
version 0.6.5 and the package id.

The "Crash on purpose" card sits at the top in these shots because unit tests build a debug build; it is behind
`BuildConfig.DEBUG`, so it does not exist in the release he gets.

## The cut slider ran backwards in Arabic (in 0.6.5)

Rendered in Arabic, the dialog showed the handle at the far left for a cut near the right edge of the page: the
right-to-left layout mirrors a Slider, so the handle moved one way while the line it controls moved the other. Fixed by
pinning the slider itself to left-to-right inside the dialog - the text stays right-aligned, the slider follows the
page, because a photograph does not turn around when the language does.

Both ends were checked as pictures, not assertions: at 78% the handle now sits where the red line is, and at 20% both
are on the left. `SplitDialogRenderTest` keeps both Arabic shots.

0.6.5 rebuilt: 89,735,109 bytes, sha256 `a50bef30…c3ef9b`, and both patches were rebuilt and proven byte for byte
through the shipped applier.

## The builds already out can still read the file we are about to publish (in 0.6.5)

`ShippedManifestParserCompatibilityTest` reproduces the parser from commit aea0323 - the source that built 0.6.4, word
for word - and feeds it the exact entry `docs/RELEASE-0.6.5.md` says will be published. It asserts the old parser still
reads the file (so an update is offered at all), that the base the entry names finds its patch, and that the array is
invisible to it. That last assertion is the known cost written down rather than discovered later: a phone on the other
base takes the whole APK until it is running a build that understands the array.

The entry JSON lives in `app/src/test/resources/prepared-update-entry.json`, written by `tools/release-entry.py`
alongside the doc and the pinned test, so the three cannot drift apart.

### The pre-28 signature branch is in the built APK, not just in the source

`dexdump` on the 0.6.5 classes shows `ApkSigner.signers` starting with `sget SDK_INT`, `const/16 28`, `if-lt` into the
`PackageInfo.signatures` path, and the `signingInfo` / `getApkContentsSigners` path on the other side of the branch.
So the fallback survived R8 and the newer calls sit behind the version check. It is still not executed here - the
offline Robolectric cache holds only the API 34 runtime - but it is present in the bytes he will install, not only in
the source tree.

The packaged APK also carries the strings this release adds (`edit_split_*`, `split_recovery_*`) and the Arabic plural
now has all six forms, checked with `aapt2 dump resources` against the built file rather than the source.

## 0.6.5 is published

| | |
|---|---|
| release | https://github.com/linuxkiller9000/bscan---/releases/tag/v0.6.5 |
| APK | 89,735,109 B, versionCode 65, sha256 `a50bef30…c3ef9b`, same signing key |
| patch from 0.6.4 | 8,338,870 B, sha256 `f7e9520f…c19bb` |
| patch from 0.6.3 | 8,338,868 B, sha256 `26bb6994…037ea` |
| manifest | `docs/update.json` names 0.6.4 in the legacy fields, both bases in the array |

Every asset was downloaded back from its public URL and matched against the published hash, and the APK uploaded was
proved byte-identical to a fresh build from the tree. A phone on 0.6.4 *would* be offered about 8 MB and a phone still on 0.6.3 the whole APK, because a build from before
the array can only see the one base the legacy fields name - but see "The delta path had never run" below: in 0.6.5 the
first half of that sentence was assumed and false.

Nothing here has run on a phone yet. The install prompt, the unknown-apps switch, an in-place update that keeps his
projects, and the cut screens on a real display are all still unproven until he opens it.

## After an undo, nothing is left to undo, and the page can be cut again (in 0.6.5)

`undoingTheCutLeavesNoCardBehindAndThePageCanBeCutAgain` covers the path that only exists because the card can be
reached from outside the editor: after an undo the snapshot is gone, so `splitRecovery` returns null and no card can
linger offering to undo an undo; the whole-page text and the full-page crop are back; and cutting the same page again
starts a fresh cut whose rollback copy is the restored text, with the library back to two pages rather than three.

**What is not covered here**: the view model that connects the card to the page screen. `ImportedPreviewViewModel`
calls `pages.firstNotNullOfOrNull { repository.splitRecovery(it.id) }`, and the screen re-runs it whenever the page ids
change (`LaunchedEffect(project?.pages?.map { it.id })`), which is what makes the card appear on a cold start after the
app was closed. Testing that wiring needs `kotlinx-coroutines-test` for the view model's dispatcher, which is not in the
offline dependency cache; the evidence therefore stops at the repository (tested) plus the effect key (read, not run).

## The junk filter, measured against his own pages (first real evidence)

The filter was the one piece of the mission with no evidence behind it, because it needs engine output and the engine
only exists inside the APK. It turns out the engine can be run outside Android: the models are ordinary ONNX files in
`assets/ppocr/` (det 4.8 MB, rec latin 8.0 MB, rec arabic 8.0 MB) and this machine has numpy, onnxruntime and OpenCV.
They were extracted from the shipped 0.6.5 APK, so they are byte for byte the models his phone runs.

The pipeline around them was reproduced here - DB detection with the 0.6.3/0.5/unclip 1.5 settings, perspective crops,
vertical lines turned, height-48 recognition, CTC decode against the bundled dictionaries - and run over nine of his
pages. That is not BScan's own preprocessing, so the numbers below are what the shipped rule does to real readings,
not a byte-exact replay of his phone. The one real bug found on the way: the exported graph already ends in a softmax,
so softmaxing its output again flattens every confidence to about 1/838 - a correct reading first came out at 0.002.

**Result: 443 recognised lines, 303 kept, 140 dropped, 5 kept but flagged as garbage.**

- Dropped by length: 10 with no letter or digit, 81 with one, 49 with two. Inspecting them, the overwhelming majority
  are fragments of a word the detector split, or noise off a diagram: `S`, `O`, `0`, `a`, `e`, `①`, `aa`, `so©`.
- The documented risk is real and narrow: a reading of one or two characters under 0.65 confidence is dropped, and
  among the 49 were plausible chemistry tokens - `TP` at 0.605, `EL` at 0.600, `OM` at 0.559, `IR?` at 0.530. The
  ones inspected closely were fragments of longer words rather than standalone text.
- The garbage rule earns its place: it flags `TOOOO T` and `wmmmmms`, which a length rule alone would keep.
- The filter is not the weak link on these pages. On one page the printed footer `314 | Chapter 3: Chemical
  Equilibrium` was not recognised at all - nothing to do with the filter, and a reminder that this reproduction misses
  some lines the phone's own pipeline may catch.

No page images and no recognised text are committed here: the numbers are aggregates, and the readings stay local.

## The "Keep short readings" switch (in 0.6.6, unpublished)

The filter's default rule drops every one or two character reading below 0.65 confidence, and the sweep over his pages
showed that is right for most of them and wrong for a few: `TP` at 0.605, `EL` at 0.600 and `00` at 0.636 are the kind
of short text a chemistry page really carries. So there is now a switch, off by default, that keeps a short reading
when the recogniser was at least `OcrLineFilter.SHORT_CONFIDENCE` sure of it.

The threshold is the measurement, not a guess: at 0.60 the switch adds back 8 of the 130 short readings that were
dropped (1.8% of a page), and those eight are the plausible ones. At 0.55 it adds 17, including `①`, `O` and `o`. At
0.62 only five come back. The setting's own text says what "short" means - one or two letters or digits, a page number,
a label like EL - and what it costs: about two lines in a hundred.

With the switch off nothing changes: the same 140 lines are dropped as before, and `SettingsDefaultsTest` pins the
default. Tesseract returns its own lines without this filter, so the switch changes nothing there; that is written in
the engine rather than pretended otherwise.

`tools/ocr-lab/` now holds the script and a README for running the APK's own models outside Android, including the
softmax trap that cost an hour: the exported graphs already end in a softmax, and softmaxing again flattens every
confidence to about 1/838.

## Zero-excluded Otsu, measured against BScan (not adopted)

He found a repo claiming a better Otsu for edge maps by leaving histogram bin 0 out. The technique is real; the
question was whether it helps BScan. It does not, and here is the measurement.

**Where a threshold actually bites in BScan.** Exactly one place uses Otsu: `QuadDetector.detectAll`, to split the
box-blurred photograph into page and background. Ink versus paper is not Otsu at all - `PixelOps.adaptiveBlackWhite`
and `OcrPrep.adaptiveThreshold` are local-mean thresholds with a bias - and Clean Paper deliberately has no threshold.
There is no Sobel or gradient map anywhere in the app.

**Why the premise does not hold here.** The technique works because a sparse edge map puts a spike in bin 0 (the
pixels with no gradient). On the blurred photograph the detector sees, bin 0 holds 0.00-0.33% of the pixels, so
removing it moves nothing.

**Measured two ways.**
- `tools/ocr-lab/zero-otsu.py` over his pages: on the detector's own input the threshold is identical with and without
  bin 0 (shift 0, 0.00% of pixels change side). On a Sobel map of the same pages - the case the technique was designed
  for - bin 0 holds 52-75% of the pixels on two pages and the threshold moves 12-14 levels. So the effect is real, and
  it lands on an input BScan never builds.
- `ZeroExcludedOtsuHarnessTest` runs the real `QuadDetector` over ten of his photos at both thresholds. Threshold
  shift 0 on every page, and every detection identical: same page count, same quad, same proposal flag.

**Verdict: dropped.** No gain to be had, so no switch either - there is nothing to turn on. Two seams were added for
the measurement and are used only by the harness: `PixelOps.otsuThreshold(..., excludeZero)` and
`QuadDetector.detectAll(..., thresholdOverride)`; production passes neither.

One thing the harness turned up on the way, unrelated to this technique: three of his ten photos produce no page quad
today (`image-219b4af8`, `image-4bcf5c6f`, `image-b135181b` all come back as proposals). That is the detector refusing
rather than guessing, which is the designed behaviour, but it is worth knowing which of his photos it happens on.

## The three photos the detector refuses, explained (no change made)

Three of his ten photos come back with no page quad. `NoQuadDiagnosisTest` (a manual harness, `-Dotsu.dir`) prints, for
each photo, the largest region the mask produces and the first rule from `QuadDetector.score` that rejects it. All
three fail the same way:

| photo | what it is | largest bright region | refused by |
|---|---|---|---|
| `image-219b4af8` | open book, photographed sideways, page running off every edge | 91% of the frame | fills the frame (areaFrac > 0.80) |
| `image-4bcf5c6f` | page with the neighbouring page beside it, left and bottom edges off-frame, a shadow at the foot | 95% of the frame | fills the frame |
| `image-b135181b` | open book, sideways, both pages filling the frame | 95% of the frame | fills the frame |

In each case the page has no visible boundary: it runs past the edges of the photo, so the only quad the mask can
offer is the frame itself. Fitting corners there would mean inventing them, and a wrong crop that cuts text is worse
than no crop. **The detector is right to refuse on all three, and it is not a miss to fix.**

What is worth knowing is what happens next: with no page and no proposal, `capture()` saves the full frame uncropped
and shows no hint. He gets his page, whole, and the crop is his to make in the editor - not a dead end, but also not
obvious. If anything is worth changing here it is that moment (say plainly that the page was not cropped, or offer a
frame-inset proposal), not the detector's rules. Nothing was changed: no code in the detector moved.

## A page that fills the frame now gets a quad (in 0.6.6, unpublished)

Three of his ten photos produced no quad at all: the bright body covered 91-95% of the frame, every candidate failed
`score`'s "fills the frame" rule, no proposal qualified either, and `capture()` saved the photo with nothing - no
corners, no crop, no hint.

The refusal was right about the *corners*: there is no page boundary in those photos, so any quad inside the frame
would be invented. But returning nothing is not the honest version of "the page is the whole photo". The detector now
returns the frame itself as a proposal in exactly that case, and only after every other path has failed:

    if (brightMask != null && fillsFrame(brightMask, w, h)) return Detection(listOf(Quad.FULL), isProposal = true)

`fillsFrame` requires one connected bright body covering at least 80% of the frame and filling at least 90% of its own
outline, so a bright scene with holes in it does not qualify.

**Measured on all ten of his photos, before and after**: before, three produced no quad; after, all ten produce one.
Nothing else moved - the same nine pages still produce the same quads with the same proposal flag, and the tenth is the
phone screen, which was already a page.

**What this does not fix.** The frame crop still contains the facing page on `image-219b4af8` (a strip along the top)
and `image-b135181b` (a strip along one side), and the neighbouring page on `image-4bcf5c6f`. Cropping those correctly
needs a cue that says "the page ends here" *inside* a bright body, and the cues that exist are not selective:

- Brightness: the mask is one body at 91-95% of the frame, with no dark gutter separating the pages.
- Gradients: the column gradient profile on `image-4bcf5c6f` peaks at the frame edge (x=0.99), not at the page edge.
- Dark bands: a 10th-percentile scan does find the crease on two of the three (`image-219b4af8` rows 0.20-0.22,
  contrast 47 grey levels; `image-b135181b` rows 0.17-0.19, contrast 24), but the same scan finds comparable bands on
  the pages that already work - `image-85eae986` has one at rows 0.88-0.93 with a contrast of 68, and cutting there
  would take 12% off the bottom of a page that is fine today.

So the honest statement is: this needs a boundary cue the detector does not have - text-block structure that
recognises the facing page's text as a separate block, or a trained page-boundary model. A brightness or gradient rule
built on the numbers above would crop the eight good pages wrongly to rescue three.

## The text-block gutter cue, measured on his three refused photos (not adopted)

The idea: run the Paddle line detector, cluster the line boxes into blocks, and look for a gap between blocks that runs
the length of the page - the gutter, which brightness cannot see. Measured with `tools/ocr-lab/run.py`'s detector over
the three refused photos plus two that work today.

| photo | detected lines | text cue's best cut | where the facing page really starts | verdict |
|---|---|---|---|---|
| `image-219b4af8` | 90 | 0.226 | ~0.20-0.22 (crease) | right |
| `image-4bcf5c6f` | 72 | 0.786 | ~0.85 (neighbour's text starts at 0.88) | close, inside the page by a few percent |
| `image-b135181b` | 40 | 0.398 | ~0.20 | wrong - it cuts through the middle of the page |
| `image-73e40367` (works today) | 58 | 0.828 | neighbour strip at ~0.85 | would cut, but this page already gets a quad |
| `image-8e3c7598` (works today) | 53 | 0.408 | none | would cut a good page in half |

So the text cue is right once, close once, and wrong once, and it offers seven or eight candidate cuts on every page
rather than one obvious gutter. The reason is visible in the numbers: on `image-b135181b` the facing page is out of
focus and contributes seven detected lines against the main page's thirty-three, and the main page's own paragraph gaps
are wider than the gutter - the widest valid gap is 0.101 at y=0.398, inside the text.

**A second cue, measured on the way**: a relaxed Hough line scan finds the crease strongly on two of the three -
`image-219b4af8` a horizontal line at y=0.18 with a length 1.2x the short side, `image-b135181b` one at y=0.20 - and
does not find the neighbour's edge on `image-4bcf5c6f` at all. It also finds a line at x=0.85 on `image-73e40367`,
which is a page that works today.

**What it would take.** A combined cue - line scan plus text-block gap - gated so it is only consulted when the
brightness path refuses, would crop two of the three correctly and leave `image-4bcf5c6f` to the frame proposal. That
means writing a Hough line finder in Kotlin (the app has no OpenCV), validating it on all ten photos, and accepting
that one photo still comes out uncropped. A trained boundary model would cover all three but costs a labelled dataset
(the ten photos are not enough), a model file of roughly 2-6 MB inside a 90 MB APK, and 50-150 ms per frame on a
Realme 5 Pro against a detector that currently runs on every preview frame - a week of work with a validation set and
his phone in the loop, not an afternoon.

## The dark-band crease cue does not exist on his photos (measured, removed)

Before writing a line finder in Kotlin, the cue was checked against the profile the detector can compute: for each line
across the frame, the fraction of pixels darker than the page's median minus 25.

| photo | dark fraction at the real page boundary | the darkest lines in the photo |
|---|---|---|
| `image-219b4af8` | 0.21 | 0.92 at the photo's own edge (y=0.03) |
| `image-b135181b` | 0.07 | 1.00 at the photo's own edge (y=0.99) |
| `image-4bcf5c6f` | 0.24 | 0.95 at the photo's own edge (x=0.00) |
| `image-73e40367` (works) | 0.40 | 0.90 at the photo's edge (y=0.06) |

The boundary between the page and the facing page is a soft luminance step - at most a quarter of the line is darker
than the page - while the photo's own edges are almost entirely dark. A rule that looks for a dark band across the
frame therefore finds the photo's border on every image and the crease on none. The code for it was written, never
fired on any of the ten photos, and was removed again rather than left in the detector as dead weight.

What is left of the line idea is Canny plus Hough on the raw image, which did find the crease on two of the three
(y=0.18 and y=0.20) and missed the third. That needs writing in Kotlin, because the app has no OpenCV, and it is not
started here.

## The APK is not byte-reproducible across build directories (read before reporting a regression)

Building `main` at the same commit in three different directories gave three different whole-file hashes - `93c93d10…`
(the published 0.6.6), `1757312c…` and `8a59a391…` - while every one of the 523 zip entries had the same name and the
same CRC in all three. The app is the same; the packaging timestamps are not.

So: a build is byte-identical only when it happens in the same build directory, and any comparison of two APKs built in
different places has to be made at zip-entry level (`zipfile` and compare `name -> CRC`), not by `sha256sum`. Comparing
hashes across directories will look like a regression that is not one.

## The delta path had never run (found 24 Dec 2026, fixed in the source)

The updater carries a full delta path: it finds a patch for the installed version, downloads it, hashes the installed
APK against the patch's pinned base, applies it with `DeltaPatch`, checks the result against the published SHA-256 and
then against the signing certificate. It had never executed once, in any release from 0.6.4 to 0.6.6 or in any ScanFi
build up to 0.1.5.

The reason is one unwired argument. `UpdateViewModel` takes the installed APK as a supplier:

    private val installedApk: () -> File? = { null },

and the only construction site, `SettingsScreen`, passed `cacheDir` and `signerMatches` and stopped. So `download()`
took `val base = installedApk()` -> null, deleted the patch it had just downloaded and returned null. The screen showed
a generic "update failed" line, and pressing again failed identically, because the "drop the delta and offer the whole
APK" branch was only reached on a hash mismatch, not on a missing base. Every patch published for BScan 0.6.4, 0.6.5
and 0.6.6, and for ScanFi 0.1.0 through 0.1.5, was decoration. Any statement that a phone downloads an 8 MB patch for
those builds was an assumption, not an observation, and is corrected here.

Nothing caught it because no test supplied the supplier, so the branch was covered by the suite only in the sense that
the suite never entered it.

Fixed in the source on `main` (not yet in a published BScan build) and on ScanFi's `scanfi` branch: the construction
site passes `installedApk = { installedApkFile(context) }`, and a missing base now sets the same "the small update was
built for a different copy of the installed app" state that a hash mismatch does, which also drops the delta from the
offer so the next press downloads the whole app instead of looping.

Proved as far as it can be without his phone, on ScanFi's tree: a harness (`UpdatePatchPathHarnessTest`, run with
`SCANFI_UPDATE_DIR` pointing at the published files) hands the view model a real installed 0.1.4 APK and the real feed.
The view model offered an 8,212,971-byte delta, downloaded the published patch over HTTPS, applied it with the shipped
`DeltaPatch`, and produced a file whose SHA-256 is the published 0.1.5 APK's. What it does not prove: the Compose
factory line itself (no JVM test can run it; `InstalledApkFileTest` checks that the expression it passes resolves to
`applicationInfo.sourceDir`), and anything on a real phone.

Still true, and separate: the patch is about 8.2 MB rather than Yank's sub-1 MB, because the generator uses fixed 4 KiB
blocks and a shifted dex stops matching. The matcher is unchanged.
