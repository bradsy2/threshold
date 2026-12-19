package app.threshold.core

import app.threshold.model.Server
import org.json.JSONArray
import org.json.JSONObject

/** Builds an Xray-core JSON config: local SOCKS inbound -> selected server. */
object XrayConfig {
    const val SOCKS_PORT = 10808

    fun build(s: Server, dns: String = "1.1.1.1", fragment: Boolean = false, mtu: Int = 1500): String {
        val p = s.params
        val net = p["type"] ?: "tcp"
        val sec = p["security"] ?: "none"
        val sni = p["sni"]?.ifEmpty { null } ?: p["host"]?.ifEmpty { null } ?: s.host

        val stream = JSONObject().put("network", net).put("security", sec)
        when (sec) {
            "tls" -> stream.put("tlsSettings", JSONObject().put("serverName", sni))
            "reality" -> stream.put("realitySettings", JSONObject()
                .put("serverName", sni).put("publicKey", p["pbk"] ?: "").put("shortId", p["sid"] ?: "")
                .put("fingerprint", p["fp"] ?: "chrome").put("spiderX", p["spx"] ?: ""))
        }
        when (net) {
            "ws" -> stream.put("wsSettings", JSONObject().put("path", p["path"] ?: "/")
                .put("headers", JSONObject().put("Host", p["host"] ?: sni)))
            "grpc" -> stream.put("grpcSettings", JSONObject().put("serviceName", p["serviceName"] ?: ""))
        }

        val server = JSONObject().put("address", s.host).put("port", s.port)
        val out = JSONObject().put("tag", "proxy")
        when (s.proto) {
            "vless" -> out.put("protocol", "vless").put("settings", JSONObject().put("vnext", JSONArray().put(
                server.put("users", JSONArray().put(JSONObject().put("id", s.secret)
                    .put("encryption", "none").put("flow", p["flow"] ?: ""))))))
            "vmess" -> out.put("protocol", "vmess").put("settings", JSONObject().put("vnext", JSONArray().put(
                server.put("users", JSONArray().put(JSONObject().put("id", s.secret).put("security", "auto"))))))
            "trojan" -> out.put("protocol", "trojan").put("settings", JSONObject().put("servers",
                JSONArray().put(server.put("password", s.secret))))
            else -> out.put("protocol", "shadowsocks").put("settings", JSONObject().put("servers",
                JSONArray().put(server.put("method", p["method"] ?: "aes-256-gcm").put("password", s.secret))))
        }
        if (fragment) stream.put("sockopt", JSONObject().put("dialerProxy", "fragment"))
        if (s.proto != "ss") out.put("streamSettings", stream)

        val inbound = JSONObject().put("tag", "tun").put("protocol", "tun")
            .put("settings", JSONObject().put("name", "xray0").put("MTU", mtu).put("userLevel", 0))
            .put("sniffing", JSONObject().put("enabled", true)
                .put("destOverride", JSONArray().put("http").put("tls").put("quic")))
        return JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put("dns", JSONObject().put("servers", JSONArray().put(dns)))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(out).put(JSONObject().put("tag", "direct").put("protocol", "freedom")).also {
                if (fragment) it.put(JSONObject().put("tag", "fragment").put("protocol", "freedom").put("settings",
                    JSONObject().put("fragment", JSONObject().put("packets", "tlshello").put("length", "100-200").put("interval", "10-20"))))
            })
            .toString()
    }
}
