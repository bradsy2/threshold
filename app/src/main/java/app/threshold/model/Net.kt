package app.threshold.model

import android.util.Base64
import app.threshold.vpn.State
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

object Net {
    class Fetched(val title: String?, val servers: List<Server>, val used: Long, val total: Long, val expire: Long,
                  val intervalH: Int, val announce: String?, val hint: String?)

    class IpInfo(val ip: String, val place: String, val org: String, val flags: List<String>, val bad: Boolean)

    class Speed(val down: Double, val up: Double, val ping: Int)

    /** Downloads a subscription and reads provider headers. Call off the main thread. */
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
        Socket().use { it.connect(InetSocketAddress(host, port), 1200) }
        ((System.nanoTime() - t) / 1_000_000).toInt()
    } catch (e: Exception) { null }

    /** Local SOCKS inbound of the running core: requests through it leave via the VPN server. */
    fun proxy(): Proxy? = State.socksPort.takeIf { it > 0 }?.let { Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", it)) }

    private fun open(url: String, proxy: Proxy?, connectMs: Int = 8000, readMs: Int = 10000): HttpURLConnection {
        val c = (if (proxy != null) URL(url).openConnection(proxy) else URL(url).openConnection()) as HttpURLConnection
        c.connectTimeout = connectMs; c.readTimeout = readMs
        c.setRequestProperty("User-Agent", "Threshold/0.1")
        return c
    }

    private fun text(url: String, proxy: Proxy?): String {
        val c = open(url, proxy, 3500, 4500)
        try { return c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }

    private val lookup = java.util.concurrent.Executors.newCachedThreadPool()

    /** Basic IP and place. Three providers are asked at once and the first answer wins, so a slow or blocked one cannot stall the check. */
    fun ipQuick(proxy: Proxy?): IpInfo? {
        val tasks = listOf(
            java.util.concurrent.Callable<IpInfo> { cfTrace(proxy) ?: throw IllegalStateException("no data") },
            java.util.concurrent.Callable<IpInfo> { ipwho(proxy) ?: throw IllegalStateException("no data") },
            java.util.concurrent.Callable<IpInfo> { ipify(proxy) ?: throw IllegalStateException("no data") })
        return try { lookup.invokeAny(tasks, 5, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { null }
    }

    /** Adds reputation flags (datacenter, VPN, Tor, abuse). Slower, so it only refines an already shown result. */
    fun ipDetails(proxy: Proxy?): IpInfo? = ipapi(proxy)

    private fun ipify(proxy: Proxy?): IpInfo? = try {
        val o = JSONObject(text("https://api.ipify.org?format=json", proxy))
        IpInfo(o.getString("ip"), "", "", emptyList(), false)
    } catch (e: Exception) { null }

    private fun cfTrace(proxy: Proxy?): IpInfo? = try {
        val m = text("https://1.1.1.1/cdn-cgi/trace", proxy).lines().filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        IpInfo(m["ip"] ?: error("no ip"), m["loc"] ?: "", "", emptyList(), false)
    } catch (e: Exception) { null }

    private fun ipapi(proxy: Proxy?): IpInfo? = try {
        val o = JSONObject(text("https://api.ipapi.is/", proxy))
        val loc = o.optJSONObject("location")
        val place = listOf(loc?.optString("country") ?: "", loc?.optString("city") ?: "").filter { it.isNotEmpty() }.joinToString(", ")
        val org = o.optJSONObject("company")?.optString("name")?.takeIf { it.isNotEmpty() } ?: o.optJSONObject("asn")?.optString("org") ?: ""
        val flags = mutableListOf<String>()
        if (o.optBoolean("is_datacenter")) flags.add("дата-центр")
        if (o.optBoolean("is_vpn")) flags.add("VPN")
        if (o.optBoolean("is_proxy")) flags.add("прокси")
        if (o.optBoolean("is_tor")) flags.add("Tor")
        if (o.optBoolean("is_abuser")) flags.add("плохая репутация")
        IpInfo(o.getString("ip"), place, org, flags, o.optBoolean("is_abuser") || o.optBoolean("is_tor"))
    } catch (e: Exception) { null }

    private fun ipwho(proxy: Proxy?): IpInfo? = try {
        val o = JSONObject(text("https://ipwho.is/", proxy))
        IpInfo(o.getString("ip"), listOf(o.optString("country"), o.optString("city")).filter { it.isNotEmpty() }.joinToString(", "),
            o.optJSONObject("connection")?.optString("isp") ?: "", emptyList(), false)
    } catch (e: Exception) { null }

    /** Speed test against Cloudflare; [proxy] = null measures the direct connection (this app is outside the VPN). */
    fun speedTest(proxy: Proxy?, step: (String) -> Unit): Speed? = try {
        step("Пинг…")
        val t0 = System.nanoTime()
        open("https://speed.cloudflare.com/__down?bytes=0", proxy).also { c -> c.inputStream.use { it.readBytes() }; c.disconnect() }
        val ping = ((System.nanoTime() - t0) / 1_000_000).toInt()
        step("Загрузка…")
        val c = open("https://speed.cloudflare.com/__down?bytes=40000000", proxy)
        var total = 0L
        val buf = ByteArray(65536)
        val start = System.nanoTime()
        c.inputStream.use { s ->
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                total += n
                if (System.nanoTime() - start > 8_000_000_000L) break
            }
        }
        c.disconnect()
        val down = total * 8.0 / ((System.nanoTime() - start) / 1e9) / 1e6
        step("Отдача…")
        val data = ByteArray(6_000_000)
        val u = open("https://speed.cloudflare.com/__up", proxy)
        u.requestMethod = "POST"; u.doOutput = true; u.setFixedLengthStreamingMode(data.size)
        val us = System.nanoTime()
        u.outputStream.use { it.write(data) }
        u.inputStream.use { it.readBytes() }
        u.disconnect()
        val up = data.size * 8.0 / ((System.nanoTime() - us) / 1e9) / 1e6
        Speed(down, up, ping)
    } catch (e: Exception) { null }

    /** True if the device has a global IPv6 address on a non-VPN interface. */
    fun hasGlobalIpv6(): Boolean = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") && !it.name.startsWith("xray") }
            .flatMap { it.inetAddresses.toList() }
            .any { a -> a is java.net.Inet6Address && !a.isLinkLocalAddress && !a.isLoopbackAddress && (a.address[0].toInt() and 0xFE) != 0xFC }
    } catch (e: Exception) { false }
}
