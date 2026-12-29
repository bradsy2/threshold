package app.threshold.vpn

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import app.threshold.core.XrayConfig
import app.threshold.core.XrayEngine
import app.threshold.model.LinkParser
import app.threshold.model.Server
import app.threshold.model.Session
import app.threshold.model.Store
import app.threshold.model.stableId
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

object State {
    val connected = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val since = MutableStateFlow(0L)
    val speed = MutableStateFlow(0L to 0L)                       // bytes per second: down, up
    val history = MutableStateFlow(listOf<Pair<Long, Long>>())   // last 60 samples
    val currentLink = MutableStateFlow<String?>(null)
    val alwaysOn = MutableStateFlow(false)
    val lockdown = MutableStateFlow(false)
    val reconnecting = MutableStateFlow(false)
    val connecting = MutableStateFlow(false)                     // between the tap and a live tunnel
    @Volatile var measure: (() -> Long)? = null
    @Volatile var socksPort: Int = 0
}

class ThresholdVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var xfd = -1                      // raw copy of the TUN descriptor that the core owns
    private val engine by lazy { XrayEngine(this) }
    private val store by lazy { Store(this) }
    private var server: Server? = null
    private var port = 0
    private var mtu = 1500
    private var sessionStart = 0L
    private var down = 0L
    private var up = 0L
    private var tick = 0
    private var fails = 0
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var lastNet: Network? = null
    private var netTimer: ScheduledFuture<*>? = null
    private var flat = true                  // config layout the running core accepted
    private val worker = Executors.newSingleThreadExecutor()      // start/stop run one at a time, never on the main thread
    private val stopper = Executors.newCachedThreadPool()         // lets us wait for the core with a time limit
    private val sampler = Executors.newSingleThreadScheduledExecutor()
    private val watchdog = Executors.newSingleThreadScheduledExecutor()
    private var sampleTask: ScheduledFuture<*>? = null
    private var dogTask: ScheduledFuture<*>? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { store.wantOn = false; worker.execute { stop() }; return START_NOT_STICKY }
            ACTION_TOGGLE -> if (State.connected.value) { store.wantOn = false; worker.execute { stop() }; return START_NOT_STICKY }
            ACTION_NEXT -> { worker.execute { next() }; return START_STICKY }
        }
        // No explicit link: started by the system (Always-on VPN), a widget, or after a restart.
        val link = intent?.getStringExtra(EXTRA_LINK) ?: store.lastServer
        val s = link?.let(LinkParser::parse)
        if (link == null || s == null) { stopSelf(); return START_NOT_STICKY }
        store.wantOn = true
        State.connecting.value = true      // instant feedback in the UI
        worker.execute { start(s, link) }
        return START_STICKY
    }

    @Synchronized
    private fun start(s: Server, raw: String) {
        State.error.value = null
        State.connecting.value = true
        stopTimers()
        recordSession()
        teardown()   // switching servers: shut the previous core and every descriptor down first
        try {
            mtu = effectiveMtu()
            val b = Builder().setSession("Threshold").setMtu(mtu)
                .addAddress("172.19.0.1", 30).addRoute("0.0.0.0", 0).addDnsServer("1.1.1.1").addDnsServer("8.8.8.8")
            if (store.ipv6Guard) {   // IPv6 goes into the tunnel too, so it cannot leak around the VPN
                b.addAddress("fd00:7468:7265::1", 126)
                b.addRoute("::", 0)
                b.addDnsServer("2606:4700:4700::1111")
            }
            val only = store.onlyApps
            if (store.splitMode == 2 && only.isNotEmpty()) {
                only.forEach { runCatching { b.addAllowedApplication(it) } }
            } else {
                b.addDisallowedApplication(packageName)   // keeps the core's own traffic out of the tunnel
                if (store.splitMode == 1) store.bypass.forEach { runCatching { b.addDisallowedApplication(it) } }
            }
            tun = b.establish() ?: error("VPN permission was not granted")
            port = 20000 + java.util.Random().nextInt(40000)
            try { startCore(s, true) } catch (first: Throwable) {
                // an older core build may still expect the vnext / servers layout: retry once
                runCatching { stopper.submit(Runnable { try { engine.stop() } catch (e: Throwable) { } }).get(4, TimeUnit.SECONDS) }
                try { startCore(s, false) } catch (second: Throwable) { throw first }
            }

            server = s
            sessionStart = System.currentTimeMillis()
            down = 0; up = 0; tick = 0; fails = 0
            State.socksPort = port
            State.since.value = sessionStart
            State.currentLink.value = raw
            store.lastServer = raw
            store.selectedId = s.stableId()
            State.measure = { engine.measureDelay("https://www.gstatic.com/generate_204") }
            State.connected.value = true
            if (Build.VERSION.SDK_INT >= 29) { State.alwaysOn.value = isAlwaysOn; State.lockdown.value = isLockdownEnabled }
            val n = Notifier.vpn(this, s.name, sessionStart)
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(1, n)
            watchNetwork()
            sampleTask = sampler.scheduleAtFixedRate({ sample() }, 1, 1, TimeUnit.SECONDS)
            // Soft kill switch: keep the TUN open (traffic is dropped) and restart the core when the tunnel dies.
            if (store.killMode == 1) dogTask = watchdog.scheduleWithFixedDelay({ dog() }, 10, 6, TimeUnit.SECONDS)
            ThresholdWidget.refresh(this)
        } catch (e: Throwable) {
            State.error.value = (e.cause ?: e).let { it.message ?: it.javaClass.simpleName }
            stop()
        } finally {
            State.connecting.value = false
        }
    }

    private fun startCore(s: Server, useFlat: Boolean) {
        closeCoreFd()
        xfd = tun!!.dup().detachFd()
        engine.start(buildConfig(s, useFlat), xfd, ::protect)
        flat = useFlat
    }

    private fun buildConfig(s: Server, useFlat: Boolean = flat): String {
        val hop = if (store.hopOn) store.hop?.let(LinkParser::parse) else null
        return XrayConfig.build(s, XrayConfig.Opts(store.fragment, mtu, store.adblock, hop, port, useFlat, store.fastDns))
    }

    private fun sample() {
        try {
            val d = engine.queryStats("proxy", "downlink").coerceAtLeast(0)
            val u = engine.queryStats("proxy", "uplink").coerceAtLeast(0)
            down += d; up += u
            State.speed.value = d to u
            State.history.value = (State.history.value + (d to u)).takeLast(60)
            tick++
            if (tick % 3 == 0) {
                val n = Notifier.vpn(this, server?.name ?: "", sessionStart, "↓ ${fmtSpeed(d)}  ↑ ${fmtSpeed(u)}")
                getSystemService(NotificationManager::class.java).notify(1, n)
            }
        } catch (e: Throwable) { /* stats unavailable in this core build */ }
    }

    private fun dog() {
        try {
            val ms = engine.measureDelay("https://cp.cloudflare.com/generate_204")
            if (ms == -1L) { dogTask?.cancel(false); return }   // this core build cannot measure delay
            fails = 0
            State.reconnecting.value = false
        } catch (e: Throwable) {
            if (++fails >= 3) {
                State.reconnecting.value = true
                fails = 0
                reconnectEngine()
            }
        }
    }

    @Synchronized
    private fun reconnectEngine() {
        val s = server ?: return
        val t = tun ?: return
        runCatching { stopper.submit(Runnable { try { engine.stop() } catch (e: Throwable) { } }).get(4, TimeUnit.SECONDS) }
        closeCoreFd()
        runCatching {
            xfd = t.dup().detachFd()
            engine.start(buildConfig(s), xfd, ::protect)
        }
    }

    @Synchronized
    private fun next() {
        val all = Store(this).loadSubs().flatMap { it.links }
            .mapNotNull { r -> LinkParser.parse(r)?.let { r to it } }.filter { it.second.proto != "tuic" }
        val favs = store.favs
        val cands = all.filter { it.second.stableId() in favs }.ifEmpty { all }
        if (cands.isEmpty()) return
        val i = cands.indexOfFirst { it.first == State.currentLink.value }
        val (raw, s) = cands[(i + 1) % cands.size]
        start(s, raw)
    }

    /** Auto MTU: 1400 on mobile networks (smaller paths, fewer stalls), 1500 on Wi-Fi. */
    private fun effectiveMtu(): Int {
        val m = store.mtu
        if (m > 0) return m
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        return if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) 1400 else 1500
    }

    /**
     * When the physical network changes (Wi-Fi to mobile, re-attach to the operator), connections of the core
     * hang until they time out. Tell Android which network the VPN rides on and restart the core shortly after.
     */
    private fun watchNetwork() {
        if (netCb != null) return
        val req = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = evaluate()
            override fun onLost(network: Network) = evaluate()
            private fun evaluate() {
                val now = cm.activeNetwork            // this app sits outside the VPN, so this is the physical default network
                if (now == null || now == lastNet) return
                val first = lastNet == null
                lastNet = now
                runCatching { setUnderlyingNetworks(arrayOf(now)) }
                if (first) return
                netTimer?.cancel(false)
                netTimer = watchdog.schedule({ if (State.connected.value) reconnectEngine() }, 800, TimeUnit.MILLISECONDS)
            }
        }
        netCb = cb
        lastNet = cm.activeNetwork
        runCatching { setUnderlyingNetworks(lastNet?.let { arrayOf(it) }) }
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unwatchNetwork() {
        netTimer?.cancel(false); netTimer = null
        netCb?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        netCb = null; lastNet = null
    }

    private fun stopTimers() {
        sampleTask?.cancel(false); sampleTask = null
        dogTask?.cancel(false); dogTask = null
    }

    private fun recordSession() {
        val s = server ?: return
        if (State.connected.value && sessionStart > 0)
            store.addSession(Session(sessionStart, System.currentTimeMillis(), s.name, down, up))
        sessionStart = 0
    }

    /**
     * Stops the core (waiting at most 4 s), then closes every descriptor that keeps the TUN alive.
     * The core holds its own copy of the descriptor; if it does not close it, Android keeps showing the VPN as active.
     */
    private fun teardown() {
        unwatchNetwork()
        // nothing is running (first connect): skip the wait entirely
        if (xfd >= 0 || tun != null || State.connected.value)
            runCatching { stopper.submit(Runnable { try { engine.stop() } catch (e: Throwable) { } }).get(4, TimeUnit.SECONDS) }
        closeCoreFd()
        tun?.close(); tun = null
    }

    private fun closeCoreFd() {
        val fd = xfd
        xfd = -1
        if (fd < 0) return
        runCatching {
            // closes the descriptor only if it still points at the TUN device (the core may have closed it already)
            if (android.system.Os.readlink("/proc/self/fd/$fd").contains("tun")) ParcelFileDescriptor.adoptFd(fd).close()
        }
    }

    @Synchronized
    private fun stop() {
        stopTimers()
        recordSession()
        State.connected.value = false
        State.measure = null
        State.socksPort = 0
        State.speed.value = 0L to 0L
        State.history.value = emptyList()
        State.currentLink.value = null
        State.reconnecting.value = false
        teardown()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        ThresholdWidget.refresh(this)
        stopSelf()
    }

    override fun onRevoke() { worker.execute { stop() } }

    override fun onDestroy() {
        stopTimers()
        runCatching { teardown() }
        worker.shutdown(); sampler.shutdownNow(); watchdog.shutdownNow(); stopper.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.threshold.STOP"
        const val ACTION_NEXT = "app.threshold.NEXT"
        const val ACTION_TOGGLE = "app.threshold.TOGGLE"
        const val EXTRA_LINK = "link"
    }
}
