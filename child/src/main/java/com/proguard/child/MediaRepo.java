package com.proguard.child;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Bütün media tək qovluqda saxlanılır: Android/media/com.proguard.child/ProGuard
 * (MediaStore RELATIVE_PATH ilə Android/media altında görünür).
 * Səs də, şəkil də eyni qovluqda olur.
 */
public final class MediaRepo {

    private MediaRepo() {}

    /** Tək qovluq yolu: Android/media/com.proguard.child/ProGuard */
    public static final String FOLDER_RELATIVE_PATH = Environment.DIRECTORY_MUSIC + "/com.proguard.child/ProGuard";

    public static class MediaItem {
        public final Uri uri;
        public final String name;
        public final long size;
        public final long dateAddedSec;
        public MediaItem(Uri uri, String name, long size, long dateAddedSec) {
            this.uri = uri; this.name = name; this.size = size; this.dateAddedSec = dateAddedSec;
        }
    }

    /**
     * Səs yazıları: Android/media/com.proguard.child/ProGuard
     * Fayl menecerdən açılır. İçində .nomedia olduğu üçün mahnı siyahısına düşmür.
     */
    public static File audioDir(Context ctx) {
        File base = null;
        try {
            File[] media = ctx.getExternalMediaDirs();
            if (media != null && media.length > 0) base = media[0];
        } catch (Exception ignored) {}
        if (base == null) base = ctx.getExternalFilesDir(null);
        File dir = new File(base, "ProGuard");
        if (!dir.exists()) dir.mkdirs();
        writeNomedia(dir);
        File hidden = new File(ctx.getExternalFilesDir(null), "ProGuard");
        if (hidden.exists() && !hidden.equals(dir)) {
            File[] old = hidden.listFiles();
            if (old != null) for (File f : old) {
                if (!f.isFile() || f.getName().startsWith(".")) continue;
                File dest = new File(dir, f.getName());
                if (!dest.exists()) {
                    try (InputStream in = new java.io.FileInputStream(f); OutputStream out = new FileOutputStream(dest)) {
                        copyStream(in, out);
                    } catch (Exception ignored) {}
                }
                f.delete();
            }
        }
        return dir;
    }

    /** Android media skaneri bu faylı görəndə qovluğu mahnı siyahısına salmır. Adı məhz .nomedia olmalıdır. */
    public static void writeNomedia(File dir) {
        try {
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();
            File mark = new File(dir, ".nomedia");
            if (!mark.exists()) {
                try (FileOutputStream out = new FileOutputStream(mark)) { out.write(new byte[0]); }
            }
        } catch (Exception ignored) {}
    }

    /**
     * Köhnə səs yazılarını MediaStore-dan (mahnı siyahısından) çıxarır,
     * nüsxəni gizli qovluğa köçürür və .nomedia qoyur.
     */
    public static void shelterAudio(Context ctx) {
        File dir = audioDir(ctx);
        writeNomedia(legacyDir(ctx, true));
        List<MediaItem> indexed = queryStore(ctx, 0, true);
        for (MediaItem item : indexed) {
            if (item.name == null || item.uri == null) continue;
            File dest = new File(dir, item.name);
            if (!dest.exists() || dest.length() == 0) {
                try (InputStream in = openIn(ctx, item.uri); OutputStream out = new FileOutputStream(dest)) {
                    copyStream(in, out);
                } catch (Exception ignored) {}
            }
            try { ctx.getContentResolver().delete(item.uri, null, null); } catch (Exception ignored) {}
        }
    }

    public static Uri createAudio(Context ctx, String displayName) throws IOException {
        File dest = new File(audioDir(ctx), displayName);
        if (!dest.exists()) {
            try (FileOutputStream out = new FileOutputStream(dest)) { out.write(new byte[0]); }
        }
        return Uri.fromFile(dest);
    }

