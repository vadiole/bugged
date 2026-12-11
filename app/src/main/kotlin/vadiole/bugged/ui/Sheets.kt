package vadiole.bugged.ui

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import vadiole.bugged.R
import vadiole.bugged.cleaner.Guide
import vadiole.bugged.cleaner.Setup
import vadiole.bugged.ui.common.ActionButton
import vadiole.bugged.ui.common.Colors
import vadiole.bugged.ui.common.Host
import vadiole.bugged.ui.common.RoundDrawable
import vadiole.bugged.ui.common.Sheet
import vadiole.bugged.ui.common.Type
import vadiole.bugged.ui.common.actionRow
import vadiole.bugged.ui.common.browserMenu
import vadiole.bugged.ui.common.deviceInfo
import vadiole.bugged.ui.common.dp
import vadiole.bugged.ui.common.email
import vadiole.bugged.ui.common.linear
import vadiole.bugged.ui.common.setTextWithLink
import vadiole.bugged.ui.common.systemString
import vadiole.bugged.ui.common.text
import vadiole.bugged.ui.common.withBold

private fun Sheet.step(colors: Colors, number: Int, label: CharSequence) = LinearLayout(context).apply {
    orientation = LinearLayout.HORIZONTAL
    isBaselineAligned = false
    val index = text(context, Type.bodySmall.emphasized(), colors.onPrimary).apply {
        text = String.format(resources.configuration.locales[0], "%d", number)
        gravity = Gravity.CENTER
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        setPadding(0, 0, 0, 0)
        background = RoundDrawable(colors.primary, dp(10f))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20f, resources.displayMetrics).toInt()
    (index.background as RoundDrawable).radius = size / 2f
    addView(index, linear(size, size, end = dp(12)))
    val line: TextView = text(context, Type.bodyMedium, colors.onSurface)
    line.text = label
    addView(line, linear(0, WRAP_CONTENT, weight = 1f))
}

private fun Sheet.steps(colors: Colors) = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    background = RoundDrawable(colors.surfaceContainerHigh, dp(20f))
    setPadding(dp(16), dp(14), dp(16), dp(14))
}

class CopySheet(context: Context, host: Host) : Sheet(context, host.colors, R.string.copy_sheet_title) {
    init {
        header(R.drawable.ic_content_copy, R.string.copy_sheet_title, R.string.copy_sheet_what, R.string.copy_sheet_access)
        val name = context.systemString(R.string.app_title)
        val steps = steps(colors).apply {
            addView(step(colors, 1, context.withBold(R.string.copy_sheet_step_1, name)), linear())
            addView(step(colors, 2, context.withBold(R.string.copy_sheet_step_2, context.systemString(R.string.copy_sheet_switch, name))), linear(top = dp(8)))
        }
        detail.addView(steps, linear(top = dp(16)))
        if (host.setup.restricted()) {
            val note = text(context, Type.bodySmall, colors.onSurfaceVariant)
            note.setTextWithLink(R.string.copy_sheet_restricted, context.getString(R.string.copy_sheet_app_info), context.getString(R.string.copy_sheet_allow), colors.primary) { host.openAppInfo() }
            detail.addView(note, linear(top = dp(12)))
        }
        actions(R.string.copy_sheet_action) { host.openAccessibility() }
    }
}

class OpenSheet(context: Context, private val host: Host) : Sheet(context, host.colors, R.string.open_sheet_title) {
    private val label = text(context, Type.bodyMedium, colors.onSurface)
    private val change = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.change)

    init {
        header(R.drawable.ic_open_in_new, R.string.open_sheet_title, R.string.open_sheet_what, R.string.open_sheet_never)
        change.setOnClickListener { browserMenu(it, host, colors.surfaceContainerHigh) { refresh() } }
        change.contentDescription = context.getString(R.string.change_browser)
        detail.addView(actionRow(label, change, colors.surfaceContainerHigh), linear(top = dp(20)))
        actions(R.string.open_sheet_action) { host.requestBrowser() }
    }

    override fun refresh() {
        val all = host.browsers.all()
        val selected = host.browsers.selected(all)
        label.text = if (selected == null) {
            context.getString(R.string.browser_none)
        } else {
            context.withBold(R.string.open_sheet_browser, selected.label)
        }
        change.visibility = if (all.size > 1) View.VISIBLE else View.GONE
    }
}

