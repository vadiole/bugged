package vadiole.bugged.ui

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.Toast
import vadiole.bugged.R
import vadiole.bugged.ui.common.APP_VERSION
import vadiole.bugged.ui.common.AppIcon
import vadiole.bugged.ui.common.Column
import vadiole.bugged.ui.common.Host
import vadiole.bugged.ui.common.IconButton
import vadiole.bugged.ui.common.ListGroup
import vadiole.bugged.ui.common.Screen
import vadiole.bugged.ui.common.Scroller
import vadiole.bugged.ui.common.TopBar
import vadiole.bugged.ui.common.Type
import vadiole.bugged.ui.common.copy
import vadiole.bugged.ui.common.deviceInfo
import vadiole.bugged.ui.common.dp
import vadiole.bugged.ui.common.email
import vadiole.bugged.ui.common.linear
import vadiole.bugged.ui.common.onSystemBars
import vadiole.bugged.ui.common.text

class AboutScreen(context: Context, private val host: Host) : Screen(context, host.colors, R.string.about) {
    init {
        val colors = host.colors
        val back = IconButton(context, colors, R.drawable.ic_arrow_back, R.string.back, filled = true)
        back.setOnClickListener { host.back() }
        val bar = TopBar(context, colors, R.string.about, navigation = back)
        val column = Column(context)
        column.addView(AppIcon(context), linear(dp(96), dp(96), gravity = Gravity.CENTER_HORIZONTAL, top = dp(8), bottom = dp(28)))
        val app = ListGroup(context, colors)
        app.row(R.string.about_version, value = APP_VERSION, action = context.getString(R.string.about_copy)) {
            context.copy(context.deviceInfo())
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, R.string.about_copied, Toast.LENGTH_SHORT).show()
            }
        }
        app.row(R.string.privacy_policy) { host.visit(PRIVACY_URL) }
        column.addView(app, linear(start = dp(16), end = dp(16)))
        val contact = ListGroup(context, colors)
        contact.row(R.string.about_rate) { host.visit(PLAY_URL) }
        contact.row(R.string.about_feedback) { context.email(R.string.about_feedback_subject, context.deviceInfo()) }
        column.addView(contact, linear(start = dp(16), end = dp(16), top = dp(16)))
        column.addView(
            text(context, Type.bodySmall, colors.onSurfaceVariant, R.string.about_feedback_note),
            linear(start = dp(32), end = dp(32), top = dp(8)),
        )
        val author = ListGroup(context, colors)
        author.row(R.string.about_author) { host.visit(AUTHOR_URL) }
        column.addView(author, linear(start = dp(16), end = dp(16), top = dp(16), bottom = dp(16)))
        val scroll = Scroller(context, column)
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> bar.lift(y > 0) }
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(bar, linear())
        root.addView(scroll, linear(height = 0, weight = 1f))
        addView(root, MATCH_PARENT, MATCH_PARENT)
        scroll.onSystemBars { bars -> scroll.setPadding(0, 0, 0, bars.bottom) }
    }

    private companion object {
        const val PLAY_URL = "https://play.google.com/store/apps/details?id=vadiole.bugged"
        const val PRIVACY_URL = "https://vadiole.me/bugged/privacy-policy"
        const val AUTHOR_URL = "https://vadiole.me"
    }
}
