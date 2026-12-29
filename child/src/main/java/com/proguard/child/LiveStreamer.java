package com.proguard.child;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Canli ses (2 san chunk) + yakin-canli goruntu (2.5 san frame). Storage: live/{uid}/ */
public final class LiveStreamer {
    private static final int SAMPLE_RATE = 16000;
    private static final int AUDIO_INTERVAL_MS = 2000;
    private static final int FRAME_INTERVAL_MS = 2500;

    private final Context app;
    private final String uid;
    private final HandlerThread thread;
    private final Handler handler;
    private final AtomicBoolean audioLive = new AtomicBoolean(false);
    private final AtomicBoolean videoLive = new AtomicBoolean(false);
    private MediaRecorder audioRecorder;
    private File audioTmp;
    private int audioSeq = 0;
    private int videoGen = 0;

    public LiveStreamer(Context ctx) {
        this.app = ctx.getApplicationContext();
        String u = null;
        try {
            if (FirebaseAuth.getInstance().getCurrentUser() != null)
                u = FirebaseAuth.getInstance().getCurrentUser().getUid();
        } catch (Exception ignored) {}
        this.uid = u;
        thread = new HandlerThread("proguard-live");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    public boolean isAudioLive() { return audioLive.get(); }
    public boolean isVideoLive() { return videoLive.get(); }

    public void startAudio() {
        if (uid == null || audioLive.getAndSet(true)) return;
        handler.post(this::audioLoop);
        updateStatus("liveAudio", true);
    }

    public void stopAudio() {
        audioLive.set(false);
        handler.post(() -> { stopRecorder(); updateStatus("liveAudio", false); });
    }

    public void startVideo(boolean front) {
        if (uid == null) return;
        int gen = ++videoGen;
        videoLive.set(true);
        handler.post(() -> videoLoop(front, gen));
        updateStatus("liveVideo", true);
    }

    public void stopVideo() {
        videoLive.set(false);
        updateStatus("liveVideo", false);
    }

    public void stopAll() { stopAudio(); stopVideo(); }

    private void audioLoop() {
        if (!audioLive.get()) return;
        try {
            stopRecorder();
            audioTmp = File.createTempFile("live_audio_", ".m4a", app.getCacheDir());
            audioRecorder = new MediaRecorder();
            audioRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            audioRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            audioRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            audioRecorder.setAudioSamplingRate(SAMPLE_RATE);
            audioRecorder.setAudioEncodingBitRate(32000);
            audioRecorder.setAudioChannels(1);
            audioRecorder.setOutputFile(audioTmp.getAbsolutePath());
            audioRecorder.prepare();
            audioRecorder.start();
            handler.postDelayed(this::finishAudioChunk, AUDIO_INTERVAL_MS);
        } catch (Exception e) {
            audioLive.set(false);
            updateStatus("liveAudio", false);
        }
    }

    private void finishAudioChunk() {
        if (!audioLive.get()) { stopRecorder(); return; }
        try {
            if (audioRecorder != null) {
                try { audioRecorder.stop(); } catch (Exception ignored) {}
                try { audioRecorder.release(); } catch (Exception ignored) {}
                audioRecorder = null;
            }
            if (audioTmp != null && audioTmp.exists() && audioTmp.length() > 100) {
                upload("audio.m4a", readFile(audioTmp), "audio/mp4");
            }
        } catch (Exception ignored) {
        } finally {
            if (audioTmp != null) try { audioTmp.delete(); } catch (Exception ignored) {}
            audioTmp = null;
        }
        if (audioLive.get()) handler.post(this::audioLoop);
    }

    private void stopRecorder() {
        try {
            if (audioRecorder != null) {
                try { audioRecorder.stop(); } catch (Exception ignored) {}
                try { audioRecorder.release(); } catch (Exception ignored) {}
                audioRecorder = null;
            }
        } catch (Exception ignored) {}
        if (audioTmp != null) try { audioTmp.delete(); } catch (Exception ignored) {}
        audioTmp = null;
    }

    private void videoLoop(boolean front, int gen) {
        if (!videoLive.get() || gen != videoGen) return;
        CameraHelper.capture(app, front, new CameraHelper.Callback() {
            @Override public void onPhoto(byte[] jpeg) {
                if (!videoLive.get() || gen != videoGen) return;
                try { upload("frame.jpg", shrink(jpeg), "image/jpeg"); }
                catch (Exception ignored) {}
                if (videoLive.get() && gen == videoGen) handler.postDelayed(() -> videoLoop(front, gen), FRAME_INTERVAL_MS);
            }
            @Override public void onError(String message) {
                if (videoLive.get() && gen == videoGen) handler.postDelayed(() -> videoLoop(front, gen), FRAME_INTERVAL_MS * 2L);
            }
        });
    }

    private void upload(String name, byte[] data, String mime) {
        if (uid == null || data == null || data.length == 0) return;
        try {
            StorageReference ref = FirebaseStorage.getInstance().getReference()
                    .child("live").child(uid).child(name);
            StorageMetadata meta = new StorageMetadata.Builder()
                    .setContentType(mime)
                    .setCustomMetadata("ts", String.valueOf(System.currentTimeMillis()))
                    .build();
            ref.putBytes(data, meta)
                    .addOnSuccessListener(task -> {
                        Map<String, Object> m = new HashMap<>();
                        m.put("liveUpdatedAt", Timestamp.now());
                        if (name.startsWith("audio")) m.put("liveAudioSeq", ++audioSeq);
                        else m.put("liveFrameAt", Timestamp.now());
                        m.put("locationError", "");
                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                    })
                    .addOnFailureListener(e -> {
                        Map<String, Object> m = new HashMap<>();
                        String msg = e.getMessage() == null ? "" : e.getMessage();
                        m.put("locationError", msg.toLowerCase().contains("permission") || msg.contains("403")
                                ? "Canlı getmədi. Storage Rules yayınlanmayıb."
                                : "Canlı getmədi: " + msg);
                        FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
                    });
        } catch (Exception ignored) {}
    }

    private void updateStatus(String key, boolean on) {
        try {
            if (uid == null) return;
            Map<String, Object> m = new HashMap<>();
            m.put(key, on);
            m.put("liveUpdatedAt", Timestamp.now());
            FirebaseFirestore.getInstance().collection("devices").document(uid).update(m);
        } catch (Exception ignored) {}
    }

    private static byte[] shrink(byte[] jpeg) {
        Bitmap bmp = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, bounds);
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            int sample = 1;
            while (max / sample > 720) sample *= 2;
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = Math.max(1, sample);
            bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opt);
            if (bmp == null) return jpeg;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.JPEG, 55, bos);
            return bos.toByteArray();
        } catch (Exception e) {
            return jpeg;
        } finally {
            if (bmp != null) bmp.recycle();
        }
    }

    private static byte[] readFile(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    public void release() {
        stopAll();
        try { thread.quitSafely(); } catch (Exception ignored) {}
    }
}
