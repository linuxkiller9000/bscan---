# 0.6.5 (prepared, not released)

Built and verified locally. `docs/update.json` is deliberately untouched: it still points at 0.6.4 with the 0.6.3
base, so the route he is testing keeps working until Main picks the moment.

| | |
|---|---|
| APK | `BScan-v0.6.5.apk`, 89,736,193 bytes, versionCode 65, sha256 `b463076e…189cb5` |
| signer | `e6a064a50b93cd1c3bd9759ece3345138f66e441b1d12238d37d9b49dc1f3cd0`, same key as every release |
| `unzip -t` | clean |
| patch from the published 0.6.3 | `BScan-v0.6.3-to-v0.6.5.patch`, 8,336,614 bytes (9.3%), sha256 `10b0d607…f7bf61` |
| patch proof | the shipped applier rebuilt 0.6.5 from the published 0.6.3 APK and that patch, byte identical, 1.2 s, 16 MB peak heap |

## Release notes, as they would go out

**Cut in two, done properly**

- A page photographed as an open book can be cut into two pages from the editor. The cut is drawn on the page
  itself and follows the slider, including on a page photographed at an angle.
- The cut lands where the gutter is, not automatically in the middle.
- Each half gets its own thumbnail, so the library shows two pages rather than the same photo twice.
- The cut can be undone from the editor, and from the page screen after the app has been closed - as long as
  neither half has been read, corrected, re-cropped or moved since. When it cannot be undone, the screen says what
  changed and offers the text the page had before the cut, without touching either half.
- A page that has been turned a quarter turn is cut beside the text, not through it.

**What was tested here**: 304 unit tests including the database migration from the previous schema, the cut on a
real spread photo, both halves rendering and exporting as their own crops, the undo and its refusals, and the
recovery after closing and reopening the database. Lint passes.

**What still needs his phone**: the install prompt, the per-app "install unknown apps" switch, an in-place update
that keeps his projects, and the cut screens on a real display. Nothing in this release has been run on a device.

## Prepared manifest entry (not applied)

```json
{
  "versionCode": 65,
  "versionName": "0.6.5",
  "apkUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.5.apk",
  "apkBytes": 89736193,
  "sha256": "b463076e211b061aba532f78d309c23b350c7079ab58872697855066a7189cb5",
  "patchFromVersionCode": 63,
  "patchFromSha256": "f01781b85185e24270a3ec72fdf64a6a5df22ec3c336ead3370a08dce196674b",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.5/BScan-v0.6.3-to-v0.6.5.patch",
  "patchBytes": 8336614,
  "patchSha256": "10b0d607efecf91e082871f165482ac23076e9c262bd5a2a301a4ba905f7bf61"
}
```

The patch is built against 0.6.3 - the build he has - so a phone on 0.6.3 gets the small update. A phone on 0.6.4
would take the whole APK, which is the honest consequence of the manifest carrying one base.
