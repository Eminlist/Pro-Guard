package com.proguard.child
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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
import com.google.firebase.firestore.Timestamp

class LocationForegroundService : Service() {
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private var callback: LocationCallback? = null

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

    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (uid.isNullOrBlank() || (!fine && !coarse)) { stopSelf(); return START_NOT_STICKY }
        db.collection("devices").document(uid).get().addOnSuccessListener { doc ->
            if (doc.getBoolean("sharingLocation") != true) stopSelf() else startUpdates(uid)
        }.addOnFailureListener { stopSelf() }
        return START_NOT_STICKY
    }

    private fun startUpdates(uid: String) {
        if (callback != null) return
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 30000L).setMinUpdateDistanceMeters(20f).build()
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val point = result.lastLocation ?: return
                db.collection("devices").document(uid).update(
                    mapOf("latitude" to point.latitude, "longitude" to point.longitude, "accuracyMeters" to point.accuracy, "locationUpdatedAt" to Timestamp.now(), "lastSeen" to Timestamp.now(), "online" to true)
                )
            }
        }
        try { fused.requestLocationUpdates(request, callback!!, Looper.getMainLooper()) } catch (_: SecurityException) { stopSelf() }
    }

    override fun onDestroy() { callback?.let { fused.removeLocationUpdates(it) }; callback = null; super.onDestroy() }
    override fun onBind(intent: android.content.Intent?): IBinder? = null
    companion object { private const val CHANNEL = "pro_guard_location"; private const val NOTIFICATION = 4102 }
}