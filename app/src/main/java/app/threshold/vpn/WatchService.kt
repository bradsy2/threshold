package app.threshold.vpn

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.threshold.model.Store
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Connects the VPN by the user's rules: Wi-Fi / mobile network appears, network returns, a chosen app starts. */
class WatchService : Service() {
    private val store by lazy { Store(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val ex = Executors.newSingleThreadScheduledExecutor()
    private var cb: ConnectivityManager.NetworkCallback? = null
    private var task: ScheduledFuture<*>? = null
    private var lastTry = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifier.watch(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(2, n)
        register()
        task?.cancel(false)
        task = if (store.autoApps.isEmpty()) null
        else ex.scheduleWithFixedDelay({ pollApps() }, 2, 2, TimeUnit.SECONDS)
        return START_STICKY
    }

    private fun register() {
        if (cb != null) return
        val cm = getSystemService(ConnectivityManager::class.java)
        val req = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (State.connected.value) return
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
                val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val cell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                handler.postDelayed({ evaluate(wifi, cell) }, 1500)
            }
        }
        cb = callback
        cm.registerNetworkCallback(req, callback)
    }

    private fun evaluate(wifi: Boolean, cell: Boolean) {
        if (State.connected.value) return
        if ((wifi && store.autoWifi) || (cell && store.autoMobile) || (store.autoRestore && store.wantOn)) connect()
    }

    private fun connect() {
        val now = System.currentTimeMillis()
        if (now - lastTry < 10_000) return
        lastTry = now
        val link = store.lastServer ?: return
        if (VpnService.prepare(this) != null) return          // VPN permission was never granted
        startService(Intent(this, ThresholdVpnService::class.java).putExtra(ThresholdVpnService.EXTRA_LINK, link))
    }

    @Suppress("DEPRECATION")
    private fun pollApps() {
        try {
            if (State.connected.value) return
            val usm = getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val ev = usm.queryEvents(now - 4000, now)
            val e = UsageEvents.Event()
            val apps = store.autoApps
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && e.packageName in apps) {
                    handler.post { connect() }
                    return
                }
            }
        } catch (t: Throwable) { /* usage access not granted */ }
    }

    override fun onDestroy() {
        cb?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        cb = null
        ex.shutdownNow()
        super.onDestroy()
    }
}
