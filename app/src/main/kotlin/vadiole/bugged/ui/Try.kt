package vadiole.bugged.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import vadiole.bugged.App
import vadiole.bugged.R
import vadiole.bugged.ui.common.ActionButton
import vadiole.bugged.ui.common.Colors
import vadiole.bugged.ui.common.Grow
import vadiole.bugged.ui.common.LinkText
import vadiole.bugged.ui.common.Motion
import vadiole.bugged.ui.common.RoundDrawable
import vadiole.bugged.ui.common.TouchArea
import vadiole.bugged.ui.common.Type
import vadiole.bugged.ui.common.copy
import vadiole.bugged.ui.common.dp
import vadiole.bugged.ui.common.linear
import vadiole.bugged.ui.common.style
import java.net.URLDecoder

class TryCard(context: Context, private val colors: Colors) : LinearLayout(context) {
    val shape = RoundDrawable(colors.surfaceContainer, dp(28f))
    private val link = Fitted(context, colors)
    private val status = TextView(context)
    private val field = EditText(context, null, 0)
    private val paste = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.try_paste)
    private val clear = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.try_clear)
    private val swap = Motion.effectsDefault.animator(0.01f) { buttons(it) }
    private val result = Grow(context, link, 0)
    private val check = context.getDrawable(R.drawable.ic_check_circle)!!.mutate()
    private val reset = Runnable { status(message) }
    private var cleaned = ""
    private var message = R.string.try_hint

    init {
        orientation = VERTICAL
        isFocusableInTouchMode = true
        setPadding(dp(20), dp(20), dp(20), dp(16))
        link.url()
        link.setTextColor(colors.onSurface)
        link.setPadding(dp(4), 0, dp(4), dp(12))
        link.setOnClickListener { tapped() }
        link.setOnLongClickListener {
            tapped()
            true
        }
        status.style(Type.bodyMedium)
        status.setTextColor(colors.onSurfaceVariant)
        status.gravity = Gravity.CENTER_VERTICAL
        status.compoundDrawablePadding = dp(6)
        status.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        check.setTint(colors.primary)
        check.setBounds(0, 0, dp(18), dp(18))
        paste.setOnClickListener { pasteClip() }
        clear.setOnClickListener { clear() }
        result.open = false
        result.onProgress = { result.visibility = if (it > 0f || result.open) VISIBLE else INVISIBLE }
        addView(result, linear(start = -dp(4), end = -dp(4)))
        val trailing = FrameLayout(context).apply {
            addView(paste, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END))
            addView(clear, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END))
        }
        status.minHeight = dp(48)
        field.url()
        field.setTextColor(colors.onSurface)
        field.setHintTextColor(colors.onSurfaceVariant)
        field.setHint(R.string.try_hint)
        field.background = null
        field.setPadding(0, 0, 0, 0)
        field.minHeight = dp(48)
        field.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        field.isSingleLine = true
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.isFocusableInTouchMode = true
        field.showSoftInputOnFocus = false
        field.imeOptions = EditorInfo.IME_ACTION_DONE
        field.setOnEditorActionListener { _, _, _ ->
            submit()
            true
        }
        val cursor = GradientDrawable()
        cursor.setColor(colors.primary)
        cursor.setSize(dp(2), 0)
        field.textCursorDrawable = cursor
        field.highlightColor = (colors.primary and 0xFFFFFF) or 0x40000000
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (count > 1) post { submit() }
            }

            override fun afterTextChanged(s: Editable) = Unit
        })
        val lead = FrameLayout(context).apply {
            addView(field, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_VERTICAL))
            addView(status, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_VERTICAL))
        }
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(lead, linear(0, WRAP_CONTENT, weight = 1f))
            addView(trailing, linear(WRAP_CONTENT, WRAP_CONTENT, start = dp(8)))
        }
        addView(row, linear())
        val area = TouchArea(this)
        area.add(paste, dp(20), dp(16), dp(20), dp(16))
        area.add(clear, dp(20), dp(16), dp(20), dp(16))
        area.add(field, 0, dp(20), 0, dp(16))
        status(message)
        buttons(0f)
    }

    private fun buttons(progress: Float) {
        paste.alpha = 1f - progress
        clear.alpha = progress
        paste.isClickable = progress < 0.5f
        clear.isClickable = progress >= 0.5f
        paste.visibility = if (progress < 1f) VISIBLE else INVISIBLE
        clear.visibility = if (progress > 0f) VISIBLE else INVISIBLE
    }

    private fun filled(value: Boolean) {
        val target = if (value) 1f else 0f
        if (isAttachedToWindow) swap.animateTo(target) else {
            swap.snapTo(target)
            buttons(target)
        }
    }

    private fun clear() {
        requestFocus()
        message = R.string.try_hint
        result.open = false
        removeCallbacks(reset)
        status(message)
        filled(false)
    }

    fun show(pasted: String) {
        val input = pasted.substring(0, pasted.length.coerceAtMost(LIMIT))
        val app = App.instance
        val dirty = app.lastDirty?.trim()
        val shown = if (dirty != null && input == app.lastClean?.trim() && dirty != input) dirty else input
        cleaned = app.cleaner.cleanText(shown)
        val text = SpannableStringBuilder()
        var head = 0
        val target = target(shown, cleaned)
        if (target != null) {
            val decoded = target.decoded
            text.append(shown, 0, target.start)
            mark(text, 0, text.length)
            head = text.length
            diff(text, decoded, app.cleaner.cleanText(decoded))
            val tail = text.length
            text.append(shown, target.end, shown.length)
            mark(text, tail, text.length)
        } else {
            diff(text, shown, cleaned)
        }
        val hasLink = shown.indexOf("://") > 0
        message = when {
            !hasLink -> R.string.try_no_link
            cleaned == shown -> R.string.try_clean
            else -> 0
        }
        result.open = true
        removeCallbacks(reset)
        status(message)
        link.set(text, head)
        filled(true)
        link.isClickable = hasLink
        link.isLongClickable = hasLink
    }

    private fun diff(text: SpannableStringBuilder, from: String, to: String) {
        if (from == to) {
            text.append(from)
            return
        }
        val a = pieces(from)
        val b = pieces(to)
        var first = 0
        while (first < a.size - 1 && first < b.size - 1 && same(from, a[first], a[first + 1], to, b[first], b[first + 1])) first++
        var lastA = a.size - 1
        var lastB = b.size - 1
        while (lastA > first && lastB > first && same(from, a[lastA - 1], a[lastA], to, b[lastB - 1], b[lastB])) {
            lastA--
            lastB--
        }
        text.append(to, 0, b[first])
        val n = lastA - first
        val m = lastB - first
        if (n.toLong() * m > MAX_CELLS) {
            val start = text.length
            text.append(from, a[first], a[lastA])
            mark(text, start, text.length)
            text.append(to, b[first], b[lastB])
        } else {
            val table = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    table[i][j] = if (same(from, a[first + i], a[first + i + 1], to, b[first + j], b[first + j + 1])) {
                        table[i + 1][j + 1] + 1
                    } else {
                        maxOf(table[i + 1][j], table[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            while (i < n || j < m) {
                val ai = first + i
                val bj = first + j
                if (i < n && j < m && same(from, a[ai], a[ai + 1], to, b[bj], b[bj + 1])) {
                    text.append(to, b[bj], b[bj + 1])
                    i++
                    j++
                } else if (i < n && (j == m || table[i + 1][j] >= table[i][j + 1])) {
                    val start = text.length
                    text.append(from, a[ai], a[ai + 1])
                    mark(text, start, text.length)
                    i++
                } else {
                    text.append(to, b[bj], b[bj + 1])
                    j++
                }
            }
        }
        text.append(to, b[lastB], to.length)
    }

    private fun mark(text: SpannableStringBuilder, start: Int, end: Int) {
        if (start >= end) return
        text.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        text.setSpan(ForegroundColorSpan((colors.onSurfaceVariant and 0xFFFFFF) or DIM), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun target(link: String, clean: String): Target? {
        if (clean == link) return null
        val query = link.indexOf('?')
        if (query < 0) return null
        var start = query + 1
        while (start < link.length) {
            var end = link.indexOf('&', start)
            if (end < 0) end = link.length
            val equals = link.indexOf('=', start)
            if (equals in start until end) {
                val value = link.substring(equals + 1, end)
                val decoded = try {
                    URLDecoder.decode(value, "UTF-8")
                } catch (_: IllegalArgumentException) {
                    value
                }
                if (decoded != value && decoded.indexOf("://") > 0 && App.instance.cleaner.cleanText(decoded) == clean) {
                    return Target(equals + 1, end, decoded)
                }
            }
            start = end + 1
        }
        return null
    }

    fun corners(topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float) {
        shape.corners(topLeft, topRight, bottomRight, bottomLeft)
    }

    private fun submit() {
        val text = field.text.toString().trim()
        if (text.isEmpty()) return
        field.setText("")
        requestFocus()
        show(text)
    }

    private fun status(resource: Int) {
        val empty = !result.open
        field.visibility = if (empty) VISIBLE else GONE
        status.visibility = if (empty) GONE else VISIBLE
        if (empty) {
            field.setHint(if (resource == 0) R.string.try_hint else resource)
            return
        }
        if (resource == 0) status.text = "" else status.setText(resource)
        status.setCompoundDrawablesRelative(null, null, null, null)
    }

    private fun tapped() {
        link.performHapticFeedback(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
        context.copy(cleaned)
        App.instance.cleaned(cleaned, cleaned)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.try_copied, Toast.LENGTH_SHORT).show()
        status.setText(R.string.try_copied)
        status.setCompoundDrawablesRelative(check, null, null, null)
        removeCallbacks(reset)
        postDelayed(reset, COPIED)
    }

    private fun pasteClip() {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
        val pasted = if (clip == null || clip.itemCount == 0) "" else clip.getItemAt(0).coerceToText(context).toString().trim()
        if (pasted.isEmpty()) {
            removeCallbacks(reset)
            status(R.string.try_nothing)
            postDelayed(reset, COPIED)
            return
        }
        show(pasted)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus && field.hasFocus()) requestFocus()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(reset)
        status(message)
    }

    private fun pieces(link: String): ArrayList<Int> {
        val starts = ArrayList<Int>()
        starts.add(0)
        for (at in 1 until link.length) {
            if (SPLIT.indexOf(link[at]) >= 0) starts.add(at)
        }
        starts.add(link.length)
        return starts
    }

    private fun same(a: String, aStart: Int, aEnd: Int, b: String, bStart: Int, bEnd: Int): Boolean {
        if (aEnd - aStart != bEnd - bStart) return false
        val joined = QUERY.indexOf(a[aStart]) >= 0 && QUERY.indexOf(b[bStart]) >= 0
        val from = if (joined) 1 else 0
        for (at in from until aEnd - aStart) {
            if (a[aStart + at] != b[bStart + at]) return false
        }
        return true
    }

    private companion object {
        const val LIMIT = 2000
        const val SPLIT = "/?&#;"
        const val QUERY = "?&"
        const val COPIED = 1500L
        const val MAX_CELLS = 40_000L
        const val DIM = 0x99000000.toInt()
    }
}

private class Target(val start: Int, val end: Int, val decoded: String)

class Fitted(context: Context, colors: Colors) : LinkText(context, colors, R.string.try_copy, R.string.try_copy) {
    private var full: CharSequence = ""
    private var head = 0
    private var fitWidth = -1

    fun set(text: CharSequence, head: Int) {
        full = text
        this.head = head
        fitWidth = -1
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        if (width > 0 && width != fitWidth) {
            fitWidth = width
            text = fit(width)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fits(text: CharSequence, width: Int, lines: Int = MAX_LINES) = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .setIncludePad(false)
        .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
        .build().lineCount <= lines

    private fun fit(width: Int): CharSequence {
        var source = full
        if (head > 0) {
            var first = full.subSequence(0, head)
            if (!fits(first, width, 1)) {
                val middle = head / 2
                var low = 1
                var high = head - 1
                while (low < high) {
                    val mid = (low + high) / 2
                    if (fits(cut(first, middle - mid / 2, middle - mid / 2 + mid), width, 1)) high = mid else low = mid + 1
                }
                first = cut(first, middle - low / 2, middle - low / 2 + low)
            }
            val joined = SpannableStringBuilder()
            append(joined, first, 0, first.length)
            joined.append("\n")
            append(joined, full, head, full.length)
            source = joined
        }
        if (fits(source, width)) return source
        var low = 1
        var high = source.length
        while (low < high) {
            val mid = (low + high) / 2
            if (fits(cut(source, source.length - mid, source.length), width)) high = mid else low = mid + 1
        }
        return cut(source, source.length - low, source.length)
    }

    private fun cut(text: CharSequence, start: Int, end: Int): CharSequence {
        val result = SpannableStringBuilder()
        append(result, text, 0, start)
        result.append("…")
        append(result, text, start - 1, start, result.length - 1)
        append(result, text, end, text.length)
        return result
    }

    private fun append(into: SpannableStringBuilder, text: CharSequence, start: Int, end: Int, at: Int = -1) {
        if (start < 0 || start >= end) return
        val offset = if (at < 0) into.length else at
        if (at < 0) into.append(text.subSequence(start, end).toString())
        if (text !is Spanned) return
        for (span in text.getSpans(start, end, CharacterStyle::class.java)) {
            val from = maxOf(text.getSpanStart(span), start) - start + offset
            val to = if (at < 0) minOf(text.getSpanEnd(span), end) - start + offset else offset + 1
            if (from >= to) continue
            val copy = when (span) {
                is StrikethroughSpan -> StrikethroughSpan()
                is ForegroundColorSpan -> ForegroundColorSpan(span.foregroundColor)
                else -> CharacterStyle.wrap(span)
            }
            into.setSpan(copy, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private companion object {
        const val MAX_LINES = 4
    }
}

fun TextView.url() {
    style(Type.bodyLarge)
    breakStrategy = LineBreaker.BREAK_STRATEGY_SIMPLE
    hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
}
