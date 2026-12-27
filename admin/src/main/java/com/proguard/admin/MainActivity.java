package com.proguard.admin;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private int INK, PANEL, CYAN, MUTED, TXT;

    private void loadThemeColors() {
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if (night) {
            INK = Color.parseColor("#0B1520"); PANEL = Color.parseColor("#132636");
            CYAN = Color.parseColor("#35D5E5"); MUTED = Color.parseColor("#9DB0BC"); TXT = Color.WHITE;
        } else {
            INK = Color.parseColor("#F4F7FA"); PANEL = Color.parseColor("#FFFFFF");
            CYAN = Color.parseColor("#0EA5C6"); MUTED = Color.parseColor("#5B7285"); TXT = Color.parseColor("#12212E");
        }
    }

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private GoogleSignInClient googleClient;
    private ActivityResultLauncher<Intent> googleLauncher;
    private ListenerRegistration devicesReg;
    private final Map<String, ListenerRegistration> alertsRegs = new HashMap<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private LinearLayout devicesBox;
    private TextView codeText;
    private TextView msgText;
    private String ownerUid;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadThemeColors();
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
                            if (t.isSuccessful()) showDashboard();
                            else toast("Google girişi alınmadı: " + msgOf(t.getException()));
                        });
                    }
                } catch (Exception e) {
                    toast("Google girişi alınmadı: " + e.getMessage());
                }
            }
        });
        if (auth.getCurrentUser() != null) showDashboard();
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
        layout.setPadding(40, 40, 40, 40);
        layout.setOrientation(LinearLayout.VERTICAL);
        sv.addView(layout);
        setContentView(sv);
    }

    private void showAuth() {
        root = new LinearLayout(this);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(tv("PRO GUARD", 26, TXT, true));
        root.addView(tv("VALİDEYN HESABI", 12, CYAN, true));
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
                if (t.isSuccessful()) showDashboard();
                else toast("Giriş alınmadı: " + msgOf(t.getException()));
            });
        });
        create.setOnClickListener(v -> {
            String em = email.getText().toString().trim();
            String pw = pass.getText().toString();
            if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
            auth.createUserWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
                if (t.isSuccessful()) showDashboard();
                else toast("Hesab yaradılmadı: " + msgOf(t.getException()));
            });
        });
        google.setOnClickListener(v -> googleLauncher.launch(googleClient.getSignInIntent()));
        root.addView(login);
        root.addView(create);
        root.addView(google);
        setContent(root);
    }

    private void showDashboard() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) { showAuth(); return; }
        ownerUid = user.getUid();
        root = new LinearLayout(this);
        root.addView(tv("PRO GUARD", 22, TXT, true));
        root.addView(tv(user.getEmail() == null ? "" : user.getEmail(), 12, MUTED, false));

        LinearLayout pairBox = new LinearLayout(this);
        pairBox.setOrientation(LinearLayout.VERTICAL);
        pairBox.setPadding(24, 24, 24, 24);
        pairBox.setBackgroundColor(PANEL);
        pairBox.addView(tv("BİRDƏFƏLİK QOŞULMA KODU", 12, CYAN, true));
        pairBox.addView(tv("Kod 10 dəqiqə ərzində bir dəfə istifadə oluna bilər.", 12, MUTED, false));
        codeText = tv("", 28, TXT, true);
        pairBox.addView(codeText);
        msgText = tv("", 12, MUTED, false);
        pairBox.addView(msgText);
        Button createCode = btn("Qoşulma kodu yarat");
        createCode.setOnClickListener(v -> createPairingCode());
        pairBox.addView(createCode);
        root.addView(pairBox);

        root.addView(tv("QOŞULMUŞ CİHAZLAR", 13, CYAN, true));
        devicesBox = new LinearLayout(this);
        devicesBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(devicesBox);
        root.addView(tv("Hələ cihaz qoşulmayıb. Yaratdığın kodu Child APK-da daxil et.", 12, MUTED, false));

        Button logout = btnOutline("Çıxış");
        logout.setOnClickListener(v -> {
            AppUpdater.check(this);
        if (devicesReg != null) devicesReg.remove();
            for (ListenerRegistration r : alertsRegs.values()) r.remove();
            alertsRegs.clear();
            auth.signOut();
            googleClient.signOut();
            showAuth();
        });
        root.addView(logout);
        setContent(root);

        if (devicesReg != null) devicesReg.remove();
        devicesReg = db.collection("devices").whereEqualTo("ownerUid", ownerUid)
                .addSnapshotListener((snap, err) -> {
                    if (err != null) {
                        msgText.setText("Cihazlar oxunmadı: " + msgOf(err));
                        return;
                    }
                    if (snap == null) return;
                    List<DocumentSnapshot> docs = snap.getDocuments();
                    devicesBox.removeAllViews();
                    if (docs.isEmpty()) {
                        devicesBox.addView(tv("Hələ cihaz qoşulmayıb.", 12, MUTED, false));
                    }
                    for (DocumentSnapshot d : docs) {
                        devicesBox.addView(buildDeviceCard(d));
                        listenAlerts(d.getId());
                    }
                });
    }

    private void createPairingCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
        String code = sb.toString();
        Map<String, Object> m = new HashMap<>();
        m.put("ownerUid", ownerUid);
        m.put("createdAt", Timestamp.now());
        m.put("expiresAt", new Timestamp(new Date(System.currentTimeMillis() + 600000)));
        m.put("used", false);
        db.collection("pairingCodes").document(code).set(m)
                .addOnSuccessListener(r -> {
                    codeText.setText(code);
                    msgText.setText("Kod yaradıldı. Child APK-da daxil et.");
                })
                .addOnFailureListener(e -> msgText.setText("Kod yaradılmadı: " + msgOf(e)));
    }

    private String fmtBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private String fmtTime(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(new Date(ms));
    }

    private long tsMillis(Object o) {
        if (o instanceof com.google.firebase.Timestamp) return ((com.google.firebase.Timestamp) o).toDate().getTime();
        if (o instanceof Date) return ((Date) o).getTime();
        return 0L;
    }

    private String fmtDuration(long ms) {
        long sec = ms / 1000;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        return h > 0 ? h + " saat " + m + " dəq." : m + " dəq.";
    }

    private LinearLayout buildDeviceCard(DocumentSnapshot d) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(28, 28, 28, 28);
        card.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 16, 0, 16);
        card.setLayoutParams(lp);

        String name = d.getString("deviceName");
        if (name == null) name = "Child cihazı";
        String model = d.getString("model");
        if (model == null) model = "Android";
        card.addView(tv(name, 17, TXT, true));
        card.addView(tv(model, 12, MUTED, false));

        Long batL = d.getLong("battery");
        int bat = batL == null ? -1 : batL.intValue();
        String batStr = (bat >= 0 && bat <= 100) ? bat + "%" : "—";
        long lastSeen = tsMillis(d.get("lastSeen"));
        String status;
        if (lastSeen == 0) status = "Hələ məlumat yoxdur";
        else {
            long diffMin = (System.currentTimeMillis() - lastSeen) / 60000L;
            status = diffMin < 5 ? "Onlayn" : "Son əlaqə: " + diffMin + " dəq əvvəl";
        }
        card.addView(tv("Batareya: " + batStr + "  •  " + status, 13, CYAN, false));
        Boolean locB = d.getBoolean("sharingLocation");
        card.addView(tv("Məkan paylaşımı: " + (locB != null && locB ? "İcazə verilib" : "Bağlı"), 12, MUTED, false));
        String audioStatus = d.getString("audioStatus");
        if (audioStatus != null && !audioStatus.isEmpty()) {
            card.addView(tv("Səs yazısı: " + audioStatus, 12, CYAN, false));
        }
        String lastAudio = d.getString("lastAudioFile");
        if (lastAudio != null && !lastAudio.isEmpty()) {
            card.addView(tv("Son səs faylı: " + lastAudio, 11, MUTED, false));
        }
        String lastPhoto = d.getString("lastPhotoFile");
        if (lastPhoto != null && !lastPhoto.isEmpty()) {
            card.addView(tv("Son şəkil: " + lastPhoto + " (" + fmtTime(tsMillis(d.get("lastPhotoAt"))) + ")", 11, MUTED, false));
        }
        String lastVideo = d.getString("lastVideoFile");
        if (lastVideo != null && !lastVideo.isEmpty()) {
            card.addView(tv("Son video: " + lastVideo + " (" + fmtTime(tsMillis(d.get("lastVideoAt"))) + ")", 11, MUTED, false));
        }
        String driveFolderId = d.getString("driveFolderId");
        if (driveFolderId != null && !driveFolderId.isEmpty()) {
            card.addView(tv("Drive qovluq ID: " + driveFolderId, 11, MUTED, false));
        }
        String svcStatus = d.getString("serviceStatus");
        String locErr = d.getString("locationError");
        if (svcStatus != null && !svcStatus.isEmpty()) {
            card.addView(tv("Xidmət: " + svcStatus + " (" + fmtTime(tsMillis(d.get("serviceUpdatedAt"))) + ")", 11, MUTED, false));
        }
        if (locErr != null && !locErr.isEmpty()) {
            card.addView(tv("⚠ " + locErr, 11, CYAN, false));
        }
        String network = d.getString("network");
        Boolean charging = d.getBoolean("charging");
        if (network != null && !network.isEmpty()) {
            card.addView(tv("İnternet: " + network + (charging != null && charging ? " • şarjda" : ""), 12, MUTED, false));
        }

        Double lat = d.getDouble("latitude");
        Double lng = d.getDouble("longitude");
        Double accD = d.getDouble("accuracyMeters");
        float acc = accD == null ? 0f : accD.floatValue();
        long locUpd = tsMillis(d.get("locationUpdatedAt"));

        if (lat != null && lng != null) {
            card.addView(tv(String.format(Locale.US, "Son mövqe: %.5f, %.5f • ±%d m", lat, lng, (int) acc), 12, TXT, false));
            card.addView(tv("Yenilənmə: " + fmtTime(locUpd), 11, MUTED, false));

            MapView map = new MapView(this);
            FrameLayout mapBox = new FrameLayout(this);
            mapBox.setMinimumHeight(600);
            mapBox.addView(map);
            card.addView(mapBox);

            JSONObject devJson = new JSONObject();
            try {
                devJson.put("lat", lat);
                devJson.put("lng", lng);
                devJson.put("accuracy", acc);
                Double bearing = d.getDouble("bearing");
                devJson.put("bearing", bearing == null ? -1 : bearing.doubleValue());
                JSONArray zonesArr = new JSONArray();
                Object zonesObj = d.get("zones");
                if (zonesObj instanceof List) {
                    for (Object zo : (List<?>) zonesObj) {
                        if (zo instanceof Map) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> zm = (Map<String, Object>) zo;
                            JSONObject zj = new JSONObject();
                            zj.put("id", zm.get("id"));
                            zj.put("name", zm.get("name"));
                            zj.put("lat", zm.get("lat") instanceof Number ? ((Number) zm.get("lat")).doubleValue() : 0);
                            zj.put("lng", zm.get("lng") instanceof Number ? ((Number) zm.get("lng")).doubleValue() : 0);
                            zj.put("radius_m", zm.get("radiusM") instanceof Number ? ((Number) zm.get("radiusM")).doubleValue() : 150);
                            zonesArr.put(zj);
                        }
                    }
                }
                devJson.put("zones", zonesArr);
            } catch (Exception ignored) {}
            map.setDevice(devJson, null);
            map.setOnZonePickListener((pickedLat, pickedLng) -> showZoneDialog(d.getId(), pickedLat, pickedLng));

            card.addView(tv("Xəritəni sürüşdür, + / − ilə böyüt. Yeri uzun bas = yeni zona.", 11, MUTED, false));
            LinearLayout zoomRow = new LinearLayout(this);
            Button zoomIn = btnOutline("+");
            Button zoomOut = btnOutline("−");
            Button recenter = btnOutline("Mərkəz");
            zoomIn.setOnClickListener(v -> map.zoomIn());
            zoomOut.setOnClickListener(v -> map.zoomOut());
            recenter.setOnClickListener(v -> map.recenter());
            zoomRow.addView(zoomIn);
            zoomRow.addView(zoomOut);
            zoomRow.addView(recenter);
            card.addView(zoomRow);

            LinearLayout row = new LinearLayout(this);
            Button openMap = btnOutline("Xəritədə aç");
            openMap.setOnClickListener(v -> {
                Uri uri = Uri.parse("geo:" + lat + "," + lng + "?q=" + lat + "," + lng + "(ProGuard Child)");
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            });
            Button locate = btnOutline("Məkanı yenilə");
            locate.setOnClickListener(v -> sendCommand(d.getId(), "locate", ""));
            Button ring = btnOutline("Zəng et");
            ring.setOnClickListener(v -> sendCommand(d.getId(), "ring", ""));
            row.addView(openMap);
            row.addView(locate);
            row.addView(ring);
            card.addView(row);

            // --- Səs və kamera əmrləri ---
            card.addView(tv("SƏS VƏ ŞƏKİL", 12, CYAN, true));
            card.addView(tv("Yazılar Child-da Android/media/ProGuard (1 saatlıq fayllar), şəkillər Android/media/ProGuard-da qalır və Drive-a yüklənir. Canlı video yoxdur.", 11, MUTED, false));
            LinearLayout mediaRow = new LinearLayout(this);
            Button startAudio = btnOutline("🎙 Səs yazısını başlat");
            Button stopAudio = btnOutline("⏹ Dayandır");
            startAudio.setOnClickListener(v -> sendCommand(d.getId(), "start_audio", ""));
            stopAudio.setOnClickListener(v -> sendCommand(d.getId(), "stop_audio", ""));
            mediaRow.addView(startAudio);
            mediaRow.addView(stopAudio);
            card.addView(mediaRow);
            LinearLayout photoRow = new LinearLayout(this);
            Button frontPhoto = btnOutline("🤳 Ön kamera şəkli");
            Button backPhoto = btnOutline("📷 Arxa kamera şəkli");
            frontPhoto.setOnClickListener(v -> sendCommand(d.getId(), "take_photo", "front"));
            backPhoto.setOnClickListener(v -> sendCommand(d.getId(), "take_photo", "back"));
            photoRow.addView(frontPhoto);
            photoRow.addView(backPhoto);
            card.addView(photoRow);
            LinearLayout videoRow = new LinearLayout(this);
            Button frontVideo = btnOutline("🎬 Ön video (10sn)");
            Button backVideo = btnOutline("🎬 Arxa video (10sn)");
            frontVideo.setOnClickListener(v -> sendCommand(d.getId(), "take_video", "front:10"));
            backVideo.setOnClickListener(v -> sendCommand(d.getId(), "take_video", "back:10"));
            videoRow.addView(frontVideo);
            videoRow.addView(backVideo);
            card.addView(videoRow);
            Button settingsBtn = btnOutline("⚙️ Cihaz ayarları (keyfiyyət, tetiklər, Drive)");
            settingsBtn.setOnClickListener(v -> showSettingsDialog(d.getId()));
            card.addView(settingsBtn);
            Button openDrive = btnOutline("Drive qovluğunu aç (yazıları dinlə)");
            openDrive.setOnClickListener(v -> {
                String fid = d.getString("driveFolderId");
                if (fid == null || fid.isEmpty()) {
                    toast("Drive qovluğu hələ yaranmayıb. Child-da Drive-ı qoş və ilk yazını başlat.");
                } else {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/drive/folders/" + fid))); }
                    catch (Exception e) { toast("Drive açıla bilmədi."); }
                }
            });
            card.addView(openDrive);
            Object mediaObj = d.get("mediaList");
            if (mediaObj instanceof List) {
                List<?> mediaItems = (List<?>) mediaObj;
                if (!mediaItems.isEmpty()) {
                    card.addView(tv("TELEFONDAKI FAYLLAR (son " + mediaItems.size() + ")", 12, CYAN, true));
                    card.addView(tv("Faylı seçib Drive-a yükləyə bilərsiniz. Yükləmə Child-dakı aktiv Google hesabının Drive-ına gedir.", 11, MUTED, false));
                    for (Object mo : mediaItems) {
                        if (!(mo instanceof Map)) continue;
                        @SuppressWarnings("unchecked")
                        Map<String, Object> mm = (Map<String, Object>) mo;
                        Object nameObj = mm.get("name");
                        if (!(nameObj instanceof String)) continue;
                        String fname = (String) nameObj;
                        Object sizeObj = mm.get("size");
                        long fsize = sizeObj instanceof Number ? ((Number) sizeObj).longValue() : 0;
                        Object kindObj = mm.get("kind");
                        String kind = kindObj instanceof String ? (String) kindObj : "audio";
                        String icon = "photo".equals(kind) ? "📷" : "video".equals(kind) ? "🎬" : "🎵";
                        LinearLayout mrow = new LinearLayout(this);
                        mrow.addView(tv(icon + " " + fname + " (" + fmtBytes(fsize) + ")", 11, TXT, false));
                        Button upBtn = btnOutline("Drive-a yüklə");
                        upBtn.setOnClickListener(v -> {
                            sendCommand(d.getId(), "upload_drive", fname);
                            toast("Yükləmə əmri göndərildi: " + fname);
                        });
                        mrow.addView(upBtn);
                        card.addView(mrow);
                    }
                }
            }

            Button createZone = btnOutline("＋ Bu məkanla zona yarat (Ev/Bağça)");
            createZone.setOnClickListener(v -> showZoneDialog(d.getId(), lat, lng));
            card.addView(createZone);
        } else {
            card.addView(tv("Məkan məlumatı hələ gəlməyib. Child-da: 1) 'Məkan paylaşımı' seçimini aç, 2) 'Məkan paylaşımını başlat' düyməsini bas, 3) icazəni 'Həmişə icazə ver' seç. Xidmət statusu yuxarıda görünür.", 11, MUTED, false));
        }
        // v0.6.1: səs/şəkil/video düymələri məkan gəlməsə də həmişə görünür
        {
            LinearLayout row2 = new LinearLayout(this);
            Button locate2 = btnOutline("📍 Məkanı yenilə");
            locate2.setOnClickListener(v -> sendCommand(d.getId(), "locate", ""));
            Button ring2 = btnOutline("🔔 Zəng et");
            ring2.setOnClickListener(v -> sendCommand(d.getId(), "ring", ""));
            row2.addView(locate2);
            row2.addView(ring2);
            card.addView(row2);
        }


        // --- v0.6.1: həmişə görünən əmr düymələri (məkan olmasa da) ---
        if (lat == null || lng == null) {
            card.addView(tv("SƏS VƏ KAMERA ƏMRLƏRİ", 12, CYAN, true));
            LinearLayout mr = new LinearLayout(this);
            Button sa = btnOutline("🎙 Səs başlat"); sa.setOnClickListener(v -> sendCommand(d.getId(), "start_audio", ""));
            Button so = btnOutline("⏹ Dayandır"); so.setOnClickListener(v -> sendCommand(d.getId(), "stop_audio", ""));
            mr.addView(sa); mr.addView(so); card.addView(mr);
            LinearLayout pr = new LinearLayout(this);
            Button fp = btnOutline("🤳 Ön şəkil"); fp.setOnClickListener(v -> sendCommand(d.getId(), "take_photo", "front"));
            Button bp = btnOutline("📷 Arxa şəkil"); bp.setOnClickListener(v -> sendCommand(d.getId(), "take_photo", "back"));
            pr.addView(fp); pr.addView(bp); card.addView(pr);
            LinearLayout vr = new LinearLayout(this);
            Button fv = btnOutline("🎬 Ön video"); fv.setOnClickListener(v -> sendCommand(d.getId(), "take_video", "front:10"));
            Button bv = btnOutline("🎬 Arxa video"); bv.setOnClickListener(v -> sendCommand(d.getId(), "take_video", "back:10"));
            vr.addView(fv); vr.addView(bv); card.addView(vr);
            Button sb = btnOutline("⚙️ Cihaz ayarları"); sb.setOnClickListener(v -> showSettingsDialog(d.getId())); card.addView(sb);
            Button od = btnOutline("Drive qovluğunu aç"); od.setOnClickListener(v -> {
                String fid = d.getString("driveFolderId");
                if (fid == null || fid.isEmpty()) toast("Drive qovluğu hələ yaranmayıb.");
                else { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/drive/folders/" + fid))); } catch (Exception e) { toast("Drive açıla bilmədi."); } }
            }); card.addView(od);
        }

        // usage
        Object usageObj = d.get("usage");
        if (usageObj instanceof List) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> usage = (List<Map<String, Object>>) usageObj;
            Set<String> blocked = new HashSet<>();
            Object blockedObj = d.get("blockedApps");
            if (blockedObj instanceof List) {
                for (Object b : (List<?>) blockedObj) if (b instanceof String) blocked.add((String) b);
            }
            if (!usage.isEmpty()) {
                long total = 0;
                for (Map<String, Object> u : usage) {
                    if (u.get("foregroundMs") instanceof Number) total += ((Number) u.get("foregroundMs")).longValue();
                }
                card.addView(tv("BU GÜN EKRAN VAXTI: " + fmtDuration(total), 12, CYAN, true));
                int shown = 0;
                for (Map<String, Object> u : usage) {
                    if (shown >= 12) break;
                    String pkg = u.get("package") instanceof String ? (String) u.get("package") : "";
                    String nm = u.get("appName") instanceof String ? (String) u.get("appName") : pkg;
                    long ms = u.get("foregroundMs") instanceof Number ? ((Number) u.get("foregroundMs")).longValue() : 0;
                    boolean isBlocked = blocked.contains(pkg);
                    LinearLayout urow = new LinearLayout(this);
                    TextView utv = tv(nm + " — " + fmtDuration(ms) + (isBlocked ? " • ⛔" : ""), 12, TXT, false);
                    utv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    Button blockBtn = btnOutline(isBlocked ? "Bloku aç" : "⛔ Blokla");
                    blockBtn.setOnClickListener(v -> {
                        String cmd = isBlocked ? "unblock" : "block";
                        sendCommand(d.getId(), cmd, pkg);
                        Set<String> nb = new HashSet<>(blocked);
                        if (isBlocked) nb.remove(pkg); else nb.add(pkg);
                        db.collection("devices").document(d.getId()).update("blockedApps", new ArrayList<>(nb));
                    });
                    urow.addView(utv);
                    urow.addView(blockBtn);
                    card.addView(urow);
                    shown++;
                }
            } else {
                card.addView(tv("Statistika hələ gəlməyib (Child-da istifadə icazəsini aç).", 11, MUTED, false));
            }
        }

        return card;
    }


    private void showSettingsDialog(String deviceId) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 20);
        box.addView(tv("Səs keyfiyyəti: 0=İqtisadi, 1=Standart, 2=Yüksək", 12, Color.BLACK, false));
        EditText qEt = et("0 / 1 / 2", false); qEt.setTextColor(Color.BLACK); qEt.setText("1"); box.addView(qEt);
        box.addView(tv("Yüksək səs həssaslığı: 0=Aşağı, 1=Orta, 2=Yüksək", 12, Color.BLACK, false));
        EditText sEt = et("0 / 1 / 2", false); sEt.setTextColor(Color.BLACK); sEt.setText("1"); box.addView(sEt);
        box.addView(tv("Hərəkətsizlik dəqiqəsi (məs. 30)", 12, Color.BLACK, false));
        EditText stEt = et("30", false); stEt.setTextColor(Color.BLACK); stEt.setText("30"); box.addView(stEt);
        box.addView(tv("Drive saxlama müddəti (gün, 0=heç vaxt silmə)", 12, Color.BLACK, false));
        EditText drEt = et("14", false); drEt.setTextColor(Color.BLACK); drEt.setText("14"); box.addView(drEt);
        box.addView(tv("Avtomatik Drive yükləmə: 1=açıq, 0=bağlı (default)", 12, Color.BLACK, false));
        EditText auEt = et("0", false); auEt.setTextColor(Color.BLACK); auEt.setText("0"); box.addView(auEt);
        new AlertDialog.Builder(this)
                .setTitle("Cihaz ayarları")
                .setView(box)
                .setPositiveButton("Göndər", (dialog, which) -> {
                    String payload = "audioQuality=" + qEt.getText().toString().trim()
                            + ";loudSensitivity=" + sEt.getText().toString().trim()
                            + ";stillMinutes=" + stEt.getText().toString().trim()
                            + ";driveRetentionDays=" + drEt.getText().toString().trim()
                            + ";driveAutoUpload=" + ("1".equals(auEt.getText().toString().trim()) ? "true" : "false");
                    sendCommand(deviceId, "set_settings", payload);
                })
                .setNegativeButton("Ləğv et", null)
                .show();
    }

    private void sendCommand(String deviceId, String cmd, String payload) {
        Map<String, Object> m = new HashMap<>();
        m.put("command", cmd);
        m.put("payload", payload);
        m.put("done", false);
        m.put("ts", Timestamp.now());
        db.collection("devices").document(deviceId).collection("commands").add(m)
                .addOnSuccessListener(r -> toast("Əmr göndərildi: " + cmd))
                .addOnFailureListener(e -> toast("Əmr göndərilə bilmədi: " + msgOf(e)));
    }

    private void showZoneDialog(String deviceId, double lat, double lng) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 20, 40, 20);
        box.addView(tv(String.format(Locale.US, "Məkan: %.5f, %.5f", lat, lng), 12, Color.BLACK, false));
        EditText nameEt = et("Zona adı (Ev, Bağça, Həyət...)", false);
        nameEt.setTextColor(Color.BLACK);
        EditText radiusEt = et("Radius (metr)", false);
        radiusEt.setTextColor(Color.BLACK);
        radiusEt.setText("150");
        radiusEt.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        box.addView(nameEt);
        box.addView(radiusEt);
        new AlertDialog.Builder(this)
                .setTitle("Yeni təhlükəsiz zona")
                .setView(box)
                .setPositiveButton("Yarat", (dialog, which) -> {
                    String name = nameEt.getText().toString().trim();
                    if (name.isEmpty()) name = "Zona";
                    double radius = 150;
                    try { radius = Double.parseDouble(radiusEt.getText().toString().trim()); } catch (Exception ignored) {}
                    if (radius < 30) radius = 30;
                    if (radius > 5000) radius = 5000;
                    saveZone(deviceId, name, lat, lng, radius);
                })
                .setNegativeButton("Ləğv et", null)
                .show();
    }

    private void saveZone(String deviceId, String name, double lat, double lng, double radius) {
        db.collection("devices").document(deviceId).get().addOnSuccessListener(doc -> {
            List<Map<String, Object>> all = new ArrayList<>();
            Object zonesObj = doc.get("zones");
            if (zonesObj instanceof List) {
                for (Object zo : (List<?>) zonesObj) {
                    if (zo instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> zm = (Map<String, Object>) zo;
                        Map<String, Object> copy = new HashMap<>();
                        copy.put("id", zm.get("id"));
                        copy.put("name", zm.get("name"));
                        copy.put("lat", zm.get("lat"));
                        copy.put("lng", zm.get("lng"));
                        copy.put("radiusM", zm.get("radiusM"));
                        all.add(copy);
                    }
                }
            }
            Map<String, Object> zone = new HashMap<>();
            zone.put("id", "z" + System.currentTimeMillis());
            zone.put("name", name);
            zone.put("lat", lat);
            zone.put("lng", lng);
            zone.put("radiusM", radius);
            all.add(zone);
            Map<String, Object> upd = new HashMap<>();
            upd.put("zones", all);
            upd.put("zoneState", new HashMap<>());
            db.collection("devices").document(deviceId).update(upd)
                    .addOnSuccessListener(r -> toast("Zona yaradıldı: " + name))
                    .addOnFailureListener(e -> toast("Zona yadda saxlanmadı: " + msgOf(e)));
        }).addOnFailureListener(e -> toast("Zona yadda saxlanmadı: " + msgOf(e)));
    }

    private void listenAlerts(String deviceId) {
        if (alertsRegs.containsKey(deviceId)) return;
        ListenerRegistration reg = db.collection("devices").document(deviceId).collection("alerts")
                .orderBy("ts").limitToLast(1)
                .addSnapshotListener((snap, err) -> {
                    if (err != null || snap == null || snap.isEmpty()) return;
                    DocumentSnapshot last = snap.getDocuments().get(snap.getDocuments().size() - 1);
                    String type = last.getString("type");
                    String zone = last.getString("zone");
                    long ts = tsMillis(last.get("ts"));
                    if (System.currentTimeMillis() - ts > 5 * 60 * 1000L) return;
                    String text;
                    if ("sos".equals(type)) text = "🆘 SOS siqnalı!";
                    else if ("geofence_enter".equals(type)) text = "Zona giriş: " + zone;
                    else if ("geofence_exit".equals(type)) text = "Zona çıxış: " + zone;
                    else if ("low_battery".equals(type)) text = "Batareya azalıb";
                    else if ("audio_started".equals(type)) text = "🎙 Səs yazısı başladı";
                    else if ("audio_stopped".equals(type)) text = "⏹ Səs yazısı dayandı";
                    else if ("photo_taken".equals(type)) text = "📷 Şəkil çəkildi";
                    else if ("video_taken".equals(type)) text = "🎬 Video çəkildi";
                    else if ("loud_sound".equals(type)) text = "🔊 Yüksək səs eşidildi";
                    else if ("still".equals(type)) text = "⚠ 30 dəqiqədir hərəkətsizlik";
                    else text = "Xəbərdarlıq: " + type;
                    handler.post(() -> toast(text));
                });
        alertsRegs.put(deviceId, reg);
    }

    @Override protected void onDestroy() {
        if (devicesReg != null) devicesReg.remove();
        for (ListenerRegistration r : alertsRegs.values()) r.remove();
        super.onDestroy();
    }
}
