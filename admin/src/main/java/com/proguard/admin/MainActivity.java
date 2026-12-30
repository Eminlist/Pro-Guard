package com.proguard.admin;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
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
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {
    // Modern, təmkinli palitra: dərin teal-navy səthlər, təmiz işıqlı kartlar,
    // sakit sian aksent və yalnız cüzi qızılı vurğu. (Ad qalır, dəyər yeniləndi.)
    static final int OLIVE = 0xFF143041;      // əsas çubuqlar (başlıq/alt menyu)
    static final int OLIVE_DEEP = 0xFF0B1F2B; // tünd fon, dairələr
    static final int GOLD = 0xFFCBA35B;       // cüzi qızılı aksent
    static final int TEAL = 0xFF17B3C4;       // sian aksent (+)
    static final int INK = 0xFF13212E;        // tünd mətn
    static final int CREAM = 0xFFEEF3F7;      // işıqlı mətn/səth

    FirebaseAuth auth;
    FirebaseFirestore db;
    GoogleSignInClient googleClient;
    ActivityResultLauncher<Intent> googleLauncher;
    ListenerRegistration devicesReg;
    final Map<String, ListenerRegistration> alertsRegs = new HashMap<>();
    final Handler handler = new Handler(Looper.getMainLooper());
    final List<String> recentAlerts = new ArrayList<>();
    String ownerUid;
    String selectedId;
    List<DocumentSnapshot> lastDocs = new ArrayList<>();
    MapView map;
    boolean cameraLocked;
    boolean homeScreen = true;
    TextView latLine, lngLine, speedLine, chargeLine, batLine, devicePill, mailLine;
    boolean gateOpen;
    boolean wantHide;
    ActivityResultLauncher<Intent> roleLauncher;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(OLIVE);
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        googleClient = GoogleSignIn.getClient(this,
                new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestIdToken(getString(R.string.default_web_client_id))
                        .requestEmail().build());
        roleLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> AdminHide.afterRole(this));
        googleLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                try {
                    GoogleSignInAccount acc = GoogleSignIn.getSignedInAccountFromIntent(result.getData()).getResult(Exception.class);
                    if (acc != null && acc.getIdToken() != null) {
                        AuthCredential cred = GoogleAuthProvider.getCredential(acc.getIdToken(), null);
                        auth.signInWithCredential(cred).addOnCompleteListener(t -> {
                            if (t.isSuccessful()) AdminGate.enter(this);
                            else toast("Google girişi alınmadı: " + msgOf(t.getException()));
                        });
                    }
                } catch (Exception e) { toast("Google girişi alınmadı: " + e.getMessage()); }
            }
        });
        if (auth.getCurrentUser() != null) AdminGate.enter(this);
        else AdminChrome.auth(this);
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (auth.getCurrentUser() == null) { moveTaskToBack(true); return; }
                if (homeScreen) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Proqramdan çıxmaq istəyirsən?")
                            .setPositiveButton("Çıx", (di, w) -> moveTaskToBack(true))
                            .setNegativeButton("Qal", null)
                            .show();
                    return;
                }
                String email = "";
                try {
                    if (auth.getCurrentUser().getEmail() != null) email = auth.getCurrentUser().getEmail();
                } catch (Exception ignored) {}
                AdminChrome.shell(MainActivity.this, email);
            }
        });
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    String msgOf(Exception e) { return e == null ? "naməlum xəta" : String.valueOf(e.getLocalizedMessage()); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    TextView tv(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }
    android.graphics.drawable.GradientDrawable round(int color, float radius) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color); g.setCornerRadius(radius); return g;
    }
    android.graphics.drawable.GradientDrawable oval(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL); g.setColor(color); return g;
    }
    View gap(int h) { View v = new View(this); v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(1, dp(h))); return v; }

    void authEmail(EditText email, EditText pass, boolean create) {
        String em = email.getText().toString().trim();
        String pw = pass.getText().toString();
        if (em.isEmpty() || pw.length() < 6) { toast("E-poçt və ən azı 6 simvolluq şifrə daxil et."); return; }
        if (create) auth.createUserWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
            if (t.isSuccessful()) AdminGate.enter(this); else toast("Hesab yaradılmadı: " + msgOf(t.getException()));
        });
        else auth.signInWithEmailAndPassword(em, pw).addOnCompleteListener(t -> {
            if (t.isSuccessful()) AdminGate.enter(this); else toast("Giriş alınmadı: " + msgOf(t.getException()));
        });
    }

    void showDashboard() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) { AdminChrome.auth(this); return; }
        ownerUid = user.getUid();
        Updater.check(this, false);
        AdminChrome.shell(this, user.getEmail() == null ? "Valideyn" : user.getEmail());
        if (devicesReg != null) devicesReg.remove();
        devicesReg = db.collection("devices").whereEqualTo("ownerUid", ownerUid).addSnapshotListener((snap, err) -> {
            if (err != null) { toast("Cihazlar oxunmadı: " + msgOf(err)); return; }
            if (snap == null) return;
            lastDocs = snap.getDocuments();
            if (selectedId != null) {
                boolean found = false;
                for (DocumentSnapshot d : lastDocs) if (selectedId.equals(d.getId())) found = true;
                if (!found) selectedId = null;
            }
            if (selectedId == null && !lastDocs.isEmpty()) selectedId = lastDocs.get(0).getId();
            for (DocumentSnapshot d : lastDocs) listenAlerts(d.getId());
            bindSelected();
        });
    }

    DocumentSnapshot selected() {
        if (selectedId == null) return null;
        for (DocumentSnapshot d : lastDocs) if (selectedId.equals(d.getId())) return d;
        return lastDocs.isEmpty() ? null : lastDocs.get(0);
    }

    void cycleDevice() {
        if (lastDocs.size() < 2) { toast(lastDocs.isEmpty() ? "Əvvəl + ilə qoşulma kodu yarat." : "Yalnız bir cihaz qoşulub."); return; }
        int idx = 0;
        for (int i = 0; i < lastDocs.size(); i++) if (lastDocs.get(i).getId().equals(selectedId)) idx = i;
        selectedId = lastDocs.get((idx + 1) % lastDocs.size()).getId();
        cameraLocked = false;
        bindSelected();
    }

    void bindSelected() {
        DocumentSnapshot d = selected();
        if (d == null) {
            if (devicePill != null) devicePill.setText("Cihaz qoşulmayıb");
            if (latLine != null) latLine.setText("—");
            if (lngLine != null) lngLine.setText("kod yarat");
            if (speedLine != null) speedLine.setText("0 km/saat");
            if (chargeLine != null) chargeLine.setText("gözlənilir");
            if (batLine != null) batLine.setText("—");
            return;
        }
        String model = d.getString("model");
        String name = d.getString("deviceName");
        if (devicePill != null) devicePill.setText(model != null && !model.isEmpty() ? model : (name == null ? "Child" : name));
        Double lat = d.getDouble("latitude");
        Double lng = d.getDouble("longitude");
        if (latLine != null) latLine.setText(lat == null ? "—" : String.format(Locale.US, "%.6f", lat));
        if (lngLine != null) lngLine.setText(lng == null ? "—" : String.format(Locale.US, "%.6f", lng));
        Double speed = d.getDouble("speed");
        if (speedLine != null) speedLine.setText(String.format(Locale.US, "%.0f km/saat", speed == null ? 0 : speed * 3.6));
        Long batL = d.getLong("battery");
        int bat = batL == null ? -1 : batL.intValue();
        Boolean charging = d.getBoolean("charging");
        if (chargeLine != null) chargeLine.setText(charging != null && charging ? "şarj olur" : "şarjda deyil");
        if (batLine != null) batLine.setText(bat >= 0 ? bat + "%" : "—");
        if (map != null && lat != null && lng != null) {
            map.updateDevice(deviceJson(d, lat, lng), null, !cameraLocked);
            cameraLocked = true;
        }
    }

    void requireDevice(java.util.function.Consumer<DocumentSnapshot> next) {
        DocumentSnapshot d = selected();
        if (d == null) { toast("Əvvəl Child cihazını qoş."); createPairingCode(); return; }
        next.accept(d);
    }

    void logout() {
        gateOpen = false;
        if (devicesReg != null) devicesReg.remove();
        for (ListenerRegistration r : alertsRegs.values()) r.remove();
        alertsRegs.clear();
        auth.signOut();
        googleClient.signOut();
        AdminChrome.auth(this);
    }

    void createPairingCode() {
        if (ownerUid == null) return;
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
                .addOnSuccessListener(r -> new AlertDialog.Builder(this)
                        .setTitle("Qoşulma kodu")
                        .setMessage(code + "\n\n10 dəqiqə etibarlıdır. Kodu Child tətbiqində daxil et.")
                        .setPositiveButton("Oldu", null).show())
                .addOnFailureListener(e -> toast("Kod yaradılmadı: " + msgOf(e)));
    }

    String fmtBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
    long tsMillis(Object o) {
        if (o instanceof Timestamp) return ((Timestamp) o).toDate().getTime();
        if (o instanceof Date) return ((Date) o).getTime();
        return 0L;
    }
    String fmtDuration(long ms) {
        long sec = ms / 1000, h = sec / 3600, m = (sec % 3600) / 60;
        return h > 0 ? h + " saat " + m + " dəq." : m + " dəq.";
    }

    void sendCommand(String deviceId, String cmd, String payload) {
        Map<String, Object> m = new HashMap<>();
        m.put("command", cmd);
        m.put("payload", payload == null ? "" : payload);
        m.put("done", false);
        m.put("ts", Timestamp.now());
        db.collection("devices").document(deviceId).collection("commands").add(m)
                .addOnSuccessListener(r -> {
                    final boolean[] answered = {false};
                    final ListenerRegistration[] hold = new ListenerRegistration[1];
                    hold[0] = r.addSnapshotListener((snap, err) -> {
                        if (answered[0] || snap == null || !Boolean.TRUE.equals(snap.getBoolean("done"))) return;
                        answered[0] = true;
                        String res = snap.getString("result");
                        toast(res == null || res.isEmpty() ? "Uşaq əmri aldı" : res);
                        if (hold[0] != null) hold[0].remove();
                    });
                    handler.postDelayed(() -> {
                        if (answered[0]) return;
                        answered[0] = true;
                        if (hold[0] != null) hold[0].remove();
                        toast("Uşaq cavab vermədi. Child açıq və internetdə olmalıdır.");
                    }, 12000);
                })
                .addOnFailureListener(e -> {
            String err = msgOf(e);
            if (err != null && err.contains("PERMISSION_DENIED")) {
                toast("Əmr getmədi. Firebase Rules köhnədir. Console-da Rules-u Publish et.");
            } else toast("Əmr göndərilmədi: " + err);
        });
    }

    void showZoneDialog(String deviceId, double lat, double lng) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        EditText nameEt = new EditText(this); nameEt.setHint("Zona adı");
        EditText radiusEt = new EditText(this); radiusEt.setText("150");
        box.addView(nameEt); box.addView(radiusEt);
        new AlertDialog.Builder(this).setTitle("Təhlükəsiz zona").setView(box)
                .setPositiveButton("Yarat", (d, w) -> {
                    String name = nameEt.getText().toString().trim();
                    if (name.isEmpty()) name = "Zona";
                    double radius = 150;
                    try { radius = Double.parseDouble(radiusEt.getText().toString().trim()); } catch (Exception ignored) {}
                    if (radius < 30) radius = 30;
                    if (radius > 5000) radius = 5000;
                    saveZone(deviceId, name, lat, lng, radius);
                }).setNegativeButton("Ləğv", null).show();
    }

    void saveZone(String deviceId, String name, double lat, double lng, double radius) {
        db.collection("devices").document(deviceId).get().addOnSuccessListener(doc -> {
            List<Map<String, Object>> all = new ArrayList<>();
            Object zonesObj = doc.get("zones");
            if (zonesObj instanceof List) {
                for (Object zo : (List<?>) zonesObj) {
                    if (!(zo instanceof Map)) continue;
                    @SuppressWarnings("unchecked") Map<String, Object> zm = (Map<String, Object>) zo;
                    Map<String, Object> copy = new HashMap<>();
                    copy.put("id", zm.get("id")); copy.put("name", zm.get("name"));
                    copy.put("lat", zm.get("lat")); copy.put("lng", zm.get("lng")); copy.put("radiusM", zm.get("radiusM"));
                    all.add(copy);
                }
            }
            Map<String, Object> zone = new HashMap<>();
            zone.put("id", "z" + System.currentTimeMillis());
            zone.put("name", name); zone.put("lat", lat); zone.put("lng", lng); zone.put("radiusM", radius);
            all.add(zone);
            Map<String, Object> upd = new HashMap<>();
            upd.put("zones", all); upd.put("zoneState", new HashMap<>());
            db.collection("devices").document(deviceId).update(upd)
                    .addOnSuccessListener(r -> toast("Zona yaradıldı: " + name))
                    .addOnFailureListener(e -> toast("Zona saxlanmadı: " + msgOf(e)));
        });
    }

    JSONObject deviceJson(DocumentSnapshot d, double lat, double lng) {
        JSONObject o = new JSONObject();
        try {
            o.put("lat", lat); o.put("lng", lng);
            Double acc = d.getDouble("accuracyMeters");
            o.put("accuracy", acc == null ? 0 : acc);
            Double bearing = d.getDouble("bearing");
            o.put("bearing", bearing == null ? -1 : bearing);
            JSONArray zones = new JSONArray();
            Object zonesObj = d.get("zones");
            if (zonesObj instanceof List) {
                for (Object zo : (List<?>) zonesObj) {
                    if (!(zo instanceof Map)) continue;
                    @SuppressWarnings("unchecked") Map<String, Object> zm = (Map<String, Object>) zo;
                    JSONObject zj = new JSONObject();
                    zj.put("name", zm.get("name"));
                    zj.put("lat", zm.get("lat") instanceof Number ? ((Number) zm.get("lat")).doubleValue() : 0);
                    zj.put("lng", zm.get("lng") instanceof Number ? ((Number) zm.get("lng")).doubleValue() : 0);
                    zj.put("radius_m", zm.get("radiusM") instanceof Number ? ((Number) zm.get("radiusM")).doubleValue() : 150);
                    zones.put(zj);
                }
            }
            o.put("zones", zones);
        } catch (Exception ignored) {}
        return o;
    }

    void listenAlerts(String deviceId) {
        if (alertsRegs.containsKey(deviceId)) return;
        alertsRegs.put(deviceId, db.collection("devices").document(deviceId).collection("alerts")
                .orderBy("ts").limitToLast(1).addSnapshotListener((snap, err) -> {
                    if (err != null || snap == null || snap.isEmpty()) return;
                    DocumentSnapshot last = snap.getDocuments().get(snap.getDocuments().size() - 1);
                    long ts = tsMillis(last.get("ts"));
                    if (System.currentTimeMillis() - ts > 5 * 60 * 1000L) return;
                    String type = last.getString("type");
                    String zone = last.getString("zone");
                    String text = "sos".equals(type) ? "SOS siqnalı"
                            : "geofence_enter".equals(type) ? "Zona giriş: " + zone
                            : "geofence_exit".equals(type) ? "Zona çıxış: " + zone
                            : "low_battery".equals(type) ? "Batareya azalıb"
                            : "audio_started".equals(type) ? "Səs yazısı başladı"
                            : "audio_stopped".equals(type) ? "Səs yazısı dayandı"
                            : "photo_taken".equals(type) ? "Şəkil çəkildi"
                            : "video_taken".equals(type) ? "Video çəkildi"
                            : "loud_sound".equals(type) ? "Yüksək səs"
                            : "still".equals(type) ? "Uzun hərəkətsizlik"
                            : "data_warn".equals(type) ? "Mobil data aylıq limitə yaxınlaşır"
                            : "Xəbərdarlıq: " + type;
                    recentAlerts.add(0, text);
                    if (recentAlerts.size() > 8) recentAlerts.remove(recentAlerts.size() - 1);
                    handler.post(() -> toast(text));
                }));
    }

    @Override protected void onDestroy() {
        if (devicesReg != null) devicesReg.remove();
        for (ListenerRegistration r : alertsRegs.values()) r.remove();
        super.onDestroy();
    }
}
