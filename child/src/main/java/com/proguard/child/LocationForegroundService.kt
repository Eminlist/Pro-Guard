package com.proguard.child
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import kotlin.math.pow

class LocationForegroundService : Service() {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private var callback: LocationCallback? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private var usageJob: Job? = null
    private var lastUsageSent = 0L

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pro Guard məkan paylaşımı", NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Pro Guard — məkan paylaşımı aktivdir")
            .setContentText("Məkan valideyn hesabına göndərilir. Dayandırmaq üçün tətbiqi aç.")
            .setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(NOTIFICATION, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (uid.isNullOrBlank() || (!fine && !coarse)) { stopSelf(); return START_NOT_STICKY }
        db.collection("devices").document(uid).get().addOnSuccessListener { doc ->
            if (doc.getBoolean("sharingLocation") != true) stopSelf() else startUpdates(uid)
        }.addOnFailureListener { stopSelf() }
        if (pollJob == null) pollJob = scope.launch { pollLoop(uid) }
        if (usageJob == null) usageJob = scope.launch { usageLoop(uid) }
        return START_STICKY
    }

    private fun batteryPct(): Int {
        val bm = getSystemService(BatteryManager::class.java) ?: return -1
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
    private fun isCharging(): Boolean {
        val bm = getSystemService(BatteryManager::class.java) ?: return false
        return bm.isCharging
    }
    private fun networkType(): String {
        return try {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return "?"
            val cap = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Yoxdur"
            when {
                cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobil internet"
                else -> "Əlaqə"
            }
        } catch (_: Exception) { "?" }
    }

    private suspend fun pollLoop(uid: String) {
        while (true) {
            try {
                val snap = db.collection("devices").document(uid).collection("commands")
                    .whereEqualTo("done", false).get().await()
                for (doc in snap.documents) {
                    val cmd = doc.getString("command") ?: continue
                    val payload = doc.getString("payload") ?: ""
                    handleCommand(uid, cmd, payload)
                    doc.reference.update("done", true)
                }
            } catch (_: Exception) {}
            delay(15000)
        }
    }

    private suspend fun usageLoop(uid: String) {
        delay(60000)
        while (true) {
            try {
                val usage = UsageHelper.getTodayUsage(this@LocationForegroundService)
                if (usage.isNotEmpty()) {
                    db.collection("devices").document(uid)
                        .update("usage", usage, "usageUpdatedAt", Timestamp.now(), "lastSeen", Timestamp.now()).await()
                    lastUsageSent = System.currentTimeMillis()
                }
            } catch (_: Exception) {}
            delay(5 * 60 * 1000L)
        }
    }

    private fun handleCommand(uid: String, cmd: String, payload: String) {
        when (cmd) {
            "locate" -> sendLastKnown(uid)
            "ring" -> {
                try {
                    val rt = android.media.RingtoneManager.getRingtone(this, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE))
                    rt?.play()
                    android.os.Handler(Looper.getMainLooper()).postDelayed({ try { rt?.stop() } catch (_: Exception) {} }, 8000)
                } catch (_: Exception) {}
            }
            "block" -> if (payload.isNotBlank()) applyBlock(payload, true)
            "unblock" -> if (payload.isNotBlank()) applyBlock(payload, false)
        }
    }

    private fun applyBlock(pkg: String, blocked: Boolean) {
        try {
            val dpm = getSystemService(DevicePolicyManager::class.java) ?: return
            val admin = ComponentName(this, ProGuardAdminReceiver::class.java)
            val isOwner = try { dpm.isDeviceOwnerApp(packageName) || dpm.isProfileOwnerApp(packageName) } catch (_: Exception) { false }
            if (!isOwner) return
            dpm.setApplicationHidden(admin, pkg, blocked)
        } catch (_: Exception) {}
    }

    private fun sendLastKnown(uid: String) {
        try {
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) pushLocation(uid, loc.latitude, loc.longitude, loc.accuracy, loc.speed, loc.bearing)
            }
        } catch (_: Exception) {}
    }

    private fun pushLocation(uid: String, lat: Double, lng: Double, acc: Float, speed: Float, bearing: Float) {
        val data = mutableMapOf<String, Any>(
            "latitude" to lat, "longitude" to lng, "accuracyMeters" to acc.toDouble(),
            "locationUpdatedAt" to Timestamp.now(), "lastSeen" to Timestamp.now(), "online" to true,
            "battery" to batteryPct(), "charging" to isCharging(), "network" to networkType(),
            "gpsEnabled" to true, "speed" to speed.toDouble(), "bearing" to bearing.toDouble()
        )
        if (System.currentTimeMillis() - lastUsageSent > 5 * 60 * 1000L) {
            val usage = UsageHelper.getTodayUsage(this)
            if (usage.isNotEmpty()) { data["usage"] = usage; data["usageUpdatedAt"] = Timestamp.now(); lastUsageSent = System.currentTimeMillis() }
        }
        db.collection("devices").document(uid).update(data)
        db.collection("devices").document(uid).collection("history").add(
            mapOf("lat" to lat, "lng" to lng, "ts" to Timestamp.now())
        )
        checkGeofences(uid, lat, lng)
    }

    private fun checkGeofences(uid: String, lat: Double, lng: Double) {
        scope.launch {
            try {
                val doc = db.collection("devices").document(uid).get().await()
                @Suppress("UNCHECKED_CAST")
                val zones = doc.get("zones") as? List<Map<String, Any>> ?: return@launch
                if (zones.isEmpty()) return@launch
                @Suppress("UNCHECKED_CAST")
                val prev = (doc.get("zoneState") as? Map<String, Boolean>) ?: emptyMap()
                val cur = mutableMapOf<String, Boolean>()
                for (z in zones) {
                    val zid = (z["id"] as? String) ?: continue
                    val name = (z["name"] as? String) ?: "Zona"
                    val zlat = (z["lat"] as? Number)?.toDouble() ?: continue
                    val zlng = (z["lng"] as? Number)?.toDouble() ?: continue
                    val radius = (z["radiusM"] as? Number)?.toDouble() ?: 150.0
                    val dist = haversine(lat, lng, zlat, zlng)
                    val inside = dist <= radius
                    cur[zid] = inside
                    val was = prev[zid]
                    if ((was == null && inside) || (was == false && inside)) {
                        db.collection("devices").document(uid).collection("alerts").add(
                            mapOf("type" to "geofence_enter", "zone" to name, "zoneId" to zid, "lat" to lat, "lng" to lng, "ts" to Timestamp.now())
                        )
                    } else if (was == true && !inside) {
                        db.collection("devices").document(uid).collection("alerts").add(
                            mapOf("type" to "geofence_exit", "zone" to name, "zoneId" to zid, "lat" to lat, "lng" to lng, "ts" to Timestamp.now())
                        )
                    }
                }
                db.collection("devices").document(uid).update("zoneState", cur)
            } catch (_: Exception) {}
        }
    }

    private fun haversine(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371000.0
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dphi = Math.toRadians(lat2 - lat1); val dl = Math.toRadians(lng2 - lng1)
        val a = kotlin.math.sin(dphi / 2).pow(2) + kotlin.math.cos(p1) * kotlin.math.cos(p2) * kotlin.math.sin(dl / 2).pow(2)
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(a))
    }

    private fun startUpdates(uid: String) {
        if (callback != null) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30000L).setMinUpdateDistanceMeters(20f).build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val point = result.lastLocation ?: return
                pushLocation(uid, point.latitude, point.longitude, point.accuracy, point.speed, point.bearing)
            }
        }
        try { fused.requestLocationUpdates(request, callback!!, Looper.getMainLooper()) } catch (_: SecurityException) { stopSelf() }
    }

    override fun onDestroy() { callback?.let { fused.removeLocationUpdates(it) }; callback = null; pollJob?.cancel(); usageJob?.cancel(); scope.cancel(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object { private const val CHANNEL = "pro_guard_location"; private const val NOTIFICATION = 4102 }
}
