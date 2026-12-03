package vadiole.bugged.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Insets
import android.os.Build
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.LinearLayout
import vadiole.bugged.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal val animatorDurationScale: Float
    get() = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ValueAnimator.getDurationScale()
        ValueAnimator.areAnimatorsEnabled() -> 1f
        else -> 0f
    }

internal val animatorsEnabled: Boolean
    get() = ValueAnimator.areAnimatorsEnabled()

internal fun Context.dp(value: Float): Float = value * resources.displayMetrics.density

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun View.dp(value: Float): Float = context.dp(value)

internal fun View.dp(value: Int): Int = context.dp(value)

internal fun WindowInsets.bars(): Insets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
} else {
    @Suppress("DEPRECATION")
    systemWindowInsets
}

internal fun View.onBars(apply: (Insets) -> Unit) {
    setOnApplyWindowInsetsListener { _, insets ->
        apply(insets.bars())
        insets
    }
    if (isAttachedToWindow) requestApplyInsets()
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = view.requestApplyInsets()

        override fun onViewDetachedFromWindow(view: View) = Unit
    })
}

@SuppressLint("AppBundleLocaleChanges")
internal fun Context.systemString(resource: Int, vararg arguments: Any): String {
    var context = this
    if (Build.VERSION.SDK_INT >= 33) {
        val configuration = Configuration(resources.configuration)
        configuration.setLocales(getSystemService(LocaleManager::class.java).systemLocales)
        context = createConfigurationContext(configuration)
    }
    return if (arguments.isEmpty()) context.getString(resource) else context.getString(resource, *arguments)
}

internal fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
}

internal fun View.capped(spec: Int, bars: Insets, limit: Int): Int {
    val room = View.MeasureSpec.getSize(spec) - 2 * max(bars.left, bars.right)
    return View.MeasureSpec.makeMeasureSpec(min(room, dp(limit)), View.MeasureSpec.EXACTLY)
}

internal fun linear(
    width: Int = MATCH_PARENT,
    height: Int = WRAP_CONTENT,
    weight: Float = 0f,
    gravity: Int = -1,
    start: Int = 0,
    top: Int = 0,
    end: Int = 0,
    bottom: Int = 0,
) = LinearLayout.LayoutParams(width, height, weight).apply {
    this.gravity = gravity
    marginStart = start
    marginEnd = end
    topMargin = top
    bottomMargin = bottom
}

internal fun lerp(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction
