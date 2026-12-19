package app.threshold

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import app.threshold.model.*
import app.threshold.vpn.Notifier
import app.threshold.vpn.State
import app.threshold.vpn.ThresholdVpnService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

private class Pal(
    val dark: Boolean, val bg: Color, val bg2: Color, val sf: Color, val tx: Color, val mu: Color,
    val ac: Color, val acHi: Color, val onAc: Color, val ln: Color, val bad: Color, val good: Color, val warn: Color,
)

private val DarkPal = Pal(true, Color(0xFF06040D), Color(0xFF1B0A3A), Color(0xFF110B22), Color(0xFFF4EFFF), Color(0xFFA99DD8),
    Color(0xFFA23BFF), Color(0xFFC77DFF), Color.White, Color(0xFF3A2570), Color(0xFFFF6B8B), Color(0xFF4DF0B0), Color(0xFFFFC857))
private val LightPal = Pal(false, Color(0xFFF8F5FF), Color(0xFFE9DBFF), Color.White, Color(0xFF1A1033), Color(0xFF6B5E96),
    Color(0xFF7A1FFF), Color(0xFF7A1FFF), Color.White, Color(0xFFD9CBF7), Color(0xFFD6335A), Color(0xFF0E9F6E), Color(0xFFC98A12))
private val LocalPal = staticCompositionLocalOf { DarkPal }
private val P: Pal @Composable get() = LocalPal.current

private fun scheme(p: Pal) = if (p.dark)
    darkColorScheme(primary = p.ac, onPrimary = p.onAc, background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx,
        onSurfaceVariant = p.mu, outline = p.ln, error = p.bad, surfaceContainerHigh = p.sf)
else lightColorScheme(primary = p.ac, onPrimary = p.onAc, background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx,
    onSurfaceVariant = p.mu, outline = p.ln, error = p.bad, surfaceContainerHigh = p.sf)

/** Visible focus ring for D-pad / remote control navigation (Android TV). */
@Composable
private fun Modifier.focusGlow(shape: Shape, color: Color): Modifier {
    var f by remember { mutableStateOf(false) }
    return this.onFocusChanged { f = it.isFocused }.then(if (f) Modifier.border(3.dp, color, shape) else Modifier)
}

