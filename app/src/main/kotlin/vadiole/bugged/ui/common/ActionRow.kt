package vadiole.bugged.ui.common

import android.view.View

fun actionRow(label: View, action: View, fill: Int) = Split(label.context, label, action, label.dp(8)).apply {
    minimumHeight = dp(52)
    background = RoundDrawable(fill, dp(20f))
    setPaddingRelative(dp(16), dp(2), dp(6), dp(2))
}
