package com.proguard.child

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import java.util.Calendar

/** Reads today's foreground usage via UsageStatsManager (requires PACKAGE_USAGE_STATS grant). */
object UsageHelper {
    fun getTodayUsage(ctx: Context): List<Map<String, Any>> {
        val out = mutableListOf<Map<String, Any>>()
        try {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return out
            val end = System.currentTimeMillis()
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: return out
            val pm = ctx.packageManager
            val fg = mutableMapOf<String, Long>()
            val last = mutableMapOf<String, Long>()
            for (s in stats) {
                val pkg = s.packageName ?: continue
                fg[pkg] = (fg[pkg] ?: 0L) + s.totalTimeInForeground
                last[pkg] = maxOf(last[pkg] ?: 0L, s.lastTimeUsed)
            }
            val entries = fg.entries.sortedByDescending { it.value }
            var count = 0
            for ((pkg, ms) in entries) {
                if (ms <= 0 || count >= 30) continue
                val label = try {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(ai).toString()
                } catch (_: Exception) { pkg }
                out.add(mapOf("package" to pkg, "appName" to label, "foregroundMs" to ms, "lastUsed" to (last[pkg] ?: 0L)))
                count++
            }
        } catch (_: Exception) {}
        return out
    }

    fun hasUsageAccess(ctx: Context): Boolean {
        return try {
            val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return false
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3600_000L, now)
            !stats.isNullOrEmpty()
        } catch (_: Exception) { false }
    }
}
