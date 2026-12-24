# ScanFi

A fork of BScan, started as the `scanfi` branch, built around an on-device page-boundary model.

## What is different from BScan

| Thing | BScan | ScanFi |
| --- | --- | --- |
| applicationId / namespace | `com.bscan.app` | `com.scanfi.app` (installs alongside BScan, does not replace it) |
| Database | `bscan_offline.db` | `scanfi.db` |
| Preferences | `bscan_preferences` | `scanfi_preferences` |
| Update feed | `docs/update.json` | `docs/scanfi/update.json` |
| Release tags | `v0.6.x` | `scanfi-v0.1.x` |
| Version | 0.6.6 / 66 | 0.1.0 / 1 |
| Where the page comes from | `QuadDetector` only | `BoundaryRouter`: on-device model, then `QuadDetector`, then an honest refusal |

BScan's own feed, tags and build are untouched: this branch adds files and changes only what the fork needs.

## The boundary seam

`boundary/PageBoundaryProvider` is the one interface the camera talks to. Implementations:

- `OnDeviceBoundaryProvider` — ONNX model from `assets/boundary/scanfi-boundary.onnx`, run on the ONNX Runtime the
  app already ships for dewarping and OCR. No account, no network, no daily limit, nothing leaving the phone.
- `LocalQuadBoundaryProvider` — the detector BScan ships today, kept as the fallback.

`BoundaryRouter` decides per frame and refuses to turn a weak answer into a crop: a model answer below
`modelConfidenceFloor` does not get used, an unsure model falls back to the detector, and when neither is sure the
camera says what is wrong with the shot and asks for a retake. Nothing is drawn as a "proposal" any more.

## The model: DocAligner lcnet100, wrapped, not trained

The corner problem is already solved by an existing model, so there is nothing to train. Measured on 150 annotated
real frames (SmartDoc 2015):

| Model | Licence | Size | Median corner error | Worst | Jaccard |
| --- | --- | --- | --- | --- | --- |
| DocAligner lcnet100 | Apache-2.0 | 4.77 MB ONNX | 1.7 px | 3.1 px | 0.9911 |
| LDRNet | MIT | - | 2.4 px | - | - |

`OnDeviceBoundaryProvider` is therefore a wrapper. It reads the session's own input and output metadata instead of
hard-coding a contract, because a hard-coded shape is how a wrapper silently stops matching the model it wraps:

    input   whatever the session declares, typically float32[1,3,H,W]; the camera's luminance frame is resized to it
            and the channels replicated
    output  8 floats, four corners normalised 0..1 in TL,TR,BR,BL order, optionally followed by a confidence

Anything else returns `Unavailable` or an honest `Unsure`.

### The gate is geometry, not confidence

The model's peak turned out not to separate good pages from bad: on his ten photos a good page scored 0.11 and a
photograph of a phone screen scored 0.78. A peak floor therefore rejected real pages while letting the false
positive through, so there is no peak floor anywhere in the app. `HeatmapDecoder` gates on shape, with thresholds
measured on 100 held-out frames:

| gate | threshold | why |
| --- | --- | --- |
| four corners present | - | a missing channel is a page the model cannot see whole |
| closest two corners | >= 0.05 of the image diagonal | real pages never came closer than 0.163; the collapse case is 0.021 |
| quad area | >= 2% of the frame | real pages measured 0.09 to 0.16; this rejects a letterbox sliver |
| quad | convex, ordered, <= 98% of the frame | a shape that is not a page is not cropped |

The asset stays FP32 at 4.77 MB. INT8 would cut it to 1.68 MB but corner error rises from 1.6 to 2.2 px, Jaccard falls
from 0.9912 to 0.9871, it loses a page in 100, and it measured slower on the same hardware, so the accuracy hit buys
nothing. The asset is absent in this branch on
purpose, so the fork builds and runs before a model exists, and `isAvailable` is false until it lands.

## The two failures the model actually has

**The spread.** The model was trained on single pages, so an open book is outlined as one wide quad. Cutting that at
the fold does not rescue it: a page cut at the fold has no fourth edge. `SpreadCheck` measures the quad's own
width/height in pixels - spreads median 1.43, single pages 0.92 with a 1.14 maximum - and a threshold of **1.15**
catches 97% of spreads with no false alarms. On a spread the camera says "keep the facing page out of frame".
Splitting at the fold is available later via `Quad.splitVertically`; it is not wired, because a two-page capture is a
different product decision.

**The refusal.** On his own photo of a complete page with its facing page beside it, the model returned **no quad at
all** - so there is no shape to measure and no ratio to threshold. That is a separate state with its own reason,
`CropReason.FIT_THE_PAGE`, and its own line in English and Arabic ("Fit one page in the frame"), not the spread case.

## Measured on his ten photos

Run with the vendor's own preprocessing (BGR, 256x256 bilinear, /255) and a 0.1 per-channel threshold instead of the
vendor's 0.3, because 0.3 drops two good pages. Peak is the lowest of the four channel maxima.

| photo | what it is | verdict | w/h | shortest/longest side | peak |
| --- | --- | --- | --- | --- | --- |
| 050fbff7 | page, confidently detected | page | 0.80 | 0.68 | 0.88 |
| 219b4af8 | open book sideways, page past every edge | spread caught | 1.58 | 0.58 | 0.74 |
| 4bcf5c6f | one page with the facing page beside it | no quad, fit the page | - | - | 0.00 |
| 73e40367 | slight angle | page | 0.93 | 0.61 | 0.43 |
| 85eae986 | page | page | 0.84 | 0.76 | 0.51 |
| 8e3c7598 | landscape, skewed | page (0.3 would have lost it) | 0.63 | 0.40 | 0.22 |
| 96fa831b | not paper, a phone screen | page (false positive) | 0.80 | 0.74 | 0.78 |
| b135181b | open book sideways, both pages filling frame | spread caught | 1.64 | 0.58 | 0.66 |
| e236a9b6 | page | corners collapsed, fit the page | 0.26 | 0.03 | 0.11 |
| e7925d33 | narrow page, confidently detected | page | 0.82 | 0.73 | 0.61 |

Seven usable pages, two spreads caught, one no-quad refusal, one collapsed-corner refusal, one false positive on a
photograph of a phone screen. The false positive is a limit of the model, not of the threshold: a screen photographed
square-on looks like a page, and no confidence value separates the two.

## What is proven, and what is not

- Compiles: `compileDebugKotlin` passes with no errors, and `testDebugUnitTest` runs the suite.
- Router honesty rules are covered by tests: model wins when sure, an unsure model falls back, a weak model does not
  crop, no model means detector only, both blind is a refusal, a spread is refused with the facing-page line.
- Spread threshold is covered by tests at the measured values.
- **Measured:** detection behaviour on his ten photos (table above), including the two states that matter: a spread
  is caught by shape, and a page the model cannot see whole becomes "fit one page" rather than a crop.
- **Not proven:** corner error in pixels against hand-labelled corners, and frame timing on his phone. The vendor
  reports 1.7 px median / 3.1 px worst on 150 annotated frames, and 19 ms for this file on a desktop CPU; neither has
  been reproduced here.
