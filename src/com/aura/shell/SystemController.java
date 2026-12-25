package com.aura.shell;

import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Camera;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

import java.lang.reflect.Method;
import java.util.Locale;

public final class SystemController {

    private static boolean torchOn = false;
    private static Camera legacyCamera = null;

    public static void collapseSystemShade(Context ctx) {
        try {
            ctx.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        } catch (Throwable ignored) {}
        try {
            Object sb = ctx.getSystemService("statusbar");
            if (sb != null) {
                Class<?> cls = Class.forName("android.app.StatusBarManager");
                Method m = cls.getMethod("collapsePanels");
                m.setAccessible(true);
                m.invoke(sb);
            }
        } catch (Throwable ignored) {}
    }

    public static int getMediaVolume(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        return am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
    }

    public static int getMediaMaxVolume(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        return am != null ? Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 15;
    }

    public static void setMediaVolume(Context ctx, int vol) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int clamped = Math.max(0, Math.min(max, vol));
        am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0);
    }

    public static void stepMediaVolume(Context ctx, int delta) {
        setMediaVolume(ctx, getMediaVolume(ctx) + delta);
    }

    public static void sendMediaKey(Context ctx, int keyCode) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0));
    }

    public static int getBrightness(Context ctx) {
        try {
            return Settings.System.getInt(ctx.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        } catch (Throwable e) {
            return 128;
        }
    }

    public static void setBrightness(Context ctx, int value) {
        int clamped = Math.max(5, Math.min(255, value));
        try {
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, clamped);
        } catch (Throwable ignored) {}
    }

    public static boolean isWifiEnabled(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return wm != null && wm.isWifiEnabled();
        } catch (Throwable e) {
            return false;
        }
    }

    public static String getWifiSsid(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled()) return "Off";
            WifiInfo info = wm.getConnectionInfo();
            if (info != null && info.getNetworkId() != -1 && info.getSSID() != null) {
                String ssid = info.getSSID();
                if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() >= 2) {
                    ssid = ssid.substring(1, ssid.length() - 1);
                }
                if (!"<unknown ssid>".equals(ssid) && !ssid.isEmpty()) {
                    return ssid;
                }
            }
            return "On";
        } catch (Throwable e) {
            return "Off";
        }
    }

    public static void toggleWifi(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                wm.setWifiEnabled(!wm.isWifiEnabled());
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isBluetoothEnabled() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            return ba != null && ba.isEnabled();
        } catch (Throwable e) {
            return false;
        }
    }

    public static void toggleBluetooth() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba == null) return;
            if (ba.isEnabled()) {
                ba.disable();
            } else {
                ba.enable();
            }
        } catch (Throwable ignored) {}
    }

    public static boolean isTorchOn() {
        return torchOn;
    }

    @SuppressWarnings("deprecation")
    public static boolean toggleTorch(Context ctx) {
        boolean target = !torchOn;
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm != null) {
                for (String id : cm.getCameraIdList()) {
                    Boolean hasFlash = cm.getCameraCharacteristics(id)
                            .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(hasFlash)) {
                        cm.setTorchMode(id, target);
                        torchOn = target;
                        return torchOn;
                    }
                }
            }
        } catch (Throwable ignored) {
            try {
                if (target) {
                    legacyCamera = Camera.open();
                    Camera.Parameters p = legacyCamera.getParameters();
                    p.setFlashMode(Camera.Parameters.FLASH_MODE_TORCH);
                    legacyCamera.setParameters(p);
                    legacyCamera.startPreview();
                    torchOn = true;
                } else if (legacyCamera != null) {
                    Camera.Parameters p = legacyCamera.getParameters();
                    p.setFlashMode(Camera.Parameters.FLASH_MODE_OFF);
                    legacyCamera.setParameters(p);
                    legacyCamera.stopPreview();
                    legacyCamera.release();
                    legacyCamera = null;
                    torchOn = false;
                }
            } catch (Throwable ignored2) {
                torchOn = false;
            }
        }
        return torchOn;
    }

    public static int getRingerMode(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        return am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
    }

    public static void cycleRingerMode(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        int cur = am.getRingerMode();
        int next;
        if (cur == AudioManager.RINGER_MODE_NORMAL) {
            next = AudioManager.RINGER_MODE_VIBRATE;
        } else if (cur == AudioManager.RINGER_MODE_VIBRATE) {
            next = AudioManager.RINGER_MODE_SILENT;
        } else {
            next = AudioManager.RINGER_MODE_NORMAL;
        }
        try {
            am.setRingerMode(next);
        } catch (Throwable ignored) {}
    }

    public static boolean isAutoRotate(Context ctx) {
        try {
            return Settings.System.getInt(ctx.getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        } catch (Throwable e) {
            return false;
        }
    }

    public static void toggleAutoRotate(Context ctx) {
        try {
            int next = isAutoRotate(ctx) ? 0 : 1;
            Settings.System.putInt(ctx.getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, next);
        } catch (Throwable ignored) {}
    }

    public static int getBatteryPercent(Context ctx) {
        try {
            Intent bi = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    return (level * 100) / scale;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    public static boolean isCharging(Context ctx) {
        try {
            Intent bi = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                return status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static String getRamSummary(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long availMb = mi.availMem / (1024L * 1024L);
                long totalMb = mi.totalMem / (1024L * 1024L);
                return "RAM " + availMb + "/" + totalMb + " MB";
            }
        } catch (Throwable ignored) {}
        return "";
    }

    public static String getStorageSummary() {
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long avail = sf.getAvailableBytes();
            if (avail >= 1024L * 1024L * 1024L) {
                return String.format(Locale.US, "%.1f GB free", avail / (1024.0 * 1024.0 * 1024.0));
            }
            return (avail / (1024L * 1024L)) + " MB free";
        } catch (Throwable ignored) {}
        return "";
    }
}
