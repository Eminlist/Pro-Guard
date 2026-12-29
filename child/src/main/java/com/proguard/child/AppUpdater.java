package com.proguard.child;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** GitHub Release-dən yeni versiya yoxlayır, APK endirib quraşdırma pəncərəsi açır. */
public final class AppUpdater {
    private static final String API = "https://api.github.com/repos/Eminlist/Pro-Guard/releases/latest";
    private static final String ASSET = "ProGuard-Child.apk";

    private AppUpdater() {}

    public static void check(Activity act) {
        new Thread(() -> {
            try {
                String current = BuildConfig.VERSION_NAME;
                String[] site = readSite(current, "child");
                if (site != null) {
                    act.runOnUiThread(() -> showDialog(act, site[0], site[1]));
                    return;
                }
                HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject o = new JSONObject(sb.toString());
                String tag = o.optString("tag_name", "").replaceFirst("^v", "").trim();
                String apkUrl = null;
                JSONArray assets = o.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a != null && ASSET.equals(a.optString("name"))) {
                            apkUrl = a.optString("browser_download_url");
                            break;
                        }
                    }
                }
                if (tag.isEmpty() || apkUrl == null || !isNewer(tag, current)) return;
                final String url = apkUrl;
                final String ver = tag;
                act.runOnUiThread(() -> showDialog(act, ver, url));
            } catch (Exception ignored) {}
        }, "proguard-update-check").start();
    }

    private static final String SITE = "https://www.protechtor.app/proguard/version.json";

    /** Saytdakı version.json. Repo gizli olsa belə bu açıq ünvandan yenilənir. */
    private static String[] readSite(String current, String key) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(SITE).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(12000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            JSONObject o = new JSONObject(sb.toString());
            String ver = o.optString("version", "").replaceFirst("^v", "").trim();
            String url = o.optString(key, "").trim();
            if (ver.isEmpty() || url.isEmpty() || !isNewer(ver, current)) return null;
            return new String[]{ver, url};
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isNewer(String latest, String current) {
        try {
            String[] a = latest.split("\\.");
            String[] b = current.split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int x = i < a.length ? Integer.parseInt(a[i]) : 0;
                int y = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (x != y) return x > y;
            }
            return false;
        } catch (Exception e) { return !latest.equals(current); }
    }

    private static void showDialog(Activity act, String ver, String url) {
        new AlertDialog.Builder(act)
                .setTitle("Yeni versiya: " + ver)
                .setMessage("ProGuard-ın yeni versiyası çıxıb. İndi endirib quraşdıraq? (Son 'Quraşdır' düyməsini özünüz basmalısınız — Android qaydası.)")
                .setPositiveButton("Endir və quraşdır", (d, w) -> downloadAndInstall(act, url))
                .setNegativeButton("Sonra", null)
                .show();
    }

    private static void downloadAndInstall(Activity act, String url) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()) {
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + act.getPackageName()));
                    act.startActivity(i);
                } catch (Exception ignored) {}
            }
            File dir = new File(act.getExternalFilesDir(null), "update");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, ASSET);
            DownloadManager dm = (DownloadManager) act.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) { openBrowser(act, url); return; }
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.setTitle("ProGuard yenilənməsi");
            req.setDestinationInExternalFilesDir(act, "update", ASSET);
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            final long id = dm.enqueue(req);
            BroadcastReceiver recv = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent intent) {
                    try { act.unregisterReceiver(this); } catch (Exception ignored) {}
                    installApk(act, file);
                }
            };
            if (Build.VERSION.SDK_INT >= 33) {
                act.registerReceiver(recv, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                        Context.RECEIVER_EXPORTED);
            } else {
                act.registerReceiver(recv, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
            }
            // Receiver itərsə, 60 saniyədən sonra faylı birbaşa yoxla
            new Thread(() -> {
                try {
                    for (int i = 0; i < 40; i++) {
                        Thread.sleep(3000);
                        if (file.exists() && file.length() > 100000) {
                            act.runOnUiThread(() -> installApk(act, file));
                            return;
                        }
                    }
                } catch (Exception ignored) {}
            }, "proguard-update-poll").start();
        } catch (Exception e) {
            openBrowser(act, url);
        }
    }

    private static void installApk(Activity act, File file) {
        try {
            if (!file.exists() || file.length() < 100000) return;
            Uri uri;
            if (Build.VERSION.SDK_INT >= 24) {
                uri = FileProvider.getUriForFile(act, act.getPackageName() + ".fileprovider", file);
            } else {
                uri = Uri.fromFile(file);
            }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(i);
        } catch (Exception e) {
            openBrowser(act, "https://github.com/Eminlist/Pro-Guard/releases/latest");
        }
    }

    private static void openBrowser(Activity act, String url) {
        try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
    }
}
