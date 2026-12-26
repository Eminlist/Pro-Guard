package com.proguard.child;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

public class ProGuardAdminReceiver extends DeviceAdminReceiver {
    @Override public void onEnabled(Context context, Intent intent) {
        Toast.makeText(context, "ProGuard qorunması aktivdir", Toast.LENGTH_LONG).show();
    }

    @Override public void onDisabled(Context context, Intent intent) {
        Toast.makeText(context, "ProGuard qorunması söndürüldü", Toast.LENGTH_LONG).show();
    }
}
