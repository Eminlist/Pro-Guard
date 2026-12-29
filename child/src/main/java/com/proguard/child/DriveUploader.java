package com.proguard.child;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import com.google.android.gms.auth.GoogleAuthUtil;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.common.api.Scope;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Faylları istifadəçinin şəxsi Google Drive-ındakı "ProGuard" qovluğuna
 * Drive REST API ilə yükləyir. Token GoogleSignIn hesabından alınır
 * (drive.file scope). Yükləmə yalnız fon axınından çağırılır.
 * 14 gündən köhnə fayllar Drive-dan silinir.
 */
public final class DriveUploader {
    public static final String FOLDER_NAME = "ProGuard";
    public static final String DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file";
    public static final long RETENTION_MS = 14L * 24 * 3600 * 1000;
    private static final String PREFS = "proguard_drive";
    private static volatile boolean uploading = false;

    static boolean beginUpload() {
        if (uploading) return false;
        uploading = true;
        return true;
    }

    static void endUpload() { uploading = false; }

    private DriveUploader() {}

    public static boolean hasDriveAccess(Context ctx) {
        try {
            GoogleSignInAccount acc = GoogleSignIn.getLastSignedInAccount(ctx);
            return acc != null && GoogleSignIn.hasPermissions(acc, new Scope(DRIVE_SCOPE));
        } catch (Exception e) {
            return false;
        }
    }

    public static String signedInEmail(Context ctx) {
        try {
            GoogleSignInAccount acc = GoogleSignIn.getLastSignedInAccount(ctx);
            return acc == null ? null : acc.getEmail();
        } catch (Exception e) {
            return null;
        }
    }

    static String accessToken(Context ctx) throws Exception {
        GoogleSignInAccount acc = GoogleSignIn.getLastSignedInAccount(ctx);
        if (acc == null || TextUtils.isEmpty(acc.getEmail())) {
            throw new IllegalStateException("Drive hesabı bağlı deyil");
        }
        return GoogleAuthUtil.getToken(ctx, acc.getEmail(), "oauth2:" + DRIVE_SCOPE);
    }

    private static String cachedFolderId(Context ctx) {
        try {
            return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("folder_id", null);
        } catch (Exception e) { return null; }
    }

