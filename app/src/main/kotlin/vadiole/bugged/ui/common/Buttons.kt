package vadiole.bugged.ui.common

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import kotlin.math.max

// https://m3.material.io/components/buttons/specs
class ActionButton(context: Context, private val colors: Colors, kind: Kind, large: Boolean, label: Int) : Button(context, null, 0) {
    enum class Kind { Filled, Text }

    private val shape = RoundDrawable(smooth = true)
    private val rest = dp(if (large) 28f else 20f)
    private val squeezed = dp(if (large) 12f else 8f)
    private val morph = Motion.effectsDefault.animator(0.5f, rest) {
        shape.radius = it
        invalidateOutline()
    }
    private var ready = false
    private var container = Color.TRANSPARENT
    private var content = Color.TRANSPARENT

    init {
        ready = true
        val height = if (large) 56 else 40
        val side = dp(if (large) 24 else 16)
        style(if (large) Type.titleMedium else if (kind == Kind.Text) Type.labelLarge.emphasized() else Type.labelLarge)
        setText(label)
        isAllCaps = false
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        stateListAnimator = null
        minHeight = dp(max(height, TARGET))
        minimumHeight = minHeight
        minWidth = dp(TARGET)
        minimumWidth = minWidth
        setPadding(side, 0, side, 0)
        shape.radius = rest
        shape.insetY = dp((max(height, TARGET) - height) / 2)
        clipToOutline = true
        when (kind) {
            Kind.Filled -> tint(colors.primary, colors.onPrimary)
            Kind.Text -> tint(Color.TRANSPARENT, colors.primary)
        }
    }

    fun tint(container: Int, content: Int) {
        this.container = container
        this.content = content
        background = LayerDrawable(arrayOf(shape, ripple(content, null, ColorDrawable(Color.WHITE))))
        paint()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        if (ready) paint()
    }

    private fun paint() {
        val ink = colors.onSurface and 0xFFFFFF
        setTextColor(if (isEnabled) content else ink or (0x61 shl 24))
        shape.color = if (isEnabled || Color.alpha(container) == 0) container else ink or (0x1A shl 24)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (!ready) return
        morph.animateTo(if (isPressed) squeezed else rest)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        morph.snapTo(rest)
        shape.radius = rest
        invalidateOutline()
    }

    private companion object {
        const val TARGET = 48
    }
}

// https://m3.material.io/components/icon-buttons/specs
class IconButton(context: Context, colors: Colors, icon: Int, label: Int, val filled: Boolean = false) : ImageButton(context, null, 0) {
    private val shape = RoundDrawable(smooth = true)
    private val rest = dp(20f)
    private val squeezed = dp(8f)
    private val morph = Motion.effectsDefault.animator(0.5f, rest) {
        shape.radius = it
        invalidateOutline()
    }
    private var ready = false

    init {
        ready = true
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(colors.onSurfaceVariant)
        scaleType = ScaleType.CENTER
        contentDescription = context.getString(label)
        tooltipText = contentDescription
        shape.radius = rest
        shape.insetX = dp(4)
        shape.insetY = dp(4)
        shape.color = if (filled) colors.surfaceContainerHighest else Color.TRANSPARENT
        clipToOutline = true
        background = LayerDrawable(arrayOf(shape, ripple(colors.onSurfaceVariant, null, ColorDrawable(Color.WHITE))))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(dp(48), dp(48))
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (!ready) return
        morph.animateTo(if (isPressed) squeezed else rest)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        morph.snapTo(rest)
        shape.radius = rest
    }
}
