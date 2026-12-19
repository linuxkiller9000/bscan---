# Handing an update to Android's installer

This is static evidence: the source was read and the behaviour below is what Android's own documentation and the
app's code say. **Nothing in this file was run on a phone.** No install prompt has been seen on the Realme 5 Pro
(Android 11) or anywhere else.

## What the app does

1. Downloads the delta (or the whole APK when it cannot use a delta) into `cacheDir/updates`.
2. Rebuilds the APK from the installed one and compares its SHA-256 with the published value. A mismatch deletes
   the file and stops.
3. Compares the rebuilt APK's signing certificate with the installed app's certificate (`ApkSigner`). A mismatch
   stops.
4. Hands the file to the system:

```kotlin
val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
val intent = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, "application/vnd.android.package-archive")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
context.startActivity(intent)
```

The `content://` URI comes from the `FileProvider` declared in the manifest with `<cache-path name="updates"
path="updates/" />`, so the installer can read that one file and nothing else in the app's storage. The app cannot
install anything itself: it has no privileged permission, and the final confirmation is the system's.

## What Android 11 requires

| Requirement | State in this app |
|---|---|
| `android.permission.REQUEST_INSTALL_PACKAGES` declared | Added for 0.6.3. From Android 8 the system refuses the install prompt to an app that does not declare it. |
| "Install unknown apps" allowed for BScan, in Settings > Apps > BScan > Install unknown apps | Not granted by anything the app does. The first attempt shows the system's own block dialog with a Settings button; the person has to allow it once. |
| Higher `versionCode` than the installed build | 63 over 62. Android refuses a downgrade regardless of the app's own checks. |
| Same signing certificate as the installed app | Enforced twice: `ApkSigner` before the handoff, and the system, which fails the install with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. |
| Data survives the update | Same package, same signer, no `android:sharedUserId` change: an in-place update, so projects and photos stay. Not verified on a device. |

## Known gap

The app does not call `PackageManager.canRequestPackageInstalls()` and does not send the person to the per-app
unknown-apps page itself. It relies on the system dialog's own Settings button. That is one extra tap and one extra
decision in a flow that is otherwise three presses, and it is the part most likely to confuse on a first update.
Worth fixing once the flow has been seen on the phone, so the fix is shaped by what actually happens there.

## What is not verified

- That the install prompt appears at all, on this phone, with this intent.
- That the unknown-apps grant behaves as described on Realme's Android 11 build (Realme UI changes some Settings
  paths).
- That the update installs over the old build and keeps the data.
- Anything about Play Protect scanning an APK installed this way.
