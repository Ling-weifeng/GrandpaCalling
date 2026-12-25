package cn.qsd.probe;

public final class AnswerTest {
    private static int checks;
    private static void check(boolean value) {
        if (!value) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
    private static CallScreen screen(int window, String... labels) {
        CallScreen s = new CallScreen(window);
        for (String label : labels) s.add(label);
        return s;
    }
    private static CallScreen connected(String timer) {
        return screen(8, "挂断，按钮", "麦克风已开", "扬声器", timer);
    }
    private static void replay() {
        Pair p = new Pair();
        PairTest.post(p, 6, 0, true, false, "语音");
        check(PairTest.hit(PairTest.post(p, 7, 0, false, true, "语音")));
        Session session = new Session(0, 6, 7);
        Answer a = session.evidence;
        check(a.style(true, Answer.INCOMING, 0).isEmpty());
        check(a.style(false, Answer.ONGOING, 0).isEmpty());
        p.remove(6); // 01:48:36.763
        check(a.style(true, 0, 6631).isEmpty());
        // Middle two timestamps are interpolated, only the interval is known.
        for (int ms : new int[]{6958, 6970, 6990, 7010}) {
            check(!PairTest.hit(PairTest.post(p, 7, ms, false, true, "语音")));
            check(a.style(false, Answer.ONGOING, ms).isEmpty());
            check(session.closeReason(ms, true).isEmpty());
        }
        check(session.closeReason(40438, true).isEmpty());
        p.remove(7);
        session.stateMissing(40439);
        check(session.closeReason(41238, false).isEmpty());
        check(session.closeReason(41239, false).equals("状态撤下"));
        System.out.println("Replay without new evidence: 41,239 ms (phone, before HTTP)");
    }
    private static void notificationType() {
        Answer a = new Answer(0);
        check(a.style(false, 2, 1).isEmpty());
        check(a.style(true, 1, 2).isEmpty());
        check(a.style(false, 2, 3).isEmpty());
        check(a.style(true, 2, 4).equals(Answer.TYPE));
        check(a.style(true, 2, 5).isEmpty());
        a.style(true, 1, 8);
        a.style(true, 0, 9);
        check(a.style(true, 2, 15).isEmpty());
        a.style(false, 1, 16);
        a.frame(screen(1, "接听", "拒绝"), 25);
        check(a.style(false, 2, 200).isEmpty());
    }
    private static void timer() {
        Answer a = new Answer(0);
        check(a.frame(connected("00:00"), 7310).isEmpty());
        check(a.frame(connected("00:00"), 7640).isEmpty());
        check(a.frame(connected("00:00"), 7960).isEmpty());
        check(a.frame(connected("00:01"), 8290).equals(Answer.CLOCK));
        a = new Answer(0);
        check(a.frame(screen(10, "00:00"), 30).isEmpty());
        check(a.frame(screen(10, "00:01"), 350).isEmpty());
        check(a.frame(connected("01:36"), 510).isEmpty());
        check(a.frame(connected("01:37"), 950).isEmpty());
        check(a.frame(connected("00:00"), 1300).isEmpty());
        check(a.frame(connected("00:02"), 1600).isEmpty());
        check(a.frame(new CallScreen("锁屏"), 1890).isEmpty());
        check(a.frame(connected("00:03"), 2090).isEmpty());
        check(a.frame(connected("00:04"), 4190).isEmpty());
        check(a.frame(screen(89,"挂断","00:05"), 4590).isEmpty());
        check(a.frame(screen(89,"挂断","00:06","00:02"), 4900).isEmpty());
        check(a.frame(screen(89,"挂断","00:06","正在连接…"), 5100).isEmpty());
        check(a.frame(screen(89,"挂断","00:07","邀请你视频通话"), 5390).isEmpty());
        check(a.frame(screen(89,"挂断","00:08","拒接"), 6010).isEmpty());
        check(a.frame(screen(89,"挂断","00:09","接听"), 7500).isEmpty());
        check(a.frame(screen(89,"挂断","00:09"), 7710).isEmpty());
        check(a.frame(screen(89,"挂断","00:10"), 8110).equals(Answer.CLOCK));
        a = new Answer(0);
        check(a.frame(screen(2,"已静音","免提","00:00:00"), 900).isEmpty());
        check(a.frame(screen(2,"已静音","免提","00:00:01"), 1480).equals(Answer.CLOCK));
        check(screen(3,"0：05").seconds == 5);
        check(screen(3,"我在00:01等你").seconds < 0);
        check(!screen(3,"我开了麦克风","记得开扬声器","00:01").hasControls());
        check(screen(3,"麦克风，已关闭","打开扬声器","切换摄像头").groups == 7);
    }
    private static void click() {
        Answer a = new Answer(0);
        check(!a.tap(7, 2200));
        check(a.frame(screen(7, "接听", "拒绝"), 5400).isEmpty());
        check(!a.tap(8, 5550));
        check(!a.tap(7, 4800));
        check(a.tap(7, 5600));
        check(a.frame(screen(7, "接听", "拒绝", "麦克风", "挂断"), 5690).isEmpty());
        check(a.frame(screen(8, "正在连接", "挂断", "扬声器"), 5890).isEmpty());
        check(a.frame(connected(""), 6100).isEmpty());
        check(a.frame(connected(""), 6230).isEmpty());
        check(a.frame(connected(""), 6410).equals(Answer.TAP));
        check(CallScreen.isAnswer("接听，按钮"));
        check(!CallScreen.isAnswer("你怎么没有接听"));
        a = new Answer(0);
        a.frame(screen(7, "接听", "拒绝"), 5000);
        check(!a.tap(7, 7200));
        check(a.frame(connected(""), 7600).isEmpty());
        check(a.frame(connected(""), 8100).isEmpty());
    }
    private static void lifecycle() {
        Session s = new Session(0, 11, 12);
        s.stateMissing(2000);
        check(s.closeReason(2700, false).isEmpty());
        s.statePresent();
        check(s.closeReason(2801, true).isEmpty() && !s.missing());
        s.stateMissing(3000);
        check(s.closeReason(3800, false).equals("状态撤下"));
        check(s.stopOnce());
        check(!s.stopOnce() && !s.reminding());
        Session fresh = new Session(5000, 15, 16);
        check(fresh.reminding());
        check(fresh.closeReason(64999, true).isEmpty());
        check(fresh.closeReason(65000, true).equals("超时"));
        check(fresh.evidence.frame(connected("00:01"), 6090).isEmpty());
    }
    public static void main(String[] args) {
        replay(); notificationType(); timer(); click(); lifecycle();
        System.out.println(checks + " answer and lifecycle checks passed");
    }
}
