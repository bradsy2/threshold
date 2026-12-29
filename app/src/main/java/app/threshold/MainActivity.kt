package app.threshold

import android.app.Activity
import android.app.AppOpsManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import app.threshold.model.*
import app.threshold.vpn.Notifier
import app.threshold.vpn.State
import app.threshold.vpn.ThresholdVpnService
import app.threshold.vpn.WatchService
import app.threshold.vpn.fmtSpeed
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

private class Pal(
    val dark: Boolean, val bg: Color, val bg2: Color, val sf: Color, val tx: Color, val mu: Color,
    val ac: Color, val acHi: Color, val onAc: Color, val ln: Color,
    val bad: Color, val good: Color, val warn: Color,
)

/** One neon accent at a time; it is used only for state (power button, status, active controls). */
private val Accents = listOf(
    "Фиолет" to Color(0xFFA58BFF),
    "Циан" to Color(0xFF35E0E6),
    "Лайм" to Color(0xFFB8F05A),
    "Розовый" to Color(0xFFFF6FD8),
)

private fun palette(dark: Boolean, accent: Int): Pal {
    val a = Accents[accent.coerceIn(0, Accents.lastIndex)].second
    return if (dark) Pal(true, Color(0xFF08090B), lerp(Color(0xFF08090B), a, 0.08f), Color(0xFF0F1114),
        Color(0xFFE7E9EC), Color(0xFF8A9099), a, lerp(a, Color.White, 0.12f), Color(0xFF0A0B0D), Color(0xFF1D2126),
        Color(0xFFFF6B6B), Color(0xFF4ADE9A), Color(0xFFF2C14E))
    else Pal(false, Color(0xFFF6F7F9), lerp(Color(0xFFF6F7F9), a, 0.10f), Color.White,
        Color(0xFF111418), Color(0xFF5E6670), lerp(a, Color.Black, 0.4f), lerp(a, Color.Black, 0.4f), Color.White, Color(0xFFE1E4E8),
        Color(0xFFC93C3C), Color(0xFF1E9E63), Color(0xFFB7791F))
}

@RequiresApi(31)
private fun dynPal(dark: Boolean, ctx: Context): Pal {
    val d = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    return Pal(dark, d.background, lerp(d.background, d.primary, 0.08f), d.surfaceContainer, d.onSurface, d.onSurfaceVariant,
        d.primary, d.primary, d.onPrimary, d.outlineVariant, d.error,
        if (dark) Color(0xFF4ADE9A) else Color(0xFF1E9E63), if (dark) Color(0xFFF2C14E) else Color(0xFFB7791F))
}

private val LocalPal = staticCompositionLocalOf { palette(true, 0) }
private val P: Pal @Composable get() = LocalPal.current

private val Soft = RoundedCornerShape(12.dp)
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(24.dp),
)
private val Mono = FontFamily.Monospace   // used only for numbers: timer, ping, speeds, IP

/** Material 3 colour scheme from the palette: flat tonal surfaces, hairline outlines, accent only for primary roles. */
private fun scheme(p: Pal): ColorScheme {
    val tint = lerp(p.sf, p.ac, 0.14f)
    val hi = lerp(p.sf, p.tx, 0.05f)
    val top = lerp(p.sf, p.tx, 0.09f)
    val outline = lerp(p.ln, p.mu, 0.4f)
    return if (p.dark) darkColorScheme(
        primary = p.ac, onPrimary = p.onAc, primaryContainer = tint, onPrimaryContainer = p.tx,
        secondary = p.ac, onSecondary = p.onAc, secondaryContainer = tint, onSecondaryContainer = p.tx,
        tertiary = p.ac, onTertiary = p.onAc, background = p.bg, onBackground = p.tx,
        surface = p.sf, onSurface = p.tx, surfaceVariant = hi, onSurfaceVariant = p.mu,
        outline = outline, outlineVariant = p.ln, error = p.bad, surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.bg, surfaceContainerLow = p.sf, surfaceContainer = p.sf,
        surfaceContainerHigh = hi, surfaceContainerHighest = top)
    else lightColorScheme(
        primary = p.ac, onPrimary = p.onAc, primaryContainer = tint, onPrimaryContainer = p.tx,
        secondary = p.ac, onSecondary = p.onAc, secondaryContainer = tint, onSecondaryContainer = p.tx,
        tertiary = p.ac, onTertiary = p.onAc, background = p.bg, onBackground = p.tx,
        surface = p.sf, onSurface = p.tx, surfaceVariant = hi, onSurfaceVariant = p.mu,
        outline = outline, outlineVariant = p.ln, error = p.bad, surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.bg, surfaceContainerLow = p.sf, surfaceContainer = p.sf,
        surfaceContainerHigh = hi, surfaceContainerHighest = top)
}

private fun appTypography(): Typography = Typography()

/** Visible focus ring for D-pad / remote control navigation (Android TV). */
@Composable
private fun Modifier.focusGlow(shape: Shape, color: Color): Modifier {
    var f by remember { mutableStateOf(false) }
    return this.onFocusChanged { f = it.isFocused }.then(if (f) Modifier.border(2.dp, color, shape) else Modifier)
}

/** "Servers" icon (stacked units), drawn here because the core icon set has no suitable one. */
private val DnsIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Servers", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = addPathNodes("M20,13H4c-0.55,0 -1,0.45 -1,1v6c0,0.55 0.45,1 1,1h16c0.55,0 1,-0.45 1,-1v-6c0,-0.55 -0.45,-1 -1,-1zM7,19c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM20,3H4c-0.55,0 -1,0.45 -1,1v6c0,0.55 0.45,1 1,1h16c0.55,0 1,-0.45 1,-1V4c0,-0.55 -0.45,-1 -1,-1zM7,9c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2z"),
            pathFillType = PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        .build()
}

private data class Leaks(val ip: Boolean? = null, val dns: Boolean? = null, val ipv6: Boolean? = null)
private data class IpPair(val direct: Net.IpInfo?, val vpn: Net.IpInfo?)

