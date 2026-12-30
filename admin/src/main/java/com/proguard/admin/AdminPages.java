package com.proguard.admin;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Alt menyunun vərəqləri: əmr, məlumat, marşrut, fayl. */
final class AdminPages {
    private AdminPages() {}

    static void commands(MainActivity a) {
        a.requireDevice(d -> {
            String id = d.getId();
            LinearLayout box = sheet(a);

            box.addView(section(a, "CANLI"));
            box.addView(btn(a, "Canlı bax və qulaq as", () -> AdminLive.open(a, id)));

            box.addView(section(a, "SƏS YAZISI"));
            box.addView(btn(a, "Səs yazısını başlat", () -> a.sendCommand(id, "start_audio", "")));
            box.addView(btn(a, "Səs yazısını dayandır", () -> a.sendCommand(id, "stop_audio", "")));

            box.addView(section(a, "ŞƏKİL VƏ VİDEO"));
            box.addView(btn(a, "Ön kamera şəkli", () -> a.sendCommand(id, "take_photo", "front")));
            box.addView(btn(a, "Arxa kamera şəkli", () -> a.sendCommand(id, "take_photo", "back")));
            box.addView(btn(a, "Ön video", () -> a.sendCommand(id, "take_video", "front")));
            box.addView(btn(a, "Arxa video", () -> a.sendCommand(id, "take_video", "back")));

            box.addView(section(a, "TELEFON"));
            box.addView(btn(a, "Məkanı yenilə", () -> a.sendCommand(id, "locate", "")));
            box.addView(btn(a, "Zəng et (səs çıxsın)", () -> a.sendCommand(id, "ring", "")));
            box.addView(btn(a, "Telefonu kilidlə", () -> a.sendCommand(id, "lock", "")));

            box.addView(section(a, "NƏZARƏT"));
            box.addView(btn(a, "Ayar blokunu aç", () -> a.sendCommand(id, "unblock_settings", "")));
            box.addView(btn(a, "Qalereyaya bax", () -> a.sendCommand(id, "sync_gallery", "")));
            box.addView(btn(a, "Child-ı aç", () -> a.sendCommand(id, "open_app", "")));
            box.addView(btn(a, "İkonu gizlət", () -> a.sendCommand(id, "hide_icon", "")));
            box.addView(btn(a, "İkonu göstər", () -> a.sendCommand(id, "show_icon", "")));
            box.addView(btn(a, "Bildirişi sakit et", () -> a.sendCommand(id, "quiet_notification", "")));
            box.addView(btn(a, "Bildirişi göstər", () -> a.sendCommand(id, "show_notification", "")));

            showPage(a, "Əmrlər", box);
        });
    }

    static void data(MainActivity a) {
        a.requireDevice(d -> {
            LinearLayout box = sheet(a);
            long lastSeen = a.tsMillis(d.get("lastSeen"));
            String online = lastSeen == 0 ? "Hələ məlumat yoxdur"
                    : ((System.currentTimeMillis() - lastSeen) < 5 * 60000L ? "Onlayn"
                    : "Son əlaqə " + ((System.currentTimeMillis() - lastSeen) / 60000L) + " dəq əvvəl");
            box.addView(info(a, online));
            String net = d.getString("network");
            if (net != null) box.addView(info(a, "İnternet: " + net));
            Long usedMB = d.getLong("dataUsedMB");
            if (usedMB != null) {
                Long capMB = d.getLong("dataCapMB");
                String month = d.getString("dataMonth");
                Boolean wifiOnly = d.getBoolean("uploadWifiOnly");
                box.addView(info(a, "Mobil data" + (month == null ? "" : " (" + month + ")") + ": " + usedMB + " MB"
                        + (capMB != null && capMB > 0 ? " / " + capMB + " MB" : "")));
                box.addView(info(a, "Yükləmə yalnız Wi-Fi-da: " + (wifiOnly == null || wifiOnly ? "açıq (qənaət)" : "sönülü")));
                box.addView(btn(a, "Data qənaəti ayarları", () -> dataSaver(a, d.getId(), d)));
            }
            String audio = d.getString("audioStatus");
            if (audio != null && !audio.isEmpty()) box.addView(info(a, "Səs: " + audio));
            String svc = d.getString("serviceStatus");
            if (svc != null && !svc.isEmpty()) box.addView(info(a, svc));
            String err = d.getString("locationError");
            if (err != null && !err.isEmpty()) box.addView(info(a, err));
            box.addView(btn(a, "Giriş kilidi", () -> AdminGate.choose(a)));
            box.addView(btn(a, "Yenilənmə", () -> update(a)));
            box.addView(btn(a, "Cihaz ayarları", () -> settings(a, d.getId())));
            box.addView(btn(a, "Telegram xəbərdarlıq", () -> telegram(a, d.getId(), d)));
            box.addView(btn(a, "Bu məkanla zona yarat", () -> {
                Double lat = d.getDouble("latitude");
                Double lng = d.getDouble("longitude");
                if (lat == null || lng == null) a.toast("Məkan hələ gəlməyib.");
                else a.showZoneDialog(d.getId(), lat, lng);
            }));
            addUsage(a, d, box);
            box.addView(btn(a, "Bu telefonu siyahıdan çıxart", () -> removeDevice(a, d.getId(), d.getString("childName"))));
            box.addView(btn(a, "Çıxış", a::logout));
            showPage(a, "Məlumat", box);
        });
    }

