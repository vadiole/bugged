package vadiole.bugged.ui.common

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout

enum class Route { Welcome, Home, About, Copy, Open, Fix, Gaps }

abstract class Destination(context: Context) : FrameLayout(context) {
    lateinit var route: Route

    var isLeaving = false

    var isEntering = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (isLeaving) return false
        if (isEntering) return true
        return super.dispatchTouchEvent(ev)
    }

    private var arranged: Boolean? = null

    // https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val short = MeasureSpec.getSize(widthMeasureSpec) >= dp(600) && MeasureSpec.getSize(heightMeasureSpec) < dp(480)
        if (arranged != short) {
            arranged = short
            arrange(short)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    protected open fun arrange(short: Boolean) = Unit

    open fun refresh() = Unit
}

abstract class Screen(context: Context, colors: Colors, title: Int) : Destination(context) {
    init {
        accessibilityPaneTitle = context.getString(title)
        setBackgroundColor(colors.surface)
        isClickable = true
    }
}
