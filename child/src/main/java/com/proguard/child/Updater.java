package com.proguard.child;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/** Yeni versiyanı pro.protechtor.app-dan yoxlayır, yükləyir və Android-in quraşdırma pəncərəsini açır. */
public final class Updater {
    private static final String SERVER = "https://pro.protechtor.app/";
    private static final String APP = "proguard-child";
    private static boolean busy;

    private Updater() {
    }

    static boolean isTest(Context c) {
        return c.getSharedPreferences("update", 0).getBoolean("test", false);
    }

    static void setTest(Context c, boolean on) {
        c.getSharedPreferences("update", 0).edit().putBoolean("test", on).apply();
    }

    /** manual: düyməyə basılıb, ona görə "yeni versiya yoxdur" və xəta da göstərilir. */
    static void check(Activity a, boolean manual) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            try {
                HttpURLConnection c = open(SERVER + APP + ".json" + (isTest(a) ? "?c=test" : ""));
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    copy(in, body, null);
                } finally {
                    c.disconnect();
                }
                JSONObject j = new JSONObject(body.toString("UTF-8"));
                boolean newer = j.getLong("code") > installed(a);
                a.runOnUiThread(() -> {
                    if (newer) ask(a, j);
                    else if (manual) toast(a, "Ən son versiyadır.");
                });
            } catch (Exception e) {
                if (manual) a.runOnUiThread(() -> toast(a, "Yoxlamaq olmadı: " + e.getMessage()));
            } finally {
                busy = false;
            }
        }).start();
    }

    private static void ask(Activity a, JSONObject j) {
        if (a.isFinishing() || a.isDestroyed()) return;
        JSONObject all = j.optJSONObject("notes");
        String notes = "";
        if (all != null) notes = all.optString(Locale.getDefault().getLanguage(), all.optString("az"));
        new AlertDialog.Builder(a)
                .setTitle(APP + " " + j.optString("version") + (j.optBoolean("test") ? " (test)" : ""))
                .setMessage(notes)
                .setNegativeButton("Sonra", null)
                .setPositiveButton("Yüklə", (d, w) -> download(a, j))
                .show();
    }

    private static void download(Activity a, JSONObject j) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            toast(a, "Bu tətbiqə quraşdırma icazəsi verin, sonra yenə \"Yüklə\" basın.");
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            return;
        }
        if (busy) return;
        busy = true;
        toast(a, "Yüklənir…");
        Context app = a.getApplicationContext();
        new Thread(() -> {
            PackageInstaller pi = app.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                String url = j.getString("url");
                if (!url.startsWith(SERVER)) throw new IOException("yad ünvan");
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(app.getPackageName());
                id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    HttpURLConnection c = open(url);
                    try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("app.apk", 0, -1)) {
                        copy(in, out, sha);
                        s.fsync(out);
                    } finally {
                        c.disconnect();
                    }
                    StringBuilder hex = new StringBuilder();
                    for (byte b : sha.digest()) hex.append(String.format("%02x", b));
                    if (!hex.toString().equals(j.getString("sha256"))) throw new IOException("fayl tam yüklənmədi");
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(app, id, new Intent(app, Result.class), flags).getIntentSender());
                }
            } catch (Exception e) {
                if (id != -1) {
                    try {
                        pi.abandonSession(id);
                    } catch (Exception ignored) {
                        // sessiya artıq bağlanıb
                    }
                }
                a.runOnUiThread(() -> toast(app, "Yüklənmədi: " + e.getMessage()));
            } finally {
                busy = false;
            }
        }).start();
    }

    /** Android-in cavabı: quraşdırma pəncərəsini açır və ya səbəbi göstərir. */
    public static final class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent window = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (window != null) c.startActivity(window.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (status != PackageInstaller.STATUS_SUCCESS && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                toast(c, "Quraşdırılmadı: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            }
        }
    }

    private static long installed(Context c) throws Exception {
        PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        if (c.getResponseCode() != 200) throw new IOException("server cavabı " + c.getResponseCode());
        return c;
    }

    private static void copy(InputStream in, OutputStream out, MessageDigest sha) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) != -1; ) {
            out.write(b, 0, n);
            if (sha != null) sha.update(b, 0, n);
        }
    }

    private static void toast(Context c, String text) {
        Toast.makeText(c, text, Toast.LENGTH_LONG).show();
    }
}
