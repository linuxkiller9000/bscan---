# 0.6.6 (built, not released)

Built and verified locally. `docs/update.json` still points at 0.6.5, so the route he is on keeps working until Main
picks the moment.

| | |
|---|---|
| APK | `BScan-v0.6.6.apk`, 89,736,589 bytes, versionCode 66, sha256 `14ce346e…b80ab7` |
| signer | `e6a064a50b93cd1c3bd9759ece3345138f66e441b1d12238d37d9b49dc1f3cd0`, same key as every release |
| patch from the published 0.6.5 | `BScan-v0.6.5-to-v0.6.6.patch`, 8,340,873 bytes, sha256 `558e229f…ca9b16` |
| patch proof | the shipped applier rebuilt 0.6.6 from the published 0.6.5 APK and that patch, byte identical |

## Release notes, as they would go out

**One new setting**

- Keep short readings, off by default. It keeps a reading of one or two letters or digits - a page number, a label
  like EL - when the recogniser was at least 60% sure of it. With it off nothing changes: those readings are dropped
  as noise, exactly as before. With it on, about two lines in a hundred come back.
- The threshold is measured, not guessed: on nine of his pages the switch brings back 8 of the 130 short readings the
  filter was dropping, and those eight are the plausible ones.

**What was tested here**: the filter's own tests including the measured cases and the default, the settings default
pinned, the settings screen rendered with the new switch in place (screenshot inspected), and the whole unit suite.

**What still needs his phone**: whether the switch, on, actually brings back the short text on his pages - the
measurement above came from the models run on a desktop, not from the app.

## Prepared manifest entry (not applied)

```json
{
  "versionCode": 66,
  "versionName": "0.6.6",
  "apkUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.6/BScan-v0.6.6.apk",
  "apkBytes": 89736589,
  "sha256": "14ce346e5034bfd48a87c2d050cc7d85659747bf335168b650ecc73001b80ab7",
  "patchFromVersionCode": 65,
  "patchFromSha256": "a50bef3061e7e487a518fc9b70f3768d601d06fee41d1e990385eda837c3ef9b",
  "patchUrl": "https://github.com/linuxkiller9000/bscan---/releases/download/v0.6.6/BScan-v0.6.5-to-v0.6.6.patch",
  "patchBytes": 8340873,
  "patchSha256": "558e229fcf9a34eeb26b2df93052b9c2cb59671dd3b1ec1fadfa2cb46dca9b16"
}
```

**Correction, 24 Dec 2026 - this sentence was wrong.** It said a phone that took 0.6.5 gets an 8 MB patch. That was assumed when it was written and never observed, and it is false: the updater in this build never applied a patch at all. The view model's `installedApk` supplier defaulted to null and no construction site passed one, so every in-app update downloaded the whole APK and then failed before patching. The published patch was never used by any phone. The source is fixed on `main` after this release; see `STATUS.md`, "The delta path had never run".
