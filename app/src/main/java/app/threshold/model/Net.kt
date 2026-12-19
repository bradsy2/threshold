package app.threshold.model

import android.util.Base64
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

object Net {
    class Fetched(val title: String?, val servers: List<Server>, val used: Long, val total: Long, val expire: Long, val intervalH: Int, val announce: String?, val hint: String?)

    /** Downloads a subscription and reads provider headers: profile-title, subscription-userinfo, profile-update-interval. Call off the main thread. */
    fun fetch(url: String, ua: String = "Threshold/0.1", extra: Map<String, String> = emptyMap()): Fetched {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", ua)
        extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            val body = c.inputStream.bufferedReader().readText()
            val info = (c.getHeaderField("subscription-userinfo") ?: "").split(';').mapNotNull {
                val kv = it.trim().split('=')
                if (kv.size == 2) kv[0] to (kv[1].toDoubleOrNull()?.toLong() ?: 0L) else null
            }.toMap()
            val title = c.getHeaderField("profile-title")?.let {
                if (it.startsWith("base64:")) String(Base64.decode(it.removePrefix("base64:"), Base64.DEFAULT)) else it
            }
            val announce = c.getHeaderField("announce")?.let {
                if (it.startsWith("base64:")) String(Base64.decode(it.removePrefix("base64:"), Base64.DEFAULT)) else it
            }
            val hint = if (body.contains("proxies:")) "Провайдер отдал формат Clash. Смените User-Agent на v2rayNG" else null
            return Fetched(title, LinkParser.parseAll(body),
                (info["upload"] ?: 0L) + (info["download"] ?: 0L), info["total"] ?: 0L, info["expire"] ?: 0L,
                c.getHeaderField("profile-update-interval")?.toIntOrNull() ?: 24, announce, hint)
        } finally { c.disconnect() }
    }

    /** TCP connect time in ms, or null if unreachable. */
    fun ping(host: String, port: Int): Int? = try {
        val t = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(host, port), 2000) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) { null }
}
