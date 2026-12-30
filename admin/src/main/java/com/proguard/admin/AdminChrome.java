package com.proguard.admin;

import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Xəritə ekranının görünüşü: zeytun başlıq, qızılı kartlar, alt menyu. */
final class AdminChrome {
    private AdminChrome() {}

    static void auth(MainActivity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundColor(MainActivity.OLIVE_DEEP);
        box.setPadding(a.dp(28), a.dp(48), a.dp(28), a.dp(28));
        TextView logo = a.tv("P", 22, MainActivity.OLIVE_DEEP, true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(a.oval(MainActivity.GOLD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(64), a.dp(64));
        lp.bottomMargin = a.dp(16);
        logo.setLayoutParams(lp);
        box.addView(logo);
        box.addView(a.tv("ProGuard™", 28, MainActivity.CREAM, true));
        box.addView(a.tv("Valideyn hesabı", 14, MainActivity.GOLD, false));
        EditText email = field(a, "E-poçt", false);
        EditText pass = field(a, "Şifrə", true);
        box.addView(a.gap(18));
        box.addView(email);
        box.addView(pass);
        Button login = gold(a, "Daxil ol");
        Button create = olive(a, "Yeni hesab yarat");
        Button google = olive(a, "Google ilə daxil ol");
        login.setOnClickListener(v -> a.authEmail(email, pass, false));
        create.setOnClickListener(v -> a.authEmail(email, pass, true));
        google.setOnClickListener(v -> a.googleLauncher.launch(a.googleClient.getSignInIntent()));
        box.addView(login);
        box.addView(create);
        box.addView(google);
        a.setContentView(box);
    }

    static void shell(MainActivity a, String email) {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(MainActivity.OLIVE_DEEP);
        a.map = new MapView(a);
        a.map.setElevation(0f);
        root.addView(a.map, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setBackgroundColor(MainActivity.OLIVE);
        LinearLayout header = new LinearLayout(a);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(6));
        TextView avatar = a.tv("P", 16, MainActivity.OLIVE_DEEP, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(a.oval(MainActivity.GOLD));
        avatar.setOnClickListener(v -> new android.app.AlertDialog.Builder(a)
                .setTitle("Hesab")
                .setMessage("Bu hesabdan çıxıb başqa hesabla girmək istəyirsən?")
                .setPositiveButton("Çıxış", (d, w) -> a.logout())
                .setNegativeButton("Qal", null).show());
        header.addView(avatar, new LinearLayout.LayoutParams(a.dp(36), a.dp(36)));
        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(a.dp(10), 0, a.dp(8), 0);
        titles.addView(a.tv("ProGuard™", 16, MainActivity.CREAM, true));
        a.mailLine = a.tv(email, 11, Color.parseColor("#AEC2CC"), false);
        titles.addView(a.mailLine);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titles);
        Button bell = circle(a, "!", MainActivity.OLIVE_DEEP, MainActivity.CREAM, a.dp(36));
        bell.setOnClickListener(v -> AdminPages.alerts(a));
        header.addView(bell);
        top.addView(header);

        LinearLayout chipRow = new LinearLayout(a);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        chipRow.setPadding(a.dp(12), a.dp(4), a.dp(12), a.dp(10));
        Button plus = circle(a, "+", MainActivity.TEAL, MainActivity.OLIVE_DEEP, a.dp(42));
        plus.setOnClickListener(v -> a.createPairingCode());
        chipRow.addView(plus);
        a.devicePill = a.tv("Cihaz yoxdur", 14, MainActivity.CREAM, true);
        a.devicePill.setGravity(Gravity.CENTER);
        a.devicePill.setBackground(a.round(MainActivity.OLIVE_DEEP, a.dp(22)));
        a.devicePill.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pillLp.leftMargin = a.dp(10);
        a.devicePill.setLayoutParams(pillLp);
        a.devicePill.setOnClickListener(v -> a.cycleDevice());
        chipRow.addView(a.devicePill);
        top.addView(chipRow);
        top.setElevation(a.dp(6));
        root.addView(top, top());

        LinearLayout bottom = new LinearLayout(a);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(MainActivity.OLIVE);
        bottom.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(10));
        LinearLayout cards = new LinearLayout(a);
        cards.addView(stat(a, "Koordinatlar"));
        cards.addView(stat(a, "Sürət"));
        cards.addView(stat(a, "Batareya"));
        bottom.addView(cards);
        LinearLayout nav = new LinearLayout(a);
        nav.setPadding(0, a.dp(8), 0, a.dp(2));
        nav.addView(navItem(a, "Canlı", () -> a.requireDevice(d -> AdminLive.open(a, d.getId()))));
        nav.addView(navItem(a, "Əmr", () -> AdminPages.commands(a)));
        nav.addView(navItem(a, "Məlumat", () -> AdminPages.data(a)));
        nav.addView(navItem(a, "Fayllar", () -> AdminPages.files(a)));
        bottom.addView(nav);
        bottom.setElevation(a.dp(8));
        FrameLayout.LayoutParams bot = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bot.gravity = Gravity.BOTTOM;
        root.addView(bottom, bot);
        a.map.setOnZonePickListener((lat, lng) -> {
            if (a.selected() != null) a.showZoneDialog(a.selected().getId(), lat, lng);
        });
        LinearLayout zoom = new LinearLayout(a);
        zoom.setOrientation(LinearLayout.VERTICAL);
        zoom.setElevation(a.dp(12));
        Button zin = circle(a, "+", MainActivity.GOLD, MainActivity.INK, a.dp(44));
        Button zout = circle(a, "−", MainActivity.GOLD, MainActivity.INK, a.dp(44));
        zin.setOnClickListener(v -> a.map.zoomIn());
        zout.setOnClickListener(v -> a.map.zoomOut());
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(a.dp(44), a.dp(8));
        zoom.addView(zin);
        zoom.addView(new android.view.View(a), gap);
        zoom.addView(zout);
        FrameLayout.LayoutParams zp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        zp.gravity = Gravity.END | Gravity.BOTTOM;
        zp.rightMargin = a.dp(12);
        zp.bottomMargin = a.dp(230);
        root.addView(zoom, zp);
        a.setContentView(root);
        a.homeScreen = true;
        a.cameraLocked = false;
    }

    private static FrameLayout.LayoutParams top() {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.TOP;
        return p;
    }

    private static LinearLayout stat(MainActivity a, String title) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(a.round(Color.WHITE, a.dp(14)));
        c.setElevation(a.dp(2));
        c.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(108), 1f);
        lp.setMargins(a.dp(5), 0, a.dp(5), 0);
        c.setLayoutParams(lp);
        c.addView(a.tv(title, 11, MainActivity.GOLD, true));
        if ("Koordinatlar".equals(title)) {
            a.latLine = a.tv("—", 11, MainActivity.INK, false);
            a.lngLine = a.tv("—", 11, MainActivity.INK, true);
            c.addView(a.latLine);
            c.addView(a.lngLine);
        } else if ("Sürət".equals(title)) {
            a.speedLine = a.tv("0 km/saat", 13, MainActivity.INK, true);
            c.addView(a.gap(6));
            c.addView(a.speedLine);
        } else {
            a.chargeLine = a.tv("məlumat yoxdur", 11, MainActivity.INK, false);
            a.batLine = a.tv("—", 18, MainActivity.INK, true);
            c.addView(a.chargeLine);
            c.addView(a.batLine);
        }
        return c;
    }

    static Button circle(MainActivity a, String text, int bg, int fg, int size) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fg);
        b.setTextSize(16);
        b.setBackground(a.oval(bg));
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0); b.setMinHeight(0); b.setMinimumWidth(0); b.setMinimumHeight(0);
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return b;
    }

    private static LinearLayout navItem(MainActivity a, String label, Runnable action) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button b = circle(a, label.substring(0, 1), MainActivity.OLIVE_DEEP, MainActivity.CREAM, a.dp(52));
        b.setOnClickListener(v -> action.run());
        col.addView(b);
        TextView lab = a.tv(label, 11, MainActivity.CREAM, false);
        lab.setGravity(Gravity.CENTER);
        lab.setPadding(0, a.dp(4), 0, 0);
        col.addView(lab);
        col.setOnClickListener(v -> action.run());
        return col;
    }

    private static EditText field(MainActivity a, String hint, boolean password) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setHintTextColor(Color.parseColor("#7F93A0"));
        e.setTextColor(MainActivity.CREAM);
        e.setSingleLine(true);
        e.setBackground(a.round(Color.parseColor("#1C3542"), a.dp(12)));
        e.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(10);
        e.setLayoutParams(lp);
        if (password) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    private static Button gold(MainActivity a, String text) {
        Button b = new Button(a);
        b.setText(text); b.setAllCaps(false); b.setTextColor(MainActivity.INK);
        b.setBackground(a.round(MainActivity.GOLD, a.dp(14)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(14); b.setLayoutParams(lp); return b;
    }

    private static Button olive(MainActivity a, String text) {
        Button b = new Button(a);
        b.setText(text); b.setAllCaps(false); b.setTextColor(MainActivity.CREAM);
        b.setBackground(a.round(MainActivity.OLIVE, a.dp(14)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = a.dp(8); b.setLayoutParams(lp); return b;
    }
}
