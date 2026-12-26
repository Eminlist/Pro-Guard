package com.proguard.admin
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import java.security.SecureRandom
import java.util.Date

private val Ink = Color(0xFF071019)
private val Panel = Color(0xFF102330)
private val Cyan = Color(0xFF35D5E5)
private val Muted = Color(0xFF9DB0BC)

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent {
  MaterialTheme(colorScheme = darkColorScheme(primary=Cyan, background=Ink, surface=Panel)) {
   var user by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser) }
   if (user == null) AuthScreen { user = FirebaseAuth.getInstance().currentUser }
   else Dashboard(user!!.uid, user!!.email.orEmpty()) { FirebaseAuth.getInstance().signOut(); user=null }
  }
 } }
}

@Composable private fun AuthScreen(done:()->Unit) {
 val auth= remember { FirebaseAuth.getInstance() }; val ctx= LocalContext.current
 val client= remember { GoogleSignIn.getClient(ctx, GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestIdToken(ctx.getString(R.string.default_web_client_id)).requestEmail().build()) }
 var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }; var create by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; var msg by remember { mutableStateOf("") }
 val mainHandler = remember { Handler(Looper.getMainLooper()) }
 var timedOut by remember { mutableStateOf(false) }
 fun startTimeout() {
  timedOut = false
  mainHandler.removeCallbacksAndMessages(null)
  mainHandler.postDelayed({ if (busy) { timedOut = true; busy = false; msg = "Firebase 25 saniyə ərzində cavab vermədi. Firebase Console-da Authentication və layihə bağlantısını yoxla; yenidən cəhd edə bilərsən." } }, 25000)
 }
 fun finishAuth(success: Boolean, error: String?) {
  mainHandler.removeCallbacksAndMessages(null)
  busy = false
  if (success) done() else msg = error ?: "Əməliyyat tamamlanmadı. Bir daha yoxla."
 }
 val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if(r.resultCode==Activity.RESULT_OK) try {
  val a=GoogleSignIn.getSignedInAccountFromIntent(r.data).getResult(com.google.android.gms.common.api.ApiException::class.java); busy=true; startTimeout()
  auth.signInWithCredential(GoogleAuthProvider.getCredential(a.idToken,null)).addOnCompleteListener { finishAuth(it.isSuccessful,it.exception?.localizedMessage ?: "Google girişi alınmadı.") }
 } catch(e:Exception){mainHandler.removeCallbacksAndMessages(null);busy=false;msg=e.localizedMessage ?: "Google girişi alınmadı."} }
 Surface(Modifier.fillMaxSize(),color=Ink) { Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
  Brand(); Text("VALİDEYN HESABI",color=Muted,fontSize=11.sp,letterSpacing=2.sp); Spacer(Modifier.height(24.dp))
  OutlinedTextField(email,{email=it},label={Text("E-poçt")},singleLine=true,modifier=Modifier.fillMaxWidth())
  OutlinedTextField(pass,{pass=it},label={Text("Şifrə")},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
  Button(enabled=!busy,onClick={ if(email.isBlank()||pass.length<6) msg="E-poçt və ən azı 6 simvolluq şifrə daxil et." else {busy=true; msg="Firebase ilə əlaqə yaradılır..."; startTimeout(); val t=if(create) auth.createUserWithEmailAndPassword(email.trim(),pass) else auth.signInWithEmailAndPassword(email.trim(),pass); t.addOnCompleteListener { finishAuth(it.isSuccessful,it.exception?.localizedMessage ?: if(create) "Hesab yaratmaq alınmadı." else "Giriş alınmadı.") } } },modifier=Modifier.fillMaxWidth()){Text(if(create)"Hesab yarat" else "Daxil ol")}
  OutlinedButton(enabled=!busy,onClick={launcher.launch(client.signInIntent)},modifier=Modifier.fillMaxWidth()){Text("Google ilə daxil ol")}
  TextButton(onClick={create=!create}){Text(if(create)"Daxil ol" else "Yeni hesab yarat")}
  if(msg.isNotBlank()) Text(msg,color=Color(0xFFFF9B8F))
 } }
}

@Composable private fun Brand() {
 Box(Modifier.size(54.dp).background(Brush.linearGradient(listOf(Cyan,Color(0xFF087E9A))),RoundedCornerShape(17.dp)),contentAlignment=Alignment.Center){Text("PG",color=Ink,fontSize=22.sp,fontWeight=FontWeight.Black)}
 Text("PRO GUARD",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Black,letterSpacing=2.sp)
}
private data class Device(val id:String,val name:String,val model:String,val location:Boolean,val media:Boolean)

