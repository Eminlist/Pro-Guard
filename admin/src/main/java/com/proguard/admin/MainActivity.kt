package com.proguard.admin

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

private val Ink = Color(0xFF08131C)
private val Panel = Color(0xFF122431)
private val Cyan = Color(0xFF35D5E5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Ink, surface = Panel)) {
                var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
                if (user == null) AdminAuthScreen(onSignedIn = { user = FirebaseAuth.getInstance().currentUser })
                else AdminHome(email = user?.email.orEmpty(), onSignOut = {
                    FirebaseAuth.getInstance().signOut()
                    user = null
                })
            }
        }
    }
}

@Composable
private fun AdminAuthScreen(onSignedIn: () -> Unit) {
    val auth = remember { FirebaseAuth.getInstance() }
    val context = LocalContext.current
    val googleOptions = remember {
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(context.getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
    }
    val googleClient = remember { GoogleSignIn.getClient(context, googleOptions) }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val googleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                    .getResult(com.google.android.gms.common.api.ApiException::class.java)
                val credential = GoogleAuthProvider.getCredential(account.idToken, null)
                busy = true
                message = ""
                auth.signInWithCredential(credential).addOnCompleteListener { task ->
                    busy = false
                    if (task.isSuccessful) onSignedIn()
                    else message = task.exception?.localizedMessage ?: "Google girişi alınmadı."
                }
            } catch (error: Exception) {
                busy = false
                message = error.localizedMessage ?: "Google hesabı seçilmədi."
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PRO GUARD™", color = Cyan, fontWeight = FontWeight.Black, fontSize = 27.sp, letterSpacing = 2.sp)
            Text("VALİDEYN HESABI", color = Color.LightGray, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(28.dp))
            OutlinedTextField(email, { email = it }, label = { Text("E-poçt") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Şifrə") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (email.isBlank() || password.length < 6) {
                        message = "E-poçtu daxil et və ən azı 6 simvolluq şifrə seç."
                    } else {
                        busy = true
                        message = ""
                        val task = if (register) auth.createUserWithEmailAndPassword(email.trim(), password)
                                   else auth.signInWithEmailAndPassword(email.trim(), password)
                        task.addOnCompleteListener { result ->
                            busy = false
                            if (result.isSuccessful) onSignedIn()
                            else message = result.exception?.localizedMessage ?: "Giriş alınmadı. Firebase Authentication ayarlarını yoxla."
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Gözləyin..." else if (register) "Hesab yarat" else "Daxil ol") }
            OutlinedButton(
                onClick = { googleLauncher.launch(googleClient.signInIntent) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Google ilə daxil ol") }
            TextButton(onClick = { register = !register; message = "" }) {
                Text(if (register) "Artıq hesabın var? Daxil ol" else "Yeni hesab yarat")
            }
            if (message.isNotBlank()) Text(message, color = Color(0xFFFF9B8F), fontSize = 13.sp)
            Text("Hesab məlumatların Firebase Authentication vasitəsilə qorunur.", color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
private fun AdminHome(email: String, onSignOut: () -> Unit) {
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
                    Column(Modifier.weight(1f)) { Text("PRO GUARD™", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 20.sp); Text("PARENT DASHBOARD", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp) }
                    TextButton(onClick = onSignOut) { Text("Çıxış") }
                }
            }
            item { Text(email, color = Color.Gray, fontSize = 12.sp) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(18.dp)) {
                        Text("Ailə təhlükəsizliyi", color = Color.LightGray)
                        Spacer(Modifier.height(8.dp))
                        Text("Xoş gəlmisiniz", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        Text("Uşağın cihazını qoşaraq məlumatları burada izləyə bilərsiniz.", color = Color.LightGray)
                    }
                }
            }
            item { Text("İDARƏETMƏ", color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tabs.forEach { tab -> FilterChip(selected = selected == tab, onClick = { selected = tab }, label = { Text(tab) }) }
                }
            }
            item {
                when (selected) {
                    "Konum" -> InfoCard("Canlı konum", "Konum yalnız Child cihazında paylaşım açıldıqdan və lazımi icazə verildikdən sonra göstəriləcək.")
                    "Statistika" -> InfoCard("Ekran vaxtı", "Tətbiq istifadəsi Android Usage Access icazəsi ilə, cihazda görünən şəkildə toplanacaq.")
                    "Bildirişlər" -> InfoCard("Bildiriş mərkəzi", "Qoşulmuş cihazlardan razılıqla göndərilən bildirişlər burada görünəcək.")
                    else -> InfoCard("Hələ cihaz qoşulmayıb", "Növbəti mərhələdə Child cihazını təhlükəsiz qoşmaq üçün birdəfəlik kod əlavə ediləcək.")
                }
            }
            item { Text("Məxfilik əsasdır. Paylaşım seçimləri Child cihazında görünür və dayandırıla bilər.", color = Color.Gray, fontSize = 12.sp) }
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
