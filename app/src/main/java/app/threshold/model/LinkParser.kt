package app.threshold.model

import android.net.Uri
import android.util.Base64
import org.json.JSONObject

data class Server(
    val raw: String, val proto: String, val name: String,
    val host: String, val port: Int, val secret: String,
    val params: Map<String, String>,
)

/** Parses vless://, vmess://, trojan://, ss:// links and base64 subscriptions. */
object LinkParser {
    fun parseAll(text: String): List<Server> {
        var t = text.trim()
        if (!t.contains("://")) t = b64(t) ?: return emptyList()
        return t.split(Regex("\\s+")).mapNotNull(::parse).distinctBy { it.raw }
    }

    fun parse(link: String): Server? = try {
        when {
            link.startsWith("vless://") || link.startsWith("trojan://") -> {
                val u = Uri.parse(link)
                val q = u.queryParameterNames.associateWith { u.getQueryParameter(it) ?: "" }
                Server(link, u.scheme!!, u.fragment ?: u.host!!, u.host!!, u.port, u.userInfo ?: "", q)
            }
            link.startsWith("vmess://") -> {
                val o = JSONObject(b64(link.removePrefix("vmess://"))!!)
                Server(link, "vmess", o.optString("ps", o.getString("add")), o.getString("add"),
                    o.getString("port").toInt(), o.getString("id"),
                    mapOf("type" to o.optString("net", "tcp"),
                        "security" to if (o.optString("tls") == "tls") "tls" else "none",
                        "path" to o.optString("path"), "host" to o.optString("host"), "sni" to o.optString("sni")))
            }
            link.startsWith("ss://") -> {
                var r = link.removePrefix("ss://")
                val name = Uri.decode(r.substringAfter('#', ""))
                r = r.substringBefore('#').substringBefore('?')
                val (ui, hp) = if ('@' in r) r.substringBefore('@') to r.substringAfter('@')
                else b64(r)!!.let { it.substringBefore('@') to it.substringAfter('@') }
                val cred = if (':' in ui) ui else b64(ui)!!
                val host = hp.substringBeforeLast(':')
                Server(link, "ss", name.ifEmpty { host }, host, hp.substringAfterLast(':').toInt(),
                    cred.substringAfter(':'), mapOf("method" to cred.substringBefore(':')))
            }
            else -> null
        }
    } catch (e: Exception) { null }

    private fun b64(s: String): String? = try {
        String(Base64.decode(s.trim().replace('-', '+').replace('_', '/'), Base64.DEFAULT))
    } catch (e: Exception) { null }
}
