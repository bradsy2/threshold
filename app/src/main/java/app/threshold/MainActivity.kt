package app.threshold

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
    val ac: Color, val acHi: Color, val ac2: Color, val onAc: Color, val ln: Color,
    val bad: Color, val good: Color, val warn: Color,
)

/** Neon accent presets: primary colour to secondary glow colour. */
private val Accents = listOf(
    "Фиолет" to (Color(0xFFB026FF) to Color(0xFF00F0FF)),
    "Циан" to (Color(0xFF00E5FF) to Color(0xFFFF2BD6)),
    "Маджента" to (Color(0xFFFF2BD6) to Color(0xFF00F0FF)),
    "Жёлтый" to (Color(0xFFFCEE0A) to Color(0xFFFF2BD6)),
)

private fun palette(dark: Boolean, accent: Int): Pal {
    val (a, a2) = Accents[accent.coerceIn(0, Accents.lastIndex)].second
    return if (dark) Pal(true, Color(0xFF04050C), lerp(Color(0xFF04050C), a, 0.18f), Color(0xFF0A0C1A),
        Color(0xFFEAF6FF), Color(0xFF8E9BC4), a, lerp(a, Color.White, 0.3f), a2,
        if (accent == 3) Color.Black else Color.White, lerp(Color(0xFF1B2040), a, 0.5f),
        Color(0xFFFF3B6B), Color(0xFF39FFB0), Color(0xFFFFD166))
    else Pal(false, Color(0xFFF3F5FF), lerp(Color(0xFFF3F5FF), a, 0.2f), Color.White,
        Color(0xFF0B0D1A), Color(0xFF59608A), lerp(a, Color.Black, 0.3f), lerp(a, Color.Black, 0.3f),
        lerp(a2, Color.Black, 0.2f), Color.White, lerp(Color(0xFFD5DAF2), a, 0.35f),
        Color(0xFFD6254F), Color(0xFF0E9F6E), Color(0xFFC98A12))
}

private val LocalPal = staticCompositionLocalOf { palette(true, 0) }
private val P: Pal @Composable get() = LocalPal.current
private val Cut = CutCornerShape(topStart = 14.dp, topEnd = 0.dp, bottomEnd = 14.dp, bottomStart = 0.dp)
private val CutS = CutCornerShape(topStart = 8.dp, topEnd = 0.dp, bottomEnd = 8.dp, bottomStart = 0.dp)

private fun scheme(p: Pal) = if (p.dark)
    darkColorScheme(primary = p.ac, onPrimary = p.onAc, background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx,
        onSurfaceVariant = p.mu, outline = p.ln, error = p.bad, surfaceContainerHigh = p.sf)
else lightColorScheme(primary = p.ac, onPrimary = p.onAc, background = p.bg, onBackground = p.tx, surface = p.sf, onSurface = p.tx,
    onSurfaceVariant = p.mu, outline = p.ln, error = p.bad, surfaceContainerHigh = p.sf)

