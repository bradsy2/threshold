package app.threshold.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.threshold.model.Store

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val s = Store(c)
        if (s.autoWifi || s.autoMobile || s.autoRestore || s.autoApps.isNotEmpty())
            runCatching { c.startForegroundService(Intent(c, WatchService::class.java)) }
    }
}
