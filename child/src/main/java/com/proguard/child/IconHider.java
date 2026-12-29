package com.proguard.child;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;

/** Launcher ikonunu söndürür. Samsung köhnə ikonu özü silmir. */
public final class IconHider {
    private IconHider() {}

    public static void setHidden(Context context, boolean hidden) {
        PackageManager pm = context.getPackageManager();
        ComponentName alias = new ComponentName(context.getPackageName(), context.getPackageName() + ".LauncherAlias");
        pm.setComponentEnabledSetting(alias,
                hidden ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
        if (!hidden) return;
        tell(context);
    }

    private static void tell(Context context) {
        String text = "İkon özü itmir. Ana ekranda ProGuard ikonunu basılı saxla və Sil vur. "
                + "Silməsən, üstünə vuranda proqram məlumatı açılır. Proqram işləməyə davam edir.";
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    nm.createNotificationChannel(new NotificationChannel("proguard_hide", "İkon", NotificationManager.IMPORTANCE_HIGH));
                }
                nm.notify(77, new NotificationCompat.Builder(context, "proguard_hide")
                        .setSmallIcon(android.R.drawable.ic_menu_info_details)
                        .setContentTitle("İkonu əl ilə sil")
                        .setContentText(text)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                        .setAutoCancel(true)
                        .build());
            }
        } catch (Exception ignored) {}
        if (context instanceof Activity) {
            try {
                new AlertDialog.Builder(context)
                        .setTitle("İkonu sil")
                        .setMessage(text)
                        .setPositiveButton("Oldu", null)
                        .show();
            } catch (Exception ignored) {}
        }
    }
}