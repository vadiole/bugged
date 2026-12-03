package vadiole.bugged

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import vadiole.bugged.cleaner.Guide

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val vendor = intent.getStringExtra("vendor")
        val sdk = intent.getIntExtra("sdk", Build.VERSION.SDK_INT)
        Guide.forced = Guide.pick(vendor ?: Build.MANUFACTURER, vendor ?: Build.BRAND, sdk)
        if (intent.getBooleanExtra("stopped", true)) App.instance.watchdog.pretend() else App.instance.watchdog.resolved()
    }
}
