# Clipboard tests

Regression tests for copy cleaning on a device or emulator. Each case copies a link the way a real app would, waits, reads the clipboard back and checks what `ClipboardService` did.

## Run

```
tools/clipboard-tests/run.sh --serial emulator-5554
tools/clipboard-tests/run.sh --bare button toast_copied
tools/clipboard-tests/run.sh --preview --repeat 5 rapid
tools/clipboard-tests/run.sh --build
```

- `--bare` runs only bare mode, a phone that never shows the clipboard preview (`settings put global bugged_bare 1`, debug build only). `--preview` runs only preview mode, a normal phone. With neither flag, both modes run.
- `--apk <file>` installs that Bugged debug APK. Without it, the newest APK in `app/build/outputs/apk/debug/` is used. `--build` runs `assembleDebug` first and writes its log to `/tmp/gradle-clipboard-tests.log`.
- `--repeat <n>` runs each case n times, for timing-dependent cases.
- Case names after the flags pick cases. Without names, all cases run.

The script builds the probe app with `build.sh` when its sources change and reinstalls an APK only when its hash changes. It prints one PASS, FAIL or SKIP line per case, then a summary, and exits with 1 when a case fails. Each case's logcat (`ClipProbe`, `Bugged`, `ClipDriver`) goes to `/tmp/bugged-clipboard-tests/<serial>-<time>/<mode>-<case>-<round>.log`.

A full run on both modes takes 8 to 12 minutes. When it ends, the runner puts back the accessibility services, `bugged_bare` and the keyboard it found.

## How a case runs

1. Reset. Go home, dismiss a leftover clipboard preview, turn Bugged's service off, `pm clear` it, set or delete `bugged_bare`, and in preview mode write `previews=true` to its `setup` preferences, as on a phone that has already shown a preview. Then turn the service on and wait until it binds. Every case starts from a fresh service and process, so one case's state can't leak into the next.
2. Copy. The runner starts the probe activity with intent extras. The probe copies a link with a fresh number in it, so no keyboard's clipboard history has seen it before (SwiftKey shows no chip for a link already in its history).
3. Check. A few seconds later the probe, now focused, reads the clipboard, writes it to its files directory and logs `DONE`. The runner fetches the text with `run-as` and compares it with the expected text.

The side effects checked:
- `reads`: focus-taking clipboard reads, counted from `read cleaned=` lines in the `Bugged` log. Each one makes Android show "pasted from your clipboard".
- `writes`: Bugged's writes, counted from `read cleaned=true` plus clipboard changes labeled "Clean link" that the probe saw (deduplicated by clip timestamp). A write made while Bugged's overlay has focus is counted only through the log line, since the probe gets no callback when it has no focus.
- `ime`: the keyboard is still shown when the probe reads the clipboard back.

The probe (`probe/`) has two parts:
- `Probe`, an activity with a "Copy link" button and a text field. It copies silently or by `performClick()` on the button, which sends the same `TYPE_VIEW_CLICKED` a finger tap would. It can also show a toast, copy a second link after a delay, open the share sheet, or show the keyboard before or after the copy.
- `Driver`, an accessibility service controlled by broadcasts. It taps the share sheet's Copy button by view id and dismisses the clipboard preview. It replaces `uiautomator dump` and screen coordinates, since a dump suspends Bugged's service while it runs.

## Cases

Bare mode expects cleaning only where Bugged has a signal besides the preview. Preview mode expects the preview to do the work.

