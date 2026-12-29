package com.proguard.admin;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Admin ikonunu gizlədir. Açmaq üçün zəngdə adi rəqəm yığılır, ulduz və diyez yoxdur. */
final class AdminHide {
    private AdminHide() {}

    static void ask(MainActivity a) {
        if (Build.VERSION.SDK_INT < 29) {
            a.toast("Bu Android köhnədir. İkon gizlənmir, yoxsa proqramı aça bilməzsən.");
            return;
        }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8));
        box.addView(a.tv("4-dən 8-ə qədər rəqəm yaz. Ulduz və diyez yazma. *#06# kimi kod olmasın.", 13, MainActivity.INK, false));
        EditText code = new EditText(a);
        code.setHint("məsələn 258013");
        code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        code.setText(a.getSharedPreferences("admin_gate", 0).getString("openCode", ""));
        box.addView(code);
        new android.app.AlertDialog.Builder(a).setTitle("Admin-i gizlət").setView(box)
                .setPositiveButton("Gizlət", (d, w) -> {
                    String c = code.getText().toString().trim();
                    if (!c.matches("\\d{4,8}")) { a.toast("Yalnız 4-8 rəqəm. Ulduz və diyez olmasın."); return; }
                    a.getSharedPreferences("admin_gate", 0).edit().putString("openCode", c).apply();
                    a.wantHide = true;
                    RoleManager rm = (RoleManager) a.getSystemService(Context.ROLE_SERVICE);
                    if (rm != null && rm.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION)) afterRole(a);
                    else if (rm != null && a.roleLauncher != null) a.roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_REDIRECTION));
                    else a.toast("Telefon bu açılışa icazə vermədi. İkon qaldı.");
                }).setNegativeButton("Ləğv", null).show();
    }

    static void afterRole(MainActivity a) {
        if (!a.wantHide) return;
        a.wantHide = false;
        if (Build.VERSION.SDK_INT < 29) return;
        RoleManager rm = (RoleManager) a.getSystemService(Context.ROLE_SERVICE);
        if (rm == null || !rm.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION)) {
            a.toast("İcazə verilmədi. İkon qaldı, kod işləməz.");
            return;
        }
        setHidden(a, true);
        String code = a.getSharedPreferences("admin_gate", 0).getString("openCode", "");
        a.toast("Gizləndi. Zəngi aç, " + code + " yaz, yaşıl düyməyə bas. Ulduz yazma.");
    }

    static void show(MainActivity a) {
        setHidden(a, false);
        a.toast("İkon qayıtdı.");
    }

    private static void setHidden(Context context, boolean hidden) {
        PackageManager pm = context.getPackageManager();
        ComponentName alias = new ComponentName(context.getPackageName(), context.getPackageName() + ".LauncherAlias");
        pm.setComponentEnabledSetting(alias,
                hidden ? PackageManager.COMPONENT_ENABLED_STATE_DISABLED : PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP);
        if (!hidden) return;
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(home);
        } catch (Exception ignored) {}
    }
}
