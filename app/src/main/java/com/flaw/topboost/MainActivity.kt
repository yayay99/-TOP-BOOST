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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import android.os.SystemClock
import android.widget.Toast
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
        val crashFile = java.io.File(filesDir, "last_crash.txt")
        if (crashFile.exists()) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Laporan error TOP BOOST")
                .setMessage(crashFile.readText().take(12000))
                .setPositiveButton("SALIN LOG") { _, _ ->
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TOP BOOST crash log", crashFile.readText()))
                    android.widget.Toast.makeText(this, "Log disalin. Tempelkan ke chat.", android.widget.Toast.LENGTH_LONG).show()
                }
                .setNegativeButton("TUTUP", null)
                .show()
            return
        }
        setContent { TopBoostApp(this) }
    }

    override fun onResume() {
        super.onResume()
        // Do not start the overlay service from onResume. Android returns here
        // immediately after the user grants overlay permission; starting the
        // service at that exact transition can terminate the app on some
        // Android 12 vendor builds. The Game screen starts it only after the
        // required overlay, usage-access and system-settings permissions exist.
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

    LaunchedEffect(activity) {
        // Keep dashboard polling isolated: a device/API-specific metric failure
        // must never take down the whole Activity during startup or permission return.
        while (true) {
            if (activity.lifecycle.currentState.isAtLeast(
                    androidx.lifecycle.Lifecycle.State.RESUMED
                )) {
                try { networkLabel = runCatching { readNetwork(activity) }.getOrDefault("Tidak tersedia") } catch (_: Throwable) { networkLabel = "Tidak tersedia" }
                try { memoryLabel = runCatching { readMemory(activity) }.getOrDefault("Tidak tersedia") } catch (_: Throwable) { memoryLabel = "Tidak tersedia" }
                try { refreshLabel = runCatching { readRefreshRate(activity) }.getOrDefault("N/A") } catch (_: Throwable) { refreshLabel = "N/A" }
                try { batteryLabel = runCatching { readBattery(activity) }.getOrDefault("N/A") } catch (_: Throwable) { batteryLabel = "N/A" }
                try { thermalLabel = runCatching { readThermalStatus(activity) }.getOrDefault("Tidak tersedia") } catch (_: Throwable) { thermalLabel = "Tidak tersedia" }
                // Avoid a network socket operation during first render/startup.
                try {
                    pingLabel = withContext(Dispatchers.IO) { runCatching { measureInternetLatency() }.getOrDefault("N/A") }
                } catch (_: Throwable) { pingLabel = "N/A" }
            }
            delay(30000)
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
                            val pkg = if (selected == "Free Fire") FF_PACKAGE else MAX_PACKAGE
                            val intent = activity.packageManager.getLaunchIntentForPackage(pkg)
                            if (intent != null) {
                                message = "Membuka $selected…"
                                activity.startActivity(intent)
                            } else {
                                message = "$selected belum terpasang atau tidak tersedia di perangkat."
                            }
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
                OutlinedButton(onClick = {
                    try {
                        if (android.provider.Settings.System.canWrite(activity)) {
                            message = "Izin mengubah setelan sistem sudah aktif."
                            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            message = "Izinkan TOP BOOST mengubah setelan sistem pada halaman berikutnya."
                            val intent = Intent(
                                android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:" + activity.packageName)
                            )
                            activity.startActivity(intent)
                        }
                    } catch (e: Exception) {
                        message = "Tidak dapat membuka izin setelan sistem: ${e.javaClass.simpleName}"
                        android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }, modifier = Modifier.fillMaxWidth().height(46.dp), border = BorderStroke(1.dp, Purple),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.Tune, null, tint = Purple)
                    Spacer(Modifier.width(8.dp))
                    Text("IZINKAN UBAH SETELAN SISTEM", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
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
                Text("TOP BOOST  •  VERSION 1.0", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
                    }
                } else if (activeTab == "Game") {
                    GameScreen(activity, onProfile = { activeTab = "Profil" }, onSettings = { activeTab = "Sensivitas" })
                } else if (activeTab == "Sensivitas") {
                    SensitivityScreen()
                } else {
                    ProfileScreen(activity)
                }
                if (activeTab != "Game") {
                    IosTabBar(
                        selected = activeTab,
                        onSelect = { activeTab = it },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IosTabBar(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val tabs = listOf(
        Triple("Beranda", Icons.Default.Home, "Beranda"),
        Triple("Game", Icons.Default.Gamepad, "Game"),
        Triple("Sensivitas", Icons.Default.Tune, "Sensivitas"),
        Triple("Profil", Icons.Default.Person, "Profil")
    )
    Surface(
        modifier = modifier
            .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    dragOffset += dragAmount
                }
            }
            .fillMaxWidth()
            .height(76.dp),
        color = Color(0xE91A1A20),
        shape = RoundedCornerShape(40.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 18.dp
    ) {
        Row(Modifier.fillMaxSize().padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { (label, icon, _) ->
                val active = selected == label
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .background(
                            if (active) Color(0xFF34313D) else Color.Transparent,
                            RoundedCornerShape(34.dp)
                        )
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

@Composable
private fun SensitivityScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("sensitivity_xy", 0) }
    var selectedSide by remember { mutableStateOf("all") }
    var globalMode by remember { mutableStateOf(prefs.getBoolean("global_mode", false)) }
    var x by remember { mutableFloatStateOf(prefs.getFloat("all_x", 1.0f).coerceIn(1.0f, 5.0f)) }
    var y by remember { mutableFloatStateOf(prefs.getFloat("all_y", 1.0f).coerceIn(1.0f, 5.0f)) }
    val staged = remember {
        mutableStateMapOf(
            "all" to (prefs.getFloat("all_x", 1.0f).coerceIn(1.0f, 5.0f) to prefs.getFloat("all_y", 1.0f).coerceIn(1.0f, 5.0f)),
            "left" to (prefs.getFloat("left_x", 1.0f).coerceIn(1.0f, 5.0f) to prefs.getFloat("left_y", 1.0f).coerceIn(1.0f, 5.0f)),
            "right" to (prefs.getFloat("right_x", 1.0f).coerceIn(1.0f, 5.0f) to prefs.getFloat("right_y", 1.0f).coerceIn(1.0f, 5.0f))
        )
    }

    fun selectSide(side: String) {
        staged[selectedSide] = x to y
        selectedSide = side
        val values = staged[side] ?: (1.0f to 1.0f)
        x = values.first
        y = values.second
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 26.dp, end = 20.dp, bottom = 112.dp)
    ) {
        Text("SENSITIVITY", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        Text("Pengaturan sumbu X dan Y", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SENSITIVITY GLOBAL", color = Color.White, fontSize = 12.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Switch(checked = globalMode, onCheckedChange = { globalMode = it })
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("left" to "LEFT", "all" to "ALL", "right" to "RIGHT").forEach { (key, label) ->
                        val active = selectedSide == key
                        OutlinedButton(
                            onClick = { selectSide(key) },
                            modifier = Modifier.weight(1f),
                            border = BorderStroke(1.dp, if (active) Purple else Color(0xFF51445F)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) Color(0xFF382052) else Color.Transparent,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                        ) {
                            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SENSITIVITY X", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("%.2f".format(x), color = Color(0xFFCBAAFF), fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = x, onValueChange = { x = it; staged[selectedSide] = x to y },
                    valueRange = 1f..5f, steps = 79,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Purple,
                        inactiveTrackColor = Color(0xFF40364D))
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SENSITIVITY Y", color = Color.White, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("%.2f".format(y), color = Color(0xFFCBAAFF), fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = y, onValueChange = { y = it; staged[selectedSide] = x to y },
                    valueRange = 1f..5f, steps = 79,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Purple,
                        inactiveTrackColor = Color(0xFF40364D))
                )
                Text(
                    "Mengubah X dan Y dapat membentuk kurva sentuhan atau menggeser titik sentuh dari koordinatnya.",
                    color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        staged[selectedSide] = x to y
                        val edit = prefs.edit().putBoolean("global_mode", globalMode)
                        staged.forEach { (side, values) ->
                            edit.putFloat("${side}_x", values.first).putFloat("${side}_y", values.second)
                        }
                        edit.apply()
                        Toast.makeText(context, "Profil Sensitivity X/Y tersimpan.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Purple)
                ) {
                    Text("SIMPAN", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Catatan: nilai ini tersimpan sebagai profil TOP BOOST. Penerapan langsung ke input game membutuhkan layanan sistem pendukung yang belum tersedia.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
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
    val deviceBrand = remember {
        Build.MANUFACTURER.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
    }
    val deviceModel = remember { Build.MODEL }
    val deviceName = remember { "$deviceBrand $deviceModel".trim() }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permissionRefresh++
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    val overlayAllowed = remember(permissionRefresh) { Settings.canDrawOverlays(activity) }
    val usageAllowed = remember(permissionRefresh) { hasUsageAccess(activity) }
    val writeSettingsAllowed = remember(permissionRefresh) { Settings.System.canWrite(activity) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 28.dp, end = 20.dp, bottom = 112.dp)
    ) {
        Text("PROFIL", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        Text("Informasi TOP BOOST dan perangkat", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        Surface(
            color = Color(0xFF21172F),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Purple.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Purple.copy(alpha = .18f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Person, null, tint = Purple, modifier = Modifier.padding(12.dp).size(28.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("TOP BOOST", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                        Text("VERSION 1.0", color = Color(0xFFCBAAFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                Spacer(Modifier.height(13.dp))
                Text("PERANGKAT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(deviceName, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(5.dp))
                Text("Android ${Build.VERSION.RELEASE}", color = Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("IZIN PANEL OTOMATIS", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Tampil di atas aplikasi: ${if (overlayAllowed) "Diizinkan" else "Belum diizinkan"}",
                    color = if (overlayAllowed) Color(0xFF75D69A) else Color(0xFFFFC56B),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "Akses penggunaan: ${if (usageAllowed) "Diizinkan" else "Belum diizinkan"}",
                    color = if (usageAllowed) Color(0xFF75D69A) else Color(0xFFFFC56B),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "Ubah pengaturan sistem: ${if (writeSettingsAllowed) "Diizinkan" else "Belum diizinkan"}",
                    color = if (writeSettingsAllowed) Color(0xFF75D69A) else Color(0xFFFFC56B),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                if (!overlayAllowed || !usageAllowed || !writeSettingsAllowed) {
                    OutlinedButton(
                        onClick = {
                            try {
                                when {
                                    !Settings.canDrawOverlays(activity) -> activity.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName))
                                    )
                                    !hasUsageAccess(activity) -> activity.startActivity(
                                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    )
                                    !Settings.System.canWrite(activity) -> activity.startActivity(
                                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + activity.packageName))
                                    )
                                }
                            } catch (e: Exception) {
                                Toast.makeText(activity, "Tidak dapat membuka pengaturan izin: ${e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, Purple),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Text(
                            when {
                                !overlayAllowed -> "IZINKAN TAMPIL DI ATAS APLIKASI"
                                !usageAllowed -> "IZINKAN AKSES PENGGUNAAN"
                                else -> "IZINKAN UBAH PENGATURAN SISTEM"
                            }
                        )
                    }
                } else {
                    Text(
                        "Izin lengkap. Panel TOP BOOST akan muncul otomatis saat game dibuka dari menu Game.",
                        color = Color(0xFF75D69A), fontSize = 11.sp, lineHeight = 16.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ShizukuAccessCard(activity)
        Spacer(Modifier.height(14.dp))
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("TENTANG", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "TOP BOOST menyediakan panel mengambang dan pintasan persiapan bermain. Aplikasi tidak menjanjikan kenaikan FPS dan tidak mengubah file game.",
                    color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                )
            }
        }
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
