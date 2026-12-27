package cn.qsd.probe;

import android.app.Notification;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** All notification and session mutations run on the app's main looper. */
public final class Probe extends NotificationListenerService {
    static boolean online;
    private static Probe live;
    private long lastIdleNote = -1;
    private final Map<String,Integer> ids = new HashMap<>();
    private final Map<Integer,String> labels = new HashMap<>();
    private final Map<Integer,Long> times = new HashMap<>();
    private final Map<Integer,Integer> styles = new HashMap<>();
    private Pair pair = new Pair();
    private int seq;
    private long generation;
    private Watch active;

    private SharedPreferences prefs() { return getSharedPreferences("test", 0); }
    private static long now() { return SystemClock.elapsedRealtime(); }

    private void clear(String why) {
        if (active != null) active.stop(why);
        active = null;
    }

    private void sync() {
        long g = prefs().getLong("generation", 0);
        if (g != generation) {
            clear("设置变化");
            generation = g;
            ids.clear(); labels.clear(); times.clear(); styles.clear();
            pair = new Pair();
        }
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener onEdit = (p, k) -> {
        if ("generation".equals(k)) sync();
        if (("readUi".equals(k) || "lockHelp".equals(k)) && active != null && active.session.reminding())
            active.configureReader();
    };

    @Override public void onCreate() {
        super.onCreate();
        prefs().registerOnSharedPreferenceChangeListener(onEdit);
    }
    @Override public void onListenerConnected() {
        live = this;
        online = true;
        sync();
        log("监听连接 · Android API " + Build.VERSION.SDK_INT);
        screenWake();
    }
    @Override public void onListenerDisconnected() {
        if (live == this) live = null;
        online = live != null;
        clear("监听断开");
        generation = -1;
        log("监听断开");
        Standby.rebind(this);
    }
    @Override public void onDestroy() {
        prefs().unregisterOnSharedPreferenceChangeListener(onEdit);
        if (live == this) { live = null; online = false; }
        clear("服务停止");
        super.onDestroy();
    }

    private final class Watch implements Runnable {
        final Session session;
        final int uid, type;
        final String caller;
        final String token = UUID.randomUUID().toString();
        final Link.Target tv = new Link.Target(prefs());
        final AudioTrace audio = new AudioTrace(Probe.this);
        final AudioGate gate = new AudioGate();
        final boolean autoAudio = prefs().getBoolean("audioAuto", true);
        final TvService.AlertPower power = new TvService.AlertPower();
        final Runnable due = this::confirmMissing;
        String removedKey;
        CallReader.Client reader;
        String screen = "未启用";
        long lastBeat, lastUi;
        int scans;

        Watch(long ms, int a, int b) {
            session = new Session(ms, a, b);
            Pair.Part state = pair.parts.get(b);
            uid = state.user;
            type = state.type;
            caller = labels.get(b);
            session.evidence.style(true, styles.getOrDefault(a, 0), ms);
            session.evidence.style(false, styles.getOrDefault(b, 0), ms);
        }

        void start() {
            String guard = power.acquire(Probe.this);
            SmartFinder.start(Probe.this, prefs(), token);
            tv.sendFor(Probe.this,prefs(),prefs().getString("wxId:"+caller,""),"ring", token, prefs().getString("alias:" + caller, caller), type, r -> log("来电 · " + r));
            log("来电开始 · 0.23 · Android API " + Build.VERSION.SDK_INT
                + (session.invite < 0 ? " · 微信锁屏界面" : " · A #" + session.invite)
                + " / B #" + session.state + " · " + guard
                + (autoAudio ? " · 音频判断开" : " · 音频仅记录"));
            configureReader();
            lastBeat = session.start;
            audio.start(session.deadline.at, this::audioRead);
            run();
        }

        void stillRinging(long at) {
            long ms=now();
            if(!current() || session.missing() || at>ms || ms-at>500 || !session.deadline.renew(ms))return;
            power.renew();
            audio.extend(session.deadline.at);
            tv.send("stillRinging",token,"",0,r->{});
        }

        void audioRead(AudioGate.Sample sample, boolean changed) {
            if (!current() || sample.at < session.start) return;
            long ms = now();
            if (ms >= session.deadline.at) { stop("超时"); return; }
            if(sample.ring>0 && sample.baseline())stillRinging(sample.at);
            boolean blocked = session.missing() || session.evidence.ringingRecently(ms);
            boolean likely = gate.accept(sample, ms, blocked);
            if (autoAudio && likely) { stop(AudioGate.REASON); return; }
            if (changed) log(summary(ms));
        }

        boolean current() { return active == this && session.reminding(); }

        boolean matches(Pair.Part b, String title) {
            return b != null && b.kind == 2 && b.allowed && uid == b.user
                    && type == b.type && caller.equals(title);
        }

        void configureReader() {
            CallReader.detach(reader);
            reader = null;
            session.evidence.resetUi();
            if (!prefs().getBoolean("readUi", false)) { screen = "未启用"; return; }
            screen = "等待窗口";
            reader = new CallReader.Client() {
                @Override public void clicked(int window, long at) {
                    if (!current() || session.missing()) return;
                    if (prefs().getBoolean("lockHelp",false)) {
                        String handled = session.evidence.lockedAction(window,at,true);
                        if (!handled.isEmpty()) { stop(handled); return; }
                    }
                    boolean matched = session.evidence.tap(window, at);
                    log(matched ? "接听点击 · 等待通话控件" : "点击缺少来电界面佐证");
                }
                @Override public void declined(int window, long at) {
                    if (!current() || session.missing() || !prefs().getBoolean("lockHelp",false)) return;
                    String handled = session.evidence.lockedAction(window,at,false);
                    if (!handled.isEmpty()) stop(handled);
                }
                @Override public void seen(CallScreen s, long at) {
                    if (!current() || session.missing()) return;
                    scans++;
                    lastUi = at;
                    if (s.answer && s.decline && !s.hangup) stillRinging(at);
                    if (prefs().getBoolean("lockHelp",false)) session.evidence.rememberLocked(s,type,at);
                    if (!screen.equals(s.flags())) { screen = s.flags(); log("界面 · " + screen); }
                    String reason = session.evidence.frame(s, at);
                    if (!reason.isEmpty()) stop(reason);
                }
            };
            CallReader.attach(reader);
        }

        String summary(long ms) {
            String status = reader != null && !CallReader.connected() ? "服务未连接" : screen;
            if (reader != null && CallReader.connected() && lastUi > 0 && ms - lastUi > 1500)
                status += "·采集延迟";
            return "+" + (ms - session.start) + "ms " + audio.summary(ms) + " " + gate.state()
                    + " 界面" + scans + "·" + status;
        }

        @Override public void run() {
            if (!current()) return;
            long ms = now();
            if (ms >= session.deadline.at) { stop("超时"); return; }
            if (reader != null && !session.missing()) CallReader.poll();
            if (ms - lastBeat >= 2000) { lastBeat = ms; log(summary(ms)); }
            Link.ui.postDelayed(this, 300);
        }

        // Stop the TV once. Keep the B identity until it is gone to suppress repeat alerts.
        void stop(String why) {
            if (!session.stopOnce()) return;
            SmartFinder.end(token);
            Link.ui.removeCallbacks(this);
            CallReader.detach(reader);
            audio.close();
            log("关闭提醒 · " + why + " · " + summary(now()));
            long sent = now();
            tv.send("end", token, "", 0, r -> {
                power.release();
                log("结束 · " + r + " · HTTP回执 " + (now() - sent) + "ms");
            });
        }

        void missing(String key, boolean appCancel) {
            removedKey = key;
            if (session.missing() && !appCancel) return;
            session.stateMissing(now(), appCancel);
            gate.interrupt();
            session.evidence.resetUi();
            Link.ui.removeCallbacks(due);
            Link.ui.postDelayed(due, session.delay(now()));
        }

        void confirmMissing() {
            if (active != this || !session.missing()) return;
            String reason = session.closeReason(now(), false);
            if (reason.isEmpty()) {
                Link.ui.postDelayed(due, session.delay(now()));
                return;
            }
            clear(reason);
        }
    }

    private void drop(int row) {
        pair.remove(row);
        labels.remove(row); times.remove(row); styles.remove(row);
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        removed(s, -1);
    }
    @Override public void onNotificationRemoved(StatusBarNotification s, RankingMap map, int reason) {
        removed(s, reason);
    }

    private void removed(StatusBarNotification s, int reason) {
        if (!Rule.WX.equals(s.getPackageName())) return;
        sync();
        Integer id = ids.remove(s.getKey());
        if (id == null) return;
        Pair oldPair = pair;
        Pair.Part part = pair.parts.get(id);
        if (part != null) log("移除 #" + id + " · 原因码 " + reason);
        if (part != null && part.kind == 1 && active == null) {
            Link.ui.postDelayed(() -> { if (oldPair == pair) drop(id); }, 2050);
            return;
        }
        drop(id);
        if (active == null) return;
        Session owner = active.session;
        if (id == owner.invite) {
            owner.evidence.style(true, 0, now());
            if (owner.reminding()) log("A 撤下 · 保留提醒");
        }
        if (id == owner.state) {
            owner.evidence.style(false, 0, now());
            active.missing(s.getKey(), reason == REASON_APP_CANCEL);
        }
    }

    private static int style(Notification n) {
        if (Build.VERSION.SDK_INT < 34) return 0;
        if (!"android.app.Notification$CallStyle".equals(n.extras.getString(Notification.EXTRA_TEMPLATE))) return 0;
        return n.extras.getInt(Notification.EXTRA_CALL_TYPE, 0);
    }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (!Rule.WX.equals(s.getPackageName())) return;
        sync();
        SharedPreferences p = prefs();
        if (!p.getBoolean("run", false)) return;
        Notification n = s.getNotification();
        if (n == null || n.extras == null) return;
        String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE, "")).trim();
        String body = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT, "")).trim();
        boolean call = Notification.CATEGORY_CALL.equals(n.category), full = n.fullScreenIntent != null;
        boolean group = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        Set<String> names = p.getStringSet("names", Collections.emptySet());
        long ms = now();
        String key = s.getKey();
        Integer row = ids.get(key);
        if (row == null) {
            // A remove/repost with the same key inside the grace period keeps its identity.
            row = active != null && key.equals(active.removedKey) ? active.session.state : ++seq;
            ids.put(key, row);
        }
        Pair.Part before = pair.parts.get(row);
        String verdict = pair.post(row, ms, s.getUid(), n.getChannelId(), names.contains(title),
                call, full, s.isOngoing(), n.category == null, group, body);
        Pair.Part part = pair.parts.get(row);
        int callType = style(n);
        if (part == null) {
            times.remove(row); labels.remove(row); styles.remove(row);
        } else {
            if (!part.allowed) labels.remove(row); else labels.put(row, title);
            if (before == null || part.kind != before.kind) times.put(row, s.getPostTime());
            styles.put(row, callType);
        }

        Watch w = active;
        boolean isA = w != null && row == w.session.invite;
        boolean isB = w != null && row == w.session.state;
        if (part != null || before != null || isA || isB) {
            String ct = Build.VERSION.SDK_INT < 34 ? "旧API" : Integer.toString(callType);
            log(verdict + " #" + row + " CallStyle=" + ct + " 计时"
                + (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) ? "开" : "关")
                + " 操作" + (n.actions == null ? 0 : n.actions.length)
                + " 标志" + Integer.toHexString(n.flags)
                + " 延迟" + (System.currentTimeMillis() - s.getPostTime()) + "ms");
        }
        if ((isA || isB) && w.current() && w.uid == s.getUid() && !group) {
            String reason = w.session.evidence.style(isA, callType, ms);
            if (!reason.isEmpty()) w.stop(reason);
        }
        if (isB) {
            if (w.matches(part, title)) {
                if (w.session.missing()) log("B 在复核期内恢复");
                w.removedKey = null;
                Link.ui.removeCallbacks(w.due);
                w.session.statePresent();
            } else w.missing(key, false);
        }

        if (!verdict.startsWith("配对命中")) return;
        int a = -1, b = -1;
        for (int id : pair.parts.keySet()) {
            if (pair.parts.get(id).kind == 1) a = id;
            else b = id;
        }
        if (a < 0 || b < 0 || !labels.containsKey(b)) return;
        if (w != null && w.session.state == b && w.matches(pair.parts.get(b), labels.get(b))) return;
        if (!Session.fresh(System.currentTimeMillis() - Math.min(times.get(a), times.get(b)))) {
            log("跳过延迟事件 · 等待实时锁屏证据");
            if (Standby.locked(this)) CallReader.poll();
            return;
        }
        if (!Family.allowed(p,labels.get(b),pair.parts.get(b).type)) return;
        clear("新来电");
        active = new Watch(ms, a, b);
        active.start();
    }

    private void log(String msg) { Standby.record(this, msg); }

    static Probe idleTarget() {
        Probe p = live;
        if (p == null || p.active != null || !p.prefs().getBoolean("run",false)
                || !p.prefs().getBoolean("readUi",false) || !p.prefs().getBoolean("lockHelp",false)
                || !Standby.locked(p)) return null;
        return p;
    }

    static void screenWake() {
        Probe p = live;
        if (p == null || !p.prefs().getBoolean("run",false) || !Standby.locked(p)) return;
        p.sync();
        if (p.active == null) p.recover(null,now());
        CallReader.poll();
    }

    private void idleNote(String note) {
        if (lastIdleNote < 0 || now()-lastIdleNote > 3500) {
            lastIdleNote=now();
            log("锁屏核对 · "+note);
        }
    }

    // Re-read current system state, never trust a stale callback as an invitation to ring.
    // Normally require both fresh parts. A live locked incoming screen can substitute for A only.
    void recover(CallScreen ui, long sampledAt) {
        if (live != this || active != null || !prefs().getBoolean("run",false) || !Standby.locked(this)) return;
        if (ui != null) {
            if (idleTarget() != this || now()-sampledAt > 650) return;
            if (!ui.answer || !ui.decline || ui.hangup) {
                idleNote(ui.flags());
                return;
            }
        }
        StatusBarNotification[] list;
        try { list = getActiveNotifications(); }
        catch (RuntimeException e) { log("活动通知不可用"); return; }
        if (list == null) return;
        Pair fresh = new Pair();
        Set<String> names = prefs().getStringSet("names",Collections.emptySet());
        int a=-1,b=-1;
        for (int i=0;i<list.length;i++) {
            StatusBarNotification s = list[i];
            if (s == null || !Rule.WX.equals(s.getPackageName())) continue;
            Notification n = s.getNotification();
            if (n == null || n.extras == null) continue;
            String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE,"")).trim();
            String body = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT,"")).trim();
            fresh.post(i,s.getPostTime(),s.getUid(),n.getChannelId(),names.contains(title),
                Notification.CATEGORY_CALL.equals(n.category),n.fullScreenIntent!=null,s.isOngoing(),
                n.category==null,(n.flags & Notification.FLAG_GROUP_SUMMARY)!=0,body);
            Pair.Part part=fresh.parts.get(i);
            if (part==null) continue;
            if (part.kind==1) { if (a>=0) return; a=i; }
            else { if (b>=0) return; b=i; }
        }
        if (b<0 || !fresh.parts.get(b).allowed) {
            if (ui!=null) idleNote(b<0 ? "未发现活动通话状态" : "活动状态未匹配名单");
            return;
        }
        if (a>=0 && fresh.current.isEmpty()) return;
        long wall = System.currentTimeMillis(), age = wall-list[b].getPostTime();
        if (age<0 || age>45000 || now()-sampledAt>650 || !Standby.locked(this)) return;
        boolean liveUi=ui!=null && ui.incoming(fresh.parts.get(b).type);
        if (a>=0 && Session.fresh(age) && Session.fresh(wall-list[a].getPostTime())) {
            log("亮屏复核 · 两条实时通知均在");
            onNotificationPosted(list[a]);
            onNotificationPosted(list[b]);
        }
        if (!liveUi || idleTarget()!=this || active!=null) return;
        onNotificationPosted(list[b]);
        if (active!=null || now()-sampledAt>650) return;
        Integer row=ids.get(list[b].getKey());
        if (row==null || !labels.containsKey(row)) return;
        if (!Family.allowed(prefs(),labels.get(row),pair.parts.get(row).type)) return;
        log("锁屏补发 · 实时接拒界面与唯一名单内状态一致");
        active=new Watch(now(),-1,row);
        active.start();
        if (active.reader!=null) active.reader.seen(ui,sampledAt);
    }
}

