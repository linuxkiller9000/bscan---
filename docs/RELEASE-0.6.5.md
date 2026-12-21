# 0.6.5 (prepared, not released)

Built and verified locally. `docs/update.json` is deliberately untouched: it still points at 0.6.4 with the 0.6.3
base, so the route he is testing keeps working until Main picks the moment.

| | |
|---|---|
| APK | `BScan-v0.6.5.apk`, 89,735,109 bytes, versionCode 65, sha256 `a50bef30…c3ef9b` |
| signer | `e6a064a50b93cd1c3bd9759ece3345138f66e441b1d12238d37d9b49dc1f3cd0`, same key as every release |
| `unzip -t` | clean |
| patch from the published 0.6.3 | `BScan-v0.6.3-to-v0.6.5.patch`, 8,338,868 bytes, sha256 `26bb6994…2037ea` |
| patch from the published 0.6.4 | `BScan-v0.6.4-to-v0.6.5.patch`, 8,338,870 bytes, sha256 `f7e9520f…7c19bb` |
| patch proof | the shipped applier rebuilt 0.6.5 from the published 0.6.3 APK and from the published 0.6.4 APK, each with its own patch, both byte identical to the build |

## Release notes, as they would go out

**Cut in two, done properly**

- A page photographed as an open book can be cut into two pages from the editor. The cut is drawn on the page
  itself and follows the slider, including on a page photographed at an angle.
- The cut goes where he drags it, so it can land on the gutter instead of being forced down the middle. The app
  does not guess where the gutter is: two attempts at that were measured and both picked the wrong place on real
  photos, so the slider is his.
- Each half gets its own thumbnail, so the library shows two pages rather than the same photo twice.
- The cut can be undone from the editor, and from the page screen after the app has been closed - as long as
  neither half has been read, corrected, re-cropped or moved since. When it cannot be undone, the screen says what
  changed and offers the text the page had before the cut, without touching either half.
- Deleting one half keeps the other, and the whole-page text he had before the cut stays reachable from the half
  that is left.
- A page that has been turned a quarter turn is cut beside the text, not through it.
- In Arabic the slider runs the same way as in English, left to right across the page. Right to left it had the
  handle and the cut line moving in opposite directions.

**One setting removed**

- A setting that never did anything was removed.

**What was tested here**: the whole unit suite, logic and render classes, including the database migration from the
previous schema, the cut on a real spread photo, both halves rendering and exporting as their own crops, the undo and
its refusals, the recovery after closing and reopening the database, deleting one half, and the cut dialog and
settings screen rendered in both languages. Lint passes.

**What still needs his phone**: the install prompt, the per-app "install unknown apps" switch, an in-place update
that keeps his projects, and the cut screens on a real display. Nothing in this release has been run on a device.

## Prepared manifest entry (not applied)

```json
{
  "versionCode": 65,
  "versionName": "0.6.5",
  "apkUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.5.apk",
  "apkBytes": 89735109,
  "sha256": "a50bef3061e7e487a518fc9b70f3768d601d06fee41d1e990385eda837c3ef9b",
  "patchFromVersionCode": 64,
  "patchFromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
  "patchBytes": 8338870,
  "patchSha256": "f7e9520fc684ea1c2c6d5a67abb8a898bcffa0310b46f49639d6dd4aed7c19bb",
  "patches": [
    {
      "fromVersionCode": 64,
      "fromSha256": "f056aaad010e0548679f2d0055beae6f46711469265cf7eca952eabd02b04e17",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.4-to-v0.6.5.patch",
      "bytes": 8338870,
      "sha256": "f7e9520fc684ea1c2c6d5a67abb8a898bcffa0310b46f49639d6dd4aed7c19bb"
    },
    {
      "fromVersionCode": 63,
      "fromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
      "url": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
      "bytes": 8338868,
      "sha256": "26bb6994bdc862a42fe80f190ac966165bcff2da38039d3f97ebf83e0c2037ea"
    }
  ]
}
```

Both patches are built and each was proven by rebuilding 0.6.5 from that exact published APK.

Swapping which base the legacy fields name is one command, and it rewrites this block and the pinned test from the real
files rather than from numbers typed by hand:

    python3 tools/release-entry.py --base 63     # legacy fields name 0.6.3
    python3 tools/release-entry.py --base 64     # legacy fields name 0.6.4 (what is prepared now)


Which base the **single** fields name is a choice only the release can make, because a phone on 0.6.3 or 0.6.4 reads
only those fields - the array is invisible to it. The entry above names 0.6.4, on the reading that his phone is on
0.6.4 since that is what the live manifest has been offering. If he is on 0.6.3, swap the two blocks: point the single
fields at the 63 entry and the array keeps both. The cost of naming 64 is that a 0.6.3 phone downloads the whole APK;
the cost of naming 63 is the same for a 0.6.4 phone. From 0.6.5 onward every build reads the array, so both bases are
served automatically and this stops being a choice.
