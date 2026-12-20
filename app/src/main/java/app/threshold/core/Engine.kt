package app.threshold.core

/** Contract between the VPN service and a proxy core. Swap implementations without touching the UI. */
interface Engine {
    /** [tunFd] is the TUN descriptor from VpnService; [protect] keeps the core's own sockets out of the tunnel. */
    fun start(configJson: String, tunFd: Int, protect: (Int) -> Boolean)
    fun stop()

    /** Real round-trip time through the tunnel in ms, or -1 if unsupported. */
    fun measureDelay(url: String): Long = -1L

    /** Bytes counted for the outbound [tag] since the previous query (direction: "uplink" or "downlink"). */
    fun queryStats(tag: String, direction: String): Long = 0L
}
