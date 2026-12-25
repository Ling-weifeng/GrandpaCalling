package cn.qsd.probe;

import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;

/** Optional caller ID role. Never block, silence, reject, answer or redirect a phone call. */
public final class CallerId extends CallScreeningService {
    @Override public void onScreenCall(Call.Details details) {
        if (Build.VERSION.SDK_INT >= 29 && details.getCallDirection() == Call.Details.DIRECTION_OUTGOING) return;
        // Release Telecom before doing any application work, even if sync is paused.
        respondToCall(details, new CallResponse.Builder().setDisallowCall(false).build());
        if (Build.VERSION.SDK_INT < 29 || details.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        Uri uri = details.getHandle();
        if (uri != null && "tel".equalsIgnoreCase(uri.getScheme()))
            PhoneMonitor.screened(uri.getSchemeSpecificPart());
    }
}
