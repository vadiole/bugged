package vadiole.bugged.ui.common

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import vadiole.bugged.MainActivity
import vadiole.bugged.R

// https://m3.material.io/components/snackbar/specs
class Notice(private val context: Context, private val onGone: () -> Unit) {
    private val colors = Colors.of(context)
    private val handler = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(WindowManager::class.java)
    private val hide = Runnable { leave() }
    private var attached = false
    private var leaving = false
    private var downY = 0f
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val pill = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = ripple(colors.onErrorContainer, RoundDrawable(colors.errorContainer, dp(RADIUS)))
        elevation = dp(ELEVATION)
        minimumHeight = dp(48)
        setPaddingRelative(dp(16), 0, dp(4), 0)
        val label = text(context, Type.bodyMedium, colors.onErrorContainer, R.string.copy_stopped).apply { maxLines = 2 }
        val fix = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.fix)
        fix.tint(0, colors.onErrorContainer)
        fix.setOnClickListener { open() }
        addView(Icon(context, R.drawable.ic_warning, colors.onErrorContainer), linear(dp(20), dp(20), end = dp(12)))
        addView(label, linear(WRAP_CONTENT, WRAP_CONTENT, weight = 1f, top = dp(14), bottom = dp(14)))
        addView(fix, linear(WRAP_CONTENT, WRAP_CONTENT, start = dp(8)))
        setOnClickListener { open() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private val root = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        accessibilityPaneTitle = context.getString(R.string.copy_stopped)
        setPadding(dp(SHADOW), dp(MARGIN), dp(SHADOW), dp(SHADOW))
        pill.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = event.rawY
                MotionEvent.ACTION_MOVE -> if (downY - event.rawY > slop) leave()
            }
            false
        }
        addView(pill, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }

    fun show(): Boolean {
        val params = WindowManager.LayoutParams(
            WRAP_CONTENT,
            WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        try {
            windows.addView(root, params)
        } catch (_: RuntimeException) {
            onGone()
            return false
        }
        attached = true
        pill.alpha = 0f
        pill.translationY = -context.dp(SLIDE)
        pill.animate().alpha(1f).translationY(0f).setDuration(ENTER).setInterpolator(Motion.emphasized).start()
        val controls = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_CONTROLS
        val stay = context.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(STAY, controls)
        handler.postDelayed(hide, stay.toLong())
        return true
    }

    fun dismiss() {
        handler.removeCallbacks(hide)
        pill.animate().cancel()
        if (!attached) return
        attached = false
        try {
            windows.removeViewImmediate(root)
        } catch (_: RuntimeException) {
        }
        onGone()
    }

    private fun leave() {
        if (!attached || leaving) return
        leaving = true
        handler.removeCallbacks(hide)
        pill.animate().alpha(0f).translationY(-context.dp(SLIDE)).setDuration(EXIT).setInterpolator(Motion.emphasized)
            .withEndAction { dismiss() }.start()
    }

    private fun open() {
        if (leaving) return
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_FIX, true)
        try {
            context.startActivity(intent)
        } catch (_: RuntimeException) {
        }
        leave()
    }

    private companion object {
        const val RADIUS = 28f
        const val ELEVATION = 6f
        const val MARGIN = 8
        const val SHADOW = 16
        const val SLIDE = 8f
        const val ENTER = 300L
        const val EXIT = 200L
        const val STAY = 8000
    }
}