private fun pingColor(p: Pal, ping: Int?): Color = when {
    ping == null -> p.bad; ping < 120 -> p.good; ping < 250 -> p.warn; else -> p.bad
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
class MainActivity : ComponentActivity() {
    private val store by lazy { Store(this) }
    private var subs by mutableStateOf(listOf<Sub>())
    private val allServersCache by derivedStateOf { subs.flatMap { it.links.mapNotNull(LinkParser::parse) } }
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
    private var tick by mutableIntStateOf(0)
    private var pingAt = 0L
    private var addMode by mutableStateOf(false)     // the Add screen is shown inside the Servers tab
    private var paramsDlg by mutableStateOf(false)
    private var tvDlg by mutableStateOf(false)
    private var onboard by mutableStateOf(false)
    private var updateInfo by mutableStateOf<UpdateInfo?>(null)
    private var updProgress by mutableIntStateOf(-1)
    private val appVersion by lazy {
        val pi = packageManager.getPackageInfo(packageName, 0)
        "${pi.versionName ?: ""} (сборка ${PackageInfoCompat.getLongVersionCode(pi)})"
    }
    private var subDlg by mutableStateOf(false)
    private var picker by mutableIntStateOf(0)       // 1 = pick server, 2 = pick multihop entry server
    private var appsDlg by mutableIntStateOf(0)      // 1 = bypass, 2 = only through VPN, 3 = auto-connect triggers
    private var qrText by mutableStateOf<String?>(null)
    private var speedDlg by mutableStateOf(false)
    private var ipDlg by mutableStateOf(false)
    private var histDlg by mutableStateOf(false)
    private var filter by mutableIntStateOf(0)
    private var sortPing by mutableStateOf(false)
    private var spDirect by mutableStateOf<Net.Speed?>(null)
    private var spVpn by mutableStateOf<Net.Speed?>(null)
    private var spBusy by mutableStateOf<String?>(null)
    private var leaks by mutableStateOf(Leaks())
    private var ipRes by mutableStateOf(IpPair(null, null))
    private var checking by mutableStateOf(false)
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
        installSplashScreen()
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
        syncWatch()
        pool.execute { runCatching { Class.forName("libv2ray.Libv2ray") } }   // loads the Go runtime before the first tap
        window.decorView.postDelayed({ if (store.autoBest || store.profile != 0) pingAll() }, 1500)
        onboard = !store.onboarded && subs.isEmpty()
        if (System.currentTimeMillis() - store.lastUpdateCheck > 12 * 3_600_000L) checkUpdate(false)
        if (savedInstanceState == null) handleIntent(intent)
        val now = System.currentTimeMillis()
        subs.filter { it.url.isNotEmpty() && now - it.updated > it.intervalH * 3_600_000L }.forEach { addSub(it.url) }
        setContent {
            val dark = when (themeV) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            val ctx = LocalContext.current
            val pal = if (accentV == 4 && Build.VERSION.SDK_INT >= 31) dynPal(dark, ctx) else palette(dark, accentV)
            val view = LocalView.current
            SideEffect {
                val c = WindowCompat.getInsetsController((view.context as Activity).window, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
            CompositionLocalProvider(LocalPal provides pal) { MaterialTheme(colorScheme = scheme(pal), typography = remember { appTypography() }, shapes = AppShapes) { Root() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    // ---------- UI ----------

    @Composable
    private fun Root() {
        val p = P
        var tab by rememberSaveable { mutableIntStateOf(0) }
        val cur by State.currentLink.collectAsState()
        LaunchedEffect(cur) { cur?.let { if (it != selected) selected = it } }
        BackHandler(enabled = addMode) { addMode = false }
        Box(Modifier.fillMaxSize().background(p.bg)) {
            // a very faint tint at the top is the only decoration of the background
            Box(Modifier.fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(p.bg2, Color.Transparent))))
            if (tab == 0 && wallMode != 0) Wallpaper()
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 560.dp).fillMaxHeight()) {
                        Crossfade(targetState = tab, animationSpec = tween(180), label = "tab") { t ->
                        when (t) {
                            0 -> Home { tab = 1; addMode = true }
                            1 -> if (addMode) AddScreen { addMode = false } else Servers { addMode = true }
                            else -> SettingsScreen()
                        }
                        }
                    }
                }
                HorizontalDivider(color = p.ln)
                NavigationBar(containerColor = p.sf) {
                    listOf("Главная" to Icons.Filled.Home, "Серверы" to DnsIcon, "Настройки" to Icons.Filled.Settings).forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(selected = tab == i, onClick = { if (i == 1) addMode = false; tab = i },
                            icon = { Icon(icon, label, Modifier.size(26.dp)) },
                            label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = p.acHi, selectedTextColor = p.acHi,
                                indicatorColor = lerp(p.sf, p.ac, 0.16f), unselectedIconColor = p.mu, unselectedTextColor = p.mu))
                    }
                }
            }
        }
        if (appsDlg != 0) AppsDialog()
        if (showUa) UaDialog()
        if (picker != 0) ServerPicker()
        qrText?.let { QrDialog(it) }
        if (speedDlg) SpeedDialog()
        if (ipDlg) IpDialog()
        if (histDlg) HistoryDialog()
        if (paramsDlg) ParamsSheet()
        if (subDlg) SubSheet()
        if (tvDlg) TvSheet()
        if (onboard) Onboarding(
            onStart = { onboard = false; store.onboarded = true; tab = 1; addMode = true },
            onSkip = { onboard = false; store.onboarded = true })
    }

    // ----- wallpapers: muted, built from the current accent -----

    @Composable
    private fun Wallpaper() {
        val p = P
        Box(Modifier.fillMaxSize()) {
            when (wallMode) {
                1 -> Horizon()
                2 -> Skyline()
                3 -> wallBmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Box(Modifier.fillMaxSize().background(p.bg.copy(alpha = wallDim / 100f)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to p.bg)))
        }
    }

    @Composable
    private fun Horizon() {
        val p = P
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val hor = h * 0.42f
            drawRect(Brush.radialGradient(listOf(p.acHi.copy(alpha = 0.14f), Color.Transparent), Offset(w / 2, hor), w * 0.8f))
            drawLine(p.acHi.copy(alpha = 0.25f), Offset(0f, hor), Offset(w, hor), 1.5f)
            var y = hor
            var step = 10f
            while (y < h) {
                y += step; step *= 1.3f
                drawLine(p.acHi.copy(alpha = 0.07f), Offset(0f, y), Offset(w, y), 1f)
            }
            for (i in -8..8) drawLine(p.acHi.copy(alpha = 0.06f), Offset(w / 2 + i * 10f, hor), Offset(w / 2 + i * w * 0.14f, h), 1f)
        }
    }

    @Composable
    private fun Skyline() {
        val p = P
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val u = w / 360f
            listOf(0.10f, 0.06f, 0.0f).forEachIndexed { li, t ->
                val col = lerp(p.bg, p.acHi, t)
                val rnd = java.util.Random(5L + li)
                val ground = h * (0.62f + li * 0.1f)
                var x = -10f * u
                while (x < w) {
                    val bw = (26 + rnd.nextInt(50)) * u
                    val bh = (60 + rnd.nextInt(150)) * u * (1f - li * 0.15f)
                    val top = ground - bh
                    drawRect(col, Offset(x, top), Size(bw, h - top))
                    if (li < 2) {
                        var wy = top + 8 * u
                        while (wy < ground - 6 * u) {
                            var wx = x + 5 * u
                            while (wx < x + bw - 8 * u) {
                                if (rnd.nextInt(14) == 0) drawRect(p.acHi.copy(alpha = 0.28f), Offset(wx, wy), Size(3 * u, 4 * u))
                                wx += 9 * u
                            }
                            wy += 11 * u
                        }
                    }
                    x += bw + rnd.nextInt(5) * u
                }
            }
        }
    }

    // ----- Home -----

    @Composable
    private fun Home(goServers: () -> Unit) {
        val p = P
        val unused = tick
        val on by State.connected.collectAsState()
        val err by State.error.collectAsState()
        val since by State.since.collectAsState()
        val busy by State.connecting.collectAsState()
        LaunchedEffect(on) {
            if (on) { delay(1200); testHomePing(); runIpCheck() } else { homePing = null; leaks = Leaks() }
        }
        val s = allServers().firstOrNull { it.raw == selected }
        val statusColor by animateColorAsState(if (on || busy) p.acHi else p.tx, label = "status")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)))
                Spacer(Modifier.width(10.dp))
                Text("Threshold", color = p.tx, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(20.dp))
            updateInfo?.let { Spacer(Modifier.height(12.dp)); UpdateBanner(it) }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (busy) "Подключение…" else if (on) "Подключено" else "Отключено", color = statusColor,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s?.name ?: "Сервер не выбран", color = p.mu, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
                    if (on) {
                        Text("  ·  ", color = p.mu, style = MaterialTheme.typography.bodyMedium)
                        TimerText(since)
                    }
                }
                Spacer(Modifier.height(16.dp))
                PowerButton(on, busy) { if (on) stopVpn() else connect() }
                Spacer(Modifier.height(8.dp))
                Stats(on)
            }
            err?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = p.bad, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(16.dp))
            QuickSwitch()
            if (allServers().isEmpty()) EmptyHint(goServers) else ServerRow(s)
            Spacer(Modifier.height(12.dp))
            Protection(on)
            Spacer(Modifier.height(12.dp))
            subs.firstOrNull { selected in it.links && it.url.isNotEmpty() }?.let { SubCompact(it); Spacer(Modifier.height(12.dp)) }
            ParamsRow()
            Spacer(Modifier.height(20.dp))
        }
    }

    @Composable
    private fun TimerText(since: Long) {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(since) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
        val secs = if (since > 0) ((now - since) / 1000).coerceAtLeast(0) else 0L
        Text("%02d:%02d:%02d".format(secs / 3600, secs / 60 % 60, secs % 60), color = P.mu, fontFamily = Mono,
            style = MaterialTheme.typography.bodyMedium)
    }

    /** Round, calm: a hairline ring when off; a thin accent ring and a faint halo when on. */
    @Composable
    private fun PowerButton(on: Boolean, busy: Boolean, onClick: () -> Unit) {
        val p = P
        val ring by animateColorAsState(if (on) p.acHi else p.ln, label = "ring")
        val glyph by animateColorAsState(if (on) p.acHi else p.mu, label = "glyph")
        val haptic = LocalHapticFeedback.current
        Box(Modifier.size(184.dp), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(p.acHi.copy(alpha = 0.16f), Color.Transparent)), CircleShape))
            if (busy) CircularProgressIndicator(Modifier.size(134.dp), color = p.acHi, strokeWidth = 2.dp)
            Box(Modifier.size(124.dp).clip(CircleShape).background(p.sf)
                .border(if (on) 2.dp else 1.dp, ring, CircleShape).focusGlow(CircleShape, p.acHi).clickable(enabled = !busy) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(40.dp)) {
                    val w = 4.dp.toPx()
                    drawArc(glyph, -60f, 300f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w),
                        style = Stroke(w, cap = StrokeCap.Round))
                    drawLine(glyph, Offset(size.width / 2, w / 2), Offset(size.width / 2, size.height * 0.5f), w, StrokeCap.Round)
                }
            }
        }
    }

    @Composable
    private fun Stats(on: Boolean) {
        val p = P
        val hist by State.history.collectAsState()
        val sp by State.speed.collectAsState()
        val v = homePing
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("Пинг", when { pinging -> "…"; v == null -> "—"; else -> "$v мс" }, if (v == null) p.mu else pingColor(p, v)) { testHomePing() }
            Stat("Загрузка", if (on) fmtSpeed(sp.first) else "—", if (on) p.acHi else p.mu, null)
            Stat("Отдача", if (on) fmtSpeed(sp.second) else "—", if (on) p.tx else p.mu, null)
        }
        if (on) { Spacer(Modifier.height(8.dp)); Sparkline(hist) }
    }

    @Composable
    private fun Stat(label: String, value: String, color: Color, onClick: (() -> Unit)?) {
        val p = P
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clip(Soft).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(label, color = p.mu, style = MaterialTheme.typography.labelSmall)
            Text(value, color = color, fontFamily = Mono, style = MaterialTheme.typography.titleMedium)
        }
    }

    @Composable
    private fun Sparkline(hist: List<Pair<Long, Long>>) {
        val p = P
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            if (hist.size > 1) {
                val mx = hist.maxOf { maxOf(it.first, it.second) }.coerceAtLeast(1024L).toFloat()
                fun line(sel: (Pair<Long, Long>) -> Long, c: Color) {
                    val pth = Path()
                    hist.forEachIndexed { i, s ->
                        val x = size.width * (60 - hist.size + i) / 59f
                        val y = size.height * (1f - sel(s) / mx)
                        if (i == 0) pth.moveTo(x, y) else pth.lineTo(x, y)
                    }
                    drawPath(pth, c, style = Stroke(1.5.dp.toPx()))
                }
                line({ it.second }, p.mu.copy(alpha = 0.6f))
                line({ it.first }, p.acHi)
            }
        }
    }

    @Composable
    private fun QuickSwitch() {
        val unused = tick
        val favs = allServers().filter { it.stableId() in store.favs }.take(6)
        if (favs.isEmpty()) return
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            favs.forEach { s ->
                FilterChip(selected = s.raw == selected, onClick = { selectServer(s.raw) },
                    label = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp)) })
            }
        }
    }

    @Composable
    private fun ServerRow(s: Server?) {
        val p = P
        OutlinedCard(onClick = { picker = 1 }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, p.ln),
            colors = CardDefaults.outlinedCardColors(containerColor = p.sf)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Сервер", color = p.mu, style = MaterialTheme.typography.labelMedium)
                    Text(s?.name ?: "Не выбран", color = p.tx, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s != null) ProtoBadge(s)
                }
                Text("Сменить", color = p.acHi, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    /** Small protocol tag instead of the raw config line. */
    @Composable
    private fun ProtoBadge(s: Server) {
        val p = P
        Surface(shape = RoundedCornerShape(6.dp), color = Color.Transparent, border = BorderStroke(1.dp, p.ln)) {
            Text(badgeText(s), color = p.mu, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }

    @Composable
    private fun EmptyHint(goServers: () -> Unit) {
        val p = P
        Panel {
            Text("Серверов пока нет", color = p.tx, style = MaterialTheme.typography.titleMedium)
            Text("Добавьте подписку, ключ или отсканируйте QR-код.", color = p.mu, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = goServers, shape = Soft) { Text("Добавить сервер") }
        }
    }

    /** One quiet line on the home screen; the details (pills, IP, speed test) live in the dialog. */
    @Composable
    private fun Protection(on: Boolean) {
        val p = P
        val l = leaks
        val known = listOf(l.ip, l.dns, l.ipv6)
        val summary: Pair<String, Color> = when {
            !on -> "VPN выключен" to p.mu
            known.any { it == false } -> "Есть утечки" to p.bad
            known.all { it == true } -> "Всё в порядке" to p.good
            else -> "Проверяю…" to p.mu
        }
        OutlinedCard(onClick = { ipDlg = true; if (State.connected.value) runIpCheck() }, modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, p.ln), colors = CardDefaults.outlinedCardColors(containerColor = p.sf)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(summary.second))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Защита", color = p.mu, style = MaterialTheme.typography.labelMedium)
                    Text(summary.first, color = summary.second, style = MaterialTheme.typography.titleSmall)
                }
                Text("Подробнее", color = p.mu, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    @Composable
    private fun ProtectionPills(on: Boolean) {
        val l = leaks
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill("IP", l.ip, "скрыт", "не скрыт", on)
            StatusPill("DNS", l.dns, "в туннеле", "утечка", on)
            StatusPill("IPv6", l.ipv6, "защищён", "утечка", on)
            if (on && bypassActive()) StatusPill("Обход", true, "активен", "", on)
        }
    }

    @Composable
    private fun StatusPill(label: String, ok: Boolean?, good: String, bad: String, on: Boolean) {
        val p = P
        val c = when (ok) { true -> p.good; false -> p.bad; null -> p.mu }
        val text = when (ok) { true -> good; false -> bad; null -> if (on) "проверка" else "—" }
        Surface(shape = RoundedCornerShape(50), color = c.copy(alpha = 0.10f), border = BorderStroke(1.dp, c.copy(alpha = 0.35f))) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(6.dp))
                Text(label, color = p.tx, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.width(6.dp))
                Text(text, color = c, style = MaterialTheme.typography.labelMedium)
            }
        }
    }



    @Composable
    private fun ParamsContent() {
        val p = P
        val unused = tick
        val mode = store.splitMode
        val n = if (mode == 2) store.onlyApps.size else store.bypass.size
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Label("Режим")
            Seg(listOf("Обычный", "Игры", "Стриминг"), store.profile) { cfg { profile = it } }
            when (store.profile) {
                1 -> Text("Сервер с минимальным пингом", color = p.mu, style = MaterialTheme.typography.bodySmall)
                2 -> Text("Серверы для видео, иначе лучший по пингу", color = p.mu, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(color = p.ln)
            Label("Раздельное туннелирование")
            Seg(listOf("Все", "Кроме", "Только"), mode) { setSplit(it) }
            when {
                mode == 0 -> Text("Все приложения идут через VPN", color = p.mu, style = MaterialTheme.typography.bodySmall)
                n == 0 -> Button(onClick = { appsDlg = mode }, shape = Soft, modifier = Modifier.fillMaxWidth()) {
                    Text(if (mode == 1) "Выбрать приложения мимо VPN" else "Выбрать приложения для VPN")
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("$n", color = p.acHi, fontFamily = Mono, style = MaterialTheme.typography.headlineMedium)
                            Text(" " + appsWord(n), color = p.tx, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
                        }
                        Text(if (mode == 1) "идут мимо VPN" else "идут только через VPN", color = p.mu, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = { appsDlg = mode }, shape = Soft) { Text("Изменить") }
                }
            }
        }
    }

    @Composable
    private fun SubCard(sub: Sub) {
        val p = P
        val deltas = usageDeltas(sub)
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(sub.title, color = p.tx, style = MaterialTheme.typography.titleMedium)
                    if (sub.updated > 0) Text("Обновлено ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sub.updated))}",
                        color = p.mu, style = MaterialTheme.typography.bodySmall)
                }
                if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), color = p.acHi, strokeWidth = 2.dp)
                else TextButton(onClick = { addSub(sub.url) }) { Text("Обновить") }
            }
            if (sub.total > 0) {
                val left = (sub.total - sub.used).coerceAtLeast(0)
                val g = gb(left)
                val frac = left.toFloat() / sub.total
                val lvl = when { frac < 0.1f -> p.bad; frac < 0.25f -> p.warn; else -> p.acHi }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(g.substringBeforeLast(' '), color = lvl, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 44.sp,
                        style = MaterialTheme.typography.displaySmall.copy(shadow = Shadow(lvl.copy(alpha = 0.35f), blurRadius = 8f)))
                    Text(" " + g.substringAfterLast(' '), color = p.mu, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    Text("осталось", color = p.mu, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                }
                Text("из ${gb(sub.total)}" + if (sub.expire > 0) " · до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                    color = p.mu, style = MaterialTheme.typography.bodySmall)
                Meter(frac, lvl)
                Surface(shape = Soft, color = lerp(p.sf, lvl, 0.10f)) {
                    Text(forecast(sub, left, deltas), color = p.tx, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp))
                }
                if (deltas.size >= 2) UsageBars(deltas)
            }
        }
    }

    @Composable
    private fun UsageBars(deltas: List<Pair<String, Long>>) {
        val p = P
        val last = deltas.takeLast(14)
        Text("Расход по дням", color = p.mu, style = MaterialTheme.typography.labelMedium)
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val mx = last.maxOf { it.second }.coerceAtLeast(1L).toFloat()
            val bw = size.width / 14f
            last.forEachIndexed { i, d ->
                val h = size.height * (d.second / mx).coerceAtLeast(0.04f)
                drawRect(if (i == last.lastIndex) p.acHi else p.mu.copy(alpha = 0.35f),
                    Offset(size.width - (last.size - i) * bw + bw * 0.2f, size.height - h), Size(bw * 0.6f, h))
            }
        }
    }

    @Composable
    private fun Meter(frac: Float, color: Color) {
        val p = P
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(lerp(p.ln, p.mu, 0.25f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0.03f, 1f))
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color))))
        }
    }

    @Composable
    private fun Servers(goAdd: () -> Unit) {
        val p = P
        val unused = tick
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Title("Серверы", Modifier.weight(1f))
                IconButton(onClick = goAdd) { Icon(Icons.Filled.Add, "Добавить сервер", tint = p.tx) }
                TextButton(onClick = ::pingAll) { Text("Пинг") }
                TextButton(onClick = ::selectBest) { Text("Лучший") }
            }
            if (subs.all { it.links.isEmpty() }) {
                Text("Список пуст. Добавьте подписку, QR или ключ.", color = p.mu)
                Spacer(Modifier.height(12.dp))
                Button(onClick = goAdd, shape = Soft) { Text("Добавить сервер") }
                return@Column
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Все", "Избранные", "Обход", "Стриминг").forEachIndexed { i, l ->
                    FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(l) })
                }
                FilterChip(selected = sortPing, onClick = { sortPing = !sortPing }, label = { Text("По пингу") })
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                subs.forEach { sub ->
                    val list = sub.links.mapNotNull(LinkParser::parse).filter { matches(it) }
                        .let { l -> if (sortPing) l.sortedBy { s -> pings[s.raw] ?: Int.MAX_VALUE } else l }
                    if (list.isNotEmpty()) {
                        item(key = "h" + sub.url + sub.title) { SubHeader(sub) }
                        items(list, key = { sub.url + "|" + it.raw }) { s ->
                            ServerItem(s, s.raw == selected, pings.containsKey(s.raw), pings[s.raw], { selectServer(s.raw) }, true)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SubHeader(sub: Sub) {
        val p = P
        Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sub.title, color = p.tx, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (sub.url.isNotEmpty()) {
                    TextButton(onClick = { qrText = sub.url }) { Text("QR") }
                    TextButton(onClick = { addSub(sub.url) }) { Text("Обновить") }
                }
            }
            if (sub.total > 0) {
                Text("${gb(sub.used)} из ${gb(sub.total)}" +
                    if (sub.expire > 0) " · до ${DateFormat.getDateInstance().format(Date(sub.expire * 1000))}" else "",
                    color = p.mu, style = MaterialTheme.typography.bodySmall)
                Meter((sub.total - sub.used).toFloat() / sub.total, p.acHi)
            }
        }
    }

    @Composable
    private fun ServerItem(s: Server, sel: Boolean, hasPing: Boolean, ping: Int?, onClick: () -> Unit, actions: Boolean) {
        val p = P
        val unused = tick
        var menu by remember { mutableStateOf(false) }
        val fav = s.stableId() in store.favs
        OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().then(
            if (sel) Modifier.shadow(6.dp, MaterialTheme.shapes.medium, ambientColor = p.acHi.copy(alpha = 0.5f), spotColor = p.acHi.copy(alpha = 0.5f)) else Modifier),
            colors = CardDefaults.outlinedCardColors(containerColor = if (sel) lerp(p.sf, p.ac, 0.08f) else p.sf),
            border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) p.acHi else p.ln)) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(subtitle(s), color = p.mu, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasPing) Text(ping?.let { "$it мс" } ?: "нет ответа", color = pingColor(p, ping),
                            fontFamily = Mono, style = MaterialTheme.typography.labelLarge)
                        if (actions) {
                            IconButton(onClick = { toggleFav(s) }) { Icon(Icons.Filled.Star, "Избранное", tint = if (fav) p.warn else p.mu.copy(alpha = 0.6f)) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Меню", tint = p.mu) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("QR-код") }, onClick = { menu = false; qrText = s.raw })
                                    DropdownMenuItem(text = { Text("Поделиться ключом") }, onClick = { menu = false; share(s.raw) })
                                    DropdownMenuItem(text = { Text("Удалить") }, onClick = { menu = false; deleteServer(s.raw) })
                                }
                            }
                        }
                    }
                })
        }
    }

    /** Bottom sheet with every server: favourites first, then by ping. Also picks the entry server for multihop. */
    @Composable
    private fun ServerPicker() {
        val p = P
        val unused = tick
        val entry = picker == 2
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val list = allServers().sortedWith(compareByDescending<Server> { it.stableId() in store.favs }.thenBy { pings[it.raw] ?: Int.MAX_VALUE })
        ModalBottomSheet(onDismissRequest = { picker = 0 }, sheetState = sheet, containerColor = p.sf) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (entry) "Входной сервер (мультихоп)" else "Выбор сервера", color = p.tx,
                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = ::pingAll) { Text("Пинг") }
                    if (!entry) TextButton(onClick = { selectBest(); picker = 0 }) { Text("Автовыбор") }
                }
                LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.raw }) { s ->
                        ServerItem(s, if (entry) s.raw == store.hop else s.raw == selected, pings.containsKey(s.raw), pings[s.raw], {
                            if (entry) cfg { hop = s.raw } else selectServer(s.raw)
                            picker = 0
                        }, false)
                    }
                }
            }
        }
    }

    // ----- Add / Settings -----

    @Composable
    private fun AddScreen(goServers: () -> Unit) {
        val p = P
        var text by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = goServers) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад", tint = p.tx) }
                Title("Добавить")
            }
            Text("Ссылка подписки, ключи vless, vmess, trojan, ss, socks, wireguard, hysteria2, JSON-конфиг или содержимое подписки.",
                color = p.mu, style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                label = { Text("Ссылка или ключ") })
            Button(onClick = { addFrom(text); text = ""; goServers() }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Импортировать") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) OutlinedButton(onClick = {
                    scanner.launch(ScanOptions().setBeepEnabled(false).setPrompt("Наведите камеру на QR-код"))
                }, shape = Soft, modifier = Modifier.weight(1f)) { Text("Скан QR", maxLines = 1) }
                OutlinedButton(onClick = {
                    val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cb.primaryClip?.getItemAt(0)?.text?.toString()?.let { addFrom(it); goServers() }
                }, shape = Soft, modifier = Modifier.weight(1f)) { Text("Из буфера", maxLines = 1) }
                OutlinedButton(onClick = { exportAll() }, shape = Soft, modifier = Modifier.weight(1f)) { Text("Экспорт", maxLines = 1) }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val p = P
        val unused = tick
        val ao by State.alwaysOn.collectAsState()
        val ld by State.lockdown.collectAsState()
        val names = Accents.map { it.first } + (if (Build.VERSION.SDK_INT >= 31) listOf("Material You") else emptyList())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Настройки")
            Panel {
                Label("Тема")
                Seg(listOf("Авто", "Тёмная", "Светлая"), themeV) { themeV = it; store.theme = it }
                Label("Акцент")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEachIndexed { i, n -> FilterChip(selected = accentV == i, onClick = { accentV = i; store.accent = i }, label = { Text(n) }) }
                }
            }
            Panel {
                Label("Обои главного экрана")
                Seg(listOf("Нет", "Горизонт", "Город", "Фото"), wallMode) { setWall(it) }
                OutlinedButton(onClick = { pickWallpaper() }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Выбрать фото из галереи") }
                Text("Затемнение: $wallDim%", color = p.mu, style = MaterialTheme.typography.bodySmall)
                Slider(value = wallDim.toFloat(), onValueChange = { wallDim = it.toInt() },
                    onValueChangeFinished = { store.wallDim = wallDim }, valueRange = 0f..90f)
            }
            Panel {
                Label("Kill switch")
                Seg(listOf("Выкл", "Мягкий"), store.killMode) { cfg { killMode = it } }
                Text("Мягкий: если туннель оборвался, трафик блокируется, пока ядро не переподключится. Исключения: приложения из режима «Кроме выбранных».",
                    color = p.mu, style = MaterialTheme.typography.bodySmall)
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Жёсткий: Always-on VPN в системе") },
                    supportingContent = { Text("Always-on: ${if (ao) "вкл" else "выкл или нет данных"}, блокировка без VPN: ${if (ld) "вкл" else "выкл или нет данных"}. Включается в настройках Android.") },
                    modifier = Modifier.clickable { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) })
            }
            Panel {
                Label("Автоподключение")
                SwitchItem("При подключении к Wi-Fi", null, store.autoWifi) { cfg { autoWifi = it }; syncWatch() }
                SwitchItem("При подключении к мобильной сети", null, store.autoMobile) { cfg { autoMobile = it }; syncWatch() }
                SwitchItem("Восстанавливать после потери сети", "Если вы включали VPN сами", store.autoRestore) { cfg { autoRestore = it }; syncWatch() }
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("При запуске приложений (${store.autoApps.size})") },
                    supportingContent = { Text("Нужен доступ к статистике использования: ${if (hasUsageAccess()) "разрешён" else "не разрешён"}") },
                    modifier = Modifier.clickable { appsDlg = 3 })
                if (!hasUsageAccess()) OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Дать доступ к статистике") }
                Text("Для слежения запускается служба с постоянным уведомлением.", color = p.mu, style = MaterialTheme.typography.bodySmall)
            }
            Panel {
                Label("Защита и серверы")
                SwitchItem("Защита от утечки IPv6", "IPv6 идёт в туннель. Если сайты подвисают в мобильной сети, включите «Ускоренный DNS»", store.ipv6Guard) { cfg { ipv6Guard = it } }
                SwitchItem("Блокировщик рекламы и трекеров", "Базовый список доменов", store.adblock) { cfg { adblock = it } }
                SwitchItem("Автовыбор лучшего сервера", "По пингу при каждом подключении", store.autoBest) { cfg { autoBest = it } }
                SwitchItem("Мультихоп", "Трафик идёт через входной сервер, затем через выбранный", store.hopOn) { cfg { hopOn = it } }
                if (store.hopOn) ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Входной сервер") },
                    supportingContent = { Text(store.hop?.let(LinkParser::parse)?.name ?: "не выбран") },
                    modifier = Modifier.clickable { picker = 2 })
            }
            Panel {
                Label("Мобильные сети")
                SwitchItem("Фрагментация TLS", "Помогает, если мобильный оператор режет соединение", frag) { frag = it; store.fragment = it }
                SwitchItem("Ускоренный DNS", "Ядро отвечает на DNS само: кэш и только IPv4. Включите, если сайты долго открываются", store.fastDns) {
                    cfg { fastDns = it }
                    if (State.connected.value) startVpn()
                }
                Text("При смене сети (Wi-Fi и мобильная) ядро перезапускается само, зависших соединений не остаётся.",
                    color = p.mu, style = MaterialTheme.typography.bodySmall)
                Text("MTU: авто даёт 1400 в мобильной сети и 1500 в Wi-Fi", color = p.mu, style = MaterialTheme.typography.bodySmall)
                Seg(listOf("Авто", "1500", "1400", "1280"), listOf(0, 1500, 1400, 1280).indexOf(mtuV).coerceAtLeast(0)) {
                    val m = listOf(0, 1500, 1400, 1280)[it]; mtuV = m; store.mtu = m
                }
            }
            Panel {
                Label("Подписка и данные")
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("User-Agent") }, supportingContent = { Text(ua) },
                    modifier = Modifier.clickable { showUa = true })
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("История подключений") }, modifier = Modifier.clickable { histDlg = true })
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Экспорт ключей") }, supportingContent = { Text("Поделиться ссылками и подписками") },
                    modifier = Modifier.clickable { exportAll() })
            }
            Panel {
                Label("Приложение")
                SwitchItem("Плитка в шторке открывает приложение", "Выключите, чтобы плитка включала и выключала VPN",
                    store.tileOpensApp) { cfg { tileOpensApp = it } }
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Версия") }, supportingContent = { Text(appVersion) })
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(if (updateInfo != null) "Установить обновление" else "Проверить обновление") },
                    supportingContent = { Text(updateInfo?.let { "Доступна сборка ${it.build}" } ?: "Загрузка с GitHub") },
                    modifier = Modifier.clickable { if (updateInfo != null) installUpdate() else checkUpdate(true) })
                ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("Установка на ТВ") },
                    supportingContent = { Text("Downloader by AFTVnews: ссылка, QR, инструкция") },
                    modifier = Modifier.clickable { tvDlg = true })
            }
            Text("Threshold $appVersion", color = p.mu, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(8.dp))
        }
    }


    // ----- home: compact summaries that open details -----

    @Composable
    private fun ParamsRow() {
        val p = P
        val unused = tick
        val mode = store.splitMode
        val n = if (mode == 2) store.onlyApps.size else store.bypass.size
        val profile = listOf("Обычный", "Игры", "Стриминг")[store.profile.coerceIn(0, 2)]
        val split = when (mode) {
            0 -> "все приложения"
            1 -> if (n == 0) "исключения не выбраны" else "мимо VPN: $n"
            else -> if (n == 0) "приложения не выбраны" else "только $n через VPN"
        }
        OutlinedCard(onClick = { paramsDlg = true }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, p.ln),
            colors = CardDefaults.outlinedCardColors(containerColor = p.sf)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Параметры", color = p.mu, style = MaterialTheme.typography.labelMedium)
                    Text("$profile · $split", color = p.tx, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Изменить", color = p.acHi, style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    @Composable
    private fun ParamsSheet() {
        val p = P
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { paramsDlg = false }, sheetState = sheet, containerColor = p.sf) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Параметры подключения", color = p.tx, style = MaterialTheme.typography.titleMedium)
                ParamsContent()
            }
        }
    }

    /** Short subscription card for the home screen; tap for the full details with the daily usage chart. */
    @Composable
    private fun SubCompact(sub: Sub) {
        val p = P
        OutlinedCard(onClick = { subDlg = true }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, p.ln),
            colors = CardDefaults.outlinedCardColors(containerColor = p.sf)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(sub.title, color = p.mu, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), color = p.acHi, strokeWidth = 2.dp)
                    else IconButton(onClick = { addSub(sub.url) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Refresh, "Обновить", tint = p.mu)
                    }
                }
                if (sub.total > 0) {
                    val left = (sub.total - sub.used).coerceAtLeast(0)
                    val g = gb(left)
                    val frac = left.toFloat() / sub.total
                    val lvl = when { frac < 0.1f -> p.bad; frac < 0.25f -> p.warn; else -> p.acHi }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(g.substringBeforeLast(' '), color = lvl, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 36.sp,
                            style = MaterialTheme.typography.displaySmall.copy(shadow = Shadow(lvl.copy(alpha = 0.35f), blurRadius = 8f)))
                        Text(" " + g.substringAfterLast(' '), color = p.mu, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 5.dp))
                        Spacer(Modifier.weight(1f))
                        Text("осталось", color = p.mu, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Meter(frac, lvl)
                    Text(forecast(sub, left, usageDeltas(sub)), color = p.tx.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                } else Text("Нет данных о трафике", color = p.mu, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    private fun SubSheet() {
        val p = P
        val sub = subs.firstOrNull { selected in it.links && it.url.isNotEmpty() }
        if (sub == null) { subDlg = false; return }
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { subDlg = false }, sheetState = sheet, containerColor = p.sf) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) { SubCard(sub) }
        }
    }

    // ----- distribution, updates, first run -----

    @Composable
    private fun UpdateBanner(info: UpdateInfo) {
        val p = P
        Surface(shape = Soft, color = lerp(p.sf, p.ac, 0.12f), border = BorderStroke(1.dp, p.acHi.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Доступно обновление", color = p.tx, style = MaterialTheme.typography.titleSmall)
                    Text(if (updProgress >= 0) "Загрузка $updProgress%" else "Сборка ${info.build}", color = p.mu,
                        style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { installUpdate() }, shape = Soft, enabled = updProgress < 0) { Text("Установить") }
            }
        }
    }

    /** Install on Android TV / Fire TV with Downloader by AFTVnews: direct link, QR and short code. */
    @Composable
    private fun TvSheet() {
        val p = P
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val bmp = remember { qrBitmap(Release.APK_URL) }
        var code by remember { mutableStateOf(store.downloaderCode.ifEmpty { Release.DL_CODE }) }
        var linkMsg by remember { mutableStateOf<String?>(null) }
        var checkingLink by remember { mutableStateOf(false) }
        ModalBottomSheet(onDismissRequest = { tvDlg = false }, sheetState = sheet, containerColor = p.sf) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Установка на ТВ", color = p.tx, style = MaterialTheme.typography.titleMedium)
                Text("Android TV и Fire TV: через приложение Downloader by AFTVnews.", color = p.mu, style = MaterialTheme.typography.bodyMedium)
                Label("Прямая ссылка")
                Text(Release.APK_URL, color = p.tx, fontFamily = Mono, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(android.content.ClipData.newPlainText("Threshold", Release.APK_URL))
                        toast("Ссылка скопирована")
                    }, shape = Soft, modifier = Modifier.weight(1f)) { Text("Копировать") }
                    OutlinedButton(onClick = { share(Release.APK_URL) }, shape = Soft, modifier = Modifier.weight(1f)) { Text("Поделиться") }
                }
                OutlinedButton(onClick = {
                    if (!checkingLink) {
                        checkingLink = true; linkMsg = null
                        Thread {
                            val c = Updater.checkLink()
                            runOnUiThread {
                                checkingLink = false
                                linkMsg = when {
                                    c == 200 || c == 206 -> "Ссылка работает: Downloader сможет скачать файл"
                                    c == 404 -> "Ошибка 404: репозиторий закрыт или релиза ещё нет. Сделайте репозиторий публичным (GitHub: Settings, Danger Zone, Change visibility) и дождитесь зелёной сборки"
                                    c == -1 -> "Нет соединения с GitHub"
                                    else -> "Сервер ответил кодом $c"
                                }
                            }
                        }.start()
                    }
                }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text(if (checkingLink) "Проверяю…" else "Проверить ссылку") }
                linkMsg?.let { Text(it, color = p.tx.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall) }
                if (bmp != null) Image(bmp.asImageBitmap(), "QR", Modifier.size(150.dp).align(Alignment.CenterHorizontally))
                HorizontalDivider(color = p.ln)
                Label("Короткий код для Downloader")
                Text("Вводить длинную ссылку пультом неудобно. Создайте короткую ссылку на aftv.news из ссылки выше: Downloader принимает её цифровой номер. Сохраните номер здесь, чтобы он был под рукой. Ссылка не содержит номера сборки, поэтому код остаётся рабочим для всех будущих обновлений.",
                    color = p.mu, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = code, onValueChange = { code = it.filter(Char::isDigit); store.downloaderCode = code },
                    singleLine = true, label = { Text("Номер или код") }, modifier = Modifier.fillMaxWidth())
                if (code.isNotEmpty()) Text("Введите в Downloader: $code", color = p.acHi, fontFamily = Mono, style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(color = p.ln)
                Label("Как установить")
                Text("1. Установите Downloader by AFTVnews из магазина приложений ТВ.\n" +
                    "2. Разрешите ему установку: Android TV — Настройки, Настройки устройства, Безопасность и ограничения, Неизвестные источники. " +
                    "Fire TV — Настройки, Мой Fire TV, Параметры разработчика, Установка из неизвестных источников.\n" +
                    "3. В Downloader введите ссылку или код, нажмите Go, затем Install.\n" +
                    "Дальше приложение обновляется само: Настройки, Приложение, Проверить обновление.",
                    color = p.tx.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    @Composable
    private fun Feature(title: String, sub: String) {
        val p = P
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(p.acHi))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = p.tx, style = MaterialTheme.typography.titleSmall)
                Text(sub, color = p.mu, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    private fun Onboarding(onStart: () -> Unit, onSkip: () -> Unit) {
        val p = P
        Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Image(painterResource(R.drawable.logo), null, Modifier.size(88.dp).clip(RoundedCornerShape(20.dp)))
            Spacer(Modifier.height(20.dp))
            Text("Threshold", color = p.tx, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
            Text("Быстрый и спокойный VPN-клиент на ядре Xray", color = p.mu, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Feature("Reality, VLESS и другие протоколы", "Подписки, ключи и QR-коды")
            Feature("Раздельное туннелирование и kill switch", "Вы решаете, что идёт через VPN")
            Feature("Телефон и Android TV", "Один APK, установка через Downloader")
            Spacer(Modifier.weight(1f))
            Button(onClick = onStart, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Добавить подписку") }
            TextButton(onClick = onSkip) { Text("Позже") }
        }
    }

    // ----- shared pieces -----

    @Composable
    private fun SwitchItem(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
        ListItem(colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(title) },
            supportingContent = if (sub != null) ({ Text(sub) }) else null,
            trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
            modifier = Modifier.clickable { onChange(!checked) })
    }

    /** Segmented choice with a clearly filled, softly glowing active segment. */
    @Composable
    private fun Seg(options: List<String>, selectedIdx: Int, onSelect: (Int) -> Unit) {
        val p = P
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, l ->
                val sel = selectedIdx == i
                val shape = RoundedCornerShape(10.dp)
                Box(Modifier.weight(1f)
                    .then(if (sel) Modifier.shadow(8.dp, shape, ambientColor = p.acHi.copy(alpha = 0.4f), spotColor = p.acHi.copy(alpha = 0.4f)) else Modifier)
                    .clip(shape).background(if (sel) lerp(p.sf, p.ac, 0.30f) else Color.Transparent)
                    .border(1.dp, if (sel) p.acHi else p.ln, shape).focusGlow(shape, p.acHi).clickable { onSelect(i) }
                    .padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                    Text(l, color = if (sel) p.acHi else p.mu, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }

    @Composable
    private fun Label(t: String) = Text(t, color = P.mu, style = MaterialTheme.typography.labelLarge)

    @Composable
    private fun Title(t: String, modifier: Modifier = Modifier) =
        Text(t, color = P.tx, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium,
            modifier = modifier.padding(top = 20.dp, bottom = 12.dp))

    @Composable
    private fun Panel(content: @Composable ColumnScope.() -> Unit) {
        val p = P
        OutlinedCard(modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, p.ln),
            colors = CardDefaults.outlinedCardColors(containerColor = p.sf)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }

    // ----- dialogs -----

    @Composable
    private fun AppsDialog() {
        val which = appsDlg
        val pm = packageManager
        val apps = remember {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.sortedBy { it.second }
        }
        var chosen by remember { mutableStateOf(when (which) { 1 -> store.bypass; 2 -> store.onlyApps; else -> store.autoApps }) }
        AlertDialog(
            onDismissRequest = { appsDlg = 0 },
            title = { Text(when (which) { 1 -> "Приложения мимо VPN"; 2 -> "Только через VPN"; else -> "Запуск приложения запускает VPN" }) },
            confirmButton = {
                TextButton(onClick = {
                    when (which) {
                        1 -> store.bypass = chosen
                        2 -> store.onlyApps = chosen
                        else -> store.autoApps = chosen
                    }
                    appsDlg = 0; tick++
                    if (which == 3) syncWatch() else if (State.connected.value) startVpn()
                }) { Text("Готово") }
            },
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
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                    Text("Быстрый выбор", style = MaterialTheme.typography.labelMedium)
                    listOf("Happ/2.7.0/Android", "v2rayNG/1.10.20", "v2raytun/android", "INCY/1.0 (Android)", "Streisand").forEach { q ->
                        AssistChip(onClick = { text = q }, label = { Text(q) })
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

    @Composable
    private fun QrDialog(text: String) {
        val bmp = remember(text) { qrBitmap(text) }
        AlertDialog(
            onDismissRequest = { qrText = null }, title = { Text("QR-код") },
            confirmButton = { TextButton(onClick = { qrText = null }) { Text("Закрыть") } },
            dismissButton = { TextButton(onClick = { share(text) }) { Text("Поделиться") } },
            text = {
                if (bmp != null) Image(bmp.asImageBitmap(), "QR", Modifier.fillMaxWidth().aspectRatio(1f))
                else Text("Ключ слишком длинный для QR-кода. Используйте «Поделиться».")
            })
    }

    @Composable
    private fun SpeedRow(label: String, r: Net.Speed?) {
        val p = P
        Column {
            Text(label, color = p.mu, style = MaterialTheme.typography.labelMedium)
            Text(if (r == null) "нет данных" else "↓ %.1f  ↑ %.1f Мбит/с · пинг %d мс".format(r.down, r.up, r.ping),
                color = p.tx, fontFamily = Mono, style = MaterialTheme.typography.bodyMedium)
        }
    }

    @Composable
    private fun SpeedDialog() {
        val p = P
        val busy = spBusy
        AlertDialog(
            onDismissRequest = { speedDlg = false }, title = { Text("Тест скорости") },
            confirmButton = { TextButton(onClick = { speedDlg = false }) { Text("Закрыть") } },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SpeedRow("Без VPN", spDirect)
                    SpeedRow("Через VPN", spVpn)
                    if (busy != null) Text(busy, color = p.acHi)
                    OutlinedButton(onClick = { runSpeed(false) }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Измерить без VPN") }
                    Button(onClick = { runSpeed(true) }, shape = Soft, enabled = State.connected.value, modifier = Modifier.fillMaxWidth()) { Text("Измерить через VPN") }
                }
            })
    }

    @Composable
    private fun IpRow(label: String, i: Net.IpInfo?) {
        val p = P
        Column {
            Text(label, color = p.mu, style = MaterialTheme.typography.labelMedium)
            if (i == null) Text("нет данных", color = p.mu, style = MaterialTheme.typography.bodyMedium)
            else {
                Text("${i.ip}  ${i.place}", color = p.tx, fontFamily = Mono, style = MaterialTheme.typography.bodyMedium)
                Text(i.org + if (i.flags.isNotEmpty()) " · " + i.flags.joinToString(", ") else "", color = p.mu, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    private fun IpDialog() {
        val p = P
        val r = ipRes
        val v = r.vpn
        val on by State.connected.collectAsState()
        AlertDialog(
            onDismissRequest = { ipDlg = false }, title = { Text("Защита и проверки") },
            confirmButton = { TextButton(onClick = { ipDlg = false }) { Text("Закрыть") } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProtectionPills(on)
                    HorizontalDivider(color = p.ln)
                    IpRow("Без VPN", r.direct)
                    IpRow("Через VPN", v)
                    Text(when {
                        v == null -> "Подключитесь к VPN и повторите проверку"
                        v.bad -> "IP с плохой репутацией: часть сайтов может блокировать"
                        r.direct?.ip == v.ip -> "IP не изменился: трафик идёт мимо VPN"
                        "дата-центр" in v.flags -> "IP чистый; это адрес дата-центра, как у большинства VPN"
                        else -> "IP чистый"
                    }, color = p.tx, style = MaterialTheme.typography.bodyMedium)
                    Text("DNS: запросы идут через туннель (по настройке). IPv6: ${if (store.ipv6Guard) "направлен в туннель" else "не защищён"}. WebRTC проверяется только в браузере, например на browserleaks.com/webrtc.",
                        color = p.mu, style = MaterialTheme.typography.bodySmall)
                    if (checking) Text("Проверяю…", color = p.acHi)
                    Button(onClick = { runIpCheck() }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Проверить IP") }
                    OutlinedButton(onClick = { ipDlg = false; speedDlg = true }, shape = Soft, modifier = Modifier.fillMaxWidth()) { Text("Тест скорости") }
                }
            })
    }

    @Composable
    private fun HistoryDialog() {
        val p = P
        val list = remember { store.history() }
        val df = remember { java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()) }
        AlertDialog(
            onDismissRequest = { histDlg = false }, title = { Text("История подключений") },
            confirmButton = { TextButton(onClick = { histDlg = false }) { Text("Закрыть") } },
            text = {
                if (list.isEmpty()) Text("Пока пусто", color = p.mu)
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list) { s ->
                        Column {
                            Text(s.server, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${df.format(Date(s.start))} · ${(s.end - s.start) / 60000} мин · ↓${fmtBytes(s.down)} ↑${fmtBytes(s.up)}",
                                color = p.mu, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            })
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

    /** Applies a Store change and refreshes the UI. */
    private fun cfg(block: Store.() -> Unit) { store.block(); tick++ }

    private fun subKey(sub: Sub) = Integer.toHexString(sub.url.hashCode())

    private fun usageDeltas(sub: Sub): List<Pair<String, Long>> =
        store.usage(subKey(sub)).zipWithNext { a, b -> b.first to (b.second - a.second).coerceAtLeast(0) }

    private fun forecast(sub: Sub, left: Long, deltas: List<Pair<String, Long>>): String {
        val recent = deltas.takeLast(7).map { it.second }.filter { it > 0 }
        if (recent.isEmpty()) return "Прогноз появится после нескольких дней использования"
        val avg = recent.average()
        val days = (left / avg).toInt()
        val untilExp = if (sub.expire > 0) ((sub.expire * 1000 - System.currentTimeMillis()) / 86_400_000L).toInt() else null
        return if (untilExp != null && days >= untilExp) "Хватит до конца подписки · ${gb(avg.toLong())}/день"
        else "Хватит примерно на $days дн. · ${gb(avg.toLong())}/день"
    }

    private fun isStream(s: Server) = Regex("(?i)stream|стрим|netflix|youtube|video|\\btv\\b").containsMatchIn(s.name)

    /** 0 = regular, 1 = built for bypassing blocks (Reality / modern transports), 2 = streaming. */
    private fun kindOf(s: Server): Int = when {
        isStream(s) -> 2
        s.params["security"] == "reality" || (s.params["type"] ?: "") in listOf("xhttp", "splithttp", "httpupgrade", "grpc") -> 1
        else -> 0
    }

    private fun matches(s: Server): Boolean = when (filter) {
        1 -> s.stableId() in store.favs
        2 -> kindOf(s) == 1
        3 -> kindOf(s) == 2
        else -> true
    }

    private fun badgeText(s: Server): String {
        val proto = when (s.proto) {
            "vless" -> "VLESS"; "vmess" -> "VMess"; "trojan" -> "Trojan"; "ss" -> "Shadowsocks"; "hysteria2" -> "Hysteria2"
            "wireguard" -> "WireGuard"; "socks" -> "SOCKS"; "json" -> "Xray"; else -> s.proto.uppercase()
        }
        val sec = when (s.params["security"]) { "reality" -> " · Reality"; "tls" -> " · TLS"; else -> "" }
        return proto + sec
    }

    private fun subtitle(s: Server): String = badgeText(s) + if (s.proto == "tuic") " — не поддерживается" else ""

    private fun appsWord(n: Int): String = when {
        n % 10 == 1 && n % 100 != 11 -> "приложение"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "приложения"
        else -> "приложений"
    }

    private fun toggleFav(s: Server) = cfg {
        val id = s.stableId()
        favs = if (id in favs) favs - id else favs + id
    }

    private fun share(text: String) = startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Поделиться"))

    private fun exportAll() {
        val text = subs.flatMap { if (it.url.isNotEmpty()) listOf(it.url) else it.links }.joinToString("\n")
        if (text.isEmpty()) toast("Нечего экспортировать") else share(text)
    }

    private fun qrBitmap(t: String): Bitmap? = try {
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(t, com.google.zxing.BarcodeFormat.QR_CODE, 640, 640)
        val px = IntArray(640 * 640) { if (m[it % 640, it / 640]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        Bitmap.createBitmap(px, 640, 640, Bitmap.Config.ARGB_8888)
    } catch (e: Exception) { null }

    private fun fmtBytes(b: Long) = when {
        b >= 1L shl 30 -> "%.1f ГБ".format(b / 1073741824.0)
        b >= 1L shl 20 -> "%.1f МБ".format(b / 1048576.0)
        else -> "${b / 1024} КБ"
    }

    private fun bypassActive(): Boolean {
        val s = selected?.let { LinkParser.parse(it) } ?: return false
        return store.fragment || s.params["security"] == "reality" ||
            (s.params["type"] ?: "") in listOf("xhttp", "splithttp", "httpupgrade", "grpc")
    }

    private fun setSplit(m: Int) {
        cfg { splitMode = m }
        if (State.connected.value) startVpn()   // applies at once
    }

    private fun syncWatch() {
        val on = store.autoWifi || store.autoMobile || store.autoRestore || store.autoApps.isNotEmpty()
        val i = Intent(this, WatchService::class.java)
        if (on) runCatching { startForegroundService(i) } else stopService(i)
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }

    private fun runSpeed(viaVpn: Boolean) {
        if (spBusy != null) return
        if (viaVpn && !State.connected.value) { toast("Сначала подключитесь"); return }
        spBusy = "Запуск…"
        Thread {
            val r = Net.speedTest(if (viaVpn) Net.proxy() else null) { s -> runOnUiThread { spBusy = s } }
            runOnUiThread {
                if (viaVpn) spVpn = r else spDirect = r
                spBusy = null
                if (r == null) toast("Тест не удался")
            }
        }.start()
    }

    /** Compares the IP seen without and with the VPN; also fills the IP / DNS / IPv6 indicators. */
    private fun runIpCheck() {
        if (checking) return
        checking = true
        Thread {
            val on = State.connected.value
            // both lookups run at the same time; reputation flags come later and only refine the result
            val fd = pool.submit(java.util.concurrent.Callable { Net.ipQuick(null) })
            val fv = if (on) pool.submit(java.util.concurrent.Callable { Net.ipQuick(Net.proxy()) }) else null
            val direct = fd.get()
            val vpn = fv?.get()
            val ipOk = if (direct == null || vpn == null) null else vpn.ip != direct.ip
            val v6 = if (on) (store.ipv6Guard || !Net.hasGlobalIpv6()) else null
            runOnUiThread {
                ipRes = IpPair(direct, vpn)
                leaks = Leaks(ipOk, if (on) true else null, v6)
                checking = false
            }
            if (vpn != null) Net.ipDetails(Net.proxy())?.let { d ->
                if (d.ip == vpn.ip) runOnUiThread { ipRes = IpPair(direct, d) }
            }
        }.start()
    }

    /** Pings candidates and selects the best one before connecting (autoselect, Games and Streaming profiles). */
    private fun smartPick(then: () -> Unit) {
        val all = allServers().filter { it.proto != "tuic" }
        val cands = if (store.profile == 2) all.filter { isStream(it) }.ifEmpty { all } else all
        // pings younger than two minutes are reused, so connecting does not wait for the network at all
        val cached = cands.mapNotNull { s -> pings[s.raw]?.let { s.raw to it } }
        if (System.currentTimeMillis() - pingAt < 120_000 && cached.isNotEmpty()) {
            val best = cached.minByOrNull { it.second }!!.first
            selected = best; store.selectedId = idOf(best)
            then()
            return
        }
        Thread {
            val latch = java.util.concurrent.CountDownLatch(cands.size)
            val res = java.util.concurrent.ConcurrentHashMap<String, Int>()
            cands.forEach { s ->
                pool.execute { try { Net.ping(s.host, s.port)?.let { res[s.raw] = it } } finally { latch.countDown() } }
            }
            latch.await(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            val best = res.entries.minByOrNull { it.value }?.key
            runOnUiThread {
                pingAt = System.currentTimeMillis()
                if (best != null) { selected = best; store.selectedId = idOf(best); pings = pings + res }
                then()
            }
        }.start()
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        if (i.action == "app.threshold.TOGGLE") { if (State.connected.value) stopVpn() else connect(); return }
        i.data?.toString()?.let(::addFrom)
    }

    private fun checkUpdate(manual: Boolean) {
        store.lastUpdateCheck = System.currentTimeMillis()
        Thread {
            val info = Updater.latest()
            val cur = Updater.installedBuild(this)
            runOnUiThread {
                updateInfo = if (info != null && info.build > cur) info else null
                if (manual) toast(when {
                    info == null -> "Не удалось проверить обновления"
                    info.build > cur -> "Доступна сборка ${info.build}"
                    else -> "У вас последняя версия"
                })
            }
        }.start()
    }

    private fun installUpdate() {
        if (updProgress >= 0) return
        if (!Updater.canInstall(this)) {
            toast("Разрешите установку приложений из Threshold")
            startActivity(Updater.allowIntent(this))
            return
        }
        updProgress = 0
        Thread {
            val f = Updater.download(this) { pr -> runOnUiThread { updProgress = pr } }
            runOnUiThread {
                updProgress = -1
                if (f != null) Updater.install(this, f) else toast("Не удалось скачать обновление")
            }
        }.start()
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
        if (sub.total > 0) store.recordUsage(subKey(sub), sub.used)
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

    private fun allServers(): List<Server> = allServersCache

    private fun pingAll() {
        pingAt = System.currentTimeMillis()
        allServers().forEach { s ->
            pool.execute { val ms = Net.ping(s.host, s.port); runOnUiThread { pings = pings + (s.raw to ms) } }
        }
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
        if (prepare != null) vpnPermission.launch(prepare)
        else if (store.autoBest || store.profile != 0) smartPick { startVpn() }
        else startVpn()
    }

    private fun startVpn() {
        store.lastServer = selected
        startService(Intent(this, ThresholdVpnService::class.java).putExtra(ThresholdVpnService.EXTRA_LINK, selected))
    }

    private fun stopVpn() = startService(Intent(this, ThresholdVpnService::class.java)
        .setAction(ThresholdVpnService.ACTION_STOP))
}
