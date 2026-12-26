package com.proguard.child

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class ProGuardAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        Toast.makeText(context, "ProGuard qorunması aktivdir", Toast.LENGTH_LONG).show()
    }
    override fun onDisabled(context: Context, intent: Intent) {
        Toast.makeText(context, "ProGuard qorunması söndürüldü", Toast.LENGTH_LONG).show()
    }
}
