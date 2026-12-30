package com.proguard.admin;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Şəkildəki arxiv: tarix süzgəci, kateqoriya, seçim, saxla və sil. */
final class AdminArchive {
    private static final int BG = MainActivity.OLIVE_DEEP;
    private static final int GOLD = MainActivity.GOLD;
    private static final int MUTED = 0xFFAEC2CC;
    private static final int LINE = 0xFF24303C;
    private static final String[] TABS = {"Məkan", "Kontakt", "Zəng", "Foto", "Səs", "Video"};
    private static final String[] KEYS = {"loc", "sms", "call", "photo", "audio", "video"};
    private static final String[] PHOTO_KEYS = {"all", "camera", "screenshot", "command", "unlock"};
    private static final String[] PHOTO_LABELS = {"Hamısı", "Kamera", "Ekran şəkli", "Əmrlə şəkil", "Kilid açılışı"};

    private AdminArchive() {}

    static void open(MainActivity a, DocumentSnapshot device) {
        State s = new State();
        s.deviceId = device.getId();
        s.model = device.getString("model");
        if (s.model == null || s.model.isEmpty()) s.model = device.getString("deviceName");
        if (s.model == null || s.model.isEmpty()) s.model = "Child";
        s.media = readMedia(device);
        Calendar from = Calendar.getInstance();
        from.add(Calendar.DAY_OF_YEAR, -14);
        from.set(Calendar.HOUR_OF_DAY, 0);
        from.set(Calendar.MINUTE, 0);
        from.set(Calendar.SECOND, 0);
        s.fromMs = from.getTimeInMillis();
        Calendar to = Calendar.getInstance();
        to.set(Calendar.HOUR_OF_DAY, 23);
        to.set(Calendar.MINUTE, 59);
        s.toMs = to.getTimeInMillis();
        build(a, s);
        loadHistory(a, s);
    }

    private static void build(MainActivity a, State s) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(0, a.dp(8), 0, 0);

        LinearLayout head = row(a);
        head.setPadding(a.dp(8), a.dp(6), a.dp(10), a.dp(6));
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = a.tv("‹", 28, GOLD, true);
        back.setPadding(a.dp(8), 0, a.dp(10), 0);
        back.setOnClickListener(v -> a.showDashboard());
        head.addView(back);
        TextView title = a.tv("Məlumatlar", 18, GOLD, true);
        head.addView(title);
        View spacer = new View(a);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        head.addView(spacer);
        head.addView(a.tv(s.model, 14, GOLD, true));
        TextView refresh = a.tv("  ↻", 22, GOLD, true);
        refresh.setPadding(a.dp(10), 0, a.dp(6), 0);
        refresh.setOnClickListener(v -> {
            a.sendCommand(s.deviceId, "refresh_media", "");
            a.toast("Siyahı yenilənir");
            reload(a, s);
        });
        head.addView(refresh);
        root.addView(head);

        TextView backup = chip(a, "Ehtiyat nüsxə", true);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = a.dp(16);
        bp.bottomMargin = a.dp(6);
        backup.setLayoutParams(bp);
        backup.setOnClickListener(v -> backupDialog(a, s.deviceId));
        root.addView(backup);
        TextView gal = chip(a, "Qalereyaya bax", false);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.leftMargin = a.dp(16);
        gp.bottomMargin = a.dp(6);
        gal.setLayoutParams(gp);
        gal.setOnClickListener(v -> {
            a.sendCommand(s.deviceId, "sync_gallery", "");
            a.toast("Qalereya yoxlanır. Bir azdan Foto bölməsində görünəcək.");
        });
        root.addView(gal);

        s.tabRow = row(a);
        s.tabRow.setPadding(a.dp(8), 0, a.dp(8), 0);
        HorizontalScrollView tabs = new HorizontalScrollView(a);
        tabs.setHorizontalScrollBarEnabled(false);
        tabs.addView(s.tabRow);
        root.addView(tabs);

