package com.proguard.child

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Ink, surface = Panel)) { ChildHome() } }
    }
}

@Composable
private fun ChildHome() {
    var location by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(Cyan, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Text("PG", color = Ink, fontWeight = FontWeight.Black, fontSize = 20.sp) }
                Spacer(Modifier.width(12.dp))
                Column { Text("PRO GUARD™", fontWeight = FontWeight.Black, fontSize = 20.sp); Text("CHILD DEVICE", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp) }
            }
            Text("Məlumat paylaşımı", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Valideyn paneli ilə hansı məlumatları paylaşacağını özün seç.", color = Color.LightGray)
            ConsentRow("Konum paylaşımı", "Yalnız aktiv etdikdə konum paylaşılır.", location) { location = it }
            ConsentRow("Şəkil və media", "Yalnız özün seçdiyin fayllar paylaşılır.", media) { media = it }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Kamera və mikrofon", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Uzaqdan gizli aktivləşdirmə yoxdur. Kamera və mikrofon yalnız bu cihazda görünən, sənin təsdiqlədiyin sessiyada işləyə bilər.", color = Color.LightGray)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("Paylaşımı istənilən vaxt bu ekrandan söndürə bilərsən.", color = Color.Gray, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ConsentRow(title: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(description, color = Color.LightGray, fontSize = 12.sp)
            }
            Switch(checked = checked, onCheckedChange = onChecked)
        }
    }
}
