package vadiole.bugged.ui.common

import android.content.Context
import android.graphics.Insets
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import vadiole.bugged.R

class Column(context: Context) : LinearLayout(context) {
    var limit = MAX_WIDTH
        set(value) {
            field = value
            requestLayout()
        }

    private var bars = Insets.NONE

    init {
        orientation = VERTICAL
        onSystemBars {
            bars = it
            requestLayout()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(capped(widthMeasureSpec, bars, limit), heightMeasureSpec)
    }

    companion object {
        const val MAX_WIDTH = 560
        const val WIDE_WIDTH = 840
    }
}

class Row(context: Context) : LinearLayout(context) {
    init {
        isBaselineAligned = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val height = MeasureSpec.makeMeasureSpec(measuredHeight - paddingTop - paddingBottom, MeasureSpec.EXACTLY)
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            child.measure(MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY), height)
        }
    }
}

class Scroller(context: Context, child: View) : ScrollView(context) {
    init {
        id = R.id.scroll
        isVerticalScrollBarEnabled = false
        isFocusable = false
        clipToPadding = false
        addView(child, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
    }

    override fun shouldDelayChildPressedState() = false
}

class Split(context: Context, private val lead: View, private val trail: View, private val gap: Int) : android.view.ViewGroup(context) {
    private var stacked = false

    init {
        addView(lead)
        addView(trail)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val inner = width - paddingLeft - paddingRight
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val most = MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST)
        val shown = trail.visibility != GONE
        if (shown) trail.measure(most, free)
        val trailWidth = if (shown) trail.measuredWidth + gap else 0
        lead.measure(free, free)
        stacked = shown && lead.measuredWidth + trailWidth > inner && trail.measuredWidth > inner / 2
        val room = if (stacked) inner else (inner - trailWidth).coerceAtLeast(0)
        lead.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST), free)
        val content = when {
            !shown -> lead.measuredHeight
            stacked -> lead.measuredHeight + gap + trail.measuredHeight
            else -> maxOf(lead.measuredHeight, trail.measuredHeight)
        }
        setMeasuredDimension(width, maxOf(content + paddingTop + paddingBottom, suggestedMinimumHeight))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val left = paddingLeft
        val right = r - l - paddingRight
        val top = paddingTop
        val bottom = b - t - paddingBottom
        if (stacked) {
            val start = top + (bottom - top - lead.measuredHeight - gap - trail.measuredHeight) / 2
            place(lead, if (rtl) right - lead.measuredWidth else left, start)
            place(trail, if (rtl) left else right - trail.measuredWidth, start + lead.measuredHeight + gap)
        } else {
            place(lead, if (rtl) right - lead.measuredWidth else left, top + (bottom - top - lead.measuredHeight) / 2)
            if (trail.visibility != GONE) {
                place(trail, if (rtl) left else right - trail.measuredWidth, top + (bottom - top - trail.measuredHeight) / 2)
            }
        }
    }

    private fun place(view: View, x: Int, y: Int) = view.layout(x, y, x + view.measuredWidth, y + view.measuredHeight)
}

class Reveal(context: Context, private val child: View, private val gap: Int) : android.view.ViewGroup(context) {
    private var shown = false
    private var fraction = 0f
    private val spring = Motion.spatialDefault.animator(0.002f) { place(it) }

    init {
        addView(child)
        child.visibility = INVISIBLE
    }

    fun show(value: Boolean, animate: Boolean) {
        if (shown == value) return
        shown = value
        val target = if (value) 1f else 0f
        if (animate) spring.animateTo(target) else {
            spring.snapTo(target)
            place(target)
        }
    }

    private fun place(value: Float) {
        fraction = value.coerceAtLeast(0f)
        child.alpha = fraction.coerceAtMost(1f)
        child.visibility = if (fraction > 0f) VISIBLE else INVISIBLE
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        child.measure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), ((gap + child.measuredHeight) * fraction).toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        child.layout(0, gap, child.measuredWidth, gap + child.measuredHeight)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        val settled = if (shown) 1f else 0f
        spring.snapTo(settled)
        place(settled)
    }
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
