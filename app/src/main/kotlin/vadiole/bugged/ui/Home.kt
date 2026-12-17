package vadiole.bugged.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import vadiole.bugged.R
import vadiole.bugged.ui.common.ActionButton
import vadiole.bugged.ui.common.Badge
import vadiole.bugged.ui.common.Colors
import vadiole.bugged.ui.common.Column
import vadiole.bugged.ui.common.Grow
import vadiole.bugged.ui.common.Host
import vadiole.bugged.ui.common.IconButton
import vadiole.bugged.ui.common.Motion
import vadiole.bugged.ui.common.Reveal
import vadiole.bugged.ui.common.RoundDrawable
import vadiole.bugged.ui.common.Route
import vadiole.bugged.ui.common.Row
import vadiole.bugged.ui.common.Screen
import vadiole.bugged.ui.common.Scroller
import vadiole.bugged.ui.common.Split
import vadiole.bugged.ui.common.TopBar
import vadiole.bugged.ui.common.Type
import vadiole.bugged.ui.common.actionRow
import vadiole.bugged.ui.common.browserMenu
import vadiole.bugged.ui.common.dp
import vadiole.bugged.ui.common.lerp
import vadiole.bugged.ui.common.linear
import vadiole.bugged.ui.common.mixColor
import vadiole.bugged.ui.common.onSystemBars
import vadiole.bugged.ui.common.text
import vadiole.bugged.ui.common.withBold
import java.text.NumberFormat

class HomeScreen(context: Context, private val host: Host) : Screen(context, host.colors, R.string.app_name) {
    private val colors = host.colors
    private val headline = text(context, Type.displaySmall.emphasized(), colors.onSurface).apply { isAccessibilityHeading = true }
    private val status = text(context, Type.titleMedium, colors.onSurfaceVariant)
    private val bar: TopBar
    private val column = Column(context)
    private val cards = Row(context)
    private val scroll = Scroller(context, column)
    private val trial = TryCard(context, host.colors)
    private val reveal = Grow(context, trial, dp(GAP), follow = false)
    private var wide = false
    private var joined = 0f
    private val outer = dp(28f)
    private val inner = dp(6f)
    private val copy = FeatureCard(
        context,
        colors,
        R.drawable.ic_content_copy,
        R.string.copy_title,
        R.string.copy_description,
        { host.go(Route.Copy) },
        { host.turnOffCopy() },
    )
    private val open = FeatureCard(
        context,
        colors,
        R.drawable.ic_open_in_new,
        R.string.open_title,
        R.string.open_description,
        { host.go(Route.Open) },
        { host.openDefaultApps() },
    )

