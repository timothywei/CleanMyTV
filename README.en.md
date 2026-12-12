# CleanMyTV

**English** | [中文](README.md)

[![Build](https://github.com/timothywei/CleanMyTV/actions/workflows/build.yml/badge.svg)](https://github.com/timothywei/CleanMyTV/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/timothywei/CleanMyTV)](https://github.com/timothywei/CleanMyTV/releases)
[![License](https://img.shields.io/github/license/timothywei/CleanMyTV)](LICENSE)

A minimal Android TV launcher built for the **Xiaomi TV (MiTV-MFFU0 / `finch`, HyperOS TV 4)**, made to replace the ad-laden PatchWall.

Zero third-party dependencies, built entirely from the command line, **40 KB APK**. The goal: **boot straight into a clean home screen with no promoted content.**

> ⚠️ **Read this first**: this approach requires enabling ADB, installing a third-party launcher, and enabling "Home Guard" (accessibility service + notification listener) to take the home screen back.
> **Do not disable the stock launcher `com.mitv.tvhome`** — FallbackHome will refuse a third-party launcher and the TV will hang on the boot logo (the early versions of this project hit exactly that).
> This project is for personal study and technical research; the author is not responsible for any device damage. The commands below were verified on MiTV-MFFU0 / HyperOS TV 4.0.18.

![CleanMyTV home screen](docs/home.jpg)

---

## Download

**Build from source** (see [Build](#build) below) → `launcher/CleanMyTV.apk`.

> ⚠️ The APK in [Releases](https://github.com/timothywei/CleanMyTV/releases) is the **old whitelist version** (only for OS 4.0.11 / 3.x; it hangs on the boot logo on 4.0.18). On OS 4.0.18+ build from source.

[All releases and changelogs](https://github.com/timothywei/CleanMyTV/releases) · installation steps are in [Install](#install) below

> If you are new to ADB, read the whole [Install](#install) section before touching anything — getting the order wrong either fails to install, or installs but still lands in PatchWall.

---

## Why

PatchWall renders three promoted cards at the top of its "My Apps" page (a TV-series ad, an app-download prompt, and a trending list). What the investigation showed:

- Those cards are rendered by `com.mitv.tvhome` **itself**, not by an external ad app
- The data comes from `api.ptmi.gitv.tv/tv/lean/myappsnew/fl/in` on the server side and is **not governed by any local setting**
- Changing preferences, disabling ad packages, blocking DNS, switching to office mode — none of it worked

Conclusion: without replacing the launcher, they stay. So this project exists.

---

## Features

### Home screen

| Feature | Description |
|---|---|
| Clock / date | Live clock plus a localized date in the top-left corner |
| Bing daily wallpaper | Fetched once per day (silently retried on failure), with a 62% dark scrim |
| Bottom-anchored grid | The icon grid hugs the bottom edge, leaving the wallpaper visible above |
| Translucent cards | 20% white, letting the wallpaper texture through; solid blue when focused |
| Uniform icon treatment | Full-bleed icons are rounded and cropped; others get a shared plate and are centered |
| Smart initial focus | On cold start the focus lands on the **most frequently launched** app |
| Focus memory | Returning from an app restores the previous selection |

### Reordering (move mode)

```
Long-press OK / press MENU  →  enter move mode (white frame + ◀▶ arrows)
D-pad                      →  swap with the adjacent card
OK / BACK                  →  save and exit
```

The order is stored in SharedPreferences and survives reboots; newly installed apps are appended to the end.

![Move mode](docs/reorder.jpg)

### All apps

- 6-column grid listing every launchable app
- **System apps: hide/show** — system components are hidden by default
- **Dangerous apps: hide/show** — engineering components hidden by default (factory menu, TIF Test, VPN dialog, System UI, …)
- **Clear home icons** — wipe the home grid in one action
- **Edit: off/on** — in edit mode, OK toggles the selected app in or out of the home grid
- Live counter showing "N icons on the home screen"

![All apps](docs/all-apps.jpg)

### Volume HUD

- Pressing volume shows `Volume 22 / 100 (22%)` plus a progress bar centered at the top, auto-hidden after 2.5 s
- Implemented with a **foreground service + overlay window**, so it **works on top of any app**
- The number follows the current output device (speaker / HDMI / ARC)

![Volume HUD](docs/volume-hud.jpg)

### Other

- Left-push page transition animation (300 ms, with parallax)
- Custom vector app icon (blue plate, TV, green check mark)
- Wallpaper / network / decoding paths are wrapped in `catch (Throwable)`; any failure degrades silently and never takes the launcher down

---

## Technical notes

### 1. Command-line-only build

No Gradle, no Android Studio — only the tools shipped with the SDK:

```
aapt2 compile → aapt2 link → javac → d8 → aapt add → zipalign → apksigner
```

### 2. Zero dependencies

Everything is based on the Android Framework API. No AndroidX, no Kotlin, no third-party libraries.

---

## Build

Requirements: **JDK 17**, the **Android SDK** (any installed `build-tools` and `platforms` — the script picks the newest) and the `ANDROID_HOME` environment variable.

The keystore password is passed via an environment variable rather than hard-coded:

```powershell
# 1. Set the keystore password (pick your own, and remember it)
$env:CMTV_KS_PASS = "your-keystore-password"

# 2. Build
cd launcher
.\build.ps1 -Manifest AndroidManifest.xml -OutName CleanMyTV.apk
```

Output: `launcher/CleanMyTV.apk`

If `launcher/debug.jks` does not exist yet, the script generates a fresh keystore using that password.

> 🔑 **The signing key is your app's identity.** `debug.jks` is auto-generated on first build from `CMTV_KS_PASS` (supply your own keystore and keep it in a private repo to pin it). If the password is lost or the key is replaced, newly built APKs **cannot be installed over** an existing installation — you must uninstall first.
> Uninstalling wipes SharedPreferences: **your home-screen icon order and hidden list are gone**, and you have to redo `set-home-activity`.
> Keep a second copy in a NAS or password manager (a key that only exists on the build machine is not a backup), and never commit it to a public repo.

---

## Install

> Plain package `com.cleanmytv.home` + Home Guard. **Do not disable `com.mitv.tvhome`** — Guard switches the home screen back when the stock launcher tries to take over; disabling it hangs the boot logo instead.

```bash
# 1. Connect (enable ADB debugging on the TV first: Settings → Account & Security → ADB debugging)
adb connect <TV-IP>:5555

# 2. Install
adb install -r CleanMyTV.apk

# 3. Set as the default Home app (optional; Guard switches it back anyway, this just makes it stick)
adb shell cmd package set-home-activity --user 0 com.cleanmytv.home/com.cleanmytv.home.HomeActivity

# 4. Enable Home Guard (accessibility + notification listener + adb self-heal)
#    Commands are in the "Home Guard" section above
```


### Overlay permission (for the global volume HUD)

```bash
adb shell appops set com.cleanmytv.home SYSTEM_ALERT_WINDOW allow
```

Without it, the HUD falls back to "home screen only" and does not crash.

### Transition animation (optional)

Some TVs ship with activity transitions disabled:

```bash
adb shell settings put global transition_animation_scale 1.0
```

---

## Keep the launcher (Home Guard, OS4.0.18+)

OS4.0.18's PatchWall carries a persistent `mAlways=true` HOME preference that overrides both `set-home-activity` and the HOME role: even after `set-home-activity` returns Success, HOME presses and boot still bring tvhome to the foreground. **Do not disable tvhome to work around this** — with tvhome disabled, FallbackHome refuses to admit a third-party launcher and the TV hangs on the boot screen instead.

Home Guard reclaims the launcher through two system channels:

| Channel | What it does |
|---|---|
| Accessibility (`HomeGuardService`) | If tvhome reaches the foreground, switches back within 0.1–0.2 s; after boot, writes `adb_enabled=1` at +3/6/10 s (the system settings app rewrites it to 0 immediately), restoring ADB automatically |
| Notification listener (`RevivalListener`) | After standby wake, the system force-stops third-party apps and removes accessibility bindings; when the listener rebinds, it writes the accessibility service back, reviving the guard |

Enable once (after installing the APK and setting it as Home):

> This launcher uses the plain package name `com.cleanmytv.home` (`AndroidManifest.xml`) and does **not** depend on the whitelist — when the system home takes the foreground, the guard switches back.

```bash
# 1. Grant overlay (needed to start an activity from the background)
adb shell appops set com.cleanmytv.home SYSTEM_ALERT_WINDOW allow
# 2. Grant write-settings (for the ADB self-restore)
adb shell pm grant com.cleanmytv.home android.permission.WRITE_SECURE_SETTINGS
# 3. Enable the accessibility guard
adb shell settings put secure enabled_accessibility_services 'com.cleanmytv.home/com.cleanmytv.home.HomeGuardService'
adb shell settings put secure accessibility_enabled 1
# 4. Allow the notification listener (settings put alone is not enough — use cmd notification)
adb shell cmd notification allow_listener com.cleanmytv.home/com.cleanmytv.home.RevivalListener
```

Verify: `dumpsys accessibility | grep 'Bound services'` should list "CleanMyTV 桌面守护"; `dumpsys notification | grep 'All notification listeners'` should be 1.

Measured on MiTV-MFFU0 / OS4.0.18 (four scenarios, 2026-12-12): after power-off→on, standby wake, and hard power-cut restart, the system home flashes 5–7 s then auto-switches back; HOME press → 0.1–0.2 s. ADB and networking recover automatically the whole time, no manual re-enabling needed.

---

## Disable system upgrades (optional)

Xiaomi TV upgrades are handled by `com.xiaomi.mitv.upgrade` (check → download → trigger install); `update_engine` only performs the A/B switch after a package arrives. Disabling the upgrade package cuts the whole chain:

```bash
# Disable (reversible)
adb shell pm disable-user --user 0 com.xiaomi.mitv.upgrade

# Re-enable
adb shell pm enable com.xiaomi.mitv.upgrade
```

After disabling, the All Apps page shows a small "系统升级已禁用" badge (CleanMyTV reads the package state automatically).

> Note: disabling upgrades does not otherwise affect the TV, but it does **not** block installing an already-downloaded package manually (if Settings → System upgrade still opens an install screen); to block that too, also cut network access to the OTA domains.

---

## Usage

| Action | How |
|---|---|
| Open an app | D-pad to select → OK |
| Go to "All apps" | D-pad up to the top button → OK |
| Reorder icons | Long-press OK (or MENU) → D-pad to move → OK/BACK to save |
| Volume | Remote volume keys (the value is visible on any screen) |

---

## Known limitations

| Item | Notes |
|---|---|
| **ADB is turned off on reboot** | A Xiaomi TV behavior; Guard writes `adb_enabled` back after boot (requires one successful connection and `WRITE_SECURE_SETTINGS`), so you normally do not have to re-enable it |
| **CEC volume is not wired up** | With an external JBL Cinema 715 over ARC, the TV volume affects the soundbar, but the soundbar's own volume cannot be read or synchronized; third-party apps have no `HDMI_CEC` permission |
| **Overlay permission** | Must be granted manually, and again after a factory reset. **Without it the volume HUD only appears on the home screen**, not over other apps (it does not crash) |
| **Signing key** | `debug.jks` must be kept. Losing a password means no over-install — uninstall + reinstall is the only way, and that wipes SharedPreferences (home-screen order and hidden list). Back keys up off-machine; a single copy on the build box is not a backup |
| **A self-built APK ≠ the official APK** | An APK you build after forking is signed with your own key and **cannot be installed over** the official Releases APK; switching requires uninstalling first (which invalidates the Home setting, so the install steps must be repeated) |

---

## Rolling back to the stock launcher

```bash
adb shell pm enable com.mitv.tvhome
adb shell cmd package set-home-activity --user 0 com.mitv.tvhome/.MainActivityUserMode
adb shell input keyevent KEYCODE_HOME
```

---

## Disclaimer

This is a personal tool, provided "as is", without warranty of any kind, express or implied.

- Changing the default Home app and disabling system apps goes beyond supported configuration and **may leave the TV unable to reach a home screen**. Make sure you can recover over ADB (`pm enable com.mitv.tvhome` plus re-setting the Home app) before you begin.
- Verified on **MiTV-MFFU0 / HyperOS TV 4.0.18** in all four scenarios (cold boot, standby wake, power-cut reboot, HOME re-take); behavior on other models and OS versions is untested.
- The author accepts no liability for device failure, data loss, or voided warranty resulting from use of this project.

---

## Credits

The approach and device notes draw on the public documentation of [CleanYourTV](https://github.com/Gathin23/cleanyourtv) (the Xiaomi whitelist mechanism, the `com.ts.launcher` backdoor, input switching, and more).

---

## License

[MIT](LICENSE) © 2026 timothywei

You are free to use, modify, and distribute this project, including commercially, as long as the copyright notice and license text are retained.
