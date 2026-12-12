package com.cleanmytv.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 桌面守护（最小版，借鉴 Aerial 的 HomeGuardService 思路）。
 *
 * 不碰任何系统应用，也不改系统设置：只在系统桌面（com.mitv.tvhome）到前台时，
 * 把 CleanMyTV 拉回来。这样不开 PatchWall 的洞、不依赖白名单，OTA 也不冲突。
 *
 * 注意：无障碍服务需要用户在「设置 → 无障碍」里手动开启（或由 adb 写入
 * enabled_accessibility_services）。开启后系统会在开机时自动绑定。
 */
public class HomeGuardService extends AccessibilityService {

    /** 小米 PatchWall 的包名 */
    static final String STOCK_HOME_PKG = "com.mitv.tvhome";
    static final String SELF_PKG = "com.cleanmytv.home";

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        DbgLog.d(this, "HomeGuardService connected");
        // 开机时系统会把 adb_enabled 重置为 0（网络调试关闭）；此时 BOOT_COMPLETED
        // 已过（app 还处于 stopped 状态收不到），正好在这里补写回 1，让 adb 自动恢复
        reEnableAdb();
        // 绑定完成时如果系统桌面正好在前台，也拉回来
        maybeTakeBack("connected");
    }

    /** 开机后把网络调试总开关写回 1（需要 WRITE_SECURE_SETTINGS，已用 adb 授予）。
     *
     * 时序坑：系统设置（MiTVSettings）在开机后约 1 秒会把 adb_enabled 主动写回 0，
     * 覆盖我们在 onServiceConnected 里的写入。所以这里延迟 3/6/10 秒各写一次，
     * 确保落在系统那次重置之后。 */
    private void reEnableAdb() {
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        long[] delays = {3000, 6000, 10000};
        for (long d : delays) {
            h.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        android.provider.Settings.Global.putInt(
                                getContentResolver(), "adb_enabled", 1);
                        DbgLog.d(HomeGuardService.this, "guard: re-enabled adb (adb_enabled=1)");
                    } catch (Throwable t) {
                        DbgLog.d(HomeGuardService.this, "guard: re-enable adb FAILED: " + t);
                    }
                }
            }, d);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        try {
            CharSequence pkg = event.getPackageName();
            if (pkg != null && STOCK_HOME_PKG.contentEquals(pkg)) {
                DbgLog.d(this, "stock home event type=" + event.getEventType()
                        + " class=" + event.getClassName());
                maybeTakeBack("event");
            }
        } catch (Throwable t) {
            DbgLog.d(this, "onAccessibilityEvent error: " + t);
        }
    }

    @Override
    public void onInterrupt() {
        // 无障碍服务被系统中断：无需处理
    }

    /** 如果当前不在 CleanMyTV 前台，就拉起首页 */
    private void maybeTakeBack(String why) {
        try {
            if (isSelfFront()) return;
            Intent i = new Intent(this, HomeActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
            DbgLog.d(this, "take back to CleanMyTV (" + why + ")");
        } catch (Throwable t) {
            DbgLog.d(this, "take back FAILED: " + t);
        }
    }

    /** 用活动窗口的包名判断自己是否已在前台，避免重复拉起打断用户 */
    private boolean isSelfFront() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            CharSequence p = root.getPackageName();
            return p != null && SELF_PKG.contentEquals(p);
        } catch (Throwable t) {
            return false;
        }
    }
}
