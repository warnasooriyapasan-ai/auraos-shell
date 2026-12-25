# AuraOS — Ultra-Lightweight Material You Dark Shell for Legacy Android

**AuraOS** (`com.aura.shell`) is a **~49 KB** native Android OS shell built from scratch in pure Java + Android Views to transform older, low-RAM Android 6.0+ devices (tested on a **Samsung Galaxy J1 Mini Prime `SM-J106H`**, Android 6.0.1, Spreadtrum `sc8830`, 1 GB RAM, 480×800 display) into a fast, modern **Pure OLED Black / Material You Dark** music player and minimalist phone—**without root, custom ROMs, or heavy frameworks**.

---

## Screenshots

| Home & Music Deck | Global Dark Control Center | Built-In Dark Dialer |
| :---: | :---: | :---: |
| ![AuraOS Home](docs/home.png) | ![AuraOS Control Center](docs/control-center.png) | ![AuraOS Dialer](docs/dialer.png) |

---

## What's New in `v1.1.0`

* **Fixed Stock Shade Conflict:** Upgraded the top trigger handle and Control Center overlay to `TYPE_SYSTEM_ERROR` (above `TYPE_STATUS_BAR` on Android 6.0.1) + automatic `StatusBarManager.collapsePanels()` / `ACTION_CLOSE_SYSTEM_DIALOGS`, preventing Samsung's stock Quick Settings panel from opening alongside AuraOS.
* **Right-Edge One-Handed Handle:** Subtle translucent accent bar on the right screen edge (toggleable via **Edge: On/Off** in Control Center) — swipe left or tap from any app to open Control Center without touching the top edge at all.
* **Live App Install/Uninstall Sync:** Registered dynamic `PACKAGE_ADDED` / `PACKAGE_REMOVED` / `PACKAGE_CHANGED` / `PACKAGE_REPLACED` receivers + `onResume` refresh + automatic pin pruning, so uninstalled apps vanish immediately from both Home Quick Launch and the Apps drawer.
* **Customizable Quick Launch & Long-Press Menu:** Long-press any app (on Home or Apps) to **Pin / Unpin to Home**, open **App Info**, or **Uninstall** directly.
* **5 Live Material You Accent Themes:** Tap the theme chip in Control Center to switch live between **Lavender**, **Mint**, **Ocean**, **Rose**, and **Amber** (synced across Home, Control Center, and Edge Handle).
* **Built-In Sleep Timer:** Cycle `Off → 15m → 30m → 45m → 60m` in Control Center to automatically pause music playback when the countdown finishes (live countdown badge also shown on Home).
* **Material Ripples, Animations & System Info:** Native `RippleDrawable` touch feedback across all tiles, cards, and dialer keys, smooth Control Center slide-in animation, and a live **RAM + Storage free** footer strip.

---

## Why We Built This

Many older budget phones (especially Spreadtrum-based Samsung devices like the Galaxy J1 Mini Prime `SM-J106H`) have:
* **No LineageOS or custom ROM support** due to closed-source vendor HALs.
* **No native Dark Mode or Theme Engine** on Android 6.0.1 TouchWiz.
* **Severe RAM pressure (1 GB RAM)** caused by Google Play Services and TouchWiz bloatware.
* **Worn-out physical buttons** (e.g., broken volume rockers).

Instead of attempting an unstable custom ROM port, AuraOS replaces the entire day-to-day user experience with a single zero-dependency native APK:
* **APK Size:** ~49 KB
* **Memory Footprint:** ~23 MB total PSS (~14.6 MB private dirty)
* **Dependencies:** None (no Flutter, no Jetpack Compose, no AndroidX, no Google Play Services)
* **Icons:** 100% custom `Canvas`-drawn vector icons (`Icons.java`) for razor-sharp rendering on legacy Android fonts

---

## Features

