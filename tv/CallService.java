package cn.qsd.tv;

import android.app.*;
import android.content.*;
import android.graphics.*;

import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.io.IOException;

/** One process, one pairing state. Only the service owns the sockets and remote audio. */
public final class CallService extends Service {
    private static final String TAG = "QSD-TV";
    private static TvProtocol shared;
    private static CallService running;
    private static boolean visible;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::sync;
    private TvServer server;
    private ReminderAudio audio;
    private WindowManager windows;
    private View card;
    private String current;

    static TvProtocol protocol(Context context) {
        if (shared == null) shared = new TvProtocol(context.getSharedPreferences("tv-pairing", MODE_PRIVATE));
        return shared;
    }

    static boolean listening() {
        return running != null && running.server != null && running.server.running();
    }

    static void setVisible(boolean value) {
        visible = value;
        if (running != null) running.sync();
    }

    @Override public void onCreate() {
        super.onCreate();
        String channel = "phone-link";
        NotificationChannel link = new NotificationChannel(channel, "手机连接", NotificationManager.IMPORTANCE_LOW);
        link.setSound(null, null);
        link.enableVibration(false);
        link.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(link);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(18, new Notification.Builder(this, channel)
            .setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .setSmallIcon(R.drawable.tv_icon).setContentTitle("爷爷来了 · 手机连接")
            .setContentText("正在监听局域网来电提醒").setContentIntent(open).setOngoing(true).build());
        running = this;
        windows = getSystemService(WindowManager.class);
        audio = new ReminderAudio(this);
        protocol(this).onChange(() -> handler.post(refresh));
        listen();
    }

    private void listen() {
        server = new TvServer(shared);
        try { server.start(); }
        catch (IOException e) {
            Log.w(TAG, "LAN_RETRY", e);
            handler.postDelayed(this::listen, 5000);
        }
        sync();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        sync();
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter out, String[] args) {
        TvProtocol.ViewState state = shared.state();
        out.println("listening=" + listening() + " paired=" + state.paired
            + " lastContactSeconds=" + state.age + " visible=" + visible
            + " overlayAllowed=" + Settings.canDrawOverlays(this)
            + " reminderActive=" + (current != null));
    }

    private void sync() {
        handler.removeCallbacks(refresh);
        SharedPreferences settings = getSharedPreferences("tv-settings", MODE_PRIVATE);
        boolean configured = settings.getBoolean("configured", false);
        boolean overlay = Settings.canDrawOverlays(this);
        shared.setReady(listening() && configured && (visible || overlay));
        TvProtocol.Call call = configured ? shared.state().call : null;
        if (call == null || !call.id.equals(current)) {
            hide();
            if (current != null) {
                audio.stop();
                Log.i(TAG, "CALL_FINISHED");
                current = null;
            }
        }
        if (call == null) return;
        if (visible || !overlay) hide();
        else if (card == null) show(call);
        if (current == null) {
            current = call.id;
            audio.playReminder(call.name, call.type - 1, call.clip,
                call.speech && settings.getBoolean("speech", true));
        }
        handler.postDelayed(refresh, Math.max(1, call.until - SystemClock.elapsedRealtime()));
    }

    private void show(TvProtocol.Call call) {
        View panel = new ReminderCard(this, call.name, call.type - 1,
            MainActivity.decodePhoto(call.photo), "test".equals(call.action));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        lp.setTitle("QSD Incoming");
        try {
            windows.addView(panel, lp);
            card = panel;
            Log.i(TAG, "OVERLAY_SHOWN");
        } catch (RuntimeException denied) { Log.w(TAG, "OVERLAY_FAILED", denied); }
    }

    private void hide() {
        if (card == null) return;
        try { windows.removeViewImmediate(card); }
        catch (IllegalArgumentException detached) { Log.w(TAG, "OVERLAY_DETACHED"); }
        card = null;
        Log.i(TAG, "OVERLAY_HIDDEN");
    }

    @Override public void onDestroy() {
        running = null;
        shared.onChange(null);
        shared.setReady(false);
        if (server != null) server.close();
        handler.removeCallbacksAndMessages(null);
        hide();
        audio.release();
        super.onDestroy();
    }
}

