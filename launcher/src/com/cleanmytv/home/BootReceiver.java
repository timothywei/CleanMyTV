package com.cleanmytv.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * 开机自修复（借鉴 Aerial 的 BootReceiver）。
 *
 * 小米电视每次重启都会把「网络调试」总开关 adb_enabled 重置为 0，导致 adb 断连。
 * BOOT_COMPLETED 触发时把它写回 1（需 WRITE_SECURE_SETTINGS，已用 adb 授予），
 * adb daemon 会随之恢复监听 5555。
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        try {
            Settings.Global.putInt(context.getContentResolver(), "adb_enabled", 1);
            DbgLog.d(context, "boot: re-enabled adb (adb_enabled=1)");
        } catch (Throwable t) {
            DbgLog.d(context, "boot: re-enable adb FAILED: " + t);
        }
    }
}
