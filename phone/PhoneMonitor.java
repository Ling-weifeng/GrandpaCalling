package cn.qsd.probe;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.telephony.TelephonyManager;
import java.util.UUID;

/** Lives with the user-started TV foreground service, independent of WeChat and accessibility. */
@SuppressWarnings("deprecation")
final class PhoneMonitor extends BroadcastReceiver implements PhoneRinger.Sink, Runnable {
    private static PhoneMonitor live;
    private final TvService service;
    private SharedPreferences prefs;
    private String source = "";
    private long generation;
    private PhoneRinger ringer;
    private Link.Target target;
    private String token;
    private TvService.AlertPower power;

    PhoneMonitor(TvService service) { this.service = service; }

    static void refresh() { if (live != null) live.configure(); }
    static boolean listening() { return live != null && live.ringer != null; }

    void begin() {
        live = this;
        prefs = service.getSharedPreferences("test", 0);
        configure();
    }

    private void configure() {
        String next = prefs.getBoolean("run", false) && !prefs.getString(PhoneBook.KEY, "").isEmpty()
                ? PhoneAccess.source(service) : "";
        long g = prefs.getLong("generation", 0);
        if (ringer != null && source.equals(next) && generation == g) return;
        detach("设置变化");
        if (next.isEmpty()) return;
        try {
            PhoneBook book = PhoneBook.parse(prefs.getString(PhoneBook.KEY, ""));
            if (book.size() == 0) return;
            source = next;
            generation = g;
            IntentFilter f = new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
            // The telephony sender may be outside the system UID. Accept only privileged senders.
            if (Build.VERSION.SDK_INT >= 33)
                service.registerReceiver(this, f, Manifest.permission.MODIFY_PHONE_STATE, null, Context.RECEIVER_EXPORTED);
            else service.registerReceiver(this, f, Manifest.permission.MODIFY_PHONE_STATE, null);
            ringer = new PhoneRinger(book, PhoneAccess.SCREEN.equals(source), this);
            note("开始监听 · 名单 " + book.size() + " 人");
        } catch (RuntimeException e) { note("无法开启监听 · " + e.getClass().getSimpleName()); }
    }

    private boolean ready() {
        return live == this && ringer != null && prefs.getBoolean("run", false)
                && prefs.getLong("generation", 0) == generation && source.equals(PhoneAccess.source(service));
    }
    static void screened(String number) {
        PhoneMonitor m = live;
        if (m == null || !m.ready() || !PhoneAccess.SCREEN.equals(m.source)) return;
        m.ringer.screened(SystemClock.elapsedRealtime(), number);
        m.run();
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction()) || !ready()) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        int event;
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) event = PhoneRinger.RINGING;
        else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) event = PhoneRinger.OFFHOOK;
        else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) event = PhoneRinger.IDLE;
        else return;
        String number = event == PhoneRinger.RINGING && PhoneAccess.DIRECT.equals(source)
                ? intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) : null;
        ringer.broadcast(SystemClock.elapsedRealtime(), event, number);
        run();
    }

    // Query the aggregate state (both SIMs) only during a pending or ringing call.
    @Override public void run() {
        Link.ui.removeCallbacks(this);
        if (ringer == null) return;
        if (!ready()) { detach("同步暂停或授权变化"); return; }
        int actual = PhoneRinger.UNKNOWN;
        try { actual = service.getSystemService(TelephonyManager.class).getCallState(); }
        catch (RuntimeException unavailable) { /* Broadcast state still works on some ROMs. */ }
        if (ringer.poll(SystemClock.elapsedRealtime(), actual)) Link.ui.postDelayed(this, ringer.nextCheck());
    }

    @Override public void start(String name,String number) {
        target = new Link.Target(prefs);
        token = UUID.randomUUID().toString();
        power = new TvService.AlertPower();
        note("名单命中 · " + power.acquire(service));
        SmartFinder.start(service, prefs, token);
        target.sendFor(service,prefs,prefs.getString("telId:"+number,""),"ring", token, name, PhoneBook.TYPE, r -> note("来电 · " + r));
    }

    @Override public void extend() {
        power.renew();
        target.send("stillRinging",token,"",0,r->{});
    }

    @Override public void end(String why) {
        SmartFinder.end(token);
        TvService.AlertPower held = power;
        target.send("end", token, "", 0, r -> { held.release(); note("结束 · " + r); });
        note("收起 · " + why);
        target = null;
        token = null;
        power = null;
    }

    @Override public void note(String message) { Standby.record(service, "普通电话 · " + message); }

    private void detach(String why) {
        Link.ui.removeCallbacks(this);
        if (ringer != null) {
            ringer.close(why);
            ringer = null;
            try { service.unregisterReceiver(this); } catch (IllegalArgumentException ignored) {}
        }
    }
    void stop() {
        if (live == this) live = null;
        detach("同步停止");
    }
}
