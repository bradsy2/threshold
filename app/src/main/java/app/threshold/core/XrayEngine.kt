package app.threshold.core

import android.content.Context
import android.provider.Settings
import android.system.Os
import android.util.Base64
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.security.MessageDigest

/**
 * Xray-core through libv2ray.aar (2dust/AndroidLibXrayLite), which CI puts into app/libs.
 * The library is called by reflection so the project compiles with any version of the AAR;
 * if the API differs, the error lists the methods that do exist.
 *
 * Data path: apps -> TUN (VpnService) -> Xray "tun" inbound -> outbound to the server.
 */
class XrayEngine(private val context: Context) : Engine {
    private var controller: Any? = null

    override fun start(configJson: String, tunFd: Int, protect: (Int) -> Boolean) {
        // Some builds read the TUN fd from this variable when the Go runtime starts.
        runCatching { Os.setenv("xray.tun.fd", tunFd.toString(), true) }
        val core = try { Class.forName("libv2ray.Libv2ray") } catch (e: ClassNotFoundException) {
            throw IllegalStateException("Ядро Xray не найдено: libv2ray.aar не попал в сборку")
        }
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "threshold"
        val key = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(id.toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        call(null, core, "initCoreEnv", context.filesDir.absolutePath, key)

        val cbType = Class.forName("libv2ray.CoreCallbackHandler")
        val handler = Proxy.newProxyInstance(cbType.classLoader, arrayOf(cbType)) { _, m, _ ->
            when (m.returnType) {
                java.lang.Long.TYPE -> 0L
                Integer.TYPE -> 0
                java.lang.Boolean.TYPE -> true
                else -> null
            }
        }
        val ctrl = call(null, core, "newCoreController", handler) ?: error("newCoreController вернул null")
        controller = ctrl
        call(ctrl, ctrl.javaClass, "startLoop", configJson, tunFd)
    }

    override fun stop() {
        controller?.let { c -> runCatching { call(c, c.javaClass, "stopLoop") } }
        controller = null
    }

    override fun measureDelay(url: String): Long {
        val c = controller ?: return -1L
        if (c.javaClass.methods.none { it.name == "measureDelay" }) return -1L
        return (call(c, c.javaClass, "measureDelay", url) as Number).toLong()
    }

    override fun queryStats(tag: String, direction: String): Long {
        val c = controller ?: return 0L
        return (call(c, c.javaClass, "queryStats", tag, direction) as Number).toLong()
    }

    /** Calls a public method by name; extra trailing arguments are dropped if the method takes fewer. */
    private fun call(owner: Any?, type: Class<*>, name: String, vararg args: Any?): Any? {
        val ms = type.methods.filter { it.name == name }
        val m = ms.firstOrNull { it.parameterCount == args.size }
            ?: ms.filter { it.parameterCount < args.size }.maxByOrNull { it.parameterCount }
            ?: throw IllegalStateException("В libv2ray нет метода $name. Есть: " +
                type.methods.map { it.name }.distinct().sorted().joinToString())
        val conv = m.parameterTypes.mapIndexed { i, t ->
            val a = args[i]
            when {
                a is Number && t == java.lang.Long.TYPE -> a.toLong()
                a is Number && t == Integer.TYPE -> a.toInt()
                else -> a
            }
        }
        try { return m.invoke(owner, *conv.toTypedArray()) }
        catch (e: InvocationTargetException) { throw e.targetException }
    }
}
