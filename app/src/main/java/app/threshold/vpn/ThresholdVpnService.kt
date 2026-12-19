package app.threshold.vpn

import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.net.VpnService
import android.os.ParcelFileDescriptor
import app.threshold.core.XrayConfig
import app.threshold.core.XrayEngine
import app.threshold.model.LinkParser
import app.threshold.model.Server
import app.threshold.model.Store
import kotlinx.coroutines.flow.MutableStateFlow

object State {
    val connected = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val since = MutableStateFlow(0L)
    @Volatile var measure: (() -> Long)? = null
}

class ThresholdVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private val engine by lazy { XrayEngine(this) }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stop(); return START_NOT_STICKY }
        val server = intent?.getStringExtra(EXTRA_LINK)?.let(LinkParser::parse)
        if (server == null) { stopSelf(); return START_NOT_STICKY }
        start(server)
        return START_STICKY
    }

    private fun start(s: Server) {
        State.error.value = null
        runCatching { engine.stop() }   // switching servers while connected
        tun?.close(); tun = null
        try {
            tun = Builder().setSession("Threshold").setMtu(Store(this).mtu)
                .addAddress("172.19.0.1", 30).addRoute("0.0.0.0", 0).addDnsServer("1.1.1.1")
                .addDisallowedApplication(packageName) // keeps the core's own traffic out of the tunnel
                .also { b -> Store(this).bypass.forEach { runCatching { b.addDisallowedApplication(it) } } } // split tunneling
                .establish() ?: error("VPN permission was not granted")
            engine.start(XrayConfig.build(s, fragment = Store(this).fragment, mtu = Store(this).mtu), tun!!.dup().detachFd(), ::protect)
            State.since.value = System.currentTimeMillis()
            State.measure = { engine.measureDelay("https://www.gstatic.com/generate_204") }
            State.connected.value = true
            val n = Notifier.vpn(this, s.name, State.since.value)
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(1, n)
        } catch (e: Throwable) {
            State.error.value = (e.cause ?: e).let { it.message ?: it.javaClass.simpleName }
            stop()
        }
    }

    private fun stop() {
        runCatching { engine.stop() }
        tun?.close(); tun = null
        State.measure = null
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        State.connected.value = false
        stopSelf()
    }

    override fun onRevoke() = stop()
    override fun onDestroy() { stop(); super.onDestroy() }

    companion object {
        const val ACTION_STOP = "app.threshold.STOP"
        const val EXTRA_LINK = "link"
    }
}
