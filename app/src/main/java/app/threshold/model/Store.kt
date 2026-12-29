package app.threshold.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Sub(
    val url: String, val title: String, val used: Long = 0, val total: Long = 0,
    val expire: Long = 0, val intervalH: Int = 24, val updated: Long = 0, val links: List<String> = emptyList(),
)

data class Session(val start: Long, val end: Long, val server: String, val down: Long, val up: Long)

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("threshold", Context.MODE_PRIVATE)
    private fun getB(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun putB(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    private fun getI(k: String, d: Int) = p.getInt(k, d)
    private fun putI(k: String, v: Int) = p.edit().putInt(k, v).apply()
    private fun getSet(k: String): Set<String> = p.getStringSet(k, emptySet())!!.toSet()
    private fun putSet(k: String, v: Set<String>) = p.edit().putStringSet(k, v).apply()

    fun loadSubs(): List<Sub> = try {
        val a = JSONArray(p.getString("subs", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it); val l = o.getJSONArray("links")
            Sub(o.getString("url"), o.getString("title"), o.getLong("used"), o.getLong("total"),
                o.getLong("expire"), o.getInt("h"), o.getLong("t"), (0 until l.length()).map(l::getString))
        }
    } catch (e: Exception) { emptyList() }

    fun saveSubs(s: List<Sub>) = p.edit().putString("subs", JSONArray(s.map {
        JSONObject().put("url", it.url).put("title", it.title).put("used", it.used).put("total", it.total)
            .put("expire", it.expire).put("h", it.intervalH).put("t", it.updated).put("links", JSONArray(it.links))
    }).toString()).apply()

    var userAgent: String
        get() = p.getString("ua", "Threshold/0.1")!!
        set(v) { p.edit().putString("ua", v.ifBlank { "Threshold/0.1" }).apply() }
    var fragment: Boolean
        get() = getB("frag", false)
        set(v) = putB("frag", v)
    var mtu: Int
        get() = getI("mtu", 0)
        set(v) = putI("mtu", v)
    var theme: Int
        get() = getI("theme", 1)
        set(v) = putI("theme", v)
    var accent: Int
        get() = getI("accent", 0)
        set(v) = putI("accent", v)
    var wallMode: Int
        get() = getI("wall", 0)
        set(v) = putI("wall", v)
    var wallDim: Int
        get() = getI("walldim", 40)
        set(v) = putI("walldim", v)
    /** Quick Settings tile: true = a tap opens Threshold, false = a tap switches the VPN. */
    var tileOpensApp: Boolean
        get() = getB("tileopen", true)
        set(v) = putB("tileopen", v)
    /** The core answers DNS itself: cached, IPv4 only (no AAAA answers, so no stalls on IPv6-less servers). */
    var fastDns: Boolean
        get() = getB("fastdns", false)
        set(v) = putB("fastdns", v)
    var downloaderCode: String
        get() = p.getString("dlcode", "") ?: ""
        set(v) { p.edit().putString("dlcode", v).apply() }
    var onboarded: Boolean
        get() = getB("onboarded", false)
        set(v) = putB("onboarded", v)
    var lastUpdateCheck: Long
        get() = p.getLong("updcheck", 0L)
        set(v) { p.edit().putLong("updcheck", v).apply() }
    var selectedId: String?
        get() = p.getString("selid", null)
        set(v) { p.edit().putString("selid", v).apply() }
    var lastServer: String?
        get() = p.getString("last", null)
        set(v) { p.edit().putString("last", v).apply() }
    var hop: String?
        get() = p.getString("hop", null)
        set(v) { p.edit().putString("hop", v).apply() }

    /** 0 = everything through VPN, 1 = selected apps bypass, 2 = only selected apps use VPN. */
    var splitMode: Int
        get() = getI("split", 1)
        set(v) = putI("split", v)
    var bypass: Set<String>
        get() = getSet("bypass")
        set(v) = putSet("bypass", v)
    var onlyApps: Set<String>
        get() = getSet("only")
        set(v) = putSet("only", v)
    var autoApps: Set<String>
        get() = getSet("autoapps")
        set(v) = putSet("autoapps", v)
    var favs: Set<String>
        get() = getSet("favs")
        set(v) = putSet("favs", v)

    var killMode: Int
        get() = getI("kill", 0)
        set(v) = putI("kill", v)
    var profile: Int
        get() = getI("profile", 0)
        set(v) = putI("profile", v)
    var ipv6Guard: Boolean
        get() = getB("v6guard", true)
        set(v) = putB("v6guard", v)
    var adblock: Boolean
        get() = getB("adblock", false)
        set(v) = putB("adblock", v)
    var autoBest: Boolean
        get() = getB("autobest", false)
        set(v) = putB("autobest", v)
    var hopOn: Boolean
        get() = getB("hopon", false)
        set(v) = putB("hopon", v)
    var autoWifi: Boolean
        get() = getB("autowifi", false)
        set(v) = putB("autowifi", v)
    var autoMobile: Boolean
        get() = getB("automobile", false)
        set(v) = putB("automobile", v)
    var autoRestore: Boolean
        get() = getB("autorestore", false)
        set(v) = putB("autorestore", v)
    /** The user last asked for the VPN to be on (used to restore it after network loss). */
    var wantOn: Boolean
        get() = getB("wanton", false)
        set(v) = putB("wanton", v)

    private fun day() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /** Remembers the subscription's used traffic once per day, to show history and forecast. */
    fun recordUsage(key: String, used: Long) {
        val m = usage(key).toMutableList()
        val d = day()
        val i = m.indexOfFirst { it.first == d }
        if (i >= 0) m[i] = d to used else m.add(d to used)
        p.edit().putString("usage_$key", m.takeLast(40).joinToString(",") { "${it.first}:${it.second}" }).apply()
    }

    fun usage(key: String): List<Pair<String, Long>> =
        (p.getString("usage_$key", "") ?: "").split(',').filter { it.contains(':') }
            .map { it.substringBefore(':') to (it.substringAfter(':').toLongOrNull() ?: 0L) }

    fun history(): List<Session> = try {
        val a = JSONArray(p.getString("hist", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Session(o.getLong("s"), o.getLong("e"), o.getString("n"), o.getLong("d"), o.getLong("u"))
        }
    } catch (e: Exception) { emptyList() }

    fun addSession(s: Session) {
        val l = (listOf(s) + history()).take(50)
        p.edit().putString("hist", JSONArray(l.map {
            JSONObject().put("s", it.start).put("e", it.end).put("n", it.server).put("d", it.down).put("u", it.up)
        }).toString()).apply()
    }
}
