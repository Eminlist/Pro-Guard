package com.proguard.child;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/** Reads today's foreground usage via UsageStatsManager (requires PACKAGE_USAGE_STATS grant). */
public class UsageHelper {
    public static JSONArray getTodayUsage(Context ctx) {
        JSONArray out = new JSONArray();
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return out;
            long end = System.currentTimeMillis();
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
            long start = cal.getTimeInMillis();
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end);
            if (stats == null) return out;
            PackageManager pm = ctx.getPackageManager();
            // merge by package (daily interval may return multiple buckets)
            Map<String, Long> fg = new HashMap<>();
            Map<String, Long> last = new HashMap<>();
            for (UsageStats s : stats) {
                String pkg = s.getPackageName();
                if (pkg == null) continue;
                fg.put(pkg, fg.getOrDefault(pkg, 0L) + s.getTotalTimeInForeground());
                last.put(pkg, Math.max(last.getOrDefault(pkg, 0L), s.getLastTimeUsed()));
            }
            List<Map.Entry<String, Long>> entries = new ArrayList<>(fg.entrySet());
            entries.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
            int count = 0;
            for (Map.Entry<String, Long> e : entries) {
                if (e.getValue() <= 0) continue;
                if (count >= 30) break;
                String pkg = e.getKey();
                String label = pkg;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    label = String.valueOf(pm.getApplicationLabel(ai));
                } catch (Exception ignored) {}
                JSONObject o = new JSONObject();
                o.put("package", pkg);
                o.put("appName", label);
                o.put("foregroundMs", e.getValue());
                o.put("lastUsed", last.getOrDefault(pkg, 0L));
                out.put(o);
                count++;
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static boolean hasUsageAccess(Context ctx) {
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return false;
            long now = System.currentTimeMillis();
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 1000 * 60 * 60, now);
            return stats != null && !stats.isEmpty();
        } catch (Exception e) { return false; }
    }
}
