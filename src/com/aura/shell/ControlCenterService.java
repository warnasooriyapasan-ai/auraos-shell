package com.aura.shell;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ControlCenterService extends Service implements ShellNotificationService.Listener {

    public static final String ACTION_OPEN = "com.aura.shell.ACTION_OPEN_CC";
    public static final String ACTION_CLOSE = "com.aura.shell.ACTION_CLOSE_CC";

    private WindowManager wm;
    private View topHandleView;
    private FrameLayout shadeRoot;
    private boolean shadeOpen = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());

    // Live UI refs inside shade
    private TextView tvTime, tvDate, tvBattery;
    private TileViews tileWifi, tileBt, tileTorch, tileSound, tileRotate, tileSettings;
    private SeekBar sbVolume, sbBright;
    private TextView tvVolPct, tvBrightPct;
    private LinearLayout mediaBox;
    private TextView tvMediaTitle, tvMediaArtist;
    private ImageView btnMediaPlay;
    private LinearLayout notifContainer;
    private TextView tvNotifHeader;

    private final Runnable refreshTicker = new Runnable() {
        @Override
        public void run() {
            if (shadeOpen) {
                refreshShadeState();
                handler.postDelayed(this, 1500);
            }
        }
    };

    private static class TileViews {
        LinearLayout root;
        ImageView icon;
        int iconType;
        TextView title;
        TextView sub;
    }

    public static void open(Context ctx) {
        Intent i = new Intent(ctx, ControlCenterService.class);
        i.setAction(ACTION_OPEN);
        ctx.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ShellNotificationService.addListener(this);
        attachTopHandle();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (topHandleView == null) {
            attachTopHandle();
        }
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_OPEN.equals(act)) {
                openShade();
            } else if (ACTION_CLOSE.equals(act)) {
                closeShade();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        ShellNotificationService.removeListener(this);
        handler.removeCallbacks(refreshTicker);
        closeShade();
        if (topHandleView != null && wm != null) {
            try {
                wm.removeView(topHandleView);
            } catch (Throwable ignored) {}
            topHandleView = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onShellDataChanged() {
        if (shadeOpen) {
            refreshMediaAndNotifs();
        }
    }

    private void attachTopHandle() {
        if (wm == null || topHandleView != null) return;
        if (!Settings.canDrawOverlays(this)) return;

        FrameLayout handle = new FrameLayout(this);
        handle.setBackgroundColor(Color.TRANSPARENT);

        View pill = new View(this);
        pill.setBackground(UiKit.pill(this, 0x55FFFFFF));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 42), UiKit.dp(this, 3), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        plp.topMargin = UiKit.dp(this, 3);
        handle.addView(pill, plp);

        final int swipeThreshold = UiKit.dp(this, 18);
        handle.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            boolean triggered;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = ev.getRawY();
                        triggered = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!triggered && (ev.getRawY() - startY) > swipeThreshold) {
                            triggered = true;
                            openShade();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!triggered && Math.abs(ev.getRawY() - startY) < UiKit.dp(ControlCenterService.this, 8)) {
                            openShade();
                        }
                        return true;
                }
                return false;
            }
        });

        int screenW = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                (int) (screenW * 0.48f),
                UiKit.dp(this, 18),
                WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.x = 0;
        lp.y = 0;

        try {
            wm.addView(handle, lp);
            topHandleView = handle;
        } catch (Throwable ignored) {}
    }

    private void openShade() {
        if (shadeOpen || wm == null) return;
        if (!Settings.canDrawOverlays(this)) return;

        shadeRoot = new FrameLayout(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    closeShade();
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        shadeRoot.setBackgroundColor(UiKit.BG_SHADE);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        content.setPadding(pad, UiKit.dp(this, 24), pad, UiKit.dp(this, 18));

        // --- Header ---
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout leftHead = new LinearLayout(this);
        leftHead.setOrientation(LinearLayout.VERTICAL);
        tvTime = UiKit.label(this, "12:00", 26, UiKit.TEXT_PRIMARY, false);
        tvTime.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tvDate = UiKit.label(this, "Fri, Dec 25", 12, UiKit.TEXT_SECONDARY, false);
        leftHead.addView(tvTime);
        leftHead.addView(tvDate);
        header.addView(leftHead, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tvBattery = UiKit.label(this, "100%", 12, UiKit.MINT, true);
        tvBattery.setBackground(UiKit.pill(this, UiKit.MINT_BG));
        tvBattery.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        batLp.rightMargin = UiKit.dp(this, 8);
        header.addView(tvBattery, batLp);

        TextView btnClose = UiKit.label(this, "✕", 16, UiKit.TEXT_PRIMARY, true);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setBackground(UiKit.pill(this, UiKit.SURFACE_ELEV));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeShade();
            }
        });
        header.addView(btnClose, new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)));
        content.addView(header);

        // --- 2x3 Material You Quick Toggle Grid ---
        LinearLayout row1 = makeTileRow();
        tileWifi = makeTile("Wi-Fi", "Off", Icons.WIFI);
        tileBt = makeTile("Bluetooth", "Off", Icons.BLUETOOTH);
        tileTorch = makeTile("Torch", "Off", Icons.TORCH);
        addTileToRow(row1, tileWifi.root, false);
        addTileToRow(row1, tileBt.root, false);
        addTileToRow(row1, tileTorch.root, true);

        LinearLayout row2 = makeTileRow();
        tileSound = makeTile("Sound", "Normal", Icons.SOUND);
        tileRotate = makeTile("Rotate", "Locked", Icons.ROTATE);
        tileSettings = makeTile("Settings", "System", Icons.SETTINGS);
        addTileToRow(row2, tileSound.root, false);
        addTileToRow(row2, tileRotate.root, false);
        addTileToRow(row2, tileSettings.root, true);

        LinearLayout.LayoutParams rowLp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp1.topMargin = UiKit.dp(this, 14);
        content.addView(row1, rowLp1);

        LinearLayout.LayoutParams rowLp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp2.topMargin = UiKit.dp(this, 8);
        content.addView(row2, rowLp2);

        wireTileClicks();

        // --- Media Volume Slider Card ---
        LinearLayout volCard = makeCard();
        LinearLayout volTop = new LinearLayout(this);
        volTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView volLbl = UiKit.label(this, "MEDIA VOLUME", 10, UiKit.TEXT_SECONDARY, true);
        tvVolPct = UiKit.label(this, "50%", 11, UiKit.MINT, true);
        volTop.addView(volLbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        volTop.addView(tvVolPct);
        volCard.addView(volTop);

        LinearLayout volRow = new LinearLayout(this);
        volRow.setOrientation(LinearLayout.HORIZONTAL);
        volRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = UiKit.dp(this, 6);

        TextView btnVolDown = makeCircleBtn("−", UiKit.SURFACE_PRESS, UiKit.TEXT_PRIMARY);
        TextView btnVolUp = makeCircleBtn("+", UiKit.SURFACE_PRESS, UiKit.TEXT_PRIMARY);
        sbVolume = new SeekBar(this);
        UiKit.styleSeekBar(this, sbVolume, UiKit.MINT);
        sbVolume.setMax(SystemController.getMediaMaxVolume(this));
        sbVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    SystemController.setMediaVolume(ControlCenterService.this, progress);
                    updateVolLabel();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        btnVolDown.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.stepMediaVolume(ControlCenterService.this, -1);
                updateVolLabel();
            }
        });
        btnVolUp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.stepMediaVolume(ControlCenterService.this, 1);
                updateVolLabel();
            }
        });

        volRow.addView(btnVolDown, new LinearLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34)));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.leftMargin = UiKit.dp(this, 6);
        sbLp.rightMargin = UiKit.dp(this, 6);
        volRow.addView(sbVolume, sbLp);
        volRow.addView(btnVolUp, new LinearLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34)));
        volCard.addView(volRow, vrLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = UiKit.dp(this, 10);
        content.addView(volCard, cardLp);

        // --- Brightness Slider Card ---
        LinearLayout brCard = makeCard();
        LinearLayout brTop = new LinearLayout(this);
        brTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView brLbl = UiKit.label(this, "BRIGHTNESS", 10, UiKit.TEXT_SECONDARY, true);
        tvBrightPct = UiKit.label(this, "50%", 11, UiKit.AMBER, true);
        brTop.addView(brLbl, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        brTop.addView(tvBrightPct);
        brCard.addView(brTop);

        sbBright = new SeekBar(this);
        UiKit.styleSeekBar(this, sbBright, UiKit.AMBER);
        sbBright.setMax(250);
        sbBright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    SystemController.setBrightness(ControlCenterService.this, progress + 5);
                    updateBrightLabel();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        LinearLayout.LayoutParams brSbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brSbLp.topMargin = UiKit.dp(this, 6);
        brCard.addView(sbBright, brSbLp);
        content.addView(brCard, copyLp(cardLp));

        // --- Mini Now-Playing Bar ---
        mediaBox = makeCard();
        LinearLayout mediaRow = new LinearLayout(this);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout mText = new LinearLayout(this);
        mText.setOrientation(LinearLayout.VERTICAL);
        tvMediaTitle = UiKit.label(this, "Nothing playing", 13, UiKit.TEXT_PRIMARY, true);
        tvMediaTitle.setSingleLine(true);
        tvMediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvMediaArtist = UiKit.label(this, "Open PipePipe or Harmony", 11, UiKit.TEXT_SECONDARY, false);
        tvMediaArtist.setSingleLine(true);
        tvMediaArtist.setEllipsize(TextUtils.TruncateAt.END);
        mText.addView(tvMediaTitle);
        mText.addView(tvMediaArtist);
        mediaRow.addView(mText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView btnPrev = makeIconCircleBtn(Icons.PREV, UiKit.SURFACE_PRESS, UiKit.TEXT_PRIMARY);
        btnMediaPlay = makeIconCircleBtn(Icons.PLAY, UiKit.ACCENT, 0xFF0A0614);
        ImageView btnNext = makeIconCircleBtn(Icons.NEXT, UiKit.SURFACE_PRESS, UiKit.TEXT_PRIMARY);

        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.prev(ControlCenterService.this); }
        });
        btnMediaPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.playPause(ControlCenterService.this); }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.next(ControlCenterService.this); }
        });

        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34));
        cLp.leftMargin = UiKit.dp(this, 6);
        mediaRow.addView(btnPrev, cLp);
        mediaRow.addView(btnMediaPlay, copyLp(cLp));
        mediaRow.addView(btnNext, copyLp(cLp));
        mediaBox.addView(mediaRow);
        content.addView(mediaBox, copyLp(cardLp));

        // --- Notifications Header ---
        LinearLayout notifHead = new LinearLayout(this);
        notifHead.setGravity(Gravity.CENTER_VERTICAL);
        tvNotifHeader = UiKit.label(this, "NOTIFICATIONS", 10, UiKit.TEXT_SECONDARY, true);
        TextView btnClearAll = UiKit.label(this, "Clear all", 11, UiKit.ACCENT, true);
        btnClearAll.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        btnClearAll.setBackground(UiKit.pill(this, UiKit.SURFACE_ELEV));
        btnClearAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.clearAllNotifications(); }
        });
        notifHead.addView(tvNotifHeader, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        notifHead.addView(btnClearAll);
        LinearLayout.LayoutParams nhLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nhLp.topMargin = UiKit.dp(this, 14);
        nhLp.bottomMargin = UiKit.dp(this, 6);
        content.addView(notifHead, nhLp);

        notifContainer = new LinearLayout(this);
        notifContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(notifContainer);

        // --- Bottom Swipe/Tap Dismiss Handle ---
        LinearLayout dismissBar = new LinearLayout(this);
        dismissBar.setGravity(Gravity.CENTER);
        dismissBar.setPadding(0, UiKit.dp(this, 18), 0, UiKit.dp(this, 10));
        View handlePill = new View(this);
        handlePill.setBackground(UiKit.pill(this, 0x66FFFFFF));
        dismissBar.addView(handlePill, new LinearLayout.LayoutParams(UiKit.dp(this, 64), UiKit.dp(this, 5)));
        dismissBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeShade(); }
        });
        content.addView(dismissBar);

        scroll.addView(content);
        shadeRoot.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;

        try {
            wm.addView(shadeRoot, lp);
            shadeOpen = true;
            refreshShadeState();
            handler.removeCallbacks(refreshTicker);
            handler.postDelayed(refreshTicker, 1500);
        } catch (Throwable ignored) {
            shadeRoot = null;
            shadeOpen = false;
        }
    }

    private void closeShade() {
        handler.removeCallbacks(refreshTicker);
        if (shadeRoot != null && wm != null) {
            try {
                wm.removeView(shadeRoot);
            } catch (Throwable ignored) {}
            shadeRoot = null;
        }
        shadeOpen = false;
    }

    private void wireTileClicks() {
        tileWifi.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.toggleWifi(ControlCenterService.this);
                handler.postDelayed(new Runnable() {
                    @Override public void run() { if (shadeOpen) refreshToggles(); }
                }, 400);
            }
        });
        tileWifi.root.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openSettingsIntent(Settings.ACTION_WIFI_SETTINGS);
                return true;
            }
        });

        tileBt.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.toggleBluetooth();
                handler.postDelayed(new Runnable() {
                    @Override public void run() { if (shadeOpen) refreshToggles(); }
                }, 400);
            }
        });
        tileBt.root.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                openSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS);
                return true;
            }
        });

        tileTorch.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.toggleTorch(ControlCenterService.this);
                refreshToggles();
            }
        });

        tileSound.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.cycleRingerMode(ControlCenterService.this);
                refreshToggles();
            }
        });

        tileRotate.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.toggleAutoRotate(ControlCenterService.this);
                refreshToggles();
            }
        });

        tileSettings.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettingsIntent(Settings.ACTION_SETTINGS);
            }
        });
    }

    private void openSettingsIntent(String action) {
        closeShade();
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void refreshShadeState() {
        if (!shadeOpen) return;
        Date now = new Date();
        tvTime.setText(timeFmt.format(now));
        tvDate.setText(dateFmt.format(now));
        int pct = SystemController.getBatteryPercent(this);
        tvBattery.setText((SystemController.isCharging(this) ? "CHG " : "BAT ") + pct + "%");

        refreshToggles();
        updateVolLabel();
        updateBrightLabel();
        refreshMediaAndNotifs();
    }

    private void refreshToggles() {
        boolean wifi = SystemController.isWifiEnabled(this);
        styleTile(tileWifi, wifi, wifi ? SystemController.getWifiSsid(this) : "Off", UiKit.ACCENT_BG, UiKit.ACCENT_ON);

        boolean bt = SystemController.isBluetoothEnabled();
        styleTile(tileBt, bt, bt ? "On" : "Off", UiKit.ACCENT_BG, UiKit.ACCENT_ON);

        boolean torch = SystemController.isTorchOn();
        styleTile(tileTorch, torch, torch ? "On" : "Off", 0xFF3E3114, UiKit.AMBER);

        int ringer = SystemController.getRingerMode(this);
        String rLabel = ringer == AudioManager.RINGER_MODE_NORMAL ? "Ring"
                : (ringer == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate" : "Silent");
        styleTile(tileSound, ringer == AudioManager.RINGER_MODE_NORMAL, rLabel, UiKit.MINT_BG, UiKit.MINT);

        boolean rot = SystemController.isAutoRotate(this);
        styleTile(tileRotate, rot, rot ? "Auto" : "Portrait", UiKit.ACCENT_BG, UiKit.ACCENT_ON);

        styleTile(tileSettings, false, "Open", UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY);
    }

    private void styleTile(TileViews tv, boolean active, String sub, int activeBg, int activeFg) {
        tv.sub.setText(sub);
        if (active) {
            tv.root.setBackground(UiKit.card(this, activeBg, activeFg & 0x55FFFFFF | 0x44000000, 16));
            tv.icon.setImageDrawable(Icons.of(this, tv.iconType, activeFg, 20));
            tv.title.setTextColor(UiKit.TEXT_PRIMARY);
            tv.sub.setTextColor(activeFg);
        } else {
            tv.root.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 16));
            tv.icon.setImageDrawable(Icons.of(this, tv.iconType, UiKit.TEXT_SECONDARY, 20));
            tv.title.setTextColor(UiKit.TEXT_PRIMARY);
            tv.sub.setTextColor(UiKit.TEXT_MUTED);
        }
    }

    private void updateVolLabel() {
        int cur = SystemController.getMediaVolume(this);
        int max = SystemController.getMediaMaxVolume(this);
        sbVolume.setMax(max);
        sbVolume.setProgress(cur);
        tvVolPct.setText(((cur * 100) / max) + "%");
    }

    private void updateBrightLabel() {
        int cur = SystemController.getBrightness(this);
        int p = Math.max(0, Math.min(250, cur - 5));
        sbBright.setProgress(p);
        tvBrightPct.setText(((cur * 100) / 255) + "%");
    }

    private void refreshMediaAndNotifs() {
        if (!shadeOpen) return;
        ShellNotificationService.MediaInfo m = ShellNotificationService.getMediaInfo();
        if (m.active && !m.title.isEmpty()) {
            tvMediaTitle.setText(m.title);
            tvMediaArtist.setText(!m.artist.isEmpty() ? m.artist : m.appName);
            btnMediaPlay.setImageDrawable(Icons.of(this, m.playing ? Icons.PAUSE : Icons.PLAY, 0xFF0A0614, 18));
        } else {
            tvMediaTitle.setText("No active media");
            tvMediaArtist.setText("Tap play to resume playback");
            btnMediaPlay.setImageDrawable(Icons.of(this, Icons.PLAY, 0xFF0A0614, 18));
        }

        notifContainer.removeAllViews();
        List<ShellNotificationService.NotifItem> list = ShellNotificationService.getNotifications();
        tvNotifHeader.setText("NOTIFICATIONS (" + list.size() + ")");
        if (list.isEmpty()) {
            TextView empty = UiKit.label(this,
                    ShellNotificationService.isConnected() ? "All clear" : "Grant Notification Access for live alerts",
                    12, UiKit.TEXT_MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 6));
            notifContainer.addView(empty);
            return;
        }
        int shown = 0;
        for (final ShellNotificationService.NotifItem item : list) {
            if (shown++ >= 6) break;
            LinearLayout card = makeCard();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView app = UiKit.label(this, item.appName, 10, UiKit.ACCENT, true);
            TextView title = UiKit.label(this, item.title, 12, UiKit.TEXT_PRIMARY, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(app);
            col.addView(title);
            if (!item.text.isEmpty()) {
                TextView txt = UiKit.label(this, item.text, 11, UiKit.TEXT_SECONDARY, false);
                txt.setMaxLines(2);
                txt.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(txt);
            }
            col.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeShade();
                    ShellNotificationService.openNotification(item);
                }
            });
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (item.clearable) {
                TextView x = UiKit.label(this, "✕", 12, UiKit.TEXT_MUTED, true);
                x.setGravity(Gravity.CENTER);
                x.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { ShellNotificationService.dismissNotification(item.key); }
                });
                row.addView(x, new LinearLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28)));
            }
            card.addView(row);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.bottomMargin = UiKit.dp(this, 6);
            notifContainer.addView(card, nlp);
        }
    }

    private LinearLayout makeTileRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private TileViews makeTile(String title, String sub, int iconType) {
        TileViews tv = new TileViews();
        tv.iconType = iconType;
        tv.root = new LinearLayout(this);
        tv.root.setOrientation(LinearLayout.VERTICAL);
        tv.root.setGravity(Gravity.CENTER_VERTICAL);
        int p = UiKit.dp(this, 10);
        tv.root.setPadding(p, UiKit.dp(this, 9), p, UiKit.dp(this, 9));
        tv.root.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 16));

        tv.icon = new ImageView(this);
        tv.icon.setImageDrawable(Icons.of(this, iconType, UiKit.TEXT_SECONDARY, 20));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(UiKit.dp(this, 20), UiKit.dp(this, 20));
        ilp.bottomMargin = UiKit.dp(this, 4);
        tv.title = UiKit.label(this, title, 12, UiKit.TEXT_PRIMARY, true);
        tv.title.setSingleLine(true);
        tv.sub = UiKit.label(this, sub, 10, UiKit.TEXT_MUTED, false);
        tv.sub.setSingleLine(true);
        tv.sub.setEllipsize(TextUtils.TruncateAt.END);

        tv.root.addView(tv.icon, ilp);
        tv.root.addView(tv.title);
        tv.root.addView(tv.sub);
        return tv;
    }

    private void addTileToRow(LinearLayout row, View tile, boolean isLast) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (!isLast) lp.rightMargin = UiKit.dp(this, 8);
        row.addView(tile, lp);
    }

    private LinearLayout makeCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, 12);
        ll.setPadding(p, UiKit.dp(this, 10), p, UiKit.dp(this, 10));
        ll.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 18));
        return ll;
    }

    private ImageView makeIconCircleBtn(int iconType, int bg, int fg) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setBackground(UiKit.pill(this, bg));
        iv.setImageDrawable(Icons.of(this, iconType, fg, 18));
        return iv;
    }

    private TextView makeCircleBtn(String glyph, int bg, int fg) {
        TextView b = UiKit.label(this, glyph, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(UiKit.pill(this, bg));
        return b;
    }

    private LinearLayout.LayoutParams copyLp(LinearLayout.LayoutParams src) {
        LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(src.width, src.height, src.weight);
        dst.setMargins(src.leftMargin, src.topMargin, src.rightMargin, src.bottomMargin);
        return dst;
    }
}
