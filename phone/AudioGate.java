package cn.qsd.probe;

/** Per-alert, monotonic evidence. No Android dependency and no access to recorded audio. */
final class AudioGate {
    static final long MIN_STABLE = 320, MAX_STEP = 750, FRESH = 500;
    static final String REASON = "音频推断接听 · 通信模式＋输入＋通信播放持续";
    static final class Sample {
        final long at, elapsedRead, uptime;
        final int mode, inputs, voice, ring;
        final String status;
        Sample(long at, long uptime, long elapsedRead, int mode, int inputs, int voice, int ring, String status) {
            this.at = at; this.uptime = uptime; this.elapsedRead = elapsedRead;
            this.mode = mode; this.inputs = inputs; this.voice = voice; this.ring = ring;
            this.status = status;
        }
        boolean baseline() {
            return (mode == 0 || mode == 1) && inputs == 0 && voice == 0 && ring >= 0;
        }
        boolean duplex() {
            return mode == 3 && inputs > 0 && voice > 0 && ring == 0;
        }
        String describe() {
            return status + " 模式" + mode + " 输入" + inputs + " 通信/铃" + voice + "/" + ring;
        }
    }

    private boolean baseline;
    private long since = -1, last = -1;
    void interrupt() { since = -1; }

    // Reject stale reads after a process stall. Never add the gap itself to the stable period.
    boolean accept(Sample s, long receivedAt, boolean blocked) {
        if (s.at <= last || s.at > receivedAt || receivedAt - s.at > FRESH
                || s.elapsedRead < 0 || s.elapsedRead > FRESH) {
            interrupt(); return false;
        }
        if (last < 0 || s.at - last > MAX_STEP) interrupt();
        last = s.at;
        if (s.baseline()) baseline = true;
        if (!baseline || blocked || !s.duplex()) { interrupt(); return false; }
        if (since < 0) since = s.at;
        return s.at - since >= MIN_STABLE;
    }
    String state() {
        if (!baseline) return "待基线";
        return since < 0 ? "已见基线" : "符合" + (last - since) + "ms";
    }
}
