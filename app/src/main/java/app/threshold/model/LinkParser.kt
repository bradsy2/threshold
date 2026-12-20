package app.threshold.model

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class Server(
    val raw: String, val proto: String, val name: String,
    val host: String, val port: Int, val secret: String,
    val params: Map<String, String>,
)

/**
 * Parses proxy keys: vless, vmess (JSON and URI form), trojan, ss (SIP002, legacy, 2022), socks, wireguard,
 * hysteria2/hy2, tuic and full Xray JSON configs; also base64 and multi-line subscriptions.
 */
object LinkParser {
    fun parseAll(text: String): List<Server> {
        var t = text.trim()
        if (!t.startsWith("[") && !t.startsWith("{") && !t.contains("://")) t = b64(t)?.trim() ?: return emptyList()
        if (t.startsWith("[") || t.startsWith("{")) return parseJson(t)
        return t.split(Regex("\\s+")).mapNotNull(::parse).distinctBy { it.raw }
    }

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Server>()

    fun parse(link: String): Server? = cache[link] ?: parseUncached(link)?.also { cache[link] = it }

    private fun parseUncached(link: String): Server? = try {
        when {
            link.startsWith("{") -> parseJson(link).firstOrNull()
            link.startsWith("vless://") || link.startsWith("trojan://") -> uriProxy(link)
            link.startsWith("vmess://") -> vmess(link)
            link.startsWith("ss://") -> ss(link)
            link.startsWith("socks://") || link.startsWith("socks5://") || link.startsWith("socks4://") -> socks(link)
            link.startsWith("wireguard://") || link.startsWith("wg://") -> wireguard(link)
            link.startsWith("hysteria2://") || link.startsWith("hy2://") -> hysteria2(link)
            link.startsWith("tuic://") -> tuic(link)
            else -> null
        }
    } catch (e: Exception) { null }

    private fun query(u: Uri) = u.queryParameterNames.associateWith { u.getQueryParameter(it) ?: "" }
    private fun hostOf(u: Uri) = u.host!!.trim('[', ']')
    private fun nameOf(u: Uri, d: String) = u.fragment?.takeIf { it.isNotEmpty() } ?: d
    private fun portOf(u: Uri, def: Int) = if (u.port > 0) u.port else def

    private fun uriProxy(link: String): Server {
        val u = Uri.parse(link); val h = hostOf(u)
        return Server(link, u.scheme!!, nameOf(u, h), h, portOf(u, 443), u.userInfo ?: "", query(u))
    }

    private fun vmess(link: String): Server {
        val body = link.removePrefix("vmess://")
        if ('@' in body.substringBefore('?').substringBefore('#')) return uriProxy(link)
        val o = JSONObject(b64(body.substringBefore('#'))!!)
        val add = o.getString("add")
        return Server(link, "vmess", o.optString("ps", add).ifEmpty { add }, add, o.get("port").toString().toInt(), o.getString("id"),
            mapOf("type" to o.optString("net", "tcp").ifEmpty { "tcp" },
                "security" to if (o.optString("tls") == "tls") "tls" else "none",
                "path" to o.optString("path"), "host" to o.optString("host"), "sni" to o.optString("sni"),
                "alpn" to o.optString("alpn"), "fp" to o.optString("fp"),
                "scy" to o.optString("scy", "auto").ifEmpty { "auto" }))
    }

    private fun ss(link: String): Server {
        var r = link.removePrefix("ss://")
        val name = Uri.decode(r.substringAfter('#', ""))
        r = r.substringBefore('#')
        val plugin = if ('?' in r) Uri.parse("x://h?" + r.substringAfter('?')).getQueryParameter("plugin") else null
        r = r.substringBefore('?').trimEnd('/')
        val (ui, hp) = if ('@' in r) r.substringBeforeLast('@') to r.substringAfterLast('@')
        else b64(r)!!.let { it.substringBeforeLast('@') to it.substringAfterLast('@') }
        val dui = Uri.decode(ui)
        val cred = if (':' in dui) dui else b64(ui)!!
        val host = hp.substringBeforeLast(':').trim('[', ']')
        val params = mutableMapOf("method" to cred.substringBefore(':'))
        plugin?.let { params["plugin"] = it }
        return Server(link, "ss", name.ifEmpty { host }, host, hp.substringAfterLast(':').toInt(), cred.substringAfter(':'), params)
    }

    private fun socks(link: String): Server {
        val u = Uri.parse(link.replace("socks5://", "socks://").replace("socks4://", "socks://")); val h = hostOf(u)
        val ui = u.userInfo?.let { if (':' in it) it else (b64(it) ?: it) } ?: ""
        return Server(link, "socks", nameOf(u, h), h, portOf(u, 1080), ui, emptyMap())
    }

    private fun wireguard(link: String): Server {
        val u = Uri.parse(link.replace("wg://", "wireguard://")); val h = hostOf(u)
        return Server(link, "wireguard", nameOf(u, h), h, portOf(u, 51820), u.userInfo ?: "",
            query(u).mapKeys { it.key.lowercase() })
    }

