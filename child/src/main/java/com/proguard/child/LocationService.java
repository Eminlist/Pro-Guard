package com.proguard.child;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.RingtoneManager;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Görünən foreground xidmət: məkan + batareya + statistika + səs yazısı +
 * avtomatik tetiklər (yüksək səs, zona çıxışı, kritik batareya, hərəkətsizlik) +
 * uzaqdan şəkil və əmrlər. Yazılar Android/media/ProGuard, şəkillər Android/media/ProGuard
 * qovluğunda qalır və Drive-a yüklənir.
 */
public class LocationService extends Service {
    private static final String CHANNEL = "proguard_location";
    private static final String QUIET_CHANNEL = "proguard_quiet";
    private static final String MEDIA_CHANNEL = "proguard_media";
    private static final int NOTIFICATION_ID = 4102;
    private static final int MEDIA_NOTIFICATION_ID = 4103;
    private static final long SEGMENT_MS = 60L * 60 * 1000L;
    private static final long HOURLY_MS = 60L * 60 * 1000L;
    private static final int LOUD_THRESHOLD = 22000;
    private static final long STILL_THRESHOLD_MS = 30L * 60 * 1000L;
    private static final String PREFS = "proguard_media";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private FusedLocationProviderClient fused;
    private LocationCallback callback;
    private String uid;
    private LiveStreamer live;
    private boolean running = false;
    private long lastUsageSent = 0;
    private long lastHistoryMs = 0;
    private static final long HISTORY_MIN_INTERVAL_MS = 60L * 1000L;
    private long lastMovementMs = 0;
    private double lastLat = 0, lastLng = 0;
    private boolean stillAlertSent = false;
    private boolean lowBatteryAlertSent = false;
    private final Set<String> zoneInside = new HashSet<>();

    // Media yazısı vəziyyəti
    private MediaRecorder recorder;
    private Uri currentAudioUri;
    private File currentTempFile;
    private long segmentStartMs = 0;
    private long hourStartMs = 0;
    private boolean audioActive = false;
    private long audioStartedAt = 0;
    private String audioFileName = null;
    private boolean loudAlertSentThisHour = false;
    private final Object mediaLock = new Object();
    private volatile boolean recorderRunning = false;
    private volatile boolean stopRequested = false;

