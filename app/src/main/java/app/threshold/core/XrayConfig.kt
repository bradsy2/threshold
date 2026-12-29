package app.threshold.core

import app.threshold.model.Server
import org.json.JSONArray
import org.json.JSONObject

/**
 * Xray-core config: TUN inbound (+ local SOCKS inbound for in-app checks), selected server as outbound.
 * Protocols: VLESS, VMess, Trojan, Shadowsocks, SOCKS, WireGuard, Hysteria2 (experimental), full JSON configs.
 * Security: TLS, Reality. Transports: tcp, ws, grpc, httpupgrade, xhttp, kcp, h2.
 * Extras: two-server chain (multihop), TLS fragmentation, basic ad/tracker blocking, traffic stats.
 */
object XrayConfig {
    class Opts(val fragment: Boolean = false, val mtu: Int = 1500, val adblock: Boolean = false,
               val hop: Server? = null, val socksPort: Int = 0, val flat: Boolean = true, val fastDns: Boolean = false)

    private val ADS = listOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com", "adnxs.com", "adsrvr.org", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "scorecardresearch.com", "amazon-adsystem.com", "moatads.com",
        "adcolony.com", "applovin.com", "unityads.unity3d.com", "inmobi.com", "mopub.com", "chartboost.com", "vungle.com",
        "ironsrc.com", "supersonicads.com", "pubmatic.com", "rubiconproject.com", "openx.net", "advertising.com",
        "an.yandex.ru", "mc.yandex.ru", "adfox.ru", "hotjar.com", "mixpanel.com", "app-measurement.com", "flurry.com")

    private fun dnsConfig(dns: String, fast: Boolean): JSONObject =
        if (fast) JSONObject().put("servers", JSONArray().put(dns).put("8.8.8.8")).put("queryStrategy", "UseIPv4")
        else JSONObject().put("servers", JSONArray().put(dns))

    private fun tunInbound(mtu: Int) = JSONObject().put("tag", "tun").put("protocol", "tun")
        .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 0))
        .put("sniffing", JSONObject().put("enabled", true).put("destOverride", JSONArray().put("http").put("tls")))

    private fun socksInbound(port: Int) = JSONObject().put("tag", "socks-in").put("listen", "127.0.0.1").put("port", port)
        .put("protocol", "socks").put("settings", JSONObject().put("auth", "noauth").put("udp", false))

    private fun policy() = JSONObject()
        .put("levels", JSONObject().put("0", JSONObject()
            .put("handshake", 4).put("connIdle", 300).put("uplinkOnly", 1).put("downlinkOnly", 1)))
        .put("system", JSONObject().put("statsOutboundUplink", true).put("statsOutboundDownlink", true))

    private fun setDialer(out: JSONObject, tag: String) {
        val st = out.optJSONObject("streamSettings") ?: JSONObject().also { out.put("streamSettings", it) }
        st.put("sockopt", JSONObject().put("dialerProxy", tag))
    }

    private fun fromJson(raw: String, o: Opts): String {
        val cfg = JSONObject(raw)
        val inb = JSONArray().put(tunInbound(o.mtu))
        if (o.socksPort > 0) inb.put(socksInbound(o.socksPort))
        cfg.put("inbounds", inb)
        if (!cfg.has("log")) cfg.put("log", JSONObject().put("loglevel", "warning"))
        cfg.put("stats", JSONObject())
        val pol = cfg.optJSONObject("policy") ?: JSONObject().also { cfg.put("policy", it) }
        val sys = pol.optJSONObject("system") ?: JSONObject().also { pol.put("system", it) }
        sys.put("statsOutboundUplink", true).put("statsOutboundDownlink", true)
        if (raw.contains("geosite:") || raw.contains("geoip:")) cfg.remove("routing") // geo data files are not bundled
        return cfg.toString()
    }

    fun build(s: Server, o: Opts = Opts(), dns: String = "1.1.1.1"): String {
        if (s.proto == "tuic") throw IllegalStateException("TUIC не поддерживается ядром Xray")
        if (s.proto == "json") return fromJson(s.raw, o)
        val outs = JSONArray()
        val out = outbound(s, "proxy", o.flat)
        val hop = o.hop
        if (hop != null && hop.raw != s.raw && hop.proto != "json" && hop.proto != "tuic") {
            setDialer(out, "entry")                       // exit server is reached through the entry server
            outs.put(out).put(outbound(hop, "entry", o.flat))
        } else {
            if (o.fragment) setDialer(out, "fragment")
            outs.put(out)
        }
        outs.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        if (o.fragment) outs.put(JSONObject().put("tag", "fragment").put("protocol", "freedom").put("settings",
            JSONObject().put("fragment", JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20"))))
        if (o.adblock) outs.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        if (o.fastDns) outs.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))

        val inb = JSONArray().put(tunInbound(o.mtu))
        if (o.socksPort > 0) inb.put(socksInbound(o.socksPort))
        val cfg = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("stats", JSONObject())
            .put("dns", dnsConfig(dns, o.fastDns))
            .put("policy", policy())
            .put("inbounds", inb)
            .put("outbounds", outs)
        val rules = JSONArray()
        if (o.fastDns) rules.put(JSONObject().put("type", "field").put("inboundTag", JSONArray().put("tun"))
            .put("network", "tcp,udp").put("port", "53").put("outboundTag", "dns-out"))
        if (o.adblock) rules.put(JSONObject().put("type", "field")
            .put("domain", JSONArray(ADS.map { "domain:$it" })).put("outboundTag", "block"))
        if (rules.length() > 0) cfg.put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
        return cfg.toString()
    }

    /**
     * Newer Xray builds want {"address","port","id",...} directly in "settings"; the vnext / servers arrays were removed.
     * Older builds still need the arrays, so the app can build either layout.
     */
    private fun flatten(out: JSONObject) {
        val st = out.optJSONObject("settings") ?: return
        val first = st.optJSONArray("vnext")?.optJSONObject(0) ?: st.optJSONArray("servers")?.optJSONObject(0) ?: return
        val flat = JSONObject().put("address", first.opt("address")).put("port", first.opt("port"))
        first.optJSONArray("users")?.optJSONObject(0)?.let { u -> u.keys().forEach { k -> flat.put(k, u.get(k)) } }
        listOf("password", "method").forEach { k -> if (first.has(k)) flat.put(k, first.get(k)) }
        out.put("settings", flat)
    }

    private fun outbound(s: Server, tag: String, flat: Boolean = true): JSONObject {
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
        val out = JSONObject().put("tag", tag)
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
        if (s.proto in listOf("vless", "vmess", "trojan")) out.put("streamSettings", stream)
        if (flat && s.proto in listOf("vless", "vmess", "trojan", "socks", "ss")) flatten(out)
        return out
    }
}