@Composable private fun Dashboard(uid:String,email:String,signOut:()->Unit) {
 val db= remember { FirebaseFirestore.getInstance() }; val devices= remember { mutableStateListOf<Device>() }
 var code by remember { mutableStateOf("") }; var msg by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
 DisposableEffect(uid) {
  val reg=db.collection("devices").whereEqualTo("ownerUid",uid).addSnapshotListener { snap,err ->
   if(err!=null) msg=err.localizedMessage ?: "Cihazlar oxunmadı." else { devices.clear(); snap?.documents?.forEach { d -> devices.add(Device(d.id,d.getString("deviceName") ?: "Child cihazı",d.getString("model") ?: "Android",d.getBoolean("sharingLocation") ?: false,d.getBoolean("sharingMedia") ?: false)) } }
  }; onDispose { reg.remove() }
 }
 Surface(Modifier.fillMaxSize(),color=Ink) { LazyColumn(contentPadding=PaddingValues(18.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
  item { Row(verticalAlignment=Alignment.CenterVertically){Brand();Spacer(Modifier.weight(1f));TextButton(onClick=signOut){Text("Çıxış")}};Text(email,color=Muted,fontSize=12.sp) }
  item { Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(20.dp)){Column(Modifier.padding(18.dp)){Text("AİLƏ TƏHLÜKƏSİZLİYİ",color=Cyan,fontSize=11.sp,fontWeight=FontWeight.Bold);Text("Cihazlarını bir paneldən idarə et",color=Color.White,fontSize=21.sp,fontWeight=FontWeight.Bold);Text("Child tətbiqində birdəfəlik kodla qoşul.",color=Muted,fontSize=13.sp)}} }
  item { Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(20.dp)){Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
   Text("BİRDƏFƏLİK QOŞULMA KODU",color=Cyan,fontWeight=FontWeight.Bold,fontSize=11.sp)
   Text("Kod 10 dəqiqə ərzində bir dəfə istifadə oluna bilər.",color=Muted,fontSize=12.sp)
   Button(enabled=!busy,onClick={busy=true;msg="";code="";val alphabet="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";val rnd=SecureRandom();val c=(1..8).map{alphabet[rnd.nextInt(alphabet.length)]}.joinToString("");db.collection("pairingCodes").document(c).set(mapOf("ownerUid" to uid,"createdAt" to Timestamp.now(),"expiresAt" to Timestamp(Date(System.currentTimeMillis()+600000)),"used" to false)).addOnSuccessListener{code=c;busy=false;msg="Kod yaradıldı."}.addOnFailureListener{msg=it.localizedMessage ?: "Firestore qaydalarını yoxla.";busy=false}},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Yaradılır..." else "Qoşulma kodu yarat")}
   if(code.isNotBlank()) Text(code,color=Color.White,fontSize=30.sp,fontWeight=FontWeight.Black,letterSpacing=5.sp)
   if(msg.isNotBlank()) Text(msg,color=Muted,fontSize=12.sp)
  }} }
  item { Text("QOŞULMUŞ CİHAZLAR  •  ${devices.size}",color=Cyan,fontWeight=FontWeight.Bold,fontSize=12.sp) }
  if(devices.isEmpty()) item { Card(colors=CardDefaults.cardColors(containerColor=Panel)){Text("Hələ cihaz qoşulmayıb. Yaratdığın kodu Child APK-da daxil et.",Modifier.padding(18.dp),color=Muted)} }
  items(devices,key={it.id}) { d -> Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(18.dp)){Column(Modifier.fillMaxWidth().padding(16.dp)){Text(d.name,color=Color.White,fontWeight=FontWeight.Bold,fontSize=17.sp);Text(d.model,color=Muted,fontSize=12.sp);Text("Konum: ${if(d.location)"Açıq" else "Bağlı"}  •  Media: ${if(d.media)"Açıq" else "Bağlı"}",color=Muted,fontSize=12.sp)}} }
  item { Text("Konum, ekran vaxtı və bildirişlərin toplanması hələ aktiv deyil. Child cihazında icazələr və açıq paylaşım tələb olunur.",color=Muted,fontSize=11.sp) }
 } }
}
