package vadiole.bugged

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.textclassifier.TextClassifier
import android.widget.Toast
import vadiole.bugged.cleaner.Browsers
import vadiole.bugged.cleaner.Cleaner
import vadiole.bugged.cleaner.CopyWords
import vadiole.bugged.cleaner.Setup
import vadiole.bugged.cleaner.Watchdog
import java.io.InputStreamReader

class App : Application() {
    @Volatile
    private var cleanerOrNull: Cleaner? = null

    @Volatile
    private var wordsOrNull: CopyWords? = null

    @Volatile
    private var browsersOrNull: Browsers? = null

    @Volatile
    private var setupOrNull: Setup? = null

    @Volatile
    private var watchdogOrNull: Watchdog? = null

    val cleaner: Cleaner
        get() = cleanerOrNull ?: synchronized(this) {
            cleanerOrNull ?: Cleaner(asset("rules.txt"), asset("redirects.txt")).also { cleanerOrNull = it }
        }

    val words: CopyWords
        get() = wordsOrNull ?: synchronized(this) {
            wordsOrNull ?: CopyWords(asset("copy-words.txt")).also { wordsOrNull = it }
        }

    val browsers: Browsers
        get() = browsersOrNull ?: synchronized(this) {
            browsersOrNull ?: Browsers(this).also { browsersOrNull = it }
        }

    val setup: Setup
        get() = setupOrNull ?: synchronized(this) {
            setupOrNull ?: Setup(this).also { setupOrNull = it }
        }

    val watchdog: Watchdog
        get() = watchdogOrNull ?: synchronized(this) {
            watchdogOrNull ?: Watchdog(this).also { watchdogOrNull = it }
        }

    var shown = false

    private class Copy(val dirty: String, val clean: String, val at: Long)

    @Volatile
    private var copy: Copy? = null

    private var lastCleaned = 0
    private var lastCleanedAt = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    fun starting() = (SETTLE - (SystemClock.uptimeMillis() - Process.getStartUptimeMillis())).coerceAtLeast(0L)

    fun copyRunning() = ClipboardService.instance != null || starting() > 0L

    fun judge(): Boolean {
        if (ClipboardService.instance != null) return false
        watchdog.missing(setup.copyOn())
        return true
    }

    fun watch() {
        Handler(Looper.getMainLooper()).postDelayed({
            if (judge() && watchdog.untold && !shown) {
                watchdog.told()
                Toast.makeText(this, R.string.copy_stopped_toast, Toast.LENGTH_LONG).show()
            }
        }, starting())
    }

    fun warm() {
        cleaner
        words
        setup
    }

    fun cleanClipboard(): String? {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val description = clipboard.primaryClipDescription ?: return null
        if (!mayHoldLink(description)) return null
        val stamp = description.timestamp
        val item = clipboard.primaryClip?.takeIf { it.itemCount == 1 }?.getItemAt(0) ?: return null
        val text = item.text?.toString() ?: return null
        val html = item.htmlText
        val result = cleaner.cleanLinks(text)
        val cleaned = result.text
        val cleanedHtml = html?.let(cleaner::cleanHtml)
        if (cleaned == text && cleanedHtml == html) return null
        val label = getString(R.string.clip_label)
        val clip = if (cleanedHtml == null) {
            ClipData.newPlainText(label, cleaned)
        } else {
            ClipData.newHtmlText(label, cleaned, cleanedHtml)
        }
        description.extras?.let { clip.description.extras = it }
        if (clipboard.primaryClipDescription?.timestamp != stamp) return null
        clipboard.setPrimaryClip(clip)
        cleaned(text, cleaned)
        count(cleaned, result.links)
        return cleaned
    }

    fun cleaned(dirty: String, clean: String) {
        copy = Copy(dirty, clean, SystemClock.elapsedRealtime())
    }

    fun original(clean: String): String? {
        val last = copy ?: return null
        if (SystemClock.elapsedRealtime() - last.at > KEEP_ORIGINAL) {
            copy = null
            return null
        }
        return if (last.clean.trim() == clean) last.dirty.trim() else null
    }

    fun writeClipboard(text: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.clip_label), text))
        count(text, 1)
    }

    private fun count(cleaned: String, links: Int) {
        val now = SystemClock.elapsedRealtime()
        val mark = cleaned.hashCode()
        if (mark == lastCleaned && now - lastCleanedAt < SAME_COPY) return
        lastCleaned = mark
        lastCleanedAt = now
        setup.count(links.coerceAtLeast(1))
    }

    private fun mayHoldLink(description: ClipDescription): Boolean {
        if (!description.hasMimeType("text/*")) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        if (description.classificationStatus != ClipDescription.CLASSIFICATION_COMPLETE) return true
        return description.getConfidenceScore(TextClassifier.TYPE_URL) > 0f
    }

    private fun asset(name: String): String {
        val reader = InputStreamReader(assets.open(name), "UTF-8")
        try {
            return reader.readText()
        } finally {
            reader.close()
        }
    }

    companion object {
        private const val SAME_COPY = 5000L
        private const val KEEP_ORIGINAL = 10 * 60 * 1000L
        private const val SETTLE = 2000L

        lateinit var instance: App
            private set
    }
}
