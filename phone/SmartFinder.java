package cn.qsd.probe;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.util.Log;

/** Phone and WeChat callbacks share the main looper. A stale end cannot cancel a newer alert. */
final class SmartFinder {
    static final String KEY = "smartFinder";
    private static String owner;
    private static AudioTrack track;
    private static final Runnable timeout = SmartFinder::stop;

    static void start(Context context, SharedPreferences prefs, String token) {
        if (token.equals(owner)) return;
        stop();
        if (!prefs.getBoolean(KEY, false)) return;
        try {
            AudioManager audio = context.getSystemService(AudioManager.class);
            if (audio == null || !FinderTone.eligible(true, prefs.getBoolean("run", false),
                    audio.getRingerMode())) return;
            int id = context.getResources().getIdentifier("finder_alert", "raw", context.getPackageName());
            short[] pcm;
            try (java.io.InputStream in = context.getResources().openRawResource(id)) {
                pcm = FinderTone.samples(in);
            }
            track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(FinderTone.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(2 * pcm.length).build();
            if (track.write(pcm, 0, pcm.length) != pcm.length) {
                stop();
                return;
            }
            owner = token;
            FinderVolume.boost(context, audio);
            track.play();
            Link.ui.postDelayed(timeout, FinderTone.SECONDS * 1000L);
        } catch (RuntimeException | java.io.IOException e) {
            stop();
            Log.w("SmartFinder", "Unable to play locator sound", e);
        }
    }

    static void end(String token) {
        if (token.equals(owner)) stop();
    }

    static void stop() {
        Link.ui.removeCallbacks(timeout);
        owner = null;
        AudioTrack player = track;
        track = null;
        if (player == null) { FinderVolume.restore(); return; }
        try { player.pause(); }
        catch (RuntimeException ignored) { /* May have failed before initialization. */ }
        try { player.release(); }
        catch (RuntimeException e) { Log.w("SmartFinder", "Release failed", e); }
        finally { FinderVolume.restore(); }
    }
}
