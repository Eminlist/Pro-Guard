package com.proguard.child;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.util.Calendar;
import java.util.Locale;

/**
 * Mobil (SIM) internetin aylıq istifadəsini sayır və Wi-Fi/mobil fərqini yoxlayır.
 * Məqsəd: uşağın 5 GB/aylıq tarifi 28 günə çatsın. Drive yükləmələri default olaraq
 * yalnız Wi-Fi-da gedir; mobil datada yalnız limit aşılmayıbsa və icazə varsa.
 * Sayğac yalnız mobil (cellular) baytları toplayır; Wi-Fi sayılmır.
 * Prefs: proguard_media.
 */
public final class DataMeter {
    private static final String PREFS = "proguard_media";
    /** Default aylıq limit: 5 GB tarifdən bir az aşağı qoruma payı (MB). */
    public static final int DEFAULT_CAP_MB = 4800;

    private DataMeter() {}

    public static String currentMonth() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Ay dəyişibsə sayğacı sıfırlayır. */
    private static void rollIfNewMonth(SharedPreferences p) {
        String m = currentMonth();
        if (!m.equals(p.getString("dataMonth", ""))) {
            p.edit().putString("dataMonth", m).putLong("dataUsedBytes", 0L).putBoolean("dataWarned", false).apply();
        }
    }

    public static boolean isWifi(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            return cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) { return false; }
    }

    public static boolean isCellular(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            return cap != null && cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                    && !cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Exception e) { return false; }
    }

    public static long capBytes(Context ctx) {
        int mb = prefs(ctx).getInt("dataCapMB", DEFAULT_CAP_MB);
        return mb <= 0 ? 0L : mb * 1024L * 1024L;
    }

    public static long usedBytes(Context ctx) {
        SharedPreferences p = prefs(ctx);
        rollIfNewMonth(p);
        return p.getLong("dataUsedBytes", 0L);
    }

    /**
     * Avtomatik yükləmə/ötürmə indi icazəlidirmi?
     * essential=true (məs. SOS, admin əl ilə yükləmə) Wi-Fi-only qaydasını keçir, amma
     * yenə də sərt limit aşılıbsa dayanır.
     */
    public static boolean canUploadNow(Context ctx, boolean essential) {
        SharedPreferences p = prefs(ctx);
        rollIfNewMonth(p);
        if (isWifi(ctx)) return true;
        boolean wifiOnly = p.getBoolean("uploadWifiOnly", true);
        if (wifiOnly && !essential) return false;
        long cap = capBytes(ctx);
        if (cap > 0 && p.getLong("dataUsedBytes", 0L) >= cap) return false;
        return true;
    }

    /** Verilmiş baytları YALNIZ mobil datada olanda aylıq sayğaca əlavə edir. */
    public static void recordBytes(Context ctx, long bytes) {
        if (bytes <= 0) return;
        try {
            if (!isCellular(ctx)) return;
            SharedPreferences p = prefs(ctx);
            rollIfNewMonth(p);
            long used = p.getLong("dataUsedBytes", 0L) + bytes;
            p.edit().putLong("dataUsedBytes", used).apply();
        } catch (Exception ignored) {}
    }

    /** Limitin ~90%-i keçilibsə və hələ xəbərdarlıq verilməyibsə true (bir dəfə). */
    public static boolean shouldWarn(Context ctx) {
        SharedPreferences p = prefs(ctx);
        rollIfNewMonth(p);
        long cap = capBytes(ctx);
        if (cap <= 0) return false;
        if (p.getBoolean("dataWarned", false)) return false;
        return p.getLong("dataUsedBytes", 0L) >= (long) (cap * 0.9);
    }

    public static void markWarned(Context ctx) {
        try { prefs(ctx).edit().putBoolean("dataWarned", true).apply(); } catch (Exception ignored) {}
    }
}
