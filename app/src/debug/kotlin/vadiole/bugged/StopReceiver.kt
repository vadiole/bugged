package vadiole.bugged

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Guide.pretend = intent.getStringExtra("vendor")
        Guide.pretendSdk = intent.getIntExtra("sdk", 0)
        if (intent.getBooleanExtra("stopped", true)) App.instance.watchdog.pretend() else App.instance.watchdog.resolved()
    }
}
