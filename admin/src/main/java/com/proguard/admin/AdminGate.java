package com.proguard.admin;

import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Admin açılış kilidi. Sönülü, barmaq izi, 4 rəqəm, 6 rəqəm və ya hərf. */
final class AdminGate {
    private static final String P = "admin_gate";

    private AdminGate() {}

    static void enter(MainActivity a) {
        if (a.auth.getCurrentUser() == null) { AdminChrome.auth(a); return; }
        String mode = mode(a);
        if (a.gateOpen || "off".equals(mode) || mode.isEmpty()) { a.showDashboard(); return; }
        showLock(a, mode);
    }

    static void choose(MainActivity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        box.addView(a.tv("Birini seç. Sönülü olanda proqram birbaşa açılır.", 13, MainActivity.INK, false));
        box.addView(btn(a, "Sönülü", () -> save(a, "off", "")));
        box.addView(btn(a, "Barmaq izi", () -> {
            int can = BiometricManager.from(a).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
            if (can != BiometricManager.BIOMETRIC_SUCCESS) a.toast("Bu telefonda barmaq izi hazır deyil.");
            else save(a, "finger", "");
        }));
        box.addView(btn(a, "4 rəqəm", () -> askCode(a, "pin4", 4, true)));
        box.addView(btn(a, "6 rəqəm", () -> askCode(a, "pin6", 6, true)));
        box.addView(btn(a, "Hərf", () -> askCode(a, "word", 4, false)));
        new android.app.AlertDialog.Builder(a).setTitle("Giriş kilidi").setView(box).setNegativeButton("Ləğv", null).show();
    }

    private static void askCode(MainActivity a, String mode, int min, boolean digits) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
        EditText one = codeField(a, digits ? "Kod" : "Hərfli kod", digits);
        EditText two = codeField(a, "Yenidən yaz", digits);
        box.addView(one);
        box.addView(two);
        new android.app.AlertDialog.Builder(a).setTitle(digits ? min + " rəqəm" : "Hərfli kod").setView(box)
                .setPositiveButton("Saxla", (d, w) -> {
                    String c = one.getText().toString().trim();
                    if (!c.equals(two.getText().toString().trim())) { a.toast("İki kod eyni deyil."); return; }
                    if (digits) {
                        if (!c.matches("\\d{" + min + "}")) { a.toast("Tam " + min + " rəqəm yaz."); return; }
                    } else if (c.length() < min || !c.matches(".*[A-Za-zƏəİıÖöÜüŞşÇçĞğ].*")) {
                        a.toast("Ən azı " + min + " simvol və bir hərf yaz.");
                        return;
                    }
                    save(a, mode, c);
                }).setNegativeButton("Ləğv", null).show();
    }

    private static void showLock(MainActivity a, String mode) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(28), a.dp(48), a.dp(28), a.dp(28));
        box.setBackgroundColor(MainActivity.OLIVE);
        box.addView(a.tv("PRO GUARD", 26, MainActivity.GOLD, true));
        box.addView(a.tv("finger".equals(mode) ? "Barmaq izini oxut." : "Kodu yaz.", 14, MainActivity.CREAM, false));
        if ("finger".equals(mode)) {
            Button b = btn(a, "Barmaq izi");
            b.setOnClickListener(v -> finger(a));
            box.addView(b);
            a.setContentView(box);
            finger(a);
            return;
        }
        boolean digits = mode.startsWith("pin");
        EditText code = codeField(a, "pin4".equals(mode) ? "4 rəqəm" : "pin6".equals(mode) ? "6 rəqəm" : "Hərfli kod", digits);
        box.addView(code);
        Button open = btn(a, "Aç");
        open.setOnClickListener(v -> {
            if (hash(code.getText().toString().trim()).equals(a.getSharedPreferences(P, 0).getString("hash", ""))) {
                a.gateOpen = true;
                a.showDashboard();
            } else a.toast("Kod səhvdir.");
        });
        box.addView(open);
        a.setContentView(box);
    }

    private static void finger(MainActivity a) {
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Pro Guard")
                .setSubtitle("Admin kilidi")
                .setNegativeButtonText("Ləğv")
                .build();
        new BiometricPrompt(a, ContextCompat.getMainExecutor(a), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                a.gateOpen = true;
                a.showDashboard();
            }
            @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON)
                    a.toast(String.valueOf(errString));
            }
        }).authenticate(info);
    }

    private static void save(MainActivity a, String mode, String code) {
        a.getSharedPreferences(P, 0).edit().putString("mode", mode).putString("hash", code.isEmpty() ? "" : hash(code)).apply();
        a.gateOpen = true;
        a.toast("off".equals(mode) ? "Kilid söndü." : "Giriş kilidi yadda saxlanıldı.");
    }

    private static String mode(MainActivity a) {
        String m = a.getSharedPreferences(P, 0).getString("mode", "off");
        return m == null ? "off" : m;
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder o = new StringBuilder();
            for (byte b : d) o.append(String.format("%02x", b));
            return o.toString();
        } catch (Exception e) { return ""; }
    }

    private static EditText codeField(MainActivity a, String hint, boolean digits) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(MainActivity.INK);
        if (digits) e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        else e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private static Button btn(MainActivity a, String text) {
        return btn(a, text, null);
    }

    private static Button btn(MainActivity a, String text, android.view.View.OnClickListener click) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(MainActivity.INK);
        b.setBackground(a.round(MainActivity.GOLD, a.dp(12)));
        if (click != null) b.setOnClickListener(click);
        return b;
    }
}
