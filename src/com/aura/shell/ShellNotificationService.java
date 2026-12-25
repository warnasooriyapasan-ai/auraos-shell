package com.aura.shell;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ShellNotificationService extends NotificationListenerService {

    public static class MediaInfo {
        public String title = "";
        public String artist = "";
        public String appName = "";
        public String packageName = "";
        public boolean playing = false;
        public boolean active = false;
        public Bitmap art = null;
    }

    public static class NotifItem {
        public String key;
        public String packageName;
        public String appName;
        public String title;
        public String text;
        public boolean clearable;
        public PendingIntent contentIntent;
    }

    public interface Listener {
        void onShellDataChanged();
    }

    private static volatile ShellNotificationService instance;
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private static volatile MediaInfo currentMedia = new MediaInfo();
    private static volatile List<NotifItem> currentNotifs = new ArrayList<NotifItem>();

    private MediaSessionManager sessionManager;
    private MediaController activeController;

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refreshMedia();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refreshMedia();
        }

        @Override
        public void onSessionDestroyed() {
            refreshMedia();
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override
                public void onActiveSessionsChanged(List<MediaController> controllers) {
                    bindBestController(controllers);
                }
            };

    public static void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public static void removeListener(Listener l) {
        listeners.remove(l);
    }

    public static MediaInfo getMediaInfo() {
        return currentMedia;
    }

    public static List<NotifItem> getNotifications() {
        return currentNotifs;
    }

    public static boolean isConnected() {
        return instance != null;
    }

    public static void pauseOnly(Context ctx) {
        ShellNotificationService svc = instance;
        if (svc != null && svc.activeController != null) {
            try {
                svc.activeController.getTransportControls().pause();
                return;
            } catch (Throwable ignored) {}
        }
        SystemController.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE);
    }

    public static void playPause(Context ctx) {
        ShellNotificationService svc = instance;
        if (svc != null && svc.activeController != null) {
            PlaybackState st = svc.activeController.getPlaybackState();
            if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                svc.activeController.getTransportControls().pause();
            } else {
                svc.activeController.getTransportControls().play();
            }
            return;
        }
        SystemController.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    public static void next(Context ctx) {
        ShellNotificationService svc = instance;
        if (svc != null && svc.activeController != null) {
            svc.activeController.getTransportControls().skipToNext();
            return;
        }
        SystemController.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    public static void prev(Context ctx) {
        ShellNotificationService svc = instance;
        if (svc != null && svc.activeController != null) {
            svc.activeController.getTransportControls().skipToPrevious();
            return;
        }
        SystemController.sendMediaKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    public static void dismissNotification(String key) {
        ShellNotificationService svc = instance;
        if (svc != null && key != null) {
            try {
                svc.cancelNotification(key);
            } catch (Throwable ignored) {}
        }
    }

    public static void clearAllNotifications() {
        ShellNotificationService svc = instance;
        if (svc != null) {
            try {
                svc.cancelAllNotifications();
            } catch (Throwable ignored) {}
        }
    }

    public static void openNotification(NotifItem item) {
        if (item != null && item.contentIntent != null) {
            try {
                item.contentIntent.send();
            } catch (Throwable ignored) {}
        }
    }

    private static void notifyListeners() {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) {
                    try {
                        l.onShellDataChanged();
                    } catch (Throwable ignored) {}
                }
            }
        });
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        try {
            sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(this, ShellNotificationService.class);
            if (sessionManager != null) {
                sessionManager.addOnActiveSessionsChangedListener(sessionsListener, cn);
                bindBestController(sessionManager.getActiveSessions(cn));
            }
        } catch (Throwable ignored) {}
        refreshNotifications();
        refreshMedia();
    }

    @Override
    public void onDestroy() {
        cleanupController();
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Throwable ignored) {}
        }
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refreshNotifications();
        refreshMediaFromManager();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        refreshNotifications();
        refreshMediaFromManager();
    }

    private void cleanupController() {
        if (activeController != null) {
            try {
                activeController.unregisterCallback(controllerCallback);
            } catch (Throwable ignored) {}
            activeController = null;
        }
    }

    private void refreshMediaFromManager() {
        try {
            if (sessionManager != null) {
                ComponentName cn = new ComponentName(this, ShellNotificationService.class);
                bindBestController(sessionManager.getActiveSessions(cn));
            }
        } catch (Throwable ignored) {}
    }

    private void bindBestController(List<MediaController> controllers) {
        MediaController best = null;
        if (controllers != null && !controllers.isEmpty()) {
            for (MediaController mc : controllers) {
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    best = mc;
                    break;
                }
            }
            if (best == null) {
                best = controllers.get(0);
            }
        }
        if (best != activeController) {
            cleanupController();
            activeController = best;
            if (activeController != null) {
                try {
                    activeController.registerCallback(controllerCallback, mainHandler);
                } catch (Throwable ignored) {}
            }
        }
        refreshMedia();
    }

    private void refreshMedia() {
        MediaInfo info = new MediaInfo();
        MediaController mc = activeController;
        if (mc != null) {
            info.active = true;
            info.packageName = mc.getPackageName() != null ? mc.getPackageName() : "";
            info.appName = resolveAppName(info.packageName);
            PlaybackState st = mc.getPlaybackState();
            info.playing = (st != null && (st.getState() == PlaybackState.STATE_PLAYING
                    || st.getState() == PlaybackState.STATE_BUFFERING));
            MediaMetadata md = mc.getMetadata();
            if (md != null) {
                CharSequence t = md.getText(MediaMetadata.METADATA_KEY_TITLE);
                CharSequence a = md.getText(MediaMetadata.METADATA_KEY_ARTIST);
                if (a == null || a.length() == 0) {
                    a = md.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
                }
                if (a == null || a.length() == 0) {
                    a = md.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
                }
                info.title = t != null ? t.toString().trim() : "";
                info.artist = a != null ? a.toString().trim() : "";
                Bitmap raw = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (raw == null) {
                    raw = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                }
                if (raw != null && !raw.isRecycled()) {
                    try {
                        info.art = Bitmap.createScaledBitmap(raw, 96, 96, true);
                    } catch (Throwable ignored) {}
                }
            }
        }
        currentMedia = info;
        notifyListeners();
    }

    private void refreshNotifications() {
        List<NotifItem> list = new ArrayList<NotifItem>();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn == null || sbn.getNotification() == null) continue;
                    String pkg = sbn.getPackageName();
                    if ("com.aura.shell".equals(pkg)) continue;
                    Notification n = sbn.getNotification();
                    Bundle ex = n.extras;
                    String title = "";
                    String text = "";
                    if (ex != null) {
                        CharSequence ct = ex.getCharSequence(Notification.EXTRA_TITLE);
                        CharSequence cx = ex.getCharSequence(Notification.EXTRA_TEXT);
                        if (ct != null) title = ct.toString().trim();
                        if (cx != null) text = cx.toString().trim();
                    }
                    if (title.isEmpty() && text.isEmpty()) continue;
                    NotifItem item = new NotifItem();
                    item.key = sbn.getKey();
                    item.packageName = pkg;
                    item.appName = resolveAppName(pkg);
                    item.title = title;
                    item.text = text;
                    item.clearable = sbn.isClearable();
                    item.contentIntent = n.contentIntent;
                    list.add(item);
                }
            }
        } catch (Throwable ignored) {}
        currentNotifs = list;
        notifyListeners();
    }

    private String resolveAppName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            return label != null ? label.toString() : pkg;
        } catch (Throwable e) {
            return pkg;
        }
    }
}
