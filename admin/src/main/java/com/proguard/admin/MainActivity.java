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
    private static final int INK = Color.parseColor("#071019");
    private static final int PANEL = Color.parseColor("#102330");
    private static final int CYAN = Color.parseColor("#35D5E5");
    private static final int MUTED = Color.parseColor("#9DB0BC");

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
        root.addView(tv("PRO GUARD", 26, Color.WHITE, true));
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
        root.addView(tv("PRO GUARD", 22, Color.WHITE, true));
        root.addView(tv(user.getEmail() == null ? "" : user.getEmail(), 12, MUTED, false));

        LinearLayout pairBox = new LinearLayout(this);
        pairBox.setOrientation(LinearLayout.VERTICAL);
        pairBox.setPadding(24, 24, 24, 24);
        pairBox.setBackgroundColor(PANEL);
        pairBox.addView(tv("BİRDƏFƏLİK QOŞULMA KODU", 12, CYAN, true));
        pairBox.addView(tv("Kod 10 dəqiqə ərzində bir dəfə istifadə oluna bilər.", 12, MUTED, false));
        codeText = tv("", 28, Color.WHITE, true);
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
        card.addView(tv(name, 17, Color.WHITE, true));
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
            card.addView(tv(String.format(Locale.US, "Son mövqe: %.5f, %.5f • ±%d m", lat, lng, (int) acc), 12, Color.WHITE, false));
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

            Button createZone = btnOutline("＋ Bu məkanla zona yarat (Ev/Bağça)");
            createZone.setOnClickListener(v -> showZoneDialog(d.getId(), lat, lng));
            card.addView(createZone);
        } else {
            card.addView(tv("Məkan məlumatı hələ gəlməyib. Child-da məkan paylaşımını aç və icazəni ver.", 11, MUTED, false));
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
                    TextView utv = tv(nm + " — " + fmtDuration(ms) + (isBlocked ? " • ⛔" : ""), 12, Color.WHITE, false);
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
