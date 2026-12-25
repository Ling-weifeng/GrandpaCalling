package cn.qsd.probe;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Two separately consented scopes: an active reminder, or a locked incoming-call check. */
public final class CallReader extends AccessibilityService {
    interface Client {
        void seen(CallScreen s, long at);
        void clicked(int window, long at);
        void declined(int window, long at);
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static volatile CallReader live;
    private static volatile Client client;
    private boolean busy;
    private long lastRequest;
    private final Runnable followUp = this::request;
    private int remaining; // worker thread only

    static boolean connected() { return live != null; }
    static void attach(Client c) { client = c; }
    static void detach(Client c) { if (client == c) client = null; }
    static void poll() {
        CallReader reader = live;
        if (reader != null) reader.request();
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        live = this;
        Standby.record(this,"微信界面服务已连接");
        request();
    }

    private void disconnected() {
        if (live == this) {
            live = null;
            Link.ui.removeCallbacks(followUp);
            Standby.record(this,"微信界面服务断开");
            if (client != null) client.seen(new CallScreen("服务断开"), SystemClock.elapsedRealtime());
        }
    }
    @Override public boolean onUnbind(Intent intent) {
        disconnected();
        return super.onUnbind(intent);
    }
    @Override public void onDestroy() { disconnected(); super.onDestroy(); }
    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        Client c = client;
        if (live != this || e == null || !Rule.WX.equals(String.valueOf(e.getPackageName())))
            return;
        long age = SystemClock.uptimeMillis() - e.getEventTime();
        if (age < 0 || age > 800) return;
        if (c == null) {
            if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED || Probe.idleTarget()==null) return;
            if (e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                    e.getEventType()==AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
                Link.ui.removeCallbacks(followUp);
                Link.ui.postDelayed(followUp, 240);
                Link.ui.postDelayed(followUp, 750);
                Link.ui.postDelayed(followUp, 1450);
            }
            request();
            return;
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            if (age >= 0 && age <= 600) {
                boolean answer = CallScreen.isAnswer(e.getContentDescription());
                boolean decline = CallScreen.isDecline(e.getContentDescription());
                for (CharSequence s : e.getText()) {
                    answer |= CallScreen.isAnswer(s);
                    decline |= CallScreen.isDecline(s);
                }
                if (!answer && !decline) {
                    AccessibilityNodeInfo source = null;
                    try {
                        source=e.getSource();
                        if (source!=null && isWx(source) && !source.isPassword() && !source.isEditable()) {
                            answer=CallScreen.isAnswer(source.getContentDescription()) || CallScreen.isAnswer(source.getText());
                            decline=CallScreen.isDecline(source.getContentDescription()) || CallScreen.isDecline(source.getText());
                        }
                    } catch (RuntimeException ignored) {}
                    finally { if (source!=null) release(source); }
                }
                long eventAge=SystemClock.uptimeMillis()-e.getEventTime();
                if (client==c && eventAge<=600 && answer!=decline) {
                    long t=SystemClock.elapsedRealtime()-eventAge;
                    if (answer) c.clicked(e.getWindowId(),t);
                    else c.declined(e.getWindowId(),t);
                }
            }
        }
        request();
    }

    private void request() {
        Client c = client;
        long at = SystemClock.elapsedRealtime();
        if (busy || at - lastRequest < (c==null ? 175 : 100)) return;
        Probe idle = c==null ? Probe.idleTarget() : null;
        if (c==null && idle==null) return;
        long generation=getSharedPreferences("test",0).getLong("generation",0);
        lastRequest = at;
        busy = true;
        WORKER.execute(() -> {
            CallScreen screen;
            try { screen = read(c, at); }
            catch (RuntimeException ex) { screen = new CallScreen("读取异常"); }
            final CallScreen result = screen;
            Link.ui.post(() -> {
                busy = false;
                if (client != c || live != this
                        || generation!=getSharedPreferences("test",0).getLong("generation",0)) return;
                long now = SystemClock.elapsedRealtime();
                if (c==null) {
                    if (idle==Probe.idleTarget() && now-at<=650) idle.recover(result,at);
                    return;
                }
                c.seen(now - at > 750 ? new CallScreen("读取超时") : result, now);
            });
        });
    }

    private CallScreen read(Client c, long at) {
        if (client != c || live != this) return new CallScreen("已停用");
        if (c==null && !allowLocked()) return new CallScreen("未启用");
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return new CallScreen("无活动窗口");
        try {
            if (!isWx(root)) return new CallScreen("非微信窗口");
            remaining = 180;
            CallScreen screen = new CallScreen(root.getWindowId());
            screen.locked = Standby.locked(this);
            if (c==null && !screen.locked) return new CallScreen("已解锁");
            return visit(root, screen, c, at, 0) ? screen : new CallScreen("窗口不完整");
        } finally { release(root); }
    }

    private static boolean isWx(AccessibilityNodeInfo n) {
        return Rule.WX.equals(String.valueOf(n.getPackageName()));
    }
    private boolean allowLocked() {
        android.content.SharedPreferences p=getSharedPreferences("test",0);
        return p.getBoolean("run",false) && p.getBoolean("lockHelp",false)
            && p.getBoolean("readUi",false) && Standby.locked(this);
    }

    private boolean visit(AccessibilityNodeInfo n, CallScreen s, Client c, long at, int depth) {
        if (client != c || live != this || depth > 24 || --remaining < 0
                || SystemClock.elapsedRealtime() - at > 550) return false;
        if (c==null && (remaining%12)==0 && !allowLocked()) return false;
        if (!isWx(n)) return true;
        if (n.isVisibleToUser() && !n.isPassword() && !n.isEditable()) {
            s.add(n.getContentDescription());
            s.add(n.getText());
        }
        int count = n.getChildCount();
        if (count > remaining) return false;
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child == null) return false;
            try {
                if (!visit(child, s, c, at, depth + 1)) return false;
            } finally { release(child); }
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private static void release(AccessibilityNodeInfo node) {
        if (Build.VERSION.SDK_INT < 33) node.recycle();
    }
}
