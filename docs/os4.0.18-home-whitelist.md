# OS4.0.18 卡在开机画面：白名单包名变更的排查记录

> 日期：2026-12-06 · 设备：MiTV-MFFU0（`finch`）· 固件：OS4.0.18.0.UFFMATV · Android 14（SDK 34）
>
> 本文记录一次真实故障的完整排查过程：安装 CleanMyTV 并禁用原桌面后，电视重启卡在
> 「让每个人都能享受科技的乐趣」开机画面，无法进入系统。

## 症状

- 安装 CleanMyTV、执行 `set-home-activity` 与 `pm disable-user com.mitv.tvhome` 后，重启电视
- 屏幕停在小米开机画面（「让每个人都能享受科技的乐趣」），长时间不动
- 恢复出厂设置后可正常进入系统，但再次按 README 安装后问题复现
- 卡住期间 ADB 通常也连不上（adbd 尚未就绪），只能靠 Recovery 恢复

## 结论（TL;DR）

**不是启动器崩溃，也不是系统损坏。** 是两件事叠加：

1. **OS4.0.18 把 `third_party_home` 白名单包名从 `com.ts.launcher` 换成了 `com.thunderstone.idun.dev`**。
   用旧包名时 `cmd package set-home-activity` 仍返回 `Success`，但实际被拒绝。
2. **PatchWall（`com.mitv.tvhome`）带有一个 `mAlways=true` 的持久 HOME 偏好**，
   `pm disable-user com.mitv.tvhome` **不会清理它**。包名一旦不对、又禁用了原桌面，
   重启后系统找不到任何可用的 Home，就停在启动画面。

## 排查过程

### 1. 先排除 APK 崩溃

```bash
adb install -r CleanMyTV.apk
adb shell am start -n com.ts.launcher/com.cleanmytv.home.HomeActivity
adb shell logcat -d -b crash      # 无 FATAL
adb shell ps -A | grep ts.launcher   # 进程存活
```

→ 启动器本身能正常启动、零崩溃，问题不在代码。

### 2. 看 HOME 解析结果

```bash
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

| 操作 | 返回值 |
|---|---|
| 基线（PatchWall 启用） | `com.mitv.tvhome/.MainActivityUserMode`（isDefault=true） |
| `set-home-activity` 到 `com.ts.launcher` 后 | **`android/com.android.internal.app.ResolverActivity`（isDefault=false）** |

`Success` 与实际结果不一致，说明系统没有接受新的 Home。

### 3. 找到 `mAlways` 偏好

```bash
adb shell dumpsys package | grep -A6 "Preferred Activities User 0"
```

```
Preferred Activities User 0:
    Non-Data Actions:
        android.intent.action.MAIN:
          com.mitv.tvhome/.MainActivityUserMode
          mMatch=0x100000 mAlways=true
            Selected from:
              com.mitv.tvhome/.MainActivityUserMode
              com.ts.launcher/com.cleanmytv.home.HomeActivity
              com.xiaomi.mitv.settings/.entry.FallbackHome
```

**`mAlways=true` 就是压制 `set-home-activity` 的东西。** 禁用 PatchWall 后这个偏好指向一个不可用组件，
Home 解析失败，系统回退到 `FallbackHome` 或直接卡住。

### 4. 确认白名单包名

`cmd package query-activities` 能把第三方 launcher 列为候选，但那只表示它声明了 HOME，
**不代表白名单通过**。对照 CleanYourTV 的设备记录：

| 固件 | 白名单包名 | 说明 |
|---|---|---|
| OS4.0.11 / OS3.x | `com.ts.launcher` | 早期验证过的身份 |
| **OS4.0.18（MiTV-MFFU0）** | **`com.thunderstone.idun.dev`** | 2026-12 实测通过 |

## 解决方案

### 构建

```powershell
$env:CMTV_KS_PASS = "你的口令"
cd launcher
.\build.ps1 -Manifest AndroidManifest-idun.xml -KsPath debug-idun.jks -OutName CleanMyTV.apk
```

### 安装（顺序是关键）

```bash
# 1. 安装
adb install -r CleanMyTV.apk

# 2. 设为默认 Home（4.0.18 白名单身份）
adb shell cmd package set-home-activity --user 0 com.thunderstone.idun.dev/com.cleanmytv.home.HomeActivity

# 3. 必须验证：只有返回 com.thunderstone.idun.dev 才能继续
adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME

# 4. 确认无误后再禁用原桌面
adb shell pm disable-user com.mitv.tvhome

# 5. 回到桌面
adb shell input keyevent KEYCODE_HOME
```

### 验证（实测通过）

- 禁用 PatchWall 后 `resolve-activity` 返回 `com.thunderstone.idun.dev/com.cleanmytv.home.HomeActivity`
- 用 HOME intent 启动（`am start -a android.intent.action.MAIN -c android.intent.category.HOME`），
  `topResumedActivity` 就是它，`logcat -b crash` 无记录
- **重启后**仍直接进入 CleanMyTV

## 回滚到原桌面

```bash
adb shell pm enable com.mitv.tvhome
adb shell cmd package set-home-activity --user 0 com.mitv.tvhome/.MainActivityUserMode
adb shell input keyevent KEYCODE_HOME
```

> ⚠️ 回滚时不要先卸载第三方 launcher 包，否则 Home 会落到 `FallbackHome`（黑屏）。

## 经验

1. **`set-home-activity` 返回 `Success` ≠ 生效**，永远用 `resolve-activity` 复核。
2. **禁用 PatchWall 之前**，先确认 HOME 已经解析到新桌面；顺序错了就是卡开机画面。
3. **白名单包名随固件变化**，不要假设旧包名一直有效；新固件先小步验证再禁用原桌面。
4. 卡住时 ADB 通常连不上，先准备 Recovery 组合键（小米：拔电 → 按住遥控器「确认 + 返回」→ 插电）。
