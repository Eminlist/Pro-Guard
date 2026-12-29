package com.proguard.child;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Drive nüsxəsi: şəkil sıxışdırması, kateqoriya qovluğu, gün üzrə video birləşməsi. */
public final class BackupPrep {
    private BackupPrep() {}

    public static void start(Context ctx, boolean honorRefresh) {
        if (!DriveUploader.beginUpload()) return;
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                if (!DriveUploader.hasDriveAccess(app)) return;
                // Data qənaəti: avtomatik yükləmə default olaraq yalnız Wi-Fi-da.
                // Mobil datada yalnız uploadWifiOnly söndürülübsə və aylıq limit aşılmayıbsa.
                if (!DataMeter.canUploadNow(app, false)) return;
                android.content.SharedPreferences p = app.getSharedPreferences("proguard_media", Context.MODE_PRIVATE);
                boolean keepQuality = p.getBoolean("backupKeepQuality", true);
                boolean categories = p.getBoolean("backupKeepCategories", true);
                boolean compressVideo = p.getBoolean("backupCompressVideo", false);
                boolean refreshVideo = honorRefresh && p.getBoolean("backupRefreshVideo", false);
                boolean mergeVideo = p.getBoolean("backupMergeVideo", false) || compressVideo;
                Set<String> done = DriveUploader.uploadedNames(app);
                uploadKind(app, 0, "audio", false, categories, done, false);
                uploadKind(app, 1, "photo", !keepQuality, categories, done, false);
                uploadVideos(app, categories, done, refreshVideo, mergeVideo);
                try { DriveUploader.cleanupOldDriveFiles(app); } catch (Exception ignored) {}
            } catch (Exception ignored) {
            } finally {
                DriveUploader.endUpload();
            }
        }, "proguard-backup").start();
    }

    private static void uploadKind(Context app, int type, String kind, boolean shrink, boolean categories,
                                   Set<String> done, boolean force) {
        for (MediaRepo.MediaItem item : MediaRepo.listMedia(app, type)) {
            if (item.size <= 0 || item.name == null) continue;
            if (!force && done.contains(item.name)) continue;
            try {
                byte[] data = read(app, item.uri);
                String mime = "audio".equals(kind) ? MediaRepo.audioMimeFor(item.name) : MediaRepo.imageMimeFor(item.name);
                if (shrink && "photo".equals(kind)) data = shrinkJpeg(data);
                String folder = categories ? folderFor(item.name, kind) : null;
                String id = DriveUploader.uploadBytes(app, data, item.name, mime, folder);
                DataMeter.recordBytes(app, data.length);
                DriveUploader.remember(app, item.name);
                DriveUploader.noteUpload(app, item.name, id, kind);
            } catch (Exception ignored) {}
        }
    }

    private static void uploadVideos(Context app, boolean categories, Set<String> done, boolean force, boolean merge) {
        List<MediaRepo.MediaItem> videos = MediaRepo.listMedia(app, 2);
        List<MediaRepo.MediaItem> pending = new ArrayList<>();
        for (MediaRepo.MediaItem item : videos) {
            if (item.size <= 0 || item.name == null) continue;
            if (!force && done.contains(item.name)) continue;
            pending.add(item);
        }
        if (pending.isEmpty()) return;
        if (merge && pending.size() > 1) {
            Map<String, List<MediaRepo.MediaItem>> byDay = new HashMap<>();
            for (MediaRepo.MediaItem item : pending) {
                String day = dayOf(item);
                List<MediaRepo.MediaItem> bucket = byDay.get(day);
                if (bucket == null) { bucket = new ArrayList<>(); byDay.put(day, bucket); }
                bucket.add(item);
            }
            for (Map.Entry<String, List<MediaRepo.MediaItem>> e : byDay.entrySet()) {
                List<MediaRepo.MediaItem> group = e.getValue();
                if (group.size() < 2) { uploadOneVideo(app, group.get(0), categories); continue; }
                File merged = null;
                try {
                    merged = mergeGroup(app, group, e.getKey());
                    byte[] data;
                    try (FileInputStream in = new FileInputStream(merged); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                        MediaRepo.copyStream(in, bos);
                        data = bos.toByteArray();
                    }
                    String name = "proguard_video_" + e.getKey() + "_merged.mp4";
                    String folder = categories ? "Video" : null;
                    String id = DriveUploader.uploadBytes(app, data, name, "video/mp4", folder);
                    DataMeter.recordBytes(app, data.length);
                    DriveUploader.remember(app, name);
                    DriveUploader.noteUpload(app, name, id, "video");
                    for (MediaRepo.MediaItem item : group) DriveUploader.remember(app, item.name);
                } catch (Exception ex) {
                    for (MediaRepo.MediaItem item : group) uploadOneVideo(app, item, categories);
                } finally {
                    if (merged != null) merged.delete();
                }
            }
            return;
        }
        for (MediaRepo.MediaItem item : pending) uploadOneVideo(app, item, categories);
    }

    private static void uploadOneVideo(Context app, MediaRepo.MediaItem item, boolean categories) {
        try {
            byte[] data = read(app, item.uri);
            String folder = categories ? "Video" : null;
            String id = DriveUploader.uploadBytes(app, data, item.name, MediaRepo.videoMimeFor(item.name), folder);
            DataMeter.recordBytes(app, data.length);
            DriveUploader.remember(app, item.name);
            DriveUploader.noteUpload(app, item.name, id, "video");
        } catch (Exception ignored) {}
    }

    private static File mergeGroup(Context ctx, List<MediaRepo.MediaItem> items, String day) throws Exception {
        File out = new File(ctx.getCacheDir(), "proguard_merge_" + day + ".mp4");
        MediaMuxer muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int outVideo = -1;
        int outAudio = -1;
        long videoBase = 0;
        long audioBase = 0;
        boolean started = false;
        try {
            MediaExtractor probe = new MediaExtractor();
            probe.setDataSource(ctx, items.get(0).uri, null);
            for (int i = 0; i < probe.getTrackCount(); i++) {
                MediaFormat fmt = probe.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (mime.startsWith("video/") && outVideo < 0) outVideo = muxer.addTrack(fmt);
                else if (mime.startsWith("audio/") && outAudio < 0) outAudio = muxer.addTrack(fmt);
            }
            probe.release();
            if (outVideo < 0) throw new IllegalStateException("Video izi yoxdur");
            muxer.start();
            started = true;
            for (MediaRepo.MediaItem item : items) {
                MediaExtractor ex = new MediaExtractor();
                ex.setDataSource(ctx, item.uri, null);
                int vIn = -1;
                int aIn = -1;
                for (int i = 0; i < ex.getTrackCount(); i++) {
                    MediaFormat fmt = ex.getTrackFormat(i);
                    String mime = fmt.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("video/") && vIn < 0) vIn = i;
                    else if (mime.startsWith("audio/") && aIn < 0) aIn = i;
                }
                if (vIn >= 0) videoBase = writeTrack(ex, muxer, vIn, outVideo, videoBase);
                if (aIn >= 0 && outAudio >= 0) audioBase = writeTrack(ex, muxer, aIn, outAudio, audioBase);
                ex.release();
            }
        } finally {
            try { if (started) muxer.stop(); } catch (Exception ignored) {}
            muxer.release();
        }
        if (!out.exists() || out.length() < 1024) throw new IllegalStateException("Birləşmə boşdur");
        return out;
    }

    private static long writeTrack(MediaExtractor ex, MediaMuxer muxer, int inTrack, int outTrack, long base) {
        ex.selectTrack(inTrack);
        ByteBuffer buf = ByteBuffer.allocate(512 * 1024);
        android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
        long last = base;
        while (true) {
            int n = ex.readSampleData(buf, 0);
            if (n < 0) break;
            if (n > buf.capacity()) {
                buf = ByteBuffer.allocate(n + 4096);
                n = ex.readSampleData(buf, 0);
                if (n < 0) break;
            }
            info.offset = 0;
            info.size = n;
            info.flags = ex.getSampleFlags();
            long pts = base + ex.getSampleTime();
            if (pts < 0) pts = last;
            info.presentationTimeUs = pts;
            muxer.writeSampleData(outTrack, buf, info);
            last = pts;
            ex.advance();
        }
        ex.unselectTrack(inTrack);
        return last + 10_000L;
    }

    static byte[] shrinkJpeg(byte[] jpeg) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
            int sample = 1;
            while (bounds.outWidth / sample > 2560 || bounds.outHeight / sample > 2560) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
            if (bmp == null) return jpeg;
            int max = 1280;
            int edge = Math.max(bmp.getWidth(), bmp.getHeight());
            if (edge > max) {
                float scale = max / (float) edge;
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * scale)),
                        Math.max(1, Math.round(bmp.getHeight() * scale)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 62, bos);
            bmp.recycle();
            byte[] out = bos.toByteArray();
            return out.length > 0 && out.length < jpeg.length ? out : jpeg;
        } catch (Exception e) {
            return jpeg;
        }
    }

    private static byte[] read(Context ctx, Uri uri) throws Exception {
        try (java.io.InputStream in = MediaRepo.openIn(ctx, uri); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            MediaRepo.copyStream(in, bos);
            return bos.toByteArray();
        }
    }

    private static String folderFor(String name, String kind) {
        if ("audio".equals(kind)) return "Ses";
        if ("video".equals(kind)) return "Video";
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (n.contains("screen")) return "Ekran";
        if (n.contains("unlock")) return "Kilid";
        if (n.contains("proguard_photo") || n.contains("command")) return "Emr";
        return "Kamera";
    }

    private static String dayOf(MediaRepo.MediaItem item) {
        String n = item.name == null ? "" : item.name;
        int i = n.indexOf("proguard_video_");
        if (i >= 0 && n.length() >= i + 15 + 10) {
            String day = n.substring(i + 15, i + 25);
            if (day.length() == 10 && day.charAt(4) == '-') return day;
        }
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        long ms = item.dateAddedSec > 10_000_000_000L ? item.dateAddedSec : item.dateAddedSec * 1000L;
        return fmt.format(new java.util.Date(ms > 0 ? ms : System.currentTimeMillis()));
    }
}
