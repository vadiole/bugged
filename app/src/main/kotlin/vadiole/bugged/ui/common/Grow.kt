package vadiole.bugged.ui.common

import android.content.Context
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

class Grow(context: Context, private val child: View, private val gap: Int = 0, private val follow: Boolean = true) : ViewGroup(context) {
    var onProgress: (Float) -> Unit = {}

    var open = true
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    private var shown = -1f
    private val spring = Motion.size.animator(if (follow) 1f else 0.001f) {
        shown = it
        requestLayout()
    }

    init {
        addView(child)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        child.measure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val full = (gap + child.measuredHeight).toFloat()
        val goal = if (open) (if (follow) full else 1f) else 0f
        if (shown < 0f || !isAttachedToWindow || !animatorsEnabled) {
            spring.snapTo(goal)
            shown = goal
        } else if (spring.target != goal) {
            spring.animateTo(goal)
        }
        val progress = if (follow) (if (full > 0f) shown / full else 0f) else shown
        onProgress(progress.coerceIn(0f, 1f))
        val height = if (follow) shown else full * shown.coerceAtLeast(0f)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height.roundToInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        child.layout(0, gap, child.measuredWidth, gap + child.measuredHeight)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        shown = -1f
        spring.cancel()
    }
}
