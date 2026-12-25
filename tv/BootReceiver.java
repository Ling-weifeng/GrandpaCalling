package cn.qsd.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Restore only the LAN endpoint. Pairing data is available after user unlock. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        try {
            if (!context.getSharedPreferences("tv-settings", Context.MODE_PRIVATE)
                    .getBoolean("configured", false)
                    || !CallService.protocol(context).state().paired) {
                Log.i("QSD-TV", "AUTO_START_SKIPPED " + action);
                return;
            }
            context.startForegroundService(new Intent(context, CallService.class));
            Log.i("QSD-TV", "AUTO_START " + action);
        } catch (RuntimeException e) {
            // A TV may restrict background starts. Never open the UI as a fallback.
            Log.w("QSD-TV", "AUTO_START_FAILED " + action, e);
        }
    }
}
