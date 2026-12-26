package com.proguard.child

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import java.util.Date
import kotlinx.coroutines.delay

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
                        ChildPanel(user!!.uid, user!!.email.orEmpty()) {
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
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            try {
                val a = GoogleSignIn.getSignedInAccountFromIntent(r.data)
                    .getResult(com.google.android.gms.common.api.ApiException::class.java)
                busy = true
                auth.signInWithCredential(GoogleAuthProvider.getCredential(a.idToken, null))
                    .addOnCompleteListener {
                        busy = false
                        if (it.isSuccessful) done() else msg = it.exception?.localizedMessage ?: "Google girişi alınmadı."
                    }
            } catch (e: Exception) {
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
        Header()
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
                    val t = if (create) auth.createUserWithEmailAndPassword(email.trim(), pass)
                    else auth.signInWithEmailAndPassword(email.trim(), pass)
                    t.addOnCompleteListener {
                        busy = false
                        if (it.isSuccessful) done() else msg = it.exception?.localizedMessage ?: "Giriş alınmadı."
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
private fun Header() {
    Box(
        Modifier.size(58.dp).background(
            Brush.linearGradient(listOf(Cyan, Color(0xFF087E9A))), RoundedCornerShape(18.dp)
        ),
        contentAlignment = Alignment.Center
    ) { Text("PG", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Black) }
    Text("PRO GUARD", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
    Text("CHILD DEVICE", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp)
}

@Composable
private fun ChildPanel(uid: String, email: String, signOut: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var linked by remember { mutableStateOf(false) }
    var loc by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    var locationRunning by remember { mutableStateOf(false) }
    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok && loc) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, LocationForegroundService::class.java))
            locationRunning = true
            msg = "Məkan paylaşımı başladıldı; daimi Android bildirişi görünəcək."
        } else { msg = "Məkan icazəsi verilmədi." }
    }

    DisposableEffect(uid) {
        val reg = db.collection("devices").document(uid).addSnapshotListener { s, e ->
            if (e == null && s != null && s.exists()) {
                linked = true
                loc = s.getBoolean("sharingLocation") ?: false
                media = s.getBoolean("sharingMedia") ?: false
            } else if (e == null) {
                linked = false
            }
        }
        onDispose { reg.remove() }
    }

    // Hər 60 saniyədə batareya və son əlaqə vaxtını göndərir.
    LaunchedEffect(uid, linked) {
        if (!linked) return@LaunchedEffect
        while (true) {
            val bm = ctx.getSystemService(BatteryManager::class.java)
            val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            db.collection("devices").document(uid).update(
                "lastSeen", Timestamp.now(),
                "online", true,
                "battery", level
            ).addOnFailureListener { msg = it.localizedMessage ?: "Vəziyyət yenilənmədi." }
            delay(60_000)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Header()
        Text(email, color = Muted, fontSize = 12.sp)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (linked) "VALİDEYN HESABINA QOŞULUB" else "VALİDEYN CİHAZINA QOŞUL",
                    color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (!linked) {
                    Text("Admin tətbiqində yaradılmış 8 simvolluq kodu daxil et.", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(code,
                        { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) },
                        label = { Text("Qoşulma kodu") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        enabled = !busy,
                        onClick = {
                            if (code.length != 8) { msg = "8 simvolluq kod daxil et."; return@Button }
                            busy = true
                            msg = ""
                            val cr = db.collection("pairingCodes").document(code)
                            val dr = db.collection("devices").document(uid)
                            db.runTransaction { tx ->
                                val p = tx.get(cr)
                                val exp = p.getTimestamp("expiresAt")?.toDate()
                                val owner = p.getString("ownerUid")
                                if (!p.exists() || p.getBoolean("used") == true || owner.isNullOrBlank()
                                    || exp == null || exp.before(Date())
                                ) throw IllegalStateException("Kod yanlışdır, istifadə olunub və ya vaxtı bitib.")
                                tx.update(cr, mapOf("used" to true, "childUid" to uid))
                                tx.set(dr, mapOf(
                                    "ownerUid" to owner,
                                    "childUid" to uid,
                                    "deviceName" to "${Build.MANUFACTURER} ${Build.MODEL}",
                                    "model" to Build.MODEL,
                                    "connectedAt" to Timestamp.now(),
                                    "lastSeen" to Timestamp.now(),
                                    "online" to true,
                                    "sharingLocation" to false,
                                    "sharingMedia" to false,
                                    "pairingCode" to code
                                ))
                            }.addOnSuccessListener { busy = false; linked = true; msg = "Cihaz uğurla qoşuldu." }
                                .addOnFailureListener {
                                    busy = false
                                    msg = it.localizedMessage ?: "Qoşulma alınmadı. Firestore qaydalarını yoxla."
                                }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Qoşulur..." else "Valideynə qoşul") }
                } else {
                    Text("Bu cihaz valideyn hesabına qoşulub. Paylaşım seçimlərini aşağıdan idarə et.",
                        color = Color.White, fontSize = 13.sp)
                }
                if (msg.isNotBlank())
                    Text(msg, color = if (msg.contains("uğur")) Cyan else Color(0xFFFF9B8F), fontSize = 12.sp)
            }
        }
        Text("MƏLUMAT PAYLAŞIMI", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Consent("Məkan paylaşımı",
            "Məkan yalnız aşağıdakı düymə ilə paylaşılır. Android-də daimi bildiriş görünür; bu seçimi söndürəndə xidmət dayanır.",
            loc, linked) { v ->
            loc = v
            db.collection("devices").document(uid)
                .update("sharingLocation", v, "lastSeen", Timestamp.now())
                .addOnFailureListener { msg = it.localizedMessage ?: "Yadda saxlanmadı." }
            if (!v) {
                ctx.stopService(Intent(ctx, LocationForegroundService::class.java))
                locationRunning = false
                msg = "Məkan paylaşımı və icazə söndürüldü."
            }
        }
        if (linked) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CANLI MƏKAN PAYLAŞIMI", color = Cyan, fontWeight = FontWeight.Bold)
                    Text("Yalnız bu ekrandan başladılır. Android bildirişi daim görünəcək.", color = Muted, fontSize = 11.sp)
                    Button(enabled = loc, onClick = {
                        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        if (fine || coarse) {
                            ContextCompat.startForegroundService(ctx, Intent(ctx, LocationForegroundService::class.java))
                            locationRunning = true
                            msg = "Məkan paylaşımı başladıldı."
                        } else { locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Məkan paylaşımını başlat") }
                    OutlinedButton(onClick = {
                        ctx.stopService(Intent(ctx, LocationForegroundService::class.java))
                        locationRunning = false
                        msg = "Məkan paylaşımı dayandırıldı."
                    }, modifier = Modifier.fillMaxWidth()) { Text("Məkan paylaşımını dayandır") }
                    Text(if (locationRunning) "Paylaşım başladılıb." else "Paylaşım başladılmayıb.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        Consent("Seçilmiş media",
            "Yalnız istifadəçinin Android fayl seçicisində seçdiyi fayllar nəzərdə tutulur.",
            media, linked) { v ->
            media = v
            db.collection("devices").document(uid)
                .update("sharingMedia", v, "lastSeen", Timestamp.now())
                .addOnFailureListener { msg = it.localizedMessage ?: "Yadda saxlanmadı." }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(15.dp)) {
                Text("Məxfilik qorunur", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Gizli kamera, mikrofon və səssiz media toplanması yoxdur. Paylaşımı istənilən vaxt söndürə bilərsən.",
                    color = Muted, fontSize = 12.sp)
            }
        }
        if (linked) {
            Button(onClick = {
                val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val lat = 0.0; val lng = 0.0
                // SOS: use last known via service prefs not available here; send alert doc with battery
                val bm = ctx.getSystemService(BatteryManager::class.java)
                val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                db.collection("devices").document(uid).collection("alerts").add(
                    mapOf("type" to "sos", "battery" to level, "ts" to Timestamp.now())
                ).addOnSuccessListener { msg = "SOS valideynə göndərildi!" }
                 .addOnFailureListener { msg = it.localizedMessage ?: "SOS göndərilə bilmədi." }
            }, modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFD92D20))) { Text("🆘  SOS — TƏCİLİ YARDIM") }
            OutlinedButton(onClick = {
                try { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } catch (e: Exception) { msg = "Ayarlar açıla bilmədi." }
            }, modifier = Modifier.fillMaxWidth()) { Text("İstifadə statistikası icazəsi") }
            Text("Statistika üçün: açılan siyahıda Pro Guard Child-ı tap və icazəni ver.", color = Muted, fontSize = 11.sp)
            OutlinedButton(onClick = {
                val cn = android.content.ComponentName(ctx, ProGuardAdminReceiver::class.java)
                val dpm = ctx.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                if (dpm != null && dpm.isAdminActive(cn)) { msg = "Qoruma artıq aktivdir." }
                else {
                    val i = Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    i.putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn)
                    i.putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, "ProGuard Child-ın asanlıqla silinməsinin qarşısını alır.")
                    try { ctx.startActivity(i) } catch (e: Exception) { msg = "Cihaz admini açıla bilmədi." }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Silinmədən qoruma (Cihaz Admini)") }
            OutlinedButton(onClick = {
                try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) } catch (e: Exception) { msg = "Ayarlar açıla bilmədi." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Məkan icazə ayarları") }
        }
        TextButton(onClick = signOut, modifier = Modifier.align(Alignment.End)) { Text("Çıxış") }
    }
}

@Composable
private fun Consent(title: String, desc: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(desc, color = Muted, fontSize = 11.sp)
            }
            Switch(checked = value, onCheckedChange = change, enabled = enabled)
        }
    }
}