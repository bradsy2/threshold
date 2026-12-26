package app.threshold.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.threshold.MainActivity
import app.threshold.model.Store

/** Quick Settings tile: toggles the VPN from the notification shade. */
class ThresholdTile : TileService() {
    override fun onStartListening() = refresh()

    private fun refresh() {
        qsTile?.apply {
            val on = State.connected.value
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Threshold"
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (on) "Подключено" else "Отключено"
            updateTile()
        }
    }

    override fun onClick() {
        if (Store(this).tileOpensApp) { openApp(); return }
        try {
            if (State.connected.value) {
                startService(Intent(this, ThresholdVpnService::class.java).setAction(ThresholdVpnService.ACTION_STOP))
            } else {
                val link = Store(this).lastServer
                if (link != null && VpnService.prepare(this) == null)
                    startService(Intent(this, ThresholdVpnService::class.java).putExtra(ThresholdVpnService.EXTRA_LINK, link))
                else openApp()
            }
        } catch (e: Exception) { openApp() }
        Handler(Looper.getMainLooper()).postDelayed({ refresh() }, 1500)
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }
}