class FixSheet(context: Context, private val host: Host) : Sheet(context, host.colors, R.string.fix_title) {
    private val later = ActionButton(context, colors, ActionButton.Kind.Text, true, R.string.not_now)
    private var visited = false

    init {
        val guide = Guide.pick()
        header(R.drawable.ic_warning, R.string.fix_title, alert = true)
        val why = text(context, Type.bodyMedium, colors.onSurfaceVariant)
        why.text = if (guide.name == null) context.getString(R.string.fix_generic) else context.getString(R.string.fix_vendor, guide.name)
        intro.addView(why, linear(top = dp(12)))
        val steps = steps(colors)
        for (index in guide.steps.indices) {
            steps.addView(step(colors, index + 1, context.getText(guide.steps[index])), linear(top = if (index == 0) 0 else dp(8)))
        }
        detail.addView(steps, linear(top = dp(16)))
        val source = ActionButton(context, colors, ActionButton.Kind.Text, false, R.string.fix_source)
        source.setOnClickListener { host.visit(guide.url) }
        source.maxLines = 2
        source.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        source.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        detail.addView(source, linear(WRAP_CONTENT, WRAP_CONTENT, gravity = Gravity.START, top = dp(4), start = -dp(16)))
        val open = ActionButton(context, colors, ActionButton.Kind.Filled, true, R.string.fix_action)
        open.setOnClickListener {
            visited = true
            host.openAppInfo()
        }
        later.setOnClickListener {
            if (visited) host.watchdog.resolved()
            dismiss()
        }
        actions(open, later)
    }

    override fun refresh() {
        if (visited) later.setText(R.string.fix_done)
    }
}

class GapsSheet(context: Context, private val host: Host) : Sheet(context, host.colors, R.string.gaps_title) {
    init {
        val name = Guide.pick().name
        header(R.drawable.ic_content_copy, R.string.gaps_title)
        val why = text(context, Type.bodyMedium, colors.onSurfaceVariant)
        why.text = if (name == null) context.getString(R.string.gaps_generic) else context.getString(R.string.gaps_vendor, name)
        intro.addView(why, linear(top = dp(12)))
        intro.addView(text(context, Type.bodyMedium, colors.onSurfaceVariant, R.string.gaps_still), linear(top = dp(12)))
        intro.addView(text(context, Type.bodyMedium, colors.onSurfaceVariant, R.string.gaps_tell), linear(top = dp(12)))
        detail.addView(text(context, Type.bodySmall, colors.onSurfaceVariant, R.string.gaps_note), linear(top = dp(16)))
        actions(R.string.gaps_action) { context.email(R.string.gaps_subject, report(), R.string.gaps_question) }
        host.setup.noted = true
    }

    private fun report(): String {
        val setup = host.setup
        val keyboard = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return "${context.deviceInfo()}\n" +
            "Build: ${Build.VERSION.INCREMENTAL}\n" +
            "Keyboard: $keyboard\n" +
            "Cleaned by: preview ${setup.caughtBy(Setup.PREVIEW)}, copy button ${setup.caughtBy(Setup.CLICK)}, " +
            "toast ${setup.caughtBy(Setup.TOAST)}, share sheet ${setup.caughtBy(Setup.SHEET)}, " +
            "keyboard ${setup.caughtBy(Setup.CHIP)}, text field ${setup.caughtBy(Setup.FIELD)}\n" +
            "Pasted before cleaning: ${setup.caughtBy(Setup.PASTE)}"
    }
}
