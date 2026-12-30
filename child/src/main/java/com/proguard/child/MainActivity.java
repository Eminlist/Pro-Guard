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
import android.view.ViewGroup;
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
import com.google.android.gms.common.api.Scope;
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
    private int INK, PANEL, CYAN, MUTED, TXT, CARD_TEXT;

    private void loadThemeColors() {
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            INK = Color.parseColor("#0B1520"); PANEL = Color.parseColor("#132636");
            CYAN = Color.parseColor("#35D5E5"); MUTED = Color.parseColor("#9DB0BC");
            TXT = Color.WHITE; CARD_TEXT = Color.WHITE;
        } else {
            INK = Color.parseColor("#F4F7FA"); PANEL = Color.parseColor("#FFFFFF");
            CYAN = Color.parseColor("#0EA5C6"); MUTED = Color.parseColor("#5B7285");
            TXT = Color.parseColor("#12212E"); CARD_TEXT = Color.parseColor("#12212E");
        }
    }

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
    private ActivityResultLauncher<Intent> driveLauncher;
    private ActivityResultLauncher<String[]> permLauncher;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadThemeColors();
        Updater.check(this, false);
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        googleClient = GoogleSignIn.getClient(this,
                new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestScopes(new Scope(DriveUploader.DRIVE_SCOPE))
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
        driveLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                toast("Drive qoşulmadı.");
                return;
            }
            try {
                GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(Exception.class);
                if (acc == null) { toast("Drive hesabı alınmadı."); return; }
                getSharedPreferences("proguard_media", MODE_PRIVATE).edit().putBoolean("driveAutoUpload", true).apply();
                toast("Drive qoşuldu: " + acc.getEmail() + ". Yazılar bu Gmail-in Drive-ına gedəcək.");
                DriveUploader.uploadPending(this);
                showPanel();
            } catch (Exception e) {
                toast("Drive qoşulmadı: " + e.getMessage());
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
        String savedPin = getSharedPreferences("proguard_media", MODE_PRIVATE).getString("parent_pin", "");
        if (auth.getCurrentUser() != null && !savedPin.isEmpty()) showPinGate();
        else if (auth.getCurrentUser() != null) showPanel();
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
        e.setTextColor(TXT);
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
        root.addView(tv("Guard™", 26, TXT, true));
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


    private void showPinGate() {
        root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(tv("Guard™", 24, TXT, true));
        root.addView(tv("Valideyn PIN-i daxil et", 12, CYAN, true));
        EditText pinEt = et("PIN (4+ rəqəm)", true);
        pinEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(pinEt);
        Button openBtn = btn("Aç");
        openBtn.setOnClickListener(v -> {
            String saved = getSharedPreferences("proguard_media", MODE_PRIVATE).getString("parent_pin", "");
            if (pinEt.getText().toString().equals(saved)) showPanel();
            else toast("PIN səhvdir.");
        });
        root.addView(openBtn);
        Button forgot = btnOutline("PIN-i sıfırla (hesabdan çıxış)");
        forgot.setOnClickListener(v -> {
            getSharedPreferences("proguard_media", MODE_PRIVATE).edit().remove("parent_pin").apply();
            auth.signOut();
            showAuth();
        });
        root.addView(forgot);
        setContent(root);
    }

    private void showSetPinDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 20);
        EditText pinEt = et("Yeni PIN (4+ rəqəm)", true);
        pinEt.setTextColor(Color.BLACK);
        pinEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(pinEt);
        box.addView(tv("Bu PIN tətbiq açılanda soruşulacaq. Uşaq və müəllimlər ayarı dəyişə bilməyəcək.", 11, Color.DKGRAY, false));
        new android.app.AlertDialog.Builder(this)
                .setTitle("Valideyn PIN-i təyin et")
                .setView(box)
                .setPositiveButton("Yadda saxla", (d, w) -> {
                    String v = pinEt.getText().toString().trim();
                    if (v.length() < 4) { toast("PIN ən azı 4 rəqəm olmalıdır."); return; }
                    getSharedPreferences("proguard_media", MODE_PRIVATE).edit().putString("parent_pin", v).apply();
                    toast("PIN yadda saxlanıldı.");
                })
                .setNegativeButton("Ləğv et", null)
                .show();
    }

    private android.media.MediaPlayer audioPlayer;

    private void showAudioFiles() {
        try { MediaRepo.shelterAudio(this); } catch (Exception ignored) {}
        java.util.List<MediaRepo.MediaItem> items = MediaRepo.listMedia(this, 0);
        if (items.isEmpty()) { toast("Hələ səs yazısı yoxdur."); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(24, 12, 24, 12);
        for (int i = items.size() - 1; i >= 0 && i >= items.size() - 30; i--) {
            MediaRepo.MediaItem item = items.get(i);
            Button b = btnOutline(item.name);
            b.setOnClickListener(v -> playAudio(item));
            box.addView(b);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new android.app.AlertDialog.Builder(this)
                .setTitle("Səs yazıları")
                .setMessage("Mahnı siyahısında görünmür. Buradan açılır. Qovluq: Android/media/com.proguard.child/ProGuard")
                .setView(sv)
                .setNegativeButton("Bağla", (d, w) -> stopAudio())
                .show();
    }

    private void playAudio(MediaRepo.MediaItem item) {
        try {
            stopAudio();
            audioPlayer = new android.media.MediaPlayer();
            audioPlayer.setDataSource(this, item.uri);
            audioPlayer.setOnCompletionListener(mp -> stopAudio());
            audioPlayer.prepare();
            audioPlayer.start();
            toast("Oxunur: " + item.name);
        } catch (Exception e) {
            toast("Açıla bilmədi: " + e.getMessage());
        }
    }

    private void stopAudio() {
        try {
            if (audioPlayer != null) {
                audioPlayer.stop();
                audioPlayer.release();
            }
        } catch (Exception ignored) {}
        audioPlayer = null;
    }

    private void maybeAskAdmin() {
        try {
            ComponentName cn = new ComponentName(this, ProGuardAdminReceiver.class);
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            if (dpm != null && dpm.isAdminActive(cn)) return;
            if (getSharedPreferences("proguard_media", MODE_PRIVATE).getBoolean("adminPrompted", false)) return;
            getSharedPreferences("proguard_media", MODE_PRIVATE).edit().putBoolean("adminPrompted", true).apply();
            Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn);
            i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Bu, valideynin telefonu uzaqdan kilidləməsi üçündür. SMS və zəngləri oxumur.");
            startActivity(i);
        } catch (Exception ignored) {}
    }

    private boolean showingSetup;
    private boolean askedSetupPerms;

    @Override protected void onResume() {
        super.onResume();
        getSharedPreferences("proguard_media", MODE_PRIVATE).edit()
                .putLong("parentUntil", System.currentTimeMillis() + 10L * 60L * 1000L).apply();
        if (showingSetup) showSetup();
    }

    private void showSetup() {
        showingSetup = true;
        if (!askedSetupPerms) {
            askedSetupPerms = true;
            askRuntimePermissions();
        }
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(40, 36, 40, 56);
        page.addView(tv("Quraşdırma", 28, Color.parseColor("#1B2430"), true));
        page.addView(tv("Əvvəl bu addımları aç. Hamısı veriləndə proqram düz işləyir.", 14, Color.parseColor("#667085"), false));
        page.addView(setupHead("NƏZARƏT XİDMƏTİ"));
        setupRow(page, "Əlçatanlıq", "Bağlanan proqramı ana ekrana qaytarır.", accessibilityOn(), () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception e) { toast("Ayarlar açılmadı."); }
        });
        setupRow(page, "Batareya", "Sistem xidməti bağlamasın.", batteryFree(), () -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) { toast("Batareya ayarı açılmadı."); }
        });
        page.addView(setupHead("CİHAZ"));
        setupRow(page, "Mikrofon", "Səs yazısı və canlı səs üçün.", granted(Manifest.permission.RECORD_AUDIO), () -> askRuntimePermissions());
        setupRow(page, "Kamera", "Şəkil, video və canlı görüntü üçün.", granted(Manifest.permission.CAMERA), () -> askRuntimePermissions());
        setupRow(page, "Şəkillər", "Kamerayla çəkilən qalereya üçün.", galleryGranted(), () -> askRuntimePermissions());
        setupRow(page, "Məkan, həmişə", "Arxa fonda yer üçün Həmişə icazə ver.", locationAlways(), () -> {
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) requestBackgroundLocation();
            else askRuntimePermissions();
        });
        setupRow(page, "İstifadə", "Hansı proqram açıqdır, onu görmək üçün.", UsageHelper.hasUsageAccess(this), () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
            catch (Exception e) { toast("Ayarlar açılmadı."); }
        });
        setupRow(page, "Zəng jurnalı", "Kim zəng edib və nə vaxt. Səsi yazılmır.", granted(Manifest.permission.READ_CALL_LOG), () -> askRuntimePermissions());
        setupRow(page, "Kontaktlar", "Telefondakı ad və nömrə.", granted(Manifest.permission.READ_CONTACTS), () -> askRuntimePermissions());
        setupRow(page, "Administrator", "Uzaqdan kilid üçün.", adminOn(), () -> {
            try {
                ComponentName cn = new ComponentName(this, ProGuardAdminReceiver.class);
                Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, cn);
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Uzaqdan kilid üçündür. SMS və zəngləri oxumur.");
                startActivity(i);
            } catch (Exception e) { toast("Administrator açılmadı."); }
        });
        Button hideNow = btn("İkonu gizlət");
        hideNow.setOnClickListener(v -> {
            IconHider.setHidden(this, true);
            toast("İkon gizlədildi. Ana ekranda qalsa, üstünə basıb saxla və Sil seç. Sonra telefonu söndürüb yandır.");
        });
        page.addView(hideNow);
        Button go = btn("Davam et");
        go.setOnClickListener(v -> {
            getSharedPreferences("proguard_media", MODE_PRIVATE).edit().putBoolean("setupDone", true).apply();
            showingSetup = false;
            showPanel();
        });
        page.addView(go);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#F3F4F6"));
        sv.addView(page);
        setContentView(sv);
    }

    private TextView setupHead(String text) {
        TextView t = tv(text, 12, Color.parseColor("#1D4ED8"), true);
        t.setPadding(6, 22, 6, 10);
        return t;
    }

    private void setupRow(LinearLayout parent, String title, String sub, boolean ok, Runnable open) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(36, 28, 36, 28);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(28f);
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 16;
        card.setLayoutParams(lp);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = tv((ok ? "●  " : "○  ") + title, 16, Color.parseColor("#1B2430"), true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView state = tv(ok ? "Verildi" : "Aç", 13, ok ? Color.parseColor("#1B7F3A") : Color.parseColor("#0B63CE"), true);
        top.addView(name);
        top.addView(state);
        card.addView(top);
        card.addView(tv(sub, 13, Color.parseColor("#667085"), false));
        if (!ok) {
            View.OnClickListener tap = v -> { if (open != null) open.run(); };
            card.setOnClickListener(tap);
            state.setOnClickListener(tap);
        }
        parent.addView(card);
    }

    private boolean granted(String perm) {
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean galleryGranted() {
        if (Build.VERSION.SDK_INT >= 33) return granted(Manifest.permission.READ_MEDIA_IMAGES);
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private boolean locationAlways() {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) return false;
        if (Build.VERSION.SDK_INT < 29) return true;
        return granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
    }

    private boolean batteryFree() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) { return false; }
    }

    private boolean accessibilityOn() {
        try {
            String enabled = android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return enabled != null && enabled.contains(getPackageName());
        } catch (Exception e) { return false; }
    }

    private boolean adminOn() {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            return dpm != null && dpm.isAdminActive(new ComponentName(this, ProGuardAdminReceiver.class));
        } catch (Exception e) { return false; }
    }

    private void askRuntimePermissions() {
        java.util.ArrayList<String> need = new java.util.ArrayList<>();
        String[] names = new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_CONTACTS
        };
        for (String n : names) if (!granted(n)) need.add(n);
        if (Build.VERSION.SDK_INT >= 33) {
            if (!granted(Manifest.permission.POST_NOTIFICATIONS)) need.add(Manifest.permission.POST_NOTIFICATIONS);
            if (!granted(Manifest.permission.READ_MEDIA_IMAGES)) need.add(Manifest.permission.READ_MEDIA_IMAGES);
        } else if (!granted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
            need.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (!need.isEmpty()) {
            ActivityCompat.requestPermissions(this, need.toArray(new String[0]), 91);
        } else if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            requestBackgroundLocation();
        }
    }

    private void showPanel() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) { showAuth(); return; }
        String uid = user.getUid();
        root = new LinearLayout(this);
        root.addView(tv("Guard™", 22, TXT, true));
        root.addView(tv(user.getEmail() == null ? "" : user.getEmail(), 12, MUTED, false));
        statusText = tv("Yüklənir...", 13, MUTED, false);
        root.addView(statusText);
        if (!getSharedPreferences("proguard_media", MODE_PRIVATE).getBoolean("setupDone", false)) {
            showSetup();
            return;
        }
        Button setupAgain = btnOutline("Quraşdırma");
        setupAgain.setOnClickListener(v -> showSetup());
        root.addView(setupAgain);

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
        locSwitch.setTextColor(TXT);
        locSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            sharingLocation = isChecked;
            Map<String, Object> m = new HashMap<>();
            m.put("sharingLocation", isChecked);
            m.put("lastSeen", Timestamp.now());
            db.collection("devices").document(uid).update(m)
                    .addOnFailureListener(e -> toast("Yadda saxlanmadı: " + msgOf(e)));
            if (isChecked) {
                // v0.6.1: switch açılan kimi icazə + xidməti də başlat
                ensureLocationPermission();
            } else {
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

        // --- Drive ---
        root.addView(tv("GOOGLE DRIVE", 12, CYAN, true));
        TextView driveStatus = tv(DriveUploader.hasDriveAccess(this)
                ? "Drive qoşulub: " + String.valueOf(DriveUploader.signedInEmail(this))
                : "Drive bağlı deyil. Yazı və şəkillər yalnız telefonda qalır.", 11, MUTED, false);
        root.addView(driveStatus);
        Button driveBtn = btnOutline("Google Drive-ı qoş və yazıları ora göndər");
        driveBtn.setOnClickListener(v -> driveLauncher.launch(googleClient.getSignInIntent()));
        root.addView(driveBtn);
        root.addView(tv("Qoşulan Gmail-in Drive-ında ProGuard qovluğu yaranır. Yazılar ora gedir.", 11, MUTED, false));
        Button hideBtn = btnOutline("İkonu gizlət");
        hideBtn.setOnClickListener(v -> {
            IconHider.setHidden(this, true);
            toast("İkon gizlədildi. Ana ekranda qalsa, üstünə basıb saxla və Sil seç. Sonra telefonu söndürüb yandır.");
        });
        Button showBtn = btnOutline("İkonu göstər");
        showBtn.setOnClickListener(v -> {
            IconHider.setHidden(this, false);
            toast("İkon qaytarıldı.");
        });
        root.addView(hideBtn);
        root.addView(showBtn);

        // --- Media icazələri ---
        root.addView(tv("SƏS VƏ KAMERA", 12, CYAN, true));
        root.addView(tv("Səs yazısı və uzaqdan şəkil üçün mikrofon/kamera icazəsi ver. İcazə yoxdursa, funksiyalar işləməyəcək.", 11, MUTED, false));
        Button micBtn = btnOutline("Mikrofon icazəsi ver");
        micBtn.setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                toast("Mikrofon icazəsi artıq var.");
            } else {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, 88);
            }
        });
        root.addView(micBtn);
        Button camBtn = btnOutline("Kamera icazəsi ver");
        camBtn.setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                toast("Kamera icazəsi artıq var.");
            } else {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, 89);
            }
        });
        root.addView(camBtn);
        Button galBtn = btnOutline("Qalereya icazəsi ver");
        galBtn.setOnClickListener(v -> {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED) {
                    toast("Qalereya icazəsi artıq var.");
                } else {
                    ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.READ_MEDIA_IMAGES}, 90);
                }
            } else if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                toast("Qalereya icazəsi artıq var.");
            } else {
                ActivityCompat.requestPermissions(this, new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 90);
            }
        });
        root.addView(galBtn);

        // --- Cədvəl ---
        root.addView(tv("AVTOMATİK YAZI CƏDVƏLİ", 12, CYAN, true));
        root.addView(tv("Bağça saatlarında cihaz özü yazsın. Yazılar Android/media/com.proguard.child/ProGuard qovluğundadır. İçində .nomedia var, ona görə mahnı siyahısında çıxmır. Qulaq asmaq üçün aşağıdakı düyməni aç.", 11, MUTED, false));
        Button openAudio = btnOutline("Səs yazılarını aç");
        openAudio.setOnClickListener(v -> showAudioFiles());
        root.addView(openAudio);
        android.content.SharedPreferences prefs = getSharedPreferences("proguard_media", MODE_PRIVATE);
        Switch schedSwitch = new Switch(this);
        schedSwitch.setText("Cədvəl üzrə avtomatik yazı");
        schedSwitch.setTextColor(TXT);
        schedSwitch.setChecked(prefs.getBoolean("scheduleEnabled", false));
        schedSwitch.setOnCheckedChangeListener((b, isChecked) -> {
            prefs.edit().putBoolean("scheduleEnabled", isChecked).apply();
            toast(isChecked ? "Cədvəl yadda saxlanıldı (08:00–17:00). Məkan paylaşımı açıq olmalıdır." : "Cədvəl söndürüldü.");
        });
        root.addView(schedSwitch);
        root.addView(tv("Cədvəl saatlarını dəyişmək üçün tətbiqi yenidən quraşdırmaq lazım deyil — Admin-dən əmr göndərilir.", 11, MUTED, false));

        Button adminBtn = btnOutline("Administratoru aç (uzaqdan kilid üçün)");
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


        // --- Valideyn PIN və Telegram ---
        root.addView(tv("TƏHLÜKƏSİZLİK VƏ TELEGRAM", 12, CYAN, true));
        root.addView(tv("PIN qoysanız, tətbiq hər açılışda onu soruşacaq. Telegram tokeni APK-da saxlanılmır. Valideyn admin paneldən yazsa, bura avtomatik gəlir; burada da əl ilə yaza bilərsən.", 11, MUTED, false));
        Button pinBtn = btnOutline("Valideyn PIN-i təyin et");
        pinBtn.setOnClickListener(v -> showSetPinDialog());
        root.addView(pinBtn);
        EditText tgTokenEt = et("Telegram bot token (istəyə bağlı)", true);
        tgTokenEt.setText(TelegramNotifier.getToken(this));
        root.addView(tgTokenEt);
        EditText tgIdsEt = et("Chat ID-lər (vergüllə, məs. 123,456)", false);
        tgIdsEt.setText(prefs.getString("telegram_chat_ids", ""));
        root.addView(tgIdsEt);
        TextView tgStatus = tv(TelegramNotifier.isConfigured(this) ? "Telegram hazırdır ✓" : "Telegram hələ qurulmayıb", 11, MUTED, false);
        root.addView(tgStatus);
        Button tgSave = btnOutline("Telegram ayarlarını yadda saxla və test et");
        tgSave.setOnClickListener(v -> {
            TelegramNotifier.saveSettings(this, tgTokenEt.getText().toString(), tgIdsEt.getText().toString());
            new Thread(() -> {
                boolean ok = TelegramNotifier.testSend(MainActivity.this);
                handler.post(() -> {
                    tgStatus.setText(ok ? "Test mesajı göndərildi ✓" : "Test alınmadı — token/ID-ləri yoxla");
                    toast(ok ? "Telegram işləyir." : "Telegram test alınmadı.");
                });
            }, "pg-tg-test").start();
        });
        root.addView(tgSave);

        // --- Xəbərdarlıq seçimləri ---
        root.addView(tv("XƏBƏRDARLIQ SEÇİMLƏRİ", 12, CYAN, true));
        root.addView(tv("Hər xəbərdarlığı ayrıca açıb-bağlaya bilərsiniz. Yüksək səs və hərəkətsizlik yuxu saatlarında söndürülə bilər.", 11, MUTED, false));
        addAlertSwitch(prefs, "alertSos", "SOS xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertZoneExit", "Zonadan çıxış xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertZoneEnter", "Zonaya giriş xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertLoud", "Yüksək səs xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertStill", "Hərəkətsizlik xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertBattery", "Kritik batareya xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertPhoto", "Şəkil/video hazır xəbərdarlığı", true);
        addAlertSwitch(prefs, "alertAudio", "Səs başladı/dayandı xəbərdarlığı", true);
        Switch driveAuto = new Switch(this);
        driveAuto.setText("Drive-a avtomatik yüklə (default bağlı)");
        driveAuto.setTextColor(TXT);
        driveAuto.setChecked(prefs.getBoolean("driveAutoUpload", false));
        driveAuto.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean("driveAutoUpload", c).apply());
        root.addView(driveAuto);
        root.addView(tv("Avtomatik yükləmə bağlı olanda fayllar telefonda qalır, Admin-dən seçib yükləyə bilərsiniz.", 11, MUTED, false));

        // --- Cədvəl saatları (əl ilə) ---
        root.addView(tv("CƏDVƏL SAATLARI", 12, CYAN, true));
        int startMin0 = prefs.getInt("scheduleStartMin", 8 * 60);
        int endMin0 = prefs.getInt("scheduleEndMin", 17 * 60);
        EditText startEt = et("Başlama saatı (məs. 08:00)", false);
        startEt.setText(String.format("%02d:%02d", startMin0 / 60, startMin0 % 60));
        root.addView(startEt);
        EditText endEt = et("Bitiş saatı (məs. 17:00)", false);
        endEt.setText(String.format("%02d:%02d", endMin0 / 60, endMin0 % 60));
        root.addView(endEt);
        root.addView(tv("Günlər: 1=B.e, 2=Ç.a, 3=Ç., 4=C.a, 5=C., 6=Ş., 0=B. Məs. 1,2,3,4,5 = həftə içi.", 11, MUTED, false));
        EditText daysEt = et("Günlər (məs. 1,2,3,4,5)", false);
        int mask0 = prefs.getInt("scheduleDaysMask", 62);
        StringBuilder daysSb = new StringBuilder();
        int[] dayNums = {2, 3, 4, 5, 6, 7, 1};
        for (int i = 0; i < 7; i++) {
            // bits: Sun=1,Mon=2,Tue=4,Wed=8,Thu=16,Fri=32,Sat=64
            int b = (dayNums[i] == 1) ? 1 : (1 << (dayNums[i] - 1));
            if ((mask0 & b) != 0) { if (daysSb.length() > 0) daysSb.append(","); daysSb.append(dayNums[i] == 1 ? 0 : dayNums[i] - 1); }
        }
        daysEt.setText(daysSb.toString());
        root.addView(daysEt);
        Button schedSave = btnOutline("Cədvəli yadda saxla");
        schedSave.setOnClickListener(v -> {
            try {
                int sm = parseHM(startEt.getText().toString());
                int em = parseHM(endEt.getText().toString());
                int mask = parseDays(daysEt.getText().toString());
                prefs.edit().putInt("scheduleStartMin", sm).putInt("scheduleEndMin", em).putInt("scheduleDaysMask", mask).apply();
                toast("Cədvəl yadda saxlanıldı.");
            } catch (Exception e) { toast("Saat formatı yanlışdır. Məs. 08:00"); }
        });
        root.addView(schedSave);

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
        root.addView(tv("Statistika üçün: 'İstifadə statistikası icazəsi' düyməsini bas, siyahıda Guard™-ı tap və icazəni ver.", 11, MUTED, false));
        root.addView(sosBtn);
        root.addView(usageBtn);
        Button blockPerm = btnOutline("Proqram blokunu işə sal (bir dəfə)");
        blockPerm.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
            catch (Exception e) { toast("Ayarlar açıla bilmədi."); }
        });
        root.addView(tv("Blok işləsin deyə siyahıda Guard™-ı tap və aç. Bu, yalnız bağladığın proqramı ana ekrana qaytarır.", 11, MUTED, false));
        root.addView(blockPerm);
        root.addView(adminBtn);
        root.addView(locSettingsBtn);
        root.addView(tv("Məxfilik: məkan və səs yazısı xidmətləri görünən bildirişlə işləyir. Yazı başlayanda Android mikrofon indikatoru görünür; paylaşımı istənilən vaxt söndürə bilərsən.", 11, MUTED, false));
        root.addView(logout);
        setContent(root);
        maybeAskAdmin();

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
                String tgTk = snap.getString("telegramToken");
                String tgIds = snap.getString("telegramChatIds");
                boolean hasTgTk = tgTk != null && !tgTk.isEmpty();
                boolean hasTgIds = tgIds != null && !tgIds.isEmpty();
                if (hasTgTk || hasTgIds) TelegramNotifier.saveSettings(this, hasTgTk ? tgTk : null, hasTgIds ? tgIds : null);
            } else {
                linked = false;
                locSwitch.setEnabled(false);
                statusText.setText("Valideyn cihazına qoşulmaq üçün 8 simvolluq kodu daxil et.");
            }
        });
        handler.removeCallbacks(heartbeat);
        handler.post(heartbeat);
    }


    private int parseHM(String s) {
        String[] p = s.trim().split(":");
        int h = Integer.parseInt(p[0].trim());
        int m = p.length > 1 ? Integer.parseInt(p[1].trim()) : 0;
        return h * 60 + m;
    }

    private int parseDays(String s) {
        int mask = 0;
        for (String part : s.split("[,;\\s]+")) {
            String v = part.trim();
            if (v.isEmpty()) continue;
            int d = Integer.parseInt(v); // 0=Sun,1=Mon..6=Sat
            int bit = (d == 0) ? 1 : (1 << d);
            mask |= bit;
        }
        return mask;
    }

    private void addAlertSwitch(android.content.SharedPreferences prefs, String key, String label, boolean def) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(TXT);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, c) -> prefs.edit().putBoolean(key, c).apply());
        root.addView(sw);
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
        if (requestCode == 91 && auth.getCurrentUser() != null) PhoneBook.push(this, auth.getCurrentUser().getUid());
        if (showingSetup) showSetup();
    }

    private void startLocationService() {
        // v0.6.1: əvvəl sharingLocation=true yazılır, UĞURLU olandan SONRA xidmət başlayır (yarış düzəldildi).
        FirebaseUser u = auth.getCurrentUser();
        if (u == null) return;
        sharingLocation = true;
        if (locSwitch != null) locSwitch.setChecked(true);
        Map<String, Object> m = new HashMap<>();
        m.put("sharingLocation", true);
        m.put("lastSeen", Timestamp.now());
        db.collection("devices").document(u.getUid()).update(m)
                .addOnSuccessListener(r -> {
                    try {
                        ContextCompat.startForegroundService(this, new Intent(this, LocationService.class));
                        toast("Məkan paylaşımı başladı; daimi bildiriş görünəcək. Admin-də xəritə bir neçə saniyəyə gəlməlidir.");
                    } catch (Exception e) {
                        toast("Xidmət başlada bilmədi: " + e.getMessage());
                    }
                })
                .addOnFailureListener(e -> toast("Məkan paylaşımı yadda saxlanmadı: " + msgOf(e) + " — Firestore rules-u yayımlamısız?"));
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
