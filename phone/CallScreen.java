package cn.qsd.probe;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One visible WeChat window. Only flags and a possible elapsed time survive the scan. */
final class CallScreen {
    static final int MIC = 1, SPEAKER = 2, VIDEO = 4;
    final int window;
    final String unavailable;
    boolean answer, decline, hangup, waiting, locked, explicitAnswer;
    int groups, inviteType;
    int seconds = -1;
    private static final Pattern TIME = Pattern.compile(
        "(?:通话时长|通话时间|已通话)?(?:0{1,2}:)?(0?[0-1]):([0-5][0-9])");
    private static final Pattern CONTROL = Pattern.compile(
        "(?:打开|开启|关闭|切换|使用|取消|已)?(麦克风|静音|扬声器|免提|听筒|外放|摄像头)"
        + "(?:,?(?:已|当前)?(?:开启|关闭|打开|开|关|静音|已静音|模式))?");

    CallScreen(int window) { this.window = window; unavailable = null; }
    CallScreen(String reason) { window = -1; unavailable = reason; }

    private static String label(CharSequence s) {
        if (s == null || s.length() > 36) return "";
        String t = s.toString().trim().replace(" ", "").replace("，", ",").replace('：', ':');
        if (t.endsWith("按钮")) t = t.substring(0, t.length() - 2);
        if (t.endsWith(",")) t = t.substring(0, t.length() - 1);
        return t;
    }

    static boolean isAnswer(CharSequence text) {
        switch (label(text)) {
            case "接听": case "接收": case "接受": case "语音接听": case "视频接听":
            case "接听来电": case "接听语音通话": case "接听视频通话": case "接听通话":
            case "接听语音": case "接听视频": case "接收视频通话": case "接收语音通话":
                return true;
            default: return false;
        }
    }

    static boolean isDecline(CharSequence text) {
        switch (label(text)) {
            case "拒绝": case "拒接": case "拒绝来电": case "拒接来电": case "拒绝接听":
            case "拒绝通话": case "拒绝语音通话": case "拒绝视频通话": return true;
            default: return false;
        }
    }

    // This screen never authorizes a caller. Independently require a current, unique B.
    boolean incoming(int type) {
        return locked && unavailable == null && window >= 0 && answer && decline && !hangup
            && (explicitAnswer || inviteType == type)
            && (inviteType == 0 || inviteType == type);
    }

    void add(CharSequence text) {
        String s = label(text);
        if (s.isEmpty()) return;
        if (s.contains("邀请你") || s.contains("邀请您") || s.contains("通话来电")
                || s.equals("微信语音通话") || s.equals("微信视频通话")) {
            if (s.contains("语音")) inviteType |= 1;
            if (s.contains("视频")) inviteType |= 2;
        }
        if (isAnswer(s)) {
            answer = true;
            if (s.contains("接听")) explicitAnswer = true;
            return;
        }
        if (isDecline(s)) { decline = true; return; }
        switch (s) {
            case "挂断": case "挂断通话": case "结束通话": case "挂断视频通话":
            case "挂断语音通话": case "结束语音通话": case "结束视频通话":
                hangup = true; return;
        }
        if (s.contains("邀请你") || s.contains("邀请您") || s.contains("等待对方")
                || s.contains("正在连接") || s.contains("连接中") || s.contains("正在接通")
                || s.contains("等待接听") || s.contains("正在呼叫") || s.contains("来电邀请")
                || s.contains("正在响铃") || s.contains("正在接听") || s.equals("切换到语音接听")) {
            waiting = true; return;
        }
        Matcher control = CONTROL.matcher(s);
        if (control.matches()) {
            switch (control.group(1)) {
                case "麦克风": case "静音": groups |= MIC; break;
                case "摄像头": groups |= VIDEO; break;
                default: groups |= SPEAKER;
            }
        }
        if (s.equals("切换到语音通话") || s.equals("切换到视频通话")) groups |= VIDEO;

        Matcher m = TIME.matcher(s);
        if (m.matches()) {
            int value = 60 * Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2));
            if (seconds == -1 || seconds == value) seconds = value;
            else seconds = -2;  // several distinct clocks, e.g. a chat
        }
    }

    boolean blocks() { return answer || decline || waiting; }
    boolean hasControls() { return hangup || Integer.bitCount(groups) >= 2; }

    String flags() {
        if (unavailable != null) return unavailable;
        String s = (answer ? "接" : "") + (decline ? "拒" : "") + (waiting ? "等" : "")
                + (hangup ? "挂" : "") + ((groups & MIC) != 0 ? "麦" : "")
                + ((groups & SPEAKER) != 0 ? "扬" : "") + ((groups & VIDEO) != 0 ? "摄" : "")
                + (seconds >= 0 ? "计" : seconds == -2 ? "多计时" : "");
        return (locked ? "锁屏·" : "") + (s.isEmpty() ? "微信无匹配" : s);
    }
}
