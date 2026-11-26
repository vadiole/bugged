package vadiole.bugged.ui

import vadiole.bugged.Browsers
import vadiole.bugged.Setup
import vadiole.bugged.Watchdog

interface Host {
    val colors: Colors
    val setup: Setup
    val browsers: Browsers
    val watchdog: Watchdog

    fun copyRunning(): Boolean

    fun go(route: Route)

    fun start()

    fun back()

    fun openAccessibility()

    fun turnOffCopy()

    fun requestBrowser()

    fun openDefaultApps()

    fun openAppInfo()

    fun visit(url: String)
}