private fun monoTypography(): Typography {
    val b = Typography(); val m = FontFamily.Monospace
    return Typography(
        displayLarge = b.displayLarge.copy(fontFamily = m), displayMedium = b.displayMedium.copy(fontFamily = m),
        displaySmall = b.displaySmall.copy(fontFamily = m), headlineLarge = b.headlineLarge.copy(fontFamily = m),
        headlineMedium = b.headlineMedium.copy(fontFamily = m), headlineSmall = b.headlineSmall.copy(fontFamily = m),
        titleLarge = b.titleLarge.copy(fontFamily = m), titleMedium = b.titleMedium.copy(fontFamily = m),
        titleSmall = b.titleSmall.copy(fontFamily = m), bodyLarge = b.bodyLarge.copy(fontFamily = m),
        bodyMedium = b.bodyMedium.copy(fontFamily = m), bodySmall = b.bodySmall.copy(fontFamily = m),
        labelLarge = b.labelLarge.copy(fontFamily = m), labelMedium = b.labelMedium.copy(fontFamily = m),
        labelSmall = b.labelSmall.copy(fontFamily = m),
    )
}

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
    private var accentV by mutableIntStateOf(0)
    private var wallMode by mutableIntStateOf(2)
    private var wallDim by mutableIntStateOf(35)
    private var wallBmp by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    private var homePing by mutableStateOf<Int?>(null)
    private var pinging by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(12)

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn()
    }
    private val scanner = registerForActivityResult(ScanContract()) { r -> r.contents?.let(::addFrom) }
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::saveWallpaper) }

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
        accentV = store.accent
        wallMode = store.wallMode
        wallDim = store.wallDim
        loadWallpaper()
        if (savedInstanceState == null) intent?.data?.toString()?.let(::addFrom)
        val now = System.currentTimeMillis()
        subs.filter { it.url.isNotEmpty() && now - it.updated > it.intervalH * 3_600_000L }.forEach { addSub(it.url) }
        setContent {
            val dark = when (themeV) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            val pal = palette(dark, accentV)
            val view = LocalView.current
            SideEffect {
                val c = WindowCompat.getInsetsController((view.context as Activity).window, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
            CompositionLocalProvider(LocalPal provides pal) { MaterialTheme(colorScheme = scheme(pal), typography = remember { monoTypography() }) { Root() } }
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
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bg2, p.bg)))) {
            if (tab == 0) Wallpaper()
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 600.dp).fillMaxHeight()) {
                        when (tab) {
                            0 -> Home { tab = 1 }
                            1 -> Servers { tab = 2 }
                            2 -> AddScreen { tab = 1 }
                            else -> SettingsScreen()
                        }
                    }
                }
                NavBar(tab) { tab = it }
            }
            Scanlines()
        }
        if (showApps) AppsDialog()
        if (showUa) UaDialog()
    }

    /** CRT scanlines over the whole app; the canvas does not intercept touches. */
    @Composable
    private fun Scanlines() {
        val c = if (P.dark) Color.White.copy(alpha = 0.035f) else Color.Black.copy(alpha = 0.03f)
        Canvas(Modifier.fillMaxSize()) {
            var y = 0f
            val step = 4.dp.toPx()
            while (y < size.height) { drawLine(c, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        }
    }

    @Composable
    private fun Wallpaper() {
        val p = P
        Box(Modifier.fillMaxSize()) {
            when (wallMode) {
                1 -> SynthWave()
                2 -> CityScape()
                3 -> wallBmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = wallDim / 100f)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to p.bg.copy(alpha = 0.9f))))
        }
    }

    @Composable
    private fun SynthWave() {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val hor = h * 0.5f
            drawRect(Brush.verticalGradient(listOf(Color(0xFF12002B), Color(0xFF5A0A6E), Color(0xFFFF2BD6)), 0f, hor),
                Offset.Zero, Size(w, hor))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFE53B), Color(0xFFFF2BD6)), hor - w * 0.28f, hor + w * 0.1f),
                w * 0.22f, Offset(w / 2, hor - w * 0.06f))
            drawRect(Color(0xFF07000F), Offset(0f, hor), Size(w, h - hor))
            var y = hor
            var step = 6f
            while (y < h) {
                drawLine(Color(0xFFB026FF).copy(alpha = 0.7f), Offset(0f, y), Offset(w, y), 2f)
                y += step; step *= 1.35f
            }
            for (i in -10..10) drawLine(Color(0xFFB026FF).copy(alpha = 0.5f),
                Offset(w / 2 + i * 8f, hor), Offset(w / 2 + i * w * 0.16f, h), 2f)
        }
    }

    @Composable
    private fun CityScape() {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val u = w / 360f
            drawRect(Brush.verticalGradient(listOf(Color(0xFF05020F), Color(0xFF1B0745), Color(0xFF5B0F73)), 0f, h * 0.85f))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD166), Color(0xFFFF2BD6)), h * 0.12f, h * 0.3f),
                34 * u, Offset(w * 0.72f, h * 0.2f))
            val neon = listOf(Color(0xFF00F0FF), Color(0xFFFF2BD6), Color(0xFFFCEE0A))
            listOf(Color(0xFF2A1058), Color(0xFF160834), Color(0xFF080315)).forEachIndexed { li, col ->
                val rnd = java.util.Random(11L + li)
                val ground = h * (0.6f + li * 0.1f)
                var x = -10f * u
                while (x < w) {
                    val bw = (28 + rnd.nextInt(56)) * u
                    val bh = (70 + rnd.nextInt(170)) * u * (1f - li * 0.12f)
                    val top = ground - bh
                    drawRect(col, Offset(x, top), Size(bw, h - top))
                    if (rnd.nextInt(3) == 0) drawRect(neon[rnd.nextInt(3)].copy(alpha = 0.8f), Offset(x, top), Size(bw, 2 * u))
                    if (li > 0) {
                        var wy = top + 8 * u
                        while (wy < ground - 6 * u) {
                            var wx = x + 5 * u
                            while (wx < x + bw - 8 * u) {
                                if (rnd.nextInt(5) == 0) drawRect(neon[rnd.nextInt(3)].copy(alpha = 0.75f), Offset(wx, wy), Size(4 * u, 5 * u))
                                wx += 9 * u
                            }
                            wy += 10 * u
                        }
                    }
                    x += bw + rnd.nextInt(6) * u
                }
            }
        }
    }

    @Composable
    private fun NavBar(sel: Int, onSel: (Int) -> Unit) {
        val p = P
        val items = listOf("Главная" to Icons.Filled.Home, "Серверы" to Icons.Filled.Menu,
            "Добавить" to Icons.Filled.Add, "Настройки" to Icons.Filled.Settings)
        Column(Modifier.background(p.sf.copy(alpha = 0.95f))) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
            Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
                items.forEachIndexed { i, (label, icon) ->
                    val c = if (i == sel) p.acHi else p.mu
                    Column(Modifier.weight(1f).focusGlow(CutS, p.acHi).clickable { onSel(i) }.padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth(0.5f).height(2.dp).background(if (i == sel) p.acHi else Color.Transparent))
                        Spacer(Modifier.height(6.dp))
                        Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
                        Text(label.uppercase(), color = c, fontSize = 10.sp, letterSpacing = 1.sp,
                            fontWeight = if (i == sel) FontWeight.Bold else FontWeight.Normal)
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
        val glowCol = if (on) p.good else p.acHi
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(14.dp))
            Text("THRESHOLD // NET.LINK", color = p.acHi, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Image(painterResource(R.drawable.logo), "Threshold", Modifier.size(72.dp).clip(CutS).border(1.dp, p.acHi, CutS))
            Spacer(Modifier.height(10.dp))
            Text(if (on) "[ ПОДКЛЮЧЕНО ]" else "[ ОТКЛЮЧЕНО ]", color = if (on) p.good else p.tx, fontSize = 20.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
                style = TextStyle(shadow = Shadow(color = glowCol, blurRadius = 22f)))
            ConnTimer(on, since)
            PowerButton(on) { if (on) stopVpn() else connect() }
            PingPill()
            Spacer(Modifier.height(18.dp))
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

    /** Own composable so only the timer recomposes every second, not the whole screen. */
    @Composable
    private fun ConnTimer(on: Boolean, since: Long) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(on) { while (on) { now = System.currentTimeMillis(); delay(1000) } }
        val secs = if (on && since > 0) ((now - since) / 1000).coerceAtLeast(0) else 0L
        Text(if (on) "%02d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60) else "--:--:--", color = P.mu,
            letterSpacing = 3.sp, modifier = Modifier.height(26.dp))
    }

    @Composable
    private fun PowerButton(on: Boolean, onClick: () -> Unit) {
        val p = P
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(p.acHi.copy(alpha = if (on) 0.5f else 0.14f), Color.Transparent)), CircleShape))
            Ring(on)
            Box(Modifier.size(150.dp).clip(CircleShape)
                .background(if (on) Brush.linearGradient(listOf(p.ac, p.ac2)) else Brush.linearGradient(listOf(p.sf, p.sf)))
                .border(2.dp, if (on) p.acHi else p.ln, CircleShape).focusGlow(CircleShape, Color.White).clickable(onClick = onClick),
                contentAlignment = Alignment.Center) {
                val c = if (on) Color.White else p.mu
                Canvas(Modifier.size(58.dp)) {
                    val w = 6.dp.toPx()
                    drawArc(c, -60f, 300f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
                        style = Stroke(w, cap = StrokeCap.Round))
                    drawLine(c, Offset(size.width / 2, w / 2), Offset(size.width / 2, size.height * 0.5f), w, StrokeCap.Round)
                }
            }
        }
    }

    /** HUD rings around the button; the dashed one rotates while connected. */
    @Composable
    private fun Ring(on: Boolean) {
        val p = P
        val ang = if (on) rememberInfiniteTransition(label = "ring")
            .animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "a").value else 0f
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 8.dp.toPx()
            rotate(ang) {
                drawCircle(p.ac2.copy(alpha = if (on) 0.9f else 0.35f), r,
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(26f, 16f), 0f)))
            }
            drawCircle(p.acHi.copy(alpha = if (on) 0.9f else 0.3f), r - 18.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
    }

    @Composable
    private fun PingPill() {
        val p = P
        val v = homePing
        val col = when { v == null -> p.mu; v < 150 -> p.good; v < 300 -> p.warn; else -> p.bad }
        Surface(color = p.sf.copy(alpha = 0.9f), shape = CutS, border = BorderStroke(1.dp, p.ln),
            modifier = Modifier.clickable { testHomePing() }) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(col))
                Spacer(Modifier.width(8.dp))
                Text(when { pinging -> "ПРОВЕРЯЮ…"; v == null -> "ПРОВЕРИТЬ ПИНГ"; else -> "ПИНГ $v МС" },
                    color = if (v == null) p.tx else col, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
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
                else TextButton(onClick = { addSub(sub.url) }) { Text("ОБНОВИТЬ", color = p.acHi) }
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
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CutCornerShape(3.dp)).background(p.ln)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).background(Brush.horizontalGradient(listOf(p.ac, p.ac2))))
        }
    }

    @Composable
    private fun Servers(goAdd: () -> Unit) {
        val p = P
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Title("Серверы")
            if (subs.all { it.links.isEmpty() }) {
                Text("Список пуст. Добавьте подписку, QR или ключ.", color = p.mu)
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
            Text("> " + sub.title.uppercase(), color = p.acHi, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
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
        Surface(color = if (sel) lerp(p.sf, p.ac, 0.16f) else p.sf.copy(alpha = 0.92f), shape = CutS,
            border = BorderStroke(if (sel) 2.dp else 1.dp, if (sel) p.acHi else p.ln),
            modifier = Modifier.fillMaxWidth()
                .then(if (sel) Modifier.shadow(12.dp, CutS, ambientColor = p.acHi, spotColor = p.acHi) else Modifier)
                .focusGlow(CutS, p.acHi).clickable(onClick = onClick)) {
            Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = if (onDelete != null) 4.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = p.tx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.proto.uppercase()}${s.params["security"]?.takeIf { it.isNotEmpty() && it != "none" }?.let { " + " + it.uppercase() } ?: ""}, ${s.host}:${s.port}${if (s.proto == "tuic") " — не поддерживается" else ""}",
                        color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            OutlinedTextField(value = text, onValueChange = { text = it }, shape = CutS,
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
                Label("Тема")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Авто", "Тёмная", "Светлая").forEachIndexed { i, l ->
                        Btn(l, { themeV = i; store.theme = i }, Modifier.weight(1f), filled = themeV == i)
                    }
                }
                Label("Неоновый акцент")
                Accents.chunked(2).forEachIndexed { r, pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEachIndexed { c, (name, _) ->
                            val i = r * 2 + c
                            Btn(name, { accentV = i; store.accent = i }, Modifier.weight(1f), filled = accentV == i)
                        }
                    }
                }
            }
            Panel {
                Label("Обои главного экрана")
                listOf("Нет" to 0, "Синтвейв" to 1, "Город" to 2, "Своё фото" to 3).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (name, m) -> Btn(name, { setWall(m) }, Modifier.weight(1f), filled = wallMode == m) }
                    }
                }
                Btn("Выбрать фото из галереи", { pickWallpaper() }, Modifier.fillMaxWidth())
                Text("Затемнение: $wallDim%", color = p.mu, fontSize = 12.sp)
                Slider(value = wallDim.toFloat(), onValueChange = { wallDim = it.toInt() },
                    onValueChangeFinished = { store.wallDim = wallDim }, valueRange = 0f..90f,
                    colors = SliderDefaults.colors(thumbColor = p.acHi, activeTrackColor = p.ac, inactiveTrackColor = p.ln))
            }
            Panel {
                Label("Приложения мимо VPN")
                Text("Выбрано: $bypassN", color = p.mu, fontSize = 14.sp)
                Btn("Выбрать приложения", { showApps = true })
            }
            Panel {
                Label("User-Agent подписки")
                Text(ua, color = p.mu, fontSize = 14.sp)
                Text("Нужен, если провайдер отдаёт серверы только известным клиентам.", color = p.mu, fontSize = 12.sp)
                Btn("Изменить", { showUa = true })
            }
            Panel {
                Label("Мобильный интернет")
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
            Text("THRESHOLD 0.1 // CYBER", color = p.mu, fontSize = 11.sp, letterSpacing = 2.sp)
        }
    }

    @Composable
    private fun Label(t: String) =
        Text(t.uppercase(), color = P.acHi, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)

    @Composable
    private fun Title(t: String) {
        val p = P
        Text("// " + t.uppercase(), color = p.acHi, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
            style = TextStyle(shadow = Shadow(color = p.acHi.copy(alpha = 0.8f), blurRadius = 18f)),
            modifier = Modifier.padding(top = 18.dp, bottom = 14.dp))
    }

    @Composable
    private fun Panel(content: @Composable ColumnScope.() -> Unit) {
        val p = P
        Surface(color = p.sf.copy(alpha = 0.92f), shape = Cut, border = BorderStroke(1.dp, p.ln), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }

    @Composable
    private fun Btn(t: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false) {
        val p = P
        if (filled) Button(onClick, modifier, shape = CutS, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.onAc)) {
            Text(t.uppercase(), maxLines = 1, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        } else OutlinedButton(onClick, modifier, shape = CutS, border = BorderStroke(1.dp, p.acHi.copy(alpha = 0.5f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = p.tx)) { Text(t.uppercase(), maxLines = 1, fontSize = 13.sp) }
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
            onDismissRequest = { showApps = false }, shape = Cut,
            title = { Text("Приложения мимо VPN") },
            confirmButton = { TextButton(onClick = { store.bypass = chosen; bypassN = chosen.size; showApps = false }) { Text("ГОТОВО") } },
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
            onDismissRequest = { showUa = false }, shape = Cut,
            title = { Text("User-Agent подписки") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Некоторые провайдеры отдают подписку только известным клиентам. Укажите значение из инструкции провайдера.",
                        fontSize = 13.sp, color = P.mu)
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, shape = CutS)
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
                }) { Text("СОХРАНИТЬ") }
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

    private fun pickWallpaper() =
        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    private fun setWall(m: Int) {
        if (m == 3 && wallBmp == null) { pickWallpaper(); return }
        wallMode = m; store.wallMode = m
    }

    /** Copies the chosen photo into app storage (downscaled, rotated by EXIF) so it survives restarts. */
    private fun saveWallpaper(uri: Uri) = pool.execute {
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > 1800 || opts.outHeight / sample > 1800) sample *= 2
            val bmp = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: error("decode")
            val orient = contentResolver.openInputStream(uri)?.use {
                android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
            } ?: 1
            val deg = when (orient) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
            val out = if (deg != 0f) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true) else bmp
            java.io.File(filesDir, "wallpaper.jpg").outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            runOnUiThread { wallBmp = out.asImageBitmap(); wallMode = 3; store.wallMode = 3 }
        } catch (e: Exception) { toast("Не удалось загрузить фото") }
    }

    private fun loadWallpaper() = pool.execute {
        val f = java.io.File(filesDir, "wallpaper.jpg")
        if (f.exists()) BitmapFactory.decodeFile(f.path)?.let { b -> runOnUiThread { wallBmp = b.asImageBitmap() } }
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
