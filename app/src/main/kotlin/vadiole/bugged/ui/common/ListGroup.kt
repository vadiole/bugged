package vadiole.bugged.ui.common

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import vadiole.bugged.R

// https://m3.material.io/components/lists/specs
class ListGroup(context: Context, private val colors: Colors) : LinearLayout(context) {
    init {
        orientation = VERTICAL
    }

    fun row(title: Int, value: String? = null, action: String? = null, onClick: () -> Unit): View {
        val shape = RoundDrawable(colors.surfaceContainer)
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = ripple(colors.onSurface, shape)
            tag = shape
            accessibilityDelegate = ClickLabel(Button::class.java.name, action)
            setOnClickListener { onClick() }
        }
        row.addView(text(context, Type.bodyLarge, colors.onSurface, title), linear(0, WRAP_CONTENT, weight = 1f, end = dp(16)))
        if (value != null) {
            val trailing: TextView = text(context, Type.labelSmall, colors.onSurfaceVariant)
            trailing.text = value
            row.addView(trailing, linear(WRAP_CONTENT, WRAP_CONTENT))
        } else {
            row.addView(Icon(context, R.drawable.ic_open_in_new, colors.onSurfaceVariant), linear(dp(24), dp(24)))
        }
        addView(row, linear(top = if (childCount == 0) 0 else dp(2)))
        for (index in 0 until childCount) {
            val each = getChildAt(index).tag as RoundDrawable
            each.top = dp(if (index == 0) OUTER else INNER)
            each.bottom = dp(if (index == childCount - 1) OUTER else INNER)
        }
        return row
    }

    private companion object {
        const val OUTER = 16f
        const val INNER = 4f
    }
}
