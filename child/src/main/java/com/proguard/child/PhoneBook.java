package com.proguard.child;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CallLog;
import android.provider.ContactsContract;

import androidx.core.content.ContextCompat;

import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Zəng jurnalı və kontakt adları. Zəngin səsi yazılmır, SMS oxunmur. */
public final class PhoneBook {
    private PhoneBook() {}

    public static void push(Context ctx, String uid) {
        if (uid == null || uid.isEmpty()) return;
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                List<Map<String, Object>> calls = calls(app);
                List<Map<String, Object>> contacts = contacts(app);
                Map<String, Object> data = new HashMap<>();
                data.put("callLog", calls);
                data.put("contactList", contacts);
                FirebaseFirestore.getInstance().collection("devices").document(uid).update(data);
            } catch (Exception ignored) {}
        }, "proguard-phonebook").start();
    }

    private static List<Map<String, Object>> calls(Context ctx) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return out;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                    new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    null, null, CallLog.Calls.DATE + " DESC");
            if (c == null) return out;
            while (c.moveToNext() && out.size() < 40) {
                Map<String, Object> m = new HashMap<>();
                m.put("number", c.getString(0) == null ? "" : c.getString(0));
                m.put("name", c.getString(1) == null ? "" : c.getString(1));
                int type = c.getInt(2);
                m.put("kind", type == CallLog.Calls.OUTGOING_TYPE ? "Gedən" : type == CallLog.Calls.MISSED_TYPE ? "Buraxılan" : "Gələn");
                m.put("date", c.getLong(3));
                m.put("sec", c.getLong(4));
                out.add(m);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        return out;
    }

    private static List<Map<String, Object>> contacts(Context ctx) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return out;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
            if (c == null) return out;
            while (c.moveToNext() && out.size() < 80) {
                Map<String, Object> m = new HashMap<>();
                String name = c.getString(0);
                String number = c.getString(1);
                if ((name == null || name.isEmpty()) && (number == null || number.isEmpty())) continue;
                m.put("name", name == null ? "" : name);
                m.put("number", number == null ? "" : number);
                out.add(m);
            }
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        return out;
    }
}