        s.subRow = row(a);
        s.subRow.setPadding(a.dp(8), a.dp(6), a.dp(8), 0);
        HorizontalScrollView subs = new HorizontalScrollView(a);
        subs.setHorizontalScrollBarEnabled(false);
        subs.addView(s.subRow);
        root.addView(subs);

        LinearLayout dates = row(a);
        dates.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(6));
        dates.setGravity(Gravity.CENTER_VERTICAL);
        dates.addView(a.tv("dan", 13, GOLD, false));
        s.fromBtn = dateBtn(a, s.fromMs);
        s.toBtn = dateBtn(a, s.toMs);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dlp.leftMargin = a.dp(6);
        dlp.rightMargin = a.dp(6);
        s.fromBtn.setLayoutParams(dlp);
        s.toBtn.setLayoutParams(dlp);
        s.fromBtn.setOnClickListener(v -> pickDate(a, s, true));
        dates.addView(s.fromBtn);
        dates.addView(a.tv("dək", 13, GOLD, false));
        s.toBtn.setOnClickListener(v -> pickDate(a, s, false));
        dates.addView(s.toBtn);
        root.addView(dates);

        s.list = new LinearLayout(a);
        s.list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        scroll.addView(s.list);
        root.addView(scroll);

        s.bar = row(a);
        s.bar.setGravity(Gravity.CENTER);
        s.bar.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(14));
        TextView range = a.tv("Aralığı yüklə", 14, MainActivity.INK, true);
        range.setGravity(Gravity.CENTER);
        range.setBackground(a.round(GOLD, a.dp(22)));
        range.setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(10));
        range.setOnClickListener(v -> {
            String kind = ("audio".equals(s.tab) || "photo".equals(s.tab) || "video".equals(s.tab)) ? s.tab : "";
            a.sendCommand(s.deviceId, "upload_range", s.fromMs + "|" + s.toMs + "|" + kind);
            a.toast("Bu saat aralığı Drive-a gedir. Sonra tək-tək aç.");
        });
        TextView save = a.tv("Seçiləni yüklə", 14, MainActivity.INK, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(a.round(GOLD, a.dp(22)));
        save.setPadding(a.dp(22), a.dp(10), a.dp(22), a.dp(10));
        save.setOnClickListener(v -> saveSelected(a, s));
        TextView del = a.tv("⌫", 18, 0xFFFFFFFF, true);
        del.setGravity(Gravity.CENTER);
        del.setBackground(a.round(0xFFE07A62, a.dp(22)));
        del.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(a.dp(12), 1);
        View g = new View(a);
        g.setLayoutParams(gap);
        del.setOnClickListener(v -> deleteSelected(a, s));
        s.bar.addView(range);
        s.bar.addView(save);
        s.bar.addView(g);
        s.bar.addView(del);
        root.addView(s.bar);

        FrameLayout frame = new FrameLayout(a);
        frame.setBackgroundColor(BG);
        frame.addView(root);
        a.homeScreen = false;
        a.setContentView(frame);
        paintChips(a, s);
        paintList(a, s);
    }

    private static void paintChips(MainActivity a, State s) {
        s.tabRow.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            final String key = KEYS[i];
            TextView c = chip(a, TABS[i], key.equals(s.tab));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = a.dp(6);
            c.setLayoutParams(lp);
            c.setOnClickListener(v -> { s.tab = key; paintChips(a, s); paintList(a, s); });
            s.tabRow.addView(c);
        }
        s.subRow.removeAllViews();
        boolean photo = "photo".equals(s.tab);
        s.subRow.setVisibility(photo ? View.VISIBLE : View.GONE);
        if (!photo) return;
        for (int i = 0; i < PHOTO_KEYS.length; i++) {
            final String key = PHOTO_KEYS[i];
            TextView c = chip(a, PHOTO_LABELS[i], key.equals(s.photoFilter));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = a.dp(6);
            c.setLayoutParams(lp);
            c.setOnClickListener(v -> { s.photoFilter = key; paintChips(a, s); paintList(a, s); });
            s.subRow.addView(c);
        }
    }

    private static void paintList(MainActivity a, State s) {
        s.list.removeAllViews();
        List<Item> items = filter(s);
        s.bar.setVisibility(mediaTab(s.tab) && !items.isEmpty() ? View.VISIBLE : View.GONE);
        if (items.isEmpty()) {
            s.list.addView(note(a, "Bu aralıqda fayl yoxdur. ↻ ilə siyahını yenilə."));
            return;
        }
        for (Item it : items) s.list.addView(itemRow(a, s, it));
    }

    private static View itemRow(MainActivity a, State s, Item it) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(a.dp(16), a.dp(10), a.dp(14), a.dp(10));
        LinearLayout text = new LinearLayout(a);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView title = a.tv(it.title, 15, GOLD, true);
        text.addView(title);
        text.addView(a.tv(it.when, 12, MUTED, false));
        if (it.sizeLabel != null) text.addView(a.tv(it.sizeLabel, 12, MUTED, false));
        row.addView(text);
        if (it.name != null && ("audio".equals(s.tab) || "photo".equals(s.tab) || "video".equals(s.tab))) {
            TextView play = a.tv("audio".equals(s.tab) ? "Qulaq as" : "Bax", 13, GOLD, true);
            play.setPadding(a.dp(8), 0, a.dp(10), 0);
            String nm = it.name;
            play.setOnClickListener(v -> listen(a, s.deviceId, nm));
            row.addView(play);
        }
        if (it.name != null) {
            TextView box = a.tv(s.picked.contains(it.name) ? "✓" : "", 16, MainActivity.INK, true);
            box.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(a.dp(4));
            boolean on = s.picked.contains(it.name);
            g.setColor(on ? GOLD : 0x00000000);
            g.setStroke(a.dp(2), GOLD);
            box.setBackground(g);
            int sz = a.dp(26);
            box.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            box.setOnClickListener(v -> {
                if (s.picked.contains(it.name)) s.picked.remove(it.name); else s.picked.add(it.name);
                paintList(a, s);
            });
            row.addView(box);
            row.setOnClickListener(v -> box.performClick());
        }
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View line = new View(a);
        line.setBackgroundColor(LINE);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.dp(1)));
        wrap.addView(line);
        return wrap;
    }

    private static List<Item> filter(State s) {
        List<Item> out = new ArrayList<>();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        if ("call".equals(s.tab)) {
            for (Map<String, Object> m : s.calls) {
                long ms = m.get("date") instanceof Number ? ((Number) m.get("date")).longValue() : 0L;
                if (ms > 0 && (ms < s.fromMs || ms > s.toMs)) continue;
                Item it = new Item();
                String name = m.get("name") instanceof String ? (String) m.get("name") : "";
                String num = m.get("number") instanceof String ? (String) m.get("number") : "";
                String kind = m.get("kind") instanceof String ? (String) m.get("kind") : "";
                it.title = name.isEmpty() ? (num.isEmpty() ? "Naməlum" : num) : name;
                it.when = (ms > 0 ? fmt.format(new Date(ms)) : "") + (kind.isEmpty() ? "" : " · " + kind);
                long sec = m.get("sec") instanceof Number ? ((Number) m.get("sec")).longValue() : 0L;
                it.sizeLabel = sec > 0 ? sec + " san" : num;
                out.add(it);
            }
            return out;
        }
        if ("sms".equals(s.tab)) {
            for (Map<String, Object> m : s.contacts) {
                Item it = new Item();
                String name = m.get("name") instanceof String ? (String) m.get("name") : "";
                String num = m.get("number") instanceof String ? (String) m.get("number") : "";
                it.title = name.isEmpty() ? num : name;
                it.when = num;
                out.add(it);
            }
            return out;
        }
        if ("loc".equals(s.tab)) {
            for (double[] p : s.points) {
                long ms = (long) p[2];
                if (ms < s.fromMs || ms > s.toMs) continue;
                Item it = new Item();
                it.title = "Məkan";
                it.when = fmt.format(new Date(ms));
                it.sizeLabel = String.format(Locale.US, "%.5f, %.5f", p[0], p[1]);
                out.add(it);
            }
            return out;
        }
        if (!mediaTab(s.tab)) return out;
        for (Map<String, Object> m : s.media) {
            String kind = m.get("kind") instanceof String ? (String) m.get("kind") : "";
            if (!s.tab.equals(kind)) continue;
            String name = m.get("name") instanceof String ? (String) m.get("name") : "";
            if (name.isEmpty()) continue;
            long sec = m.get("dateAdded") instanceof Number ? ((Number) m.get("dateAdded")).longValue() : 0L;
            long ms = sec > 10_000_000_000L ? sec : sec * 1000L;
            if (ms > 0 && (ms < s.fromMs || ms > s.toMs)) continue;
            if ("photo".equals(s.tab) && !"all".equals(s.photoFilter) && !s.photoFilter.equals(categoryOf(m))) continue;
            Item it = new Item();
            it.name = name;
            it.title = titleFor(kind, categoryOf(m));
            it.when = ms > 0 ? fmt.format(new Date(ms)) : "";
            long size = m.get("size") instanceof Number ? ((Number) m.get("size")).longValue() : 0L;
            it.sizeLabel = size > 0 ? human(size) : null;
            out.add(it);
        }
        return out;
    }

    private static void saveSelected(MainActivity a, State s) {
        if (s.picked.isEmpty()) { a.toast("Əvvəl fayl seç."); return; }
        for (String name : s.picked) a.sendCommand(s.deviceId, "upload_drive", name);
        a.toast(s.picked.size() + " fayl Drive-a yazılır. Telefondakı nüsxə qalır.");
    }

    private static void deleteSelected(MainActivity a, State s) {
        if (s.picked.isEmpty()) { a.toast("Əvvəl fayl seç."); return; }
        new AlertDialog.Builder(a)
                .setTitle("Silinsin?")
                .setMessage(s.picked.size() + " fayl uşağın telefonundan silinəcək. Drive-dakı nüsxə qalır.")
                .setPositiveButton("Sil", (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (String name : s.picked) {
                        if (sb.length() > 0) sb.append('|');
                        sb.append(name);
                    }
                    a.sendCommand(s.deviceId, "delete_media", sb.toString());
                    s.picked.clear();
                    a.toast("Silmə əmri göndərildi");
                })
                .setNegativeButton("Ləğv", null)
                .show();
    }

    private static void backupDialog(MainActivity a, String deviceId) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(8));
        box.setBackgroundColor(0xFF1C2A36);
        box.addView(a.tv("Ehtiyat nüsxə", 18, GOLD, true));
        box.addView(a.tv("Şəkil və videolar Child-dakı Gmail-in Drive/ProGuard qovluğuna yazılır.", 13, MUTED, false));
        CheckBox quality = check(a, "Çəkiliş keyfiyyətini saxla", true);
        CheckBox cats = check(a, "Şəkil kateqoriyalarını saxla", true);
        CheckBox compress = check(a, "Videonu sıx (yeni yazılar kiçik, köhnələr birləşir)", true);
        CheckBox refresh = check(a, "Yer üçün videonu yenidən yüklə", true);
        CheckBox merge = check(a, "Eyni günün videolarını bir faylda birləşdir", true);
        box.addView(quality);
        box.addView(cats);
        box.addView(a.tv("Video", 14, GOLD, true));
        box.addView(compress);
        box.addView(refresh);
        box.addView(merge);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        new AlertDialog.Builder(a)
                .setView(scroll)
                .setPositiveButton("Kopyalamanı başlat", (d, w) -> {
                    String payload = "backupKeepQuality=" + quality.isChecked()
                            + ";backupKeepCategories=" + cats.isChecked()
                            + ";backupCompressVideo=" + compress.isChecked()
                            + ";backupRefreshVideo=" + refresh.isChecked()
                            + ";backupMergeVideo=" + merge.isChecked();
                    a.sendCommand(deviceId, "backup_now", payload);
                })
                .setNegativeButton("Ləğv", null)
                .show();
    }

    private static void reload(MainActivity a, State s) {
        a.db.collection("devices").document(s.deviceId).get().addOnSuccessListener(doc -> {
            s.media = readMedia(doc);
            s.calls = readMaps(doc, "callLog");
            s.contacts = readMaps(doc, "contactList");
            String model = doc.getString("model");
            if (model != null && !model.isEmpty()) s.model = model;
            loadHistory(a, s);
        });
    }

    private static void loadHistory(MainActivity a, State s) {
        a.db.collection("devices").document(s.deviceId).collection("history")
                .orderBy("ts", Query.Direction.DESCENDING).limit(300)
                .get()
                .addOnSuccessListener(snap -> {
                    s.points = new ArrayList<>();
                    for (DocumentSnapshot d : snap.getDocuments()) {
                        Double lat = d.getDouble("lat");
                        Double lng = d.getDouble("lng");
                        long ms = a.tsMillis(d.get("ts"));
                        if (lat == null || lng == null || ms == 0) continue;
                        s.points.add(new double[]{lat, lng, ms});
                    }
                    paintList(a, s);
                })
                .addOnFailureListener(e -> paintList(a, s));
    }

    private static void pickDate(MainActivity a, State s, boolean from) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(from ? s.fromMs : s.toMs);
        new DatePickerDialog(a, (view, y, m, day) -> new TimePickerDialog(a, (tv, hh, mm) -> {
            Calendar n = Calendar.getInstance();
            n.set(y, m, day, hh, mm, from ? 0 : 59);
            if (from) s.fromMs = n.getTimeInMillis(); else s.toMs = n.getTimeInMillis();
            s.fromBtn.setText(stamp(s.fromMs));
            s.toBtn.setText(stamp(s.toMs));
            paintList(a, s);
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> readMedia(DocumentSnapshot d) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = d.get("mediaList");
        if (!(raw instanceof List)) return out;
        for (Object o : (List<?>) raw) if (o instanceof Map) out.add((Map<String, Object>) o);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> readMaps(DocumentSnapshot d, String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = d.get(key);
        if (!(raw instanceof List)) return out;
        for (Object o : (List<?>) raw) if (o instanceof Map) out.add((Map<String, Object>) o);
        return out;
    }

    private static String categoryOf(Map<String, Object> m) {
        Object c = m.get("category");
        if (c instanceof String && !((String) c).isEmpty()) return (String) c;
        String n = String.valueOf(m.get("name")).toLowerCase(Locale.US);
        if (n.contains("screen")) return "screenshot";
        if (n.contains("unlock")) return "unlock";
        if (n.contains("proguard_photo") || n.contains("command")) return "command";
        return "camera";
    }

    private static void listen(MainActivity a, String deviceId, String name) {
        a.toast("Səs hazırlanır — proqramın içində açılacaq.");
        a.sendCommand(deviceId, "fetch_audio", name);
        final com.google.firebase.firestore.ListenerRegistration[] reg = new com.google.firebase.firestore.ListenerRegistration[1];
        final boolean[] done = {false};
        reg[0] = a.db.collection("devices").document(deviceId).addSnapshotListener((snap, err) -> {
            if (snap == null || !snap.exists() || done[0]) return;
            String file = snap.getString("fetchAudioName");
            if (!name.equals(file)) return;
            String url = snap.getString("fetchAudioUrl");
            String error = snap.getString("fetchAudioError");
            if (error != null && !error.isEmpty()) {
                done[0] = true;
                try { if (reg[0] != null) reg[0].remove(); } catch (Exception ignored) {}
                a.toast("Səs alınmadı: " + error);
            } else if (url != null && !url.isEmpty()) {
                done[0] = true;
                try { if (reg[0] != null) reg[0].remove(); } catch (Exception ignored) {}
                playAudio(a, url, name);
            }
        });
    }

    /** Səsi proqramın içində oynadır (Drive lazım deyil — Storage linkini stream edir). */
    private static void playAudio(MainActivity a, String url, String name) {
        try {
            final android.media.MediaPlayer mp = new android.media.MediaPlayer();
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(url);

            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(a.dp(20), a.dp(16), a.dp(20), a.dp(8));
            final TextView status = a.tv("Hazırlanır…", 14, MUTED, false);
            box.addView(status);
            final android.widget.Button toggle = new android.widget.Button(a);
            toggle.setText("Dayandır");
            toggle.setEnabled(false);
            box.addView(toggle);

            android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(a)
                    .setTitle("Səs: " + name)
                    .setView(box)
                    .setNegativeButton("Bağla", null)
                    .create();
            dlg.setOnDismissListener(d -> { try { mp.release(); } catch (Exception ignored) {} });

            toggle.setOnClickListener(v -> {
                try {
                    if (mp.isPlaying()) { mp.pause(); toggle.setText("Oynat"); status.setText("Dayandı"); }
                    else { mp.start(); toggle.setText("Dayandır"); status.setText("Oynayır…"); }
                } catch (Exception ignored) {}
            });
            mp.setOnPreparedListener(m -> { status.setText("Oynayır…"); toggle.setEnabled(true); m.start(); });
            mp.setOnCompletionListener(m -> { status.setText("Bitdi"); toggle.setText("Yenidən"); });
            mp.setOnErrorListener((m, what, extra) -> { status.setText("Oynatma xətası"); return true; });
            mp.prepareAsync();
            dlg.show();
        } catch (Exception e) {
            a.toast("Səs açılmadı: " + e.getMessage());
        }
    }

    private static String titleFor(String kind, String cat) {
        if ("audio".equals(kind)) return "Səs yazısı";
        if ("video".equals(kind)) return "Video";
        if ("screenshot".equals(cat)) return "Ekran şəkli";
        if ("command".equals(cat)) return "Əmrlə şəkil";
        if ("unlock".equals(cat)) return "Kilid açılışı";
        return "Kameradan şəkil";
    }

    private static boolean mediaTab(String tab) {
        return "photo".equals(tab) || "audio".equals(tab) || "video".equals(tab);
    }

    private static String human(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String stamp(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ms));
    }

    private static LinearLayout row(MainActivity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private static TextView chip(MainActivity a, String text, boolean on) {
        TextView t = a.tv(text, 13, on ? MainActivity.INK : GOLD, true);
        t.setPadding(a.dp(12), a.dp(7), a.dp(12), a.dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(a.dp(16));
        g.setColor(on ? GOLD : 0x00000000);
        if (!on) g.setStroke(a.dp(1), GOLD);
        t.setBackground(g);
        return t;
    }

    private static TextView dateBtn(MainActivity a, long ms) {
        TextView t = a.tv(stamp(ms), 12, MainActivity.INK, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(a.round(GOLD, a.dp(16)));
        t.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        return t;
    }

    private static TextView note(MainActivity a, String text) {
        TextView t = a.tv(text, 14, MUTED, false);
        t.setPadding(a.dp(18), a.dp(18), a.dp(18), a.dp(8));
        return t;
    }

    private static CheckBox check(MainActivity a, String label, boolean on) {
        CheckBox c = new CheckBox(a);
        c.setText(label);
        c.setTextColor(MainActivity.CREAM);
        c.setChecked(on);
        return c;
    }

    private static final class State {
        String deviceId;
        String model;
        String tab = "photo";
        String photoFilter = "all";
        long fromMs;
        long toMs;
        List<Map<String, Object>> media = new ArrayList<>();
        List<Map<String, Object>> calls = new ArrayList<>();
        List<Map<String, Object>> contacts = new ArrayList<>();
        List<double[]> points = new ArrayList<>();
        final List<String> picked = new ArrayList<>();
        LinearLayout tabRow, subRow, list, bar;
        TextView fromBtn, toBtn;
    }

    private static final class Item {
        String title;
        String when;
        String sizeLabel;
        String name;
    }
}
