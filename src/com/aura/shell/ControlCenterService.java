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
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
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

    private static final int[] SLEEP_STEPS_MIN = {0, 15, 30, 45, 60};

    private WindowManager wm;
    private View topHandleView;
    private View edgeHandleView;
    private FrameLayout shadeRoot;
    private boolean shadeOpen = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());

    // Live UI refs inside shade
    private TextView tvTime, tvDate, tvBattery, tvSysInfo;
    private TextView chipTheme, chipRotate, chipEdge;
    private TileViews tileWifi, tileBt, tileTorch, tileSound, tileSleep, tileSettings;
    private SeekBar sbVolume, sbBright;
    private TextView tvVolPct, tvBrightPct;
    private TextView tvMediaTitle, tvMediaArtist;
    private ImageView btnMediaPlay;
    private LinearLayout notifContainer;
    private TextView tvNotifHeader, btnClearAll;

    private final Runnable refreshTicker = new Runnable() {
        @Override
        public void run() {
            if (shadeOpen) {
                refreshShadeState();
                handler.postDelayed(this, 1200);
            }
        }
    };

    private final Runnable sleepWatcher = new Runnable() {
        @Override
        public void run() {
            long end = Prefs.getSleepEndMs(ControlCenterService.this);
            if (end > 0) {
                long rem = end - System.currentTimeMillis();
                if (rem <= 0) {
                    Prefs.setSleepEndMs(ControlCenterService.this, 0L);
                    ShellNotificationService.pauseOnly(ControlCenterService.this);
                    if (shadeOpen) refreshToggles();
                } else {
                    handler.postDelayed(this, Math.min(10000L, rem + 250L));
                }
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
        syncEdgeHandle();
        scheduleSleepWatcher();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (topHandleView == null) attachTopHandle();
        syncEdgeHandle();
        scheduleSleepWatcher();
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
        handler.removeCallbacks(sleepWatcher);
        closeShade();
        removeOverlayView(topHandleView);
        topHandleView = null;
        removeOverlayView(edgeHandleView);
        edgeHandleView = null;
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

    @SuppressWarnings("deprecation")
    private boolean addOverlayView(View view, WindowManager.LayoutParams lp) {
        if (wm == null || view == null) return false;
        int[] types = {
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                WindowManager.LayoutParams.TYPE_PHONE
        };
        for (int t : types) {
            lp.type = t;
            try {
                wm.addView(view, lp);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private void removeOverlayView(View view) {
        if (wm != null && view != null) {
            try {
                wm.removeView(view);
            } catch (Throwable ignored) {}
        }
    }

    private void attachTopHandle() {
        if (wm == null || topHandleView != null) return;
        if (!Settings.canDrawOverlays(this)) return;

        FrameLayout handle = new FrameLayout(this);
        handle.setBackgroundColor(Color.TRANSPARENT);

        View pill = new View(this);
        pill.setBackground(UiKit.pill(this, 0x66FFFFFF));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 48), UiKit.dp(this, 3), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        plp.topMargin = UiKit.dp(this, 3);
        handle.addView(pill, plp);

        final int swipeThreshold = UiKit.dp(this, 14);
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
                        if (!triggered && Math.abs(ev.getRawY() - startY) < UiKit.dp(ControlCenterService.this, 10)) {
                            openShade();
                        }
                        return true;
                }
                return false;
            }
        });

        int screenW = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                (int) (screenW * 0.68f),
                UiKit.dp(this, 24),
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.x = 0;
        lp.y = 0;

        if (addOverlayView(handle, lp)) {
            topHandleView = handle;
        }
    }

    private void syncEdgeHandle() {
        boolean want = Prefs.isEdgeHandleEnabled(this);
        if (!want) {
            removeOverlayView(edgeHandleView);
            edgeHandleView = null;
            return;
        }
        if (edgeHandleView != null) {
            // Refresh accent tint on existing edge bar
            View bar = edgeHandleView.findViewWithTag("edge_bar");
            if (bar != null) {
                bar.setBackground(UiKit.pill(this, (UiKit.accent(this) & 0x00FFFFFF) | 0x88000000));
            }
            return;
        }
        if (wm == null || !Settings.canDrawOverlays(this)) return;

        FrameLayout edge = new FrameLayout(this);
        edge.setBackgroundColor(Color.TRANSPARENT);

        View bar = new View(this);
        bar.setTag("edge_bar");
        bar.setBackground(UiKit.pill(this, (UiKit.accent(this) & 0x00FFFFFF) | 0x88000000));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                UiKit.dp(this, 3), UiKit.dp(this, 44), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        blp.rightMargin = UiKit.dp(this, 2);
        edge.addView(bar, blp);

        final int swipeX = UiKit.dp(this, 14);
        edge.setOnTouchListener(new View.OnTouchListener() {
            float startX;
            boolean triggered;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = ev.getRawX();
                        triggered = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!triggered && (startX - ev.getRawX()) > swipeX) {
                            triggered = true;
                            openShade();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!triggered && Math.abs(startX - ev.getRawX()) < UiKit.dp(ControlCenterService.this, 8)) {
                            openShade();
                        }
                        return true;
                }
                return false;
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                UiKit.dp(this, 14),
                UiKit.dp(this, 68),
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        lp.x = 0;
        lp.y = 0;

        if (addOverlayView(edge, lp)) {
            edgeHandleView = edge;
        }
    }

    private void openShade() {
        // Always collapse stock Android/Samsung shade immediately so it never clashes
        SystemController.collapseSystemShade(this);
        handler.postDelayed(new Runnable() {
            @Override public void run() { SystemController.collapseSystemShade(ControlCenterService.this); }
        }, 120);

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

        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        content.setPadding(pad, UiKit.dp(this, 28), pad, UiKit.dp(this, 16));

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

        tvBattery = UiKit.label(this, "100%", 11, UiKit.MINT, true);
        tvBattery.setBackground(UiKit.pill(this, UiKit.MINT_BG));
        tvBattery.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 5), UiKit.dp(this, 10), UiKit.dp(this, 5));
        LinearLayout.LayoutParams batLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        batLp.rightMargin = UiKit.dp(this, 8);
        header.addView(tvBattery, batLp);

        ImageView btnClose = makeIconCircleBtn(Icons.CLOSE, UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY);
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeShade(); }
        });
        header.addView(btnClose, new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)));
        content.addView(header);

        // --- Compact Customization Chip Row (Theme • Rotate • Edge Pill) ---
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = UiKit.dp(this, 10);

        chipTheme = makeChip("Theme: Lavender");
        chipRotate = makeChip("Rotate: Lock");
        chipEdge = makeChip("Edge: On");

        chipTheme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.cycleTheme(ControlCenterService.this);
                syncEdgeHandle();
                refreshShadeState();
            }
        });
        chipRotate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SystemController.toggleAutoRotate(ControlCenterService.this);
                refreshToggles();
            }
        });
        chipEdge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.toggleEdgeHandle(ControlCenterService.this);
                syncEdgeHandle();
                refreshToggles();
            }
        });

        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        chLp.rightMargin = UiKit.dp(this, 6);
        chipRow.addView(chipTheme, chLp);
        chipRow.addView(chipRotate, copyLp(chLp));
        chipRow.addView(chipEdge, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(chipRow, crLp);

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
        tileSleep = makeTile("Sleep", "Off", Icons.TIMER);
        tileSettings = makeTile("Settings", "System", Icons.SETTINGS);
        addTileToRow(row2, tileSound.root, false);
        addTileToRow(row2, tileSleep.root, false);
        addTileToRow(row2, tileSettings.root, true);

        LinearLayout.LayoutParams rowLp1 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp1.topMargin = UiKit.dp(this, 10);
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
            @Override public void onClick(View v) {
                SystemController.stepMediaVolume(ControlCenterService.this, -1);
                updateVolLabel();
            }
        });
        btnVolUp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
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
        LinearLayout mediaBox = makeCard();
        LinearLayout mediaRow = new LinearLayout(this);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout mText = new LinearLayout(this);
        mText.setOrientation(LinearLayout.VERTICAL);
        tvMediaTitle = UiKit.label(this, "Nothing playing", 13, UiKit.TEXT_PRIMARY, true);
        tvMediaTitle.setSingleLine(true);
        tvMediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvMediaArtist = UiKit.label(this, "Tap play to resume", 11, UiKit.TEXT_SECONDARY, false);
        tvMediaArtist.setSingleLine(true);
        tvMediaArtist.setEllipsize(TextUtils.TruncateAt.END);
        mText.addView(tvMediaTitle);
        mText.addView(tvMediaArtist);
        mediaRow.addView(mText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView btnPrev = makeIconCircleBtn(Icons.PREV, UiKit.SURFACE_PRESS, UiKit.TEXT_PRIMARY);
        btnMediaPlay = makeIconCircleBtn(Icons.PLAY, UiKit.accent(this), 0xFF0A0614);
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
        btnClearAll = UiKit.label(this, "Clear all", 11, UiKit.accent(this), true);
        btnClearAll.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
        btnClearAll.setBackground(UiKit.ripplePill(this, UiKit.SURFACE_ELEV));
        btnClearAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.clearAllNotifications(); }
        });
        notifHead.addView(tvNotifHeader, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        notifHead.addView(btnClearAll);
        LinearLayout.LayoutParams nhLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nhLp.topMargin = UiKit.dp(this, 12);
        nhLp.bottomMargin = UiKit.dp(this, 6);
        content.addView(notifHead, nhLp);

        notifContainer = new LinearLayout(this);
        notifContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(notifContainer);

        // --- System Info Strip (RAM + Storage) ---
        tvSysInfo = UiKit.label(this, "", 10, UiKit.TEXT_MUTED, true);
        tvSysInfo.setGravity(Gravity.CENTER);
        tvSysInfo.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 2));
        content.addView(tvSysInfo);

        // --- Bottom Swipe/Tap Dismiss Handle ---
        LinearLayout dismissBar = new LinearLayout(this);
        dismissBar.setGravity(Gravity.CENTER);
        dismissBar.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 10));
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
                WindowManager.LayoutParams.TYPE_SYSTEM_ERROR,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP;

        if (addOverlayView(shadeRoot, lp)) {
            shadeOpen = true;
            refreshShadeState();
            // Smooth Material slide-down & fade-in animation
            content.setAlpha(0f);
            content.setTranslationY(-UiKit.dp(this, 28));
            content.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            handler.removeCallbacks(refreshTicker);
            handler.postDelayed(refreshTicker, 1200);
        } else {
            shadeRoot = null;
            shadeOpen = false;
        }
    }

    private void closeShade() {
        handler.removeCallbacks(refreshTicker);
        if (shadeRoot != null) {
            removeOverlayView(shadeRoot);
            shadeRoot = null;
        }
        shadeOpen = false;
    }

    private void cycleSleepTimer() {
        long curEnd = Prefs.getSleepEndMs(this);
        long remMin = curEnd > 0 ? Math.max(0, (curEnd - System.currentTimeMillis() + 59999L) / 60000L) : 0;
        int nextMin = SLEEP_STEPS_MIN[1];
        if (remMin > 0) {
            nextMin = 0;
            for (int step : SLEEP_STEPS_MIN) {
                if (step > remMin + 1) {
                    nextMin = step;
                    break;
                }
            }
        }
        if (nextMin == 0) {
            Prefs.setSleepEndMs(this, 0L);
        } else {
            Prefs.setSleepEndMs(this, System.currentTimeMillis() + (nextMin * 60000L));
        }
        scheduleSleepWatcher();
        refreshToggles();
    }

    private void scheduleSleepWatcher() {
        handler.removeCallbacks(sleepWatcher);
        long end = Prefs.getSleepEndMs(this);
        if (end > 0) {
            handler.postDelayed(sleepWatcher, 1000);
        }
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

        tileSleep.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cycleSleepTimer();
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

        int acc = UiKit.accent(this);
        btnMediaPlay.setBackground(UiKit.ripplePill(this, acc));
        btnClearAll.setTextColor(acc);

        String ram = SystemController.getRamSummary(this);
        String st = SystemController.getStorageSummary();
        tvSysInfo.setText(ram + "   •   " + st);

        refreshToggles();
        updateVolLabel();
        updateBrightLabel();
        refreshMediaAndNotifs();
    }

    private void refreshToggles() {
        if (!shadeOpen) return;
        int acc = UiKit.accent(this);
        int accBg = UiKit.accentBg(this);
        int accOn = UiKit.accentOn(this);

        // Chips
        String themeName = Prefs.THEME_NAMES[Prefs.getThemeIndex(this)];
        chipTheme.setText("● " + themeName);
        chipTheme.setTextColor(accOn);
        chipTheme.setBackground(UiKit.rippleCard(this, accBg, (acc & 0x55FFFFFF) | 0x44000000, 999));

        boolean rot = SystemController.isAutoRotate(this);
        chipRotate.setText(rot ? "Rotate: Auto" : "Rotate: Lock");
        chipRotate.setTextColor(rot ? accOn : UiKit.TEXT_SECONDARY);
        chipRotate.setBackground(UiKit.rippleCard(this, rot ? accBg : UiKit.SURFACE, UiKit.BORDER, 999));

        boolean edge = Prefs.isEdgeHandleEnabled(this);
        chipEdge.setText(edge ? "Edge: On" : "Edge: Off");
        chipEdge.setTextColor(edge ? UiKit.MINT : UiKit.TEXT_SECONDARY);
        chipEdge.setBackground(UiKit.rippleCard(this, edge ? UiKit.MINT_BG : UiKit.SURFACE, UiKit.BORDER, 999));

        // 2x3 Grid
        boolean wifi = SystemController.isWifiEnabled(this);
        styleTile(tileWifi, wifi, wifi ? SystemController.getWifiSsid(this) : "Off", accBg, accOn);

        boolean bt = SystemController.isBluetoothEnabled();
        styleTile(tileBt, bt, bt ? "On" : "Off", accBg, accOn);

        boolean torch = SystemController.isTorchOn();
        styleTile(tileTorch, torch, torch ? "On" : "Off", 0xFF3E3114, UiKit.AMBER);

        int ringer = SystemController.getRingerMode(this);
        String rLabel = ringer == AudioManager.RINGER_MODE_NORMAL ? "Ring"
                : (ringer == AudioManager.RINGER_MODE_VIBRATE ? "Vibrate" : "Silent");
        styleTile(tileSound, ringer == AudioManager.RINGER_MODE_NORMAL, rLabel, UiKit.MINT_BG, UiKit.MINT);

        long sleepEnd = Prefs.getSleepEndMs(this);
        long remMs = sleepEnd > 0 ? sleepEnd - System.currentTimeMillis() : 0;
        boolean sleepOn = remMs > 0;
        String sleepSub = sleepOn ? (((remMs + 59999L) / 60000L) + "m left") : "Off";
        styleTile(tileSleep, sleepOn, sleepSub, accBg, accOn);

        styleTile(tileSettings, false, "Open", UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY);
    }

    private void styleTile(TileViews tv, boolean active, String sub, int activeBg, int activeFg) {
        tv.sub.setText(sub);
        if (active) {
            tv.root.setBackground(UiKit.rippleCard(this, activeBg, (activeFg & 0x55FFFFFF) | 0x44000000, 16));
            tv.icon.setImageDrawable(Icons.of(this, tv.iconType, activeFg, 20));
            tv.title.setTextColor(UiKit.TEXT_PRIMARY);
            tv.sub.setTextColor(activeFg);
        } else {
            tv.root.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 16));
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
            empty.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 4));
            notifContainer.addView(empty);
            return;
        }
        int shown = 0;
        int acc = UiKit.accent(this);
        for (final ShellNotificationService.NotifItem item : list) {
            if (shown++ >= 6) break;
            LinearLayout card = makeCard();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView app = UiKit.label(this, item.appName, 10, acc, true);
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
                ImageView x = new ImageView(this);
                x.setScaleType(ImageView.ScaleType.CENTER);
                x.setImageDrawable(Icons.of(this, Icons.CLOSE, UiKit.TEXT_MUTED, 14));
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

    private TextView makeChip(String text) {
        TextView tv = UiKit.label(this, text, 10, UiKit.TEXT_SECONDARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), UiKit.dp(this, 8), UiKit.dp(this, 6));
        tv.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 999));
        return tv;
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
        tv.root.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 16));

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
        iv.setBackground(UiKit.ripplePill(this, bg));
        iv.setImageDrawable(Icons.of(this, iconType, fg, 18));
        return iv;
    }

    private TextView makeCircleBtn(String glyph, int bg, int fg) {
        TextView b = UiKit.label(this, glyph, 16, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(UiKit.ripplePill(this, bg));
        return b;
    }

    private LinearLayout.LayoutParams copyLp(LinearLayout.LayoutParams src) {
        LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(src.width, src.height, src.weight);
        dst.setMargins(src.leftMargin, src.topMargin, src.rightMargin, src.bottomMargin);
        return dst;
    }
}
