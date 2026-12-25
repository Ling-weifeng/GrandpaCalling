package cn.qsd.probe;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.util.Log;

/** Main looper only. Keep a short-lived recovery record for interrupted alerts. */
final class FinderVolume {
    private static final int STREAM = AudioManager.STREAM_ALARM;
    private static final String SAVED = "finderBefore", WHEN = "finderChanged";
    private static Context active;

    private static boolean privateOutput(AudioManager audio) {
        for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (device.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                case AudioDeviceInfo.TYPE_HEARING_AID:
                case AudioDeviceInfo.TYPE_BLE_HEADSET: return true;
            }
        }
        return false;
    }

    static void boost(Context context, AudioManager audio) {
        try {
            recover(context);
            if (audio.isVolumeFixed() || privateOutput(audio)) return;
            int before = audio.getStreamVolume(STREAM), max = audio.getStreamMaxVolume(STREAM);
            if (before >= max) return;
            SharedPreferences state = context.getSharedPreferences("finder_volume",0);
            if (state.contains(SAVED) || !state.edit().putInt(SAVED,before)
                    .putLong(WHEN,System.currentTimeMillis()).commit()) return;
            active = context.getApplicationContext();
            audio.setStreamVolume(STREAM,max,0);
        } catch (RuntimeException error) {
            Log.w("SmartFinder","Using current alarm volume",error);
        }
    }

    static void restore() {
        Context context = active;
        active = null;
        if (context != null) recover(context);
    }

    static void recover(Context context) {
        if (active != null) return;
        try {
            SharedPreferences state = context.getSharedPreferences("finder_volume",0);
            if (!state.contains(SAVED)) return;
            AudioManager audio = context.getSystemService(AudioManager.class);
            long age = System.currentTimeMillis() - state.getLong(WHEN,0);
            int before = state.getInt(SAVED,-1);
            if (FinderTone.shouldRestore(before, audio.getStreamVolume(STREAM),
                    audio.getStreamMaxVolume(STREAM),age)) {
                audio.setStreamVolume(STREAM,before,0);
            }
            state.edit().remove(SAVED).remove(WHEN).apply();
        } catch (RuntimeException error) {
            Log.w("SmartFinder","Alarm volume restore unavailable",error);
        }
    }
}
