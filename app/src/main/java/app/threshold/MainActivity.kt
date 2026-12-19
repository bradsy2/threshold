package app.threshold

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.threshold.model.*
import app.threshold.vpn.State
import app.threshold.vpn.ThresholdVpnService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

private val Bg = Color(0xFF0A0714)
private val Sf = Color(0xFF151026)
private val Tx = Color(0xFFEEEAFF)
private val Mu = Color(0xFF9B93C7)
private val Ac = Color(0xFF9D7BFF)
private val Ln = Color(0xFF2D2455)
private val Bad = Color(0xFFFF8FA3)
private val Scheme = darkColorScheme(
    primary = Ac, onPrimary = Bg, background = Bg, onBackground = Tx, surface = Sf, onSurface = Tx,
    onSurfaceVariant = Mu, outline = Ln, error = Bad, surfaceContainerHigh = Sf,
)

class MainActivity : ComponentActivity() {
    private val store by lazy { Store(this) }
    private var subs by mutableStateOf(listOf<Sub>())
    private var selected by mutableStateOf<String?>(null)
    private var pings by mutableStateOf(mapOf<String, Int?>())
    private var showApps by mutableStateOf(false)
    private var showUa by mutableStateOf(false)
    private var bypassN by mutableIntStateOf(0)
    private var ua by mutableStateOf("")

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn()
    }
    private val scanner = registerForActivityResult(ScanContract()) { r -> r.contents?.let(::addFrom) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        subs = store.loadSubs()
        selected = subs.flatMap { it.links }.firstOrNull()
        bypassN = store.bypass.size
        ua = store.userAgent
        if (savedInstanceState == null) intent?.data?.toString()?.let(::addFrom)
        val now = System.currentTimeMillis()
        subs.filter { it.url.isNotEmpty() && now - it.updated > it.intervalH * 3_600_000L }.forEach { addSub(it.url) }
        setContent { MaterialTheme(colorScheme = Scheme) { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let(::addFrom)
    }

    // ---------- UI ----------

    @Composable
    private fun Root() {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> Home { tab = 1 }
                    1 -> Servers { tab = 2 }
                    2 -> AddScreen { tab = 1 }
                    else -> SettingsScreen()
                }
            }
            NavBar(tab) { tab = it }
        }
        if (showApps) AppsDialog()
        if (showUa) UaDialog()
    }

    @Composable
    private fun NavBar(sel: Int, onSel: (Int) -> Unit) {
        val items = listOf("Главная" to Icons.Filled.Home, "Серверы" to Icons.Filled.Menu,
            "Добавить" to Icons.Filled.Add, "Настройки" to Icons.Filled.Settings)
        Column(Modifier.background(Sf)) {
            HorizontalDivider(color = Ln)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp)) {
                items.forEachIndexed { i, (label, icon) ->
                    val c = if (i == sel) Ac else Mu
                    Column(Modifier.weight(1f).clickable { onSel(i) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
                        Text(label, color = c, fontSize = 12.sp, fontWeight = if (i == sel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }

    @Composable
    private fun Home(goServers: () -> Unit) {
        val on by State.connected.collectAsState()
        val err by State.error.collectAsState()
        var secs by remember { mutableIntStateOf(0) }
        LaunchedEffect(on) { secs = 0; while (on) { delay(1000); secs++ } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(28.dp))
            Image(painterResource(R.drawable.logo), "Threshold", Modifier.size(96.dp).clip(RoundedCornerShape(22.dp)))
            Spacer(Modifier.height(14.dp))
            Text(if (on) "Подключено" else "Не подключено", color = Tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (on) "%02d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "", color = Mu,
                modifier = Modifier.height(26.dp))
            Spacer(Modifier.height(20.dp))
            PowerButton(on) { if (on) stopVpn() else connect() }
            Spacer(Modifier.height(32.dp))
            err?.let { Text(it, color = Bad, fontSize = 14.sp); Spacer(Modifier.height(12.dp)) }
            val s = allServers().firstOrNull { it.raw == selected }
            if (s != null) ServerCard(s, false, false, null, goServers, null)
            else Panel {
                Text("Серверов пока нет.", color = Tx, modifier = Modifier.align(Alignment.CenterHorizontally))
                Btn("Добавить сервер", goServers, Modifier.align(Alignment.CenterHorizontally), filled = true)
            }
        }
    }

    @Composable
    private fun PowerButton(on: Boolean, onClick: () -> Unit) {
        val c = if (on) Bg else Mu
        Box(Modifier.size(168.dp).clip(CircleShape).background(if (on) Ac else Sf)
            .border(3.dp, if (on) Ac else Ln, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(64.dp)) {
                val w = 6.dp.toPx()
                drawArc(c, -60f, 300f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
                    style = Stroke(w, cap = StrokeCap.Round))
                drawLine(c, Offset(size.width / 2, w / 2), Offset(size.width / 2, size.height * 0.5f), w, StrokeCap.Round)
            }
        }
    }

    @Composable
    private fun Servers(goAdd: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Title("Серверы")
            if (subs.all { it.links.isEmpty() }) {
                Text("Список пуст. Добавьте подписку, QR или ссылку.", color = Mu)
                Spacer(Modifier.height(12.dp))
                Btn("Добавить сервер", goAdd, filled = true)
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Проверить пинг", ::pingAll, Modifier.weight(1f))
                Btn("Лучший", ::selectBest, Modifier.weight(1f))
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                subs.forEach { sub ->
                    item(key = "h" + sub.url + sub.title) { SubHeader(sub) }
                    items(sub.links.mapNotNull(LinkParser::parse), key = { sub.url + "|" + it.raw }) { s ->
                        ServerCard(s, s.raw == selected, pings.containsKey(s.raw), pings[s.raw],
                            { selected = s.raw }) { deleteServer(s.raw) }
                    }
                }
            }
        }
    }

    @Composable
    private fun SubHeader(sub: Sub) {
        Column(Modifier.fillMaxWidth().clickable(enabled = sub.url.isNotEmpty()) { addSub(sub.url) }
            .padding(top = 14.dp, bottom = 2.dp)) {
            Text(sub.title, color = Tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sub.total > 0) {
                Text("${gb(sub.used)} из ${gb(sub.total)}" +
                    if (sub.expire > 0) ", до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                    color = Mu, fontSize = 12.sp)
                val frac = (sub.used.toFloat() / sub.total).coerceIn(0.02f, 1f)
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ln)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Ac))
                }
            }
        }
    }

    @Composable
    private fun ServerCard(s: Server, sel: Boolean, hasPing: Boolean, ping: Int?, onClick: () -> Unit, onDelete: (() -> Unit)?) {
        Surface(color = Sf, shape = RoundedCornerShape(14.dp),
            border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) Ac else Ln),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
            Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (onDelete != null) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = Tx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.proto}, ${s.host}:${s.port}", color = Mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (hasPing) Text(ping?.let { "$it мс" } ?: "нет ответа", fontWeight = FontWeight.Medium,
                    color = when { ping == null -> Bad; ping < 120 -> Color(0xFF5EE2A8); ping < 250 -> Color(0xFFE5B84B); else -> Bad })
                if (onDelete != null) TextButton(onClick = onDelete) { Text("×", color = Mu, fontSize = 20.sp) }
            }
        }
    }

    @Composable
    private fun AddScreen(goServers: () -> Unit) {
        var text by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Добавить")
            Text("Вставьте ссылку подписки (https://…), ссылки vless://, vmess://, trojan://, ss:// или содержимое подписки.",
                color = Mu, fontSize = 14.sp)
            OutlinedTextField(value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                placeholder = { Text("https://… или vless://…", color = Mu) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ac, unfocusedBorderColor = Ln,
                    focusedTextColor = Tx, unfocusedTextColor = Tx, cursorColor = Ac))
            Btn("Импортировать", { addFrom(text); text = ""; goServers() }, Modifier.fillMaxWidth(), filled = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Сканировать QR", {
                    scanner.launch(ScanOptions().setBeepEnabled(false).setPrompt("Наведите камеру на QR-код"))
                }, Modifier.weight(1f))
                Btn("Из буфера", {
                    val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cb.primaryClip?.getItemAt(0)?.text?.toString()?.let { addFrom(it); goServers() }
                }, Modifier.weight(1f))
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Настройки")
            Panel {
                Text("Приложения мимо VPN", color = Tx, fontWeight = FontWeight.Bold)
                Text("Выбрано: $bypassN", color = Mu, fontSize = 14.sp)
                Btn("Выбрать приложения", { showApps = true })
            }
            Panel {
                Text("User-Agent подписки", color = Tx, fontWeight = FontWeight.Bold)
                Text(ua, color = Mu, fontSize = 14.sp)
                Text("Нужен, если провайдер отдаёт серверы только известным клиентам.", color = Mu, fontSize = 12.sp)
                Btn("Изменить", { showUa = true })
            }
            Text("Threshold 0.1", color = Mu, fontSize = 12.sp)
        }
    }

    @Composable
    private fun Title(t: String) =
        Text(t, color = Tx, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 14.dp))

    @Composable
    private fun Panel(content: @Composable ColumnScope.() -> Unit) =
        Surface(color = Sf, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Ln), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }

    @Composable
    private fun Btn(t: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false) {
        val sh = RoundedCornerShape(10.dp)
        if (filled) Button(onClick, modifier, shape = sh, colors = ButtonDefaults.buttonColors(containerColor = Ac, contentColor = Bg)) {
            Text(t, maxLines = 1, fontWeight = FontWeight.Medium)
        } else OutlinedButton(onClick, modifier, shape = sh, border = BorderStroke(1.dp, Ln),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Tx)) { Text(t, maxLines = 1) }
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
            confirmButton = { TextButton(onClick = { store.bypass = chosen; bypassN = chosen.size; showApps = false }) { Text("Готово") } },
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Некоторые провайдеры отдают подписку только известным клиентам. Укажите значение из инструкции провайдера.",
                        fontSize = 13.sp, color = Mu)
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                    Text("Быстрый выбор:", color = Mu, fontSize = 12.sp)
                    listOf("Happ/2.7.0/Android", "v2rayNG/1.10.20", "v2raytun/android", "INCY/1.0 (Android)", "Streisand").forEach { p ->
                        Btn(p, { text = p }, Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store.userAgent = text; ua = store.userAgent; showUa = false
                    subs.filter { it.url.isNotEmpty() }.forEach { addSub(it.url) }
                }) { Text("Сохранить") }
            },
        )
    }

    // ---------- Logic ----------

    /** Device headers that Happ-style panels use for device limits. */
    private fun deviceHeaders(): Map<String, String> {
        val id = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "threshold"
        val hwid = MessageDigest.getInstance("SHA-256").digest("threshold:$id".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
        return mapOf("x-hwid" to hwid, "x-device-os" to "Android",
            "x-ver-os" to Build.VERSION.RELEASE, "x-device-model" to Build.MODEL)
    }

    private fun toast(t: String) = runOnUiThread { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }

    private fun gb(b: Long) = "%.1f ГБ".format(b / 1_073_741_824.0)

    /** Accepts a subscription URL, a deeplink like threshold://add/https://..., or plain links / base64 text. */
    private fun addFrom(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        val url = Regex("^\\w+://(?:add|import)/(https?://.+)$").find(t)?.groupValues?.get(1)
            ?: t.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (url != null) { toast("Загружаю подписку…"); addSub(url) } else {
            val links = LinkParser.parseAll(t).map { it.raw }
            if (links.isEmpty()) { toast("Ссылки не распознаны"); return }
            val manual = subs.firstOrNull { it.url.isEmpty() } ?: Sub("", "Вручную")
            upsert(manual.copy(links = (manual.links + links).distinct()))
            toast("Добавлено серверов: ${links.size}")
        }
    }

    private fun addSub(url: String) = Thread {
        try {
            val r = Net.fetch(url, store.userAgent, deviceHeaders())
            runOnUiThread {
                upsert(Sub(url, r.title ?: Uri.parse(url).host ?: "Подписка", r.used, r.total, r.expire,
                    r.intervalH, System.currentTimeMillis(), r.servers.map { it.raw }))
            }
            val stub = r.servers.isEmpty() || r.servers.all { it.host == "0.0.0.0" || it.host == "127.0.0.1" }
            if (stub) toast("Провайдер не принял клиент («${r.servers.firstOrNull()?.name ?: "пусто"}»). Смените User-Agent в настройках")
            else toast("Подписка обновлена: ${r.servers.size}")
            r.announce?.let { toast(it) }
        } catch (e: Exception) { toast("Подписка: ${e.message}") }
    }.start()

    private fun upsert(sub: Sub) {
        subs = if (subs.any { it.url == sub.url }) subs.map { if (it.url == sub.url) sub else it } else subs + sub
        if (selected == null || subs.none { selected in it.links }) selected = sub.links.firstOrNull()
        store.saveSubs(subs)
    }

    private fun deleteServer(raw: String) {
        subs = subs.map { it.copy(links = it.links - raw) }.filter { it.links.isNotEmpty() || it.url.isNotEmpty() }
        if (selected == raw) selected = subs.flatMap { it.links }.firstOrNull()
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
        if (selected == null) { toast("Сначала добавьте сервер"); return }
        val prepare = VpnService.prepare(this)
        if (prepare != null) vpnPermission.launch(prepare) else startVpn()
    }

    private fun startVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .putExtra(ThresholdVpnService.EXTRA_LINK, selected))

    private fun stopVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .setAction(ThresholdVpnService.ACTION_STOP))
}