    @SuppressWarnings("unchecked")
    private static void addUsage(MainActivity a, DocumentSnapshot d, LinearLayout box) {
        Object usageObj = d.get("usage");
        if (!(usageObj instanceof List)) return;
        List<Map<String, Object>> usage = (List<Map<String, Object>>) usageObj;
        Set<String> blocked = new HashSet<>();
        Object blockedObj = d.get("blockedApps");
        if (blockedObj instanceof List) for (Object b : (List<?>) blockedObj) if (b instanceof String) blocked.add((String) b);
        int shown = 0;
        for (Map<String, Object> u : usage) {
            if (shown++ >= 8) break;
            String pkg = u.get("package") instanceof String ? (String) u.get("package") : "";
            String nm = u.get("appName") instanceof String ? (String) u.get("appName") : pkg;
            long ms = u.get("foregroundMs") instanceof Number ? ((Number) u.get("foregroundMs")).longValue() : 0;
            boolean off = blocked.contains(pkg);
            final String fpkg = pkg;
            Runnable toggle = () -> {
                a.sendCommand(d.getId(), off ? "unblock" : "block", fpkg);
                Set<String> nb = new HashSet<>(blocked);
                if (off) nb.remove(fpkg); else nb.add(fpkg);
                a.db.collection("devices").document(d.getId()).update("blockedApps", new ArrayList<>(nb));
            };
            if (off) {
                box.addView(btn(a, "Aç: " + nm + " · " + a.fmtDuration(ms), toggle));
            } else {
                LinearLayout rowB = new LinearLayout(a);
                rowB.setOrientation(LinearLayout.HORIZONTAL);
                Button main = (Button) btn(a, "Blokla: " + nm + " · " + a.fmtDuration(ms), toggle);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                main.setLayoutParams(mlp);
                rowB.addView(main);
                Button plus = (Button) btn(a, "⏱", () -> askBlockDuration(a, d.getId(), fpkg, nm, blocked));
                plus.setLayoutParams(new LinearLayout.LayoutParams(a.dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
                rowB.addView(plus);
                box.addView(rowB);
            }
        }
    }

    private static void askBlockDuration(MainActivity a, String deviceId, String pkg, String nm, Set<String> blocked) {
        final String[] labels = {"30 dəqiqə", "1 saat", "2 saat", "4 saat", "Müddətsiz"};
        final int[] mins = {30, 60, 120, 240, 0};
        new android.app.AlertDialog.Builder(a)
                .setTitle(nm + " — neçə müddət bloklansın?")
                .setItems(labels, (dlg, w) -> {
                    a.sendCommand(deviceId, "block", mins[w] > 0 ? pkg + "|" + mins[w] : pkg);
                    Set<String> nb = new HashSet<>(blocked);
                    nb.add(pkg);
                    a.db.collection("devices").document(deviceId).update("blockedApps", new ArrayList<>(nb));
                    a.toast(mins[w] > 0 ? (nm + " " + labels[w] + " bloklandı") : (nm + " bloklandı"));
                })
                .setNegativeButton("Ləğv", null).show();
    }

    static void files(MainActivity a) {
        a.requireDevice(d -> AdminArchive.open(a, d));
    }

    static void alerts(MainActivity a) {
        String body = a.recentAlerts.isEmpty() ? "Yeni xəbərdarlıq yoxdur." : String.join("\n", a.recentAlerts);
        new AlertDialog.Builder(a).setTitle("Xəbərdarlıqlar").setMessage(body).setPositiveButton("Oldu", null).show();
    }

    static void update(MainActivity a) {
        LinearLayout box = sheet(a);
        box.addView(info(a, "Bu, sənin telefonundakı Admin proqramıdır."));
        box.addView(info(a, "Test sönülü olanda hamıya verilən versiya gəlir. Test yananda yalnız sınaq versiyası gəlir."));
        Switch test = new Switch(a);
        test.setText("Test rejiminə qoşul");
        test.setTextColor(MainActivity.CREAM);
        test.setChecked(Updater.isTest(a));
        test.setOnCheckedChangeListener((b, on) -> Updater.setTest(a, on));
        box.addView(test);
        box.addView(btn(a, "Yenilənməni yoxla", () -> Updater.check(a, true)));
        dialog(a, "Yenilənmə", box);
    }

    static void settings(MainActivity a, String deviceId) {
        LinearLayout box = sheet(a);
        final int[] quality = {1};
        final int[] sens = {1};
        final int[] auto = {0};
        final int[] gallery = {0};
        final int[] recMode = {1};
        EditText still = numberBox(a, "özün yaz, məsələn 20");
        EditText days = numberBox(a, "özün yaz, məsələn 14");
        TextView chosen = info(a, "Seçim: səs Normal, həssaslıq Normal, Drive özü yükləməsin.");
        box.addView(info(a, "Rəqəmi özün yaz. Hazır siyahı yoxdur."));
        box.addView(info(a, "Səs keyfiyyəti"));
        box.addView(choiceRow(a, new String[]{"Zəif", "Normal", "Yaxşı"}, new int[]{0, 1, 2}, quality, chosen, "səs"));
        box.addView(info(a, "Səsə həssaslıq"));
        box.addView(choiceRow(a, new String[]{"Az", "Normal", "Çox"}, new int[]{0, 1, 2}, sens, chosen, "həssaslıq"));
        box.addView(info(a, "Neçə dəqiqə tərpənməsə xəbər gəlsin"));
        box.addView(still);
        box.addView(info(a, "Səs neçə gündən sonra silinsin? 0 yazsan silinməz."));
        EditText audioDays = numberBox(a, "özün yaz, məsələn 30");
        box.addView(audioDays);
        box.addView(info(a, "Drive-da fayl neçə gün qalsın"));
        box.addView(days);
        box.addView(info(a, "Video neçə saniyə çəkilsin"));
        EditText video = numberBox(a, "özün yaz, məsələn 15");
        box.addView(video);
        box.addView(info(a, "Səs yazısı rejimi"));
        box.addView(info(a, "Əl ilə: yalnız sən başladanda. Cədvəl: aşağıdakı saat aralığında özü yazır. Daim: fasiləsiz yazır (batareya/yer çox gedir)."));
        box.addView(choiceRow(a, new String[]{"Əl ilə", "Cədvəl", "Daim"}, new int[]{0, 1, 2}, recMode, chosen, "yazı rejimi"));
        box.addView(info(a, "Cədvəl başlanğıcı"));
        EditText start = numberBox(a, "08:00");
        start.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        box.addView(start);
        box.addView(info(a, "Cədvəl sonu"));
        EditText end = numberBox(a, "17:00");
        end.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        box.addView(end);
        box.addView(info(a, "Hansı proqram bağlansın"));
        EditText block = numberBox(a, "özün yaz, məsələn YouTube");
        block.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        box.addView(block);
        box.addView(info(a, "Google Drive-a özü göndərsin?"));
        box.addView(info(a, "Yanıq: səs, şəkil və video özü gedir. Sönülü: yalnız sən yüklə deyəndə."));
        box.addView(choiceRow(a, new String[]{"Sönülü", "Yanıq"}, new int[]{0, 1}, auto, chosen, "drive"));
        box.addView(info(a, "Qalereya özü Drive-a getsin?"));
        box.addView(choiceRow(a, new String[]{"Sönülü", "Yanıq"}, new int[]{0, 1}, gallery, chosen, "qalereya"));
        box.addView(chosen);
        box.addView(btn(a, "Göndər", () -> {
            String audio = audioDays.getText().toString().trim();
            String payload = "audioQuality=" + quality[0]
                    + ";loudSensitivity=" + sens[0]
                    + addNum("stillMinutes", still.getText().toString())
                    + addNum("driveRetentionDays", days.getText().toString())
                    + addNum("audioDeleteDays", audio)
                    + ";audioMonthDelete=" + (audio.isEmpty() || "0".equals(audio) ? "false" : "true")
                    + addNum("videoSeconds", video.getText().toString())
                    + addText("scheduleStart", start.getText().toString())
                    + addText("scheduleEnd", end.getText().toString())
                    + ";recordMode=" + recMode[0]
                    + ";scheduleEnabled=" + (recMode[0] == 1 ? "true" : "false")
                    + ";scheduleDaysMask=127"
                    + addText("blockApp", block.getText().toString())
                    + ";driveAutoUpload=" + (auto[0] == 1 ? "true" : "false")
                    + ";galleryAuto=" + (gallery[0] == 1 ? "true" : "false");
            a.sendCommand(deviceId, "set_settings", payload);
        }));
        showPage(a, "Ayarlar", box);
    }

    static void telegram(MainActivity a, String deviceId, DocumentSnapshot d) {
        LinearLayout box = sheet(a);
        box.addView(info(a, "Tokeni bir dəfə bura yaz — uşağın telefonuna avtomatik gedir və orada qalır. Token APK-da saxlanılmır."));
        box.addView(info(a, "Bot tokeni (BotFather-dən)"));
        EditText token = numberBox(a, "məs. 123456:ABC...");
        token.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        String curTk = d.getString("telegramToken");
        if (curTk != null) token.setText(curTk);
        box.addView(token);
        box.addView(info(a, "Chat ID-lər (vergüllə, məs. 123,456)"));
        EditText ids = numberBox(a, "məs. 123456789");
        ids.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        String curIds = d.getString("telegramChatIds");
        if (curIds != null) ids.setText(curIds);
        box.addView(ids);
        box.addView(btn(a, "Yadda saxla", () -> {
            Map<String, Object> m = new HashMap<>();
            m.put("telegramToken", token.getText().toString().trim());
            m.put("telegramChatIds", ids.getText().toString().trim());
            a.db.collection("devices").document(deviceId).update(m)
                    .addOnSuccessListener(r -> a.toast("Telegram ayarı uşağa göndərildi."))
                    .addOnFailureListener(e -> a.toast("Saxlanmadı: " + a.msgOf(e)));
        }));
        showPage(a, "Telegram xəbərdarlıq", box);
    }

    static void dataSaver(MainActivity a, String deviceId, DocumentSnapshot d) {
        LinearLayout box = sheet(a);
        box.addView(info(a, "Uşağın SIM internetini qoruyur ki, 5 GB tarif aya çatsın."));
        Long usedMB = d.getLong("dataUsedMB");
        Long capMB = d.getLong("dataCapMB");
        if (usedMB != null) box.addView(info(a, "Bu ay mobil data: " + usedMB + " MB"
                + (capMB != null && capMB > 0 ? " / " + capMB + " MB" : "")));
        final int[] wifiOnly = { Boolean.FALSE.equals(d.getBoolean("uploadWifiOnly")) ? 0 : 1 };
        TextView chosen = info(a, "");
        box.addView(info(a, "Drive-a yükləmə yalnız Wi-Fi-da olsun?"));
        box.addView(info(a, "Yalnız Wi-Fi: yazılar yalnız Wi-Fi tapılanda göndərilir (mobil data yeyilmir, tövsiyə olunur). Sönülü: mobil datada da göndərir."));
        box.addView(choiceRow(a, new String[]{"Sönülü", "Yalnız Wi-Fi"}, new int[]{0, 1}, wifiOnly, chosen, "Wi-Fi yükləmə"));
        box.addView(info(a, "Aylıq mobil data limiti (MB). Məs. 4800 = 4.8 GB. 0 = limit yoxdur."));
        EditText cap = numberBox(a, capMB == null ? "4800" : String.valueOf(capMB));
        box.addView(cap);
        box.addView(chosen);
        box.addView(btn(a, "Göndər", () -> {
            String payload = "uploadWifiOnly=" + (wifiOnly[0] == 1 ? "true" : "false")
                    + addNum("dataCapMB", cap.getText().toString());
            a.sendCommand(deviceId, "set_settings", payload);
        }));
        showPage(a, "Data qənaəti", box);
    }

    private static String addNum(String key, String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) return "";
        return ";" + key + "=" + v;
    }

    private static String addText(String key, String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) return "";
        return ";" + key + "=" + v.replace(";", " ").replace("=", " ");
    }