    init {
        reveal.onProgress = { shape(it) }
        reveal.background = InsetDrawable(trial.shape, 0, dp(GAP), 0, 0)
        val about = IconButton(context, colors, R.drawable.ic_info, R.string.about)
        about.setOnClickListener { host.go(Route.About) }
        bar = TopBar(context, colors, R.string.app_name, action = about, large = true)
        open.onChange = { browserMenu(it, host, mixColor(host.colors.primaryContainer, host.colors.surface, ROW_ALPHA / 255f)) { refresh() } }
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            bar.lift(y > 0)
            bar.collapse(y >= headline.bottom)
        }
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(bar, linear())
        root.addView(scroll, linear(height = 0, weight = 1f))
        addView(root, MATCH_PARENT, MATCH_PARENT)
        scroll.onSystemBars { bars -> scroll.setPadding(0, 0, 0, bars.bottom) }
    }

    override fun arrange(short: Boolean) {
        wide = short
        column.removeAllViews()
        cards.removeAllViews()
        trial.corners(inner, inner, outer, outer)
        column.limit = if (short) Column.WIDE_WIDTH else Column.MAX_WIDTH
        column.addView(headline, linear(start = dp(16), end = dp(16)))
        column.addView(status, linear(start = dp(16), end = dp(16)))
        if (short) {
            cards.addView(copy, linear(0, WRAP_CONTENT, weight = 1f))
            cards.addView(open, linear(0, WRAP_CONTENT, weight = 1f, start = dp(GAP)))
            column.addView(cards, linear(start = dp(16), end = dp(16), top = dp(24)))
        } else {
            column.addView(copy, linear(start = dp(16), end = dp(16), top = dp(24)))
            column.addView(open, linear(start = dp(16), end = dp(16), top = dp(GAP)))
        }
        column.addView(reveal, linear(start = dp(16), end = dp(16), bottom = dp(16)))
        refresh()
        shape(joined)
    }

    private fun shape(progress: Float) {
        joined = progress
        val bottom = lerp(outer, inner, progress)
        if (wide) {
            val rtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            val first = if (rtl) open else copy
            val second = if (rtl) copy else open
            first.corners(outer, inner, inner, bottom)
            second.corners(inner, outer, bottom, inner)
        } else {
            copy.corners(outer, outer, inner, inner)
            open.corners(inner, inner, bottom, bottom)
        }
        trial.alpha = (progress / REVEAL).coerceIn(0f, 1f)
        reveal.visibility = if (progress > 0f || reveal.open) View.VISIBLE else View.INVISIBLE
    }

    override fun refresh() {
        val enabled = host.setup.copyOn()
        val copying = enabled && host.copyRunning()
        val opening = host.setup.openOn()
        val state = when {
            copying && opening -> R.string.home_both
            copying -> R.string.home_copy
            opening -> R.string.home_open
            else -> R.string.home_choose
        }
        val cleaned = host.setup.cleaned
        if (cleaned > 0L && (enabled || opening)) {
            val quantity = cleaned.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            headline.text = resources.getQuantityString(R.plurals.home_cleaned, quantity, NumberFormat.getIntegerInstance().format(cleaned))
            status.setText(state)
            status.visibility = if (copying || opening) View.VISIBLE else View.GONE
        } else {
            headline.setText(state)
            status.visibility = View.GONE
        }
        bar.title = headline.text
        reveal.open = enabled && opening
        copy.bind(enabled, enabled && !copying)
        when {
            host.watchdog.stopped -> copy.alert(R.string.copy_stopped, R.string.fix) { host.go(Route.Fix) }
            enabled && !copying -> copy.alert(R.string.copy_idle, R.string.copy_sheet_action) { host.openAccessibility() }
            enabled && host.setup.gaps() -> copy.alert(R.string.gaps_title, R.string.gaps_why, host.setup.noted) { host.go(Route.Gaps) }
            else -> copy.alert(0, 0) {}
        }
        open.bind(opening)
        val browsers = host.browsers.all()
        val selected = host.browsers.selected(browsers)
        open.browser(selected?.let { context.withBold(R.string.open_browser, it.label) }, browsers.size > 1)
    }
}