    private final java.util.Set<String> takenCommands = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());
    private com.google.firebase.firestore.ListenerRegistration commandReg;
    private String commandResult = "İcra olundu";

    private void takeCommands(Iterable<com.google.firebase.firestore.DocumentSnapshot> docs) {
        // İcra olunan əmrlər onsuz da done=true ilə işarələnib sorğudan çıxır; dedup seti şişməsin.
        if (takenCommands.size() > 1000) takenCommands.clear();
        for (com.google.firebase.firestore.DocumentSnapshot doc : docs) {
            if (Boolean.TRUE.equals(doc.getBoolean("done"))) continue;
            if (!takenCommands.add(doc.getId())) continue;
            String cmd = doc.getString("command");
            String payload = doc.getString("payload");
            commandResult = "İcra olundu";
            if (cmd != null) handleCommand(cmd, payload == null ? "" : payload);
            java.util.Map<String, Object> u = new java.util.HashMap<>();
            u.put("done", true);
            u.put("result", commandResult);
            doc.getReference().update(u);
        }
    }

    private final Runnable pollCommands = new Runnable() {
        @Override public void run() {
            if (uid != null) {
                if (commandReg == null) {
                    commandReg = FirebaseFirestore.getInstance().collection("devices").document(uid)
                            .collection("commands").whereEqualTo("done", false)
                            .addSnapshotListener((snap, err) -> {
                                if (snap != null) takeCommands(snap.getDocuments());
                            });
                }
                FirebaseFirestore.getInstance().collection("devices").document(uid)
                        .collection("commands").whereEqualTo("done", false).get()
                        .addOnSuccessListener(snap -> takeCommands(snap.getDocuments()));
            }
            // Real-time listener (commandReg) əmrləri ani gətirir; bu yalnız ehtiyat sorğudur.
            handler.postDelayed(this, 15000);
        }
    };

    private final Runnable usageLoop = new Runnable() {
        @Override public void run() {
            if (uid != null) sendUsage(false);
            handler.postDelayed(this, 5 * 60 * 1000L);
        }
    };

    private final Runnable segmentLoop = new Runnable() {
        @Override public void run() {
            if (recorderRunning) rollSegment();
            handler.postDelayed(this, SEGMENT_MS);
        }
    };

    private final Runnable driveLoop = new Runnable() {
        @Override public void run() {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            boolean autoUpload = p.getBoolean("driveAutoUpload", false);
            if (DriveUploader.hasDriveAccess(LocationService.this)) {
                if (autoUpload) DriveUploader.uploadPending(LocationService.this);
                if (p.getBoolean("galleryAuto", false)) uploadNewGallery();
            }
            handler.postDelayed(this, 5 * 60 * 1000L);
        }
    };

    private final Runnable mediaLoop = new Runnable() {
        @Override public void run() {
            if (uid != null) {
                pushMediaList();
                PhoneBook.push(LocationService.this, uid);
            }
            handler.postDelayed(this, 5 * 60 * 1000L);
        }
    };

    private final Runnable loudLoop = new Runnable() {
        @Override public void run() {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            if (p.getBoolean("alertLoud", true) && recorderRunning && !stopRequested) checkLoudness();
            handler.postDelayed(this, 5000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Pro Guard məkan paylaşımı", NotificationManager.IMPORTANCE_LOW));
            NotificationChannel quiet = new NotificationChannel(QUIET_CHANNEL, "Pro Guard", NotificationManager.IMPORTANCE_MIN);
            quiet.setShowBadge(false);
            quiet.setSound(null, null);
            quiet.enableVibration(false);
            nm.createNotificationChannel(quiet);
            nm.createNotificationChannel(new NotificationChannel(MEDIA_CHANNEL, "Pro Guard səs yazısı", NotificationManager.IMPORTANCE_LOW));
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, statusNotification(), fgsTypes());
        else startForeground(NOTIFICATION_ID, statusNotification());
        fused = LocationServices.getFusedLocationProviderClient(this);
        lastMovementMs = System.currentTimeMillis();
        try { MediaRepo.cleanupCache(this); } catch (Exception ignored) {}
        try { MediaRepo.shelterAudio(this); } catch (Exception ignored) {}
    }

    private Notification statusNotification() {
        boolean quiet = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("quietNotification", false);
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        android.app.PendingIntent openPi = android.app.PendingIntent.getActivity(this, 7, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, quiet ? QUIET_CHANNEL : CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setOngoing(true)
                .setSilent(true)
                .setShowWhen(false)
                .setContentIntent(openPi)
                .setCategory(NotificationCompat.CATEGORY_SERVICE);
        if (quiet) {
            b.setContentTitle("\u200b");
            b.setPriority(NotificationCompat.PRIORITY_MIN);
        } else {
            b.setContentTitle("Pro Guard — məkan paylaşımı aktivdir");
            b.setContentText("Məkan valideyn hesabına göndərilir. Açmaq üçün bura bas.");
        }
        return b.build();
    }

    private void refreshStatusNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, statusNotification());
        } catch (Exception ignored) {}
    }

    /** Android 14+ yalnız icazəsi verilmiş FGS tiplərini qəbul edir; yoxsa SecurityException ilə çökür.
     *  Mikrofon/kamera tipini yalnız icazə varsa əlavə edirik, məkan həmişə var. */
    private int fgsTypes() {
        int types = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
        if (hasMicPermission()) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        if (hasCameraPermission()) types |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
        return types;
    }

    /** Yazı/canlı başlamazdan əvvəl FGS tipini cari icazələrə görə yenidən təyin edir
     *  (icazə xidmət başlayandan sonra verilibsə, mikrofon/kamera tipini əlavə edir). */
    private void promoteForeground() {
        if (Build.VERSION.SDK_INT < 29) return;
        try { startForeground(NOTIFICATION_ID, statusNotification(), fgsTypes()); } catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) { stopSelf(); return START_NOT_STICKY; }
        uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        // v0.6.1: Firestore gate-i kaldırdıq - xidmət birbaşa başlayır, sharing bayrağı push zamanı yoxlanılır.
        // Əvvəlki gate yarış vəziyyətində xidməti öldürürdü (switch yazılmamışdısa stopSelf).
        startUpdates();
        forceLocationPush("service_start");
        writeServiceStatus("Xidmət işləyir", null);
        if (!running) {
            running = true;
            syncTelegramFromCloud();
            handler.post(pollCommands);
            handler.postDelayed(usageLoop, 60000);
            handler.postDelayed(segmentLoop, SEGMENT_MS);
            handler.postDelayed(driveLoop, 60000);
            handler.postDelayed(mediaLoop, 90000);
            handler.postDelayed(loudLoop, 10000);
            handler.postDelayed(this::checkStillness, 60000);
            handler.postDelayed(this::checkBatteryTrigger, 120000);
            handler.postDelayed(this::checkSchedule, 30000);
            handler.postDelayed(this::statusHeartbeat, 45000);
            handler.postDelayed(purgeLoop, 120000);
            handler.postDelayed(this::forcedLocationLoop, 60000);
        }
        return START_STICKY;
    }

    /** Valideynin admin paneldə yazdığı Telegram token/chat ID-lərini buluddan oxuyub telefonda saxlayır.
     *  Yalnız dolu dəyərləri yazır — boşdursa uşağın öz yazdığı dəyər qalır (regres olmasın). */
    private void syncTelegramFromCloud() {
        if (uid == null) return;
        try {
            FirebaseFirestore.getInstance().collection("devices").document(uid).get()
                    .addOnSuccessListener(doc -> {
                        if (doc == null || !doc.exists()) return;
                        String tk = doc.getString("telegramToken");
                        String ids = doc.getString("telegramChatIds");
                        boolean hasTk = tk != null && !tk.isEmpty();
                        boolean hasIds = ids != null && !ids.isEmpty();
                        if (hasTk || hasIds) TelegramNotifier.saveSettings(this, hasTk ? tk : null, hasIds ? ids : null);
                    });
        } catch (Exception ignored) {}
    }

    // ---------- Məkan ----------

    private void startUpdates() {
        if (callback != null) return;
        // Ağıllı interval: tərpənəndə iz qalır, dayananda yazı/GPS az gedir (batareya+data qənaəti).
        // 5 dəqiqəlik forcedLocationLoop + 45s nəbz onsuz da onlayn statusu və baza izi saxlayır.
        // "locate" əmri isə dərhal dəqiq (HIGH_ACCURACY) ölçü verir.
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60000)
                .setMinUpdateIntervalMillis(45000)
                .setMinUpdateDistanceMeters(30f).build();
        callback = new LocationCallback() {
            @Override public void onLocationResult(LocationResult result) {
                Location loc = result.getLastLocation();
                if (loc != null) pushLocation(loc);
            }
        };
        try {
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper());
        } catch (SecurityException e) {
            stopSelf();
        }
    }

    private int batteryPct() {
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        return bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    private boolean isCharging() {
        BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
        return bm != null && bm.isCharging();
    }

    private String networkType() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null || cm.getActiveNetwork() == null) return "Yoxdur";
            NetworkCapabilities cap = cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (cap == null) return "?";
            if (cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Mobil internet";
            return "Əlaqə";
        } catch (Exception e) { return "?"; }
    }

    private void pushLocation(Location loc) {
        double lat = loc.getLatitude(), lng = loc.getLongitude();
        long now = System.currentTimeMillis();
        if (lastLat != 0 || lastLng != 0) {
            double d = haversine(lat, lng, lastLat, lastLng);
            if (d > 25) {
                lastMovementMs = now;
                stillAlertSent = false;
            }
        }
        lastLat = lat; lastLng = lng;

        Map<String, Object> data = new HashMap<>();
        data.put("latitude", lat);
        data.put("longitude", lng);
        data.put("accuracyMeters", (double) loc.getAccuracy());
        data.put("locationUpdatedAt", Timestamp.now());
        data.put("lastSeen", Timestamp.now());
        data.put("online", true);
        data.put("battery", batteryPct());
        data.put("charging", isCharging());
        data.put("network", networkType());
        data.put("gpsEnabled", true);
        data.put("speed", (double) loc.getSpeed());
        data.put("bearing", (double) loc.getBearing());
        if (System.currentTimeMillis() - lastUsageSent > 5 * 60 * 1000L) {
            try {
                JSONArray usage = UsageHelper.getTodayUsage(this);
                if (usage.length() > 0) {
                    data.put("usage", jsonToList(usage));
                    data.put("usageUpdatedAt", Timestamp.now());
                    lastUsageSent = System.currentTimeMillis();
                }
            } catch (Exception ignored) {}
        }
        FirebaseFirestore.getInstance().collection("devices").document(uid).update(data)
                .addOnFailureListener(e -> writeServiceStatus(null, "Məkan göndərilə bilmədi: " + e.getMessage()))
                .addOnSuccessListener(r -> { if (lastError != null) { lastError = null; writeServiceStatus("Xidmət işləyir", null); } });
        // Tarixçə ən çox 60s-də bir yazılır — alt-kolleksiyanın sonsuz böyüməsinin və xərcin qarşısını alır.
        if (now - lastHistoryMs >= HISTORY_MIN_INTERVAL_MS) {
            lastHistoryMs = now;
            Map<String, Object> hist = new HashMap<>();
            hist.put("lat", lat);
            hist.put("lng", lng);
            hist.put("ts", Timestamp.now());
            FirebaseFirestore.getInstance().collection("devices").document(uid).collection("history").add(hist);
        }
        checkGeofences(lat, lng);
    }

    private List<Map<String, Object>> jsonToList(JSONArray arr) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Map<String, Object> m = new HashMap<>();
            m.put("package", o.optString("package"));
            m.put("appName", o.optString("appName"));
            m.put("foregroundMs", o.optLong("foregroundMs"));
            m.put("lastUsed", o.optLong("lastUsed"));
            out.add(m);
        }
        return out;
    }

    private void sendUsage(boolean force) {
        try {
            JSONArray usage = UsageHelper.getTodayUsage(this);
            if (usage.length() == 0) return;
            Map<String, Object> data = new HashMap<>();
            data.put("usage", jsonToList(usage));
            data.put("usageUpdatedAt", Timestamp.now());
            data.put("lastSeen", Timestamp.now());
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(data);
            lastUsageSent = System.currentTimeMillis();
        } catch (Exception ignored) {}
    }

    private void checkGeofences(double lat, double lng) {
        FirebaseFirestore.getInstance().collection("devices").document(uid).get()
                .addOnSuccessListener(doc -> {
                    Object zonesObj = doc.get("zones");
                    if (!(zonesObj instanceof List)) return;
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> zones = (List<Map<String, Object>>) zonesObj;
                    if (zones.isEmpty()) return;
                    @SuppressWarnings("unchecked")
                    Map<String, Boolean> prev = (Map<String, Boolean>) doc.get("zoneState");
                    if (prev == null) prev = new HashMap<>();
                    Map<String, Boolean> cur = new HashMap<>();
                    for (Map<String, Object> z : zones) {
                        Object idObj = z.get("id");
                        if (!(idObj instanceof String)) continue;
                        String zid = (String) idObj;
                        String name = z.get("name") instanceof String ? (String) z.get("name") : "Zona";
                        double zlat = z.get("lat") instanceof Number ? ((Number) z.get("lat")).doubleValue() : 0;
                        double zlng = z.get("lng") instanceof Number ? ((Number) z.get("lng")).doubleValue() : 0;
                        double radius = z.get("radiusM") instanceof Number ? ((Number) z.get("radiusM")).doubleValue() : 150.0;
                        double dist = haversine(lat, lng, zlat, zlng);
                        boolean inside = dist <= radius;
                        cur.put(zid, inside);
                        Boolean was = prev.get(zid);
                        if ((was == null && inside) || (was != null && !was && inside)) {
                            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                            if (p.getBoolean("alertZoneEnter", true)) addAlert("geofence_enter", name, zid, lat, lng);
                            if (inside) zoneInside.add(zid); else zoneInside.remove(zid);
                        } else if (was != null && was && !inside) {
                            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                            boolean zonePush = p.getBoolean("alertZoneExit", true);
                            int zoneMode = p.getInt("zoneMode", 0); // 0=always,1=schedule only,2=record only
                            boolean inSchedule = isInSchedule(p);
                            if (zonePush && zoneMode != 2 && (zoneMode == 0 || inSchedule)) {
                                addAlert("geofence_exit", name, zid, lat, lng);
                            }
                            zoneInside.remove(zid);
                            if (p.getBoolean("triggerZoneExitRecord", true)) {
                                triggerQuickRecording("zone_exit");
                            }
                        }
                    }
                    FirebaseFirestore.getInstance().collection("devices").document(uid).update("zoneState", cur);
                });
    }

    private boolean isInSchedule(SharedPreferences p) {
        if (!p.getBoolean("scheduleEnabled", false)) return false;
        return inRecordWindow(p);
    }

    /** Müddəti bitmiş müvəqqəti blokları avtomatik açır. */
    private void expireTimedBlocks(SharedPreferences p) {
        try {
            long now = System.currentTimeMillis();
            java.util.List<String> expired = new java.util.ArrayList<>();
            for (String key : p.getAll().keySet()) {
                if (!key.startsWith("blockUntil_")) continue;
                long until = p.getLong(key, 0);
                if (until > 0 && now >= until) expired.add(key.substring("blockUntil_".length()));
            }
            for (String pkg : expired) {
                p.edit().remove("blockUntil_" + pkg).apply();
                applyBlock(pkg, false);
            }
        } catch (Exception ignored) {}
    }

    /** scheduleEnabled yoxlamadan yalnız saat aralığı + seçilmiş günlər. */
    private boolean inRecordWindow(SharedPreferences p) {
        try {
            int startMin = p.getInt("scheduleStartMin", 8 * 60);
            int endMin = p.getInt("scheduleEndMin", 17 * 60);
            int daysMask = p.getInt("scheduleDaysMask", 62); // Mon-Fri bits
            java.util.Calendar cal = java.util.Calendar.getInstance();
            int dow = cal.get(java.util.Calendar.DAY_OF_WEEK); // 1=Sun
            int bit = (dow == 1) ? 1 : (dow == 7 ? 64 : (1 << (dow - 1)));
            // dow: Sun=1, Mon=2, Tue=3, Wed=4, Thu=5, Fri=6, Sat=7 -> bits: Sun=1,Mon=2,Tue=4,Wed=8,Thu=16,Fri=32,Sat=64
            int mapBit = (dow == 1) ? 1 : (1 << (dow - 1));
            if ((daysMask & mapBit) == 0) return false;
            int nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
            return nowMin >= startMin && nowMin < endMin;
        } catch (Exception e) { return false; }
    }

    private void addAlert(String type, String zone, String zoneId, double lat, double lng) {
        Map<String, Object> a = new HashMap<>();
        a.put("type", type);
        a.put("zone", zone);
        a.put("zoneId", zoneId);
        a.put("lat", lat);
        a.put("lng", lng);
        a.put("ts", Timestamp.now());
        FirebaseFirestore.getInstance().collection("devices").document(uid).collection("alerts").add(a);
        // Telegram xəbərdarlığı (seçimli)
        try {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            boolean enabled = true;
            String text = null;
            switch (type) {
                case "sos": enabled = p.getBoolean("alertSos", true); text = "🆘 SOS! Uşaq təcili yardım istəyir. Məkan: " + lat + "," + lng; break;
                case "geofence_exit": enabled = p.getBoolean("alertZoneExit", true); text = "🚪 Zona çıxışı: " + zone + " (" + lat + "," + lng + ")"; break;
                case "geofence_enter": enabled = p.getBoolean("alertZoneEnter", true); text = "🏠 Zona girişi: " + zone; break;
                case "low_battery": enabled = p.getBoolean("alertBattery", true); text = "🔋 Batareya kritik həddədir"; break;
                case "loud_sound": enabled = p.getBoolean("alertLoud", true); text = "🔊 Yüksək səs eşidildi"; break;
                case "still": enabled = p.getBoolean("alertStill", true); text = "⚠ Hərəkətsizlik aşkarlandı"; break;
                case "data_warn": enabled = true; text = "📶 Mobil data aylıq limitin 90%-nə çatdı. Qalan günlər üçün qənaət lazımdır."; break;
                case "photo_taken": enabled = p.getBoolean("alertPhoto", true); text = "📷 Şəkil çəkildi"; break;
                case "video_taken": enabled = p.getBoolean("alertPhoto", true); text = "🎬 Video çəkildi"; break;
                case "audio_started": enabled = p.getBoolean("alertAudio", true); text = "🎙 Səs yazısı başladı"; break;
                case "audio_stopped": enabled = p.getBoolean("alertAudio", true); text = "⏹ Səs yazısı dayandı"; break;
                default: break;
            }
            if (enabled && text != null) TelegramNotifier.sendAsync(this, text);
        } catch (Exception ignored) {}
    }

    private double haversine(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371000.0;
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dphi = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lng2 - lng1);
        double a = Math.pow(Math.sin(dphi / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(dl / 2), 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    // ---------- Avtomatik tetiklər ----------

    private void checkStillness() {
        try {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            if (!p.getBoolean("alertStill", true)) {
                handler.postDelayed(this::checkStillness, 60000);
                return;
            }
            long threshold = p.getLong("stillMinutes", 30) * 60 * 1000L;
            if (threshold <= 0) threshold = STILL_THRESHOLD_MS;
            boolean activeHoursOnly = p.getBoolean("stillActiveOnly", true);
            boolean inActive = !activeHoursOnly || isInSchedule(p) || !p.getBoolean("scheduleEnabled", false);
            if (uid != null && lastLat != 0 && inActive && System.currentTimeMillis() - lastMovementMs > threshold && !stillAlertSent) {
                stillAlertSent = true;
                addAlert("still", "", "", lastLat, lastLng);
            }
        } catch (Exception ignored) {}
        handler.postDelayed(this::checkStillness, 60000);
    }

    private void checkBatteryTrigger() {
        try {
            int b = batteryPct();
            if (b >= 0 && b <= 15 && !isCharging() && !lowBatteryAlertSent) {
                lowBatteryAlertSent = true;
                addAlert("low_battery", "", "", lastLat, lastLng);
            } else if (b > 20) {
                lowBatteryAlertSent = false;
            }
        } catch (Exception ignored) {}
        handler.postDelayed(this::checkBatteryTrigger, 120000);
    }

    private void checkSchedule() {
        try {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            expireTimedBlocks(p); // müddəti bitmiş müvəqqəti blokları aç
            // Canlı səs açıqkən mikrofonu fon yazısı tutmasın.
            if (live != null && live.isAudioLive()) {
                handler.postDelayed(this::checkSchedule, 60000);
                return;
            }
            // Yazı rejimi: 0=əl ilə (avtomatik yox), 1=cədvəl (iş saatı), 2=daim.
            int mode = p.getInt("recordMode", p.getBoolean("scheduleEnabled", false) ? 1 : 0);
            if (mode == 0) {
                handler.postDelayed(this::checkSchedule, 60000);
                return;
            }
            boolean should = (mode == 2) || inRecordWindow(p); // daim, yaxud cədvəl pəncərəsi
            if (should && !recorderRunning && !audioActive) {
                startRecordingInternal(mode == 2 ? "continuous" : "schedule");
            } else if (!should && recorderRunning && audioActive) {
                stopRecordingInternal("schedule_end");
            }
        } catch (Exception ignored) {}
        handler.postDelayed(this::checkSchedule, 60000);
    }

    private void checkLoudness() {
        try {
            if (recorder == null || !recorderRunning) return;
            int amp = 0;
            try { amp = recorder.getMaxAmplitude(); } catch (Exception ignored) {}
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            int sens = p.getInt("loudSensitivity", 1); // 0=low,1=medium,2=high
            int thr = sens == 0 ? 26000 : sens == 2 ? 16000 : LOUD_THRESHOLD;
            if (amp >= thr && !loudAlertSentThisHour) {
                loudAlertSentThisHour = true;
                addAlert("loud_sound", "", "", lastLat, lastLng);
            }
        } catch (Exception ignored) {}
    }

    private void triggerQuickRecording(String reason) {
        // Qısa sürətli yazı: yalnız yerli saxlama (bulud olmadan 10 dəq)
        if (recorderRunning) return;
        startRecordingInternal(reason);
        handler.postDelayed(() -> {
            if (recorderRunning) stopRecordingInternal(reason + "_end");
        }, 10 * 60 * 1000L);
    }

    // ---------- Səs yazısı (1 saatlıq fayllar, 1 dəqiqəlik seqmentlər) ----------

    private boolean hasMicPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void startRecordingInternal(String reason) {
        synchronized (mediaLock) {
            if (recorderRunning) return;
            if (live != null && live.isAudioLive()) return; // canlı səs mikrofonu tutub
            if (!hasMicPermission()) {
                updateMediaStatus("Mikrofon icazəsi yoxdur");
                return;
            }
            promoteForeground();
            stopRequested = false;
            hourStartMs = System.currentTimeMillis();
            segmentStartMs = hourStartMs;
            loudAlertSentThisHour = false;
            audioStartedAt = hourStartMs;
            audioActive = true;
            audioFileName = null;
            try {
                startSegmentInternal();
            } catch (Exception e) {
                audioActive = false;
                updateMediaStatus("Yazı başladıla bilmədi: " + e.getMessage());
                return;
            }
            showMediaNotification();
            updateMediaStatus("recording");
            try {
                Map<String, Object> a = new HashMap<>();
                a.put("type", "audio_started");
                a.put("ts", Timestamp.now());
                FirebaseFirestore.getInstance().collection("devices").document(uid).collection("alerts").add(a);
            } catch (Exception ignored) {}
        }
    }

    private void startSegmentInternal() throws Exception {
        long now = System.currentTimeMillis();
        long hourElapsed = now - hourStartMs;
        int hourIndex = (int) (hourElapsed / HOURLY_MS);
        String datePart = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(hourStartMs));
        String timePart = new SimpleDateFormat("HHmmss", Locale.US).format(new Date(now));
        String baseName = "proguard_" + datePart + "_" + timePart;
        if (audioFileName == null) {
            audioFileName = baseName + "_h" + hourIndex + ".m4a";
        }
        currentTempFile = new File(getCacheDir(), baseName + ".m4a.tmp");
        if (currentTempFile.exists()) currentTempFile.delete();
        currentTempFile.createNewFile();

        recorder = new MediaRecorder();
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        recorder.setAudioSamplingRate(16000);
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        int quality = p.getInt("audioQuality", 1); // 0=economy,1=standard,2=high
        int bitrate = quality == 0 ? 32000 : quality == 2 ? 128000 : 64000;
        recorder.setAudioEncodingBitRate(bitrate);
        recorder.setOutputFile(currentTempFile.getAbsolutePath());
        recorder.prepare();
        recorder.start();
        recorderRunning = true;
        segmentStartMs = now;
    }

    private void rollSegment() {
        synchronized (mediaLock) {
            if (!recorderRunning || stopRequested) return;
            long now = System.currentTimeMillis();
            if (now - segmentStartMs < SEGMENT_MS) return;
            try {
                stopRecorderInternal();
                if (stopRequested) return;
                // Seqmenti MediaStore-a köçür (saatlıq fayl kimi yenilənir)
                if (currentTempFile != null && currentTempFile.exists() && currentTempFile.length() > 0) {
                    String name = audioFileName != null ? audioFileName :
                            "proguard_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(new Date()) + ".m4a";
                    try {
                        Uri uri = MediaRepo.importAudioFromFile(this, currentTempFile, name);
                        try { currentTempFile.delete(); } catch (Exception ignored) {}
                        pushMediaList();
                        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                        if (p.getBoolean("driveAutoUpload", false)) DriveUploader.uploadPending(this);
                    } catch (Exception ignored) {}
                }
                long hourElapsed = now - hourStartMs;
                if (hourElapsed >= HOURLY_MS) {
                    // Yeni saatlıq fayl başlayır
                    hourStartMs = now;
                    loudAlertSentThisHour = false;
                    audioFileName = null;
                }
                startSegmentInternal();
            } catch (Exception e) {
                recorderRunning = false;
                updateMediaStatus("Yazı xətası: " + e.getMessage());
            }
        }
    }

    private void stopRecorderInternal() {
        try {
            if (recorder != null) {
                try { recorder.stop(); } catch (Exception ignored) {}
                try { recorder.reset(); } catch (Exception ignored) {}
                try { recorder.release(); } catch (Exception ignored) {}
                recorder = null;
            }
        } catch (Exception ignored) {}
        recorderRunning = false;
    }

    private void stopRecordingInternal(String reason) {
        synchronized (mediaLock) {
            if (!audioActive && !recorderRunning) return;
            stopRequested = true;
            try { stopRecorderInternal(); } catch (Exception ignored) {}
            if (currentTempFile != null && currentTempFile.exists() && currentTempFile.length() > 0) {
                String name = audioFileName != null ? audioFileName :
                        "proguard_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(new Date()) + ".m4a";
                try {
                    MediaRepo.importAudioFromFile(this, currentTempFile, name);
                    try { currentTempFile.delete(); } catch (Exception ignored) {}
                } catch (Exception ignored) {}
            }
            audioActive = false;
            audioFileName = null;
            hideMediaNotification();
            updateMediaStatus("stopped");
            try {
                Map<String, Object> a = new HashMap<>();
                a.put("type", "audio_stopped");
                a.put("ts", Timestamp.now());
                FirebaseFirestore.getInstance().collection("devices").document(uid).collection("alerts").add(a);
                SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                if (p.getBoolean("alertAudio", true)) TelegramNotifier.sendAsync(this, "⏹ Səs yazısı dayandı");
            } catch (Exception ignored) {}
            SharedPreferences p2 = getSharedPreferences(PREFS, MODE_PRIVATE);
            if (p2.getBoolean("driveAutoUpload", false)) DriveUploader.uploadPending(this);
        }
    }

    private void updateMediaStatus(String status) {
        try {
            if (uid == null) return;
            Map<String, Object> m = new HashMap<>();
            m.put("audioStatus", status);
            m.put("audioUpdatedAt", Timestamp.now());
            if ("recording".equals(status)) {
                m.put("audioStartedAt", Timestamp.now());
                if (audioFileName != null) m.put("audioFileName", audioFileName);
            }
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
        } catch (Exception ignored) {}
    }

    private void showMediaNotification() {
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("quietNotification", false)) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification n = new NotificationCompat.Builder(this, MEDIA_CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_call)
                    .setContentTitle("Pro Guard — səs yazısı aktivdir")
                    .setContentText("Yazı telefonun Android/media/ProGuard qovluğunda saxlanılır. Dayandırmaq üçün tətbiqi aç.")
                    .setOngoing(true)
                    .setCategory(NotificationCompat.CATEGORY_SERVICE)
                    .build();
            nm.notify(MEDIA_NOTIFICATION_ID, n);
        } catch (Exception ignored) {}
    }

    private void hideMediaNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(MEDIA_NOTIFICATION_ID);
        } catch (Exception ignored) {}
    }

    // ---------- Şəkil ----------

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void capturePhotoInternal(String which) {
        if (!hasCameraPermission()) {
            updateMediaStatus("Kamera icazəsi yoxdur");
            return;
        }
        promoteForeground();
        boolean front = "front".equals(which);
        CameraHelper.capture(this, front, new CameraHelper.Callback() {
            @Override public void onPhoto(byte[] jpeg) {
                try {
                    String name = "proguard_photo_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(new Date()) + (front ? "_front" : "_back") + ".jpg";
                    File tmp = new File(getCacheDir(), name);
                    try (FileOutputStream fos = new FileOutputStream(tmp)) { fos.write(jpeg); }
                    Uri uri = MediaRepo.importImageFromFile(LocationService.this, tmp, name);
                    try { tmp.delete(); } catch (Exception ignored) {}
                    if (uid != null) {
                        Map<String, Object> m = new HashMap<>();
                        m.put("lastPhotoFile", name);
                        m.put("lastPhotoAt", Timestamp.now());
                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                        Map<String, Object> a = new HashMap<>();
                        a.put("type", "photo_taken");
                        a.put("ts", Timestamp.now());
                        FirebaseFirestore.getInstance().collection("devices").document(uid).collection("alerts").add(a);
                    }
                    SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                    if (p.getBoolean("alertPhoto", true)) TelegramNotifier.sendAsync(LocationService.this, "📷 Şəkil çəkildi: " + name);
                    if (p.getBoolean("driveAutoUpload", false)) DriveUploader.uploadPending(LocationService.this);
                } catch (Exception e) {
                    updateMediaStatus("Şəkil saxlanmadı: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                updateMediaStatus("Şəkil xətası: " + message);
            }
        });
    }

    private void captureVideoInternal(String which, int seconds) {
        captureVideoInternal(which, seconds, false);
    }

    private void captureVideoInternal(String which, int seconds, boolean compact) {
        if (!hasCameraPermission()) {
            updateMediaStatus("Kamera icazəsi yoxdur");
            return;
        }
        promoteForeground();
        boolean front = "front".equals(which);
        CameraHelper.captureVideo(this, front, seconds, compact, new CameraHelper.VideoCallback() {
            @Override public void onVideo(byte[] mp4) {
                try {
                    String name = "proguard_video_" + new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(new Date()) + (front ? "_front" : "_back") + ".mp4";
                    File tmp = new File(getCacheDir(), name);
                    try (FileOutputStream fos = new FileOutputStream(tmp)) { fos.write(mp4); }
                    Uri uri = MediaRepo.importVideoFromFile(LocationService.this, tmp, name);
                    try { tmp.delete(); } catch (Exception ignored) {}
                    if (uid != null) {
                        Map<String, Object> m = new HashMap<>();
                        m.put("lastVideoFile", name);
                        m.put("lastVideoAt", Timestamp.now());
                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                        Map<String, Object> a = new HashMap<>();
                        a.put("type", "video_taken");
                        a.put("ts", Timestamp.now());
                        FirebaseFirestore.getInstance().collection("devices").document(uid).collection("alerts").add(a);
                    }
                    SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
                    if (p.getBoolean("alertPhoto", true)) TelegramNotifier.sendAsync(LocationService.this, "🎬 Video çəkildi: " + name);
                    if (p.getBoolean("driveAutoUpload", false)) DriveUploader.uploadPending(LocationService.this);
                } catch (Exception e) {
                    updateMediaStatus("Video saxlanmadı: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                updateMediaStatus("Video xətası: " + message);
            }
        });
    }

    // ---------- Əmrlər ----------

    private void handleCommand(String cmd, String payload) {
        switch (cmd) {
            case "locate":
                try {
                    fused.getLastLocation().addOnSuccessListener(loc -> {
                        if (loc != null) pushLocation(loc);
                    });
                } catch (Exception ignored) {}
                break;
            case "ring":
                try {
                    android.media.Ringtone rt = RingtoneManager.getRingtone(this,
                            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
                    if (rt != null) {
                        rt.play();
                        handler.postDelayed(() -> { try { rt.stop(); } catch (Exception ignored) {} }, 8000);
                    }
                } catch (Exception ignored) {}
                break;
            case "lock":
                try {
                    android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
                    android.content.ComponentName cn = new android.content.ComponentName(this, ProGuardAdminReceiver.class);
                    if (dpm != null && dpm.isAdminActive(cn)) {
                        dpm.lockNow();
                        writeServiceStatus("Administrator aktiv. Telefon kilidləndi.", null);
                    } else {
                        writeServiceStatus("Administrator yoxdur. Uşaq telefonunda qorumanı aç.", "Administrator aktiv deyil");
                    }
                } catch (Exception e) {
                    writeServiceStatus("Kilid alınmadı", e.getMessage());
                }
                break;
            case "block":
                if (!payload.isEmpty()) {
                    // payload: "pkg" (müddətsiz) və ya "pkg|dəqiqə" (müddətli blok)
                    String pkg = payload;
                    long untilMs = 0;
                    int bar = payload.indexOf('|');
                    if (bar > 0) {
                        pkg = payload.substring(0, bar).trim();
                        try {
                            long mins = Long.parseLong(payload.substring(bar + 1).trim());
                            if (mins > 0) untilMs = System.currentTimeMillis() + mins * 60000L;
                        } catch (Exception ignored) {}
                    }
                    SharedPreferences bp = getSharedPreferences(PREFS, MODE_PRIVATE);
                    if (untilMs > 0) bp.edit().putLong("blockUntil_" + pkg, untilMs).apply();
                    else bp.edit().remove("blockUntil_" + pkg).apply();
                    applyBlock(pkg, true);
                }
                break;
            case "unblock":
                if (!payload.isEmpty()) {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove("blockUntil_" + payload).apply();
                    applyBlock(payload, false);
                }
                break;
            case "unblock_settings":
                applyBlock("com.android.settings", false);
                applyBlock("com.samsung.android.settings", false);
                applyBlock("com.android.settings.intelligence", false);
                writeServiceStatus("Ayar bloku götürüldü", null);
                break;
            case "hide_icon":
                IconHider.setHidden(this, true);
                writeServiceStatus("İkon söndü. Ana ekranda basılı saxla və Sil vur.", null);
                break;
            case "show_icon":
                IconHider.setHidden(this, false);
                writeServiceStatus("İkon göstərildi", null);
                break;
            case "open_app":
                IconHider.setHidden(this, false);
                try {
                    Intent open = new Intent(this, MainActivity.class);
                    open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(open);
                } catch (Exception ignored) {}
                writeServiceStatus("Proqram açıldı", null);
                break;
            case "quiet_notification":
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("quietNotification", true).apply();
                refreshStatusNotification();
                hideMediaNotification();
                writeServiceStatus("Bildiriş sakitdir", null);
                break;
            case "show_notification":
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("quietNotification", false).apply();
                refreshStatusNotification();
                writeServiceStatus("Bildiriş görsənir", null);
                break;
            case "start_audio":
                startRecordingInternal("remote");
                break;
            case "stop_audio":
                stopRecordingInternal("remote");
                break;
            case "take_photo":
                capturePhotoInternal(payload == null ? "" : payload.trim());
                break;
            case "start_live_audio":
                if (!hasMicPermission()) {
                    writeServiceStatus(null, "Canlı səs üçün mikrofon icazəsi yoxdur");
                    break;
                }
                // Mikrofon tək istifadəlidir: fon yazısı işləyirsə, canlı səs üçün onu dayandır.
                // Canlı bitəndən sonra checkSchedule (60s) rejimə görə yazını özü bərpa edir.
                if (recorderRunning) stopRecordingInternal("live_audio");
                promoteForeground();
                live().startAudio();
                break;
            case "stop_live_audio":
                if (live != null) live.stopAudio();
                break;
            case "start_live_video":
                if (!hasCameraPermission()) {
                    writeServiceStatus(null, "Canlı şəkil üçün kamera icazəsi yoxdur");
                    break;
                }
                if (live != null && live.isVideoLive()) live.stopVideo();
                promoteForeground();
                live().startVideo(payload != null && payload.contains("front"));
                break;
            case "stop_live_video":
                if (live != null) live.stopVideo();
                break;
            case "take_video": {
                String p = payload == null ? "" : payload.trim();
                String which = "back";
                int secs = 0;
                boolean secsGiven = false;
                if (!p.isEmpty()) {
                    String[] parts = p.split(":");
                    if (parts.length > 0 && !parts[0].isEmpty()) which = parts[0].trim();
                    if (parts.length > 1) {
                        try { secs = Integer.parseInt(parts[1].trim()); secsGiven = true; } catch (Exception ignored) {}
                    }
                }
                if (!secsGiven || secs <= 0) secs = getSharedPreferences(PREFS, MODE_PRIVATE).getInt("videoSeconds", 10);
                if (secs <= 0) secs = 10;
                boolean compact = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("backupCompressVideo", false);
                captureVideoInternal(which, secs, compact);
                break;
            }
            case "upload_range": {
                long fromMs = 0L;
                long toMs = Long.MAX_VALUE;
                String kind = "";
                try {
                    String[] parts = payload == null ? new String[0] : payload.split("\\|");
                    if (parts.length > 0 && !parts[0].isEmpty()) fromMs = Long.parseLong(parts[0].trim());
                    if (parts.length > 1 && !parts[1].isEmpty()) toMs = Long.parseLong(parts[1].trim());
                    if (parts.length > 2) kind = parts[2].trim();
                } catch (Exception ignored) {}
                final long fromFinal = fromMs;
                final long toFinal = toMs;
                final String kindFinal = kind;
                new Thread(() -> uploadWindow(fromFinal, toFinal, kindFinal), "proguard-range").start();
                break;
            }
            case "upload_drive": {
                String fname = payload == null ? "" : payload.trim();
                if (!fname.isEmpty()) {
                    // Tək faylı yüklə (Admin-dən seçilən)
                    new Thread(() -> {
                        try {
                            if (!DriveUploader.hasDriveAccess(LocationService.this)) return;
                            // Audio, şəkil və videonu axtar
                            java.util.List<MediaRepo.MediaItem> all = new java.util.ArrayList<>();
                            all.addAll(MediaRepo.listMedia(LocationService.this, 0));
                            all.addAll(MediaRepo.listMedia(LocationService.this, 1));
                            all.addAll(MediaRepo.listMedia(LocationService.this, 2));
                            for (MediaRepo.MediaItem item : all) {
                                if (fname.equals(item.name)) {
                                    String mime = item.name.toLowerCase().endsWith(".jpg") ? MediaRepo.imageMimeFor(item.name)
                                            : item.name.toLowerCase().endsWith(".mp4") ? MediaRepo.videoMimeFor(item.name)
                                            : MediaRepo.audioMimeFor(item.name);
                                    String id = DriveUploader.uploadMediaUri(LocationService.this, item.uri, item.name, mime);
                                    if (uid != null) {
                                        Map<String, Object> m = new HashMap<>();
                                        m.put("lastDriveFile", item.name);
                                        m.put("lastDriveId", id);
                                        m.put("lastDriveAt", Timestamp.now());
                                        String fid = null;
                                        try { fid = DriveUploader.getFolderId(LocationService.this); } catch (Exception ignored) {}
                                        if (fid != null) m.put("driveFolderId", fid);
                                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                                    }
                                    break;
                                }
                            }
                        } catch (Exception ignored) {}
                    }, "proguard-drive-one").start();
                } else {
                    DriveUploader.uploadPending(this);
                }
                break;
            }
            case "fetch_audio": {
                // Səsi Firebase Storage-a yükləyib yüklənmə linkini Firestore-a yazır (admin proqram içində dinləsin — Drive lazım deyil).
                final String fname = payload == null ? "" : payload.trim();
                if (!fname.isEmpty() && uid != null) {
                    new Thread(() -> {
                        try {
                            android.net.Uri target = null;
                            for (MediaRepo.MediaItem item : MediaRepo.listMedia(LocationService.this, 0)) {
                                if (fname.equals(item.name)) { target = item.uri; break; }
                            }
                            if (target == null) {
                                Map<String, Object> m = new HashMap<>();
                                m.put("fetchAudioName", fname);
                                m.put("fetchAudioUrl", "");
                                m.put("fetchAudioError", "Səs faylı tapılmadı");
                                FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                                return;
                            }
                            com.google.firebase.storage.StorageReference ref =
                                    com.google.firebase.storage.FirebaseStorage.getInstance()
                                            .getReference("devices/" + uid + "/audio/" + fname);
                            ref.putFile(target).continueWithTask(t -> {
                                if (!t.isSuccessful() && t.getException() != null) throw t.getException();
                                return ref.getDownloadUrl();
                            }).addOnSuccessListener(url -> {
                                Map<String, Object> m = new HashMap<>();
                                m.put("fetchAudioName", fname);
                                m.put("fetchAudioUrl", url.toString());
                                m.put("fetchAudioError", "");
                                m.put("fetchAudioAt", Timestamp.now());
                                FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                            }).addOnFailureListener(e -> {
                                Map<String, Object> m = new HashMap<>();
                                m.put("fetchAudioName", fname);
                                m.put("fetchAudioUrl", "");
                                m.put("fetchAudioError", "Yüklənmədi: " + e.getMessage());
                                FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                            });
                        } catch (Exception e) {
                            try {
                                Map<String, Object> m = new HashMap<>();
                                m.put("fetchAudioName", fname);
                                m.put("fetchAudioUrl", "");
                                m.put("fetchAudioError", "Xəta: " + e.getMessage());
                                FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                            } catch (Exception ignored) {}
                        }
                    }, "proguard-fetch-audio").start();
                }
                break;
            }
            case "refresh_media":
                pushMediaList();
                break;
            case "delete_media": {
                String names = payload == null ? "" : payload;
                new Thread(() -> {
                    try {
                        java.util.Set<String> want = new java.util.HashSet<>();
                        for (String n : names.split("\\|")) {
                            if (!n.trim().isEmpty()) want.add(n.trim());
                        }
                        if (want.isEmpty()) return;
                        java.util.List<MediaRepo.MediaItem> all = new java.util.ArrayList<>();
                        all.addAll(MediaRepo.listMedia(LocationService.this, 0));
                        all.addAll(MediaRepo.listMedia(LocationService.this, 1));
                        all.addAll(MediaRepo.listMedia(LocationService.this, 2));
                        for (MediaRepo.MediaItem item : all) {
                            if (item.name != null && want.contains(item.name)) MediaRepo.deleteItem(LocationService.this, item.uri);
                        }
                        pushMediaList();
                    } catch (Exception ignored) {}
                }, "proguard-delete").start();
                break;
            }
            case "backup_now": {
                try {
                    SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                    if (payload != null && !payload.isEmpty()) {
                        for (String pair : payload.split(";")) {
                            String[] kv = pair.split("=", 2);
                            if (kv.length != 2) continue;
                            String k = kv[0].trim();
                            String v = kv[1].trim();
                            if ("true".equals(v) || "false".equals(v)) e.putBoolean(k, Boolean.parseBoolean(v));
                            else e.putString(k, v);
                        }
                    }
                    e.commit();
                } catch (Exception ignored) {}
                DriveUploader.uploadBackup(this);
                break;
            }
            case "set_settings": {
                // payload: key=value;key=value
                try {
                    SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
                    String blockName = "";
                    if (payload != null && !payload.isEmpty()) {
                        for (String pair : payload.split(";")) {
                            String[] kv = pair.split("=", 2);
                            if (kv.length != 2) continue;
                            String k = kv[0].trim();
                            String v = kv[1].trim();
                            if ("scheduleStart".equals(k)) { e.putInt("scheduleStartMin", clockToMin(v)); continue; }
                            if ("scheduleEnd".equals(k)) { e.putInt("scheduleEndMin", clockToMin(v)); continue; }
                            if ("blockApp".equals(k)) { blockName = v; continue; }
                            if ("true".equals(v) || "false".equals(v)) e.putBoolean(k, Boolean.parseBoolean(v));
                            else {
                                try { e.putInt(k, Integer.parseInt(v)); }
                                catch (Exception ex) { try { e.putLong(k, Long.parseLong(v)); } catch (Exception ex2) { e.putString(k, v); } }
                            }
                        }
                    }
                    e.commit();
                    if (!blockName.isEmpty()) {
                        String pkg = findPackage(blockName);
                        if (pkg == null) writeServiceStatus(null, "Proqram tapılmadı: " + blockName);
                        else applyBlock(pkg, true);
                    }
                    pushMediaList();
                } catch (Exception ignored) {}
                break;
            }
            case "sync_gallery":
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("galleryVisible", true).apply();
                pushMediaList();
                if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("galleryAuto", false)) uploadNewGallery();
                writeServiceStatus("Qalereya yoxlanır", null);
                break;
        }
    }

    private void uploadNewGallery() {
        new Thread(() -> {
            try {
                if (!DriveUploader.hasDriveAccess(this)) return;
                if (!DataMeter.canUploadNow(this, false)) return; // Wi-Fi gözlə / aylıq limit
                java.util.Set<String> done = DriveUploader.uploadedNames(this);
                int sent = 0;
                for (MediaRepo.MediaItem item : MediaRepo.listCameraGallery(this)) {
                    if (item.name == null || done.contains(item.name) || sent >= 5) continue;
                    String id = DriveUploader.uploadMediaUri(this, item.uri, item.name, MediaRepo.imageMimeFor(item.name));
                    DataMeter.recordBytes(this, item.size);
                    DriveUploader.remember(this, item.name);
                    DriveUploader.noteUpload(this, item.name, id, "photo");
                    sent++;
                }
                if (sent > 0) writeServiceStatus(sent + " qalereya şəkli Drive-a getdi.", null);
            } catch (Exception e) {
                writeServiceStatus("Qalereya yüklənmədi", e.getMessage());
            }
        }, "proguard-gallery").start();
    }

    private void applyBlock(String pkg, boolean blocked) {
        try {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            java.util.Set<String> set = AppBlockerService.copyBlocked(prefs);
            if (blocked) set.add(pkg); else set.remove(pkg);
            prefs.edit().putStringSet("blockedPkgs", set).commit();
            writeServiceStatus(blocked ? "Bağlandı: " + pkg : "Açıldı: " + pkg, null);
            android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            if (dpm == null) return;
            android.content.ComponentName admin = new android.content.ComponentName(this, ProGuardAdminReceiver.class);
            boolean isOwner = dpm.isDeviceOwnerApp(getPackageName()) || dpm.isProfileOwnerApp(getPackageName());
            if (!isOwner) return;
            dpm.setApplicationHidden(admin, pkg, blocked);
        } catch (Exception ignored) {}
    }


    /** Telefonda olan son media fayllarının siyahısını Admin üçün Firestore-a yazır. */
    private void pushMediaList() {
        new Thread(() -> {
            try {
                if (uid == null) return;
                List<MediaRepo.MediaItem> all = new ArrayList<>();
                all.addAll(MediaRepo.listMedia(LocationService.this, 0));
                all.addAll(MediaRepo.listMedia(LocationService.this, 1));
                all.addAll(MediaRepo.listMedia(LocationService.this, 2));
                // Ən yenilər başda olsun (dateAdded DESC)
                all.sort((a, b) -> Long.compare(b.dateAddedSec, a.dateAddedSec));
                List<MediaRepo.MediaItem> picked = new ArrayList<>();
                int own = 0, cam = 0;
                for (MediaRepo.MediaItem it : all) {
                    boolean gallery = it.name != null && it.name.startsWith("cam_");
                    if (gallery) { if (cam >= 25) continue; cam++; }
                    else { if (own >= 25) continue; own++; }
                    picked.add(it);
                }
                List<Map<String, Object>> items = new ArrayList<>();
                for (MediaRepo.MediaItem it : picked) {
                    if (it.name == null) continue;
                    Map<String, Object> m = new HashMap<>();
                    m.put("name", it.name);
                    m.put("size", it.size);
                    m.put("dateAdded", it.dateAddedSec);
                    String lower = it.name.toLowerCase(Locale.US);
                    String kind = lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ? "photo"
                            : lower.endsWith(".mp4") ? "video" : "audio";
                    m.put("kind", kind);
                    String category = "audio";
                    if ("video".equals(kind)) category = "video";
                    else if ("photo".equals(kind)) {
                        if (lower.contains("screen")) category = "screenshot";
                        else if (lower.contains("unlock")) category = "unlock";
                        else if (lower.contains("proguard_photo") || lower.contains("command")) category = "command";
                        else category = "camera";
                    }
                    m.put("category", category);
                    items.add(m);
                }
                Map<String, Object> data = new HashMap<>();
                data.put("mediaList", items);
                data.put("mediaListUpdatedAt", Timestamp.now());
                FirebaseFirestore.getInstance().collection("devices").document(uid).update(data);
            } catch (Exception ignored) {}
        }, "proguard-medialist").start();
    }


    private volatile String lastError = null;

    /** Xidmət statusunu Admin-də göstərmək üçün cihaz sənədinə yazır. */
    private void writeServiceStatus(String status, String error) {
        try {
            if (uid == null) return;
            if (error != null) lastError = error;
            if (error != null) commandResult = error;
            else if (status != null) commandResult = status;
            Map<String, Object> m = new HashMap<>();
            m.put("serviceStatus", status != null ? status : "Xidmət işləyir");
            m.put("serviceUpdatedAt", Timestamp.now());
            if (error != null) m.put("locationError", error);
            else if (lastError == null) m.put("locationError", "");
            m.put("battery", batteryPct());
            m.put("lastSeen", Timestamp.now());
            m.put("online", true);
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
        } catch (Exception ignored) {}
    }

    /** Fused onLocationResult onsuz da 30s-də bir məkan göndərir; bu, yalnız uzun fasilə
     *  üçün ehtiyat nəbzdir. Hər 5 dəqiqə bir — HIGH_ACCURACY çağırışını ikiqat batareya
     *  sərfindən qoruyur. */
    private void forcedLocationLoop() {
        forceLocationPush("periodic");
        handler.postDelayed(this::forcedLocationLoop, 5 * 60 * 1000L);
    }

    private void forceLocationPush(String reason) {
        try {
            if (fused == null) return;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                    && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                writeServiceStatus(null, "Məkan icazəsi yoxdur");
                return;
            }
            CancellationTokenSource cts = new CancellationTokenSource();
            fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                    .addOnSuccessListener(loc -> {
                        if (loc != null) pushLocation(loc);
                        else {
                            // Son məlum məkanı fallback kimi göndər
                            try {
                                fused.getLastLocation().addOnSuccessListener(last -> {
                                    if (last != null) pushLocation(last);
                                    else writeServiceStatus(null, "Məkan alına bilmədi (GPS açıqdır?)");
                                }).addOnFailureListener(e -> writeServiceStatus(null, "Məkan alına bilmədi: " + e.getMessage()));
                            } catch (Exception e) { writeServiceStatus(null, "Məkan xətası: " + e.getMessage()); }
                        }
                    })
                    .addOnFailureListener(e -> writeServiceStatus(null, "Məkan alına bilmədi: " + e.getMessage()));
        } catch (Exception e) {
            writeServiceStatus(null, "Məkan xətası: " + e.getMessage());
        }
    }

    /** 45 saniyədə bir Admin-ə 'canlıyam' yazır (batareya + status). */
    private boolean deviceAdminOn() {
        try {
            android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            if (dpm == null) return false;
            return dpm.isAdminActive(new android.content.ComponentName(this, ProGuardAdminReceiver.class));
        } catch (Exception e) {
            return false;
        }
    }

    private final Runnable purgeLoop = new Runnable() {
        @Override public void run() {
            purgeOldMedia();
            handler.postDelayed(this, 10 * 60 * 1000L);
        }
    };

    private void uploadWindow(long fromMs, long toMs, String kind) {
        if (!DriveUploader.hasDriveAccess(this)) {
            writeServiceStatus("Drive qoşulmayıb. Child-da Google Drive-ı qoş.", "Drive yoxdur");
            return;
        }
        int only = "audio".equals(kind) ? 0 : "photo".equals(kind) ? 1 : "video".equals(kind) ? 2 : -1;
        int sent = 0;
        try {
            for (int type = 0; type <= 2; type++) {
                if (only >= 0 && type != only) continue;
                for (MediaRepo.MediaItem item : MediaRepo.listMedia(this, type)) {
                    if (item.name == null || item.uri == null) continue;
                    long sec = item.dateAddedSec;
                    long ms = sec > 10_000_000_000L ? sec : sec * 1000L;
                    if (ms <= 0 || ms < fromMs || ms > toMs) continue;
                    String low = item.name.toLowerCase();
                    String mime = low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") ? MediaRepo.imageMimeFor(item.name)
                            : low.endsWith(".mp4") ? MediaRepo.videoMimeFor(item.name)
                            : MediaRepo.audioMimeFor(item.name);
                    String id = DriveUploader.uploadMediaUri(this, item.uri, item.name, mime);
                    sent++;
                    if (uid != null && id != null) {
                        Map<String, Object> m = new HashMap<>();
                        m.put("lastDriveFile", item.name);
                        m.put("lastDriveId", id);
                        m.put("lastDriveAt", Timestamp.now());
                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                    }
                }
            }
        } catch (Exception e) {
            writeServiceStatus("Aralıq yüklənmədi", e.getMessage());
            return;
        }
        writeServiceStatus(sent + " fayl Drive-a getdi.", null);
    }

    private void purgeOldMedia() {
        android.content.SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        int days = p.getInt("audioDeleteDays", p.getBoolean("audioMonthDelete", false) ? 30 : 0);
        if (days <= 0) return;
        if (DriveUploader.hasDriveAccess(this)) {
            try { DriveUploader.uploadPending(this); } catch (Exception ignored) {}
        }
        final long cutoff = System.currentTimeMillis() / 1000L - days * 24L * 3600L;
        new Thread(() -> {
            int removed = 0;
            try {
                for (MediaRepo.MediaItem item : MediaRepo.listMedia(LocationService.this, 0)) {
                    if (item.dateAddedSec > 0 && item.dateAddedSec < cutoff) {
                        MediaRepo.deleteItem(LocationService.this, item.uri);
                        removed++;
                    }
                }
            } catch (Exception ignored) {}
            if (removed > 0) writeServiceStatus(days + " gündən köhnə " + removed + " səs silindi.", null);
        }, "proguard-purge").start();
    }

    private static int clockToMin(String v) {
        try {
            String[] p = v.split(":");
            int h = Integer.parseInt(p[0].trim());
            int m = p.length > 1 ? Integer.parseInt(p[1].trim()) : 0;
            if (h < 0 || h > 23 || m < 0 || m > 59) return 8 * 60;
            return h * 60 + m;
        } catch (Exception e) { return 8 * 60; }
    }

    private String findPackage(String name) {
        String q = name.trim().toLowerCase(java.util.Locale.US);
        if (q.isEmpty()) return null;
        if (q.contains(".")) {
            try {
                getPackageManager().getApplicationInfo(name.trim(), 0);
                return name.trim();
            } catch (Exception ignored) {}
        }
        try {
            android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            java.util.List<android.app.usage.UsageStats> stats = usm.queryUsageStats(
                    android.app.usage.UsageStatsManager.INTERVAL_DAILY, now - 7L * 24L * 3600L * 1000L, now);
            if (stats == null) return null;
            for (android.app.usage.UsageStats s : stats) {
                String pkg = s.getPackageName();
                if (pkg == null) continue;
                String label = pkg;
                try {
                    label = String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)));
                } catch (Exception ignored) {}
                if (label.toLowerCase(java.util.Locale.US).contains(q) || pkg.toLowerCase(java.util.Locale.US).contains(q)) return pkg;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void statusHeartbeat() {
        writeServiceStatus(deviceAdminOn() ? "Administrator aktiv. Xidmət işləyir." : "Administrator yoxdur. Xidmət işləyir.", null);
        pushDataUsage();
        handler.postDelayed(this::statusHeartbeat, 45000);
    }

    /** Aylıq mobil-data istifadəsini Admin-də göstərmək üçün cihaz sənədinə yazır + limit xəbərdarlığı. */
    private void pushDataUsage() {
        try {
            if (uid == null) return;
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            long used = DataMeter.usedBytes(this);
            Map<String, Object> m = new HashMap<>();
            m.put("dataMonth", DataMeter.currentMonth());
            m.put("dataUsedMB", Math.round(used / (1024.0 * 1024.0)));
            m.put("dataCapMB", p.getInt("dataCapMB", DataMeter.DEFAULT_CAP_MB));
            m.put("uploadWifiOnly", p.getBoolean("uploadWifiOnly", true));
            m.put("netWifi", DataMeter.isWifi(this));
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
            if (DataMeter.shouldWarn(this)) {
                DataMeter.markWarned(this);
                addAlert("data_warn", "", "", lastLat, lastLng);
            }
        } catch (Exception ignored) {}
    }

    private LiveStreamer live() {
        if (live == null) live = new LiveStreamer(this);
        return live;
    }

    @Override public void onDestroy() {
        try { if (commandReg != null) commandReg.remove(); } catch (Exception ignored) {}
        commandReg = null;
        try { if (live != null) live.release(); } catch (Exception ignored) {}
        live = null;
        handler.removeCallbacksAndMessages(null);
        try { synchronized (mediaLock) { stopRequested = true; stopRecorderInternal(); } } catch (Exception ignored) {}
        if (callback != null && fused != null) fused.removeLocationUpdates(callback);
        running = false;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