    private static void cacheFolderId(Context ctx, String id) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("folder_id", id).apply();
        } catch (Exception ignored) {}
    }

    public static String getFolderId(Context ctx) throws Exception {
        String cached = cachedFolderId(ctx);
        if (!TextUtils.isEmpty(cached)) return cached;
        String token = accessToken(ctx);
        String q = URLEncoder.encode("mimeType='application/vnd.google-apps.folder' and name='" + FOLDER_NAME + "' and trashed=false", "UTF-8");
        String url = "https://www.googleapis.com/drive/v3/files?q=" + q + "&spaces=drive&fields=files(id,name)";
        JSONObject resp = httpJson(ctx, token, "GET", url, null, null);
        JSONArray files = resp.optJSONArray("files");
        if (files != null && files.length() > 0) {
            String id = files.optJSONObject(0).optString("id");
            if (!TextUtils.isEmpty(id)) { cacheFolderId(ctx, id); return id; }
        }
        JSONObject meta = new JSONObject();
        meta.put("name", FOLDER_NAME);
        meta.put("mimeType", "application/vnd.google-apps.folder");
        JSONObject created = httpJson(ctx, token, "POST", "https://www.googleapis.com/drive/v3/files?fields=id,name",
                meta.toString().getBytes(StandardCharsets.UTF_8), "application/json");
        String id = created.optString("id");
        if (TextUtils.isEmpty(id)) throw new IllegalStateException("Drive qovluğu yaradıla bilmədi");
        cacheFolderId(ctx, id);
        return id;
    }

    private static JSONObject httpJson(Context ctx, String token, String method, String urlStr, byte[] body, String contentType) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod(method);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(60000);
        if (body != null) {
            conn.setDoOutput(true);
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
            try (OutputStream out = conn.getOutputStream()) { out.write(body); }
        }
        int code = conn.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
        String text = readAll(in);
        conn.disconnect();
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("Drive HTTP " + code + ": " + text);
        }
        return text.trim().isEmpty() ? new JSONObject() : new JSONObject(text);
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toString("UTF-8");
    }

    static String ensureSubfolder(Context ctx, String name) throws Exception {
        String key = "sub_" + name;
        String cached = null;
        try { cached = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null); } catch (Exception ignored) {}
        if (!TextUtils.isEmpty(cached)) return cached;
        String token = accessToken(ctx);
        String parent = getFolderId(ctx);
        String q = URLEncoder.encode("mimeType='application/vnd.google-apps.folder' and name='" + name + "' and '" + parent + "' in parents and trashed=false", "UTF-8");
        JSONObject resp = httpJson(ctx, token, "GET", "https://www.googleapis.com/drive/v3/files?q=" + q + "&fields=files(id,name)", null, null);
        JSONArray files = resp.optJSONArray("files");
        String id = files != null && files.length() > 0 ? files.optJSONObject(0).optString("id") : "";
        if (TextUtils.isEmpty(id)) {
            JSONObject meta = new JSONObject();
            meta.put("name", name);
            meta.put("mimeType", "application/vnd.google-apps.folder");
            JSONArray parents = new JSONArray();
            parents.put(parent);
            meta.put("parents", parents);
            JSONObject created = httpJson(ctx, token, "POST", "https://www.googleapis.com/drive/v3/files?fields=id",
                    meta.toString().getBytes(StandardCharsets.UTF_8), "application/json");
            id = created.optString("id");
        }
        if (TextUtils.isEmpty(id)) throw new IllegalStateException("Alt qovluq yaradıla bilmədi");
        try { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, id).apply(); } catch (Exception ignored) {}
        return id;
    }

    /** MediaStore faylını Drive-a yükləyir, fayl id-sini qaytarır. */
    public static String uploadMediaUri(Context ctx, Uri uri, String name, String mime) throws Exception {
        byte[] data;
        try (InputStream in = MediaRepo.openIn(ctx, uri); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            MediaRepo.copyStream(in, bos);
            data = bos.toByteArray();
        }
        return uploadBytes(ctx, data, name, mime);
    }

    public static String uploadBytes(Context ctx, byte[] data, String name, String mime) throws Exception {
        return uploadBytes(ctx, data, name, mime, null);
    }

    public static String uploadBytes(Context ctx, byte[] data, String name, String mime, String subfolder) throws Exception {
        String token = accessToken(ctx);
        String folderId = (subfolder == null || subfolder.isEmpty()) ? getFolderId(ctx) : ensureSubfolder(ctx, subfolder);
        String boundary = "pgboundary" + UUID.randomUUID().toString().replace("-", "");
        JSONObject meta = new JSONObject();
        meta.put("name", name);
        JSONArray parents = new JSONArray();
        parents.put(folderId);
        meta.put("parents", parents);
        if (mime != null) meta.put("mimeType", mime);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        bos.write(("Content-Type: application/json; charset=UTF-8\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        bos.write(meta.toString().getBytes(StandardCharsets.UTF_8));
        bos.write(("\r\n--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        bos.write(("Content-Type: " + (mime == null ? "application/octet-stream" : mime) + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        bos.write(data);
        bos.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        byte[] body = bos.toByteArray();

        HttpURLConnection conn = (HttpURLConnection) new URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name").openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(30000);
        conn.setReadTimeout(300000);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);
        try (OutputStream out = conn.getOutputStream()) { out.write(body); }
        int code = conn.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
        String text = readAll(in);
        conn.disconnect();
        if (code < 200 || code >= 300) throw new IllegalStateException("Drive upload HTTP " + code + ": " + text);
        JSONObject resp = new JSONObject(text);
        String id = resp.optString("id");
        if (TextUtils.isEmpty(id)) throw new IllegalStateException("Drive cavabında id yoxdur");
        return id;
    }

    /** Drive qovluğundan 14 gündən köhnə faylları silir. */
    public static void cleanupOldDriveFiles(Context ctx) throws Exception {
        long retentionDays = 14;
        try {
            retentionDays = ctx.getSharedPreferences("proguard_media", Context.MODE_PRIVATE)
                    .getLong("driveRetentionDays", 14);
        } catch (Exception ignored) {}
        if (retentionDays <= 0) return; // 0 = heç vaxt silmə
        String token = accessToken(ctx);
        String folderId = getFolderId(ctx);
        String q = URLEncoder.encode("'" + folderId + "' in parents and trashed=false", "UTF-8");
        String url = "https://www.googleapis.com/drive/v3/files?q=" + q + "&fields=files(id,name,createdTime)&pageSize=1000&orderBy=createdTime";
        JSONObject resp = httpJson(ctx, token, "GET", url, null, null);
        JSONArray files = resp.optJSONArray("files");
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - retentionDays * 24L * 3600 * 1000L;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            try {
                String ct = f.optString("createdTime");
                if (ct == null || ct.isEmpty()) continue;
                long created = parseRfc3339(ct);
                if (created > 0 && created < cutoff) {
                    HttpURLConnection conn = (HttpURLConnection) new URL("https://www.googleapis.com/drive/v3/files/" + f.optString("id")).openConnection();
                    conn.setRequestMethod("DELETE");
                    conn.setRequestProperty("Authorization", "Bearer " + token);
                    conn.setConnectTimeout(30000);
                    conn.setReadTimeout(60000);
                    conn.getResponseCode();
                    conn.disconnect();
                }
            } catch (Exception ignored) {}
        }
    }

    private static long parseRfc3339(String s) {
        try {
            java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
            fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return fmt.parse(s).getTime();
        } catch (Exception e) {
            try {
                java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US);
                fmt.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                return fmt.parse(s).getTime();
            } catch (Exception e2) { return 0; }
        }
    }

    static Set<String> uploadedNames(Context ctx) {
        Set<String> s = new HashSet<>();
        try {
            Map<String, ?> all = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getAll();
            for (String k : all.keySet()) if (k.startsWith("drive_uploaded_")) s.add(k.substring("drive_uploaded_".length()));
        } catch (Exception ignored) {}
        return s;
    }

    static void remember(Context ctx, String name) { markUploaded(ctx, name); }

    private static void markUploaded(Context ctx, String name) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(MediaRepo.prefsKey(name), true).apply();
        } catch (Exception ignored) {}
    }

    static void noteUpload(Context ctx, String name, String driveId, String kind) {
        try {
            if (FirebaseAuth.getInstance().getCurrentUser() == null) return;
            String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
            Map<String, Object> m = new HashMap<>();
            String fid = cachedFolderId(ctx);
            if (!TextUtils.isEmpty(fid)) m.put("driveFolderId", fid);
            m.put("lastDriveFile", name);
            m.put("lastDriveId", driveId);
            m.put("lastDriveAt", Timestamp.now());
            if ("audio".equals(kind)) {
                m.put("lastAudioFile", name);
                m.put("lastAudioDriveId", driveId);
                m.put("lastAudioAt", Timestamp.now());
            } else if ("video".equals(kind)) {
                m.put("lastVideoFile", name);
                m.put("lastVideoAt", Timestamp.now());
            } else {
                m.put("lastPhotoFile", name);
                m.put("lastPhotoDriveId", driveId);
                m.put("lastPhotoAt", Timestamp.now());
            }
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
        } catch (Exception ignored) {}
    }

    /**
     * Telefonda gözləyən səs/şəkil fayllarını Drive-a yükləyir.
     * Yalnız bir iş prosesi eyni anda işləyir.
     */
    public static void uploadPending(Context ctx) {
        BackupPrep.start(ctx, false);
    }

    public static void uploadBackup(Context ctx) {
        BackupPrep.start(ctx, true);
    }
}