    public static Uri createImage(Context ctx, String displayName) throws IOException {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER_RELATIVE_PATH);
        v.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IOException("MediaStore şəkil yaradıla bilmədi");
        return uri;
    }

    public static Uri createVideo(Context ctx, String displayName) throws IOException {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, displayName);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, FOLDER_RELATIVE_PATH);
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = ctx.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) throw new IOException("MediaStore video yaradıla bilmədi");
        return uri;
    }

    public static void finish(Context ctx, Uri uri) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        ctx.getContentResolver().update(uri, v, null, null);
    }

    public static OutputStream openOut(Context ctx, Uri uri) throws IOException {
        OutputStream out = ctx.getContentResolver().openOutputStream(uri, "wt");
        if (out == null) throw new IOException("Fayl açılmadı");
        return out;
    }

    public static InputStream openIn(Context ctx, Uri uri) throws IOException {
        if (uri != null && "file".equals(uri.getScheme()) && uri.getPath() != null) {
            return new java.io.FileInputStream(uri.getPath());
        }
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("Fayl açılmadı");
        return in;
    }

    public static long sizeOf(Context ctx, Uri uri) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception ignored) {}
        finally { if (c != null) c.close(); }
        return 0;
    }

    public static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }

    /** MediaStore-dan ProGuard fayllarını siyahıya salır (əvvəlcə köhnələr). */
    public static List<MediaItem> listMedia(Context ctx, boolean audio) {
        return listMedia(ctx, audio ? 0 : 1);
    }

    /** type: 0=audio, 1=image, 2=video. Səs MediaStore-da deyil, gizli qovluqdadır. */
    public static List<MediaItem> listMedia(Context ctx, int type) {
        if (type == 0) return listPrivateAudio(ctx);
        List<MediaItem> items = queryStore(ctx, type, false);
        if (type == 1) items.addAll(listCameraGallery(ctx));
        return items;
    }

    /** Kameranın qalereyası. Yalnız Admin açıbsa və ya Qalereyaya bax əmri gəlibsə. WhatsApp qovluğu götürülmür. */
    public static List<MediaItem> listCameraGallery(Context ctx) {
        List<MediaItem> out = new ArrayList<>();
        try {
            android.content.SharedPreferences prefs = ctx.getSharedPreferences("proguard_media", Context.MODE_PRIVATE);
            if (!prefs.getBoolean("galleryAuto", false) && !prefs.getBoolean("galleryVisible", false)) return out;
            if (Build.VERSION.SDK_INT >= 33) {
                if (ctx.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) return out;
            } else if (ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) return out;
            Uri base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            String[] proj = new String[]{
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.RELATIVE_PATH
            };
            Cursor c = null;
            try {
                c = ctx.getContentResolver().query(base, proj, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
                if (c == null) return out;
                int idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                int dateIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED);
                int pathIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH);
                while (c.moveToNext() && out.size() < 40) {
                    String path = pathIdx >= 0 ? c.getString(pathIdx) : "";
                    String raw = c.getString(nameIdx);
                    String low = ((path == null ? "" : path) + "/" + (raw == null ? "" : raw)).toLowerCase();
                    if (low.contains("whatsapp") || low.contains("proguard")) continue;
                    if (!(low.contains("dcim") || low.contains("camera"))) continue;
                    long id = c.getLong(idIdx);
                    String safe = raw == null ? "photo.jpg" : raw.replaceAll("[^A-Za-z0-9._-]", "_");
                    out.add(new MediaItem(Uri.withAppendedPath(base, String.valueOf(id)),
                            "cam_" + id + "_" + safe, c.getLong(sizeIdx), c.getLong(dateIdx)));
                }
            } finally { if (c != null) c.close(); }
        } catch (Exception ignored) {}
        return out;
    }

    private static List<MediaItem> listPrivateAudio(Context ctx) {
        List<MediaItem> out = new ArrayList<>();
        File dir = audioDir(ctx);
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.startsWith(".")) continue;
            String low = n.toLowerCase();
            if (!(low.endsWith(".m4a") || low.endsWith(".mp3") || low.endsWith(".aac") || low.endsWith(".mp4"))) continue;
            out.add(new MediaItem(Uri.fromFile(f), n, f.length(), f.lastModified() / 1000L));
        }
        out.sort((a, b) -> Long.compare(a.dateAddedSec, b.dateAddedSec));
        return out;
    }

    private static List<MediaItem> queryStore(Context ctx, int type, boolean audioAll) {
        List<MediaItem> out = new ArrayList<>();
        Uri base = type == 0 ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                : type == 2 ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String[] proj = new String[]{
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED
        };
        String sel;
        String[] args;
        if (Build.VERSION.SDK_INT >= 29) {
            sel = audioAll
                    ? "(" + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?)"
                    : MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            args = audioAll ? new String[]{"%ProGuard%", "proguard_%"} : new String[]{"%ProGuard%"};
        } else {
            sel = MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?";
            args = new String[]{"proguard_%"};
        }
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(base, proj, sel, args, MediaStore.MediaColumns.DATE_ADDED + " ASC");
            if (c != null) {
                int idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
                int nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
                int sizeIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
                int dateIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED);
                while (c.moveToNext()) {
                    long id = c.getLong(idIdx);
                    Uri uri = Uri.withAppendedPath(base, String.valueOf(id));
                    out.add(new MediaItem(uri, c.getString(nameIdx), c.getLong(sizeIdx), c.getLong(dateIdx)));
                }
            }
        } catch (Exception ignored) {}
        finally { if (c != null) c.close(); }
        return out;
    }

    public static void deleteItem(Context ctx, Uri uri) {
        try {
            if (uri != null && "file".equals(uri.getScheme()) && uri.getPath() != null) {
                new File(uri.getPath()).delete();
                return;
            }
            ctx.getContentResolver().delete(uri, null, null);
        } catch (Exception ignored) {}
    }

    /** Keş faylını (app private) MediaStore şəklinə köçürür. */
    public static Uri importImageFromFile(Context ctx, File src, String displayName) throws IOException {
        Uri uri = createImage(ctx, displayName);
        try (InputStream in = new java.io.FileInputStream(src); OutputStream out = openOut(ctx, uri)) {
            copyStream(in, out);
        }
        finish(ctx, uri);
        return uri;
    }

    /** Səs yazısını mahnı siyahısına salmadan gizli qovluğa köçürür və .nomedia qoyur. */
    public static Uri importAudioFromFile(Context ctx, File src, String displayName) throws IOException {
        shelterAudio(ctx);
        File dest = new File(audioDir(ctx), displayName);
        try (InputStream in = new java.io.FileInputStream(src); OutputStream out = new FileOutputStream(dest)) {
            copyStream(in, out);
        }
        return Uri.fromFile(dest);
    }

    /** Keş faylını (app private) MediaStore video faylına köçürür. */
    public static Uri importVideoFromFile(Context ctx, File src, String displayName) throws IOException {
        Uri uri = createVideo(ctx, displayName);
        try (InputStream in = new java.io.FileInputStream(src); OutputStream out = openOut(ctx, uri)) {
            copyStream(in, out);
        }
        finish(ctx, uri);
        return uri;
    }

    /** Köhnə keş fayllarını təmizləyir (proguard_ prefiksi). */
    public static void cleanupCache(Context ctx) {
        try {
            File dir = ctx.getCacheDir();
            File[] files = dir.listFiles((d, n) -> n.startsWith("proguard_"));
            if (files != null) for (File f : files) f.delete();
        } catch (Exception ignored) {}
    }

    /** API 26-28 fallback: köhnə cihazlarda fayl yolu ilə işləyən qovluq. */
    public static File legacyDir(Context ctx, boolean audio) {
        File dir = new File(ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "ProGuard");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static void mediaScan(Context ctx, File f) {
        try {
            android.media.MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, null, null);
        } catch (Exception ignored) {}
    }

    public static String audioMimeFor(String name) {
        if (name != null && name.toLowerCase().endsWith(".m4a")) return "audio/mp4";
        if (name != null && name.toLowerCase().endsWith(".mp3")) return "audio/mpeg";
        return "audio/mp4";
    }

    public static String imageMimeFor(String name) {
        return "image/jpeg";
    }

    public static String videoMimeFor(String name) {
        return "video/mp4";
    }

    /** Yüklənmiş faylın adını pref-lərdə saxlamaq üçün köməkçi. */
    public static String prefsKey(String fileName) {
        return "drive_uploaded_" + fileName;
    }
}
