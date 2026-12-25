package com.aura.shell;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.SeekBar;
import android.widget.TextView;

public final class UiKit {
    // Pure OLED Black / Material You Dark Palette
    public static final int BG_OLED        = 0xFF000000;
    public static final int BG_SHADE       = 0xFA06060A;
    public static final int SURFACE        = 0xFF14141A;
    public static final int SURFACE_ELEV   = 0xFF1D1D26;
    public static final int SURFACE_PRESS  = 0xFF282836;
    public static final int BORDER         = 0xFF272734;

    public static final int ACCENT         = 0xFFA78BFA; // Material You Lavender
    public static final int ACCENT_BG      = 0xFF2D234A; // Soft Lavender Container
    public static final int ACCENT_ON      = 0xFFF3E8FF;
    public static final int MINT           = 0xFF34D399; // Audio / Call Mint
    public static final int MINT_BG        = 0xFF133329;
    public static final int CORAL          = 0xFFF87171; // Alert / Mute
    public static final int AMBER          = 0xFFFBBF24; // Brightness / Torch

    public static final int TEXT_PRIMARY   = 0xFFF4F4FA;
    public static final int TEXT_SECONDARY = 0xFF9CA3AF;
    public static final int TEXT_MUTED     = 0xFF6B7280;

    public static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(Context ctx, int fillColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }

    public static GradientDrawable card(Context ctx, int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(ctx, radiusDp));
        d.setStroke(dp(ctx, 1), strokeColor);
        return d;
    }

    public static GradientDrawable pill(Context ctx, int fillColor) {
        return rounded(ctx, fillColor, 999);
    }

    public static TextView label(Context ctx, String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return tv;
    }

    public static void styleSeekBar(Context ctx, SeekBar sb, int activeColor) {
        int trackH = dp(ctx, 12);
        GradientDrawable bg = rounded(ctx, SURFACE_PRESS, 999);
        bg.setSize(-1, trackH);

        GradientDrawable progShape = rounded(ctx, activeColor, 999);
        progShape.setSize(-1, trackH);
        ClipDrawable prog = new ClipDrawable(progShape, Gravity.LEFT, ClipDrawable.HORIZONTAL);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, prog});
        layer.setId(0, android.R.id.background);
        layer.setId(1, android.R.id.progress);
        sb.setProgressDrawable(layer);

        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setSize(dp(ctx, 20), dp(ctx, 20));
        thumb.setStroke(dp(ctx, 2), activeColor);
        sb.setThumb(thumb);
        sb.setThumbOffset(dp(ctx, 2));
        sb.setSplitTrack(false);
    }
}
