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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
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
    var networkLabel by remember { mutableStateOf("Memeriksa…") }
    var memoryLabel by remember { mutableStateOf("—") }
    var refreshLabel by remember { mutableStateOf("—") }
    var batteryLabel by remember { mutableStateOf("—") }
    var thermalLabel by remember { mutableStateOf("Memeriksa…") }
    var pingLabel by remember { mutableStateOf("Memeriksa…") }
    var message by remember { mutableStateOf("Pilih game yang ingin dimainkan.") }

    LaunchedEffect(Unit) {
        while (true) {
            networkLabel = readNetwork(activity)
            memoryLabel = readMemory(activity)
            refreshLabel = readRefreshRate(activity)
            batteryLabel = readBattery(activity)
            thermalLabel = readThermalStatus(activity)
            pingLabel = withContext(Dispatchers.IO) { measureInternetLatency() }
            delay(10000)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Purple,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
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
                    if (!Settings.canDrawOverlays(activity)) {
                        activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
                        message = "Izinkan TOP BOOST tampil di atas aplikasi lain, lalu tekan tombol ini lagi."
                    } else if (!hasUsageAccess(activity)) {
                        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        message = "Aktifkan akses penggunaan untuk TOP BOOST, lalu kembali dan tekan tombol ini lagi."
                    } else {
                        activity.startService(Intent(activity, FloatingPanelService::class.java))
                        message = "Panel siap muncul saat Free Fire dibuka dan tersembunyi saat game ditutup."
                    }
                }, modifier = Modifier.fillMaxWidth().height(50.dp), border = BorderStroke(1.dp, Purple),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.Bolt, null, tint = Purple)
                    Spacer(Modifier.width(8.dp))
                    Text("AKTIFKAN PANEL OTOMATIS", fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
                Text("TOP BOOST  •  VERSION 1.0.3", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.height(8.dp))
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
