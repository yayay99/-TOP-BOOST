package com.flaw.topboost

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val MonitorBg = Color(0xFF09080D)
private val MonitorCard = Color(0xFF17131F)
private val MonitorPurple = Color(0xFF9B5CFF)
private val MonitorBlue = Color(0xFF42B8FF)
private val MonitorMuted = Color(0xFFAAA3B7)

private data class MonitorSample(val cpu: Float, val ram: Float)

@Composable
fun MonitoringScreen() {
    val context = LocalContext.current
    var cpu by remember { mutableFloatStateOf(0f) }
    var ram by remember { mutableFloatStateOf(0f) }
    var gpu by remember { mutableStateOf("Tidak tersedia") }
    var batteryTemp by remember { mutableStateOf("N/A") }
    var thermal by remember { mutableStateOf("Tidak diketahui") }
    val samples = remember { mutableStateListOf<MonitorSample>() }

    LaunchedEffect(Unit) {
        var previousCpu = withContext(Dispatchers.IO) { readCpuCounters() }
        while (true) {
            val next = withContext(Dispatchers.IO) { readCpuUsage(previousCpu) }
            previousCpu = next.second
            cpu = next.first

            val memory = ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
            val total = memory.totalMem.coerceAtLeast(1L)
            ram = ((total - memory.availMem).toFloat() / total.toFloat() * 100f).coerceIn(0f, 100f)

            gpu = withContext(Dispatchers.IO) {
                readGpuUsage()?.let { String.format(Locale.US, "%.0f%%", it) } ?: "Tidak tersedia"
            }
            val battery = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            batteryTemp = if (tempTenths > 0) String.format(Locale.US, "%.1f °C", tempTenths / 10f) else "N/A"
            thermal = readThermalStatus(context)

            samples.add(MonitorSample(cpu, ram))
            while (samples.size > 30) samples.removeAt(0)
            delay(2000)
        }
    }

    Column(
        Modifier.fillMaxSize().background(MonitorBg)
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, top = 24.dp, end = 18.dp, bottom = 108.dp)
    ) {
        Text("GRAFIK MC", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        Text("MONITORING PERANGKAT • UPDATE 2 DETIK", color = MonitorPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MonitorMetric("CPU", String.format(Locale.US, "%.0f%%", cpu), MonitorPurple, Modifier.weight(1f))
            MonitorMetric("RAM TERPAKAI", String.format(Locale.US, "%.0f%%", ram), MonitorBlue, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MonitorMetric("GPU", gpu, MonitorBlue, Modifier.weight(1f))
            MonitorMetric("FPS GAME", "Tidak tersedia", MonitorPurple, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MonitorMetric("SUHU BATERAI", batteryTemp, MonitorBlue, Modifier.weight(1f))
            MonitorMetric("STATUS TERMAL", thermal, MonitorPurple, Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        MonitorChart("CPU USAGE", samples.map { it.cpu }, MonitorPurple)
        Spacer(Modifier.height(12.dp))
        MonitorChart("RAM TERPAKAI", samples.map { it.ram }, MonitorBlue)
        Spacer(Modifier.height(14.dp))
        Surface(color = MonitorCard, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                "CPU dan RAM dibaca dari Android. GPU hanya muncul jika driver menyediakan statistik yang dapat dibaca aplikasi. Android tidak menyediakan API publik universal untuk FPS game, jadi FPS tidak akan diisi angka palsu. Suhu yang ditampilkan adalah suhu baterai; status termal berasal dari Android.",
                color = MonitorMuted, fontSize = 11.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
private fun MonitorMetric(title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(color = MonitorCard, shape = RoundedCornerShape(15.dp), modifier = modifier) {
        Column(Modifier.padding(13.dp)) {
            Text(title, color = MonitorMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        }
    }
}

@Composable
private fun MonitorChart(title: String, values: List<Float>, lineColor: Color) {
    Surface(color = MonitorCard, shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(118.dp)) {
                val left = 2f
                val right = size.width - 2f
                val top = 8f
                val bottom = size.height - 8f
                for (i in 0..3) {
                    val y = top + (bottom - top) * i / 3f
                    drawLine(Color.White.copy(alpha = 0.10f), Offset(left, y), Offset(right, y), 1f)
                }
                if (values.size > 1) {
                    val path = Path()
                    values.forEachIndexed { index, value ->
                        val x = left + (right - left) * index / (values.size - 1).toFloat()
                        val y = bottom - (value.coerceIn(0f, 100f) / 100f) * (bottom - top)
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, lineColor, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                }
            }
            Text("Riwayat sampel terbaru • skala 0–100%", color = MonitorMuted, fontSize = 9.sp)
        }
    }
}

private fun readCpuCounters(): LongArray {
    return try {
        val parts = File("/proc/stat").bufferedReader().use { it.readLine().trim().split(Regex("\\s+")) }
        parts.drop(1).take(8).map { it.toLong() }.toLongArray()
    } catch (_: Exception) { longArrayOf() }
}

private fun readCpuUsage(previous: LongArray): Pair<Float, LongArray> {
    val current = readCpuCounters()
    if (previous.size < 4 || current.size < 4) return 0f to current
    val totalNow = current.sum()
    val totalBefore = previous.sum()
    val idleNow = current.getOrElse(3) { 0L } + current.getOrElse(4) { 0L }
    val idleBefore = previous.getOrElse(3) { 0L } + previous.getOrElse(4) { 0L }
    val totalDelta = (totalNow - totalBefore).coerceAtLeast(0L)
    val idleDelta = (idleNow - idleBefore).coerceAtLeast(0L)
    val usage = if (totalDelta > 0) (100f * (totalDelta - idleDelta).coerceAtLeast(0L) / totalDelta) else 0f
    return usage.coerceIn(0f, 100f) to current
}

private fun readGpuUsage(): Float? {
    val candidates = listOf(
        "/sys/class/kgsl/kgsl-3d0/gpubusy",
        "/sys/devices/platform/kgsl-3d0.0/kgsl/kgsl-3d0/gpubusy"
    )
    for (path in candidates) {
        try {
            val values = File(path).readText().trim().split(Regex("\\s+")).map { it.toLong() }
            if (values.size >= 2 && values[1] > 0L) {
                return (values[0].toFloat() / values[1] * 100f).coerceIn(0f, 100f)
            }
        } catch (_: Exception) { }
    }
    return null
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
