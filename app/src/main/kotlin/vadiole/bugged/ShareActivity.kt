package vadiole.bugged

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.os.Bundle

class ShareActivity : Activity() {
    private var resumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && !forward()) finish()
    }

    override fun onResume() {
        super.onResume()
        if (resumed) finish() else resumed = true
    }

    // The target's result goes back to the sender as it came, so lint.xml ignores UnsafeIntentLaunch here: https://googlesamples.github.io/android-custom-lint-rules/checks/UnsafeIntentLaunch.md.html
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        setResult(resultCode, data)
        finish()
    }

    private fun forward(): Boolean {
        try {
            val source = intent
            if (source.action != Intent.ACTION_SEND) return false
            val send = Intent(Intent.ACTION_SEND).setType(source.type ?: "text/plain")
            source.extras?.let(send::putExtras)
            val links = clean(send)
            if (source.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                source.clipData?.let { attach(it, send) }
            }
            val chooser = Intent.createChooser(send, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(componentName))
            startActivityForResult(chooser, 0)
            if (links > 0) App.instance.setup.count(links)
            return true
        } catch (_: RuntimeException) {
            return false
        }
    }

    private fun clean(send: Intent): Int {
        val cleaner = App.instance.cleaner
        var links = 0
        val text = send.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (text != null) {
            val result = cleaner.cleanLinks(text)
            links = result.links
            if (result.text != text) {
                send.putExtra(Intent.EXTRA_TEXT, result.text)
                App.instance.cleaned(text, result.text)
            }
        }
        val html = send.getStringExtra(Intent.EXTRA_HTML_TEXT)
        if (html != null) {
            val cleaned = cleaner.cleanHtml(html)
            if (cleaned != html) send.putExtra(Intent.EXTRA_HTML_TEXT, cleaned)
        }
        return links
    }

    private fun attach(clip: ClipData, send: Intent) {
        var attached: ClipData? = null
        for (index in 0 until clip.itemCount) {
            val uri = clip.getItemAt(index).uri ?: continue
            val held = attached
            if (held == null) {
                val text = send.getCharSequenceExtra(Intent.EXTRA_TEXT)
                val html = send.getStringExtra(Intent.EXTRA_HTML_TEXT)
                attached = ClipData(clip.description, ClipData.Item(text, html, null, uri))
            } else {
                held.addItem(ClipData.Item(uri))
            }
        }
        if (attached != null) send.clipData = attached
    }
}
