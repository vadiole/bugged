package vadiole.bugged.ui.common

import android.annotation.SuppressLint
import android.app.LocaleManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import vadiole.bugged.BuildConfig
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

internal const val APP_VERSION = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

internal fun Context.deviceInfo(): String {
    val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${Build.MANUFACTURER} ${Build.MODEL}"
    return "${getString(R.string.app_name)} $APP_VERSION\n" +
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n$model"
}

internal fun Context.email(subject: Int, details: String, question: Int = 0) {
    val ask = if (question == 0) "" else getString(question) + "\n\n"
    val body = Uri.encode("$DIVIDER\n$details\n$DIVIDER\n\n$ask")
    try {
        startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$EMAIL?subject=${Uri.encode(getString(subject))}&body=$body")))
    } catch (_: ActivityNotFoundException) {
        copy(EMAIL)
    }
}

private const val EMAIL = "bugged@vadiole.me"
private const val DIVIDER = "— — — — — — — —"
