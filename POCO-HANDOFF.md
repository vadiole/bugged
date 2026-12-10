# POCO clipboard handoff

Play review: POCO F7, Indonesia, Android 16, English, Bugged 1.1.0 (4). The reporter's URL, source app, exact copy gesture, service state, and ROM version are unknown. No physical POCO was tested.

## Verified

- On [Indonesian POCO F7 HyperOS OS3.0.304.0.WOLIDXM](https://xmfirmwareupdater.com/hyperos/onyx/stable/OS3.0.304.0.WOLIDXM/), `MiuiSystemUI.apk` → `ClipboardListener.onPrimaryClipChanged()` gates the standard preview on the source package; the only allowed package is `com.android.cts.verifier`. Verified in DEX from OTA manifest-hash-verified `system_ext`. The standard preview resource IDs are present but normal app copies do not render them.
- `/system/framework/services.jar` from the same verified OTA gates clipboard content, metadata (including timestamp), and listener dispatch on the reader's own UID focus, default IME/privileged exceptions, and AppOps. Field focus and app switches in other apps do not grant Bugged access. [AOSP Android 16](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-release/services/core/java/com/android/server/clipboard/ClipboardService.java) does likewise. A two-app stock API 36 emulator test confirmed 1 Hz polling and listener silence in the background, and a successful read on foreground focus.
- With preview suppressed on stock API 36, shipped v4 cleaned `https://example.com/p?utm_source=x&keep=1` after a recognized English Copy click. The same link remained unchanged after a silent copy or a native Copied toast without a recognized click. A separate observer verified delivery of `TYPE_NOTIFICATION_STATE_CHANGED` for a native app toast on API 36. Custom snackbars and the reporter's source are unverified.
- `ClipboardService.kt` enables the toast subscription and matcher only below API 33. Copy-click fallback briefly takes input focus through a focusable Accessibility overlay. The 1.2.0 rule changes don't fix a missing copy signal. `Share → Clean link → Copy link` in 1.2.0 worked with Accessibility off.

## Continue here

1. Prototype strict, localized copy-confirmation matching on API 33+ when no preview arrives. Coalesce click, toast and preview handling; ignore unrelated/read/self notifications. Review the existing focus-taking read under [Play Accessibility policy](https://support.google.com/googleplay/android-developer/answer/9888170) before expanding it. Don't use periodic focus-taking, field focus or app switches as independent read triggers.
2. For silent copies, evaluate an explicit [Quick Settings tile](https://developer.android.com/develop/ui/views/quicksettings-tiles) leading to a small visible foreground screen. Wait for actual window focus, read only on request, and distinguish nothing to clean from clipboard access failure. No Accessibility dependency for this route.
3. Test preview-present and preview-suppressed on stock API 36; test a real F7 if available. Use the same supported UTM as control for Copy click, toast-only, silent copy and Share. Confirm clean/non-link clips stay unchanged, focus/keyboard aren't disrupted by unrelated events, and rapid copies don't duplicate or overwrite the wrong write. Record emulator vs hardware evidence separately.

Local evidence and probes: `/tmp/bugged-clipboard-probe/` (`findings.md`, `no-preview-options.md`, `api36-v4-fallback.log`, `api36-passive.log`, `api36-signals-confirmed.log`, `MiuiClipboardListener.smali`, `PocoClipboardService.java`). Scratch files may not survive reboot. Keep Bugged offline with no `INTERNET` permission, and leave the Play 1.2.0 (5) beta draft unpublished.
