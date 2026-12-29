package com.proguard.child;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/** Launcher ikonunu gizlədir. Tətbiq *#4466# ilə açılır. */
public final class IconHider {
    private IconHider() {}

    public static void setHidden(Context context, boolean hidden) {
        PackageManager pm = context.getPackageManager();
        ComponentName alias = new ComponentName(context, "com.proguard.child.LauncherAlias");
        pm.setComponentEnabledSetting(alias,
                hidden ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
    }
}
