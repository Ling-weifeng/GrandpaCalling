package cn.qsd.probe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** User starts LAN synchronization from the visible Activity. Never start this from the listener. */
public final class TvService extends Service {
    private static final String CHANNEL = "qsd_lan_v1";
    private static final String PAUSE = "cn.qsd.answerlab.PAUSE";
    static boolean online;
    static String error = "";
    private ConnectionWatch watch;
    private final Standby standby = new Standby(this);
    private final PhoneMonitor phones = new PhoneMonitor(this);

    static void connect(Context context) {
        error = "";
        try { context.startForegroundService(new Intent(context, TvService.class)); }
        catch (RuntimeException e) { error = e.getClass().getSimpleName(); }
    }

    static void pause(Context context) {
        context.getSharedPreferences("test", 0).edit()
                .putBoolean("run", false).putLong("generation", System.nanoTime()).apply();
        PhoneMonitor.refresh();
        context.stopService(new Intent(context, TvService.class));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        FinderVolume.recover(this);
        SharedPreferences p = getSharedPreferences("test", 0);
        if (intent != null && PAUSE.equals(intent.getAction())) {
            pause(this);
            return START_NOT_STICKY;
        }
        if (!p.getBoolean("run", false) || !ConnectionWatch.paired(p)) { stopSelf(); return START_NOT_STICKY; }
        try {
            NotificationManager mgr = getSystemService(NotificationManager.class);
            NotificationChannel channel = new NotificationChannel(CHANNEL, "电视同步", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            mgr.createNotificationChannel(channel);
            int immutable = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, Main.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), immutable);
            PendingIntent pause = PendingIntent.getService(this, 1,
                new Intent(this, TvService.class).setAction(PAUSE), immutable);
            Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("爷爷来了 · 电视同步已开启")
                .setContentText("点此查看亲友名单、电话权限和连接状态")
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_pause), "暂停同步", pause).build())
                .build();
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(19, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(19, n);
            online = true;
            error = "";
            standby.begin(intent == null);
            phones.begin();
            if(watch==null)watch=new ConnectionWatch(this);
            watch.start();
            return START_STICKY;
        } catch (RuntimeException e) {
            error = e.getClass().getSimpleName();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        online = false;
        if(watch!=null)watch.stop();
        phones.stop();
        standby.end();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    // Keep the CPU awake only for a pending alert and its final short HTTP exchange.
    static final class AlertPower {
        private PowerManager.WakeLock lock;
        String acquire(Context context) {
            if (!online) return "前台未运行";
            try {
                PowerManager pm = context.getSystemService(PowerManager.class);
                lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "QSD:TvAlert");
                lock.setReferenceCounted(false);
                lock.acquire(Session.LIMIT + 4000L);
                return "前台运行 · 短时唤醒";
            } catch (RuntimeException e) {
                return "前台运行 · 唤醒不可用";
            }
        }
        void renew() {
            try { if (lock != null) lock.acquire(19000L); }
            catch (RuntimeException ignored) {}
        }
        void release() {
            try { if (lock != null && lock.isHeld()) lock.release(); }
            catch (RuntimeException ignored) {}
            lock = null;
        }
    }
}
