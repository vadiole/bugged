package vadiole.bugged.ui.common

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import vadiole.bugged.R
import kotlin.math.roundToInt

internal fun Context.dp(value: Float): Float = value * resources.displayMetrics.density

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

@SuppressLint("AppBundleLocaleChanges")
internal fun Context.systemString(resource: Int, vararg arguments: Any): String {
    var context = this
    if (Build.VERSION.SDK_INT >= 33) {
        val configuration = Configuration(resources.configuration)
        configuration.setLocales(getSystemService(LocaleManager::class.java).systemLocales)
        context = createConfigurationContext(configuration)
    }
    return if (arguments.isEmpty()) context.getString(resource) else context.getString(resource, *arguments)
}

internal fun Context.copy(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
}
