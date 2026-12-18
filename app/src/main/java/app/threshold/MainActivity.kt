package app.threshold

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.threshold.model.*
import app.threshold.vpn.State
import app.threshold.vpn.ThresholdVpnService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val store by lazy { Store(this) }
    private var subs by mutableStateOf(listOf<Sub>())
    private var selected by mutableStateOf<String?>(null)
    private var pings by mutableStateOf(mapOf<String, Int?>())
    private var showApps by mutableStateOf(false)
    private var showUa by mutableStateOf(false)

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn()
    }
    private val scanner = registerForActivityResult(ScanContract()) { r -> r.contents?.let(::addFrom) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        subs = store.loadSubs()
        selected = subs.flatMap { it.links }.firstOrNull()
        if (savedInstanceState == null) intent?.data?.toString()?.let(::addFrom)
        val now = System.currentTimeMillis()
        subs.filter { it.url.isNotEmpty() && now - it.updated > it.intervalH * 3_600_000L }.forEach { addSub(it.url) }
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let(::addFrom)
    }

    @Composable
    private fun Screen() {
        val on by State.connected.collectAsState()
        val err by State.error.collectAsState()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Threshold", style = MaterialTheme.typography.headlineSmall)
            Button(onClick = { if (on) stopVpn() else connect() }, Modifier.fillMaxWidth()) {
                Text(if (on) "Отключить" else "Подключить")
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    scanner.launch(ScanOptions().setBeepEnabled(false).setPrompt("Наведите камеру на QR-код"))
                }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("QR", maxLines = 1, fontSize = 13.sp) }
                OutlinedButton(onClick = {
                    val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cb.primaryClip?.getItemAt(0)?.text?.toString()?.let(::addFrom)
                }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Буфер", maxLines = 1, fontSize = 13.sp) }
                OutlinedButton(onClick = ::pingAll, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Пинг", maxLines = 1, fontSize = 13.sp) }
                OutlinedButton(onClick = ::selectBest, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Лучший", maxLines = 1, fontSize = 13.sp) }
            }
            OutlinedButton(onClick = { showApps = true }, Modifier.fillMaxWidth()) {
                Text("Приложения мимо VPN (${store.bypass.size})")
            }
            OutlinedButton(onClick = { showUa = true }, Modifier.fillMaxWidth()) { Text("User-Agent подписки: ${store.userAgent}", maxLines = 1) }
            if (subs.isEmpty()) Text("Добавьте подписку (ссылка или QR) или отдельный сервер.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                subs.forEach { sub ->
                    item(key = "h" + sub.url + sub.title) {
                        Column(Modifier.fillMaxWidth().clickable(enabled = sub.url.isNotEmpty()) { addSub(sub.url) }.padding(top = 8.dp)) {
                            Text(sub.title, style = MaterialTheme.typography.titleMedium)
                            if (sub.total > 0) {
                                Text("${gb(sub.used)} из ${gb(sub.total)}" +
                                    if (sub.expire > 0) ", до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                                    style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(progress = { (sub.used.toFloat() / sub.total).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                            }
                        }
                    }
                    items(sub.links.mapNotNull(LinkParser::parse), key = { it.raw }) { s ->
                        Card(Modifier.fillMaxWidth().clickable { selected = s.raw }) {
                            Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (s.raw == selected) "✓ ${s.name}" else s.name)
                                    Text("${s.proto}, ${s.host}:${s.port}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (pings.containsKey(s.raw)) Text(pings[s.raw]?.let { "$it мс" } ?: "нет ответа")
                            }
                        }
                    }
                }
            }
        }
        if (showApps) AppsDialog()
        if (showUa) UaDialog()
    }

    @Composable
    private fun AppsDialog() {
        val pm = packageManager
        val apps = remember {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.sortedBy { it.second }
        }
        var chosen by remember { mutableStateOf(store.bypass) }
        AlertDialog(
            onDismissRequest = { showApps = false },
            title = { Text("Приложения мимо VPN") },
            confirmButton = { TextButton(onClick = { store.bypass = chosen; showApps = false }) { Text("Готово") } },
            text = {
                LazyColumn {
                    items(apps) { (pkg, name) ->
                        Row(Modifier.fillMaxWidth().clickable { chosen = if (pkg in chosen) chosen - pkg else chosen + pkg },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = pkg in chosen, onCheckedChange = null)
                            Text(name, Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
        )
    }

    @Composable
    private fun UaDialog() {
        var text by remember { mutableStateOf(store.userAgent) }
        AlertDialog(
            onDismissRequest = { showUa = false },
            title = { Text("User-Agent подписки") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Некоторые провайдеры отдают подписку только известным клиентам. Укажите значение из инструкции провайдера.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store.userAgent = text; showUa = false
                    subs.filter { it.url.isNotEmpty() }.forEach { addSub(it.url) }
                }) { Text("Сохранить") }
            },
        )
    }

    private fun gb(b: Long) = "%.1f ГБ".format(b / 1_073_741_824.0)

    /** Accepts a subscription URL, a deeplink like threshold://add/https://..., or plain links / base64 text. */
    private fun addFrom(text: String) {
        val t = text.trim()
        val url = Regex("^\\w+://(?:add|import)/(https?://.+)$").find(t)?.groupValues?.get(1)
            ?: t.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (url != null) addSub(url) else {
            val links = LinkParser.parseAll(t).map { it.raw }
            if (links.isEmpty()) { State.error.value = "Ссылки не распознаны"; return }
            val manual = subs.firstOrNull { it.url.isEmpty() } ?: Sub("", "Вручную")
            upsert(manual.copy(links = (manual.links + links).distinct()))
        }
    }

    private fun addSub(url: String) = Thread {
        try {
            val r = Net.fetch(url, store.userAgent)
            runOnUiThread {
                upsert(Sub(url, r.title ?: Uri.parse(url).host ?: "Подписка", r.used, r.total, r.expire,
                    r.intervalH, System.currentTimeMillis(), r.servers.map { it.raw }))
            }
        } catch (e: Exception) { runOnUiThread { State.error.value = "Подписка: ${e.message}" } }
    }.start()

    private fun upsert(sub: Sub) {
        subs = if (subs.any { it.url == sub.url }) subs.map { if (it.url == sub.url) sub else it } else subs + sub
        if (selected == null || subs.none { selected in it.links }) selected = sub.links.firstOrNull()
        store.saveSubs(subs)
    }

    private fun allServers() = subs.flatMap { it.links.mapNotNull(LinkParser::parse) }

    private fun pingAll() = allServers().forEach { s ->
        Thread { val ms = Net.ping(s.host, s.port); runOnUiThread { pings = pings + (s.raw to ms) } }.start()
    }

    private fun selectBest() {
        pings.filterValues { it != null }.minByOrNull { it.value!! }?.let { selected = it.key } ?: pingAll()
    }

    private fun connect() {
        if (selected == null) return
        val prepare = VpnService.prepare(this)
        if (prepare != null) vpnPermission.launch(prepare) else startVpn()
    }

    private fun startVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .putExtra(ThresholdVpnService.EXTRA_LINK, selected))

    private fun stopVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .setAction(ThresholdVpnService.ACTION_STOP))
}
