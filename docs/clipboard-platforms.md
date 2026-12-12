# Copy cleaning by platform

Bugged cleans a link right after it is copied. Android tells only the focused app that the clipboard changed, so Bugged has to notice the copy some other way, then read the clipboard (which needs window focus) and write the clean link back (which doesn't).

On stock Android 13+ the notice is the system clipboard preview. Many vendor builds don't show it. This page tracks which platforms those are, which signals Bugged uses instead, and how sure we are of each.

Evidence levels used below:
- **bytecode**: read from the firmware's SystemUI.
- **emulator**: run on a stock Android emulator, with the preview suppressed where the platform has none.
- **reports**: user posts, not checked by us.
- **device**: run on the real hardware. Nothing has this level yet.

## Platforms

| Platform | Preview after a copy | Shown instead | Evidence |
|---|---|---|---|
| Pixel, stock Android 13–16 | yes | | emulator |
| Nothing OS 4 (Android 16) | yes | | bytecode |
| HyperOS 1–4 (Android 14–17), global, EEA, China, Indonesia | no | nothing | bytecode, 7 builds |
| MIUI 14 (Android 13) | off by default | nothing | bytecode, 2 builds |
| Samsung One UI 5 | no | "Copied to clipboard" toast, said to come from SystemUI | reports |
| Samsung One UI 6–8 | probably no | same toast | reports, weaker |
| OxygenOS, ColorOS, realme UI, MagicOS, vivo, Motorola, Sony, others | unknown | | |
| Android 12 and lower, every vendor | no (the preview didn't exist) | app toasts are common | emulator |

Xiaomi, Redmi and POCO report `Build.MANUFACTURER == "Xiaomi"`, and `Build.VERSION.INCREMENTAL` starts with `OS` on HyperOS and `V14.` on MIUI 14.

On HyperOS the gate is in `ClipboardListener.onPrimaryClipChanged()`: the preview is shown only when the copying app is `com.android.cts.verifier`. No setting, permission or accessibility exemption changes this, and the clipboard service gives no background access to anyone but the keyboard.

## Signals

Ordered by how much we trust them. "Focus read" means the 1px overlay that takes window focus to read the clipboard. Every focus read first compares the clip's timestamp and label with what was already handled; only a new clip gets its content read, which is what makes Android show "pasted from your clipboard".

| Signal | What it catches | Needs | Cost | Status |
|---|---|---|---|---|
| System preview | every copy | a platform that shows it | none; a focus read only for long or multi-line text | shipped |
| Share sheet Copy, by view id | links copied from the system share sheet | stock `intentresolver` sheet | none: the link is read from the sheet's preview | built; emulator, Android 13 and 16 |
| Keyboard clipboard chip | any copy, at the latest when the keyboard opens before a paste | Gboard or SwiftKey; Samsung Keyboard expected from its code | one focus read: the chip can show only the link out of a longer text, so it is a trigger, never the source | built; emulator |
| Tap on a copy button | copy buttons and the selection toolbar | a label from `copy-words.txt` or in the phone's language | one focus read | shipped for the phone's language; the word table is built |
| "Copied" toast | apps that confirm a copy; One UI's SystemUI toast if the reports hold | a phrase from `copy-words.txt`; many apps stopped toasting on Android 13+ | one focus read | shipped in 1.2.0 (6) for phones without the preview; now on every phone |
| Text field gets focus, or the keyboard appears | any copy, right before a paste | a keyboard without a chip (chip keyboards skip this) | the app underneath loses window focus for 90–150 ms; a selection toolbar hides for about a second; hardware-key input in that window is dropped | built; emulator |
| "Pasted from your clipboard" toast | a paste that happened before we cleaned | Android 13+ | one focus read | built as the miss counter, not as cleaning |

With the keyboard open, Android 14+ shows the preview minimized, with no text, so each copy costs one focus read. On Android 14 up to QPR1 (`UQ1A`, AOSP tags before `AP1A`) the minimized preview is not even drawn: `ClipboardOverlayController.setClipData()` resets the view to alpha 0 and calls `animateIn()` only for the expanded preview. Its window opens on the first copy, but a later copy changes nothing in the view tree, so SystemUI sends no window event, only a "Text copied" announcement with no source. For those copies Bugged, on Android 14 only, takes a SystemUI announcement as the signal when a SystemUI window holds `minimized_preview`. `AP1A` builds and Android 15+ animate the minimized preview in, which sends content changes. Android 15+ ignores the announcement: it would only duplicate those content changes, and an echo of Bugged's own write arriving more than 700 ms late would take focus once more for nothing.

Tried and rejected:
- Replacing a pasted link in the field: it eats the undo step, silently fails in Compose while moving the cursor into the link, and Chrome's address bar reports no text changes.
- Background polling: returns nothing without focus, timestamp included.
- A permanently focused overlay: the app underneath loses the keyboard.
- Log reading and AppOps polling: adb-only permissions.
- Being the keyboard, root.

`copy-words.txt` is generated by `tools/copy-words/sync.py` from Android, Chromium, Signal, Firefox and NewPipe translations: 87 locales, 10.6 KB. On VLC and Thunderbird strings it never saw, it recognises 85% of "copied" toasts and 92% of "Copy" and "Copy link" labels.

## Coverage today

| Platform | Signals that apply | Gaps |
|---|---|---|
| Stock Android 13+ | preview | none known |
| HyperOS, MIUI 14 | copy tap, toast, share sheet, keyboard chip, field focus | a paste chip tapped the instant the keyboard opens; a link SwiftKey already has in its history |
| One UI | same, plus the SystemUI toast if the reports are right | unverified end to end |
| Android 12 and lower | Copy tap, app toast | silent copies |

Keyboard chip limits: SwiftKey shows no chip for text already in its history, and keeps a dirty chip when the clean link is already there. HeliBoard and FlorisBoard show no chip with default settings. FUTO's chip comes from the text field.

## Testing

- `adb shell settings put global bugged_bare 1` makes the debug build ignore the system preview, which is how an emulator stands in for HyperOS.
- `tools/clipboard-tests/run.sh` runs the regression cases on an emulator in both modes: every signal above, with expected clipboard text, focus reads and whether the keyboard stayed open. Run one emulator at a time; under host load events arrive seconds late and cases fail.
- `/tmp/bugged-clipboard-probe/survey/fingerprint.sh <ota-url>` extracts SystemUI from a vendor OTA and prints whether the preview is gated. It lives outside the repo for now.
- Samsung's Remote Test Lab gives free sessions on real Galaxy phones with adb. Xiaomi has no free equivalent; paid device clouds list HyperOS 3 phones.

## Open questions

- Does One UI's "Copied to clipboard" toast reach an accessibility service, and from which package?
- Do the share sheet ids hold on HyperOS's build of `intentresolver`, and on Android 14 and 15?
- Does the field-focus check pause video or games in real apps? Only the focus callback was measured.
- A second copy within a second of the first can lose to the first one's preview on a slow device. Seen on emulators only.
- Which platforms in the "unknown" row show the preview?
