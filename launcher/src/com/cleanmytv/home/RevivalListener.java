package com.cleanmytv.home;

import android.provider.Settings;
import android.service.notification.NotificationListenerService;

/**
 * 复活监听（通知监听，借鉴 Aerial 的 RevivalListener）。
 *
 * 小米待机会强停不在白名单的第三方 App，Android 对被强停的 App 会移除它的无障碍服务，
 * 结果守护失效、唤醒后停在系统桌面。通知监听是系统绑定的服务，强停后系统会主动重绑，
 * 这里借 onListenerConnected 检查无障碍守护是否还在，不在就用 WRITE_SECURE_SETTINGS
 * 写回 enabled_accessibility_services（该权限需用 adb pm grant 授予）。
 */
public class RevivalListener extends NotificationListenerService {

    static final String GUARD = "com.cleanmytv.home/com.cleanmytv.home.HomeGuardService";

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        DbgLog.d(this, "RevivalListener connected");
        revive();
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        DbgLog.d(this, "RevivalListener disconnected");
    }

    private void revive() {
        try {
            String cur = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            DbgLog.d(this, "enabled_accessibility_services=" + cur);
            if (cur != null && cur.contains(GUARD)) {
                DbgLog.d(this, "guard still enabled, nothing to do");
                return;
            }
            String next = (cur == null || cur.isEmpty()) ? GUARD : cur + ":" + GUARD;
            Settings.Secure.putString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next);
            Settings.Secure.putInt(getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            DbgLog.d(this, "re-enabled accessibility: " + next);
        } catch (Throwable t) {
            DbgLog.d(this, "Revive FAILED (WRITE_SECURE_SETTINGS missing?): " + t);
        }
    }
}
