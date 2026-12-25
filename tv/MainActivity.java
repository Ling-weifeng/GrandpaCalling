package cn.qsd.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Collections;

public final class MainActivity extends Activity {
    private static final String TAG = "QSD-TV";
    private static final int BG = 0xfffff8ed;
    private static final int SURFACE = 0xfffffcf7;
    private static final int BORDER = 0xfff0d4ba;
    private static final int GREEN = 0xff167441;
    private static final int INK = 0xff402117;
    private static final int MUTED = 0xff795441;
    private static final int WARM = 0xffac4000;
    private static final float PROGRAM_VOLUME = 0.60f;
    private static final float DUCK_VOLUME = PROGRAM_VOLUME * 0.12f;
    private static final int PREVIEW_SECONDS = 8;
    private static final String[] ROOMS = {"客厅电视", "卧室电视", "其他电视"};
    private static final String[] FAMILY = {"孙子", "孙女", "儿子", "女儿"};
    private static final String[] CALLS = {"微信语音通话", "微信视频通话", "普通电话"};

    private enum Page { SETUP, HOME, SETTINGS, PREVIEW, PROGRAM, PAIR }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences settings;
    private Page page;
    private FrameLayout root;
    private LinearLayout screen;
    private FrameLayout alert;
    private View previousFocus;
    private TextView countdown;
    private long endTime;
    private String room, family;
    private boolean speech;
    private String draftRoom, draftFamily;
    private boolean draftSpeech;
    private ProgramView programView;
    private MediaPlayer programAudio;
    private boolean programPlaying;
    private Button playButton;
    private ReminderAudio audio;
    private TvProtocol protocol;
    private Button overlay;
    private boolean visible;
    private String relayAddress = "";
    private String remoteId;
    private TextView linkStatus, linkPin, linkAddress;
    private Button disconnect;
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refreshLink();
            if (visible) handler.postDelayed(this, 250);
        }
    };
    private final Runnable timer = new Runnable() {
        @Override public void run() {
            if (alert == null) return;
            if (remoteId != null && protocol != null) {
                TvProtocol.Call current = protocol.state().call;
                if (current == null || !remoteId.equals(current.id)) {
                    closeAlert("remote");
                    return;
                }
                endTime = current.until;
            }
            long remaining = endTime - SystemClock.elapsedRealtime();
            if (remaining <= 0) {
                closeAlert("timeout");
                return;
            }
            countdown.setText(((remaining + 999) / 1000) + " 秒后自动关闭");
            handler.postDelayed(this, 200);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemBars();
        settings = getSharedPreferences("tv-settings", MODE_PRIVATE);
        room = settings.getString("room", ROOMS[0]);
        family = settings.getString("family", FAMILY[0]);
        speech = settings.getBoolean("speech", true);
        relayAddress = validRelay(getIntent());
        protocol = CallService.protocol(this);
        audio = new ReminderAudio(this);
        if (settings.getBoolean("configured", false)) home();
        else configure(true);
    }

    private void hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(5894);
        }
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private GradientDrawable shape(int color, int stroke, int radius, int width) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (width > 0) drawable.setStroke(dp(width), stroke);
        return drawable;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setFontFeatureSettings("tnum");
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void gap(LinearLayout layout, int height) {
        layout.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private void add(LinearLayout layout, View view) {
        layout.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private Button button(String label, Runnable action) {
        Button view = new Button(this);
        view.setId(View.generateViewId());
        view.setText(label);
        view.setTextSize(19);
        view.setAllCaps(false);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(15), 0, dp(15), 0);
        view.setStateListAnimator(null);
        view.setMinimumHeight(0);
        view.setMinHeight(0);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed}, shape(WARM, INK, 19, 3));
        background.addState(new int[]{android.R.attr.state_focused}, shape(0xffdf4900, INK, 19, 3));
        background.addState(new int[]{android.R.attr.state_selected}, shape(0xffffe6ce, WARM, 16, 2));
        background.addState(new int[]{}, shape(SURFACE, BORDER, 19, 2));
        view.setBackground(background);
        view.setTextColor(new ColorStateList(new int[][]{
            {android.R.attr.state_pressed}, {android.R.attr.state_focused}, {}
        }, new int[]{Color.WHITE, Color.WHITE, INK}));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private void begin(Page destination) {
        if (alert != null) closeAlert("navigation");
        if (page == Page.PROGRAM && destination != Page.PROGRAM) stopProgram();
        page = destination;
        updateReady();
        linkStatus = linkPin = linkAddress = null;
        disconnect = null;
        overlay = null;
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        screen = column();
        screen.setPadding(dp(42), dp(28), dp(42), dp(25));
        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        Log.i(TAG, "PAGE=" + destination);
    }

    private void header(String context) {
        LinearLayout line = row();
        TextView brand = text("爷爷来了", 23, INK, true);
        line.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView detail = text(context + "  ·  0.20", 15, MUTED, false);
        line.addView(detail);
        add(screen, line);
        gap(screen, 17);
    }

    private void title(String title, String description) {
        add(screen, text(title, 34, INK, true));
        gap(screen, 8);
        add(screen, text(description, 17, MUTED, false));
        gap(screen, 21);
    }

    private interface Select { void value(String value); }

    private Button choices(String name, String[] values, String current, Select change) {
        add(screen, text(name, 17, MUTED, true));
        gap(screen, 6);
        LinearLayout line = row();
        Button[] buttons = new Button[values.length];
        Button initial = null;
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            Button option = button(value, () -> {
                change.value(value);
                for (Button other : buttons) other.setSelected(other.getText().toString().equals(value));
            });
            buttons[i] = option;
            option.setSelected(value.equals(current));
            if (option.isSelected()) initial = option;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            if (i > 0) lp.leftMargin = dp(10);
            line.addView(option, lp);
        }
        add(screen, line);
        gap(screen, 14);
        return initial == null ? buttons[0] : initial;
    }

    private void configure(boolean first) {
        begin(first ? Page.SETUP : Page.SETTINGS);
        draftRoom = room;
        draftFamily = family;
        draftSpeech = speech;
        header(first ? "首次设置" : "电视设置");
        title(first ? "先为这台电视做好准备" : "设置电视提醒", "请家人使用遥控器选择，设置会保存在这台电视里。");
        Button initial = choices("电视位置", ROOMS, draftRoom, value -> draftRoom = value);
        choices("预览时的家人称呼", FAMILY, draftFamily, value -> draftFamily = value);
        choices("来电提示音", new String[]{"开启播报", "静音提醒"}, draftSpeech ? "开启播报" : "静音提醒",
            value -> draftSpeech = value.equals("开启播报"));
        screen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout actions = row();
        Button save = button(first ? "完成设置" : "保存设置", () -> {
            room = draftRoom;
            family = draftFamily;
            speech = draftSpeech;
            settings.edit().putString("room", room).putString("family", family)
                .putBoolean("speech", speech).putBoolean("configured", true).apply();
            Log.i(TAG, "SETTINGS_SAVED");
            if (first && protocol != null && !protocol.state().paired) pairPage();
            else home();
        });
        actions.addView(save, new LinearLayout.LayoutParams(dp(250), dp(53)));
        if (!first) {
            Button back = button("取消", this::home);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(155), dp(53));
            lp.leftMargin = dp(12);
            actions.addView(back, lp);
        }
        TextView hint = text("方向键选择  ·  确定键确认", 15, MUTED, false);
        hint.setGravity(Gravity.END);
        actions.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        add(screen, actions);
        initial.requestFocus();
    }

    private String overlayLabel() {
        return android.provider.Settings.canDrawOverlays(this) ? "直播悬浮提醒已授权" : "开启直播悬浮提醒";
    }

    private void overlaySettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
            catch (RuntimeException missing) {
                android.widget.Toast.makeText(this, "请在系统特殊应用权限中允许爷爷来了显示在其他应用上层", 1).show();
            }
        }
    }

    private Button menuItem(LinearLayout parent, String title, int icon, Runnable action) {
        Button item = button(title, action);
        item.setTextSize(23);
        item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        item.setPadding(dp(25),0,dp(24),0);
        android.graphics.drawable.Drawable glyph = getDrawable(icon).mutate();
        glyph.setBounds(0,0,dp(30),dp(30));
        android.graphics.drawable.Drawable arrow = getDrawable(R.drawable.chevron);
        arrow.setBounds(0,0,dp(22),dp(22));
        item.setCompoundDrawables(glyph,null,arrow,null);
        item.setCompoundDrawableTintList(item.getTextColors());
        item.setCompoundDrawablePadding(dp(16));
        parent.addView(item, new LinearLayout.LayoutParams(-1,0,1));
        return item;
    }

    private void home() {
        begin(Page.HOME);
        screen.setPadding(dp(50),dp(35),dp(50),dp(28));
        LinearLayout header = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.grandpa);
        header.addView(logo,dp(58),dp(58));
        header.addView(text("  爷爷来了",36,INK,true));
        header.addView(text("  ✦",30,0xffffa500,true),new LinearLayout.LayoutParams(0,-2,1));
        header.addView(text("电视端",18,MUTED,true));
        add(screen,header);
        gap(screen,32);
        LinearLayout columns = row();
        screen.addView(columns,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout left = column();
        left.setBackground(shape(SURFACE,BORDER,23,1));
        left.setClipToOutline(true);
        columns.addView(left,new LinearLayout.LayoutParams(0,-1,1.24f));
        ImageView lounge = new ImageView(this);
        lounge.setImageResource(R.drawable.lounge);
        lounge.setScaleType(ImageView.ScaleType.CENTER_CROP);
        left.addView(lounge,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout state = row();
        state.setPadding(dp(20),dp(9),dp(20),0);
        state.addView(text(room,26,INK,true));
        linkStatus = text("",18,WARM,true);
        linkStatus.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        state.addView(linkStatus,new LinearLayout.LayoutParams(0,dp(40),1));
        add(left,state);
        overlay = button(overlayLabel(), this::overlaySettings);
        overlay.setTextSize(17);
        overlay.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams permission = new LinearLayout.LayoutParams(-1,dp(43));
        permission.setMargins(dp(5),0,dp(5),dp(6));
        left.addView(overlay,permission);
        LinearLayout menu = column();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,-1,1);
        lp.leftMargin = dp(34);
        columns.addView(menu,lp);
        Button pair = menuItem(menu,"手机配对与连接",R.drawable.tv,this::pairPage);
        gap(menu,14);
        menuItem(menu,"来电提醒预览",R.drawable.phone,this::previewPage);
        gap(menu,14);
        menuItem(menu,"模拟电视节目",R.drawable.camera,this::program);
        gap(menu,14);
        menuItem(menu,"电视设置",R.drawable.gear,() -> configure(false));
        gap(screen,19);
        add(screen,text("方向键选择　　确定键进入　　返回键退出",17,MUTED,false));
        pair.requestFocus();
        refreshLinkStatus();
    }

    private String validRelay(Intent intent) {
        String host = intent == null ? null : intent.getStringExtra("qsd_relay_host");
        if (host == null || !host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return "";
        for (String octet : host.split("\\.")) if (Integer.parseInt(octet) > 255) return "";
        if (!(host.startsWith("10.") || host.startsWith("192.168.") || host.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..+"))) return "";
        return (android.os.Build.PRODUCT.startsWith("sdk_") || android.os.Build.FINGERPRINT.contains("generic")) ? host : "";
    }

    private String connectionAddress() { return relayAddress.isEmpty() ? localAddress() : relayAddress; }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.hasExtra("qsd_relay_host")) relayAddress = validRelay(intent);
        refreshLinkStatus();
    }

    private void pairPage() {
        begin(Page.PAIR);
        header("手机连接");
        title("连接家人的手机", "让手机和电视连接同一可信 Wi-Fi，在手机端进入「电视配对与权限」。");
        LinearLayout cards = row();
        LinearLayout address = column();
        address.setBackground(shape(SURFACE, BORDER, 15, 1));
        address.setPadding(dp(22), dp(20), dp(22), dp(20));
        add(address, text("手机填写的电视地址", 18, MUTED, true));
        gap(address, 16);
        linkAddress = text(connectionAddress(), 38, INK, true);
        add(address, linkAddress);
        cards.addView(address, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout code = column();
        code.setBackground(shape(SURFACE, BORDER, 15, 1));
        code.setPadding(dp(22), dp(20), dp(22), dp(20));
        add(code, text("首次配对码", 18, MUTED, true));
        gap(code, 16);
        linkPin = text("", 40, GREEN, true);
        add(code, linkPin);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        cp.leftMargin = dp(16); cards.addView(code, cp);
        add(screen, cards);
        gap(screen, 20);
        linkStatus = text("等待配对", 27, WARM, true);
        add(screen, linkStatus);
        gap(screen, 9);
        add(screen, text("手机填写地址、六位码并保存。配对后会自动重连，无需再次填写配对码。", 19, MUTED, false));
        screen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout actions = row();
        Button back = button("返回首页", this::home);
        actions.addView(back, new LinearLayout.LayoutParams(dp(220), dp(52)));
        disconnect = button("解除配对", () -> new AlertDialog.Builder(this)
                .setTitle("解除与手机的配对？").setMessage("当前提醒将关闭，重新连接需要新的六位码。")
                .setNegativeButton("取消", null).setPositiveButton("解除配对", (dialog, which) -> {
                    if (protocol != null && protocol.forget()) refreshLink();
                }).show());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(220), dp(52));
        lp.leftMargin = dp(12); actions.addView(disconnect, lp);
        add(screen, actions);
        back.requestFocus();
        refreshLinkStatus();
    }

    private void refreshLinkStatus() {
        if (linkAddress != null) linkAddress.setText(connectionAddress());
        if (linkStatus == null) return;
        if (!CallService.listening() || protocol == null) {
            linkStatus.setText("连接服务未启动");
            if (linkPin != null) linkPin.setText("—");
            if (disconnect != null) disconnect.setVisibility(View.GONE);
            return;
        }
        TvProtocol.ViewState state = protocol.state();
        boolean online = state.paired && state.age >= 0 && state.age < 26;
        linkStatus.setText(!state.paired ? "等待手机配对" : online ? "●  手机在线" : page == Page.HOME ? "已配对 · 等待连接" : "已配对 · 等待自动连接");
        linkStatus.setTextColor(online ? GREEN : WARM);
        if (linkPin != null) linkPin.setText(state.paired ? "已配对" : state.pin);
        if (disconnect != null) disconnect.setVisibility(state.paired ? View.VISIBLE : View.GONE);
    }

    private void refreshLink() {
        refreshLinkStatus();
        if (!visible || protocol == null || root == null || page == Page.SETUP) return;
        TvProtocol.Call incoming = protocol.state().call;
        if (incoming == null) {
            if (remoteId != null) closeAlert("remote");
            return;
        }
        if (incoming.id.equals(remoteId)) { endTime = incoming.until; return; }
        showAlert(incoming.name, incoming.type - 1, incoming.speech && speech, incoming.photo, incoming.clip,
            incoming.id, incoming.until, incoming.action.equals("test"));
    }

    private String localAddress() {
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!network.isUp() || network.isLoopback()) continue;
                for (java.net.InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) return address.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return "未连接网络";
    }

    private void previewPage() {
        begin(Page.PREVIEW);
        header("来电提醒预览");
        title("选择一种来电方式", "预览称呼  ·  " + family + "     提示音  ·  " + (speech ? "开启" : "关闭"));
        LinearLayout panels = row();
        Button first = null;
        for (int i = 0; i < CALLS.length; i++) {
            int type = i;
            LinearLayout card = column();
            card.setBackground(shape(SURFACE, BORDER, 16, 1));
            card.setPadding(dp(18), dp(22), dp(18), dp(18));
            TextView symbol = text(new String[]{"语音", "视频", "电话"}[i], 28, GREEN, true);
            add(card, symbol);
            gap(card, 13);
            add(card, text(CALLS[i], 24, INK, true));
            gap(card, 20);
            Button open = button("开始预览", () -> showAlert(type));
            open.setContentDescription("预览" + CALLS[type]);
            card.addView(open, new LinearLayout.LayoutParams(-1, dp(56)));
            if (first == null) first = open;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) lp.leftMargin = dp(13);
            panels.addView(card, lp);
        }
        add(screen, panels);
        gap(screen, 20);
        add(screen, text("提醒会在 8 秒后自动关闭，也可以提前按确定键或返回键收起。", 17, MUTED, false));
        screen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        screen.addView(button("返回首页", this::home), new LinearLayout.LayoutParams(dp(220), dp(52)));
        first.requestFocus();
    }

    private void program() {
        begin(Page.PROGRAM);
        screen.setPadding(dp(42), dp(28), dp(42), dp(28));
        programView = new ProgramView(this);
        root.addView(programView, 0, new FrameLayout.LayoutParams(-1, -1));
        TextView label = text("山河影像  ·  节目演示", 17, Color.WHITE, true);
        add(screen, label);
        screen.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));
        add(screen, text("湖上日暮", 42, Color.WHITE, true));
        gap(screen, 10);
        LinearLayout controls = row();
        playButton = button("暂停节目", this::toggleProgram);
        controls.addView(playButton, new LinearLayout.LayoutParams(dp(180), dp(54)));
        Button preview = button("预览微信视频", () -> showAlert(1));
        LinearLayout.LayoutParams next = new LinearLayout.LayoutParams(dp(220), dp(54));
        next.leftMargin = dp(12);
        controls.addView(preview, next);
        Button back = button("返回首页", this::home);
        LinearLayout.LayoutParams last = new LinearLayout.LayoutParams(dp(170), dp(54));
        last.leftMargin = dp(12);
        controls.addView(back, last);
        add(screen, controls);
        programPlaying = true;
        programAudio = MediaPlayer.create(this, R.raw.program);
        if (programAudio != null) {
            programAudio.setLooping(true);
            programAudio.setVolume(PROGRAM_VOLUME, PROGRAM_VOLUME);
            programAudio.start();
        }
        programView.setPlaying(true);
        preview.requestFocus();
        Log.i(TAG, "PROGRAM_PLAYING=" + (programAudio != null && programAudio.isPlaying()));
    }

    private void toggleProgram() {
        programPlaying = !programPlaying;
        programView.setPlaying(programPlaying);
        playButton.setText(programPlaying ? "暂停节目" : "继续节目");
        if (programAudio != null) {
            if (programPlaying) programAudio.start();
            else programAudio.pause();
        }
        Log.i(TAG, "PROGRAM_PLAYING=" + programPlaying);
    }

    private void stopProgram() {
        if (programAudio != null) { programAudio.release(); programAudio = null; }
        if (programView != null) { programView.setPlaying(false); programView = null; }
        programPlaying = false;
    }

    private void showAlert(int type) {
        if (remoteId != null) return;
        showAlert(family, type, speech, null, null, null,
            SystemClock.elapsedRealtime() + PREVIEW_SECONDS * 1000L, true);
    }

    private void showAlert(String name, int type, boolean sound, byte[] photo, byte[] clip,
                           String id, long until, boolean preview) {
        if (alert != null) closeAlert("replaced");
        remoteId = id;
        previousFocus = getCurrentFocus();
        // Hide the underlying focus targets while the local reminder is active.
        screen.setDescendantFocusability(LinearLayout.FOCUS_BLOCK_DESCENDANTS);
        Bitmap image = decodePhoto(photo);
        if (page == Page.PROGRAM) screen.setVisibility(View.INVISIBLE);
        alert = new ReminderCard(this, name, type, image, preview);
        root.addView(alert, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout actions = row();
        actions.setGravity(Gravity.CENTER);
        actions.setBackground(shape(0xff402117, 0, 30, 0));
        actions.setPadding(dp(6), dp(5), dp(18), dp(5));
        Button close = button("知道了，关闭提醒", () -> closeAlert("confirm"));
        actions.addView(close, new LinearLayout.LayoutParams(dp(210), dp(44)));
        countdown = text("", 17, Color.WHITE, false);
        countdown.setGravity(Gravity.END);
        actions.addView(countdown, new LinearLayout.LayoutParams(dp(160), -2));
        FrameLayout.LayoutParams controls = new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        controls.bottomMargin = dp(32);
        alert.addView(actions, controls);
        close.requestFocus();
        endTime = until;
        handler.post(timer);
        if (programAudio != null) {
            programAudio.setVolume(DUCK_VOLUME, DUCK_VOLUME);
            Log.i(TAG, "PROGRAM_VOLUME=" + DUCK_VOLUME);
        }
        if (id == null && sound) audio.playReminder(name, type, clip, true);
        if (id == null) Log.i(TAG, "PREVIEW_START type=" + CALLS[type]);
        else Log.i(TAG, "REMOTE_START");
    }

    static Bitmap decodePhoto(byte[] photo) {
        if (photo == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(photo, 0, photo.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return null;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 640)
            options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(photo, 0, photo.length, options);
    }

    private void closeAlert(String reason) {
        if (alert == null) return;
        boolean remote = remoteId != null;
        if (remote && protocol != null && ("confirm".equals(reason) || "back".equals(reason)))
            protocol.dismiss(remoteId);
        remoteId = null;
        handler.removeCallbacks(timer);
        audio.stop();
        if (programAudio != null) {
            programAudio.setVolume(PROGRAM_VOLUME, PROGRAM_VOLUME);
            Log.i(TAG, "PROGRAM_VOLUME=" + PROGRAM_VOLUME);
        }
        root.removeView(alert);
        alert = null;
        if (page == Page.PROGRAM) screen.setVisibility(View.VISIBLE);
        screen.setDescendantFocusability(LinearLayout.FOCUS_AFTER_DESCENDANTS);
        if (previousFocus != null) previousFocus.requestFocus();
        previousFocus = null;
        Log.i(TAG, (remote ? "REMOTE_CLOSE" : "PREVIEW_CLOSE") + " reason=" + reason);
    }

    @Override public void onBackPressed() {
        if (alert != null) closeAlert("back");
        else if (page == Page.PREVIEW || page == Page.SETTINGS || page == Page.PROGRAM || page == Page.PAIR) home();
        else super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        try { startForegroundService(new Intent(this, CallService.class)); }
        catch (RuntimeException e) { Log.e(TAG, "SERVICE_START_FAILED", e); }
        if (overlay != null) overlay.setText(overlayLabel());
        updateReady();
        handler.removeCallbacks(poll);
        handler.post(poll);
        hideSystemBars();
        if (page == Page.PROGRAM && programPlaying) {
            if (programAudio != null) programAudio.start();
            if (programView != null) programView.setPlaying(true);
        }
    }

    @Override protected void onPause() {
        visible = false;
        updateReady();
        handler.removeCallbacks(poll);
        closeAlert("background");
        if (programAudio != null && programAudio.isPlaying()) programAudio.pause();
        if (programView != null) programView.setPlaying(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        closeAlert("destroy");
        stopProgram();
        handler.removeCallbacksAndMessages(null);
        audio.release();
        super.onDestroy();
    }

    private void updateReady() {
        CallService.setVisible(visible && page != Page.SETUP);
    }
}

