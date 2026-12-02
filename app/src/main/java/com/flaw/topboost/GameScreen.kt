package com.flaw.topboost

import android.content.Intent
import android.content.pm.PackageManager
import android.app.AppOpsManager
import android.net.Uri
import android.provider.Settings
import android.os.Process
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class BoostGame(val title: String, val packageName: String, val custom: Boolean = false)
private data class InstalledGame(val title: String, val packageName: String)

@Composable
internal fun GameScreen(activity: ComponentActivity, onProfile: () -> Unit, onSettings: () -> Unit) {
    val games = remember {
        val saved = activity.getSharedPreferences("top_boost_games", 0).getStringSet("custom_games", emptySet()).orEmpty()
        val defaults = listOf(BoostGame("Free Fire", "com.dts.freefireth"), BoostGame("Free Fire MAX", "com.dts.freefiremax"))
        (defaults + saved.mapNotNull { item ->
            val parts = item.split("|", limit = 2)
            if (parts.size == 2 && defaults.none { it.packageName == parts[1] }) BoostGame(parts[0], parts[1], true) else null
        }).toMutableStateList()
    }
    var selected by remember { mutableStateOf(games.first().packageName) }
    var showPicker by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<InstalledGame>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    val panel = Color(0xFF17131F)
    val purple = Color(0xFF9B5CFF)
    val muted = Color(0xFFAAA3B7)
    val chosen = games.firstOrNull { it.packageName == selected } ?: games.first()

    fun saveCustomGames() {
        activity.getSharedPreferences("top_boost_games", 0).edit()
            .putStringSet("custom_games", games.filter { it.custom }.map { it.title + "|" + it.packageName }.toSet()).apply()
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF09080D))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 26.dp, end = 20.dp, bottom = 112.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = purple.copy(alpha = .16f), shape = RoundedCornerShape(50)) {
                    Icon(Icons.Default.Gamepad, null, tint = purple, modifier = Modifier.padding(10.dp).size(30.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text("By EXFLAW", color = Color.White.copy(alpha = .78f), fontSize = 16.sp, modifier = Modifier.weight(1f))
                Surface(color = purple, shape = RoundedCornerShape(30.dp)) {
                    Text("ID", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(112.dp).padding(vertical = 9.dp), textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(54.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PERPUSTAKAAN GAME", color = Color.White, fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Surface(color = Color(0xFF21172F), shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.dp, purple.copy(alpha = .28f)),
                    modifier = Modifier.clickable {
                        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        installedApps = try {
                            activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { info ->
                                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                                if (pkg == activity.packageName || games.any { it.packageName == pkg }) return@mapNotNull null
                                val label = info.loadLabel(activity.packageManager)?.toString()?.trim().orEmpty()
                                if (label.isBlank()) null else InstalledGame(label, pkg)
                            }.distinctBy { it.packageName }.sortedBy { it.title.lowercase() }
                        } catch (_: Exception) { emptyList() }
                        showPicker = true
                    }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Tambah Game", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            games.forEach { game ->
                val active = selected == game.packageName
                Surface(color = if (active) Color(0xFF241735) else panel, shape = RoundedCornerShape(19.dp),
                    border = BorderStroke(1.dp, if (active) purple.copy(alpha = .8f) else Color.White.copy(alpha = .035f)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).clickable { selected = game.packageName }) {
                    Row(Modifier.height(112.dp).padding(horizontal = 17.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        val iconBitmap = remember(game.packageName) {
                            try { activity.packageManager.getApplicationIcon(game.packageName).toBitmapForCompose().asImageBitmap() }
                            catch (_: Exception) { null }
                        }
                        if (iconBitmap != null) Image(iconBitmap, contentDescription = game.title, modifier = Modifier.size(68.dp))
                        else Surface(color = purple.copy(alpha = .18f), shape = RoundedCornerShape(13.dp)) {
                            Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                                Text(game.title.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Black, fontSize = 17.sp)
                            }
                        }
                        Spacer(Modifier.width(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(game.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            if (active) Text("DIPILIH", color = purple, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        if (game.custom) TextButton(onClick = {
                            games.remove(game); saveCustomGames()
                            if (selected == game.packageName) selected = games.first().packageName
                        }) { Text("HAPUS", color = muted, fontSize = 9.sp) }
                    }
                }
            }
            if (notice.isNotBlank()) Text(notice, color = muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 20.dp).height(76.dp),
            color = Color(0xFF1A1920), shape = RoundedCornerShape(40.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = .06f)), shadowElevation = 12.dp) {
            Row(Modifier.fillMaxSize().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = purple, shape = RoundedCornerShape(36.dp),
                    modifier = Modifier.weight(1.65f).fillMaxHeight().clickable {
                        val launch = activity.packageManager.getLaunchIntentForPackage(chosen.packageName)
                        if (launch == null) {
                            notice = "${chosen.title} belum terpasang."
                        } else if (!Settings.canDrawOverlays(activity)) {
                            notice = "Izinkan TOP BOOST tampil di atas aplikasi dahulu."
                            activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
                        } else {
                            val appOps = activity.getSystemService(android.content.Context.APP_OPS_SERVICE) as AppOpsManager
                            val usageAllowed = appOps.checkOpNoThrow(
                                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), activity.packageName
                            ) == AppOpsManager.MODE_ALLOWED
                            if (!usageAllowed) {
                                notice = "Izinkan akses penggunaan agar panel mendeteksi game."
                                activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            } else if (!Settings.System.canWrite(activity)) {
                                notice = "Izinkan TOP BOOST mengubah pengaturan sistem."
                                activity.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + activity.packageName)))
                            } else {
                                try {
                                    activity.startService(Intent(activity, FloatingPanelService::class.java))
                                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    activity.startActivity(launch)
                                    notice = "Panel TOP BOOST akan muncul saat game terbuka."
                                } catch (e: Exception) {
                                    notice = "Tidak dapat memulai panel: ${e.javaClass.simpleName}"
                                }
                            }
                        }
                    }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.Gamepad, null, tint = Color.White, modifier = Modifier.size(21.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Mulai Game", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(Modifier.weight(.55f).fillMaxHeight().clickable { onProfile() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Person, "Profil", tint = Color.White, modifier = Modifier.size(27.dp))
                }
                Box(Modifier.weight(.55f).fillMaxHeight().clickable { onSettings() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Settings, "Pengaturan", tint = Color.White, modifier = Modifier.size(27.dp))
                }
            }
        }
    }

    if (showPicker) AlertDialog(onDismissRequest = { showPicker = false },
        title = { Text("PILIH APLIKASI", color = Color.White) },
        text = {
            if (installedApps.isEmpty()) Text("Tidak ada aplikasi lain yang tersedia untuk ditambahkan.", color = muted)
            else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                installedApps.forEach { app ->
                    TextButton(onClick = {
                        games.add(BoostGame(app.title, app.packageName, true)); saveCustomGames()
                        selected = app.packageName; notice = "${app.title} ditambahkan."; showPicker = false
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(app.title, color = Color.White, modifier = Modifier.weight(1f))
                        Text("TAMBAH", color = purple, fontSize = 10.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showPicker = false }) { Text("TUTUP", color = purple) } },
        containerColor = panel)
}

private fun Drawable.toBitmapForCompose(): Bitmap {
    val w = if (intrinsicWidth > 0) intrinsicWidth else 96
    val h = if (intrinsicHeight > 0) intrinsicHeight else 96
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap); setBounds(0, 0, canvas.width, canvas.height); draw(canvas)
    }
}