### 1. Full-Screen Material You Dark Home Screen (`MainActivity`)
* **Immersive Fullscreen:** Hides legacy Android 6 status bars and displays a sleek custom top bar (time, Wi-Fi/Bluetooth status, and charging/battery pill).
* **Live Now-Playing Music Deck:** Connects to Android's `MediaSessionManager` via `ShellNotificationService` to display live rounded album art, track title, artist, active player badge, Sleep Timer badge, and **Previous / Play-Pause / Next** controls (works with YMusic, NewPipe, PipePipe, Harmony Music, and any standard media player).
* **Inline Media Volume Bar:** Built-in mint-accent slider + `−` / `+` buttons right on the Home screen—ideal for devices with broken physical volume keys.
* **Customizable Quick Launch Grid:** Automatically adapts to installed apps and supports pinning/unpinning any app via long-press.

### 2. Global Dark Control Center Overlay (`ControlCenterService`)
* **Accessible from *any* app:** Swipe down from the **top-center pill** OR swipe left from the **right-edge accent bar** anywhere on the phone to pull open the Pure OLED Black Material You shade without triggering the stock OS shade.
* **Quick Chips:** Live **Accent Theme** switcher (`Lavender` / `Mint` / `Ocean` / `Rose` / `Amber`), **Rotate** (`Auto` / `Lock`), and **Edge Handle** (`On` / `Off`).
* **6 Custom Vector Pill Toggles:**
  * **Wi-Fi** — Tap to toggle on/off; **long-press** to open Wi-Fi networks.
  * **Bluetooth** — Tap to toggle on/off; **long-press** to open Bluetooth settings.
  * **Torch** — Toggles LED flashlight (`CameraManager.setTorchMode` with legacy `Camera` fallback).
  * **Sound** — Cycles `Ring` → `Vibrate` → `Silent`.
  * **Sleep** — Sleep Timer (`Off → 15m → 30m → 45m → 60m`) that automatically pauses music.
  * **Settings** — Opens system Settings.
* **Global Media Volume & Brightness Sliders:** Adjust music volume and screen brightness from inside any app.
* **Mini Now-Playing Bar, Live Dark Notification Cards & RAM/Storage Footer:** Control playback, view/dismiss notifications, and monitor free RAM & storage at a glance.

### 3. Searchable App Drawer & Built-In Dark Phone Dialer
* **Apps Tab:** Clean, dark, searchable list of all installed launchable apps with `PINNED` badges and long-press actions (`Pin/Unpin`, `App Info`, `Uninstall`). Automatically updates on install/uninstall.
* **Phone Tab:** Pure OLED Black Material You numeric keypad (`1–9`, `*`, `0/+`, `#`) with Material ripple keys, backspace, Contacts shortcut, and one-tap **Call** button.

---

## Installation & Setup (No Root Required)

### 1. Download & Install the APK
Download `AuraOS-v1.1.0.apk` from the **[Releases](../../releases)** page, connect your phone with **USB Debugging** enabled, and install via ADB:

```bash
adb install -r -g AuraOS-v1.1.0.apk
```

### 2. Grant Special Permissions via ADB
Run the following commands to enable the Global Dark Control Center overlay, brightness/rotation controls, live media/notifications, and Doze exemption automatically:

```bash
# Allow Global Control Center overlay & Brightness/Rotation control
adb shell appops set com.aura.shell SYSTEM_ALERT_WINDOW allow
adb shell appops set com.aura.shell WRITE_SETTINGS allow

# Enable Notification Listener (powers Now-Playing Deck & Dark Notifications)
adb shell settings put secure enabled_notification_listeners "com.aura.shell/com.aura.shell.ShellNotificationService"

# Prevent Android Doze from killing the Control Center service
adb shell dumpsys deviceidle whitelist +com.aura.shell

# Launch AuraOS
adb shell am start -n com.aura.shell/.MainActivity
```

### 3. Set as Default Home Screen
Press your device's **Home** button and choose **AuraOS → Always**.

---

## Optional: Dedicated Music Player Optimizations (ADB, No Root)

If you are repurposing an old Android 6.0 phone into a dedicated Wi-Fi music player:

```bash
# Keep Wi-Fi awake while screen is off (prevents streaming dropouts)
adb shell settings put global wifi_sleep_policy 2

# Speed up UI by disabling window animations
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# Disable lock/touch sounds
adb shell settings put system lockscreen_sounds_enabled 0
adb shell settings put system sound_effects_enabled 0

# Optional: Remove lock screen via Settings -> Lock screen -> Screen lock type -> None
```

*(You can also safely debloat unused preinstalled Google/OEM packages per-user using `adb shell pm uninstall --user 0 <package>`, which is reversible via a factory reset.)*

---

## How to Use

| Action | Gesture / Control |
| :--- | :--- |
| **Open Dark Control Center (anywhere)** | Swipe down from the **top-center pill**, or swipe left on the **right-edge accent bar** |
| **Close Control Center** | Press **Back**, tap **`✕`**, or tap the bottom handle |
| **Switch Accent Color** | Tap the **● Theme** chip at the top of Control Center (`Lavender / Mint / Ocean / Rose / Amber`) |
| **Set Music Sleep Timer** | Tap the **Sleep** tile in Control Center (`15m / 30m / 45m / 60m / Off`) |
| **Pin / Uninstall Any App** | **Long-press** any app tile on Home or row in Apps |
| **Change Volume (broken volume keys)** | Use the mint slider / `−` `+` on **Home** or inside the **Control Center** |
| **Open Wi-Fi / Bluetooth network list** | **Long-press** the Wi-Fi or Bluetooth tile in Control Center |
| **Switch between Home / Apps / Phone** | Tap the floating **bottom navigation pill** |
| **Open active music player** | Tap the **Now-Playing card** on the Home screen |

---

## Project Architecture

```text
modern-shell/
├── AndroidManifest.xml                  # Permissions (inc. EXPAND_STATUS_BAR), Home launcher, Services
├── build.sh                             # Fast 2-second CLI build script (no Gradle needed)
├── res/values/styles.xml                # Pure black fullscreen Material theme
├── docs/                                # Device screenshots
└── src/com/aura/shell/
    ├── MainActivity.java                # Immersive Home, Music Deck, Volume Bar, Dynamic Apps, Dark Dialer
    ├── ControlCenterService.java        # Global TYPE_SYSTEM_ERROR Control Center, Top + Edge Handles, Sleep Timer
    ├── ShellNotificationService.java    # MediaSession & NotificationListener bridge
    ├── SystemController.java            # AudioManager, Brightness, Wi-Fi, BT, Torch, Shade Collapse, RAM/Storage
    ├── Prefs.java                       # SharedPreferences for Accent Theme, Pinned Apps, Edge Handle, Sleep Timer
    ├── Icons.java                       # Custom Canvas vector icons (zero bitmap/emoji bloat)
    ├── UiKit.java                       # Dynamic Material You Dark OLED palette & RippleDrawable helpers
    └── BootReceiver.java                # Auto-starts ControlCenterService on reboot
```

---

## Building From Source (Lightweight ~27 MB Toolchain, No Android Studio / Gradle)

You only need **JDK 8–21**, `aapt`, `zipalign`, `apksigner`, `dx.jar`, and `android-23/android.jar`:

```bash
# 1. On Debian/Ubuntu, install build tools (or extract locally without sudo)
sudo apt-get install -y openjdk-21-jdk aapt zipalign apksigner

# 2. Download standalone android-23 android.jar (~23 MB) and dalvik-dx (~1 MB)
mkdir -p ~/android-sdk/platforms/android-23 ~/android-sdk/local
curl -fSL -o ~/android-sdk/platforms/android-23/android.jar \
  https://github.com/Sable/android-platforms/raw/master/android-23/android.jar
curl -fSL -o ~/android-sdk/local/dx.jar \
  https://repo1.maven.org/maven2/com/jakewharton/android/repackaged/dalvik-dx/11.0.0_r3/dalvik-dx-11.0.0_r3.jar

# 3. Build & sign AuraOS.apk (~2 seconds)
./build.sh
```

---

## License

Released under the [MIT License](LICENSE).
