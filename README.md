# AuraOS — Ultra-Lightweight Material You Dark Shell for Legacy Android

**AuraOS** (`com.aura.shell`) is a **~41 KB** native Android OS shell built from scratch in pure Java + Android Views to transform older, low-RAM Android 6.0+ devices (tested on a **Samsung Galaxy J1 Mini Prime `SM-J106H`**, Android 6.0.1, Spreadtrum `sc8830`, 1 GB RAM, 480×800 display) into a fast, modern **Pure OLED Black / Material You Dark** music player and minimalist phone—**without root, custom ROMs, or heavy frameworks**.

---

## Screenshots

| Home & Music Deck | Global Dark Control Center | Built-In Dark Dialer |
| :---: | :---: | :---: |
| ![AuraOS Home](docs/home.png) | ![AuraOS Control Center](docs/control-center.png) | ![AuraOS Dialer](docs/dialer.png) |

---

## Why We Built This

Many older budget phones (especially Spreadtrum-based Samsung devices like the Galaxy J1 Mini Prime `SM-J106H`) have:
* **No LineageOS or custom ROM support** due to closed-source vendor HALs.
* **No native Dark Mode or Theme Engine** on Android 6.0.1 TouchWiz.
* **Severe RAM pressure (1 GB RAM)** caused by Google Play Services and TouchWiz bloatware.
* **Worn-out physical buttons** (e.g., broken volume rockers).

Instead of attempting an unstable custom ROM port, AuraOS replaces the entire day-to-day user experience with a single zero-dependency native APK:
* **APK Size:** ~41 KB
* **Memory Footprint:** ~23 MB total PSS (~14.6 MB private dirty)
* **Dependencies:** None (no Flutter, no Jetpack Compose, no AndroidX, no Google Play Services)
* **Icons:** 100% custom `Canvas`-drawn vector icons (`Icons.java`) for razor-sharp rendering on legacy Android fonts

---

## Features

### 1. Full-Screen Material You Dark Home Screen (`MainActivity`)
* **Immersive Fullscreen:** Hides legacy Android 6 status bars and displays a sleek custom top bar (time, Wi-Fi/Bluetooth status, and charging/battery pill).
* **Live Now-Playing Music Deck:** Connects to Android's `MediaSessionManager` via `ShellNotificationService` to display live rounded album art, track title, artist, active player badge, and **Previous / Play-Pause / Next** controls (works with YMusic, NewPipe, PipePipe, Harmony Music, and any standard media player).
* **Inline Media Volume Bar:** Built-in mint-accent slider + `−` / `+` buttons right on the Home screen—ideal for devices with broken physical volume keys.
* **Quick Launch Grid:** Automatically prioritizes your music & utility apps (`YMusic`, `PipePipe`, `Harmony Music`, `NewPipe`, `FM Radio`, `Settings`).

### 2. Global Dark Control Center Overlay (`ControlCenterService`)
* **Accessible from *any* app:** Swipe down from (or tap) the subtle top-center pill handle anywhere on the phone to pull open a Pure OLED Black Material You shade instead of the bright stock Android 6 Quick Settings panel.
* **6 Custom Vector Pill Toggles:**
  * **Wi-Fi** — Tap to toggle on/off; **long-press** to open Wi-Fi networks.
  * **Bluetooth** — Tap to toggle on/off; **long-press** to open Bluetooth settings.
  * **Torch** — Toggles LED flashlight (`CameraManager.setTorchMode` with legacy `Camera` fallback).
  * **Sound** — Cycles `Ring` → `Vibrate` → `Silent`.
  * **Rotate** — Toggles Auto-Rotate / Portrait lock.
  * **Settings** — Opens system Settings.
* **Global Media Volume & Brightness Sliders:** Adjust music volume and screen brightness from inside any app.
* **Mini Now-Playing Bar:** Control playback without leaving your current screen.
* **Live Dark Notification Cards:** View, tap-to-open, dismiss individual alerts, or tap **Clear all**.

### 3. Searchable App Drawer & Built-In Dark Phone Dialer
* **Apps Tab:** Clean, dark, searchable list of all installed launchable apps (loaded asynchronously so startup is instant).
* **Phone Tab:** Pure OLED Black Material You numeric keypad (`1–9`, `*`, `0/+`, `#`) with backspace, Contacts shortcut, and one-tap **Call** button.

---

## Installation & Setup (No Root Required)

### 1. Download & Install the APK
Download `AuraOS-v1.0.0.apk` from the **[Releases](../../releases)** page, connect your phone with **USB Debugging** enabled, and install via ADB:

```bash
adb install -r -g AuraOS-v1.0.0.apk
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
| **Open Dark Control Center (anywhere)** | Swipe down from or tap the **top-center pill** |
| **Close Control Center** | Press **Back**, tap **`✕`**, or tap the bottom handle |
| **Change Volume (broken volume keys)** | Use the mint slider / `−` `+` on **Home** or inside the **Control Center** |
| **Open Wi-Fi / Bluetooth network list** | **Long-press** the Wi-Fi or Bluetooth tile in Control Center |
| **Switch between Home / Apps / Phone** | Tap the floating **bottom navigation pill** |
| **Open active music player** | Tap the **Now-Playing card** on the Home screen |

---

## Project Architecture

```text
modern-shell/
├── AndroidManifest.xml                  # Permissions, Home launcher, Services, BootReceiver
├── build.sh                             # Fast 2-second CLI build script (no Gradle needed)
├── res/values/styles.xml                # Pure black fullscreen Material theme
├── docs/                                # Device screenshots
└── src/com/aura/shell/
    ├── MainActivity.java                # Immersive Home, Music Deck, Volume Bar, Apps, Dark Dialer
    ├── ControlCenterService.java        # Global WindowManager Dark Control Center & Top Handle
    ├── ShellNotificationService.java    # MediaSession & NotificationListener bridge
    ├── SystemController.java            # AudioManager, Brightness, Wi-Fi, BT, Torch, Battery helpers
    ├── Icons.java                       # Custom Canvas vector icons (zero bitmap/emoji bloat)
    ├── UiKit.java                       # Material You Dark OLED palette & rounded drawable helpers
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
