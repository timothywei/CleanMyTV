package com.cleanmytv.home;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * 前台服务：让音量监听在桌面退到后台后仍能工作（避免被系统冻结），
 * 从而在任何应用界面上都能弹出音量浮层。
 *
 * 做两件事：
 *  1. 注册 volume_* 的 ContentObserver，变化时让 VolumeHud 显示；
 *  2. 音量记忆：调音量时把当前值存进偏好，开机后若检测到音量异常大
 *     （HDMI ARC 重启被重置到 100 之类）就自动恢复成上次的值。
 *
 * 所有关键步骤都会写 DbgLog，方便重启后排查「服务有没有起来」。
 */
public class VolumeService extends Service {

    private static final String CHANNEL_ID = "cleanyourtv_volume";
    private static final int NOTIF_ID = 1001;

    /** 音量记忆偏好：last_volume 是 0..100 的百分比值。 */
    private static final String PREFS = "volume_memory";
    private static final String KEY_LAST = "last_volume";
    private static final String KEY_LAST_KEY = "last_volume_key";

    /** 开机恢复：只在开机后 3 分钟内检查一次；当前值 ≥85 且上次值更低才恢复。 */
    private static final long BOOT_WINDOW_MS = 3 * 60 * 1000L;
    private static final int RESTORE_MIN_CURRENT = 85;
    private static final int RESTORE_MIN_DELTA = 15;

    private VolumeHud hud;
    private ContentObserver observer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable saveTask;
    /** 开机恢复检查是否已执行完；未完成前不保存（避免系统初始化写入的 100 覆盖旧值）。 */
    private volatile boolean bootRestoreDone = false;

    @Override
    public void onCreate() {
        super.onCreate();
        DbgLog.d(this, "VolumeService onCreate (pid=" + android.os.Process.myPid() + ")");

        // 必须先 startForeground，否则 Android 8+ 会抛异常
        try {
            startForeground(NOTIF_ID, buildNotification());
            DbgLog.d(this, "VolumeService startForeground ok");
        } catch (Throwable t) {
            DbgLog.d(this, "VolumeService startForeground FAILED " + t);
        }

        try {
            boolean canOverlay = false;
            try {
                canOverlay = Settings.canDrawOverlays(this);
            } catch (Throwable ignored) { }
            DbgLog.d(this, "VolumeService canDrawOverlays=" + canOverlay);

            hud = new VolumeHud(this, null);
            DbgLog.d(this, "VolumeService hud created, overlayMode=" + hud.isOverlayMode());
        } catch (Throwable t) {
            DbgLog.d(this, "VolumeService hud init FAILED " + t);
        }

        try {
            observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override public void onChange(boolean selfChange) {
                    try { if (hud != null) hud.show(); } catch (Throwable ignored) { }
                    scheduleSave();
                }
            };
            ContentResolver cr = getContentResolver();
            for (String k : new String[]{
                    "volume_music_hdmi_arc", "volume_music",
                    "volume_music_speaker", "volume_music_hdmi"}) {
                cr.registerContentObserver(Settings.System.getUriFor(k), false, observer);
            }
            DbgLog.d(this, "VolumeService observer registered");
        } catch (Throwable t) {
            DbgLog.d(this, "VolumeService observer register FAILED " + t);
        }

        // 开机恢复检查：延迟 12 秒，等音频子系统就绪
        handler.postDelayed(this::maybeRestoreAfterBoot, 12000);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        DbgLog.d(this, "VolumeService onStartCommand startId=" + startId
                + " from=" + (intent == null ? "null" : "intent"));
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        DbgLog.d(this, "VolumeService onDestroy");
        handler.removeCallbacks(saveTask);
        try {
            if (observer != null) getContentResolver().unregisterContentObserver(observer);
        } catch (Throwable ignored) { }
        try {
            if (hud != null) hud.destroy();
        } catch (Throwable ignored) { }
    }

    // ---------------- 音量记忆 ----------------

    /** 防抖：连续按键时只在最后一次变化 1.5 秒后保存。 */
    private void scheduleSave() {
        if (saveTask != null) handler.removeCallbacks(saveTask);
        saveTask = this::saveNow;
        handler.postDelayed(saveTask, 1500);
    }

    /** 读当前实际生效的音乐音量（0..100）和来源 key。HDMI ARC 优先，其次 STREAM_MUSIC。 */
    private int[] readEffective() {
        try {
            ContentResolver cr = getContentResolver();
            int arc = Settings.System.getInt(cr, "volume_music_hdmi_arc", -1);
            if (arc >= 0 && arc <= 100) {
                return new int[]{arc, 1};
            }
        } catch (Throwable ignored) { }
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                return new int[]{Math.round(cur * 100f / max), 0};
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private int readEffectiveVolume() {
        int[] r = readEffective();
        return r == null ? -1 : r[0];
    }

    private void saveNow() {
        // 开机窗口内系统初始化可能把 arc 写成 100，此时保存会覆盖上次音量
        if (!bootRestoreDone && SystemClock.elapsedRealtime() < BOOT_WINDOW_MS) {
            DbgLog.d(this, "volume memory skip save (boot window)");
            return;
        }
        int[] r = readEffective();
        if (r == null || r[0] < 0 || r[0] > 100) return;
        try {
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            String key = r[1] == 1 ? "volume_music_hdmi_arc" : "volume_music";
            sp.edit().putInt(KEY_LAST, r[0]).putString(KEY_LAST_KEY, key).apply();
            DbgLog.d(this, "volume memory saved: " + r[0] + " (key=" + key + ")");
        } catch (Throwable t) {
            DbgLog.d(this, "volume memory save FAILED " + t);
        }
    }

    /**
     * 开机恢复：只在本进程启动 3 分钟内执行（即开机初期），
     * 且当前音量 ≥85、明显大于上次保存值时才恢复，避免误伤用户主动调大。
     */
    private void maybeRestoreAfterBoot() {
        try {
            if (SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) {
                DbgLog.d(this, "volume restore: skip (not boot window)");
                return;
            }
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            int saved = sp.getInt(KEY_LAST, -1);
            if (saved < 0 || saved > 100) {
                DbgLog.d(this, "volume restore: no saved value");
                return;
            }
            int cur = readEffectiveVolume();
            if (cur < 0) {
                DbgLog.d(this, "volume restore: cannot read current");
                return;
            }
            if (cur < RESTORE_MIN_CURRENT || cur - saved < RESTORE_MIN_DELTA) {
                DbgLog.d(this, "volume restore: no need (cur=" + cur + " saved=" + saved + ")");
                return;
            }
            restoreVolume(saved);
        } catch (Throwable t) {
            DbgLog.d(this, "volume restore FAILED " + t);
        } finally {
            bootRestoreDone = true;
        }
    }

    private void restoreVolume(int percent) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int target = Math.round(percent / 100f * max);
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            }
            ContentResolver cr = getContentResolver();
            SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
            String key = sp.getString(KEY_LAST_KEY, "volume_music_hdmi_arc");
            Settings.System.putInt(cr, key, percent);
            DbgLog.d(this, "volume restored to " + percent + "% (key=" + key + ")");
        } catch (Throwable t) {
            DbgLog.d(this, "volume restore FAILED " + t);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "音量提示", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("在其他应用上调音量时显示数值");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        } catch (Throwable ignored) { }

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("CleanMyTV")
                .setContentText("音量提示运行中")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setOngoing(true)
                .setPriority(Notification.PRIORITY_LOW);
        return b.build();
    }
}
