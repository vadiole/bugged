package vadiole.bugged.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import vadiole.bugged.BuildConfig
import vadiole.bugged.R
import vadiole.bugged.ui.common.AppIcon
import vadiole.bugged.ui.common.Column
import vadiole.bugged.ui.common.Host
import vadiole.bugged.ui.common.IconButton
import vadiole.bugged.ui.common.ListGroup
import vadiole.bugged.ui.common.Screen
import vadiole.bugged.ui.common.Scroller
import vadiole.bugged.ui.common.TopBar
import vadiole.bugged.ui.common.Type
import vadiole.bugged.ui.common.deviceInfo
import vadiole.bugged.ui.common.dp
import vadiole.bugged.ui.common.email
import vadiole.bugged.ui.common.linear
import vadiole.bugged.ui.common.onSystemBars
import vadiole.bugged.ui.common.setTextWithLink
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
        column.addView(View(context), linear(height = 0, weight = 1f))
        val footer = text(context, Type.bodyMedium, colors.onSurfaceVariant).apply {
            gravity = Gravity.CENTER
            textAlignment = TEXT_ALIGNMENT_CENTER
            val source = context.getString(R.string.about_footer, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, "%1\$s")
            setTextWithLink(source, context.getString(R.string.about_handle), "", colors.primary) { host.visit(AUTHOR_URL) }
        }
        column.addView(footer, linear(start = dp(32), end = dp(32), top = dp(24), bottom = dp(24)))
        val scroll = Scroller(context, column)
        scroll.isFillViewport = true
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
