package vadiole.bugged.ui.common

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import vadiole.bugged.R

// https://m3.material.io/components/lists/specs
class ListGroup(context: Context, private val colors: Colors) : LinearLayout(context) {
    init {
        orientation = VERTICAL
    }

    fun row(title: Int, end: ListRow.End = ListRow.End.None, onClick: () -> Unit): ListRow {
        val row = ListRow(context, colors, context.getString(title), end, onClick)
        addView(row, linear(top = if (childCount == 0) 0 else dp(2)))
        for (index in 0 until childCount) {
            val each = getChildAt(index) as? ListRow ?: continue
            each.shape(dp(if (index == 0) OUTER else INNER), dp(if (index == childCount - 1) OUTER else INNER))
        }
        return row
    }

    private companion object {
        const val OUTER = 16f
        const val INNER = 4f
    }
}

class ListRow(context: Context, colors: Colors, title: CharSequence, end: End, onClick: () -> Unit) : LinearLayout(context) {
    enum class End { None, External }

    private val fill = RoundDrawable(colors.surfaceContainer)
    private var restTop = 0f
    private var restBottom = 0f
    private val morph = Motion.effectsDefault.animator(0.01f) { paintShape(it) }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
        background = ripple(colors.onSurface, fill)
        addView(text(context, Type.bodyLarge, colors.onSurface).apply { text = title }, linear(0, WRAP_CONTENT, weight = 1f))
        if (end == End.External) addView(Icon(context, R.drawable.ic_open_in_new, colors.onSurfaceVariant), linear(dp(20), dp(20), start = dp(12)))
        setOnClickListener { onClick() }
    }

    fun shape(top: Float, bottom: Float) {
        restTop = top
        restBottom = bottom
        paintShape(morph.value)
    }

    private fun paintShape(fraction: Float) {
        val pressed = dp(PRESSED)
        val f = fraction.coerceIn(0f, 1f)
        fill.top = lerp(restTop, pressed, f)
        fill.bottom = lerp(restBottom, pressed, f)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        morph.animateTo(if (isPressed) 1f else 0f)
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        morph.snapTo(0f)
        paintShape(0f)
    }

    private companion object {
        const val PRESSED = 16f
    }
}
