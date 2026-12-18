package vadiole.bugged

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Resources
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import vadiole.bugged.cleaner.Setup
import vadiole.bugged.ui.common.Notice

class ClipboardService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val read = Runnable(::takeFocus)
    private val fallback = Runnable(::takeFocus)
    private val release = Runnable(::dropFocus)
    private val unwatch = Runnable { watch(false) }
    private val writeAhead = Runnable(::writeSelection)
    private val readStaying = Runnable(::readIfStaying)
    private val scan = Runnable(::scanKeyboard)
    private val peek = Runnable(::readSheet)
    private val previews = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private val announced = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.UPSIDE_DOWN_CAKE) AccessibilityEvent.TYPE_ANNOUNCEMENT else 0
    private var probe: View? = null
    private var probed = false
    private var preview: String? = null
    private var selection: String? = null
    private var picked: String? = null
    private var hidden: AccessibilityNodeInfo? = null
    private var watching = false
    private var typing = false
    private val bare = BuildConfig.DEBUG && Settings.Global.getInt(App.instance.contentResolver, BARE, 0) == 1
    private var keyboard: CharSequence? = null
    private var chip: String? = null
    private var sheet: CharSequence? = null
    private var shared: String? = null
    private var previewSeen = previews && !bare && App.instance.setup.previews
    private var dirty: String? = null
    private var stamp = 0L
    private var worded = false
    private var shrunkAt = 0L
    private var cause = Setup.PREVIEW
    private var label: CharSequence? = null
    private var pasted: String? = null
    private var wroteAt = 0L
    private var readAt = 0L
    private var notice: Notice? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val handled = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> when {
                event.packageName == SYSTEM_UI -> !bare && onWindowShown(event)
                else -> !previewSeen && event.className?.endsWith(CHOOSER) == true && onSheet(event)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> when {
                event.packageName == SYSTEM_UI -> !bare && onWindowChanged(event)
                typing && event.packageName == keyboard -> scanSoon()
                else -> false
            }
            AccessibilityEvent.TYPE_ANNOUNCEMENT -> event.packageName == SYSTEM_UI && !bare && onAnnounced()
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> onWindows()
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onSheetCopy(event) || isCopyClick(event) && onCopyClick(event)
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> isCopyToast(event) && onCopyToast() || isPasteToast(event) && glance(Setup.PASTE, LATE)
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> !previewSeen && event.packageName != packageName && event.source?.isEditable == true && glance(Setup.FIELD, 0)
            else -> false
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "handled=$handled ${AccessibilityEvent.eventTypeToString(event.eventType)} " +
                "${event.packageName} ${event.className}")
        }
    }

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo.apply { eventTypes = events() }
        Thread {
            App.instance.warm()
            handler.post { if (instance === this) App.instance.watchdog.connected() }
        }.start()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        App.instance.watchdog.released()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        dropFocus()
        notice?.dismiss()
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun onWindowShown(event: AccessibilityEvent): Boolean {
        val root = event.source ?: return false
        return onOverlay(root, root.findAccessibilityNodeInfosByViewId(PREVIEW_TEXT).firstOrNull(), shown = true, echo = false)
    }

    private fun onWindowChanged(event: AccessibilityEvent): Boolean {
        val echo = SystemClock.uptimeMillis() - wroteAt < ECHO
        val source = event.source ?: return false
        val id = source.viewIdResourceName ?: return false
        if (id == PREVIEW_TEXT) return onOverlay(source, source, shown = false, echo)
        if (!id.startsWith(PREVIEW_PREFIX)) return false
        val root = source.window?.root ?: source
        return onOverlay(root, root.findAccessibilityNodeInfosByViewId(PREVIEW_TEXT).firstOrNull(), shown = false, echo)
    }

    private fun onAnnounced(): Boolean {
        val root = windows.firstNotNullOfOrNull { window ->
            window.root?.takeIf { it.packageName == SYSTEM_UI && it.findAccessibilityNodeInfosByViewId(PREVIEW_MINIMIZED).isNotEmpty() }
        }
        if (BuildConfig.DEBUG) Log.d(TAG, "announcement minimized=${root != null}")
        return root != null && onOverlay(root, null, shown = true, echo = SystemClock.uptimeMillis() - wroteAt < ECHO)
    }

    private fun onOverlay(root: AccessibilityNodeInfo, node: AccessibilityNodeInfo?, shown: Boolean, echo: Boolean): Boolean {
        val text = node?.text?.toString()
        if (text == null && root.findAccessibilityNodeInfosByViewId(OVERLAY).isEmpty()) return false
        if (echo && (text == null || text == dirty)) return false
        if (!previewSeen) {
            previewSeen = true
            App.instance.setup.previews = true
        }
        handler.removeCallbacks(fallback)
        val readable = text == null && isReadable(root)
        if (text != null) selection = null
        if (!readable) {
            hidden = null
            handler.removeCallbacks(readStaying)
        }
        val handled = when {
            text == null -> readable && !isShrinking(shown) && SystemClock.uptimeMillis() - maxOf(wroteAt, readAt) > ECHO && readHidden(root, shown)
            text == preview -> false
            else -> onPreview(text)
        }
        if (text != null) worded = true
        watch(true)
        if (BuildConfig.DEBUG) Log.d(TAG, "overlay text=$text handled=$handled")
        return handled
    }

    private fun isShrinking(shown: Boolean): Boolean {
        val now = SystemClock.uptimeMillis()
        if (shown) {
            worded = false
            shrunkAt = 0L
            return false
        }
        if (worded) {
            worded = false
            shrunkAt = now
        }
        return now - shrunkAt < SHRINK
    }

    private fun readHidden(root: AccessibilityNodeInfo, shown: Boolean): Boolean {
        handler.removeCallbacks(readStaying)
        if (shown) return readSoon(0, Setup.PREVIEW)
        hidden = root
        handler.postDelayed(readStaying, LEAVE)
        return true
    }

    private fun readIfStaying() {
        val root = hidden ?: return
        hidden = null
        if (root.refresh() && root.findAccessibilityNodeInfosByViewId(OVERLAY).isNotEmpty() && isReadable(root)) {
            cause = Setup.PREVIEW
            takeFocus()
        }
    }

    private fun isReadable(root: AccessibilityNodeInfo) = root.findAccessibilityNodeInfosByViewId(PREVIEW_IMAGE).isEmpty() &&
        root.findAccessibilityNodeInfosByViewId(PREVIEW_HIDDEN).isEmpty()

    private fun onPreview(text: String): Boolean {
        preview = text
        if (text.length >= PREVIEW_LIMIT) return readSoon(0, Setup.PREVIEW)
        val cleaned = App.instance.cleaner.cleanText(text)
        if (cleaned == text) return false
        if (text.any(Char::isWhitespace)) return readSoon(0, Setup.PREVIEW)
        write(cleaned, Setup.PREVIEW, text)
        return true
    }

    private fun write(cleaned: String, signal: String, source: String?) {
        App.instance.writeClipboard(cleaned)
        wrote(cleaned, signal, source)
    }

    private fun wrote(cleaned: String, signal: String, source: String?) {
        dirty = source
        if (source != null) App.instance.cleaned(source, cleaned)
        preview = cleaned.substring(0, minOf(cleaned.length, PREVIEW_LIMIT))
        wroteAt = SystemClock.uptimeMillis()
        App.instance.setup.caught(signal)
        tell()
    }

    private fun watch(enabled: Boolean) {
        handler.removeCallbacks(unwatch)
        if (enabled) handler.postDelayed(unwatch, WATCH) else preview = null
        if (watching == enabled) return
        watching = enabled
        subscribe()
    }

    private fun subscribe() {
        serviceInfo = serviceInfo.apply {
            eventTypes = if (watching || typing) events() or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else events()
        }
    }

    private fun events() = when {
        previewSeen -> EVENTS or announced or AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
        previews -> EVENTS or announced or AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED or
            AccessibilityEvent.TYPE_VIEW_FOCUSED
        else -> AccessibilityEvent.TYPE_VIEW_CLICKED or AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
    }

    private fun onWindows(): Boolean {
        val window = if (previewSeen) null else windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        val shown = window != null
        if (shown && keyboard == null) keyboard = window?.root?.packageName
        if (typing == shown) return false
        typing = shown
        subscribe()
        if (shown) glance(Setup.FIELD, 0)
        return shown && scanSoon()
    }

    private fun inputMethod(): String? {
        val id = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: return null
        val slash = id.indexOf('/')
        return if (slash < 0) id else id.substring(0, slash)
    }

    private fun hasChips(name: String?) = name != null && (name == GBOARD || name == SWIFTKEY || name == HONEYBOARD || name == App.instance.setup.chips)

    private fun scanSoon(): Boolean {
        handler.removeCallbacks(scan)
        handler.postDelayed(scan, SCAN)
        return true
    }

    private fun scanKeyboard() {
        handler.removeCallbacks(scan)
        if (previewSeen || !typing) return
        if (keyboard == SWIFTKEY) handler.postDelayed(scan, POLL)
        if (SystemClock.uptimeMillis() - wroteAt < ECHO) return
        val root = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.root ?: return
        keyboard = root.packageName
        val node = root.findAccessibilityNodeInfosByText(SCHEME).firstOrNull { isChip(it) } ?: return
        if (!hasChips(keyboard.toString())) App.instance.setup.chips = keyboard.toString()
        val handled = onChip(caption(node).toString())
        if (BuildConfig.DEBUG) Log.d(TAG, "keyboard chip handled=$handled")
    }

    private fun onChip(text: String): Boolean {
        if (text == chip) return false
        chip = text
        if (text.length <= CHIP_LIMIT && App.instance.cleaner.cleanText(text) == text) return false
        return readSoon(0, Setup.CHIP)
    }

    private fun caption(node: AccessibilityNodeInfo): CharSequence? {
        val text = node.text
        return if (text == null || text.isEmpty()) node.contentDescription else text
    }

    private fun isChip(node: AccessibilityNodeInfo): Boolean {
        val text = caption(node)
        if (node.isEditable || text == null || !text.contains(SCHEME)) return false
        val parent = node.parent
        if (!node.isClickable && parent?.isClickable != true) return false
        return findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.text?.contains(text) != true
    }

    private fun onSheet(event: AccessibilityEvent): Boolean {
        sheet = event.packageName
        shared = null
        handler.removeCallbacks(peek)
        handler.postDelayed(peek, SCAN)
        handler.postDelayed(peek, LATE)
        return true
    }

    private fun readSheet() {
        val root = rootInActiveWindow ?: return
        val node = root.findAccessibilityNodeInfosByViewId(SHEET_TEXT).firstOrNull()
            ?: root.findAccessibilityNodeInfosByViewId(sheet.toString() + SHEET_TEXT_OWN).firstOrNull()
        val text = node?.text ?: return
        shared = text.toString()
        if (BuildConfig.DEBUG) Log.d(TAG, "sheet text length=${text.length}")
    }

    private fun onSheetCopy(event: AccessibilityEvent): Boolean {
        val text = shared ?: return false
        if (event.packageName != sheet) return false
        val id = event.source?.viewIdResourceName
        if (if (id == null) !isCopyClick(event) else id != SHEET_COPY_OLD && !id.endsWith(SHEET_COPY)) return false
        shared = null
        handler.removeCallbacks(peek)
        val cleaned = App.instance.cleaner.cleanText(text)
        if (cleaned != text) write(cleaned, Setup.SHEET, text)
        if (BuildConfig.DEBUG) Log.d(TAG, "sheet copy cleaned=${cleaned != text}")
        return true
    }

    private fun isCopyClick(event: AccessibilityEvent): Boolean {
        val copy = getString(android.R.string.copy)
        val words = App.instance.words
        return isCopyLabel(event.contentDescription, copy) || words.isLabel(event.contentDescription) ||
            event.text.any { isCopyLabel(it, copy) || words.isLabel(it) }
    }

    private fun isCopyLabel(label: CharSequence?, copy: String): Boolean {
        if (label == null || label.length > LABEL_LIMIT || !label.startsWith(copy, ignoreCase = true)) return false
        val last = label[label.length - 1]
        if (last == '…' || last == '.') return false
        if (label.length == copy.length) return true
        val next = label[copy.length]
        return next.code >= UNSPACED || !next.isLetter()
    }

    private fun onCopyClick(event: AccessibilityEvent): Boolean {
        val ahead = cleanSelection(event)
        selection = ahead
        handler.removeCallbacks(writeAhead)
        if (ahead != null) handler.postAtTime(writeAhead, event.eventTime + AHEAD)
        cause = Setup.CLICK
        handler.removeCallbacks(fallback)
        handler.postDelayed(
            fallback,
            when {
                previewSeen -> FALLBACK
                ahead != null -> AHEAD + SETTLE
                else -> SETTLE
            },
        )
        return true
    }

    private fun cleanSelection(event: AccessibilityEvent): String? {
        val copy = getString(android.R.string.copy)
        if (event.text.none { copy.contentEquals(it, ignoreCase = true) }) return null
        val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        if (node.windowId == event.windowId) return null
        val text = node.text ?: return null
        val start = minOf(node.textSelectionStart, node.textSelectionEnd)
        val end = maxOf(node.textSelectionStart, node.textSelectionEnd)
        if (start < 0 || start == end || end > text.length) return null
        val selected = text.subSequence(start, end).toString()
        if (selected.length >= PREVIEW_LIMIT || selected.any(Char::isWhitespace)) return null
        picked = selected
        return App.instance.cleaner.cleanText(selected).takeIf { it != selected }
    }

    private fun writeSelection() {
        val cleaned = selection ?: return
        selection = null
        write(cleaned, Setup.CLICK, picked)
        if (BuildConfig.DEBUG) Log.d(TAG, "wrote ahead")
    }

    private fun isCopyToast(event: AccessibilityEvent): Boolean {
        if (event.className?.contains("Toast") != true) return false
        val source = event.packageName
        if (source == SYSTEM || source == packageName) return false
        if (previews) return event.text.any { App.instance.words.isToast(it) }
        val copy = getString(android.R.string.copy).lowercase()
        val stem = copy.substring(0, minOf(copy.length, maxOf(2, minOf(copy.length - 1, 4))))
        return event.text.any {
            val text = it?.toString()?.lowercase()
            text != null && (stem in text || COPY_STEM in text || CLIPBOARD in text)
        }
    }

    private fun onCopyToast(): Boolean {
        if (!previews) return readSoon(0, Setup.TOAST)
        if (watching || selection != null || SystemClock.uptimeMillis() - maxOf(wroteAt, readAt) < ECHO) return false
        cause = Setup.TOAST
        handler.removeCallbacks(fallback)
        handler.postDelayed(fallback, LATE)
        return true
    }

    private fun isPasteToast(event: AccessibilityEvent): Boolean {
        if (previewSeen || event.packageName != SYSTEM || event.className?.contains("Toast") != true) return false
        val mark = pasted ?: pasteMark().also { pasted = it }
        if (mark.isEmpty()) return false
        val own = label ?: applicationInfo.loadLabel(packageManager).also { label = it }
        return event.text.any { it != null && it.contains(mark) && !it.contains(own) }
    }

    @SuppressLint("DiscouragedApi")
    private fun pasteMark(): String {
        val system = Resources.getSystem()
        val id = system.getIdentifier(PASTED, "string", SYSTEM)
        if (id == 0) return ""
        val text = system.getString(id)
        val at = text.indexOf(PLACEHOLDER)
        if (at < 0) return text
        val before = text.substring(0, at).trim()
        val after = text.substring(at + PLACEHOLDER.length).trim()
        return if (after.length >= before.length) after else before
    }

    private fun glance(signal: String, delay: Long): Boolean {
        if (signal == Setup.FIELD && hasChips(inputMethod()) || SystemClock.uptimeMillis() - readAt < COOLDOWN) return false
        if (handler.hasCallbacks(read) || handler.hasCallbacks(fallback)) return false
        return readSoon(delay, signal)
    }

    private fun readSoon(delay: Long, signal: String): Boolean {
        cause = signal
        handler.removeCallbacks(read)
        handler.postDelayed(read, delay)
        return true
    }

    private fun takeFocus() {
        if (probe != null) return
        val view = object : View(this) {
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                if (hasWindowFocus && probe === this && !probed) readClipboard()
            }
        }
        val params = WindowManager.LayoutParams(
            1,
            1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        )
        getSystemService(WindowManager::class.java).addView(view, params)
        if (BuildConfig.DEBUG) Log.d(TAG, "focus take cause=$cause")
        probe = view
        probed = false
        if (getSystemService(ClipboardManager::class.java).hasPrimaryClip()) {
            readClipboard()
        } else {
            handler.postDelayed(release, TIMEOUT)
        }
    }

    private fun readClipboard() {
        probed = true
        readAt = SystemClock.uptimeMillis()
        hidden = null
        handler.removeCallbacks(readStaying)
        var again = false
        try {
            val clipboard = getSystemService(ClipboardManager::class.java)
            val description = clipboard.primaryClipDescription
            val before = description?.timestamp ?: 0L
            if (before != 0L && before == stamp || getString(R.string.clip_label).contentEquals(description?.label)) {
                if (BuildConfig.DEBUG) Log.d(TAG, "read skipped")
            } else {
                val cleaned = App.instance.cleanClipboard()
                val after = clipboard.primaryClipDescription?.timestamp ?: 0L
                again = cleaned == null && after != before
                if (!again) stamp = after
                if (cleaned != null) wrote(cleaned, cause, null)
                if (BuildConfig.DEBUG) Log.d(TAG, "read cleaned=${cleaned != null}")
            }
        } finally {
            handler.removeCallbacks(read)
            handler.removeCallbacks(fallback)
            handler.removeCallbacks(release)
            if (again) readSoon(SETTLE, cause)
            handler.postAtFrontOfQueue(release)
        }
    }

    fun tell() {
        val watchdog = App.instance.watchdog
        if (!watchdog.untold || notice != null) return
        val created = Notice(this) { notice = null }
        notice = created
        if (created.show()) watchdog.told()
    }

    private fun dropFocus() {
        val view = probe ?: return
        probe = null
        getSystemService(WindowManager::class.java).removeView(view)
    }

    companion object {
        var instance: ClipboardService? = null
            private set

        private const val TAG = "Bugged"
        private const val BARE = "bugged_bare"
        private const val SYSTEM = "android"
        private const val SYSTEM_UI = "com.android.systemui"
        private const val PREVIEW_PREFIX = "com.android.systemui:id/clipboard"
        private const val PREVIEW_TEXT = "com.android.systemui:id/text_preview"
        private const val PREVIEW_IMAGE = "com.android.systemui:id/image_preview"
        private const val PREVIEW_HIDDEN = "com.android.systemui:id/hidden_preview"
        private const val PREVIEW_MINIMIZED = "com.android.systemui:id/minimized_preview"
        private const val OVERLAY = "com.android.systemui:id/clipboard_ui"
        private const val COPY_STEM = "cop"
        private const val SCHEME = "://"
        private const val CHOOSER = "ChooserActivity"
        private const val PASTED = "pasted_from_clipboard"
        private const val PLACEHOLDER = "%1\$s"
        private const val GBOARD = "com.google.android.inputmethod.latin"
        private const val SWIFTKEY = "com.touchtype.swiftkey"
        private const val HONEYBOARD = "com.samsung.android.honeyboard"
        private const val SHEET_TEXT = "android:id/content_preview_text"
        private const val SHEET_COPY = ":id/copy"
        private const val SHEET_TEXT_OWN = ":id/content_preview_text"
        private const val SHEET_COPY_OLD = "android:id/chooser_copy_button"
        private const val CLIPBOARD = "clipboard"
        private const val UNSPACED = 0x0530
        private const val PREVIEW_LIMIT = 500
        private const val CHIP_LIMIT = 4000
        private const val LABEL_LIMIT = 24
        private const val WATCH = 10_000L
        private const val EVENTS = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_VIEW_CLICKED
        private const val SETTLE = 150L
        private const val LATE = 500L
        private const val SCAN = 100L
        private const val POLL = 1000L
        private const val COOLDOWN = 2000L
        private const val AHEAD = 150L
        private const val FALLBACK = 1000L
        private const val ECHO = 700L
        private const val LEAVE = 500L
        private const val SHRINK = 1500L
        private const val TIMEOUT = 3000L
    }
}
