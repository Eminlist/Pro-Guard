package com.proguard.child

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                if (user == null) ChildAuthScreen(onSignedIn = { user = FirebaseAuth.getInstance().currentUser })
                else ChildHome(email = user?.email.orEmpty(), onSignOut = {
                    FirebaseAuth.getInstance().signOut()
                    user = null
                })
            }
        }
    }
}

@Composable
private fun ChildAuthScreen(onSignedIn: () -> Unit) {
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
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("PRO GUARD™", color = Cyan, fontWeight = FontWeight.Black, fontSize = 27.sp, letterSpacing = 2.sp)
            Text("CHILD DEVICE", color = Color.LightGray, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(28.dp))
            OutlinedTextField(email, { email = it }, label = { Text("E-poçt") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(password, { password = it }, label = { Text("Şifrə") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                if (email.isBlank() || password.length < 6) message = "E-poçtu daxil et və ən azı 6 simvolluq şifrə seç."
                else {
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
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Gözləyin..." else if (register) "Hesab yarat" else "Daxil ol")
            }
            OutlinedButton(
                onClick = { googleLauncher.launch(googleClient.signInIntent) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Google ilə daxil ol") }
            TextButton(onClick = { register = !register; message = "" }) {
                Text(if (register) "Artıq hesabın var? Daxil ol" else "Yeni hesab yarat")
            }
            if (message.isNotBlank()) Text(message, color = Color(0xFFFF9B8F), fontSize = 13.sp)
            Text("Bu cihazda paylaşım yalnız istifadəçinin seçdiyi icazələrlə aktiv olacaq.", color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ChildHome(email: String, onSignOut: () -> Unit) {
    var location by remember { mutableStateOf(false) }
    var media by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(Cyan, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) { Text("PG", color = Ink, fontWeight = FontWeight.Black, fontSize = 20.sp) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text("PRO GUARD™", fontWeight = FontWeight.Black, fontSize = 20.sp); Text("CHILD DEVICE", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp) }
                TextButton(onClick = onSignOut) { Text("Çıxış") }
            }
            Text(email, color = Color.Gray, fontSize = 12.sp)
            Text("Məlumat paylaşımı", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("Valideyn paneli ilə hansı məlumatları paylaşacağını özün seç.", color = Color.LightGray)
            ConsentRow("Konum paylaşımı", "Yalnız aktiv etdikdə və Android icazəsi verdikdə konum paylaşılır.", location) { location = it }
            ConsentRow("Şəkil və media", "Yalnız özün seçdiyin fayllar paylaşılır.", media) { media = it }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Kamera və mikrofon", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Gizli aktivləşdirmə yoxdur. Kamera və mikrofon yalnız bu cihazda görünən, istifadəçinin təsdiqlədiyi sessiyada işləyə bilər.", color = Color.LightGray)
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
