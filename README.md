# CleanMyTV

**中文** | [English](README.en.md)

[![Build](https://github.com/timothywei/CleanMyTV/actions/workflows/build.yml/badge.svg)](https://github.com/timothywei/CleanMyTV/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/timothywei/CleanMyTV)](https://github.com/timothywei/CleanMyTV/releases)
[![License](https://img.shields.io/github/license/timothywei/CleanMyTV)](LICENSE)

一个为**小米电视**（MiTV-MFFU0 / finch，HyperOS TV 4）自研的极简桌面，用来替换广告缠身的 PatchWall。

纯命令行构建、零第三方依赖、APK 仅 40 KB。核心目标是：**开机即桌面，首页干净，没有推荐卡片。**

> ⚠️ **风险提示**：本方案需要开启 ADB、安装第三方桌面，并用「桌面守护」（无障碍 + 通知监听）把桌面抢回。
> **不要禁用系统桌面 `com.mitv.tvhome`**——禁用后开机 FallbackHome 不认第三方桌面，反而卡在开机画面（本项目早期踩过这个坑）。
> 本项目仅供个人学习与技术研究，作者不对任何设备故障负责。文中命令已在本机（MiTV-MFFU0 / HyperOS TV 4.0.18）实测，不保证在你的机型上同样有效。

![CleanMyTV 首页](docs/home.jpg)

---

## 下载

**Guard 版（推荐，OS4.0.18+）**：从源码构建（见下方[「构建」](#构建)），产物 `launcher/CleanMyTV.apk`。

[Release 里的 CleanMyTV.apk](https://github.com/timothywei/CleanMyTV/releases/latest) 是旧白名单版（OS4.0.11 / OS3.x 旧固件用，4.0.18 上会卡开机画面，不要用）。

[查看所有版本与更新说明](https://github.com/timothywei/CleanMyTV/releases) · 安装步骤见下方[「安装」](#安装)

> 不熟悉 ADB 的话，请把上面的「安装」一节完整读完再动手——顺序错会装不上，或者装上却仍进 PatchWall。

---

## 为什么做

小米电视的 PatchWall 桌面在「我的应用」页顶部固定渲染三个推广卡片（剧集广告、应用下载引导、热播榜）。实测排查下来：

- 这三个卡片由 `com.mitv.tvhome` **自己**渲染，不是外部广告 App
- 数据来自服务端 `api.ptmi.gitv.tv/tv/lean/myappsnew/fl/in`，**不受任何本地开关控制**
- 改设置项、禁广告包、断 DNS、切办公模式——全部无效

结论：不换桌面就去不掉。于是有了这个项目。

---

## 功能

### 首页

| 功能 | 说明 |
|---|---|
| 时间/日期 | 左上角实时时钟 + 中文日期 |
| Bing 每日壁纸 | 每天自动拉取一次（失败静默重试），带 62% 暗色遮罩 |
| 贴底图标网格 | 网格整体贴屏幕底部，中部大面积留白展示壁纸 |
| 半透明卡片 | 20% 白，透出壁纸纹理；聚焦时实色蓝高亮 |
| 图标统一化 | 满版图标圆角裁切，非满版图标套统一底板居中 |
| 智能初始焦点 | 冷启动落在**点击次数最多**的应用上 |
| 焦点记忆 | 从应用返回时保持上次选中位置 |

### 排序（移动模式）

```
长按确定键 / 按菜单键  →  进入移动模式（白框 + ◀▶ 箭头）
方向键                →  与相邻卡片交换位置
确定键 / 返回键        →  保存并退出
```

顺序存于 SharedPreferences，重启保留；新装应用追加到末尾。

![排序模式](docs/reorder.jpg)

### 所有应用

- 6 列网格，显示全部可启动应用
- **系统应用：隐藏/显示** —— 默认隐藏系统组件
- **危险应用：隐藏/显示** —— 默认隐藏工程组件（工厂菜单、TIF Test、VPN 对话框、系统 UI 等）
- **清空首页图标** —— 一键清空首页
- **编辑：关/开** —— 编辑模式下确定键 = 加入/移出首页
- 实时显示「首页已显示 N 个图标」

![所有应用](docs/all-apps.jpg)

### 音量 HUD

- 调音量时顶部居中弹出 `音量 22 / 100 (22%)` + 进度条，2.5 秒自动隐藏
- 通过**前台服务 + 悬浮窗**实现，**在任意应用界面上都能显示**
- 数字跟随当前输出设备（扬声器 / HDMI / ARC）

![音量 HUD](docs/volume-hud.jpg)

### 其他

- 页面切换左推转场动画（300ms，带视差）
- 自定义矢量应用图标（蓝底 + 电视 + 绿色对勾）
- 壁纸/网络/解码全链路 `catch (Throwable)`，任何失败都静默降级，不影响桌面

---

## 技术要点

### 1.（已弃用）旧白名单方案：改 applicationId 绕过小米白名单

> ⚠️ **此方案已弃用**（2026-12 起改用上文「桌面守护 Home Guard」）。旧方案依赖改 applicationId 成白名单包名 + 禁用 `com.mitv.tvhome`——但实测**禁用 tvhome 后冷启动会卡在开机画面**（FallbackHome 不认第三方桌面），"重启后保持"是假象。以下仅作历史参考。

直接 `cmd package set-home-activity` 指向普通包名会**返回 Success 但无效**——小米框架的 `MitvSettings.isThirdpartyHomeAllowed` 会拦截非白名单的 Home。

解法：把 APK 的 **applicationId 改成小米白名单里的包名**，Java 包名仍保持 `com.cleanmytv.home`。**不同固件的白名单包名不同**：

| 固件 | 白名单包名 | 说明 |
|---|---|---|
| OS4.0.11 / OS3.x | `com.ts.launcher` | 早期验证过的身份 |
| **OS4.0.18（MiTV-MFFU0）** | **`com.thunderstone.idun.dev`** | 2026-12 实测通过；`com.ts.launcher` 在此固件上已失效 |

```
applicationId : com.thunderstone.idun.dev      ← 4.0.18 白名单身份
Java 包名      : com.cleanmytv.home             ← 代码组织
组件           : com.thunderstone.idun.dev/com.cleanmytv.home.HomeActivity
```

**⚠️ `set-home-activity` 返回 Success ≠ 生效。** 小米给 PatchWall 注册了 `mAlways=true` 的持久偏好，它会压过 `set-home-activity`。正确顺序：装好白名单版 → 用 HOME intent 确认能起来 → 再 `pm disable-user com.mitv.tvhome` → 重启验证。**包名不对就先禁用 PatchWall，重启会卡在开机画面**（Home 无可用窗口，界面停在「让每个人都能享受科技的乐趣」）。

配合 `pm disable-user com.mitv.tvhome`，HOME 即可解析到本桌面，且**重启后保持**（OS4.0.18 / MiTV-MFFU0 实测通过，2026-12）。

完整的排查记录（症状、诊断命令、`mAlways` 偏好、验证过程）：[docs/os4.0.18-home-whitelist.md](docs/os4.0.18-home-whitelist.md)。

### 2. 纯命令行构建

不依赖 Gradle / Android Studio，只用 SDK 自带工具：

```
aapt2 compile → aapt2 link → javac → d8 → aapt add → zipalign → apksigner
```

### 3. 零点依赖

全部基于 Android Framework API，没有 AndroidX / Kotlin / 任何第三方库。

---

## 构建

需要：**JDK 17**、**Android SDK**（已安装任意版本的 `build-tools` 与 `platforms`，脚本会自动选取最新版），并设置环境变量 `ANDROID_HOME`。

签名口令通过环境变量传入，不写在脚本里：

```powershell
# 1. 设置签名口令（自己定一个，务必记住）
$env:CMTV_KS_PASS = "你的密钥库口令"

# 2. 构建
cd launcher

# 正式版（Guard 版，推荐）：普通包名 + 桌面守护
.\build.ps1 -Manifest AndroidManifest.xml -OutName CleanMyTV.apk

# 旧方案：白名单版（OS4.0.11 / OS3.x 固件，无 Guard；4.0.18 上用会卡开机画面）
# .\build.ps1 -Manifest AndroidManifest-idun.xml -KsPath debug-idun.jks -OutName CleanMyTV.apk

# 也可以不改清单，直接用 -AppId 覆盖包名（生成临时清单，不修改仓库文件）：
# .\build.ps1 -Manifest AndroidManifest.xml -AppId com.ts.launcher -OutName CleanMyTV-lite.apk
```

产物：`launcher/CleanMyTV.apk`

首次构建时若 `launcher/debug.jks` 不存在，脚本会用该口令自动生成一个新的密钥库。

> 🔑 **签名密钥是唯一身份**：Guard 版用 `debug.jks`（首次构建按 `CMTV_KS_PASS` 自动生成；想固定就自备 keystore 并提交到私有仓库），白名单版用 `debug-idun.jks`。口令丢失或更换后，新构建的 APK **无法覆盖安装**已装版本，只能先卸载——
> 而卸载会清掉 SharedPreferences：**首页图标排序、隐藏列表全部丢失，Home 设置也要重新走一遍 `set-home-activity`**。
> 请把密钥另存一份到 NAS 或密码库（只留在构建机上不算备份），且绝不要提交到公开仓库。

---

## 安装

> **Guard 版（推荐，OS4.0.18+）**：普通包名 `com.cleanmytv.home` + 桌面守护。**不要禁用 `com.mitv.tvhome`**——Guard 负责在系统桌面抢回时切回，禁用反而卡在开机画面。

```bash
# 1. 连接（电视需先开启 ADB 调试：设置 → 账号与安全 → ADB 调试）
adb connect <电视IP>:5555

# 2. 安装
adb install -r CleanMyTV.apk

# 3. 设为默认 Home（可选；Guard 会自动切回，设了更稳）
adb shell cmd package set-home-activity --user 0 com.cleanmytv.home/com.cleanmytv.home.HomeActivity

# 4. 启用桌面守护（无障碍 + 通知监听 + adb 自恢复）
#    命令见上方「防止桌面被系统抢回（Home Guard）」一节
```

> **旧固件（OS4.0.11 / OS3.x）**：用白名单包名版（`AndroidManifest-idun.xml`，包名 `com.thunderstone.idun.dev` 或 `com.ts.launcher`），按旧流程 `set-home-activity` + `pm disable-user com.mitv.tvhome`。注意 4.0.18 上禁用 tvhome 会卡开机画面，不要照搬。

### 悬浮窗权限（音量 HUD 全局显示）

```bash
adb shell appops set com.cleanmytv.home SYSTEM_ALERT_WINDOW allow
```

未授权时会自动回退为「只在桌面显示」，不会崩溃。

### 转场动画（可选）

部分电视出厂关闭了 Activity 转场：

```bash
adb shell settings put global transition_animation_scale 1.0
```

---

## 防止桌面被系统抢回（Home Guard，OS4.0.18+）

OS4.0.18 的 PatchWall 带一个持久的 `mAlways=true` HOME 偏好，会压制 `set-home-activity` 和 HOME role：即使 `set-home-activity` 返回 Success，HOME 键和开机仍会把 tvhome 带到前台。**不要为此禁用 tvhome**——禁用后开机 FallbackHome 不认第三方桌面，反而停在开机画面。

Home Guard 用两条系统通道把桌面抢回来：

| 通道 | 作用 |
|---|---|
| 无障碍服务（`HomeGuardService`） | 监测到 tvhome 到前台后 0.1–0.2 秒内切回本桌面；开机后延迟 3/6/10 秒把 `adb_enabled` 写回 1（系统设置会秒写 0），实现 adb 自恢复 |
| 通知监听（`RevivalListener`） | 待机唤醒后系统会强停第三方 App、移除无障碍绑定；通知监听重绑时把无障碍服务重新写回，守护复活 |

启用（装好 APK、设为 Home 之后执行一次）：

> Guard 版用普通包名 `com.cleanmytv.home`（`AndroidManifest.xml`），**不依赖白名单**——HOME 键/开机被系统桌面抢回时由守护切回。

```bash
# 1. 授悬浮窗（后台拉起 Activity 需要）
adb shell appops set com.cleanmytv.home SYSTEM_ALERT_WINDOW allow
# 2. 授写系统设置权限（adb 自恢复用）
adb shell pm grant com.cleanmytv.home android.permission.WRITE_SECURE_SETTINGS
# 3. 启用无障碍守护
adb shell settings put secure enabled_accessibility_services 'com.cleanmytv.home/com.cleanmytv.home.HomeGuardService'
adb shell settings put secure accessibility_enabled 1
# 4. 授权通知监听（注意：settings put 不够，必须用 cmd notification）
adb shell cmd notification allow_listener com.cleanmytv.home/com.cleanmytv.home.RevivalListener
```

验证：`dumpsys accessibility | grep 'Bound services'` 应显示「CleanMyTV 桌面守护」；`dumpsys notification | grep 'All notification listeners'` 应为 1。

实测结果（MiTV-MFFU0 / OS4.0.18，2026-12-12 四场景全过）：关机再开机、待机唤醒、断电重启后系统桌面闪现 5–7 秒即自动切回本桌面，按 HOME 0.1–0.2 秒切回；全程 adb 与网络自动恢复，无需手动开调试。

---

## 禁用系统升级（可选）

小米电视的系统升级由 `com.xiaomi.mitv.upgrade` 负责（检测 → 下载 → 触发安装），`update_engine` 只在收到安装包后执行 A/B 切换。禁用升级包即可断掉整条链：

```bash
# 禁用（可回滚）
adb shell pm disable-user --user 0 com.xiaomi.mitv.upgrade

# 恢复
adb shell pm enable com.xiaomi.mitv.upgrade
```

禁用后「所有应用」页顶部会显示「系统升级已禁用」小标识（CleanMyTV 读取包状态自动显示）。

> 注意：禁用升级不影响系统正常使用，但**不会**阻止已经下载好的升级包被手动触发安装（设置 → 系统升级里如果仍能打开安装界面）；如需彻底阻断，可同时断掉 OTA 域名的网络访问。

---

## 使用

| 场景 | 操作 |
|---|---|
| 打开应用 | 方向键选中 → 确定键 |
| 进「所有应用」 | 方向键向上到顶部按钮 → 确定 |
| 排序图标 | 长按确定键（或按菜单键）→ 方向键移动 → 确定/返回保存 |
| 音量 | 遥控器音量键（任何界面都能看到数值） |

---

## 文件结构

```
.
├── README.md / README.en.md        中文 / English
├── LICENSE                          MIT
├── .gitignore / .gitattributes
├── .github/                         Issue 模板、PR 模板、CI
├── docs/
│   ├── home.jpg                     首页
│   ├── all-apps.jpg                 所有应用
│   ├── reorder.jpg                  排序模式
│   └── volume-hud.jpg               音量 HUD
└── launcher/
    ├── build.ps1                    构建脚本（自动探测 build-tools）
    ├── AndroidManifest.xml          普通包名版
    ├── AndroidManifest-ts.xml       白名单版（com.ts.launcher，OS4.0.11/3.x）
    ├── AndroidManifest-idun.xml     白名单版（com.thunderstone.idun.dev，OS4.0.18+）
    ├── res/
    │   ├── anim/                    转场动画（4 个）
    │   └── drawable/ic_launcher.xml 矢量应用图标
    ├── src/com/cleanmytv/home/
    │   ├── HomeActivity.java        首页（时钟/壁纸/网格/移动模式）
    │   ├── AllAppsActivity.java     所有应用（过滤/编辑/清空）
    │   ├── IconFactory.java         图标统一化（带缓存）
    │   ├── Wallpaper.java           Bing 壁纸加载（带 Bitmap 缓存）
    │   ├── BingWallpaper.java       每日壁纸下载（每天限一次）
    │   ├── VolumeHud.java           音量浮层（悬浮窗 / Activity 双模式）
    │   ├── VolumeService.java       前台服务（保活音量监听）
    │   ├── BootReceiver.java        开机自启（拉起音量服务）
    │   └── DbgLog.java              调试日志
    │
    ├── debug.jks                    签名密钥（4.0.11/3.x 白名单版）★ 本地生成，不入库
    ├── debug-idun.jks               签名密钥（4.0.18 白名单版）★ 本地生成，不入库
    ├── build/                       构建中间产物，不入库
    └── CleanMyTV.apk                成品，不入库（请从 Releases 下载）
```

约 2100 行 Java，APK 44.8 KB。

---

## 已知限制

| 项 | 说明 |
|---|---|
| **ADB 每次重启都关闭** | 小米电视的行为，重连前需在电视上重新打开 |
| **CEC 音量未打通** | 外接 JBL Cinema 715（ARC）时，电视音量对音响有效，但无法读取/同步音响自身音量；第三方 App 无 `HDMI_CEC` 权限 |
| **悬浮窗权限** | 需要手动授权，恢复出厂后需重设。**未授权时音量 HUD 只在桌面内显示**，在其他应用界面上看不到（但功能不会崩） |
| **签名密钥** | `debug-idun.jks`（4.0.18）/ `debug.jks`（4.0.11、3.x）都必须保留。口令丢失 = 无法覆盖安装，只能卸载重装；**卸载会清掉 SharedPreferences，首页图标排序与隐藏列表随之丢失**。密钥请另外备份到 NAS 或密码库，只留在构建机上不算备份 |
| **自行构建 ≠ 官方 APK** | 你 fork 后构建的 APK 用你自己的密钥签名，与 Releases 里的官方 APK 签名不同，**无法互相覆盖安装**，切换时需先卸载（Home 设置随之失效，需重跑一遍安装步骤） |
| **旧白名单方案已弃用** | 现在用 Guard 版普通包名 `com.cleanmytv.home`，不依赖白名单；**不要禁用 `com.mitv.tvhome`**（禁用会卡开机画面）。旧白名单包名表见上方「已弃用」章节，仅存档（4.0.18 白名单 `com.thunderstone.idun.dev`，4.0.11/3.x 白名单 `com.ts.launcher`） |

---

## 回滚到原桌面

```bash
adb shell pm enable com.mitv.tvhome
adb shell cmd package set-home-activity --user 0 com.mitv.tvhome/.MainActivityUserMode
adb shell input keyevent KEYCODE_HOME
```

---

## 免责声明

本项目为个人自用工具，按「现状」提供，不附带任何明示或暗示的担保。

- 修改默认 Home、禁用系统应用属于越界操作，**可能导致电视无法正常进入桌面**，请确保你能通过 ADB 恢复（`pm enable com.mitv.tvhome` + 重设 Home）后再操作。
- 项目仅在 **MiTV-MFFU0 / HyperOS TV 4.0.11** 上验证，其他机型/系统版本的行为未经测试。
- 因使用本项目导致的设备故障、数据丢失或保修失效，作者不承担责任。

---

## 参考

项目思路与机型资料参考了 [CleanYourTV](https://github.com/Gathin23/cleanyourtv) 的公开文档（小米白名单机制、`com.ts.launcher` 后门、输入源切换等）。

---

## 许可证

[MIT](LICENSE) © 2026 timothywei

你可以自由使用、修改、分发本项目，包括商业用途，只需保留版权声明与许可证文本。
