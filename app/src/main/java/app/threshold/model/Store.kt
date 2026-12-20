package app.threshold.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Sub(
    val url: String, val title: String, val used: Long = 0, val total: Long = 0,
    val expire: Long = 0, val intervalH: Int = 24, val updated: Long = 0, val links: List<String> = emptyList(),
)

class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("threshold", Context.MODE_PRIVATE)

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

    var accent: Int
        get() = p.getInt("accent", 0)
        set(v) { p.edit().putInt("accent", v).apply() }

    var wallMode: Int
        get() = p.getInt("wall", 2)
        set(v) { p.edit().putInt("wall", v).apply() }

    var wallDim: Int
        get() = p.getInt("walldim", 35)
        set(v) { p.edit().putInt("walldim", v).apply() }

    /** Stable id of the chosen server (survives subscription refreshes and restarts). */
    var selectedId: String?
        get() = p.getString("selid", null)
        set(v) { p.edit().putString("selid", v).apply() }

    var lastServer: String?
        get() = p.getString("last", null)
        set(v) { p.edit().putString("last", v).apply() }

    var theme: Int
        get() = p.getInt("theme", 1)
        set(v) { p.edit().putInt("theme", v).apply() }

    var fragment: Boolean
        get() = p.getBoolean("frag", false)
        set(v) { p.edit().putBoolean("frag", v).apply() }

    var mtu: Int
        get() = p.getInt("mtu", 1500)
        set(v) { p.edit().putInt("mtu", v).apply() }

    /** Package names that bypass the VPN (split tunneling). */
    var bypass: Set<String>
        get() = p.getStringSet("bypass", emptySet())!!
        set(v) { p.edit().putStringSet("bypass", v).apply() }
}