class MainActivity : ComponentActivity() {
    private val store by lazy { Store(this) }
    private var subs by mutableStateOf(listOf<Sub>())
    private var selected by mutableStateOf<String?>(null)
    private var pings by mutableStateOf(mapOf<String, Int?>())
    private var showApps by mutableStateOf(false)
    private var showUa by mutableStateOf(false)
    private var bypassN by mutableIntStateOf(0)
    private var ua by mutableStateOf("")
    private var frag by mutableStateOf(false)
    private var mtuV by mutableIntStateOf(1500)
    private var themeV by mutableIntStateOf(1)
    private var homePing by mutableStateOf<Int?>(null)
    private var pinging by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(12)

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn()
    }
    private val scanner = registerForActivityResult(ScanContract()) { r -> r.contents?.let(::addFrom) }
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        subs = store.loadSubs()
        resolveSelected()
        bypassN = store.bypass.size
        ua = store.userAgent
        frag = store.fragment
        mtuV = store.mtu
        themeV = store.theme
        if (savedInstanceState == null) intent?.data?.toString()?.let(::addFrom)
        val now = System.currentTimeMillis()
        subs.filter { it.url.isNotEmpty() && now - it.updated > it.intervalH * 3_600_000L }.forEach { addSub(it.url) }
        setContent {
            val dark = when (themeV) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            val pal = if (dark) DarkPal else LightPal
            val view = LocalView.current
            SideEffect {
                val c = WindowCompat.getInsetsController((view.context as Activity).window, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
            CompositionLocalProvider(LocalPal provides pal) { MaterialTheme(colorScheme = scheme(pal)) { Root() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.toString()?.let(::addFrom)
    }

    // ---------- UI ----------

    @Composable
    private fun Root() {
        val p = P
        var tab by rememberSaveable { mutableIntStateOf(0) }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg2, p.bg))).statusBarsPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 600.dp).fillMaxHeight()) { when (tab) {
                    0 -> Home { tab = 1 }
                    1 -> Servers { tab = 2 }
                    2 -> AddScreen { tab = 1 }
                    else -> SettingsScreen()
                } }
            }
            NavBar(tab) { tab = it }
        }
        if (showApps) AppsDialog()
        if (showUa) UaDialog()
    }

    @Composable
    private fun NavBar(sel: Int, onSel: (Int) -> Unit) {
        val p = P
        val items = listOf("Главная" to Icons.Filled.Home, "Серверы" to Icons.Filled.Menu,
            "Добавить" to Icons.Filled.Add, "Настройки" to Icons.Filled.Settings)
        Column(Modifier.background(p.sf)) {
            HorizontalDivider(color = p.ln)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 4.dp)) {
                items.forEachIndexed { i, (label, icon) ->
                    val c = if (i == sel) p.acHi else p.mu
                    Column(Modifier.weight(1f).focusGlow(RoundedCornerShape(10.dp), p.acHi).clickable { onSel(i) }.padding(vertical = 6.dp),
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
        val p = P
        val on by State.connected.collectAsState()
        val err by State.error.collectAsState()
        val since by State.since.collectAsState()
        LaunchedEffect(on) { if (on) { delay(2000); testHomePing() } else homePing = null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(20.dp))
            Image(painterResource(R.drawable.logo), "Threshold",
                Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, p.acHi.copy(alpha = .6f), RoundedCornerShape(20.dp)))
            Spacer(Modifier.height(12.dp))
            Text(if (on) "Подключено" else "Не подключено", color = if (on) p.acHi else p.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            ConnTimer(on, since)
            PowerButton(on) { if (on) stopVpn() else connect() }
            PingPill()
            Spacer(Modifier.height(20.dp))
            err?.let { Text(it, color = p.bad, fontSize = 14.sp); Spacer(Modifier.height(12.dp)) }
            val s = allServers().firstOrNull { it.raw == selected }
            if (s != null) ServerCard(s, false, false, null, goServers, null)
            else Panel {
                Text("Серверов пока нет.", color = p.tx, modifier = Modifier.align(Alignment.CenterHorizontally))
                Btn("Добавить сервер", goServers, Modifier.align(Alignment.CenterHorizontally), filled = true)
            }
            subs.firstOrNull { selected in it.links && it.url.isNotEmpty() }?.let { Spacer(Modifier.height(12.dp)); SubCard(it) }
            Spacer(Modifier.height(20.dp))
        }
    }

    @Composable
    private fun PowerButton(on: Boolean, onClick: () -> Unit) {
        val p = P
        Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(p.acHi.copy(alpha = if (on) .6f else .2f), Color.Transparent)), CircleShape))
            Box(Modifier.size(170.dp).clip(CircleShape)
                .background(if (on) Brush.linearGradient(listOf(Color(0xFF6A2BFF), Color(0xFFD14DFF)))
                    else Brush.linearGradient(listOf(p.sf, p.sf)))
                .border(3.dp, if (on) p.acHi else p.ln, CircleShape).focusGlow(CircleShape, Color.White).clickable(onClick = onClick),
                contentAlignment = Alignment.Center) {
                val c = if (on) Color.White else p.mu
                Canvas(Modifier.size(64.dp)) {
                    val w = 6.dp.toPx()
                    drawArc(c, -60f, 300f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
                        style = Stroke(w, cap = StrokeCap.Round))
                    drawLine(c, Offset(size.width / 2, w / 2), Offset(size.width / 2, size.height * 0.5f), w, StrokeCap.Round)
                }
            }
        }
    }

    /** Own composable so only the timer recomposes every second, not the whole screen. */
    @Composable
    private fun ConnTimer(on: Boolean, since: Long) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(on) { while (on) { now = System.currentTimeMillis(); delay(1000) } }
        val secs = if (on && since > 0) ((now - since) / 1000).coerceAtLeast(0) else 0L
        Text(if (on) "%02d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "", color = P.mu,
            modifier = Modifier.height(26.dp))
    }

    @Composable
    private fun PingPill() {
        val p = P
        val v = homePing
        val col = when { v == null -> p.mu; v < 150 -> p.good; v < 300 -> p.warn; else -> p.bad }
        Surface(color = p.sf, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, p.ln),
            modifier = Modifier.clickable { testHomePing() }) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                Spacer(Modifier.width(8.dp))
                Text(when { pinging -> "Проверяю…"; v == null -> "Проверить пинг"; else -> "Пинг $v мс" },
                    color = if (v == null) p.tx else col, fontWeight = FontWeight.Medium)
            }
        }
    }

    @Composable
    private fun SubCard(sub: Sub) {
        val p = P
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(sub.title, color = p.tx, fontWeight = FontWeight.SemiBold)
                    if (sub.updated > 0) Text("Обновлено ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sub.updated))}",
                        color = p.mu, fontSize = 12.sp)
                }
                if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), color = p.acHi, strokeWidth = 2.dp)
                else TextButton(onClick = { addSub(sub.url) }) { Text("Обновить", color = p.acHi) }
            }
            if (sub.total > 0) {
                Text("${gb(sub.used)} из ${gb(sub.total)}" +
                    if (sub.expire > 0) ", до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                    color = p.mu, fontSize = 12.sp)
                Meter(sub.used, sub.total)
            }
        }
    }

    @Composable
    private fun Meter(used: Long, total: Long) {
        val p = P
        val frac = (used.toFloat() / total).coerceIn(0.02f, 1f)
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.ln)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Brush.horizontalGradient(listOf(Color(0xFF6A2BFF), p.acHi))))
        }
    }

    @Composable
    private fun Servers(goAdd: () -> Unit) {
        val p = P
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Title("Серверы")
            if (subs.all { it.links.isEmpty() }) {
                Text("Список пуст. Добавьте подписку, QR или ссылку.", color = p.mu)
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
                            { selectServer(s.raw) }) { deleteServer(s.raw) }
                    }
                }
            }
        }
    }

    @Composable
    private fun SubHeader(sub: Sub) {
        val p = P
        Column(Modifier.fillMaxWidth().clickable(enabled = sub.url.isNotEmpty()) { addSub(sub.url) }
            .padding(top = 14.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(sub.title, color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sub.total > 0) {
                Text("${gb(sub.used)} из ${gb(sub.total)}" +
                    if (sub.expire > 0) ", до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                    color = p.mu, fontSize = 12.sp)
                Meter(sub.used, sub.total)
            }
        }
    }

    @Composable
    private fun ServerCard(s: Server, sel: Boolean, hasPing: Boolean, ping: Int?, onClick: () -> Unit, onDelete: (() -> Unit)?) {
        val p = P
        Surface(color = if (sel) lerp(p.sf, p.ac, 0.16f) else p.sf, shape = RoundedCornerShape(14.dp),
            border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) p.acHi else p.ln),
            modifier = Modifier.fillMaxWidth().focusGlow(RoundedCornerShape(14.dp), p.acHi).clickable(onClick = onClick)) {
            Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (onDelete != null) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = p.tx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.proto.uppercase()}${s.params["security"]?.takeIf { it.isNotEmpty() && it != "none" }?.let { " + " + it.uppercase() } ?: ""}, ${s.host}:${s.port}${if (s.proto == "tuic") " — не поддерживается" else ""}", color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (hasPing) Text(ping?.let { "$it мс" } ?: "нет ответа", fontWeight = FontWeight.Medium,
                    color = when { ping == null -> p.bad; ping < 120 -> p.good; ping < 250 -> p.warn; else -> p.bad })
                if (onDelete != null) TextButton(onClick = onDelete) { Text("×", color = p.mu, fontSize = 20.sp) }
            }
        }
    }

    @Composable
    private fun AddScreen(goServers: () -> Unit) {
        val p = P
        var text by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Добавить")
            Text("Вставьте ссылку подписки (https://…), ключи vless://, vmess://, trojan://, ss://, socks://, wireguard://, hysteria2://, JSON-конфиг или содержимое подписки.",
                color = p.mu, fontSize = 14.sp)
            OutlinedTextField(value = text, onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                placeholder = { Text("https://… или vless://…", color = p.mu) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = p.acHi, unfocusedBorderColor = p.ln,
                    focusedTextColor = p.tx, unfocusedTextColor = p.tx, cursorColor = p.acHi))
            Btn("Импортировать", { addFrom(text); text = ""; goServers() }, Modifier.fillMaxWidth(), filled = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) Btn("Сканировать QR", {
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
        val p = P
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Настройки")
            Panel {
                Text("Тема", color = p.tx, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Авто", "Тёмная", "Светлая").forEachIndexed { i, l ->
                        Btn(l, { themeV = i; store.theme = i }, Modifier.weight(1f), filled = themeV == i)
                    }
                }
            }
            Panel {
                Text("Приложения мимо VPN", color = p.tx, fontWeight = FontWeight.Bold)
                Text("Выбрано: $bypassN", color = p.mu, fontSize = 14.sp)
                Btn("Выбрать приложения", { showApps = true })
            }
            Panel {
                Text("User-Agent подписки", color = p.tx, fontWeight = FontWeight.Bold)
                Text(ua, color = p.mu, fontSize = 14.sp)
                Text("Нужен, если провайдер отдаёт серверы только известным клиентам.", color = p.mu, fontSize = 12.sp)
                Btn("Изменить", { showUa = true })
            }
            Panel {
                Text("Мобильный интернет", color = p.tx, fontWeight = FontWeight.Bold)
                Text("Если на мобильной сети не грузит, включите фрагментацию и/или уменьшите MTU. Применяется при следующем подключении.",
                    color = p.mu, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Фрагментация TLS", color = p.tx, modifier = Modifier.weight(1f))
                    Switch(checked = frag, onCheckedChange = { frag = it; store.fragment = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = p.ac, checkedThumbColor = p.onAc))
                }
                Text("MTU", color = p.mu, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1500, 1400, 1280).forEach { m ->
                        Btn(m.toString(), { mtuV = m; store.mtu = m }, Modifier.weight(1f), filled = mtuV == m)
                    }
                }
            }
            Text("Threshold 0.1", color = p.mu, fontSize = 12.sp)
        }
    }

    @Composable
    private fun Title(t: String) =
        Text(t, color = P.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 14.dp))

    @Composable
    private fun Panel(content: @Composable ColumnScope.() -> Unit) {
        val p = P
        Surface(color = p.sf, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, p.ln), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }

    @Composable
    private fun Btn(t: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false) {
        val p = P
        val sh = RoundedCornerShape(10.dp)
        if (filled) Button(onClick, modifier, shape = sh, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.onAc)) {
            Text(t, maxLines = 1, fontWeight = FontWeight.Medium)
        } else OutlinedButton(onClick, modifier, shape = sh, border = BorderStroke(1.dp, p.ln),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = p.tx)) { Text(t, maxLines = 1) }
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
                        fontSize = 13.sp, color = P.mu)
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                    Text("Быстрый выбор:", color = P.mu, fontSize = 12.sp)
                    listOf("Happ/2.7.0/Android", "v2rayNG/1.10.20", "v2raytun/android", "INCY/1.0 (Android)", "Streisand").forEach { q ->
                        Btn(q, { text = q }, Modifier.fillMaxWidth())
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

    private fun checkAlerts(title: String, used: Long, total: Long, expire: Long) {
        val now = System.currentTimeMillis() / 1000
        if (expire > 0 && expire < now) Notifier.alert(this, 10, "Подписка истекла", title)
        else if (expire > 0 && expire - now < 3 * 86400) Notifier.alert(this, 10, "Подписка скоро закончится", "$title: осталось меньше 3 дней")
        if (total > 0 && used.toDouble() / total > 0.9) Notifier.alert(this, 11, "Трафик почти закончился", "$title: использовано ${used * 100 / total}%")
    }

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
            if (links.isEmpty()) { toast(diagnose(t)); return }
            val manual = subs.firstOrNull { it.url.isEmpty() } ?: Sub("", "Вручную")
            upsert(manual.copy(links = (manual.links + links).distinct()))
            toast("Добавлено серверов: ${links.size}")
        }
    }

    private fun addSub(url: String) {
        refreshing = true
        Thread {
            try {
                val r = Net.fetch(url, store.userAgent, deviceHeaders())
                runOnUiThread {
                    upsert(Sub(url, r.title ?: Uri.parse(url).host ?: "Подписка", r.used, r.total, r.expire,
                        r.intervalH, System.currentTimeMillis(), r.servers.map { it.raw }))
                }
                checkAlerts(r.title ?: Uri.parse(url).host ?: "Подписка", r.used, r.total, r.expire)
                val stub = r.servers.isEmpty() || r.servers.all { it.host == "0.0.0.0" || it.host == "127.0.0.1" }
                if (stub) toast(r.hint ?: "Провайдер не принял клиент («${r.servers.firstOrNull()?.name ?: "пусто"}»). Смените User-Agent в настройках")
                else toast("Подписка обновлена: ${r.servers.size}")
                r.announce?.let { toast(it) }
            } catch (e: Exception) { toast("Подписка: ${e.message}") }
            finally { runOnUiThread { refreshing = false } }
        }.start()
    }

    private fun upsert(sub: Sub) {
        subs = if (subs.any { it.url == sub.url }) subs.map { if (it.url == sub.url) sub else it } else subs + sub
        resolveSelected()
        store.saveSubs(subs)
    }

    private fun deleteServer(raw: String) {
        subs = subs.map { it.copy(links = it.links - raw) }.filter { it.links.isNotEmpty() || it.url.isNotEmpty() }
        if (selected == raw) { store.selectedId = null; resolveSelected() }
        store.saveSubs(subs)
    }

    private fun diagnose(t: String) = when {
        t.startsWith("happ://crypt") -> "Это зашифрованная ссылка Happ, её открывает только Happ. Возьмите обычную ссылку подписки (https://…)"
        t.startsWith("ssr://") -> "ShadowsocksR не поддерживается ядром Xray"
        t.startsWith("hysteria://") -> "Hysteria v1 не поддерживается ядром Xray"
        t.contains("proxies:") -> "Формат Clash не поддерживается. Запросите подписку для v2rayNG"
        else -> "Ключи не распознаны"
    }

    private fun idOf(raw: String): String? = LinkParser.parse(raw)?.let { "${it.proto}|${it.host}|${it.port}|${it.name}" }

    /** Keeps the user's choice across restarts and subscription refreshes (matched by stable id, not by raw link). */
    private fun resolveSelected() {
        val saved = store.selectedId
        val all = subs.flatMap { it.links }
        selected = all.firstOrNull { saved != null && idOf(it) == saved } ?: all.firstOrNull { it == selected } ?: all.firstOrNull()
    }

    /** Selects a server; if the VPN is on, reconnects to it right away. */
    private fun selectServer(raw: String) {
        if (selected == raw) return
        selected = raw
        store.selectedId = idOf(raw)
        if (State.connected.value) startVpn()
    }

    private fun allServers() = subs.flatMap { it.links.mapNotNull(LinkParser::parse) }

    private fun pingAll() = allServers().forEach { s ->
        pool.execute { val ms = Net.ping(s.host, s.port); runOnUiThread { pings = pings + (s.raw to ms) } }
    }

    private fun selectBest() {
        pings.filterValues { it != null }.minByOrNull { it.value!! }?.let { selectServer(it.key) } ?: pingAll()
    }

    /** Connected: real delay through the tunnel (like Happ). Otherwise: TCP ping to the selected server. */
    private fun testHomePing() {
        if (pinging) return
        pinging = true
        Thread {
            val ms: Int? = try {
                val m = State.measure
                if (State.connected.value && m != null) m().toInt().takeIf { it >= 0 }
                else selected?.let { LinkParser.parse(it) }?.let { Net.ping(it.host, it.port) }
            } catch (e: Throwable) { null }
            runOnUiThread { homePing = ms; pinging = false; if (ms == null) toast("Пинг не удался") }
        }.start()
    }

    private fun connect() {
        if (selected == null) { toast("Сначала добавьте сервер"); return }
        val prepare = VpnService.prepare(this)
        if (prepare != null) vpnPermission.launch(prepare) else startVpn()
    }

    private fun startVpn() {
        store.lastServer = selected
        startService(Intent(this, ThresholdVpnService::class.java).putExtra(ThresholdVpnService.EXTRA_LINK, selected))
    }

    private fun stopVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .setAction(ThresholdVpnService.ACTION_STOP))
}