class FeatureCard(
    context: Context,
    private val colors: Colors,
    icon: Int,
    title: Int,
    description: Int,
    turnOn: () -> Unit,
    turnOff: () -> Unit,
) : LinearLayout(context) {
    var onChange: (View) -> Unit = {}

    private val shape = RoundDrawable(colors.surfaceContainer, dp(28f))
    private val badge = Badge(context, icon, colors.surfaceContainerHighest, colors.onSurfaceVariant)
    private val heading = text(context, Type.titleLarge.emphasized(), colors.onSurface, title)
    private val detail = text(context, Type.bodyMedium, colors.onSurfaceVariant, description)
    private val state = text(context, Type.labelLarge.emphasized(), colors.onSurfaceVariant)
    private val check = context.getDrawable(R.drawable.ic_check_circle)!!.mutate()
    private val warning = context.getDrawable(R.drawable.ic_warning)!!.mutate()
    private val alertLabel = text(context, Type.bodyMedium, colors.onErrorContainer)
    private val alertAction = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.fix)
    private val rowFill = Color.argb(ROW_ALPHA, Color.red(colors.surface), Color.green(colors.surface), Color.blue(colors.surface))
    private val alertRow = actionRow(alertLabel, alertAction, colors.errorContainer)
    private val alertFill = alertRow.background as RoundDrawable
    private val alert = Reveal(context, alertRow, dp(14))
    private var alertClick: () -> Unit = {}
    private var alertShown = 0
    private var halted = false
    private val on = ActionButton(context, colors, ActionButton.Kind.Filled, false, R.string.turn_on)
    private val off = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.turn_off)
    private val browserLabel = text(context, Type.bodyMedium, colors.onPrimaryContainer)
    private val change = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.change)
    private val browserRow = actionRow(browserLabel, change, rowFill)
    private val browser = Reveal(context, browserRow, dp(14))
    private var active: Boolean? = null
    private var hasBrowser = false
    private var missing = false
    private val fade = Motion.effectsSlow.animator(0.01f) { paint(it) }

    init {
        orientation = VERTICAL
        background = shape
        setPadding(dp(20), dp(20), dp(20), dp(16))
        val name = context.getString(title)
        on.contentDescription = context.getString(R.string.turn_on_feature, name)
        off.contentDescription = context.getString(R.string.turn_off_feature, name)
        change.contentDescription = context.getString(R.string.change_browser)
        heading.isAccessibilityHeading = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) state.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        on.setOnClickListener { turnOn() }
        off.setOnClickListener { turnOff() }
        off.tint(Color.TRANSPARENT, colors.onPrimaryContainer)
        change.tint(Color.TRANSPARENT, colors.onPrimaryContainer)
        change.setOnClickListener { onChange(it) }
        check.setTint(colors.onPrimaryContainer)
        check.setBounds(0, 0, dp(18), dp(18))
        warning.setTint(colors.onPrimaryContainer)
        warning.setBounds(0, 0, dp(18), dp(18))
        alertAction.setOnClickListener { alertClick() }
        alertRow.setPaddingRelative(dp(16), dp(8), dp(6), dp(8))
        alertLabel.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        state.compoundDrawablePadding = dp(6)
        state.gravity = Gravity.CENTER_VERTICAL

        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(badge, linear(dp(48), dp(48), end = dp(14)))
            addView(heading, linear(0, WRAP_CONTENT, weight = 1f))
        }
        addView(head, linear())
        addView(detail, linear(top = dp(10)))

        addView(browser, linear())
        addView(alert, linear())

        val buttons = FrameLayout(context).apply {
            addView(on, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END))
            addView(off, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.END))
        }
        addView(View(context), linear(height = 0, weight = 1f))
        addView(Split(context, state, buttons, dp(8)), linear(top = dp(12)))
    }

    fun corners(topLeft: Float, topRight: Float, bottomRight: Float, bottomLeft: Float) = shape.corners(topLeft, topRight, bottomRight, bottomLeft)

    fun alert(label: Int, action: Int, quiet: Boolean = false, onClick: () -> Unit) {
        alertClick = onClick
        val key = if (quiet) -label else label
        if (alertShown == key) return
        alertShown = key
        if (label != 0) {
            val ink = if (quiet) colors.onPrimaryContainer else colors.onErrorContainer
            alertLabel.setText(label)
            alertLabel.setTextColor(ink)
            alertAction.setText(action)
            alertAction.tint(Color.TRANSPARENT, ink)
            alertFill.color = if (quiet) rowFill else colors.errorContainer
        }
        alert.show(label != 0, isLaidOut && isShown)
    }

    fun bind(value: Boolean, stopped: Boolean = false) {
        if (active == value && halted == stopped) return
        val animate = active != null && isLaidOut && isShown
        active = value
        halted = stopped
        state.setText(if (stopped) R.string.stopped else if (value) R.string.on else R.string.off)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) heading.stateDescription = state.text
        state.setCompoundDrawablesRelative(if (stopped) warning else if (value) check else null, null, null, null)
        browser.show(rowShown(), animate)
        if (animate) fade.animateTo(if (value) 1f else 0f) else {
            fade.snapTo(if (value) 1f else 0f)
            paint(if (value) 1f else 0f)
        }
    }

    private fun paint(mix: Float) {
        val muted = mixColor(colors.onSurfaceVariant, colors.onPrimaryContainer, mix)
        shape.color = mixColor(colors.surfaceContainer, colors.primaryContainer, mix)
        badge.tint(mixColor(colors.surfaceContainerHighest, colors.primary, mix), mixColor(colors.onSurfaceVariant, colors.onPrimary, mix))
        heading.setTextColor(mixColor(colors.onSurface, colors.onPrimaryContainer, mix))
        detail.setTextColor(muted)
        detail.alpha = lerp(1f, 0.8f, mix)
        state.setTextColor(muted)
        browserLabel.setTextColor(muted)
        on.alpha = 1f - mix
        off.alpha = mix
        on.isClickable = mix < 0.5f
        off.isClickable = mix >= 0.5f
        on.visibility = if (mix < 1f) View.VISIBLE else View.GONE
        off.visibility = if (mix > 0f) View.VISIBLE else View.GONE
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        val settled = if (active == true) 1f else 0f
        fade.snapTo(settled)
        paint(settled)
    }

    fun browser(label: CharSequence?, choice: Boolean) {
        hasBrowser = label != null
        missing = label == null
        if (missing) browserLabel.setText(R.string.browser_none) else browserLabel.text = label
        change.visibility = if (choice) View.VISIBLE else View.GONE
        on.isEnabled = !missing
        browser.show(rowShown(), isLaidOut && isShown)
    }

    private fun rowShown() = missing || active == true && hasBrowser
}

private const val ROW_ALPHA = 140
private const val GAP = 6
private const val REVEAL = 0.6f
