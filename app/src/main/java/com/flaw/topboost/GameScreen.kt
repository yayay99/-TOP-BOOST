package com.flaw.topboost

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class BoostGame(val title: String, val packageName: String, val mark: String, val subtitle: String)

@Composable
internal fun GameScreen(activity: ComponentActivity) {
    val games = remember {
        listOf(
            BoostGame("Minecraft", "com.mojang.minecraftpe", "M", "Minecraft Bedrock Edition"),
            BoostGame("Free Fire", "com.dts.freefireth", "FF", "Garena Free Fire"),
            BoostGame("Free Fire MAX", "com.dts.freefiremax", "MAX", "Garena Free Fire MAX")
        )
    }
    var selected by remember { mutableStateOf("Minecraft") }
    var preset by remember { mutableStateOf("Balanced") }
    var notice by remember { mutableStateOf("Pilih game untuk melihat opsi yang tersedia.") }
    val ink = Color(0xFF09080D)
    val panel = Color(0xFF17131F)
    val purple = Color(0xFF9B5CFF)
    val muted = Color(0xFFAAA3B7)
    val chosen = games.first { it.title == selected }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, top = 26.dp, end = 18.dp, bottom = 112.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GAME CENTER", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("Pilih game dan siapkan sesi bermain", color = muted, fontSize = 12.sp)
            }
            Surface(color = panel, shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Gamepad, null, tint = purple, modifier = Modifier.padding(12.dp).size(25.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("GAME SAYA", color = muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { notice = "Game bawaan TOP BOOST tersedia dalam daftar ini. Game lain dapat dibuka dari launcher Android." }) {
                Icon(Icons.Default.Add, null, tint = purple)
                Text("Tambah Game", color = purple, fontSize = 11.sp)
            }
        }
        games.forEach { game ->
            val active = selected == game.title
            Surface(color = if (active) Color(0xFF241735) else panel, shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, if (active) purple else Color(0xFF342B40)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable { selected = game.title }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = purple.copy(alpha = .18f), shape = RoundedCornerShape(12.dp)) {
                        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                            Text(game.mark, color = Color(0xFFD7BDFF), fontWeight = FontWeight.Black, fontSize = 15.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(game.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(game.subtitle, color = muted, fontSize = 10.sp)
                    }
                    Text(if (active) "DIPILIH" else "PILIH", color = if (active) purple else muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Surface(color = panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("PENGATURAN GRAFIK • ${chosen.title.uppercase()}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(5.dp))
                Text("Pilih preset rekomendasi. Perubahan grafis sebenarnya tetap dilakukan melalui pengaturan resmi di dalam game.", color = muted, fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                listOf(
                    "Smooth" to "Prioritas tampilan ringan; kurangi detail visual.",
                    "Balanced" to "Keseimbangan antara detail dan kelancaran.",
                    "High" to "Prioritas kualitas visual; beban perangkat bisa meningkat.",
                    "Custom" to "Atur opsi grafis langsung di dalam game."
                ).forEach { (name, description) ->
                    val active = preset == name
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        .background(if (active) Color(0xFF302044) else ink, RoundedCornerShape(12.dp))
                        .clickable { preset = name }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text(description, color = muted, fontSize = 10.sp)
                        }
                        if (active) Text("✓", color = purple, fontWeight = FontWeight.Black)
                    }
                }
                Button(onClick = {
                    val launch = activity.packageManager.getLaunchIntentForPackage(chosen.packageName)
                    if (launch != null) {
                        notice = "Membuka ${chosen.title}. Gunakan preset ${preset} sebagai panduan di pengaturan game."
                        activity.startActivity(launch)
                    } else notice = "${chosen.title} belum terdeteksi terpasang di perangkat."
                }, modifier = Modifier.fillMaxWidth().height(49.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = purple), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Gamepad, null)
                    Spacer(Modifier.width(8.dp))
                    Text("BUKA ${chosen.title.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.height(7.dp))
                OutlinedButton(onClick = {
                    try { activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + chosen.packageName))) }
                    catch (_: Exception) { notice = "Halaman info aplikasi tidak tersedia." }
                }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, purple),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                    Icon(SettingsIcon, null, tint = purple)
                    Spacer(Modifier.width(7.dp))
                    Text("INFO APLIKASI")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(color = Color(0xFF21172F), shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, purple.copy(alpha = .35f))) {
            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Bolt, null, tint = purple, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(9.dp))
                Text("Preset TOP BOOST adalah panduan, bukan pengubah otomatis file atau konfigurasi Minecraft. Android tanpa Root/Shizuku tidak memberi izin umum untuk memaksa grafis game lain.", color = Color(0xFFD4C9E2), fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(notice, color = muted, fontSize = 10.sp)
    }
}
