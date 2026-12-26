package com.proguard.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF08131C)
private val Panel = Color(0xFF122431)
private val Cyan = Color(0xFF35D5E5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Ink, surface = Panel)) { AdminHome() } }
    }
}

@Composable
private fun AdminHome() {
    var selected by remember { mutableStateOf("Cihazlar") }
    val tabs = listOf("Cihazlar", "Konum", "Statistika", "Bildirişlər")
    Surface(Modifier.fillMaxSize(), color = Ink) {
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(Brush.linearGradient(listOf(Cyan, Color(0xFF087E9A))), RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                        Text("PG", color = Ink, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column { Text("PRO GUARD™", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 20.sp); Text("PARENT DASHBOARD", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp) }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Ailə təhlükəsizliyi", color = Color.LightGray)
                        Spacer(Modifier.height(8.dp))
                        Text("Xoş gəlmisiniz", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Uşağın cihazını qoşaraq məlumatları burada izləyə bilərsiniz.", color = Color.LightGray)
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = { selected = "Cihazlar" }) { Text("Cihaz əlavə et") }
                    }
                }
            }
            item { Text("İDARƏETMƏ", color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEach { tab ->
                        FilterChip(selected = selected == tab, onClick = { selected = tab }, label = { Text(tab) })
                    }
                }
            }
            item {
                when (selected) {
                    "Konum" -> InfoCard("Canlı konum", "Konum yalnız Child cihazında paylaşım aktivləşdirildikdən sonra görünəcək.")
                    "Statistika" -> InfoCard("Ekran vaxtı", "Tətbiq istifadəsi statistikası cihaz sahibinin icazəsi və Android Usage Access ayarı ilə əldə ediləcək.")
                    "Bildirişlər" -> InfoCard("Bildiriş mərkəzi", "Qoşulmuş cihazlardan gələn razılıqlı paylaşım və təhlükəsizlik bildirişləri burada görünəcək.")
                    else -> InfoCard("Hələ cihaz qoşulmayıb", "Child tətbiqində göstərilən qoşulma kodunu daxil edərək cihazı təhlükəsiz əlaqələndirin.")
                }
            }
            item { Text("Məxfilik əsasdır. Bütün paylaşım seçimləri Child cihazında görünür və dayandırıla bilər.", color = Color.Gray, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Text(body, color = Color.LightGray)
        }
    }
}
