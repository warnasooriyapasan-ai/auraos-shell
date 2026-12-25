package com.aura.shell;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

public final class Prefs {
    public static final String ACTION_PREFS_CHANGED = "com.aura.shell.ACTION_PREFS_CHANGED";

    private static final String NAME = "aura_prefs";
    private static final String KEY_THEME = "accent_theme";
    private static final String KEY_EDGE = "edge_handle";
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String KEY_SLEEP_END = "sleep_end_ms";

    public static final String[] THEME_NAMES = {
            "Lavender", "Mint", "Ocean", "Rose", "Amber"
    };
    public static final int[] THEME_ACCENT = {
            0xFFA78BFA, 0xFF34D399, 0xFF60A5FA, 0xFFFB7185, 0xFFFBBF24
    };
    public static final int[] THEME_BG = {
            0xFF2D234A, 0xFF133329, 0xFF162C4A, 0xFF421A26, 0xFF3E2E12
    };
    public static final int[] THEME_ON = {
            0xFFF3E8FF, 0xFFD1FAE5, 0xFFDBEAFE, 0xFFFFE4E6, 0xFFFEF3C7
    };

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int getThemeIndex(Context ctx) {
        int idx = sp(ctx).getInt(KEY_THEME, 0);
        if (idx < 0 || idx >= THEME_ACCENT.length) idx = 0;
        return idx;
    }

    public static int cycleTheme(Context ctx) {
        int next = (getThemeIndex(ctx) + 1) % THEME_ACCENT.length;
        sp(ctx).edit().putInt(KEY_THEME, next).apply();
        notifyChanged(ctx);
        return next;
    }

    public static boolean isEdgeHandleEnabled(Context ctx) {
        return sp(ctx).getBoolean(KEY_EDGE, true);
    }

    public static boolean toggleEdgeHandle(Context ctx) {
        boolean next = !isEdgeHandleEnabled(ctx);
        sp(ctx).edit().putBoolean(KEY_EDGE, next).apply();
        notifyChanged(ctx);
        return next;
    }

    public static long getSleepEndMs(Context ctx) {
        return sp(ctx).getLong(KEY_SLEEP_END, 0L);
    }

    public static void setSleepEndMs(Context ctx, long endMs) {
        sp(ctx).edit().putLong(KEY_SLEEP_END, endMs).apply();
        notifyChanged(ctx);
    }

    public static boolean hasCustomPins(Context ctx) {
        return sp(ctx).contains(KEY_PINNED);
    }

    public static List<String> getPinnedPackages(Context ctx) {
        List<String> list = new ArrayList<String>();
        String raw = sp(ctx).getString(KEY_PINNED, "");
        if (raw != null && !raw.isEmpty()) {
            String[] parts = raw.split(",");
            for (String p : parts) {
                String t = p.trim();
                if (!t.isEmpty() && !list.contains(t)) {
                    list.add(t);
                }
            }
        }
        return list;
    }

    public static void savePinnedPackages(Context ctx, List<String> pkgs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pkgs.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(pkgs.get(i));
        }
        sp(ctx).edit().putString(KEY_PINNED, sb.toString()).apply();
        notifyChanged(ctx);
    }

    public static boolean isPinned(Context ctx, String pkg) {
        return getPinnedPackages(ctx).contains(pkg);
    }

    public static void togglePin(Context ctx, String pkg, List<String> currentEffective) {
        List<String> pins = hasCustomPins(ctx)
                ? getPinnedPackages(ctx)
                : new ArrayList<String>(currentEffective);
        if (pins.contains(pkg)) {
            pins.remove(pkg);
        } else {
            pins.add(0, pkg);
            while (pins.size() > 6) {
                pins.remove(pins.size() - 1);
            }
        }
        savePinnedPackages(ctx, pins);
    }

    private static void notifyChanged(Context ctx) {
        try {
            Intent i = new Intent(ACTION_PREFS_CHANGED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {}
    }
}
