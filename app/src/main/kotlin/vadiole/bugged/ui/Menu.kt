package vadiole.bugged.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.RadioButton
import android.widget.ScrollView
import vadiole.bugged.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// https://github.com/androidx/androidx/blob/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Menu.kt
class Menu(private val anchor: View, private val colors: Colors, title: Int, container: Int) {
    private val context = anchor.context
    private val items = ArrayList<Item>()
    private var picked = false
    private var closing = false

    private fun dp(value: Int) = context.dp(value)

    private fun dp(value: Float) = context.dp(value)

    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        minimumWidth = dp(MIN_WIDTH)
        setPadding(0, dp(GROUP_PADDING), 0, dp(GROUP_PADDING))
        accessibilityPaneTitle = context.getString(title)
    }

    private val card = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        background = RoundDrawable(container, dp(CONTAINER_CORNER))
        elevation = dp(ELEVATION)
        clipToOutline = true
        alpha = 0f
        scaleX = CLOSED
        scaleY = CLOSED
        addView(list, MATCH_PARENT, WRAP_CONTENT)
    }

    private val frame = object : FrameLayout(context) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) performClick()
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            popup.dismiss()
            return true
        }
    }.apply {
        val inset = dp(SHADOW)
        setPadding(inset, inset, inset, inset)
        clipToPadding = false
        addView(card, MATCH_PARENT, MATCH_PARENT)
    }

    private inner class Popup : PopupWindow(frame, WRAP_CONTENT, WRAP_CONTENT, true) {
        override fun dismiss() = close()

        fun finish() = super.dismiss()
    }

    private val popup = Popup().apply {
        animationStyle = 0
        isOutsideTouchable = true
        enterTransition = null
        exitTransition = null
    }

    private val scale = Motion.spatialFast.animator(0.002f, CLOSED) {
        card.scaleX = it
        card.scaleY = it
    }

    private val fade = Motion.effectsFast.animator(0.01f, 0f, { canceled -> if (!canceled && closing) finish() }) { card.alpha = it }

    private val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit

        override fun onViewDetachedFromWindow(view: View) = finish()
    }

    private inner class Item(label: CharSequence, var selected: Boolean, val onClick: () -> Unit) {
        val fill = RoundDrawable(Color.TRANSPARENT)
        val mask = RoundDrawable()
        val ripple = RippleDrawable(ColorStateList.valueOf(layer(content(selected))), fill, mask)
        val check = Icon(context, R.drawable.ic_check, colors.onSurfaceVariant)
        val name = text(context, Type.bodyLarge, colors.onSurface).apply {
            text = label
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ITEM_HEIGHT)
            setPaddingRelative(dp(ITEM_PADDING), 0, dp(ITEM_PADDING), 0)
            background = ripple
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = selected
                }
            }
            setOnClickListener { pick(this@Item) }
            addView(check, linear(0, dp(ICON)))
            addView(name, linear(0, WRAP_CONTENT, weight = 1f))
        }
        var top = 0f
        var bottom = 0f
        val morph = Motion.spatialFast.animator(0.01f, if (selected) 1f else 0f) { morph(it) }
        val tint = Motion.effectsFast.animator(0.01f, if (selected) 1f else 0f) { tint(it) }

        fun morph(fraction: Float) {
            val corner = dp(SELECTED_CORNER)
            fill.top = lerp(top, corner, fraction)
            fill.bottom = lerp(bottom, corner, fraction)
            mask.top = fill.top
            mask.bottom = fill.bottom
            val shown = min(1f, max(0f, fraction))
            val params = check.layoutParams as ViewGroup.MarginLayoutParams
            params.width = (shown * dp(ICON)).roundToInt()
            params.marginEnd = (shown * dp(ICON_SPACING)).roundToInt()
            check.layoutParams = params
        }

        fun tint(fraction: Float) {
            val alpha = (fraction * 255).roundToInt() shl 24
            fill.color = alpha or (colors.secondaryContainer and 0xFFFFFF)
            name.setTextColor(mixColor(colors.onSurface, colors.onSecondaryContainer, fraction))
            check.imageTintList = ColorStateList.valueOf(mixColor(colors.onSurfaceVariant, colors.onSecondaryContainer, fraction))
            check.alpha = fraction
        }

        fun select(value: Boolean) {
            if (selected == value) return
            selected = value
            ripple.setColor(ColorStateList.valueOf(layer(content(value))))
            val target = if (value) 1f else 0f
            morph.animateTo(target)
            tint.animateTo(target)
        }
    }

    private fun content(selected: Boolean) = if (selected) colors.onSecondaryContainer else colors.onSurface

    private fun layer(color: Int) = (color and 0xFFFFFF) or STATE_LAYER

    fun item(label: CharSequence, selected: Boolean, onClick: () -> Unit) {
        val item = Item(label, selected, onClick)
        items.add(item)
        list.addView(item.row, linear(start = dp(ITEM_INSET), end = dp(ITEM_INSET)))
    }

    fun show() {
        val count = items.size
        for (index in 0 until count) {
            val item = items[index]
            item.top = dp(if (index == 0 && count > 1) EDGE_CORNER else INNER_CORNER)
            item.bottom = dp(if (index == count - 1 && count > 1) EDGE_CORNER else INNER_CORNER)
            item.morph(1f)
        }
        val root = anchor.rootView
        val inset = dp(SHADOW)
        val margin = dp(VERTICAL_MARGIN)
        val side = dp(HORIZONTAL_MARGIN)
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(dp(MAX_WIDTH) + 2 * inset, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(root.height - 2 * margin + 2 * inset, View.MeasureSpec.AT_MOST),
        )
        for (item in items) {
            item.morph(if (item.selected) 1f else 0f)
            item.tint(if (item.selected) 1f else 0f)
        }
        val width = frame.measuredWidth - 2 * inset
        val height = frame.measuredHeight - 2 * inset

        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        val left = location[0]
        val top = location[1]
        val right = left + anchor.width
        val bottom = top + anchor.height
        val rtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val x = place(
            if (rtl) left else right - width,
            if (rtl) right - width else left,
            if (left + right < root.width) side else root.width - side - width,
            side,
            root.width - side - width,
        )
        val gap = dp(GAP)
        val y = place(
            bottom + gap,
            top - gap - height,
            if (top + bottom < root.height) margin else root.height - margin - height,
            margin,
            root.height - margin - height,
        )
        card.pivotX = when {
            x >= right -> 0f
            x + width <= left -> width.toFloat()
            else -> (max(left, x) + min(right, x + width)) / 2f - x
        }
        card.pivotY = when {
            y >= bottom -> 0f
            y + height <= top -> height.toFloat()
            else -> (max(top, y) + min(bottom, y + height)) / 2f - y
        }

        popup.width = width + 2 * inset
        popup.height = height + 2 * inset
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x - inset, y - inset)
        anchor.addOnAttachStateChangeListener(detach)
        scale.animateTo(1f)
        fade.animateTo(1f)
    }

    private fun place(first: Int, second: Int, fallback: Int, low: Int, high: Int) = when {
        first in low..high -> first
        second in low..high -> second
        else -> max(low, min(fallback, high))
    }

    private fun pick(item: Item) {
        if (picked || closing) return
        picked = true
        if (item.selected) {
            popup.dismiss()
            return
        }
        for (each in items) each.select(each === item)
        item.onClick()
        card.postDelayed({ popup.dismiss() }, HOLD)
    }

    private fun close() {
        if (closing || !popup.isShowing) return
        closing = true
        scale.animateTo(CLOSED)
        fade.animateTo(0f)
    }

    private fun finish() {
        anchor.removeOnAttachStateChangeListener(detach)
        scale.cancel()
        fade.cancel()
        for (item in items) {
            item.morph.cancel()
            item.tint.cancel()
        }
        if (popup.isShowing) popup.finish()
    }

    private companion object {
        const val MIN_WIDTH = 112
        const val MAX_WIDTH = 280
        const val GROUP_PADDING = 2
        const val ITEM_INSET = 4
        const val ITEM_PADDING = 12
        const val ITEM_HEIGHT = 44
        const val ICON = 20
        const val ICON_SPACING = 8
        const val CONTAINER_CORNER = 16f
        const val EDGE_CORNER = 12f
        const val INNER_CORNER = 4f
        const val SELECTED_CORNER = 12f
        const val ELEVATION = 3f
        const val SHADOW = 12
        const val VERTICAL_MARGIN = 48
        const val HORIZONTAL_MARGIN = 8
        const val GAP = 4
        const val CLOSED = 0.8f
        const val HOLD = 150L
        const val STATE_LAYER = 0x1A000000
    }
}

fun browserMenu(anchor: View, host: Host, container: Int, onPick: () -> Unit) {
    val all = host.browsers.all()
    val selected = host.browsers.selected(all)?.packageName
    val menu = Menu(anchor, host.colors, R.string.browser_title, container)
    for (browser in all) {
        menu.item(browser.label, browser.packageName == selected) {
            host.browsers.select(browser)
            onPick()
        }
    }
    menu.show()
}
