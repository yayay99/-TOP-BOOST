package com.flaw.topboost

import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class BoostGame(val title: String, val packageName: String, val mark: String, val subtitle: String, val custom: Boolean = false)
private data class InstalledGame(val title: String, val packageName: String)

@Composable
internal fun GameScreen(activity: ComponentActivity) {
    val games = remember {
        val saved = activity.getSharedPreferences("top_boost_games", 0).getStringSet("custom_games", emptySet()).orEmpty()
        val defaults = listOf(
            BoostGame("Minecraft", "com.mojang.minecraftpe", "M", "Minecraft Bedrock Edition"),
            BoostGame("Free Fire", "com.dts.freefireth", "FF", "Garena Free Fire"),
            BoostGame("Free Fire MAX", "com.dts.freefiremax", "MAX", "Garena Free Fire MAX")
        )
        (defaults + saved.mapNotNull { item ->
            val parts = item.split("|", limit = 2)
            if (parts.size == 2) BoostGame(parts[0], parts[1], parts[0].take(3).uppercase(), "Aplikasi pilihan", true) else null
        }).toMutableStateList()
    }
    var selected by remember { mutableStateOf(games.firstOrNull()?.packageName ?: "") }
    var preset by remember { mutableStateOf("Balanced") }
    var notice by remember { mutableStateOf("Pilih game untuk melihat opsi yang tersedia.") }
    var showPicker by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledGame>>(emptyList()) }
    val ink = Color(0xFF09080D)
    val panel = Color(0xFF17131F)
    val purple = Color(0xFF9B5CFF)
    val muted = Color(0xFFAAA3B7)
    val chosen = games.firstOrNull { it.packageName == selected } ?: games.first()

    fun saveCustomGames() {
        val values = games.filter { it.custom }.map { it.title + "|" + it.packageName }.toSet()
        activity.getSharedPreferences("top_boost_games", 0).edit().putStringSet("custom_games", values).apply()
    }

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
            TextButton(onClick = {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                installedApps = try {
                    activity.packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
                        .mapNotNull { info ->
                            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                            if (pkg == activity.packageName || games.any { it.packageName == pkg }) return@mapNotNull null
                            val label = info.loadLabel(activity.packageManager)?.toString()?.trim().orEmpty()
                            if (label.isBlank()) null else InstalledGame(label, pkg)
                        }
                        .distinctBy { it.packageName }
                        .sortedBy { it.title.lowercase() }
                } catch (_: Exception) { emptyList() }
                showPicker = true
            }) {
                Icon(Icons.Default.Add, null, tint = purple)
                Text("Tambah Game", color = purple, fontSize = 11.sp)
            }
        }
        games.forEach { game ->
            val active = selected == game.packageName
            Surface(color = if (active) Color(0xFF241735) else panel, shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, if (active) purple else Color(0xFF342B40)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable { selected = game.packageName }) {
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
                    if (game.custom) {
                        IconButton(onClick = {
                            games.remove(game)
                            saveCustomGames()
                            if (selected == game.packageName) selected = games.first().packageName
                            notice = "${game.title} dihapus dari daftar."
                        }) { Icon(Icons.Default.Delete, "Hapus", tint = muted) }
                    } else {
                        Text(if (active) "DIPILIH" else "PILIH", color = if (active) purple else muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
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
                    } else notice = "${chosen.title} tidak dapat dibuka. Pastikan aplikasi masih terpasang."
                }, modifier = Modifier.fillMaxWidth().height(49.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = purple), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Gamepad, null)
                    Spacer(Modifier.width(8.dp))
                    Text("BUKA ${chosen.title.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.height(7.dp))
                OutlinedButton(onClick = {
                    try { activity.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + chosen.packageName))) }
                    catch (_: Exception) { notice = "Halaman info aplikasi tidak tersedia." }
                }, modifier = Modifier.fillMaxWidth(), border = BorderStroke(1.dp, purple),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                    Icon(Icons.Default.Settings, null, tint = purple)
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
                Text("Preset TOP BOOST adalah panduan, bukan pengubah otomatis file atau konfigurasi game. Android tanpa Root/Shizuku tidak memberi izin umum untuk memaksa grafis game lain.", color = Color(0xFFD4C9E2), fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(notice, color = muted, fontSize = 10.sp)
    }

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("PILIH APLIKASI", color = Color.White) },
            text = {
                if (installedApps.isEmpty()) {
                    Text("Tidak ada aplikasi lain yang tersedia untuk ditambahkan.", color = muted)
                } else {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        installedApps.forEach { app ->
                            TextButton(onClick = {
                                games.add(BoostGame(app.title, app.packageName, app.title.take(3).uppercase(), "Aplikasi pilihan", true))
                                saveCustomGames()
                                selected = app.packageName
                                notice = "${app.title} ditambahkan ke daftar game."
                                showPicker = false
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text(app.title, color = Color.White, modifier = Modifier.weight(1f))
                                Text("TAMBAH", color = purple, fontSize = 10.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPicker = false }) { Text("TUTUP", color = purple) } },
            containerColor = panel,
            titleContentColor = Color.White
        )
    }
}
