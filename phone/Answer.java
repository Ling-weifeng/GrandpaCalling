package cn.qsd.probe;

/** Per-session evidence. All calls on the main thread, with monotonic time in ms. */
final class Answer {
    static final int INCOMING = 1, ONGOING = 2;  // Notification.CallStyle, API 34
    static final String TYPE = "同一通知的 CallStyle 从来电变为进行中";
    static final String CLOCK = "微信通话控件与递增计时";
    static final String TAP = "接听点击后出现稳定通话控件";
    static final String PICKUP = "锁屏来电页点击接听";
    static final String REFUSE = "锁屏来电页点击拒接";
    static final String SWITCH = "锁屏来电页转为通话控制页";
    private long lockRingAt = -1, controlsSince = -1;
    private int lockWindow = -1;
    private final long start;
    private final boolean[] hadIncoming = new boolean[2];
    private int incomingWindow = -1, lastWindow = -1, seconds = -1;
    private long incomingAt = -1, tapAt = -1, lastFrame = -1, stableFrom = -1;
    private long blockedAt = -1;

    Answer(long start) { this.start = start; }

    boolean ringingRecently(long now) { return blockedAt >= 0 && now - blockedAt <= 650; }

    void rememberLocked(CallScreen s, int type, long at) {
        if (s.incoming(type)) { lockRingAt = at; lockWindow = s.window; }
    }

    // Close the reminder when the user has handled the call, without asserting media connection.
    String lockedAction(int window, long at, boolean accepted) {
        if (window < 0 || window != lockWindow || lockRingAt < 0 || at < lockRingAt
                || at - lockRingAt > 1500) return "";
        return accepted ? PICKUP : REFUSE;
    }

    // Invites and status notifications are separate streams. The caller checks key and UID.
    String style(boolean invite, int type, long now) {
        int index = invite ? 0 : 1;
        boolean transition = hadIncoming[index] && type == ONGOING;
        hadIncoming[index] = type == INCOMING;
        if (transition && !ringingRecently(now)) return TYPE;
        return "";
    }

    // A tap is intent only. A previous answer/decline screen in that window is required.
    boolean tap(int window, long now) {
        if (incomingAt < 0 || now < incomingAt || now - incomingAt > 1800
                || incomingWindow != window || window < 0) return false;
        tapAt = now;
        stableFrom = -1;
        return true;
    }

    private void resetFrames() {
        controlsSince = -1;
        seconds = -1;
        lastFrame = stableFrom = -1;
        lastWindow = -1;
    }

    void resetUi() {
        resetFrames();
        lockRingAt = -1;
        lockWindow = -1;
        blockedAt = incomingAt = tapAt = -1;
        incomingWindow = -1;
    }

    String frame(CallScreen s, long now) {
        if (s.unavailable != null || s.window < 0) { resetFrames(); return ""; }
        if (s.blocks()) {
            if (s.answer && s.decline) { incomingAt = now; incomingWindow = s.window; }
            blockedAt = now;
            resetFrames();
            return "";
        }
        if (!s.hasControls()) { resetFrames(); return ""; }

        if (s.window != lastWindow || lastFrame < 0 || now < lastFrame || now - lastFrame > 1000)
            resetFrames();
        lastWindow = s.window;
        lastFrame = now;
        // A real call timer starts close to zero. A single hh:mm string proves nothing.
        int t = s.seconds;
        if (t < 0 || t > (now - start) / 1000 + 2) t = -1;
        if (seconds >= 0 && t == seconds + 1) return CLOCK;
        seconds = t;

        if (lockRingAt >= 0 && now >= lockRingAt && now-lockRingAt <= 3500
                && s.hangup && Integer.bitCount(s.groups) >= 2) {
            if (controlsSince < 0) controlsSince = now;
            if (now-controlsSince >= 280) return SWITCH;
        } else controlsSince = -1;

        if (tapAt >= 0 && now >= tapAt && now - tapAt <= 3000 && s.hangup && s.groups != 0) {
            if (stableFrom < 0) stableFrom = now;
            if (now - stableFrom >= 250) return TAP;
        } else stableFrom = -1;
        return "";
    }
}
