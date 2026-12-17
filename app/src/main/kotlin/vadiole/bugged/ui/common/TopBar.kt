package vadiole.bugged.ui.common

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

// https://m3.material.io/components/app-bars/specs
class TopBar(context: Context, private val colors: Colors, title: Int, navigation: IconButton? = null, action: IconButton? = null) :
    LinearLayout(context) {
    private val fill = ColorDrawable(colors.surface)
    private var lifted = false
    private val lift = Motion.effectsDefault.animator(0.01f) { fill.color = mixColor(colors.surface, colors.surfaceContainer, it) }
    private val heading = text(context, Type.titleLarge.emphasized(), colors.onSurface, title)
    private val caption = text(context, Type.bodyMedium, colors.onSurfaceVariant)

    var title: CharSequence
        get() = heading.text
        set(value) {
            heading.text = value
        }

    var subtitle: CharSequence?
        get() = caption.text
        set(value) {
            caption.text = value
            caption.visibility = if (value.isNullOrEmpty()) GONE else VISIBLE
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.TOP
        background = fill
        if (navigation != null) addView(navigation, linear(WRAP_CONTENT, WRAP_CONTENT, start = dp(if (navigation.filled) 20 else 4), top = dp(BUTTON_TOP)))
        heading.apply {
            isAccessibilityHeading = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        caption.maxLines = 2
        caption.ellipsize = TextUtils.TruncateAt.END
        caption.visibility = GONE
        val titles = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(heading, linear())
            addView(caption, linear())
        }
        addView(titles, linear(0, WRAP_CONTENT, weight = 1f, start = if (navigation?.filled == false) 0 else dp(16), end = dp(16), top = dp(TITLE_TOP), bottom = dp(8)))
        if (action != null) {
            addView(action, linear(WRAP_CONTENT, WRAP_CONTENT, end = dp(4), top = dp(BUTTON_TOP)))
            TouchArea(this).add(action, dp(12), dp(FILL), dp(4), dp(FILL))
        }
        onSystemBars { bars ->
            setPadding(bars.left, bars.top, bars.right, 0)
            minimumHeight = dp(HEIGHT) + bars.top
        }
        minimumHeight = dp(HEIGHT)
    }

    fun lift(value: Boolean) {
        if (lifted == value) return
        lifted = value
        tint(isLaidOut)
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
    }

    private companion object {
        const val HEIGHT = 64
        const val BUTTON_TOP = 8
        const val TITLE_TOP = 18
        const val FILL = 200
    }
}
