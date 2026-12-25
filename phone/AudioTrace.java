package cn.qsd.probe;

import android.app.KeyguardManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioRecordingConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.List;

/** Poll and resample on audio transitions. Binder calls never run on the UI thread. */
final class AudioTrace {
    interface Receiver { void read(AudioGate.Sample sample, boolean changed); }
    private final AudioManager audio;
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final HandlerThread thread = new HandlerThread("QsdAudio");
    private Handler worker;
    private volatile boolean closed;
    private Receiver receiver;
    private long nextAllowed;
    private volatile long deadline;
    private boolean recRegistered, playRegistered;
    private Runnable unregisterMode;
    private volatile int events;
    private volatile String hooks = "";
    // The following fields are owned by the main thread.
    private int count;
    private long last = -1, lastUptime, maxGap, maxSleep, maxRead, maxQueue;
    private String value = "等待读数";

    AudioTrace(Context c) {
        audio = c.getSystemService(AudioManager.class);
        power = c.getSystemService(PowerManager.class);
        keyguard = c.getSystemService(KeyguardManager.class);
    }
    private static long now() { return SystemClock.elapsedRealtime(); }

    private final AudioManager.AudioRecordingCallback recording = new AudioManager.AudioRecordingCallback() {
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> list) { kick(); }
    };
    private final AudioManager.AudioPlaybackCallback playback = new AudioManager.AudioPlaybackCallback() {
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> list) { kick(); }
    };

    // Keep API 31 types out of classes loaded on API 26–30.
    private static final class Modes {
        static Runnable register(AudioManager audio, Handler h, Runnable event) {
            AudioManager.OnModeChangedListener callback = mode -> event.run();
            audio.addOnModeChangedListener(h::post, callback);
            return () -> audio.removeOnModeChangedListener(callback);
        }
    }

    void start(long limit, Receiver sink) {
        receiver = sink;
        deadline = limit;
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(() -> {
            if (closed) return;
            tick.run();
            if (closed) return;
            try { audio.registerAudioPlaybackCallback(playback, worker); playRegistered = true; }
            catch (RuntimeException ignored) {}
            try { audio.registerAudioRecordingCallback(recording, worker); recRegistered = true; }
            catch (RuntimeException ignored) {}
            if (Build.VERSION.SDK_INT >= 31) {
                try { unregisterMode = Modes.register(audio, worker, this::kick); }
                catch (RuntimeException ignored) {}
            }
            hooks = (playRegistered ? "播" : "") + (recRegistered ? "录" : "") + (unregisterMode != null ? "模" : "");
        });
    }

    void extend(long limit) { deadline=limit; }

    private void kick() {
        if (closed || now() >= deadline) return;
        events++;
        if (now() >= nextAllowed) {
            worker.removeCallbacks(tick);
            tick.run();
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed || now() >= deadline) return;
            long at = now();
            nextAllowed = at + 60;
            AudioGate.Sample sample = sample(at);
            if (closed) return;
            Link.ui.post(() -> deliver(sample));
            worker.postDelayed(this, 180);
        }
    };

    private AudioGate.Sample sample(long at) {
        long uptime = SystemClock.uptimeMillis();
        int mode = -1, inputs = -1, voice = -1, ring = -1;
        String state;
        try { mode = audio.getMode(); } catch (RuntimeException ignored) {}
        try { inputs = audio.getActiveRecordingConfigurations().size(); } catch (RuntimeException ignored) {}
        try {
            int v = 0, r = 0;
            for (AudioPlaybackConfiguration config : audio.getActivePlaybackConfigurations()) {
                int usage = config.getAudioAttributes().getUsage();
                if (usage == AudioAttributes.USAGE_VOICE_COMMUNICATION) v++;
                if (usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE) r++;
            }
            voice = v; ring = r;
        } catch (RuntimeException ignored) {}
        try {
            state = (power.isInteractive() ? "亮" : "息") + (keyguard.isKeyguardLocked() ? "锁" : "解");
        } catch (RuntimeException ex) { state = "屏未知"; }
        return new AudioGate.Sample(at, uptime, now() - at, mode, inputs, voice, ring, state);
    }

    private void deliver(AudioGate.Sample s) {
        if (closed) return;
        long gap = last >= 0 ? s.at - last : 0;
        if (last >= 0) maxSleep = Math.max(maxSleep, gap - (s.uptime - lastUptime));
        last = s.at; lastUptime = s.uptime;
        maxGap = Math.max(maxGap, gap);
        maxRead = Math.max(maxRead, s.elapsedRead);
        long wait = now() - s.at - s.elapsedRead;
        maxQueue = Math.max(maxQueue, wait);
        count++;
        String next = s.describe();
        boolean changed = !next.equals(value) || gap > AudioGate.MAX_STEP
                || wait > AudioGate.FRESH || s.elapsedRead > AudioGate.FRESH;
        value = next;
        receiver.read(s, changed);
    }

    void close() {
        if (closed) return;
        closed = true;
        receiver = null;
        if (worker == null) return;
        worker.post(() -> {
            worker.removeCallbacks(tick);
            if (recRegistered) try { audio.unregisterAudioRecordingCallback(recording); } catch (RuntimeException ignored) {}
            if (playRegistered) try { audio.unregisterAudioPlaybackCallback(playback); } catch (RuntimeException ignored) {}
            if (unregisterMode != null) try { unregisterMode.run(); } catch (RuntimeException ignored) {}
            thread.quitSafely();
        });
    }

    String summary(long ms) {
        long gap = last < 0 ? 0 : Math.max(maxGap, ms - last);
        String age = last < 0 ? "" : " 距读数" + (ms - last) + "ms";
        return value + " 采样" + count + age + " 回调" + hooks + events + " 最大间隔" + gap
                + "ms 休眠/读取/排队峰值" + maxSleep + "/" + maxRead + "/" + maxQueue + "ms";
    }
}