| Case | What the probe does | Bare | Preview |
|---|---|---|---|
| `silent` | copies a dirty link, no other signal | stays dirty, 0 reads | clean, 0 reads |
| `button` | taps "Copy link", which copies | clean, 1 read | clean, 0 reads |
| `toast_copied` | copies, then toasts "Copied to clipboard" | clean, 1 read | clean, 0 reads |
| `toast_link` | copies, then toasts "Link copied" | clean, 1 read | clean, 0 reads |
| `toast_copying` | copies, then toasts "Copying files…" | stays dirty, 0 reads | clean, 0 reads |
| `toast_copyright` | copies, then toasts "Copyright notice" | stays dirty, 0 reads | clean, 0 reads |
| `clean_link` | copies a link with no trackers (via the button in bare mode) | unchanged, no write | unchanged, 0 reads |
| `plain_text` | copies a sentence without a link (via the button in bare mode) | unchanged, no write | unchanged, 0 reads |
| `sentence` | copies a sentence with a dirty link in it (via the button in bare mode) | link cleaned, 1 read | link cleaned, 1 read |
| `rapid` | copies link A, then link B 400 ms later (via the button in bare mode) | clean B, at most 2 reads and 2 writes | clean B |
| `share` | opens the share sheet with a dirty link, Driver taps Copy | clean from the sheet's text, 0 reads | clean, at most 1 read |
| `gboard_open` | Gboard shown, then copies | clean from the chip, 0 reads, keyboard stays | clean, at most 1 read, keyboard stays |
| `gboard_after` | copies, Gboard opens 1 s later | clean from the chip, 0 reads, keyboard stays | clean, 0 reads, keyboard stays |
| `gboard_open_long` | as `gboard_open` with a 750-character link | clean, at most 1 read, keyboard stays | clean, 1 read, keyboard stays |
| `gboard_after_long` | as `gboard_after` with a 750-character link | clean, at most 1 read, keyboard stays | clean, 1 read, keyboard stays |
| `swiftkey_open`, `swiftkey_after` | as the Gboard cases, with SwiftKey; SKIP when it isn't installed | same as Gboard | same as Gboard |
| `plain_after` | silent copy, then the keyboard, with HeliBoard, which has no clipboard chip; SKIP when it isn't installed | clean, 1 read from the text field getting focus, keyboard stays | clean, 0 reads |
| `gboard_open_twice` | keyboard shown, a dirty link, a second dirty link 3 s later | second link clean, 0 reads | second link clean, at most 2 reads |
| `tap_after_long` | 750-character link, then a real tap on the text field (`OPEN` seconds after the start, 2 by default) | clean, keyboard opens | clean, 1 read, keyboard opens |
| `first_preview` | preview mode only, without `previews=true` stored: copies and toasts | | clean, 0 reads; the toast adds no read before the first preview arrives |

Two preview-mode expectations allow one read. With the keyboard shown, Android 14 and newer show a small preview with no text, so Bugged has to read the clipboard once in `gboard_open`; Android 13 shows the text and needs no read. After the share sheet's Copy, the preview sometimes doesn't appear, and Bugged falls back to a read one second after the Copy tap. The long keyboard cases always need one read, because the preview cuts text at 500 characters.

## Emulator-only assumptions

- Bare mode stands in for a phone that never shows the preview. The probe sets `com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY` on its copies, which SystemUI honors only on emulators, so no preview covers the keyboard or the screen. The share sheet's own copy and Bugged's writes still show a preview, which Bugged ignores in bare mode.
- The expectations assume API 33 or newer, where the preview exists. On older versions the runner warns and the preview-mode results mean nothing.
- The runner owns the device while it runs, so don't touch it during a run.
- Results depend on the host's load. Bugged's delays (150 ms after a Copy tap, 500 ms after a toast, 700 ms echo guard) are short. At a load average of 45 on 8 cores, events arrived seconds late and half the cases failed. Run one emulator at a time; the runner warns when the load is above the core count.
- The runner changes `enabled_accessibility_services`, `bugged_bare`, the default keyboard, `screen_off_timeout` and `svc power stayon`. It also turns off `stylus_handwriting_enabled`: the emulator reports a stylus, and Gboard 17 (API 37 image) then shows a "Try out your stylus" tutorial in place of the keyboard, so no chip appears. It wipes Bugged's data on every case.
- The probe targets API 32 and needs API 30+. It is signed with `~/.android/debug.keystore`.

## Not covered

- A real tap on a text selection's "Copy" (the write-ahead path in `cleanSelection`). The floating toolbar can't be opened and tapped without coordinates.
- Copies inside other real apps (Chrome, Telegram): their labels, toasts and view ids vary by version and are covered only through the probe's imitation.
- Real HyperOS or One UI SystemUI. Bare mode imitates them; it can't show how a vendor overlay behaves.

## Known limits of the suite

- The runner turns off Android's "pasted from your clipboard" toast (`clipboard_show_access_notifications`) while it runs and puts the setting back at the end. With it on, the probe's own read-back raises that toast, Bugged's paste check reacts to it, and cases that expect a dirty clipboard get cleaned at random. So the paste check itself is not covered.
- `gboard_after_long` and `tap_after_long` fail in preview mode in some runs with "keyboard hidden". The focus read is over 500 ms or more before the keyboard is asked for, and Android's log shows the request failing at `PHASE_CLIENT_VIEW_SERVED`: the app's field is not yet reconnected to the keyboard after the window got focus back. Not measured on a real device.
- `rapid` copies the second link 400 ms after the first in bare mode and 1500 ms in preview mode. In preview mode a faster second copy loses on emulators: the preview for the first link arrives after the second copy, and Bugged writes the first link's clean version over it. Not seen on a real device, where the preview arrives sooner.
