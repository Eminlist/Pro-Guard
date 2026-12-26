package com.proguard.child;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Görünən foreground xidməti: məkan + batareya + statistikanı Firestore-a göndərir,
 * valideynin locate/ring/block əmrlərini icra edir, zona giriş/çıxışını yoxlayır.
 */
public class LocationService extends Service {
    private static final String CHANNEL = "proguard_location";
    private static final int NOTIFICATION_ID = 4102;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FusedLocationProviderClient fused;
    private LocationCallback callback;
    private String uid;
    private boolean running = false;
    private long lastUsageSent = 0;

    private final Runnable pollCommands = new Runnable() {
        @Override public void run() {
            if (uid != null) {
                FirebaseFirestore.getInstance().collection("devices").document(uid)
                        .collection("commands").whereEqualTo("done", false).get()
                        .addOnSuccessListener(snap -> {
                            for (DocumentSnapshot doc : snap.getDocuments()) {
                                String cmd = doc.getString("command");
                                String payload = doc.getString("payload");
                                if (cmd != null) handleCommand(cmd, payload == null ? "" : payload);
                                doc.getReference().update("done", true);
                            }
                        });
            }
            handler.postDelayed(this, 15000);
        }
    };

    private final Runnable usageLoop = new Runnable() {
        @Override public void run() {
            if (uid != null) sendUsage(false);
            handler.postDelayed(this, 5 * 60 * 1000L);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Pro Guard məkan paylaşımı", NotificationManager.IMPORTANCE_LOW));
        }
        Notification notification = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Pro Guard — məkan paylaşımı aktivdir")
                .setContentText("Məkan valideyn hesabına göndərilir. Dayandırmaq üçün tətbiqi aç.")
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(NOTIFICATION_ID, notification);
        fused = LocationServices.getFusedLocationProviderClient(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) { stopSelf(); return START_NOT_STICKY; }
        uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        FirebaseFirestore.getInstance().collection("devices").document(uid).get()
                .addOnSuccessListener(doc -> {
                    Boolean sharing = doc.getBoolean("sharingLocation");
                    if (sharing != null && sharing) startUpdates();
                    else stopSelf();
                })
                .addOnFailureListener(e -> stopSelf());
        if (!running) {
            running = true;
            handler.post(pollCommands);
            handler.postDelayed(usageLoop, 60000);
        }
        return START_STICKY;
    }

    private void startUpdates() {
        if (callback != null) return;
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30000)
                .setMinUpdateDistanceMeters(20f).build();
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
        Map<String, Object> data = new HashMap<>();
        data.put("latitude", loc.getLatitude());
        data.put("longitude", loc.getLongitude());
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
        FirebaseFirestore.getInstance().collection("devices").document(uid).update(data);
        Map<String, Object> hist = new HashMap<>();
        hist.put("lat", loc.getLatitude());
        hist.put("lng", loc.getLongitude());
        hist.put("ts", Timestamp.now());
        FirebaseFirestore.getInstance().collection("devices").document(uid).collection("history").add(hist);
        checkGeofences(loc.getLatitude(), loc.getLongitude());
    }

    private java.util.List<Map<String, Object>> jsonToList(JSONArray arr) {
        java.util.List<Map<String, Object>> out = new java.util.ArrayList<>();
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
                    if (!(zonesObj instanceof java.util.List)) return;
                    @SuppressWarnings("unchecked")
                    java.util.List<Map<String, Object>> zones = (java.util.List<Map<String, Object>>) zonesObj;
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
                            addAlert("geofence_enter", name, zid, lat, lng);
                        } else if (was != null && was && !inside) {
                            addAlert("geofence_exit", name, zid, lat, lng);
                        }
                    }
                    FirebaseFirestore.getInstance().collection("devices").document(uid).update("zoneState", cur);
                });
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
    }

    private double haversine(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371000.0;
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dphi = Math.toRadians(lat2 - lat1), dl = Math.toRadians(lng2 - lng1);
        double a = Math.pow(Math.sin(dphi / 2), 2) + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(dl / 2), 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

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
                    android.media.Ringtone rt = android.media.RingtoneManager.getRingtone(this,
                            android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE));
                    if (rt != null) {
                        rt.play();
                        handler.postDelayed(() -> { try { rt.stop(); } catch (Exception ignored) {} }, 8000);
                    }
                } catch (Exception ignored) {}
                break;
            case "block":
                if (!payload.isEmpty()) applyBlock(payload, true);
                break;
            case "unblock":
                if (!payload.isEmpty()) applyBlock(payload, false);
                break;
        }
    }

    private void applyBlock(String pkg, boolean blocked) {
        try {
            android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
            if (dpm == null) return;
            android.content.ComponentName admin = new android.content.ComponentName(this, ProGuardAdminReceiver.class);
            boolean isOwner = dpm.isDeviceOwnerApp(getPackageName()) || dpm.isProfileOwnerApp(getPackageName());
            if (!isOwner) return;
            dpm.setApplicationHidden(admin, pkg, blocked);
        } catch (Exception ignored) {}
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (callback != null && fused != null) fused.removeLocationUpdates(callback);
        running = false;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
