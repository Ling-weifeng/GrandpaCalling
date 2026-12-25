package cn.qsd.probe;

/** Joins the caller identity to this ringing interval only. Called on the main thread. */
final class PhoneRinger {
    static final int UNKNOWN = -1, IDLE = 0, RINGING = 1, OFFHOOK = 2;
    static final long SCREEN_WAIT = 5000, SETTLE = 800, LIMIT = Session.LIMIT;
    interface Sink {
        void start(String alias, String number);
        void extend();
        void end(String reason);
        void note(String reason);
    }
    private final PhoneBook book;
    private final boolean useScreening;
    private final Sink sink;
    private Session.Deadline deadline;
    private String identity;
    private long first = -1, ringingAt = -1, mismatchAt = -1;
    private boolean active, suppressed, missingNoted;

    PhoneRinger(PhoneBook book, boolean useScreening, Sink sink) {
        this.book = book;
        this.useScreening = useScreening;
        this.sink = sink;
    }

    // A screening callback may precede the actual ring. Never ring on that callback alone.
    void screened(long now, String raw) {
        if (!useScreening) return;
        expirePending(now);
        if (first < 0) first = now;
        identify(raw);
    }

    // The two copies of PHONE_STATE can arrive in either order. End states need no number.
    void broadcast(long now, int state, String raw) {
        if (state == OFFHOOK || state == IDLE) {
            close(state == OFFHOOK ? "已接听" : "已停止响铃");
            return;
        }
        if (state != RINGING) return;
        expirePending(now);
        if (first < 0) first = now;
        if (ringingAt < 0) ringingAt = now;
        if (!useScreening) identify(raw);
    }

    private void identify(String raw) {
        if (raw == null || raw.trim().isEmpty() || suppressed) return;
        String n = PhoneBook.number(raw);
        if (identity != null && !identity.equals(n)) {
            suppress("同一响铃出现不同号码");
        } else if (identity == null) {
            identity = n;
            if (n.isEmpty() || book.lookup(n) == null) suppress("号码不在名单或无法识别");
        }
    }

    private void expirePending(long now) {
        if (first >= 0 && ringingAt < 0 && now - first >= SCREEN_WAIT) close("来电识别已过期");
    }

    // A live state check prevents delayed broadcasts from resurrecting answered calls.
    boolean poll(long now, int live) {
        expirePending(now);
        if (first < 0) return false;
        if (deadline == null) deadline = new Session.Deadline(first);
        if (active && live == RINGING && deadline.renew(now)) sink.extend();
        if (now >= deadline.at) { close("提醒超时"); return false; }
        if (live == RINGING && ringingAt < 0 && useScreening) ringingAt = now;
        if (ringingAt < 0) return true;
        if (live != RINGING && live != UNKNOWN) {
            if (mismatchAt < 0) mismatchAt = now;
            if (now - mismatchAt >= SETTLE) { close("系统已停止响铃"); return false; }
            return true;
        }
        mismatchAt = -1;
        if (!suppressed && !active && identity != null) {
            String alias = book.lookup(identity);
            if (alias != null) { active = true; sink.start(alias, identity); }
        }
        if (!suppressed && identity == null && !missingNoted && now - ringingAt >= SETTLE) {
            missingNoted = true;
            sink.note("未取得来电号码，已跳过。请检查授权或切换识别方式");
        }
        return true;
    }

    private void suppress(String why) {
        suppressed = true;
        identity = null;
        if (active) { active = false; sink.end(why); }
        else sink.note(why + "，已跳过");
    }

    void close(String why) {
        if (active) sink.end(why);
        active = suppressed = missingNoted = false;
        deadline = null;
        first = ringingAt = mismatchAt = -1;
        identity = null;
    }

    long nextCheck() { return suppressed || (missingNoted && !active) ? 2000 : 350; }
}
