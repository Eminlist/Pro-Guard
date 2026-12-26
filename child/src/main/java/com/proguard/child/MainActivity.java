package com.proguard.child;

import android.Manifest;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity {
    private static final int INK = Color.parseColor("#071019");
    private static final int PANEL = Color.parseColor("#102330");
    private static final int CYAN = Color.parseColor("#35D5E5");
    private static final int MUTED = Color.parseColor("#9DB0BC");

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private GoogleSignInClient googleClient;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            FirebaseUser u = auth.getCurrentUser();
            if (u != null && linked) {
                BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
                int level = bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                Map<String, Object> m = new HashMap<>();
                m.put("lastSeen", Timestamp.now());
                m.put("online", true);
                m.put("battery", level);
                db.collection("devices").document(u.getUid()).update(m);
            }
            handler.postDelayed(this, 60000);
        }
    };

    private LinearLayout root;
    private TextView statusText;
    private EditText codeInput;
    private Switch locSwitch;
    private Button startBtn;
    private boolean linked = false;
    private boolean sharingLocation = false;

    private ActivityResultLauncher<Intent> googleLauncher;
    private ActivityResultLauncher<String[]> permLauncher;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        googleClient = GoogleSignIn.getClient(this,
                new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestEmail().build());
        googleLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                try {
                    GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(Exception.class);
                    if (acc != null && acc.getIdToken() != null) {
                        AuthCredential cred = GoogleAuthProvider.getCredential(acc.getIdToken(), null);
                        auth.signInWithCredential(cred).addOnCompleteListener(t -> {
                            if (t.isSuccessful()) showPanel();
                            else toast("Google girişi alınmadı: " + msgOf(t.getException()));
                        });
                    }
                } catch (Exception e) {
                    toast("Google girişi alınmadı: " + e.getMessage());
                }
            }
        });
        permLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), grants -> {
            Boolean fine = grants.get(Manifest.permission.ACCESS_FINE_LOCATION);
            Boolean coarse = grants.get(Manifest.permission.ACCESS_COARSE_LOCATION);
            if ((fine != null && fine) || (coarse != null && coarse)) {
                requestBackgroundLocation();
            } else {
                toast("Məkan icazəsi verilmədi.");
            }
        });
        if (auth.getCurrentUser() != null) showPanel();
        else showAuth();
    }

    private String msgOf(Exception e) { return e == null ? "naməlum xəta" : String.valueOf(e.getLocalizedMessage()); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private TextView tv(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(t.getTypeface(), bold ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        return t;
    }

    private EditText et(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(Color.WHITE);
        e.setSingleLine(true);
        if (password) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private Button btn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(INK);
        b.setBackgroundColor(CYAN);
        return b;
    }

    private Button btnOutline(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(CYAN);
        return b;
    }

    private void setContent(LinearLayout layout) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(INK);
        layout.setPadding(48, 48, 48, 48);
        layout.setOrientation(LinearLayout.VERTICAL);
        sv.addView(layout);
        setContentView(sv);
    }

    private void showAuth() {
        root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(tv("PRO GUARD", 26, Color.WHITE, true));
        root.addView(tv("CHILD DEVICE", 12, CYAN, true));
        root.addView(tv("", 10, MUTED, false));
        EditText email = et("E-poçt", false);
        EditText pass = et("Şifrə", true);
        root.addView(email);
        root.addView(pass);
        Button login = btn("Daxil ol");
        Button create = btnOutline("Yeni hesab yarat");
        Button google = btnOutline("Google ilə daxil ol");
        login.setOnClickListener(v -> {
            String em = email.getText().toString().trim();
            String pw = pass.getText().toString();
            if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
            auth.signInWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
                if (t.isSuccessful()) showPanel();
                else toast("Giriş alınmadı: " + msgOf(t.getException()));
            });
        });
        create.setOnClickListener(v -> {
            String em = email.getText().toString().trim();
            String pw = pass.getText().toString();
            if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
            auth.createUserWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
                if (t.isSuccessful()) showPanel();
                else toast("Hesab yaradılmadı: " + msgOf(t.getException()));
            });
        });
        google.setOnClickListener(v -> googleLauncher.launch(googleClient.getSignInIntent()));
        root.addView(login);
        root.addView(create);
        root.addView(google);
        setContent(root);
    }

    private void showPanel() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) { showAuth(); return; }
        String uid = user.getUid();
        root = new LinearLayout(this);
        root.addView(tv("PRO GUARD CHILD", 22, Color.WHITE, true));
        root.addView(tv(user.getEmail() == null ? "" : user.getEmail(), 12, MUTED, false));
        statusText = tv("Yüklənir...", 13, MUTED, false);
        root.addView(statusText);

        codeInput = et("Qoşulma kodu (8 simvol)", false);
        codeInput.setAllCaps(true);
        Button pairBtn = btn("Valideynə qoşul");
        pairBtn.setOnClickListener(v -> {
            String code = codeInput.getText().toString().trim().toUpperCase();
            if (code.length() != 8) { toast("8 simvolluq kod daxil et."); return; }
            pair(code);
        });

        locSwitch = new Switch(this);
        locSwitch.setText("Məkan paylaşımı");
        locSwitch.setTextColor(Color.WHITE);
        locSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            sharingLocation = isChecked;
            Map<String, Object> m = new HashMap<>();
            m.put("sharingLocation", isChecked);
            m.put("lastSeen", Timestamp.now());
            db.collection("devices").document(uid).update(m)
                    .addOnFailureListener(e -> toast("Yadda saxlanmadı: " + msgOf(e)));
            if (!isChecked) {
                stopService(new Intent(this, LocationService.class));
                toast("Məkan paylaşımı söndürüldü.");
            }
        });

        startBtn = btn("Məkan paylaşımını başlat");
        startBtn.setOnClickListener(v -> ensureLocationPermission());

        Button stopBtn = btnOutline("Məkan paylaşımını dayandır");
        stopBtn.setOnClickListener(v -> {
            stopService(new Intent(this, LocationService.class));
            toast("Məkan paylaşımı dayandırıldı.");
        });

        Button sosBtn = btn("🆘  SOS — TƏCİLİ YARDIM");
        sosBtn.setBackgroundColor(Color.parseColor("#D92D20"));
        sosBtn.setTextColor(Color.WHITE);
        sosBtn.setOnClickListener(v -> {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            int level = bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            Map<String, Object> a = new HashMap<>();
            a.put("type", "sos");
            a.put("battery", level);
            a.put("ts", Timestamp.now());
            db.collection("devices").document(uid).collection("alerts").add(a)
                    .addOnSuccessListener(r -> toast("SOS valideynə göndərildi!"))
                    .addOnFailureListener(e -> toast("SOS göndərilə bilmədi: " + msgOf(e)));
        });

        Button usageBtn = btnOutline("İstifadə statistikası icazəsi");
        usageBtn.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
            catch (Exception e) { toast("Ayarlar açıla bilmədi."); }
        });

        Button adminBtn = btnOutline("Silinmədən qoruma (Cihaz Admini)");
        adminBtn.setOnClickListener(v -> {
            ComponentName cn = new ComponentName(this, ProGuardAdminReceiver.class);
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            if (dpm != null && dpm.isAdminActive(cn)) {
                toast("Qoruma artıq aktivdir.");
            } else {
                Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn);
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "ProGuard Child-ın asanlıqla silinməsinin qarşısını alır.");
                try { startActivity(i); } catch (Exception e) { toast("Cihaz admini açıla bilmədi."); }
            }
        });

        Button locSettingsBtn = btnOutline("Məkan icazə ayarları");
        locSettingsBtn.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { toast("Ayarlar açıla bilmədi."); }
        });

        Button logout = btnOutline("Çıxış");
        logout.setOnClickListener(v -> {
            stopService(new Intent(this, LocationService.class));
            handler.removeCallbacks(heartbeat);
            auth.signOut();
            googleClient.signOut();
            showAuth();
        });

        root.addView(codeInput);
        root.addView(pairBtn);
        root.addView(tv("MƏLUMAT PAYLAŞIMI", 12, CYAN, true));
        root.addView(locSwitch);
        root.addView(startBtn);
        root.addView(stopBtn);
        root.addView(tv("Statistika üçün: 'İstifadə statistikası icazəsi' düyməsini bas, siyahıda ProGuard Child-ı tap və icazəni ver.", 11, MUTED, false));
        root.addView(sosBtn);
        root.addView(usageBtn);
        root.addView(adminBtn);
        root.addView(locSettingsBtn);
        root.addView(tv("Məxfilik: məkan xidməti görünən bildirişlə işləyir, paylaşımı istənilən vaxt söndürə bilərsən. Gizli kamera/mikrofon yoxdur.", 11, MUTED, false));
        root.addView(logout);
        setContent(root);

        db.collection("devices").document(uid).addSnapshotListener((snap, err) -> {
            if (err != null || snap == null) return;
            if (snap.exists()) {
                linked = true;
                Boolean loc = snap.getBoolean("sharingLocation");
                sharingLocation = loc != null && loc;
                locSwitch.setChecked(sharingLocation);
                locSwitch.setEnabled(true);
                codeInput.setVisibility(View.GONE);
                pairBtn.setVisibility(View.GONE);
                statusText.setText("Valideyn hesabına qoşulub ✓");
            } else {
                linked = false;
                locSwitch.setEnabled(false);
                statusText.setText("Valideyn cihazına qoşulmaq üçün 8 simvolluq kodu daxil et.");
            }
        });
        handler.removeCallbacks(heartbeat);
        handler.post(heartbeat);
    }

    private void pair(String code) {
        String uid = auth.getCurrentUser().getUid();
        com.google.firebase.firestore.DocumentReference cr = db.collection("pairingCodes").document(code);
        com.google.firebase.firestore.DocumentReference dr = db.collection("devices").document(uid);
        db.runTransaction(tx -> {
            com.google.firebase.firestore.DocumentSnapshot p = tx.get(cr);
            Date exp = p.getTimestamp("expiresAt") == null ? null : p.getTimestamp("expiresAt").toDate();
            String owner = p.getString("ownerUid");
            if (!p.exists() || Boolean.TRUE.equals(p.getBoolean("used")) || owner == null || owner.isEmpty()
                    || exp == null || exp.before(new Date())) {
                throw new IllegalStateException("Kod yanlışdır, istifadə olunub və ya vaxtı bitib.");
            }
            Map<String, Object> upd = new HashMap<>();
            upd.put("used", true);
            upd.put("childUid", uid);
            tx.update(cr, upd);
            Map<String, Object> dev = new HashMap<>();
            dev.put("ownerUid", owner);
            dev.put("childUid", uid);
            dev.put("deviceName", Build.MANUFACTURER + " " + Build.MODEL);
            dev.put("model", Build.MODEL);
            dev.put("connectedAt", Timestamp.now());
            dev.put("lastSeen", Timestamp.now());
            dev.put("online", true);
            dev.put("sharingLocation", false);
            dev.put("sharingMedia", false);
            dev.put("pairingCode", code);
            tx.set(dr, dev);
            return null;
        }).addOnSuccessListener(r -> toast("Cihaz uğurla qoşuldu."))
          .addOnFailureListener(e -> toast("Qoşulma alınmadı: " + msgOf(e)));
    }

    private void ensureLocationPermission() {
        boolean fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (fine || coarse) {
            requestBackgroundLocation();
        } else {
            permLauncher.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION});
        }
    }

    private void requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= 29
                && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 77);
        }
        startLocationService();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 77) startLocationService();
    }

    private void startLocationService() {
        if (!sharingLocation) {
            toast("Əvvəlcə 'Məkan paylaşımı' seçimini aç.");
            return;
        }
        ContextCompat.startForegroundService(this, new Intent(this, LocationService.class));
        toast("Məkan paylaşımı başladıldı; daimi Android bildirişi görünəcək.");
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
