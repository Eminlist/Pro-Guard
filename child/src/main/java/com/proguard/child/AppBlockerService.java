package com.proguard.child;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.view.accessibility.AccessibilityEvent;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Bağlanmış proqram açılınca uşağı ana ekrana qaytarır. Yazı oxumur. */
public class AppBlockerService extends AccessibilityService {
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (p.equals(getPackageName()) || p.contains("systemui") || p.contains("launcher")) return;
        SharedPreferences prefs = getSharedPreferences("proguard_media", MODE_PRIVATE);
        if (System.currentTimeMillis() < prefs.getLong("parentUntil", 0L)) return;
        Set<String> blocked = prefs.getStringSet("blockedPkgs", Collections.emptySet());
        if (blocked != null && blocked.contains(p)) {
            performGlobalAction(GLOBAL_ACTION_HOME);
        }
    }

    @Override
    public void onInterrupt() {}

    static Set<String> copyBlocked(SharedPreferences prefs) {
        Set<String> cur = prefs.getStringSet("blockedPkgs", null);
        return cur == null ? new HashSet<>() : new HashSet<>(cur);
    }
}
