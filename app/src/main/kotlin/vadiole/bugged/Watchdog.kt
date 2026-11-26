package vadiole.bugged

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.provider.Settings

class Watchdog(private val context: Context) {
    private val preferences = context.getSharedPreferences("watchdog", Context.MODE_PRIVATE)

    var onChange: (() -> Unit)? = null

    val stopped: Boolean
        get() = preferences.getBoolean(KEY_STOPPED, false)

    val untold: Boolean
        get() = stopped && !preferences.getBoolean(KEY_TOLD, false)

    private val serving: Boolean
        get() = preferences.getBoolean(KEY_SERVING, false)

    fun connected() {
        val now = System.currentTimeMillis()
        val boots = boots()
        val updated = updated()
        val flag = serving && !restarted(boots, updated) && outage(now)
        val edit = preferences.edit()
            .putBoolean(KEY_SERVING, true)
            .putLong(KEY_SINCE, now)
            .putInt(KEY_BOOTS, boots)
            .putLong(KEY_UPDATED, updated)
        if (flag) edit.putBoolean(KEY_STOPPED, true).putBoolean(KEY_TOLD, false)
        edit.apply()
        onChange?.invoke()
    }

    fun released() {
        preferences.edit().putBoolean(KEY_SERVING, false).putBoolean(KEY_STOPPED, false).putBoolean(KEY_TOLD, false).apply()
        onChange?.invoke()
    }

    fun missing(enabled: Boolean) {
        if (!serving) return
        val exit = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) exit() else null
        if (enabled && exit != null && recent(exit)) return
        val flag = !restarted(boots(), updated()) && if (exit != null) !ours(exit) else !enabled
        val edit = preferences.edit().putBoolean(KEY_SERVING, false)
        if (flag) edit.putBoolean(KEY_STOPPED, true).putBoolean(KEY_TOLD, false)
        edit.apply()
        if (flag) onChange?.invoke()
    }

    fun told() {
        if (untold) preferences.edit().putBoolean(KEY_TOLD, true).apply()
    }

    fun resolved() {
        if (!stopped) return
        preferences.edit().putBoolean(KEY_STOPPED, false).putBoolean(KEY_TOLD, false).apply()
        onChange?.invoke()
    }

    fun pretend() {
        preferences.edit().putBoolean(KEY_STOPPED, true).putBoolean(KEY_TOLD, false).apply()
        onChange?.invoke()
    }

    private fun restarted(boots: Int, updated: Long) =
        preferences.getInt(KEY_BOOTS, -1) != boots || preferences.getLong(KEY_UPDATED, -1L) != updated

    private fun outage(now: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val exit = exit() ?: return false
        return !ours(exit) && now - exit.timestamp >= OUTAGE
    }

    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private fun recent(exit: ApplicationExitInfo) = System.currentTimeMillis() - exit.timestamp < OUTAGE

    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private fun ours(exit: ApplicationExitInfo) = exit.reason == ApplicationExitInfo.REASON_CRASH ||
        exit.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
        exit.reason == ApplicationExitInfo.REASON_ANR ||
        exit.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ||
        exit.reason == ApplicationExitInfo.REASON_EXIT_SELF

    @SuppressLint("UseRequiresApi")
    @TargetApi(Build.VERSION_CODES.R)
    private fun exit(): ApplicationExitInfo? {
        val exits = try {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1)
        } catch (_: Exception) {
            return null
        }
        val exit = if (exits.isEmpty()) return null else exits[0]
        return if (exit.timestamp >= preferences.getLong(KEY_SINCE, 0L)) exit else null
    }

    private fun boots() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun updated() = try {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    } catch (_: Exception) {
        0L
    }

    private companion object {
        const val OUTAGE = 60_000L
        const val KEY_SERVING = "serving"
        const val KEY_SINCE = "since"
        const val KEY_BOOTS = "boots"
        const val KEY_UPDATED = "updated"
        const val KEY_STOPPED = "stopped"
        const val KEY_TOLD = "told"
    }
}
