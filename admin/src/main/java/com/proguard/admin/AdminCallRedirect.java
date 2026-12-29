package com.proguard.admin;

import android.content.Intent;
import android.net.Uri;
import android.telecom.CallRedirectionService;
import android.telecom.PhoneAccountHandle;
import android.telephony.PhoneNumberUtils;

/** Zəngdə yalnız yadda saxlanmış rəqəm yığılanda zəngi kəsir və Admin-i açır. */
public class AdminCallRedirect extends CallRedirectionService {
    @Override
    public void onPlaceCall(Uri handle, PhoneAccountHandle initialPhoneAccount, boolean allowInteractiveResponse) {
        try {
            String raw = handle == null ? "" : handle.getSchemeSpecificPart();
            String digits = raw == null ? "" : raw.replaceAll("\\D", "");
            if (digits.isEmpty() || PhoneNumberUtils.isEmergencyNumber(digits)) {
                placeCallUnmodified();
                return;
            }
            String code = getSharedPreferences("admin_gate", MODE_PRIVATE).getString("openCode", "");
            if (code != null && code.length() >= 4 && code.equals(digits)) {
                cancelCall();
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
                return;
            }
        } catch (Exception ignored) {}
        try { placeCallUnmodified(); } catch (Exception ignored) {}
    }
}
