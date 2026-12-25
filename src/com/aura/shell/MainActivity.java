package com.aura.shell;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements ShellNotificationService.Listener {

    private static class AppEntry {
        String label;
        String packageName;
        Drawable icon;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat topTimeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat heroDateFmt = new SimpleDateFormat("EEEE, MMM d", Locale.getDefault());

    // Top custom status bar
    private TextView tvTopTime, tvTopStatus, tvTopBattery;

    // Tabs
    private FrameLayout tabHost;
    private View homeView, appsView, dialerView;
    private TextView navHome, navApps, navPhone;
    private int currentTab = 0;

    // Home widgets
    private TextView tvHeroClock, tvHeroDate, tvSleepBadge;
    private FrameLayout artWrap;
    private ImageView ivArt, ivArtFallback, btnPlayPause;
    private TextView tvTrackTitle, tvTrackArtist, tvTrackApp;
    private SeekBar sbHomeVol;
    private TextView tvHomeVolPct;
    private LinearLayout quickAppsContainer;

    // Apps tab
    private LinearLayout appListContainer;
    private EditText etSearch;
    private final List<AppEntry> allApps = new ArrayList<AppEntry>();
    private final List<String> lastEffectiveQuickPkgs = new ArrayList<String>();
    private volatile boolean loadingApps = false;

    // Dialer tab
    private TextView tvDialDisplay;
    private final StringBuilder dialBuf = new StringBuilder();

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadAppsAsync();
        }
    };

    private final BroadcastReceiver prefsReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            applyThemeColors();
            renderQuickLaunch();
            refreshMediaCard();
        }
    };

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            refreshHeaderAndClock();
            refreshHomeVolume();
            refreshSleepBadge();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyImmersive();

        try {
            startService(new Intent(this, ControlCenterService.class));
        } catch (Throwable ignored) {}

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.BG_OLED);

        // 1. Custom Modern Top Status Bar
        root.addView(buildTopBar());

        // 2. Main Tab Area
        tabHost = new FrameLayout(this);
        homeView = buildHomeTab();
        appsView = buildAppsTab();
        dialerView = buildDialerTab();
        appsView.setVisibility(View.GONE);
        dialerView.setVisibility(View.GONE);

        tabHost.addView(homeView);
        tabHost.addView(appsView);
        tabHost.addView(dialerView);
        root.addView(tabHost, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 3. Modern Material You Floating Bottom Navigation Pill
        root.addView(buildBottomNav());

        setContentView(root);

        // Register dynamic package install/uninstall receiver
        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addDataScheme("package");
        registerReceiver(packageReceiver, pkgFilter);

        registerReceiver(prefsReceiver, new IntentFilter(Prefs.ACTION_PREFS_CHANGED));

        applyThemeColors();
        loadAppsAsync();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(packageReceiver); } catch (Throwable ignored) {}
        try { unregisterReceiver(prefsReceiver); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersive();
        ShellNotificationService.addListener(this);
        applyThemeColors();
        refreshHeaderAndClock();
        refreshMediaCard();
        refreshHomeVolume();
        refreshSleepBadge();
        // Always refresh installed app list on resume so ADB/Settings uninstalls vanish immediately
        loadAppsAsync();
        handler.removeCallbacks(clockTicker);
        handler.post(clockTicker);
    }

    @Override
    protected void onPause() {
        ShellNotificationService.removeListener(this);
        handler.removeCallbacks(clockTicker);
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    @Override
    public void onBackPressed() {
        if (currentTab != 0) {
            selectTab(0);
        }
    }

    @Override
    public void onShellDataChanged() {
        refreshMediaCard();
    }

    private void applyImmersive() {
        try {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } catch (Throwable ignored) {}
    }

    private void applyThemeColors() {
        int acc = UiKit.accent(this);
        int accBg = UiKit.accentBg(this);
        if (tvHeroDate != null) tvHeroDate.setTextColor(acc);
        if (artWrap != null) artWrap.setBackground(UiKit.rounded(this, accBg, 16));
        if (ivArtFallback != null) ivArtFallback.setImageDrawable(Icons.of(this, Icons.MUSIC, acc, 26));
        if (btnPlayPause != null) btnPlayPause.setBackground(UiKit.ripplePill(this, acc));
        styleNav(navHome, currentTab == 0);
        styleNav(navApps, currentTab == 1);
        styleNav(navPhone, currentTab == 2);
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(UiKit.BG_OLED);
        bar.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 10), UiKit.dp(this, 16), UiKit.dp(this, 4));

        tvTopTime = UiKit.label(this, "12:00", 13, UiKit.TEXT_PRIMARY, true);
        bar.addView(tvTopTime);

        View centerSpacer = new View(this);
        bar.addView(centerSpacer, new LinearLayout.LayoutParams(0, UiKit.dp(this, 18), 1f));

        tvTopStatus = UiKit.label(this, "Wi-Fi", 11, UiKit.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.rightMargin = UiKit.dp(this, 8);
        bar.addView(tvTopStatus, stLp);

        tvTopBattery = UiKit.label(this, "100%", 11, UiKit.MINT, true);
        tvTopBattery.setBackground(UiKit.pill(this, UiKit.MINT_BG));
        tvTopBattery.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 2), UiKit.dp(this, 7), UiKit.dp(this, 2));
        bar.addView(tvTopBattery);

        bar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ControlCenterService.open(MainActivity.this); }
        });
        bar.setOnTouchListener(new View.OnTouchListener() {
            float startY;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                    startY = ev.getRawY();
                } else if (ev.getAction() == MotionEvent.ACTION_MOVE) {
                    if (ev.getRawY() - startY > UiKit.dp(MainActivity.this, 14)) {
                        ControlCenterService.open(MainActivity.this);
                        return true;
                    }
                }
                return false;
            }
        });
        return bar;
    }

    private View buildHomeTab() {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        col.setPadding(pad, UiKit.dp(this, 2), pad, UiKit.dp(this, 8));

        // --- Compact Hero Clock + Date + Sleep Badge ---
        LinearLayout heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.BOTTOM);

        LinearLayout heroLeft = new LinearLayout(this);
        heroLeft.setOrientation(LinearLayout.VERTICAL);
        tvHeroClock = UiKit.label(this, "12:00", 38, UiKit.TEXT_PRIMARY, false);
        tvHeroClock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        tvHeroDate = UiKit.label(this, "Friday, Dec 25", 12, UiKit.accent(this), true);
        heroLeft.addView(tvHeroClock);
        heroLeft.addView(tvHeroDate);
        heroRow.addView(heroLeft, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tvSleepBadge = UiKit.label(this, "", 10, UiKit.accentOn(this), true);
        tvSleepBadge.setBackground(UiKit.pill(this, UiKit.accentBg(this)));
        tvSleepBadge.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4), UiKit.dp(this, 8), UiKit.dp(this, 4));
        tvSleepBadge.setVisibility(View.GONE);
        tvSleepBadge.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ControlCenterService.open(MainActivity.this); }
        });
        heroRow.addView(tvSleepBadge);
        col.addView(heroRow);

        // --- Live Now-Playing Music Card ---
        LinearLayout mediaCard = new LinearLayout(this);
        mediaCard.setOrientation(LinearLayout.VERTICAL);
        mediaCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12));
        mediaCard.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 22));
        LinearLayout.LayoutParams mcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mcLp.topMargin = UiKit.dp(this, 10);

        LinearLayout mTop = new LinearLayout(this);
        mTop.setOrientation(LinearLayout.HORIZONTAL);
        mTop.setGravity(Gravity.CENTER_VERTICAL);

        artWrap = new FrameLayout(this);
        artWrap.setBackground(UiKit.rounded(this, UiKit.accentBg(this), 16));
        artWrap.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), UiKit.dp(MainActivity.this, 16));
            }
        });
        artWrap.setClipToOutline(true);
        ivArt = new ImageView(this);
        ivArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ivArtFallback = new ImageView(this);
        ivArtFallback.setScaleType(ImageView.ScaleType.CENTER);
        ivArtFallback.setImageDrawable(Icons.of(this, Icons.MUSIC, UiKit.accent(this), 26));
        artWrap.addView(ivArt, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        artWrap.addView(ivArtFallback, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        mTop.addView(artWrap, new LinearLayout.LayoutParams(UiKit.dp(this, 54), UiKit.dp(this, 54)));

        LinearLayout mMeta = new LinearLayout(this);
        mMeta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams mmLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mmLp.leftMargin = UiKit.dp(this, 12);

        tvTrackApp = UiKit.label(this, "MUSIC DECK", 10, UiKit.MINT, true);
        tvTrackTitle = UiKit.label(this, "Ready for music", 15, UiKit.TEXT_PRIMARY, true);
        tvTrackTitle.setSingleLine(true);
        tvTrackTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTrackArtist = UiKit.label(this, "Tap YMusic or NewPipe below", 12, UiKit.TEXT_SECONDARY, false);
        tvTrackArtist.setSingleLine(true);
        tvTrackArtist.setEllipsize(TextUtils.TruncateAt.END);
        mMeta.addView(tvTrackApp);
        mMeta.addView(tvTrackTitle);
        mMeta.addView(tvTrackArtist);
        mTop.addView(mMeta, mmLp);

        mTop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ShellNotificationService.MediaInfo m = ShellNotificationService.getMediaInfo();
                if (m.active && !m.packageName.isEmpty()) {
                    launchPackage(m.packageName);
                } else {
                    launchFirstInstalled(new String[]{
                            "com.kapp.youtube.final",
                            "InfinityLoop1309.NewPipeEnhanced",
                            "com.anandnet.harmonymusic",
                            "org.schabi.newpipe"
                    });
                }
            }
        });
        mediaCard.addView(mTop);

        // Transport Controls Row
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ctrlLp.topMargin = UiKit.dp(this, 10);

        ImageView btnPrev = makeIconMediaBtn(Icons.PREV, UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY, 46, 40, 20);
        btnPlayPause = makeIconMediaBtn(Icons.PLAY, UiKit.accent(this), 0xFF0A0614, 74, 42, 22);
        ImageView btnNext = makeIconMediaBtn(Icons.NEXT, UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY, 46, 40, 20);

        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.prev(MainActivity.this); }
        });
        btnPlayPause.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.playPause(MainActivity.this); }
        });
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { ShellNotificationService.next(MainActivity.this); }
        });

        controls.addView(btnPrev);
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(UiKit.dp(this, 74), UiKit.dp(this, 42));
        ppLp.leftMargin = UiKit.dp(this, 14);
        ppLp.rightMargin = UiKit.dp(this, 14);
        controls.addView(btnPlayPause, ppLp);
        controls.addView(btnNext);
        mediaCard.addView(controls, ctrlLp);
        col.addView(mediaCard, mcLp);

        // --- Inline Volume Control Pill ---
        LinearLayout volCard = new LinearLayout(this);
        volCard.setOrientation(LinearLayout.HORIZONTAL);
        volCard.setGravity(Gravity.CENTER_VERTICAL);
        volCard.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 7), UiKit.dp(this, 12), UiKit.dp(this, 7));
        volCard.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 18));
        LinearLayout.LayoutParams vcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vcLp.topMargin = UiKit.dp(this, 8);

        TextView btnMinus = makeMediaBtn("−", UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY, 32, 32);
        TextView btnPlus = makeMediaBtn("+", UiKit.SURFACE_ELEV, UiKit.TEXT_PRIMARY, 32, 32);
        sbHomeVol = new SeekBar(this);
        UiKit.styleSeekBar(this, sbHomeVol, UiKit.MINT);
        sbHomeVol.setMax(SystemController.getMediaMaxVolume(this));
        tvHomeVolPct = UiKit.label(this, "50%", 11, UiKit.MINT, true);
        tvHomeVolPct.setGravity(Gravity.END);

        sbHomeVol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    SystemController.setMediaVolume(MainActivity.this, progress);
                    refreshHomeVolume();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        btnMinus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SystemController.stepMediaVolume(MainActivity.this, -1);
                refreshHomeVolume();
            }
        });
        btnPlus.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SystemController.stepMediaVolume(MainActivity.this, 1);
                refreshHomeVolume();
            }
        });

        volCard.addView(btnMinus);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.leftMargin = UiKit.dp(this, 4);
        sbLp.rightMargin = UiKit.dp(this, 4);
        volCard.addView(sbHomeVol, sbLp);
        volCard.addView(btnPlus);
        LinearLayout.LayoutParams pctLp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), LinearLayout.LayoutParams.WRAP_CONTENT);
        pctLp.leftMargin = UiKit.dp(this, 6);
        volCard.addView(tvHomeVolPct, pctLp);
        col.addView(volCard, vcLp);

        // --- Quick Launch Header ---
        LinearLayout qRow = new LinearLayout(this);
        qRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView qHeader = UiKit.label(this, "QUICK LAUNCH", 10, UiKit.TEXT_MUTED, true);
        TextView qHint = UiKit.label(this, "Hold app to pin", 10, UiKit.TEXT_MUTED, false);
        qRow.addView(qHeader, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        qRow.addView(qHint);
        LinearLayout.LayoutParams qhLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qhLp.topMargin = UiKit.dp(this, 10);
        qhLp.bottomMargin = UiKit.dp(this, 6);
        col.addView(qRow, qhLp);

        quickAppsContainer = new LinearLayout(this);
        quickAppsContainer.setOrientation(LinearLayout.VERTICAL);
        col.addView(quickAppsContainer);

        sv.addView(col);
        return sv;
    }

    private View buildAppsTab() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        int pad = UiKit.dp(this, 14);
        wrap.setPadding(pad, UiKit.dp(this, 8), pad, UiKit.dp(this, 6));

        etSearch = new EditText(this);
        etSearch.setHint("Search apps (hold any app for options)...");
        etSearch.setHintTextColor(UiKit.TEXT_MUTED);
        etSearch.setTextColor(UiKit.TEXT_PRIMARY);
        etSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        etSearch.setSingleLine(true);
        etSearch.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 18));
        etSearch.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 10), UiKit.dp(this, 14), UiKit.dp(this, 10));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderAppList(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        wrap.addView(etSearch, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        appListContainer = new LinearLayout(this);
        appListContainer.setOrientation(LinearLayout.VERTICAL);
        appListContainer.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        sv.addView(appListContainer);

        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        svLp.topMargin = UiKit.dp(this, 6);
        wrap.addView(sv, svLp);
        return wrap;
    }

    private View buildDialerTab() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int pad = UiKit.dp(this, 18);
        wrap.setPadding(pad, UiKit.dp(this, 12), pad, UiKit.dp(this, 12));

        LinearLayout dispRow = new LinearLayout(this);
        dispRow.setOrientation(LinearLayout.HORIZONTAL);
        dispRow.setGravity(Gravity.CENTER_VERTICAL);
        dispRow.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 20));
        dispRow.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12));

        tvDialDisplay = UiKit.label(this, "", 24, UiKit.TEXT_PRIMARY, false);
        tvDialDisplay.setHint("Enter number");
        tvDialDisplay.setHintTextColor(UiKit.TEXT_MUTED);
        tvDialDisplay.setGravity(Gravity.CENTER);
        tvDialDisplay.setSingleLine(true);
        tvDialDisplay.setEllipsize(TextUtils.TruncateAt.START);
        dispRow.addView(tvDialDisplay, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnBack = makeMediaBtn("⌫", UiKit.SURFACE_ELEV, UiKit.TEXT_SECONDARY, 38, 38);
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (dialBuf.length() > 0) {
                    dialBuf.deleteCharAt(dialBuf.length() - 1);
                    tvDialDisplay.setText(dialBuf.toString());
                }
            }
        });
        btnBack.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                dialBuf.setLength(0);
                tvDialDisplay.setText("");
                return true;
            }
        });
        dispRow.addView(btnBack);

        LinearLayout.LayoutParams dispLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dispLp.bottomMargin = UiKit.dp(this, 14);
        wrap.addView(dispRow, dispLp);

        final String[][] keys = {
                {"1", ""}, {"2", "ABC"}, {"3", "DEF"},
                {"4", "GHI"}, {"5", "JKL"}, {"6", "MNO"},
                {"7", "PQRS"}, {"8", "TUV"}, {"9", "WXYZ"},
                {"*", ""}, {"0", "+"}, {"#", ""}
        };

        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final String digit = keys[r * 3 + c][0];
                final String sub = keys[r * 3 + c][1];
                LinearLayout key = new LinearLayout(this);
                key.setOrientation(LinearLayout.VERTICAL);
                key.setGravity(Gravity.CENTER);
                key.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 18));

                TextView d = UiKit.label(this, digit, 22, UiKit.TEXT_PRIMARY, true);
                d.setGravity(Gravity.CENTER);
                key.addView(d);
                if (!sub.isEmpty()) {
                    TextView s = UiKit.label(this, sub, 9, UiKit.TEXT_MUTED, true);
                    s.setGravity(Gravity.CENTER);
                    key.addView(s);
                }

                key.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (dialBuf.length() < 20) {
                            dialBuf.append(digit);
                            tvDialDisplay.setText(dialBuf.toString());
                        }
                    }
                });
                if ("0".equals(digit)) {
                    key.setOnLongClickListener(new View.OnLongClickListener() {
                        @Override
                        public boolean onLongClick(View v) {
                            if (dialBuf.length() < 20) {
                                dialBuf.append("+");
                                tvDialDisplay.setText(dialBuf.toString());
                            }
                            return true;
                        }
                    });
                }

                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 56), 1f);
                if (c < 2) klp.rightMargin = UiKit.dp(this, 10);
                row.addView(key, klp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(this, 10);
            wrap.addView(row, rlp);
        }

        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = UiKit.dp(this, 4);

        TextView btnContacts = UiKit.label(this, "Contacts", 13, UiKit.TEXT_PRIMARY, true);
        btnContacts.setGravity(Gravity.CENTER);
        btnContacts.setBackground(UiKit.rippleCard(this, UiKit.SURFACE_ELEV, UiKit.BORDER, 24));
        btnContacts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI));
                } catch (Throwable e) {
                    launchPackage("com.android.contacts");
                }
            }
        });
        LinearLayout.LayoutParams ctLp = new LinearLayout.LayoutParams(0, UiKit.dp(this, 48), 1f);
        ctLp.rightMargin = UiKit.dp(this, 10);
        actRow.addView(btnContacts, ctLp);

        LinearLayout btnCall = new LinearLayout(this);
        btnCall.setOrientation(LinearLayout.HORIZONTAL);
        btnCall.setGravity(Gravity.CENTER);
        btnCall.setBackground(UiKit.ripplePill(this, UiKit.MINT));
        ImageView callIco = new ImageView(this);
        callIco.setImageDrawable(Icons.of(this, Icons.PHONE, 0xFF042217, 18));
        LinearLayout.LayoutParams ciLp = new LinearLayout.LayoutParams(UiKit.dp(this, 18), UiKit.dp(this, 18));
        ciLp.rightMargin = UiKit.dp(this, 8);
        btnCall.addView(callIco, ciLp);
        btnCall.addView(UiKit.label(this, "Call", 15, 0xFF042217, true));
        btnCall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String num = dialBuf.toString().trim();
                if (num.isEmpty()) {
                    try { startActivity(new Intent(Intent.ACTION_DIAL)); } catch (Throwable ignored) {}
                    return;
                }
                Uri uri = Uri.parse("tel:" + Uri.encode(num));
                try {
                    startActivity(new Intent(Intent.ACTION_CALL, uri));
                } catch (Throwable e) {
                    try { startActivity(new Intent(Intent.ACTION_DIAL, uri)); } catch (Throwable ignored) {}
                }
            }
        });
        actRow.addView(btnCall, new LinearLayout.LayoutParams(0, UiKit.dp(this, 48), 1.4f));
        wrap.addView(actRow, arLp);
        return wrap;
    }

    private View buildBottomNav() {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(UiKit.BG_OLED);
        outer.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 4), UiKit.dp(this, 16), UiKit.dp(this, 8));

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setBackground(UiKit.card(this, UiKit.SURFACE, UiKit.BORDER, 999));
        pill.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 5), UiKit.dp(this, 5), UiKit.dp(this, 5));

        navHome = makeNavItem("Home", 0);
        navApps = makeNavItem("Apps", 1);
        navPhone = makeNavItem("Phone", 2);

        pill.addView(navHome, new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));
        pill.addView(navApps, new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));
        pill.addView(navPhone, new LinearLayout.LayoutParams(0, UiKit.dp(this, 36), 1f));

        outer.addView(pill, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        selectTab(0);
        return outer;
    }

    private TextView makeNavItem(String label, final int idx) {
        TextView tv = UiKit.label(this, label, 12, UiKit.TEXT_SECONDARY, true);
        tv.setGravity(Gravity.CENTER);
        tv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTab(idx); }
        });
        return tv;
    }

    private void selectTab(int idx) {
        currentTab = idx;
        View target = idx == 0 ? homeView : (idx == 1 ? appsView : dialerView);
        homeView.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        appsView.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        dialerView.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        if (target != null) {
            target.setAlpha(0.6f);
            target.animate().alpha(1f).setDuration(140).start();
        }
        styleNav(navHome, idx == 0);
        styleNav(navApps, idx == 1);
        styleNav(navPhone, idx == 2);
    }

    private void styleNav(TextView tv, boolean active) {
        if (tv == null) return;
        if (active) {
            tv.setBackground(UiKit.ripplePill(this, UiKit.accentBg(this)));
            tv.setTextColor(UiKit.accentOn(this));
        } else {
            tv.setBackground(UiKit.ripplePill(this, Color.TRANSPARENT));
            tv.setTextColor(UiKit.TEXT_SECONDARY);
        }
    }

    private void refreshHeaderAndClock() {
        Date now = new Date();
        String t = topTimeFmt.format(now);
        tvTopTime.setText(t);
        tvHeroClock.setText(t);
        tvHeroDate.setText(heroDateFmt.format(now));

        boolean wifi = SystemController.isWifiEnabled(this);
        boolean bt = SystemController.isBluetoothEnabled();
        StringBuilder st = new StringBuilder();
        st.append(wifi ? SystemController.getWifiSsid(this) : "No Wi-Fi");
        if (bt) st.append(" • BT");
        tvTopStatus.setText(st.toString());

        int pct = SystemController.getBatteryPercent(this);
        tvTopBattery.setText((SystemController.isCharging(this) ? "CHG " : "") + pct + "%");
    }

    private void refreshSleepBadge() {
        if (tvSleepBadge == null) return;
        long end = Prefs.getSleepEndMs(this);
        long rem = end > 0 ? end - System.currentTimeMillis() : 0;
        if (rem > 0) {
            tvSleepBadge.setText("SLEEP " + ((rem + 59999L) / 60000L) + "m");
            tvSleepBadge.setTextColor(UiKit.accentOn(this));
            tvSleepBadge.setBackground(UiKit.pill(this, UiKit.accentBg(this)));
            tvSleepBadge.setVisibility(View.VISIBLE);
        } else {
            tvSleepBadge.setVisibility(View.GONE);
        }
    }

    private void refreshHomeVolume() {
        int cur = SystemController.getMediaVolume(this);
        int max = SystemController.getMediaMaxVolume(this);
        sbHomeVol.setMax(max);
        sbHomeVol.setProgress(cur);
        tvHomeVolPct.setText(((cur * 100) / max) + "%");
    }

    private void refreshMediaCard() {
        ShellNotificationService.MediaInfo m = ShellNotificationService.getMediaInfo();
        if (m.active && !m.title.isEmpty()) {
            tvTrackApp.setText((m.playing ? "● PLAYING" : "● PAUSED")
                    + (!m.appName.isEmpty() ? "  •  " + m.appName.toUpperCase(Locale.US) : ""));
            tvTrackApp.setTextColor(m.playing ? UiKit.MINT : UiKit.accent(this));
            tvTrackTitle.setText(m.title);
            tvTrackArtist.setText(!m.artist.isEmpty() ? m.artist : "Tap to open player");
            btnPlayPause.setImageDrawable(Icons.of(this, m.playing ? Icons.PAUSE : Icons.PLAY, 0xFF0A0614, 22));
            if (m.art != null && !m.art.isRecycled()) {
                ivArt.setImageBitmap(m.art);
                ivArt.setVisibility(View.VISIBLE);
                ivArtFallback.setVisibility(View.GONE);
            } else {
                ivArt.setVisibility(View.GONE);
                ivArtFallback.setVisibility(View.VISIBLE);
            }
        } else {
            tvTrackApp.setText("MUSIC DECK");
            tvTrackApp.setTextColor(UiKit.TEXT_MUTED);
            tvTrackTitle.setText("Nothing playing");
            tvTrackArtist.setText("Open YMusic or NewPipe below");
            btnPlayPause.setImageDrawable(Icons.of(this, Icons.PLAY, 0xFF0A0614, 22));
            ivArt.setVisibility(View.GONE);
            ivArtFallback.setVisibility(View.VISIBLE);
        }
    }

    private void loadAppsAsync() {
        if (loadingApps) return;
        loadingApps = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    PackageManager pm = getPackageManager();
                    Intent i = new Intent(Intent.ACTION_MAIN);
                    i.addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> resolved = pm.queryIntentActivities(i, 0);
                    final List<AppEntry> loaded = new ArrayList<AppEntry>();
                    final Set<String> seen = new HashSet<String>();
                    if (resolved != null) {
                        for (ResolveInfo ri : resolved) {
                            if (ri.activityInfo == null) continue;
                            String pkg = ri.activityInfo.packageName;
                            if (getPackageName().equals(pkg) || seen.contains(pkg)) continue;
                            seen.add(pkg);
                            AppEntry e = new AppEntry();
                            e.packageName = pkg;
                            CharSequence lbl = ri.loadLabel(pm);
                            e.label = lbl != null ? lbl.toString() : pkg;
                            try {
                                e.icon = ri.loadIcon(pm);
                            } catch (Throwable ignored) {}
                            loaded.add(e);
                        }
                    }
                    Collections.sort(loaded, new Comparator<AppEntry>() {
                        @Override
                        public int compare(AppEntry a, AppEntry b) {
                            return a.label.compareToIgnoreCase(b.label);
                        }
                    });

                    // Auto-prune uninstalled packages from saved custom pins
                    if (Prefs.hasCustomPins(MainActivity.this)) {
                        List<String> pins = Prefs.getPinnedPackages(MainActivity.this);
                        List<String> pruned = new ArrayList<String>();
                        for (String p : pins) {
                            if (seen.contains(p)) pruned.add(p);
                        }
                        if (pruned.size() != pins.size()) {
                            Prefs.savePinnedPackages(MainActivity.this, pruned);
                        }
                    }

                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            allApps.clear();
                            allApps.addAll(loaded);
                            renderQuickLaunch();
                            String q = etSearch != null && etSearch.getText() != null
                                    ? etSearch.getText().toString() : "";
                            renderAppList(q);
                            loadingApps = false;
                        }
                    });
                } catch (Throwable e) {
                    loadingApps = false;
                }
            }
        }).start();
    }

    private void renderQuickLaunch() {
        quickAppsContainer.removeAllViews();
        lastEffectiveQuickPkgs.clear();

        List<AppEntry> picks = new ArrayList<AppEntry>();
        if (Prefs.hasCustomPins(this)) {
            for (String pkg : Prefs.getPinnedPackages(this)) {
                AppEntry found = findApp(pkg);
                if (found != null && !picks.contains(found)) picks.add(found);
            }
        } else {
            String[] defaults = {
                    "com.kapp.youtube.final",
                    "InfinityLoop1309.NewPipeEnhanced",
                    "com.anandnet.harmonymusic",
                    "org.schabi.newpipe",
                    "com.sec.android.app.fm",
                    "com.android.settings"
            };
            for (String pkg : defaults) {
                AppEntry found = findApp(pkg);
                if (found != null && !picks.contains(found)) picks.add(found);
            }
            for (AppEntry e : allApps) {
                if (picks.size() >= 6) break;
                if (!picks.contains(e)) picks.add(e);
            }
        }

        for (AppEntry e : picks) {
            lastEffectiveQuickPkgs.add(e.packageName);
        }

        if (picks.isEmpty()) {
            TextView empty = UiKit.label(this, "Hold any app in Apps tab to pin here", 12, UiKit.TEXT_MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, UiKit.dp(this, 12), 0, UiKit.dp(this, 12));
            quickAppsContainer.addView(empty);
            return;
        }

        for (int idx = 0; idx < picks.size(); idx += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(makeQuickTile(picks.get(idx)), new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            if (idx + 1 < picks.size()) {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                rLp.leftMargin = UiKit.dp(this, 8);
                row.addView(makeQuickTile(picks.get(idx + 1)), rLp);
            } else {
                View spacer = new View(this);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                rLp.leftMargin = UiKit.dp(this, 8);
                row.addView(spacer, rLp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiKit.dp(this, 7);
            quickAppsContainer.addView(row, rowLp);
        }
    }

    private AppEntry findApp(String pkg) {
        for (AppEntry e : allApps) {
            if (pkg.equals(e.packageName)) return e;
        }
        return null;
    }

    private View makeQuickTile(final AppEntry entry) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 9), UiKit.dp(this, 10), UiKit.dp(this, 9));
        tile.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 16));

        ImageView iv = new ImageView(this);
        if (entry.icon != null) iv.setImageDrawable(entry.icon);
        tile.addView(iv, new LinearLayout.LayoutParams(UiKit.dp(this, 24), UiKit.dp(this, 24)));

        TextView lbl = UiKit.label(this, entry.label, 12, UiKit.TEXT_PRIMARY, true);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        llp.leftMargin = UiKit.dp(this, 9);
        tile.addView(lbl, llp);

        tile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { launchPackage(entry.packageName); }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showAppOptionsDialog(entry);
                return true;
            }
        });
        return tile;
    }

    private void renderAppList(String filter) {
        appListContainer.removeAllViews();
        String q = filter.trim().toLowerCase(Locale.US);
        for (final AppEntry entry : allApps) {
            if (!q.isEmpty() && !entry.label.toLowerCase(Locale.US).contains(q)) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
            row.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 16));

            ImageView iv = new ImageView(this);
            if (entry.icon != null) iv.setImageDrawable(entry.icon);
            row.addView(iv, new LinearLayout.LayoutParams(UiKit.dp(this, 30), UiKit.dp(this, 30)));

            TextView lbl = UiKit.label(this, entry.label, 14, UiKit.TEXT_PRIMARY, true);
            lbl.setSingleLine(true);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            llp.leftMargin = UiKit.dp(this, 12);
            row.addView(lbl, llp);

            if (lastEffectiveQuickPkgs.contains(entry.packageName)) {
                TextView badge = UiKit.label(this, "PINNED", 9, UiKit.accentOn(this), true);
                badge.setBackground(UiKit.pill(this, UiKit.accentBg(this)));
                badge.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 3), UiKit.dp(this, 7), UiKit.dp(this, 3));
                row.addView(badge);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { launchPackage(entry.packageName); }
            });
            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    showAppOptionsDialog(entry);
                    return true;
                }
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = UiKit.dp(this, 8);
            appListContainer.addView(row, rlp);
        }
    }

    private void showAppOptionsDialog(final AppEntry entry) {
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(UiKit.dp(this, 18), UiKit.dp(this, 18), UiKit.dp(this, 18), UiKit.dp(this, 14));
        box.setBackground(UiKit.card(this, UiKit.SURFACE_ELEV, UiKit.BORDER, 22));

        TextView title = UiKit.label(this, entry.label, 16, UiKit.TEXT_PRIMARY, true);
        TextView pkgTv = UiKit.label(this, entry.packageName, 10, UiKit.TEXT_MUTED, false);
        box.addView(title);
        box.addView(pkgTv);

        boolean pinned = lastEffectiveQuickPkgs.contains(entry.packageName);
        TextView btnPin = makeDialogAction(pinned ? "Unpin from Home" : "Pin to Home", UiKit.accent(this));
        btnPin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.togglePin(MainActivity.this, entry.packageName, lastEffectiveQuickPkgs);
                dlg.dismiss();
                renderQuickLaunch();
                String q = etSearch != null && etSearch.getText() != null ? etSearch.getText().toString() : "";
                renderAppList(q);
            }
        });

        TextView btnInfo = makeDialogAction("App Info", UiKit.TEXT_PRIMARY);
        btnInfo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                try {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + entry.packageName));
                    startActivity(i);
                } catch (Throwable ignored) {}
            }
        });

        TextView btnUninstall = makeDialogAction("Uninstall", UiKit.CORAL);
        btnUninstall.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                try {
                    Intent i = new Intent(Intent.ACTION_DELETE,
                            Uri.parse("package:" + entry.packageName));
                    startActivity(i);
                } catch (Throwable ignored) {}
            }
        });

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                UiKit.dp(this, 240), LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = UiKit.dp(this, 10);
        box.addView(btnPin, alp);
        box.addView(btnInfo, copyLp(alp));
        box.addView(btnUninstall, copyLp(alp));

        dlg.setContentView(box);
        dlg.show();
    }

    private TextView makeDialogAction(String text, int color) {
        TextView tv = UiKit.label(this, text, 13, color, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 11), UiKit.dp(this, 14), UiKit.dp(this, 11));
        tv.setBackground(UiKit.rippleCard(this, UiKit.SURFACE, UiKit.BORDER, 14));
        return tv;
    }

    private LinearLayout.LayoutParams copyLp(LinearLayout.LayoutParams src) {
        LinearLayout.LayoutParams dst = new LinearLayout.LayoutParams(src.width, src.height, src.weight);
        dst.setMargins(src.leftMargin, src.topMargin, src.rightMargin, src.bottomMargin);
        return dst;
    }

    private void launchPackage(String pkg) {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
            } else {
                // App was uninstalled — refresh immediately!
                loadAppsAsync();
            }
        } catch (Throwable ignored) {
            loadAppsAsync();
        }
    }

    private void launchFirstInstalled(String[] pkgs) {
        for (String p : pkgs) {
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            }
        }
    }

    private ImageView makeIconMediaBtn(int iconType, int bg, int fg, int wDp, int hDp, int iconDp) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setBackground(UiKit.ripplePill(this, bg));
        iv.setImageDrawable(Icons.of(this, iconType, fg, iconDp));
        iv.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, wDp), UiKit.dp(this, hDp)));
        return iv;
    }

    private TextView makeMediaBtn(String glyph, int bg, int fg, int wDp, int hDp) {
        TextView b = UiKit.label(this, glyph, 17, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(UiKit.ripplePill(this, bg));
        b.setLayoutParams(new LinearLayout.LayoutParams(UiKit.dp(this, wDp), UiKit.dp(this, hDp)));
        return b;
    }
}
