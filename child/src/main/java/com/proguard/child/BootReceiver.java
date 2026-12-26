package com.proguard.child;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;

/** Cihaz yenidən başladıqda məkan xidmətini bərpa etməyə çalışır.
 *  Xidmətin özü Firestore-da sharingLocation=true olduğunu yoxlayır. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
        try {
            ContextCompat.startForegroundService(context, new Intent(context, LocationService.class));
        } catch (Exception ignored) {
            // Android fon məhdudiyyəti: xidmət növbəti dəfə tətbiq açılanda başlayacaq.
        }
    }
}
