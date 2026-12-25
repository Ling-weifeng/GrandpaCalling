package cn.qsd.probe;

final class Session {
    static final long LIMIT = 60000, GRACE = 800, CANCEL_GRACE = 250;
    // Keep the original failure timeout unless the phone still has live ringing evidence.
    static final class Deadline {
        long at;
        Deadline(long start){at=start+LIMIT;}
        boolean renew(long now){
            if(now>=at || at-now>10000)return false;
            at=now+15000;
            return true;
        }
    }
    final Deadline deadline;
    final long start;
    final int invite, state;
    final Answer evidence;
    private boolean stopped;
    private long missingAt = -1;
    private long due;

    Session(long now, int a, int b) {
        deadline=new Deadline(now);
        start = now; invite = a; state = b;
        evidence = new Answer(now);
    }

    boolean stopOnce() {
        if (stopped) return false;
        stopped = true;
        return true;
    }

    boolean reminding() { return !stopped; }
    boolean missing() { return missingAt >= 0; }
    void statePresent() { missingAt = -1; }
    void stateMissing(long now) { stateMissing(now, false); }
    void stateMissing(long now, boolean appCancel) {
        if (missingAt < 0) { missingAt = now; due = now + GRACE; }
        if (appCancel) due = Math.min(due, now + CANCEL_GRACE);
    }
    long delay(long now) { return Math.max(0, due - now); }

    String closeReason(long now, boolean hasState) {
        if (now >= deadline.at) return "超时";
        if (!hasState && (missingAt < 0 || now >= due)) return "状态撤下";
        return "";
    }

    static boolean fresh(long age) { return age >= 0 && age <= 3000; }
}
