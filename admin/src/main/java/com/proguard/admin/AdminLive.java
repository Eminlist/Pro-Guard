package com.proguard.admin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.File;

/** Canlı şəkil (hər ~3 san kadr) və canlı səs. */
final class AdminLive {
    private static ListenerRegistration reg;
    private static MediaPlayer player;
    private static Bitmap frameBmp;
    private static String lastFrameKey = "";
    private static boolean wantAudio = true;
    private static boolean closed;

    private AdminLive() {}

    static void open(MainActivity a, String deviceId) {
        closeQuiet();
        closed = false;
        lastSeq = -1;
        lastFrameKey = "";
        wantAudio = true;

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);

        ImageView image = new ImageView(a);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(Color.BLACK);
        root.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(16));
        panel.setBackgroundColor(0xCC1C2414);

        TextView status = a.tv("Bağlanır... Uşaqda məkan paylaşımı, kamera və mikrofon açıq olmalıdır.", 13, Color.WHITE, false);
        panel.addView(status);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button back = gold(a, "Arxa");
        Button front = gold(a, "Ön");
        Button camOff = gold(a, "Şəkli bağla");
        row.addView(back, weight());
        row.addView(front, weight());
        row.addView(camOff, weight());
        panel.addView(row);

        Button audioBtn = gold(a, "Səsi bağla");
        Button leave = gold(a, "Geri");
        panel.addView(audioBtn);
        panel.addView(leave);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(panel, lp);
        a.setContentView(root);

        a.sendCommand(deviceId, "start_live_video", "back");
        a.sendCommand(deviceId, "start_live_audio", "");
        status.setText("Əmr getdi. İlk şəkil və səs bir neçə saniyəyə gəlir.");

        back.setOnClickListener(v -> a.sendCommand(deviceId, "start_live_video", "back"));
        front.setOnClickListener(v -> a.sendCommand(deviceId, "start_live_video", "front"));
        camOff.setOnClickListener(v -> {
            a.sendCommand(deviceId, "stop_live_video", "");
            status.setText("Şəkil dayandırıldı.");
        });
        audioBtn.setOnClickListener(v -> {
            wantAudio = !wantAudio;
            if (wantAudio) {
                a.sendCommand(deviceId, "start_live_audio", "");
                audioBtn.setText("Səsi bağla");
                status.setText("Səs açıldı.");
            } else {
                a.sendCommand(deviceId, "stop_live_audio", "");
                stopPlayer();
                audioBtn.setText("Səsə qulaq as");
                status.setText("Səs dayandırıldı.");
            }
        });
        leave.setOnClickListener(v -> {
            a.sendCommand(deviceId, "stop_live_video", "");
            a.sendCommand(deviceId, "stop_live_audio", "");
            closeQuiet();
            String email = "";
            try {
                if (a.auth.getCurrentUser() != null && a.auth.getCurrentUser().getEmail() != null)
                    email = a.auth.getCurrentUser().getEmail();
            } catch (Exception ignored) {}
            AdminChrome.shell(a, email);
        });

        StorageReference folder = FirebaseStorage.getInstance().getReference().child("live").child(deviceId);
        reg = a.db.collection("devices").document(deviceId).addSnapshotListener((snap, err) -> {
            if (closed || snap == null || !snap.exists()) return;
            String locErr = snap.getString("locationError");
            if (locErr != null && (locErr.contains("icazə") || locErr.contains("Canlı"))) status.setText(locErr);
            Object frameAt = snap.get("liveFrameAt");
            String frameKey = frameAt == null ? "" : String.valueOf(frameAt);
            if (frameAt != null && !frameKey.equals(lastFrameKey)) {
                lastFrameKey = frameKey;
                folder.child("frame.jpg").getBytes(1024 * 1024)
                        .addOnSuccessListener(bytes -> {
                            if (closed) return;
                            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                            if (bmp == null) return;
                            image.setImageBitmap(bmp);
                            if (frameBmp != null && frameBmp != bmp) frameBmp.recycle();
                            frameBmp = bmp;
                            status.setText("Şəkil gəlir.");
                        })
                        .addOnFailureListener(e -> {
                            if (closed) return;
                            String msg = e.getMessage() == null ? "" : e.getMessage();
                            if (msg.contains("does not exist")) status.setText("Şəkil hələ gəlməyib. Bir neçə saniyə gözlə.");
                            else if (msg.toLowerCase().contains("permission") || msg.contains("403"))
                                status.setText("Storage Rules yayınlanmayıb. Firebase-də Publish et.");
                            else status.setText("Şəkil açılmadı: " + msg);
                        });
            }
            Long seq = snap.getLong("liveAudioSeq");
            if (wantAudio && seq != null && seq.intValue() != lastSeq) {
                lastSeq = seq.intValue();
                File out = new File(a.getCacheDir(), "live_audio_" + lastSeq + ".m4a");
                folder.child("audio.m4a").getFile(out)
                        .addOnSuccessListener(t -> play(out))
                        .addOnFailureListener(e -> {
                            if (!closed) status.setText("Səs açılmadı. Storage Rules-u da Publish et.");
                        });
            }
        });
    }

    private static void play(File file) {
        if (closed || !wantAudio || file == null || !file.exists()) return;
        try {
            stopPlayer();
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(file.getAbsolutePath());
            player.setOnCompletionListener(mp -> {
                try { file.delete(); } catch (Exception ignored) {}
            });
            player.prepare();
            player.start();
        } catch (Exception ignored) {}
    }

    private static void stopPlayer() {
        try {
            if (player != null) {
                player.stop();
                player.release();
            }
        } catch (Exception ignored) {}
        player = null;
    }

    private static void closeQuiet() {
        closed = true;
        if (reg != null) {
            try { reg.remove(); } catch (Exception ignored) {}
            reg = null;
        }
        stopPlayer();
        if (frameBmp != null) {
            try { frameBmp.recycle(); } catch (Exception ignored) {}
            frameBmp = null;
        }
    }

    private static Button gold(MainActivity a, String text) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(MainActivity.INK);
        b.setBackground(a.round(MainActivity.GOLD, a.dp(12)));
        return b;
    }

    private static LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(4, 0, 4, 0);
        return p;
    }
}
