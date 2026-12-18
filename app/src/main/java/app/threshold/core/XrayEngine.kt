package app.threshold.core

import android.content.Context

/**
 * Xray-core + tun2socks binding. Not wired yet: see README ("Connecting the core").
 *
 * Data path: apps -> TUN (VpnService) -> tun2socks -> SOCKS 127.0.0.1:[XrayConfig.SOCKS_PORT] -> Xray -> server.
 */
class XrayEngine(private val context: Context) : Engine {
    override fun start(configJson: String, tunFd: Int, protect: (Int) -> Boolean) {
        // 1) Start Xray with configJson (e.g. libv2ray AAR from AndroidLibXrayLite):
        //      val point = libv2ray.Libv2ray.newV2RayPoint(callbacks, false)
        //      point.configureFileContent = configJson; point.runLoop(false)
        //    Implement the callbacks' protect(fd) with the [protect] lambda.
        // 2) Start tun2socks on tunFd pointing at the SOCKS port (e.g. hev-socks5-tunnel JNI).
        TODO("Add the core AAR and tun2socks library to app/libs and call them here")
    }

    override fun stop() {
        // Stop tun2socks first, then Xray.
    }
}
