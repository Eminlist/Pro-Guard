package com.proguard.child;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Zəng ekranında *#4466# və ya *#*#4466#*#* yığılınca Child açılır. */
public class SecretCodeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Intent open = new Intent(context, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        context.startActivity(open);
    }
}
