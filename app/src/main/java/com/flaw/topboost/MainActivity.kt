package com.flaw.topboost

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF09080D)
private val Panel = Color(0xFF17131F)
private val Purple = Color(0xFF9B5CFF)
private val Muted = Color(0xFFAAA3B7)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TopBoostApp() }
    }
}

@Composable
fun TopBoostApp() {
    var selected by remember { mutableStateOf("Free Fire") }
    var overlay by remember { mutableStateOf(false) }
    var battery by remember { mutableStateOf(true) }
    var network by remember { mutableStateOf(true) }
    MaterialTheme(colorScheme = darkColorScheme(
        background = Ink, surface = Panel, primary = Purple,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("TOP BOOST", fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("FLAW FPS-ST  •  GAMING OPTIMIZER", fontSize = 10.sp, color = Purple, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Bolt, null, tint = Purple, modifier = Modifier.padding(12.dp).size(26.dp))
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
                        Text("GAME MODE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text("Siap untuk bermain?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Pilih game lalu aktifkan pengaturan pendukung.", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { /* launch intent added in next implementation stage */ }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Purple), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.SportsEsports, null)
                            Spacer(Modifier.width(8.dp))
                            Text("OPTIMALKAN & MULAI", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("OPTIMASI PERANGKAT", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                SettingRow("Mode hemat proses latar", "Panduan menutup aplikasi yang tidak diperlukan", battery) { battery = it }
                SettingRow("Pantau koneksi jaringan", "Menampilkan status koneksi perangkat", network) { network = it }
                SettingRow("FPS monitor", "Pengukuran FPS game memerlukan izin dan dukungan perangkat", overlay) { overlay = it }
                Spacer(Modifier.height(18.dp))
                Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = Purple)
                        Spacer(Modifier.width(10.dp))
                        Text("TOP BOOST tidak mengubah file game atau menjanjikan FPS di luar kemampuan perangkat. Fitur lanjutan akan ditambahkan bertahap.", color = Muted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text("TOP BOOST  •  VERSION 1.0.0", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun GameChoice(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.height(54.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (active) Purple.copy(alpha = .18f) else Panel, contentColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, if (active) Purple else Color(0xFF393241))) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Surface(color = Panel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = Muted, fontSize = 10.sp)
            }
            Switch(checked = checked, onCheckedChange = onChecked, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Purple))
        }
    }
}
