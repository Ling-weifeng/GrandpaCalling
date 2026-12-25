package cn.qsd.probe;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Only observes Android's public state. Does not turn on the screen or change any system setting. */
final class Standby {
    private final TvService owner;
    private static long rebindAt = -1;
    private boolean registered;
    private long lastOff = -1, lastUptime;
    private static long now() { return SystemClock.elapsedRealtime(); }

    Standby(TvService owner) { this.owner = owner; }
    static boolean locked(Context c) {
        try { return c.getSystemService(KeyguardManager.class).isKeyguardLocked(); }
        catch (RuntimeException ignored) { return false; }
    }
    static String state(Context c) {
        try {
            PowerManager pm = c.getSystemService(PowerManager.class);
            return (pm.isInteractive() ? "亮" : "息") + (locked(c) ? "锁" : "解")
                + (pm.isIgnoringBatteryOptimizations(c.getPackageName()) ? " · 电池优化已豁免" : " · 电池优化未豁免")
                + (pm.isPowerSaveMode() ? " · 省电开" : "")
                + (pm.isDeviceIdleMode() ? " · 设备空闲" : "")
                + (Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager.class).isBackgroundRestricted()
                    ? " · 后台受限" : "");
        } catch (RuntimeException ignored) { return "系统状态未知"; }
    }

    static void record(Context c, String message) {
        SharedPreferences p = c.getSharedPreferences("test", 0);
        if (!p.getBoolean("run", false)) return;
        String data = new SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA).format(new Date())
                + "  " + message + "\n" + p.getString("log", "");
        p.edit().putString("log", data.substring(0, Math.min(data.length(), 24000))).apply();
    }

    static void rebind(Context c) {
        if (!TvService.online || Probe.online || !c.getSharedPreferences("test",0).getBoolean("run",false))
            return;
        long at = now();
        if (rebindAt >= 0 && at - rebindAt < 5000) return;
        rebindAt = at;
        try {
            ComponentName component = new ComponentName(c, Probe.class);
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 27 && !nm.isNotificationListenerAccessGranted(component)) {
                record(c, "监听未授权 · 请检查通知使用权");
                return;
            }
            NotificationListenerService.requestRebind(component);
            record(c, "已向系统申请重新连接通知监听");
        } catch (RuntimeException e) { record(c, "申请重连失败 · " + e.getClass().getSimpleName()); }
    }

    private final Runnable scan = () -> Probe.screenWake();
    private final BroadcastReceiver transitions = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent event) {
            if (!TvService.online) return;
            String action = event.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                Link.ui.removeCallbacks(scan);
                lastOff = now();
                lastUptime = SystemClock.uptimeMillis();
                record(c,"息屏 · " + flags(c));
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                rebind(c);
                ConnectionWatch.wake();
                String gap = lastOff < 0 ? "" : " · 息屏历时" + (now()-lastOff) + "ms 其中休眠约"
                    + Math.max(0,now()-lastOff-(SystemClock.uptimeMillis()-lastUptime)) + "ms";
                lastOff = -1;
                record(c,"亮屏 · " + flags(c) + gap);
                Link.ui.removeCallbacks(scan);
                Link.ui.postDelayed(scan, 80);
                Link.ui.postDelayed(scan, 450);
                Link.ui.postDelayed(scan, 1350);
            } else if (Intent.ACTION_USER_PRESENT.equals(action)) {
                record(c, "解锁 · " + flags(c));
                Link.ui.removeCallbacks(scan);
            }
        }
    };

    static String flags(Context c) {
        return state(c) + (TvService.online ? " · 前台开" : " · 前台关")
            + (Probe.online ? " · 监听连" : " · 监听断")
            + (CallReader.connected() ? " · 无障碍连" : " · 无障碍断");
    }

    void begin(boolean restart) {
        if (!registered) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            try {
                if (Build.VERSION.SDK_INT >= 33) owner.registerReceiver(transitions, f, Context.RECEIVER_NOT_EXPORTED);
                else owner.registerReceiver(transitions, f);
                registered = true;
            } catch (RuntimeException e) { record(owner,"屏幕事件不可用"); }
        }
        record(owner,(restart ? "系统恢复同步 · " : "前台同步启动 · ") + flags(owner));
        rebind(owner);
    }

    void end() {
        Link.ui.removeCallbacks(scan);
        if (registered) owner.unregisterReceiver(transitions);
        registered = false;
        record(owner,"前台同步服务停止");
    }

    // Deliberately no wake lock. This diagnostic should be able to reveal a pause.
    static void test(Context context) {
        Context c = context.getApplicationContext();
        SharedPreferences p = c.getSharedPreferences("test", 0);
        long id = now(), u = SystemClock.uptimeMillis(), g = p.getLong("generation", 0);
        p.edit().putLong("screenCheck", id).apply();
        record(c,"息屏自检开始 · 20 秒后向电视发送无声检测");
        Link.ui.postDelayed(() -> {
            if (!p.getBoolean("run", false) || p.getLong("generation", 0) != g
                    || p.getLong("screenCheck", 0) != id) return;
            long at = now(), elapsed = at-id;
            long asleep = Math.max(0, elapsed - (SystemClock.uptimeMillis() - u));
            record(c, "息屏自检执行 · 实际" + elapsed + "ms · 休眠约" + asleep + "ms · " + flags(c));
            new Link.Target(p).send("ping","","",0,r -> {
                if (g == p.getLong("generation", 0) && p.getLong("screenCheck",0)==id) {
                    record(c,"息屏自检结果 · " + r + " · 发送到回调" + (now()-at) + "ms · " + state(c));
                    p.edit().remove("screenCheck").apply();
                }
            });
        }, 20000);
    }
}
