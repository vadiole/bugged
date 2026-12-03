package vadiole.bugged.ui.common

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

// https://m3.material.io/components/app-bars/specs
class TopBar(context: Context, private val colors: Colors, title: Int, navigation: IconButton? = null, action: IconButton? = null, large: Boolean = false) :
    LinearLayout(context) {
    private val fill = ColorDrawable(colors.surface)
    private var lifted = false
    private val lift = Motion.effectsDefault.animator(0.01f) { fill.color = mixColor(colors.surface, colors.surfaceContainer, it) }
    private val heading = text(context, Type.titleLarge.emphasized(), colors.onSurface, title)
    private var collapsed = !large
    private val reveal = Motion.effectsDefault.animator(0.01f) { heading.alpha = it }

    var title: CharSequence
        get() = heading.text
        set(value) {
            heading.text = value
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = fill
        if (navigation != null) addView(navigation, linear(WRAP_CONTENT, WRAP_CONTENT, start = dp(if (navigation.filled) 20 else 4)))
        heading.apply {
            isAccessibilityHeading = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(heading, linear(0, WRAP_CONTENT, weight = 1f, start = if (navigation?.filled == false) 0 else dp(16), end = dp(16)))
        if (action != null) addView(action, linear(WRAP_CONTENT, WRAP_CONTENT, end = dp(4)))
        onSystemBars { bars ->
            setPadding(bars.left, bars.top, bars.right, 0)
            minimumHeight = dp(HEIGHT) + bars.top
        }
        minimumHeight = dp(HEIGHT)
        fade(false)
    }

    fun collapse(value: Boolean) {
        if (collapsed == value) return
        collapsed = value
        fade(isLaidOut)
    }

    fun lift(value: Boolean) {
        if (lifted == value) return
        lifted = value
        tint(isLaidOut)
    }

    private fun fade(animate: Boolean) {
        heading.importantForAccessibility = if (collapsed) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
        val target = if (collapsed) 1f else 0f
        if (animate) reveal.animateTo(target) else {
            reveal.snapTo(target)
            heading.alpha = target
        }
    }

    private fun tint(animate: Boolean) {
        val target = if (lifted) 1f else 0f
        if (animate) lift.animateTo(target) else {
            lift.snapTo(target)
            fill.color = if (lifted) colors.surfaceContainer else colors.surface
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        tint(false)
        fade(false)
    }

    private companion object {
        const val HEIGHT = 64
    }
}
