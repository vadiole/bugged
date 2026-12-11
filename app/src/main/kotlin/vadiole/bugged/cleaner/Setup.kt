package vadiole.bugged.cleaner

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import vadiole.bugged.BuildConfig
import vadiole.bugged.ClipboardService

class Setup(private val context: Context) {
    private val preferences = context.getSharedPreferences("setup", Context.MODE_PRIVATE)

    var welcomed: Boolean
        get() = preferences.getBoolean(KEY_WELCOMED, false)
        set(value) = preferences.edit().putBoolean(KEY_WELCOMED, value).apply()

    var previews: Boolean
        get() = preferences.getBoolean(KEY_PREVIEWS, false)
        set(value) = preferences.edit().putBoolean(KEY_PREVIEWS, value).apply()

    val cleaned: Long
        get() = preferences.getLong(KEY_CLEANED, 0L)

    var chips: String?
        get() = preferences.getString(KEY_CHIPS, null)
        set(value) = preferences.edit().putString(KEY_CHIPS, value).apply()

    var noted: Boolean
        get() = preferences.getBoolean(KEY_NOTED, false)
        set(value) = preferences.edit().putBoolean(KEY_NOTED, value).apply()

    var onCount: (() -> Unit)? = null

    fun caught(signal: String) {
        preferences.edit().putLong(KEY_CAUGHT + signal, caughtBy(signal) + 1).apply()
    }

    fun caughtBy(signal: String) = preferences.getLong(KEY_CAUGHT + signal, 0L)

    fun gaps(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (BuildConfig.DEBUG && Settings.Global.getInt(context.contentResolver, BARE, 0) == 1) return true
        return !previews && (bare() || caughtBy(PASTE) > 0L)
    }

    private fun bare(): Boolean {
        val build = Build.VERSION.INCREMENTAL
        return Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) && (build.startsWith("OS") || build.startsWith("V14."))
    }

    fun count(links: Int = 1) {
        preferences.edit().putLong(KEY_CLEANED, cleaned + links).apply()
        onCount?.invoke()
    }

    fun copyOn(): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val service = ComponentName(context, ClipboardService::class.java)
        return enabled.orEmpty().splitBy(':').any { ComponentName.unflattenFromString(it) == service }
    }

    fun openOn(): Boolean = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_BROWSER)

    // https://developer.android.com/about/versions/13/behavior-changes-13#restricted_settings
    fun restricted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val source = try {
            context.packageManager.getInstallSourceInfo(context.packageName).packageSource
        } catch (_: Exception) {
            return false
        }
        return source == PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || source == PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE
    }

    companion object {
        private const val KEY_WELCOMED = "welcomed"
        private const val KEY_CLEANED = "cleaned"
        private const val KEY_PREVIEWS = "previews"
        private const val KEY_CHIPS = "chips"
        private const val KEY_CAUGHT = "caught_"
        private const val KEY_NOTED = "noted"
        private const val BARE = "bugged_bare"
        const val PREVIEW = "preview"
        const val CLICK = "click"
        const val TOAST = "toast"
        const val SHEET = "sheet"
        const val CHIP = "chip"
        const val FIELD = "field"
        const val PASTE = "paste"
    }
}
