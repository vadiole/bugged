package vadiole.bugged.ui.common

import android.graphics.Rect
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration

class TouchArea(private val host: View) : TouchDelegate(Rect(), host) {
    private class Target(val view: View, val start: Int, val top: Int, val end: Int, val bottom: Int)

    private val targets = ArrayList<Target>()
    private val bounds = Rect()
    private val slop = ViewConfiguration.get(host.context).scaledTouchSlop
    private var active: Target? = null

    init {
        host.touchDelegate = this
    }

    fun add(view: View, start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0) {
        targets.add(Target(view, start, top, end, bottom))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val target = if (action == MotionEvent.ACTION_DOWN) pick(event.x, event.y).also { active = it } else active
        if (target == null) return false
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) active = null
        val view = target.view
        val inside = expanded(target, slop).contains(event.x.toInt(), event.y.toInt())
        locate(view)
        var x = event.x - bounds.left
        var y = event.y - bounds.top
        if (inside) {
            x = x.coerceIn(0f, (view.width - 1).toFloat())
            y = y.coerceIn(0f, (view.height - 1).toFloat())
        }
        val forwarded = MotionEvent.obtain(event)
        forwarded.setLocation(x, y)
        val handled = view.dispatchTouchEvent(forwarded)
        forwarded.recycle()
        return handled
    }

    private fun pick(x: Float, y: Float): Target? {
        var best: Target? = null
        var distance = Float.MAX_VALUE
        for (target in targets) {
            val view = target.view
            if (!view.isShown || !view.isEnabled || !view.isClickable) continue
            locate(view)
            if (bounds.contains(x.toInt(), y.toInt())) return target
            if (!expanded(target, 0).contains(x.toInt(), y.toInt())) continue
            locate(view)
            val dx = maxOf(bounds.left - x, 0f, x - bounds.right)
            val dy = maxOf(bounds.top - y, 0f, y - bounds.bottom)
            val gap = dx * dx + dy * dy
            if (gap < distance) {
                distance = gap
                best = target
            }
        }
        return best
    }

    private fun locate(view: View) {
        view.getDrawingRect(bounds)
        (host as? ViewGroup)?.offsetDescendantRectToMyCoords(view, bounds)
    }

    private fun expanded(target: Target, extra: Int): Rect {
        locate(target.view)
        val rtl = host.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val left = if (rtl) target.end else target.start
        val right = if (rtl) target.start else target.end
        bounds.set(bounds.left - left - extra, bounds.top - target.top - extra, bounds.right + right + extra, bounds.bottom + target.bottom + extra)
        return bounds
    }
}
