package com.flaw.topboost

import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import android.os.SystemClock
import java.util.Locale

private val Ink = Color(0xFF09080D)
private val Panel = Color(0xFF17131F)
private val Purple = Color(0xFF9B5CFF)
private val Muted = Color(0xFFAAA3B7)
private const val FF_PACKAGE = "com.dts.freefireth"
private const val MAX_PACKAGE = "com.dts.freefiremax"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TopBoostApp(this) }
    }
}

@Composable
private fun TopBoostApp(activity: ComponentActivity) {
    var selected by remember { mutableStateOf("Free Fire") }
    var activeTab by remember { mutableStateOf("Beranda") }
    var networkLabel by remember { mutableStateOf("Memeriksa…") }
    var memoryLabel by remember { mutableStateOf("—") }
    var refreshLabel by remember { mutableStateOf("—") }
    var batteryLabel by remember { mutableStateOf("—") }
    var thermalLabel by remember { mutableStateOf("Memeriksa…") }
    var pingLabel by remember { mutableStateOf("Memeriksa…") }
    var message by remember { mutableStateOf("Pilih game yang ingin dimainkan.") }
    var permissionStep by remember { mutableIntStateOf(0) }

    var pendingGameLaunch by remember { mutableStateOf(false) }

    fun startPanelService(): Boolean {
        return try {
            val serviceIntent = Intent(activity, FloatingPanelService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) activity.startForegroundService(serviceIntent)
            else activity.startService(serviceIntent)
            message = "Panel disiapkan. Membuka game…"
            true
        } catch (e: Exception) {
            message = "Panel gagal disiapkan: ${e.javaClass.simpleName}. Periksa izin aplikasi."
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show()
            false
        }
    }

    fun launchSelectedGame() {
        val pkg = if (selected == "Free Fire") FF_PACKAGE else MAX_PACKAGE
        val intent = activity.packageManager.getLaunchIntentForPackage(pkg)
        pendingGameLaunch = false
        if (intent != null) {
            message = "Membuka $selected… Panel akan muncul otomatis saat game aktif."
            activity.startActivity(intent)
        } else {
            message = "$selected belum terpasang atau tidak tersedia di perangkat."
        }
    }

    fun requestLaunchGame() {
        pendingGameLaunch = true
        try {
            when {
                !Settings.canDrawOverlays(activity) -> {
                    permissionStep = 1
                    message = "Izinkan TOP BOOST tampil di atas aplikasi lain. Setelah kembali, game dibuka otomatis."
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
                }
                !hasUsageAccess(activity) -> {
                    permissionStep = 2
                    message = "Izinkan Akses penggunaan untuk TOP BOOST. Setelah kembali, game dibuka otomatis."
                    activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
                else -> {
                    if (startPanelService()) {
                        // Let Android create the foreground service and attach the
                        // overlay windows before Free Fire takes the foreground.
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                            { launchSelectedGame() }, 1000L
                        )
                    }
                    else pendingGameLaunch = false
                }
            }
        } catch (e: Exception) {
            pendingGameLaunch = false
            message = "Tidak bisa menyiapkan panel: ${e.javaClass.simpleName}."
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    // Continue automatically when Android returns from a permission screen.
    DisposableEffect(activity, permissionStep) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                when (permissionStep) {
                    1 -> {
                        permissionStep = 0
                        if (Settings.canDrawOverlays(activity)) {
                            if (hasUsageAccess(activity)) {
                                if (pendingGameLaunch && startPanelService()) {
                                    // Avoid racing service startup against the game launch.
                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                                        { launchSelectedGame() }, 1000L
                                    )
                                }
                            } else {
                                permissionStep = 2
                                message = "Langkah 2/2: izinkan Akses penggunaan. Setelah kembali, game dibuka otomatis."
                                activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        } else {
                            pendingGameLaunch = false
                            message = "Izin overlay belum diberikan. Panel dan game belum dijalankan."
                        }
                    }
                    2 -> {
                        permissionStep = 0
                        if (hasUsageAccess(activity)) {
                            if (pendingGameLaunch && startPanelService()) {
                                    // Avoid racing service startup against the game launch.
                                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                                        { launchSelectedGame() }, 1000L
                                    )
                                }
                        } else {
                            pendingGameLaunch = false
                            message = "Izin Akses penggunaan belum diberikan. Panel dan game belum dijalankan."
                        }
                    }
                }
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activity) {
        while (true) {
            // Pause device polling while TOP BOOST is backgrounded (for example,
            // while Free Fire is open). This avoids periodic work during gameplay.
            if (activity.lifecycle.currentState.isAtLeast(
                    androidx.lifecycle.Lifecycle.State.RESUMED
                )) {
                networkLabel = readNetwork(activity)
                memoryLabel = readMemory(activity)
                refreshLabel = readRefreshRate(activity)
                batteryLabel = readBattery(activity)
                thermalLabel = readThermalStatus(activity)
                // Internet test is only for the foreground dashboard, never a game booster.
                pingLabel = withContext(Dispatchers.IO) { measureInternetLatency() }
                delay(30000)
            } else {
                delay(30000)
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Purple,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Box(Modifier.fillMaxSize()) {
                if (activeTab == "Beranda") {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 104.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("TOP BOOST", fontSize = 27.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("FLAW FPS-ST  •  GAMING TOOLKIT", fontSize = 10.sp, color = Purple, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Bolt, null, tint = Purple, modifier = Modifier.padding(12.dp).size(28.dp))
                    }
                }
                Spacer(Modifier.height(26.dp))
                Text("PILIH GAME", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameChoice("Free Fire", selected == "Free Fire", Modifier.weight(1f)) { selected = "Free Fire" }
                    GameChoice("Free Fire MAX", selected == "Free Fire MAX", Modifier.weight(1f)) { selected = "Free Fire MAX" }
                }
                Spacer(Modifier.height(20.dp))
                Surface(color = Panel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("GAME LAUNCHER", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("Siap bertanding?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Buka game resmi yang sudah terpasang di perangkat.", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = {
                            requestLaunchGame()
                        }, modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Purple),
                            shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Gamepad, null)
                            Spacer(Modifier.width(8.dp))
                            Text("BUKA $selected", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(message, color = Muted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Spacer(Modifier.height(20.dp))
                Text("STATUS PERANGKAT • LIVE", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("JARINGAN", networkLabel, Icons.Default.NetworkCheck, Modifier.weight(1f))
                    MetricCard("PING INTERNET", pingLabel, Icons.Default.NetworkCheck, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("RAM TERSEDIA", memoryLabel, Icons.Default.Memory, Modifier.weight(1f))
                    MetricCard("BATERAI", batteryLabel, Icons.Default.Bolt, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("REFRESH RATE", refreshLabel, Icons.Default.Refresh, Modifier.weight(1f))
                    MetricCard("KONDISI TERMAL", thermalLabel, Icons.Default.Info, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("MODE PANEL", "Hemat beban", Icons.Default.Bolt, Modifier.weight(1f))
                    MetricCard("TARGET PING", "<50 ms", Icons.Default.NetworkCheck, Modifier.weight(1f))
                }
                Spacer(Modifier.height(18.dp))
                Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(15.dp)) {
                        Text("PERSIAPAN GAME", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ping di sini mengukur waktu koneksi ke server uji internet Cloudflare, bukan server Free Fire. Target hijau <50 ms. Hasil dipengaruhi operator, Wi-Fi, rute, dan server tujuan. Jika sinyal lemah, coba lokasi atau jaringan lain. Jika perangkat panas, istirahatkan sebentar dan turunkan grafis game.",
                            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= 29) {
                                activity.startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                            } else {
                                activity.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                            }
                        }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Purple),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                            Icon(Icons.Default.NetworkCheck, null, tint = Purple)
                            Spacer(Modifier.width(6.dp))
                            Text("PENGATURAN JARINGAN")
                        }
                        OutlinedButton(onClick = {
                            activity.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                        }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Purple),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                            Icon(Icons.Default.Refresh, null, tint = Purple)
                            Spacer(Modifier.width(6.dp))
                            Text("PENGATURAN LAYAR")
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(15.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, null, tint = Purple)
                            Spacer(Modifier.width(8.dp))
                            Text("CATATAN PENTING", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Refresh rate bukan FPS aktual. Status termal adalah indikator panas sistem, bukan suhu CPU langsung. TOP BOOST tidak dapat memperkuat sinyal operator atau memaksa FPS melewati batas HP/game. Aplikasi ini tidak membunuh proses lain secara paksa dan tidak mengubah file Free Fire atau anti-cheat.",
                            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = {
                            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + activity.packageName)))
                        }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Purple),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                            Text("PENGATURAN APLIKASI TOP BOOST")
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text("TOP BOOST  •  VERSION ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
                    }
                } else if (activeTab == "Sensitivitas") {
                    SensitivityScreen()
                } else if (activeTab == "Grafik MC") {
                    MonitoringScreen()
                } else {
                    ProfileScreen(activity)
                }
                IosTabBar(
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun IosTabBar(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val tabs = listOf(
        Triple("Beranda", Icons.Default.Home, "Beranda"),
        Triple("Sensitivitas", Icons.Default.Tune, "Sensitivitas"),
        Triple("Grafik MC", Icons.Default.Memory, "Grafik MC"),
        Triple("Profil", Icons.Default.Person, "Profil")
    )
    Surface(
        modifier = modifier.fillMaxWidth().height(76.dp),
        color = Color(0xE91A1A20),
        shape = RoundedCornerShape(40.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 18.dp
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
            val itemWidth = maxWidth / 4
            val selectedIndex = tabs.indexOfFirst { it.first == selected }.coerceAtLeast(0)
            val indicatorX by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = tween(durationMillis = 230),
                label = "tab-indicator"
            )
            Box(
                Modifier.offset(x = indicatorX).width(itemWidth).fillMaxHeight()
                    .background(Color(0xFF34313D), RoundedCornerShape(34.dp))
            )
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEach { (label, icon, _) ->
                    val active = selected == label
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .clickable { onSelect(label) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(icon, contentDescription = label,
                            tint = if (active) Color.White else Color(0xFFAAA7B1),
                            modifier = Modifier.size(23.dp))
                        Spacer(Modifier.height(3.dp))
                        Text(label, color = if (active) Color.White else Color(0xFFAAA7B1),
                            fontSize = 10.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SensitivityScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val manufacturer = remember { Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() } }
    val model = remember { Build.MODEL }
    var cameraFree by remember { mutableFloatStateOf(115f) }
    var redDot by remember { mutableFloatStateOf(171f) }
    var scope2x by remember { mutableFloatStateOf(158f) }
    var scope4x by remember { mutableFloatStateOf(138f) }
    var sniper by remember { mutableFloatStateOf(42f) }
    var freeLook by remember { mutableFloatStateOf(178f) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 26.dp, end = 20.dp, bottom = 112.dp)
    ) {
        Text("SENSIVITAS", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        Text("Profil perangkat untuk Free Fire", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))

        if (BuildConfig.IS_OWNER) Surface(
            color = Color(0xFF21172F),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Purple.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Purple.copy(alpha = 0.18f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Tune, null, tint = Purple, modifier = Modifier.padding(10.dp).size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("PERANGKAT TERDETEKSI", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        Text("$manufacturer • $model", color = Color(0xFFCBAAFF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Merek dan model dibaca otomatis dari Android. Nilai awal di bawah mengikuti contoh pengaturan Free Fire yang kamu kirim; sesuaikan lagi lewat pengujian saat bermain.",
                    color = Color(0xFFD4C9E2), fontSize = 11.sp, lineHeight = 16.sp
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("REKOMENDASI SENSITIVITAS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("0 – 200", color = Purple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(10.dp))

        SensitivitySlider("Lihat Sekeliling", "Rotasi kamera dan melihat area sekitar", freeLook) { freeLook = it }
        SensitivitySlider("Red Dot Sight", "Bidikan tanpa pembesaran scope", redDot) { redDot = it }
        SensitivitySlider("2x Scope", "Bidikan pembesaran 2x", scope2x) { scope2x = it }
        SensitivitySlider("4x Scope", "Bidikan pembesaran 4x", scope4x) { scope4x = it }
        SensitivitySlider("Sniper Scope", "Bidikan jarak jauh", sniper) { sniper = it }
        SensitivitySlider("Tombol Kamera Bebas", "Kecepatan kamera bebas", cameraFree) { cameraFree = it }

        Spacer(Modifier.height(4.dp))
        Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Info, null, tint = Purple, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Nilai merupakan titik awal dari contoh yang kamu berikan, bukan hasil kalibrasi otomatis khusus model HP. Salin secara manual ke Free Fire; TOP BOOST tidak mengubah pengaturan internal game.",
                    color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun SensitivitySlider(label: String, description: String, value: Float, onValue: (Float) -> Unit) {
    Surface(
        color = Panel,
        shape = RoundedCornerShape(17.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 11.dp)
    ) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(description, color = Muted, fontSize = 10.sp)
                }
                Surface(color = Purple.copy(alpha = 0.16f), shape = RoundedCornerShape(9.dp)) {
                    Text(value.toInt().toString(), color = Color(0xFFCBAAFF),
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                }
            }
            Slider(
                value = value,
                onValueChange = onValue,
                valueRange = 0f..200f,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Purple,
                    inactiveTrackColor = Color(0xFF40364D)
                )
            )
        }
    }
}

@Composable
private fun ProfileScreen(activity: ComponentActivity) {
    val deviceBrand = remember { Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() } }
    val deviceModel = remember { Build.MODEL }
    val deviceName = remember { "$deviceBrand $deviceModel".trim() }
    val prefs = remember { activity.getSharedPreferences("topboost_accounts", Context.MODE_PRIVATE) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showManageDialog by remember { mutableStateOf(false) }
    var showFirebaseInfo by remember { mutableStateOf(false) }
    var newCode by remember { mutableStateOf("") }
    var newDevice by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    val managedUsers = remember {
        mutableStateListOf<String>().apply {
            addAll(prefs.getStringSet("managed_users", emptySet()) ?: emptySet())
        }
    }

    fun saveUsers() {
        prefs.edit().putStringSet("managed_users", managedUsers.toSet()).apply()
    }
    fun fields(entry: String): List<String> = entry.split("|", limit = 3).let {
        listOf(it.getOrElse(0) { "" }, it.getOrElse(1) { "Perangkat" }, it.getOrElse(2) { "USER" })
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 28.dp, end = 20.dp, bottom = 112.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PROFIL", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("Informasi akun, aplikasi dan perangkat", color = Muted, fontSize = 12.sp)
            }
            if (BuildConfig.IS_OWNER) Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Text("⋮", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("FIREBASE") },
                        onClick = {
                            menuExpanded = false
                            showFirebaseInfo = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Kelola status PREM") },
                        onClick = {
                            menuExpanded = false
                            showManageDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Tambah pengguna") },
                        onClick = {
                            menuExpanded = false
                            newCode = ""
                            newDevice = ""
                            showManageDialog = true
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Surface(
            color = Color(0xFF21172F),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Purple.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("WALL OWNER", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(8.dp))
                    Text("✅", color = Color(0xFF55D98A), fontSize = 16.sp)
                }
                Spacer(Modifier.height(5.dp))
                Text("WALL OWNER -001", color = Color(0xFFCBAAFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(15.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Spacer(Modifier.height(12.dp))
                Text("DEVICE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(deviceName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!BuildConfig.IS_OWNER) {
            Surface(color = Color(0xFF21172F), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text("WALL USER", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black)
                    Text("WALL USER -002", color = Color(0xFFCBAAFF), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text("DEVICE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text(deviceName, color = Color.White, fontSize = 14.sp)
                }
            }
        }
        if (BuildConfig.IS_OWNER) {
        Spacer(Modifier.height(18.dp))
        Text("PENGGUNA TERDAFTAR DI PERANGKAT INI", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (managedUsers.isEmpty()) {
            Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text("Belum ada pengguna yang ditambahkan. Gunakan menu ⋮ untuk memasukkan kode dan nama perangkat pengguna.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
            }
        } else {
            managedUsers.sortedBy { fields(it)[0] }.forEach { entry ->
                val data = fields(entry)
                val isPrem = data[2] == "PREM"
                Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("WALL ${if (isPrem) "PREM ✅" else "USER"} -${data[0]}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(data[1], color = Muted, fontSize = 11.sp)
                        }
                        TextButton(onClick = {
                            val updated = "${data[0]}|${data[1]}|${if (isPrem) "USER" else "PREM"}"
                            managedUsers.remove(entry)
                            managedUsers.add(updated)
                            saveUsers()
                        }) {
                            Text(if (isPrem) "JADIKAN USER" else "JADIKAN PREM", color = Purple, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        if (message.isNotBlank()) {
            Text(message, color = Color(0xFFFFC56B), fontSize = 11.sp)
        }
        }
        Spacer(Modifier.height(14.dp))
        Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("TOP BOOST", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
                Text("Gaming Toolkit", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Text("Versi aplikasi ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 12.sp)
                Text("Android 12 atau lebih baru", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + activity.packageName)))
        }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Purple),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
            Text("PENGATURAN APLIKASI")
        }
    }

    if (BuildConfig.IS_OWNER && showFirebaseInfo) {
        AlertDialog(
            onDismissRequest = { showFirebaseInfo = false },
            title = { Text("FIREBASE") },
            text = { Text("Menu Firebase disiapkan. Status: BELUM TERHUBUNG. Hubungkan konfigurasi proyek Firebase untuk mengaktifkan sinkronisasi akun online.", color = Muted) },
            confirmButton = { TextButton(onClick = { showFirebaseInfo = false }) { Text("MENGERTI") } }
        )
    }

    if (BuildConfig.IS_OWNER && showManageDialog) {
        AlertDialog(
            onDismissRequest = { showManageDialog = false },
            title = { Text("KELOLA PENGGUNA") },
            text = {
                Column {
                    Text("Masukkan nomor akun tanpa tanda hubung dan nama perangkat. Contoh nomor 002.", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = newCode, onValueChange = { newCode = it.filter(Char::isDigit).take(3) }, label = { Text("Nomor akun") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = newDevice, onValueChange = { newDevice = it.take(60) }, label = { Text("Nama perangkat") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    Text("Status awal USER. Kamu bisa mengubahnya menjadi PREM dari daftar profil.", color = Muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val code = newCode.padStart(3, '0')
                    if (code == "001") {
                        message = "Nomor 001 khusus OWNER."
                    } else if (newCode.isBlank() || newDevice.isBlank()) {
                        message = "Isi nomor akun dan nama perangkat."
                    } else {
                        managedUsers.removeAll { fields(it)[0] == code }
                        managedUsers.add("${code}|${newDevice.trim()}|USER")
                        saveUsers()
                        message = "Pengguna -$code ditambahkan sebagai USER."
                        showManageDialog = false
                    }
                }) { Text("SIMPAN") }
            },
            dismissButton = { TextButton(onClick = { showManageDialog = false }) { Text("BATAL") } }
        )
    }
}

private fun measureInternetLatency(): String {
    return try {
        val started = SystemClock.elapsedRealtime()
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress("1.1.1.1", 443), 1800)
        }
        val ms = SystemClock.elapsedRealtime() - started
        when {
            ms < 50 -> "$ms ms • TARGET"
            ms < 100 -> "$ms ms • SEDANG"
            else -> "$ms ms • TINGGI"
        }
    } catch (_: Exception) {
        "N/A"
    }
}

private fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
}

private fun readNetwork(context: Context): String {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = cm.activeNetwork ?: return "Offline"
    val caps = cm.getNetworkCapabilities(network) ?: return "Tidak diketahui"
    val type = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Data seluler"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Terhubung"
    }
    val dbm = caps.signalStrength
    val strength = when {
        dbm == Int.MIN_VALUE || dbm > 0 -> "sinyal N/A"
        dbm >= -70 -> "sinyal kuat"
        dbm >= -85 -> "sinyal sedang"
        else -> "sinyal lemah"
    }
    return "$type • $strength"
}

private fun readThermalStatus(context: Context): String {
    if (Build.VERSION.SDK_INT < 29) return "Tidak tersedia"
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return when (power.currentThermalStatus) {
        PowerManager.THERMAL_STATUS_NONE -> "Normal"
        PowerManager.THERMAL_STATUS_LIGHT -> "Hangat"
        PowerManager.THERMAL_STATUS_MODERATE -> "Panas"
        PowerManager.THERMAL_STATUS_SEVERE -> "Sangat panas"
        PowerManager.THERMAL_STATUS_CRITICAL,
        PowerManager.THERMAL_STATUS_EMERGENCY,
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "Kritis"
        else -> "Tidak diketahui"
    }
}

private fun readMemory(context: Context): String {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(info)
    return String.format(Locale.US, "%.1f GB", info.availMem / 1024.0 / 1024.0 / 1024.0)
}

private fun readRefreshRate(context: Context): String {
    val display: Display? = if (Build.VERSION.SDK_INT >= 30) {
        context.display
    } else {
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
    }
    val hz = display?.refreshRate ?: 0f
    return if (hz > 0f) String.format(Locale.US, "%.0f Hz", hz) else "N/A"
}

private fun readBattery(context: Context): String {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    return if (level in 0..100) "$level%" else "N/A"
}

@Composable
private fun MetricCard(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, null, tint = Purple, modifier = Modifier.size(19.dp))
            Spacer(Modifier.height(10.dp))
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GameChoice(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(54.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (active) Purple.copy(alpha = .18f) else Panel, contentColor = Color.White),
        border = BorderStroke(1.dp, if (active) Purple else Color(0xFF393241))) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