    private fun hysteria2(link: String): Server {
        val u = Uri.parse(link.replace("hy2://", "hysteria2://")); val h = hostOf(u)
        val port = if (u.port > 0) u.port else
            u.encodedAuthority?.substringAfterLast(':', "")?.substringBefore(',')?.substringBefore('-')?.toIntOrNull() ?: 443
        return Server(link, "hysteria2", nameOf(u, h), h, port, u.userInfo ?: "", query(u))
    }

    private fun tuic(link: String): Server {
        val u = Uri.parse(link); val h = hostOf(u)
        return Server(link, "tuic", nameOf(u, h), h, portOf(u, 443), u.userInfo ?: "", query(u))
    }

    /** A subscription may be a full Xray config, a sing-box config, or an array of them. */
    private fun parseJson(t: String): List<Server> = try {
        val arr = if (t.startsWith("[")) JSONArray(t) else JSONArray().put(JSONObject(t))
        (0 until arr.length()).flatMap { i ->
            val o = arr.optJSONObject(i) ?: return@flatMap emptyList<Server>()
            val ob = o.optJSONArray("outbounds") ?: return@flatMap emptyList<Server>()
            val outs = (0 until ob.length()).map { ob.getJSONObject(it) }
            if (outs.any { it.has("type") && !it.has("protocol") }) outs.mapNotNull(::fromSingbox)
            else {
                val first = outs.firstOrNull { it.optString("tag") == "proxy" } ?: outs.firstOrNull()
                    ?: return@flatMap emptyList<Server>()
                val st = first.optJSONObject("settings")
                val e = st?.optJSONArray("vnext")?.optJSONObject(0) ?: st?.optJSONArray("servers")?.optJSONObject(0) ?: st
                val host = e?.optString("address") ?: ""
                val name = o.optString("remarks").ifEmpty { "${first.optString("protocol")} $host" }
                listOf(Server(o.toString(), "json", name, host, e?.optInt("port") ?: 0, "", emptyMap()))
            }
        }
    } catch (e: Exception) { emptyList() }

    /** Converts a sing-box outbound into a standard key so the rest of the app treats it like any other. */
    private fun fromSingbox(o: JSONObject): Server? {
        val host = o.optString("server")
        val port = o.optInt("server_port")
        if (host.isEmpty() || port == 0) return null
        val q = mutableMapOf<String, String>()
        o.optJSONObject("tls")?.takeIf { it.optBoolean("enabled") }?.let { tls ->
            val reality = tls.optJSONObject("reality")
            q["security"] = if (reality?.optBoolean("enabled") == true) "reality" else "tls"
            q["sni"] = tls.optString("server_name")
            q["fp"] = tls.optJSONObject("utls")?.optString("fingerprint") ?: ""
            q["pbk"] = reality?.optString("public_key") ?: ""
            q["sid"] = reality?.optString("short_id") ?: ""
            tls.optJSONArray("alpn")?.let { a -> q["alpn"] = (0 until a.length()).joinToString(",") { a.getString(it) } }
            if (tls.optBoolean("insecure")) { q["allowInsecure"] = "1"; q["insecure"] = "1" }
        }
        o.optJSONObject("transport")?.let { tr ->
            q["type"] = tr.optString("type", "tcp")
            q["path"] = tr.optString("path")
            q["host"] = tr.optJSONObject("headers")?.optString("Host") ?: ""
            q["serviceName"] = tr.optString("service_name")
        }
        q["flow"] = o.optString("flow")
        val type = o.optString("type")
        val secret = when (type) {
            "vless", "vmess" -> o.optString("uuid")
            "trojan", "hysteria2" -> o.optString("password")
            "shadowsocks" -> o.optString("method") + ":" + o.optString("password")
            "socks" -> (o.optString("username") + ":" + o.optString("password")).trim(':')
            else -> return null
        }
        val proto = if (type == "shadowsocks") "ss" else type
        return parse(link(proto, secret, host, port, q, o.optString("tag").ifEmpty { host }))
    }

    private fun link(proto: String, secret: String, host: String, port: Int, q: Map<String, String>, name: String): String {
        val h = if (':' in host) "[$host]" else host
        val ui = if (secret.isEmpty()) "" else Uri.encode(secret) + "@"
        val qs = q.filter { it.value.isNotEmpty() }.entries.joinToString("&") { "${it.key}=${Uri.encode(it.value)}" }
        return "$proto://$ui$h:$port" + (if (qs.isEmpty()) "" else "?$qs") + "#" + Uri.encode(name)
    }

    private fun b64(s: String): String? = try {
        String(Base64.decode(s.trim().replace('-', '+').replace('_', '/'), Base64.DEFAULT))
    } catch (e: Exception) { null }
}

/** Stable identity of a server: survives subscription refreshes that change the raw link. */
fun Server.stableId() = "$proto|$host|$port|$name"
