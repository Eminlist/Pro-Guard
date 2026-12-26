package com.proguard.child

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth

/** Cihaz yenidən başladıqda məkan xidmətini bərpa etməyə çalışır.
 *  Xidmətin özü Firestore-da sharingLocation=true olduğunu yoxlayır; razılıq yoxdursa dayanır. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (FirebaseAuth.getInstance().currentUser == null) return
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, LocationForegroundService::class.java)
            )
        } catch (_: Exception) {
            // Android fon məhdudiyyəti: xidmət növbəti dəfə tətbiq açılanda başlayacaq.
        }
    }
}
