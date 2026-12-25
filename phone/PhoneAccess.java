package cn.qsd.probe;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.Toast;

/** Pick exactly one identity source. Opening or upgrading the app requests no phone access. */
final class PhoneAccess {
    private static final String MODE = "phoneSource";
    static final String DIRECT = "direct", SCREEN = "screen";
    private static final int PHONE = 201, CONTACTS = 202, ROLE = 203;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("test", 0); }
    private static boolean has(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            RoleManager roles = c.getSystemService(RoleManager.class);
            return roles != null && roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING);
        } catch (RuntimeException unavailable) { return false; }
    }
    static boolean holdsRole(Context c) {
        if (!supported(c)) return false;
        try { return c.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_CALL_SCREENING); }
        catch (RuntimeException unavailable) { return false; }
    }
    private static boolean granted(Context c, String mode) {
        if (!has(c, Manifest.permission.READ_PHONE_STATE)) return false;
        if (DIRECT.equals(mode)) return has(c, Manifest.permission.READ_CALL_LOG);
        return SCREEN.equals(mode) && has(c, Manifest.permission.READ_CONTACTS) && holdsRole(c);
    }
    static String source(Context c) {
        String mode = prefs(c).getString(MODE, "");
        return granted(c, mode) ? mode : "";
    }

    static String description(Context c) {
        String mode = source(c);
        if (SCREEN.equals(mode)) return "已授权 · 系统来电识别";
        if (DIRECT.equals(mode)) return "已授权 · 电话状态和通话记录";
        if (SCREEN.equals(prefs(c).getString(MODE, ""))) return "请检查电话、联系人权限和来电识别应用";
        return "尚未授权 · 不影响微信提醒";
    }

    static void choose(Activity a, boolean screening) {
        String message = screening
            ? "此方式需要电话和联系人权限，并将爷爷来了设为系统来电识别应用。联系人权限让系统也能报告已存联系人的来电，爷爷来了不查询通讯录。\n\n这可能替换现有的骚扰拦截应用。爷爷来了放行所有电话，仅同步名单内的提醒及选定的照片和录音。停用后可在系统默认应用中改回原来的来电识别应用。"
            : "电话权限用于判断响铃、接听和挂断。系统还要求通话记录权限才能提供当前来电号码。爷爷来了不查询历史通话记录，号码只在手机上匹配，电视可收到称呼、提醒信息和选定的照片及录音。\n\n不同意也可以继续用微信提醒。";
        new AlertDialog.Builder(a).setTitle(screening ? "使用系统来电识别？" : "开启普通电话提醒？")
            .setMessage(message).setNegativeButton("取消", null)
            .setPositiveButton("继续", (d,w) -> {
                // If a denied permission is granted later in Settings, honor the chosen mode.
                // Do not replace a working source until the alternative has been granted.
                if (source(a).isEmpty()) prefs(a).edit().putString(MODE, screening ? SCREEN : DIRECT).apply();
                String permission = screening ? Manifest.permission.READ_CONTACTS : Manifest.permission.READ_CALL_LOG;
                if (has(a, Manifest.permission.READ_PHONE_STATE) && has(a, permission)) {
                    permissionResult(a, screening ? CONTACTS : PHONE);
                } else {
                    a.requestPermissions(new String[]{ Manifest.permission.READ_PHONE_STATE, permission },
                            screening ? CONTACTS : PHONE);
                }
            }).show();
    }

    static void permissionResult(Activity a, int request) {
        if (request != PHONE && request != CONTACTS) return;
        if (request == CONTACTS && has(a, Manifest.permission.READ_PHONE_STATE)
                && has(a, Manifest.permission.READ_CONTACTS) && !holdsRole(a) && supported(a)) {
            try {
                a.startActivityForResult(a.getSystemService(RoleManager.class)
                        .createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), ROLE);
                return;
            } catch (RuntimeException unavailable) {
                toast(a, "系统未提供来电识别设置，请改用电话权限");
                return;
            }
        }
        enable(a, request == PHONE ? DIRECT : SCREEN);
    }

    static void roleResult(Activity a, int request) {
        if (request == ROLE) enable(a, SCREEN);
    }
    private static void enable(Activity a, String mode) {
        if (!granted(a, mode)) {
            toast(a, DIRECT.equals(mode) && supported(a) ? "未取得权限，可改用下方的系统来电识别"
                    : "未取得全部权限，请在应用信息中检查授权");
            return;
        }
        prefs(a).edit().putString(MODE, mode).apply();
        PhoneMonitor.refresh();
        toast(a, "普通电话已授权，请填写名单并保存连接");
    }
    private static void toast(Context c, String s) { Toast.makeText(c,s,Toast.LENGTH_LONG).show(); }
}
