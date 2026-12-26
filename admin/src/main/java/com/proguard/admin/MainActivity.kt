package com.proguard.admin

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import java.security.SecureRandom
import java.util.Date

private val Ink = Color(0xFF071019)
private val Panel = Color(0xFF102330)
private val Cyan = Color(0xFF35D5E5)
private val Muted = Color(0xFF9DB0BC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Ink, surface = Panel)) {
                var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
                Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = Ink) {
                    if (user == null) {
                        AuthScreen { user = FirebaseAuth.getInstance().currentUser }
                    } else {
                        Dashboard(user!!.uid, user!!.email.orEmpty()) {
                            FirebaseAuth.getInstance().signOut()
                            user = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthScreen(done: () -> Unit) {
    val auth = remember { FirebaseAuth.getInstance() }
    val ctx = LocalContext.current
    val client = remember {
        GoogleSignIn.getClient(
            ctx,
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(ctx.getString(R.string.default_web_client_id))
                .requestEmail()
                .build()
        )
    }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun startTimeout() {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (busy) {
                busy = false
                msg = "Firebase 25 saniyə ərzində cavab vermədi. Bağlantını yoxla."
            }
        }, 25000)
    }

    fun finishAuth(success: Boolean, error: String?) {
        mainHandler.removeCallbacksAndMessages(null)
        busy = false
        if (success) done() else msg = error ?: "Əməliyyat tamamlanmadı."
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            try {
                val a = GoogleSignIn.getSignedInAccountFromIntent(r.data)
                    .getResult(com.google.android.gms.common.api.ApiException::class.java)
                busy = true
                startTimeout()
                auth.signInWithCredential(GoogleAuthProvider.getCredential(a.idToken, null))
                    .addOnCompleteListener {
                        finishAuth(it.isSuccessful, it.exception?.localizedMessage ?: "Google girişi alınmadı.")
                    }
            } catch (e: Exception) {
                mainHandler.removeCallbacksAndMessages(null)
                busy = false
                msg = e.localizedMessage ?: "Google girişi alınmadı."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Brand()
        Text("VALİDEYN HESABI", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(email, { email = it }, label = { Text("E-poçt") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pass, { pass = it }, label = { Text("Şifrə") },
            visualTransformation = PasswordVisualTransformation(), singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Button(
            enabled = !busy,
            onClick = {
                if (email.isBlank() || pass.length < 6) {
                    msg = "E-poçt və ən azı 6 simvolluq şifrə daxil et."
                } else {
                    busy = true
                    msg = "Firebase ilə əlaqə yaradılır..."
                    startTimeout()
                    val t = if (create) auth.createUserWithEmailAndPassword(email.trim(), pass)
                    else auth.signInWithEmailAndPassword(email.trim(), pass)
                    t.addOnCompleteListener {
                        finishAuth(it.isSuccessful, it.exception?.localizedMessage
                            ?: if (create) "Hesab yaratmaq alınmadı." else "Giriş alınmadı.")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (create) "Hesab yarat" else "Daxil ol") }
        OutlinedButton(enabled = !busy, onClick = { launcher.launch(client.signInIntent) },
            modifier = Modifier.fillMaxWidth()) { Text("Google ilə daxil ol") }
        TextButton(onClick = { create = !create }) { Text(if (create) "Daxil ol" else "Yeni hesab yarat") }
        if (msg.isNotBlank()) Text(msg, color = Color(0xFFFF9B8F))
    }
}

@Composable
private fun Brand() {
    Box(
        Modifier.size(54.dp).background(
            Brush.linearGradient(listOf(Cyan, Color(0xFF087E9A))), RoundedCornerShape(17.dp)
        ),
        contentAlignment = Alignment.Center
    ) { Text("PG", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Black) }
    Text("PRO GUARD", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
}

private data class Device(
    val id: String,
    val name: String,
    val model: String,
    val location: Boolean,
    val media: Boolean,
    val battery: Int,
    val lastSeen: Long,
    val latitude: Double?,
    val longitude: Double?,
    val locationUpdatedAt: Long,
    val accuracy: Float = 0f,
    val network: String = "",
    val charging: Boolean = false,
    val zones: List<MapView.Zone> = emptyList(),
    val usage: List<Map<String, Any>> = emptyList(),
    val usageUpdatedAt: Long = 0L,
    val blockedApps: Set<String> = emptySet()
)

private fun statusText(d: Device): String {
    if (d.lastSeen == 0L) return "Hələ məlumat yoxdur"
    val diff = System.currentTimeMillis() - d.lastSeen
    return if (diff < 5 * 60_000L) "Onlayn" else "Son əlaqə: ${diff / 60_000L} dəq əvvəl"
}


private fun parseZones(raw: Any?): List<MapView.Zone> {
    val out = mutableListOf<MapView.Zone>()
    val list = raw as? List<*> ?: return out
    for (item in list) {
        val m = item as? Map<*, *> ?: continue
        val id = m["id"] as? String ?: continue
        val name = m["name"] as? String ?: "Zona"
        val lat = (m["lat"] as? Number)?.toDouble() ?: continue
        val lng = (m["lng"] as? Number)?.toDouble() ?: continue
        val radius = (m["radiusM"] as? Number)?.toDouble() ?: (m["radius_m"] as? Number)?.toDouble() ?: 150.0
        out.add(MapView.Zone(id, name, lat, lng, radius))
    }
    return out
}
private fun parseUsage(raw: Any?): List<Map<String, Any>> {
    val out = mutableListOf<Map<String, Any>>()
    val list = raw as? List<*> ?: return out
    for (item in list) {
        val m = item as? Map<*, *> ?: continue
        val pkg = m["package"] as? String ?: continue
        val name = m["appName"] as? String ?: pkg
        val ms = (m["foregroundMs"] as? Number)?.toLong() ?: 0L
        out.add(mapOf<String, Any>("package" to pkg, "appName" to name, "foregroundMs" to ms))
    }
    return out.sortedByDescending { it["foregroundMs"] as Long }
}
private fun fmtDuration(ms: Long): String {
    val sec = ms / 1000; val h = sec / 3600; val m = (sec % 3600) / 60
    return if (h > 0) "$h saat $m dəq." else "$m dəq."
}

@Composable
private fun Dashboard(uid: String, email: String, signOut: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val ctx = LocalContext.current
    val devices = remember { mutableStateListOf<Device>() }
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var zonePickLat by remember { mutableStateOf<Double?>(null) }
    var zonePickLng by remember { mutableStateOf<Double?>(null) }
    var zonePickDevice by remember { mutableStateOf("") }
    var zoneName by remember { mutableStateOf("") }
    var zoneRadius by remember { mutableStateOf("150") }

    DisposableEffect(uid) {
        val reg = db.collection("devices").whereEqualTo("ownerUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    msg = err.localizedMessage ?: "Cihazlar oxunmadı."
                } else {
                    devices.clear()
                    snap?.documents?.forEach { d ->
                        devices.add(
                            Device(
                                id = d.id,
                                name = d.getString("deviceName") ?: "Child cihazı",
                                model = d.getString("model") ?: "Android",
                                location = d.getBoolean("sharingLocation") ?: false,
                                media = d.getBoolean("sharingMedia") ?: false,
                                battery = (d.getLong("battery") ?: -1L).toInt(),
                                lastSeen = d.getTimestamp("lastSeen")?.toDate()?.time ?: 0L,
                                latitude = d.getDouble("latitude"),
                                longitude = d.getDouble("longitude"),
                                locationUpdatedAt = d.getTimestamp("locationUpdatedAt")?.toDate()?.time ?: 0L,
                                accuracy = (d.getDouble("accuracyMeters") ?: 0.0).toFloat(),
                                network = d.getString("network") ?: "",
                                charging = d.getBoolean("charging") ?: false,
                                zones = parseZones(d.get("zones")),
                                usage = parseUsage(d.get("usage")),
                                usageUpdatedAt = d.getTimestamp("usageUpdatedAt")?.toDate()?.time ?: 0L,
                                blockedApps = (d.get("blockedApps") as? List<*>)?.mapNotNull { it as? String }?.toSet() ?: emptySet()
                            )
                        )
                    }
                }
            }
        onDispose { reg.remove() }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Brand()
                Spacer(Modifier.weight(1f))
                TextButton(onClick = signOut) { Text("Çıxış") }
            }
            Text(email, color = Muted, fontSize = 12.sp)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("AİLƏ TƏHLÜKƏSİZLİYİ", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Cihazlarını bir paneldən idarə et", color = Color.White, fontSize = 21.sp,
                        fontWeight = FontWeight.Bold)
                    Text("Child tətbiqində birdəfəlik kodla qoşul.", color = Muted, fontSize = 13.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("BİRDƏFƏLİK QOŞULMA KODU", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text("Kod 10 dəqiqə ərzində bir dəfə istifadə oluna bilər.", color = Muted, fontSize = 12.sp)
                    Button(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            msg = ""
                            code = ""
                            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                            val rnd = SecureRandom()
                            val c = (1..8).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
                            db.collection("pairingCodes").document(c).set(
                                mapOf(
                                    "ownerUid" to uid,
                                    "createdAt" to Timestamp.now(),
                                    "expiresAt" to Timestamp(Date(System.currentTimeMillis() + 600000)),
                                    "used" to false
                                )
                            ).addOnSuccessListener { code = c; busy = false; msg = "Kod yaradıldı." }
                                .addOnFailureListener {
                                    msg = it.localizedMessage ?: "Firestore qaydalarını yoxla."
                                    busy = false
                                }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Yaradılır..." else "Qoşulma kodu yarat") }
                    if (code.isNotBlank())
                        Text(code, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 5.sp)
                    if (msg.isNotBlank()) Text(msg, color = Muted, fontSize = 12.sp)
                }
            }
        }
        item { Text("QOŞULMUŞ CİHAZLAR  •  ${devices.size}", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
        if (devices.isEmpty()) item {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Text("Hələ cihaz qoşulmayıb. Yaratdığın kodu Child APK-da daxil et.",
                    Modifier.padding(18.dp), color = Muted)
            }
        }
        items(devices, key = { it.id }) { d ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(d.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(d.model, color = Muted, fontSize = 12.sp)
                    val bat = if (d.battery in 0..100) "${d.battery}%" else "—"
                    Text("Batareya: $bat  •  ${statusText(d)}", color = Cyan, fontSize = 13.sp)
                    Text("Məkan paylaşımı: ${if (d.location) "İcazə verilib" else "Bağlı"}  •  Media: ${if (d.media) "Açıq" else "Bağlı"}", color = Muted, fontSize = 12.sp)
                    if (d.network.isNotBlank()) Text("İnternet: ${d.network}" + if (d.charging) " • şarjda" else "", color = Muted, fontSize = 12.sp)
                    if (d.latitude != null && d.longitude != null) {
                        Text("Son mövqe: ${"%.5f".format(d.latitude)}, ${"%.5f".format(d.longitude)} • ±${d.accuracy.toInt()} m", color = Color.White, fontSize = 12.sp)
                        Text("Yenilənmə: ${if (d.locationUpdatedAt > 0) java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(d.locationUpdatedAt)) else "—"}", color = Muted, fontSize = 11.sp)
                        Box(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFF0A0F1A), RoundedCornerShape(14.dp))) {
                            AndroidView(factory = { c ->
                                MapView(c).apply {
                                    deviceLat = d.latitude; deviceLng = d.longitude; deviceAccuracy = d.accuracy
                                    centerLat = d.latitude; centerLng = d.longitude; zones = d.zones
                                    onLongPress = { la, lo -> zonePickDevice = d.id; zonePickLat = la; zonePickLng = lo; zoneName = "" }
                                }
                            }, update = { mv ->
                                mv.deviceLat = d.latitude; mv.deviceLng = d.longitude; mv.deviceAccuracy = d.accuracy; mv.zones = d.zones
                                mv.invalidate()
                            }, modifier = Modifier.fillMaxSize())
                        }
                        Text("Xəritədə yeri uzun bas = yeni zona. Zonalar: ${if (d.zones.isEmpty()) "yoxdur" else d.zones.joinToString(", ") { it.name + " (" + it.radiusM.toInt() + "m)" }}", color = Muted, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                val uri = Uri.parse("geo:${d.latitude},${d.longitude}?q=${d.latitude},${d.longitude}(Pro Guard Child)")
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }, modifier = Modifier.weight(1f)) { Text("Xəritədə aç") }
                            OutlinedButton(onClick = {
                                db.collection("devices").document(d.id).collection("commands").add(mapOf("command" to "locate", "done" to false, "ts" to Timestamp.now()))
                            }, modifier = Modifier.weight(1f)) { Text("Məkanı yenilə") }
                            OutlinedButton(onClick = {
                                db.collection("devices").document(d.id).collection("commands").add(mapOf("command" to "ring", "done" to false, "ts" to Timestamp.now()))
                            }, modifier = Modifier.weight(1f)) { Text("Zəng et") }
                        }
                        OutlinedButton(onClick = {
                            zonePickDevice = d.id; zonePickLat = d.latitude; zonePickLng = d.longitude; zoneName = ""
                        }, modifier = Modifier.fillMaxWidth()) { Text("＋ Bu məkanla zona yarat (Ev/Bağça)") }
                    } else { Text("Məkan məlumatı hələ gəlməyib.", color = Muted, fontSize = 11.sp) }
                    if (d.usage.isNotEmpty()) {
                        val totalMs = d.usage.sumOf { (it["foregroundMs"] as? Long) ?: 0L }
                        Text("BU GÜN EKRAN VAXTI: ${fmtDuration(totalMs)}", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        d.usage.take(12).forEach { u ->
                            val pkg = u["package"] as String; val nm = u["appName"] as String; val ms = u["foregroundMs"] as Long
                            val blocked = d.blockedApps.contains(pkg)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("$nm — ${fmtDuration(ms)}" + if (blocked) " • ⛔" else "", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val cmd = if (blocked) "unblock" else "block"
                                    db.collection("devices").document(d.id).collection("commands").add(mapOf("command" to cmd, "payload" to pkg, "done" to false, "ts" to Timestamp.now()))
                                    db.collection("devices").document(d.id).update("blockedApps", if (blocked) d.blockedApps - pkg else d.blockedApps + pkg)
                                }) { Text(if (blocked) "Bloku aç" else "⛔ Blokla") }
                            }
                        }
                    } else {
                        Text("Statistika hələ gəlməyib (Child-da istifadə icazəsini aç).", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
    if (zonePickLat != null && zonePickLng != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { zonePickLat = null; zonePickLng = null },
            title = { Text("Yeni təhlükəsiz zona") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Məkan: ${"%.5f".format(zonePickLat)}, ${"%.5f".format(zonePickLng)}", fontSize = 12.sp)
                    OutlinedTextField(zoneName, { zoneName = it }, label = { Text("Zona adı (Ev, Bağça, Həyət...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(zoneRadius, { zoneRadius = it.filter { c -> c.isDigit() } }, label = { Text("Radius (metr)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val devId = zonePickDevice
                    val name = zoneName.ifBlank { "Zona" }
                    val radius = (zoneRadius.toDoubleOrNull() ?: 150.0).coerceIn(30.0, 5000.0)
                    val zone = mapOf("id" to "z" + System.currentTimeMillis(), "name" to name, "lat" to zonePickLat!!, "lng" to zonePickLng!!, "radiusM" to radius)
                    val cur = devices.firstOrNull { it.id == devId }
                    val all = (cur?.zones ?: emptyList()).map { mapOf<String, Any>("id" to it.id, "name" to it.name, "lat" to it.lat, "lng" to it.lng, "radiusM" to it.radiusM) } + zone
                    db.collection("devices").document(devId).update("zones", all, "zoneState", emptyMap<String, Boolean>())
                        .addOnSuccessListener { msg = "Zona yaradıldı: $name" }
                        .addOnFailureListener { msg = it.localizedMessage ?: "Zona yadda saxlanmadı." }
                    zonePickLat = null; zonePickLng = null
                }) { Text("Yarat") }
            },
            dismissButton = { TextButton(onClick = { zonePickLat = null; zonePickLng = null }) { Text("Ləğv et") } }
        )
    }

}