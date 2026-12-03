package vadiole.bugged.ui.common

import android.view.View
import vadiole.bugged.R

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
