package vadiole.bugged.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView

open class LinkText(context: Context, colors: Colors, private val tap: Int, private val hold: Int) : TextView(context) {
    private val mask = LineMask()
    private val outset = dp(4f)

    init {
        background = ripple(colors.primary, null, mask)
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                if (isClickable) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, context.getString(tap)))
                if (isLongClickable) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, context.getString(hold)))
            }
        }
    }

    override fun drawableStateChanged() {
        if (isPressed || isFocused) mask.update(this, outset)
        super.drawableStateChanged()
    }

    private class LineMask : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val path = Path()

        fun update(view: TextView, outset: Float) {
            val layout = view.layout ?: return
            path.rewind()
            val x = view.totalPaddingLeft - view.scrollX.toFloat()
            val y = view.totalPaddingTop - view.scrollY.toFloat()
            val text = view.text
            var at = 0
            while (at < text.length) {
                var end = text.length
                if (text is Spanned) {
                    val struck = text.getSpans(at, at + 1, StrikethroughSpan::class.java)
                    if (struck.isNotEmpty()) {
                        at = text.getSpanEnd(struck[0]).coerceAtLeast(at + 1)
                        continue
                    }
                    val next = text.nextSpanTransition(at, text.length, StrikethroughSpan::class.java)
                    if (next < end) end = next
                }
                run(layout, at, end, x, y, outset)
                at = end
            }
            invalidateSelf()
        }

        private fun run(layout: Layout, start: Int, end: Int, x: Float, y: Float, outset: Float) {
            for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end)) {
                val lineStart = layout.getLineStart(line)
                val lineEnd = layout.getLineEnd(line)
                val from = if (start > lineStart) start else lineStart
                val to = if (end < lineEnd) end else lineEnd
                if (from >= to) continue
                val a = layout.getPrimaryHorizontal(from)
                val b = if (to == lineEnd) layout.getLineRight(line) else layout.getPrimaryHorizontal(to)
                path.addRect(
                    x + minOf(a, b) - outset,
                    y + layout.getLineTop(line),
                    x + maxOf(a, b) + outset,
                    y + layout.getLineBottom(line),
                    Path.Direction.CW,
                )
            }
        }

        override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)

        override fun setAlpha(alpha: Int) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
