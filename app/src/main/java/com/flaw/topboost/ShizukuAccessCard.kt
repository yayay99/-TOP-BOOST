package com.flaw.topboost

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku

private const val TOP_BOOST_SHIZUKU_REQUEST = 2401

@Composable
fun ShizukuAccessCard(activity: ComponentActivity) {
    var binderReady by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(false) }
    var serverUid by remember { mutableIntStateOf(-1) }
    var resultMessage by remember { mutableStateOf("Periksa koneksi Shizuku.") }
    var testingAccess by remember { mutableStateOf(false) }

    fun refreshStatus() {
        val ready = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        binderReady = ready
        if (!ready) {
            permissionGranted = false
            serverUid = -1
            resultMessage = "Shizuku belum berjalan."
            return
        }
        val oldServer = runCatching { Shizuku.isPreV11() }.getOrDefault(true)
        if (oldServer) {
            permissionGranted = false
            serverUid = -1
            resultMessage = "Versi layanan Shizuku terlalu lama. Perbarui Shizuku."
            return
        }
        permissionGranted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        serverUid = runCatching { Shizuku.getUid() }.getOrDefault(-1)
        resultMessage = if (permissionGranted) {
            "Izin Shizuku sudah diberikan."
        } else {
            "Shizuku terhubung, menunggu izin TOP BOOST."
        }
    }

    DisposableEffect(activity) {
        val received = Shizuku.OnBinderReceivedListener { refreshStatus() }
        val dead = Shizuku.OnBinderDeadListener { refreshStatus() }
        val permissionResult = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == TOP_BOOST_SHIZUKU_REQUEST) {
                resultMessage = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    "Izin Shizuku berhasil diberikan."
                } else {
                    "Izin Shizuku ditolak."
                }
                refreshStatus()
            }
        }
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refreshStatus()
        onDispose {
            Shizuku.removeBinderReceivedListener(received)
            Shizuku.removeBinderDeadListener(dead)
            Shizuku.removeRequestPermissionResultListener(permissionResult)
        }
    }

    Surface(
        color = Color(0xFF17131F),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color(0xFF9B5CFF).copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("KONEKSI SHIZUKU", color = Color.White, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    !binderReady -> "Status: Belum terhubung"
                    permissionGranted -> "Status: Terhubung • Izin diberikan"
                    else -> "Status: Terhubung • Izin belum diberikan"
                },
                color = if (permissionGranted) Color(0xFF75D69A) else Color(0xFFFFC56B),
                fontSize = 12.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(resultMessage, color = Color(0xFFAAA3B7), fontSize = 11.sp)
            if (binderReady && serverUid >= 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    if (serverUid == 2000) "Mode layanan: ADB / Wireless Debugging"
                    else if (serverUid == 0) "Mode layanan: Root"
                    else "UID layanan: $serverUid",
                    color = Color(0xFFAAA3B7), fontSize = 10.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    when {
                        !binderReady -> {
                            val launch = activity.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                            if (launch != null) activity.startActivity(launch)
                            else Toast.makeText(activity, "Pasang Shizuku, lalu jalankan layanannya terlebih dahulu.", Toast.LENGTH_LONG).show()
                        }
                        permissionGranted -> Toast.makeText(activity, "Izin Shizuku TOP BOOST sudah aktif.", Toast.LENGTH_SHORT).show()
                        else -> runCatching {
                            Shizuku.requestPermission(TOP_BOOST_SHIZUKU_REQUEST)
                        }.onFailure {
                            Toast.makeText(activity, "Gagal meminta izin Shizuku: ${it.javaClass.simpleName}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9B5CFF)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    when {
                        !binderReady -> "BUKA SHIZUKU"
                        permissionGranted -> "IZIN SUDAH AKTIF"
                        else -> "BERIKAN IZIN SHIZUKU"
                    },
                    color = Color.White
                )
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (!binderReady || !permissionGranted || testingAccess) return@Button
                    testingAccess = true
                    resultMessage = "Sedang menguji akses perintah Shizuku…"
                    Thread {
                        val testResult = runCatching {
                            val process = Shizuku.newProcess(arrayOf("id"), null, null)
                            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
                            val error = process.errorStream.bufferedReader().use { it.readText() }.trim()
                            val exitCode = process.waitFor()
                            process.destroy()
                            if (exitCode == 0 && output.isNotBlank()) "Tes berhasil: $output"
                            else "Tes gagal (kode $exitCode): ${error.ifBlank { output }}"
                        }.getOrElse { "Tes akses gagal: ${it.javaClass.simpleName}" }
                        activity.runOnUiThread {
                            testingAccess = false
                            resultMessage = testResult
                        }
                    }.start()
                },
                enabled = binderReady && permissionGranted && !testingAccess,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF493064)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (testingAccess) "MENGUJI AKSES…" else "UJI AKSES SHIZUKU", color = Color.White)
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    runCatching {
                        activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                    }.onFailure {
                        runCatching { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30233F)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("BUKA PENGATURAN DEBUGGING NIRKABEL", color = Color.White)
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "Cara mengaktifkan: buka Opsi Pengembang > Debugging nirkabel, aktifkan, lalu buka aplikasi Shizuku dan pilih Mulai melalui Debugging nirkabel. Gunakan kode pemasangan yang ditampilkan Android di aplikasi Shizuku. Setelah perangkat dimulai ulang, layanan ADB biasanya perlu dijalankan lagi.",
                color = Color(0xFFAAA3B7), fontSize = 10.sp
            )
        }
    }
}
