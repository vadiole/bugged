package vadiole.bugged

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

class Browsers(private val context: Context) {
    class Browser(val packageName: String, val label: String)

    private val preferences = context.getSharedPreferences("browsers", Context.MODE_PRIVATE)

    private var cached: List<Browser>? = null

    fun invalidate() {
        cached = null
    }

    fun all(): List<Browser> = cached ?: load().also { cached = it }

    private fun load(): List<Browser> {
        val manager = context.packageManager
        return packages()
            .mapNotNullTo(ArrayList()) {
                try {
                    Browser(it, manager.getApplicationLabel(manager.getApplicationInfo(it, 0)).toString())
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            .apply { sortBy { it.label.lowercase() } }
    }

    fun selected(all: List<Browser> = all()): Browser? {
        val saved = preferences.getString(KEY, null)
        all.firstOrNull { it.packageName == saved }?.let { return it }
        val default = default()
        return all.firstOrNull { it.packageName == default } ?: all.firstOrNull()
    }

    fun remember() {
        if (preferences.getBoolean(KEY_CHOSEN, false)) return
        val default = default() ?: return
        preferences.edit().putString(KEY, default).apply()
        name(default)
    }

    private fun default(): String? {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("http://")).addCategory(Intent.CATEGORY_BROWSABLE)
        val name = context.packageManager.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return name?.takeIf { it != "android" && !it.startsWith(FAMILY) }
    }

    fun target(): String? {
        val saved = preferences.getString(KEY, null)
        if (saved != null && context.packageManager.resolveActivity(probe().setPackage(saved), 0) != null) return saved
        val browser = selected(load())?.packageName ?: return null
        preferences.edit().putString(KEY, browser).apply()
        name(browser)
        return browser
    }

    private fun packages(): List<String> {
        val flags = PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER
        return context.packageManager.queryIntentActivities(probe(), flags)
            .filter { it.filter?.hasCategory(Intent.CATEGORY_DEFAULT) != false }
            .map { it.activityInfo.packageName }
            .filterTo(LinkedHashSet()) { !it.startsWith(FAMILY) }
            .let(::ArrayList)
    }

    private fun probe() = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
        .addCategory(Intent.CATEGORY_BROWSABLE)

    fun select(browser: Browser) {
        preferences.edit().putString(KEY, browser.packageName).putBoolean(KEY_CHOSEN, true).apply()
        name(browser.packageName)
    }

    fun name() = name(preferences.getString(KEY, null))

    private fun name(browser: String?) {
        val manager = context.packageManager
        var wanted = ALIAS_DEFAULT
        var index = 0
        while (index < ALIASES.size) {
            if (ALIASES[index] == browser) wanted = ALIASES[index + 1]
            index += 2
        }
        setAlias(manager, wanted, true)
        if (wanted != ALIAS_DEFAULT) setAlias(manager, ALIAS_DEFAULT, false)
        index = 1
        while (index < ALIASES.size) {
            val alias = ALIASES[index]
            if (alias != wanted && (index == 1 || alias != ALIASES[index - 2])) setAlias(manager, alias, false)
            index += 2
        }
    }

    private fun setAlias(manager: PackageManager, alias: String, on: Boolean) {
        val component = ComponentName(context, "vadiole.bugged.open.$alias")
        val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val current = manager.getComponentEnabledSetting(component)
        val isOn = current == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || current == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias == ALIAS_DEFAULT
        if (isOn != on) manager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }

    private companion object {
        const val KEY = "package"
        const val KEY_CHOSEN = "chosen"
        const val FAMILY = "vadiole.bugged"
        const val ALIAS_DEFAULT = "Default"
        val ALIASES = arrayOf(
            "com.android.chrome", "Chrome",
            "com.chrome.beta", "Chrome",
            "com.chrome.dev", "Chrome",
            "com.chrome.canary", "Chrome",
            "org.mozilla.firefox", "Firefox",
            "org.mozilla.firefox_beta", "Firefox",
            "org.mozilla.fenix", "Firefox",
            "com.brave.browser", "Brave",
            "com.brave.browser_beta", "Brave",
            "com.brave.browser_nightly", "Brave",
            "com.microsoft.emmx", "Edge",
            "com.microsoft.emmx.beta", "Edge",
            "com.microsoft.emmx.dev", "Edge",
            "com.microsoft.emmx.canary", "Edge",
            "com.sec.android.app.sbrowser", "Samsung",
            "com.sec.android.app.sbrowser.beta", "Samsung",
            "com.opera.browser", "Opera",
            "com.opera.browser.beta", "Opera",
            "com.duckduckgo.mobile.android", "DuckDuckGo",
            "com.vivaldi.browser", "Vivaldi",
            "com.vivaldi.browser.snapshot", "Vivaldi",
            "net.waterfox.android.release", "Waterfox",
            "org.mozilla.focus", "FirefoxFocus",
            "org.mozilla.klar", "FirefoxKlar",
            "org.mozilla.fennec_fdroid", "Fennec",
            "org.ironfoxoss.ironfox", "IronFox",
            "org.torproject.torbrowser", "Tor",
            "net.mullvad.mullvadbrowser", "Mullvad",
            "org.cromite.cromite", "Cromite",
            "app.vanadium.browser", "Vanadium",
            "com.kiwibrowser.browser", "Kiwi",
            "com.ecosia.android", "Ecosia",
            "com.startpage.app", "Startpage",
            "mark.via.gp", "Via",
            "com.opera.mini.native", "OperaMini",
            "com.opera.gx", "OperaGX",
            "com.yandex.browser", "Yandex",
            "ru.yandex.searchplugin", "Yandex",
            "com.mi.globalbrowser", "Mi",
            "com.UCMobile.intl", "UC",
            "com.naver.whale", "Whale",
            "com.aloha.browser", "Aloha",
            "ai.perplexity.comet", "Comet",
            "company.thebrowser.arc", "Arc",
        )
    }
}