    private static EditText numberBox(MainActivity a, String hint) {
        EditText e = field(a, "");
        e.setHint(hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    private static LinearLayout choiceRow(MainActivity a, String[] labels, int[] values, int[] slot, TextView chosen, String name) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            int value = values[i];
            String label = labels[i];
            Button b = btn(a, label, () -> {
                slot[0] = value;
                chosen.setText("Seçildi: " + name + " = " + label);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(a.dp(4), 0, a.dp(4), 0);
            row.addView(b, lp);
        }
        return row;
    }

    static void removeDevice(MainActivity a, String deviceId, String name) {
        new AlertDialog.Builder(a)
                .setTitle("Telefonu çıxart")
                .setMessage((name == null || name.isEmpty() ? "Bu telefon" : name)
                        + " sənin siyahından silinsin? Uşağın telefonundakı proqram özü silinmir.")
                .setPositiveButton("Çıxart", (d, w) -> a.db.collection("devices").document(deviceId).delete()
                        .addOnSuccessListener(r -> {
                            if (deviceId.equals(a.selectedId)) a.selectedId = null;
                            a.toast("Telefon siyahıdan çıxarıldı.");
                        })
                        .addOnFailureListener(e -> a.toast("Çıxarıla bilmədi. Firebase Rules köhnədirsə, yeni qaydanı Publish et.")))
                .setNegativeButton("Ləğv", null)
                .show();
    }

    private static void labeled(MainActivity a, LinearLayout box, String label, EditText field) {
        box.addView(info(a, label));
        box.addView(field);
    }

    private static void openDrive(MainActivity a, DocumentSnapshot d) {
        String fid = d.getString("driveFolderId");
        if (fid == null || fid.isEmpty()) a.toast("Drive qovluğu hələ yoxdur.");
        else {
            try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/drive/folders/" + fid))); }
            catch (Exception e) { a.toast("Drive açıla bilmədi."); }
        }
    }

    private static LinearLayout sheet(MainActivity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        return box;
    }

    private static Button btn(MainActivity a, String text, Runnable action) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        b.setTextColor(android.graphics.Color.parseColor("#13212E"));
        b.setTextSize(16);
        b.setBackgroundColor(android.graphics.Color.WHITE);
        b.setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = a.dp(1);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private static void showPage(MainActivity a, String title, View content) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(android.graphics.Color.parseColor("#F2F5FA"));
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(MainActivity.OLIVE);
        bar.setPadding(a.dp(8), a.dp(8), a.dp(12), a.dp(8));
        Button back = new Button(a);
        back.setText("Geri");
        back.setAllCaps(false);
        back.setTextColor(MainActivity.INK);
        back.setBackground(a.round(MainActivity.GOLD, a.dp(12)));
        back.setOnClickListener(v -> {
            String email = "";
            try {
                if (a.auth.getCurrentUser() != null && a.auth.getCurrentUser().getEmail() != null)
                    email = a.auth.getCurrentUser().getEmail();
            } catch (Exception ignored) {}
            AdminChrome.shell(a, email);
        });
        bar.addView(back);
        TextView t = a.tv(title, 18, MainActivity.CREAM, true);
        t.setPadding(a.dp(12), 0, 0, 0);
        bar.addView(t);
        root.addView(bar);
        ScrollView sv = new ScrollView(a);
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        a.homeScreen = false;
        a.setContentView(root);
    }

    private static TextView info(MainActivity a, String text) {
        TextView t = a.tv(text, 13, MainActivity.INK, false);
        t.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(8));
        return t;
    }

    private static TextView section(MainActivity a, String text) {
        TextView t = a.tv(text, 12, MainActivity.OLIVE, true);
        t.setPadding(a.dp(6), a.dp(16), a.dp(6), a.dp(6));
        return t;
    }

    private static EditText field(MainActivity a, String value) {
        EditText e = new EditText(a);
        e.setText(value); e.setTextColor(MainActivity.INK); e.setSingleLine(true);
        return e;
    }

    private static ScrollView scroll(MainActivity a, View v) { ScrollView s = new ScrollView(a); s.addView(v); return s; }

    private static void dialog(MainActivity a, String title, View content) {
        new AlertDialog.Builder(a).setTitle(title).setView(scroll(a, content)).setNegativeButton("Bağla", null).show();
    }
}
