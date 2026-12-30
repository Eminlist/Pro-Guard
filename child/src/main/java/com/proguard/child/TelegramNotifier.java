package com.proguard.child;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Telegram bot ilə valideynlərə xəbərdarlıq göndərir.
 * Token APK-ya yazılmır; Child ayarlarında daxil edilir və telefonda saxlanılır.
 * Chat ID-lər telefonda ayar kimi saxlanılır (BuildConfig-da boşdursa).
 */
public final class TelegramNotifier {
    private static final String PREFS = "proguard_media";

    private TelegramNotifier() {}

    public static String getToken(Context ctx) {
        String t = BuildConfig.TELEGRAM_BOT_TOKEN;
        if (!TextUtils.isEmpty(t)) return t;
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            return p.getString("telegram_token", "");
        } catch (Exception e) { return ""; }
    }

    public static List<String> getChatIds(Context ctx) {
        List<String> out = new ArrayList<>();
        String fromBuild = BuildConfig.TELEGRAM_CHAT_IDS;
        if (!TextUtils.isEmpty(fromBuild)) {
            for (String s : fromBuild.split("[,;\\s]+")) {
                String v = s.trim();
                if (!v.isEmpty() && !out.contains(v)) out.add(v);
            }
        }
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String saved = p.getString("telegram_chat_ids", "");
            if (!TextUtils.isEmpty(saved)) {
                for (String s : saved.split("[,;\\s]+")) {
                    String v = s.trim();
                    if (!v.isEmpty() && !out.contains(v)) out.add(v);
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static void saveSettings(Context ctx, String token, String chatIds) {
        try {
            SharedPreferences.Editor e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
            if (token != null) e.putString("telegram_token", token.trim());
            if (chatIds != null) e.putString("telegram_chat_ids", chatIds.trim());
            e.apply();
        } catch (Exception ignored) {}
    }

    public static boolean isConfigured(Context ctx) {
        return !TextUtils.isEmpty(getToken(ctx)) && !getChatIds(ctx).isEmpty();
    }

    /** Fon axınından çağırılır. */
    public static void sendAsync(final Context ctx, final String text) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> send(app, text), "proguard-telegram").start();
    }

    public static boolean send(Context ctx, String text) {
        String token = getToken(ctx);
        if (TextUtils.isEmpty(token)) return false;
        boolean anyOk = false;
        for (String chatId : getChatIds(ctx)) {
            try {
                String body = "chat_id=" + java.net.URLEncoder.encode(chatId, "UTF-8")
                        + "&text=" + java.net.URLEncoder.encode(text, "UTF-8")
                        + "&disable_web_page_preview=true";
                HttpURLConnection conn = (HttpURLConnection) new URL(
                        "https://api.telegram.org/bot" + token + "/sendMessage").openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                conn.disconnect();
                if (code == 200) anyOk = true;
            } catch (Exception ignored) {}
        }
        return anyOk;
    }

    public static boolean testSend(Context ctx) {
        if (!isConfigured(ctx)) return false;
        final boolean[] ok = {false};
        Thread t = new Thread(() -> {
            try { ok[0] = send(ctx, "ProGuard: Telegram xəbərdarlığı işləyir ✓"); }
            catch (Exception ignored) {}
        });
        t.start();
        try { t.join(20000); } catch (Exception ignored) {}
        return ok[0];
    }
}
