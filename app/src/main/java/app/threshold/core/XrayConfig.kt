package app.threshold.core

import app.threshold.model.Server
import org.json.JSONArray
import org.json.JSONObject

/**
 * Xray-core config: TUN inbound, selected server as outbound.
 * Protocols: VLESS, VMess, Trojan, Shadowsocks, SOCKS, WireGuard, Hysteria2 (experimental), full JSON configs.
 * Security: TLS, Reality. Transports: tcp, ws, grpc, httpupgrade, xhttp.
 */
object XrayConfig {
    private fun tunInbound(mtu: Int) = JSONObject().put("tag", "tun").put("protocol", "tun")
        .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 0))
        .put("sniffing", JSONObject().put("enabled", true)
            .put("destOverride", JSONArray().put("http").put("tls").put("quic")))

    private fun fromJson(raw: String, mtu: Int): String {
        val o = JSONObject(raw)
        o.put("inbounds", JSONArray().put(tunInbound(mtu)))
        if (!o.has("log")) o.put("log", JSONObject().put("loglevel", "warning"))
        if (raw.contains("geosite:") || raw.contains("geoip:")) o.remove("routing") // geo data files are not bundled
        return o.toString()
    }

    fun build(s: Server, dns: String = "1.1.1.1", fragment: Boolean = false, mtu: Int = 1500): String {
        if (s.proto == "tuic") throw IllegalStateException("TUIC не поддерживается ядром Xray")
        if (s.proto == "json") return fromJson(s.raw, mtu)
        val p = s.params
        fun opt(k: String) = p[k]?.takeIf { it.isNotEmpty() }
        val net = (opt("type") ?: "tcp").let { if (it == "splithttp") "xhttp" else it }
        val sec = opt("security") ?: "none"
        val sni = opt("sni") ?: opt("host") ?: s.host
        val fp = opt("fp") ?: "chrome"

        val stream = JSONObject().put("network", net).put("security", sec)
        when (sec) {
            "tls" -> stream.put("tlsSettings", JSONObject().put("serverName", sni).put("fingerprint", fp)
                .put("allowInsecure", (opt("allowInsecure") ?: "") in listOf("1", "true"))
                .also { o ->
                    opt("alpn")?.let { a -> o.put("alpn", JSONArray(a.split(','))) }
                    opt("ech")?.let { o.put("echConfigList", it) }
                })
            // Reality: the handshake looks like a normal TLS session to the real site given in serverName.
            "reality" -> stream.put("realitySettings", JSONObject().put("show", false).put("serverName", sni)
                .put("publicKey", opt("pbk") ?: "").put("shortId", opt("sid") ?: "")
                .put("fingerprint", fp).put("spiderX", opt("spx") ?: "")
                .also { o -> opt("pqv")?.let { o.put("mldsa65Verify", it) } })
        }
        val path = opt("path") ?: "/"
        val hostH = opt("host") ?: sni
        when (net) {
            "ws" -> stream.put("wsSettings", JSONObject().put("path", path).put("headers", JSONObject().put("Host", hostH))
                .also { o -> opt("ed")?.toIntOrNull()?.takeIf { it > 0 }?.let { o.put("maxEarlyData", it).put("earlyDataHeaderName", "Sec-WebSocket-Protocol") } })
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", opt("serviceName") ?: "")
                .put("multiMode", opt("mode") == "multi").also { o -> opt("authority")?.let { o.put("authority", it) } })
            "httpupgrade" -> stream.put("httpupgradeSettings", JSONObject().put("path", path).put("host", hostH))
            "xhttp" -> stream.put("xhttpSettings", JSONObject().put("path", path).put("host", hostH).put("mode", opt("mode") ?: "auto")
                .also { o -> opt("extra")?.let { x -> runCatching { JSONObject(x) }.getOrNull()?.let { o.put("extra", it) } } })
            "kcp" -> stream.put("kcpSettings", JSONObject().put("header", JSONObject().put("type", opt("headerType") ?: "none"))
                .also { o -> opt("seed")?.let { o.put("seed", it) } })
            "h2", "http" -> stream.put("httpSettings", JSONObject().put("path", path).put("host", JSONArray().put(hostH)))
            "tcp" -> if (opt("headerType") == "http") stream.put("tcpSettings", JSONObject().put("header", JSONObject().put("type", "http")
                .put("request", JSONObject().put("path", JSONArray().put(path)).put("headers", JSONObject().put("Host", JSONArray().put(hostH))))))
        }

        val srv = JSONObject().put("address", s.host).put("port", s.port)
        val out = JSONObject().put("tag", "proxy")
        when (s.proto) {
            "vless" -> out.put("protocol", "vless").put("settings", JSONObject().put("vnext", JSONArray().put(
                srv.put("users", JSONArray().put(JSONObject().put("id", s.secret)
                    .put("encryption", opt("encryption") ?: "none").put("flow", opt("flow") ?: ""))))))
            "vmess" -> out.put("protocol", "vmess").put("settings", JSONObject().put("vnext", JSONArray().put(
                srv.put("users", JSONArray().put(JSONObject().put("id", s.secret).put("security", opt("scy") ?: "auto"))))))
            "trojan" -> out.put("protocol", "trojan").put("settings", JSONObject().put("servers",
                JSONArray().put(srv.put("password", s.secret))))
            "socks" -> {
                if (s.secret.isNotEmpty()) srv.put("users", JSONArray().put(JSONObject()
                    .put("user", s.secret.substringBefore(':')).put("pass", s.secret.substringAfter(':', ""))))
                out.put("protocol", "socks").put("settings", JSONObject().put("servers", JSONArray().put(srv)))
            }
            "wireguard" -> out.put("protocol", "wireguard").put("settings", JSONObject()
                .put("secretKey", s.secret)
                .put("address", JSONArray((opt("address") ?: "10.0.0.2/32").split(',')))
                .put("peers", JSONArray().put(JSONObject().put("publicKey", opt("publickey") ?: "")
                    .put("endpoint", "${s.host}:${s.port}")
                    .put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))))
                .put("mtu", opt("mtu")?.toIntOrNull() ?: 1280)
                .also { o -> opt("reserved")?.let { r -> o.put("reserved", JSONArray(r.split(',').map { it.trim().toInt() })) } })
            // Experimental: needs an Xray build with Hysteria2 support.
            "hysteria2" -> out.put("protocol", "hysteria").put("settings", JSONObject()
                .put("version", 2).put("address", s.host).put("port", s.port))
                .put("streamSettings", JSONObject().put("network", "hysteria").put("security", "tls")
                    .put("tlsSettings", JSONObject().put("serverName", sni).put("alpn", JSONArray().put("h3"))
                        .put("allowInsecure", (opt("insecure") ?: "") in listOf("1", "true")))
                    .put("hysteriaSettings", JSONObject().put("version", 2).put("auth", s.secret)))
            else -> out.put("protocol", "shadowsocks").put("settings", JSONObject().put("servers",
                JSONArray().put(srv.put("method", opt("method") ?: "aes-256-gcm").put("password", s.secret))))
        }
        if (fragment) stream.put("sockopt", JSONObject().put("dialerProxy", "fragment"))
        if (s.proto in listOf("vless", "vmess", "trojan")) out.put("streamSettings", stream)

        val outbounds = JSONArray().put(out).put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        if (fragment) outbounds.put(JSONObject().put("tag", "fragment").put("protocol", "freedom").put("settings",
            JSONObject().put("fragment", JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20"))))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put(dns)))
            .put("policy", JSONObject().put("levels", JSONObject().put("0", JSONObject()
                .put("handshake", 4).put("connIdle", 300).put("uplinkOnly", 1).put("downlinkOnly", 1).put("bufferSize", 4))))
            .put("inbounds", JSONArray().put(tunInbound(mtu)))
            .put("outbounds", outbounds)
            .toString()
    }
}
